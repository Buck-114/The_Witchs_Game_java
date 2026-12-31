package witch.game.modes.fatebattle;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import witch.game.Resources;
import witch.modes.common.Rng;
import witch.modes.fatebattle.*;
import static java.lang.Math.*;
import static witch.game.modes.fatebattle.FateTable.*;
import static witch.modes.fatebattle.FateConfig.*;

//====================命运对决绘制====================

final class FatePanel {
    private record Place(int x, int y, double angle) {}

    private record Flash(int delta, double start) {}

    private static final Color GOLD =
            new Color(255, 218, 147);

    private static final Color WHITE =
            new Color(255, 241, 218);

    private static final Color LINE =
            new Color(176, 126, 94);

    private static final Color RED =
            new Color(255, 149, 156);

    private static final Color MOON =
            new Color(221, 193, 255);

    private static final Color INK =
            new Color(27, 5, 33, 225);

    private static final Color[] COLORS = {
            GOLD,
            MOON,
            new Color(162, 229, 222),
            new Color(255, 183, 196)
    };

    private static final List<String> PHASES = List.of(
            "星尘", "翻牌", "放置", "塔罗", "裁判", "攻击"
    );

    private final FateTable f;
    private final Resources art;

    private final Place[] places = new Place[2*PAIRS+1];

    private final BufferedImage[] images =
            new BufferedImage[PAIRS+1];

    private final Flash[][] flashes =
            new Flash[NAMES.size()][6];

    private int w;
    private int h;

    private Graphics2D g;

    //座位和牌桌共享原版字体、牌背和塔罗牌
    FatePanel(FateTable table, Resources art) {
        f = table;
        this.art = art;
    }

    //====================牌阵布局====================

    //使用独立布局分支，最后一行居中，移除后保留空位
    void arrange(Rng rng) {
        images[0] = art.image("cards/backs/simple.png");

        for (int i = 1; i <= PAIRS; i++) {
            images[i] = art.image(String.format(
                    Locale.ROOT,
                    "cards/faces/tarot/%02d.png",
                    i-1
            ));
        }

        int rows = (int)ceil(sqrt(PAIRS));
        int cols = ceilDiv(2*PAIRS, rows);

        double ratio =
                (double)images[0].getWidth()/images[0].getHeight();

        h = (int)(min(548.0/rows, 780.0/cols/ratio)*0.89);

        w = (int)round(h*ratio);

        for (int i = 0; i < 2*PAIRS; i++) {
            int row = i/cols;
            int n = min(cols, 2*PAIRS-row*cols);

            double x = i%cols-(n-1)/2.0;
            double u = 2*x/max(1, n-1);

            double y = 447
                    +(row-(rows-1)/2.0)*548/rows
                    +10*u*u
                    +5*rng.random();

            places[i+1] = new Place(
                    (int)round(720+x*min(84, 780.0/cols)),
                    (int)round(y),
                    toRadians(5*u-rng.random()+0.5)
            );
        }
    }

    //命中区域跟随每张牌的倾角
    int hit(double x, double y) {
        for (int i = 1; i < places.length; i++) {
            var p = places[i];

            if (p == null || f.known.partner(i) < 0) {
                continue;
            }

            double a = x-p.x;
            double b = y-p.y;

            double c = cos(p.angle);
            double s = sin(p.angle);

            if (
                    abs(a*c+b*s) <= w/2.0
                    && abs(b*c-a*s) <= h/2.0
            ) {
                return i;
            }
        }

        return 0;
    }

    //====================公共绘制====================

    //长提示按实际字宽缩放
    private void text(
            String value,
            int x,
            int y,
            int size,
            Color color,
            int width
    ) {
        var font = art.font.deriveFont((float)size);

        int length = g.getFontMetrics(font).stringWidth(value);

        art.text(
                g,
                value,
                x,
                y,
                min(size, size*width/max(1, length)),
                color
        );
    }

    //绘制金线
    private void line(int x, int y, int u, int v) {
        g.setColor(LINE);
        g.setStroke(new BasicStroke(1.6f));

        g.drawLine(x, y, u, v);
    }

