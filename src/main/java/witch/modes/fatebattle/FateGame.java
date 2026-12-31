package witch.modes.fatebattle;

import java.util.*;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import witch.modes.common.Rng;
import witch.modes.common.State.Card;

import static witch.modes.fatebattle.FateConfig.*;

//====================命运对决====================

public final class FateGame {
    public record Event(String name, List<?> data, FateView view) {}

    final List<FatePlayer> players;
    final FateWitch witch;
    final List<Effect.Cast> log = new ArrayList<>();

    private final List<Integer> order;
    private final Deque<Integer> pending;
    private final List<Card> opened = new ArrayList<>();

    private Consumer<Event> listener;

    private int round = 1, current = -1;
    private int chain, remaining = PAIRS;

    private boolean extra, playing, interrupted;

    int turn;

    //开局只随机排列一次基础行动顺序
    public FateGame(Rng root, FatePlayer.Input... inputs) {
        int count = inputs.length;

        if (count < 2 || count > 4) {
            throw new IllegalArgumentException("命运对决需要二至四人");
        }

        players = IntStream.range(0, count)
                .mapToObj(i -> new FatePlayer(i, inputs[i]))
                .toList();

        witch = new FateWitch(root);

        int[] seats = IntStream.range(0, count).toArray();

        root.fork("order").shuffle(seats);

        order = Arrays.stream(seats).boxed().toList();

        pending = new ArrayDeque<>(order);
    }

    //绑定公开事件接收方
    public void onEvent(Consumer<Event> listener) {
        this.listener = listener;
    }

    //事件只携带公开快照
    void emit(String name, Object... data) {
        if (listener != null) {
            listener.accept(new Event(name, List.of(data), view()));
        }
    }

    //按席位编号筛选存活者
    List<Integer> living(int exclude) {
        return players.stream()
                .filter(p -> p.hp > 0 && p.seat != exclude)
                .map(p -> p.seat)
                .toList();
    }

    //将目标编号转换为同一次结算使用的名单
    List<FatePlayer> targets(List<Integer> seats) {
        return seats.stream().map(players::get).toList();
    }

    //行动全部完成后才判断终局
    public boolean finished() {
        return !playing && !interrupted
                && (remaining == 0 || living(-1).size() <= 1);
    }

    //返回并列最高生命的存活者，全灭时返回空列表
    public List<Integer> winners() {
        if (!finished()) {
            throw new IllegalStateException("尚未结束");
        }

        int highest = players.stream()
                .mapToInt(p -> p.hp)
                .max()
                .orElseThrow();

        return living(-1).stream()
                .filter(i -> players.get(i).hp == highest)
                .toList();
    }

    //本行动翻开的牌不能再选
    private List<Integer> available() {
        return witch.board.active().stream()
                .filter(i -> opened.stream().noneMatch(c -> c.pos() == i))
                .toList();
    }

    //导出行动队列、角色资源和公开效果
    public FateView view() {
        return new FateView(
                round,
                turn,
                current,
                extra,
                chain,
                remaining,
                order,
                List.copyOf(pending),
                players.stream().map(FatePlayer::status).toList(),
                List.copyOf(opened),
                witch.board.uncertain(),
                List.copyOf(log)
        );
    }

    //====================行动调度====================

    //追加行动优先，轮次刷新仅作用于存活席位
    private FatePlayer next() {
        int previous = current;

        var alive = living(-1);

        extra = alive.contains(previous)
                && players.get(previous).extra > 0;

        if (!extra) {
            while (!pending.isEmpty() && !alive.contains(pending.peek())) {
                pending.remove();
            }

            if (pending.isEmpty()) {
                round++;

                for (int i : order) {
                    if (alive.contains(i)) pending.add(i);
                }

                for (FatePlayer p : targets(alive)) {
                    p.gainDust(ROUND_DUST);
                    p.purchases = 0;
                }
            }

            current = pending.remove();
        }

        turn++;

        chain = current == previous ? chain+1 : 1;

        FatePlayer p = players.get(current);

        if (extra) p.extra--;
        else p.breakShield(1);

        emit("行动开始");

        return p;
    }

