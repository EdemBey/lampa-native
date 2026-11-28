package local.lampanative;

import java.util.List;
import org.json.JSONObject;

class AskTest {
    static final Home.Card INCEPTION = new Home.Card(27205, "movie", "Inception", "2010", "/p.jpg", 84, "");
    static final String FILM = "https://store.torbox.app/dl/xyz", STREAM = "11/5";
    static final String E9 = "https://w/stream/11/4?tl=1&prev=&sig=a", E10 = "https://w/stream/11/5?tl=2&prev=1&sig=b";

    static Film film() {
        return new Film("Inception", "Inception", "2010", "A thief.", List.of(), List.of(), "tt1375666", List.of(), "", List.of(
            new Film.Actor("Elliot Page", "Ariadne", "/e.jpg", 1), new Film.Actor("Tom Hardy", "", "/t.jpg", 2)), "", List.of());
    }

    void testBodyOfAFilm() throws Exception {
        Timeline.Playing p = new Timeline.Playing("1", "movie_27205", 0, 0, 0);
        JSONObject o = new JSONObject(Ask.body(Ask.film(film(), INCEPTION, STREAM), p,
            new Ask.Moment(FILM, 1_900_000, 8_880_000, "en", null), "Who is she?", "English"));
        assert o.getString("title").equals("Inception") && o.getString("year").equals("2010") : o;
        assert o.getString("imdb").equals("tt1375666") && o.getString("question").equals("Who is she?") : o;
        assert o.getJSONArray("cast").toString().equals("[\"Elliot Page as Ariadne\",\"Tom Hardy\"]") : o;
        assert o.getString("stream").equals(STREAM) : "its torrent and file, not TorBox's link DDD plays";
        assert o.getLong("position") == 1_900_000 && o.getLong("duration") == 8_880_000 && o.getInt("season") == 0 : o;
        assert o.getString("audio").equals("en") && o.getString("subs").isEmpty() && o.getString("language").equals("English");
    }

    // DDD went on by itself: the episode on the screen, not the one started.
    void testBodyOfALaterEpisode() throws Exception {
        Timeline.Playing p = new Timeline.Playing("1", "tv_1", 1, 9, 5000, List.of(
            new Timeline.Episode(1, 9, "1", "S01E09.mkv", E9), new Timeline.Episode(1, 10, "2", "S01E10.mkv", E10)));
        String f = Ask.film(film(), INCEPTION, "");
        JSONObject ten = new JSONObject(Ask.body(f, p, new Ask.Moment(E10, 60_000, -1, "ru", "en"), "x", ""));
        assert ten.getInt("season") == 1 && ten.getInt("episode") == 10 && ten.getString("stream").equals("11/5") : ten;
        assert !ten.toString().contains("sig=") : "no signed address over plain http";
        assert ten.getLong("duration") == 0 : "unknown";
        JSONObject nine = new JSONObject(Ask.body(f, p, new Ask.Moment(E9, -5, 1, null, null), "x", ""));
        assert nine.getInt("episode") == 9 && nine.getString("stream").equals("11/4") && nine.getLong("position") == 0 : nine;
    }

    void testCastCapped() throws Exception {
        List<Film.Actor> many = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) many.add(new Film.Actor("A" + i, "", "", i));
        Film f = new Film("X", "X", "", "", List.of(), List.of(), "", List.of(), "", many, "", List.of());
        assert new JSONObject(Ask.film(f, INCEPTION, "")).getJSONArray("cast").length() == 15 : "ask.py reads no more";
    }

    void testFoot() {
        assert Ask.foot("subtitles", true, 1_900_000).equals("Claude on your Mac read the subtitles up to 31:40, the cast and "
            + "this frame. Nothing after 31:40.") : Ask.foot("subtitles", true, 1_900_000);
        assert Ask.foot("opensubtitles", false, 3_661_000).equals("Claude on your Mac read OpenSubtitles up to 1:01:01 and the "
            + "cast. Nothing after 1:01:01.");
        assert Ask.foot("", true, 5000).equals("Claude on your Mac read the cast and this frame. Nothing after 0:05.");
        assert Ask.foot("", false, 5000).contains("the cast only: it may be wrong");
    }

    void testAnswer() throws Exception {
        Ask.Answer a = Ask.answer("{\"answer\":\"Ariadne.\",\"upto\":1900000,\"frame\":true,\"text\":\"subtitles\"}");
        assert a.text().equals("Ariadne.") && a.foot().contains("31:40") : a;
    }

    // The board: three keys, then two others than the one asked; a spoken question's are the first two.
    void testNext() {
        assert Ask.next(null).size() == 3;
        assert Ask.next("Who is she?").equals(List.of("What did he just say?", "Why are they here?")) : Ask.next("Who is she?");
        assert Ask.next("What did he just say?").equals(List.of("Why are they here?", "What did I miss?"));
    }
}
