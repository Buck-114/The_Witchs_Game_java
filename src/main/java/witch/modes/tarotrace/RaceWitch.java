package witch.modes.tarotrace;

import witch.modes.common.*;

import static witch.modes.tarotrace.RaceConfig.*;

//====================魔女疲倦周期====================

final class RaceWitch {
    final State board;

    private final int initial;

    private final Rng swap;
    private final Rng reveal;

    int fatigue;
    int cycle;
    int rest;

    //洗牌、交换和启示各用独立的随机源
    RaceWitch(RaceConfig config, Rng root) {
        board = new State(
                config.pairs(),
                root.fork("deck")
        );

        initial = config.initial();

        swap = root.fork("swap");
        reveal = root.fork("revelation");
    }

    //====================魔女状态====================

    //永久疲倦时上限固定为零
    int limit() {
        return Math.max(0, initial-cycle/INTERVAL);
    }

    //临时和永久疲倦都禁止秘密交换
    boolean tired() {
        return rest > 0 || limit() == 0;
    }

    //结束当前周期
    private void reset() {
        cycle++;
        fatigue = rest = 0;
    }

    //====================回合结算====================

    //返回是否发动启示，探索状态取自本回合开始时
    boolean finish(
            int a,
            int b,
            boolean matched,
            boolean explored
    ) {
        board.finish(a, b, matched, !tired());

        //永久疲倦期间每回合触发启示
        if (limit() == 0) {
            return true;
        }

        //配对成功结束当前周期
        if (matched) {
            reset();
            return false;
        }

        //临时疲倦期间仅消耗休息回合
        if (rest > 0) {
            if (--rest == 0) {
                reset();
            }

            return false;
        }

        //亢奋失配先交换
        if (swap.random() < SWAP_RATE) {
            board.swap(a, b);
        }

        //探索未知位置不增加疲倦
        if (explored) {
            return false;
        }

        if (++fatigue == limit()) {
            rest = DURATION;
        }

        return fatigue == limit()/2+limit()%2;
    }

    //仅从不确定位置选择，空牌池不推进随机源
    State.Card reveal() {
        var cells = board.uncertain();

        return cells.isEmpty()
                ? null
                : board.show(reveal.choice(cells));
    }
}