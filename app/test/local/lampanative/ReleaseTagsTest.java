package local.lampanative;

import java.util.List;

// The cases of the plugin's tools/torbox-tags.test.mjs, minus the ffprobe one (ReleaseTags reads the title only).
class ReleaseTagsTest {
    void testRutrackerTitle() {
        ReleaseTags.Tags r = ReleaseTags.parse("Дюна: Часть вторая / Dune: Part Two (2024) WEB-DL 2160p HDR10+ | Dub + Original (Eng) + Sub (Rus, Eng) | DD+ 5.1");
        assert r.audio().equals(List.of("EN", "RU")) : r.audio();
        assert r.subs().equals(List.of("RU", "EN")) : r.subs();
        assert r.voice().equals(List.of("Dubbed", "Original")) && Lang.RU.get("Dubbed").equals("Дубляж") : r.voice();
        assert r.res().equals("4K") && r.hdr().equals(List.of("HDR10+")) && r.source().equals("WEB-DL");
        assert r.sound().equals(List.of("DD+", "5.1")) : r.sound();
    }

    void testTorrentioFlags() {
        ReleaseTags.Tags r = ReleaseTags.parse("Dune.Part.Two.2024.2160p.UHD.BluRay.REMUX.DV.HDR.HEVC.TrueHD.Atmos.7.1-FGT\n👤 120 💾 70.2 GB ⚙️ TorrentGalaxy\nMulti Audio / 🇬🇧 / 🇷🇺 / 🇺🇦");
        assert r.audio().equals(List.of("EN", "RU", "UK", "MULTI")) : r.audio();
        assert r.hdr().equals(List.of("DV", "HDR")) && r.codec().equals("HEVC") && r.source().equals("Remux");
        assert r.sound().equals(List.of("Atmos", "TrueHD", "7.1")) : r.sound();
        assert r.subs().isEmpty();
    }

    void testMvoMeansRussian() {
        ReleaseTags.Tags r = ReleaseTags.parse("Сёгун / Shogun [S01] (2024) WEBRip 1080p x265 10bit | MVO (LostFilm)");
        assert r.audio().equals(List.of("RU")) && r.voice().equals(List.of("MVO")) : r;
        assert r.res().equals("1080p") && r.codec().equals("HEVC") && r.bit10() && r.source().equals("WEBRip");
    }

    void testPlainWordsAreNotTags() {
        ReleaseTags.Tags r = ReleaseTags.parse("Trust.No.One.2019.720p");
        assert r.audio().isEmpty() && r.source().isEmpty() && r.sound().isEmpty() : r;
        assert ReleaseTags.parse("Film 1080p 👤 5 💾 5.1 GB").sound().isEmpty() : "a size is not 5.1 sound";
        assert ReleaseTags.parse(null).res().isEmpty();
    }

    void testItemLines() {
        assert ReleaseTags.quality("X.2160p").equals("4K") && ReleaseTags.quality("X.1080p").equals("FHD");
        assert ReleaseTags.quality("X.720p").equals("HD") && ReleaseTags.quality("X").equals("SD");
        assert ReleaseTags.isPack("Show S01 1080p") && !ReleaseTags.isPack("Show S01E02 1080p");
        // a show's own name that says "Season" is no pack when the release names its episode
        assert !ReleaseTags.isPack("[Cytox] The Apothecary Diaries S03E09 1080p x265 | Kusuriya no Hitorigoto 3rd Season");
        assert ReleaseTags.isPack("Kusuriya no Hitorigoto 3rd Season 1080p");
    }

    // The plugin's "ffprobe wins and fills what the title lacks" case.
    void testFfprobe() throws Exception {
        org.json.JSONArray probe = new org.json.JSONArray("""
            [{"codec_type": "video", "codec_name": "h264", "width": 1920, "height": 1080},
             {"codec_type": "audio", "codec_name": "ac3", "channels": 6, "tags": {"language": "rus"}},
             {"codec_type": "audio", "codec_name": "eac3", "channels": 6, "tags": {"language": "eng"}},
             {"codec_type": "subtitle", "tags": {"language": "rus"}},
             {"codec_type": "subtitle", "tags": {"language": "und"}}]""");
        ReleaseTags.Tags r = ReleaseTags.parse("Some Movie 2020", probe, "", List.of("HDRezka", "LostFilm"));
        assert r.audio().equals(List.of("RU", "EN")) && r.subs().equals(List.of("RU")) : r;
        assert r.sound().equals(List.of("DD", "DD+", "5.1")) && r.res().equals("1080p") && r.codec().equals("AVC") : r;
        assert r.studios().equals(List.of("HDRezka", "LostFilm"));
    }
}
