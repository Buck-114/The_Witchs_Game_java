package witch.modes.classic.algorithms;

import java.util.*;

import witch.modes.common.State;

//====================实战状态图====================

final class Graph {
    record Component(String kind, int length) {
        //链上第i条关联边
        Action edge(int i) {
            return new Action('P', this, i);
        }

        //确定端点或环
        Action end() {
            return new Action(
                    kind.equals("O") ? 'O' : 'D',
                    this,
                    0
            );
        }
    }

    record Action(
            char type,
            Component part,
            int edge
    ) {}

    private record Link(
            int left,
            int right
    ) {}

    final List<Component> parts = new ArrayList<>();

    final Map<Integer, Action> moves = new LinkedHashMap<>();

    final char[] side;

    //====================图构造====================

    //先从端点找链，再从剩余位置找环
    Graph(State state, int first) {
        if (first != 0 && state.partner(first) != first) {
            throw new IllegalArgumentException("首张尚未翻开");
        }

        int size = state.size();

        int[] left = new int[size+1];
        int[] mate = new int[2*size+1];

        char[] end = new char[mate.length];

        side = new char[mate.length];

        var active = state.active();
        var pool = state.unused().iterator();

        //玩家未知位置使用剩余牌池构造等价图
        for (int pos : active) {
            int value = state.value(pos);

            if (value == 0) {
                value = pool.next();
            }

            if (left[value] == 0) {
                left[value] = pos;
            } else {
                mate[pos] = left[value];
                mate[left[value]] = pos;
            }

            if (pos == first) {
                end[pos] = 'C';

            } else if (state.partner(pos) == 0) {
                end[pos] = 'U';

            } else if (state.partner(pos) == pos) {
                end[pos] = 'D';
            }
        }

        //交替经过同值边和关联边
        boolean[] seen = new boolean[mate.length];

        List<Integer> starts = new ArrayList<>();

        for (int pos : active) {
            if (end[pos] != 0) {
                starts.add(pos);
            }
        }

        starts.addAll(active);

        for (int start : starts) {
            if (seen[start]) {
                continue;
            }

            List<Link> links = new ArrayList<>();

            int pos = start;
            int other;

            do {
                other = mate[pos];

                if (other == 0 || seen[pos]) {
                    throw new IllegalStateException("同值关系异常");
                }

                seen[pos] = seen[other] = true;

                if (end[other] != 0) {
                    break;
                }

                pos = state.partner(other);

                links.add(new Link(other, pos));

            } while (pos != start);

            if (end[start] == 0) {
                ring(links);
            } else {
                chain(start, other, end, links);
            }
        }

        //分量排序不改变实际位置映射的插入顺序
        parts.sort(
                Comparator.comparing(Component::kind)
                        .thenComparingInt(Component::length)
        );
    }

    //====================环====================

    //同环所有位置都对应同一动作
    private void ring(List<Link> links) {
        Component part = new Component(
                "O",
                links.size()
        );

        parts.add(part);

        for (Link link : links) {
            moves.put(link.left(), part.end());
            moves.put(link.right(), part.end());
        }
    }

    //====================链====================

    //首张不可再选，未知端点保留其来源分量
    private void endpoint(
            int pos,
            char type,
            Component part
    ) {
        if (type != 'C') {
            moves.put(
                    pos,
                    new Action(type, part, 0)
            );
        }
    }

    //按C、U、D定向，镜像边折向左半链
    private void chain(
            int start,
            int stop,
            char[] end,
            List<Link> links
    ) {
        char a = end[start];
        char b = end[stop];

        boolean reverse = "CUD".indexOf(a) > "CUD".indexOf(b);

        int length = links.size()+1;

        Component part = new Component(
                reverse ? ""+b+a : ""+a+b,
                length
        );

        parts.add(part);

        endpoint(start, a, part);
        endpoint(stop, b, part);

        //将对称链的镜像位置映射到相同动作
        for (int i = 1; i < length; i++) {
            Link link = links.get(
                    reverse ? length-1-i : i-1
            );

            boolean mirror = a == b && 2*i > length;
            boolean flip = reverse != mirror;

            int left = flip ? link.right() : link.left();
            int right = flip ? link.left() : link.right();

            Action action = part.edge(
                    mirror ? length-i : i
            );

            moves.put(left, action);
            moves.put(right, action);

            side[left] = 'L';

            //中央对称边的两个展示方向等价
            side[right] = a == b && 2*i == length
                    ? 'L'
                    : 'R';
        }
    }
}