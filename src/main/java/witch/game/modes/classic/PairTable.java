package witch.game.modes.classic;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.math.BigInteger;
import java.util.*;
import java.util.List;
import java.util.stream.IntStream;
import witch.game.*;
import witch.game.scenes.*;
import witch.modes.classic.*;
import witch.modes.classic.ClassicGame.Mode;
import witch.modes.classic.ClassicGame.Result;
import witch.modes.classic.ClassicGame.Side;
import witch.modes.classic.ClassicGame.Turn;
import witch.modes.classic.ClassicGame.WitchView;
import witch.modes.common.*;
import witch.modes.common.State.Card;
import static java.awt.event.KeyEvent.*;
import static java.lang.Math.*;
import static witch.game.modes.classic.RoundClock.*;

//====================经典配对牌桌====================

public final class PairTable implements Scene, ClassicPlayer, ClassicGame.WitchView {
    private enum Phase {
        DEAL, CHOOSE, PLAYER, WITCH, SWAP, KEEP,
        FLIP, LOOK, CLOSE, BREAK, OVER
    }

    private record Place(int x, int y, double angle) {}

    private static final int FRAME = 14;
    private static final int BOTTOM = App.H-86;
    private static final int SIDE = (int)round(App.W*0.26);

    private static final double FLIP = 0.26;
    private static final double CLOSE = 0.32;
    private static final double THINK = 0.65;

    private final App app;
    private final Resources art;
    private final Ready ready;
    private final ReadyOptions mode;
    private final Map<String, Object> config;
    private final InteractiveTable session;
    private final ClassicGame.Mode goal;
    private final int pairs, offset;
    private final boolean duel, strict;
    private final double observation, reaction;

    private final BufferedImage[] images;
    private final Place[] places;
    private final int[] hand;
    private final double[] age;

    private ClassicGame.Result score;
    private ClassicGame.Turn last;
    private State known, board, targetMemory;
    private RoundClock clock;
    private Phase phase = Phase.DEAL;
    private List<Integer> choices = List.of();

    private boolean witch, assist, paused, matched, waiting;
    private int edge, center, width, height, turn, completed, firstTurns, step;
    private int opened, focus, cursor;
    private double timer, elapsed, mouseX = -1, mouseY = -1;
    private String error = "";

    //保存准备页配置，牌面、记忆和动画均按真实位置编号
    public PairTable(App app, Ready ready, ReadyOptions mode,
            Map<String, Object> config, InteractiveTable session) {
        this.app = app;
        art = app.art;
        this.ready = ready;
        this.mode = mode;
        this.config = config;
        this.session = session;

        duel = mode == ReadyOptions.DUEL;
        goal = "single".equals(config.get("pairing"))
                ? ClassicGame.Mode.SINGLE : ClassicGame.Mode.FULL;

        pairs = (int)config.get("n");
        offset = (int)config.getOrDefault("deck", 0);
        strict = Boolean.TRUE.equals(config.get("strict"));
        assist = Boolean.TRUE.equals(config.get("assist"));

        observation = ((Number)config.getOrDefault("obs_time", 1.2)).doubleValue();
        reaction = ((Number)config.getOrDefault("reaction", 3)).doubleValue();

        images = new BufferedImage[pairs+1];
        places = new Place[2*pairs+1];
        hand = new int[places.length];
        age = new double[places.length];
    }

    //两种身份均支持单次配对和完全配对
    public boolean supports(ClassicGame.Mode value) {
        return true;
    }

    //双人按当前对手读取难度
    private ClassicConfig level(boolean asWitch) {
        String key = duel ? asWitch ? "player_bot" : "witch_bot" : "difficulty";
        return ClassicConfig.values()[(int)config.get(key)];
    }

