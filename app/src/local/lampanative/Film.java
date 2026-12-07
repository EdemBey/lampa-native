package local.lampanative;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The worker's /card answer: the film page, every text ready to draw. Tested on the Mac (FilmTest). */
record Film(String name, String original, String line, String overview, List<Score> scores,
            List<Score> seasons, String imdb, List<Season> episodes, String people, List<Actor> cast,
            String collection, List<Home.Card> parts, String trailer, int runtime, List<Home.Card> similar,
            String where, boolean family, String cert) {

    // Settings → Country ("" none): /card's where to watch ("On Netflix · Disney+", "" none). Set at start;
    // a new country restarts the app. ponytail: a static as Home.worker is; a parameter if it ever changes in-process
    static String country = "";

    // trailer: its YouTube video ("" none); runtime: a film's minutes (0 unknown, a series); similar: More like this
    // (TMDB's recommendations); family: a family or children's title (its page has a parents' note), cert: its rating
    // there ("PG", "" none); without them: a page drawn before /card answers, the tests' films.
    Film(String name, String original, String line, String overview, List<Score> scores, List<Score> seasons,
         String imdb, List<Season> episodes, String people, List<Actor> cast, String collection, List<Home.Card> parts) {
        this(name, original, line, overview, scores, seasons, imdb, episodes, people, cast, collection, parts, "");
    }

    Film(String name, String original, String line, String overview, List<Score> scores, List<Score> seasons,
         String imdb, List<Season> episodes, String people, List<Actor> cast, String collection, List<Home.Card> parts,
         String trailer) {
        this(name, original, line, overview, scores, seasons, imdb, episodes, people, cast, collection, parts, trailer, 0);
    }

    Film(String name, String original, String line, String overview, List<Score> scores, List<Score> seasons,
         String imdb, List<Season> episodes, String people, List<Actor> cast, String collection, List<Home.Card> parts,
         String trailer, int runtime) {
        this(name, original, line, overview, scores, seasons, imdb, episodes, people, cast, collection, parts, trailer,
            runtime, List.of(), "", false, "");
    }

    // A runtime as the page's line says it: "2h 46m", "58m".
    static String length(int minutes) {
        return (minutes >= 60 ? minutes / 60 + "h " : "") + minutes % 60 + "m";
    }

    // When a film started now ends ("ends at 23:41"); "" without a runtime.
    static String endsAt(int runtime, LocalTime now) {
        return runtime > 0 ? Lang.t("ends at ") + now.plusMinutes(runtime).format(DateTimeFormatter.ofPattern("HH:mm")) : "";
    }

    /** A score as drawn: "RT" / "99%", colored by score (0-100). The verdict comes first. */
    record Score(String label, String text, int score) {}

    // An OVA of this show as a film of its own (its torrents: the owner's call, 2026-12-07): its name, so its point and
    // history key are its own, and imdb the id its sources are asked by (TorBoxRows.kitsuFilm); none of the show's seasons.
    Film ova(String title, String id) {
        return new Film(title, "", "", "", List.of(), List.of(), id, List.of(), "", List.of(), "", List.of(), "", 0, List.of(), "", family, "");
    }

    /** A season and how many episodes it has (series only, no specials). */
    record Season(int number, int episodes) {}

    /**
     * An episode's row (the worker's /season): its name, runtime in minutes (0: unknown), overview, still path, and
     * the day it airs ("2026-11-10", "" when TMDB has none), TMDB's score x 10 (0: no votes).
     */
    record Episode(int number, String name, int runtime, String overview, String still, String airDate, int vote) {}

    // v: the answer's version (2: air dates; 3: TMDB's score x 10, the ratings page's fallback), so a day-old cached
    // answer of an older one is never read.
    static String seasonUrl(Home.Card c, int season) {
        return Home.worker + "/season/" + c.id() + "/" + season + "?v=3";
    }

    // lang: an audio language ("RU"), its names and overviews where TMDB has them (Story so far); null: English
    static String seasonUrl(Home.Card c, int season, String lang) {
        return seasonUrl(c, season) + (lang == null ? "" : "&lang=" + lang);
    }

    // What a source list or DDD calls what is played: "Foundation · S3 E5", a film's name alone (season 0).
    String heading(int season, int episode) {
        return season > 0 ? name + " · " + Lang.t("S") + season + " " + Lang.t("E") + episode : name; // online_mod_season_short, _episode_short
    }

    // Whether there is something to watch: an IMDb id for the sources, and for a series an episode out (a series with
    // none yet has no seasons to open: Episodes needs the first).
    boolean watchable(boolean series) {
        return !imdb.isEmpty() && (!series || !episodes.isEmpty());
    }

    // A trailer's address; null unless the worker's video is a YouTube id (letters, digits, - and _ only: it is
    // appended to a URL that any app may open).
    static String trailerUrl(String video) {
        return video != null && video.matches("[A-Za-z0-9_-]{6,20}") ? "https://www.youtube.com/watch?v=" + video : null;
    }

    // An episode row's title: "8 · Better Call Saul"; TMDB's stand-in name till it has one ("Episode 9") just once.
    static String title(int number, Episode e) {
        return e == null || e.name().isEmpty() || e.name().equals("Episode " + number) ? Lang.t("Episode ") + number
            : number + " · " + e.name();
    }

    // An episode not out yet: "Airs tomorrow", "Airs Tuesday, 10 Nov"; "" once out or undated.
    static String airs(String date, LocalDate today) {
        LocalDate at = Cub.date(date);
        if (at == null || !at.isAfter(today)) return ""; // none, out already, or a date in a shape we can't read
        String[] d = Cub.day(at, today);
        return d[0].equals("Tomorrow") ? "Airs tomorrow" : "Airs " + d[0] + ", " + d[1];
    }

    // Story so far: up to n episodes before at (Timeline.resume's [season, episode], where Continue goes on),
    // oldest first, back into the seasons before. Empty: nothing watched before it (or at null: watched to the end).
    static List<int[]> before(List<Season> seasons, int[] at, int n) {
        List<int[]> all = new ArrayList<>();
        for (Season s : seasons) for (int e = 1; e <= s.episodes(); e++) all.add(new int[] {s.number(), e});
        for (int i = 0; at != null && i < all.size(); i++) {
            if (all.get(i)[0] == at[0] && all.get(i)[1] == at[1]) return all.subList(Math.max(0, i - n), i);
        }
        return List.of();
    }

    // POST /recap to the home server (voice-claude.py): the series, the last episode watched and the overviews up to
    // it, [label, name, overview] oldest first. key: what it keeps the summary under, written once per episode.
    static String recapBody(Home.Card c, int season, int episode, List<String[]> episodes, String language)
        throws JSONException {
        JSONArray a = new JSONArray();
        for (String[] e : episodes) a.put(new JSONArray().put(e[0]).put(e[1]).put(e[2]));
        return new JSONObject().put("key", c.type() + "_" + c.id() + " S" + season + "E" + episode)
            .put("series", c.name()).put("year", c.year()).put("upto", "season " + season + ", episode " + episode)
            .put("episodes", a).put("language", language).toString();
    }

    static List<Episode> season(String json) throws JSONException {
        JSONArray a = new JSONObject(json).getJSONArray("episodes");
        List<Episode> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONArray e = a.getJSONArray(i);
            out.add(new Episode(e.getInt(0), e.getString(1), e.getInt(2), e.getString(3), e.getString(4),
                e.optString(5, ""), e.optInt(6)));
        }
        return out;
    }

    /** Someone in the cast, with a photo (TMDB profile path), and TMDB's person id for their page (0: none). */
    record Actor(String name, String character, String photo, int id) {}

    // The page from the card alone (name and year), shown until /card answers.
    static Film of(Home.Card c) {
        return new Film(c.name(), "", c.year(), "", List.of(), List.of(), "", List.of(), "", List.of(), "", List.of());
    }

    // v: the answer's version. The disk cache keeps an answer a day (the worker's max-age): bump it when the answer
    // changes, or films opened in the last day show the old one (2: cast and collection; 3: no cast names over
    // the cast's photos; 4: the cast's person ids; 5: the trailer; 6: the runtime; 7: More like this; a country's where to watch is its own address;
    // 9: family and its rating).
    static String url(Home.Card c) {
        return Home.worker + "/card/" + c.type() + "/" + c.id() + "?v=9" + (country.isEmpty() ? "" : "&country=" + country);
    }

    // imdb, episodes, cast, the collection and the trailer are opt*: a /card cached on the stick from before they existed still
    // opens.
    static Film parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        List<Season> episodes = new ArrayList<>();
        JSONArray e = o.optJSONArray("episodes");
        for (int i = 0; e != null && i < e.length(); i++) {
            JSONArray s = e.getJSONArray(i);
            episodes.add(new Season(s.getInt(0), s.getInt(1)));
        }
        List<Actor> cast = new ArrayList<>();
        JSONArray c = o.optJSONArray("cast");
        for (int i = 0; c != null && i < c.length(); i++) {
            JSONArray p = c.getJSONArray(i);
            cast.add(new Actor(p.getString(0), p.getString(1), p.getString(2), p.optInt(3))); // 0: a /card from before ids
        }
        List<Home.Card> parts = new ArrayList<>();
        JSONArray a = o.optJSONArray("parts");
        for (int i = 0; a != null && i < a.length(); i++) parts.add(Home.card(a.getJSONArray(i)));
        List<Home.Card> similar = new ArrayList<>();
        JSONArray s = o.optJSONArray("similar");
        for (int i = 0; s != null && i < s.length(); i++) similar.add(Home.card(s.getJSONArray(i)));
        return new Film(o.getString("name"), o.getString("original"), o.getString("line"), o.getString("overview"),
            scores(o.getJSONArray("scores")), scores(o.getJSONArray("seasons")), o.optString("imdb"), episodes,
            o.getString("people"), cast, o.optString("collection"), parts, o.optString("trailer"), o.optInt("runtime"),
            similar, o.optString("where"), o.optBoolean("family"), o.optString("cert"));
    }

    private static List<Score> scores(JSONArray a) throws JSONException {
        List<Score> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) {
            JSONArray s = a.getJSONArray(i);
            out.add(new Score(s.getString(0), s.getString(1), s.getInt(2)));
        }
        return out;
    }

    // "02:06" for 126 minutes (reference card details row); "" when runtime is unknown.
    static String clockRuntime(int minutes) {
        return minutes > 0 ? String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60) : "";
    }

    // Genres from f.line() ("2008 · 2h 6m · Action, Science Fiction") joined by " | " as in the reference card.
    static String pipeGenres(String cardLine) {
        if (cardLine == null || cardLine.isEmpty()) return "";
        for (String seg : cardLine.split(" · ")) {
            String t = seg.trim();
            if (t.isEmpty() || t.matches("\\d{4}") || t.matches("(\\d+h\\s*)?\\d+m") || t.matches("\\d+\\s+seasons?")) {
                continue;
            }
            return t.replace(", ", " | ");
        }
        return "";
    }

    // Reference hero details line: "02:06 • Action | Science Fiction" for films, "Seasons: N • Episodes: M • ..." for TV.
    static String heroDetails(Film f, boolean series) {
        List<String> parts = new ArrayList<>(3);
        if (series) {
            int sc = f.episodes().size(), ec = 0;
            for (Season s : f.episodes()) ec += s.episodes();
            if (sc > 0) parts.add(Lang.t("Seasons: ") + sc);
            if (ec > 0) parts.add(Lang.t("Episodes: ") + ec);
        } else {
            String rt = clockRuntime(f.runtime());
            if (!rt.isEmpty()) parts.add(rt);
        }
        String genres = pipeGenres(f.line());
        if (!genres.isEmpty()) parts.add(genres);
        return String.join(" • ", parts);
    }

    static List<Actor> directors(List<Actor> cast) {
        List<Actor> out = new ArrayList<>();
        for (Actor a : cast) if ("Director".equals(a.character())) out.add(a);
        return out;
    }

    static List<Actor> actorsOnly(List<Actor> cast) {
        List<Actor> out = new ArrayList<>();
        for (Actor a : cast) if (!"Director".equals(a.character())) out.add(a);
        return out;
    }

    // Includes the current film in its collection ordered by year (reference Collection row shows all parts).
    static List<Home.Card> collectionCards(Home.Card self, List<Home.Card> parts) {
        if (parts.isEmpty()) return List.of();
        for (Home.Card p : parts) if (p.id() == self.id() && p.type().equals(self.type())) return parts;
        List<Home.Card> all = new ArrayList<>(parts.size() + 1);
        boolean added = false;
        for (Home.Card p : parts) {
            if (!added && !self.year().isEmpty() && !p.year().isEmpty() && self.year().compareTo(p.year()) <= 0) {
                all.add(self);
                added = true;
            }
            all.add(p);
        }
        if (!added) all.add(self);
        return all;
    }

    /** Rich TMDB card metadata (tagline, US cert, status, release date, budget, countries, anime flag, the chips'
     * production companies and tags, TMDB's "similar"). */
    record Extra(String head, String tagline, String cert, String status, String released, String budget,
                 String countries, boolean anime, List<String> companies, List<String> tags, List<Home.Card> similar) {
        static final Extra EMPTY = new Extra("", "", "", "", "", "", "", false, List.of(), List.of(), List.of());
    }

    // One TMDB call for what the page's top and chips draw and /card has none of; a worker's /card has no TMDB key.
    static String extraUrl(Home.Card c) {
        boolean tv = c.type().equals("tv");
        return Workerless.API + c.type() + "/" + c.id() + "?language=" + Workerless.LANG
            + "&append_to_response=keywords,similar," + (tv ? "content_ratings" : "release_dates")
            + "&api_key=" + Workerless.key();
    }

    private static List<String> names(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optString("name").isEmpty()) out.add(o.optString("name"));
        }
        return out;
    }

    // TMDB's own list items (not the worker's arrays) as cards: with a poster, out already, 14 at most.
    private static List<Home.Card> tmdbCards(JSONObject list, String type) {
        JSONArray a = list == null ? null : list.optJSONArray("results");
        List<Home.Card> out = new ArrayList<>();
        String today = LocalDate.now().toString();
        for (int i = 0; a != null && i < a.length() && out.size() < 14; i++) {
            JSONObject s = a.optJSONObject(i);
            if (s == null || Home.path(s, "poster_path").isEmpty()) continue;
            String date = s.optString(type.equals("tv") ? "first_air_date" : "release_date");
            if (date.isEmpty() || date.compareTo(today) > 0) continue;
            out.add(Home.Card.tmdb(s, type));
        }
        return out;
    }

    static Extra parseExtra(String json, String type) throws JSONException {
        boolean tv = "tv".equals(type);
        JSONObject m = new JSONObject(json);
        String date = m.optString(tv ? "first_air_date" : "release_date");
        String year = date.substring(0, Math.min(4, date.length()));
        List<String> isoList = new ArrayList<>();
        JSONArray oc = m.optJSONArray("origin_country");
        for (int i = 0; oc != null && i < oc.length(); i++) {
            String code = oc.optString(i);
            if (!code.isEmpty()) isoList.add(shortCountry(code));
        }
        if (isoList.isEmpty()) {
            JSONArray pc = m.optJSONArray("production_countries");
            for (int i = 0; pc != null && i < pc.length(); i++) {
                JSONObject c = pc.optJSONObject(i);
                String code = c == null ? "" : c.optString("iso_3166_1");
                if (!code.isEmpty()) isoList.add(shortCountry(code));
            }
        }
        String head = year.isEmpty() ? String.join(", ", isoList)
            : isoList.isEmpty() ? year : year + ", " + isoList.get(0);
        String cert = usCert(m, tv);
        String status = m.optString("status");
        if (status.equalsIgnoreCase("Returning Series")) status = "Returning series";
        status = Lang.t(status); // Lampa's tv_status_* strings
        String released = humanDate(date);
        long b = m.optLong("budget", 0);
        String budget = b > 0 ? "$ " + spacedDigits(b) : "";
        boolean anim = false;
        JSONArray gs = m.optJSONArray("genres");
        for (int i = 0; gs != null && i < gs.length(); i++) {
            JSONObject g = gs.optJSONObject(i);
            if (g != null && g.optInt("id") == 16) anim = true;
        }
        boolean jp = "ja".equals(m.optString("original_language")) || isoList.contains("Japan");
        return new Extra(head, m.optString("tagline").trim(), cert, status, released, budget,
            String.join(", ", isoList), anim && jp, names(m.optJSONArray("production_companies")),
            names(m.optJSONObject("keywords") == null ? null : m.optJSONObject("keywords").optJSONArray(tv ? "results" : "keywords")),
            tmdbCards(m.optJSONObject("similar"), tv ? "tv" : "movie"));
    }

    private static String shortCountry(String iso) {
        return switch (iso) {
            case "US" -> "USA";
            case "GB" -> "UK";
            default -> new Locale.Builder().setRegion(iso).build().getDisplayCountry(Locale.ENGLISH);
        };
    }

    private static String usCert(JSONObject m, boolean tv) {
        if (tv) {
            JSONObject cr = m.optJSONObject("content_ratings");
            JSONArray res = cr == null ? null : cr.optJSONArray("results");
            String first = "";
            for (int i = 0; res != null && i < res.length(); i++) {
                JSONObject r = res.optJSONObject(i);
                if (r == null) continue;
                String rating = r.optString("rating").trim();
                if (rating.isEmpty()) continue;
                if ("US".equals(r.optString("iso_3166_1"))) return rating;
                if (first.isEmpty()) first = rating;
            }
            return first;
        }
        JSONObject rd = m.optJSONObject("release_dates");
        JSONArray res = rd == null ? null : rd.optJSONArray("results");
        String fallback = "";
        for (int i = 0; res != null && i < res.length(); i++) {
            JSONObject r = res.optJSONObject(i);
            if (r == null) continue;
            boolean us = "US".equals(r.optString("iso_3166_1"));
            JSONArray dates = r.optJSONArray("release_dates");
            for (int j = 0; dates != null && j < dates.length(); j++) {
                JSONObject d = dates.optJSONObject(j);
                String c = d == null ? "" : d.optString("certification").trim();
                if (c.isEmpty()) continue;
                if (us) return c;
                if (fallback.isEmpty()) fallback = c;
            }
        }
        return fallback;
    }

    static String humanDate(String iso) {
        LocalDate d = Cub.date(iso);
        return d == null ? "" : d.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Lang.locale()));
    }

    // An episode's or a season's day as Lampa writes it (Utils.parseTime(air_date).full): its year only when not this one
    static String humanShortDate(String iso, LocalDate today) {
        LocalDate d = Cub.date(iso);
        return d == null ? "" : d.format(DateTimeFormatter.ofPattern(d.getYear() == today.getYear() ? "d MMMM" : "d MMMM yyyy", Lang.locale()));
    }

    static String spacedDigits(long n) {
        String s = Long.toString(n);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) out.append(' ');
            out.append(s.charAt(i));
        }
        return out.toString();
    }

    /** Season header + episodes parsed directly from TMDB /tv/{id}/season/{n} when Home.worker is "". */
    record SeasonDetail(String overview, String airDate, int vote, List<Episode> episodes) {}

    static String tmdbSeasonUrl(Home.Card c, int season, String lang) {
        String loc = "RU".equals(lang) ? "ru-RU" : "UA".equals(lang) ? "uk-UA" : Workerless.LANG;
        return Workerless.API + "tv/" + c.id() + "/season/" + season + "?language=" + loc + "&api_key=" + Workerless.key();
    }

    // A TMDB text field, "" for a JSON null (optString turns that into the text "null").
    static String text(JSONObject o, String key) {
        return o.isNull(key) ? "" : o.optString(key);
    }

    // Lampa.Utils.splitEpisodesIntoSeasons: TMDB's season 1 as Lampa shows it, a new season after a gap of over 90
    // days between air dates (a day counted y*365 + m*30 + d, as Lampa does); the parts' sizes, in episode order.
    static List<Integer> splitSizes(List<Episode> byNumber) {
        List<Integer> out = new ArrayList<>();
        int last = 0, n = 0;
        for (Episode e : byNumber) {
            int day = lampaDay(e.airDate());
            if (day > 0 && last > 0 && day - last > 90) {
                out.add(n);
                n = 0;
            }
            if (day > 0) last = day;
            n++;
        }
        if (n > 0) out.add(n);
        return out;
    }

    private static int lampaDay(String date) {
        String[] p = date == null ? new String[0] : date.split("-");
        try {
            return p.length == 3 ? Integer.parseInt(p[0]) * 365 + Integer.parseInt(p[1]) * 30 + Integer.parseInt(p[2]) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // Lampa's season n of TMDB's season 1 (Api seasons/seasonFix): its episodes numbered from 1, the head of season 1
    // kept; null when the split has no part n.
    static SeasonDetail lampaPart(SeasonDetail one, int n) {
        List<Episode> all = new ArrayList<>(one.episodes());
        all.sort((a, b) -> Integer.compare(a.number(), b.number()));
        List<Integer> sizes = splitSizes(all);
        if (n < 1 || n > sizes.size()) return null;
        int from = 0;
        for (int i = 1; i < n; i++) from += sizes.get(i - 1);
        List<Episode> out = new ArrayList<>();
        for (int i = 0; i < sizes.get(n - 1); i++) {
            Episode e = all.get(from + i);
            out.add(new Episode(i + 1, e.name(), e.runtime(), e.overview(), e.still(), e.airDate(), e.vote()));
        }
        return new SeasonDetail(one.overview(), one.airDate(), one.vote(), out);
    }

    // A season TMDB numbers on from the earlier ones (One Piece S23 = 1156..1180), counted from 1 as the screen and the
    // sources count it: online_mod.js watchIndex.runOn (~457), a first number above the season's own count.
    static SeasonDetail fromOne(SeasonDetail s) {
        int first = s.episodes().stream().mapToInt(Episode::number).min().orElse(0);
        if (first <= s.episodes().size()) return s;
        List<Episode> out = new ArrayList<>();
        for (Episode e : s.episodes()) {
            out.add(new Episode(e.number() - first + 1, e.name(), e.runtime(), e.overview(), e.still(), e.airDate(), e.vote()));
        }
        return new SeasonDetail(s.overview(), s.airDate(), s.vote(), out);
    }

    static SeasonDetail parseTmdbSeason(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONArray a = o.optJSONArray("episodes");
        List<Episode> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject e = a.optJSONObject(i);
            if (e == null) continue;
            out.add(new Episode(e.optInt("episode_number", i + 1), e.optString("name"), e.optInt("runtime"),
                e.optString("overview"), Home.path(e, "still_path"), text(e, "air_date"),
                (int) Math.round(e.optDouble("vote_average", 0) * 10)));
        }
        return new SeasonDetail(o.optString("overview"), text(o, "air_date"),
            (int) Math.round(o.optDouble("vote_average", 0) * 10), out);
    }
}
