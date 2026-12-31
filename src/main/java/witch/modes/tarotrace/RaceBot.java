package witch.modes.tarotrace;

import java.util.*;
import witch.modes.common.State;
import witch.modes.tarotrace.algorithms.Greedy;

//====================竞速玩家====================

public final class RaceBot implements RacePlayer {
    public enum Model { GAME, AWAKE, TIRED }
    private final Model model;

    //实战服从当前周期
    public RaceBot() {
        this(Model.GAME);
    }

    //固定模型只改变决策假设，不修改牌桌
    public RaceBot(Model model) {
        this.model = Objects.requireNonNull(model);
    }

    //每次翻牌后从本席最新记忆重新判断
    @Override
    public int choose(RaceView view, State memory, List<Integer> options) {
        return new Greedy(view, memory, options, model).choose();
    }
}