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
