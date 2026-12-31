package witch.modes.classic;

import java.util.List;

import witch.modes.common.State;

@FunctionalInterface
public interface ClassicPlayer {
    //首选时first为零，次选时可从自身记忆读取首张
    int choose(
            State memory,
            List<Integer> available,
            int first
    );

    //默认不限制配对目标
    default boolean supports(ClassicGame.Mode mode) {
        return true;
    }

    //只有有限记忆玩家需要遗忘模型
    default Forget memoryPolicy() {
        return null;
    }

    //公开两张牌和本回合结果
    default void result(ClassicGame.Turn turn) {}
}