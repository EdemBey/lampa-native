package local.lampanative;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The answers of /home, /card and /search built in the app from TMDB, in the JSON the reference worker sent, as far
 * as the pages read it, and
 * your own data (/timeline, /mine, /mine/history, /mine/unwatch, /mine/<list>/...) from LocalMine, kept on the device.
 * TorBox's (/streams, /play, /torbox) come from TorBoxDirect.
 */
final class Workerless {
    private Workerless() {}

    static final String API = "https://api.themoviedb.org/3/";
    // Lampa's own TMDB key, fetched at run time (KpKeyLoader); "" while none is known (TMDB then answers 401).
    private static volatile PluginKeys.Loader keys;

    static void install(PluginKeys.Loader loader) {
        keys = loader;
    }

    // Off the UI thread only: the first call may download it.
    static String key() {
        PluginKeys.Loader k = keys;
        String v = k == null ? null : k.await();
        return v == null ? "" : v;
    }
    static String LANG = "en-US"; // TMDB's language: Lampa's tmdb_lang, set with the interface language (Main.onCreate)

    // The TorBox routes (/streams, /play, /torbox) when the user's own key is set: TorBoxDirect says which and answers (it
    // uses android.*, which this class stays free of for the host tests).
    private static volatile java.util.function.Predicate<String> torbox = p -> false;
    private static volatile Function<String, LocalMine.Result> torboxAnswer = u -> new LocalMine.Result(404, "");

    static void attachTorBox(java.util.function.Predicate<String> serves, Function<String, LocalMine.Result> answer) {
        torbox = serves;
        torboxAnswer = answer;
    }

    // The app answers these paths itself: they are relative ("/home?country=US"), and these are the ones it builds.
    static boolean serves(String url) {
        int q = url.indexOf('?');
        String path = q < 0 ? url : url.substring(0, q);
        return path.equals("/home") || path.equals("/search") || path.startsWith("/card/") || path.startsWith("/trakt/") || LocalMine.serves(path)
            || torbox.test(path);
    }

    // Your data: LocalStore.attach puts the saved one here and says how to save it.
    private static volatile LocalMine mine = new LocalMine();
    private static volatile Runnable save = () -> { };

    static void attach(LocalMine saved, Runnable then) {
        mine = saved;
        save = then;
    }

    // The CUB account signed in (null: none, or Kids mode): with one, your history and My list are CUB's, read and
    // written from here as the worker does (LocalStore.attach says where it is kept).
    private static volatile Supplier<Cub.Account> account = () -> null;

    static void attachAccount(Supplier<Cub.Account> who) {
        account = who;
    }

    // The answer as the connection the request would have used: built now, with no address and no socket. Your
    // data's wait for the body a POST writes first (Net.send writes it, then asks for the status).
    static HttpURLConnection connection(String url) throws IOException {
        int q = url.indexOf('?');
        if (LocalMine.serves(q < 0 ? url : url.substring(0, q))) return new Local(url, body -> personal(url, body, null));
        if (torbox.test(q < 0 ? url : url.substring(0, q))) return new Local(url, body -> torboxAnswer.apply(url));
        try {
            LocalMine.Result r = new LocalMine.Result(200, get(url));
            return new Local(url, body -> r);
        } catch (JSONException e) {
            throw new IOException("TMDB's answer unreadable", e);
        }
    }

    // One of your data's requests: body null is a GET. card: the entry for history and book when the caller has it,
    // else TMDB's (the worker asks TMDB too). Signed in to CUB: the account's (cloud).
    private static LocalMine.Result personal(String url, byte[] body, Home.Card card) {
        int q = url.indexOf('?');
        String path = q < 0 ? url : url.substring(0, q);
        Cub.Account a = account.get();
        String[] write = LocalMine.cubWrite(path);
        JSONObject tmdb = null; // TMDB's answer for the card, as the worker's add to CUB needs all of it
        Home.Card c = card;
        if (body != null && LocalMine.needsCard(path) && (c == null || a != null)) {
            String[] p = path.split("/"); // "", mine, list, type, id
            try {
                tmdb = tmdb(p[3] + "/" + p[4], "");
                if (c == null) c = Home.card(card(tmdb, p[3]));
            } catch (IOException | JSONException e) {
                // no card: the answer is a 502
            }
        }
        if (body != null && LocalMine.viewedSeries(path)) { // the mark starts at the last episode out now (LocalMine.starts)
            try {
                String at = path.substring(path.lastIndexOf('/'));
                card("/card/tv" + at, "/card/tv" + at);
            } catch (IOException | JSONException e) {
                // no answer: at the dates known, or at the next ones that come
            }
        }
        String query = q < 0 ? "" : url.substring(q + 1);
        if (a != null && body == null && (path.equals("/mine") || path.equals("/mine/history"))) {
            return read(a, path, query);
        }
        LocalMine.Result r = mine.handle(body != null, path, query, body == null ? new byte[0] : body, c, System.currentTimeMillis());
        if (body == null && path.equals("/mine") && r.code() == 200) r = renamed(r);
        if (mine.takeChanged()) save.run();
        // The device keeps it first (nothing lost when CUB fails); CUB's answer is the worker's: 502 when it refuses
        if (a != null && write != null && body != null && r.code() == 204) return write(a, write, tmdb);
        return r;
    }

    // GET /mine or /mine/history from CUB's dump with the device's own points; 502 when CUB doesn't answer.
    private static LocalMine.Result read(Cub.Account a, String path, String query) {
        LocalMine.Cloud c = LocalMine.cloud(dump(a));
        if (c == null) return new LocalMine.Result(502, "{}");
        // /mine: the cards its rows show are renamed (english over all of CUB's ~650 reached Continue's only after many runs)
        if (path.equals("/mine")) return renamed(mine.view(c).handle(false, path, query, new byte[0], null, System.currentTimeMillis()));
        LocalMine view = mine.view(english(c));
        return view.handle(false, path, query, new byte[0], null, System.currentTimeMillis());
    }