    //按原规则创建对手，保留两局独立的随机分支
    public void play(Rng root) {
        if (config.containsKey("seed")) {
            root = new Rng(new BigInteger(config.get("seed").toString()));
        }

        if (duel) {
            score = ClassicGame.duel(
                    pairs,
                    goal,
                    root,
                    new ClassicGame.Side(this, this),
                    seed -> {
                        start(true, seed);
                        return level(true).player(goal, seed).onTurn(this::result);
                    },
                    seed -> {
                        start(false, seed);
                        return level(false).witch(goal, seed);
                    }
            );
        } else {
            boolean asWitch = mode == ReadyOptions.WITCH;
            start(asWitch, root);
            var opponent = level(asWitch);

            ClassicPlayer player = asWitch
                    ? opponent.player(goal, root).onTurn(this::result)
                    : this;

            ClassicWitch dealer = asWitch
                    ? this
                    : opponent.witch(goal, root);

            new ClassicGame(pairs, goal, root, player, dealer).run();
        }
    }

    //换位前保存首局成绩，切换时保留辅助记忆设置
    private void start(boolean asWitch, Rng seed) {
        session.request(() -> {
            if (duel && asWitch) {
                firstTurns = turn;
                phase = Phase.BREAK;
                app.switchSides(() -> reset(true, seed));
            } else {
                reset(asWitch, seed);
            }

            session.reply(0);
        });
    }

    //建立镜像信息栏，发牌和牌阵错位使用不同随机源
    private void reset(boolean asWitch, Rng seed) {
        witch = asWitch;
        edge = witch ? SIDE : App.W-SIDE;
        center = (edge+(witch ? FRAME : App.W-FRAME))/2;

        images[0] = art.image("cards/backs/simple.png");
        String deck = offset == 1 ? "tarot" : "simple";

        for (int i = 1; i <= pairs; i++) {
            images[i] = art.image(
                    String.format(Locale.ROOT, "cards/faces/%s/%02d.png", deck, i-1)
            );
        }

        arrange(seed.fork("spread"));

        clock = new RoundClock();
        known = new State(pairs);
        board = null;

        turn = 1;
        completed = step = opened = focus = cursor = 0;
        elapsed = timer = 0;
        waiting = matched = paused = false;
        phase = Phase.DEAL;
    }

    //按最大可用牌宽选列，每排独立居中并保留轻微高低差
    private void arrange(Rng rng) {
        int count = pairs*2;
        int cols = 1;
        int field = App.W-SIDE-98;

        int cx = (witch ? edge+42 : 56)+field/2;
        int cy = 27+(BOTTOM-42)/2;

        double ratio = (double)images[0].getHeight()/images[0].getWidth();
        double size = 0;

        //遍历可能的列数，选取可容纳最大牌面的方案
        for (int c = 1; c <= count; c++) {
            double candidate = min(
                    field/(1.16*c+0.24),
                    (BOTTOM-62)/(ceilDiv(count, c)*(ratio+0.16)+0.13)
            );

            if (candidate > size) {
                cols = c;
                size = candidate;
            }
        }

        double w = size*0.955;
        width = (int)round(w);
        height = (int)round(w*ratio);
        int rows = ceilDiv(count, cols);

        //各排独立打乱高度次序
        for (int row = 0; row < rows; row++) {
            int n = min(cols, count-row*cols);
            int[] ranks = IntStream.range(0, n).toArray();
            rng.shuffle(ranks);

            for (int col = 0; col < n; col++) {
                double x = col-(n-1)/2.0;
                double u = 2*x/max(1, n-1);

                double jitter = n == 1 ? 0
                        : 0.8*(2.0*ranks[col]/(n-1)-1)
                        +0.2*(2*rng.random()-1);

                double y = (row-(rows-1)/2.0)*size*(ratio+0.16)
                        +w*(0.17*(u*u-0.5)+0.083*jitter);

                places[row*cols+col+1] = new Place(
                        (int)rint(cx+x*size*1.16),
                        (int)rint(cy+y),
                        0.085*u+0.035*(2*rng.random()-1)
                );
            }
        }
    }

    //====================规则与交互====================

    //提交一次展示或操作，规则线程等候该阶段完成
    private int ask(Phase next, Runnable setup) {
        return session.request(() -> {
            phase = next;
            timer = 0;
            waiting = true;

            setup.run();

            step = duel
                    ? 2*opened+(next == Phase.WITCH
                    || next == Phase.SWAP
                    || next == Phase.KEEP ? 1 : 0)
                    : opened;
        });
    }

