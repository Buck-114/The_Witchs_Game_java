package witch.modes.fatebattle;

import java.util.*;
import witch.modes.common.*;

//====================原版基础策略====================

public final class FateBot implements FatePlayer.Input {
    private final Rng rng;
    public final int level;

    //原版保留难度编号，当前四档共用同一基础策略
    public FateBot(Rng root, int seat, int level) {
        rng = root.fork("player"+seat);
        this.level = level;
    }

    //只使用本席位记忆和公开快照，返回候选下标
    public int choose(String action, List<?> choices,
                      FateView v, State memory) {
        return switch (action) {
            case "技能" -> choices.indexOf(
                    v.players().get(v.current()).peeks() > 0
                            ? "窥视"
                            : choices.contains("追加") ? "追加" : "翻牌"
            );

            case "翻牌" -> flip(choices, v, memory);

            case "牌位" -> Math.max(
                    0,
                    choices.indexOf(
                            FateConfig.home(v.opened().getFirst().value())
                    )
            );

            case "目标" -> choices.indexOf(
                    Collections.min(
                            choices,
                            Comparator.comparingInt(
                                    i -> v.players().get((int)i).hp()
                            )
                    )
            );

            case "逆位牌位", "逆位特效" -> choices.indexOf(false);

            case "献祭" -> choices.size()-1;

            default -> rng.range(choices.size());
        };
    }

    //优先确定配对，其次探索未知位置
    private int flip(List<?> choices, FateView v, State memory) {
        var known = new HashSet<Integer>();
        var unknown = new ArrayList<Integer>();

        for (int i = 0; i < choices.size(); i++) {
            int pos = (int)choices.get(i);

            if (memory.partner(pos) == 0) unknown.add(i);
            if (memory.partner(pos) != pos) continue;

            int value = memory.value(pos);

            if (v.opened().isEmpty()
                    ? !known.add(value)
                    : value == v.opened().getFirst().value()) {
                return i;
            }
        }

        return unknown.isEmpty()
                ? rng.range(choices.size())
                : rng.choice(unknown);
    }
}