    // CUB's bookmarks/dump of the account, null when it doesn't answer or says an error.
    private static JSONObject dump(Cub.Account a) {
        try {
            return new JSONObject(Net.cubOf("bookmarks/dump", null, a).body()); // an error's JSON has no bookmarks: cloud() says so
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    // The worker's bookmark(): the dump, then bookmarks/add or bookmarks/remove for each bookmark of the card.
    private static LocalMine.Result write(Cub.Account a, String[] w, JSONObject tmdb) {
        boolean add = !w[0].startsWith("un");
        JSONObject dump = dump(a);
        if (dump == null || add && tmdb == null) return new LocalMine.Result(502, "{}");
        try {
            for (String[] s : LocalMine.sends(dump, w[0], w[1], Integer.parseInt(w[2]), add ? LocalMine.lampaCard(tmdb).toString() : "")) {
                String form = "type=" + Url.enc(s[1]) + "&data=" + Url.enc(s[3]) + "&card_id=" + w[2] + "&id=" + Url.enc(s[2]);
                Net.Answer r = Net.cubOf("bookmarks/" + s[0], form, a);
                if (new JSONObject(r.body()).has("error")) return new LocalMine.Result(502, "{}");
            }
        } catch (IOException | JSONException e) {
            return new LocalMine.Result(502, "{}");
        }
        return new LocalMine.Result(204, "");
    }

    // The worker's englishCards: CUB keeps Lampa's card as it was shown (other languages); TMDB's one in the interface
    // language (LANG) for up to 15 not asked yet in this run (the rest keep CUB's card until a later answer), asked together.
    private static final Map<String, Home.Card> ENGLISH = new ConcurrentHashMap<>();
    private static final int ENGLISH_MAX = 15;
    private static volatile String englishLang = LANG; // the language ENGLISH's names are in

    private static LocalMine.Cloud english(LocalMine.Cloud c) {
        List<Home.Card> cards = new ArrayList<>();
        for (List<LocalMine.Entry> l : List.of(c.history(), c.book(), c.like(), c.wath(), c.scheduled())) {
            for (LocalMine.Entry e : l) cards.add(e.card());
        }
        english(cards, ENGLISH_MAX);
        return c.map(x -> ENGLISH.getOrDefault(x.type() + "/" + x.id(), x));
    }

    // The device's own /mine: its cards were kept in the language they were shown in; their names as TMDB gives them
    // in the interface language now (the same cards as englishCards, by [id, type, name, year, poster…] in each row).
    private static LocalMine.Result renamed(LocalMine.Result r) {
        try {
            JSONObject o = new JSONObject(r.body());
            JSONArray rows = o.optJSONArray("rows");
            if (rows == null) return r;
            List<JSONArray> all = new ArrayList<>();
            List<Home.Card> cards = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONArray row = rows.getJSONArray(i).getJSONArray(1);
                for (int j = 0; j < row.length(); j++) {
                    all.add(row.getJSONArray(j));
                    cards.add(Home.card(row.getJSONArray(j)));
                }
            }
            // every card Home's rows show (~80) at once: 15 a time was the worker's subrequest limit, which left the
            // rest in their saved language until later visits; the device has no such limit
            english(cards, cards.size());
            for (JSONArray a : all) {
                Home.Card n = ENGLISH.get(a.optString(1) + "/" + a.optInt(0));
                if (n == null) continue;
                a.put(2, n.name());
                if (!n.poster().isEmpty()) a.put(4, n.poster()); // TMDB's poster in that language, as its name
            }
            return new LocalMine.Result(r.code(), o.toString());
        } catch (JSONException e) {
            return r;
        }
    }

    // CUB's TMDB mirror answers in Russian whatever language is asked (Releases, a collection's films): in another
    // interface language each card as TMDB names it in that one, as Home's CUB cards are (renamed above).
    static List<Home.Card> inLanguage(List<Home.Card> cards) {
        if (LANG.startsWith("ru")) return cards;
        english(cards, cards.size());
        List<Home.Card> out = new ArrayList<>(cards.size());
        for (Home.Card c : cards) out.add(ENGLISH.getOrDefault(c.type() + "/" + c.id(), c));
        return out;
    }

    private static void english(List<Home.Card> cards, int max) {
        synchronized (ENGLISH) { // the interface language changed: the names kept are in the old one
            if (!LANG.equals(englishLang)) {
                ENGLISH.clear();
                englishLang = LANG;
            }
        }
        Map<String, Home.Card> wanted = new LinkedHashMap<>();
        for (Home.Card card : cards) {
            String k = card.type() + "/" + card.id();
            if (!ENGLISH.containsKey(k)) wanted.putIfAbsent(k, card);
        }
        List<Callable<Void>> asks = new ArrayList<>();
        for (Map.Entry<String, Home.Card> w : wanted.entrySet()) {
            if (asks.size() >= max) break;
            asks.add(() -> {
                try {
                    JSONObject m = tmdb(w.getKey(), "");
                    // no poster: the card CUB kept stays, final (the worker's "known" has only those with one)
                    ENGLISH.put(w.getKey(), Home.path(m, "poster_path").isEmpty() ? w.getValue()
                        : Home.card(card(m, w.getValue().type())));
                } catch (Net.Status e) {
                    if (e.code == 404) ENGLISH.put(w.getKey(), w.getValue());
                } catch (IOException | JSONException e) {
                    // asked again next time
                }
                return null;
            });
        }
        if (!asks.isEmpty()) {
            key(); // once, before the threads ask for it
            ExecutorService pool = Executors.newFixedThreadPool(Math.min(8, asks.size()));
            try {
                pool.invokeAll(asks);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                pool.shutdown();
            }
        }
    }

    // A film played here goes to the front of History (the worker's POST /mine/history/<type>/<id>).
    static int addHistory(Home.Card c) {
        return list("history", c);
    }

    // The series watched to their last episode that nothing marked then (LocalMine.judge): after Drive's sync and with CUB's marks read, so
    // that a mark made there stays; whether there were any
    static boolean judge() {
        boolean any = mine.unjudged() && lists() != null && mine.judge();
        if (mine.takeChanged()) save.run();
        return any;
    }

    // LocalMine.owed: the series marked by hand that are not in the history; whether Home's rows changed
    static boolean payOwed() {
        List<Integer> ids = mine.owed();
        for (int id : ids) {
            try {
                JSONObject m = tmdb("tv/" + id, "");
                noteSeasons(m); // its next episode under the poster
                mine.pay(Home.card(card(m, "tv")));
            } catch (IOException | JSONException e) {
                if (e instanceof Net.Status s && s.code == 404) mine.pay(new Home.Card(id, "tv", "", "", "", 0, "")); // gone from TMDB; else the next start asks again
            }
        }
        if (mine.takeChanged()) save.run();
        return !ids.isEmpty();
    }

    // A title into or out of one of your lists (LocalMine.LIST), with its card.
    static int list(String list, Home.Card c) {
        return personal("/mine/" + list + "/" + c.type() + "/" + c.id(), new byte[0], c).code();
    }

    // Your lists for the launcher's channels, the CUB account's with them; null: signed in and CUB doesn't answer.
    static LocalMine lists() {
        Cub.Account a = account.get();
        if (a == null) return mine;
        LocalMine.Cloud c = LocalMine.cloud(dump(a));
        return c == null ? null : mine.view(c);
    }

    // Whether the device keeps this mark for the title.
    static boolean marked(Home.Card c, String mark) {
        return mark.equals(mine.marks().get(Timeline.card(c)));
    }

    // The cards in the interface language, as Home's rows are (renamed): one known only by its id takes TMDB's, and is
    // left out when TMDB has none. null: TMDB didn't answer for one.
    static List<Home.Card> named(List<Home.Card> cards) {
        List<Home.Card> bare = new ArrayList<>();
        for (Home.Card c : cards) if (c.name().isEmpty()) bare.add(c);
        english(bare, bare.size());
        List<Home.Card> out = new ArrayList<>();
        for (Home.Card c : inLanguage(cards)) {
            Home.Card n = c.name().isEmpty() ? ENGLISH.get(c.type() + "/" + c.id()) : c;
            if (n == null) return null;
            if (!n.name().isEmpty()) out.add(n);
        }
        return out;
    }

    // A POST of your data's the caller has no account for (Net.post needs one): its status.
    static int post(String path, byte[] body) {
        return personal(path, body, null).code();
    }

    static String get(String url) throws IOException, JSONException {
        int q = url.indexOf('?');
        String path = q < 0 ? url : url.substring(0, q);
        if (path.startsWith("/card/")) return card(url, path);
        if (path.equals("/search")) return search(Url.dec(param(url, "q")));
        if (path.startsWith("/trakt/")) return trakt(path, param(url, "page"), Url.dec(param(url, "base")));
        return home();
    }

    // English Collections (TraktRows): /trakt/collection/<id>?page=N, the list page's films and series as TMDB's own
    // answers in the app's language, as a TMDB page (MenuLists.releases reads it).
    // base: another collections source's (ListSource); "": Trakt's.
    private static String trakt(String path, String page, String base) throws IOException, JSONException {
        int[] r = TraktRows.route(path, page);
        ListSource source = base.isEmpty() ? ListSource.TRAKT : ListSource.at(base);
        if (r[0] <= 0 || r[1] <= 0 || source == null) throw new Net.Status(404);
        String body = new String(Net.read(source.listPage(r[0], r[1]), ListSource.MAX_BYTES), StandardCharsets.UTF_8);
        JSONArray results = new JSONArray();
        // shortcut: one TMDB request per item, one after another (20 a page, HTTP-cached); parallel if it feels slow
        for (String p : TraktRows.items(body)) {
            try {
                results.put(tmdb(p, ""));
            } catch (Net.Status e) {
                // gone from TMDB: left out
            }
        }
        return new JSONObject().put("results", results).put("total_pages", TraktRows.pages(body)).toString();
    }

    // A page of the Filter's result. By one country's popularity: JustWatch's titles, each as TMDB has it, the ones the filter asks for.
    // With countries left out: discover's, without the ones made there in part too (a list of films doesn't say where they are from).
    static Person.Found filtered(MenuLists.Filter f, int page) throws IOException, JSONException {
        List<JSONObject> kept = new ArrayList<>();
        int pages;
        if (!f.popularIn().isEmpty()) {
            int[] y = f.years();
            Net.Answer a = Net.send(Net.open(Popular.source().url(), 20000), Popular.body(f.popularIn(), f.tv(), page, y[0], y[1]).getBytes(StandardCharsets.UTF_8), "application/json");
            if (a.code() != 200) throw new Net.Status(a.code());
            for (JSONObject m : details(Popular.paths(a.body(), f.tv()), "&append_to_response=keywords")) if (f.keeps(m)) kept.add(m);
            pages = Popular.last(a.body()) ? page : Popular.PAGES;
        } else {
            JSONObject o = new JSONObject(new String(Net.read(f.url(page)), StandardCharsets.UTF_8));
            JSONArray all = o.optJSONArray("results");
            List<JSONObject> list = new ArrayList<>();
            for (int i = 0; all != null && i < all.length(); i++) if (all.optJSONObject(i) != null) list.add(all.optJSONObject(i));
            if (f.noAnime()) list.removeIf(m -> m.optString("original_language").equals(f.kind().drop()));
            if (!f.not().isEmpty() && !f.tv()) {
                List<String> paths = new ArrayList<>();
                for (JSONObject m : list) paths.add("movie/" + m.optInt("id"));
                list = details(paths, "");
            }
            for (JSONObject m : list) if (f.allowed(m)) kept.add(m);
            pages = Math.min(500, Math.max(1, o.optInt("total_pages", 1)));
        }
        return new Person.Found(Person.Found.parseTmdb(new JSONObject().put("results", new JSONArray(kept)).toString(), f.tv()).cards(), pages);
    }

    private static volatile long noPopular; // until when (System.nanoTime) JustWatch and Kinopoisk's mirror aren't asked: one didn't answer, and every row would wait for it

    // A page of a row of Home or a section (and of its More), as TMDB answers a list: by the country chosen in Settings (CountryRows).
    static String list(Categories.Cat c, int page) throws IOException, JSONException {
        String country = CountryRows.now();
        boolean ready = noPopular == 0 || System.nanoTime() - noPopular >= 0;
        String mirror = KpPopular.url(country), kp = ready && !mirror.isEmpty() ? KpPopular.list(c) : "";
        if (!kp.isEmpty()) {
            try {
                KpPopular.Page p = KpPopular.page(kinopoisk(mirror), kp, page);
                JSONArray kept = new JSONArray();
                for (JSONObject m : details(p.paths(), "")) {
                    if (!m.optBoolean("adult") && !CountryRows.unknown(m, country, LANG, 0)) kept.put(CountryRows.listed(m));
                }
                return new JSONObject().put("results", kept).put("total_pages", p.last() ? page : page + 1).toString();
            } catch (IOException | JSONException e) {
                noPopular = System.nanoTime() + 60_000_000_000L;
            }
        }
        CountryRows.Ask ask = ready ? CountryRows.ask(c, country) : null;
        String popular = null;
        if (ask != null) {
            try {
                HttpURLConnection to = Net.open(Popular.source().url(), 8000);
                to.setConnectTimeout(5000);
                Net.Answer a = Net.send(to, ask.body(page).getBytes(StandardCharsets.UTF_8), "application/json");
                if (a.code() != 200) throw new Net.Status(a.code());
                Popular.paths(a.body(), ask.tv()); // an error is not a list
                popular = a.body();
            } catch (IOException | JSONException e) {
                noPopular = System.nanoTime() + 60_000_000_000L;
            }
        }
        if (popular != null) {
            JSONArray kept = new JSONArray();
            for (JSONObject m : details(Popular.paths(popular, ask.tv()), "&append_to_response=keywords")) {
                if (ask.keeps(m, java.time.LocalDate.now()) && !CountryRows.unknown(m, country, LANG, Popular.source().taste().seen())) kept.put(CountryRows.listed(m));
            }
            return new JSONObject().put("results", kept).put("total_pages", Popular.last(popular) ? page : Popular.PAGES).toString();
        }
        try {
            Categories.Cat there = CountryRows.regional(c, country);
            String body = new String(Net.read(TmdbGuard.clean(there.keyed(page))), StandardCharsets.UTF_8);
            if (there == c) return body;
            JSONObject o = new JSONObject(body);
            JSONArray all = o.optJSONArray("results"), kept = new JSONArray();
            for (int i = 0; all != null && i < all.length(); i++) if (!CountryRows.unknown(all.getJSONObject(i), country, LANG, Popular.source().taste().seen())) kept.put(all.get(i));
            return o.put("results", kept).toString();
        } catch (Net.Status e) {
            if (e.code == 401 && !c.cub() && keys != null) keys.invalidate(); // as tmdb()
            throw e;
        }
    }

    private static String kpLists = "", kpFrom = "";
    private static long kpAsked;

    // The mirror's file, which every row of its country reads: once an hour
    private static synchronized String kinopoisk(String url) throws IOException {
        if (!url.equals(kpFrom) || System.nanoTime() - kpAsked > 3_600_000_000_000L) {
            kpLists = new String(Net.read(url), StandardCharsets.UTF_8);
            kpFrom = url;
            kpAsked = System.nanoTime();
        }
        return kpLists;
    }

    // TMDB's details of these titles ("tv/1399"), eight at a time, in their order; one that is gone or doesn't answer is left out.
    private static List<JSONObject> details(List<String> paths, String query) throws IOException {
        return inOrder(paths, p -> tmdb(p, query));
    }

    private interface Asked<T> {
        JSONObject of(T title) throws IOException, JSONException;
    }

    // Eight at a time, in their order; one that isn't there (null) or fails is left out, all of them failing is an error.
    private static <T> List<JSONObject> inOrder(List<T> paths, Asked<T> one) throws IOException {
        if (paths.isEmpty()) return List.of();
        key(); // once, before the threads ask for it
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(8, paths.size()));
        try {
            List<java.util.concurrent.Future<JSONObject>> asked = new ArrayList<>();
            for (T p : paths) asked.add(pool.submit(() -> one.of(p)));
            List<JSONObject> out = new ArrayList<>();
            java.util.concurrent.ExecutionException failed = null;
            for (java.util.concurrent.Future<JSONObject> x : asked) {
                try {
                    JSONObject m = x.get();
                    if (m != null) out.add(m);
                } catch (java.util.concurrent.ExecutionException e) {
                    failed = e;
                }
            }
            if (out.isEmpty() && failed != null) throw new IOException("TMDB gave none of " + paths.size(), failed);
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("stopped", e);
        } finally {
            pool.shutdownNow();
        }
    }

