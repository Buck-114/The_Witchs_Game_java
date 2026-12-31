package witch.modes.fatebattle;

import java.util.*;
import java.util.stream.IntStream;
import witch.modes.common.State;
import static witch.modes.fatebattle.FateConfig.*;

//====================玩家与输入====================

public final class FatePlayer {
    @FunctionalInterface
    public interface Input {
        //返回候选项从零开始的下标，记忆仅属于当前席位
        int choose(String action, List<?> options, FateView view, State memory);

        //只向发动者报告窥视结果
        default void peek(State.Card card) {}
    }

    final int seat;
    final Input input;
    final int[] slots = new int[SLOTS.size()];

    State memory = new State(PAIRS);

    int hp = MAX_HP, dust = INITIAL_DUST;
    int shield, peeks, bonus, extra, purchases;

    //按席位建立互不共享的角色
    FatePlayer(int seat, Input input) {
        this.seat = seat;
        this.input = Objects.requireNonNull(input);
    }

    //复制牌位并导出公开资源
    Status status() {
        return new Status(
                hp, shield, dust, peeks, bonus, extra, purchases,
                Arrays.stream(slots).boxed().toList()
        );
    }

    //统一校验所有操作
    <T> T ask(String action, List<T> options, FateView view) {
        if (options.isEmpty()) {
            throw new IllegalStateException(action+"没有候选项");
        }

        int index = input.choose(
                action, List.copyOf(options), view, new State(memory)
        );

        if (index < 0 || index >= options.size()) {
            throw new IllegalArgumentException(action+"选择无效");
        }

        return options.get(index);
    }

    //====================资源与行动====================

    //回复生命
    void heal(int n) {
        hp = Math.min(MAX_HP, hp+n);
    }

    //增加星尘
    void gainDust(int n) {
        dust = Math.min(MAX_DUST, dust+n);
    }

    //增加护盾
    void gainShield(int n) {
        shield = Math.min(MAX_SHIELD, shield+n);
    }

    //减少护盾
    void breakShield(int n) {
        shield = Math.max(0, shield-n);
    }

    //生命支付绕过护盾且不能致死
    void pay(int n) {
        if (n < 0 || hp <= n) {
            throw new IllegalArgumentException("无法支付生命");
        }

        hp -= n;
    }

    //先扣护盾，再扣生命
    void damage(int n) {
        int blocked = Math.min(shield, n);

        shield -= blocked;
        hp = Math.max(0, hp-(n-blocked));
    }

    //所有目标共用同一次增伤
    void attack(List<FatePlayer> targets, int n) {
        for (FatePlayer target : targets) {
            target.damage(n+bonus);
        }

        bonus = 0;
    }

    //根据当前资源和连续行动次数生成可用技能
    String skill(FateView view) {
        var options = new ArrayList<>(List.of("翻牌"));

        if (view.chain()+extra < MAX_CHAIN && dust >= purchases+1) {
            options.add("追加");
        }

        if (peeks > 0 || dust >= PEEK_COST) {
            options.add("窥视");
        }

        if (hp < MAX_HP && dust >= HEAL_COST) {
            options.add("回复");
        }

        if (dust >= SHUFFLE_COST) {
            options.add("洗牌");
        }

        return ask("技能", options, view);
    }

    //支付技能代价，优先消耗免费窥视
    void use(String skill) {
        switch (skill) {
            case "追加" -> {
                purchases++;
                dust -= purchases;
                extra++;
            }

            case "窥视" -> {
                if (peeks > 0) peeks--;
                else dust -= PEEK_COST;
            }

            case "回复" -> {
                dust -= HEAL_COST;
                heal(HEAL_AMOUNT);
            }

            case "洗牌" -> dust -= SHUFFLE_COST;

            default -> throw new IllegalArgumentException("未知技能");
        }
    }

    //====================牌位与裁判====================

    //只允许空牌位，正位立即发放一次额外行动
    int place(int value, FateView view) {
        var empty = IntStream.range(0, slots.length)
                .filter(i -> slots[i] == 0)
                .boxed()
                .toList();

        int slot = ask("牌位", empty, view);

        slots[slot] = value;

        if (slot == home(value)) extra++;

        return slot;
    }

    //逆位牌位独立确认，返回是否需要额外公开牌面
    boolean slotEffect(int slot, boolean upright, FateView view) {
        if (!upright) {
            int cost = LIFE_COST.get(slot);

            if (hp <= cost || (slot == 2 && view.uncertain().isEmpty())) {
                return false;
            }

            if (!ask("逆位牌位", List.of(false, true), view)) {
                return false;
            }

            pay(cost);
        }

        int n = (upright ? UPRIGHT : REVERSED).get(slot);

        if (slot == 0) gainShield(n);
        else if (slot == 1) bonus += n;
        else peeks += n;

        return slot == 2 && !upright;
    }

    //裁判结束后将剩余额外行动转为有限护盾
    void finishJudgment() {
        Arrays.fill(slots, 0);

        gainShield(Math.min(extra, SHIELD_REFUND));

        extra = 0;
    }
}