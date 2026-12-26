package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

class RatingRunnerTest {
    private interface Rate {
        List<RatingPlugin.Score> rate(Plugin.Title t) throws Exception;
    }

    private static final Plugin.Title TITLE = new Plugin.Title("movie", 1726, "tt0371746", "2008", 0, 0, "Iron Man", "", 0, () -> null, () -> 0, 0, null);

    private static RatingRunner runner(long wait, Rate rate) {
        return new RatingRunner("p", "P", new RatingPlugin() {
            @Override public List<Score> rate(Plugin.Title title) throws Exception {
                return rate.rate(title);
            }
        }, wait);
    }

    // The answer comes back once, cleaned, on the runner's own thread; null: it wasn't there (a failure), never a half answer.
    private static List<Film.Score> ask(RatingRunner r, Plugin.Title t) throws Exception {
        java.util.concurrent.atomic.AtomicReference<List<Film.Score>> got = new java.util.concurrent.atomic.AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        if (!r.rate(t, s -> {
            got.set(s);
            done.countDown();
        })) return null;
        return done.await(2, TimeUnit.SECONDS) ? got.get() : null;
    }

    void testAnswersAreCleanedAndOffTheCallersThread() throws Exception {
        Thread caller = Thread.currentThread();
        RatingRunner r = runner(1000, t -> {
            assert Thread.currentThread() != caller && t.imdb.equals("tt0371746");
            return List.of(new RatingPlugin.Score("RT", "93%", 93), new RatingPlugin.Score("IMDb", "9", 90));
        });
        assert ask(r, TITLE).equals(List.of(new Film.Score("RT", "93%", 93)));
    }

    // Whatever it throws, an Error too, and what it never ends, is no answer: three in a row and it isn't asked again.
    void testFailuresCountAndSilencePlugin() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        RatingRunner r = runner(100, t -> {
            calls.incrementAndGet();
            throw new StackOverflowError();
        });
        for (int i = 0; i < RatingRunner.FAILS; i++) assert !r.down() && ask(r, TITLE) == null;
        assert r.down() && !r.rate(TITLE, s -> { }) && calls.get() == RatingRunner.FAILS;
        r.reset(); // its options were changed: a new start
        assert !r.down();
        RatingRunner hang = runner(80, t -> {
            Thread.sleep(5000);
            return List.of();
        });
        assert ask(hang, TITLE) == null; // time ran out
        RatingRunner ok = runner(100, t -> {
            if (calls.incrementAndGet() % 2 == 0) throw new IllegalStateException();
            return List.of();
        });
        for (int i = 0; i < 8; i++) ask(ok, TITLE);
        assert !ok.down(); // not in a row
    }

    // An empty answer is an answer; a null list too.
    void testEmptyIsAnAnswer() throws Exception {
        assert ask(runner(100, t -> List.of()), TITLE).isEmpty();
        assert ask(runner(100, t -> null), TITLE).isEmpty();
    }

    // One call at a time, and 8 waiting at most: the ninth is not asked, the others are answered in turn.
    void testOneAtATimeAndAQueue() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger inside = new AtomicInteger(), most = new AtomicInteger(), done = new AtomicInteger();
        RatingRunner r = runner(5000, t -> {
            most.accumulateAndGet(inside.incrementAndGet(), Math::max);
            gate.await();
            inside.decrementAndGet();
            return List.of();
        });
        List<Boolean> taken = new ArrayList<>();
        for (int i = 0; i < 12; i++) taken.add(r.rate(TITLE, s -> done.incrementAndGet()));
        assert taken.stream().filter(b -> b).count() == RatingRunner.QUEUE : taken;
        gate.countDown();
        for (int i = 0; i < 100 && done.get() < RatingRunner.QUEUE; i++) Thread.sleep(20);
        assert done.get() == RatingRunner.QUEUE && most.get() == 1 : done.get() + " " + most.get();
        assert r.rate(TITLE, s -> { }); // the queue is empty again
    }

    // The texts of its page of Settings: a key, a title, a kind it can have; an action is for sources.
    void testOptions() {
        RatingRunner r = new RatingRunner("p", "P", new RatingPlugin() {
            @Override public List<Score> rate(Plugin.Title t) {
                return List.of();
            }

            @Override public List<Plugin.Option> options() {
                return java.util.Arrays.asList(new Plugin.Option("key", "OMDb key", "From omdbapi.com"), null, new Plugin.Option(null, "x", "y"),
                    new Plugin.Option("do", "Do", "", Plugin.ACTION, List.of()), new Plugin.Option("on", "On", "", Plugin.SWITCH, List.of()));
            }
        }, 1000);
        assert r.options.size() == 2 && r.options.get(0).key().equals("key") && r.options.get(1).key().equals("on") : r.options;
    }
}
