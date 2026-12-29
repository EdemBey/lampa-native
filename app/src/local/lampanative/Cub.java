package local.lampanative;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The CUB account Lampa uses (its bookmarks and history), signed in the way Lampa signs in a device
 * (src/core/account/device.js): device/code gives a code, the user confirms it at cub.red/activate on a phone, and
 * device/token then answers the account's token. The app keeps the token and the profile in its private files
 * (files/cub) and reads CUB with them. No android.* here: tested on the Mac (CubTest).
 */
final class Cub {
    private Cub() {}

    static final String API = "https://cub.best/api/"; // Lampa's first mirror (its Manifest.cub_mirrors)

    /** A sign-in code: what the user types, what the app asks with, where to type it, the link with the code in it (the QR), seconds it lives and between asks. */
    record Code(String user, String device, String site, String url, int expires, int interval) {}

    // device/code's answer
    static Code code(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        return new Code(o.getString("user_code"), o.getString("device_code"),
            o.optString("verification_uri", "https://cub.red/activate").replaceFirst("^https?://", ""),
            // device.js: the QR is {site}/activate?code={code}, which device/code also sends as verification_uri_complete
            o.optString("verification_uri_complete", o.optString("verification_uri", "https://cub.red/activate") + "?code=" + Url.enc(o.getString("user_code"))),
            o.optInt("expires_in", 600), Math.max(2, o.optInt("interval", 5)));
    }

    // device/token's answer (HTTP 200): the token once the code is confirmed, null while it waits. Its refusals come
    // as HTTP 500 with a code (failed()).
    static String token(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        return "approved".equals(o.optString("status")) ? o.getString("token") : null;
    }

    // A refusal of device/token: 803 the user refused it on the site, 804 the code expired. Either way Lampa shows a
    // new code; anything else (the network) is asked again.
    static boolean newCode(String json) {
        try {
            int code = new JSONObject(json).optInt("code");
            return code == 803 || code == 804;
        } catch (JSONException e) {
            return false;
        }
    }

    record Profile(int id, String name, boolean main) {}