    //星光只作用于指定对象
    private void glow(
            int x,
            int y,
            int r,
            Color c,
            int alpha
    ) {
        int rgb = c.getRGB()&0xffffff;

        g.setPaint(new RadialGradientPaint(
                x,
                y,
                r,
                new float[]{0, 1},
                new Color[]{
                        new Color(rgb|alpha<<24, true),
                        new Color(rgb, true)
                }
        ));

        g.fillOval(x-r, y-r, 2*r, 2*r);
    }

    //绘制四芒星
    private void star(
            int x,
            int y,
            int r,
            Color c
    ) {
        g.setColor(c);

        int d = max(1, r/4);

        g.fillPolygon(
                new int[]{
                        x, x+d, x+r, x+d,
                        x, x-d, x-r, x-d
                },
                new int[]{
                        y-r, y-d, y, y+d,
                        y+r, y+d, y, y-d
                },
                8
        );
    }

    //大图与槽位始终从原始图像缩放，逆位旋转半圈
    private void face(
            int value,
            boolean up,
            int x,
            int y,
            int height
    ) {
        var image = images[value];

        int width = height*image.getWidth()/image.getHeight();

        int sign = up ? 1 : -1;

        g.drawImage(
                image,
                x-sign*width/2,
                y-sign*height/2,
                sign*width,
                sign*height,
                null
        );
    }

    //====================辅助记忆====================

    //未知牌不显示编号，关联的两端展示相同的候选集合
    String mark(int pos) {
        int other = f.known.partner(pos);

        if (other <= 0) return "";

        int a = f.known.value(pos)-1;
        int b = f.known.value(other)-1;

        return pos == other
                ? ""+a
                : min(a, b)+"/"+max(a, b);
    }

    //====================卡牌绘制====================

    //翻牌、观察、收牌衔接，记忆不覆盖正面
    private void cards() {
        for (int pos : f.known.active()) {
            Place p = places[pos];

            boolean hover = f.cursor == pos;
            boolean front = f.hand[pos] > 0;

            var saved = g.getTransform();

            g.translate(p.x, p.y);
            g.rotate(p.angle);

            if (hover || front) {
                glow(
                        0,
                        0,
                        72,
                        hover ? GOLD : COLORS[f.actor],
                        152
                );
            }

            if (hover) g.translate(0, -4);

            double sx = 1;
            double sy = 1;
            double close = f.closing();

            if (front && close > 0) {
                if (f.page.equals("配对成功")) {
                    sx = sy = 1-close*close;
                } else {
                    sx = cos(PI*close);
                    front = sx > 0;
                }
            } else if (pos == f.focus) {
                sx = cos(PI*min(1, f.timer/FLIP));
                front = sx < 0;
            }

            g.scale(abs(sx), sy);

            g.drawImage(
                    images[front ? f.hand[pos] : 0],
                    -w/2,
                    -h/2,
                    w,
                    h,
                    null
            );

            if (
                    !front
                    && f.assist
                    && !mark(pos).isEmpty()
            ) {
                g.setColor(INK);

                g.fillRect(-w/2, -16, w, 32);

                text(
                        mark(pos),
                        0,
                        0,
                        20,
                        GOLD,
                        w-4
                );
            }

            g.setTransform(saved);
        }
    }

    //====================日月对席====================

