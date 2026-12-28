package local.lampanative;

import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The anime film page's YummyAnime (plugin/yummyani.js wrapFull l.404, addOrderButton l.441, openKodik l.469): the data the page
 * waits for (3 s at most, l.433), the "Порядок просмотра" list and what a pick does. The logic is YaniOrder's.
 */
final class YaniFilm extends Main.Part {
    private static final long PAGE_WAIT = 3000, ENRICH_WAIT = 1000; // l.433, l.386
    private static final ExecutorService EXEC = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "yani-film");
        t.setDaemon(true);
        return t;
    });

    /** TMDB card key → the yani_url it was opened with (params.yani_url, l.584): taken once, by the page that opens next. */
    static final Map<String, String> OPENED = new java.util.concurrent.ConcurrentHashMap<>();

    YaniFilm(Main m) {
        super(m);
    }

    private static int yearOf(String s) {
        try {
            return Integer.parseInt(s.trim().substring(0, 4));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    // Off the UI thread. null: not on YummyAnime, no answer in 3 s, or not an animation (a page that is not one never waits for yani, l.270).
    YaniOrder.Data load(Home.Card c, Film f, Film.Extra x) {
        String url = OPENED.remove(Timeline.card(c));
        String genres = f.line().toLowerCase(java.util.Locale.ROOT);
        if (url == null && !x.anime() && !genres.contains("animation") && !genres.contains("мульт")) return null;
        SearchTitles.Titles t = SearchTitles.of(c.type(), c.id(), f.name(), f.original());
        List<String> names = new ArrayList<>(List.of(t.shown()));
        names.addAll(t.originals());
        YaniOrder.Movie mv = new YaniOrder.Movie(c.type(), yearOf(c.year()), t.animation() || x.anime(),
            t.language().isEmpty() && x.anime() ? "ja" : t.language(), KpId.cached(c.type(), c.id()), t.shown(), f.original(), names);
        try {
            return EXEC.submit(() -> YaniOrder.data(c.type() + c.id(), url, mv, YaniScreen::read, this::enrich))
                .get(PAGE_WAIT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            Log.i(Main.TAG, "yani page: no data (" + e.getClass().getSimpleName() + ")");
            return null;
        }
    }

    // enrich (l.166): the kept finds at once, the rest searched at the same time; the page waits ENRICH_WAIT, the searches end on their
    // own and keep what they find for the next page (the cards without a find keep nothing to show: they have no TMDB page)
    private void enrich(List<YaniOrder.Entry> all) {
        Map<String, Yani.Hit> map = Yani.decode(BigCache.read(m, Yani.STORE));
        Map<String, Yani.Hit> found = new HashMap<>();
        CountDownLatch done = new CountDownLatch(all.size());
        AtomicInteger left = new AtomicInteger(all.size());
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(all.size(), 64)), r -> { // the plugin starts every search at once
            Thread t = new Thread(r, "yani-enrich");
            t.setDaemon(true);
            return t;
        });
        for (YaniOrder.Entry e : all) {
            pool.execute(() -> {
                try {
                    String url = e.item.url();
                    if (map.containsKey(url)) {
                        e.tmdb = map.get(url);
                        e.searched = true;
                        return;
                    }
                    Yani.Hit h = Yani.find(e.item, YaniScreen::read);
                    synchronized (found) {
                        found.put(url, h);
                    }
                    e.tmdb = h;
                    e.searched = true;
                } catch (IOException ex) {
                    Log.w(Main.TAG, "yani find " + e.item.url(), ex); // not known: nothing is kept
                } finally {
                    done.countDown();
                    if (left.decrementAndGet() == 0) remember(found);
                }
            });
        }
        pool.shutdown();
        try {
            done.await(ENRICH_WAIT, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    // l.158: the store is read again before it is written, parallel pages would drop each other's finds
    private void remember(Map<String, Yani.Hit> found) {
        synchronized (YaniFilm.class) {
            try {
                Map<String, Yani.Hit> map = Yani.decode(BigCache.read(m, Yani.STORE));
                synchronized (found) {
                    Yani.remember(map, found);
                }
                BigCache.write(m, Yani.STORE, Yani.encode(map));
            } catch (JSONException ex) {
                Log.w(Main.TAG, "yani save", ex);
            }
        }
    }

    // The entries that can be shown as cards: those with a TMDB title (the others have no page of their own here)
    static List<YaniOrder.Entry> shown(List<YaniOrder.Entry> all) {
        List<YaniOrder.Entry> out = new ArrayList<>();
        for (YaniOrder.Entry e : all) if (Yani.card(e.item, e.tmdb) != null) out.add(e);
        return out;
    }

    // ---- the button's list (l.445-462) ----

    void order(Film f, Home.Card c, YaniOrder.Data y) {
        LinearLayout list = m.ux.sheet(YaniOrder.SELECT_TITLE, null, () -> { });
        for (YaniOrder.OrderRow row : YaniOrder.viewOrder(y.order(), f.episodes(), c.id(), y.pageKey(), f.name())) {
            list.addView(m.ux.sheetRow(row.title(), row.subtitle(), Ui.check(row.selected()), r -> {
                m.closeOverlay();
                pick(f, c, y, row);
            }));
        }
    }

    // l.454: a TV season block of this show opens Episodes on its first season; a special/OVA inside it or without a TMDB card opens
    // Where to watch with Kodik and Alloha (ova); this page itself Kodik on its part;
    // else the part's own TMDB page
    private void pick(Film f, Home.Card c, YaniOrder.Data y, YaniOrder.OrderRow row) {
        if (row.season() > 0 && !f.episodes().isEmpty()) {
            new Episodes(m, f, c, new int[] {row.season(), 1}).show();
            return;
        }
        YaniOrder.Entry e = row.card();
        // an OVA or special inside this show, or one TMDB has no card for: Kodik and Alloha on Where to watch, as Episodes' OVA list
        if (!row.selected() && !e.item.type().equals("tv") && (e.searched && e.tmdb == null || YaniOrder.insideShow(e, y.pageKey()))) {
            ova(null, f, c, y, e);
            return;
        }
        if (row.selected() || e.searched && e.tmdb == null || YaniOrder.keyOf(e).equals(y.pageKey()) || YaniOrder.insideShow(e, y.pageKey())) {
            kodik(f, c, y, e);
        } else {
            open(e);
        }
    }

    // l.469
    void kodik(Film f, Home.Card c, YaniOrder.Data y, YaniOrder.Entry e) {
        record Part(long shikimori, String title) {}
        m.load(null, "yani part " + e.item.url(), () -> {
            JSONObject a = new JSONObject(YaniScreen.read(Yani.recordUrl(e.item.url()))).getJSONObject("response");
            JSONObject ids = a.optJSONObject("remote_ids");
            return new Part(ids == null ? 0 : ids.optLong("shikimori_id"), a.optString("title", e.item.title()));
        }, p -> {
            if (p.shikimori() == 0) {
                Toast.makeText(m, "«" + p.title() + "» " + Lang.t("not found on Kodik"), Toast.LENGTH_LONG).show();
                return;
            }
            Online.Provider kodik = Online.all().stream().filter(x -> x.name().equals("Kodik")).findFirst().orElse(null);
            if (kodik == null) { // removed (Manage sources)
                Toast.makeText(m, "«" + p.title() + "» " + Lang.t("not found on Kodik"), Toast.LENGTH_LONG).show();
                return;
            }
            Online.only(null);
            List<String> parts = YaniOrder.around(y, e.item.url());
            Online.part(new Online.Part(Timeline.card(c), p.shikimori(), parts.indexOf(e.item.url()), parts, y.shikimori(), YaniScreen::read));
            new OnlinePicker(m).show(f, c, 0, 0, OnlinePicker.label(kodik), kodik);
        }, () -> Toast.makeText(m, Lang.t("YummyAnime: failed to load data"), Toast.LENGTH_LONG).show());
    }

    // An OVA picked from Episodes' OVA list: asks Alloha (by KP id, else Kinopoisk lookup) and Kodik (by Shikimori id) on WhereScreen.
    void ova(View level, Film f, Home.Card c, YaniOrder.Data y, YaniOrder.Entry e) {
        record Part(long shikimori, int kp, String title, String original, int year, String overview, int kitsu) {}
        m.load(level, "yani ova " + e.item.url(), () -> {
            JSONObject a = new JSONObject(YaniScreen.read(Yani.recordUrl(e.item.url()))).getJSONObject("response");
            JSONObject ids = a.optJSONObject("remote_ids");
            long shiki = ids == null ? 0 : ids.optLong("shikimori_id");
            int kp = ids == null ? 0 : ids.optInt("kp_id");
            if (kp == 0) kp = e.kp;
            String title = a.isNull("title") ? e.item.title() : a.optString("title", e.item.title());
            org.json.JSONArray other = a.optJSONArray("other_titles");
            String orig = other != null && other.length() > 0 && !other.isNull(0) ? other.optString(0) : "";
            int year = a.optInt("year", e.item.year());
            String desc = a.isNull("description") ? "" : a.optString("description");
            // its torrents are asked by Kitsu's id (TorBoxRows.kitsuOf), from its MAL id (Shikimori's is the same); 0: no Torrents
            long mal = ids == null ? 0 : ids.optLong("myanimelist_id");
            if (mal == 0) mal = shiki;
            int kitsu = 0;
            if (mal > 0) {
                try {
                    kitsu = TorBoxRows.kitsuOf(new JSONObject(new String(Net.read(TorBoxRows.kitsuUrl((int) mal)), java.nio.charset.StandardCharsets.UTF_8)));
                } catch (IOException | JSONException ex) {
                    Log.w(Main.TAG, "kitsu " + mal + ": " + ex);
                }
            }
            return new Part(shiki, kp, title, orig, year, desc, kitsu);
        }, p -> m.withSources(() -> {
            if (Online.of(0, 0, true).isEmpty() && p.kitsu() == 0) { // nothing to ask, no torrents either
                kodik(f, c, y, e);
                return;
            }
            List<String> parts = YaniOrder.around(y, e.item.url());
            Online.part(new Online.Part(Timeline.card(c), p.shikimori(), parts.indexOf(e.item.url()), parts, y.shikimori(), YaniScreen::read));
            Online.only(new Online.Only(Timeline.card(c), e.id, p.kp(), p.title(), p.original(), p.year()));
            new WhereScreen(m).show(f, c, new WhereScreen.Ova(e.id, p.title(), e.poster, p.year(), e.item.score(), p.overview(), p.kitsu()));
        }), () -> Toast.makeText(m, Lang.t("YummyAnime: failed to load data"), Toast.LENGTH_LONG).show());
    }

    // l.456, 567-600: the part's own page; its TMDB title from the kept finds, else searched
    private void open(YaniOrder.Entry e) {
        m.load(null, "yani open " + e.item.url(), () -> {
            if (e.searched) return new Yani.Hit[] {e.tmdb};
            Map<String, Yani.Hit> map = Yani.decode(BigCache.read(m, Yani.STORE));
            if (map.get(e.item.url()) != null) return new Yani.Hit[] {map.get(e.item.url())};
            // l.601: the list item has only the Russian title, the full record has the others
            Yani.Item full = e.item;
            try {
                full = Yani.item(new JSONObject(YaniScreen.read(Yani.recordUrl(e.item.url()))).getJSONObject("response"));
            } catch (IOException | JSONException ex) {
                // the list item is searched as it is
            }
            Yani.Hit h = Yani.find(full, YaniScreen::read);
            remember(java.util.Collections.singletonMap(e.item.url(), h));
            return new Yani.Hit[] {h};
        }, got -> {
            Yani.Hit h = got[0];
            Home.Card card = h == null ? null : new Home.Card(h.id(), h.method(), e.item.title(), e.item.year() == 0 ? "" : String.valueOf(e.item.year()),
                h.poster(), e.item.score(), h.backdrop());
            if (card == null) {
                Toast.makeText(m, "YummyAnime: «" + e.item.title() + "» " + Lang.t("not found on TMDB"), Toast.LENGTH_LONG).show();
                return;
            }
            m.filmPage.openYani(card, e.item, h);
        }, () -> Toast.makeText(m, Lang.t("YummyAnime: failed to load data"), Toast.LENGTH_LONG).show());
    }

    // ---- a special that lives inside its show (specialNote, l.239) ----

    void note(Yani.Item it, Yani.Hit h) {
        m.async(() -> {
            JSONObject rec = null;
            JSONObject s0 = null;
            try {
                rec = new JSONObject(YaniScreen.read(YaniOrder.noteUrl(it.url()))).optJSONObject("response");
            } catch (IOException | JSONException ex) {
                // lookup({})
            }
            try {
                s0 = new JSONObject(YaniScreen.read(YaniOrder.seasonZeroUrl(h.id())));
            } catch (IOException | JSONException ex) {
                // say(0)
            }
            String text = YaniOrder.note(it.title(), s0 == null ? 0 : YaniOrder.specialEpisode(rec, it.title(), s0, it.year()));
            m.ui.post(() -> Toast.makeText(m, text, Toast.LENGTH_LONG).show());
        });
    }
}
