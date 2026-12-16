package local.lampanative;

import java.nio.charset.StandardCharsets;

/**
 * A QR code encoder for the sign-in screens: byte mode, error correction M, versions 1-6 (up to 106 bytes), the mask
 * of the lowest penalty (ISO 18004 8.8). No android.* here: tested on the Mac (QrTest). Lampa's own QR is
 * qrcode-generator (byte mode, level H); M reads as well from a TV across a room and fits a longer link in a smaller grid.
 */
final class Qr {
    private Qr() {}

    // Versions 1-6 at level M: data codewords per block, blocks, error-correction codewords per block (ISO 18004 table 9)
    private static final int[] DATA = {16, 28, 44, 32, 43, 27}, BLOCKS = {1, 1, 1, 2, 2, 4}, EC = {10, 16, 26, 18, 24, 16};
    private static final int[][] ALIGN = {{}, {6, 18}, {6, 22}, {6, 26}, {6, 30}, {6, 34}};

    static final int MAX_BYTES = 106; // version 6: 4 blocks of 27 data codewords, less 12 bits of header

    /** The modules of text (UTF-8), true = dark, no quiet zone. Throws IllegalArgumentException past MAX_BYTES. */
    static boolean[][] encode(String text) {
        return encode(text, -1);
    }

    /** The same with mask 0-7 forced (the test's way to compare with a reference), -1 for the lowest penalty. */
    static boolean[][] encode(String text, int forced) {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        int v = 0;
        while (v < 6 && DATA[v] * BLOCKS[v] * 8 < 12 + 8 * b.length) v++;
        if (v == 6) throw new IllegalArgumentException("QR: " + b.length + " bytes is more than version 6 holds");
        int total = DATA[v] * BLOCKS[v];
        int[] bits = new int[total * 8 + 8];
        int n = 0;
        n = put(bits, n, 4, 4); // byte mode
        n = put(bits, n, b.length, 8);
        for (byte x : b) n = put(bits, n, x & 0xff, 8);
        n = Math.min(n + 4, total * 8); // the terminator
        n = (n + 7) & ~7;
        for (int pad = 0xEC; n < total * 8; pad ^= 0xEC ^ 0x11) n = put(bits, n, pad, 8);
        byte[] data = new byte[total];
        for (int i = 0; i < total * 8; i++) data[i >> 3] |= (byte) (bits[i] << (7 - (i & 7)));
        return draw(v + 1, interleave(v, data), forced);
    }

    private static int put(int[] bits, int n, int value, int len) {
        for (int i = len - 1; i >= 0; i--) bits[n++] = (value >>> i) & 1;
        return n;
    }

    private static byte[] interleave(int v, byte[] data) {
        int nb = BLOCKS[v], dl = DATA[v], el = EC[v];
        byte[][] ec = new byte[nb][];
        for (int i = 0; i < nb; i++) ec[i] = rs(java.util.Arrays.copyOfRange(data, i * dl, (i + 1) * dl), el);
        byte[] out = new byte[nb * (dl + el)];
        int k = 0;
        for (int i = 0; i < dl; i++) for (int j = 0; j < nb; j++) out[k++] = data[j * dl + i];
        for (int i = 0; i < el; i++) for (int j = 0; j < nb; j++) out[k++] = ec[j][i];
        return out;
    }