    //玩家只从公开位置中选择，单人操作后直接翻牌
    public int choose(State memory, List<Integer> available, int first) {
        int pos = ask(Phase.CHOOSE, () -> {
            known = memory;
            choices = available;
        });

        if (duel) {
            ask(Phase.WITCH, () -> focus = pos);
        }

        return pos;
    }

    //魔女视角收到玩家目标，唯一来源不索取额外输入
    public void target(State memory, State table, int position, boolean forced) {
        targetMemory = memory;

        if (!duel) return;

        ask(Phase.PLAYER, () -> {
            board = table;
            known = memory;
        });

        if (forced) {
            ask(Phase.KEEP, () -> focus = position);
        }
    }

    //换牌只接受真实牌桌提供的合法来源
    public int chooseSource(State table, int target, List<Integer> sources, int first) {
        State memory = targetMemory;

        return ask(Phase.SWAP, () -> {
            known = memory;
            board = table;
            focus = target;
            choices = sources;
        });
    }

    //只在目标位置翻牌，隐藏换牌过程
    public void reveal(State memory, State table, Card card) {
        ask(Phase.FLIP, () -> {
            known = memory;
            board = table;
            hand[card.pos()] = card.value();
            age[card.pos()] = 0;
            opened++;
        });
    }

    //两张牌均已翻开后开始统一观察
    public void result(ClassicGame.Turn result) {
        ask(Phase.LOOK, () -> {
            last = result;
            matched = result.matched();
        });
    }

    //收牌完成时再移除成功配对的位置
    private void collect() {
        known.finish(last.first().pos(), last.second().pos(), matched, true);
        Arrays.fill(hand, 0);
        completed = pairs-last.remaining();

        if (completed < goalCount()) turn++;

        opened = 0;
    }

    //单次配对仅需完成一对
    private int goalCount() {
        return goal == ClassicGame.Mode.SINGLE ? 1 : pairs;
    }

    //关闭当前操作入口，防止重复提交
    private void answer(int pos) {
        waiting = false;
        choices = List.of();
        cursor = focus = 0;
        session.reply(pos);
    }

    //结算与错误提示均保留原路返回入口
    public void finish(String title, String info) {
        error = title.isEmpty() ? ""
                : info == null || info.isBlank() ? title : info;

        phase = Phase.OVER;
        paused = waiting = false;
        choices = List.of();
    }

    //选择阶段没有倒计时，魔女超时则保留目标牌
    private double duration() {
        return switch (phase) {
            case PLAYER, WITCH, KEEP -> THINK;
            case SWAP -> reaction;
            case FLIP -> FLIP;
            case LOOK -> observation;
            case CLOSE -> CLOSE;
            default -> Double.POSITIVE_INFINITY;
        };
    }

    //暂停同时冻结时钟、反应窗口、观察时间和各张牌的年龄
    public void update(double dt) {
        if (paused || !waiting || clock == null) return;

        elapsed += dt;
        clock.update(dt, turn, step, duel);
        timer += dt;

        for (int pos = 1; pos < hand.length; pos++) {
            if (hand[pos] != 0) age[pos] += dt;
        }

        if (timer < duration()) return;

        if (phase == Phase.LOOK) {
            timer = 0;
            phase = Phase.CLOSE;
        } else {
            if (phase == Phase.CLOSE) collect();

            answer(phase == Phase.SWAP ? focus : 0);
        }
    }

    //====================键盘与鼠标====================

    //悬停和点击共用同一套逻辑坐标
    public void move(double x, double y) {
        mouseX = x;
        mouseY = y;
        cursor = 0;
    }

    //将鼠标逆旋转到单牌坐标，已移除或不可选的位置不命中
    public Integer hit(double x, double y) {
        if (y >= BOTTOM+8 && y < BOTTOM+64) {
            for (int i = 0; i < 4; i++) {
                if (abs(x-App.W*(2*i+1)/8) < 120) return -1-i;
            }
        }

        if (!paused) {
            for (int pos : choices) {
                Place p = places[pos];

                double dx = x-p.x;
                double dy = y-p.y;
                double c = cos(p.angle);
                double s = sin(p.angle);

                if (abs(dx*c+dy*s) < width/2.0
                        && abs(dy*c-dx*s) < height/2.0) {
                    return pos;
                }
            }
        }

        return null;
    }

