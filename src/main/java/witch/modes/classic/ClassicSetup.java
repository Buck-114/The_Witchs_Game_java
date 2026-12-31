package witch.modes.classic;

import java.util.*;
import witch.modes.common.Setup;

//====================经典准备选项====================

public final class ClassicSetup extends Setup {
    public enum Role { PLAYER, WITCH, DUEL }

    private final Role role;

    //由入口指定当前视角
    public ClassicSetup(Role role, boolean online) {
        super(online);
        this.role = role;
        refresh();
    }

    //准备页难度从零开始
    private void difficulty(String key, String name, int initial) {
        var names = Arrays.stream(ClassicConfig.values())
                .map(c -> c.label)
                .toList();

        add(key, name, range(0, names.size()-1),
                initial, names, false);
    }

    //玩家、魔女和双人分别声明可用条件
    protected void options() {
        add("pairing", "配对方式",
                List.of("single", "full"),
                "single",
                List.of("单次配对", "完全配对"),
                true);

        number("n", "卡牌对数",
                List.of(2, 3, 4, 5, 6, 7, 8, 9, 12, 15, 18, 20, 22),
                role == Role.DUEL ? 12 : 4,
                " 对");

        //魔女单人模式使用反应时间
        if (role != Role.WITCH) observation();

        //玩家及联机双人模式的观察方式
        if (online || role == Role.PLAYER) {
            add("strict", online ? "观察模式" : "计时方式",
                    List.of(false, true),
                    false,
                    List.of("标准", "严格"),
                    true);
        }

        //本地牌组选择
        if (!online && role != Role.WITCH) {
            add("deck", "牌面样式",
                    List.of(0, 1),
                    0,
                    List.of("简化牌组", "塔罗牌组"),
                    true);
        }

        //魔女操作时间
        if (role != Role.PLAYER) {
            number("reaction", "反应时间",
                    online ? List.of(2, 4, 6, 10, 20, 40, 60)
                            : List.of(1, 2, 3, 5, 10, 20, 30),
                    online ? 6 : 3,
                    " 秒");
        }

        //联机入口隐藏人机难度
        if (online) return;

        if (role == Role.DUEL) {
            difficulty("player_bot", "对手玩家难度", 2);
            difficulty("witch_bot", "对手魔女难度", 2);
        } else {
            difficulty("difficulty",
                    role == Role.PLAYER ? "魔女难度" : "玩家难度", 4);
        }
    }
}