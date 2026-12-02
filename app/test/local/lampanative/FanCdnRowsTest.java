package local.lampanative;

import java.util.List;
import org.json.JSONArray;

class FanCdnRowsTest {
    // The shapes the plugin's code reads (search page, player iframe, film.php list); names and links are made up.
    private static final String SEARCH = "<div class=\"item-search-header\">\n<h2>\n<a href=\"/serial/1-ozhog.html\">Ожог</a>\n</h2>\n"
        + "<div class=\"name-origin-search\">Burn (2020)</div></div>"
        + "<div class=\"item-search-header\"><h2><a href=\"/serial/2-ozhog.html\">Ожог 2</a></h2><div class=\"name-origin-search\">Burn 2</div></div>";
    private static final String LIST = """
        [{"id":"7","title":"LostFilm","folder":{"2":{"folder":{"1":{"file":"//cdn/a2e1.m3u8","subtitles":"[Русский]https://s/r.srt"}}},
          "1":{"folder":{"10":{"file":"https://cdn/e10.mp4"},"2":{"file":"https://cdn/e2.mp4"},"3":{}}}}},
         {"id":"8","comment":"Кубик","folder":{"1":{"folder":{"2":{"file":"https://cdn/k2.mp4"}}}}},
         {"title":"NoId","folder":{"1":{"folder":{"2":{"file":"https://cdn/x.mp4"}}}}}]""";

    void testSearchBodyAndCookie() {
        assert FanCdnRows.searchBody("Ожог 2").startsWith("do=search&subaction=search&search_start=0&full_search=1&result_from=1&story=%D0%9E");
        assert FanCdnRows.searchBody("a b").contains("story=a%20b&titleonly=3") && FanCdnRows.searchBody("a").endsWith("&catlist%5B%5D=10");
        assert FanCdnRows.host().startsWith("https://") && FanCdnRows.searchUrl().equals(FanCdnRows.host() + "/index.php?do=search");
        assert FanCdnRows.cookie("a=1", "ff").equals("PHPSESSID=ff; a=1") && FanCdnRows.cookie("", "ff").equals("PHPSESSID=ff");
        assert FanCdnRows.cookie("PHPSESSID=x; a=1", "ff").equals("PHPSESSID=x; a=1");
    }

    void testCardsAndPick() {
        List<FanCdnRows.Card> cards = FanCdnRows.cards(SEARCH);
        assert cards.size() == 2 && cards.get(0).year() == 2020 && cards.get(0).orig().equals("Burn") && cards.get(1).year() == 0 : cards;
        assert cards.get(0).link().equals("/serial/1-ozhog.html") && cards.get(1).title().equals("Ожог 2");
        // the original name narrows to the first, which is equal to it and of the year: sure
        assert FanCdnRows.pick(cards, List.of("Burn"), "Ожог", 2020) == cards.get(0);
        // a year two away: not sure, the list is shown
        assert FanCdnRows.pick(cards, List.of("Burn"), "Ожог", 2023) == null;
        // "Ожог" is part of both titles, the second has no year to narrow by, so two cards stay
        assert FanCdnRows.pick(cards, List.of(), "Ожог", 0) == null;
        assert FanCdnRows.candidates(cards).get(1).data().equals("/serial/2-ozhog.html") && FanCdnRows.cards("<p>no</p>").isEmpty();
    }

    void testPlayer() {
        FanCdnRows.Player p = FanCdnRows.player("x<iframe id=\"iframe-player\" src=\" /movies/123?t=ab&u=1\" a>");
        assert p.kp().equals("123") && FanCdnRows.token(p).equals("t=ab&u=1");
        assert FanCdnRows.playerUrl(p).equals(FanCdnRows.host() + "/film.php?kp=123&t=ab&u=1");
        assert FanCdnRows.player("<iframe id=\"iframe-player\" src=\"/movies/9\">") != null && FanCdnRows.player("none") == null;
        assert FanCdnRows.list("[]") == null && FanCdnRows.list("{}") == null && FanCdnRows.list("[{}]").length() == 1;
    }

