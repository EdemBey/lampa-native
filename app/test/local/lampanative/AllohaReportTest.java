package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

// The player's reports and analytics, field for field as alloha.mjs sends them (report, postEvents, the tick).
class AllohaReportTest {
    private static final AllohaSign.Meta META = new AllohaSign.Meta("https://cdn/m.m3u8", 4000000, 23.976, 1920, 1080, 600.5);

    void testReportShapeIsNodes() throws Exception {
        JSONObject m = new JSONObject(AllohaSign.report("playing", 125.9, "1080", "1", 1700000000000L));
        assert m.length() == 7 : m;
        assert "playing".equals(m.getString("type")) && m.getLong("current_time") == 125;
        assert "1080".equals(m.get("resolution")) : "a string, as s.q is";
        assert "1".equals(m.get("track_id")) : "a string";
        assert m.getInt("speed") == 1 && m.getInt("subtitle") == -1 && m.getLong("ts") == 1700000000000L;
        assert new JSONObject(AllohaSign.report("playback_start", Double.NaN, "720", "1", 1)).getLong("current_time") == 0;
    }

    // The player's AA(quality, audioId): track_id is the playing track's audioId. A film's CDN refused every voice but
    // the first ~16 s in when "1" went for all of them (stream_token_invalid, The Odyssey, 2026-12-08).
    void testTrackIdIsThePlayingTracksAudioId() throws Exception {
        assert "7".equals(new JSONObject(AllohaSign.report("playback_start", 0, "1080", "7", 1)).get("track_id"));
        assert "1".equals(new JSONObject(AllohaSign.report("playback_start", 0, "1080", null, 1)).get("track_id"));
    }

    void testReportAndEventsSendSpeedOne() throws Exception {
        assert AllohaSign.report("playing", 5, "1080", "1", 1).contains("\"speed\":1,");
        String e = AllohaSign.events("t", "d", null, "1080", META, 300, 30, 0, 0, 1000, 0, "s", "r", false, 100000);
        assert e.contains("\"playbackRate\":1,");
    }

    private static JSONObject payload(boolean first, long lastFlush) throws Exception {
        return new JSONObject(AllohaSign.events("tok", "https%3A%2F%2Fx.ru%2F", "Dub", "1080", META, 300, 30, 3000, 900,
            1000, lastFlush, "sid", "rid", first, 100000));
    }

    void testFirstFlushHasViewStartAndPlaybackReady() throws Exception {
        JSONObject p = payload(true, 0);
        JSONArray e = p.getJSONArray("events");
        assert e.length() == 5 : e;
        assert "view_start".equals(e.getJSONObject(0).getString("event_type"));
        assert "playback_ready".equals(e.getJSONObject(1).getString("event_type"));
        JSONObject start = e.getJSONObject(0);
        assert start.getLong("at") == 100000 && start.getLong("since") == 99000 : "since: the player's init";
        assert start.getInt("resumeFrom") == 300 && start.getInt("startupQuality") == 1080;
        assert "Dub".equals(start.getString("startupAudio")) && start.isNull("fileChangeType");
        assert e.getJSONObject(1).getInt("timeToPlaybackReadyMs") == 1500;
        assert p.getString("token").equals("tok") && p.getString("clientRequestId").equals("rid");
        assert p.getString("clientSessionId").equals("sid") && p.getLong("playerInitAt") == 1000;
        assert p.getString("domain").equals("https%3A%2F%2Fx.ru%2F") && !p.getBoolean("isTrailer");
        assert p.getJSONObject("env").getInt("screenW") == 1920 && p.getInt("dropped") == 0;
    }

