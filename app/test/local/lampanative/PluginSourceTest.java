package local.lampanative;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

class PluginSourceTest {
    private static final Film FILM = new Film("Iron Man", "", "", "", List.of(), List.of(), "tt0371746", List.of(), "", List.of(), "", List.of());
    private static final Home.Card CARD = new Home.Card(1726, "movie", "Iron Man", "2008", "", 0, "");

    private interface Find {
        List<Plugin.Item> find(Plugin.Title t) throws Exception;
    }

    private interface Open {
        Plugin.Stream open(Plugin.Item i) throws Exception;
    }

    private static Plugin plugin(Find find) {
        return new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) throws Exception {
                return find.find(title);
            }
        };
    }

    private static Plugin opener(Open open) {
        return new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public Plugin.Stream open(Plugin.Item item) throws Exception {
                return open.open(item);
            }
        };
    }

    private static Online.Row row(String url) {
        return new Online.Row("P", "Iron Man", "Дубляж", "1080p", "", url, "page", Map.of("R", "1"));
    }

    // Whatever a plugin throws, an Error too, ends as an empty list and a problem, not a crash.
    void testThrowsAndErrorsBecomeProblem() {
        PluginSource a = new PluginSource("P", plugin(t -> { throw new IllegalStateException("boom"); }), 200);
        assert a.find(FILM, CARD, 0, 0).isEmpty() && a.problem() != null;
        PluginSource b = new PluginSource("P", plugin(t -> { throw new StackOverflowError(); }), 200);
        assert b.find(FILM, CARD, 0, 0).isEmpty() && b.problem() != null;
        PluginSource c = new PluginSource("P", plugin(t -> { throw new NoClassDefFoundError("x"); }), 200);
        assert c.find(FILM, CARD, 0, 0).isEmpty() && c.problem() != null;
    }

    // A null list, null items and null fields are tolerated; only a real url becomes a row.
    void testNullsAreTolerated() {
        PluginSource nullList = new PluginSource("P", plugin(t -> null), 200);
        assert nullList.find(FILM, CARD, 0, 0).isEmpty();
        PluginSource nullItems = new PluginSource("P", plugin(t -> Arrays.asList(null,
            new Plugin.Item(null, null, "https://cdn/x", null),
            new Plugin.Item("v", "q", null, Map.of()),
            new Plugin.Item("v", "q", "", Map.of()))), 200);
        List<Online.Row> rows = nullItems.find(FILM, CARD, 0, 0);
        assert rows.size() == 1 : rows;
        Online.Row r = rows.get(0);
        assert r.voice().equals("") && r.quality().equals("") && r.headers().equals(Map.of()) && r.url().equals("https://cdn/x") : r;
    }

    // A plugin that never answers gives up after the wait and says so.
    void testHangReturnsInTime() {
        PluginSource hang = new PluginSource("P", plugin(t -> {
            Thread.sleep(60_000);
            return List.of();
        }), 200);
        long t0 = System.nanoTime();
        List<Online.Row> rows = hang.find(FILM, CARD, 0, 0);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assert rows.isEmpty() && hang.problem() != null : hang.problem();
        assert ms < 1500 : "took " + ms + "ms";
    }

    // A good answer after a failed one clears the problem.
    void testGoodAnswerClearsProblem() {
        boolean[] fail = {true};
        PluginSource s = new PluginSource("P", plugin(t -> {
            if (fail[0]) throw new IllegalStateException("down");
            return List.of(new Plugin.Item("Дубляж", "1080p", "https://cdn/x", Map.of("A", "b")));
        }), 200);
        assert s.find(FILM, CARD, 0, 0).isEmpty() && s.problem() != null;
        fail[0] = false;
        List<Online.Row> rows = s.find(FILM, CARD, 0, 0);
        assert rows.size() == 1 && s.problem() == null : s.problem();
        assert rows.get(0).headers().equals(Map.of("A", "b")) : rows.get(0);
    }

    // link gives the url, headers, qualities and subtitles; only web addresses reach the player.
    void testLinkAndTracks() {
        PluginSource s = new PluginSource("P", opener(item -> new Plugin.Stream("https://cdn/x.m3u8", Map.of("Referer", "https://site"),
            List.of(new Plugin.Track("1080p", "https://cdn/1080.m3u8"), new Plugin.Track("bad", "file:///x")),
            List.of(new Plugin.Track("Русский", "https://cdn/ru.vtt")))), 200);
        Online.Row row = row("https://page/x");
        assert s.link(row).equals("https://cdn/x.m3u8");
        assert s.headers(row).equals(Map.of("Referer", "https://site"));
        assert s.qualities(row).equals(List.of(new Online.Track("1080p", "https://cdn/1080.m3u8"))) : s.qualities(row);
        assert s.subtitles(row).equals(List.of(new Online.Track("Русский", "https://cdn/ru.vtt"))) : s.subtitles(row);
        for (String bad : new String[] {"file:///etc/passwd", "content://x/y"}) {
            PluginSource refused = new PluginSource("P", opener(item -> new Plugin.Stream(bad, Map.of(), List.of(), List.of())), 200);
            assert refused.link(row("https://page/x")) == null : bad;
        }
    }

    // A failed link leaves no stream of an earlier successful one behind.
    void testFailedLinkClearsEarlierStream() {
        boolean[] fail = {false};
        PluginSource s = new PluginSource("P", opener(item -> {
            if (fail[0]) throw new IllegalStateException("down");
            return new Plugin.Stream("https://cdn/x", Map.of("Referer", "https://site"),
                List.of(new Plugin.Track("1080p", "https://cdn/1080.m3u8")), List.of(new Plugin.Track("ru", "https://cdn/ru.vtt")));
        }), 200);
        Online.Row row = row("https://page/x");
        assert s.link(row).equals("https://cdn/x");
        assert s.headers(row).equals(Map.of("Referer", "https://site"));
        fail[0] = true;
        assert s.link(row) == null && s.problem() != null;
        assert s.headers(row).equals(row.headers()) : s.headers(row);
        assert s.qualities(row).isEmpty() && s.subtitles(row).isEmpty();
    }

    // specials() and options() are asked once when the source is made; a throwing one still gives a source.
    void testSpecialsAndOptionsReadOnce() {
        int[] calls = new int[2];
        PluginSource s = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public boolean specials() {
                calls[0]++;
                return true;
            }

            @Override public List<Plugin.Option> options() {
                calls[1]++;
                return List.of(new Plugin.Option("token", "Token", "about"), new Plugin.Option(null, "NoKey", "x"));
            }
        }, 200);
        assert calls[0] == 1 && calls[1] == 1 : calls[0] + "," + calls[1];
        assert s.specials() && s.options.size() == 1 && s.options.get(0).key().equals("token") : s.options;
        assert calls[0] == 1 && calls[1] == 1;

        PluginSource broken = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public boolean specials() {
                throw new IllegalStateException("specials");
            }

            @Override public List<Plugin.Option> options() {
                throw new IllegalStateException("options");
            }
        }, 200);
        assert !broken.specials() && broken.options.isEmpty() && broken.problem() == null : broken.problem();

        PluginSource badOptions = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public boolean specials() {
                return true;
            }

            @Override public List<Plugin.Option> options() {
                throw new StackOverflowError();
            }
        }, 200);
        assert badOptions.specials() && badOptions.options.isEmpty() && badOptions.problem() == null;
    }

    // An answer without end would freeze the screen that draws a tile a voice, or outgrow the player's intent.
    void testHugeAnswersAreCut() {
        List<Plugin.Item> many = java.util.Collections.nCopies(5000, new Plugin.Item("v".repeat(5000), "1080p", "https://cdn/x", Map.of("R", "x".repeat(100_000))));
        List<Online.Row> rows = new PluginSource("P", plugin(t -> many), 2000).find(FILM, CARD, 0, 0);
        assert rows.size() == 300 && rows.get(0).voice().length() == 200 && rows.get(0).headers().isEmpty() : rows.size();
        PluginSource p = new PluginSource("P", opener(i -> new Plugin.Stream("https://cdn/x", Map.of(),
            java.util.Collections.nCopies(5000, new Plugin.Track("720p", "https://cdn/y")), List.of())), 2000);
        assert "https://cdn/x".equals(p.link(row("x"))) && p.qualities(row("x")).size() == 50;
    }

    // One empty header is no reason to lose the voices; many long links together outgrow the player's intent as one does.
    void testNullHeadersAndLongLinks() {
        Map<String, String> h = new java.util.HashMap<>();
        h.put("R", "1");
        h.put("Cookie", null);
        List<Online.Row> rows = new PluginSource("P", plugin(t -> List.of(new Plugin.Item("v", "q", "https://cdn/x", h))), 2000).find(FILM, CARD, 0, 0);
        assert rows.size() == 1 && rows.get(0).headers().equals(Map.of("R", "1")) : rows;
        String link = "https://cdn/" + "x".repeat(8000);
        PluginSource p = new PluginSource("P", opener(i -> new Plugin.Stream("https://cdn/x", Map.of(), java.util.Collections.nCopies(50, new Plugin.Track("q", link)), List.of())), 2000);
        p.link(row("x"));
        assert p.qualities(row("x")).size() == 6 : p.qualities(row("x")).size();
    }

    // API 2: the site's own title, the voice's audio track; an item made as API 1 makes it has neither.
    void testTitleAndAudio() {
        List<Online.Row> rows = new PluginSource("P", plugin(t -> List.of(
            new Plugin.Item("Дубляж", "1080p", "https://cdn/x", Map.of(), "One", new Plugin.Audio(List.of("Eng", "Дубляж"), 1)),
            new Plugin.Item("v", "q", "https://cdn/y", Map.of()),
            new Plugin.Item("v", "q", "https://cdn/z", Map.of(), null, new Plugin.Audio(List.of("Eng"), 1)))), 2000).find(FILM, CARD, 0, 0);
        assert rows.get(0).title().equals("One") && rows.get(0).audio().contains("\"pick\":1") && rows.get(0).audio().contains("[\"Eng\",\"Дубляж\"]") : rows;
        assert rows.get(1).title().equals("Iron Man") && rows.get(1).audio().isEmpty() : rows;
        assert rows.get(2).title().equals("Iron Man") && rows.get(2).audio().isEmpty() : rows; // no such track
    }

    // Reload reaches the plugin; its other sources have its id and each its own name.
    void testForgetAndAlso() {
        String[] asked = {""};
        Plugin twin = plugin(t -> List.of(new Plugin.Item("v", "q", "https://cdn/x", Map.of())));
        PluginSource s = new PluginSource("p", "P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public void forget(Plugin.Title title) {
                asked[0] = title.type + title.tmdb;
            }

            @Override public Map<String, Plugin> also() {
                return Map.of("P (DASH)", twin, "a,b", twin, "P", twin);
            }
        }, 2000, true);
        s.forget(CARD);
        assert asked[0].isEmpty(); // a click calls it: the plugin's code waits for the next find's thread
        s.find(FILM, CARD, 0, 0);
        assert asked[0].equals("movie1726") : asked[0];
        assert s.also.size() == 1 && s.also.get(0).name().equals("P (DASH)") && s.also.get(0).id.equals("p") : s.also;
        assert s.also.get(0).find(FILM, CARD, 0, 0).size() == 1;
    }

    // Why there is nothing, in the plugin's words; no link says so by itself.
    void testProblemAndNoLink() {
        PluginSource s = new PluginSource("P", plugin(t -> { throw new Plugin.Problem("Not in your country"); }), 2000);
        assert s.find(FILM, CARD, 0, 0).isEmpty() && s.problem().equals("Not in your country") : s.problem();
        PluginSource none = new PluginSource("P", opener(i -> null), 2000);
        assert none.link(row("x")) == null && none.problem().startsWith("P") && !none.problem().equals(Lang.f(PluginSource.DOWN, "name", "P")) : none.problem();
    }

    // best() is asked beside a find or a link: what it throws is 0 and their problem stays as it was.
    void testBest() {
        PluginSource s = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public boolean bests() {
                return true;
            }

            @Override public int best(Plugin.Item item) {
                if (item.url().equals("bad")) throw new IllegalStateException();
                return 2160;
            }
        }, 2000);
        assert s.bests() && s.best(row("x")) == 2160 && s.best(row("bad")) == 0 && s.problem() == null;
        assert !new PluginSource("P", plugin(t -> null), 2000).bests();
    }

    // A playlist's other episode is opened as "later" (OnlinePicker's "playlist" thread); the stream's skip marks and voices path reach the player.
    void testOpenLaterSkipsAndVoices() throws Exception {
        boolean[] later = new boolean[2];
        PluginSource s = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public Plugin.Stream open(Plugin.Item item, boolean other) {
                later[other ? 1 : 0] = true;
                return new Plugin.Stream("https://cdn/x", Map.of(), List.of(), List.of(), other ? "{\"url\":\"https://cdn/skips\"}" : "not json", other ? "/voiceovers" : "voiceovers?x");
            }
        }, 2000);
        Online.Row row = row("https://page/x");
        assert s.skips(row).isEmpty() && s.voiceoverPath(row).isEmpty(); // nothing opened yet
        assert s.link(row) != null && later[0] && !later[1];
        assert s.skips(row).isEmpty() && s.voiceoverPath(row).isEmpty() : s.skips(row) + s.voiceoverPath(row); // neither is what the player reads
        Thread t = new Thread(() -> s.link(row), "playlist");
        t.start();
        t.join();
        assert later[1] && s.skips(row).equals("{\"url\":\"https://cdn/skips\"}") && s.voiceoverPath(row).equals("/voiceovers") : s.skips(row);
        // a plugin made before open(item, later) is asked the old way
        PluginSource old = new PluginSource("P", opener(i -> new Plugin.Stream("https://cdn/y", Map.of(), List.of(), List.of())), 2000);
        assert "https://cdn/y".equals(old.link(row)) && old.skips(row).isEmpty() && old.voiceoverPath(row).isEmpty();
    }

    // The player's own key of an item (X-DDD-Item-Keys) is one token: what a plugin gives reaches the player, anything else is dropped.
    void testItemKey() {
        String[] key = {"rezka:806:56:1:2"};
        PluginSource s = new PluginSource("P", opener(i -> new Plugin.Stream("https://cdn/x", Map.of(), List.of(), List.of(), "", "", key[0])), 2000);
        Online.Row row = row("https://page/x");
        assert s.itemKey(row).isEmpty(); // nothing opened yet
        assert s.link(row) != null && s.itemKey(row).equals("rezka:806:56:1:2") : s.itemKey(row);
        for (String bad : new String[] {"a b", "a\nb", "x".repeat(201), "a\"b"}) {
            key[0] = bad;
            assert s.link(row) != null && s.itemKey(row).isEmpty() : bad;
        }
        key[0] = null;
        assert s.link(row) != null && s.itemKey(row).isEmpty();
        // an older plugin's stream has none
        assert new PluginSource("P", opener(i -> new Plugin.Stream("https://cdn/y", Map.of(), List.of(), List.of())), 2000).itemKey(row).isEmpty();
    }

    // A row made by a source built in keeps its page apart from its url: the plugin gets the page.
    void testPageWhenNoUrl() {
        String[] got = {""};
        PluginSource s = new PluginSource("P", opener(i -> {
            got[0] = i.url();
            return null;
        }), 2000);
        s.link(new Online.Row("P", "t", "v", "q", "", "", "https://page/kept", Map.of()));
        assert got[0].equals("https://page/kept") : got[0];
    }

    // An OVA picked from an anime's list is asked of a plugin that takes parts as a title of its own: its names, year and Kinopoisk
    // id, no IMDb id; what the plugin kept of that part is dropped when it is opened anew. Without parts() the card is asked.
    void testPartIsItsOwnTitle() {
        Plugin.Title[] seen = new Plugin.Title[1];
        List<String> forgot = new java.util.ArrayList<>();
        boolean[] parts = {true};
        Plugin plugin = new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                seen[0] = title;
                return List.of(new Plugin.Item("v", "q", "https://cdn/x", Map.of()));
            }

            @Override public boolean parts() {
                return parts[0];
            }

            @Override public void forget(Plugin.Title title) {
                forgot.add(title.tmdb + "#" + title.part);
            }
        };
        try {
            PluginSource s = new PluginSource("P", plugin, 2000);
            Online.only(new Online.Only("movie_1726", 77, 555, "Special", "Tokubetsu", 2015));
            List<Online.Row> rows = s.find(FILM, CARD, 0, 0);
            Plugin.Title t = seen[0];
            assert t.part == 77 && t.tmdb == 1726 && t.type.equals("movie") && t.imdb.isEmpty() && t.year.equals("2015") : t.part + " " + t.imdb + " " + t.year;
            assert t.name().equals("Special") && t.originals().equals(List.of("Tokubetsu")) && t.kinopoisk() == 555;
            assert rows.get(0).title().equals("Special") : rows;
            assert forgot.equals(List.of("1726#77")) : forgot;
            s.find(FILM, CARD, 0, 0);
            assert forgot.size() == 1 : forgot; // the same opening: kept
            s.forget(CARD); // Reload on the part's screen
            s.find(FILM, CARD, 0, 0);
            assert forgot.equals(List.of("1726#77", "1726#77")) : forgot;
            Online.only(new Online.Only("movie_1726", 77, 555, "Special", "", 0));
            s.find(FILM, CARD, 0, 0);
            assert forgot.size() == 3 && seen[0].year.isEmpty() && seen[0].originals().isEmpty() : forgot;
            Online.only(new Online.Only("tv_5", 77, 555, "Another card's", "", 0));
            s.find(FILM, CARD, 0, 0);
            assert seen[0].part == 0 && seen[0].imdb.equals("tt0371746") && seen[0].name().equals("Iron Man");
            Online.only(null);
            assert s.find(FILM, CARD, 0, 0).get(0).title().equals("Iron Man") && seen[0].part == 0;
            parts[0] = false;
            PluginSource plain = new PluginSource("P", plugin, 2000);
            Online.only(new Online.Only("movie_1726", 77, 555, "Special", "", 2015));
            assert plain.find(FILM, CARD, 0, 0).get(0).title().equals("Iron Man") && seen[0].part == 0;
        } finally {
            Online.only(null);
        }
    }

    // The Kinopoisk id an OVA is asked by is never its show's: YummyAnime files some specials under the show's own.
    void testPartKp() {
        assert PluginSource.partKp(5332447, 5332447, () -> 0) == 0; // filed under its show's id: the show is not the OVA
        assert PluginSource.partKp(5332447, 5332447, () -> 77) == 77; // its own, found by its title
        assert PluginSource.partKp(0, 5332447, () -> 5332447) == 0; // the title found the show
        assert PluginSource.partKp(88, 5332447, () -> 77) == 88;
        assert PluginSource.partKp(88, 0, () -> 77) == 88; // the show's id unknown
    }

    // Kept<T> keeps a part apart from its card.
    void testKeptByPart() {
        Plugin.Kept<String> kept = new Plugin.Kept<>();
        Plugin.Title card = new Plugin.Title("tv", 1, "", "", 0, 0, "", "", 0, () -> null, () -> 0, 0, null);
        Plugin.Title part = new Plugin.Title("tv", 1, "", "", 0, 0, "", "", 0, () -> null, () -> 0, 9, null);
        kept.put(card, "show", true);
        assert kept.get(part) == null && "show".equals(kept.get(card));
        kept.put(part, "ova", true);
        kept.drop(card);
        assert kept.get(card) == null && "ova".equals(kept.get(part));
    }

    // Title.place: a source's own season list on the card's, as the built-in sources place theirs; nothing to place by: as asked.
    void testPlace() {
        Home.Card show = new Home.Card(424242, "tv", "Show", "2020", "", 0, "");
        Map<Integer, List<Integer>> seasons = new java.util.LinkedHashMap<>();
        seasons.put(1, List.of(1, 2, 3));
        seasons.put(2, List.of(1, 2));
        Plugin.Title[] seen = new Plugin.Title[1];
        new PluginSource("P", plugin(t -> {
            seen[0] = t;
            assert Arrays.equals(t.place(2, 2, seasons), new int[] {2, 2}) : Arrays.toString(t.place(2, 2, seasons));
            assert t.place(2, 3, seasons) == null && t.place(3, 1, seasons) == null; // the source hasn't got it
            return List.of();
        }), 2000).find(FILM, show, 2, 2);
        assert seen[0] != null && seen[0].season == 2;
        assert Arrays.equals(new Plugin.Title("tv", 1, "", "", 0, 0, "", "", 0, () -> null, () -> 0, 0, null).place(4, 5, seasons), new int[] {4, 5}); // made without the app
    }

    // A stream's quality source (where the player asks qualities itself) and the anime ids reach the provider, bounded.
    void testQualitySourceAndAnime() {
        boolean[] bad = {false};
        PluginSource s = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public Plugin.Stream open(Plugin.Item item) {
                if (bad[0]) return new Plugin.Stream("https://cdn/x", Map.of(), List.of(), List.of(), "", "", "", "file:///etc/passwd",
                    new Plugin.Anime("12a", "456", "AniDUB", -5));
                return new Plugin.Stream("https://cdn/x", Map.of(), List.of(), List.of(), "", "", "", "https://quality/x?a=1",
                    new Plugin.Anime("123", "456", "AniDUB", 7));
            }
        }, 2000);
        Online.Row row = row("https://page/x");
        assert s.qualitySource(row).isEmpty() && s.anime(row) == null; // nothing opened yet
        assert "https://cdn/x".equals(s.link(row));
        assert s.qualitySource(row).equals("https://quality/x?a=1") : s.qualitySource(row);
        assert s.anime(row).equals(new OnlineSkips.Ids("123", "456", "AniDUB", 7)) : s.anime(row);
        bad[0] = true;
        assert "https://cdn/x".equals(s.link(row));
        assert s.qualitySource(row).isEmpty();
        assert s.anime(row).equals(new OnlineSkips.Ids("", "456", "AniDUB", 0)) : s.anime(row); // non-digits dropped, episode clamped
    }

    // A choice may keep its own key ("" never kept, as an episode card) and give picked() a handle apart from its key id.
    void testChoiceKeyAndData() {
        String[] picked = {""};
        PluginSource s = new PluginSource("PChoices", plugin(t -> {
            if (!t.picked().isEmpty()) {
                picked[0] = t.picked();
                return List.of(new Plugin.Item("v", "q", "https://cdn/" + t.picked(), Map.of()));
            }
            t.choices(List.of(new Plugin.Choice("", "Episode", "", "2021", 1, 1, "", "ep:1"), new Plugin.Choice("id1", "Title", "Orig", "2020", 2, 3, "custom", "data1"),
                new Plugin.Choice("", "Охотник", "Hunter", "2011", 0, 148, null, "m0:id")), false);
            return List.of();
        }), 2000);
        assert s.find(FILM, CARD, 0, 0, null).isEmpty();
        Online.Similars left = s.similars();
        assert left != null && left.items().size() == 3 : left;
        Online.Candidate ep = left.items().get(0), one = left.items().get(1), noId = left.items().get(2);
        assert ep.key().isEmpty() && ep.data().equals("ep:1") && ep.title().equals("Episode") : ep;
        assert one.key().equals("custom") && one.data().equals("data1") : one;
        // an empty id with data is still a line: its key falls back to title/year (Similar.key), as Kodik's did
        assert noId.key().equals("Охотник/2011") && noId.data().equals("m0:id") && noId.info().equals("Hunter / Episodes: 148") : noId;
        assert s.find(FILM, CARD, 0, 0, ep).get(0).url().equals("https://cdn/ep:1") && picked[0].equals("ep:1");
    }

    // ---- a plugin's own paths on the local server ----

    void testRoutes() {
        assert PluginSource.route("/play.m3u8").equals(new PluginSource.Route("alloha", "/play.m3u8", true));
        assert PluginSource.route("/seg").equals(new PluginSource.Route("alloha", "/seg", true));
        assert PluginSource.route("/p/my_plugin/a/b.m3u8").equals(new PluginSource.Route("my_plugin", "/a/b.m3u8", false));
        for (String other : new String[] {"/search", "/kp", "/torbox/x", "/p/", "/p/x", "/p/Bad Id/x", "/play.m3u8/x", ""}) assert PluginSource.route(other) == null : other;
        assert PluginSource.route("/turbo/stream.m3u8").equals(new PluginSource.Route("turbo", "/turbo/stream.m3u8", true));
        assert PluginSource.route("/turbo/voiceovers").equals(new PluginSource.Route("turbo", "/turbo/voiceovers", true));
        assert PluginSource.route("/turbo/cdn/z.superdupercdn.com/a/b.m3u8").equals(new PluginSource.Route("turbo", "/turbo/cdn/z.superdupercdn.com/a/b.m3u8", true));
        assert PluginSource.at("turbo", "/turbo/verify", true).equals("/turbo/verify");
        assert PluginSource.at("turbo", "/turbo/verify", false).equals("/p/turbo/turbo/verify");
        assert PluginSource.at("alloha", "/seg", true).equals("/seg") && PluginSource.at("alloha", "/new", true).equals("/p/alloha/new");
        assert PluginSource.at("alloha", "/seg", false).equals("/p/alloha/seg") : "someone else's plugin of that id gets no root path";
        assert PluginSource.at("other", "/seg", true).equals("/p/other/seg");
        for (String path : new String[] {"/seg", "/new/x"}) {
            PluginSource.Route r = PluginSource.route(PluginSource.at("alloha", path, true));
            assert r.id().equals("alloha") && r.path().equals(path) : r;
        }
    }

    private interface Serve {
        Plugin.Answer serve(String method, String path, Map<String, String> query, Map<String, String> headers) throws Exception;
    }

    private static PluginSource server(Serve serve) {
        return new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public Plugin.Answer serve(String method, String path, Map<String, String> query, Map<String, String> headers) throws Exception {
                return serve.serve(method, path, query, headers);
            }
        }, 2000);
    }

    private static String served(PluginSource s, long wait) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        s.serve("GET", "/x", "?k=v", Map.of("k", List.of("v")), Map.of("range", "bytes=0-"), out, r -> new Thread(r, "served").start(), wait);
        return out.toString("UTF-8");
    }

    private static java.io.InputStream bytes(String s) {
        return new java.io.ByteArrayInputStream(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    // The plugin's answer goes out as it is, with the server's own headers; its own may not break the answer's head.
    void testServePassesTheAnswer() throws Exception {
        Map<String, String> h = new java.util.LinkedHashMap<>();
        h.put("Content-Type", "application/vnd.apple.mpegurl");
        h.put("Content-Length", "7");
        h.put("X-Bad", "a\r\nSet-Cookie: x=1");
        h.put("Bad Name", "x");
        h.put("Connection", "keep-alive");
        h.put("Transfer-Encoding", "chunked");
        h.put("Access-Control-Allow-Origin", "https://evil");
        String got = served(server((method, path, query, headers) -> {
            assert method.equals("GET") && path.equals("/x") && query.equals(Map.of("k", "v")) && headers.equals(Map.of("range", "bytes=0-"));
            return new Plugin.Answer(206, h, bytes("#EXTM3U"));
        }), 2000);
        assert got.startsWith("HTTP/1.1 206 Partial Content\r\nConnection: close\r\nAccess-Control-Allow-Origin: *\r\n") : got;
        assert got.contains("\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: 7\r\n\r\n") && got.endsWith("\r\n\r\n#EXTM3U") : got;
        assert !got.contains("Set-Cookie") && !got.contains("Bad Name") && !got.contains("keep-alive") && !got.contains("chunked") && !got.contains("evil") : got;
    }

    // No such path, a plugin that throws (an Error too) and an answer no server gives: an answer of the server's own, never a crash.
    void testServeNothingAndFailures() throws Exception {
        assert served(server((m, p, q, h) -> null), 2000).startsWith("HTTP/1.1 404 ");
        String failed = served(server((m, p, q, h) -> { throw new IllegalStateException("https://site/?token=secret"); }), 2000);
        assert failed.startsWith("HTTP/1.1 502 ") && failed.endsWith("failed") && !failed.contains("secret") : failed;
        assert served(server((m, p, q, h) -> { throw new StackOverflowError(); }), 2000).startsWith("HTTP/1.1 502 ");
        assert served(server((m, p, q, h) -> new Plugin.Answer(99, null, null)), 2000).startsWith("HTTP/1.1 502 ");
        String empty = served(server((m, p, q, h) -> new Plugin.Answer(204, null, null)), 2000);
        assert empty.startsWith("HTTP/1.1 204 ") && empty.endsWith("\r\n\r\n") : empty;
    }

    // A plugin that never answers, or whose body stops coming, holds the request for the wait and no longer; one that keeps
    // hanging is refused at once, so the server's connections stay free for the other routes.
    void testServeHang() throws Exception {
        java.util.concurrent.CountDownLatch never = new java.util.concurrent.CountDownLatch(1);
        PluginSource hang = server((m, p, q, h) -> {
            while (never.getCount() > 0) {
                try {
                    never.await();
                } catch (InterruptedException e) {
                    // stuck for good: an interrupt doesn't free it
                }
            }
            return null;
        });
        long t0 = System.nanoTime();
        String got = served(hang, 150);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assert got.startsWith("HTTP/1.1 503 ") && ms < 1500 : ms + " " + got;
        for (int i = 1; i < PluginSource.SERVING; i++) assert served(hang, 1).startsWith("HTTP/1.1 503 ");
        t0 = System.nanoTime();
        assert served(hang, 60_000).startsWith("HTTP/1.1 503 ") : "every thread it may hold hangs: refused at once";
        assert (System.nanoTime() - t0) / 1_000_000 < 1500;
        never.countDown();
        // one that an interrupt frees gives its thread back: the next request is answered
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        PluginSource waits = server((m, p, q, h) -> {
            if (asked.incrementAndGet() > PluginSource.SERVING) return new Plugin.Answer(200, Map.of(), bytes("ok"));
            Thread.sleep(60_000);
            return null;
        });
        for (int i = 0; i < PluginSource.SERVING; i++) assert served(waits, 20).startsWith("HTTP/1.1 503 ");
        Thread.sleep(200); // the interrupted threads end
        assert served(waits, 2000).endsWith("ok");

        PluginSource stalls = server((m, p, q, h) -> new Plugin.Answer(200, Map.of("Content-Length", "10"), new java.io.InputStream() {
            private int n;

            @Override public int read() throws java.io.IOException {
                if (n++ < 3) return 'a';
                try {
                    stall.await();
                } catch (InterruptedException e) {
                    throw new java.io.IOException("cut");
                }
                return -1;
            }
        }));
        t0 = System.nanoTime();
        got = served(stalls, 150);
        ms = (System.nanoTime() - t0) / 1_000_000;
        assert got.startsWith("HTTP/1.1 200 ") && ms < 1500 : ms + " " + got; // the head was out: the connection just ends
        stall.countDown();
    }

    private final java.util.concurrent.CountDownLatch stall = new java.util.concurrent.CountDownLatch(1);

    // close() reaches the plugin when it is replaced or removed, whatever it throws.
    void testClose() {
        int[] closed = {0};
        PluginSource s = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public void close() {
                closed[0]++;
                throw new IllegalStateException();
            }
        }, 2000);
        s.close();
        assert closed[0] == 1;
    }

    // What a plugin keeps for itself goes through the app's store; a plugin made without one keeps nothing.
    void testOptionPut() {
        Map<String, String> store = new java.util.HashMap<>();
        class Keeps extends Plugin {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                option("token", "abc");
                option("gone", null);
                return List.of(new Plugin.Item(option("token"), "q", "https://cdn/x", Map.of()));
            }
        }
        Keeps k = new Keeps();
        assert new PluginSource("P", k, 2000).find(FILM, CARD, 0, 0).get(0).voice().isEmpty();
        k.kept = new Plugin.Options() {
            @Override public String get(String key) {
                return store.getOrDefault(key, "");
            }

            @Override public void put(String key, String value) {
                store.put(key, value);
            }
        };
        assert new PluginSource("P", k, 2000).find(FILM, CARD, 0, 0).get(0).voice().equals("abc") && store.get("gone").isEmpty() : store;
    }

    // choices(): the list is left for the screen when find() isn't sure; the chosen one's id comes back in picked(), its next page in page().
    void testChoices() {
        List<String> asked = new java.util.ArrayList<>();
        PluginSource s = new PluginSource("PChoices", plugin(t -> {
            asked.add(t.picked() + "/" + t.page() + "/" + t.card);
            if (!t.picked().isEmpty()) return List.of(new Plugin.Item("v", "q", "https://cdn/" + t.picked(), Map.of()));
            t.choices(List.of(new Plugin.Choice("id" + t.page(), "Iron Man", "Iron Man", "2008", 0, 0), new Plugin.Choice("", "x", "", "", 0, 0)), t.page() == 0);
            return List.of();
        }), 2000);
        assert s.find(FILM, CARD, 0, 0, null).isEmpty() && s.problem() == null; // the find the screens call looks for a saved choice further (Online.replay)
        Online.Similars left = s.similars();
        assert left != null && left.items().size() == 1 && left.items().get(0).key().equals("id0") && left.more() != null : left;
        Online.Similars next = left.more().get();
        assert next.items().get(0).key().equals("id1") && next.more() == null : next;
        assert s.find(FILM, CARD, 0, 0, left.items().get(0)).get(0).url().equals("https://cdn/id0") && s.similars() == null;
        assert asked.contains("/0/Iron Man") && asked.contains("/1/Iron Man") && asked.contains("id0/0/Iron Man") : asked;
    }

    // An ACTION row's answer is in the user's language, what it throws is the reason, and what the rows show is asked again after it.
    void testActAndShown() {
        String[] state = {"no"};
        PluginSource s = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public List<Plugin.Option> options() {
                return List.of(new Plugin.Option("in", "Sign in", "", Plugin.ACTION, List.of("Login", "*Password")), new Plugin.Option("t", "Token", ""));
            }

            @Override public String shown(String key) {
                return key.equals("in") ? state[0] : null;
            }

            @Override public Plugin.Done act(String key, Map<String, String> entered) throws Exception {
                if (entered.isEmpty()) throw new Plugin.Problem("Nothing entered");
                state[0] = entered.get("Login");
                return new Plugin.Done("Done", 5);
            }
        }, 2000);
        assert s.shown.equals(Map.of("in", "no")) : s.shown;
        assert s.act("in", Map.of("Login", "me")).again() == 5 && s.shown.get("in").equals("me") : s.shown;
        assert s.act("in", Map.of()).text().equals("Nothing entered");
    }

    // Turbo's spans as its own span(): normal seasons, continuous absolute numbers (One Piece), a season with a gap, an empty one.
    void testTurboSpans() {
        Map<Integer, List<Integer>> a = new java.util.LinkedHashMap<>();
        a.put(1, List.of(1, 2));
        a.put(2, List.of(1, 2, 3));
        assert Arrays.deepEquals(PluginSource.spans(a), new int[][] {{1, 2}, {1, 3}});
        Map<Integer, List<Integer>> b = new java.util.LinkedHashMap<>();
        b.put(1, List.of(1, 10));
        b.put(2, List.of(11, 22));
        assert Arrays.deepEquals(PluginSource.spans(b), new int[][] {{1, 10}, {11, 22}});
        Map<Integer, List<Integer>> c = new java.util.LinkedHashMap<>();
        c.put(1, List.of(1, 2, 5));
        assert Arrays.deepEquals(PluginSource.spans(c), new int[][] {{1, 5}});
        Map<Integer, List<Integer>> d = new java.util.LinkedHashMap<>();
        d.put(1, List.of());
        d.put(2, List.of(1, 4));
        d.put(3, List.of());
        assert Arrays.deepEquals(PluginSource.spans(d), new int[][] {null, {1, 4}, null});
    }

    // A human check: only the app's own plugins, https and a host the plugin named; the plugin is asked with the screen's cookies and agent.
    void testHumanCheck() {
        final String[] got = new String[1];
        Plugin base = new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) throws Exception {
                throw new Check("https://a.obrut.show/e", "https://on.kinohub.vip/", "Check now");
            }
            @Override public List<String> checkHosts() {
                return List.of("obrut.show");
            }
            @Override public boolean checked(String url, String referer, String cookies, String ua) {
                got[0] = url + "|" + referer + "|" + cookies + "|" + ua;
                return "c=1".equals(cookies) && "ua".equals(ua);
            }
        };
        PluginSource ours = new PluginSource("turbo", "Turbo", base, 2000, true);
        ours.ours = true;
        assert ours.find(FILM, CARD, 0, 0).isEmpty() && "Check now".equals(ours.problem());
        Online.Check c = ours.check();
        assert c != null && c.url().equals("https://a.obrut.show/e") && c.referer().equals("https://on.kinohub.vip/") && c.source().equals("turbo") : c;
        assert ours.check() != null && ours.checkAllowed("https://a.obrut.show/e") && ours.checkAllowed("https://obrut.show/e");
        assert !ours.checkAllowed("http://a.obrut.show/e") && !ours.checkAllowed("https://a.obrut.show.evil.com/e") && !ours.checkAllowed("https://evil.com/");
        assert ours.checked("https://a.obrut.show/e", "https://on.kinohub.vip/", "c=1", "ua");
        assert "https://a.obrut.show/e|https://on.kinohub.vip/|c=1|ua".equals(got[0]);
        assert !ours.checked("https://a.obrut.show/e", "https://on.kinohub.vip/", "c=2", "ua");
        PluginSource other = new PluginSource("someone", "Someone", base, 2000, true);
        assert other.find(FILM, CARD, 0, 0).isEmpty() && other.check() == null && !other.checkAllowed("https://a.obrut.show/e");
    }

    // serveAll gives the raw query and every value of a repeated parameter; a Check thrown on a route opens the screen and answers the empty page.
    void testServeAllAndRouteCheck() throws Exception {
        PluginSource s = new PluginSource("turbo", "Turbo", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }
            @Override public Answer serveAll(String method, String path, String search, Map<String, List<String>> query, Map<String, String> headers) {
                return new Answer(200, Map.of(), bytes(path + "|" + search + "|" + query.get("a")));
            }
        }, 2000, true);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        s.serve("GET", "/turbo/x", "?a=1&a=2", Map.of("a", List.of("1", "2")), Map.of(), out, r -> r.run(), 2000);
        assert out.toString("UTF-8").endsWith("/turbo/x|?a=1&a=2|[1, 2]") : out.toString("UTF-8");

        PluginSource asking = new PluginSource("turbo", "Turbo", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }
            @Override public List<String> checkHosts() {
                return List.of("obrut.show");
            }
            @Override public Answer serveAll(String method, String path, String search, Map<String, List<String>> query, Map<String, String> headers) throws Exception {
                throw new Check("https://a.obrut.show/e", "https://on.kinohub.vip/", "");
            }
        }, 2000, true);
        asking.ours = true;
        Online.Check[] opened = new Online.Check[1];
        Online.opener = x -> opened[0] = x;
        try {
            java.io.ByteArrayOutputStream o2 = new java.io.ByteArrayOutputStream();
            asking.serve("GET", "/turbo/verify", "?url=x", Map.of("url", List.of("x")), Map.of(), o2, r -> r.run(), 2000);
            String resp = o2.toString("UTF-8");
            assert resp.startsWith("HTTP/1.1 200 OK") && resp.endsWith("<!doctype html>") : resp;
            assert opened[0] != null && opened[0].url().equals("https://a.obrut.show/e") && opened[0].source().equals("turbo") : opened[0];
        } finally {
            Online.opener = null;
        }
    }

    // A text of an ACTION's answer: the app's words for the whole of it, else for each line (a code, then where to type it).
    void testActTextsLineByLine() {
        PluginSource s = new PluginSource("P", new Plugin() {
            @Override public List<Plugin.Item> find(Plugin.Title title) {
                return List.of();
            }

            @Override public Plugin.Done act(String key, Map<String, String> entered) {
                return new Plugin.Done(key, 0);
            }
        }, 2000);
        String was = Lang.code;
        try {
            Lang.code = "ru";
            assert s.act("Sign out", Map.of()).text().equals("Выйти из аккаунта");
            assert s.act("AB12\nEnter it at https://filmix.gg/consoles in your authorized account!", Map.of()).text()
                .equals("AB12\nВведите его на странице https://filmix.gg/consoles в вашем авторизованном аккаунте!");
            assert s.act("A\n\nB", Map.of()).text().equals("A\n\nB");
            Lang.code = "en";
            assert s.act("AB12\nEnter it at https://filmix.gg/consoles in your authorized account!", Map.of()).text().startsWith("AB12\nEnter it");
        } finally {
            Lang.code = was;
        }
    }
}
