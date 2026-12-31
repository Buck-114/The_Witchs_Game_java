package witch.modes.classic.algorithms;

import java.util.*;

import witch.modes.common.State;
import witch.modes.classic.algorithms.Graph.*;

//====================实战图贪心====================

public final class Greedy {
    public record Choice(
            char type,
            List<Integer> positions
    ) {}

    private final Graph graph;
    private final Component lead;
    private final boolean first;

    private int balance;
    private int weight;
    private int bonus;
    private int unknown;

    private Component ring;
    private Component pair;

    private Component evenUU;
    private Component oddUU;
    private Component longUU;

    private Component one;
    private Component two;
    private Component three;

    private Component longUD;
    private Component evenUD;
    private Component oddUD;

    //====================分量统计====================

    //标准分量只统计一次，保留最后遇到的同类分量
    private Greedy(State state, int opened) {
        graph = new Graph(state, opened);

        lead = graph.parts.getFirst();
        first = opened == 0;

        for (Component part : graph.parts) {
            int n = part.length();

            switch (part.kind()) {
                case "O" -> {
                    if (n > 1 && n%2 == 1) {
                        balance--;
                        ring = part;
                    }
                }

                case "CU" -> unknown++;

                case "UU" -> {
                    unknown += 2;

                    if (n == 1) {
                        pair = part;
                        balance++;
                    } else {
                        bonus++;
                        weight += 2-n%2;

                        longUU = part;

                        if (n%2 == 0) {
                            evenUU = part;
                        } else {
                            oddUU = part;
                        }
                    }
                }

                case "UD" -> {
                    unknown++;
                    weight += n%2;

                    if (n == 1) {
                        one = part;

                    } else if (n%2 == 0) {
                        evenUD = part;

                    } else {
                        bonus++;
                        oddUD = part;
                    }

                    if (n == 2) {
                        two = part;
                    }

                    if (n == 3) {
                        three = part;
                    }

                    if (n > 3) {
                        longUD = part;
                    }
                }
            }
        }
    }

    //取优先级最高的现存分量
    private static Component pick(Component... parts) {
        for (Component part : parts) {
            if (part != null) {
                return part;
            }
        }

        throw new IllegalStateException("没有合法来源分量");
    }

    //====================玩家选牌====================

    //保留建图时的位置顺序，空候选只表示探索
    public static Choice choose(
            State state,
            int opened
    ) {
        Greedy g = new Greedy(state, opened);

        Action action = g.first
                ? g.opening()
                : g.second();

        if (action == null) {
            return new Choice('U', List.of());
        }

        List<Integer> positions = new ArrayList<>();

        g.graph.moves.forEach((pos, move) -> {
            if (action.equals(move)) {
                positions.add(pos);
            }
        });

        if (positions.isEmpty()) {
            throw new IllegalStateException("图动作没有对应位置");
        }

        return new Choice(
                action.type(),
                List.copyOf(positions)
        );
    }

    //====================玩家第一张====================

    //优先处理双确定链、可用环和长链
    private Action opening() {
        for (Component part : graph.parts) {
            int n = part.length();

            switch (part.kind()) {
                case "DD" -> {
                    if (n == 1) {
                        return part.end();
                    }

                    return part.edge(
                            n == 2 || n%2 == 1 ? 1 : 2
                    );
                }

                case "O" -> {
                    if (n == 1 || n%2 == 0) {
                        return part.end();
                    }
                }

                case "UD" -> {
                    if (n >= 3) {
                        return part.edge(
                                n%2 == 1 ? 1 : 2
                        );
                    }
                }

                case "UU" -> {
                    if (n >= 2) {
                        return part.edge(1);
                    }
                }
            }
        }

        //存在未知位置时探索，否则处理剩余奇数环
        return unknown > 0 ? null : lead.end();
    }

    //====================玩家第二张====================

    //根据首张链和其他分量的权重选择第二张
    private Action second() {
        int n = lead.length();

        Component uu = evenUU != null
                ? evenUU
                : oddUU;

        //CD链
        if (lead.kind().equals("CD")) {
            if (n == 1) {
                return lead.end();
            }

            if (n%2 == 0) {
                return lead.edge(1);
            }

            if (
                    bonus == 1
                    && balance >= 0
                    && weight >= balance+3
            ) {
                return pick(uu, oddUD).edge(1);
            }

            if (ring != null) {
                return ring.end();
            }

            if (uu != null) {
                return uu.edge(1);
            }

            if (
                    unknown == 0
                    || (oddUD != null && weight > balance+3)
            ) {
                return lead.edge(1);
            }

            return null;
        }

        //CU偶数链
        if (n%2 == 0) {
            if (
                    balance < 0
                    && (
                            balance%2 != 0
                            ? weight == 1
                            : weight >= 3 && bonus > 0
                    )
            ) {
                return ring.end();
            }

            return uu == null
                    ? lead.edge(1)
                    : uu.edge(1);
        }

        //CU奇数链
        if (bonus > 0) {
            return pick(uu, oddUD).edge(1);
        }

        if (
                ring != null
                && !(balance < 0 && balance%2 == 0 && weight == 1)
        ) {
            return ring.end();
        }

        return n > 1 ? lead.edge(1) : null;
    }

    //====================魔女通用响应====================

