package local.lampanative;

import static local.lampanative.Net.*;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.PrimitiveIterator;
import java.util.function.Supplier;
import java.util.stream.IntStream;

// Watch on a series: the reference's "Choose player" screen. On the left the film: poster, year and country, score, age
// chip, title, genres, description. On the right a season card (OK lists the seasons, Left and Right switch them) and
// the season's episodes: a still with its number, the name and runtime, a thin bar of how far in, "★ 7.9 • 1 November".
// Opens on the episode to go on with (to; null: the first).
final class Episodes extends Main.Part {
    final Film f;
    final Home.Card c;
    final int[] to;
    final LinearLayout episodes = m.ux.vertical(); // the season card, then the episodes
    final ScrollView right = new ScrollView(m);
    final CardUi cardUi = new CardUi(m);
    LinearLayout header; // the season card
    TextView all; // "All sources": the sources page, from the season's first episode not watched
    TextView seasonName, seasonMeta, seasonPlot;
    View level;
    Film.Season shown;
    List<YaniOrder.Line> shownOvas; // non-null when showing the OVA list instead of a TMDB season (shown == null)
    // a season TMDB numbers on from the earlier ones: how far (One Piece S2: 61), by season number
    private final java.util.Map<Integer, Integer> runsOn = new java.util.concurrent.ConcurrentHashMap<>();
    Film.SeasonDetail detail; // the shown season's rating, date, description and episodes (names, runtimes, stills), once in
    final List<ImageView> stills = new ArrayList<>(); // the poster and the rows' (the picture window's of this level)
    Supplier<View> next; // its episodes' rows not built yet
    int zero; // 1: the shown season has an episode 0 row (an OVA Kodik or Alloha keep there), above episode 1

    Episodes(Main m, Film f, Home.Card c, int[] to) {
        super(m);
        this.f = f;
        this.c = c;
        this.to = to;
    }

