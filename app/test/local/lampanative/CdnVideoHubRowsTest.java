package local.lampanative;

import java.util.List;
import org.json.JSONObject;

class CdnVideoHubRowsTest {
    // Real playlist answers (plapi.cdnvideohub.com), trimmed to the fields the code reads.
    private static final String FILM = """
        {"titleName":"Железный человек","isSerial":false,"items":[
         {"vkId":"19095060830942","voiceType":"Дубляж"},
         {"vkId":"19000043199026","voiceStudio":"Кравец-Рекордз","voiceType":"Многоголосый"},
         {"vkId":"19000043264562","voiceStudio":"Андрей Гаврилов","voiceType":"Авторская"}]}""";
    private static final String SERIES = """
        {"titleName":"Очень странные дела","isSerial":true,"items":[
         {"vkId":"10039270464078","voiceStudio":"Пифагор","voiceType":"Дубляж","season":1,"episode":2},
         {"vkId":"10040100608590","voiceStudio":"LostFilm","voiceType":"Многоголосый","season":1,"episode":1},
         {"vkId":"10039228324430","voiceStudio":"Пифагор","voiceType":"Дубляж","season":1,"episode":1},
         {"vkId":"10040100674126","voiceStudio":"LostFilm","voiceType":"Многоголосый","season":1,"episode":2},
         {"vkId":"10111431236174","voiceStudio":"Леонид Володарский","voiceType":"Одноголосый","season":2,"episode":1}]}""";
    // A real video answer, the signatures cut short.
    private static final String VIDEO = """
        {"unitedVideoId":19095060830942,"sources":{"hlsUrl":"https://vd742.okcdn.ru/video.m3u8?id=1","dashUrl":"https://vd742.okcdn.ru/?id=2",
         "mpegQhdUrl":"","mpeg2kUrl":"","mpeg4kUrl":"","mpegHighUrl":"https://vd742.okcdn.ru/?type=3","mpegFullHdUrl":"https://vd742.okcdn.ru/?type=5",
         "mpegMediumUrl":"https://vd742.okcdn.ru/?type=2","mpegLowUrl":"https://vd742.okcdn.ru/?type=1","mpegLowestUrl":"https://vd742.okcdn.ru/?type=0",
         "mpegTinyUrl":"https://vd742.okcdn.ru/?type=4"}}""";

    void testUrls() {
        assert CdnVideoHubRows.playlistUrl("61237").equals("https://plapi.cdnvideohub.com/api/v1/player/sv/playlist?pub=2058&aggr=kp&id=61237&inct=true");
        assert CdnVideoHubRows.videoUrl("19095060830942", "").equals("https://plapi.cdnvideohub.com/api/v1/player/sv/video/19095060830942");
    }

    // nb557 getStream(): the playlist's vt goes with the video id.
    void testVideoUrlWithVt() {
        String vt = "tpu24b.8M-8WFABLhMQ-HK0njob1w";
        assert CdnVideoHubRows.videoUrl("19267664960222", vt).equals(
            "https://plapi.cdnvideohub.com/api/v1/player/sv/video/19267664960222?vt=" + vt);
        List<Online.Row> rows = CdnVideoHubRows.rows(new JSONObject(FILM).put("vt", vt), 0, 0, "Iron Man");
        assert rows.get(0).page().equals(vt) : rows;
    }

    void testFilmRowsAVoiceEach() {
        List<Online.Row> rows = CdnVideoHubRows.rows(new JSONObject(FILM), 0, 0, "Iron Man");
        assert rows.size() == 3 : rows;
        // the plugin sorts by voice; a voice without a studio is its type
        assert rows.get(0).voice().equals("Андрей Гаврилов") && rows.get(2).voice().equals("Кравец-Рекордз") : rows;
        assert rows.get(1).voice().equals("Дубляж") && rows.get(1).url().equals("19095060830942");
        assert rows.get(0).quality().equals("360p ~ 1080p") && rows.get(0).provider().equals("CDNVideoHub");
    }

