package witch.modes.classic;

import java.util.*;

import witch.modes.common.*;

import static witch.modes.common.State.Status.*;

//====================局部牌型贪心====================

public final class CasePlayer extends BotPlayer {
    private enum Pattern {
        DxDx,
        PxyDxDy,
        PxyPxy,
        PxyDxPy,
        PxyDx,
        PxyPxPy,
        PxyPx
    }

    //完整记忆
    public CasePlayer(Rng root) {
        this(root, null);
    }

    //使用指定的记忆规则
    public CasePlayer(Rng root, Forget.Rule rule) {
        super(root, rule);
    }

    //====================候选生成====================

    //第二张优先选择已知的同值位置
    @Override
    Plan plan(State state, int first) {
        if (first == 0) {
            return opening(state);
        }

        for (int pos : state.active()) {
            if (
                    pos != first
                    && state.partner(pos) > 0
                    && state.value(pos) == state.value(first)
            ) {
                String name = state.status(pos) == D
                        ? "caseCxDx"
                        : "caseCxPx";

                return new Plan(
                        name,
                        List.of(new Group(pos, pos))
                );
            }
        }

        return new Plan("caseCxN", List.of());
    }

    //按同值牌的公开状态分类，首次选择保留整个候选组供记忆刷新
    private Plan opening(State s) {
        var groups = new EnumMap<Pattern, List<Group>>(
                Pattern.class
        );

        for (Pattern type : Pattern.values()) {
            groups.put(type, new ArrayList<>());
        }

        int[] left = new int[s.size()+1];
        int[] mate = new int[2*s.size()+1];

        var active = s.active();

        //记录同值位置
        for (int pos : active) {
            if (s.partner(pos) == 0) {
                continue;
            }

            int value = s.value(pos);

            if (left[value] == 0) {
                left[value] = pos;
            } else {
                mate[pos] = left[value];
                mate[left[value]] = pos;
            }
        }

        //双确定牌和平行关联边按牌值升序收集
        for (int a : left) {
            int b = mate[a];

            if (b == 0) {
                continue;
            }

            if (
                    s.status(a) == D
                    && s.status(b) == D
            ) {
                groups.get(Pattern.DxDx)
                        .add(new Group(a, b));

            } else if (
                    s.status(a) == P
                    && s.status(b) == P
                    && s.value(s.partner(a)) == s.value(s.partner(b))
            ) {
                groups.get(Pattern.PxyPxy)
                        .add(new Group(a, b));
            }
        }

        //关联边按位置升序收集，每条边只处理一次
        for (int a : active) {
            int b = s.partner(a);

            if (a >= b) {
                continue;
            }

            var x = mate[a] == 0 ? U : s.status(mate[a]);
            var y = mate[b] == 0 ? U : s.status(mate[b]);

            Pattern type;

            if (x == D && y == D) {
                type = Pattern.PxyDxDy;

            } else if (
                    (x == P && y == D)
                    || (x == D && y == P)
            ) {
                type = Pattern.PxyDxPy;

            } else if (x == D || y == D) {
                type = Pattern.PxyDx;

            } else if (x == P && y == P) {
                type = Pattern.PxyPxPy;

            } else if (x == P || y == P) {
                type = Pattern.PxyPx;

            } else {
                continue;
            }

            groups.get(type).add(
                    type == Pattern.PxyPx && y == P
                            ? new Group(b, a)
                            : new Group(a, b)
            );
        }

        //按枚举声明顺序选择最高优先级牌型
        for (var entry : groups.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                return new Plan(
                        "case"+entry.getKey(),
                        entry.getValue()
                );
            }
        }

        return new Plan("caseN", List.of());
    }
}