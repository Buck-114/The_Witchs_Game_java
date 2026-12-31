package witch.game.modes.tarotrace;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.math.BigInteger;
import java.util.*;
import java.util.List;
import witch.game.*;
import witch.game.scenes.*;
import witch.modes.common.*;
import witch.modes.common.State.Card;
import witch.modes.tarotrace.*;
import static java.awt.event.KeyEvent.*;
import static java.lang.Math.*;
import static witch.game.modes.tarotrace.RaceOrnaments.*;

//====================塔罗竞速牌桌====================

public final class RaceTable implements Scene, RaceGame.Observer {
    private enum Phase {
        DEAL, CHOOSE, THINK, FLIP, LOOK, CLOSE, OVER
    }

    private record Place(int x, int y, double angle) {}

    private static final double FLIP = 0.26;
    private static final double CLOSE = 0.32;
    private static final double THINK = 0.85;

    private static final int[] KEYS = {
        VK_M, VK_SPACE, VK_RIGHT, VK_R, VK_N, VK_ESCAPE
    };

    private final App app;
    private final Ready ready;
    private final InteractiveTable session;
    private final Map<String, Object> config;
    private final RaceConfig rules;
    private final RaceOrnaments panel;
    private final double observation;

    private final BufferedImage[] images, purple;
    private final Place[] places;
    private final int[] hand;

    private BigInteger seed;
    private State known, pending;
    private RaceView view;

    private Phase phase = Phase.DEAL;
    private List<Integer> choices = List.of();

    private boolean paused, assist, waiting, reveal;

    private double width, height;
    private double timer, elapsed, turning;
    private double mouseX = -1, mouseY = -1;

    private int focus, cursor, points;

    private String message = "正在发牌";

    //沿用准备页设置，牌面编号从一开始
    public RaceTable(App app, Ready ready, Map<String, Object> config,
            InteractiveTable session) {
        this.app = app;
        this.ready = ready;
        this.session = session;
        this.config = config;

        panel = new RaceOrnaments(app.art);

        int n = (int)config.get("n");

        var base = new RaceConfig(n);

        rules = new RaceConfig(
                n,
                (int)config.get("g"),
                base.first(),
                (int)config.get("s"),
                base.destinyScore(),
                (int)config.get("M")
        );

        observation = ((Number)config.get("obs_time")).doubleValue();
        assist = Boolean.TRUE.equals(config.get("assist"));

        images = new BufferedImage[n+1];
        purple = new BufferedImage[n+1];
        places = new Place[2*n+1];
        hand = new int[places.length];

        known = new State(n);
    }

    //按牌背比例选取最大可用宽度，末排居中，错位不影响洗牌
    private void arrange(Rng rng) {
        int count = places.length-1;
        int cols = 1;

        double ratio = (double)images[0].getHeight()/images[0].getWidth();

        for (int c = 1; c <= count; c++) {
            double w = min(
                    942/(1.17*c+0.32),
                    522/((ratio+0.16)*ceilDiv(count, c)+0.22)
            );

            if (w > width) {
                width = w;
                cols = c;
            }
        }

        height = width*ratio;

        int rows = ceilDiv(count, cols);

        for (int i = 0; i < count; i++) {
            int row = i/cols;
            int n = min(cols, count-row*cols);

            double x = i%cols-(n-1)/2.0;
            double u = 2*x/max(1, n-1);

            double y = (row-(rows-1)/2.0)*(ratio+0.16)
                    +0.14*(u*u-0.5)
                    +0.09*(rng.random()-0.5);

            places[i+1] = new Place(
                    (int)rint(720+x*width*1.17),
                    (int)rint(408+y*width),
                    0.07*u+0.045*(rng.random()-0.5)
            );
        }
    }

