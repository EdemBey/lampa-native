package local.lampanative;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

class TorBoxRowsTest {
    static final String A = "9c1cf8aa4f0a00fda70d149238e7d0fe0b352a00", B = "1111111111111111111111111111111111111111";

    // Made-up streams, shaped as Torrentio sends them with a TorBox key (infoHash and fileIdx stripped).
    static JSONArray streams() throws Exception {
        return new JSONArray("""
            [{"name": "Torrentio\\n4k", "title": "Dune.Part.Two.2160p.REMUX.HDR.Atmos.mkv\\n\\uD83D\\uDC64 359 \\uD83D\\uDCBE 69.35 GB \\u2699\\uFE0F Rutracker\\n\\uD83C\\uDDF7\\uD83C\\uDDFA",
              "url": "https://torrentio.strem.fun/resolve/torbox/KEY123/9C1CF8AA4F0A00FDA70D149238E7D0FE0B352A00/null/undefined/Dune.mkv"},
             {"name": "Torrentio\\n1080p", "title": "Dune.1080p.WEB\\n\\uD83D\\uDC64 12 \\uD83D\\uDCBE 4.2 GB \\u2699\\uFE0F YTS",
              "behaviorHints": {"bingeGroup": "torrentio|1111111111111111111111111111111111111111", "filename": "Dune.1080p.mp4"}},
             {"name": "no hash", "title": "x", "url": "https://cdn.example.com/plain.mp4"},
             {"name": "dup", "infoHash": "9c1cf8aa4f0a00fda70d149238e7d0fe0b352a00", "fileIdx": 4, "title": "dup",
              "behaviorHints": {"filename": "Other.mkv"}, "url": "https://x.example/d.mkv"}]""");
    }

    void testMagnetWithoutKey() {
        String m = TorBoxRows.magnet(A, 4, "Dune S01E05.mkv");
        assert m.startsWith("magnet:?xt=urn:btih:" + A + "&dn=Dune+S01E05.mkv&tr=http%3A%2F%2Ftracker.opentrackr.org") : m;
        assert m.endsWith("&so=4") : "the episode's file of a pack: " + m;
        assert TorBoxRows.magnet(A, -1, "").equals("magnet:?xt=urn:btih:" + A
            + "&tr=http%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce") : "no file, no name: as TorBox's createtorrent sent it";
    }

    void testMagnetStart() {
        String[] at = TorBoxRows.magnetStart(TorBoxRows.magnet(A, 4, "Dune S01E05.mkv"));
        assert at != null && at[0].equals(A) && at[1].equals("4") && at[2].equals("Dune S01E05.mkv") : java.util.Arrays.toString(at);
        assert TorBoxRows.magnetStart(TorBoxRows.magnet(A, -1, "Dune.mkv")) == null : "no file index: DDD starts at its first";
        assert TorBoxRows.magnetStart(TorBoxRows.magnet(A, 2, "")) == null : "no name: no address DDD would match";
    }

    static Releases.Release rel(String hash, int file, String name, String title, String size, double bytes, int seeders, String tracker,
                                 List<String> langs, boolean lacks, String link, String... badges) {
        Releases.Tags tags = new Releases.Tags("4K", "4K", List.of(), "", false, "", "", langs, List.of(), List.of(), List.of(),
            List.of(), "", List.of(), false);
        return new Releases.Release(hash, file, name, title, size, bytes, seeders, 0, tracker, "", langs, List.of(badges), tags, lacks, link);
    }

    void testWithEpisode() {
        Releases.Release six = rel(A, -1, "", "Show (1 сезон) [+6 серия]", "", 0, 0, "", List.of(), false, "");
        Releases.Release seven = rel(A, -1, "", "Show (1 сезон) [+6 серия]", "", 0, 0, "", List.of(), true, "");
        assert TorBoxRows.withEpisode(List.of(seven), null, 1, 7).isEmpty() : "by the name";
        assert TorBoxRows.withEpisode(List.of(six), Map.of(), 1, 6).size() == 1;
        var files = List.of(new TorBoxRows.TFile(0, "Show/S01E06.mkv", "", 1), new TorBoxRows.TFile(1, "Show/S01E07.mkv", "", 1));
        assert TorBoxRows.withEpisode(List.of(seven), Map.of(A, files), 1, 7).size() == 1 : "the files outrank the name";
        assert TorBoxRows.withEpisode(List.of(seven), Map.of(A, files), 1, 8).isEmpty();
    }