    //日、月、星、眼四枚徽记，行动中加上冠星
    private void emblem(
            int seat,
            int x,
            int y,
            int r,
            boolean active
    ) {
        var saved = g.getTransform();

        Color c = COLORS[seat];

        if (active) {
            glow(
                    x,
                    y,
                    2*r,
                    c,
                    (int)(90+20*sin(f.elapsed*4))
            );
        }

        g.translate(x, y);
        g.scale(r/50.0, r/50.0);

        g.setColor(c);
        g.setStroke(new BasicStroke(2.1f));

        g.drawOval(-46, -46, 92, 92);

        for (int i = 0; i < 48; i++) {
            g.fillOval(-1, -53, 2, 2);

            if (i%2 == 0) {
                g.drawLine(
                        0, -45,
                        0, i%6 == 0 ? -34 : -40
                );
            }

            if (seat == 0 && i%4 == 0) {
                g.fillPolygon(
                        new int[]{-3, 0, 3},
                        new int[]{-18, -30, -18},
                        3
                );
            }

            g.rotate(PI/24);
        }

        switch (seat) {
            case 0 -> g.fillOval(-15, -15, 30, 30);

            case 1 -> {
                var moon = new Area(
                        new Ellipse2D.Double(-26, -26, 52, 52)
                );

                moon.subtract(new Area(
                        new Ellipse2D.Double(-12, -34, 46, 46)
                ));

                g.fill(moon);

                star(16, -8, 9, c);
            }

            case 2 -> star(0, 0, 31, c);

            default -> {
                g.drawOval(-30, -16, 60, 32);
                g.fillOval(-9, -9, 18, 18);
            }
        }

        if (active) {
            for (int s : new int[]{-1, 1}) {
                g.draw(new QuadCurve2D.Double(
                        s*51, -27,
                        s*42, -52,
                        s*14, -59
                ));
            }

            star(0, -59, 10, c);
        }

        g.setTransform(saved);
    }

    //====================资源变化====================

    //固定资源顺序便于比较前后快照
    private int[] values(Status p) {
        return new int[]{
                p.hp(),
                p.shield(),
                p.dust(),
                p.bonus(),
                p.extra(),
                p.peeks()
        };
    }

    //变化量只在对应数值发生改变时刷新
    void changes(FateView old, FateView next) {
        for (int i = 0; i < next.players().size(); i++) {
            int[] a = values(old.players().get(i));
            int[] b = values(next.players().get(i));

            for (int j = 0; j < a.length; j++) {
                if (a[j] != b[j]) {
                    flashes[i][j] = new Flash(
                            b[j]-a[j],
                            f.elapsed
                    );
                }
            }
        }
    }

    //资源数字高亮，增减量向上浮动
    private void stat(
            int i,
            int key,
            String value,
            int x,
            int y,
            int size
    ) {
        Flash change = flashes[i][key];

        double t = change == null
                ? 1
                : (f.elapsed-change.start)/1.65;

        if (t < 1) {
            Color c = change.delta > 0 ? GOLD : RED;

            glow(x, y, 38, c, (int)(104*(1-t)));

            int dx = key == 0 ? 100 : key == 5 ? 78 : 57;

            String label =
                    (change.delta > 0 ? "+" : "")+change.delta;

            var saved = g.getComposite();

            g.setComposite(
                    AlphaComposite.SrcOver.derive(
                            (float)min(1, 2-2*t)
                    )
            );

            text(
                    label,
                    x+dx,
                    y-(int)(12*t),
                    18,
                    c,
                    30
            );

            g.setComposite(saved);
        }

        text(
                value,
                x,
                y,
                size,
                WHITE,
                key == 0 ? 185 : 108
        );
    }

    //====================玩家信息栏====================

