package witch.modes.fatebattle;

import java.util.List;

//====================命运对决参数====================

public final class FateConfig {
    public static final int PAIRS = 22, MAX_HP = 20, MAX_SHIELD = 4;
    public static final int INITIAL_DUST = 1, MAX_DUST = 6, ROUND_DUST = 1;
    public static final int MAX_CHAIN = 3, OVERFLOW_DUST = 1, FULL_UPRIGHT_BONUS = 1;

    //兼容旧界面的第四次行动提示，现行规则下不会触发
    public static final int CHAIN_START = MAX_CHAIN+1;

    public static final double SWAP_RATE = 0.5;

    public static final int PEEK_COST = 1, HEAL_COST = 2;
    public static final int HEAL_AMOUNT = 2, SHUFFLE_COST = 2;

    public static final int ATTACK = 1, JUDGMENT = 2;
    public static final int SACRIFICE_DAMAGE = 2, SHIELD_REFUND = 2;

    public static final List<String> SLOTS = List.of("过去", "现在", "未来");

    public static final List<Integer> UPRIGHT = List.of(2, 1, 1);
    public static final List<Integer> REVERSED = List.of(4, 2, 2);
    public static final List<Integer> LIFE_COST = List.of(1, 2, 0);

    //内部牌值比塔罗编号大一
    public static int home(int value) {
        return value <= 7 ? 0 : value <= 15 ? 1 : 2;
    }
}