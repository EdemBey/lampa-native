package local.lampanative;

class AllohaPlaceTest {
    void testPlaceIsTheViewersAlone() {
        AllohaPlace p = new AllohaPlace();
        assert p.served(190, 840) && p.at == 840 : "the first one, wherever he starts";
        assert !p.served(272, 1200) && !p.served(25, 110) && p.at == 840 : p.at;
        assert p.served(191, 844.4) && !p.served(191, 844.4) && !p.served(211, 928) && !p.served(4, 20) && p.at == 844.4 : p.at;
        assert p.served(192, 848.8) && p.at == 848.8;
        assert !p.served(20, 88) && p.at == 848.8 : "a seek: one alone isn't one yet";
        assert !p.served(300, 1320) && p.served(21, 92.4) && p.served(22, 96.8) && p.at == 96.8 : p.at;
    }

    // A segment's directory says which voice and quality the player plays; only the last eight playlists are kept.
    void testGivenPlaylists() {
        AllohaGiven g = new AllohaGiven();
        g.put("https://cdn/ru/", "2160", "(Russian) Russian");
        g.put("https://cdn/en/", "2160", null);
        assert g.of("https://cdn/ru/").equals(new AllohaGiven.Playlist("2160", "(Russian) Russian"));
        assert g.of("https://cdn/en/").audio().isEmpty() && g.of("https://cdn/uk/") == null;
        for (int i = 0; i < 6; i++) g.put("https://cdn/" + i + "/", "360", "");
        g.put("https://cdn/ru/", "360", "ru"); // given again: the newest
        g.put("https://cdn/6/", "360", "");
        assert g.of("https://cdn/en/") == null && g.of("https://cdn/ru/").label().equals("360") && g.of("https://cdn/0/") != null;
    }
}
