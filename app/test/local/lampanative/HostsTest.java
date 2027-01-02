package local.lampanative;

import java.util.List;
import java.util.Map;

// The addresses of the services (Hosts): the built-ins are what the app asked before they became data, a plugin's data replaces
// them where they are used, and data that can't be trusted is refused whole. Each test puts the built-ins back.
class HostsTest {
    private static String one(String name, String address) {
        return "{\"hosts\":{\"" + name + "\":\"" + address + "\"}}";
    }

    void testBuiltInsAreTheFormerAddresses() {
        Hosts.use(List.of());
        Map<Hosts, String> was = Map.ofEntries(
            Map.entry(Hosts.CUB, "https://cub.best/api/"), Map.entry(Hosts.CUB_ACTIVATE, "https://cub.red/activate"),
            Map.entry(Hosts.CUB_TMDB, "https://tmdb.cub.best/"), Map.entry(Hosts.CUB_GEO, "https://geo.cub.best"),
            Map.entry(Hosts.TMDB_PROXY, "https://apitmdb.cub.best/3/"), Map.entry(Hosts.KINOBOX, "https://api.kinobox.tv/api/players?"),
            Map.entry(Hosts.ALLOHA, "https://api.alloha.tv/"), Map.entry(Hosts.ALLOHA_MIRROR, "https://api.apbugall.org/"),
            Map.entry(Hosts.ALLOHA_PARENT, "https://on.kinohub.vip"), Map.entry(Hosts.KP_API, "https://kinopoiskapiunofficial.tech/"),
            Map.entry(Hosts.KP_XML, "https://rating.kinopoisk.ru/"), Map.entry(Hosts.KP_TABLE, "https://edembey.github.io/kp-mirror/i/"),
            Map.entry(Hosts.KP_LISTS, "https://edembey.github.io/kp-mirror/lists/"),
            Map.entry(Hosts.SHIKIMORI, "https://shikimori.io/api/animes"), Map.entry(Hosts.YANI_MIRROR, "https://edembey.github.io/yani-mirror/"),
            Map.entry(Hosts.ARM, "https://arm.haglund.dev/api/v2/ids"), Map.entry(Hosts.KITSU, "https://kitsu.app/api/edge/mappings"),
            Map.entry(Hosts.COLLECTIONS, "https://edembey.github.io/lampax-collections/"),
            Map.entry(Hosts.WIKIPEDIA, "https://en.wikipedia.org/w/api.php"), Map.entry(Hosts.SPEED, "https://speed.cloudflare.com/__down"),
            Map.entry(Hosts.ANISKIP, "https://api.aniskip.com/v2/skip-times/"), Map.entry(Hosts.THEINTRODB, "https://api.theintrodb.org/v4/media"),
            Map.entry(Hosts.INTRODB, "https://api.introdb.app/segments"));
        assert was.size() == Hosts.values().length : "a name without its former address here";
        for (Hosts h : Hosts.values()) assert h.url().equals(was.get(h)) && h.fits(h.own) : h;
        assert Hosts.mirrors().equals(List.of("imagetmdb.com/", "nl.imagetmdb.com/", "de.imagetmdb.com/", "pl.imagetmdb.com/", "lampa.byskaz.ru/tmdb/img/"));
        assert Hosts.apiMirrors().equals(List.of("apitmdb.cub.best/3/", "apitmdb.cub.black/3/", "apitmdb.cubnotrip.top/3/", "apitmdb.durex.monster/3/"));
        // what the code builds from them, written out as it was
        assert Net.speedUrl().equals("https://speed.cloudflare.com/__down?bytes=25000000");
        assert Yani.armUrl(5).equals("https://arm.haglund.dev/api/v2/ids?source=myanimelist&id=5");
        assert MenuLists.releasesUrl(3).equals("https://tmdb.cub.best/?sort=releases&results=20&page=3");
        assert MenuLists.collectionsUrl(1, null).equals("https://cub.best/api/collections/list?category=new&page=1");
        assert MenuLists.collectionPage(7, 2, null).equals("https://tmdb.cub.best/collections/7?page=2");
        assert LgbtBlock.url().equals("https://tmdb.cub.best/lgbt.json");
        assert AllohaApi.playersUrl("kinopoisk=1", 7).equals("https://api.kinobox.tv/api/players?kinopoisk=1&ts=7");
        assert AllohaApi.searchUrl("t", "kinopoisk=1").equals("https://api.alloha.tv/?token=t&kp=1");
        assert YaniMirror.url("a/001.json").equals("https://edembey.github.io/yani-mirror/a/001.json");
        assert ListSource.TRAKT.collections(2).equals("https://edembey.github.io/lampax-collections/collections/2.json");
        assert Cub.code("{\"device_code\":\"d\",\"user_code\":\"u\"}").site().equals("cub.red/activate");
    }