    // Reed-Solomon over GF(256), polynomial 0x11D: the remainder of data * x^n by the generator (x - a^0)...(x - a^(n-1))
    private static byte[] rs(byte[] data, int n) {
        int[] gen = new int[n];
        gen[n - 1] = 1;
        for (int i = 0, root = 1; i < n; i++, root = mul(root, 2)) {
            for (int j = 0; j < n; j++) {
                gen[j] = mul(gen[j], root);
                if (j + 1 < n) gen[j] ^= gen[j + 1];
            }
        }
        byte[] rem = new byte[n];
        for (byte d : data) {
            int f = (d ^ rem[0]) & 0xff;
            System.arraycopy(rem, 1, rem, 0, n - 1);
            rem[n - 1] = 0;
            for (int j = 0; j < n; j++) rem[j] ^= (byte) mul(gen[j], f);
        }
        return rem;
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static boolean[][] draw(int version, byte[] cw, int forced) {
        int size = version * 4 + 17;
        boolean[][] m = new boolean[size][size], fn = new boolean[size][size];
        for (int i = 0; i < size; i++) { // timing
            set(m, fn, 6, i, i % 2 == 0);
            set(m, fn, i, 6, i % 2 == 0);
        }
        finder(m, fn, 3, 3);
        finder(m, fn, size - 4, 3);
        finder(m, fn, 3, size - 4);
        int[] p = ALIGN[version - 1];
        for (int a = 0; a < p.length; a++) {
            for (int c = 0; c < p.length; c++) {
                if ((a == 0 && c == 0) || (a == 0 && c == p.length - 1) || (a == p.length - 1 && c == 0)) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dx = -2; dx <= 2; dx++) set(m, fn, p[a] + dx, p[c] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
                }
            }
        }
        format(m, fn, 0); // reserve the format areas
        set(m, fn, 8, size - 8, true); // the dark module
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) { // the codewords, in two-column strips up and down
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j, y = ((right + 1) & 2) == 0 ? size - 1 - vert : vert;
                    if (!fn[y][x] && i < cw.length * 8) {
                        m[y][x] = ((cw[i >> 3] >>> (7 - (i & 7))) & 1) != 0;
                        i++;
                    }
                }
            }
        }
        boolean[][] best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int mask = Math.max(forced, 0); mask < (forced < 0 ? 8 : forced + 1); mask++) {
            boolean[][] t = new boolean[size][];
            for (int y = 0; y < size; y++) t[y] = m[y].clone();
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) if (!fn[y][x] && masked(mask, x, y)) t[y][x] ^= true;
            }
            format(t, fn, mask);
            int s = penalty(t);
            if (s < bestScore) {
                bestScore = s;
                best = t;
            }
        }
        return best;
    }

    private static boolean masked(int mask, int x, int y) {
        return switch (mask) {
            case 0 -> (x + y) % 2 == 0;
            case 1 -> y % 2 == 0;
            case 2 -> x % 3 == 0;
            case 3 -> (x + y) % 3 == 0;
            case 4 -> (x / 3 + y / 2) % 2 == 0;
            case 5 -> x * y % 2 + x * y % 3 == 0;
            case 6 -> (x * y % 2 + x * y % 3) % 2 == 0;
            default -> ((x + y) % 2 + x * y % 3) % 2 == 0;
        };
    }

    private static void set(boolean[][] m, boolean[][] fn, int x, int y, boolean dark) {
        m[y][x] = dark;
        fn[y][x] = true;
    }

    private static void finder(boolean[][] m, boolean[][] fn, int cx, int cy) {
        int size = m.length;
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int x = cx + dx, y = cy + dy, d = Math.max(Math.abs(dx), Math.abs(dy));
                if (x >= 0 && x < size && y >= 0 && y < size) set(m, fn, x, y, d != 2 && d != 4);
            }
        }
    }

    // Level M (bits 00) and the mask, BCH(15,5) with 0x537, xor 0x5412, written twice (ISO 18004 8.9)
    private static void format(boolean[][] m, boolean[][] fn, int mask) {
        int size = m.length, d = mask, r = d;
        for (int i = 0; i < 10; i++) r = (r << 1) ^ ((r >>> 9) * 0x537);
        int bits = ((d << 10) | r) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(m, fn, 8, i, bit(bits, i));
        set(m, fn, 8, 7, bit(bits, 6));
        set(m, fn, 8, 8, bit(bits, 7));
        set(m, fn, 7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(m, fn, 14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(m, fn, size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(m, fn, 8, size - 15 + i, bit(bits, i));
    }

    private static boolean bit(int x, int i) {
        return ((x >>> i) & 1) != 0;
    }

    // The four rules of ISO 18004 8.8.2: runs of five or more, 2x2 blocks, finder-like 1:1:3:1:1, dark share
    static int penalty(boolean[][] m) {
        int n = m.length, score = 0, dark = 0;
        for (int pass = 0; pass < 2; pass++) {
            for (int a = 0; a < n; a++) {
                int run = 0;
                int pattern = 0;
                boolean last = false;
                for (int b = 0; b < n; b++) {
                    boolean c = pass == 0 ? m[a][b] : m[b][a];
                    if (b > 0 && c == last) {
                        run++;
                        if (run == 5) score += 3;
                        else if (run > 5) score++;
                    } else run = 1;
                    last = c;
                    pattern = ((pattern << 1) | (c ? 1 : 0)) & 0x7ff;
                    if (b >= 10 && (pattern == 0x5D0 || pattern == 0x05D)) score += 40; // 1011101 with four light on a side
                }
            }
        }
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (m[y][x]) dark++;
                if (x + 1 < n && y + 1 < n && m[y][x] == m[y][x + 1] && m[y][x] == m[y + 1][x] && m[y][x] == m[y + 1][x + 1]) score += 3;
            }
        }
        int k = (Math.abs(dark * 20 - n * n * 10) + n * n - 1) / (n * n) - 1;
        return score + k * 10;
    }
}
