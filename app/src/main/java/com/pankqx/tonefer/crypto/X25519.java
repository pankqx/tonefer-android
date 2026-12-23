package com.pankqx.tonefer.crypto;

import java.security.SecureRandom;

/**
 * X25519 key agreement (RFC 7748), following TweetNaCl's constant-time ladder. Two devices each
 * send a public key and both end up with the same secret, which never travels.
 * Tested against the RFC's vectors and against PyNaCl.
 */
public final class X25519 {
    private static final long[] A24 = {0xDB41, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
    private static final SecureRandom RANDOM = new SecureRandom();

    private X25519() {}

    public static byte[] newSecret() {
        byte[] k = new byte[32];
        RANDOM.nextBytes(k);
        return k;
    }

    public static byte[] publicKey(byte[] secret) {
        byte[] base = new byte[32];
        base[0] = 9;
        return scalarMult(secret, base);
    }

    public static byte[] scalarMult(byte[] secret, byte[] point) {
        byte[] z = secret.clone();
        z[31] = (byte) ((z[31] & 127) | 64);
        z[0] &= (byte) 248;
        long[] x = unpack(point);
        long[] a = new long[16], b = x.clone(), c = new long[16], d = new long[16], e = new long[16], f = new long[16];
        a[0] = 1;
        d[0] = 1;
        for (int i = 254; i >= 0; i--) {
            int r = (z[i >>> 3] >>> (i & 7)) & 1;
            swap(a, b, r);
            swap(c, d, r);
            add(e, a, c);
            sub(a, a, c);
            add(c, b, d);
            sub(b, b, d);
            mul(d, e, e);
            mul(f, a, a);
            mul(a, c, a);
            mul(c, b, e);
            add(e, a, c);
            sub(a, a, c);
            mul(b, a, a);
            sub(c, d, f);
            mul(a, c, A24);
            add(a, a, d);
            mul(c, c, a);
            mul(a, d, f);
            mul(d, b, x);
            mul(b, e, e);
            swap(a, b, r);
            swap(c, d, r);
        }
        mul(a, a, invert(c));
        return pack(a);
    }

    private static void add(long[] o, long[] a, long[] b) { for (int i = 0; i < 16; i++) o[i] = a[i] + b[i]; }

    private static void sub(long[] o, long[] a, long[] b) { for (int i = 0; i < 16; i++) o[i] = a[i] - b[i]; }

    private static void mul(long[] o, long[] a, long[] b) {
        long[] t = new long[31];
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) t[i + j] += a[i] * b[j];
        for (int i = 0; i < 15; i++) t[i] += 38 * t[i + 16];
        System.arraycopy(t, 0, o, 0, 16);
        carry(o);
        carry(o);
    }

    private static void carry(long[] o) {
        for (int i = 0; i < 16; i++) {
            o[i] += 1L << 16;
            long c = o[i] >> 16;
            if (i < 15) o[i + 1] += c - 1;
            else o[0] += 38 * (c - 1);
            o[i] -= c << 16;
        }
    }

    /** Swaps p and q when b is 1, without branching on the secret bit. */
    private static void swap(long[] p, long[] q, int b) {
        long mask = -(long) b;
        for (int i = 0; i < 16; i++) {
            long t = mask & (p[i] ^ q[i]);
            p[i] ^= t;
            q[i] ^= t;
        }
    }

    private static long[] invert(long[] in) {
        long[] c = in.clone();
        for (int a = 253; a >= 0; a--) {
            mul(c, c, c);
            if (a != 2 && a != 4) mul(c, c, in);
        }
        return c;
    }

    private static long[] unpack(byte[] n) {
        long[] o = new long[16];
        for (int i = 0; i < 16; i++) o[i] = (n[2 * i] & 0xffL) + ((n[2 * i + 1] & 0xffL) << 8);
        o[15] &= 0x7fff;
        return o;
    }

    private static byte[] pack(long[] n) {
        long[] t = n.clone(), m = new long[16];
        carry(t);
        carry(t);
        carry(t);
        for (int j = 0; j < 2; j++) {
            m[0] = t[0] - 0xffed;
            for (int i = 1; i < 15; i++) {
                m[i] = t[i] - 0xffff - ((m[i - 1] >> 16) & 1);
                m[i - 1] &= 0xffff;
            }
            m[15] = t[15] - 0x7fff - ((m[14] >> 16) & 1);
            int b = (int) ((m[15] >> 16) & 1);
            m[14] &= 0xffff;
            swap(t, m, 1 - b);
        }
        byte[] o = new byte[32];
        for (int i = 0; i < 16; i++) {
            o[2 * i] = (byte) t[i];
            o[2 * i + 1] = (byte) (t[i] >> 8);
        }
        return o;
    }
}