    //仅在首翻前连续使用技能，窥视位置和结果不广播
    private void skills(FatePlayer p) {
        while (true) {
            String skill = p.skill(view());

            if (skill.equals("翻牌")) return;

            int pos = skill.equals("窥视")
                    ? p.ask("窥视", available(), view())
                    : 0;

            p.use(skill);

            if (pos != 0) witch.peek(p, pos);

            if (skill.equals("洗牌")) {
                witch.shuffle(players);
            }

            emit("技能生效", skill);
        }
    }

    //公开翻牌和未来逆位共享观察流程
    private Card show(int pos, boolean reveal) {
        Card card = witch.board.show(pos);

        if (!reveal) opened.add(card);

        for (FatePlayer p : players) {
            p.memory.observe(card);
        }

        emit(reveal ? "公开揭示" : "翻牌", card);

        return card;
    }

    //====================裁判与攻击====================

    //裁判先处理组合奖励，返回可献祭生命上限
    private int judge(FatePlayer p) {
        var enemies = targets(living(current));

        if (p.hp == 0 || enemies.isEmpty()) return 0;

        int count = 0;

        for (int i = 0; i < p.slots.length; i++) {
            if (home(p.slots[i]) == i) count++;
        }

        int reward = count == p.slots.length
                ? FULL_UPRIGHT_BONUS
                : 0;

        int damage = JUDGMENT
                +count
                +reward
                +Combos.resolve(p, enemies);

        emit("裁判", count, damage+p.bonus);

        p.attack(enemies, damage);

        return Math.min(p.slots.length-count, p.hp-1);
    }

    //裁判后重新计算存活目标，普通攻击与献祭共用目标
    private void attack(FatePlayer p, int limit) {
        var seats = living(current);

        if (p.hp == 0 || seats.isEmpty()) return;

        emit("准备攻击", limit);

        int seat = p.ask("目标", seats, view());

        FatePlayer target = players.get(seat);

        int amount = 0;

        if (limit > 0) {
            amount = p.ask(
                    "献祭",
                    IntStream.rangeClosed(0, limit).boxed().toList(),
                    view()
            );

            p.pay(amount);
        }

        int damage = ATTACK+p.bonus+amount*SACRIFICE_DAMAGE;

        emit("锁定", seat, damage, amount);

        Status before = target.status();

        p.attack(List.of(target), ATTACK);

        target.damage(amount*SACRIFICE_DAMAGE);

        emit("命中", seat, damage, before);
    }

    //依次结算牌位、塔罗、裁判、普通攻击和补偿
    private void settle(FatePlayer p, int value) {
        int slot = p.place(value, view());

        boolean upright = slot == home(value);

        boolean reveal = p.slotEffect(slot, upright, view());

        emit("放置", slot, upright);

        if (reveal) {
            show(witch.revealPosition(), true);
        }

        new Effect(value, upright).resolve(this, p);

        boolean full = Arrays.stream(p.slots)
                .noneMatch(v -> v == 0);

        int limit = full ? judge(p) : 0;

        attack(p, limit);

        if (full && p.hp > 0) {
            p.finishJudgment();

            emit("清空牌阵");
        }
    }

    //====================完整行动====================

    //每次只处理一次行动，回调异常时禁止重复结算
    public boolean playOneTurn() {
        if (playing || interrupted || finished()) {
            throw new IllegalStateException("不能开始行动");
        }

        playing = true;

        try {
            FatePlayer p = next();

            skills(p);

            Card a = show(
                    p.ask("翻牌", available(), view()),
                    false
            );

            Card b = show(
                    p.ask("翻牌", available(), view()),
                    false
            );

            boolean matched = a.value() == b.value();

            witch.finish(a.pos(), b.pos(), matched);

            for (FatePlayer observer : players) {
                observer.memory.finish(
                        a.pos(),
                        b.pos(),
                        matched,
                        true
                );
            }

            emit("收牌", matched);

            if (matched) {
                remaining--;

                settle(p, a.value());
            }

            //裁判优先转盾，第三次行动剩余追加合计只折一次星尘
            if (chain >= MAX_CHAIN && p.extra > 0) {
                p.gainDust(OVERFLOW_DUST);

                p.extra = 0;
            }

            opened.clear();

            return matched;

        } catch (RuntimeException ex) {
            interrupted = true;

            throw ex;

        } finally {
            playing = false;
        }
    }

    //连续执行到胜负确定
    public List<Integer> run() {
        while (!finished()) playOneTurn();

        return winners();
    }
}