    //右侧按席位数均分高度，四人局用方向和牌名代替小图
    private void seat(
            int i,
            int x,
            int top,
            int bottom
    ) {
        var p = f.view.players().get(i);

        boolean compact = bottom-top < 600;
        boolean dense = bottom-top < 300;

        boolean active =
                i == f.actor
                && p.hp() > 0
                && f.result == null;

        Color c = COLORS[i];

        String tag = p.hp() == 0
                ? "出局"
                : active
                ? f.view.extra() ? "追加行动" : "行动中"
                : "待机";

        if (
                (f.page.equals("锁定") || f.page.equals("命中"))
                && f.data.getFirst().equals(i)
                && p.hp() > 0
        ) {
            tag = "攻击目标";
        }

        if (i > 1) {
            line(x-144, top, x+144, top);
        }

        if (active) {
            glow(
                    x,
                    top+(compact ? 34 : 166),
                    compact ? 102 : 145,
                    c,
                    42
            );

            int edge = i == 0 ? x+142 : x-142;

            g.setColor(c);

            g.fillRect(
                    edge-1,
                    top+4,
                    3,
                    bottom-top-8
            );
        }

        //身份与行动状态
        if (compact) {
            emblem(i, x-100, top+36, 23, active);

            text(
                    NAMES.get(i),
                    x-30,
                    top+35,
                    23,
                    c,
                    76
            );

            text(
                    tag,
                    x+69,
                    top+35,
                    19,
                    active ? GOLD : WHITE,
                    100
            );
        } else {
            text(tag, x, top+61, 22, c, 128);

            if (active) {
                for (int s : new int[]{-1, 1}) {
                    star(x+s*68, top+61, 8, GOLD);
                }
            }

            emblem(
                    i,
                    x,
                    top+163,
                    active ? 60 : 51,
                    active
            );

            text(
                    NAMES.get(i),
                    x,
                    top+257,
                    31,
                    c,
                    150
            );
        }

        //生命与资源
        int base = top+(dense ? 70 : compact ? 80 : 313);
        int gap = dense ? 25 : compact ? 30 : 36;

        stat(
                i,
                0,
                "生命   "+p.hp()+" / "+MAX_HP,
                x,
                base,
                dense ? 20 : 24
        );

        g.setColor(new Color(83, 41, 71));

        g.fillRect(x-117, base+18, 234, 6);

        g.setPaint(new GradientPaint(
                x-117,
                0,
                new Color(163, 48, 92),
                x+117,
                0,
                RED
        ));

        g.fillRect(
                x-117,
                base+18,
                234*p.hp()/MAX_HP,
                6
        );

        int y = base+(dense ? 41 : 46);
        int size = dense ? 17 : 19;

        stat(
                i, 1,
                "护盾 "+p.shield()+"/"+MAX_SHIELD,
                x-67, y, size
        );

        stat(
                i, 2,
                "星尘 "+p.dust()+"/"+MAX_DUST,
                x+65, y, size
        );

        stat(
                i, 3,
                "增伤 +"+p.bonus(),
                x-67, y+gap, size
        );

        stat(
                i, 4,
                "追加 "+p.extra(),
                x+65, y+gap, size
        );

        stat(
                i, 5,
                "免费窥视 "+p.peeks(),
                x, y+2*gap, size
        );

        //牌位
        int bar = bottom-(dense ? 56 : compact ? 143 : 221);

        line(x-124, bar, x+124, bar);

        for (int j = 0; j < SLOTS.size(); j++) {
            int cx = x+(j-1)*86;
            int value = p.slots().get(j);
            int height = compact ? 70 : 120;

            boolean up = value != 0 && home(value) == j;

            text(
                    SLOTS.get(j),
                    cx,
                    bar+16,
                    17,
                    c,
                    78
            );

            if (!dense) {
                int cy = bar+34+height/2;

                if (value != 0) {
                    face(value, up, cx, cy, height);
                } else {
                    g.setColor(new Color(127, 81, 98));

                    g.drawRoundRect(
                            cx-height*2/7,
                            bar+34,
                            height*4/7,
                            height,
                            10,
                            10
                    );

                    star(cx, cy, 7, LINE);
                }
            }

            String label = value == 0
                    ? "空位"
                    : (up ? "↑" : "↓")+Effect.name(value);

            text(
                    label,
                    cx,
                    bottom-(dense ? 15 : compact ? 20 : 39),
                    17,
                    value == 0 ? LINE : c,
                    80
            );
        }

        //出局遮罩
        if (p.hp() == 0) {
            g.setColor(new Color(24, 6, 31, 137));

            g.fillRect(
                    x-143,
                    top+2,
                    286,
                    bottom-top-4
            );
        }
    }

    //====================操作按钮====================

