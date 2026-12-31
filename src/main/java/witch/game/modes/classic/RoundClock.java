package witch.game.modes.classic;

import java.awt.*;
import java.awt.geom.*;
import java.util.Locale;
import witch.game.Resources;
import static java.lang.Math.*;

//====================经典回合钟====================

final class RoundClock {
    static final Color GOLD = new Color(255, 218, 147), CREAM = new Color(255, 241, 209);
    static final Color LINE = new Color(155, 112, 102), INK = new Color(28, 10, 39);
    private double hour = 30, minute;

    //跨回合保留累计角度，分针始终顺时针推进
    void update(double dt, int turn, int step, boolean duel) {
        double weight = 1-pow(0.001, dt/0.38);
        hour += (30.0*turn-hour)*weight;
        minute += (360*(turn-1+step/(duel ? 5.0 : 3.0))-minute)*weight;
    }

    //按设计画布绘制细长四芒星
    static void star(Graphics2D g, int x, int y, int radius) {
        var path = new Path2D.Double();
        double d = radius/4.0;
        path.moveTo(x, y-radius);
        path.lineTo(x+d, y-d);
        path.lineTo(x+radius, y);
        path.lineTo(x+d, y+d);
        path.lineTo(x, y+radius);
        path.lineTo(x-d, y+d);
        path.lineTo(x-radius, y);
        path.lineTo(x-d, y-d);
        path.closePath();
        g.setColor(GOLD);
        g.fill(path);
    }

    //直杆在星尾达到完全不透明，外段四芒星保持纯色
    private void hand(Graphics2D target, double angle, Color color, double width,
            double mid, double tip, double spread) {
        var g = (Graphics2D)target.create();
        g.rotate(toRadians(angle));
        double start = 105*0.2, base = mid-(tip-mid)*0.83;
        var clear = new Color(color.getRGB()&0xffffff, true);
        g.setPaint(new GradientPaint(0, (float)-start, clear, 0, (float)-base, color));
        g.fill(new Rectangle2D.Double(-width/2, -mid, width, mid-start));

        var head = new Path2D.Double();
        head.moveTo(0, -tip);
        head.quadTo(0, -mid, spread, -mid);
        head.quadTo(0, -mid, 0, -base);
        head.quadTo(0, -mid, -spread, -mid);
        head.quadTo(0, -mid, 0, -tip);
        g.setColor(color);
        g.fill(head);
        g.dispose();
    }

    //按窗口实际分辨率绘制表盘与中央回合数
    void draw(Graphics2D target, Resources art, int x, int y, int turn) {
        var g = (Graphics2D)target.create();
        g.translate(x, y);
        g.scale(272.0/240, 272.0/240);

        g.setStroke(new BasicStroke(1.75f));
        g.setColor(LINE);
        for (int r : new int[]{82, 105}) {
            g.drawOval(-r, -r, 2*r, 2*r);
        }

        g.setColor(GOLD);
        for (int a = 0; a < 360; a += 90) {
            g.drawArc(-110, -110, 220, 220, a-19, 38);
        }

        for (int i = 0; i < 60; i++) {
            boolean major = i%5 == 0;
            g.setColor(major ? GOLD : LINE);
            g.setStroke(new BasicStroke(major ? 2.25f : 1.5f));
            g.drawLine(0, major ? -87 : -96, 0, -102);
            g.rotate(PI/30);
        }

        hand(g, hour, GOLD, 2.65, 66, 81, 7.7);
        hand(g, minute, CREAM, 1.75, 86, 104, 5.6);
        g.dispose();

        String value = String.format(Locale.ROOT, "%02d", turn);
        art.text(target, value, x, y-9, max(20, 88/value.length()), CREAM);
        art.text(target, "回 合", x, y+27, 14, GOLD);
    }
}