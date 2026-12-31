package witch.modes.classic;

import java.util.List;

import witch.modes.common.State;

@FunctionalInterface
public interface ClassicWitch {
    //只有多个合法来源时才需要选择
    int chooseSource(
            State board,
            int target,
            List<Integer> sources,
            int first
    );

    //真人及普通魔女均可用于两种目标
    default boolean supports(ClassicGame.Mode mode) {
        return true;
    }

    //仅普通魔女在失配后额外决定是否交换
    default boolean swapAfterMiss() {
        return false;
    }
}