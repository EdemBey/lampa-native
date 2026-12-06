package local.lampanative;

import java.util.List;
import java.util.Map;

class OnlineListTest {
    private static Online.Row row(String voice, String q, String title) {
        return new Online.Row("Alloha", title, voice, q, "", "", "p", Map.of());
    }

    private static final List<Online.Row> ROWS = List.of(row("Дубляж", "720p", "Iron Man"), row("Кравец", "1080p", "Iron Man"),
        row("Дубляж", "1080p", "Iron Man"), row("Дубляж", "480p", "Iron Man"));

    void testOneRowAVoiceInOrder() {
        List<OnlineList.Group> g = OnlineList.group(ROWS);
        assert g.size() == 2 && g.get(0).voice().equals("Дубляж") && g.get(0).rows().size() == 3 : g;
    }

    void testQualitiesBestFirst() {
        assert OnlineList.qualities(ROWS).equals(List.of("1080p", "720p", "480p"));
        assert OnlineList.number("4K") == 2160 && OnlineList.number("HD") == -1;
    }

    void testPickIsACeiling() {
        OnlineList.Group d = OnlineList.group(ROWS).get(0), k = OnlineList.group(ROWS).get(1);
        assert OnlineList.pick(d, "").quality().equals("1080p");
        assert OnlineList.pick(d, "720p").quality().equals("720p");
        assert OnlineList.pick(d, "900p").quality().equals("720p");
        assert OnlineList.pick(k, "480p").quality().equals("1080p"); // nothing below: the lowest there is
    }

    void testInfoAndSummary() {
        OnlineList.Group d = OnlineList.group(ROWS).get(0);
        assert OnlineList.info(d, OnlineList.pick(d, ""), "Iron Man", "Alloha").equals("480p ~ 1080p / Alloha");
        assert OnlineList.info(new OnlineList.Group("A", List.of(row("A", "", "Other cut"))), row("A", "", "Other cut"), "Iron Man", "HDrezka")
            .equals("Other cut / HDrezka");
        assert OnlineList.summary("", "").equals("All") && OnlineList.summary("Кравец", "720p").equals("Кравец, 720p");
    }

    void testRememberedBalancerAndSeason() {
        List<String> names = List.of("Alloha", "HDrezka", "Turbo");
        assert OnlineList.balancer("Turbo", names).equals("Turbo");
        assert OnlineList.balancer("Kodik", names).equals("Alloha") && OnlineList.balancer("", names).equals("Alloha");
        assert OnlineList.balancer("x", List.of()).isEmpty();
        assert OnlineList.episodeIn(7, 10) == 7 && OnlineList.episodeIn(7, 6) == 1 && OnlineList.episodeIn(0, 6) == 1;
    }

    private static OnlineList.Group g(String provider, String... qs) {
        List<Online.Row> rows = new java.util.ArrayList<>();
        for (String q : qs) rows.add(new Online.Row(provider, "t", "v", q, "", "", "", Map.of()));
        return new OnlineList.Group("v", rows);
    }

    void testUnsetQualityIsTheDefaultCap() {
        assert OnlineList.pick(g("Kodik", "2160p", "1080p", "720p"), "").quality().equals("1080p") : "1080 ceiling when never chosen";
        assert OnlineList.pick(g("Alloha", "2160p", "1080p", "720p"), "").quality().equals("2160p") : "Alloha passes 2160";
        assert OnlineList.pick(g("Kodik", "2160p", "720p"), "").quality().equals("720p") : "walk down first";
        assert OnlineList.pick(g("Kodik", "2160p", "1440p"), "").quality().equals("1440p") : "none below: the lowest above";
        assert OnlineList.pick(g("Kodik", "1080p", "1080p Ultra"), "").quality().equals("1080p Ultra") : "Ultra first as the ladder";
        assert OnlineList.number("2K") == 1440;
    }

    void testPlaylistEpisodes() {
        assert OnlineList.playlist(5, 3, 0).equals(List.of(1, 2, 3, 4, 5)) : "all: earlier ones too, the pressed at its place";
        assert OnlineList.playlist(200, 150, 25).equals(java.util.stream.IntStream.rangeClosed(138, 162).boxed().toList());
        assert OnlineList.playlist(200, 3, 5).equals(List.of(1, 2, 3, 4, 5)) : "at the start: more after";
        assert OnlineList.playlist(200, 199, 5).equals(List.of(196, 197, 198, 199, 200)) : "at the end: more before";
        assert OnlineList.playlist(200, 7, 1).equals(List.of(7));
        assert OnlineList.playlist(3, 5, 25).equals(List.of(1, 2, 3, 5)) : "a pressed one past the count";
        assert OnlineList.playlist(1, 1, 25).equals(List.of(1));
    }
}