    //保留辅助开关，双人模式始终从第一局开始
    private void restart() {
        var options = new HashMap<>(config);
        options.put("assist", assist);
        options.remove("seed");

        Runnable change = () -> app.change(
                new InteractiveTable(app, ready, mode, options)
        );

        if (duel && witch) app.switchSides(change);
        else change.run();
    }

    //底栏和快捷键共用操作
    public void click(int index) {
        if (index == -1) {
            app.change(ready);
        } else if (index == -2) {
            restart();
        } else if (phase != Phase.OVER) {
            if (index == -3) assist = !assist;
            else if (index == -4) paused = !paused;
            else if (!paused && choices.contains(index)) answer(index);
        }
    }

    //方向键只遍历本次可选牌，回车在终局重新开始
    public void key(int code) {
        switch (code) {
            case VK_ESCAPE -> click(-1);
            case VK_R -> click(-2);
            case VK_M -> click(-3);
            case VK_SPACE -> click(-4);
            case VK_LEFT, VK_UP -> wheel(-1);
            case VK_RIGHT, VK_DOWN -> wheel(1);
            case VK_ENTER -> click(phase == Phase.OVER ? -2 : cursor);
        }
    }

    //没有键盘焦点时从第一张合法牌开始
    public void wheel(int steps) {
        if (paused || choices.isEmpty()) return;

        int index = choices.indexOf(cursor);

        cursor = choices.get(
                index < 0 ? 0 : floorMod(index+steps, choices.size())
        );
    }

    //====================牌面与记忆====================

    //魔女查看真实值，玩家只看已确定值或排序后的候选值
    private String mark(int pos) {
        if (witch && board != null) {
            return String.valueOf(board.value(pos)-offset);
        }

        int partner = known.partner(pos);

        if (!assist || partner <= 0) return "";

        int a = known.value(pos)-offset;
        int b = known.value(partner)-offset;

        return pos == partner
                ? String.valueOf(a)
                : min(a, b)+"/"+max(a, b);
    }

    //魔女的辅助信息展示对手记住的位置关系
    private void hints(Graphics2D g, int pos) {
        if (witch && assist) {
            art.text(g, String.valueOf(pos), 0, 14-height/2, 13, CREAM);

            int partner = known.partner(pos);

            if (partner > 0) {
                art.text(
                        g,
                        pos == partner ? "确定" : "配 "+partner,
                        0,
                        height/2-15,
                        14,
                        CREAM
                );
            }
        }

        String value = mark(pos);

        if (value.isEmpty()) return;

        int h = clamp(height/6, 17, 30);
        int y = height/4;

        g.setColor(INK);
        g.fillRoundRect(4-width/2, y-h/2, width-8, h, 6, 6);

        int size = min(h-3, max(12, width/4));
        int length = g.getFontMetrics(
                art.font.deriveFont((float)size)
        ).stringWidth(value);

        art.text(
                g,
                value,
                0,
                y,
                min(size, size*(width-10)/max(1, length)),
                GOLD
        );
    }

