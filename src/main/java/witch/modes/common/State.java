package witch.modes.common;

import java.util.*;
import java.util.stream.IntStream;

//====================真实牌桌与独立记忆====================

public final class State {
    public record Card(int pos, int value) {}

    public enum Status {
        U, P, D, R
    }

    private final int[] val, par;
    private final List<Integer> unused;
    private final boolean real;

    //玩家记忆以全未知状态开始
    public State(int size) {
        this(size, null);
    }

    //真实牌桌只使用传入的洗牌分支
    public State(int size, Rng deck) {
        if (size < 1 || size > (Integer.MAX_VALUE-1)/2) {
            throw new IllegalArgumentException("牌对数非法");
        }

        real = deck != null;

        val = new int[2*size+1];
        par = new int[val.length];

        unused = new ArrayList<>();

        for (int i = 1; i <= size; i++) {
            unused.add(i);
            unused.add(i);
        }

        if (real) {
            int[] cards = unused.stream()
                    .mapToInt(Integer::intValue)
                    .toArray();

            deck.shuffle(cards);

            System.arraycopy(cards, 0, val, 1, cards.length);
        }
    }

    //复制三份可变数据
    public State(State from) {
        real = from.real;

        val = from.val.clone();
        par = from.par.clone();

        unused = new ArrayList<>(from.unused);
    }

    //====================位置查询====================

    //返回开局牌对数
    public int size() {
        return val.length/2;
    }

    //读取当前视角记录的牌值
    public int value(int pos) {
        return val[pos];
    }

    //返回关联编码
    public int partner(int pos) {
        return par[pos];
    }

    //区分移除、未知、确定与关联
    public Status status(int pos) {
        return switch (par[pos]) {
            case -1 -> Status.R;
            case 0 -> Status.U;
            default -> par[pos] == pos ? Status.D : Status.P;
        };
    }

    //剩余未知牌池
    public List<Integer> unused() {
        return List.copyOf(unused);
    }

    //按位置升序返回活动牌
    public List<Integer> active() {
        return IntStream.range(1, val.length)
                .filter(i -> par[i] != -1)
                .boxed()
                .toList();
    }

    //返回未知位置和关联位置
    public List<Integer> uncertain() {
        return active().stream()
                .filter(i -> par[i] != i)
                .toList();
    }

    //关联牌的候选来源以目标自身为首
    public List<Integer> sources(int pos) {
        return switch (status(pos)) {
            case R -> List.of();
            case D -> List.of(pos);
            case P -> List.of(pos, par[pos]);

            case U -> active().stream()
                    .filter(i -> par[i] == 0)
                    .toList();
        };
    }

    //只有真实牌桌能交换等价位置
    public void swap(int pos, int source) {
        if (!real || !sources(pos).contains(source)) {
            throw new IllegalArgumentException("非法换牌");
        }

        int tmp = val[pos];
        val[pos] = val[source];
        val[source] = tmp;
    }

    //====================观察与结算====================

    //剩余同值牌可确定，异值牌只建立双向关联
    private void complete() {
        if (unused.isEmpty() || unused.size() > 2) {
            return;
        }

        var cells = active().stream()
                .filter(i -> par[i] == 0)
                .toList();

        if (cells.size() != unused.size()) {
            throw new IllegalStateException("未知牌池异常");
        }

        for (int i = 0; i < cells.size(); i++) {
            int pos = cells.get(i);

            if (!real) {
                val[pos] = unused.get(i);
            }

            par[pos] = unused.getFirst().equals(unused.getLast())
                    ? pos
                    : cells.get(1-i);
        }

        unused.clear();
    }

    //公开一张牌，解除原关联并立即推断
    public void observe(Card card) {
        int pos = card.pos();
        int value = card.value();
        int other = par[pos];

        if (pos == 0 || other < 0) {
            throw new IllegalArgumentException("非法翻牌");
        }

        if (other == 0) {
            if (!unused.remove(Integer.valueOf(value))) {
                throw new IllegalStateException("未知牌值错误");
            }
        } else if (other != pos) {
            if (val[other] == value) {
                val[other] = val[pos];
            }

            par[other] = other;
        }

        val[pos] = value;
        par[pos] = pos;

        complete();
    }

    //翻开真实位置并同步公共关联
    public Card show(int pos) {
        if (!real) {
            throw new IllegalStateException("只有魔女能展示真实牌面");
        }

        Card card = new Card(pos, val[pos]);

        observe(card);

        return card;
    }

    //成功移除，允许秘密交换的失配建立关联
    public void finish(
            int a,
            int b,
            boolean matched,
            boolean hidden
    ) {
        if (matched) {
            par[a] = par[b] = -1;
        } else if (hidden) {
            par[a] = b;
            par[b] = a;
        }
    }

    //====================记忆遗忘====================

    //遗忘必须覆盖关联两端，全部归还后只补全一次
    public void forget(Set<Integer> expired) {
        if (real) {
            throw new IllegalStateException("真实牌桌不能遗忘");
        }

        //先检查全部位置，避免部分遗忘
        for (int pos : expired) {
            if (
                    pos <= 0
                    || pos >= par.length
                    || par[pos] <= 0
                    || !expired.contains(par[pos])
            ) {
                throw new IllegalArgumentException("遗忘位置或关联不完整");
            }
        }

        //统一归还牌值
        for (int pos : expired) {
            unused.add(val[pos]);

            val[pos] = 0;
            par[pos] = 0;
        }

        Collections.sort(unused);

        complete();
    }

    //====================重新洗牌====================

    //重排所有活动牌，返回清空私有信息后的公共记忆
    public State shuffle(Rng rng) {
        if (!real) {
            throw new IllegalStateException("只有魔女能重排");
        }

        var cells = active();

        int[] cards = cells.stream()
                .mapToInt(i -> val[i])
                .toArray();

        rng.shuffle(cards);

        State publicState = new State(val.length/2);

        System.arraycopy(par, 0, publicState.par, 0, par.length);
        System.arraycopy(val, 0, publicState.val, 0, val.length);

        unused.clear();

        for (int i = 0; i < cards.length; i++) {
            int pos = cells.get(i);

            val[pos] = cards[i];
            unused.add(cards[i]);

            par[pos] = 0;
            publicState.par[pos] = 0;
            publicState.val[pos] = 0;
        }

        Collections.sort(unused);

        publicState.unused.clear();
        publicState.unused.addAll(unused);

        complete();
        publicState.complete();

        return publicState;
    }
}