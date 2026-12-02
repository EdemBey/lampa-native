package local.lampanative;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

// The plugin's normalizeParserResults and searchPublicTrackers merge, on a made-up Jackett answer (indexers/all/results).
class ParserRowsTest {
    static final String A = "9c1cf8aa4f0a00fda70d149238e7d0fe0b352a00", B = "1111111111111111111111111111111111111111";

    static JSONArray results() throws Exception {
        return new JSONObject("""
            {"Results": [
              {"Title": "Some Show S01E02 1080p WEB-DL | Dub (Rus) + Sub (Eng)", "Tracker": "rutracker, kinozal", "Size": 1500000000,
               "Seeders": 12, "Peers": 4, "PublishDate": "2024-05-01T12:00:00Z",
               "MagnetUri": "magnet:?xt=urn:btih:9C1CF8AA4F0A00FDA70D149238E7D0FE0B352A00&dn=x",
               "info": {"quality": "1080", "videotype": "HDR", "voices": ["LostFilm", "HDRezka"]},
               "ffprobe": [{"codec_type": "video", "codec_name": "h264", "width": 1920, "height": 1080, "bitrate": 5},
                           {"codec_type": "audio", "codec_name": "ac3", "channels": 6, "tags": {"language": "rus"}},
                           {"codec_type": "audio", "codec_name": "eac3", "channels": 6, "tags": {"language": "eng"}}]},
              {"Title": "Same hash again", "InfoHash": "9c1cf8aa4f0a00fda70d149238e7d0fe0b352a00", "Size": 1},
              {"Title": "By field", "InfoHash": "1111111111111111111111111111111111111111", "Size": 2147483648, "Seeders": 3, "Leechers": 9},
              {"Title": "No hash at all", "Size": 5}]}""").getJSONArray("Results");
    }

    void testNormalize() throws Exception {
        List<TorBoxRows.Entry> e = TorBoxRows.parserEntries(results());
        assert e.size() == 2 : "a row with no hash is dropped, a hash is kept once (the first): " + e.size();
        assert e.get(0).hash().equals(A) && e.get(0).title().startsWith("Some Show") && e.get(0).seeders() == 12;
        assert e.get(0).size().equals("1.40 GB") : "the plugin's formatBytes: " + e.get(0).size();
        assert e.get(1).hash().equals(B) && new JSONObject(e.get(1).extra()).getInt("peers") == 9 : "Peers || Leechers";
        assert TorBoxRows.btih(new JSONObject("{\"InfoHash\": \"MFRGGZDFMZTWQ2LKNNWG23TPOBYXE43U\"}")).length() == 40 : "base32";
        assert TorBoxRows.btih(new JSONObject("{\"MagnetUri\": \"magnet:?dn=x&xt=urn:btih:" + A + "\"}")).equals(A);
        assert TorBoxRows.btih(new JSONObject("{}")).isEmpty();
    }

    void testMerge() throws Exception {
        List<TorBoxRows.Entry> parsed = TorBoxRows.parserEntries(results());
        TorBoxRows.Entry tio = new TorBoxRows.Entry(A, 4, "Torrentio's name", List.of(), "1 GB", 99, "x", List.of("EN"), 1, false, "Ep.mkv",
            "https://torrentio.example/resolve/x", "raw", "");
        TorBoxRows.Entry only = new TorBoxRows.Entry("2".repeat(40), -1, "Only Torrentio", List.of(), "1 GB", 1, "x", List.of("EN"), 1, false, "", "", "raw", "");
        List<TorBoxRows.Entry> m = TorBoxRows.merge(parsed, List.of(tio, only));
        assert m.size() == 3 && m.get(0).hash().equals(A) && m.get(2).hash().equals(only.hash()) : "the parser's rows first, Torrentio's new ones after";
        TorBoxRows.Entry both = m.get(0);
        assert both.title().startsWith("Some Show") && both.seeders() == 12 : "the parser's row stays";
        assert both.direct().equals(tio.direct()) && both.fileIdx() == 4 && both.filename().equals("Ep.mkv") : "with Torrentio's link";
        assert !both.extra().isEmpty() && only.extra().isEmpty();
    }

    void testPageCarriesExtra() throws Exception {
        List<TorBoxRows.Entry> e = TorBoxRows.parserEntries(results());
        Sources.Page p = Sources.parse(TorBoxRows.page(e, java.util.Set.of(), 0, h -> java.util.Set.of(A)));
        Sources.Source a = p.streams().get(1); // biggest first: B, then A
        assert a.hash().equals(A) && a.extra().contains("\"peers\":4") && a.raw().startsWith("Some Show") : a;
        assert a.cached() == 1 && p.streams().get(0).cached() == 0;
    }

    void testOnlyThisTitleAndSeason() throws Exception {
        List<String> names = List.of("New Girl");
        JSONObject ours = new JSONObject("{\"Title\":\"Новенькая / New Girl / Сезон: 1 / Серии: 1-24\",\"info\":{\"originalname\":\"New Girl\",\"seasons\":[1]}}");
        JSONObject later = new JSONObject("{\"Title\":\"Новенькая / New Girl / Сезон: 7\",\"info\":{\"seasons\":[7]}}");
        JSONObject other = new JSONObject("{\"Title\":\"Новенькая 1 сезон (1-20 из 20) / Новенька (2019) WEB-DL\",\"info\":{\"originalname\":\"Новенькая\",\"seasons\":[1]}}");
        JSONObject plain = new JSONObject("{\"Title\":\"New.Girl.S01.1080p\"}");
        assert TorBoxRows.ofThis(ours, names, 1) && TorBoxRows.ofThis(plain, names, 1);
        assert !TorBoxRows.ofThis(later, names, 1) : "another season";
        assert !TorBoxRows.ofThis(other, names, 1) : "another series of that Russian name";
        assert !TorBoxRows.ofThis(new JSONObject("{\"Title\":\"New Girlfriend 2014\"}"), names, 0) : "whole words";
        assert TorBoxRows.ofThis(other, List.of(), 1) : "no names known: kept";
    }
}
