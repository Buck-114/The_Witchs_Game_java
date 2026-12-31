package witch.modes.classic;

import java.util.List;

import witch.modes.common.*;

//====================普通魔女====================

public final class PlainWitch implements ClassicWitch {
    private final Rng gate;

    private final double rate;

    private int swaps;

    //概率只控制失配后的秘密交换
    public PlainWitch(Rng root, double rate) {
        if (!(rate >= 0 && rate <= 1)) {
            throw new IllegalArgumentException("交换概率非法");
        }

        gate = root.fork("gate");

        this.rate = rate;
    }

    //展示原位置
    @Override
    public int chooseSource(
            State board,
            int target,
            List<Integer> sources,
            int first
    ) {
        return target;
    }

    //成功配对和零概率均不推进随机源
    @Override
    public boolean swapAfterMiss() {
        if (rate == 0 || gate.random() >= rate) {
            return false;
        }

        swaps++;

        return true;
    }

    //返回实际秘密交换次数
    public int swaps() {
        return swaps;
    }
}