    //后台运行规则，电脑每次选牌前先向界面交出控制权
    public String play(Rng random) {
        var root = config.containsKey("seed")
                ? new Rng(new BigInteger(config.get("seed").toString()))
                : random;

        var bot = new RaceBot();

        var game = new RaceGame(
                rules,
                root,
                this,
                (v, memory, options) -> {
                    ask(Phase.THINK, () -> prompt(v, List.of()));

                    return bot.choose(v, memory, options);
                }
        );

        //素材读取和画面初始化统一交给事件线程
        session.request(() -> {
            seed = root.seed();

            images[0] = app.art.image("cards/backs/simple.png");

            for (int i = 1; i < images.length; i++) {
                images[i] = app.art.image(
                        String.format(
                                Locale.ROOT,
                                "cards/faces/simple/%02d.png",
                                i-1
                        )
                );
            }

            arrange(root.fork("race_spread"));

            view = game.view();

            session.reply(0);
        });

        return switch (game.run()) {
            case 0 -> "玩家获胜";
            case 1 -> "对手获胜";
            default -> "平局";
        };
    }

    //====================回合交互====================

    //每次请求只等待一次答复，界面字段统一在事件线程修改
    private int ask(Phase next, Runnable setup) {
        return session.request(() -> {
            phase = next;
            timer = 0;
            waiting = true;

            setup.run();
        });
    }

    //双方共用公开提示，电脑选择期间没有可点击的位置
    private void prompt(RaceView v, List<Integer> available) {
        view = v;
        choices = available;

        message = (v.current() == 0 ? "请选择" : "对手选择")
                +(v.first() == null ? "第一张牌" : "第二张牌");
    }

    //真人选牌时只读取本席记忆
    public int choose(RaceView v, State memory, List<Integer> options) {
        return ask(Phase.CHOOSE, () -> {
            known = memory;

            prompt(v, options);
        });
    }

    //双方普通翻牌与额外启示均使用原牌位
    public void opened(State memory, Card card, boolean revelation) {
        ask(Phase.FLIP, () -> {
            pending = memory;

            focus = card.pos();
            hand[focus] = card.value();

            reveal = revelation;

            message = reveal ? "魔女启示" : "揭示牌面";
        });
    }

    //应用结算后的分数和疲倦状态，保留两张牌直至收牌完成
    public void settled(RaceView result, State memory, int gained) {
        ask(Phase.LOOK, () -> {
            if (view.cycle() != result.cycle() && result.limit() > 0) {
                turning = TURN;
            }

            view = result;
            pending = memory;
            points = gained;

            message = gained == 0
                    ? "配对失败"
                    : (view.destiny().contains(hand[focus])
                    ? "命运配对" : "配对成功")+"  +"+gained;
        });
    }

    //终局保留最终得分和回合数
    public void finish(String title, String info) {
        phase = Phase.OVER;

        paused = waiting = reveal = false;

        choices = List.of();

        message = info == null || info.isBlank()
                ? title
                : title+" · "+info;
    }

    //先关闭当前输入，再允许规则线程继续
    private void reply(int pos) {
        waiting = false;
        cursor = 0;

        choices = List.of();

        session.reply(pos);
    }

    //手动单步与自然播放共用阶段切换，启示单独观察和收牌
    private void advance() {
        if (!waiting || phase == Phase.CHOOSE) return;

        if (phase == Phase.FLIP) {
            known = pending;
            timer = FLIP;

            if (reveal) {
                phase = Phase.LOOK;
                timer = 0;

                return;
            }
        } else if (phase == Phase.LOOK) {
            phase = Phase.CLOSE;
            timer = 0;

            return;
        } else if (phase == Phase.CLOSE) {
            known = pending;

            Arrays.fill(hand, 0);

            focus = points = 0;
            reveal = false;
        }

        reply(0);
    }

    //暂停和幕布期间冻结落砂、翻转与观察计时
    public void update(double dt) {
        if (paused) return;

        turning = max(0, turning-dt);

        if (!waiting) return;

        elapsed += dt;
        timer += dt;

        double duration = switch (phase) {
            case THINK -> THINK;
            case FLIP -> FLIP;
            case LOOK -> observation;
            case CLOSE -> CLOSE;
            default -> Double.POSITIVE_INFINITY;
        };

        if (timer >= duration) advance();
    }

    //====================操作与命中====================

