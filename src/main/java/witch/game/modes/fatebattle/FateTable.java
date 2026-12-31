package witch.game.modes.fatebattle;

import java.awt.Graphics2D;
import java.math.BigInteger;
import java.util.*;
import java.util.function.Consumer;
import witch.game.App;
import witch.game.scenes.*;
import witch.modes.common.*;
import witch.modes.common.State.Card;
import witch.modes.fatebattle.*;
import static java.awt.event.KeyEvent.*;
import static java.lang.Math.*;
import static witch.modes.fatebattle.FateConfig.*;

//====================命运对决牌桌====================

public final class FateTable implements Scene, FatePlayer.Input {
    record Button(
            int x,
            int y,
            int w,
            String text,
            boolean on,
            boolean enabled,
            Runnable run
    ) {}

    static final List<String> NAMES =
            List.of("日曜", "月影", "晨星", "暮隐");

    static final double FLIP = 0.26;
    static final double CLOSE = 0.32;
    static final double JUDGE = 3.6;

    private static final int[] KEYS = {
            VK_M, VK_SPACE, VK_R, VK_N, VK_ESCAPE
    };

    private final App app;
    private final Ready ready;
    private final InteractiveTable session;
    private final Map<String, Object> config;

    private final Map<String, Object> follow = new HashMap<>();
    private final List<?> bots;
    private final boolean shared;
    private final FatePanel panel;
    private final double observation;

    private final State common = new State(PAIRS);

    private BigInteger seed;

    List<?> choices = List.of();

    private boolean waiting;
    private boolean peeking;
    private double duration;

    final List<Button> buttons = new ArrayList<>();
    final int[] hand = new int[2*PAIRS+1];

    State known = common;
    FateView view;
    Effect spell;

    List<?> data = List.of();

    String page = "发牌";
    String result;

    int actor;
    int focus;
    int slot;
    int target;
    int limit;
    int bet;
    int cursor;

    boolean paused;
    boolean assist;
    boolean slotOn;
    boolean effectOn;

    double elapsed;
    double timer;

    //保留准备页设置，同屏真人每次换手先遮住私有信息
    public FateTable(
            App app,
            Ready ready,
            Map<String, Object> config,
            InteractiveTable session
    ) {
        this.app = app;
        this.ready = ready;
        this.config = config;
        this.session = session;

        bots = (List<?>)config.get("bots");
        shared = bots.contains(-1);

        observation = ((Number)config.get("obs_time")).doubleValue();

        assist = Boolean.TRUE.equals(config.get("assist"));

        panel = new FatePanel(this, app.art);
    }

    //判断当前行动是否由真人操作
    boolean local() {
        return actor == 0 || (int)bots.get(actor-1) < 0;
    }

    //====================对局启动====================

    //真人和电脑共用原有规则与公开事件
    public String play(Rng random) {
        var root = config.containsKey("seed")
                ? new Rng(new BigInteger(config.get("seed").toString()))
                : random;

        var seats = new FatePlayer.Input[(int)config.get("players")];

        seats[0] = this;

        for (int i = 1; i < seats.length; i++) {
            int level = (int)bots.get(i-1);

            seats[i] = level < 0
                    ? this
                    : new FateBot(root, i, level);
        }

        var game = new FateGame(root, seats);

        session.request(() -> {
            seed = root.seed();

            panel.arrange(root.fork("spread"));

            view = game.view();

            session.reply(0);
        });

        game.onEvent(
                e -> session.request(() -> event(e))
        );

        var winners = game.run().stream()
                .map(NAMES::get)
                .toList();

        return winners.isEmpty()
                ? "全员出局"
                : String.join("、", winners)+" 获胜";
    }

    //每次更新公开数值只产生一次变化提示
    private void snapshot(FateView next) {
        panel.changes(view, next);

        view = next;
        actor = view.current();
    }

    //仅当前页面持有一次答复权
    private void show(String name, double seconds) {
        page = name;
        timer = 0;
        duration = seconds;
        waiting = true;
        cursor = 0;

        buttons.clear();
    }

