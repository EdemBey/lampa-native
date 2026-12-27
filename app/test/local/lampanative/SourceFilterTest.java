package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

class SourceFilterTest {
    static SourceFilter.Row r(String hash, String raw, String size, int seeders, String tracker) {
        return SourceFilter.row(new Sources.Source(hash, 0, hash, List.of(), size, seeders, tracker, List.of(), 1, null, null, raw));
    }

    static List<SourceFilter.Row> rows() {
        return List.of(
            r("a", "Dune.2160p.REMUX.HEVC\n👤 10 💾 70 GB ⚙️ RuTor\n🇬🇧 / 🇷🇺", "70 GB", 10, "RuTor"),
            r("b", "Dune.1080p.WEB-DL.x264\n👤 99 💾 4.2 GB ⚙️ YTS\n🇬🇧", "4.2 GB", 99, "YTS"),
            r("c", "Dune.1080p.BluRay.x264\n👤 99 💾 9 GB ⚙️ YTS", "9 GB", 99, "YTS"),
            r("d", "Dune.720p\n👤 5 💾 800 MB ⚙️ EZTV", "800 MB", 5, "EZTV"));
    }

    static String hashes(List<SourceFilter.Row> l) {
        StringBuilder b = new StringBuilder();
        for (SourceFilter.Row x : l) b.append(x.s().hash());
        return b.toString();
    }

    void testFacts() {
        SourceFilter.Facts f = rows().get(0).f();
        assert f.quality().equals("4K") && f.codec().equals("HEVC") && f.langs().equals(List.of("EN", "RU")) : f;
        assert f.bytes() == 70 * Math.pow(1024, 3) && f.videoType().equals("unknown") && f.trackers().equals(List.of("RuTor"));
        assert SourceFilter.bytes("800 MB") == 800 * 1024 * 1024 && SourceFilter.bytes("") == 0;
    }

    void testSorts() {
        List<SourceFilter.Row> all = rows();
        Map<String, String> none = SourceFilter.defaults();
        // seeders desc: the plugin sorts ascending, ties by the quality order, then turns the list over: b and c tie, the
        // worse quality (c, FHD both: the list's order, a later index first once reversed)
        assert hashes(SourceFilter.apply(all, none, "seeders")).equals("cbad") : hashes(SourceFilter.apply(all, none, "seeders"));
        assert hashes(SourceFilter.apply(all, none, "size_desc")).equals("acbd");
        assert hashes(SourceFilter.apply(all, none, "size_asc")).equals("dbca");
        assert hashes(SourceFilter.apply(all, none, "age")).equals("dcba") : "no dates: the whole list turned over, as the plugin";
        assert hashes(SourceFilter.apply(all, none, "nonsense")).equals("cbad") : "an unknown key is the first sort";
    }

    void testFilters() {
        List<SourceFilter.Row> all = rows();
        assert SourceFilter.values(all, "quality").equals(List.of("4K", "FHD", "HD")) : SourceFilter.values(all, "quality");
        assert SourceFilter.values(all, "tracker").equals(List.of("EZTV", "RuTor", "YTS"));
        assert SourceFilter.values(all, "lang").equals(List.of("EN", "RU"));
        assert SourceFilter.values(all, "video_codec").equals(List.of("AVC", "HEVC"));
        assert SourceFilter.values(all, "translation").isEmpty() && SourceFilter.values(all, "audio_codec").isEmpty();
        Map<String, String> f = SourceFilter.defaults();
        f.put("tracker", "YTS");
        assert hashes(SourceFilter.apply(all, f, "size_desc")).equals("cb");
        f.put("lang", "RU");
        assert SourceFilter.apply(all, f, "size_desc").isEmpty() : "both filters must hold";
        f = SourceFilter.defaults();
        f.put("video_codec", "hevc");
        assert hashes(SourceFilter.apply(all, f, "size_desc")).equals("a") : "the codec without case";
    }

    void testParserRowFacts() throws Exception {
        Releases.Tags tags = new Releases.Tags("1080P", "1080p", java.util.List.of("HDR"), "AVC", false, "WEB-DL", "hdr",
            java.util.List.of("RU", "EN"), java.util.List.of(), java.util.List.of("DD", "DD+", "5.1"), java.util.List.of(),
            java.util.List.of("LostFilm", "HDRezka"), "h264", java.util.List.of("AC3", "EAC3"), false);
        Releases.Release release = new Releases.Release("h", -1, "", "Some Show S01E02 1080p WEB-DL | Dub (Rus) + Sub (Eng)",
            "1.40 GB", 1.5e9, 12, 4, "rutracker, kinozal", "2024-05-01T12:00:00Z", java.util.List.of(),
            java.util.List.of("1080p"), tags, false, false);
        Sources.Source s = new Sources.Source("h", -1, "Some Show S01E02 1080p WEB-DL | Dub (Rus) + Sub (Eng)",
            java.util.List.of("1080p"), "1.40 GB", 12, "rutracker, kinozal", java.util.List.of(), 0, null, null, "", "", release);
        SourceFilter.Facts f = SourceFilter.row(s).f();
        assert f.quality().equals("1080P") : "info.quality wins, as the plugin writes it: " + f.quality();
        assert f.videoType().equals("hdr") && f.voices().equals(List.of("LostFilm", "HDRezka")) : f;
        assert f.audioCodecs().equals(List.of("AC3", "EAC3")) && f.codec().equals("h264") : f;
        assert f.langs().equals(List.of("RU", "EN")) : "the title's, then ffprobe's: " + f.langs();
        assert f.peers() == 4 && f.bytes() == 1.5e9 && f.age() > 0 && f.trackers().equals(List.of("rutracker", "kinozal")) : f;
        assert f.tags().res().equals("1080p") && f.tags().studios().equals(List.of("LostFilm", "HDRezka"));
        assert SourceFilter.age(0, 1000).equals("n/a") && SourceFilter.age(1000, 1000 + 3 * 86400_000L).equals("3d ago");
        assert SourceFilter.age(1000, 1000 + 90_000).equals("1m ago");
    }

    void testStored() {
        Map<String, String> f = SourceFilter.defaults();
        f.put("quality", "FHD");
        assert SourceFilter.load(SourceFilter.save(f)).equals(f);
        assert SourceFilter.load("{bad").equals(SourceFilter.defaults()) : "bad JSON: the defaults";
        assert SourceFilter.load("{\"lang\":\"RU\"}").get("quality").equals("all") : "a missing key is All";
    }
}
