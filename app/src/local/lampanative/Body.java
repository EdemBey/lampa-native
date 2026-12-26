package local.lampanative;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/** A response body read whole (InputStream.readAllBytes is API 33). No android.*: tested on the Mac (BodyTest). */
final class Body {
    private Body() {}

    // Into one buffer the size the server said (the cache knows it): handed back as is, no copy on the ~5 MB heap.
    // Unknown (-1), wrong or over 4 MB (ours are ≤ ~300 KB): the buffer doubles, as ByteArrayOutputStream would.
    static final int MAX = 8 << 20; // a page or an image, never video: more is a wrong answer, not an OOM

    static byte[] read(InputStream in, int size) throws IOException {
        return read(in, size > MAX ? -1 : size, MAX); // a size said over the cap is no size: the body is read to the cap and refused there
    }

    // max: a cap of its own, for what comes from someone else's list; what is said to be larger is refused before it is read.
    static byte[] read(InputStream in, int size, int max) throws IOException {
        if (size > max) throw new IOException("body too large");
        byte[] b = new byte[Math.min(max, size > 0 && size <= 4 << 20 ? size : 16384)];
        int n = 0;
        while (true) {
            if (n == b.length) {
                int next = in.read();
                if (next < 0) return b;
                if (b.length >= max) throw new IOException("body too large");
                b = Arrays.copyOf(b, (int) Math.min((long) b.length * 2, max));
                b[n++] = (byte) next;
            }
            int r = in.read(b, n, b.length - n);
            if (r < 0) return n == b.length ? b : Arrays.copyOf(b, n);
            n += r;
        }
    }

    // InputStream.transferTo is API 33 too.
    static void copy(InputStream in, java.io.OutputStream out) throws IOException {
        byte[] b = new byte[16384];
        for (int r; (r = in.read(b)) >= 0; ) out.write(b, 0, r);
    }

    // readNBytes(n) is API 33: up to n bytes, fewer only at the end of the stream.
    static byte[] first(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int got = 0;
        for (int r; got < n && (r = in.read(b, got, n - got)) >= 0; ) got += r;
        return got == n ? b : Arrays.copyOf(b, got);
    }

    static void drain(InputStream in) throws IOException {
        byte[] b = new byte[8192];
        while (in.read(b) >= 0) { /* discard */ }
    }
}