    //绕单牌中心翻转，严格计时仅改变已翻牌面的透明度
    private void drawCard(Graphics2D target, int pos, boolean hover) {
        Place p = places[pos];
        boolean visible = hand[pos] != 0;
        boolean front = visible;
        boolean selected = focus == pos;

        double sx = 1;
        double sy = 1;

        //成功时收缩，失败时沿原轴翻回
        if (visible && phase == Phase.CLOSE) {
            double t = min(1, timer/CLOSE);

            if (matched) {
                sx = sy = 1-t*t;
            } else {
                sx = cos(PI*t);
                front = sx > 0;
            }
        } else if (visible && age[pos] < FLIP) {
            sx = cos(PI*age[pos]/FLIP);
            front = sx < 0;
        }

        int w = max(1, (int)round(width*abs(sx)));
        int h = max(1, (int)round(height*sy));

        var g = (Graphics2D)target.create();

        g.translate(p.x, p.y);
        g.rotate(p.angle);

        if (selected || hover) g.translate(0, -6);

        //牌面阴影
        g.setColor(new Color(24, 6, 25));
        g.fillRoundRect(2-w/2, 4-h/2, w, h, 12, 12);

        //悬浮、魔女目标和配对成功高亮
        if (hover || selected || visible && phase == Phase.LOOK && matched) {
            g.setColor(hover ? CREAM : GOLD);
            g.setStroke(new BasicStroke(3));
            g.drawRoundRect(-w/2-3, -h/2-3, w+6, h+6, 14, 14);
        }

        //严格模式下每张牌分别计算观察时间
        if (front && strict) {
            float alpha = (float)clamp(
                    2-2*(age[pos]-FLIP)/observation,
                    0,
                    1
            );

            g.setComposite(AlphaComposite.SrcOver.derive(alpha));
        } else if (!visible && phase == Phase.SWAP
                && waiting && !choices.contains(pos)) {
            g.setComposite(AlphaComposite.SrcOver.derive(105/255f));
        }

        g.drawImage(
                images[front ? hand[pos] : 0],
                -w/2,
                -h/2,
                w,
                h,
                null
        );

        g.setComposite(AlphaComposite.SrcOver);

        //玩家指定的目标位置
        if (selected) {
            star(g, 0, -height/2-8, 10);
            g.setStroke(new BasicStroke(1));
            g.drawRoundRect(
                    -width/2-6,
                    -height/2-6,
                    width+12,
                    height+12,
                    20,
                    20
            );
        }

        //已经翻开的牌不再显示记忆标记
        if (!visible) hints(g, pos);

        g.dispose();
    }

    //====================信息栏与结算====================

    //按当前操作提供提示
    private String prompt() {
        return switch (phase) {
            case DEAL -> "正在发牌";
            case CHOOSE -> opened == 0 ? "请选择第一张牌" : "请选择第二张牌";
            case PLAYER -> "玩家选牌";
            case WITCH -> "魔女选牌";
            case KEEP -> "保留原牌";
            case SWAP -> "点击换牌，超时保留原牌";
            case FLIP -> "揭示牌面";
            case LOOK -> matched ? "配对成功" : "配对失败";
            case CLOSE -> "回合结算";
            case BREAK, OVER -> "对局结束";
        };
    }

    //信息栏使用外框与分界线的中点
    private void panel(Graphics2D g, String time) {
        int x = center;

        art.text(g, witch ? "魔 女" : "玩 家", x, 83, 20, GOLD);
        star(g, x-69, 83, 7);
        star(g, x+69, 83, 7);

        art.text(g, "塔罗配对", x, 135, 36, CREAM);

        String rule = goal == ClassicGame.Mode.SINGLE
                ? "单次配对" : "完全配对";

        art.text(g, rule+"  ·  "+level(witch).label, x, 181, 17, GOLD);

        if (duel) {
            art.text(
                    g,
                    witch ? "第二局  ·  首局 "+firstTurns+" 回合" : "双人  ·  第一局",
                    x,
                    215,
                    16,
                    CREAM
            );
        }

        //回合钟
        clock.draw(g, art, x, 377, turn);

        //信息分隔线
        g.setColor(LINE);
        g.setStroke(new BasicStroke(2));
        g.drawLine(x-132, 539, x+132, 539);
        g.drawLine(x-132, 640, x+132, 640);
        g.drawLine(x, 691, x, 752);

        boolean countdown = phase == Phase.LOOK || phase == Phase.SWAP;

        art.text(g, prompt(), x, countdown ? 572 : 588, 21, CREAM);

        //观察及反应阶段倒计时
        if (countdown) {
            double left = max(0, duration()-timer);
            int end = x-113+(int)round(164*left/duration());

            g.setStroke(new BasicStroke(3));
            g.setColor(LINE);
            g.drawLine(x-113, 611, x+51, 611);

            g.setColor(GOLD);
            g.drawLine(x-113, 611, end, 611);

            star(g, end, 611, 5);

            art.text(
                    g,
                    String.format(Locale.ROOT, "%.1f s", left),
                    x+91,
                    609,
                    16,
                    GOLD
            );
        }

        //配对进度和实际用时
        art.text(g, "已配对", x-78, 699, 16, GOLD);
        art.text(g, completed+" / "+goalCount(), x-78, 739, 25, CREAM);

        art.text(g, "用时", x+78, 699, 16, GOLD);
        art.text(g, time, x+78, 739, 25, CREAM);
    }