    void testPageShape() throws Exception {
        Releases.Release a = rel(A, 4, "Other.mkv", "Dune.Part.Two.2160p.REMUX.HDR.Atmos.mkv", "69.35 GB", 0, 359, "Rutracker",
            List.of("RU"), false, "https://torrentio.strem.fun/resolve/torbox/KEY/9c1cf8aa4f0a00fda70d149238e7d0fe0b352a00/x.mkv", "4K", "HDR");
        Releases.Release b = rel(B, -1, "Dune.1080p.mp4", "Dune.1080p.WEB", "4.2 GB", 0, 12, "YTS", List.of("EN"), false, "", "1080p");
        List<Releases.Release> e = List.of(b, a);
        String json = TorBoxRows.page(e, Set.of(), 0, h -> Set.of());
        assert !json.contains("KEY") && !json.contains("/resolve/") : "the link holds the user's key: the screens never get it";
        Sources.Page p = Sources.parse(json); // the screens' own parser reads it
        assert p.total() == 2 && p.next() == 0 : p;
        assert p.streams().get(0).hash().equals(A) : "biggest first";
        assert p.streams().get(0).cached() == 1 : "a row with Torrentio's link shows cached";
        assert p.streams().get(1).cached() == 0 : "TorBox says no, and no link";
        assert p.streams().get(1).title().equals("Dune.1080p.mp4") && p.streams().get(1).audio() == null;
        assert p.streams().get(1).release() != null && p.streams().get(1).release().tags().quality().equals("4K");
        assert p.languages().size() == 2;
        assert p.streams().get(1).raw().startsWith("Dune.1080p.WEB") && p.streams().get(1).tagged().equals(p.streams().get(1).raw()) : "Torrentio's title rides along";
        JSONObject ru = new JSONObject(TorBoxRows.page(e, Set.of("RU"), 0, h -> null));
        assert ru.getInt("total") == 1 && ru.getJSONArray("streams").getJSONArray(0).getInt(8) == 1;
        assert new JSONObject(TorBoxRows.page(e, Set.of("EN"), 0, h -> null)).getJSONArray("streams").getJSONArray(0).getInt(8) == -1 : "unknown";
    }

    static List<TorBoxRows.TFile> pack() {
        return List.of(new TorBoxRows.TFile(0, "Show/Show.S01E01.mkv", "Show.S01E01.mkv", 900),
            new TorBoxRows.TFile(1, "Show/Show.S01E02.mkv", "Show.S01E02.mkv", 800),
            new TorBoxRows.TFile(2, "Show/Show.S01E03.mkv", "Show.S01E03.mkv", 1000),
            new TorBoxRows.TFile(3, "Show/Sample/sample.mkv", "sample.mkv", 5000),
            new TorBoxRows.TFile(4, "Show/readme.txt", "readme.txt", 9000));
    }

    void testFilmPick() {
        List<TorBoxRows.TFile> f = pack();
        assert TorBoxRows.pick(f, -1, "Show.S01E02.mkv").id() == 1 : "by name";
        assert TorBoxRows.pick(f, 1, "").id() == 1 : "by index";
        assert TorBoxRows.pick(f, -1, "").id() == 2 : "the biggest video, no sample";
        assert TorBoxRows.pick(f, 4, "").id() == 2 : "an index that isn't a video";
    }

