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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Alloha's HTTP: through Chromium's stack, so the handshake and HTTP/2 are Chromium's and the Chrome user agent is true,
 * as curl-impersonate is in the Node helper. On API 34 the platform's Cronet (HttpEngine); below it the Cronet the
 * "cronet" build of the APK carries (EmbeddedCronet, app/cronet/), since kinobox and Alloha's CDN cut off any other
 * handshake (kinobox at once, the CDN after some minutes of a film). Without either, the same request goes through
 * HttpURLConnection. Not used for Rezka, Turbo or TorBox: they have no fingerprint to keep.
 */
final class ChromeNet {
    private static final int STATE_NEW = 0;
    private static final int STATE_ON = 1;
    private static final int STATE_OFF = 2;
    // Only in the cronet build of the APK; looked up by name so that the plain build compiles without Cronet's jars.
    private static final String EMBEDDED = "local.lampanative.EmbeddedCronet";

    @SuppressLint("StaticFieldLeak") // the application context: lives as long as the process
    private static volatile Context app;
    private static int state = STATE_NEW; // guarded by ChromeNet.class
    private static int major = ChromeProfile.DEFAULT;
    private static Engine engine; // guarded by ChromeNet.class; set once with state ON

    private ChromeNet() {}

    /** A Chromium stack: the platform's or the APK's own. */
    interface Engine {
        /** "Cronet/119.0.6045.31@…". */
        String version();

        /** A request not yet started, whose events go to the reply. IllegalArgumentException for a bad url. */
        Call call(String method, String url, List<Map.Entry<String, String>> headers, byte[] body, Reply to);
    }

    /** One request of an engine. */
    interface Call {
        void start();

        void read(ByteBuffer into);

        void cancel();
    }

    // From PlayProxy.start: the context the engine is built with, on the first request.
    static void attach(Context context) {
        app = context.getApplicationContext();
    }

