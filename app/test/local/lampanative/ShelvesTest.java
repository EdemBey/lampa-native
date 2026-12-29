package local.lampanative;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

class ShelvesTest {
    // What the code made of every list before the rows became data (shelves.golden.tsv, taken from it for two dates): scope, title,
    // path, query, tv, mixed, cub, a tab between
    static final Path GOLDEN = Path.of("app/test/local/lampanative/shelves.golden.tsv");

    private static void line(List<String> out, String scope, Categories.Cat c) {
        out.add(scope + "\t" + c.title() + "\t" + c.path() + "\t" + c.query() + "\t" + c.tv() + "\t" + c.mixed() + "\t" + c.cub());
    }

    private static List<String> today() {
        List<String> out = new ArrayList<>();
        for (Categories.Cat c : Shelves.rows("home", LocalDate.of(2026, 12, 29))) line(out, "home", c);
        for (String d : new String[] {"2026-12-29", "2027-01-01"}) {
            LocalDate day = LocalDate.parse(d);
            for (String k : new String[] {"movie", "tv", "shows", "cartoons", "anime"}) {
                for (Categories.Cat c : Categories.rows(k, day)) line(out, k + " " + d, c);
                if (k.equals("movie") || k.equals("tv")) for (Categories.Cat c : Categories.rows(k, day, true)) line(out, k + " plain " + d, c);
            }
            for (Categories.Cat c : Rus.collections(d)) line(out, "rus " + d, c);
        }
        return out;
    }

    private static void same(List<String> got) throws Exception {
        List<String> want = Files.readAllLines(GOLDEN);
        for (int i = 0; i < Math.max(want.size(), got.size()); i++) {
            assert i < want.size() && i < got.size() && want.get(i).equals(got.get(i)) : "line " + (i + 1) + ":\n" + (i < got.size() ? got.get(i) : null) + "\n" + (i < want.size() ? want.get(i) : null);
        }
    }

    // The requests are what they were byte for byte: Home, every section (the Settings switch on and off), rus, before and after New Year
    void testTheAppsRowsAreWhatTheyWere() throws Exception {
        Shelves.use(List.of());
        same(today());
    }

    // The same through the plugin's own text: the JSON as a JSONObject writes it, which is what a plugin's file holds
    void testThePluginsTextIsTheSame() throws Exception {
        String text = new JSONObject(Shelves.JSON).toString();
        assert text.length() < 16000 : text.length(); // what an index entry's data may hold
        try {
            Shelves.use(List.of("junk", text));
            same(today());
        } finally {
            Shelves.use(List.of());
        }
    }

    private static final String CHANGED = "{\"home\":[{\"title\":\"Cosmos picks\",\"path\":\"discover/movie\",\"query\":\"&with_genres=878&year={year}&without_genres={shows}\"},{\"title\":\"Fresh\",\"path\":\"movie/popular\",\"mixed\":true}],"
        + "\"anime\":[{\"title\":\"Cosmos picks anime\",\"cub\":true,\"tv\":true,\"query\":\"?cat=anime&airdate={year-1}\"}],"
        + "\"rus\":[{\"title\":\"Russian films\",\"path\":\"discover/movie\",\"query\":\"&with_original_language=ru&primary_release_date.lte={today}\"}],"
        + "\"movie\":[{\"title\":\"Popular\",\"path\":\"movie/popular\"},{\"genres\":\"movie\",\"skip\":\"16,28\",\"path\":\"discover/movie\",\"query\":\"&with_genres={genre}\"}],"
        + "\"names\":{\"uk\":{\"Cosmos picks\":\"Космос\",\"Popular\":\"x\"}}}";

    // A plugin's rows go where the app's were: Home, More, sections, rus and the words; none: the app's are back
    void testAPluginsRowsReplaceTheApps() throws Exception {
        LocalDate day = LocalDate.of(2026, 12, 29);
        String was = Lang.code;
        try {
            Shelves.use(List.of("junk", CHANGED));
            List<Categories.Cat> home = Shelves.rows("home", day);
            assert home.size() == 2 && home.get(0).query().equals("&with_genres=878&year=2026&without_genres=10763%7C10764%7C10767") && home.get(1).mixed() : home;
            assert Categories.home("Cosmos picks", day).path().equals("discover/movie") && Categories.home("Popular films") == null : "More follows the rows";
            List<Categories.Cat> anime = Categories.rows("anime", day);
            assert anime.size() == 1 && anime.get(0).url(2).equals("https://tmdb.cub.best/?cat=anime&airdate=2025&page=2") : anime;
            assert Rus.collections("2027-01-01").size() == 1 && Rus.collections("2027-01-01").get(0).query().endsWith("lte=2027-01-01");
            List<String> movie = Categories.rows("movie", day).stream().map(Categories.Cat::title).collect(java.util.stream.Collectors.toList());
            assert movie.size() == 1 + MenuLists.GENRES_MOVIE.length - 2 && !movie.contains("Cartoon") && !movie.contains("Action") && movie.contains("Comedy") : movie;
            assert Categories.rows("tv", day).size() == 3 + MenuLists.GENRES_TV.length - 3 : "a list the plugin leaves out is the app's";
            Lang.code = "uk";
            assert Lang.t("Cosmos picks").equals("Космос") && Lang.t("Popular films").equals(LangUk.TEXT.get("Popular films")) && Lang.t("Popular").equals(LangUk.TEXT.get("Popular"));
        } finally {
            Lang.code = was;
            Shelves.use(List.of());
        }
        assert Lang.names.isEmpty() && Categories.home("Cosmos picks", day) == null && Categories.home("Popular films", day) != null;
        same(today());
    }

