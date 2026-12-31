package witch.game.modes.tarotrace;

import java.awt.*;
import java.awt.geom.*;
import witch.game.Resources;
import witch.modes.tarotrace.*;
import static java.lang.Math.*;

//====================竞速装饰====================

final class RaceOrnaments {
    static final Color GOLD = new Color(255, 218, 147);
    static final Color CREAM = new Color(255, 241, 209);
    static final Color LINE = new Color(181, 139, 97);
    static final Color MOON = new Color(223, 195, 250);
    static final Color VIOLET = new Color(214, 154, 255);

    static final double TURN = 0.65;

    private static final Shape GLASS = outline();

    private final Resources art;

    //使用游戏字体和原生分辨率绘制文字
    RaceOrnaments(Resources art) {
        this.art = art;
    }

    //所有线段在当前坐标系内绘制
    static void line(Graphics2D g, Color color, double width,
            double x, double y, double u, double v) {
        g.setColor(color);
        g.setStroke(new BasicStroke((float)width));
        g.draw(new Line2D.Double(x, y, u, v));
    }

    //柔光与徽记共用圆心
    private void glow(Graphics2D g, Color color, double x, double y, int r) {
        g.setPaint(new RadialGradientPaint(
                (float)x,
                (float)y,
                r,
                new float[]{0, 0.5f, 1},
                new Color[]{
                    new Color(color.getRGB()&0xffffff|0x87000000, true),
                    new Color(color.getRGB()&0xffffff|0x28000000, true),
                    new Color(color.getRGB()&0xffffff, true)
                }
        ));

        g.fill(new Ellipse2D.Double(x-r, y-r, r*2, r*2));
    }

    //四芒星以刻度点为几何中心
    private void star(Graphics2D g, Color color, double x, double y, double r) {
        var path = new Path2D.Double();

        path.moveTo(x, y-r*1.25);
        path.lineTo(x+r/5, y-r/5);
        path.lineTo(x+r, y);
        path.lineTo(x+r/5, y+r/5);
        path.lineTo(x, y+r*1.25);
        path.lineTo(x-r/5, y+r/5);
        path.lineTo(x-r, y);
        path.lineTo(x-r/5, y-r/5);
        path.closePath();

        g.setColor(color);
        g.fill(path);
    }

    //====================日月徽记====================

    //日月徽记以局部原点旋转，行动方额外显示冠弧和顶星
    private void crest(Graphics2D target, int x, int seat,
            Color color, boolean active) {
        var g = (Graphics2D)target.create();

        g.translate(x, 286);

        if (active) glow(g, color, 0, 0, 91);

        double scale = active ? 1.25 : 1.0125;

        g.scale(scale, scale);
        g.setColor(color);
        g.setStroke(new BasicStroke(1.8f));
        g.drawOval(-41, -41, 82, 82);

        //同心外圈和放射刻度
        for (int i = 0; i < 48; i++) {
            g.fill(new Ellipse2D.Double(-0.8, -46.8, 1.6, 1.6));

            if (i%2 == 0) {
                line(
                        g,
                        color,
                        1.6,
                        0,
                        i%6 == 0 ? -30 : -35,
                        0,
                        -39
                );
            }

            if (seat == 0 && i%4 == 0) {
                g.fillPolygon(
                        new int[]{-2, 0, 2},
                        new int[]{-16, -28, -16},
                        3
                );
            }

            g.rotate(PI/24);
        }

        //太阳与新月
        if (seat == 0) {
            g.fillOval(-13, -13, 26, 26);
        } else {
            var moon = new Area(
                    new Ellipse2D.Double(-25, -25, 50, 50)
            );

            moon.subtract(new Area(
                    new Ellipse2D.Double(-11, -31, 44, 44)
            ));

            g.fill(moon);
            star(g, color, 19, -8, 8);
        }

        //行动方冠弧
        if (active) {
            g.setStroke(new BasicStroke(2));

            for (int s : new int[]{-1, 1}) {
                g.draw(new QuadCurve2D.Double(
                        s*47,
                        -28,
                        s*35,
                        -49,
                        s*12,
                        -53
                ));

                star(g, color, s*30, -47, 4);
            }

            star(g, color, 0, -55, 10);
        }

        g.dispose();
    }