    //公开观察同步至公共记忆和正在使用的真人记忆
    private void both(Consumer<State> change) {
        change.accept(common);

        if (known != common) {
            change.accept(known);
        }
    }

    //洗牌保留空位，清除剩余牌的确定值与关联
    private void forget(State state) {
        var positions = new HashSet<Integer>();

        for (int pos : state.active()) {
            if (state.partner(pos) > 0) {
                positions.add(pos);
            }
        }

        state.forget(positions);
    }

    //====================规则通知====================

    //不在界面推断伤害或重新发起攻击
    private void event(FateGame.Event e) {
        int previous = view.current();

        snapshot(e.view());

        var data = e.data();

        switch (e.name()) {
            case "行动开始" -> {
                follow.clear();

                spell = null;
                limit = -1;

                if (shared) known = common;

                if (shared && local() && previous != actor) {
                    show("交接", 0);

                    button(
                            720, 520, 270,
                            "已接手",
                            true, true,
                            () -> reply(0)
                    );
                } else {
                    show("行动开始", 1.05);
                }
            }

            case "技能生效" -> {
                if (data.getFirst().equals("洗牌")) {
                    both(this::forget);
                }

                if (local() && data.getFirst().equals("窥视")) {
                    session.reply(0);
                } else {
                    show(e.name(), 1.5);
                }
            }

            case "翻牌" -> {
                boolean first = view.opened().size() == 1;

                flip(
                        first ? "翻开第一张" : "翻开第二张",
                        (Card)data.getFirst(),
                        FLIP+(first && !local() ? 0.85 : 0)
                );
            }

            case "公开揭示" -> flip(
                    e.name(),
                    (Card)data.getFirst(),
                    FLIP+observation+CLOSE
            );

            case "收牌" -> show(
                    (boolean)data.getFirst()
                            ? "配对成功"
                            : "配对失败",
                    observation+CLOSE
            );

            case "特效目标" -> {
                spell = (Effect)data.getFirst();
                limit = -1;

                session.reply(0);
            }

            case "放置" -> {
                if (local()) {
                    session.reply(0);
                } else {
                    show(e.name(), 1.25);
                }
            }

            case "塔罗" -> {
                if (((Effect.Cast)data.getFirst()).effect().shuffles()) {
                    both(this::forget);
                }

                show(e.name(), 1.9);
            }

            case "裁判" -> show(e.name(), JUDGE);

            case "准备攻击" -> {
                limit = (int)data.getFirst();

                if (local()) {
                    session.reply(0);
                } else {
                    show(e.name(), 0.78);
                }
            }

            case "命中" -> show(e.name(), 1.9);

            case "锁定", "清空牌阵" -> show(e.name(), 1.25);

            default -> throw new IllegalArgumentException(e.name());
        }

        if (waiting) this.data = data;
    }

    //====================翻牌与观察====================

    //在原位置连续翻牌，第一张保留至配对结束
    private void flip(
            String name,
            Card card,
            double seconds
    ) {
        focus = card.pos();
        hand[focus] = card.value();

        show(name, seconds);
    }

    //只有窥视者接收位置和牌面
    @Override
    public void peek(Card card) {
        session.request(
                () -> flip(
                        "私人窥视",
                        card,
                        FLIP+observation+CLOSE
                )
        );
    }

    //收牌进度只作用在当前翻开的牌上
    double closing() {
        return switch (page) {
            case "配对成功", "配对失败",
                    "私人窥视", "公开揭示" ->
                    clamp((timer-duration+CLOSE)/CLOSE, 0, 1);

            default -> 0;
        };
    }

