package witch.modes.classic;

import java.util.*;
import java.util.function.Function;
import witch.modes.common.*;
import witch.modes.common.State.Card;

//====================经典配对====================

public final class ClassicGame {
    public enum Mode { SINGLE, FULL }

    public interface View {
        //只在翻牌后通知玩家，真实牌桌仅提供给魔女
        void reveal(State memory, State board, Card card);
    }

    public interface WitchView extends ClassicWitch, View {
        //唯一来源也通知界面，但不会额外索取操作
        void target(State memory, State board, int position, boolean forced);
    }

    public record Turn(int round, Card first, Card second, boolean matched, int remaining) {}
    public record Side(ClassicPlayer player, ClassicWitch witch) {}
    public record Result(int first, int second) {
        //返回优胜方编号，平局返回 -1
        public int winner() {
            return first == second ? -1 : first < second ? 0 : 1;
        }
    }

    private final Mode mode;
    private final ClassicPlayer player;
    private final ClassicWitch witch;
    private final Forget forget;
    private final int size;
    private State board, memory;
    private int active, round = 1;
    private Turn last;
    private boolean playing;

    //分别建立真实牌桌和玩家记忆
    public ClassicGame(int pairs, Mode mode, Rng root, ClassicPlayer player, ClassicWitch witch) {
        size = active = pairs;
        this.mode = Objects.requireNonNull(mode);
        this.player = Objects.requireNonNull(player);
        this.witch = Objects.requireNonNull(witch);
        if (!player.supports(mode)) throw new IllegalArgumentException("玩家策略不支持该目标");
        if (!witch.supports(mode)) throw new IllegalArgumentException("魔女策略与目标不符");
        forget = player.memoryPolicy();
        board = new State(size, root.fork("deck"));
        memory = new State(size);
    }

    //获取已结算记忆的独立副本
    public State memory() { return new State(memory); }

    //返回上一回合的公开结果
    public Turn lastTurn() { return last; }

    //首对成功或全部配对时结束
    public boolean finished() { return mode == Mode.SINGLE ? active < size : active == 0; }

    //检查玩家选择，再由魔女决定展示来源
    private Card show(State table, State seen, int target, List<Integer> legal, int first) {
        if (!legal.contains(target)) throw new IllegalArgumentException("选牌位置非法");
        var sources = table.sources(target);
        if (witch instanceof WitchView view) {
            view.target(new State(seen), new State(table), target, sources.size() == 1);
        }
        int source = sources.size() == 1 ? target
                : witch.chooseSource(new State(table), target, sources, first);
        table.swap(target, source);
        Card card = table.show(target);
        int previous = seen.partner(target);
        seen.observe(card);
        if (forget != null) forget.observe(seen, target, previous);
        if (player instanceof View view) view.reveal(new State(seen), null, card);
        if (witch instanceof WitchView view) view.reveal(new State(seen), new State(table), card);
        return card;
    }

    //先后完成两次选牌与观察，成功结算后提交两份牌桌
    public boolean playOneTurn() {
        if (playing || finished()) throw new IllegalStateException("不能开始新回合");
        playing = true;
        try {
            State table = new State(board), seen = new State(memory);
            var all = table.active();
            int a = player.choose(new State(seen), all, 0);
            Card first = show(table, seen, a, all, 0);
            var rest = all.stream().filter(i -> i != a).toList();
            int b = player.choose(new State(seen), rest, a);
            Card second = show(table, seen, b, rest, a);

            //秘密交换不改变玩家看到的两张牌和关联
            boolean matched = first.value() == second.value();
            table.finish(a, b, matched, true);
            if (!matched && witch.swapAfterMiss()) table.swap(a, b);
            seen.finish(a, b, matched, true);
            if (forget != null) forget.finish(seen);
            board = table;
            memory = seen;
            if (matched) active--;
            last = new Turn(round, first, second, matched, active);
            if (!finished()) round++;
            player.result(last);
            return matched;
        } finally {
            playing = false;
        }
    }

    //完整对局返回实际使用的回合数
    public int run() {
        while (!finished()) playOneTurn();
        return round;
    }

    //保留已有的双人调用方式
    public static Result duel(int pairs, Mode mode, Rng root, Side a, Side b) {
        return duel(pairs, mode, root, a, seed -> b.player(), seed -> b.witch());
    }

    //对手按当局分支创建，确保洗牌和策略使用同一局种子
    public static Result duel(int pairs, Mode mode, Rng root, Side a,
            Function<Rng, ClassicPlayer> player, Function<Rng, ClassicWitch> witch) {
        Rng one = root.fork("witch_bot"), two = root.fork("player_bot");
        int first = new ClassicGame(pairs, mode, one, a.player(), witch.apply(one)).run();
        int second = new ClassicGame(pairs, mode, two, player.apply(two), a.witch()).run();
        return new Result(first, second);
    }
}