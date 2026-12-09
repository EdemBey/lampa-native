package local.lampanative;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What /sub.vtt shares with the Node server: the request as the route reads it and send() with its CORS headers.
 * No android.*.
 */
final class HelperHttp {
    private HelperHttp() {}

    static final String TEXT = "text/plain; charset=utf-8";

    /** One request: raw is req.url, path the pathname of new URL(req.url, 'http://x'), base the address it came to. */
    record Req(String method, String raw, String path, String search, Map<String, List<String>> params,
        Map<String, String> headers, String base, InputStream in) {
        // searchParams.get: the first value, null when absent.
        String get(String name) {
            List<String> v = params.get(name);
            return v == null || v.isEmpty() ? null : v.get(0);
        }
    }

    // The base of the request: the Host header when it is plain (alloha.mjs), else this port.
    static String base(String host, int port) {
        String h = host != null && host.matches("(?i)^[a-z0-9.:\\[\\]-]+$") ? host : "127.0.0.1:" + port;
        return "http://" + h; // x-forwarded-proto is Node-behind-cloudflared only: not portable
    }

    /** The answer. */
    static final class Reply {
        private final OutputStream out;
        private boolean started;

        Reply(OutputStream out) {
            this.out = out;
        }

        // send(res, status, body, type) of alloha.mjs.
        void send(int status, String type, byte[] body) throws IOException {
            started = true;
            Map<String, String> h = new LinkedHashMap<>();
            h.put("Content-Type", type);
            h.put("Content-Length", String.valueOf(body.length));
            HelperHttp.head(out, status, h, List.of(), true);
            out.write(body);
            out.flush();
        }

        void send(int status, String type, String body) throws IOException {
            send(status, type, body.getBytes(StandardCharsets.UTF_8));
        }

        void text(int status, String body) throws IOException {
            send(status, TEXT, body);
        }

        // res.writeHead(302, {Location}).
        void redirect(String location) throws IOException {
            started = true;
            HelperHttp.head(out, 302, Map.of("Location", location, "Cache-Control", "no-store", "Content-Length", "0"), List.of(), true);
            out.flush();
        }

        // An upstream body passed on as it comes (pipeline(body, res)); it ends with the connection.
        void stream(int status, Map<String, String> headers, InputStream body) throws IOException {
            started = true;
            HelperHttp.head(out, status, headers, List.of(), true);
            if (body != null) Body.copy(body, out);
            out.flush();
        }

        // Whether the answer has begun: an error after that can only end the connection.
        boolean started() {
            return started;
        }
    }

    static void head(OutputStream out, int status, Map<String, String> headers, List<String> cookies, boolean cors)
        throws IOException {
        StringBuilder b = new StringBuilder(192);
        b.append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n");
        // A stream of unknown length ends with the connection.
        b.append("Connection: close\r\n");
        if (cors) b.append("Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Private-Network: true\r\n");
        for (Map.Entry<String, String> e : headers.entrySet()) {
            b.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        }
        for (String c : cookies) b.append("Set-Cookie: ").append(c).append("\r\n");
        b.append("\r\n");
        out.write(b.toString().getBytes(StandardCharsets.ISO_8859_1));
    }

    static String reason(int status) {
        return switch (status) {
            case 200 -> "OK";
            case 204 -> "No Content";
            case 206 -> "Partial Content";
            case 302 -> "Found";
            case 400 -> "Bad Request";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 413 -> "Payload Too Large";
            case 503 -> "Service Unavailable";
            default -> status >= 500 ? "Bad Gateway" : "Status";
        };
    }
}
