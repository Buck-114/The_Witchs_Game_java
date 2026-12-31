package witch.modes.classic;

import java.util.List;

import witch.modes.common.*;
import witch.modes.classic.algorithms.Greedy;

//====================完全记忆图贪心====================

public final class GraphPlayer extends BotPlayer {
    //图策略使用完整记忆
    public GraphPlayer(Rng root) {
        super(root, null);
    }

    //单次配对不使用图玩家
    @Override
    public boolean supports(ClassicGame.Mode mode) {
        return mode == ClassicGame.Mode.FULL;
    }

    //把图动作映射为单位置候选组
    @Override
    Plan plan(State memory, int first) {
        var choice = Greedy.choose(memory, first);

        List<Group> groups = choice.positions().stream()
                .map(i -> new Group(i, i))
                .toList();

        return new Plan(
                "graph"+choice.type(),
                groups
        );
    }
}