    void testBuiltInsPassTheirOwnCheck() {
        StringBuilder all = new StringBuilder("{\"hosts\":{");
        for (Hosts h : Hosts.values()) all.append(h.ordinal() > 0 ? "," : "").append('"').append(h.key).append("\":\"").append(h.own).append('"');
        Hosts.Data d = Hosts.parse(all.append("}}").toString());
        assert d != null && d.hosts().size() == Hosts.values().length && d.mirrors().equals(Hosts.mirrors());
        assert Hosts.parse("{}") != null && Hosts.parse("{}").hosts().isEmpty() : "a plugin may bring one part of it";
        assert Hosts.PART.equals("hosts");
    }

    void testPluginDataReplacesWhereItIsUsed() throws Exception {
        try {
            Hosts.use(List.of("{\"hosts\":{\"cub\":\"https://c.example.com/api/\",\"cub_tmdb\":\"https://t.example.com/\","
                + "\"cub_activate\":\"https://c.example.com/activate\",\"kp_api\":\"https://kp.example.org/\",\"kp_xml\":\"https://x.example.org/\","
                + "\"kp_table\":\"https://kp.example.org/t/\",\"alloha\":\"https://a.example.net/\",\"alloha_mirror\":\"https://m.example.net/\","
                + "\"kinobox\":\"https://k.example.net/p?\",\"yani_mirror\":\"https://y.example.net/m/\",\"collections\":\"https://l.example.net/c/\","
                + "\"speed\":\"https://s.example.net/d\",\"arm\":\"https://arm.example.net/ids\",\"shikimori\":\"https://s.example.org/a\"}}"));
            assert MenuLists.collectionsUrl(1, null).equals("https://c.example.com/api/collections/list?category=new&page=1");
            assert MenuLists.releasesUrl(2).equals("https://t.example.com/?sort=releases&results=20&page=2");
            assert MenuLists.collectionPage(7, 2, null).equals("https://t.example.com/collections/7?page=2");
            assert LgbtBlock.url().equals("https://t.example.com/lgbt.json");
            assert Categories.rows("anime", java.time.LocalDate.of(2026, 12, 14)).get(0).url(1).startsWith("https://t.example.com/?cat=anime");
            assert Cub.code("{\"device_code\":\"d\",\"user_code\":\"u\"}").site().equals("c.example.com/activate");
            assert KpRatings.byImdbUrl("tt1").equals("https://kp.example.org/api/v2.2/films?imdbId=tt1");
            assert KpRatings.xmlUrl(5).equals("https://x.example.org/5.xml");
            assert KpRatings.tableUrl("tt5").equals("https://kp.example.org/t/005.json");
            assert AllohaApi.searchUrl("t", "kinopoisk=1").equals("https://a.example.net/?token=t&kp=1");
            assert AllohaApi.playersUrl("imdb=tt1", 9).equals("https://k.example.net/p?imdb=tt1&ts=9");
            assert YaniMirror.url("a/1.json").equals("https://y.example.net/m/a/1.json");
            assert ListSource.TRAKT.collections(3).equals("https://l.example.net/c/collections/3.json") && TraktRows.listPage(5, 2).equals("https://l.example.net/c/list/5/2.json");
            assert Net.speedUrl().equals("https://s.example.net/d?bytes=25000000");
            assert Yani.armUrl(5).equals("https://arm.example.net/ids?source=myanimelist&id=5");
            assert Shikimori.searchUrl("x", true).startsWith("https://s.example.org/a?limit=10");
            assert Hosts.CUB_GEO.url().equals("https://geo.cub.best") : "a name the data left out stays the built-in one";
            assert Hosts.mirrors().size() == 5;
        } finally {
            Hosts.use(List.of());
        }
        assert MenuLists.releasesUrl(1).startsWith("https://tmdb.cub.best/") && KpRatings.xmlUrl(5).equals("https://rating.kinopoisk.ru/5.xml");
    }

