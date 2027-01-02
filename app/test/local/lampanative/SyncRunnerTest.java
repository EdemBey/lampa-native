package local.lampanative;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

class SyncRunnerTest {
    private interface Run {
        String merge(String base, String safe, String local, String remote, String device, long now) throws Exception;
    }

    private static SyncRunner runner(long wait, Run run) {
        return new SyncRunner("p", "Merge", true, new SyncPlugin() {
            @Override public String merge(String b, String s, String l, String r, String d, long n) throws Exception {
                return run.merge(b, s, l, r, d, n);
            }
        }, wait);
    }

    private static final String LOCAL = "{\"history\":[[5,[1,\"movie\",\"Secret Title\",\"\",\"\",0,\"\"]]],\"points\":{\"a\":[10,100,10,1000,\"tv_1\",1,1]}}";
    private static final String OTHER = "{\"history\":[[6,[2,\"movie\",\"Other Title\",\"\",\"\",0,\"\"]]],\"points\":{\"b\":[20,100,20,2000,\"tv_2\",1,1]}}";

    private static String own(String base, String local, String remote) throws Exception {
        return DriveRows.merge(base, "", local, remote, "a", 100);
    }

    // runsAt is the time a file without runs was first read: the same merge run twice differs there alone
    private static String same(String file) {
        return DriveRows.canon(new JSONObject(file).put("runsAt", 0));
    }

    private static List<String> logged() {
        List<String> lines = new ArrayList<>();
        SearchTitles.sink = lines::add;
        return lines;
    }

    // The plugin's answer, when it is what the merge gives (or as good), is the one taken, and it was made off the caller's thread
    void testAnAnswerTheGuardTakesIsTaken() throws Exception {
        Thread caller = Thread.currentThread();
        String file = own("", LOCAL, "");
        SyncRunner r = runner(1000, (b, s, l, rem, d, n) -> {
            assert Thread.currentThread() != caller && d.equals("a") && n >= 100;
            return DriveRows.merge(b, s, l, rem, d, n);
        });
        assert same(r.ask("", "", LOCAL, "", "a", 100)).equals(same(file));
        assert new JSONObject(r.ask(file, "", LOCAL, file, "a", 101)).getJSONObject("points").length() == 1;
    }

    // Nothing changes: the file itself, not the same data in another order or spacing, or Drive would be written again
    void testTheSameDataIsTheFilesOwnText() throws Exception {
        String file = own("", LOCAL, "");
        SyncRunner r = runner(1000, (b, s, l, rem, d, n) -> new JSONObject(rem).toString(2));
        assert r.ask(file, "", LOCAL, file, "a", 100) == file;
    }

    // Whatever is wrong with an answer, the merge built in answers; the line says what kind of wrong and names no title
    void testAnAnswerTheGuardRefusesIsNotTaken() throws Exception {
        List<String> log = logged();
        String remote = own("", OTHER, "");
        String want = own("", LOCAL, remote);
        for (Run bad : new Run[] {
            (b, s, l, rem, d, n) -> new JSONObject(DriveRows.merge(b, s, l, rem, d, n)).put("points", new JSONObject()).toString(), // every point lost
            (b, s, l, rem, d, n) -> l, // this device's own data: the other's titles are gone
            (b, s, l, rem, d, n) -> "[]", (b, s, l, rem, d, n) -> "", (b, s, l, rem, d, n) -> null, (b, s, l, rem, d, n) -> "x".repeat(SyncRunner.MAX_TEXT + 1)}) {
            SyncRunner.source = () -> runner(1000, bad);
            assert same(SyncRunner.merge("", "", LOCAL, remote, "a", 100)).equals(same(want));
        }
        assert log.size() == 6 : log;
        for (String line : log) assert !line.contains("Secret Title") && !line.contains("Other Title") && !line.contains("tv_") && line.startsWith("sync Merge: answer refused: ") : line;
        SyncRunner.source = () -> null;
        SearchTitles.sink = null;
    }

    // What it throws, what never ends: no answer. Its message may quote the data, and isn't logged.
    void testFailuresAndSilence() throws Exception {
        List<String> log = logged();
        AtomicInteger calls = new AtomicInteger();
        SyncRunner r = runner(100, (b, s, l, rem, d, n) -> {
            calls.incrementAndGet();
            if (calls.get() == 2) Thread.sleep(5000);
            throw new IllegalStateException("Secret Title");
        });
        for (int i = 0; i < SyncRunner.FAILS; i++) assert !r.down() && r.ask("", "", LOCAL, "", "a", 1) == null;
        assert r.down() && r.ask("", "", LOCAL, "", "a", 1) == null && calls.get() == SyncRunner.FAILS : calls.get();
        assert log.size() == SyncRunner.FAILS && log.stream().noneMatch(x -> x.contains("Secret")) : log;
        assert log.get(1).endsWith("no answer in time") : log;
        SearchTitles.sink = null;
    }

    // A good answer clears the count: two failures, a good one, two failures are not three in a row
    void testAGoodAnswerClearsTheCount() throws Exception {
        logged();
        AtomicInteger calls = new AtomicInteger();
        SyncRunner r = runner(1000, (b, s, l, rem, d, n) -> {
            if (calls.incrementAndGet() != 3) throw new IllegalStateException();
            return DriveRows.merge(b, s, l, rem, d, n);
        });
        for (int i = 0; i < 5; i++) r.ask("", "", LOCAL, "", "a", 1);
        assert !r.down() && calls.get() == 5;
        SearchTitles.sink = null;
    }

    // Someone else's plugin is never asked, whoever hands it over: what was watched is not for code another wrote
    void testOnlyTheAppsOwnPluginIsAsked() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        SyncRunner other = new SyncRunner("o", "Other", false, new SyncPlugin() {
            @Override public String merge(String b, String s, String l, String r, String d, long n) throws Exception {
                calls.incrementAndGet();
                return DriveRows.merge(b, s, l, r, d, n);
            }
        }, 1000);
        SyncRunner.source = () -> other;
        try {
            assert same(SyncRunner.merge("", "", LOCAL, "", "a", 100)).equals(same(own("", LOCAL, ""))) && calls.get() == 0;
        } finally {
            SyncRunner.source = () -> null;
        }
    }

    void testWithNoPluginTheMergeIsTheApps() throws Exception {
        SyncRunner.source = () -> null;
        assert same(SyncRunner.merge("", "", LOCAL, "", "a", 100)).equals(same(own("", LOCAL, "")));
    }
}
