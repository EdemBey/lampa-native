package local.lampanative;

import java.util.List;
import java.util.Map;

class DddExtrasTest {
    private static Online.Track t(String l, String u) {
        return new Online.Track(l, u);
    }

    void testListOfTwoQualities() {
        String j = DddExtras.qualityJson(List.of(t("1080p", "https://a/1"), t("720p", "//a/2")), "https://a/1");
        String plain = j.replace("\\/", "/"); // Android's org.json escapes slashes, the host's doesn't
        assert plain.equals("[{\"name\":\"1080p\",\"url\":\"https://a/1\"},{\"name\":\"720p\",\"url\":\"https://a/2\"}]") : j;
    }

    void testAutoWhenThePlayedLinkIsNotListed() {
        String j = DddExtras.qualityJson(List.of(t("1080p", "https://a/1"), t("720p", "https://a/2")), "https://a/m");
        assert j.startsWith("[{\"name\":\"Auto\"") : j;
    }

    void testOneOrNoneIsNoMenu() {
        assert DddExtras.qualityJson(List.of(t("1080p", "https://a/1"), t("720p", "https://a/1")), "https://a/1") == null;
        assert DddExtras.qualityJson(List.of(t("x", "ftp://a")), "https://a/1") == null;
        assert DddExtras.withQuality(Map.of("A", "b"), null).equals(Map.of("A", "b"));
    }
}