    //同牌重开保留整局种子，新局重新派生牌序和命运牌
    private void restart(boolean same) {
        if (same && seed == null) return;

        var options = new HashMap<>(config);

        if (same) options.put("seed", seed);
        else options.remove("seed");

        options.put("assist", assist);

        app.change(new InteractiveTable(
                app,
                ready,
                ReadyOptions.RACE,
                options
        ));
    }

    //右方向键单步只跳过展示阶段，保留人工选牌
    public void key(int code) {
        switch (code) {
            case VK_ESCAPE -> app.change(ready);

            case VK_M -> assist = !assist;

            case VK_R -> restart(true);

            case VK_N -> restart(false);

            case VK_SPACE -> {
                if (phase != Phase.OVER) paused = !paused;
            }

            case VK_RIGHT -> {
                if (phase != Phase.OVER) {
                    paused = true;
                    advance();
                }
            }

            case VK_LEFT, VK_UP -> wheel(-1);

            case VK_DOWN -> wheel(1);

            case VK_ENTER -> click(cursor);
        }
    }

    //键盘与滚轮只遍历合法牌位
    public void wheel(int steps) {
        if (paused || choices.isEmpty()) return;

        int i = choices.indexOf(cursor);

        cursor = choices.get(
                i < 0 ? 0 : floorMod(i+steps, choices.size())
        );
    }

    //鼠标移动取消键盘焦点
    public void move(double x, double y) {
        mouseX = x;
        mouseY = y;
        cursor = 0;
    }

    //底栏使用负编号，牌面按实际倾角逆旋转命中
    public Integer hit(double x, double y) {
        if (y >= 828 && y < 884
                && x >= 24 && x < 24+232*KEYS.length) {
            return -1-(int)((x-24)/232);
        }

        if (!paused) {
            for (int pos : choices) {
                Place p = places[pos];

                double dx = x-p.x;
                double dy = y-p.y;

                double c = cos(p.angle);
                double s = sin(p.angle);

                if (abs(dx*c+dy*s) <= width/2
                        && abs(dy*c-dx*s) <= height/2) {
                    return pos;
                }
            }
        }

        return null;
    }

    //当前选择请求只能提交一次
    public void click(int index) {
        if (index < 0 && index >= -KEYS.length) {
            key(KEYS[-1-index]);
        } else if (!paused && choices.contains(index)) {
            reply(index);
        }
    }

    //====================牌面与提示====================

    //按亮度为启示牌着色，原图与透明通道保持不变
    private BufferedImage image(int index) {
        if (!reveal) return images[index];

        if (purple[index] != null) return purple[index];

        BufferedImage source = images[index];

        int w = source.getWidth();
        int h = source.getHeight();

        var tinted = new BufferedImage(
                w,
                h,
                BufferedImage.TYPE_INT_ARGB
        );

        int[] pixels = source.getRGB(0, 0, w, h, null, 0, w);

        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];

            int gray = (
                    299*(p>>16&255)
                    +587*(p>>8&255)
                    +114*(p&255)
            )/1000;