    //悬停、已选和不可用各有独立样式
    private void buttons() {
        for (int i = 0; i < f.buttons.size(); i++) {
            var b = f.buttons.get(i);

            boolean lit = b.enabled()
                    && (b.on() || f.cursor == -1-i);

            int x = b.x()-b.w()/2;
            int y = b.y()-24;

            g.setPaint(new GradientPaint(
                    x,
                    y,
                    lit
                            ? new Color(129, 66, 87)
                            : new Color(60, 24, 58),
                    x,
                    y+48,
                    lit
                            ? new Color(86, 33, 66)
                            : new Color(39, 12, 44)
            ));

            g.fillRoundRect(x, y, b.w(), 48, 26, 26);

            g.setColor(
                    lit ? GOLD : new Color(121, 78, 95)
            );

            g.setStroke(new BasicStroke(
                    f.cursor == -1-i ? 3 : 1.5f
            ));

            g.drawRoundRect(x, y, b.w(), 48, 26, 26);

            text(
                    b.text(),
                    b.x(),
                    b.y(),
                    21,
                    b.enabled()
                            ? GOLD
                            : new Color(159, 123, 152),
                    b.w()-18
            );
        }
    }

    //====================结算预览====================

    //护盾优先抵扣，显示即将发生的变化
    private String forecast(Status p, int damage) {
        return "护盾 "+p.shield()
                +" → "+max(0, p.shield()-damage)
                +"　生命 "+p.hp()
                +" → "+max(0, p.hp()-max(0, damage-p.shield()));
    }

    //正位自动发动，逆位勾选由同一面板处理
    private void placement() {
        Effect effect = f.effect();

        face(
                f.card(),
                effect.upright(),
                478,
                330,
                201
        );

        text(
                effect.toString(),
                794,
                274,
                32,
                GOLD,
                455
        );

        if (effect.upright()) {
            text(
                    f.slotText(),
                    720,
                    477,
                    23,
                    WHITE,
                    620
            );

            text(
                    effect.description(),
                    720,
                    541,
                    23,
                    MOON,
                    620
            );
        }

        int hp = f.hero().hp();

        text(
                "生命 "+hp+" → "+(hp-f.price()),
                586,
                624,
                23,
                hp <= f.price() ? RED : WHITE,
                240
        );
    }

    //特效目标和普通攻击各自显示实际候选名单
    private void targets() {
        for (int i = 0; i < f.choices.size(); i++) {
            int seat = (int)f.choices.get(i);

            int x = 720+(2*i+1-f.choices.size())*112;

            Status p = f.view.players().get(seat);

            emblem(seat, x, 283, 39, false);

            text(
                    "生命 "+p.hp()+"　盾 "+p.shield(),
                    x,
                    348,
                    19,
                    COLORS[seat],
                    192
            );
        }

        if (f.limit < 0) {
            text(
                    f.spell.toString(),
                    720,
                    506,
                    29,
                    GOLD,
                    630
            );

            text(
                    f.spell.description()+"　·　选择目标发动",
                    720,
                    581,
                    22,
                    WHITE,
                    660
            );
        } else {
            if (f.limit > 0) {
                text(
                        "献祭生命",
                        518,
                        489,
                        22,
                        GOLD,
                        150
                );
            }

            int hp = f.hero().hp();

            text(
                    "自身生命 "+hp+" → "+(hp-f.bet)
                            +"　"+forecast(
                                    f.view.players().get(f.target),
                                    f.damage()
                            ),
                    720,
                    553,
                    22,
                    WHITE,
                    686
            );
        }
    }

    //在同一面板连续显示锁定和结算
    private void attack() {
        int seat = (int)f.data.getFirst();
        int damage = (int)f.data.get(1);

        var p = f.view.players().get(seat);

        emblem(f.actor, 502, 350, 57, false);

        emblem(seat, 938, 350, 57, false);

        text(
                NAMES.get(f.actor)+"  →  "+NAMES.get(seat),
                720,
                350,
                28,
                GOLD,
                276
        );

        text(
                damage+" 点伤害",
                720,
                464,
                36,
                WHITE,
                600
        );

        String line;

        if (f.page.equals("锁定")) {
            line = "献祭 "+f.data.get(2)
                    +"　"+forecast(p, damage);
        } else {
            Status old = (Status)f.data.get(2);

            line = "护盾 "+old.shield()+" → "+p.shield()
                    +"　生命 "+old.hp()+" → "+p.hp();
        }

        text(line, 720, 561, 24, GOLD, 660);
    }

