package witch.modes.common;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

//====================随机源分支兼容====================

//按 RFC 7693 实现原版使用的无密钥 BLAKE2s-256
final class Blake2s {
    private static final int[] IV = {
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
        0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19
    };

    private static final int[][] SIGMA = {
        {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15},
        {14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3},
        {11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4},
        {7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8},
        {9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13},
        {2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9},
        {12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11},
        {13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10},
        {6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5},
        {10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0}
    };

    //使用 Java 的 32 位整数回绕和循环右移
    private static void mix(
            int[] v,
            int a,
            int b,
            int c,
            int d,
            int x,
            int y
    ) {
        v[a] += v[b]+x;
        v[d] = Integer.rotateRight(v[d]^v[a], 16);

        v[c] += v[d];
        v[b] = Integer.rotateRight(v[b]^v[c], 12);

        v[a] += v[b]+y;
        v[d] = Integer.rotateRight(v[d]^v[a], 8);

        v[c] += v[d];
        v[b] = Integer.rotateRight(v[b]^v[c], 7);
    }

    //逐块处理，整块结尾和空输入同样需要末块标记
    static byte[] digest(byte[] input) {
        int[] h = IV.clone();
        h[0] ^= 0x01010020;

        int offset = 0;

        do {
            int length = Math.min(64, input.length-offset);

            ByteBuffer block = ByteBuffer.allocate(64)
                    .order(ByteOrder.LITTLE_ENDIAN);

            block.put(input, offset, length).rewind();

            int[] m = new int[16];
            block.asIntBuffer().get(m);

            offset += length;

            //初始化本块的计数器和结束标记
            int[] v = new int[16];

            System.arraycopy(h, 0, v, 0, 8);
            System.arraycopy(IV, 0, v, 8, 8);

            v[12] ^= offset;

            if (offset == input.length) {
                v[14] = ~v[14];
            }

            for (int[] s : SIGMA) {
                mix(v, 0, 4, 8, 12, m[s[0]], m[s[1]]);
                mix(v, 1, 5, 9, 13, m[s[2]], m[s[3]]);
                mix(v, 2, 6, 10, 14, m[s[4]], m[s[5]]);
                mix(v, 3, 7, 11, 15, m[s[6]], m[s[7]]);
                mix(v, 0, 5, 10, 15, m[s[8]], m[s[9]]);
                mix(v, 1, 6, 11, 12, m[s[10]], m[s[11]]);
                mix(v, 2, 7, 8, 13, m[s[12]], m[s[13]]);
                mix(v, 3, 4, 9, 14, m[s[14]], m[s[15]]);
            }

            for (int i = 0; i < 8; i++) {
                h[i] ^= v[i]^v[i+8];
            }

        } while (offset < input.length);

        //按小端序输出原始的 32 字节摘要
        ByteBuffer result = ByteBuffer.allocate(32)
                .order(ByteOrder.LITTLE_ENDIAN);

        result.asIntBuffer().put(h);

        return result.array();
    }
}