            pixels[i] = (p&0xff000000)
                    |(gray*VIOLET.getRed()/255<<16)
                    |(gray*VIOLET.getGreen()/255<<8)
                    |gray;
        }

        tinted.setRGB(0, 0, w, h, pixels, 0, w);

        purple[index] = tinted;

        return tinted;
    }

    //已知牌显示唯一值，关联牌只给出排序后的候选值
    private void hint(Graphics2D g, int pos, int w, int h) {
        int other = known.partner(pos);

        if (!assist || other <= 0) return;

        int a = known.value(pos);
        int b = known.value(other);

        String mark = pos == other
                ? String.valueOf(a)
                : min(a, b)+"/"+max(a, b);

        int band = (int)round(w*0.31);

        g.setColor(new Color(28, 10, 39));

        g.fillRect(
                3-w/2,
                h/4-band/2,
                w-6,
                band
        );

        app.art.text(
                g,
                mark,
                0,
                h/4,
                (int)round(w*(mark.length() < 5 ? 0.22 : 0.17)),
                GOLD
        );
    }

    //单牌翻转只影响当前目标，收牌时成功缩小、失配和启示翻回
    private void card(Graphics2D target, int pos, boolean hover) {
        Place p = places[pos];

        boolean visible = hand[pos] > 0;
        boolean front = visible;

        double sx = 1;
        double sy = 1;

        if (visible && phase == Phase.FLIP && pos == focus) {
            sx = cos(PI*min(1, timer/FLIP));
            front = sx < 0;
        } else if (visible && phase == Phase.CLOSE) {
            double t = min(1, timer/CLOSE);

            if (points > 0) {
                sx = sy = 1-t*t;
            } else {
                sx = cos(PI*t);
                front = sx > 0;
            }
        }

        int w = max(1, (int)round(width*abs(sx)));
        int h = max(1, (int)round(height*sy));

        var g = (Graphics2D)target.create();

        g.translate(p.x, p.y-(hover ? 6 : 0));
        g.rotate(p.angle);

        //悬浮、配对和启示高亮
        if (hover || visible
                && (reveal || points > 0 && phase == Phase.LOOK)) {
            Color tone = reveal ? VIOLET : GOLD;

            for (int r = 12; r > 0; r--) {
                g.setColor(new Color(
                        tone.getRed(),
                        tone.getGreen(),
                        tone.getBlue(),
                        (13-r)*5
                ));

                g.fillRoundRect(
                        -w/2-r,
                        -h/2-r,
                        w+2*r,
                        h+2*r,
                        10,
                        10
                );
            }
        }

        int index = front ? hand[pos] : 0;

        g.drawImage(
                visible ? image(index) : images[0],
                -w/2,
                -h/2,
                w,
                h,
                null
        );

        if (!visible) hint(g, pos, w, h);

        g.dispose();
    }

    //====================界面绘制====================

    //绘制原生矢量边框、双方信息、魔女进度和公共操作
    public void draw(Graphics2D g, double viewportWidth, double viewportHeight) {
        var art = app.art;

        background(g);

        Integer hover = hit(mouseX, mouseY);

        if (view != null) {
            //只绘制仍在场的公开位置
            for (int pos : known.active()) {
                boolean selected = cursor != 0
                        ? cursor == pos
                        : Objects.equals(hover, pos);

                card(
                        g,
                        pos,
                        selected && !paused && choices.contains(pos)
                );
            }

            //双方身份和得分
            for (int i = 0; i < 2; i++) {
                panel.player(g, view, i, phase == Phase.OVER);
            }

            art.text(
                    g,
                    "第 "+view.round()+" 回合",
                    720,
                    53,
                    22,
                    GOLD
            );

            //魔女信息及命运牌
            panel.fatigue(g, view, reveal);
            panel.hourglass(g, view, reveal, elapsed, turning);
            panel.destiny(g, view);
        }

        String title = paused
                ? "已暂停  ·  "+message
                : message;

        art.text(g, title, 720, 99, 30, reveal ? VIOLET : GOLD);

        //公共操作栏
        String[] labels = {
            "M  辅助记忆 · "+(assist ? "开" : "关"),
            "空格  "+(paused ? "继续" : "暂停"),
            "→  单步",
            "R  同牌重开",
            "N  新局",
            "Esc  返回"
        };

        for (int i = 0; i < KEYS.length; i++) {
            art.text(
                    g,
                    labels[i],
                    140+232*i,
                    856,
                    19,
                    Objects.equals(hover, -1-i) ? VIOLET : GOLD
            );
        }
    }

    //原版丝绒背景与金线分区
    private void background(Graphics2D g) {
        g.drawImage(
                app.art.image("images/game_bg.png"),
                0,
                0,
                App.W,
                App.H,
                null
        );

        g.setColor(LINE);
        g.setStroke(new BasicStroke(3));

        g.drawRect(14, 14, App.W-28, App.H-28);

        line(g, LINE, 3, 15, 822, 1425, 822);

        for (int x : new int[]{234, 1206}) {
            line(g, LINE, 3, x, 27, x, 803);
        }

        line(g, LINE, 2, 247, 677, 1193, 677);

        for (int x : new int[]{520, 808}) {
            line(g, LINE, 2, x, 53, x+112, 53);
        }
    }
}