    // GET /home -> {"rows": [[title, [card, ...]], ...]}: a row that failed is left out (as the worker's), and no row
    // at all is an error the screen's retry shows.
    private static String home() throws IOException, JSONException {
        JSONArray rows = new JSONArray();
        // The worker's TMDB rows without its Netflix and JustWatch ones (those need its data), 20 cards each: TMDB's page 1
        // (Shelves' "home" has each one's request). Three at a time: a country's row is a request for each of its titles.
        key(); // once, before the threads ask for it
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            Map<String, java.util.concurrent.Future<JSONArray>> asked = new LinkedHashMap<>();
            for (Categories.Cat row : Shelves.rows("home", java.time.LocalDate.now())) asked.put(row.title(), pool.submit(() -> cards(row)));
            for (Map.Entry<String, java.util.concurrent.Future<JSONArray>> e : asked.entrySet()) {
                try {
                    JSONArray cards = e.getValue().get();
                    if (cards.length() > 0) rows.put(new JSONArray().put(e.getKey()).put(cards));
                } catch (java.util.concurrent.ExecutionException x) {
                    // one row that failed doesn't blank the whole screen
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("stopped", e);
        } finally {
            pool.shutdownNow();
        }
        if (rows.length() == 0) throw new IOException("TMDB gave no rows");
        return new JSONObject().put("rows", rows).toString();
    }

    private static JSONArray cards(Categories.Cat row) throws IOException, JSONException {
        return cards(new JSONObject(list(row, 1)).optJSONArray("results"), row.tv() ? "tv" : "movie"); // trending's cards say their own
    }

    // GET /search?q= -> {"results": [card, ...]}: TMDB's multi search, films and series with a poster, in its order
    // (best match first, as the worker's). Its people and posterless entries are left out.
    private static String search(String q) throws IOException, JSONException {
        if (q.trim().isEmpty()) return "{\"results\":[]}";
        return search(tmdb("search/multi", "&include_adult=false&query=" + Url.enc(q)));
    }

    static String search(JSONObject found) throws JSONException {
        return new JSONObject().put("results", cards(found.optJSONArray("results"), "")).toString();
    }

    private static JSONArray cards(JSONArray results, String fallback) throws JSONException {
        JSONArray out = new JSONArray();
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject m = results.optJSONObject(i);
            if (m == null) continue;
            String type = m.optString("media_type");
            if (type.isEmpty()) type = fallback;
            if ((type.equals("movie") || type.equals("tv")) && !Home.path(m, "poster_path").isEmpty()) {
                out.put(card(m, type));
            }
        }
        return out;
    }