    //每行最多七格，长短行自然相错半格，数字允许超过目标分
    void player(Graphics2D g, RaceView v, int seat, boolean over) {
        int x = seat == 0 ? 124 : 1316;
        int score = v.scores().get(seat);
        int goal = v.config().goal();

        Color color = seat == 0 ? GOLD : MOON;

        crest(g, x, seat, color, !over && v.current() == seat);

        art.text(g, seat == 0 ? "玩家" : "对手", x, 404, 31, color);
        art.text(g, score+" / "+goal, x, 480, 42, color);

        //各行独立居中
        int rows = ceilDiv(goal, 7);
        int used = 0;

        for (int row = 0; row < rows; row++) {
            int end = ((row+1)*goal+rows/2)/rows;

            for (int i = used; i < end; i++) {
                int cx = x+(2*i-end-used+1)*12;
                int cy = 551+row*25;

                if (i < score) glow(g, color, cx, cy, 18);

                g.setColor(
                        i < score ? color : new Color(116, 76, 103)
                );

                g.fillPolygon(
                        new int[]{cx, cx+9, cx, cx-9},
                        new int[]{cy-9, cy, cy+9, cy},
                        4
                );
            }

            used = end;
        }
    }

    //====================疲倦进度====================

    //零和满值各占一颗星，进度线与星位共用步长
    void fatigue(Graphics2D g, RaceView v, boolean reveal) {
        int rest = v.rest();

        int limit = rest > 0
                ? RaceConfig.DURATION
                : v.limit();

        int value = rest > 0 ? rest : v.fatigue();
        int middle = (limit+1)/2;

        Color color = rest > 0 ? MOON : GOLD;

        String label, note;

        if (reveal) {
            label = "魔女启示";
            note = "双方共同观察";
        } else if (limit == 0) {
            label = "永久疲倦";
            note = "每回合尝试启示";
        } else if (rest > 0) {
            label = "疲倦 · 剩余 "+rest+" 回合";
            note = "秘密交换已停止";
        } else {
            label = "魔女 · 亢奋 "+value+" / "+limit;

            note = value < middle
                    ? "距启示 "+(middle-value)+" 点"
                    : "距疲倦 "+(limit-value)+" 点";
        }

        art.text(g, label, 425, 709, 22, reveal ? VIOLET : GOLD);
        art.text(g, note, 425, 779, 17, CREAM);

        int cells = limit == 0 ? 2 : limit;

        double step = 276.0/cells;

        line(g, LINE, 2, 287, 745, 563, 745);

        if (value > 0) {
            line(g, color, 4, 287, 745, 287+step*value, 745);
        }

        //启示格只改变颜色
        for (int i = 0; i <= cells; i++) {
            double x = 287+step*i;

            Color tone = i <= value || i == limit
                    ? color : LINE;

            if (limit == 0) {
                tone = MOON;
            } else if (rest == 0 && i == middle) {
                tone = VIOLET;
            }

            if (i == value && limit > 0) {
                glow(g, tone, x, 745, 18);
            }

            int r = i == value ? 11
                    : i == 0 || i == cells ? 9 : 6;

            star(g, tone, x, 745, min(r, step*0.45));
        }
    }

    //====================星刻圆腹沙漏====================

    //以瓶颈为原点，四段三次贝塞尔曲线构成对称瓶腹
    private static Shape outline() {
        var p = new Path2D.Double();

        p.moveTo(19, -38);

        p.curveTo(
                36, -14,
                3, -10,
                3, 0
        );

        p.curveTo(
                3, 10,
                36, 14,
                19, 38
        );

        p.lineTo(-19, 38);

        p.curveTo(
                -36, 14,
                -3, 10,
                -3, 0
        );

        p.curveTo(
                -3, -10,
                -36, -14,
                -19, -38
        );

        p.closePath();

        return p;
    }