    void testTheFirstReadableDataWins() {
        try {
            Hosts.use(List.of("junk", one("cub", "http://evil.example.com/"), one("cub", "https://one.example.com/"), one("cub", "https://two.example.com/")));
            assert Hosts.CUB.url().equals("https://one.example.com/");
            Hosts.use(List.of("junk", one("cub", "http://evil.example.com/")));
            assert Hosts.CUB.url().equals("https://cub.best/api/") : "none can be read: the built-ins";
            Hosts.use(List.of(one("cub", "https://one.example.com/")));
            Hosts.use(List.of());
            assert Hosts.CUB.url().equals("https://cub.best/api/") : "the plugin turned off";
        } finally {
            Hosts.use(List.of());
        }
    }

    void testWhatIsNotKnownIsLeftOut() {
        Hosts.Data d = Hosts.parse("{\"hosts\":{\"newer\":\"not an address at all\",\"cub\":\"https://c.example.com/api/\"},\"future\":1}");
        assert d != null && d.hosts().equals(Map.of("cub", "https://c.example.com/api/")) : d;
    }

    void testBadAddressesAreRefused() {
        String[] bad = {"", " https://cub.best/api/", "http://cub.best/api/", "ftp://cub.best/api/", "//cub.best/api/", "HTTPS://cub.best/api/",
            "https://cub.best@evil.com/", "https://user:pw@cub.best/api/", "https://cub.best:8443/api/", "https://cub.best:/api/",
            "https://localhost/api/", "https://cub/api/", "https://127.0.0.1/api/", "https://1.2.3.4/api/", "https://[::1]/api/",
            "https://cub.best/../api/", "https://cub.best/api/../", "https://cub.best/./", "https://cub..best/api/", "https://.cub.best/api/",
            "https://cub.best./api/", "https://-cub.best/api/", "https://cub.best/a b/", "https://cub.best/a\\b/", "https://cub.best/a\tb/",
            "https://cub.best/%41/", "https://cub.best/api", "https://cub.best", "https://cub.best/?x=", "https://cub.best/api/?x=1/",
            "https://cub.best/#f/", "https://cub.best/a#b/", "https://cub.best//api/", "https:///api/", "https://cub.best/a;b/",
            "https://" + "a".repeat(200) + ".example.com/", "https://cub.best/" + "a/".repeat(100)};
        for (String b : bad) {
            assert Hosts.parse(one("cub", b.replace("\\", "\\\\").replace("\t", "\\t"))) == null : "[" + b + "]";
            assert !Hosts.CUB.fits(b) : "[" + b + "]";
        }
        // it must end as the built-in one does: the code appends to it
        assert !Hosts.CUB_GEO.fits("https://geo.cub.best/") && Hosts.CUB_GEO.fits("https://geo.example.com");
        assert !Hosts.SPEED.fits("https://s.example.com/d?bytes=1") && !Hosts.SPEED.fits("https://s.example.com/d/");
        assert !Hosts.KINOBOX.fits("https://k.example.com/p") && !Hosts.KINOBOX.fits("https://k.example.com/p?x=1") && Hosts.KINOBOX.fits("https://k.example.com/p?");
        assert Hosts.CUB.fits("https://cub.best/") && Hosts.CUB.fits("https://a-b.cub.best/api/v2/_x~y.z/");
        // a known name that is not a text, and a part that is not a table
        for (String data : new String[] {"{\"hosts\":{\"cub\":5}}", "{\"hosts\":{\"cub\":null}}", "{\"hosts\":{\"cub\":{}}}", "{\"hosts\":[]}",
            "{\"hosts\":\"https://cub.best/\"}", "{\"hosts\":null}", "[]", "junk", "", "{\"mirrors\":\"imagetmdb.com/\"}"}) {
            assert Hosts.parse(data) == null : data;
        }
        assert Hosts.parse(null) == null;
        // one bad name refuses the whole data, the good ones with it
        assert Hosts.parse("{\"hosts\":{\"cub\":\"https://c.example.com/api/\",\"kp_api\":\"http://kp.example.org/\"}}") == null;
    }