    void testMatchEpisodeFile() {
        java.util.function.BiFunction<String, int[], Boolean> hit = (name, se) -> TorBoxRows.matchEpisode(
            List.of(new TorBoxRows.TFile(0, "d/" + name, "", 1)), se[0], se[1]) != null;
        assert hit.apply("Show.S01E02.1080p.mkv", new int[] {1, 2}) && hit.apply("show s1 e02.mkv", new int[] {1, 2});
        assert !hit.apply("Show.S01E12.mkv", new int[] {1, 2}) : "E12 is not E2";
        assert !hit.apply("Show.S02E02.mkv", new int[] {1, 2});
        assert hit.apply("Show 1x02.mkv", new int[] {1, 2});
        assert hit.apply("Show Серия 2.mkv", new int[] {1, 2}) && hit.apply("Show 2 серия.mkv", new int[] {1, 2});
        assert hit.apply("Show - 02 - Title.mkv", new int[] {1, 2}) && hit.apply("[Group] Show [02] [720p].mkv", new int[] {1, 2});
        assert !hit.apply("Show.2.0.1080p.x265.mkv", new int[] {1, 2}) : "2.0 and x265 are not an episode";
        assert !hit.apply("Show.S01E02.mkv", new int[] {0, 2});
    }

    // In a pack, the most specific pattern wins across all the files; "Season 2" is not episode 2; "02.mkv" is episode 2,
    // "020" and "02.5" are not
    void testMatchEpisodeInAPack() {
        java.util.function.BiFunction<String[], int[], Integer> idOf = (names, se) -> {
            List<TorBoxRows.TFile> f = new java.util.ArrayList<>();
            for (int i = 0; i < names.length; i++) f.add(new TorBoxRows.TFile(i + 1, "d/" + names[i], "", 1));
            TorBoxRows.TFile m = TorBoxRows.matchEpisode(f, se[0], se[1]);
            return m == null ? null : m.id();
        };
        String[] anime = {"[G] Show Season 2 - 01.mkv", "[G] Show Season 2 - 02.mkv", "[G] Show Season 2 - 03.mkv"};
        assert idOf.apply(anime, new int[] {2, 2}) == 2 : "the 2 of Season 2 is not the episode";
        assert idOf.apply(anime, new int[] {2, 1}) == 1;
        assert idOf.apply(new String[] {"Show - 01.mkv", "Show - 02.mkv"}, new int[] {1, 2}) == 2 : "a number before the extension";
        assert idOf.apply(new String[] {"Show - 020.mkv", "Show - 02.5.mkv", "Show - 02.mkv"}, new int[] {1, 2}) == 3;
        assert idOf.apply(new String[] {"Show - 02 - extra.mkv", "Show.S01E02.mkv"}, new int[] {1, 2}) == 2 : "SxxEyy beats a bare number";
        assert idOf.apply(new String[] {"[Grp] Show - 02 [1080p].mkv", "Extras/NCOP 02.mkv"}, new int[] {1, 2}) == 1 : "the episode, not the opening";
        assert idOf.apply(new String[] {"[E] Slime 2nd Season - 01 [1080p].mkv", "[E] Slime 2nd Season - 02 [1080p].mkv"}, new int[] {2, 2}) == 2
            : "the episode after a season word and a dash";
        assert idOf.apply(new String[] {"[G] Show - 01v2.mkv", "[G] Show - 02v2.mkv"}, new int[] {1, 2}) == 2 : "a v2 re-release";
        // the file's own folder names its season: another season's 02 is not this one's
        java.util.function.BiFunction<String[], int[], Integer> pathOf = (paths, se) -> {
            List<TorBoxRows.TFile> f = new java.util.ArrayList<>();
            for (int i = 0; i < paths.length; i++) f.add(new TorBoxRows.TFile(i + 1, paths[i], "", 1));
            TorBoxRows.TFile m = TorBoxRows.matchEpisode(f, se[0], se[1]);
            return m == null ? null : m.id();
        };
        String[] seasons = {"Show/Season 1/02.mkv", "Show/Season 2/02.mkv"};
        assert pathOf.apply(seasons, new int[] {2, 2}) == 2 : "Season 2's folder";
        assert pathOf.apply(seasons, new int[] {1, 2}) == 1;
        assert pathOf.apply(seasons, new int[] {3, 2}) == null : "no folder of season 3";
        assert pathOf.apply(new String[] {"Show/S01/02.mkv", "Show/2 сезон/02.mkv"}, new int[] {2, 2}) == 2;
        assert pathOf.apply(new String[] {"Show.S01-S03/02.mkv"}, new int[] {2, 2}) == 1 : "a folder of several seasons names none";
        assert pathOf.apply(new String[] {"Show.S01-04/Show.S03E04.mkv", "Show.S01-04/Show.S03E05.mkv"}, new int[] {3, 5}) == 2 : "one root folder filters nothing";
        assert pathOf.apply(new String[] {"Show S2/Show S2 - 01.mkv", "Show S2/Show S2 - 02.mkv"}, new int[] {1, 2}) == 2 : "a sequel the card numbers as season 1";
    }