    // GET /card/<movie|tv>/<id>[?country=XX] -> the film page (Film.parse). TMDB only: no MDBList, so the scores are
    // its own star alone, the verdict and the other sites' need the worker's key.
    private static String card(String url, String path) throws IOException, JSONException {
        String[] p = path.split("/"); // "", "card", type, id
        String type = p.length > 2 ? p[2] : "";
        if (p.length < 4 || !(type.equals("movie") || type.equals("tv"))) throw new Net.Status(404);
        boolean tv = type.equals("tv");
        String country = param(url, "country");
        JSONObject m = tmdb(type + "/" + p[3], "&append_to_response=credits,external_ids,videos,recommendations,"
            + (tv ? "content_ratings" : "release_dates") + (country.isEmpty() ? "" : ",watch/providers"));

        String name = m.optString("title");
        if (name.isEmpty()) name = m.optString("name");
        String original = m.optString("original_title");
        if (original.isEmpty()) original = m.optString("original_name");
        String date = Film.text(m, "release_date");
        if (date.isEmpty()) date = Film.text(m, "first_air_date");
        String year = date.substring(0, Math.min(4, date.length()));
        int minutes = m.optInt("runtime");
        int seasonCount = m.optInt("number_of_seasons");
        JSONArray genres = m.optJSONArray("genres");

        List<String> line = new ArrayList<>();
        if (!year.isEmpty()) line.add(year);
        if (minutes > 0) line.add(Film.lengthEn(minutes)); // read by its shape (Film.pipeGenres); drawn through Film.lineShown
        if (seasonCount > 0) line.add(seasonCount + " season" + (seasonCount > 1 ? "s" : ""));
        String genre = names(genres, 0);
        if (!genre.isEmpty()) line.add(genre);

        JSONArray scores = new JSONArray(), seasons = new JSONArray(), episodes = new JSONArray();
        double vote = m.optDouble("vote_average", 0);
        if (vote > 0) scores.put(new JSONArray().put("TMDB").put(one(vote)).put((int) Math.round(vote * 10)));
        JSONArray all = m.optJSONArray("seasons");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject s = all.optJSONObject(i);
            if (s == null) continue;
            int number = s.optInt("season_number"), count = s.optInt("episode_count");
            double seasonVote = s.optDouble("vote_average", 0);
            if (number > 0 && seasonVote > 0) {
                seasons.put(new JSONArray().put("S" + number).put(one(seasonVote)).put((int) Math.round(seasonVote * 10)));
            }
            if (tv && number > 0 && count > 0) episodes.put(new JSONArray().put(number).put(count));
        }