    // The plugin of the Kinds changes the rows as it did: the placeholders are read when the rows are made
    void testKindsStillChangeTheRows() throws Exception {
        String kinds = "{\"kinds\":[{\"id\":\"movie\",\"name\":\"Movies\",\"with\":\"\",\"without\":\"16\"},{\"id\":\"tv\",\"name\":\"Series\",\"tv\":true,\"without\":\"16|5\"},"
            + "{\"id\":\"multtv\",\"name\":\"A\",\"tv\":true,\"with\":\"16\",\"keywords\":\"7\"},{\"id\":\"shows\",\"name\":\"S\",\"tv\":true,\"with\":\"5|6\"}]}";
        LocalDate day = LocalDate.of(2026, 12, 29);
        try {
            Kinds.use(List.of(kinds));
            assert Categories.home("Popular TV shows", day).query().endsWith("with_genres=5%7C6") && Categories.home("Popular series", day).query().endsWith("without_genres=16%7C5");
            assert Categories.rows("tv", day).get(0).query().endsWith("without_genres=5%7C6") && Categories.rows("cartoons", day).get(0).query().endsWith("without_keywords=7");
            assert Categories.rows("shows", day).stream().noneMatch(c -> c.query().contains("with_genres=10763"));
        } finally {
            Kinds.use(List.of());
        }
        same(today());
    }

    private static String home(String row) {
        return "{\"home\":[" + row + "]}";
    }

    private static String rows(int n) {
        StringBuilder b = new StringBuilder("{\"movie\":[");
        for (int i = 0; i < n; i++) b.append(i == 0 ? "" : ",").append("{\"title\":\"T").append(i).append("\",\"path\":\"movie/popular\"}");
        return b.append("]}").toString();
    }

    private static String names(int n, String value) {
        StringBuilder b = new StringBuilder("{\"names\":{\"uk\":{");
        for (int i = 0; i < n; i++) b.append(i == 0 ? "" : ",").append("\"T").append(i).append("\":\"").append(value).append('"');
        return b.append("}}}").toString();
    }

    private static final String OK = ok("");

    private static String ok(String extra) {
        return "{\"title\":\"A\",\"path\":\"movie/popular\"" + extra + "}";
    }

