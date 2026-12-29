package local.lampanative;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// The mapPlaylist cases of alloha-sign.test.mjs, in the Java rewrite's format: /seg?u=<url>&k=<key>[&t=<second>&n=<number>].
class HlsRewriteTest {
    private static final Pattern SEG = Pattern.compile("/seg\\?u=([^&\"]*)&k=[^&\"]*(?:&t=(\\d+))?");

    // Every proxied URI in order as "file@t" (t absent: "file@-").
    private static List<String> seen(String playlist) {
        List<String> out = new ArrayList<>();
        Matcher m = SEG.matcher(HlsRewrite.rewrite(playlist, "key"));
        while (m.find()) {
            String url = URLDecoder.decode(m.group(1), StandardCharsets.UTF_8);
            out.add(url.substring(url.lastIndexOf('/') + 1) + "@" + (m.group(2) == null ? "-" : m.group(2)));
        }
        return out;
    }

    void testSegmentsStampedWithStartTimeAndNothingElse() {
        String pl = String.join("\n", "#EXTM3U", "#EXT-X-MAP:URI=\"init.mp4\"", "#EXTINF:6.0,", "seg-1.m4s",
            "#EXTINF:4.0,", "seg-2.m4s", "#EXT-X-DISCONTINUITY", "#EXTINF:6.0,", "seg-3.m4s", "stray.m4s", "#EXT-X-ENDLIST");
        List<String> got = seen(pl);
        assert List.of("init.mp4@-", "seg-1.m4s@0", "seg-2.m4s@6", "seg-3.m4s@10", "stray.m4s@-").equals(got) : got;
    }

    void testMasterVariantsGetNoPosition() {
        List<String> got = seen("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nindex-1.m3u8");
        assert List.of("index-1.m3u8@-").equals(got) : got;
    }

    void testBytesAreTheTextInUtf8() {
        String pl = "#EXTM3U\n#EXTINF:6.0,\r\nseg 1.ts\n\n#EXTINF:4.0,\nсег-2.ts";
        assert new String(HlsRewrite.bytes(pl, "k"), StandardCharsets.UTF_8).equals(HlsRewrite.rewrite(pl, "k"));
        assert HlsRewrite.rewrite(pl, "k").endsWith("&t=6&n=1\n") : HlsRewrite.rewrite(pl, "k");
    }

    void testEachLineIsMappedBeforeItIsRewritten() {
        String pl = "#EXTM3U\n#EXTINF:6.0,\r\nseg1.ts\n#EXTINF:4.0,\nseg2.ts";
        String mapped = new String(HlsRewrite.bytes(pl, "k", l -> l.startsWith("#") ? l : "https://cdn/v/" + l), StandardCharsets.UTF_8);
        assert mapped.equals(HlsRewrite.rewrite(pl.replace("seg", "https://cdn/v/seg"), "k")) : mapped;
    }

    void testKeyUriGetsNoPositionAndTagsStay() {
        String out = HlsRewrite.rewrite("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k.bin\"\n#EXTINF:6.006,\ns.ts\n", "a b");
        assert out.contains("URI=\"/seg?u=k.bin&k=a%20b\"") : out;
        assert out.contains("#EXTINF:6.006,\n/seg?u=s.ts&k=a%20b&t=0&n=0\n") : out;
    }
}
