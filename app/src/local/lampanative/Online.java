package local.lampanative;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Our own balancers (the ones built in and the plugins'): a search by title and the one link a row leads to. The sources
 * screen asks for the providers Online has, and a row asks for its link when OK is pressed. The other sources
 * (TorBox's) know nothing of it.
 */
public final class Online {
    private Online() {}

    // One row of a balancer's list: the film, the voice and the quality the balancer names, and where its link comes
    // from (page, or the list's own API url). headers: what the link's requests need, once link(row) has asked. audio: the
    // row's X-DDD-Audio entry as JSON text ({names, pick}: the stream's audio tracks and the one to select), "" none.
    public record Row(String provider, String title, String voice, String quality, String size,
                      String url, String page, Map<String, String> headers, String audio) {
        public Row(String provider, String title, String voice, String quality, String size, String url, String page,
                   Map<String, String> headers) {
            this(provider, title, voice, quality, size, url, page, headers, "");
        }

        // The release's own name, when a balancer has one apart from the film's; Alloha names one thing.
        public String name() {
            return title;
        }
    }

    // A named link: one quality of a voice ("1080p"), or one subtitle file ("Русский").
    public record Track(String label, String url) {}

    // A page a person must pass by hand (a human check) before the balancer answers: where to open it and the Referer; source: the
    // plugin that asked for it (only the app's own plugins may).
    public record Check(String url, String referer, String source) {
        public Check(String url, String referer) {
            this(url, referer, "");
        }
    }

    // An app screen that opens a plugin's human check when the plugin asks on one of its own routes (/turbo/verify of Lampa
    // in LampaX Mobile sets it); null: the route still answers, no screen opens (the TV app brings its checks through find/link).
    static volatile java.util.function.Consumer<Check> opener;

    // One title a source lists for the user to choose (the plugin's similars element). key: what similarTitles.key gives, the
    // saved choice; level: "src" (the source's own list) or "find" (the Kinopoisk lookup's); data: the source's own handle
    // to open it (a post id, a page link, a Kinopoisk id).
    public record Candidate(String title, String original, String year, String info, String key, String level, Object data) {}

    // The list a search left to choose from, in the plugin's order; more: the next "Show more" page (a network call: off the
    // UI thread), null when there is none.
    public record Similars(List<Candidate> items, Supplier<Similars> more) {}

    // What the last find on this thread left to choose from, by provider (Similar.KP: the Kinopoisk lookup's).
    private static final ThreadLocal<Map<String, Similars>> LEFT = ThreadLocal.withInitial(java.util.HashMap::new);

    // A search that was not settled leaves its candidates (null: settled, or nothing found).
    static void leave(String source, Similars left) {
        if (left == null || left.items().isEmpty()) LEFT.get().remove(source);
        else LEFT.get().put(source, left);
    }

    // Whether a find on this thread asked for the Kinopoisk id (KpId.resolve): the screen then knows the source follows
    // the lookup's chosen title.
    private static final ThreadLocal<Boolean> KP_USED = ThreadLocal.withInitial(() -> false);

    static void kpUsed(boolean used) {
        KP_USED.set(used);
    }

    static boolean kpUsed() {
        return KP_USED.get();
    }

    // The Kinopoisk lookup's list left on this thread by the find that just ran (the id-only sources ask by that id).
    public static Similars kpLeft() {
        return LEFT.get().get(Similar.KP);
    }

    // Provider.find with the title chosen before replayed: the plugin's probe.similars (episodeVariants) takes the saved
    // title among the candidates, follows "Show more" for it (three pages, one when nothing is saved) and gives up after
    // three replays; the list it ends with is what similars() then returns.
    static List<Row> replay(Provider p, Film film, Home.Card card, int season, int episode) {
        List<Row> rows = p.find(film, card, season, episode, null);
        String id = card.type() + "_" + card.id();
        for (int replays = 0; ; replays++) {
            Similars left = p.similars();
            if (left == null) return rows;
            String saved = Similar.saved(id, p.name(), left.items().get(0).level());
            List<Candidate> all = left.items();
            Candidate hit = Similar.match(all, saved);
            Similars page = left;
            for (int more = 0; hit == null && page.more() != null && more < (saved == null ? 1 : 3); more++) {
                Similars next = page.more().get();
                if (next == null) break;
                page = next;
                all = Similar.merge(all, next.items());
                hit = Similar.match(next.items(), saved);
            }
            if (hit == null || replays >= 3) {
                leave(p.name(), new Similars(all, page.more()));
                return rows;
            }
            rows = p.find(film, card, season, episode, hit);
        }
    }

    // online_mod_blockedlink: a source that says so (HDrezka's page, a plugin's Problem) says it in these words, Lang has them
    static final String BLOCKED = "Sorry, this video is not available in your region";

    // online_mod_authorization_required + ' FanSerials': a source waiting for a sign-in says it in these words and keeps its own row in "Where to watch"
    static final String AUTH = "Authorization required FanSerials";

    public interface Provider {
        String name();

        // The balancer's rows for a film (season 0: a film, not a series): empty when it has none or can't be reached.
        List<Row> find(String title, int season, int episode);

        // The rows for an opened film: the card's year and TMDB id too, for a balancer that searches by them.
        default List<Row> find(Film film, Home.Card card, int season, int episode) {
            return find(film.name(), season, episode);
        }

        // The same for the title the user chose from similars() (null: none chosen, as find above); a source that lists
        // candidates implements this and makes the 4-argument find Online.replay(...) of it.
        default List<Row> find(Film film, Home.Card card, int season, int episode, Candidate pick) {
            return find(film, card, season, episode);
        }

        // The candidates the last find on this thread left to choose from (several titles, or one not sure): valid right
        // after the call, as problem(); null when it settled (rows or nothing). The saved choice is already replayed.
        default Similars similars() {
            return LEFT.get().get(name());
        }

        // What the link's requests need; empty until link(row) has signed it.
        default Map<String, String> headers(Row row) {
            return row.headers();
        }

        // Why the last find or link gave nothing, when the balancer knows (sign-in needed, Premium): shown to the user.
        default String problem() {
            return null;
        }

        // Set after a find or link that failed on a human check: the page to pass it on (TurboCheck); null otherwise.
        default Check check() {
            return null;
        }

        // Every quality the balancer gave for the row's voice (best first), valid right after link(row): the player's quality
        // menu. Empty: the provider doesn't say (the picker then asks the voice's other rows, a row a quality).
        default List<Track> qualities(Row row) {
            return List.of();
        }

        // Where the player asks for the row's qualities itself when it opens the episode (the plugin's qualitySourceUrl →
        // X-DDD-Quality-Sources); "": none, qualities() says them.
        default String qualitySource(Row row) {
            return "";
        }

        // The row's subtitle files, valid right after link(row); empty when it has none.
        default List<Track> subtitles(Row row) {
            return List.of();
        }

        // Drops what the balancer keeps of a title between finds (its search, page, playlist): the next find asks again.
        // Reload, a picked or forgotten title call it; a balancer that keeps nothing needs nothing.
        default void forget(Home.Card card) {
        }

        // The player's own key for the row, valid right after link(row) (the plugin's ddd_key → X-DDD-Item-Keys); "": none.
        default String itemKey(Row row) {
            return "";
        }

        // Where the player lists and switches the row's voices (the plugin's X-DDD-Voiceover-Path); "": none.
        default String voiceoverPath(Row row) {
            return "";
        }

        // The audio track to select in the row's stream, as one X-DDD-Audio entry as JSON text ({names, pick}); "": none
        // (the voice is the stream's own, or the balancer's voiceoverPath switches it).
        default String audio(Row row) {
            return row.audio();
        }

        // The balancer's own skip marks for the row, valid right after link(row): one X-DDD-Segments entry as JSON text
        // (the plugin's {url} / {segments}); "": none, OnlineSkips then asks the public sources.
        default String skips(Row row) {
            return "";
        }

        // The anime entry the row is of, for the skip marks OnlineSkips asks (the plugin's skipOf), valid right after link(row);
        // null: it knows none.
        default OnlineSkips.Ids anime(Row row) {
            return null;
        }

        // The best height the row's voice really has (1080, 2160), asked for each voice "Where to watch" draws: the
        // plugin's qWatch for Alloha, the owner's call for CDNVideoHub (2026-12-10). 0: the provider can't say.
        default int best(Row row) {
            return 0;
        }

        // Whether best() is worth a request a voice.
        default boolean bests() {
            return false;
        }

        // Whether it answers a season's episode 0: Kodik's list has them, a plugin says for itself (Alloha's does).
        default boolean specials() {
            return ZERO.contains(name());
        }

        // The row's direct link, null when it can't be had (the picker says so and stays where it was).
        String link(Row row);
    }

    /**
     * An OVA picked from Episodes' OVA list, asked in its show's place of the plugins that take parts (Plugin.parts): by its own
     * Kinopoisk id (YummyAnime's remote_ids, else the Kinopoisk lookup by its title and year), never by its show's ids. card:
     * TitleKept.key of the show; id: YummyAnime's.
     */
    record Only(String card, int id, int kp, String title, String original, int year) {}

    private static volatile Only only;

    // The film page sets it right before "Where to watch" opens on the part and clears it for every other way in.
    static void only(Only o) {
        only = o;
    }

    static Only only() {
        return only;
    }

    /**
     * A pick of the film page's "Порядок просмотра" (yummyani.js openKodik, l.469): the source that opens a franchise by its parts
     * (Kodik) opens on that one. card: TitleKept.key of the film; shikimori: the part's id; part: its place in the order
     * (yani_part_index); urls / own: the order's urls and the page's own Shikimori ids (yani_order_urls / yani_shikimori), which the
     * neighbouring part is found by; yani: reads YummyAnime (from the mirror).
     */
    record Part(String card, long shikimori, int part, List<String> urls, List<String> own, Yani.Fetch yani) {}

    private static volatile Part part;

    // The film page sets it right before the picker opens on the part and clears it for every other way in.
    static void part(Part p) {
        part = p;
    }

    static Part part() {
        return part;
    }

    private static final List<Provider> ALL = new ArrayList<>();

    // Once per provider at start: a second one with the same label is ignored.
    public static synchronized void register(Provider p) {
        if (p != null && ALL.stream().noneMatch(x -> x.name().equals(p.name()))) ALL.add(p);
    }

    // A plugin removed, or replaced by its new version (PluginStore): every source it brought.
    static synchronized void unregister(String plugin) {
        ALL.removeIf(p -> p instanceof PluginSource s && s.id.equals(plugin));
    }

    // A plugin's own source (not one of its also()), for what is asked of the plugin itself: its paths on the local server.
    static synchronized PluginSource plugin(String id) {
        for (Provider p : ALL) if (p instanceof PluginSource s && s.main && s.id.equals(id)) return s;
        return null;
    }

    // The app's own balancers the user removed (Settings → Sources → Manage sources). They stay registered, only out of
    // all(): Kodik's episode numbers and the player's local routes (Alloha's plugin serves them) go on without them.
    private static volatile Set<String> removed = Set.of();

    static void removed(Collection<String> names) {
        removed = Set.copyOf(names);
    }

    // The reference plugin's balancer order (online_mod.js); a user's plugin comes after them (Collaps is a plugin of the app's own).
    // Then the torrents' two plugins, which are no balancers: their names are the app's own too (PluginIndex.allowed).
    static final List<String> ORDER = List.of("Alloha", "Kodik", "HDrezka", "Collaps", "Collaps (DASH)", "Filmix", "FanCDN", "FanSerials", "CDNVideoHub",
        "AniLibria.top", "Naruto Based", "Turbo", "Torrents", "TorBox");

    static {
        register(new Kodik());
    }

    private static final List<String> ZERO = List.of(KodikRows.NAME);

    // The sources to ask: for a season's episode 0 those that know it (specials), for an OVA Kodik and the plugins that take
    // parts (Alloha's); for a film (season 0) or any other episode all.
    static List<Provider> of(int season, int episode) {
        return of(season, episode, false);
    }

    static List<Provider> of(int season, int episode, boolean ova) {
        List<Provider> out = all();
        if (ova) out.removeIf(p -> p instanceof PluginSource s ? !s.parts : !ZERO.contains(p.name())); // told which one apart from the card: Online.part, Online.only
        else if (season > 0 && episode == 0) out.removeIf(p -> !p.specials());
        return out;
    }

    // The sources the user has, in the plugin's order: the balancers. The torrents' finder and link service are not among them.
    public static List<Provider> all() {
        List<Provider> out = known();
        out.removeIf(p -> removed.contains(p.name()) || p instanceof PluginSource s && !s.balancer());
        return out;
    }

    // The plugin that finds releases (the torrent search) and the one that turns a release into a link (TorBox), unless the user
    // turned it off; null: none.
    // shortcut: the first of each; a second finder or service beside them needs its lists merged and a pick of the service
    static PluginSource finder() {
        for (Provider p : known()) if (p instanceof PluginSource s && s.releases != null && !removed.contains(p.name())) return s;
        return null;
    }

    static PluginSource service() {
        for (Provider p : known()) if (p instanceof PluginSource s && s.debrid != null && !removed.contains(p.name())) return s;
        return null;
    }

    // Whether there is anything to play from: a balancer or the torrent search. None: the user turned every source off.
    static boolean any() {
        return finder() != null || !all().isEmpty();
    }

    // Those and the removed ones.
    static synchronized List<Provider> known() {
        List<Provider> sorted = new ArrayList<>(ALL);
        sorted.sort(java.util.Comparator.comparingInt(p -> ORDER.contains(p.name()) ? ORDER.indexOf(p.name()) : ORDER.size()));
        return sorted;
    }
}