    void testSeriesEpisodeAndSeason() {
        JSONObject s = new JSONObject(SERIES);
        List<Online.Row> e2 = CdnVideoHubRows.rows(s, 1, 2, "ST");
        assert e2.size() == 2 && e2.get(0).voice().equals("LostFilm") && e2.get(1).url().equals("10039270464078") : e2;
        // season 2 has only the one voice
        List<Online.Row> s2 = CdnVideoHubRows.rows(s, 2, 1, "ST");
        assert s2.size() == 1 && s2.get(0).voice().equals("Леонид Володарский");
        // asked of a film card: the first season, its first episode
        assert CdnVideoHubRows.rows(s, 0, 0, "ST").get(0).url().equals("10040100608590");
        assert CdnVideoHubRows.rows(s, 1, 9, "ST").isEmpty() && CdnVideoHubRows.rows(s, 3, 1, "ST").isEmpty();
    }

    void testNothing() {
        assert CdnVideoHubRows.rows(new JSONObject("{\"items\":[]}"), 0, 0, "x").isEmpty();
        assert CdnVideoHubRows.rows(null, 1, 1, "x").isEmpty();
        // an item without a video id has nothing to ask for
        assert CdnVideoHubRows.rows(new JSONObject("{\"items\":[{\"voiceType\":\"Дубляж\"}]}"), 0, 0, "x").isEmpty();
    }

    void testQualitiesBestFirstAndHls() {
        List<Online.Track> q = CdnVideoHubRows.qualities(new JSONObject(VIDEO));
        assert q.size() == 6 && q.get(0).label().equals("1080p") && q.get(1).label().equals("720p") && q.get(5).label().equals("144p") : q;
        assert q.get(0).url().endsWith("type=5");
        // no mp4 at all: the HLS link
        List<Online.Track> h = CdnVideoHubRows.qualities(new JSONObject("{\"sources\":{\"hlsUrl\":\"https://a/b.m3u8\",\"mpegHighUrl\":\"\"}}"));
        assert h.size() == 1 && h.get(0).label().equals("HLS");
        assert CdnVideoHubRows.qualities(new JSONObject("{}")).isEmpty();
    }

    void testPlaylistAnswers() throws Exception {
        // the API's 204 (an id it does not know) and a bodiless 500 are "nothing found", an error status otherwise a failure
        assert CdnVideoHubRows.rows(CdnVideoHubRows.playlist(204, ""), 0, 0, "x").isEmpty();
        assert CdnVideoHubRows.rows(CdnVideoHubRows.playlist(500, "{}"), 0, 0, "x").isEmpty();
        boolean failed = false;
        try {
            CdnVideoHubRows.playlist(500, "oops");
        } catch (java.io.IOException e) {
            failed = true;
        }
        assert failed;
        assert CdnVideoHubRows.rows(CdnVideoHubRows.playlist(200, "{\"title_name\":\"T\",\"items\":[{\"vkId\":\"5\"}]}"), 0, 0, "x")
            .get(0).voice().equals("T") : "title_name when titleName is absent";
    }

    // The voice's best height for "Where to watch" (the owner's call, 2026-12-10): the plugin's 4K key is 2160 here.
    void testBestHeight() throws Exception {
        assert CdnVideoHubRows.best(new org.json.JSONObject("{\"sources\":{\"mpeg2kUrl\":\"https://v/4k\",\"mpegFullHdUrl\":\"https://v/fhd\"}}")) == 2160;
        assert CdnVideoHubRows.best(new org.json.JSONObject("{\"sources\":{\"mpegFullHdUrl\":\"https://v/fhd\",\"mpegHighUrl\":\"https://v/hd\"}}")) == 1080;
        assert CdnVideoHubRows.best(new org.json.JSONObject("{\"sources\":{\"hlsUrl\":\"https://v/x.m3u8\"}}")) == 0;
        assert CdnVideoHubRows.best(null) == 0;
    }
}
