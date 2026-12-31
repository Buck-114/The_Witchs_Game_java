package witch.modes.fatebattle;

import java.util.*;

import static java.util.List.of;
import static witch.modes.fatebattle.Effect.Op.*;

//====================大阿卡纳====================

public record Effect(int value, boolean upright) {
    public record Cast(int turn, int seat, Effect effect, Integer target) {}

    private record Step(Op op, int n) {}

    private record Card(String name, List<Step> up, List<Step> down) {}

    private static final int WHEEL = 11, WORLD = 22;

    //====================效果类型====================

    enum Op {
        PAY("支付生命"),
        EXTRA("追加行动"),
        DUST("星尘"),
        PEEK("免费窥视"),
        HEAL("治疗"),
        SHIELD("护盾"),
        HIT("单攻"),
        BONUS("增伤"),
        BREAK("破盾"),
        DRAIN("削尘"),
        SHUFFLE("洗牌"),

        ENEMY_DUST("敌方星尘"),
        ENEMY_HEAL("敌方治疗"),
        ENEMY_SHIELD("敌方护盾"),
        ENEMY_LOSS("敌方失血"),
        ENEMY_BREAK("敌方破盾"),

        ALL_LOSS("全体失血"),
        ALL_BREAK("全体破盾"),
        AREA("群攻");

        final String label;

        //保留每项操作的牌面说明
        Op(String label) {
            this.label = label;
        }

        //每一项保持原有效果的执行顺序
        Step n(int amount) {
            return new Step(this, amount);
        }
    }

    //====================塔罗牌配置====================

    private static final List<Card> CARDS = of(

        //0 愚者
        new Card(
                "愚者",
                of(EXTRA.n(1)),
                of(PAY.n(1), EXTRA.n(2))
        ),

        //1 魔术师
        new Card(
                "魔术师",
                of(DUST.n(2)),
                of(PAY.n(1), DUST.n(3))
        ),

        //2 女祭司
        new Card(
                "女祭司",
                of(PEEK.n(2)),
                of(ENEMY_DUST.n(1), PEEK.n(3))
        ),

        //3 皇后
        new Card(
                "皇后",
                of(HEAL.n(2)),
                of(ENEMY_HEAL.n(1), HEAL.n(4))
        ),

        //4 皇帝
        new Card(
                "皇帝",
                of(SHIELD.n(2)),
                of(PAY.n(1), SHIELD.n(4))
        ),

        //5 教皇
        new Card(
                "教皇",
                of(HEAL.n(1), DUST.n(1)),
                of(ENEMY_DUST.n(1), HEAL.n(2), DUST.n(2))
        ),

        //6 恋人
        new Card(
                "恋人",
                of(HEAL.n(1), SHIELD.n(1)),
                of(ENEMY_SHIELD.n(1), HEAL.n(2), SHIELD.n(2))
        ),

        //7 战车
        new Card(
                "战车",
                of(HIT.n(2)),
                of(PAY.n(2), HIT.n(4))
        ),

        //8 力量
        new Card(
                "力量",
                of(BONUS.n(1)),
                of(PAY.n(2), BONUS.n(2))
        ),

        //9 隐者
        new Card(
                "隐者",
                of(PEEK.n(1), SHIELD.n(1)),
                of(PAY.n(1), PEEK.n(2), SHIELD.n(2))
        ),

        //10 命运之轮
        new Card(
                "命运之轮",
                of(),
                of()
        ),

        //11 正义
        new Card(
                "正义",
                of(BREAK.n(2), HIT.n(1)),
                of(PAY.n(1), BREAK.n(4), HIT.n(2))
        ),

        //12 倒吊人
        new Card(
                "倒吊人",
                of(PEEK.n(1), DUST.n(1)),
                of(PAY.n(1), EXTRA.n(1), DUST.n(1))
        ),

        //13 死神
        new Card(
                "死神",
                of(ENEMY_LOSS.n(1)),
                of(ALL_LOSS.n(2))
        ),

        //14 节制
        new Card(
                "节制",
                of(HEAL.n(1), PEEK.n(1)),
                of(ENEMY_HEAL.n(1), HEAL.n(3), PEEK.n(2))
        ),

        //15 恶魔
        new Card(
                "恶魔",
                of(DRAIN.n(1), DUST.n(1)),
                of(PAY.n(2), DRAIN.n(2), BONUS.n(1))
        ),

        //16 塔
        new Card(
                "塔",
                of(ENEMY_BREAK.n(2)),
                of(ALL_BREAK.n(4), AREA.n(1))
        ),

        //17 星星
        new Card(
                "星星",
                of(DUST.n(1), SHIELD.n(1)),
                of(ENEMY_DUST.n(1), DUST.n(2), SHIELD.n(2))
        ),

        //18 月亮
        new Card(
                "月亮",
                of(PEEK.n(1), DUST.n(1)),
                of(SHUFFLE.n(1), PEEK.n(3))
        ),

        //19 太阳
        new Card(
                "太阳",
                of(AREA.n(1)),
                of(PAY.n(2), AREA.n(2))
        ),

        //20 审判
        new Card(
                "审判",
                of(BONUS.n(1), SHIELD.n(1)),
                of(ENEMY_SHIELD.n(1), BONUS.n(2))
        ),

        //21 世界
        new Card(
                "世界",
                of(),
                of()
        )
    );

