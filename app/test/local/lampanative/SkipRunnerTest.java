package local.lampanative;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

class SkipRunnerTest {
    private interface Run {
        String skips(SkipPlugin.Ask a) throws Exception;
    }

    private static final SkipPlugin.Ask ASK = new SkipPlugin.Ask("tv", 5, "tt1", 1, 2, false, "", "", "", 0, 0, Map.of());
    private static final String OK = "{\"url\":\"https://api.theintrodb.org/v4/media?tmdb_id=5&season=1&episode=2\"}";

    private static SkipRunner runner(long wait, Run run) {
        return new SkipRunner("p", "P", false, new SkipPlugin() {
            @Override public String skips(Ask a) throws Exception {
                return run.skips(a);
            }
        }, wait);
    }

    void testAnswerIsCleanedAndOffTheCallersThread() {
        Thread caller = Thread.currentThread();
        SkipRunner r = runner(1000, a -> {
            assert Thread.currentThread() != caller && a.tmdb() == 5 && a.episode() == 2;
            return " " + OK + " ";
        });
        assert r.skips(ASK, 1000).equals(OK);
    }

    // The text our own plugin writes is what the player gets, byte for byte: nothing is rebuilt.
    void testOwnTextIsNotChanged() {
        // written by JSONObject, as the plugin writes it: its key order is what the player gets, here and on Android
        for (String own : new String[] {OK, new JSONObject("{\"aniskip\":[\"https://api.aniskip.com/v2/skip-times/1/2?types[]=op&episodeLength=0\"]}").toString(),
            new JSONObject("{\"url\":[\"https://a/b?x=1\",\"https://c/d\"],\"segments\":[{\"type\":\"op\",\"startTime\":5,\"endTime\":85.5},{\"type\":\"ed\",\"startTime\":1300,\"endTime\":1360}]}").toString(),
            new JSONObject("{\"aniskip\":[\"https://a/1\"],\"segments\":[{\"type\":\"op\",\"startTime\":0.25,\"endTime\":90}]}").toString()}) {
            assert SkipRunner.clean(own).equals(own) : own + " -> " + SkipRunner.clean(own);
        }
    }

    // "" and an empty object say there are none: that is an answer. null is not.
    void testEmptyIsAnAnswer() {
        assert runner(100, a -> "").skips(ASK, 1000).isEmpty();
        assert runner(100, a -> "  ").skips(ASK, 1000).isEmpty();
        assert runner(100, a -> "{}").skips(ASK, 1000).isEmpty();
        assert runner(100, a -> null).skips(ASK, 1000) == null;
    }

    // Whatever it throws, an Error too, and what never ends, is no answer; three in a row and it isn't asked again.
    void testFailuresCountAndSilencePlugin() {
        AtomicInteger calls = new AtomicInteger();
        SkipRunner r = runner(100, a -> {
            calls.incrementAndGet();
            throw new StackOverflowError();
        });
        for (int i = 0; i < SkipRunner.FAILS; i++) assert !r.down() && r.skips(ASK, 1000) == null;
        assert r.down() && r.skips(ASK, 1000) == null && calls.get() == SkipRunner.FAILS : calls.get();
        SkipRunner hang = runner(80, a -> {
            Thread.sleep(5000);
            return OK;
        });
        long t0 = System.currentTimeMillis();
        assert hang.skips(ASK, 1000) == null && System.currentTimeMillis() - t0 < 1000 : "time ran out";
        SkipRunner ok = runner(100, a -> {
            if (calls.incrementAndGet() % 2 == 0) throw new IllegalStateException();
            return OK;
        });
        for (int i = 0; i < 8; i++) ok.skips(ASK, 1000);
        assert !ok.down() : "not in a row";
    }

    // Given a scrap of its time by a slower one before it, a healthy plugin isn't marked down for not making it
    void testATimeCutShortIsNoFailure() {
        SkipRunner r = new SkipRunner("x", "X", true, new SkipPlugin() {
            @Override
            public String skips(Ask ask) throws Exception {
                Thread.sleep(200);
                return "";
            }
        }, 1000);
        for (int i = 0; i < SkipRunner.FAILS; i++) assert r.skips(ASK, 20) == null;
        assert !r.down() && "".equals(r.skips(ASK, 1000));
    }

    // The caller's own budget is the limit too, and none left is not asked.
    void testBudgetIsTheCallersLimit() {
        SkipRunner slow = runner(4000, a -> {
            Thread.sleep(3000);
            return OK;
        });
        long t0 = System.currentTimeMillis();
        assert slow.skips(ASK, 100) == null && System.currentTimeMillis() - t0 < 1500;
        AtomicInteger calls = new AtomicInteger();
        SkipRunner r = runner(100, a -> {
            calls.incrementAndGet();
            return OK;
        });
        assert r.skips(ASK, 0) == null && r.skips(ASK, -5) == null && calls.get() == 0;
    }