    //翻完才更新记忆，配对结束才移除或建立关联
    @Override
    public void update(double dt) {
        if (paused || result != null) return;

        elapsed += dt;

        if (!waiting || duration == 0) return;

        double before = timer;

        timer = min(duration, timer+dt);

        if (
                focus != 0
                && before < FLIP
                && timer >= FLIP
        ) {
            var card = new Card(focus, hand[focus]);

            if (page.equals("私人窥视")) {
                known.observe(card);
            } else {
                both(state -> state.observe(card));
            }
        }

        if (timer < duration) return;

        focus = 0;

        if (
                page.equals("配对成功")
                || page.equals("配对失败")
        ) {
            var pair = view.opened();

            both(s -> s.finish(
                    pair.getFirst().pos(),
                    pair.getLast().pos(),
                    (boolean)data.getFirst(),
                    true
            ));

            Arrays.fill(hand, 0);
        } else if (
                page.equals("私人窥视")
                || page.equals("公开揭示")
        ) {
            Arrays.fill(hand, 0);
        }

        reply(0);
    }

    //====================输入与连续确认====================

    //将实际值转换为本次合法列表内的下标
    private int index(List<?> options, Object value) {
        int i = options.indexOf(value);

        if (i < 0) {
            throw new IllegalStateException("无效选项 "+value);
        }

        return i;
    }

    //一次确认中的后续选择沿用本次决定，仍交给规则逐项校验
    @Override
    public int choose(
            String action,
            List<?> options,
            FateView v,
            State memory
    ) {
        return session.request(() -> {
            if (follow.containsKey(action)) {
                session.reply(
                        index(options, follow.remove(action))
                );

                return;
            }

            snapshot(v);

            known = memory;
            choices = options;

            peeking = false;
            slotOn = false;
            effectOn = false;

            show(action, 0);

            switch (action) {
                case "牌位" -> {
                    slot = options.contains(home(card()))
                            ? home(card())
                            : (int)options.getFirst();
                }

                case "目标" -> {
                    target = (int)options.getFirst();
                    bet = 0;
                }

                case "技能", "翻牌", "世界" -> {}

                default -> throw new IllegalStateException(
                        "缺少确认 "+action
                );
            }

            controls();
        });
    }

    //先锁定旧页面，等待下一次通知
    private void reply(int value) {
        if (!waiting) return;

        waiting = false;
        cursor = 0;

        session.reply(value);
    }

    //提交实际选项
    private void submit(Object value) {
        reply(index(choices, value));
    }

    //当前获得的实体牌
    int card() {
        return view.opened().getFirst().value();
    }

    //当前角色的资源
    Status hero() {
        return view.players().get(actor);
    }

    //显示正逆位和对应牌面效果
    Effect effect() {
        return new Effect(card(), slot == home(card()));
    }

    //只计算主动支付的生命
    int price() {
        return (slotOn ? LIFE_COST.get(slot) : 0)
                +(effectOn ? effect().cost() : 0);
    }

    //普通攻击预览共用规则参数
    int damage() {
        return ATTACK+hero().bonus()+bet*SACRIFICE_DAMAGE;
    }

    //====================操作按钮====================

    //记录按钮位置和响应方式
    private void button(
            int x,
            int y,
            int w,
            String label,
            boolean on,
            boolean enabled,
            Runnable run
    ) {
        buttons.add(
                new Button(x, y, w, label, on, enabled, run)
        );
    }

    //选项变化时同步更新可用按钮
    private void controls() {
        buttons.clear();

        cursor = 0;

        switch (page) {
            case "技能" -> {
                if (peeking) {
                    button(
                            720, 818, 260,
                            "取消窥视",
                            true, true,
                            () -> peeking = false
                    );

                    return;
                }

                int[] costs = {
                        hero().purchases()+1,
                        hero().peeks() > 0 ? 0 : PEEK_COST,
                        HEAL_COST,
                        SHUFFLE_COST
                };

                int i = 0;

                for (String skill : List.of(
                        "追加", "窥视", "回复", "洗牌"
                )) {
                    String cost = costs[i] == 0
                            ? "免费"
                            : "星尘 "+costs[i];

                    button(
                            216+i*336,
                            818,
                            282,
                            skill+"　"+cost,
                            false,
                            choices.contains(skill),
                            () -> {
                                if (skill.equals("窥视")) {
                                    peeking = true;
                                } else {
                                    submit(skill);
                                }
                            }
                    );

                    i++;
                }
            }

            case "牌位" -> placement();

            case "目标" -> targeting();

            case "世界" -> {
                for (int i = 0; i < choices.size(); i++) {
                    Effect option = (Effect)choices.get(i);

                    button(
                            548+344*i,
                            592,
                            270,
                            option.toString(),
                            false,
                            true,
                            () -> submit(option)
                    );
                }
            }
        }
    }

