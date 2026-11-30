package local.lampanative;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.http.HttpEngine;
import android.net.http.HttpException;
import android.net.http.UploadDataProvider;
import android.net.http.UploadDataSink;
import android.net.http.UrlRequest;
import android.net.http.UrlResponseInfo;
import android.os.Build;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Alloha's HTTP: through the platform's Cronet (HttpEngine, API 34) where there is one, so the handshake and HTTP/2 are
 * Chromium's and the Chrome user agent is true, as curl-impersonate is in the Node helper. Elsewhere the same request
 * goes through HttpURLConnection. Not used for Rezka, Turbo or TorBox: they have no fingerprint to keep.
 */
final class ChromeNet {
    private static final int STATE_NEW = 0;
    private static final int STATE_ON = 1;
    private static final int STATE_OFF = 2;

    @SuppressLint("StaticFieldLeak") // the application context: lives as long as the process
    private static volatile Context app;
    private static int state = STATE_NEW; // guarded by ChromeNet.class
    private static int major = ChromeProfile.DEFAULT;

    private ChromeNet() {}

    // From PlayProxy.start: the context the engine is built with, on the first request.
    static void attach(Context context) {
        app = context.getApplicationContext();
    }

    /** Whether requests go through Chromium's stack: API 34 and an engine that builds. Decided, and logged, once. */
    static synchronized boolean available(Context context) {
        if (state != STATE_NEW) return state == STATE_ON;
        if (context == null) return false;
        try {
            if (Build.VERSION.SDK_INT < 34) throw new IllegalStateException("API " + Build.VERSION.SDK_INT);
            // Cronet's init thread throws SecurityException without this, killing the process; test before building.
            if (context.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) != PackageManager.PERMISSION_GRANTED) {
                throw new IllegalStateException("no ACCESS_NETWORK_STATE");
            }
            Cronet.Built built = Cronet.build(context.getApplicationContext());
            major = built.major;
            state = STATE_ON;
            Log.i(Main.TAG, "alloha: chromium " + built.version);
        } catch (Throwable e) { // an engine that cannot start (a missing module, a native failure) is no reason to fail
            state = STATE_OFF;
            Log.i(Main.TAG, "alloha: no chromium stack, plain http");
        }
        return state == STATE_ON;
    }

    private static boolean ready() {
        Context c = app;
        return c != null && available(c);
    }

    /** The Chrome major the requests claim: the engine's own, or the default without one. */
    static int major() {
        ready();
        synchronized (ChromeNet.class) {
            return major;
        }
    }

    /** The user agent of every request, and of the websocket, so that the two agree as in Node. */
    static String userAgent() {
        return ChromeProfile.userAgent(major());
    }

    /** The client hint for the same major. */
    static String secChUa() {
        return ChromeProfile.secChUa(major());
    }

    /** A request that has not been sent; the first call on the answer sends it. readTimeout bounds each wait. */
    static Upstream open(String method, String url, Map<String, String> headers, byte[] body, int readTimeout) throws IOException {
        Map<String, String> all = new LinkedHashMap<>(headers);
        all.put("User-Agent", userAgent()); // the engine's own agent must never go out, nor the platform's Dalvik one
        all.values().removeIf(String::isEmpty);
        if (!ready()) return Upstream.plain(method, url, all, body, readTimeout);
        if (body != null && all.keySet().stream().noneMatch(k -> k.equalsIgnoreCase("Content-Type"))) {
            all.put("Content-Type", "application/x-www-form-urlencoded"); // curl --data-binary's default; Cronet needs one
        }
        try {
            return new Cronet.Reply(method, url, ChromeProfile.order(all), body, readTimeout);
        } catch (IllegalArgumentException ex) {
            throw new IOException("not an address"); // the url carries tokens, and this message is logged
        }
    }

    // Everything that names an API 34 class lives here, so that older devices never load it.
    @TargetApi(34)
    private static final class Cronet {
        private static final Executor INLINE = Runnable::run; // the callbacks only hand a signal over
        // HttpEngine has no request timeout: a watchdog cancels the request that waits too long.
        private static final ScheduledExecutorService WATCH = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "chromenet-watch");
            t.setDaemon(true);
            return t;
        });

        private static HttpEngine engine;

        record Built(String version, int major) {}

        static Built build(Context context) {
            String version = HttpEngine.getVersionString();
            int major = ChromeProfile.major(version);
            if (major < 0) throw new IllegalStateException("version " + version);
            // Deterministic first version: HTTP/2 over TLS, no QUIC, nothing cached, no storage, brotli as Chrome 119 asks.
            HttpEngine e = new HttpEngine.Builder(context)
                .setEnableHttp2(true)
                .setEnableQuic(false)
                .setEnableBrotli(true)
                .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISABLED, 0)
                .build();
            engine = e;
            return new Built(version, major);
        }

        static final class Reply implements Upstream {
            private final Object lock = new Object();
            private final String method;
            private final String url;
            private final java.util.List<Map.Entry<String, String>> headers;
            private final byte[] body;
            private final int timeout;
            private UrlRequest request;
            private boolean began;
            private boolean headed;     // the status and headers are in
            private boolean done;       // nothing more will come: success, failure or cancel
            private boolean redirected; // a 3xx, handed back with no body
            private boolean eof;
            private boolean readIn;     // a read finished into buf
            private boolean draining;   // buf holds bytes not yet handed on
            private IOException error;
            private int code;
            private Map<String, String> answer = Map.of();
            private ByteBuffer buf;

            Reply(String method, String url, java.util.List<Map.Entry<String, String>> headers, byte[] body, int timeout) {
                this.method = method;
                this.url = url;
                this.headers = headers;
                this.body = body;
                this.timeout = timeout;
            }

            private void begin() throws IOException {
                if (began) return;
                began = true;
                UrlRequest.Builder b = Cronet.engine.newUrlRequestBuilder(url, INLINE, new Cb())
                    .setHttpMethod(method)
                    .setCacheDisabled(true)
                    .setDirectExecutorAllowed(true);
                for (Map.Entry<String, String> e : headers) b.addHeader(e.getKey(), e.getValue());
                if (body != null) b.setUploadDataProvider(new Upload(body), INLINE);
                try {
                    request = b.build();
                } catch (IllegalArgumentException e) {
                    throw new IOException("bad request"); // the message may carry the url
                }
                request.start();
            }

            private void abort(String why) {
                synchronized (lock) {
                    if (done) return;
                    done = true;
                    if (error == null) error = new IOException(why);
                    lock.notifyAll();
                }
                request.cancel();
            }

            // Waits until `until` holds or the request is over, bounded by the timeout; call under the lock.
            private void await(java.util.function.BooleanSupplier until) throws IOException {
                ScheduledFuture<?> dog = WATCH.schedule(() -> abort("timeout"), timeout, TimeUnit.MILLISECONDS);
                try {
                    while (!until.getAsBoolean() && !done) lock.wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    abort("interrupted");
                } finally {
                    dog.cancel(false);
                }
            }

            @Override
            public int code() throws IOException {
                synchronized (lock) {
                    begin();
                    if (!headed) await(() -> headed);
                    if (!headed) throw error != null ? error : new IOException("no response");
                    return code;
                }
            }

            @Override
            public String header(String name) throws IOException {
                code();
                synchronized (lock) {
                    return answer.get(name.toLowerCase(Locale.ROOT));
                }
            }

            @Override
            public Map<String, String> headers() throws IOException {
                code();
                synchronized (lock) {
                    return answer;
                }
            }

            @Override
            public InputStream body() throws IOException {
                code();
                return new InputStream() {
                    @Override
                    public int read() throws IOException {
                        byte[] one = new byte[1];
                        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
                    }

                    @Override
                    public int read(byte[] out, int off, int len) throws IOException {
                        if (len == 0) return 0;
                        synchronized (lock) {
                            if (redirected || eof) return -1;
                            if (!draining) {
                                if (error != null) throw error;
                                if (done) {
                                    eof = true;
                                    return -1;
                                }
                                if (buf == null) buf = ByteBuffer.allocateDirect(32 * 1024);
                                buf.clear();
                                readIn = false;
                                request.read(buf);
                                await(() -> readIn);
                                if (!readIn) {
                                    if (error != null) throw error; // dead mid-body: an error, never a short success
                                    eof = true;
                                    return -1;
                                }
                                buf.flip();
                                draining = true;
                            }
                            int n = Math.min(len, buf.remaining());
                            buf.get(out, off, n);
                            if (!buf.hasRemaining()) draining = false;
                            return n;
                        }
                    }

                    @Override
                    public void close() {
                        Reply.this.close();
                    }
                };
            }

            @Override
            public void close() {
                synchronized (lock) {
                    if (request == null || done) return;
                }
                abort("closed"); // the player left or the caller is through: the rest of the body is not wanted
            }

            // Status and headers as the caller reads them. Cronet has decoded gzip/deflate/br, so the encoded
            // length and the encoding no longer describe the body: dropped, as cfetch does after curl --compressed.
            private void capture(UrlResponseInfo info) {
                Map<String, String> h = new LinkedHashMap<>();
                for (Map.Entry<String, String> e : info.getHeaders().getAsList()) {
                    if (e.getKey() == null || e.getKey().startsWith(":")) continue;
                    h.merge(e.getKey().toLowerCase(Locale.ROOT), e.getValue(), (a, b) -> a + ", " + b);
                }
                if (h.containsKey("content-encoding")) {
                    h.remove("content-encoding");
                    h.remove("content-length");
                }
                code = info.getHttpStatusCode();
                answer = h;
                headed = true;
            }

            private final class Cb implements UrlRequest.Callback {
                @Override
                public void onRedirectReceived(UrlRequest r, UrlResponseInfo info, String to) {
                    // A redirect is a refusal here, and the signing headers must not follow it: hand it back, stop.
                    synchronized (lock) {
                        capture(info);
                        redirected = true;
                        done = true;
                        lock.notifyAll();
                    }
                    r.cancel();
                }

                @Override
                public void onResponseStarted(UrlRequest r, UrlResponseInfo info) {
                    synchronized (lock) {
                        capture(info);
                        lock.notifyAll();
                    }
                }

                @Override
                public void onReadCompleted(UrlRequest r, UrlResponseInfo info, ByteBuffer b) {
                    synchronized (lock) {
                        readIn = true;
                        lock.notifyAll();
                    }
                }

                @Override
                public void onSucceeded(UrlRequest r, UrlResponseInfo info) {
                    synchronized (lock) {
                        done = true;
                        lock.notifyAll();
                    }
                }

                @Override
                public void onFailed(UrlRequest r, UrlResponseInfo info, HttpException e) {
                    synchronized (lock) {
                        if (error == null) error = new IOException("chromium: " + e.getMessage());
                        done = true;
                        lock.notifyAll();
                    }
                }

                @Override
                public void onCanceled(UrlRequest r, UrlResponseInfo info) {
                    synchronized (lock) {
                        if (error == null && !redirected) error = new IOException("canceled");
                        done = true;
                        lock.notifyAll();
                    }
                }
            }
        }

        private static final class Upload extends UploadDataProvider {
            private final byte[] data;
            private int at;

            Upload(byte[] data) {
                this.data = data;
            }

            @Override
            public long getLength() {
                return data.length;
            }

            @Override
            public void read(UploadDataSink sink, ByteBuffer out) {
                int n = Math.min(out.remaining(), data.length - at);
                out.put(data, at, n);
                at += n;
                sink.onReadSucceeded(false);
            }

            @Override
            public void rewind(UploadDataSink sink) {
                at = 0;
                sink.onRewindSucceeded();
            }
        }
    }
}
