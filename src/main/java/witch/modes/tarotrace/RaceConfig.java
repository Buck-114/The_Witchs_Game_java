package witch.modes.tarotrace;

import java.util.List;

//====================竞速参数====================

public record RaceConfig(int pairs, int goal, int first, int destinyCount, int destinyScore, int initial) {
    public static final int INTERVAL = 2, DURATION = 4, DEFAULT_N = 18;
    public static final double SWAP_RATE = 0.5;

    //牌对数、目标分数、魔女初始上限
    public static final List<RaceConfig> DEFAULTS = List.of(
            new RaceConfig(8, 2, 1),
            new RaceConfig(9, 2, 1),
            new RaceConfig(12, 2, 1),
            new RaceConfig(15, 4, 2),
            new RaceConfig(18, 5, 3),
            new RaceConfig(20, 6, 4),
            new RaceConfig(22, 7, 5));

    public static final List<Integer> SIZES = DEFAULTS.stream().map(RaceConfig::pairs).toList();

    //先手 -1 表示使用独立随机源抽取
    public RaceConfig {
        if (pairs < 1 || goal < 1 || goal > pairs || first < -1 || first > 1
                || destinyCount < 0 || destinyCount > pairs || destinyScore < 1 || initial < 0) {
            throw new IllegalArgumentException("竞速参数非法");
        }
    }

    //两分及以下不默认启用一对就能获胜的命运牌
    public static int defaultDestiny(int goal) {
        return goal > 2 ? 1 : 0;
    }

    private RaceConfig(int n, int g, int m) {
        this(n, g, 0, defaultDestiny(g), 2, m);
    }

    //保留单参数入口，非菜单牌数沿用原来的调试配置
    public RaceConfig(int n) {
        this(preset(n));
    }

    private RaceConfig(RaceConfig c) {
        this(c.pairs, c.goal, c.first, c.destinyCount, c.destinyScore, c.initial);
    }

    public static RaceConfig preset(int n) {
        int i = SIZES.indexOf(n);
        return i < 0 ? new RaceConfig(n, Math.max(1, n/2), 8) : DEFAULTS.get(i);
    }

    //联赛只更改先手
    public RaceConfig withFirst(int seat) {
        return new RaceConfig(pairs, goal, seat, destinyCount, destinyScore, initial);
    }
}