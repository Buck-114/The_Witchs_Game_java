package witch.modes.fatebattle;

import java.util.*;

//====================特殊三牌阵====================

public record Combos(
        String name,
        int damage,
        int heal,
        int shieldBreak
) {
    private static final Map<List<Integer>, Combos> TABLE = Map.of(
            List.of(1, 11, 22),
            new Combos("命运轮回", 2, 0, 0),

            List.of(14, 16, 17),
            new Combos("末日降临", 1, 0, 2),

            List.of(18, 19, 20),
            new Combos("日月星辰", 1, 2, 0)
    );

    //仅检查三张实体牌，忽略顺序和复制效果
    public static Combos match(List<Integer> slots) {
        return TABLE.get(
                slots.stream().sorted().toList()
        );
    }

    //先治疗和破盾，再交回裁判附加伤害
    static int resolve(
            FatePlayer player,
            List<FatePlayer> targets
    ) {
        Combos combo = match(player.status().slots());

        if (combo == null) {
            return 0;
        }

        player.heal(combo.heal);

        for (FatePlayer target : targets) {
            target.breakShield(combo.shieldBreak);
        }

        return combo.damage;
    }
}