    //====================牌位选择====================

    //只对空位开放选择，两种逆位效果分别确认
    private void placement() {
        for (int i = 0; i < SLOTS.size(); i++) {
            int s = i;

            String label = SLOTS.get(i)
                    +(i == home(card()) ? " · 正" : " · 逆");

            button(
                    628+i*166,
                    363,
                    150,
                    label,
                    i == slot,
                    choices.contains(i),
                    () -> {
                        if (slot != s) {
                            slotOn = false;
                            effectOn = false;
                        }

                        slot = s;
                    }
            );
        }

        if (!effect().upright()) {
            boolean available =
                    slot != 2 || !view.uncertain().isEmpty();

            button(
                    720,
                    477,
                    620,
                    (slotOn ? "已选　" : "可选　")+slotText(),
                    slotOn,
                    available && LIFE_COST.get(slot) < hero().hp(),
                    () -> slotOn = !slotOn
            );

            button(
                    720,
                    541,
                    620,
                    (effectOn ? "已选　" : "可选　")
                            +effect().description(),
                    effectOn,
                    effect().cost() < hero().hp(),
                    () -> effectOn = !effectOn
            );
        }

        button(
                856,
                624,
                240,
                "放入"+SLOTS.get(slot),
                true,
                price() < hero().hp(),
                () -> {
                    follow.put("逆位牌位", slotOn);
                    follow.put("逆位特效", effectOn);

                    submit(slot);
                }
        );
    }

    //显示牌位奖励与代价
    String slotText() {
        boolean up = effect().upright();

        String text = List.of(
                "护盾", "增伤", "免费窥视"
        ).get(slot)+" +"+(up ? UPRIGHT : REVERSED).get(slot);

        if (up) {
            return text+" · 追加行动 +1";
        }

        if (slot == 2) {
            return text+(view.uncertain().isEmpty()
                    ? " · 无可揭示位置"
                    : " · 公开揭示一张");
        }

        return text+" · 支付生命 "+LIFE_COST.get(slot);
    }

    //====================攻击选择====================

    //单体特效独立选人，普通攻击即使只剩一个目标也有确认入口
    private void targeting() {
        for (int i = 0; i < choices.size(); i++) {
            int seat = (int)choices.get(i);

            button(
                    720+(2*i+1-choices.size())*112,
                    400,
                    188,
                    NAMES.get(seat),
                    target == seat,
                    true,
                    () -> {
                        if (limit < 0) {
                            submit(seat);
                        } else {
                            target = seat;
                        }
                    }
            );
        }

        if (limit < 0) return;

        if (limit > 0) {
            for (int i = 0; i <= limit; i++) {
                int n = i;

                button(
                        780+(2*i-limit)*44,
                        489,
                        68,
                        ""+n,
                        bet == n,
                        true,
                        () -> bet = n
                );
            }
        }

        button(
                720,
                624,
                275,
                "攻击 · "+damage()+" 点伤害",
                true,
                true,
                () -> {
                    if (limit > 0) {
                        follow.put("献祭", bet);
                    }

                    submit(target);
                }
        );
    }

    //====================场景交互====================

    //记录当前焦点，正数为位置，负数为按钮
    public void move(double x, double y) {
        Integer item = hit(x, y);

        cursor = item == null || item <= -100 ? 0 : item;
    }

    //技能阶段直接选择首牌，第二次只允许合法的剩余位置
    private boolean selectable(int pos) {
        return page.equals("技能") && known.partner(pos) >= 0
                || page.equals("翻牌") && choices.contains(pos);
    }

