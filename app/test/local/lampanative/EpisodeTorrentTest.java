package local.lampanative;

class EpisodeTorrentTest {
    void testEpisodeInTorrent() {
        Timeline.Playing ep = new Timeline.Playing("k", "c", 1, 2, 0);
        assert Timeline.episodeInTorrent("magnet:?xt=urn:btih:abc", ep) && Timeline.episodeInTorrent("torbox://1/2/a.mkv", ep);
        assert !Timeline.episodeInTorrent("https://h/a.mp4", ep) && !Timeline.episodeInTorrent("magnet:?x", null);
        assert !Timeline.episodeInTorrent("magnet:?x", new Timeline.Playing("k", "c", 0, 0, 0)) && !Timeline.episodeInTorrent(null, ep);
    }
}
