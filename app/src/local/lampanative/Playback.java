package local.lampanative;

import static local.lampanative.Net.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Playback: OK on a source asks the worker for TorBox's link (with the skip times and the season's stills), hands it to DDD, and
 * takes DDD's answer back (position, tracks, speed) into the marks and the worker's timeline. What is playing and whether a
 * link is being asked stay in Main (the key handler, onCreate and Progress read them).
 */
final class Playback extends Main.Part {
    Playback(Main m) {
        super(m);
    }

    static final int PLAY = 1;

    // The torrent episode DDD plays, from the source list or the film page's Continue: its film for the next one's page
    private Film playedFilm;
    private Home.Card playedCard;
    // The next torrent episode to open once its film is read again (the app restarted behind DDD: nextAfterReopen)
    private String nextCard;
    private int[] next;

    // Timeline.Last's hash for an online play: "online:" + the balancer's name, its name field the voice ("" the film's own).
    static final String ONLINE = "online:";

    // OK on a source: TorBox's link from the worker (~1 s) with the resume point (Lampa's key: the worker shares it
    // with Lampa), then DDD from there. DDD hands back where it stopped: onActivityResult.
    // level: the source list (or the film page, Continue) it was asked from: gone meanwhile, no DDD.
    void play(Film f, Home.Card c, int season, int episode, String hash, int fileIdx, String name,
                      View level) {
        if (hash != null && hash.startsWith(ONLINE)) { // Continue on an episode played from an online source
            new OnlinePicker(m).replay(f, c, season, episode, hash.substring(ONLINE.length()), name, level);
            return;
        }
        if (m.asking) { // a second OK while the link comes: one DDD, one playback
            Toast.makeText(m, "Still getting the link…", Toast.LENGTH_SHORT).show();
            return;
        }
        if (m.kids && !m.kidsScreen.mayPlay(c)) return; // Continue's too: checked, and time left today
        m.asking = true;
        String key = Timeline.key(f, season, episode);
        // Kids mode: no point of the household's, no play log row (the worker's &kids), no Ask about this moment
        String path = Timeline.playPath(hash, fileIdx, name, m.kids ? "" : key, season > 0 ? Timeline.original(f) : null)
            + (m.kids ? "&kids=1" + (season > 0 ? "&s=" + season + "&e=" + episode : "") : Timeline.playLog(Timeline.card(c), f.name(), season, episode)
                + (m.homeServer.isEmpty() ? "" : "&ask=1")); // a film's /stream address, for Ask about this moment

        Toast.makeText(m, "Getting the link…", Toast.LENGTH_SHORT).show();
        // Our DDD fork's skip times (intro, recap, credits) from the worker, asked alongside the link
        String skipPath = Timeline.segmentsPath(c, f.imdb(), season, episode, hash, fileIdx, name, Timeline.original(f));
        FutureTask<Answer> skipsAsked = skipPath == null ? null : new FutureTask<>(() -> m.ask(skipPath, null));
        // The season's stills and overviews for our DDD fork's next episode card and paused screen (the page has
        // read it: the HTTP cache's)
        FutureTask<List<Film.Episode>> stillsAsked = season < 1 ? null : new FutureTask<>(() -> Film.season(
            new String(read(Film.seasonUrl(c, season)), StandardCharsets.UTF_8)));
        // their own threads: the link's task below waits for them, and the pool's three may all be busy
        if (skipsAsked != null) Main.thread("segments", skipsAsked);
        if (stillsAsked != null) Main.thread("stills", stillsAsked);
        m.async(() -> {
            String message;
            try {
                Answer a = m.ask(path, null);
                Timeline.Link l = Timeline.link(a.code(), a.body());
                if (l.url() != null) {
                    Map<String, String> skips = Map.of();
                    try { // a second more at most: no skip button beats a late film
                        if (skipsAsked != null) {
                            Answer s = skipsAsked.get(1, TimeUnit.SECONDS);
                            skips = Timeline.segments(s.code(), s.body());
                        }
                    } catch (Exception e) {
                        Log.w(Main.TAG, "segments " + skipPath, e);
                    }
                    Map<String, String> skip = skips;
                    Map<Integer, Film.Episode> of = new HashMap<>(); // this season's episodes by number
                    try {
                        if (stillsAsked != null) {
                            for (Film.Episode e : stillsAsked.get(1, TimeUnit.SECONDS)) of.put(e.number(), e);
                        }
                    } catch (Exception e) {
                        Log.w(Main.TAG, "stills " + c.id() + "/" + season, e);
                    }
                    String[] stills = l.playlist().stream().map(e -> e.season() == season && of.containsKey(e.episode())
                        && !of.get(e.episode()).still().isEmpty() ? Main.STILL + of.get(e.episode()).still() : "")
                        .toArray(String[]::new);
                    String[] overviews = l.playlist().stream().map(e -> season < 1 ? f.overview()
                        : e.season() == season && of.containsKey(e.episode()) ? of.get(e.episode()).overview() : "")
                        .toArray(String[]::new);
                    m.ui.post(() -> {
                        m.asking = false;
                        // Back, Home or onDestroy meanwhile: no DDD (level null: from Home, ≡ on a poster)
                        if (m.stopped || level != null && !m.alive(level)) return;
                        // Continue plays it again (Last)
                        // ponytail: ~150 B a film played, in their own file (settings stays small); trim past ~1000
                        if (m.kids && !m.kidsScreen.mayPlay(c)) return; // the time while the link came
                        m.kept("last").edit().putString(Timeline.card(c),
                            new Timeline.Last(season, episode, hash, fileIdx, name).save()).apply();
                        m.addHistory(c);
                        String[] titles = l.playlist().stream().map(e -> f.heading(e.season(), e.episode()))
                            .toArray(String[]::new);
                        long startMs = l.startMs();
                        List<Timeline.Episode> playlist = l.playlist();
                        if (m.kids) {
                            Timeline.Point at = m.kidsScreen.point(key);
                            startMs = Timeline.startMs(at.time(), at.percent());
                            playlist = Kids.keyed(playlist, f);
                            m.kidsScreen.started(f, c, season, episode);
                        }
                        startPlayer(l.url(), f.heading(season, episode), m.kids ? Kids.audio(m.kidsScreen.langs())
                            : Sources.audio(m.langs()), new Timeline.Playing(key, Timeline.card(c), season, episode, startMs,
                            playlist), titles, stills, overviews, skip, m.kids || m.homeServer.isEmpty() ? null : Ask.film(f, c, l.stream()));
                        // a torrent's episode: its next one's page once it ends (in "playing": the app may restart behind DDD)
                        if (season > 0 && !m.kids) {
                            m.getSharedPreferences("playing", Context.MODE_PRIVATE).edit().putBoolean("torrent", true).apply();
                            playedFilm = f;
                            playedCard = c;
                        }

                    });
                    return;
                }
                message = l.message();
            } catch (Throwable e) { // NOPMD: an Error must still clear asking below
                Log.w(Main.TAG, "play " + hash, e);
                message = e instanceof FileNotFoundException ? e.getMessage() : "Can't get the link. Try again.";
            }
            String told = message;
            m.ui.post(() -> {
                m.asking = false;
                Toast.makeText(m, told, Toast.LENGTH_LONG).show();
            });
        });
    }