    //====================操作面板====================

    //所有操作复用牌桌内的同一块区域
    private void dialog() {
        g.setColor(new Color(20, 4, 26, 163));

        g.fillRect(305, 178, 830, 548);

        g.setPaint(new GradientPaint(
                720,
                200,
                new Color(62, 19, 57),
                720,
                680,
                new Color(35, 9, 42)
        ));

        g.fillRoundRect(
                348, 204,
                744, 478,
                46, 46
        );

        g.setColor(LINE);
        g.setStroke(new BasicStroke(2));

        g.drawRoundRect(
                348, 204,
                744, 478,
                46, 46
        );

        for (int x : new int[]{348, 1092}) {
            star(x, 443, 8, GOLD);
        }

        switch (f.page) {
            case "牌位" -> placement();

            case "目标" -> targets();

            case "世界" -> {
                for (int i = 0; i < f.choices.size(); i++) {
                    Effect e = (Effect)f.choices.get(i);

                    int x = 548+i*344;

                    face(
                            e.value(),
                            e.upright(),
                            x,
                            351,
                            206
                    );

                    text(
                            e.description(),
                            x,
                            510,
                            21,
                            WHITE,
                            316
                    );
                }
            }

            case "放置", "塔罗" -> {
                Effect e;
                String note;

                if (f.page.equals("放置")) {
                    e = new Effect(
                            f.card(),
                            (boolean)f.data.get(1)
                    );

                    note = NAMES.get(f.actor)
                            +" · "
                            +SLOTS.get((int)f.data.getFirst());
                } else {
                    var cast = (Effect.Cast)f.data.getFirst();

                    e = cast.effect();

                    note = e.description()
                            +(cast.target() == null
                            ? ""
                            : " → "+NAMES.get(cast.target()));
                }

                face(
                        e.value(),
                        e.upright(),
                        720,
                        364,
                        239
                );

                text(
                        e.toString(),
                        720,
                        538,
                        31,
                        GOLD,
                        690
                );

                text(
                        note,
                        720,
                        606,
                        23,
                        WHITE,
                        690
                );
            }

            case "锁定", "命中" -> attack();
        }
    }

    //====================命运裁判====================

    //裁判全场展示三张实体牌、组合奖励和所有存活对手
    private void judgment() {
        g.setColor(new Color(22, 4, 30, 240));

        g.fillRect(16, 16, 1408, 868);

        glow(720, 420, 418, MOON, 50);

        text(
                "命 运 裁 判",
                720,
                141,
                50,
                GOLD,
                580
        );

        for (int s : new int[]{-1, 1}) {
            line(
                    720+s*180,
                    141,
                    720+s*360,
                    141
            );

            star(720+s*177, 141, 9, GOLD);
        }

        int count = (int)f.data.getFirst();
        int damage = (int)f.data.get(1);

        var slots = f.hero().slots();

        text(
                NAMES.get(f.actor)
                        +"　正位 "+count
                        +" · 逆位 "+(slots.size()-count),
                720,
                216,
                25,
                WHITE,
                700
        );

        for (int i = 0; i < slots.size(); i++) {
            int value = slots.get(i);

            int x = 720+(i-1)*224;

            boolean up = home(value) == i;

            face(value, up, x, 413, 268);

            text(
                    new Effect(value, up).toString(),
                    x,
                    591,
                    22,
                    GOLD,
                    208
            );
        }

        var combo = Combos.match(slots);

        text(
                (combo == null ? "" : combo.name()+"　")
                        +"群体伤害 "+damage,
                720,
                665,
                32,
                WHITE,
                1050
        );

        var alive = f.view.order().stream()
                .filter(i ->
                        i != f.actor
                        && f.view.players().get(i).hp() > 0
                )
                .toList();

        for (int i = 0; i < alive.size(); i++) {
            int seat = alive.get(i);

            text(
                    NAMES.get(seat)
                            +"　"
                            +forecast(
                                    f.view.players().get(seat),
                                    damage
                            ),
                    720+(2*i+1-alive.size())*216,
                    750,
                    21,
                    COLORS[seat],
                    408
            );
        }

        line(
                480,
                820,
                480+(int)(480*(1-f.timer/JUDGE)),
                820
        );
    }