    void testEpisodePick() {
        List<TorBoxRows.TFile> f = pack();
        assert TorBoxRows.pickEpisode(f, 1, 2, "").id() == 1 : "the episode asked for, not the biggest";
        assert TorBoxRows.pickEpisode(f, 1, 9, "Show.S01E03.mkv").id() == 2 : "else Torrentio's file";
        assert TorBoxRows.pickEpisode(f, 1, 9, "") == null : "a pack with no such episode: an error, not the first file";
        List<TorBoxRows.TFile> one = List.of(new TorBoxRows.TFile(0, "x.mkv", "x.mkv", 5));
        assert TorBoxRows.pickEpisode(one, 1, 9, "").id() == 0 : "a single video plays";
    }

    void testEpisodesAreTheWholePack() {
        List<TorBoxRows.TFile> f = pack();
        List<TorBoxRows.Ep> eps = TorBoxRows.episodes(f, f.get(1));
        assert eps.size() == 3 && eps.get(0).episode() == 1 && eps.get(2).episode() == 3 : "earlier ones too: " + eps;
        assert TorBoxRows.episodes(f, f.get(4)).isEmpty() : "no episode in its name";
    }

    void testFilmPlaysTorrentiosLink() throws Exception {
        Releases.Release a = rel(A, 0, "", "Dune", "4 GB", 0, 1, "x", List.of("EN"), false, "https://torrentio.strem.fun/resolve/torbox/KEY/9c1cf8aa4f0a00fda70d149238e7d0fe0b352a00/x.mkv");
        TorBoxRows.page(List.of(a), Set.of(), 0, h -> null);
        assert TorBoxRows.DIRECT.get(A).startsWith("https://torrentio.strem.fun/resolve/") : "what /play of a film hands to DDD";
    }

    void testRedact() {
        assert TorBoxRows.redact("GET /torbox=SECRET/stream/movie/tt1.json").equals("GET /torbox=***/stream/movie/tt1.json");
        assert TorBoxRows.redact("requestdl?token=SECRET&torrent_id=1").equals("requestdl?token=***&torrent_id=1");
    }

    void testKitsu() {
        // Kitsu's mapping of a MAL id (Naruto's OVA 1074 is Kitsu's 960); none: 0
        JSONObject m = new JSONObject("{\"data\":[{\"id\":\"1\",\"type\":\"mappings\"}],\"included\":[{\"id\":\"960\",\"type\":\"anime\"}]}");
        assert TorBoxRows.kitsuOf(m) == 960;
        assert TorBoxRows.kitsuOf(new JSONObject("{\"data\":[]}")) == 0;
        assert TorBoxRows.kitsuUrl(1074).endsWith("filter%5BexternalId%5D=1074&include=item");
        // an OVA's torrents: played as a film (its own key), asked of Torrentio as Kitsu's episode, which names the file in a pack
        assert TorBoxRows.kitsuFilm(960).equals("kitsu:960:1");
        // a TMDB season is the TV part of the same place and size; another split of the seasons: none
        java.util.Map<Integer, Integer> two = java.util.Map.of(1, 24, 2, 13);
        assert TorBoxRows.malFor(new int[] {24, 13}, List.of("100", "200"), two, 2).equals("200");
        assert TorBoxRows.malFor(new int[] {24, 13}, List.of("100", "200"), java.util.Map.of(1, 37), 1).isEmpty();
        assert TorBoxRows.malFor(new int[] {24, 12}, List.of("100", "200"), two, 1).isEmpty();
        assert TorBoxRows.malFor(new int[] {8}, List.of("40031"), java.util.Map.of(1, 8), 1).equals("40031");
        assert TorBoxRows.malFor(null, null, two, 1).isEmpty() && TorBoxRows.malFor(new int[] {8}, List.of(""), java.util.Map.of(1, 8), 1).isEmpty();
        assert TorBoxRows.withKitsu("/streams/series/tt1/1/2?lang=", 42426).equals("/streams/series/tt1/1/2?lang=&kitsu=42426");
        assert TorBoxRows.withKitsu("/x?lang=", 0).equals("/x?lang=");
    }

