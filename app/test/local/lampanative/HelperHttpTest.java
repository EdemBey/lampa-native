package local.lampanative;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

// The plumbing of Node's server: send()'s CORS headers and base from Host.
class HelperHttpTest {
    void testSendCarriesBothCorsHeaders() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new HelperHttp.Reply(out).text(404, "not found");
        String s = out.toString(StandardCharsets.ISO_8859_1);
        assert s.startsWith("HTTP/1.1 404 Not Found\r\n") && s.contains("Access-Control-Allow-Origin: *\r\n")
            && s.contains("Access-Control-Allow-Private-Network: true\r\n") && s.contains("Content-Type: text/plain; charset=utf-8\r\n");
        assert s.endsWith("\r\n\r\nnot found") && s.contains("Content-Length: 9\r\n");
    }

    void testBaseFromHost() {
        assert HelperHttp.base("127.0.0.1:5000", 1).equals("http://127.0.0.1:5000");
        assert HelperHttp.base("[::1]:80", 1).equals("http://[::1]:80");
        assert HelperHttp.base("evil.com/x", 7).equals("http://127.0.0.1:7") && HelperHttp.base(null, 7).equals("http://127.0.0.1:7");
    }
}