    //按真实来源的原始顺序映射，支持玩家任意合法动作
    public static int source(
            State board,
            int target,
            List<Integer> sources,
            int opened,
            boolean single
    ) {
        Greedy g = new Greedy(board, opened);

        Action action = g.graph.moves.get(target);

        //未知位置选择来源分量
        if (action.type() == 'U') {
            Component wanted = single
                    ? g.singleUnknown()
                    : g.fullUnknown();

            for (int pos : sources) {
                if (g.graph.moves.get(pos).part().equals(wanted)) {
                    return pos;
                }
            }

        } else if (action.type() == 'P') {
            //关联边选择展示方向
            char side = g.direction(action, single);

            for (int pos : sources) {
                if (g.graph.side[pos] == side) {
                    return pos;
                }
            }

        } else {
            //确定端点和环只有一种标准响应
            return sources.getFirst();
        }

        throw new IllegalStateException("图响应没有合法来源");
    }

    //====================首次配对未知响应====================

    //首次配对按当前链和未知来源长度选择
    private Component singleUnknown() {
        if (first) {
            return pick(
                    pair,
                    longUU,
                    three,
                    longUD,
                    two,
                    one
            );
        }

        if (lead.kind().equals("CU")) {
            return pick(
                    pair,
                    two,
                    three,
                    longUD,
                    longUU,
                    one
            );
        }

        if (lead.length() > 1) {
            return pick(
                    pair,
                    longUU,
                    one,
                    two,
                    three,
                    longUD
            );
        }

        return pick(
                pair,
                longUU,
                two,
                three,
                longUD,
                one
        );
    }

    //====================完全配对未知响应====================

    //完全配对额外处理只剩三个未知端点的自动补全
    private Component fullUnknown() {
        boolean last = unknown == 3;
        boolean noUU = pair == null && longUU == null;

        //第一张牌
        if (first) {
            if (last) {
                if (weight == 1 && evenUD != null && noUU) {
                    return evenUD;
                }

                return pick(
                        pair,
                        evenUU,
                        oddUU,
                        oddUD,
                        evenUD,
                        one
                );
            }

            if (balance < 0 && weight <= 2) {
                if (
                        weight == 1
                        && evenUD != null
                        && pair == null
                ) {
                    return evenUD;
                }

                return pick(
                        evenUU,
                        pair,
                        oddUD,
                        oddUU,
                        evenUD,
                        one
                );
            }

            return pick(
                    evenUU,
                    oddUD,
                    oddUU,
                    evenUD,
                    pair,
                    one
            );
        }

        //首张所在链以确定端点结束
        int n = lead.length();

        if (lead.kind().equals("CD")) {
            if (n%2 == 1) {
                if (last) {
                    return pick(
                            evenUD,
                            pair,
                            evenUU,
                            oddUU,
                            one,
                            oddUD
                    );
                }

                return pick(
                        evenUD,
                        one,
                        evenUU,
                        oddUD,
                        oddUU,
                        pair
                );
            }

            if (last) {
                return pick(
                        one,
                        oddUD,
                        pair,
                        evenUU,
                        oddUU,
                        evenUD
                );
            }

            return pick(
                    one,
                    oddUD,
                    evenUU,
                    oddUU,
                    pair,
                    evenUD
            );
        }

        //首张所在链以未知端点结束
        if (n%2 == 0) {
            return pick(
                    one,
                    oddUD,
                    evenUU,
                    oddUU,
                    evenUD,
                    pair,
                    lead
            );
        }

        if (last) {
            if (weight == 1 && n > 1 && noUU) {
                return lead;
            }

            return pick(
                    pair,
                    evenUU,
                    oddUU,
                    one,
                    oddUD,
                    evenUD
            );
        }

        Component current = n > 1 ? lead : null;

        if (bonus > 0) {
            if (evenUU != null || one != null) {
                return pick(evenUU, one);
            }

            if (
                    bonus > 1
                    && (
                            oddUD != null
                            || (oddUU != null && n == 1)
                    )
            ) {
                return pick(oddUD, oddUU);
            }

            return pick(
                    current,
                    pair,
                    oddUU,
                    evenUD,
                    oddUD
            );
        }

        if (weight == 1) {
            return pick(current, pair, one);
        }

        return pick(one, evenUD, pair);
    }

    //====================关联边响应====================

    //按标准方向的左右长度选择关联边的展示端
    private char direction(
            Action action,
            boolean single
    ) {
        String kind = action.part().kind();

        int left = action.edge();
        int right = action.part().length()-left;

        //对称链中央边
        if (
                kind.charAt(0) == kind.charAt(1)
                && left == right
        ) {
            return 'L';
        }

        boolean even = lead.length()%2 == 0;

        //首次配对魔女
        if (single) {
            return switch (kind) {
                case "DD" ->
                        first && left == 1 ? 'R' : 'L';

                case "UD" ->
                        first
                        ? (right == 3 || right == 4 ? 'R' : 'L')
                        : (right >= 3 ? 'L' : 'R');

                case "CU" ->
                        left >= 3
                        && right == 1
                        && (pair != null || longUU != null)
                        ? 'L' : 'R';

                default -> 'R';
            };
        }

        //完全配对魔女
        return switch (kind) {
            case "DD" ->
                    left%2 == 1 ? 'R' : 'L';

            case "UU" ->
                    left%2 == 1 ? 'L' : 'R';

            case "UD" ->
                    right%2 == 1
                    || (
                            left == 1
                            && (first || even)
                            && weight > 1
                    )
                    ? 'L' : 'R';

            case "CD" ->
                    left > 1 && even ? 'L' : 'R';

            case "CU" ->
                    left > 1
                    && left%2 == 1
                    && (even ? weight == 0 : bonus > 0 || weight == 1)
                    ? 'L' : 'R';

            default -> throw new IllegalStateException("非法链类型");
        };
    }
}