    //====================阶段提示====================

    //特效选人属于塔罗阶段，献祭属于普通攻击阶段
    private void progress() {
        int stage = switch (f.page) {
            case "翻牌",
                    "翻开第一张",
                    "翻开第二张",
                    "配对成功",
                    "配对失败" -> 1;

            case "牌位",
                    "放置",
                    "公开揭示" -> 2;

            case "塔罗",
                    "世界" -> 3;

            case "裁判",
                    "清空牌阵" -> 4;

            case "目标" -> f.limit < 0 ? 3 : 5;

            case "准备攻击",
                    "锁定",
                    "命中" -> 5;

            default -> 0;
        };

        for (int i = 0; i < PHASES.size(); i++) {
            int x = 720+(2*i+1-PHASES.size())*54;

            if (i > 0) {
                line(x-71, 754, x-37, 754);
            }

            if (i == stage) {
                glow(x, 754, 41, GOLD, 80);
            }

            text(
                    PHASES.get(i),
                    x,
                    754,
                    i == stage ? 23 : 18,
                    i == stage ? GOLD : MOON,
                    70
            );
        }
    }

    //给选择者和旁观者显示当前操作的含义
    private String hint() {
        return switch (f.page) {
            case "行动开始" ->
                    f.view.chain() >= CHAIN_START
                            ? "连续行动 "+f.view.chain()
                                    +" 次 · 其他存活席位获得星尘"
                            : "首次翻牌前可使用星尘技能";

            case "牌位" ->
                    "正位自动生效　·　逆位可单独选择效果，支付后至少保留一点生命";

            case "配对失败" ->
                    "两张牌可能互换，原位置保留关联记忆";

            case "技能生效" -> switch (
                    f.data.getFirst().toString()
            ) {
                case "窥视" ->
                        "窥视位置与牌面仅发动者可见";

                case "追加" ->
                        "本次行动结束后优先获得追加行动";

                case "洗牌" ->
                        "剩余牌已重排，原有记忆已清除";

                default ->
                        "回复生命，上限 "+MAX_HP;
            };

            case "私人窥视" ->
                    "仅当前席位可见";

            case "公开揭示" ->
                    "所有席位同步更新记忆";

            case "世界" ->
                    "选择一项塔罗效果发动";

            case "目标" ->
                    f.limit < 0
                            ? "塔罗特效单独选人"
                            : "选择存活对手后确认攻击";

            case "锁定" ->
                    "普通攻击与献祭使用同一目标";

            case "命中" ->
                    "护盾优先吸收伤害";

            case "清空牌阵" ->
                    "剩余追加行动按上限转为护盾";

            case "翻牌",
                    "翻开第一张",
                    "翻开第二张",
                    "配对成功" ->
                    String.join(
                            "　　 ",
                            f.view.opened().stream()
                                    .filter(c ->
                                            f.focus != c.pos()
                                            || f.timer >= FLIP
                                    )
                                    .map(c ->
                                            (c.value()-1)
                                                    +" · "
                                                    +Effect.name(c.value())
                                    )
                                    .toList()
                    );

            default ->
                    NAMES.get(f.actor)+" · "+f.message();
        };
    }

    //====================全局边框====================