    //====================效果查询====================

    //返回塔罗牌名
    public static String name(int value) {
        return CARDS.get(value-1).name;
    }

    //用于世界选项及特效日志
    @Override
    public String toString() {
        return name(value)+(upright ? "正位" : "逆位");
    }

    //查询指定方向的操作
    private List<Step> steps() {
        Card card = CARDS.get(value-1);

        return upright ? card.up : card.down;
    }

    //效果说明和结算共用同一张表
    public String description() {
        if (value == WHEEL) {
            return "随机复制一张同向塔罗效果";
        }

        if (value == WORLD) {
            return upright
                    ? "从两项效果中选择一项"
                    : "依次发动正位和逆位效果";
        }

        return String.join(
                " · ",
                steps().stream()
                        .map(s -> s.op.label+" "+s.n)
                        .toList()
        );
    }

    //失血允许致死，只有支付需要事先校验
    public int cost() {
        return steps().stream()
                .filter(s -> s.op == PAY)
                .mapToInt(Step::n)
                .sum();
    }

    //复制到洗牌效果时也清空辅助记忆
    public boolean shuffles() {
        return steps().stream()
                .anyMatch(s -> s.op == SHUFFLE);
    }

    //支付后至少留一点生命
    private boolean allowed(FatePlayer p) {
        return p.hp > cost();
    }

    //排除递归复制，按牌值升序建立可支付的候选池
    private static Effect draw(FateGame game, FatePlayer p, boolean up) {
        List<Effect> pool = new ArrayList<>();

        for (int i = 1; i <= CARDS.size(); i++) {
            Effect effect = new Effect(i, up);

            if (i != WHEEL && i != WORLD && effect.allowed(p)) {
                pool.add(effect);
            }
        }

        return game.witch.effect.choice(pool);
    }

    //====================效果结算====================

    //逆位特效独立确认，世界先抽取两个方向再决定执行顺序
    void resolve(FateGame game, FatePlayer p) {
        if (!allowed(p)) return;

        if (!upright && !p.ask(
                "逆位特效",
                of(false, true),
                game.view()
        )) return;

        List<Effect> effects = switch (value) {
            case WHEEL -> of(draw(game, p, upright));

            case WORLD -> {
                var options = of(
                        draw(game, p, true),
                        draw(game, p, false)
                );

                yield upright
                        ? of(p.ask("世界", options, game.view()))
                        : options;
            }

            default -> of(this);
        };

        for (Effect effect : effects) {
            effect.execute(game, p);
        }
    }

    //同一张牌的单体操作锁定同一目标
    private void execute(FateGame game, FatePlayer p) {
        var seats = game.living(p.seat);

        var enemies = game.targets(seats);

        FatePlayer target = null;

        if (!seats.isEmpty() && steps().stream().anyMatch(
                s -> s.op == HIT || s.op == BREAK || s.op == DRAIN
        )) {
            game.emit("特效目标", this);

            target = game.players.get(
                    p.ask("目标", seats, game.view())
            );
        }

        Cast cast = new Cast(
                game.turn,
                p.seat,
                this,
                target == null ? null : target.seat
        );

        game.log.add(cast);

        for (Step step : steps()) {
            int n = step.n;

            switch (step.op) {
                case PAY -> p.pay(n);

                case EXTRA -> p.extra += n;

                case DUST -> p.gainDust(n);

                case PEEK -> p.peeks += n;

                case HEAL -> p.heal(n);

                case SHIELD -> p.gainShield(n);

                case BONUS -> p.bonus += n;

                case SHUFFLE -> game.witch.shuffle(game.players);

                case HIT -> {
                    if (target != null) {
                        p.attack(of(target), n);
                    }
                }

                case BREAK -> {
                    if (target != null) {
                        target.breakShield(n);
                    }
                }

                case DRAIN -> {
                    if (target != null) {
                        target.dust = Math.max(0, target.dust-n);
                    }
                }

                case AREA -> {
                    if (!enemies.isEmpty()) {
                        p.attack(enemies, n);
                    }
                }

                case ENEMY_DUST ->
                        enemies.forEach(t -> t.gainDust(n));

                case ENEMY_HEAL ->
                        enemies.forEach(t -> t.heal(n));

                case ENEMY_SHIELD ->
                        enemies.forEach(t -> t.gainShield(n));

                case ENEMY_LOSS, ALL_LOSS -> {
                    enemies.forEach(
                            t -> t.hp = Math.max(0, t.hp-n)
                    );

                    if (step.op == ALL_LOSS) {
                        p.hp = Math.max(0, p.hp-n);
                    }
                }

                case ENEMY_BREAK, ALL_BREAK -> {
                    enemies.forEach(t -> t.breakShield(n));

                    if (step.op == ALL_BREAK) {
                        p.breakShield(n);
                    }
                }
            }
        }

        game.emit("塔罗", cast);
    }
}