    void testRowsSeasonVoiceEpisode() {
        JSONArray l = new JSONArray(LIST);
        assert FanCdnRows.seasons(l).equals(List.of("1", "2"));
        // season 1, episode 2: a row a voice with a file; the item without an id is never a row (the plugin's == on undefined)
        List<Online.Row> r = FanCdnRows.rows(l, 1, 2, "Burn", "Burn");
        assert r.size() == 2 && r.get(0).voice().equals("LostFilm") && r.get(0).url().equals("https://cdn/e2.mp4") : r;
        assert r.get(1).voice().equals("Кубик") && r.get(1).quality().equals("360p ~ 1080p") && r.get(1).provider().equals("FanCDN");
        // the first season's first episode with a file (the one with no file is passed over)
        assert FanCdnRows.rows(l, 0, 0, "Burn", "Burn").get(0).url().equals("https://cdn/e2.mp4");
        assert FanCdnRows.rows(l, 2, 1, "Burn", "Burn").get(0).page().equals("[Русский]https://s/r.srt");
        assert FanCdnRows.rows(l, 1, 3, "Burn", "Burn").isEmpty() && FanCdnRows.rows(l, 3, 1, "Burn", "Burn").isEmpty();
        // an item that is a file itself: the film
        List<Online.Row> film = FanCdnRows.rows(new JSONArray("[{\"file\":\"https://c/f.mp4\"},{\"title\":\"Трейлер\",\"file\":\"https://c/t.mp4\"}]"), 0, 0, "Burn", "Burn");
        assert film.size() == 2 && film.get(0).voice().equals("Burn") && film.get(1).voice().equals("Трейлер");
    }

    void testPlaylistAndStreams() {
        String pl = "[360p]https://c/360.mp4 or https://d/360.mp4,[1080p]//c/1080.mp4,[Auto]https://c/a.mp4";
        List<FanCdnRows.Quality> q = FanCdnRows.playlistItems(pl);
        // the item with no number (NaN) falls to the label order, where "Auto" > "1080p" in text: first, then 1080, 360
        assert q.get(0).label().equals("Auto") && q.get(1).file().equals("https://c/1080.mp4") && q.size() == 3 : q;
        assert FanCdnRows.tracks(q).get(1).label().equals("1080p") && FanCdnRows.tracks(q).get(2).url().equals("https://c/360.mp4");
        assert FanCdnRows.playlist("[A]{x}https://a;{y}https://b").size() == 2 && FanCdnRows.playlist("x").isEmpty();
        assert FanCdnRows.cut("https://c/v.mp4:hls:manifest/720p.m3u8").equals("https://c/v/720p.m3u8");
        assert FanCdnRows.hls("https://c/v/720.m3u8").equals("https://c/v/hls.m3u8") && FanCdnRows.hls("https://c/v/x.m3u8").equals("https://c/v/x.m3u8");
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1280x720\n720.m3u8\n#EXT-X-STREAM-INF:RESOLUTION=640x360\nlow/360.m3u8\n#EXT-X-STREAM-INF:RESOLUTION=1x1\nvar.m3u8\n";
        List<FanCdnRows.Quality> m = FanCdnRows.m3uItems(master, "https://c/v/master.m3u8");
        assert m.get(0).label().equals("720p") && m.get(0).file().equals("https://c/v/720.m3u8") && m.get(1).label().equals("360p") : m;
        assert m.get(2).label().equals("1p") && m.size() == 3;
        List<Online.Track> s = FanCdnRows.subtitles("[Русский]/s/r.srt", "https://c/v/master.m3u8");
        assert s.size() == 1 && s.get(0).url().equals("https://c/s/r.srt") && FanCdnRows.subtitles("", "").isEmpty();
    }
}