    //主框和顶部行动顺序
    private void frame() {
        g.setColor(new Color(20, 3, 28, 112));

        g.fillRect(15, 15, 1410, 65);
        g.fillRect(15, 80, 289, 706);
        g.fillRect(1136, 80, 289, 706);
        g.fillRect(15, 786, 1410, 99);

        g.setColor(LINE);
        g.setStroke(new BasicStroke(2));

        g.drawRect(15, 15, 1410, 870);

        for (int y : new int[]{80, 786}) {
            line(15, y, 1425, y);
        }

        for (int x : new int[]{304, 1136}) {
            line(x, 80, x, 786);
        }

        for (int x : new int[]{15, 1425}) {
            for (int y : new int[]{15, 885}) {
                star(x, y, 12, GOLD);
            }
        }

        text(
                "命运对决",
                158,
                47,
                27,
                GOLD,
                240
        );

        text(
                "余 "+f.view.remaining()+" 对",
                1280,
                47,
                22,
                GOLD,
                220
        );

        var order = f.view.order();

        int start = 720-64*order.size();

        text(
                "第 "+f.view.round()+" 轮",
                start,
                47,
                22,
                WHITE,
                118
        );

        for (int i = 0; i < order.size(); i++) {
            int seat = order.get(i);

            int x = start+128*(i+1);

            boolean active =
                    seat == f.actor && f.result == null;

            boolean out =
                    f.view.players().get(seat).hp() == 0;

            if (i > 0) {
                text(
                        "→",
                        x-64,
                        47,
                        21,
                        MOON,
                        40
                );
            }

            if (active) {
                star(x-37, 47, 7, GOLD);
            }

            text(
                    NAMES.get(seat)+(out ? "·出局" : ""),
                    x,
                    47,
                    active ? 24 : 21,
                    out ? LINE : active ? GOLD : WHITE,
                    98
            );
        }
    }

    //====================底栏与遮罩====================

    //固定快捷栏同时保留鼠标入口
    private void footer() {
        if (!f.page.equals("技能")) {
            text(
                    hint(),
                    720,
                    818,
                    22,
                    GOLD,
                    1260
            );
        }

        String[] keys = {
                "M  辅助记忆 · "+(f.assist ? "开" : "关"),
                "空格  暂停",
                "R  同牌重开",
                "N  新局",
                "Esc  返回"
        };

        for (int i = 0; i < keys.length; i++) {
            text(
                    keys[i],
                    160+280*i,
                    862,
                    18,
                    WHITE,
                    270
            );
        }
    }

    //暂停、终局及同屏交接统一遮挡私有信息
    private void overlay() {
        boolean pass = !f.paused && f.result == null;

        g.setColor(new Color(
                22,
                5,
                30,
                pass ? 255 : 224
        ));

        g.fillRect(16, 16, 1408, 868);

        String title = f.paused
                ? "已暂停"
                : pass
                ? "请将操作交给"+NAMES.get(f.actor)
                : f.result;

        text(
                title,
                720,
                396,
                43,
                GOLD,
                1250
        );

        if (pass) {
            buttons();
        } else {
            text(
                    f.paused
                            ? "按空格继续"
                            : "R 同牌重开　 N 新局　 Esc 返回",
                    720,
                    501,
                    24,
                    WHITE,
                    1050
            );
        }
    }

    //====================完整画面====================

    //绘制本帧，事件间不清空上一次画面
    void draw(Graphics2D target) {
        g = (Graphics2D)target.create();

        try {
            art.background(g, "game");

            if (f.view == null || f.view.current() < 0) {
                text(
                        f.result == null ? "正在发牌" : f.result,
                        720,
                        450,
                        36,
                        GOLD,
                        1200
                );

                return;
            }

            frame();

            seat(0, 159, 80, 786);

            int n = f.view.players().size()-1;

            for (int i = 0; i < n; i++) {
                seat(
                        i+1,
                        1281,
                        80+706*i/n,
                        80+706*(i+1)/n
                );
            }

            cards();

            text(
                    NAMES.get(f.actor)
                            +"　·　"
                            +(f.view.extra() ? "追加行动" : "行动"),
                    720,
                    108,
                    21,
                    COLORS[f.actor],
                    620
            );

            text(
                    f.message(),
                    720,
                    147,
                    32,
                    GOLD,
                    700
            );

            switch (f.page) {
                case "牌位",
                        "世界",
                        "目标",
                        "放置",
                        "塔罗",
                        "锁定",
                        "命中" -> dialog();
            }

            progress();

            footer();

            if (f.page.equals("裁判")) {
                judgment();
            }

            if (
                    f.paused
                    || f.result != null
                    || f.page.equals("交接")
            ) {
                overlay();
            } else {
                buttons();
            }
        } finally {
            g.dispose();
            g = null;
        }
    }
}