    // Someone else's plugin may bring this part: whatever isn't a plain list of TMDB is refused, and the whole data with it
    void testDataThatCantBeUsedIsRefused() {
        String[] good = {home(OK), "{}", "{\"names\":{}}", home("{\"title\":\"A\",\"path\":\"discover/tv\",\"query\":\"&with_genres=16&y={year-3}%7C2&without_keywords={anime}\",\"tv\":true}"),
            home("{\"title\":\"A\",\"cub\":true,\"query\":\"?cat=anime&airdate=2000-2005&vote=6-8\"}"), rows(60), names(200, "words"),
            "{\"tv\":[{\"genres\":\"tv\",\"within\":\"rest\",\"skip\":\"99,10766\",\"path\":\"discover/tv\",\"query\":\"&with_genres={genre}\"}]}"};
        String[] bad = {"", "junk", "[]", "{\"home\":\"x\"}", "{\"home\":[]}", "{\"home\":null,\"movie\":{}}", home("1"), home("[]"), home(OK + "," + OK), home(OK.replace("\"A\"", "\"\"")),
            home(OK.replace("\"A\"", "\" \"")), home(OK.replace("\"A\"", "\"" + "x".repeat(61) + "\"")), home(OK.replace("\"A\"", "\"a\\nb\"")), home(OK.replace("\"A\"", "\"a\\u0007\"")),
            home(OK.replace("\"A\"", "7")), home("{\"path\":\"movie/popular\"}"), home(OK.replace("movie/popular", "Movie/popular")), home(OK.replace("movie/popular", "movie/popular?x=1")),
            home(OK.replace("movie/popular", "movie//popular")), home(OK.replace("movie/popular", "movie/550")), home(OK.replace("movie/popular", "/movie")), home(OK.replace("movie/popular", "")),
            home(OK.replace("movie/popular", "mine:continue")), home(OK.replace("movie/popular", "https://example.com/x")),
            home(ok(",\"cub\":true")), home(OK + ",{\"title\":\"B\",\"cub\":true,\"path\":\"x\",\"query\":\"?cat=anime\"}"),
            home(q("sort_by=x")), home(q("&api_key=1")), home(q("&a=1&include_adult=true")), home(q("&page=2")), home(q("&language=ru")), home(q("&without_keywords=1,2")), home(q("&with_genres=18&without_keywords={anime}")), home(q("&with_genres=16&with_genres=18&without_keywords={anime}")), home(q("&x=" + "1".repeat(400))),
            home(q("&without_keywords={anime}1")), home(q("&without_keywords=")), home(q("&x=a b")), home(q("&x=a|b")), home(q("&x=<b>")), home(q("&x=%7")), home(q("&X=1")),
            home(q("&x=1?y=2")), home(q("&x={foo}")), home(q("&x={year+1}")), home(q("&x={today-1}")), home(q("&x={genre}")), home(q("&x={year")), home(q("&x={Year}")), home(q("&x={year-123}")),
            home("{\"title\":\"A\",\"cub\":true,\"query\":\"&cat=anime\"}"), home("{\"title\":\"A\",\"cub\":true,\"query\":\"?x=anime\"}"), home("{\"title\":\"A\",\"cub\":true,\"query\":\"\"}"),
            home("{\"title\":\"A\",\"cub\":true,\"query\":\"?cat=anime&api_key=1\"}"), home("{\"title\":\"A\",\"cub\":true,\"query\":\"?cat=anime&page=2\"}"),
            home(ok(",\"tv\":\"yes\"")), home(ok(",\"mixed\":1")), home(ok(",\"query\":5")),
            home("{\"genres\":\"movie\",\"path\":\"discover/movie\",\"query\":\"&with_genres={genre}\"}"), // a row per genre is no row of Home
            "{\"movie\":[{\"genres\":\"anime\",\"path\":\"discover/movie\",\"query\":\"&with_genres={genre}\"}]}", "{\"movie\":[{\"genres\":\"movie\",\"path\":\"discover/movie\",\"query\":\"&x=1\"}]}",
            "{\"movie\":[{\"genres\":\"movie\",\"title\":\"A\",\"path\":\"discover/movie\",\"query\":\"&with_genres={genre}\"}]}",
            "{\"movie\":[{\"genres\":\"movie\",\"within\":\"rest\",\"path\":\"discover/movie\",\"query\":\"&with_genres={genre}\"}]}",
            "{\"tv\":[{\"genres\":\"tv\",\"within\":\"all\",\"path\":\"discover/tv\",\"query\":\"&with_genres={genre}\"}]}",
            "{\"tv\":[{\"genres\":\"tv\",\"skip\":\"1|2\",\"path\":\"discover/tv\",\"query\":\"&with_genres={genre}\"}]}", "{\"tv\":[{\"title\":\"A\",\"within\":\"rest\",\"path\":\"discover/tv\"}]}",
            "{\"tv\":[{\"title\":\"A\",\"skip\":\"1\",\"path\":\"discover/tv\"}]}", rows(61), "{\"movie\":[" + OK + ",{\"genres\":\"movie\",\"path\":\"a\",\"query\":\"&g={genre}\"},{\"genres\":\"movie\",\"path\":\"a\",\"query\":\"&g={genre}\"},{\"genres\":\"movie\",\"path\":\"a\",\"query\":\"&g={genre}\"},{\"genres\":\"movie\",\"path\":\"a\",\"query\":\"&g={genre}\"}]}",
            names(201, "words"), names(1, "x".repeat(81)), names(1, ""), names(1, "a\\nb"), names(1, "a\\u202ab"), "{\"names\":{\"ukr\":{\"A\":\"b\"}}}", "{\"names\":{\"UK\":{\"A\":\"b\"}}}", "{\"names\":[]}", "{\"names\":{\"uk\":[]}}", "{\"names\":{\"uk\":{\"A\":5}}}",
            "{\"names\":{\"uk\":{\"" + "x".repeat(61) + "\":\"b\"}}}", "{\"names\":{\"a\":{},\"b\":{},\"c\":{},\"d\":{},\"e\":{},\"f\":{},\"g\":{},\"h\":{},\"i\":{}}}"};
        Shelves.Data base = Shelves.parse(Shelves.JSON, null);
        assert base != null && base.lists().keySet().equals(java.util.Set.copyOf(Shelves.LISTS));
        for (String g : good) assert Shelves.parse(g, base) != null : g;
        for (String b : bad) assert Shelves.parse(b, base) == null : b;
        assert Shelves.parse("{}", null) == null : "no list to fall back on";
    }

    private static String q(String query) {
        return home("{\"title\":\"A\",\"path\":\"discover/tv\",\"query\":\"" + query + "\"}");
    }

    // The first plugin that can be read wins, and one that can't is left behind
    void testTheFirstReadableOneWins() {
        try {
            Shelves.use(List.of("junk", home("{\"title\":\"One\",\"path\":\"movie/popular\"}"), home("{\"title\":\"Two\",\"path\":\"movie/popular\"}")));
            assert Shelves.rows("home", LocalDate.of(2026, 12, 29)).get(0).title().equals("One");
            Shelves.use(List.of("junk"));
            assert Shelves.rows("home", LocalDate.of(2026, 12, 29)).get(0).title().equals("Today in trend");
        } finally {
            Shelves.use(List.of());
        }
    }
}