    // A title TMDB knows no IMDb id of (Одесса, 2026): the parsers are asked by its name and year, as the plugin's
    // searchParsers does; one with an IMDb id asks nothing more.
    void testTitleSearchWithoutImdb() {
        assert TorBoxRows.withTitle("/streams/series//1/1?lang=", "", "Одесса", "2026").equals("/streams/series//1/1?lang=&q=%D0%9E%D0%B4%D0%B5%D1%81%D1%81%D0%B0&y=2026");
        assert TorBoxRows.withTitle("/streams/movie/tt1?lang=", "tt1", "Dune", "2021").equals("/streams/movie/tt1?lang=");
    }

    static TorBoxRows.Known k(int n) {
        return new TorBoxRows.Known(n, String.format("%040x", n + 100), 0, "Show S03E0" + n + ".mkv");
    }

    void testSideEndsAtFirstMissingOrChosen() {
        // E5 is the chosen one: before it E4, E3 have the release, E2 has not; after it E6 has, E7 is its own torrent again
        java.util.function.IntFunction<TorBoxRows.Known> at = n -> n == 2 || n == 8 ? null : n == 7 ? new TorBoxRows.Known(7, A, 0, "x") : k(n);
        List<TorBoxRows.Known> back = TorBoxRows.side(TorBoxRows.before(5), at, A);
        assert back.stream().map(TorBoxRows.Known::episode).toList().equals(List.of(4, 3)) : back;
        List<TorBoxRows.Known> ahead = TorBoxRows.side(TorBoxRows.after(5, 9), at, A);
        assert ahead.stream().map(TorBoxRows.Known::episode).toList().equals(List.of(6)) : "the chosen hash ends the side: " + ahead;
        assert TorBoxRows.after(9, 9).isEmpty() : "nothing aired after the last";
        assert TorBoxRows.before(1).isEmpty();
    }

    void testLastAired() {
        // aired: E1-E9 of season 3, then season 4 begins
        java.util.function.Function<Integer, int[]> next = e -> e < 9 ? new int[] {3, e + 1} : new int[] {4, 1};
        assert TorBoxRows.lastAired(3, 4, next) == 9;
        assert TorBoxRows.lastAired(3, 9, next) == 9 : "the season's end, not the next season's";
        assert TorBoxRows.lastAired(3, 9, e -> null) == 9 : "nothing known after it";
    }

    void testCachedRunStopsAtFirstUncached() {
        List<TorBoxRows.Known> side = List.of(k(4), k(3), k(2));
        assert TorBoxRows.cachedRun(side, Set.of(k(4).hash(), k(2).hash())).equals(List.of(k(4))) : "E3 uncached ends it before E2";
        assert TorBoxRows.cachedRun(side, null).isEmpty() : "TorBox did not say: no list";
    }

    void testLazyUrlKeepsNoKeyAndRoundTrips() {
        String name = "[Cytox] The Apothecary Diaries S03E09 1080p/x.mkv";
        String u = TorBoxRows.lazyUrl("http://127.0.0.1:5000", A, name, 3, 9);
        assert u.startsWith("http://127.0.0.1:5000/torbox/" + A + "/") && u.endsWith("?s=3&e=9") : u;
        assert !u.contains(" ") && !u.substring(30).contains("[") : u;
        String path = u.substring("http://127.0.0.1:5000".length(), u.indexOf('?'));
        String[] back = TorBoxRows.lazyPath(path);
        assert back != null && back[0].equals(A) && back[1].equals(name) : "name with a slash and brackets back";
        assert TorBoxRows.lazyPath("/torbox/zz/a.mkv") == null && TorBoxRows.lazyPath("/turbo/stream.m3u8") == null;
        assert TorBoxRows.lazyUrl("http://h", A, "", 3, 9).contains("/S3E9?") : "no name: the episode's";
    }
}
