package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Our own balancers (Alloha and the ones to come): a search by title and the one link a row leads to. The sources
 * screen asks for the providers Online has, and a row asks for its link when OK is pressed. The other sources
 * (TorBox's) know nothing of it.
 */
public final class Online {
    private Online() {}

    // One row of a balancer's list: the film, the voice and the quality the balancer names, and where its link comes
    // from (page, or the list's own API url). headers: what the link's requests need, once link(row) has asked.
    public record Row(String provider, String title, String voice, String quality, String size,
                      String url, String page, Map<String, String> headers) {
        // The release's own name, when a balancer has one apart from the film's; Alloha names one thing.
        public String name() {
            return title;
        }
    }

    // A named link: one quality of a voice ("1080p"), or one subtitle file ("Русский").
    public record Track(String label, String url) {}

    // A page a person must pass by hand (a human check) before the balancer answers: where to open it and the Referer.
    public record Check(String url, String referer) {}

    public interface Provider {
        String name();

        // The balancer's rows for a film (season 0: a film, not a series): empty when it has none or can't be reached.
        List<Row> find(String title, int season, int episode);

        // The rows for an opened film: the card's year and TMDB id too, for a balancer that searches by them.
        default List<Row> find(Film film, Home.Card card, int season, int episode) {
            return find(film.name(), season, episode);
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

        // The row's subtitle files, valid right after link(row); empty when it has none.
        default List<Track> subtitles(Row row) {
            return List.of();
        }

        // The row's direct link, null when it can't be had (the picker says so and stays where it was).
        String link(Row row);
    }

    private static final List<Provider> ALL = new ArrayList<>();

    // Once per provider at start: a second one with the same label is ignored.
    public static synchronized void register(Provider p) {
        if (p != null && ALL.stream().noneMatch(x -> x.name().equals(p.name()))) ALL.add(p);
    }

    // The reference plugin's balancer order (online_mod.js); a provider it does not name keeps its place before them.
    private static final List<String> ORDER = List.of("Alloha", "Kodik", "HDrezka", "Filmix", "FanSerials", "CDNVideoHub",
        "AniLibria.top", "Naruto Based", "Turbo");

    static {
        register(new AniLibria());
        register(new Kodik());
        register(new Filmix());
        register(new CdnVideoHub());
        register(new FanSerials());
    }

    public static synchronized List<Provider> all() {
        List<Provider> sorted = new ArrayList<>(ALL);
        sorted.sort(java.util.Comparator.comparingInt(p -> ORDER.indexOf(p.name())));
        return sorted;
    }
}
