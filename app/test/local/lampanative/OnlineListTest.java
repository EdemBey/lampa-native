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
}
