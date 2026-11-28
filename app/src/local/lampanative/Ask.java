package local.lampanative;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Ask about this moment (no android.*, AskTest): what AskActivity sends the home server (its /ask, ask.py) and shows of
 * its answer. The film comes with the PendingIntent DDD gets at Play, the moment from DDD, the episode from what is playing.
 */
final class Ask {
    private Ask() {}

    static final List<String> QUESTIONS = List.of("What did he just say?", "Why are they here?", "What did I miss?");

    // The keys under an answer: two others than the one just asked (all three before the first).
    static List<String> next(String asked) {
        return asked == null ? QUESTIONS : QUESTIONS.stream().filter(q -> !q.equals(asked)).limit(2).collect(Collectors.toList());
    }

    // What the PendingIntent carries (the first 15 of the cast: ask.py reads no more). stream: a film's torrent and file, "11/5" ("" a series': each episode's address has its own).
    static String film(Film f, Home.Card c, String stream) {
        try {
            JSONArray cast = new JSONArray();
            for (Film.Actor a : f.cast().subList(0, Math.min(15, f.cast().size()))) cast.put(a.character().isEmpty() ? a.name() : a.name() + " as " + a.character());
            return new JSONObject().put("title", f.name()).put("year", c.year()).put("imdb", f.imdb()).put("cast", cast)
                .put("stream", stream).toString();
        } catch (JSONException e) {
            throw new AssertionError(e); // strings only
        }
    }

    private static final Pattern EPISODE = Pattern.compile("/stream/(\\d+/\\d+)\\?");

    /** The moment, as DDD filled it in: what it plays (its address), where (ms), the languages of the audio and subtitles. */
    record Moment(String address, long position, long duration, String audio, String subs) {}

    // POST /ask. p: what is playing; language: to answer in, "" the question's own (it was spoken).
    static String body(String film, Timeline.Playing p, Moment m, String question, String language) throws JSONException {
        JSONObject o = new JSONObject(film);
        Timeline.Playing at = p.at(m.address());
        // an episode's address is the worker's /stream/<torrent>/<file>?…: without its signature, which would open the
        // film to whoever reads this plain http on the way (ask.py signs its own)
        Matcher file = EPISODE.matcher(String.valueOf(m.address()));
        if (!p.playlist().isEmpty()) o.put("stream", file.find() ? file.group(1) : "");
        return o.put("season", at.season()).put("episode", at.episode()).put("question", question)
            .put("language", language).put("position", Math.max(0, m.position())).put("duration", Math.max(0, m.duration()))
            .put("audio", m.audio() == null ? "" : m.audio()).put("subs", m.subs() == null ? "" : m.subs()).toString();
    }

    record Answer(String text, String foot) {}

    static Answer answer(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        return new Answer(o.getString("answer"), foot(o.optString("text"), o.optBoolean("frame"), o.optLong("upto")));
    }

    // What the answer was made from: "Claude on your Mac read the subtitles up to 31:40, the cast and this frame.
    // Nothing after 31:40."
    static String foot(String text, boolean frame, long uptoMs) {
        String at = clock(uptoMs);
        String subs = switch (text) {
            case "subtitles" -> "the subtitles up to " + at;
            case "opensubtitles" -> "OpenSubtitles up to " + at;
            default -> "";
        };
        String read = subs.isEmpty() ? frame ? "the cast and this frame" : "the cast only: it may be wrong"
            : frame ? subs + ", the cast and this frame" : subs + " and the cast";
        return "Claude on your Mac read " + read + ". Nothing after " + at + ".";
    }

    static String clock(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
            : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