        JSONObject lastAired = m.optJSONObject("last_episode_to_air");
        List<Integer> sizes = null;
        if (tv) {
            Split split = split(Integer.parseInt(p[3]), episodes, lastAired);
            sizes = split.sizes();
            episodes = split.episodes();
            lastAired = split.lastAired();
        }

        if (tv) {
            // Coming up and What's new read these (LocalMine.airing). The next one's numbers are TMDB's own, also
            // for a series Lampa splits: TMDB gives no date to count its part by.
            JSONObject next = m.optJSONObject("next_episode_to_air"), aired = m.optJSONObject("last_episode_to_air");
            mine.air(Integer.parseInt(p[3]), new LocalMine.Air(next == null ? "" : next.optString("air_date"),
                next == null ? 0 : next.optInt("season_number"), next == null ? 0 : next.optInt("episode_number"),
                aired == null ? "" : aired.optString("air_date"), lastAired == null ? 0 : lastAired.optInt("season_number"),
                lastAired == null ? 0 : lastAired.optInt("episode_number")));
            // the season it airs, by TMDB's own number (airEpisodes)
            int airing = next != null ? next.optInt("season_number") : aired != null ? aired.optInt("season_number") : 0;
            if (airing > 0) AIRING.put(Integer.parseInt(p[3]), airing);
            noteShow(Integer.parseInt(p[3]), episodes, lastAired);
            mine.titled(Integer.parseInt(p[3]), original);
            mine.caughtUp(Home.card(card(m, "tv")));
            if (mine.takeChanged()) save.run();
            List<Integer> genreIds = new ArrayList<>();
            for (int i = 0; genres != null && i < genres.length(); i++) genreIds.add(genres.optJSONObject(i) == null ? 0 : genres.optJSONObject(i).optInt("id"));
            SHOWS.put(Integer.parseInt(p[3]), new Show(sizes, Shikimori.isAnime(m.optString("original_language"), genreIds)));
        }

        // The director first (a person's page follows, a director too), then the cast: the first 12 with a photo.
        // people names them only when no one has one, as the worker's page does.
        JSONObject credits = m.optJSONObject("credits");
        JSONArray crew = credits == null ? null : credits.optJSONArray("crew");
        JSONArray actors = credits == null ? null : credits.optJSONArray("cast");
        JSONArray directors = job(crew, "Director");
        JSONArray photos = new JSONArray();
        for (int i = 0; i < directors.length() && photos.length() < 12; i++) {
            JSONObject d = directors.optJSONObject(i);
            if (d != null && !Home.path(d, "profile_path").isEmpty()) {
                photos.put(new JSONArray().put(d.optString("name")).put("Director").put(Home.path(d, "profile_path"))
                    .put(d.optInt("id")));
            }
        }
        for (int i = 0; actors != null && i < actors.length() && photos.length() < 12; i++) {
            JSONObject a = actors.optJSONObject(i);
            if (a == null || Home.path(a, "profile_path").isEmpty() || same(directors, a.optInt("id"))) continue;
            photos.put(new JSONArray().put(a.optString("name")).put(a.optString("character"))
                .put(Home.path(a, "profile_path")).put(a.optInt("id")));
        }
        String made = tv ? names(m.optJSONArray("created_by"), 0) : names(directors, 0);
        List<String> people = new ArrayList<>();
        if (!made.isEmpty()) people.add((tv ? "Created by " : "Director ") + made);
        if (photos.length() == 0) {
            String cast = names(actors, 6);
            if (!cast.isEmpty()) people.add("Cast " + cast);
        }