    void testBadMirrorsAreRefused() {
        String thirteen = "[\"a1.example.com/\",\"a2.example.com/\",\"a3.example.com/\",\"a4.example.com/\",\"a5.example.com/\",\"a6.example.com/\","
            + "\"a7.example.com/\",\"a8.example.com/\",\"a9.example.com/\",\"b1.example.com/\",\"b2.example.com/\",\"b3.example.com/\",\"b4.example.com/\"]";
        String[] bad = {"[]", thirteen, "[\"a.example.com/\",\"a.example.com/\"]", "[\"a.example.com\"]", "[\"https://a.example.com/\"]", "[\"a/\"]",
            "[\"a.example.com:8080/\"]", "[\"user@a.example.com/\"]", "[\"a.example.com/?x=\"]", "[\"a.example.com/../\"]", "[\"\"]", "[\"/\"]",
            "[5]", "[null]", "[\"ok.example.com/\",\"bad host.example.com/\"]", "[\"a.example.com//\"]"};
        for (String b : bad) assert Hosts.parse("{\"mirrors\":" + b + "}") == null && Hosts.parse("{\"api_mirrors\":" + b + "}") == null : b;
        Hosts.Data d = Hosts.parse("{\"mirrors\":[\"a.example.com/\",\"b.example.com/tmdb/img/\"]}");
        assert d != null && d.mirrors().equals(List.of("a.example.com/", "b.example.com/tmdb/img/")) && d.hosts().isEmpty();
        assert Hosts.parse("{\"mirrors\":" + thirteen.replace(",\"b4.example.com/\"", "") + "}") != null : "twelve are enough";
    }

    void testMirrorsOfAPluginAreTheProxys() {
        try {
            TmdbProxy.reset();
            Hosts.use(List.of("{\"hosts\":{\"tmdb_proxy\":\"https://p.example.com/3/\"},\"mirrors\":[\"a.example.com/\",\"b.example.com/img/\"]}"));
            String[] saved = {""};
            TmdbProxy.install(() -> "ru");
            assert TmdbProxy.url("https://api.themoviedb.org/3/movie/1?api_key=k").equals("https://p.example.com/3/movie/1?api_key=k&email=");
            assert TmdbProxy.url("https://image.tmdb.org/t/p/w300/a.jpg").equals("https://a.example.com/t/p/w300/a.jpg?email=");
            TmdbProxy.IMAGES.install(u -> u.startsWith("https://b.example.com/img/t/p/"), "", m -> saved[0] = m, true);
            assert TmdbProxy.url("https://image.tmdb.org/t/p/w300/a.jpg").equals("https://b.example.com/img/t/p/w300/a.jpg?email=");
            assert saved[0].equals("b.example.com/img/");
            // the API's spare proxies are the plugin's too, behind tmdb_proxy; the built-in ones are then not asked
            TmdbProxy.reset();
            Hosts.use(List.of("{\"hosts\":{\"tmdb_proxy\":\"https://p.example.com/3/\"},\"api_mirrors\":[\"q.example.com/3/\"]}"));
            assert Hosts.apiMirrors().equals(List.of("p.example.com/3/", "q.example.com/3/")) && Hosts.mirrors().size() == 5;
            TmdbProxy.APIS.install(u -> u.startsWith("https://q.example.com/3/movie/"), "", m -> saved[0] = m, false);
            assert TmdbProxy.url("https://api.themoviedb.org/3/movie/1?api_key=k").equals("https://q.example.com/3/movie/1?api_key=k&email=");
            assert saved[0].equals("q.example.com/3/");
            // the next start's list (a plugin updated) has no such mirror: the saved one isn't asked
            TmdbProxy.reset();
            Hosts.use(List.of("{\"mirrors\":[\"c.example.com/\"]}"));
            TmdbProxy.install(() -> "ru");
            TmdbProxy.IMAGES.install(u -> false, "b.example.com/img/", m -> { }, true);
            assert TmdbProxy.IMAGES.host().equals("c.example.com/");
        } finally {
            Hosts.use(List.of());
            TmdbProxy.reset();
        }
    }
}