    //局间只显示首局成绩，终局按双方担任玩家的回合数比较
    private void overlay(Graphics2D g, String time) {
        g.setColor(new Color(12, 4, 24, duel && !paused ? 205 : 185));
        g.fillRect(0, 0, App.W, App.H);

        if (paused || !duel || !error.isEmpty()) {
            String title = paused ? "暂停"
                    : error.isEmpty() ? "对局结束" : "对局异常";

            String note = paused
                    ? "按空格继续"
                    : "共用 "+turn+" 回合 · "+time+" · 回车再来一局";

            art.text(g, title, 720, 350, 54, GOLD);
            art.text(g, error.isEmpty() ? note : error, 720, 438, 25, CREAM);
            return;
        }

        art.text(g, "塔罗配对 · 双人", 720, 247, 26, GOLD);

        star(g, 530, 247, 8);
        star(g, 910, 247, 8);

        if (phase == Phase.BREAK) {
            art.text(g, "你用了 "+firstTurns+" 回合", 720, 360, 50, GOLD);
            art.text(g, "下一局，你将担任魔女", 720, 455, 29, CREAM);
            art.text(g, "让对手花费更多回合即可获胜", 720, 521, 21, CREAM);
        } else {
            String winner = score.winner() < 0
                    ? "平局"
                    : score.winner() == 0 ? "你获胜了" : "对手获胜";

            art.text(g, winner, 720, 350, 54, GOLD);

            art.text(
                    g,
                    "你    "+score.first()+" 回合        对手    "+score.second()+" 回合",
                    720,
                    452,
                    29,
                    CREAM
            );

            art.text(g, "回车再战一场    ·    Esc 返回准备", 720, 534, 21, CREAM);
        }
    }

    //复用紫色丝绒底图，遮罩上方始终保留操作栏
    public void draw(Graphics2D g, double viewWidth, double viewHeight) {
        g.drawImage(
                art.image("images/game_bg.png"),
                0,
                0,
                App.W,
                App.H,
                null
        );

        Integer hover = hit(mouseX, mouseY);

        String time = String.format(
                Locale.ROOT,
                "%02d:%02d",
                (int)elapsed/60,
                (int)elapsed%60
        );

        if (clock != null) {
            //全局边框和身份分界线
            g.setColor(LINE);
            g.setStroke(new BasicStroke(3));

            g.drawRect(FRAME, FRAME, App.W-2*FRAME, App.H-2*FRAME);
            g.drawLine(FRAME, BOTTOM, App.W-FRAME, BOTTOM);
            g.drawLine(edge, 44, edge, BOTTOM-30);

            star(g, edge, 44, 8);
            star(g, edge, BOTTOM-30, 8);

            //已配对的牌移除后保留原有位置
            for (int pos : known.active()) {
                boolean pointed = cursor > 0
                        ? cursor == pos
                        : Objects.equals(hover, pos);

                drawCard(
                        g,
                        pos,
                        !paused && pointed && choices.contains(pos)
                );
            }

            panel(g, time);
        }

        if (paused || phase == Phase.OVER || phase == Phase.BREAK) {
            overlay(g, time);
        }

        //底部公共操作栏
        String[] labels = {
            "Esc   返回准备",
            "R   重新开始",
            "M   辅助记忆 · "+(assist ? "开" : "关"),
            "空格   "+(paused ? "继续" : "暂停")
        };

        for (int i = 0; i < labels.length; i++) {
            art.text(
                    g,
                    labels[i],
                    App.W*(2*i+1)/8,
                    BOTTOM+36,
                    19,
                    Objects.equals(hover, -1-i) ? CREAM : GOLD
            );
        }
    }
}