        // Its collection's other films, oldest first, as Home's cards (one more TMDB call, as the worker's)
        JSONObject set = m.optJSONObject("belongs_to_collection");
        JSONArray parts = new JSONArray();
        String collection = "";
        if (set != null) {
            JSONObject got = tmdb("collection/" + set.optInt("id"), "");
            JSONArray its = got.optJSONArray("parts");
            List<JSONObject> others = new ArrayList<>();
            for (int i = 0; its != null && i < its.length(); i++) {
                JSONObject part = its.optJSONObject(i);
                if (part != null && !Home.path(part, "poster_path").isEmpty() && part.optInt("id") != Integer.parseInt(p[3])) {
                    others.add(part);
                }
            }
            others.sort(Comparator.comparing(Workerless::released));
            for (JSONObject part : others) parts.put(card(part, "movie"));
            if (parts.length() > 0) collection = got.optString("name");
        }

        // Its trailer: an official one first, then any, then a teaser; the newest of that kind (the page plays it)
        JSONObject videos = m.optJSONObject("videos");
        JSONArray results = videos == null ? null : videos.optJSONArray("results");
        List<JSONObject> trailers = new ArrayList<>();
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject v = results.optJSONObject(i);
            if (v != null && v.optString("site").equals("YouTube") && !v.optString("key").isEmpty() && kind(v) < 9) {
                trailers.add(v);
            }
        }
        trailers.sort(Comparator.comparingInt(Workerless::kind)
            .thenComparing((a, b) -> b.optString("published_at").compareTo(a.optString("published_at"))));

        // More like this: TMDB's recommendations, out already, with a poster and 50+ votes, 14 at most
        JSONObject rec = m.optJSONObject("recommendations");
        JSONArray found = rec == null ? null : rec.optJSONArray("results");
        String today = LocalDate.now().toString();
        JSONArray similar = new JSONArray();
        for (int i = 0; found != null && i < found.length() && similar.length() < 14; i++) {
            JSONObject s = found.optJSONObject(i);
            if (s == null || Home.path(s, "poster_path").isEmpty() || s.optInt("vote_count") < 50) continue;
            if (released(s).compareTo(today) > 0) continue; // not out yet: nothing to watch
            String t = s.optString("media_type");
            similar.put(card(s, t.isEmpty() ? type : t));
        }

        boolean family = false;
        for (int i = 0; genres != null && i < genres.length(); i++) {
            JSONObject g = genres.optJSONObject(i);
            int id = g == null ? 0 : g.optInt("id");
            family |= id == 10751 || id == 10762; // TMDB's Family, and Kids' series
        }

        return new JSONObject()
            .put("name", name)
            .put("original", original.equals(name) ? "" : original)
            .put("line", String.join(" · ", line))
            .put("overview", overview(m, type + "/" + p[3]))
            .put("backdrop", Home.path(m, "backdrop_path")) // Home's billboard, for a saved card that has none (Billboard.detail)
            .put("scores", scores)
            .put("seasons", seasons)
            .put("imdb", imdb(m))
            .put("episodes", episodes)
            .put("people", String.join(" · ", people))
            .put("cast", photos)
            .put("collection", collection)
            .put("parts", parts)
            .put("trailer", trailers.isEmpty() ? "" : trailers.get(0).optString("key"))
            .put("runtime", tv ? 0 : minutes)
            .put("similar", similar)
            .put("where", country.isEmpty() ? "" : where(m.optJSONObject("watch/providers"), country))
            .put("family", family)
            .put("cert", family ? cert(m, type) : "")
            .toString();
    }

    /** What a source's episodes are placed by (WatchPlaceStore.cardOf): the sizes of Lampa's split of TMDB's only season (null: several
     * seasons), and whether it is an anime. Known once the card was opened in this run. */
    record Show(List<Integer> split, boolean anime) {}

    static final Map<Integer, Show> SHOWS = new ConcurrentHashMap<>();

    /** Lampa's split of a series' only TMDB season: its sizes (null: several seasons), the parts as {season, count} and
     * the last aired episode placed in them. */
    record Split(List<Integer> sizes, JSONArray episodes, JSONObject lastAired) {}

    // Lampa splits a series' only season by air dates (Film.lampaPart): its seasons, and the sources' numbers
    static Split split(int id, JSONArray episodes, JSONObject lastAired) throws IOException, JSONException {
        if (episodes.length() != 1 || episodes.getJSONArray(0).getInt(0) != 1) return new Split(null, episodes, lastAired);
        List<Film.Episode> one = new ArrayList<>(Film.parseTmdbSeason(tmdb("tv/" + id + "/season/1", "").toString()).episodes());
        one.sort(Comparator.comparingInt(Film.Episode::number));
        List<Integer> sizes = Film.splitSizes(one);
        if (sizes.size() < 2) return new Split(sizes, episodes, lastAired);
        JSONArray parts = new JSONArray();
        for (int i = 0; i < sizes.size(); i++) parts.put(new JSONArray().put(i + 1).put(sizes.get(i)));
        if (lastAired != null && lastAired.optInt("season_number") == 1) {
            int s = 1, e = lastAired.optInt("episode_number");
            for (; s < sizes.size() && e > sizes.get(s - 1); s++) e -= sizes.get(s - 1); // lampaOf: the last part keeps the overflow
            lastAired = new JSONObject().put("season_number", s).put("episode_number", e);
        }
        return new Split(sizes, parts, lastAired);
    }

    // A series' seasons noted from its tv/{id} before its card is opened, so its poster's badge counts Lampa's seasons
    // (the owner's call, 2026-12-05: seasons.js knows the split only once the card was opened)
    static void noteSeasons(JSONObject m) throws IOException, JSONException {
        JSONArray episodes = new JSONArray(), all = m.optJSONArray("seasons");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject s = all.optJSONObject(i);
            if (s != null && s.optInt("season_number") > 0 && s.optInt("episode_count") > 0) {
                episodes.put(new JSONArray().put(s.optInt("season_number")).put(s.optInt("episode_count")));
            }
        }
        Split split = split(m.optInt("id"), episodes, m.optJSONObject("last_episode_to_air"));
        noteShow(m.optInt("id"), split.episodes(), split.lastAired());
    }

    // What's new's episode of a series not yet found in your voice ({season, episode}; null none), and its finding
    static int[] freshEpisode(Home.Card c) {
        return mine.fresh(c, System.currentTimeMillis());
    }

    static void voiced(Home.Card c, int season, int episode, String voice) {
        mine.voiced(c.id(), season, episode, System.currentTimeMillis(), voice);
        if (mine.takeChanged()) save.run();
    }

    private static final Map<Integer, Integer> AIRING = new ConcurrentHashMap<>(); // series id -> the season it airs

    // Schedule's month: the days of every episode of the season a series airs (its card was just read: AIRING)
    static void airEpisodes(Home.Card c) throws IOException, JSONException {
        Integer season = AIRING.get(c.id());
        if (season == null) return;
        Film.SeasonDetail d = Film.parseTmdbSeason(new String(Net.read(Film.tmdbSeasonUrl(c, season, null)), StandardCharsets.UTF_8));
        List<LocalMine.Ep> all = new ArrayList<>();
        for (Film.Episode e : d.episodes()) all.add(new LocalMine.Ep(e.airDate(), season, e.number()));
        mine.episodes(c.id(), all);
        if (mine.takeChanged()) save.run();
    }

    // The watched series whose air dates Coming up and What's new go by (the device's history, or CUB's)
    static List<Home.Card> series() {
        Cub.Account a = account.get();
        if (a == null) return mine.series(SERIES_ASKED, System.currentTimeMillis());
        LocalMine.Cloud c = LocalMine.cloud(dump(a));
        return c == null ? List.of() : mine.view(c).series(SERIES_ASKED, System.currentTimeMillis());
    }

    // Drive's sync: the device's own data as kept, with CUB's folded in when signed in to CUB (CUB not answering:
    // what the device has), and the merge taken in
    static String mineJson() {
        Cub.Account a = account.get();
        LocalMine.Cloud c = a == null ? null : LocalMine.cloud(dump(a));
        if (c != null) mine.fold(c);
        if (mine.takeChanged()) save.run();
        return mine.json();
    }

    // TMDB's backdrop for a card kept without one (Billboard, the film page): into your lists, kept and synced
    static void backdrop(Home.Card c, String path) {
        mine.backdrop(c, path);
        if (mine.takeChanged()) save.run();
    }

    static void take(String merged, String was) {
        mine.take(merged, was);
        if (mine.takeChanged()) save.run();
    }

    private static final int SERIES_ASKED = 30; // one TMDB request each, once a day; as many again of the ones marked Watched it

    // The aired episode after (s, e), as Continue's next: null when not known or not out
    static int[] nextAired(int id, int s, int e) {
        return mine.after(id, s, e);
    }

    // A series' seasons as its card was last opened (Seasons.lampa); null: never
    static int[][] seasonsOf(int id) {
        return mine.seasons(id);
    }

    // A series' episode counts and last aired episode, kept for /mine's next episode (no request of their own).
    static void noteShow(int id, JSONArray episodes, JSONObject last) {
        int[][] seasons = new int[episodes.length()][];
        for (int i = 0; i < seasons.length; i++) {
            JSONArray e = episodes.optJSONArray(i);
            seasons[i] = new int[] {e.optInt(0), e.optInt(1)};
        }
        mine.note(id, seasons, last == null ? 0 : last.optInt("season_number"), last == null ? 0 : last.optInt("episode_number"));
        if (mine.takeChanged()) save.run();
    }

    // A title TMDB has no description of in the interface language: Lampa takes the English one (cub.js, tmdb.js full());
    // Ukrainian and Belarusian try the Russian first. An answer that doesn't come leaves it empty, not the page.
    private static String overview(JSONObject m, String path) {
        String text = Film.text(m, "overview").trim();
        if (!text.isEmpty() || LANG.startsWith("en")) return text;
        for (String lang : LANG.equals("ru") ? List.of("en") : List.of("ru", "en")) {
            try {
                text = Film.text(tmdb(path, "", lang), "overview").trim();
            } catch (IOException | JSONException e) {
                return "";
            }
            if (!text.isEmpty()) return text;
        }
        return "";
    }

    // TMDB's answer to a path, the language as the worker's: a 4xx is a Net.Status (the screen's retry shows it).
    static JSONObject tmdb(String path, String query) throws IOException, JSONException {
        return tmdb(path, query, LANG);
    }

    private static JSONObject tmdb(String path, String query, String lang) throws IOException, JSONException {
        try {
            return new JSONObject(new String(Net.read(API + path + "?language=" + lang + query + "&api_key=" + key()),
                StandardCharsets.UTF_8));
        } catch (Net.Status e) {
            if (e.code == 401 && keys != null) keys.invalidate(); // the key was revoked: fetch it afresh next time
            throw e;
        }
    }

    // [id, type, name, year, poster_path, score, backdrop_path, "anime"/"other" when known], the worker's card: score is TMDB's × 10.
    static JSONArray card(JSONObject m, String type) {
        String date = Film.text(m, "release_date");
        if (date.isEmpty()) date = Film.text(m, "first_air_date");
        String name = m.optString("title");
        if (name.isEmpty()) name = m.optString("name");
        JSONArray c = new JSONArray().put(m.optInt("id")).put(type).put(name)
            .put(date.substring(0, Math.min(4, date.length()))).put(Home.path(m, "poster_path"))
            .put((int) Math.round(m.optDouble("vote_average", 0) * 10)).put(Home.path(m, "backdrop_path"));
        Boolean anime = Shikimori.flag(m);
        if (anime != null) c.put(anime ? "anime" : "other"); // after the worker's 7: its answers have none (unknown)
        return c;
    }

    // A ?name=value of an address: "" when it has none.
    private static String param(String url, String name) {
        int q = url.indexOf('?');
        if (q < 0) return "";
        for (String p : url.substring(q + 1).split("&")) {
            int eq = p.indexOf('=');
            if (eq > 0 && p.substring(0, eq).equals(name)) return p.substring(eq + 1);
        }
        return "";
    }

    // A card's date for sorting: one without a release date after the rest ("9" is past any "2..." of this century).
    static String released(JSONObject m) {
        String date = Film.text(m, "release_date");
        if (date.isEmpty()) date = Film.text(m, "first_air_date"); // a series has only this
        return date.isEmpty() ? "9" : date;
    }

    // The names of a TMDB list of people ("A, B"), the first max of them (all when max is 0).
    private static String names(JSONArray a, int max) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; a != null && i < a.length() && (max <= 0 || i < max); i++) {
            JSONObject p = a.optJSONObject(i);
            String name = p == null ? "" : p.optString("name");
            if (name.isEmpty()) continue;
            if (s.length() > 0) s.append(", ");
            s.append(name);
        }
        return s.toString();
    }

    // The crew with a job ("Director").
    private static JSONArray job(JSONArray crew, String job) {
        JSONArray out = new JSONArray();
        for (int i = 0; crew != null && i < crew.length(); i++) {
            JSONObject p = crew.optJSONObject(i);
            if (p != null && p.optString("job").equals(job)) out.put(p);
        }
        return out;
    }

    private static boolean same(JSONArray people, int id) {
        for (int i = 0; i < people.length(); i++) {
            JSONObject p = people.optJSONObject(i);
            if (p != null && p.optInt("id") == id) return true;
        }
        return false;
    }

    // A score's text as the worker writes it: one decimal.
    private static String one(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    // The film's IMDb id: on a film's details, on a series' only in its external ids.
    static String imdb(JSONObject m) {
        String id = Film.text(m, "imdb_id");
        JSONObject external = m.optJSONObject("external_ids");
        return id.isEmpty() && external != null ? Film.text(external, "imdb_id") : id;
    }

    // A video's pick order: an official trailer, then any trailer, then a teaser (9: not one of those).
    private static int kind(JSONObject v) {
        String type = v.optString("type");
        return type.equals("Trailer") ? (v.optBoolean("official") ? 0 : 1) : type.equals("Teaser") ? 2 : 9;
    }

    // A family or children's title's rating: the US one, else Britain's ("" none).
    private static String cert(JSONObject m, String type) {
        String us = cert(m, type, "US");
        return us.isEmpty() ? cert(m, type, "GB") : us;
    }

    private static String cert(JSONObject m, String type, String iso) {
        boolean tv = type.equals("tv");
        JSONObject block = m.optJSONObject(tv ? "content_ratings" : "release_dates");
        JSONArray list = block == null ? null : block.optJSONArray("results");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject c = list.optJSONObject(i);
            if (c == null || !c.optString("iso_3166_1").equals(iso)) continue;
            if (tv) return rated(c.optString("rating"));
            JSONArray dates = c.optJSONArray("release_dates");
            List<JSONObject> all = new ArrayList<>();
            for (int j = 0; dates != null && j < dates.length(); j++) {
                if (dates.optJSONObject(j) != null) all.add(dates.optJSONObject(j));
            }
            all.sort(Comparator.comparingInt(d -> Math.abs(d.optInt("type") - 3))); // the cinema release first
            for (JSONObject d : all) {
                if (!rated(d.optString("certification")).isEmpty()) return rated(d.optString("certification"));
            }
            return "";
        }
        return "";
    }

    private static String rated(String certification) {
        return certification.equals("NR") ? "" : certification;
    }

    // Where to watch it in a country (TMDB's watch/providers, JustWatch's data): "On Netflix · Disney+" ("" none).
    // Subscription, free and ad tiers only, JustWatch's order, each service once, its plan or resale dropped.
    private static String where(JSONObject providers, String country) {
        JSONObject results = providers == null ? null : providers.optJSONObject("results");
        JSONObject in = results == null ? null : results.optJSONObject(country);
        if (in == null) return "";
        List<JSONObject> all = new ArrayList<>();
        for (String kind : new String[] {"flatrate", "free", "ads"}) {
            JSONArray a = in.optJSONArray(kind);
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject p = a.optJSONObject(i);
                if (p != null) all.add(p);
            }
        }
        all.sort(Comparator.comparingInt(p -> p.optInt("display_priority", 99)));
        Map<String, String> names = new LinkedHashMap<>();
        for (JSONObject p : all) {
            String base = p.optString("provider_name").trim().replaceAll("(?i)" + TIER, "");
            String name = SERVICE_NAMES.getOrDefault(base, base);
            if (!name.isEmpty()) names.putIfAbsent(name.toLowerCase(Locale.ROOT).replace("+", " plus"), name);
        }
        List<String> top = new ArrayList<>(names.values());
        return top.isEmpty() ? "" : "On " + String.join(" · ", top.subList(0, Math.min(4, top.size())));
    }

    private static final Map<String, String> SERVICE_NAMES = Map.of("Amazon Prime Video", "Prime Video",
        "Disney Plus", "Disney+", "Apple TV Plus", "Apple TV", "Paramount Plus", "Paramount+");

    // A plan, resale or ad tier appended to a service's name, as the worker strips it ("Netflix Standard with Ads").
    private static final String TIER = " (standard |basic )?with ads$| with showtime$| (amazon|apple tv|roku premium) channel$"
        + "|(?<=peacock) premium( plus)?$| essential$| kids$| free$";

    // The answer built in the app, as the connection the request would have used: 200 with the JSON, no address,
    // no socket. Net.open hands it back, so the calls that read, preload or send a body need no branch of their own.
    private static final class Local extends HttpURLConnection {
        private final Function<byte[], LocalMine.Result> answer;
        private ByteArrayOutputStream sent; // the body of a POST
        private LocalMine.Result result;

        Local(String path, Function<byte[], LocalMine.Result> answer) throws IOException {
            super(URI.create("https://workerless.invalid" + path).toURL()); // an absolute one, never opened
            this.answer = answer;
        }

        private LocalMine.Result result() {
            if (result == null) result = answer.apply(sent == null ? null : sent.toByteArray());
            return result;
        }

        private byte[] body() {
            return result().body().getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public OutputStream getOutputStream() {
            sent = new ByteArrayOutputStream();
            return sent;
        }

        @Override
        public InputStream getErrorStream() {
            return result().code() >= 400 ? new ByteArrayInputStream(body()) : null;
        }

        @Override
        public void connect() {
            // nowhere to connect to
        }

        @Override
        public void disconnect() {
        }

        @Override
        public boolean usingProxy() {
            return false;
        }

        @Override
        public int getResponseCode() {
            return result().code();
        }

        @Override
        public String getResponseMessage() {
            return result().code() < 400 ? "OK" : "Error";
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(body());
        }

        @Override
        public int getContentLength() {
            return body().length;
        }

        @Override
        public long getContentLengthLong() {
            return body().length;
        }
    }
}
