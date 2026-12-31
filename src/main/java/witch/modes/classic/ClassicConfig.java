package witch.modes.classic;

import java.util.Objects;

import witch.modes.common.Rng;
import witch.modes.classic.ClassicGame.Mode;
import witch.modes.classic.Forget.Rule;

//====================经典难度====================

public enum ClassicConfig {
    CASUAL(
            "休闲",
            new Rule(2, 0, 0, 0),
            new Rule(2, 0, 0, 0),
            false,
            0
    ),

    EASY(
            "简单",
            new Rule(2, 0, 1, 0.5),
            new Rule(2, 1, 1, 0),
            false,
            0.5
    ),

    NORMAL(
            "普通",
            new Rule(2, 0, 1, 0),
            new Rule(4, 1, 1, 0),
            true,
            0.5
    ),

    HARD(
            "困难",
            new Rule(4, 0, 0, 0),
            null,
            true,
            0.2
    ),

    HELL(
            "地狱",
            null,
            null,
            true,
            0
    );

    public final String label;

    private final Rule single;
    private final Rule full;

    private final boolean greedy;
    private final double rate;

    //空记忆规则代表完整记忆
    ClassicConfig(
            String label,
            Rule single,
            Rule full,
            boolean greedy,
            double rate
    ) {
        this.label = label;
        this.single = single;
        this.full = full;
        this.greedy = greedy;
        this.rate = rate;
    }

    //配置等级从一开始，界面下标使用枚举顺序
    public static ClassicConfig rank(int level) {
        if (level < 1 || level > values().length) {
            throw new IllegalArgumentException("难度应为1至5");
        }

        return values()[level-1];
    }

    //每局新建玩家，图贪心只用于完全配对的地狱难度
    public BotPlayer player(Mode mode, Rng root) {
        Objects.requireNonNull(mode);

        if (mode == Mode.FULL && this == HELL) {
            return new GraphPlayer(root);
        }

        return new CasePlayer(
                root,
                mode == Mode.SINGLE ? single : full
        );
    }

    //普通魔女使用失配交换概率，贪心魔女使用随机响应概率
    public ClassicWitch witch(Mode mode, Rng root) {
        return greedy
                ? new GreedyWitch(mode, root, rate)
                : new PlainWitch(root, rate);
    }
}