    //键盘和鼠标均遵守暂停、等待及页面边界
    @Override
    public Integer hit(double x, double y) {
        if (
                x >= 20
                && x < 1420
                && y >= 848
                && y < 885
        ) {
            return -100-(int)((x-20)/280);
        }

        if (!waiting || paused || duration != 0) {
            return null;
        }

        for (int i = 0; i < buttons.size(); i++) {
            var b = buttons.get(i);

            if (
                    b.enabled
                    && abs(x-b.x) <= b.w/2
                    && abs(y-b.y) <= 24
            ) {
                return -1-i;
            }
        }

        int pos = panel.hit(x, y);

        return pos > 0 && selectable(pos) ? pos : null;
    }

    //同一张牌的第一次点击同时决定是否使用窥视
    @Override
    public void click(int item) {
        if (item <= -100 && item > -100-KEYS.length) {
            key(KEYS[-100-item]);
            return;
        }

        if (paused || !waiting || duration != 0) return;

        if (item < 0 && -item <= buttons.size()) {
            var b = buttons.get(-item-1);

            if (!b.enabled) return;

            b.run.run();

            if (waiting) controls();
        } else if (
                item > 0
                && item < hand.length
                && selectable(item)
        ) {
            if (page.equals("技能")) {
                String action = peeking ? "窥视" : "翻牌";

                follow.put(action, item);

                submit(action);
            } else {
                submit(item);
            }
        }
    }

    //键盘只经过可操作的牌与按钮
    @Override
    public void wheel(int steps) {
        if (paused || !waiting || duration != 0) return;

        var items = new ArrayList<Integer>();

        for (int pos : known.active()) {
            if (selectable(pos)) {
                items.add(pos);
            }
        }

        for (int i = 0; i < buttons.size(); i++) {
            if (buttons.get(i).enabled) {
                items.add(-1-i);
            }
        }

        if (items.isEmpty()) return;

        int i = items.indexOf(cursor);

        cursor = items.get(
                i < 0 ? 0 : floorMod(i+steps, items.size())
        );
    }

    //重开仅复用设置和指定种子
    @Override
    public void key(int code) {
        switch (code) {
            case VK_ESCAPE -> app.change(ready);

            case VK_M -> assist = !assist;

            case VK_SPACE -> {
                if (result == null) paused = !paused;
            }

            case VK_LEFT, VK_UP -> wheel(-1);

            case VK_RIGHT, VK_DOWN -> wheel(1);

            case VK_ENTER -> {
                if (cursor == 0) wheel(1);

                click(cursor);
            }

            case VK_R, VK_N -> {
                var options = new HashMap<>(config);

                if (code == VK_R && seed != null) {
                    options.put("seed", seed);
                } else {
                    options.remove("seed");
                }

                options.put("assist", assist);

                app.change(new InteractiveTable(
                        app,
                        ready,
                        ReadyOptions.FATE,
                        options
                ));
            }
        }
    }

    //====================状态显示====================

    //把胜负或实际错误保留在终局画面上
    public void finish(String title, String info) {
        waiting = false;
        paused = false;

        buttons.clear();

        page = "终局";

        result = info == null || info.isBlank()
                ? title
                : title+" · "+info;
    }

    //将操作状态转为公开提示
    String message() {
        return switch (page) {
            case "行动开始" ->
                    view.extra() ? "追加行动开始" : "行动开始";

            case "技能" ->
                    peeking ? "请选择窥视位置" : "请选择第一张牌";

            case "技能生效" ->
                    NAMES.get(actor)+"使用了"+data.getFirst();

            case "翻牌" -> "请选择第二张牌";

            case "牌位" -> "选择命运牌位";

            case "世界" -> "世界 · 选择一项效果";

            case "目标" ->
                    limit < 0 ? "选择特效目标" : "确认普通攻击";

            case "放置" -> "牌位已定";

            case "塔罗" -> "塔罗效果";

            case "锁定" -> "锁定攻击目标";

            case "命中" -> "攻击结算";

            default -> page;
        };
    }

    //统一在事件线程绘制
    @Override
    public void draw(
            Graphics2D g,
            double width,
            double height
    ) {
        panel.draw(g);
    }
}