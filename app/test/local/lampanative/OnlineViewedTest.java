package local.lampanative;

class OnlineViewedTest {
    void testKeyIsPerVoiceAndEpisode() {
        String a = OnlineViewed.key("Show", 1, 2, "Dub");
        assert !a.equals(OnlineViewed.key("Show", 1, 2, "Sub"));
        assert !a.equals(OnlineViewed.key("Show", 1, 3, "Dub"));
        assert a.equals(OnlineViewed.key("Show", 1, 2, "Dub"));
        assert OnlineViewed.key("Film", 0, 0, "").equals(Timeline.key("Film", 0, 0));
        assert OnlineViewed.key("Show", 1, 2, "").equals(Timeline.key("Show", 1, 2));
    }
}
