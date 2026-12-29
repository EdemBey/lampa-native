package local.lampanative;

import static local.lampanative.Net.*;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.List;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.json.JSONException;

/**
 * The source list of a film or an episode: the rows from /streams with their audio chips, TorBox's cached marks
 * and the language filter, and OK on a row (Playback takes it from there). SourceList is the level's tag that
 * the film page saves and restores.
 */
final class SourcesScreen extends Main.Part {
    SourcesScreen(Main m) {
        super(m);
    }

    // TorBox sources, biggest first, in the chosen audio languages: the first 6 (5 rows fit on the screen), then the
    // rest is asked for at once and built as focus nears it (addRows).
    // prefer: the release to focus (Continue: the one last played), null: the first. autoplay (Continue): when that
    // release has this episode too (a season's torrent), it plays at once, no OK.
    void showSources(Film f, Home.Card c, int season, int episode, String prefer, boolean autoplay) {
        // No chooser: the online list opens at once (Online Mod's page). The TorBox list stays when a release is
        // to be found again (Continue), and when the user last chose TorBox in the Balancer sheet.
        if (!Online.all().isEmpty() && prefer == null && !autoplay) {
            String last = m.kept("online").getString("balancer", "");
            // the balancers, unless TorBox (the user's own key, or magnets without one) was chosen
            if (!last.equals(OnlinePicker.TORBOX)) {
                new OnlinePicker(m).open(f, c, season, episode);
                return;
            }
        }
        long t = System.currentTimeMillis();
        String title = f.heading(season, episode);
        // The head: "Sources", what for and how many under it, the audio languages button under that (Up from the
        // first source)
        LinearLayout list = m.pushList("Sources");
        TextView head = (TextView) list.getChildAt(0);
        list.removeView(head);
        head.setPadding(0, 0, 0, 0);
        LinearLayout words = new LinearLayout(m);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(head);
        TextView sub = m.ux.text(title, 16, 0xff9a9a9a);
        sub.setPadding(0, m.dp(2), 0, 0);
        words.addView(sub);
        LinearLayout block = new LinearLayout(m);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(words);
        // the plugin's Filter and Sort buttons
        LinearLayout bar = new LinearLayout(m);
        TextView filter = m.ux.button("Filter", null);
        TextView sort = m.ux.button("Sort", null);
        TextView search = m.ux.button("Search", null);
        for (TextView b : new TextView[] {filter, sort, search}) {
            b.setTextSize(18);
            b.setMinHeight(m.dp(44));
            b.setPadding(m.dp(20), 0, m.dp(20), 0);
        }
        bar.addView(filter);
        bar.addView(sort, m.ux.spaced());
        bar.addView(search, m.ux.spaced());
        // the way back to the online balancers (OnlinePicker's Balancer sheet came here); an OVA's (Kitsu) list has none to go to
        if (!Online.all().isEmpty() && !f.imdb().startsWith("kitsu:")) {
            TextView balancer = m.ux.button("Balancer", v -> balancerSheet(f, c, season, episode));
            balancer.setTextSize(18);
            balancer.setMinHeight(m.dp(44));
            balancer.setPadding(m.dp(20), 0, m.dp(20), 0);
            bar.addView(balancer, m.ux.spaced());
        }
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-2, -2);
        row.topMargin = m.dp(12);
        block.addView(bar, row);
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-1, -2);
        under.bottomMargin = m.dp(18);
        list.addView(block, 0, under);
        TextView status = m.ux.text("Loading sources…", 16, 0xff9a9a9a);
        list.addView(status);
        // A fast Watch waits for the preload instead of asking TorBox twice.
        // ponytail: after a collection film and Back, it waits for that film's preload (≤ 0.8 s); key it by level
        // if that shows up
        Future<?> before = m.preload;
        m.preload = null;
        // all the languages, the Audio language filter picks among them
        SourceList req = new SourceList(f, c, season, episode, title, "", list, status, sub,
            filter, new ArrayDeque<>(), t, prefer, autoplay, new ArrayList<>(), new IdentityHashMap<>(), new String[1], new String[1]);
        filter.setOnClickListener(v -> filterSheet(req));
        sort.setOnClickListener(v -> sortSheet(req));
        search.setOnClickListener(v -> openSearch(req));
        Ui.levelOf(list).setTag(req); // onSaveInstanceState: the list to open again after process death
        loadSources(req, 0, before);
    }

    // The torrents list's Balancer sheet: the online balancers and the torrents (this list, checked); a balancer is
    // remembered and opens on the same episode in place of this list.
    private void balancerSheet(Film f, Home.Card c, int season, int episode) {
        LinearLayout list = m.ux.sheet("Balancer", null, () -> { });
        for (Online.Provider p : Online.all()) {
            list.addView(m.ux.sheetRow(OnlinePicker.label(p), null, Ui.check(false), r -> {
                m.closeOverlay();
                m.kept("online").edit().putString("balancer", OnlinePicker.label(p)).apply();
                m.popLevel(false);
                new OnlinePicker(m).show(f, c, season, episode, OnlinePicker.label(p), p);
            }));
        }
        list.addView(m.ux.sheetRow(OnlinePicker.TORBOX, null, Ui.check(true), r -> m.closeOverlay()));
    }

    // What the parsers are asked by on each film page ("" or none: Auto), chosen in the Search sheet; kept until the app closes
    private final Map<String, String> asked = new HashMap<>();

    private String asked(SourceList req) {
        return asked.getOrDefault(req.c().type() + req.c().id(), "");
    }

    // The Search sheet: Auto (IMDb, then the names) and a row per query the film has, each the text sent; ✓ on the chosen.
    // The Kinopoisk id is the one already known (KpId.cached): resolving it asks the network, and this runs on the UI thread.
    // A choice asks the parsers by it even when Settings has them off: the user asked for that search.
    // The Search button: the Kinopoisk id asked first when not known yet (off the UI thread, once a card), then the sheet
    private final java.util.Set<String> kpAsked = new java.util.HashSet<>();

    private void openSearch(SourceList req) {
        Home.Card c = req.c();
        if (KpId.cached(c.type(), c.id()) > 0 || !kpAsked.add(c.type() + c.id())) {
            searchSheet(req);
            return;
        }
        Film f = req.f();
        m.load(null, "kp id", () -> KpId.resolve(c.type(), c.id(), f.name(), f.original(), KpId.year(c.year()), f.imdb()),
            kp -> {
                if (kp == 0) kpAsked.remove(c.type() + c.id()); // the API may only be silent now
                searchSheet(req);
            }, () -> searchSheet(req));
    }

    // Auto with the parsers on, for a CIS title with a known Kinopoisk id or one with no IMDb id (its Kinopoisk id is asked for
    // here when not known yet: off the UI thread only): kp<id> first, the usual order after it ("?" in TorBoxDirect.streams)
    private String autoKp(SourceList req) {
        if (req.kp()[0] != null) return req.kp()[0];
        Home.Card c = req.c();
        Film f = req.f();
        if (!Prefs.flag(TorBoxDirect.PARSERS_KEY, false)) return "";
        int kp = KpId.cached(c.type(), c.id());
        if (kp == 0 && f.imdb().isEmpty()) kp = KpId.resolve(c.type(), c.id(), f.name(), f.original(), KpId.year(c.year()), "");
        boolean first = ParserQuery.autoOrder(f.imdb(), kp, KpId.cis(c.type(), c.id())).get(0).equals("kp");
        return req.kp()[0] = first ? "&pq=" + Url.enc("?kp" + kp) : "";
    }

    private void searchSheet(SourceList req) {
        Film f = req.f();
        String now = asked(req);
        List<ParserQuery.Option> offered = ParserQuery.offered(f.imdb(), KpId.cached(req.c().type(), req.c().id()), f.name(), f.original(), req.c().year());
        LinearLayout sheet = m.ux.sheet("Search the parsers by", null, null);
        boolean parsers = Prefs.flag(TorBoxDirect.PARSERS_KEY, false);
        sheet.addView(m.ux.sheetRow("Open parsers (MaxVol, Jacred)", "More releases with dates and voices, sometimes other titles of the same name",
            Ui.check(parsers), r -> {
                m.settings().edit().putBoolean(TorBoxDirect.PARSERS_KEY, !parsers).apply();
                ask(req, asked(req));
            }));
        boolean kpFirst = ParserQuery.autoOrder(f.imdb(), KpId.cached(req.c().type(), req.c().id()), KpId.cis(req.c().type(), req.c().id())).get(0).equals("kp");
        sheet.addView(m.ux.sheetRow("Auto", kpFirst ? "default: Kinopoisk first" : "default", Ui.check(now.isEmpty()), r -> ask(req, "")));
        boolean custom = !now.isEmpty();
        for (ParserQuery.Option o : offered) {
            custom &= !o.query().equals(now);
            String label = switch (o.kind()) {
                case "imdb" -> "IMDb";
                case "kp" -> Lang.t("Kinopoisk");
                default -> Lang.t("Title");
            };
            sheet.addView(m.ux.sheetRow(label + ": " + o.query(), null, Ui.check(o.query().equals(now)), r -> ask(req, o.query())));
        }
        sheet.addView(m.ux.sheetRow("Custom query…", custom ? now : null, Ui.check(custom), r -> {
            EditText input = new EditText(m);
            input.setSingleLine();
            input.setText(now);
            LinearLayout box = new LinearLayout(m);
            box.setPadding(m.dp(24), m.dp(8), m.dp(24), 0);
            box.addView(input, new LinearLayout.LayoutParams(-1, -2));
            new AlertDialog.Builder(m).setTitle(Lang.t("Custom query")).setView(box).setPositiveButton(Lang.t("OK"), (d, w) -> {
                String q = input.getText().toString().trim();
                if (!q.isEmpty()) ask(req, q);
            }).setNegativeButton(Lang.t("Cancel"), null).show();
        }));
        sheet.post(() -> sheet.getChildAt(0).requestFocus());
    }

    // The query chosen: the list is asked again (the Torrentio part comes from TorBoxDirect's kept one) and its count updates.
    private void ask(SourceList req, String query) {
        m.closeOverlay();
        if (m.pageTop != req.level()) return;
        String key = req.c().type() + req.c().id();
        if (query.isEmpty()) asked.remove(key);
        else asked.put(key, query);
        m.popLevel(false);
        showSources(req.f(), req.c(), req.season(), req.episode(), null, false);
    }

    // One source list being filled: what it lists, where, every row read so far (all), the rows not built yet, the ones
    // built (to keep focus on its release), the one focused unasked (auto), autoKp's answer (kp:
    // one for all its pages, or they are cut from different lists), and when Watch was pressed.
    record SourceList(Film f, Home.Card c, int season, int episode, String title, String langs, LinearLayout list,
                      TextView status, TextView sub, TextView filter, ArrayDeque<SourceFilter.Row> pending, long t,
                      String prefer, boolean autoplay, List<SourceFilter.Row> all, Map<View, Sources.Source> built, String[] auto, String[] kp) {
        View level() {
            return Ui.levelOf(list);
        }
    }

    // One page of the sources, off the UI thread.
    Sources.Page page(String imdb, int season, int episode, String langs, int from) throws IOException, JSONException {
        return page(imdb, season, episode, langs, from, 0);
    }

    // kitsu: the anime's Kitsu id, asked beside the IMDb id (0: none; kitsuOf)
    Sources.Page page(String imdb, int season, int episode, String langs, int from, int kitsu) throws IOException, JSONException {
        return Sources.parse(new String(read(TorBoxRows.withKitsu(Sources.url(imdb, season, episode, langs, from), kitsu)), StandardCharsets.UTF_8));
    }

    void loadSources(SourceList req, int from, Future<?> before) {
        String imdb = req.f().imdb();
        m.load(req.level(), "sources " + imdb, () -> {
            try {
                if (before != null) before.get();
            } catch (Exception e) {
                // the preload failed: asked again below
            }
            // a title with no IMDb id: the parsers by its name and year (TorBoxRows.withTitle)
            return Sources.parse(new String(read(TorBoxRows.withTitle(TorBoxRows.withKitsu(Sources.url(imdb, req.season(), req.episode(),
                req.langs(), from), kitsuOf(req.f(), req.c(), req.season())), imdb, req.c().name(), req.f().original(), req.c().year())
                + (asked(req).isEmpty() ? autoKp(req) : "&pq=" + Url.enc(asked(req)))), StandardCharsets.UTF_8));
        }, p -> { // alive: not left
            for (Sources.Source s : p.streams()) { // each release once in all the pages: it plays once
                if (req.autoplay() && s.hash().equals(req.prefer())) {
                    m.playback.play(req.f(), req.c(), req.season(), req.episode(), s.hash(), s.fileIdx(), s.title(),
                        req.level());
                }
            }
            for (Sources.Source x : p.streams()) req.all().add(SourceFilter.row(x));
            render(req, from == 0);
            Log.i(Main.TAG, "sources " + (System.currentTimeMillis() - req.t()) + " ms after Watch");
            if (p.next() > 0) loadSources(req, p.next(), null);
        }, () -> {
            if (req.status().getParent() == null) req.list().addView(req.status()); // under the first 6
            req.status().setText(Lang.t(from > 0 ? "The rest of the sources didn't load. Press Back and try again."
                : "Can't load the sources. Press Back and try again."));
        });
    }

    // An anime's Kitsu id for this season (the owner's call, 2026-12-07: Torrentio files many anime under Kitsu only): a series'
    // season by YummyAnime's TV part in its place (TorBoxRows.malFor), a film by its YummyAnime page; 0: not an anime or none.
    // An OVA's list (its "IMDb id" is Kitsu's already) asks nothing more. Off the UI thread.
    private int kitsuOf(Film f, Home.Card c, int season) {
        if (f.imdb().startsWith("kitsu:")) return 0;
        String mal = "";
        if (season > 0) {
            Workerless.Show show = Workerless.SHOWS.get(c.id());
            WatchPlace.Alt alt = show != null && show.anime() ? WatchAlt.alt(c, f) : null;
            Map<Integer, Integer> counts = new java.util.HashMap<>();
            for (Film.Season s : f.episodes()) counts.put(s.number(), s.episodes());
            if (alt != null) mal = TorBoxRows.malFor(alt.y, alt.ys, counts, season);
        } else {
            YaniOrder.Data y = m.filmPage.yanis.get(Timeline.card(c));
            if (y != null && !y.shikimori().isEmpty()) mal = y.shikimori().get(0);
        }
        return TorBoxDirect.kitsu(mal);
    }

    SharedPreferences saved() {
        return m.kept("torbox");
    }

    // The plugin's Store: torbox_filters_v2 (JSON) and torbox_sort_method, kept between titles.
    Map<String, String> filters() {
        return SourceFilter.load(saved().getString("torbox_filters_v2", ""));
    }

    String sorting() {
        return saved().getString("torbox_sort_method", SourceFilter.DEFAULT_SORT);
    }

    // The list as the plugin draws it (draw ~3618): all rows read so far, filtered and sorted; rows built as focus nears
    // them. first: the head's focus goes to the release asked for (Continue) or the first row; later (a page, a choice)
    // to the row that had it if it is still there, else the first.
    void render(SourceList req, boolean first) {
        LinearLayout list = req.list();
        Sources.Source had = null;
        for (View v = list.findFocus(); v != null && v != list; v = v.getParent() instanceof View p ? p : null) {
            if (req.built().containsKey(v)) had = req.built().get(v);
        }
        if (list.getChildCount() > 1) list.removeViews(1, list.getChildCount() - 1);
        req.built().clear();
        List<SourceFilter.Row> rows = SourceFilter.apply(req.all(), filters(), sorting());
        if (rows.size() > MAX_DRAW) rows = rows.subList(0, MAX_DRAW); // the plugin's MAX_DRAW_ITEMS, cut after the sort
        List<Sources.Source> shown = new ArrayList<>();
        for (SourceFilter.Row r : rows) shown.add(r.s());
        String sort = SourceFilter.SORTS.stream().filter(x -> x.key().equals(sorting())).findFirst().orElse(SourceFilter.SORTS.get(0)).title();
        req.sub().setText(req.title() + " · " + (shown.size() == req.all().size() ? Lang.f("{n} found", "n", String.valueOf(shown.size()))
            : Lang.f("{n} of {total}", "n", String.valueOf(shown.size()), "total", String.valueOf(req.all().size()))) + " · " + Lang.t(sort));
        req.pending().clear();
        req.pending().addAll(rows);
        Supplier<View> next = () -> req.pending().isEmpty() ? null : sourceRow(req.pending().poll(), req);
        if (shown.isEmpty()) list.addView(m.ux.text(req.all().isEmpty() ? "No torrents found" : "No results for the selected filters", 16, 0xff9a9a9a));
        // a row the user has not moved off (the one this list focused itself) is no choice: the new order's first gets it
        String keep = first ? req.prefer() : had == null || had.hash().equals(req.auto()[0]) ? null : had.hash();
        int at = Sources.focus(shown, keep);
        req.auto()[0] = shown.isEmpty() ? null : shown.get(at).hash();
        m.ux.addRows(list, next, Math.max(shown.size() > 6 ? 6 : shown.size(), at + 1));
        View target = shown.isEmpty() ? req.filter() : list.getChildAt(1 + at);
        target.requestFocus();
    }

    // The plugin's Filter menu (buildFilter ~3777): a row per filter with its choice under it, then Reset and Refresh.
    // Its "Refine search" is left out: it searches the trackers again by another title, and Torrentio is asked by IMDb id.
    void filterSheet(SourceList req) {
        LinearLayout sheet = m.ux.sheet("Filter", null, null);
        Map<String, String> now = filters();
        for (Map.Entry<String, String> k : SourceFilter.KEYS.entrySet()) {
            String v = now.get(k.getKey());
            sheet.addView(m.ux.sheetRow(k.getValue(), v.equals("all") ? "All" : v.toUpperCase(Locale.ROOT), null,
                r -> valueSheet(req, k.getKey(), k.getValue())));
        }
        sheet.addView(m.ux.sheetRow("Reset filters", null, null, r -> {
            saved().edit().putString("torbox_filters_v2", SourceFilter.save(SourceFilter.defaults())).apply();
            changed(req);
        }));
        sheet.addView(m.ux.sheetRow("Refresh list", null, null, r -> {
            m.closeOverlay();
            if (m.pageTop != req.level()) return;
            m.popLevel(false); // no backdrop: the new list goes straight on top
            showSources(req.f(), req.c(), req.season(), req.episode(), null, false);
        }));
        sheet.post(() -> sheet.getChildAt(0).requestFocus());
    }

    // One filter's values: All, then the ones the list has (buildOne ~3778), ✓ on the chosen.
    void valueSheet(SourceList req, String key, String title) {
        LinearLayout sheet = m.ux.sheet(title, null, () -> { });
        String now = filters().get(key);
        List<String> values = new ArrayList<>(List.of("all"));
        values.addAll(SourceFilter.values(req.all(), key));
        for (String v : values) {
            sheet.addView(m.ux.sheetRow(v.equals("all") ? "All" : v.toUpperCase(Locale.ROOT), null, Ui.check(v.equals(now)), r -> {
                Map<String, String> f = filters();
                f.put(key, v);
                saved().edit().putString("torbox_filters_v2", SourceFilter.save(f)).apply();
                changed(req);
            }));
        }
        m.overlayBack = () -> filterSheet(req);
        sheet.post(() -> sheet.getChildAt(Math.max(0, values.indexOf(now))).requestFocus());
    }

    // The plugin's Sort menu: its four variants, ✓ on the chosen.
    void sortSheet(SourceList req) {
        LinearLayout sheet = m.ux.sheet("Sort", null, null);
        for (SourceFilter.Sort s : SourceFilter.SORTS) {
            sheet.addView(m.ux.sheetRow(s.title(), null, Ui.check(s.key().equals(sorting())), r -> {
                saved().edit().putString("torbox_sort_method", s.key()).apply();
                changed(req);
            }));
        }
        sheet.post(() -> sheet.getChildAt(SourceFilter.SORTS.indexOf(SourceFilter.SORTS.stream()
            .filter(x -> x.key().equals(sorting())).findFirst().orElse(SourceFilter.SORTS.get(0)))).requestFocus());
    }

    // A choice made: the sheet closes, the list is built again and the first row has focus (the plugin: last_hash = null).
    private void changed(SourceList req) {
        m.closeOverlay();
        if (m.pageTop != req.level()) return;
        render(req, true);
    }

    // The plugin's torrent item (torbox-lampa-plugin.js ~4893): "⚡ title", "[quality] size | seeders / peers", "tracker |
    // pack", and the tech bar of tags (buildTechBar ~2220). Torrentio gives no peers: the plugin shows 0.
    static final int MAX_DRAW = 300;

    View sourceRow(SourceFilter.Row row, SourceList req) {
        Sources.Source s = row.s();
        SourceFilter.Facts f = row.f();
        SpannableStringBuilder icon = new SpannableStringBuilder(s.cached() == 1 ? Sources.BOLT : "\u2601\uFE0E"); // ☁ not cached
        icon.setSpan(s.cached() == 1 ? new Ui.Tint(Home.GREEN, 0xff0a7d3e) : new Ui.Tint(0xff8a8a8a, 0xff4a4a4a), 0,
            icon.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        icon.append(' ').append(s.title());
        SpannableStringBuilder info = new SpannableStringBuilder("[" + f.quality() + "] " + Sources.size(s.size()) + " | ");
        int at = info.length();
        info.append("\u25CF ").append(String.valueOf(s.seeders())); // 🟢 (the plugin's), as a plain dot: no emoji font on the stick
        info.setSpan(new Ui.Tint(Home.GREEN, 0xff0a7d3e), at, info.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        info.append(" / ");
        at = info.length();
        info.append("\u25CF ").append(String.valueOf(f.peers()));
        info.setSpan(new Ui.Tint(Home.RED, 0xffc0392b), at, info.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        LinearLayout r = m.ux.row(icon, info, null, v -> m.playback.play(req.f(), req.c(), req.season(), req.episode(),
            s.hash(), s.fileIdx(), s.title(), req.level()));
        req.built().put(r, s);
        boolean pack = s.release() != null ? s.release().tags().pack() : ReleaseTags.isPack(s.tagged());
        TextView meta = m.ux.text((pack ? "\uD83D\uDCE6 " + Lang.t("season pack") + " | " : "") + Lang.t("Trackers") + ": "
            + (f.trackers().isEmpty() ? Lang.t("n/a") : f.trackers().get(0)) + " | " + Lang.t("Added") + ": " + SourceFilter.age(f.age(), System.currentTimeMillis()),
            14, 0xff8a8a8a);
        meta.setSingleLine();
        meta.setEllipsize(TextUtils.TruncateAt.END);
        meta.setPadding(0, m.dp(2), 0, 0);
        r.addView(meta);
        SpannableStringBuilder bar = techBar(f.tags());
        if (bar.length() > 0) {
            TextView t = m.ux.text(bar, 13, Color.WHITE);
            t.setDuplicateParentStateEnabled(true); // the chips follow the row's focus
            t.setPadding(0, m.dp(8), 0, 0);
            t.setLineSpacing(m.dp(4), 1);
            r.addView(t);
        }
        return r;
    }

    // Tag colors: the plugin's CSS (~5066): background, text, and the background on a focused (white) row.
    private static final int WHITE = 0xffffffff, DARK = 0xff111111;

    // The plugin's buildTechBar: video (resolution, Dolby Vision/HDR, codec, source), 🔊 audio, 💬 subtitles.
    SpannableStringBuilder techBar(ReleaseTags.Tags t) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        Ui u = m.ux;
        if (!t.res().isEmpty()) u.chip(b, t.res(), 0xff2563eb, WHITE, 0);
        for (String h : t.hdr()) { // the plugin's gradients: their first color
            if (h.equals("DV")) u.chip(b, "Dolby Vision", 0xff4b0082, WHITE, 0);
            else u.chip(b, h, 0xfff59e0b, 0xff1a1a1a, 0);
        }
        if (!t.codec().isEmpty()) u.chip(b, t.codec() + (t.bit10() ? " 10bit" : ""), 0xff16a34a, WHITE, 0);
        if (!t.source().isEmpty()) {
            if (t.source().equals("CAM")) u.chip(b, "CAM", 0xffdc2626, WHITE, 0);
            else u.chip(b, t.source(), 0x29ffffff, WHITE, 0x40000000);
        }
        SpannableStringBuilder audio = new SpannableStringBuilder(), subs = new SpannableStringBuilder();
        for (String l : t.audio()) u.chip(audio, langLabel(l), 0xfff8fafc, DARK, 0, 0x59000000); // focus: box-shadow 0 0 0 1px rgba(0,0,0,.35)
        for (String v : t.voice()) u.chip(audio, Lang.t(v), 0xffdb2777, WHITE, 0);
        for (String x : t.sound()) u.chip(audio, x, 0xffea580c, WHITE, 0);
        for (String l : t.subs()) u.chip(subs, langLabel(l), 0xff0d9488, WHITE, 0);
        if (audio.length() > 0) b.append("\uD83D\uDD0A\uFE0E ").append(audio).append(" ");
        if (subs.length() > 0) b.append("\uD83D\uDCAC\uFE0E ").append(subs).append(" ");
        if (!t.studios().isEmpty()) { // the plugin's .torbox-tags__studios: three names, then "+n"
            String names = String.join(", ", t.studios().subList(0, Math.min(3, t.studios().size()))) + (t.studios().size() > 3 ? " +" + (t.studios().size() - 3) : "");
            b.append("\uD83C\uDF99\uFE0E ");
            int from = b.length();
            b.append(names);
            b.setSpan(new Ui.Tint(0xffd8d8d8, 0xff4a4a4a), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    // The plugin's langLabel (~2222): UK shows as UA.
    static String langLabel(String l) {
        return switch (l) {
            case "UK" -> "UA";
            case "JA" -> "JP";
            case "KO" -> "KR";
            case "ZH" -> "CN";
            default -> l;
        };
    }
}
