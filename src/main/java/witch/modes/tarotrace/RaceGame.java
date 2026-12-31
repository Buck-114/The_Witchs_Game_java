package witch.modes.tarotrace;

import java.util.*;
import java.util.stream.IntStream;
import witch.modes.common.*;
import witch.modes.common.State.Card;

//====================塔罗竞速====================

public final class RaceGame {
    public interface Observer extends RacePlayer {
        //本席只接收自己的记忆副本和本次公开的牌
        void opened(State memory, Card card, boolean revelation);

        //计分完成后先展示本回合，再处理启示和换手
        void settled(RaceView result, State memory, int points);
    }

    public record Turn(
            int round,
            int seat,
            Card first,
            Card second,
            boolean matched,
            Card revelation
    ) {}

    private final RaceConfig config;
    private final RacePlayer[] players;
    private final State[] memories;
    private final RaceWitch witch;
    private final List<Integer> destiny;
    private final int[] scores = new int[2];

    private int current, remaining, round = 1;
    private Turn last;
    private RaceView selecting;
    private boolean playing;

    //先手和命运牌使用不同的种子分支
    public RaceGame(RaceConfig config, Rng root, RacePlayer one, RacePlayer two) {
        this.config = config;

        remaining = config.pairs();

        players = new RacePlayer[]{
            Objects.requireNonNull(one),
            Objects.requireNonNull(two)
        };

        memories = new State[]{
            new State(remaining),
            new State(remaining)
        };

        current = config.first() < 0
                ? root.fork("first").range(2)
                : config.first();

        int[] values = IntStream.rangeClosed(1, remaining).toArray();

        if (config.destinyCount() > 0) {
            root.fork("destiny").shuffle(values);
        }

        destiny = Arrays.stream(values)
                .limit(config.destinyCount())
                .sorted()
                .boxed()
                .toList();

        witch = new RaceWitch(config, root);
    }

    //首张牌只在第二次选择时保留
    private RaceView snapshot(Card first, boolean explored, boolean settled) {
        return new RaceView(
                round,
                current,
                List.of(scores[0], scores[1]),
                remaining,
                config,
                destiny,
                witch.fatigue,
                witch.limit(),
                witch.rest,
                witch.cycle,
                first,
                explored,
                settled || last == null ? null : last.revelation()
        );
    }

    //返回当前公开信息
    public RaceView view() {
        return selecting == null
                ? snapshot(null, false, false)
                : selecting;
    }

    //返回上回合结果
    public Turn lastTurn() {
        return last;
    }

    //先到目标分或牌桌耗尽
    public boolean finished() {
        return remaining == 0
                || Math.max(scores[0], scores[1]) >= config.goal();
    }

    //平局返回 -1
    public int winner() {
        if (!finished()) throw new IllegalStateException("尚未结束");

        return scores[0] == scores[1]
                ? -1
                : scores[0] > scores[1] ? 0 : 1;
    }

    //选择结果必须属于当前候选位置
    private int choose(State memory, List<Integer> available) {
        int pos = players[current].choose(
                view(),
                new State(memory),
                available
        );

        if (!available.contains(pos)) {
            throw new IllegalArgumentException("选牌位置非法");
        }

        return pos;
    }

    //双方分别观察公开结果，界面播放完翻牌后再继续
    private void observe(State[] states, Card card, boolean revelation) {
        for (State state : states) {
            state.observe(card);
        }

        for (int i = 0; i < players.length; i++) {
            if (players[i] instanceof Observer observer) {
                observer.opened(
                        new State(states[i]),
                        card,
                        revelation
                );
            }
        }
    }

    //====================回合流程====================

    //暂存双方观察，两个选择均合法后再提交
    public boolean playOneTurn() {
        if (playing || finished()) {
            throw new IllegalStateException("不能开始新回合");
        }

        playing = true;

        try {
            State table = witch.board;

            State[] preview = {
                new State(memories[0]),
                new State(memories[1])
            };

            var all = table.active();

            //第一张牌
            int a = choose(preview[current], all);
            Card first = new Card(a, table.value(a));
            boolean unknown = table.status(a) == State.Status.U;

            selecting = snapshot(first, unknown, false);
            observe(preview, first, false);

            //第二张牌
            int b = choose(
                    preview[current],
                    all.stream().filter(i -> i != a).toList()
            );

            selecting = null;

            //探索状态使用回合开始时的真实公开关系
            boolean explored = unknown || table.status(b) == State.Status.U;

            Card second = new Card(b, table.value(b));

            observe(preview, second, false);

            //两个选择都合法后提交真实牌桌
            table.show(a);
            table.show(b);

            boolean matched = first.value() == second.value();

            //失配关联条件取自本回合结算前
            boolean hidden = !witch.tired();
            boolean trigger = witch.finish(a, b, matched, explored);

            for (State seen : preview) {
                seen.finish(a, b, matched, hidden);
            }

            System.arraycopy(
                    preview,
                    0,
                    memories,
                    0,
                    memories.length
            );

            //命运牌只改变得分
            int points = 0;

            if (matched) {
                remaining--;

                points = destiny.contains(first.value())
                        ? config.destinyScore()
                        : 1;

                scores[current] += points;
            }

            //先完成两张牌的观察和收牌
            for (int i = 0; i < players.length; i++) {
                if (players[i] instanceof Observer observer) {
                    observer.settled(
                            snapshot(null, false, true),
                            new State(memories[i]),
                            points
                    );
                }
            }

            //终局不再启示或换手
            Card reveal = trigger && !finished()
                    ? witch.reveal()
                    : null;

            if (reveal != null) {
                observe(memories, reveal, true);
            }

            last = new Turn(
                    round,
                    current,
                    first,
                    second,
                    matched,
                    reveal
            );

            if (!finished()) {
                current = 1-current;
                round++;
            }

            return matched;

        } finally {
            selecting = null;
            playing = false;
        }
    }

    //连续运行至终局
    public int run() {
        while (!finished()) playOneTurn();

        return winner();
    }
}