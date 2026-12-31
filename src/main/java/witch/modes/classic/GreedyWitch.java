package witch.modes.classic;

import java.util.*;

import witch.modes.common.*;
import witch.modes.classic.algorithms.Greedy;

//====================贪心魔女====================

public final class GreedyWitch implements ClassicWitch {
    private final Rng gate;
    private final Rng action;

    private final ClassicGame.Mode mode;

    private final double rate;

    private int decisions;
    private int blunders;

    //随机失误判定和来源抽取使用独立分支
    public GreedyWitch(
            ClassicGame.Mode mode,
            Rng root,
            double rate
    ) {
        if (!(rate >= 0 && rate <= 1)) {
            throw new IllegalArgumentException("随机响应概率非法");
        }

        this.mode = Objects.requireNonNull(mode);
        this.rate = rate;

        gate = root.fork("gate");
        action = root.fork("action");
    }

    //避免用单次配对规则响应完全配对
    @Override
    public boolean supports(ClassicGame.Mode goal) {
        return goal == mode;
    }

    //唯一来源跳过决策，其余按目标使用通用响应
    @Override
    public int chooseSource(
            State board,
            int target,
            List<Integer> sources,
            int first
    ) {
        if (sources.size() == 1) {
            return sources.getFirst();
        }

        decisions++;

        //按概率进入随机响应分支
        if (rate > 0 && gate.random() < rate) {
            blunders++;

            return action.choice(sources);
        }

        //根据当前对局目标执行贪心响应
        return Greedy.source(
                board,
                target,
                sources,
                first,
                mode == ClassicGame.Mode.SINGLE
        );
    }

    //多来源决策次数
    public int decisions() {
        return decisions;
    }

    //进入随机响应分支的次数
    public int blunders() {
        return blunders;
    }
}