    // profiles/all: Lampa signs in to the main one (profile.js) and the user may switch; grades are kept per profile.
    static List<Profile> profiles(String json) throws JSONException {
        JSONArray a = new JSONObject(json).getJSONArray("profiles");
        List<Profile> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) {
            JSONObject p = a.getJSONObject(i);
            out.add(new Profile(p.getInt("id"), p.optString("name"), p.optInt("main") == 1 || p.optBoolean("main")));
        }
        return out;
    }

    // The marks the film page offers, as Lampa's (the worker's /mine/<mark>): [mark, label, what it does].
    static final String[][] MARKS = {
        {"scheduled", "Finish later", "Out of Continue browsing, into its own row"},
        {"thrown", "Not interested", "Out of Continue browsing"},
        {"viewed", "Watched it", "Out of Continue browsing"},
    };

    // What Watched it does to a series (LocalMine.continuing)
    static final String VIEWED_SERIES = "Out of Continue browsing until a new episode";

    // "S3 E5 · up next" → {3, 5} (≡ on a series opens its episodes there); null: none.
    private static final java.util.regex.Pattern EPISODE = java.util.regex.Pattern.compile("^S(\\d+) E(\\d+)");

    static int[] episode(String next) {
        java.util.regex.Matcher m = next == null ? null : EPISODE.matcher(next);
        return m != null && m.find() ? new int[] {Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : null;
    }

    /** Coming up's line: a series' next episode or a film from My list; date "" = later or no date yet; state: out,
     * waiting (aired, not in RU/UA yet), airs, film; a series' episode (0, 0: a film, or a /mine from before it). */
    record Coming(String date, Home.Card card, String what, String state, int season, int episode) {}

    // A day as the worker sends TMDB's ("2026-11-10"); null for "" and for anything else ("2026-11", text): a date TMDB
    // gave in another shape is no date yet, not an exception on the UI thread.
    static LocalDate date(String text) {
        if (text.isEmpty()) return null; // the usual case of an undated row: no exception made and caught for it
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    // A Coming up date as its group's two lines: ["Today", "Mon 2 Nov"], ["Tomorrow", "Tue 3 Nov"], ["Thursday",
    // "5 Nov"], ["Later", "no date yet"] ("": no date, or past four weeks).
    static String[] day(String date, LocalDate today) {
        return day(date(date), today);
    }

    // The same for a date read already (Film.airs reads it once); null: no date yet.
    static String[] day(LocalDate d, LocalDate today) {
        if (d == null) return new String[] {Lang.t("Later"), Lang.t("no date yet")};
        String named = d.format(DateTimeFormatter.ofPattern("d MMM", Lang.locale()));
        String weekday = cap(d.getDayOfWeek().getDisplayName(TextStyle.FULL, Lang.locale()));
        String shortDay = cap(d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Lang.locale())); // Mon; Пн (lampa week_1)
        if (!d.isAfter(today)) return new String[] {cap(Lang.t("Today")), shortDay + " " + named};
        if (d.equals(today.plusDays(1))) return new String[] {Lang.t("Tomorrow"), shortDay + " " + named};
        return new String[] {weekday, named};
    }

    /** A History row (/mine/history): when (ms), the title, a series' episodes ("S1 E6 and E7"; "" a film, or none
     * known), seconds left (0 watched, -1 not known), whether Lampa played it, Lampa's keys of its points. */
    record Played(long t, Home.Card card, String what, int left, boolean lampa, List<String> hashes) {}

    static List<Played> history(String json) throws JSONException {
        JSONArray a = new JSONObject(json).getJSONArray("items");
        List<Played> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) {
            JSONArray p = a.getJSONArray(i);
            JSONArray h = p.getJSONArray(5);
            List<String> hashes = new ArrayList<>(h.length());
            for (int j = 0; j < h.length(); j++) hashes.add(h.getString(j));
            out.add(new Played(p.getLong(0), Home.card(p.getJSONArray(1)), p.getString(2), p.getInt(3), p.getInt(4) == 1,
                hashes));
        }
        return out;
    }

    /** One day of History: its header ("Today", "Yesterday", "Saturday", "12 Oct", "1 May 2025") and its titles. */
    record Day(String name, List<Played> items) {}

    // History by day, newest first: each title once, on the day it was last played (with that play's text).
    static List<Day> days(List<Played> items, java.time.ZoneId zone, LocalDate today) {
        List<Played> sorted = new ArrayList<>(items);
        sorted.sort((a, b) -> Long.compare(b.t(), a.t()));
        Set<String> seen = new HashSet<>();
        List<Day> out = new ArrayList<>();
        LocalDate at = null;
        for (Played p : sorted) {
            if (!seen.add(p.card().type() + "_" + p.card().id())) continue;
            LocalDateTime when = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(p.t()), zone);
            if (!when.toLocalDate().equals(at)) {
                at = when.toLocalDate();
                String[] d = played(when, today);
                boolean near = d[0].equals("Today") || d[0].equals("Yesterday");
                out.add(new Day(near ? d[0] : at.getYear() == today.getYear() ? d[1] : d[1] + " " + at.getYear(), new ArrayList<>()));
            }
            out.get(out.size() - 1).items().add(p);
        }
        return out;
    }

    // A History row's group and its label at the row's end: ["Today", "21:40"], ["Yesterday", "23:10"], ["This week",
    // "Saturday"] (the five days before), then the month, ["October", "12 Oct"] ("May 2025" in another year).
    static String[] played(LocalDateTime at, LocalDate today) {
        LocalDate d = at.toLocalDate();
        String time = at.format(DateTimeFormatter.ofPattern("HH:mm"));
        if (!d.isBefore(today)) return new String[] {cap(Lang.t("Today")), time};
        if (d.equals(today.minusDays(1))) return new String[] {cap(Lang.t("Yesterday")), time};
        if (d.isAfter(today.minusDays(7))) return new String[] {Lang.t("This week"), cap(d.getDayOfWeek().getDisplayName(TextStyle.FULL, Lang.locale()))};
        String month = cap(d.getMonth().getDisplayName(TextStyle.FULL, Lang.locale()));
        return new String[] {d.getYear() == today.getYear() ? month : month + " " + d.getYear(),
            d.format(DateTimeFormatter.ofPattern("d MMM", Lang.locale()))};
    }

    /** What's new (/mine's "news", newest first): when (ms), the film or series it opens, its head ("Foundation · S3 E6",
     * a person's name) and line ("Out in Russian", "New film: Dune: Part Three · 2026"). */
    record News(long t, Home.Card card, String head, String line) {}

    // When a What's new item came: "18:02" today, "Yesterday", "Friday" (the five days before), else "12 Oct".
    static String ago(LocalDateTime at, LocalDate today) {
        LocalDate d = at.toLocalDate();
        if (!d.isBefore(today)) return at.format(DateTimeFormatter.ofPattern("HH:mm"));
        if (d.equals(today.minusDays(1))) return cap(Lang.t("Yesterday"));
        if (d.isAfter(today.minusDays(7))) return cap(d.getDayOfWeek().getDisplayName(TextStyle.FULL, Lang.locale()));
        return d.format(DateTimeFormatter.ofPattern("d MMM", Lang.locale()));
    }

    // The grade a poster shows, as Lampa tags its cards: GRADES' item; none for "not mine" or no grade.
    static String[] posterGrade(String g) {
        return "skip".equals(g) ? null : grade(g);
    }

    /**
     * What /mine says about the account, read once (the answer is parsed here and nowhere else): the marks of films
     * ("tv_93740" → "scheduled", Lampa's), the grades ("movie_603" → "2", a GRADES' first item), the series with a new
     * episode out in the app's audio languages ("tv_93740" → "S3 E5"), a started film's seconds left ("movie_603" →
     * "4000", its poster says it) or a series' "26 ep", how far in a started film is ("43", its Continue tile's bar),
     * a series' episode to go on with ("tv_1399" → "S3 E5
     * · up next"), Coming up by date, what My list holds (Lampa's Bookmarks and Later), the films in the history
     * played to 90 %, the people you follow (TMDB's person ids), What's new, newest first, and why For you shows a
     * card ("movie_10" → "loved Up"). A part that is missing or
     * damaged is empty; the app changes a mark or My list itself once CUB took it (with...()).
     */
    record Mine(Map<String, String> marks, Map<String, String> grades, Map<String, String> fresh,
                Map<String, String> next, Map<String, String> left, Map<String, String> percent,
                List<Coming> coming, Set<String> list,
                Set<String> seen, Set<Integer> follows, List<News> news, Map<String, String> because,
                Map<String, Set<String>> books) {
        static final Mine NONE = parse("");

        static Mine parse(String json) {
            JSONObject o;
            try {
                o = new JSONObject(json);
            } catch (JSONException e) {
                o = new JSONObject(); // not signed in, or no answer yet: nothing of yours
            }
            return new Mine(strings(o, "marks"), strings(o, "grades"), strings(o, "new"), strings(o, "next"),
                strings(o, "left"), strings(o, "percent"),
                coming(o), keys(o, "mylist"), keys(o, "seen"), follows(o), news(o), strings(o, "because"), books(o));
        }

        // Lampa's bookmarks by kind ("book", "like", "wath", "history"): the titles in each
        private static Map<String, Set<String>> books(JSONObject o) {
            JSONObject b = o.optJSONObject("books");
            Map<String, Set<String>> out = new HashMap<>();
            for (String k : new String[] {"book", "like", "wath", "history"}) out.put(k, b == null ? new HashSet<>() : keys(b, k));
            return out;
        }

        // Favorite.check: whether the title is in that kind
        boolean in(String kind, String key) {
            Set<String> s = books.get(kind);
            return s != null && s.contains(key);
        }

        // The title put in or taken out of one kind once the request went through; My list is Bookmarks and Later
        Mine withBook(String kind, String key, boolean on) {
            Map<String, Set<String>> b = new HashMap<>(books);
            Set<String> s = new HashSet<>(b.getOrDefault(kind, Set.of()));
            if (on) s.add(key);
            else s.remove(key);
            b.put(kind, s);
            Set<String> l = new HashSet<>(list);
            if (in(b, "book", key) || in(b, "wath", key)) l.add(key);
            else l.remove(key);
            return new Mine(marks, grades, fresh, next, left, percent, coming, l, seen, follows, news, because, b);
        }

        private static boolean in(Map<String, Set<String>> b, String kind, String key) {
            return b.getOrDefault(kind, Set.of()).contains(key);
        }

        Mine withMarks(Map<String, String> to) {
            return new Mine(to, grades, fresh, next, left, percent, coming, list, seen, follows, news, because, books);
        }

        Mine withList(Set<String> to) {
            return new Mine(marks, grades, fresh, next, left, percent, coming, to, seen, follows, news, because, books);
        }

        // Coming up's "Out" count: episodes out with your audio.
        long comingOut() {
            return coming.stream().filter(x -> x.state().equals("out")).count();
        }

        // A genre page hides what you watched: graded (any grade, "not mine" too), marked Watched it or Not interested,
        // or a film played to 90 %.
        boolean watched(String card) {
            String m = marks.get(card);
            return grades.containsKey(card) || "viewed".equals(m) || "thrown".equals(m) || seen.contains(card);
        }

        // "coming", by date.
        private static List<Coming> coming(JSONObject o) {
            List<Coming> out = new ArrayList<>();
            try {
                JSONArray a = o.optJSONArray("coming");
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONArray c = a.getJSONArray(i);
                    JSONArray e = c.optJSONArray(4);
                    out.add(new Coming(c.getString(0), Home.card(c.getJSONArray(1)), c.getString(2), c.getString(3),
                        e == null ? 0 : e.getInt(0), e == null ? 0 : e.getInt(1)));
                }
            } catch (JSONException e) {
                // what came before
            }
            return out;
        }

        private static List<News> news(JSONObject o) {
            List<News> out = new ArrayList<>();
            try {
                JSONArray a = o.optJSONArray("news");
                for (int i = 0; a != null && i < a.length(); i++) {
                    JSONArray n = a.getJSONArray(i);
                    out.add(new News(n.getLong(0), Home.card(n.getJSONArray(1)), n.getString(2), n.getString(3)));
                }
            } catch (JSONException e) {
                // what came before
            }
            return out;
        }

        private static Set<Integer> follows(JSONObject o) {
            Set<Integer> out = new HashSet<>();
            try {
                JSONArray a = o.optJSONArray("follows");
                for (int i = 0; a != null && i < a.length(); i++) out.add(a.getInt(i));
            } catch (JSONException e) {
                // what came before
            }
            return out;
        }

        private static Set<String> keys(JSONObject o, String name) {
            Set<String> out = new HashSet<>();
            try {
                JSONArray a = o.optJSONArray(name);
                for (int i = 0; a != null && i < a.length(); i++) out.add(a.getString(i));
            } catch (JSONException e) {
                // what came before
            }
            return out;
        }

        private static Map<String, String> strings(JSONObject o, String key) {
            Map<String, String> m = new java.util.LinkedHashMap<>(); // marks keep their order: newest last
            try {
                JSONObject v = o.optJSONObject(key);
                if (v != null) for (Iterator<String> i = v.keys(); i.hasNext(); ) {
                    String k = i.next();
                    m.put(k, String.valueOf(v.get(k)));
                }
            } catch (JSONException e) {
                // what came before
            }
            return m;
        }
    }

    // Lampa's grades (the torbox-en plugin's grades-patch.js; the worker's /grades shares them per account and
    // profile): [g, label, color, what it does].
    static final String[][] GRADES = {
        {"2", "Loved", "#21d07a", "Films like it first in For you"},
        {"1", "Good", "#c8d531", "Films like it in For you"},
        {"0", "OK", "#f0a030", "Watched, no effect on suggestions"},
        {"-1", "Bad", "#e8455a", "Fewer films like it"},
        {"skip", "Didn't watch / not mine", "#9a9a9a", "Off Rate what you watched, no effect on suggestions"},
    };

    // A grade's item in GRADES; null: none.
    static String[] grade(String g) {
        for (String[] x : GRADES) if (x[0].equals(g)) return x;
        return null;
    }

    // A mark's name in the list the film page's ⋯ opens; null: none.
    static String markName(String mark) {
        for (String[] m : MARKS) if (m[0].equals(mark)) return m[1];
        return null;
    }

    /** The account signed in: its token, the profile, the profile's name (Settings shows it). */
    record Account(String token, int profile, String name) {
        String save() {
            try {
                return new JSONObject().put("token", token).put("profile", profile).put("name", name).toString();
            } catch (JSONException e) {
                throw new AssertionError(e); // only strings and an int
            }
        }

        // The file's contents; null when there is none or it can't be read (signed out).
        static Account of(String json) {
            try {
                JSONObject o = new JSONObject(json);
                String token = o.getString("token");
                return token.isEmpty() ? null : new Account(token, o.getInt("profile"), o.optString("name"));
            } catch (JSONException | NullPointerException e) {
                return null;
            }
        }
    }

    static String cap(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Lang.locale()) + s.substring(1);
    }
}