    // titles: the playlist's (an episode and the ones after it in its torrent): DDD goes on to the next by itself.
    // skips: the worker's skip times by "season:episode" ("0:0": a film). film: Ask about this moment's (Ask.film).
    void startPlayer(String url, String title, String audio, Timeline.Playing p, String[] titles,
                             String[] stills, String[] overviews, Map<String, String> skips, String film) {
        startPlayer(url, title, audio, p, titles, stills, overviews, skips, film, Map.of());
    }

    // headers: what the CDN checks (Referer, Origin, Authorizations, User-Agent) on every request for the link:
    // DDD takes them as "name, value" pairs in one array.
    void startPlayer(String url, String title, String audio, Timeline.Playing p, String[] titles,
                             String[] stills, String[] overviews, Map<String, String> skips, String film,
                             Map<String, String> headers) {
        startPlayer(url, title, audio, p, titles, stills, overviews, skips, film, headers, List.of(), "");
    }

    // subs: the link's subtitle files (the label, the url), thumbnail: the poster DDD shows while it loads ("" none).
    void startPlayer(String url, String title, String audio, Timeline.Playing p, String[] titles,
                             String[] stills, String[] overviews, Map<String, String> skips, String film,
                             Map<String, String> headers, List<Online.Track> subs, String thumbnail) {
        startPlayer(url, title, audio, p, titles, stills, overviews, skips, film, headers, subs, thumbnail, List.of());
    }