    /** Whether requests go through Chromium's stack. Decided, and logged, once. */
    static synchronized boolean available(Context context) {
        if (state != STATE_NEW) return state == STATE_ON;
        if (context == null) return false;
        try {
            // Cronet's init thread throws SecurityException without this, killing the process; test before building.
            if (context.checkSelfPermission(android.Manifest.permission.ACCESS_NETWORK_STATE) != PackageManager.PERMISSION_GRANTED) {
                throw new IllegalStateException("no ACCESS_NETWORK_STATE");
            }
            Context c = context.getApplicationContext();
            Engine e = Build.VERSION.SDK_INT >= 34 ? Platform.build(c)
                : (Engine) Class.forName(EMBEDDED).getDeclaredMethod("build", Context.class).invoke(null, c);
            int m = ChromeProfile.major(e.version());
            if (m < 0) throw new IllegalStateException("version " + e.version());
            engine = e;
            major = m;
            state = STATE_ON;
            Log.i(Main.TAG, "alloha: chromium " + e.version());
        } catch (Throwable e) { // no engine (the plain build below API 34, a missing module, a native failure): plain http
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

    /** The client hints Chrome sends before every other header: the same major, and the platform the user agent names. */
    static Map<String, String> hints() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("sec-ch-ua", secChUa());
        h.put("sec-ch-ua-mobile", "?0");
        h.put("sec-ch-ua-platform", "\"Windows\"");
        return h;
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
        Engine e;
        synchronized (ChromeNet.class) {
            e = engine;
        }
        return new Reply(e, method, url, ChromeProfile.order(all), body, readTimeout);
    }

    // HttpEngine and Cronet have no request timeout: a watchdog cancels the request that waits too long.
    private static final ScheduledExecutorService WATCH = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "chromenet-watch");
        t.setDaemon(true);
        return t;
    });

    /** One answer, read as a stream; the engine's callbacks feed it through the package-private methods below. */
    static final class Reply implements Upstream {
        private final Object lock = new Object();
        private final Engine engine;
        private final String method;
        private final String url;
        private final List<Map.Entry<String, String>> headers;
        private final byte[] body;
        private final int timeout;
        private Call request;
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

        Reply(Engine engine, String method, String url, List<Map.Entry<String, String>> headers, byte[] body, int timeout) {
            this.engine = engine;
            this.method = method;
            this.url = url;
            this.headers = headers;
            this.body = body;
            this.timeout = timeout;
        }

        private void begin() throws IOException {
            if (began) return;
            began = true;
            try {
                request = engine.call(method, url, headers, body, this);
            } catch (IllegalArgumentException e) {
                throw new IOException("bad request"); // the message may carry the url, and it is logged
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
        private void capture(int status, List<Map.Entry<String, String>> list) {
            Map<String, String> h = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : list) {
                if (e.getKey() == null || e.getKey().startsWith(":")) continue;
                h.merge(e.getKey().toLowerCase(Locale.ROOT), e.getValue(), (a, b) -> a + (e.getKey().equalsIgnoreCase("set-cookie") ? "\n" : ", ") + b); // as Upstream.plain
            }
            if (h.containsKey("content-encoding")) {
                h.remove("content-encoding");
                h.remove("content-length");
            }
            code = status;
            answer = h;
            headed = true;
        }

        // The engine's events. A redirect is a refusal here, and the signing headers must not follow it: the caller
        // gets it back and the engine cancels the request.
        void redirect(int status, List<Map.Entry<String, String>> list) {
            synchronized (lock) {
                capture(status, list);
                redirected = true;
                done = true;
                lock.notifyAll();
            }
        }

        void started(int status, List<Map.Entry<String, String>> list) {
            synchronized (lock) {
                capture(status, list);
                lock.notifyAll();
            }
        }

        void readCompleted() {
            synchronized (lock) {
                readIn = true;
                lock.notifyAll();
            }
        }

        void succeeded() {
            synchronized (lock) {
                done = true;
                lock.notifyAll();
            }
        }

        void failed(String message) {
            synchronized (lock) {
                if (error == null) error = new IOException("chromium: " + message);
                done = true;
                lock.notifyAll();
            }
        }

        void canceled() {
            synchronized (lock) {
                if (error == null && !redirected) error = new IOException("canceled");
                done = true;
                lock.notifyAll();
            }
        }
    }

    // Everything that names an API 34 class lives here, so that older devices never load it.
    @TargetApi(34)
    private static final class Platform implements Engine {
        private static final Executor INLINE = Runnable::run; // the callbacks only hand a signal over
        private final HttpEngine engine;

        private Platform(HttpEngine engine) {
            this.engine = engine;
        }

        static Platform build(Context context) {
            // Deterministic first version: HTTP/2 over TLS, no QUIC, nothing cached, no storage, brotli as Chrome 119 asks.
            return new Platform(new HttpEngine.Builder(context)
                .setEnableHttp2(true)
                .setEnableQuic(false)
                .setEnableBrotli(true)
                .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISABLED, 0)
                .build());
        }

        @Override
        public String version() {
            return HttpEngine.getVersionString();
        }

        @Override
        public Call call(String method, String url, List<Map.Entry<String, String>> headers, byte[] body, Reply to) {
            UrlRequest.Builder b = engine.newUrlRequestBuilder(url, INLINE, new Cb(to))
                .setHttpMethod(method)
                .setCacheDisabled(true)
                .setDirectExecutorAllowed(true);
            for (Map.Entry<String, String> e : headers) b.addHeader(e.getKey(), e.getValue());
            if (body != null) b.setUploadDataProvider(new Upload(body), INLINE);
            UrlRequest r = b.build();
            return new Call() {
                @Override
                public void start() {
                    r.start();
                }

                @Override
                public void read(ByteBuffer into) {
                    r.read(into);
                }

                @Override
                public void cancel() {
                    r.cancel();
                }
            };
        }

        private record Cb(Reply to) implements UrlRequest.Callback {
            @Override
            public void onRedirectReceived(UrlRequest r, UrlResponseInfo info, String next) {
                to.redirect(info.getHttpStatusCode(), info.getHeaders().getAsList());
                r.cancel();
            }

            @Override
            public void onResponseStarted(UrlRequest r, UrlResponseInfo info) {
                to.started(info.getHttpStatusCode(), info.getHeaders().getAsList());
            }

            @Override
            public void onReadCompleted(UrlRequest r, UrlResponseInfo info, ByteBuffer b) {
                to.readCompleted();
            }

            @Override
            public void onSucceeded(UrlRequest r, UrlResponseInfo info) {
                to.succeeded();
            }

            @Override
            public void onFailed(UrlRequest r, UrlResponseInfo info, HttpException e) {
                to.failed(e.getMessage());
            }

            @Override
            public void onCanceled(UrlRequest r, UrlResponseInfo info) {
                to.canceled();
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
