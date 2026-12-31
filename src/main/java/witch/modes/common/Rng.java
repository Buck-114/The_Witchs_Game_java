package witch.modes.common;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;

//====================独立随机源====================

public final class Rng {
    private static final int MOD = 2147483647;
    private static final int MUL = 48271;

    private final BigInteger seed;
    private int state;

    //未指定种子时生成无符号的64位种子
    public Rng() {
        this(new BigInteger(64, new SecureRandom()));
    }

    //方便本地指定常用种子
    public Rng(long seed) {
        this(BigInteger.valueOf(seed));
    }

    //保留原始整数种子，兼容负数和超过long范围的分支种子
    public Rng(BigInteger seed) {
        this.seed = seed;

        state = seed.subtract(BigInteger.ONE)
                .mod(BigInteger.valueOf(MOD-1))
                .intValue()+1;
    }

    //供本地创建对局和重放使用
    public BigInteger seed() {
        return seed;
    }

    //按原始种子和名称派生分支，不推进父序列
    public Rng fork(String name) {
        byte[] data = (seed+":"+name)
                .getBytes(StandardCharsets.UTF_8);

        return new Rng(
                new BigInteger(1, Blake2s.digest(data))
        );
    }

    //使用长整型中间值避免乘法溢出
    public int next() {
        state = (int)((long)state*MUL%MOD);
        return state;
    }

    //返回左闭右开的单位区间随机数
    public double random() {
        return (next()-1)/(double)(MOD-1);
    }

    //舍弃不能整分的尾段，保留原版随机调用次数
    public int range(int n) {
        if (n <= 0 || n >= MOD) {
            throw new IllegalArgumentException("随机范围非法");
        }

        int limit = (MOD-1)/n*n;
        int value;

        do {
            value = next()-1;
        } while (value >= limit);

        return value%n;
    }

    //按原始顺序选择一项
    public <T> T choice(List<T> values) {
        return values.get(range(values.size()));
    }

    //从后向前原地洗牌，输入数组不含占位元素
    public void shuffle(int[] values) {
        for (int end = values.length-1; end > 0; end--) {
            int i = range(end+1);

            int temp = values[i];
            values[i] = values[end];
            values[end] = temp;
        }
    }
}