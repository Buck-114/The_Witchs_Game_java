package witch.modes.fatebattle;

import java.util.*;
import witch.modes.common.Setup;

//====================命运对决准备选项====================

public final class FateSetup extends Setup {
    //联机席位由房间分配
    public FateSetup(boolean online) {
        super(online);
        refresh();
    }

    //负一保留原 Java 同屏席位，其余编号沿用原版难度
    protected void options() {
        number("n", "卡牌对数",
                List.of(FateConfig.PAIRS),
                FateConfig.PAIRS, " 对");

        observation();

        if (online) return;

        number("players", "总席位数",
                range(2, 4), 2, " 人");

        for (int i = 0; i < (int)values.get("players")-1; i++) {
            add("bot"+i,
                    "对手 "+(i+1)+" 难度",
                    range(-1, 3),
                    2,
                    List.of("同屏真人", "简单", "普通", "困难", "地狱"),
                    false);
        }
    }

    //只导出本局实际使用的对手
    public Map<String, Object> export() {
        if (online) return super.export();

        var result = new HashMap<>(super.export());
        var bots = new ArrayList<Integer>();

        for (int i = 0; i < (int)values.get("players")-1; i++) {
            bots.add((int)result.remove("bot"+i));
        }

        result.put("bots", List.copyOf(bots));
        return Map.copyOf(result);
    }
}