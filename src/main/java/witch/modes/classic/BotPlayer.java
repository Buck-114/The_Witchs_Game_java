package witch.modes.classic;

import java.util.*;
import java.util.function.Consumer;

import witch.modes.common.*;

//====================自动玩家公共流程====================

public abstract class BotPlayer implements ClassicPlayer {
    protected record Group(
            int pos,
            int other
    ) {}

    protected record Plan(
            String name,
            List<Group> groups
    ) {}

    private final Rng choice;
    private final Explore explore;
    private final Forget forget;

    private Consumer<ClassicGame.Turn> listener;

    private String pattern = "";

    //分别初始化选组、探索和遗忘随机源
    BotPlayer(Rng root, Forget.Rule rule) {
        choice = root.fork("player");

        explore = new Explore(root);

        forget = rule == null
                ? null
                : new Forget(rule, root);
    }

    //当前策略只生成有序候选组，空列表表示探索
    abstract Plan plan(State memory, int first);

    //返回最近一次决策的牌型或图动作
    public String pattern() {
        return pattern;
    }

    //向对局提供当前玩家自己的记忆模型
    @Override
    public final Forget memoryPolicy() {
        return forget;
    }

    //====================自动选牌====================

    //保留候选原序与重复项，即使只有一组也消耗一次选组随机数
    @Override
    public final int choose(
            State memory,
            List<Integer> available,
            int first
    ) {
        if (first == 0 && forget != null) {
            forget.begin();
        }

        Plan plan = plan(memory, first);

        pattern = plan.name();

        //未知位置探索
        if (plan.groups().isEmpty()) {
            return explore.choose(memory, available);
        }

        //过滤非法位置，保留候选组的原始顺序
        Set<Integer> legal = new HashSet<>(available);

        var groups = plan.groups().stream()
                .filter(g -> legal.contains(g.pos()))
                .toList();

        if (groups.isEmpty()) {
            throw new IllegalStateException(
                    "没有合法候选组 "+pattern
            );
        }

        Group group = choice.choice(groups);

        //刷新本次决策使用的牌值及关联记忆
        if (forget != null) {
            forget.use(
                    memory,
                    group.pos(),
                    group.other()
            );
        }

        return group.pos();
    }

    //====================结果通知====================

    //绑定公开回合播报
    public BotPlayer onTurn(
            Consumer<ClassicGame.Turn> listener
    ) {
        this.listener = listener;

        return this;
    }

    //转发已结算的结果
    @Override
    public final void result(ClassicGame.Turn turn) {
        if (listener != null) {
            listener.accept(turn);
        }
    }
}