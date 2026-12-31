package witch.modes.classic;

import java.util.*;

import witch.modes.common.*;

//====================有限记忆====================

public final class Forget {
    public record Rule(
            int pSlots,
            int dSlots,
            int limit,
            double probability
    ) {
        //容量、期限和概率均由难度配置提供
        public Rule {
            if (
                    pSlots < 0
                    || dSlots < 0
                    || limit < 0
                    || !(probability >= 0 && probability <= 1)
            ) {
                throw new IllegalArgumentException("记忆参数非法");
            }
        }
    }

    private final Rule rule;
    private final Rng rng;

    private final Map<Integer, Integer> age = new LinkedHashMap<>();

    private final Set<Integer> kept = new HashSet<>();

    private final LinkedHashSet<Integer> recent = new LinkedHashSet<>();

    private final Set<Integer> fresh = new LinkedHashSet<>();

    //每局独立记录首次记忆顺序和最近确定顺序
    public Forget(Rule rule, Rng root) {
        this.rule = Objects.requireNonNull(rule);

        rng = root.fork("forget");
    }

    //====================记忆刷新====================

    //开始新回合，清除上次未提交的刷新记录
    void begin() {
        fresh.clear();
    }

    //刷新决策引用的所有同值牌及其关联端
    void use(State state, int a, int b) {
        for (int pos : state.active()) {
            int partner = state.partner(pos);
            int value = state.value(pos);

            if (
                    partner > 0
                    && (
                            value == state.value(a)
                            || value == state.value(b)
                    )
            ) {
                fresh.add(pos);
                fresh.add(partner);
            }
        }
    }

    //先刷新翻牌位置和旧关联，再按位置顺序记住新推断
    void observe(State state, int pos, int previous) {
        fresh.add(pos);

        if (previous > 0) {
            fresh.add(previous);
        }

        for (int i : state.active()) {
            if (
                    state.partner(i) > 0
                    && !age.containsKey(i)
            ) {
                fresh.add(i);
            }
        }
    }

    //====================长期记忆槽====================

    //已有P槽持续保留，最近确定的牌优先进入D槽
    private Set<Integer> assign(State state) {
        kept.retainAll(age.keySet());

        recent.removeIf(
                i -> !age.containsKey(i)
                        || state.partner(i) != i
        );

        //按首次记忆顺序补入新确定的位置
        for (int pos : age.keySet()) {
            if (state.partner(pos) == pos) {
                recent.add(pos);
            }
        }

        Set<Integer> determined = new HashSet<>();

        //优先分配最近确定的位置
        for (int pos : recent.reversed()) {
            if (determined.size() >= rule.dSlots()) {
                break;
            }

            if (!kept.contains(pos)) {
                determined.add(pos);
            }
        }

        //按首次记忆顺序填补剩余P槽
        for (int pos : age.keySet()) {
            if (kept.size() >= rule.pSlots()) {
                break;
            }

            if (!determined.contains(pos)) {
                kept.add(pos);
            }
        }

        return determined;
    }

    //====================遗忘结算====================

    //按位置顺序判定短期记忆，判定结束后统一遗忘关联组
    void finish(State state) {
        for (int pos : fresh) {
            age.put(pos, 0);
        }

        //清除已经移除的位置
        age.keySet().removeIf(
                i -> state.partner(i) <= 0
        );

        var determined = assign(state);

        Set<Integer> expired = new HashSet<>();

        //长期记忆和本回合刷新位置不参与遗忘
        for (int pos : state.active()) {
            if (
                    !age.containsKey(pos)
                    || fresh.contains(pos)
                    || kept.contains(pos)
                    || determined.contains(pos)
            ) {
                continue;
            }

            int time = age.merge(pos, 1, Integer::sum);

            if (
                    time > rule.limit()
                    || (
                            rule.probability() > 0
                            && rng.random() < rule.probability()
                    )
            ) {
                expired.add(pos);
                expired.add(state.partner(pos));
            }
        }

        //重新推断的位置从下一回合参与分槽
        if (!expired.isEmpty()) {
            age.keySet().removeAll(expired);
            kept.removeAll(expired);
            recent.removeAll(expired);

            state.forget(expired);

            for (int pos : state.active()) {
                if (state.partner(pos) > 0) {
                    age.putIfAbsent(pos, 0);
                }
            }
        }

        fresh.clear();
    }
}