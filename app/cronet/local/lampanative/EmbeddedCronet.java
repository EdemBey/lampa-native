package local.lampanative;

import android.content.Context;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.chromium.net.CronetEngine;
import org.chromium.net.CronetException;
import org.chromium.net.UploadDataProvider;
import org.chromium.net.UploadDataSink;
import org.chromium.net.UrlRequest;
import org.chromium.net.UrlResponseInfo;

/**
 * The Cronet the "cronet" APK carries (cronet-embedded 119, tools/cronet.sh), for Android 9 to 13, whose platform has
 * no HttpEngine: ChromeNet.Platform's twin on org.chromium.net. Built only into that APK (app/build.sh CRONET=1), and
 * found by ChromeNet by name.
 */
final class EmbeddedCronet implements ChromeNet.Engine {
    private static final Executor INLINE = Runnable::run; // the callbacks only hand a signal over
    private final CronetEngine engine;

    private EmbeddedCronet(CronetEngine engine) {
        this.engine = engine;
    }

    // Called by ChromeNet.available through reflection. The same settings as the platform's engine.
    static ChromeNet.Engine build(Context context) {
        CronetEngine engine = new CronetEngine.Builder(context)
            .enableHttp2(true)
            .enableQuic(false)
            .enableBrotli(true)
            .enableHttpCache(CronetEngine.Builder.HTTP_CACHE_DISABLED, 0)
            .build();
        // Cronet checks certificates against the system's roots, then these: below Android 7.1.1 Let's Encrypt's
        // (Alloha's API) is missing there, as it is for HttpsURLConnection (LegacyTls).
        byte[] isrg = LegacyTls.missingRoot();
        if (isrg != null) {
            try {
                org.chromium.net.X509Util.addTestRootCertificate(isrg);
            } catch (java.security.GeneralSecurityException e) { // the engine still serves the sites it can verify
                android.util.Log.w(Main.TAG, "cronet: ISRG root not added", e);
            }
        }
        return new EmbeddedCronet(engine);
    }

    @Override
    public String version() {
        return engine.getVersionString();
    }

    @Override
    public ChromeNet.Call call(String method, String url, List<Map.Entry<String, String>> headers, byte[] body, ChromeNet.Reply to) {
        UrlRequest.Builder b = engine.newUrlRequestBuilder(url, new Cb(to), INLINE)
            .setHttpMethod(method)
            .disableCache()
            .allowDirectExecutor();
        for (Map.Entry<String, String> e : headers) b.addHeader(e.getKey(), e.getValue());
        if (body != null) b.setUploadDataProvider(new Upload(body), INLINE);
        UrlRequest r = b.build();
        return new ChromeNet.Call() {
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

    private static final class Cb extends UrlRequest.Callback {
        private final ChromeNet.Reply to;

        Cb(ChromeNet.Reply to) {
            this.to = to;
        }

        @Override
        public void onRedirectReceived(UrlRequest r, UrlResponseInfo info, String next) {
            to.redirect(info.getHttpStatusCode(), info.getAllHeadersAsList());
            r.cancel();
        }

        @Override
        public void onResponseStarted(UrlRequest r, UrlResponseInfo info) {
            to.started(info.getHttpStatusCode(), info.getAllHeadersAsList());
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
        public void onFailed(UrlRequest r, UrlResponseInfo info, CronetException e) {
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
        public void read(UploadDataSink sink, ByteBuffer out) throws IOException {
            int n = Math.min(out.remaining(), data.length - at);
            out.put(data, at, n);
            at += n;
            sink.onReadSucceeded(false);
        }

        @Override
        public void rewind(UploadDataSink sink) throws IOException {
            at = 0;
            sink.onRewindSucceeded();
        }
    }
}
