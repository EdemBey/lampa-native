package local.lampanative;

import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

class NetTest {
    // Settings → Speed test: every connection's bytes count, and each one asks again when its answer ends.
    void testSpeedCountsEveryConnection() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] body = new byte[64 << 10];
        int[] asked = {0};
        s.createContext("/", x -> {
            synchronized (asked) {
                asked[0]++;
            }
            x.sendResponseHeaders(200, body.length);
            try (OutputStream o = x.getResponseBody()) {
                o.write(body);
            }
        });
        ExecutorService threads = Executors.newFixedThreadPool(4);
        s.setExecutor(threads);
        s.start();
        try {
            long start = System.nanoTime();
            double mbps = Net.mbpsUntil("http://127.0.0.1:" + s.getAddress().getPort() + "/", 2, Net.armSpeed(300));
            long took = (System.nanoTime() - start) / 1_000_000;
            assert mbps > 1 : mbps;
            assert took >= 300 && took < 3000 : took;
            synchronized (asked) {
                assert asked[0] > 2 : asked[0]; // more than one answer a connection
            }
        } finally {
            s.stop(0);
            threads.shutdown();
        }
    }

    // A server that sends a little, then stalls: the result is measured over the test's time, not the stall's.
    static HttpServer stalling(ExecutorService threads) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            x.sendResponseHeaders(200, 1 << 20);
            OutputStream o = x.getResponseBody();
            o.write(new byte[64 << 10]);
            o.flush();
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            x.close();
        });
        s.setExecutor(threads);
        s.start();
        return s;
    }

    void testStalledReadEndsSoonAfterTheTest() throws Exception {
        ExecutorService threads = Executors.newCachedThreadPool();
        HttpServer s = stalling(threads);
        try {
            long start = System.nanoTime();
            double mbps = Net.mbpsUntil("http://127.0.0.1:" + s.getAddress().getPort() + "/", 2, Net.armSpeed(300));
            long took = (System.nanoTime() - start) / 1_000_000;
            assert took < 3500 : took;
            // 2 × 64 KB over the 300 ms, not over the 2 s read timeout too
            assert mbps > 2 : mbps;
        } finally {
            s.stop(0);
            threads.shutdownNow();
        }
    }

    // Main.onStop: nothing downloads behind DDD, and a test cut short shows no result.
    void testStopEndsTheTest() throws Exception {
        ExecutorService threads = Executors.newCachedThreadPool();
        HttpServer s = stalling(threads);
        try {
            new Thread(() -> {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                Net.stopSpeed();
            }).start();
            long start = System.nanoTime();
            double mbps = Net.mbpsUntil("http://127.0.0.1:" + s.getAddress().getPort() + "/", 2, Net.armSpeed(60_000));
            long took = (System.nanoTime() - start) / 1_000_000;
            assert took < 3500 : took;
            assert mbps < 0 : mbps;
        } finally {
            s.stop(0);
            threads.shutdownNow();
        }
    }

    // Stopped (onStop) after OK armed it but before its thread ran: nothing is asked, -1 at once
    void testSpeedStoppedBeforeItStarts() throws Exception {
        int[] asked = {0};
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            synchronized (asked) {
                asked[0]++;
            }
            x.sendResponseHeaders(200, -1);
            x.close();
        });
        s.start();
        try {
            long end = Net.armSpeed(60_000);
            Net.stopSpeed();
            long start = System.nanoTime();
            assert Net.mbpsUntil("http://127.0.0.1:" + s.getAddress().getPort() + "/", 2, end) < 0;
            assert (System.nanoTime() - start) / 1_000_000 < 2000;
            synchronized (asked) {
                assert asked[0] == 0 : asked[0];
            }
        } finally {
            s.stop(0);
        }
    }

    void testSpeedOfNoServerIsZero() throws Exception {
        assert Net.mbpsUntil("http://127.0.0.1:1/", 2, Net.armSpeed(300)) == 0;
    }

    void testSpeedLine() {
        assert Net.speedLine(412.4).equals("412 Mbps") : Net.speedLine(412.4);
        assert Net.speedLine(8.46).equals("8.5 Mbps") : Net.speedLine(8.46);
        assert Net.speedLine(0).equals("Not reachable") : Net.speedLine(0);
    }

    // The update's download: GitHub answers with a redirect to its asset host. Each hop must be one we allow (the second
    // here is "localhost", another name for the same server), the bytes must be exactly size, and the digest comes back.
    void testDownload() throws Exception {
        byte[] body = "an apk".repeat(5000).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int[] asked = {0};
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/b", x -> {
            asked[0]++;
            x.sendResponseHeaders(200, body.length);
            try (OutputStream o = x.getResponseBody()) {
                o.write(body);
            }
        });
        s.createContext("/a", x -> {
            x.getResponseHeaders().add("Location", "/b");
            x.sendResponseHeaders(302, -1);
            x.close();
        });
        s.createContext("/away", x -> {
            x.getResponseHeaders().add("Location", "http://localhost:" + s.getAddress().getPort() + "/b");
            x.sendResponseHeaders(302, -1);
            x.close();
        });
        int[] looped = {0};
        s.createContext("/loop", x -> {
            looped[0]++;
            x.getResponseHeaders().add("Location", "/loop");
            x.sendResponseHeaders(302, -1);
            x.close();
        });
        s.createContext("/odd", x -> {
            x.getResponseHeaders().add("Location", "/not an address");
            x.sendResponseHeaders(302, -1);
            x.close();
        });
        s.createContext("/gone", x -> {
            x.sendResponseHeaders(404, -1);
            x.close();
        });
        s.start();
        java.io.File f = java.io.File.createTempFile("update", ".apk");
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        java.util.function.Predicate<String> mine = u -> u.startsWith(base + "/");
        try {
            String sum = Net.download(base + "/a", f, body.length, mine);
            assert sum.equals(Update.hex(java.security.MessageDigest.getInstance("SHA-256").digest(body))) : sum;
            assert java.util.Arrays.equals(java.nio.file.Files.readAllBytes(f.toPath()), body);
            int before = asked[0];
            try {
                Net.download(base + "/away", f, body.length, mine);
                assert false : "followed a redirect off the allowed hosts";
            } catch (java.io.IOException e) {
                assert asked[0] == before : "and asked there";
            }
            try {
                Net.download(base + "/odd", f, body.length, mine);
                assert false : "a Location that is no address";
            } catch (java.io.IOException e) {
                assert e.getMessage().contains("/not an address") : e;
            }
            try {
                Net.download(base + "/loop", f, body.length, mine);
                assert false : "a redirect loop";
            } catch (java.io.IOException e) {
                assert looped[0] == 6 : looped[0];
            }
            for (long wrong : new long[] {body.length - 1, body.length + 1}) {
                try {
                    Net.download(base + "/b", f, wrong, mine);
                    assert false : "size " + wrong;
                } catch (java.io.IOException e) {
                    assert e.getMessage().contains("size") : e.getMessage();
                }
            }
            try {
                Net.download(base + "/gone", f, 1, mine);
                assert false;
            } catch (Net.Status e) {
                assert e.code == 404;
            }
            try {
                Net.download("http://elsewhere.example/x", f, 1, mine);
                assert false : "the first address is checked too";
            } catch (java.io.IOException e) {
                assert true;
            }
        } finally {
            s.stop(0);
            f.delete();
        }
    }
}