    //上下砂面共用瓶腹裁剪，疲倦和翻转时都隐藏落砂
    void hourglass(Graphics2D target, RaceView v, boolean reveal,
            double elapsed, double turning) {
        boolean tired = v.limit() == 0 || v.rest() > 0;

        double progress = tired
                ? 1
                : (double)v.fatigue()/v.limit();

        Color color = reveal ? VIOLET : GOLD;

        Color sand = reveal ? VIOLET
                : tired ? new Color(198, 163, 212)
                : new Color(244, 202, 131);

        var g = (Graphics2D)target.create();

        //以瓶颈作为所有部件的共同旋转中心
        g.translate(720, 745);

        if (reveal) glow(g, VIOLET, 0, 0, 86);

        g.scale(1.18, 1.18);

        double t = turning/TURN;

        g.rotate(-PI*t*t*(3-2*t));

        //玻璃底色
        g.setColor(new Color(33, 12, 37));
        g.fill(GLASS);

        var grains = (Graphics2D)g.create();

        grains.clip(GLASS);
        grains.setColor(sand);

        double bottom = 34-28*sqrt(progress);

        //上半瓶砂面
        if (progress < 1) {
            double h = 1+31*sqrt(1-progress);

            grains.fill(new Rectangle2D.Double(
                    -33,
                    -h,
                    66,
                    h
            ));
        }

        //下半瓶砂堆
        if (progress > 0) {
            var pile = new Path2D.Double();

            pile.moveTo(-33, bottom+9);
            pile.quadTo(-10, bottom+7, 0, bottom);
            pile.quadTo(10, bottom+7, 33, bottom+9);

            pile.lineTo(33, 40);
            pile.lineTo(-33, 40);

            grains.fill(pile);
        }

        //翻转结束后再恢复落砂
        if (!tired && turning == 0) {
            for (double y = elapsed*36%5.2; y < bottom; y += 5.2) {
                grains.fill(new Rectangle2D.Double(
                        -1.25,
                        y,
                        2.5,
                        min(1.7, bottom-y)
                ));
            }
        }

        grains.dispose();

        //玻璃轮廓
        g.setColor(color);
        g.setStroke(new BasicStroke(2.5f));
        g.draw(GLASS);

        //瓶口、反光、星位和放射刻度
        for (int s : new int[]{-1, 1}) {
            line(g, color, 2.6, -24, s*42, 24, s*42);
            line(g, color, 2.6, -14, s*46, 14, s*46);

            g.setStroke(new BasicStroke(1.7f));

            g.draw(new QuadCurve2D.Double(
                    s*17,
                    s*31,
                    s*20,
                    s*21,
                    s*11,
                    s*16
            ));

            star(g, color, s*32, 0, 5);

            for (int i = 1; i < 12; i++) {
                double a = toRadians((i-6)*7.735);
                double x = s*cos(a);
                double y = s*sin(a);

                int r = i%3 == 0 ? 47 : 42;

                line(
                        g,
                        color,
                        1.6,
                        x*37,
                        y*37,
                        x*r,
                        y*r
                );
            }
        }

        //启示阶段额外的紫色星光
        if (reveal) {
            star(g, VIOLET, -41, -18, 6);
            star(g, VIOLET, 41, 18, 6);
            star(g, VIOLET, 0, 0, 11);
        }

        g.dispose();
    }

    //====================命运牌====================

    //命运牌每排最多八个，末排独立居中
    void destiny(Graphics2D g, RaceView v) {
        var cards = v.destiny();

        if (cards.isEmpty()) {
            art.text(g, "无命运牌", 1015, 745, 21, GOLD);
            return;
        }

        art.text(
                g,
                "命运牌 · 每对 "+v.config().destinyScore()+" 分",
                1015,
                704,
                21,
                GOLD
        );

        int rows = ceilDiv(cards.size(), 8);
        int cols = ceilDiv(cards.size(), rows);

        for (int i = 0; i < cards.size(); i++) {
            int row = i/cols;
            int count = min(cols, cards.size()-row*cols);

            int x = 1015+(2*(i%cols)-count+1)*min(35, 180/count);

            art.text(
                    g,
                    cards.get(i).toString(),
                    x,
                    759+14*(2*row-rows+1),
                    rows == 1 ? 24 : 18,
                    CREAM
            );
        }
    }
}