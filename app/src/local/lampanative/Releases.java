package local.lampanative;

import java.util.List;
import java.util.Map;

/**
 * What a plugin that finds releases extends (the owner's call, 2026-12-27: the torrent search is a plugin like every source, so
 * its update repairs it): the torrents of a film or an episode, each with what its name says. The app keeps the list's screen,
 * its filters and sorting, Play's pick and the playlist; a Debrid plugin turns a release into a link, and without one the
 * player gets a magnet. A Plugin in everything else (its options, fetch(), its texts), with Plugin's rules: only added to, no
 * java.util.function, Optional, streams or java.time. Came with Plugin.API 2.
 */
public abstract class Releases extends Plugin {
    /** The film or episode asked for. */
    public static final class Query {
        public final String imdb; // "tt0111161"; "" when not known
        public final int kitsu; // the anime's id at Kitsu, of this season or of an OVA (then with no imdb); 0: none
        public final int season, episode; // 0, 0: a film
        public final String name, year; // of a title with no IMDb id, to search by; "" otherwise
        public final String asked; // what the user wrote in the list's Search: that alone is searched; "": nothing
        public final String first; // a query to try before the title's own ("kp326"); "": none
        // Made for the app's own plugins, "" for any other: the user's link service as Stremio's addons name it ("torbox") and
        // his key of it, which Torrentio and Comet take in their addresses. Never in a log or a text.
        public final String service, key;
        private final Names names;

        Query(String imdb, int kitsu, int season, int episode, String name, String year, String asked, String first, String service, String key, Names names) {
            this.imdb = imdb;
            this.kitsu = kitsu;
            this.season = season;
            this.episode = episode;
            this.name = name;
            this.year = year;
            this.asked = asked;
            this.first = first;
            this.service = service;
            this.key = key;
            this.names = names;
        }

        /** The title's other names (TMDB's original and English ones; with no IMDb id its original one, none in LampaX 2.1.1 and before), to tell its releases from a namesake's. May ask the network. */
        public List<String> names() {
            return names == null ? List.of() : names.of(imdb);
        }
    }

    interface Names {
        List<String> of(String imdb);
    }

    /**
     * What a release's name says, and its tracker when it tells more; "" or empty where they say nothing. quality: the list's
     * mark and its Quality filter ("4K", "FHD", "HD", "SD", "1080P"). res: "4K", "1080p", "720p", "SD". hdr: "DV", "HDR10+",
     * "HDR10", "HDR". codec: "HEVC", "AV1", "AVC"; bit10: 10 bit. source: "Remux", "BluRay", "WEB-DL"… type: the tracker's own
     * word for the picture ("sdr"), the Video type filter. audio: the languages heard ("RU", "EN", "MULTI"). voice: "Dubbed",
     * "MVO", "DVO", "AVO", "VO", "Original". sound: "Atmos", "TrueHD", "DTS", "DD+", "5.1"… subs: the subtitles' languages.
     * studios: who voiced it. videoCodec, audioCodecs: as the tracker read them from the file, the Video codec and Audio codec
     * filters ("h264", "AC3"); videoCodec "" is codec. pack: a season or a whole series in one torrent.
     */
    public record Tags(String quality, String res, List<String> hdr, String codec, boolean bit10, String source, String type,
                       List<String> audio, List<String> voice, List<String> sound, List<String> subs, List<String> studios,
                       String videoCodec, List<String> audioCodecs, boolean pack) {}

    /**
     * One release. hash: its torrent's, 40 hex digits. file: the index in it of the file asked for (an episode of a pack), -1 not
     * known; name: that file's name, "" not known. title: the release's own name. size: as shown ("4.5 GB"); bytes: when the
     * tracker says them exactly, else 0 and size is read. tracker: its name, several by commas. date: when it came out, ISO 8601,
     * "" not known. languages: of its audio, as the list's language filter counts them ("RU", "EN"). badges: the list's chips, the
     * best picture first ("4K", "DV", "REMUX"; "Disc": a whole disc, which no player opens). tags: see Tags. lacks: its name
     * says it has not the episode asked for. cached: the finder knows that the Query's service has it already; false: it can't say.
     */
    public record Release(String hash, int file, String name, String title, String size, double bytes, int seeders, int peers,
                          String tracker, String date, List<String> languages, List<String> badges, Tags tags, boolean lacks, boolean cached) {}

    /** The releases there are, each torrent once; empty: none. Not on the UI thread. What it throws is shown as "unavailable". */
    public abstract List<Release> find(Query query) throws Exception;

    /**
     * hash is a torrent of the asked episode alone: the same release's torrents of the season's other episodes, by episode, from
     * the asked one out both ways while each next one is there, up to the episode `last`. by: when the answer is due
     * (System.currentTimeMillis()); an episode not found by then ends its side. Empty: a pack, or none.
     */
    public Map<Integer, Release> run(Query query, String hash, int last, long by) throws Exception {
        return Map.of();
    }

    /** It finds releases, no voices: "Where to watch" doesn't ask it. */
    @Override
    public final List<Item> find(Title title) {
        return List.of();
    }
}
