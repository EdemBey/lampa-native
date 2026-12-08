package local.lampanative;

import com.sun.net.httpserver.HttpServer;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Net's rules about addresses and errors, on real sockets (127.0.0.1). */
class NetSafetyTest {
    // A server that answers with `code`, a Location when given; `seen` gets each request's path.
    private static HttpServer serve(List<String> seen, int code, String location, String body) throws IOException {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            seen.add(x.getRequestURI().getPath());
            if (location != null) x.getResponseHeaders().add("Location", location);
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
            if (b.length > 0) x.getResponseBody().write(b);
            x.close();
        });
        s.start();
        return s;
    }

    private static String at(HttpServer s) {
        return "http://127.0.0.1:" + s.getAddress().getPort();
    }

    // Anything but http(s) is refused as a FileNotFoundException; a bad character is an IOException, not a crash.
    void testBadAddressesAreIOExceptions() throws Exception {
        // /home, /mine, /search and /card/ are built in-app (Workerless)
        for (String url : new String[] {"file:///etc/passwd", "ftp://example.com/x", "/season/1", ""}) {
            try {
                Net.open(url, 1000);
                assert false : url;
            } catch (FileNotFoundException expected) {
                // refused
            }
        }
        try {
            Net.open("https://example.com/mine?lang=RU UA", 1000);
            assert false : "a space made a connection";
        } catch (IOException expected) {
            // not an IllegalArgumentException
        }
    }

    // An error's code and body come back (send), or as a Status with its code (read).
    void testErrorsKeepTheirCodeAndBody() throws Exception {
        HttpServer s = serve(new ArrayList<>(), 500, null, "{\"error\":\"boom\"}"), gone = serve(new ArrayList<>(), 404, null, "");
        try {
            HttpURLConnection c = Net.open(at(s) + "/x", 5000);
            Net.Answer a = Net.send(c, null, null);
            assert a.code() == 500 && a.body().equals("{\"error\":\"boom\"}") : a;
            try {
                Net.read(at(gone) + "/x");
                assert false;
            } catch (Net.Status st) {
                assert st.code == 404;
            }
        } finally {
            s.stop(0);
            gone.stop(0);
        }
    }

    // Nobody signed in: a post says 0 (not saved) instead of throwing.
    void testPostWithoutAccount() {
        assert Net.post("/grades", null, new byte[0], "application/json") == 0;
    }

    // Nobody signed in: a mine post is the device's own (204).
    void testPostWithoutAccountKeepsLocally() {
        assert Net.post("/mine/viewed/movie/1", null, new byte[0], "text/plain") == 204;
    }
}