    void testLaterFlushHasThreeHeartbeatsWithNodesOffsets() throws Exception {
        JSONArray e = payload(false, 70000).getJSONArray("events");
        assert e.length() == 3 : e;
        double[] time = {280, 290, 300};
        for (int k = 0; k < 3; k++) {
            JSONObject h = e.getJSONObject(k);
            assert "heartbeat".equals(h.getString("event_type"));
            assert h.getLong("at") == 100000 - (2 - k) * 10000L : h;
            assert h.getLong("since") == h.getLong("at") - 70000 : "since the last flush";
            assert h.getDouble("currentTime") == time[k] : h;
            assert h.getDouble("playedSecondsDelta") == 10 && h.getLong("bytesLoadedTotal") == 3000;
            assert h.getLong("bytesLoadedDelta") == 300 && h.getLong("currentBitrate") == 4000000;
            assert h.getInt("videoWidth") == 1920 && h.getInt("videoHeight") == 1080;
            assert h.getDouble("currentFrameRate") == 23.976 && h.getDouble("duration") == 600.5;
            assert h.getInt("quality") == 1080 && h.getInt("bufferLength") == 30 && !h.getBoolean("paused");
            assert "https://cdn/m.m3u8".equals(h.getString("manifestUrl")) && h.isNull("url") && h.isNull("subtitle");
        }
    }

    void testMissingMetaIsNullAndTimeNeverNegative() throws Exception {
        JSONObject p = new JSONObject(AllohaSign.events("t", "d", null, "1080", AllohaSign.Meta.NONE, Double.NaN, 45, 0, 0,
            1000, 0, "s", "r", false, 100000));
        JSONObject h = p.getJSONArray("events").getJSONObject(0);
        assert h.getDouble("currentTime") == 0 : "pos - 2 * played / 3 is clamped";
        assert h.isNull("currentBitrate") && h.isNull("manifestUrl") && h.isNull("duration") && h.isNull("audioTrack");
    }

    void testMetaReadsMasterAndVariant() {
        String master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080,FRAME-RATE=23.976\nv.m3u8\n";
        AllohaSign.Meta m = AllohaSign.meta("u", master, "#EXTM3U\n#EXTINF:6.5,\na.m4s\n#EXTINF:3.5,\nb.m4s\n");
        assert m.bitrate() == 4000000 && m.width() == 1920 && m.height() == 1080 && m.fps() == 23.976;
        assert m.duration() == 10 && "u".equals(m.manifestUrl());
        assert AllohaSign.meta("u", "#EXTM3U\n", "#EXTM3U\n").bitrate() == 0;
    }

    // Records what the tick sent; fails every send when open is false.
    private static AllohaSign.Tick run(double pos, double reported, boolean paused, boolean open, List<String> sent) {
        return AllohaSign.tick(pos, reported, paused, type -> {
            if (open) sent.add(type);
            return open;
        });
    }

    void testTickMovedWhilePaused() {
        List<String> sent = new ArrayList<>();
        AllohaSign.Tick t = run(100, 60, true, true, sent);
        assert sent.equals(List.of("resumed", "playing")) : sent;
        assert !t.paused() && t.reportedPos() == 100 && t.flush() && t.played() == 40;
    }

    void testTickMovedWhilePlaying() {
        List<String> sent = new ArrayList<>();
        AllohaSign.Tick t = run(500, 60, false, true, sent);
        assert sent.equals(List.of("playing")) : sent;
        assert t.flush() && t.played() == 45 : "a seek is capped";
        sent.clear();
        t = run(5, Double.NaN, false, true, sent); // the first segment after the start
        assert sent.equals(List.of("playing")) && t.flush() && t.played() == 0 && t.reportedPos() == 5;
    }

    void testTickStillWhilePlayingPauses() {
        List<String> sent = new ArrayList<>();
        AllohaSign.Tick t = run(60, 60, false, true, sent);
        assert sent.equals(List.of("paused")) && t.paused() && !t.flush() && t.reportedPos() == 60;
    }

    void testTickStillWhilePausedOrNeverPlayedSendsNothing() {
        List<String> sent = new ArrayList<>();
        AllohaSign.Tick t = run(60, 60, true, true, sent);
        assert sent.isEmpty() && t.paused() && !t.flush();
        t = run(Double.NaN, Double.NaN, false, true, sent);
        assert sent.isEmpty() && !t.paused() && !t.flush();
    }

    void testTickWithoutASocketKeepsItsState() {
        List<String> sent = new ArrayList<>();
        AllohaSign.Tick t = run(100, 60, true, false, sent);
        assert t.paused() && t.reportedPos() == 60 && !t.flush();
        t = run(100, 60, false, false, sent);
        assert !t.paused() && t.reportedPos() == 60 && !t.flush();
        t = run(60, 60, false, false, sent);
        assert !t.paused() : "the pause is retried on the next tick";
    }
}