    // itemSubs: a playlist's subtitle files by item (video_list.subtitles, as the plugin's sanitizePlaylist sends them).
    void startPlayer(String url, String title, String audio, Timeline.Playing p, String[] titles,
                             String[] stills, String[] overviews, Map<String, String> skips, String film,
                             Map<String, String> headers, List<Online.Track> subs, String thumbnail,
                             List<List<Online.Track>> itemSubs) {
        Consumer<String> start = pkg -> startPlayer(pkg, url, title, audio, p, titles, stills, overviews, skips, film,
            headers, subs, thumbnail, itemSubs);
        PackageManager pm = m.getPackageManager();
        // every app that opens this link, as startPlayer hands it (a magnet: the torrent players only)
        Intent probe = new Intent(Intent.ACTION_VIEW);
        if (url.startsWith("magnet:")) probe.setData(Uri.parse(url)); else probe.setDataAndType(Uri.parse(url), "video/*");
        List<String> found = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(probe, 0)) found.add(r.activityInfo.packageName);
        List<String> players = DddExtras.players(found);
        String chosen = m.settings().getString("player", ""); // Set as default (Settings → Player clears it)
        if (players.contains(chosen)) {
            start.accept(chosen);
            return;
        }
        if (players.size() == 1 && DddExtras.ddd(players.get(0))) {
            start.accept(players.get(0));
            return;
        }
        if (players.size() <= 1) { // none, or one that isn't DDD
            notDdd(players.isEmpty() ? null : players.get(0), players, start);
            return;
        }
        choose(players, start);
    }

    // The owner's ask: every player installed, with its icon, the user picks; Set as default keeps the pick. DDD's extras
    // (resume, qualities, skips, the position back) work in DDD only, so picking another says so first. Back plays nothing.
    private void choose(List<String> players, Consumer<String> start) {
        PackageManager pm = m.getPackageManager();
        LinearLayout list = m.ux.sheet(Lang.t("Choose player"), null, null);
        boolean[] keep = {false};
        // first: the switch, then the players; on, the one picked plays from now on without asking
        list.addView(m.ux.sheetRow(Lang.t("Set as default"), null, Lang.t("Off"), v -> {
            keep[0] = !keep[0];
            ((TextView) ((LinearLayout) v).getChildAt(1)).setText(Lang.t(keep[0] ? "On" : "Off"));
        }));
        for (String pkg : players) {
            LinearLayout row = m.ux.sheetRow(label(pm, pkg), null, "", v -> {
                if (keep[0]) m.settings().edit().putString("player", pkg).apply();
                m.closeOverlay();
                if (DddExtras.ddd(pkg)) start.accept(pkg); else notDdd(pkg, players, start);
            });
            ImageView icon = new ImageView(m);
            try {
                icon.setImageDrawable(pm.getApplicationIcon(pkg));
            } catch (PackageManager.NameNotFoundException e) {
                // gone meanwhile: the name alone
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(m.dp(32), m.dp(32));
            lp.setMarginEnd(m.dp(12));
            row.addView(icon, 0, lp);
            list.addView(row);
        }
        list.getChildAt(1).requestFocus(); // the first player
    }

    // Another player picked (pkg; null: none installed): it plays with the link alone. DDD Player Plus can be
    // installed from here when it isn't (its latest release from GitHub, Updater).
    private void notDdd(String pkg, List<String> players, Consumer<String> start) {
        AlertDialog.Builder b = new AlertDialog.Builder(m).setMessage(Lang.t("For full functions, play it in DDD Player Plus."));
        if (pkg != null) b.setTitle(label(m.getPackageManager(), pkg)).setPositiveButton(Lang.t("Play"), (d, w) -> start.accept(pkg));
        if (!players.contains(DddExtras.PLUS)) b.setNeutralButton(Lang.t("Install DDD Player Plus"), (d, w) -> m.updater.installPlayer());
        b.show();
    }

    // The app's name as its launcher shows it (its package when Android hides it)
    static CharSequence label(PackageManager pm, String pkg) {
        try {
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    // pkg: the player's package (DddExtras.players)
    private void startPlayer(String pkg, String url, String title, String audio, Timeline.Playing p, String[] titles,
                             String[] stills, String[] overviews, Map<String, String> skips, String film,
                             Map<String, String> headers, List<Online.Track> subs, String thumbnail,
                             List<List<Online.Track>> itemSubs) {
        playedFilm = null; // play() sets them again after this for a torrent
        playedCard = null;
        next = null;
        Intent i = new Intent(Intent.ACTION_VIEW);
        // a magnet (TorBox's list with no key) has no type: DDD's magnet filter takes it only so
        if (url.startsWith("magnet:")) i.setData(Uri.parse(url)); else i.setDataAndType(Uri.parse(url), "video/*");
        String[] at = url.startsWith("magnet:") ? TorBoxRows.magnetStart(url) : null;
        if (at != null) { // DDD's torrent://<hash>/<file>/<name> (TorrentLogic.buildUri): the episode, not the pack's first file
            i.putExtra("top.rootu.dddplayer.start_uri", new Uri.Builder().scheme("torrent").authority(at[0])
                .appendPath(at[1]).appendPath(at[2]).build().toString());
        }
        i.setPackage(pkg);
        if (!headers.isEmpty()) {
            ArrayList<String> h = new ArrayList<>(headers.size() * 2);
            headers.forEach((k, v) -> {
                h.add(k);
                h.add(v);
            });
            i.putExtra("headers", h.toArray(new String[0])); // the official client's String[]: name, value, name, value…
        }
        i.putExtra("title", title);
        if (titles.length > 1) { // position (below) is for the item at url, the first
            i.putExtra("video_list", p.playlist().stream().map(e -> Uri.parse(e.url())).toArray(Uri[]::new));
            i.putExtra("video_list.name", titles);
            i.putExtra("video_list.filename", p.playlist().stream().map(e -> {
                String f = Uri.parse(e.url()).getLastPathSegment();
                return f == null ? "" : f;
            }).toArray(String[]::new));
            i.putExtra("video_list.thumbnail", stills); // our DDD fork's next episode card ("" for none)
            i.putExtra("video_list.overview", overviews); // and its paused screen
            // Our DDD fork: a button to skip each one's intro, recap or credits ("" for none)
            i.putExtra("video_list.segments", p.playlist().stream()
                .map(e -> skips.getOrDefault(e.season() + ":" + e.episode(), "")).toArray(String[]::new));
            if (!itemSubs.isEmpty()) {
                boolean only = DddExtras.dropsOtherSubs(itemSubs);
                ArrayList<Bundle> all = new ArrayList<>();
                for (int n = 0; n < itemSubs.size(); n++) {
                    List<Online.Track> l = only && !p.playlist().get(n).url().equals(url) ? List.of() : itemSubs.get(n);
                    Bundle b = new Bundle();
                    if (!l.isEmpty()) {
                        b.putParcelableArray("uris", l.stream().map(t -> Uri.parse(t.url())).toArray(Uri[]::new));
                        b.putStringArray("names", l.stream().map(t -> t.label().isEmpty() ? "Sub" : t.label()).toArray(String[]::new));
                    }
                    all.add(b);
                }
                i.putParcelableArrayListExtra("video_list.subtitles", all);
            }
        } else if (skips.containsKey(p.season() + ":" + p.episode())) {
            i.putExtra("segments", skips.get(p.season() + ":" + p.episode()));
        }
        if (titles.length <= 1) { // the official client's single-video extras (DDD reads thumbnail and subs)
            String f = Uri.parse(url).getLastPathSegment();
            if (f != null) i.putExtra("filename", f);
            if (!thumbnail.isEmpty()) i.putExtra("thumbnail", thumbnail);
            if (!subs.isEmpty()) {
                i.putExtra("subs", subs.stream().map(t -> Uri.parse(t.url())).toArray(Uri[]::new));
                i.putExtra("subs.name", subs.stream().map(t -> t.label().isEmpty() ? "Sub" : t.label()).toArray(String[]::new));
            }
        }
        if (titles.length <= 1 && overviews.length > 0 && !overviews[0].isEmpty()) i.putExtra("overview", overviews[0]);
        i.putExtra("position", p.startMs()); // ms; 0: from the start
        if (!audio.isEmpty()) i.putExtra("audio_lang", audio); // our DDD fork: this film's audio, "ru,uk"
        // Our DDD fork: the film's or series' tracks and speed as DDD last answered them (onActivityResult). The audio
        // key goes even empty: DDD then carries a track picked now on to the playlist's next episodes.
        SharedPreferences tracks = m.kept("tracks");
        i.putExtra("audio_track", tracks.getString(p.card() + " audio", ""));
        String sub = tracks.getString(p.card() + " sub", null);
        if (sub != null) i.putExtra("subtitle_track", sub);
        if (tracks.contains(p.card() + " speed")) i.putExtra("speed", tracks.getFloat(p.card() + " speed", 1f));
        i.putExtra("return_result", true); // else DDD sends nothing back
        i.putExtra("return_progress", true); // our DDD fork: the position while it plays too (Progress)
        // our DDD fork: the playing time left today, then it closes with end_by "limit"
        if (m.kids) i.putExtra("stop_after_ms", m.kidsScreen.left());
        if (film != null && !m.homeServer.isEmpty() && DddExtras.ddd(pkg)) { // our DDD fork: Ask about this moment
            i.putExtra("ask_intent", askIntent(film));
            // its activity that alone carries Fire TV's can_accept_voice_input: the mic key comes to it, not Alexa
            i.setComponent(new ComponentName(pkg, DddExtras.DDD + ".ui.PlayerAskActivity")); // the class keeps DDD's name
        }

        m.playing = p;
        SharedPreferences.Editor now = m.getSharedPreferences("playing", Context.MODE_PRIVATE).edit().clear()
            .putString("now", p.toJson()).putString("url", url);
        if (m.kids) m.kidsScreen.counting(now, url, p.startMs());
        now.apply();
        // Before the launch, while we are on screen (a foreground service may only start then); stopped in result().
        boolean proxied = PlayProxy.owns(url);
        if (proxied) PlayService.start(m);
        try {
            try {
                m.startActivityForResult(i, PLAY);
            } catch (ActivityNotFoundException e) { // an older DDD hasn't it (no resolveActivity: no <queries>)
                if (i.getComponent() == null) throw e;
                m.startActivityForResult(i.setComponent(null), PLAY);
            }
        } catch (ActivityNotFoundException e) {
            if (proxied) PlayService.stop(m);
            m.playing = null;
            m.getSharedPreferences("playing", Context.MODE_PRIVATE).edit().clear().apply(); // nothing is playing
            Toast.makeText(m, "The player isn't installed.", Toast.LENGTH_LONG).show();
        }
    }

    // What DDD starts from its paused screen, with the moment filled in. It can be filled in, so it has to be mutable: it
    // names our own activity, which isn't exported, and an extra of its own (the film) beats a filled-in one; AskActivity
    // checks the address it is told against what is playing. Only DDD gets it.
    PendingIntent askIntent(String film) {
        return PendingIntent.getActivity(m, 0, new Intent(m, AskActivity.class).putExtra("film", film),
            PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
    }

    // DDD's answer: position and duration (ms), end_by "completion" or "user", and the address it stopped on (a
    // playlist: a later episode; the ones before it ended). Saved by the worker (stamped there: newest wins), where
    // Lampa picks it up; the worker also marks an episode watched when DDD goes on from it (/stream), in case DDD
    // never answers.
    void result(int request, int result, Intent data) {
        Timeline.Playing started = m.playing;
        boolean torrent = m.getSharedPreferences("playing", Context.MODE_PRIVATE).getBoolean("torrent", false);
        m.playing = null;
        if (request == PLAY) PlayService.stop(m);
        // Its answer carries the final position: the reports of Progress end with the playback (else its address
        // would stay good for any later broadcast that knew it)
        if (request == PLAY && m.kids) m.kidsScreen.ended(data);
        if (request == PLAY) m.getSharedPreferences("playing", Context.MODE_PRIVATE).edit().clear().apply();
        if (request != PLAY || started == null) return;
        if (result == Activity.RESULT_OK && data != null && answered(started, data) && torrent) nextTorrent(started, data);
        if (m.kids) m.kidsScreen.afterPlay(started.card());
    }

    // A torrent's episode watched to the end with nothing after it in DDD's list: the next aired episode's torrent page
    // at once (the owner's call, 2026-12-05; Lampa and the plugin go back to the list)
    private void nextTorrent(Timeline.Playing started, Intent data) {
        String at = data.getData() == null ? null : data.getData().toString();
        if (!started.lastAt(at)) return;
        Timeline.Playing p = started.at(at);
        String[] card = p.card().split("_"); // Timeline.card: "tv_37854"
        int[] n = card.length == 2 && card[1].matches("\\d+") ? Workerless.nextAired(Integer.parseInt(card[1]), p.season(), p.episode()) : null;
        if (n == null) return;
        if (playedCard != null && Timeline.card(playedCard).equals(p.card())) {
            openNext(playedFilm, playedCard, n);
            return;
        }
        nextCard = p.card(); // restarted behind DDD: the film page or source list comes back once its film is read again
        next = n;
    }

    // The film page restored (and its source list, if it was open): the next torrent episode on top, when one waits for it
    void nextAfterReopen(Film f, Home.Card c) {
        int[] n = next;
        if (n == null || !Timeline.card(c).equals(nextCard)) return;
        next = null;
        openNext(f, c, n);
    }

    private void openNext(Film f, Home.Card c, int[] n) {
        m.kept("online").edit().putString("balancer", OnlinePicker.TORBOX).apply(); // as WhereScreen's Torrents button
        m.sourcesScreen.showSources(f, c, n[0], n[1], null, false);
    }

    // Whether the episode DDD stopped on was watched to the end (DDD says so, or past 96 %)
    private boolean answered(Timeline.Playing started, Intent data) {
        String at = data.getData() == null ? null : data.getData().toString();
        Timeline.Playing p = started.at(at);
        for (Timeline.Episode e : started.before(at)) {
            m.marks.put(e.key(), new Timeline.Point(0, 0, 100));
            m.played.add(e.key());
            if (m.kids) m.kidsScreen.watched(e);
        }
        if (p != started) { // Continue goes on from the episode DDD stopped on, the same release
            SharedPreferences last = m.kept("last");
            Timeline.Last was = Timeline.Last.of(last.getString(p.card(), null));
            Timeline.Episode e = started.playlist().stream().filter(x -> x.key().equals(p.key())).findFirst().orElseThrow(java.util.NoSuchElementException::new);
            if (was != null) last.edit().putString(p.card(), new Timeline.Last(e.season(), e.episode(), was.hash(), -1,
                e.name()).save()).apply();
        }
        // The tracks and speed it played with, for the next time (startPlayer). No speed: DDD's default.
        SharedPreferences.Editor tracks = m.kept("tracks").edit();
        String audio = data.getStringExtra("audio_track"), sub = data.getStringExtra("subtitle_track");
        if (audio != null) tracks.putString(p.card() + " audio", audio);
        if (sub != null) tracks.putString(p.card() + " sub", sub);
        if (data.hasExtra("speed")) tracks.putFloat(p.card() + " speed", data.getFloatExtra("speed", 1f));
        else tracks.remove(p.card() + " speed");
        tracks.apply();
        // DDD puts Kotlin Longs (checked: 4030 s of The Dark Knight came back)
        // Ended: DDD says so, or (the official client's rule) it stopped past 96 % of the film
        long pos = data.getLongExtra("position", 0), dur = data.getLongExtra("duration", 0);
        Log.i(Main.TAG, "player answered " + pos + "/" + dur + " ms, end_by " + data.getStringExtra("end_by"));
        boolean ended = "completion".equals(data.getStringExtra("end_by")) || dur > 0 && pos * 100 >= dur * 96;
        long[] t = p.saved(pos, dur, ended);
        if (t == null) return ended;
        m.marks.put(p.key(), new Timeline.Point((int) t[0], (int) t[1], (int) t[2]));
        m.played.add(p.key());
        m.filmPage.remark(); // the episode's row under the sources
        if (m.kids) { // stays on the TV: no grade asked, nothing sent
            KidsScreen.save(m, p, t);
            return ended;
        }
        // a series' card with season 0 is one of its OVAs played as a film (WhereScreen's Torrents): the series isn't graded for it
        if (p.season() == 0 && p.card().startsWith("movie") && t[2] >= 90 && !m.cub.grades().containsKey(p.card()) && m.account() != null) {
            m.filmPage.askGradeFor = p.card();
            m.filmPage.askGrade();
        }
        String json = p.body(t, data.getStringExtra("end_by"));
        m.load(null, "timeline", () -> m.ask("/timeline", json.getBytes(StandardCharsets.UTF_8)).code(), code -> {
            if (code != 204) Log.w(Main.TAG, "timeline: HTTP " + code);
            m.loadMine(); // the film just played, in Continue browsing
        }, () -> { }); // ponytail: lost; keep it on the stick and send it later if this shows up
        return ended;
    }
}
