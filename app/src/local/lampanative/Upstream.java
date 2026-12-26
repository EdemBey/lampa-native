package local.lampanative;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One answer from a server, whichever stack asked: the status and headers once read, the body as a stream. */
interface Upstream extends AutoCloseable {
    /** The status; the request is sent at the first call. */
    int code() throws IOException;

    /** A response header, null when absent; case does not matter. */
    String header(String name) throws IOException;

    /** Every response header, lower-cased by name. */
    Map<String, String> headers() throws IOException;

    /** The body, the error body for a 4xx/5xx; never null. */
    InputStream body() throws IOException;

    @Override
    void close();

    /** The platform's HttpURLConnection: no redirects followed, no cache, the headers as given. */
    static Upstream plain(String method, String url, Map<String, String> headers, byte[] body, int readTimeout) throws IOException {
        HttpURLConnection c;
        try {
            c = (HttpURLConnection) URI.create(url).toURL().openConnection();
            c.setRequestMethod(method);
        } catch (IllegalArgumentException e) {
            throw new IOException("not an address"); // the url carries tokens, and this message is logged
        }
        c.setConnectTimeout(10000);
        c.setReadTimeout(readTimeout);
        c.setInstanceFollowRedirects(false); // a redirect here means a refusal, not a move
        c.setUseCaches(false);
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (!e.getValue().isEmpty()) c.setRequestProperty(e.getKey(), e.getValue());
        }
        return new Upstream() {
            private boolean sent;

            private void send() throws IOException {
                if (sent) return;
                sent = true;
                if (body != null) {
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(body.length);
                    try (OutputStream out = c.getOutputStream()) {
                        out.write(body);
                    }
                }
            }

            @Override
            public int code() throws IOException {
                send();
                return c.getResponseCode();
            }

            @Override
            public String header(String name) throws IOException {
                code();
                return c.getHeaderField(name);
            }

            @Override
            public Map<String, String> headers() throws IOException {
                code();
                Map<String, String> answer = new LinkedHashMap<>();
                for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet()) {
                    // one cookie a line: a cookie's own Expires has ", " in it, so the joined ones can't be told apart (Plugin.Answer)
                    if (e.getKey() != null) answer.put(e.getKey().toLowerCase(Locale.ROOT), String.join(e.getKey().equalsIgnoreCase("set-cookie") ? "\n" : ", ", e.getValue()));
                }
                return answer;
            }

            @Override
            public InputStream body() throws IOException {
                InputStream in = code() < 400 ? c.getInputStream() : c.getErrorStream();
                return in == null ? new ByteArrayInputStream(new byte[0]) : in;
            }

            @Override
            public void close() {
                c.disconnect();
            }
        };
    }
}