    // One call at a time: a second caller waits behind the first inside its own time, else gets no answer; the one that gave up isn't run later.
    void testOneAtATime() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger inside = new AtomicInteger(), most = new AtomicInteger(), calls = new AtomicInteger();
        SkipRunner r = runner(5000, a -> {
            calls.incrementAndGet();
            most.accumulateAndGet(inside.incrementAndGet(), Math::max);
            gate.await(300, TimeUnit.MILLISECONDS);
            inside.decrementAndGet();
            return OK;
        });
        String[] second = new String[1];
        Thread t = new Thread(() -> second[0] = r.skips(ASK, 100));
        String first;
        t.start();
        first = r.skips(ASK, 2000);
        t.join();
        assert most.get() == 1 : most.get();
        // whichever came first had the thread; the other either waited its turn (2000 ms) or gave up after 100 and was never run
        assert (first != null) && (second[0] == null ? calls.get() == 1 : calls.get() == 2) : first + " " + second[0] + " " + calls.get();
    }

    // What the player doesn't read, or what could do harm, is the whole answer thrown away.
    void testRubbishIsNoAnswer() {
        String seg = "{\"type\":\"op\",\"startTime\":5,\"endTime\":85}";
        String[] bad = {
            "not json", "[1]", "\"x\"", "{\"url\":\"http://h/x\"}", "{\"url\":\"ftp://h/x\"}", "{\"url\":\"https://h/x y\"}", "{\"url\":\"javascript:alert(1)\"}",
            "{\"url\":[\"https://h/x\",\"http://h/y\"]}", "{\"url\":[]}", "{\"url\":5}", "{\"url\":null}", "{\"aniskip\":\"https://h/x\"}", "{\"aniskip\":[\"http://h\"]}",
            "{\"extra\":1}", "{\"url\":\"https://h/x\",\"extra\":[]}", "{\"segments\":{}}", "{\"segments\":[]}", "{\"segments\":[5]}",
            "{\"segments\":[{\"type\":\"op\",\"startTime\":5}]}", "{\"segments\":[{\"type\":\"op\",\"startTime\":\"5\",\"endTime\":85}]}",
            "{\"segments\":[{\"type\":\"preview\",\"startTime\":5,\"endTime\":85}]}", "{\"segments\":[{\"type\":\"OP\",\"startTime\":5,\"endTime\":85}]}",
            "{\"segments\":[{\"type\":\"op\",\"startTime\":-1,\"endTime\":85}]}", "{\"segments\":[{\"type\":\"op\",\"startTime\":85,\"endTime\":85}]}",
            "{\"segments\":[{\"type\":\"op\",\"startTime\":90,\"endTime\":85}]}", "{\"segments\":[{\"type\":\"op\",\"startTime\":5,\"endTime\":85,\"x\":1}]}",
            "{\"segments\":[{\"type\":\"op\",\"startTime\":1e999,\"endTime\":1e999}]}",
            "{\"url\":\"https://h/x\",\"segments\":[" + seg + ",{\"type\":\"op\"}]}", // one bad part, the whole is thrown away
            "{\"url\":\"https://h/" + "a".repeat(SkipRunner.MAX_URL) + "\"}", "{\"url\":\"" + "https://h/x\",\"a\":\"".repeat(1) + "\"}",
            "{\"url\":[" + "\"https://h/x\",".repeat(SkipRunner.MAX_URLS) + "\"https://h/y\"]}",
            "{\"segments\":[" + (seg + ",").repeat(SkipRunner.MAX_SEGMENTS) + seg + "]}",
            "{\"url\":\"https://h/" + "a".repeat(SkipRunner.MAX_TEXT) + "\"}", "[".repeat(SkipRunner.MAX_TEXT - 10) + "]".repeat(10)};
        for (String b : bad) assert SkipRunner.clean(b) == null : b;
        SkipRunner r = runner(100, a -> "{\"url\":\"http://h/x\"}");
        for (int i = 0; i < SkipRunner.FAILS; i++) assert r.skips(ASK, 1000) == null;
        assert r.down() : "rubbish counts as a failure";
        // the kinds the player reads, and the edges of the bounds
        for (String t : new String[] {"op", "ed", "recap", "mixed-op", "mixed-ed"}) {
            String one = new JSONObject("{\"segments\":[{\"type\":\"" + t + "\",\"startTime\":0,\"endTime\":0.5}]}").toString();
            assert SkipRunner.clean(one).equals(one) : t;
        }
        String most = "{\"url\":[" + "\"https://h/x\",".repeat(SkipRunner.MAX_URLS - 1) + "\"https://h/y\"]}";
        assert SkipRunner.clean(most).equals(most);
    }
}
