package com.ren0x.freelumenos;

import android.graphics.Bitmap;
import android.graphics.Color;
import java.nio.charset.StandardCharsets;

/**
 * Generador de códigos QR mínimo (modo byte, corrección M, versiones 1 a 10: hasta 213 bytes,
 * de sobra para una URL). Sigue la norma ISO/IEC 18004 como la implementación de referencia de
 * Project Nayuki (MIT). Sin librerías: FreeLumenOS no usa AndroidX ni dependencias.
 */
final class Qr {
    // Corrección M, versiones 1..10
    private static final int[] ECC_PER_BLOCK = {-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26};
    private static final int[] BLOCKS = {-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};

    final int size;
    private final boolean[][] modules, function;

    private Qr(int version) {
        size = version * 4 + 17;
        modules = new boolean[size][size];
        function = new boolean[size][size];
    }

    /** QR de un texto (UTF-8). */
    static Qr encode(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int version = 1;
        for (; version <= 10; version++) {
            int ccBits = version <= 9 ? 8 : 16;
            if (4 + ccBits + data.length * 8 <= dataCodewords(version) * 8) break;
        }
        if (version > 10) throw new IllegalArgumentException("text too long for QR");
        int cap = dataCodewords(version) * 8;
        BitBuf bb = new BitBuf();
        bb.add(4, 4);                                  // modo byte
        bb.add(data.length, version <= 9 ? 8 : 16);
        for (byte b : data) bb.add(b & 0xFF, 8);
        bb.add(0, Math.min(4, cap - bb.len));          // terminador
        bb.add(0, (8 - bb.len % 8) % 8);
        for (int pad = 0xEC; bb.len < cap; pad ^= 0xEC ^ 0x11) bb.add(pad, 8);
        byte[] codewords = new byte[bb.len / 8];
        for (int i = 0; i < bb.len; i++) if (bb.get(i)) codewords[i >>> 3] |= (byte) (1 << (7 - (i & 7)));

        Qr q = new Qr(version);
        q.drawFunctionPatterns(version);
        q.drawCodewords(addEcc(codewords, version));
        int best = 0;
        long bestPenalty = Long.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            q.applyMask(m);
            q.drawFormat(m);
            long p = q.penalty();
            if (p < bestPenalty) { bestPenalty = p; best = m; }
            q.applyMask(m);   // deshacer (XOR)
        }
        q.applyMask(best);
        q.drawFormat(best);
        return q;
    }

    boolean get(int x, int y) {
        return x >= 0 && y >= 0 && x < size && y < size && modules[y][x];
    }

    /** Negro sobre blanco con el margen de 4 módulos que pide la norma. */
    Bitmap bitmap(int px) {
        int total = size + 8, scale = Math.max(1, px / total), off = (px - total * scale) / 2 + 4 * scale;
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        int[] row = new int[px];
        for (int y = 0; y < px; y++) {
            int my = Math.floorDiv(y - off, scale);
            for (int x = 0; x < px; x++) row[x] = get(Math.floorDiv(x - off, scale), my) ? Color.BLACK : Color.WHITE;
            b.setPixels(row, 0, px, 0, y, px, 1);
        }
        return b;
    }

    // ------------------------------------------------------------------ dibujo

    private void set(int x, int y, boolean dark) {
        modules[y][x] = dark;
        function[y][x] = true;
    }

    private void drawFunctionPatterns(int version) {
        for (int i = 0; i < size; i++) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0); }
        finder(3, 3); finder(size - 4, 3); finder(3, size - 4);
        int[] al = alignment(version);
        for (int i = 0; i < al.length; i++)
            for (int j = 0; j < al.length; j++)
                if (!(i == 0 && j == 0 || i == 0 && j == al.length - 1 || i == al.length - 1 && j == 0))
                    for (int dy = -2; dy <= 2; dy++)
                        for (int dx = -2; dx <= 2; dx++) set(al[i] + dx, al[j] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
        drawFormat(0);   // reserva su sitio; se redibuja con la máscara buena
        if (version >= 7) {
            int rem = version;
            for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
            int bits = version << 12 | rem;
            for (int i = 0; i < 18; i++) {
                boolean bit = ((bits >>> i) & 1) != 0;
                int a = size - 11 + i % 3, b = i / 3;
                set(a, b, bit);
                set(b, a, bit);
            }
        }
    }

    private void finder(int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++)
            for (int dx = -4; dx <= 4; dx++) {
                int x = cx + dx, y = cy + dy, d = Math.max(Math.abs(dx), Math.abs(dy));
                if (x >= 0 && x < size && y >= 0 && y < size) set(x, y, d != 2 && d != 4);
            }
    }

    private static int[] alignment(int version) {
        if (version == 1) return new int[0];
        int n = version / 7 + 2, size = version * 4 + 17;
        int step = (version * 4 + n * 2 + 1) / (n * 2 - 2) * 2;
        int[] r = new int[n];
        r[0] = 6;
        for (int i = n - 1, pos = size - 7; i >= 1; i--, pos -= step) r[i] = pos;
        return r;
    }

    private void drawFormat(int mask) {
        int data = 0 << 3 | mask;   // corrección M = 00
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(8, i, bit(bits, i));
        set(8, 7, bit(bits, 6));
        set(8, 8, bit(bits, 7));
        set(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(8, size - 15 + i, bit(bits, i));
        set(8, size - 8, true);
    }

    private static boolean bit(int x, int i) {
        return ((x >>> i) & 1) != 0;
    }

    private void drawCodewords(byte[] data) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < size; vert++)
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    boolean upward = ((right + 1) & 2) == 0;
                    int y = upward ? size - 1 - vert : vert;
                    if (!function[y][x] && i < data.length * 8) {
                        modules[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
        }
    }

    private void applyMask(int m) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                if (function[y][x]) continue;
                boolean inv;
                switch (m) {
                    case 0: inv = (x + y) % 2 == 0; break;
                    case 1: inv = y % 2 == 0; break;
                    case 2: inv = x % 3 == 0; break;
                    case 3: inv = (x + y) % 3 == 0; break;
                    case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                    case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                }
                if (inv) modules[y][x] = !modules[y][x];
            }
    }

    /** Penalización de la norma (reglas 1, 2 y 4): la máscara con menos se lee mejor. */
    private long penalty() {
        long p = 0;
        for (int y = 0; y < size; y++) {
            int run = 1;
            for (int x = 1; x < size; x++) {
                if (modules[y][x] == modules[y][x - 1]) { run++; if (run == 5) p += 3; else if (run > 5) p++; }
                else run = 1;
            }
        }
        for (int x = 0; x < size; x++) {
            int run = 1;
            for (int y = 1; y < size; y++) {
                if (modules[y][x] == modules[y - 1][x]) { run++; if (run == 5) p += 3; else if (run > 5) p++; }
                else run = 1;
            }
        }
        int dark = 0;
        for (int y = 0; y < size - 1; y++)
            for (int x = 0; x < size - 1; x++) {
                boolean c = modules[y][x];
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) p += 3;
            }
        for (boolean[] r : modules) for (boolean c : r) if (c) dark++;
        int total = size * size;
        int k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1;
        return p + Math.max(0, k) * 10L;
    }

    // ------------------------------------------------------------------ datos y corrección

    private static int rawModules(int v) {
        int r = (16 * v + 128) * v + 64;
        if (v >= 2) {
            int n = v / 7 + 2;
            r -= (25 * n - 10) * n - 55;
            if (v >= 7) r -= 36;
        }
        return r;
    }

    private static int dataCodewords(int v) {
        return rawModules(v) / 8 - ECC_PER_BLOCK[v] * BLOCKS[v];
    }

    private static byte[] addEcc(byte[] data, int v) {
        int blocks = BLOCKS[v], eccLen = ECC_PER_BLOCK[v], raw = rawModules(v) / 8;
        int shortBlocks = blocks - raw % blocks, shortLen = raw / blocks;
        byte[][] bl = new byte[blocks][];
        byte[] div = rsDivisor(eccLen);
        for (int i = 0, k = 0; i < blocks; i++) {
            int datLen = shortLen - eccLen + (i < shortBlocks ? 0 : 1);
            byte[] dat = java.util.Arrays.copyOfRange(data, k, k + datLen);
            k += datLen;
            byte[] block = java.util.Arrays.copyOf(dat, shortLen + 1);
            byte[] ecc = rsRemainder(dat, div);
            System.arraycopy(ecc, 0, block, block.length - eccLen, eccLen);
            bl[i] = block;
        }
        byte[] out = new byte[raw];
        int n = 0;
        for (int i = 0; i < bl[0].length; i++)
            for (int j = 0; j < blocks; j++)
                if (i != shortLen - eccLen || j >= shortBlocks) out[n++] = bl[j][i];
        return out;
    }

    private static byte[] rsDivisor(int degree) {
        byte[] r = new byte[degree];
        r[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < r.length; j++) {
                r[j] = (byte) mul(r[j] & 0xFF, root);
                if (j + 1 < r.length) r[j] ^= r[j + 1];
            }
            root = mul(root, 0x02);
        }
        return r;
    }

    private static byte[] rsRemainder(byte[] data, byte[] div) {
        byte[] r = new byte[div.length];
        for (byte b : data) {
            int factor = (b ^ r[0]) & 0xFF;
            System.arraycopy(r, 1, r, 0, r.length - 1);
            r[r.length - 1] = 0;
            for (int i = 0; i < r.length; i++) r[i] ^= (byte) mul(div[i] & 0xFF, factor);
        }
        return r;
    }

    private static int mul(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xFF;
    }

    private static final class BitBuf {
        private final java.util.BitSet bits = new java.util.BitSet();
        int len;

        void add(int val, int n) {
            for (int i = n - 1; i >= 0; i--) bits.set(len++, ((val >>> i) & 1) != 0);
        }

        boolean get(int i) {
            return bits.get(i);
        }
    }

    private Qr() { this(1); }
}