    void show() {
        LinearLayout screen = new LinearLayout(m);
        level = screen;
        screen.setPadding(m.dp(24), m.hero.headH() + m.dp(8), m.dp(24), 0); // under the head bar
        screen.addView(info(), new LinearLayout.LayoutParams(m.dp(280), -1));
        right.setSmoothScrollingEnabled(false);
        right.setVerticalScrollBarEnabled(false);
        right.setClipToPadding(false);
        right.addView(episodes);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -1, 1);
        rp.setMarginStart(m.dp(24));
        screen.addView(right, rp);
        header = seasonCard();
        all = allSources();
        Film.Season first = f.episodes().get(0);
        for (Film.Season s : f.episodes()) if (to != null && to[0] == s.number()) first = s;
        m.pushLevel(screen, "", stills, false);
        m.hero.head(screen, "Choose player");
        episodesOf(first);
        Supplier<View> built = next;
        // the episode to go on with, when its season is the one shown (a season that isn't there: the first row)
        int start = EpisodePlan.firstFocus(to, shown.number());
        screen.post(() -> focus(start, built));
    }

    // The left column: the film as the card showed it.
    private View info() {
        Film.Extra x = m.filmPage.extras.getOrDefault(Timeline.card(c), Film.Extra.EMPTY);
        LinearLayout col = new LinearLayout(m);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(m);
        // always added: episodesOf() keeps stills[0] as the poster
        ImageView poster = m.pix.picture(TmdbGuard.has(c.poster()) ? Main.POSTER + c.poster() : null, stills, 8 * m.dp);
        if (poster instanceof Posters.Pic pic) pic.shaded = true;
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(m.dp(80), m.dp(120));
        pp.setMarginEnd(m.dp(14));
        top.addView(poster, pp);
        LinearLayout facts = new LinearLayout(m);
        facts.setOrientation(LinearLayout.VERTICAL);
        facts.addView(m.ux.text(x.head().isEmpty() ? c.year() : x.head().replace(", ", " - "), 14, 0xffffffff));
        String score = f.scores().isEmpty() ? Home.voteText(c.score()) : f.scores().get(0).text();
        if (!score.isEmpty()) {
            TextView s = m.ux.text("★ " + score, 20, Color.WHITE);
            s.setTypeface(Typeface.DEFAULT_BOLD);
            s.setPadding(0, m.dp(8), 0, m.dp(6));
            facts.addView(s);
        }
        if (!x.cert().isEmpty()) facts.addView(cardUi.tag(x.cert()), Ui.wrap());
        top.addView(facts, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(top);
        TextView name = m.ux.text(f.name(), 30, Color.WHITE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setMaxLines(3);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(0, m.dp(26), 0, m.dp(8));
        col.addView(name);
        String genres = Film.pipeGenres(f.line()).replace(" | ", ", ");
        if (!genres.isEmpty()) col.addView(m.ux.text(genres, 13, 0xffdddddd));
        TextView plot = m.ux.text(f.overview(), 15, 0xccffffff);
        plot.setLineSpacing(0, 1.3f);
        plot.setMaxLines(7);
        plot.setEllipsize(TextUtils.TruncateAt.END);
        plot.setPadding(0, m.dp(18), 0, 0);
        col.addView(plot);
        return col;
    }

    // The season card: name, "Rating • date of release • Episodes", the season's description.
    private LinearLayout seasonCard() {
        LinearLayout h = new LinearLayout(m);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setFocusable(true);
        h.setBackground(cardUi.ringed(14 * m.dp, 0x14ffffff, 0x24ffffff));
        h.setPadding(m.dp(20), m.dp(16), m.dp(20), m.dp(16));
        seasonName = m.ux.text("", 22, Color.WHITE);
        seasonMeta = m.ux.text("", 13, 0xb3ffffff);
        seasonMeta.setPadding(0, m.dp(6), 0, 0);
        seasonPlot = m.ux.text("", 14, 0xe6ffffff);
        seasonPlot.setLineSpacing(0, 1.25f);
        seasonPlot.setPadding(0, m.dp(10), 0, 0);
        seasonPlot.setMaxLines(4);
        seasonPlot.setEllipsize(TextUtils.TruncateAt.END);
        h.addView(seasonName);
        h.addView(seasonMeta);
        h.addView(seasonPlot);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(m.dp(4), m.dp(4), m.dp(4), m.dp(12));
        h.setLayoutParams(lp);
        h.setTag((Runnable) () -> { // now, and again by remark(): /season came, or the marks
            if (shown == null) {
                seasonName.setText("OVA");
                seasonMeta.setText(shownOvas == null ? "" : Lang.t("Episodes: ") + shownOvas.size());
                seasonPlot.setText("");
                seasonPlot.setVisibility(View.GONE);
                return;
            }
            seasonName.setText(Lang.t("Season ") + shown.number());
            List<String> meta = new ArrayList<>();
            if (detail != null && detail.vote() > 0) meta.add(Lang.t("Rating: ") + Home.voteText(detail.vote()));
            String date = detail == null ? "" : Film.humanShortDate(detail.airDate(), LocalDate.now());
            if (!date.isEmpty()) meta.add(Lang.t("date of release: ") + date);
            meta.add(Lang.t("Episodes: ") + shown.episodes());
            String done = line(shown), more = done.contains(" · ") ? done.substring(done.indexOf(" · ")) : "";
            seasonMeta.setText(String.join(" • ", meta) + more); // " · 3 watched · watching E4"
            seasonPlot.setText(detail == null ? "" : detail.overview());
            seasonPlot.setVisibility(seasonPlot.length() == 0 ? View.GONE : View.VISIBLE);
        });
        h.setOnClickListener(v -> seasonsSheet());
        h.setOnKeyListener((v, key, e) -> { // Left and Right: the season before and after (OVA sits after the last season)
            int step = key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
            if (step == 0) return false;
            if (e.getRepeatCount() > 0) return true; // a held key would ask for a season per repeat
            if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (shown == null) {
                if (step == -1 && !f.episodes().isEmpty()) {
                    episodesOf(f.episodes().get(f.episodes().size() - 1));
                    header.requestFocus();
                }
                return true;
            }
            int i = f.episodes().indexOf(shown) + step;
            if (i >= 0 && i < f.episodes().size()) {
                episodesOf(f.episodes().get(i));
                header.requestFocus(); // the card was taken out and put back
            } else if (i == f.episodes().size()) {
                YaniOrder.Data y = m.filmPage.yanis.get(Timeline.card(c));
                List<YaniOrder.Line> ovas = y == null ? List.of() : YaniOrder.ovas(y.order(), c.id());
                if (!ovas.isEmpty()) {
                    ovasOf(y, ovas);
                    header.requestFocus();
                }
            }
            return true;
        });
        return h;
    }

    // The wide button under the season card (the reference's, between it and the rows).
    private TextView allSources() {
        TextView b = m.ux.text("All sources", 22, Color.WHITE);
        b.setFocusable(true);
        b.setBackground(cardUi.ringed(14 * m.dp, 0x14ffffff, 0x24ffffff));
        b.setPadding(m.dp(20), m.dp(16), m.dp(20), m.dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(m.dp(4), 0, m.dp(4), m.dp(12));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> {
            Online.part(null);
            Online.only(null);
            int e = EpisodePlan.allSourcesEpisode(shown.episodes(), x -> Timeline.state(m.marks.get(Timeline.key(f, shown.number(), x))));
            // the last source picked, the torrents too (their list has a Balancer button back): the owner's call (2026-12-07);
            // online_mod.js allSources (~23240) opens Online Mod alone
            m.sourcesScreen.showSources(f, c, shown.number(), e, null, false);
        });
        return b;
    }

    // OK on the season card: every season with what of it is watched.
    private void seasonsSheet() {
        LinearLayout list = m.ux.sheet("Seasons", f.name(), null);
        for (Film.Season s : f.episodes()) {
            list.addView(m.ux.sheetRow(Lang.t("Season ") + s.number(), line(s), Ui.check(s == shown), r -> {
                m.closeOverlay();
                episodesOf(s);
                header.requestFocus();
            }));
        }
        YaniOrder.Data y = m.filmPage.yanis.get(Timeline.card(c));
        List<YaniOrder.Line> ovas = y == null ? List.of() : YaniOrder.ovas(y.order(), c.id());
        if (!ovas.isEmpty()) {
            list.addView(m.ux.sheetRow("OVA", String.valueOf(ovas.size()), Ui.check(shown == null), r -> {
                m.closeOverlay();
                ovasOf(y, ovas);
                header.requestFocus();
            }));
        }
    }

    private String line(Film.Season s) {
        return Timeline.seasonLine(s.episodes(), e -> m.marks.get(Timeline.key(f, s.number(), e)));
    }

    // A season's episodes on the right: 10 rows (the ~5 the screen shows and what follows), the rest as focus nears them.
    void episodesOf(Film.Season s) {
        if (s == shown) return;
        shown = s;
        shownOvas = null;
        m.pix.trim(stills.subList(1, stills.size()), true); // the poster stays
        while (stills.size() > 1) stills.remove(stills.size() - 1);
        detail = null;
        episodes.removeAllViews();
        episodes.addView(header);
        episodes.addView(all);
        zero = 0;
        FilmPage.remarkView(header);
        right.scrollTo(0, 0);
        // names, runtimes, stills: "Episode 5" rows until then (or for good, offline). TMDB's own season.
        m.load(level, "season " + c.id() + "/" + s.number(), () -> tmdbSeason(s.number()), got -> {
            if (shown != s) return;
            // a season TMDB numbers on (One Piece S2 = 62..): counted from 1, TMDB's number kept to show beside it
            Film.SeasonDetail one = Film.fromOne(got);
            if (one != got) runsOn.put(s.number(), got.episodes().stream().mapToInt(Film.Episode::number).min().orElse(1) - 1);
            detail = one;
            FilmPage.remarkView(header);
            FilmPage.remarkView(episodes);
            m.pix.updateWindow();
        }, () -> { });
        Workerless.Show show = Workerless.SHOWS.get(c.id());
        if (show != null && show.anime() && WatchAlt.altKept(c) == null) { // TMDB's numbers beside ours (runOn) need the card's alt
            m.load(level, "alt " + c.id(), () -> WatchAlt.alt(c, f), a -> {
                if (shown == s) FilmPage.remarkView(episodes);
            }, () -> { });
        }
        zeroOf(s);
        PrimitiveIterator.OfInt e = IntStream.rangeClosed(1, s.episodes()).iterator();
        next = () -> e.hasNext() ? episodeRow(s, e.nextInt()) : null;
        m.ux.addRows(episodes, next, 10);
    }

    // The show's OVAs (from YummyAnime's viewing order) shown like a season: same card header, same episode-row list with each OVA's picture.
    void ovasOf(YaniOrder.Data y, List<YaniOrder.Line> ovas) {
        if (shown == null && shownOvas != null) return;
        shown = null;
        shownOvas = ovas;
        m.pix.trim(stills.subList(1, stills.size()), true); // the poster stays
        while (stills.size() > 1) stills.remove(stills.size() - 1);
        detail = null;
        zero = 0;
        episodes.removeAllViews();
        episodes.addView(header);
        FilmPage.remarkView(header);
        right.scrollTo(0, 0);
        int[] at = {0};
        next = () -> at[0] < ovas.size() ? ovaRow(y, ovas.get(at[0]), ++at[0]) : null;
        m.ux.addRows(episodes, next, 10);
        episodes.post(m.pix::updateWindow);
    }

    // One OVA row, shaped like episodeRow: its YummyAnime picture with its number, the title, bar, rating/year/type.
    private LinearLayout ovaRow(YaniOrder.Data y, YaniOrder.Line line, int index) {
        YaniOrder.Entry e = line.card();
        LinearLayout r = new LinearLayout(m);
        r.setFocusable(true);
        r.setBackground(cardUi.ringed(14 * m.dp, 0, 0));
        r.setPadding(m.dp(4), m.dp(4), m.dp(4), m.dp(4));
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.setMargins(m.dp(4), 0, m.dp(4), m.dp(6));
        r.setLayoutParams(rl);
        r.setOnClickListener(v -> m.filmPage.yani.ova(level, f, c, y, e));
        FrameLayout frame = new FrameLayout(m);
        String pic = !e.poster.isEmpty() ? e.poster
            : e.tmdb != null && TmdbGuard.has(e.tmdb.poster()) ? Main.POSTER + e.tmdb.poster() : null;
        Posters.Pic still = (Posters.Pic) m.pix.picture(pic, stills, 10 * m.dp);
        still.shaded = true;
        frame.addView(still, -1, -1);
        TextView num = m.ux.text(String.format(java.util.Locale.ROOT, "%02d", index), 28, Color.WHITE);
        num.setShadowLayer(m.dp(4), 0, m.dp(1), 0xcc000000);
        frame.addView(num, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        r.addView(frame, m.dp(160), m.dp(90));
        LinearLayout lines = new LinearLayout(m);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setPadding(m.dp(16), 0, m.dp(12), 0);
        TextView name = m.ux.text(YaniOrder.shortTitle(e.item.title(), f.name()), 20, Color.WHITE);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        lines.addView(name);
        LinearLayout bar = new LinearLayout(m);
        bar.setBackground(m.ux.shape(m.dp(2), 0x2effffff, 0));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, m.dp(3));
        bp.setMargins(0, m.dp(10), 0, m.dp(10));
        lines.addView(bar, bp);
        TextView meta = m.ux.text(YaniOrder.ovaMeta(e), 14, 0xe6ffffff);
        meta.setSingleLine();
        meta.setEllipsize(TextUtils.TruncateAt.END);
        lines.addView(meta);
        r.addView(lines, new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    // A season's episode 0 (online_mod.js's Kodik and Alloha pages list it as the season's first episode, often an OVA): its row goes
    // above episode 1 when either source has rows for it. Any series, not anime alone as in the reference (the owner's call, 2026-12-28).
    private void zeroOf(Film.Season s) {
        // a plugin among them: not on the pool's threads
        Online.Provider plugin = Online.of(s.number(), 0).stream().filter(p -> p instanceof PluginSource).findFirst().orElse(null);
        m.load(plugin, level, "zero " + c.id() + "/" + s.number(), () -> {
            for (Online.Provider p : Online.of(s.number(), 0)) if (!p.find(f, c, s.number(), 0).isEmpty()) return Boolean.TRUE;
            return Boolean.FALSE;
        }, has -> {
            if (!has || shown != s || zero == 1) return;
            zero = 1;
            episodes.addView(episodeRow(s, 0), 2); // after the season card and "All sources"
        }, () -> { });
    }

    // TMDB's season n, as Lampa's Api gives it: for a series it split by air dates (Workerless.card) a part of season 1
    // (TMDB has no season n, or its season 1 has more episodes than the page's).
    private Film.SeasonDetail tmdbSeason(int n) throws Exception {
        Film.SeasonDetail got = null;
        try {
            got = Film.parseTmdbSeason(new String(read(Film.tmdbSeasonUrl(c, n, null)), StandardCharsets.UTF_8));
        } catch (Status e) {
            if (e.code != 404 || n == 1) throw e;
        }
        if (got != null && n != 1) return got; // counted from 1 where it lands (show)
        Film.SeasonDetail one = got != null ? got
            : Film.parseTmdbSeason(new String(read(Film.tmdbSeasonUrl(c, 1, null)), StandardCharsets.UTF_8));
        Film.SeasonDetail part = one.episodes().size() > f.episodes().get(0).episodes() ? Film.lampaPart(one, n) : null;
        if (part != null) return part;
        if (got == null) throw new Status(404);
        return got;
    }

    // The season's TMDB numbering from the card's Absolute runs, once loaded ; null: none.
    private Integer runOn(int season) {
        return runOn(c, f, season);
    }

    static Integer runOn(Home.Card c, Film f, int season) {
        WatchPlace.Alt alt = WatchAlt.altKept(c);
        if (alt == null || alt.a == null) return null;
        java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
        for (Film.Season x : f.episodes()) counts.put(x.number(), x.episodes());
        int first = WatchPlace.runOn(alt.a, season, counts);
        return first > 1 ? first - 1 : null;
    }

    // An episode's row: its still with the number, the name and the runtime, a thin bar, "★ 7.9 • 1 November".
    private LinearLayout episodeRow(Film.Season s, int episode) {
        LinearLayout r = new LinearLayout(m);
        r.setFocusable(true);
        r.setBackground(cardUi.ringed(14 * m.dp, 0, 0));
        r.setPadding(m.dp(4), m.dp(4), m.dp(4), m.dp(4));
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.setMargins(m.dp(4), 0, m.dp(4), m.dp(6));
        r.setLayoutParams(rl);
        r.setOnClickListener(v -> m.withSources(() -> {
            Online.part(null);
            Online.only(null);
            if (Online.all().isEmpty()) {
                m.sourcesScreen.showSources(f, c, s.number(), episode, null, false);
                return;
            }
            // every source asked at once, as the reference's "Where to watch"
            Film.Episode a = detail == null ? null : detail.episodes().stream().filter(x -> x.number() == episode).findFirst().orElse(null);
            new WhereScreen(m).show(f, c, s.number(), episode, a);
        }));
        r.setOnLongClickListener(v -> { // OK held: watched or not, by hand (the owner's ask, 2026-12-29)
            Timeline.Point p = m.marks.get(Timeline.key(f, s.number(), episode));
            LinearLayout list = m.ux.sheet(Lang.t("Episode ") + episode, Lang.t("Season ") + s.number(), null);
            List<int[]> one = List.of(new int[] {s.number(), episode}), past = Timeline.before(f.episodes(), s.number(), episode);
            if (Timeline.state(p) != Timeline.State.WATCHED) list.addView(markRow("Mark as watched", one, true));
            if (begun(p)) list.addView(markRow("Mark as unwatched", one, false));
            // only the ones it changes: a played episode keeps its day and length
            List<int[]> toWatch = new ArrayList<>(), toForget = new ArrayList<>();
            for (int[] e : past) {
                if (Timeline.state(point(e)) != Timeline.State.WATCHED) toWatch.add(e);
                if (begun(point(e))) toForget.add(e);
            }
            // this one with them when watched: the last watched still, so Continue goes on after it
            if (!toWatch.isEmpty() && Timeline.state(p) == Timeline.State.WATCHED) toWatch.addAll(one);
            if (!toWatch.isEmpty()) list.addView(markRow("Mark previous as watched", toWatch, true));
            if (!toForget.isEmpty()) list.addView(markRow("Mark previous as unwatched", toForget, false));
            return true;
        });
        FrameLayout frame = new FrameLayout(m);
        Posters.Pic still = (Posters.Pic) m.pix.picture(null, stills, 10 * m.dp);
        still.shaded = true;
        frame.addView(still, -1, -1);
        TextView num = m.ux.text(String.format(java.util.Locale.ROOT, "%02d", episode), 28, Color.WHITE);
        num.setShadowLayer(m.dp(4), 0, m.dp(1), 0xcc000000);
        frame.addView(num, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        TextView played = m.ux.text("▶", 11, Color.WHITE); // watched: the reference's play-circle on the still
        played.setGravity(Gravity.CENTER);
        played.setBackground(m.ux.shape(m.dp(11), 0x66000000, 0xccffffff));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(m.dp(22), m.dp(22), Gravity.BOTTOM | Gravity.START);
        pl.setMargins(m.dp(6), 0, 0, m.dp(6));
        frame.addView(played, pl);
        r.addView(frame, m.dp(160), m.dp(90));
        LinearLayout lines = new LinearLayout(m);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setPadding(m.dp(16), 0, m.dp(12), 0);
        LinearLayout top = new LinearLayout(m);
        TextView name = m.ux.text("", 20, Color.WHITE), length = m.ux.text("", 13, 0xb3ffffff);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(length);
        lines.addView(top);
        LinearLayout bar = new LinearLayout(m);
        bar.setBackground(m.ux.shape(m.dp(2), 0x2effffff, 0));
        View fill = new View(m), rest = new View(m);
        fill.setBackground(m.ux.shape(m.dp(2), Theme.accent(), 0));
        bar.addView(fill, new LinearLayout.LayoutParams(0, -1, 0));
        bar.addView(rest, new LinearLayout.LayoutParams(0, -1, 100));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, m.dp(3));
        bp.setMargins(0, m.dp(10), 0, m.dp(10));
        lines.addView(bar, bp);
        TextView line = m.ux.text("", 14, 0xe6ffffff);
        line.setSingleLine();
        line.setEllipsize(TextUtils.TruncateAt.END);
        lines.addView(line);
        r.addView(lines, new LinearLayout.LayoutParams(0, -2, 1));
        Runnable set = () -> { // now, and again by remark(): /season came, or the marks
            Film.Episode a = detail == null ? null : detail.episodes().stream().filter(x -> x.number() == episode).findFirst().orElse(null);
            Integer on = runsOn.get(s.number());
            if (on == null) on = runOn(s.number());
            name.setText(a == null || a.name().isEmpty() ? Lang.t("Episode ") + episode : a.name());
            length.setText(a == null ? "" : Film.clockRuntime(a.runtime()));
            Timeline.Point p = m.marks.get(Timeline.key(f, s.number(), episode));
            SpannableStringBuilder d = new SpannableStringBuilder();
            if (a != null && a.vote() > 0) d.append("★ ").append(Home.voteText(a.vote()));
            String airs = a == null ? "" : Film.airs(a.airDate(), LocalDate.now()); // not out yet: when it is
            String when = !airs.isEmpty() ? airs : a == null ? "" : Film.humanShortDate(a.airDate(), LocalDate.now());
            if (!when.isEmpty()) d.append(d.length() > 0 ? " • " : "").append(when);
            String mark = Timeline.episodeMark(p);
            if (!mark.isEmpty()) d.append(d.length() > 0 ? " • " : "").append(mark);
            line.setText(d);
            if (a != null && TmdbGuard.has(a.still()) && still.getTag() == null) still.setTag(Main.STILL + a.still());
            int in = switch (Timeline.state(p)) {
                case WATCHED -> 100;
                case WATCHING -> Math.max(1, p.percent());
                case NONE -> 0;
            };
            played.setVisibility(in == 100 ? View.VISIBLE : View.GONE);
            String left = a == null ? "" : EpisodePlan.daysLeft(episode, a.airDate(), LocalDate.now());
            // TMDB's number under ours (One Piece S2: 02 / (63)): the name's end is cut on a long name
            num.setText(left.isEmpty() ? String.format(java.util.Locale.ROOT, "%02d", episode) + (on == null || episode == 0 ? "" : "\n(" + (episode + on) + ")") : left);
            num.setGravity(Gravity.CENTER);
            num.setTextSize(left.isEmpty() ? 28 : 15);
            ((LinearLayout.LayoutParams) fill.getLayoutParams()).weight = in;
            ((LinearLayout.LayoutParams) rest.getLayoutParams()).weight = 100 - in;
            bar.requestLayout();
        };
        set.run();
        r.setTag(set);
        return r;
    }

    private Timeline.Point point(int[] e) {
        return m.marks.get(Timeline.key(f, e[0], e[1]));
    }

    private static boolean begun(Timeline.Point p) {
        return p != null && (p.percent() > 0 || Timeline.state(p) != Timeline.State.NONE);
    }

    private View markRow(String label, List<int[]> which, boolean watched) {
        return m.ux.sheetRow(label, null, null, v -> {
            m.closeOverlay();
            m.filmPage.markWatched(f, c, which, watched);
        });
    }

    // Focus on an episode's row: rows built 5 a frame up to it (a season resumed deep: 64 at once froze a frame).
    // from: the season's rows it was asked for; another season shown meanwhile, it stops.
    void focus(int index, Supplier<View> from) {
        if (!m.alive(level) || from != next) return; // Back, or another season, meanwhile
        if (index < 0) { // not started: the season card
            header.requestFocus();
            return;
        }
        if (index + 2 + zero < episodes.getChildCount()) { // the season card, "All sources" and episode 0's row come first
            episodes.getChildAt(index + 2 + zero).requestFocus();
            return;
        }
        int had = episodes.getChildCount();
        m.ux.addRows(episodes, from, 5);
        if (episodes.getChildCount() > had) episodes.post(() -> focus(index, from));
    }
}
