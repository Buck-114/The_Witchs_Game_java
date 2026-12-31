package witch.modes.classic;

import java.util.*;
import java.util.stream.IntStream;

import witch.modes.common.*;

//====================未知位置探索====================

final class Explore {
    private final Rng rng;

    private int[] order;
    private int remaining;

    //探索序列不消耗候选组的决策随机数
    Explore(Rng root) {
        rng = root.fork("explore");
    }

    //始终对全部原始位置洗牌，从末尾跳过当前不可探索的位置
    int choose(
            State state,
            List<Integer> available
    ) {
        Set<Integer> unknown = new HashSet<>(available);

        unknown.removeIf(
                i -> state.partner(i) != 0
        );

        if (unknown.isEmpty()) {
            throw new IllegalStateException("没有可探索的位置");
        }

        while (true) {
            if (remaining == 0) {
                order = IntStream.rangeClosed(1, 2*state.size())
                        .toArray();

                rng.shuffle(order);

                remaining = order.length;
            }

            int pos = order[--remaining];

            if (unknown.contains(pos)) {
                return pos;
            }
        }
    }
}