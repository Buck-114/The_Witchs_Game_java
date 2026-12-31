package witch.game.widgets;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Random;
import javax.swing.JTextField;
import witch.game.*;
import witch.game.scenes.Scene;
import static java.lang.Math.*;

//====================大厅与准备页====================

public abstract class SceneUI implements Scene {
    public static final Color GOLD = new Color(255, 218, 147);
    protected static final Color WHITE = Resources.WHITE, MUTED = new Color(210, 186, 222);
    protected final App app;
    protected final Resources art;
    protected final Point mouse = new Point(-1, -1);
    private final String background;
    private final int opacity;

    //单独保存有遮罩的背景，转场可独立混合
    protected SceneUI(App app, String name, int opacity) {
        this.app = app;
        art = app.art;
        this.background = name;
        this.opacity = opacity;
    }

    //常态绘制和错层转场共用同一张底图
    final BufferedImage layer(Graphics2D g) { return art.layer(g, background, opacity); }

    //使用设计坐标保存悬停位置
    public void move(double x, double y) { mouse.setLocation(floor(x), floor(y)); }

    //允许选项箭头在按下时启动长按
    public boolean press(int index) { return false; }

    //松开或打断按压
    public void release() {}

    //只为聊天输入提供原生编辑器
    public JTextField editor() { return null; }

    //关闭聊天焦点
    public void blur() {}

    //退出时清理输入
    public void leave() {
        release();
        blur();
        mouse.setLocation(-1, -1);
    }

    //绘制上层交互元素
    protected abstract void foreground(Graphics2D g);

    //将两层合成到当前画布
    public void draw(Graphics2D g, double w, double h) {
        g.drawImage(layer(g), 0, 0, App.W, App.H, null);
        foreground(g);
    }

    //绘制渐隐金线
    protected void divider(Graphics2D g, int y, int width, int alpha) {
        g.setPaint(new GradientPaint(100, y, new Color(255, 208, 74, alpha),
                100+width, y, new Color(255, 208, 74, 0)));
        g.fillRect(100, y, width, 1);
    }

    //保留标题字距和阴影
    protected void heading(Graphics2D g, String cn, String en, int y) {
        var title = Resources.glyphs(g, art.font.deriveFont(52f), cn, 7);
        var sub = Resources.glyphs(g, new Font(Font.SERIF, Font.BOLD, 16), en, 5);
        var t = AffineTransform.getTranslateInstance(101, y+43-title.getBounds2D().getHeight()/2);
        g.setColor(new Color(50, 16, 63));
        g.fill(t.createTransformedShape(title));
        t.translate(0, -3);
        g.setColor(WHITE);
        g.fill(t.createTransformedShape(title));
        g.setColor(Resources.GOLD);
        g.fill(AffineTransform.getTranslateInstance(100, y+82).createTransformedShape(sub));
        divider(g, y+114, 424, 220);
    }

    //====================星轨月相按钮====================

    //按相位绘制月影、准备印记和星座
    protected void moon(Graphics2D target, String title, boolean hover, double clock, int phase) {
        var g = (Graphics2D)target.create();
        g.translate(290, 774);
        double p = phase/24.0;
        p = p*p*(3-2*p);
        Color gold = hover ? new Color(255, 237, 197)
                : new Color(255, 198+(int)round(15*p), 110+(int)round(25*p));
        var mist = (Graphics2D)g.create();
        mist.translate(145, 30);
        mist.scale(140, 30);
        mist.setPaint(new RadialGradientPaint(0, 0, 1, new float[]{0, .5f, 1},
                new Color[]{new Color(116, 38, 198, hover ? 210 : 145), new Color(116, 38, 198, hover ? 80 : 55),
                        new Color(116, 38, 198, 0)}));
        mist.fillOval(-1, -1, 2, 2);
        mist.dispose();
        var rng = new Random(114);
        for (int i = 0; i < 165; i++) {
            int x = rng.nextInt(10, 280), y = (int)round(30+9*rng.nextGaussian());
            if (y < 4 || y > 55 || abs(x-145) <= 61 && abs(y-30) <= 14) continue;
            g.setColor(new Color(gold.getRed(), gold.getGreen(), gold.getBlue(), rng.nextInt(65, 256)));
            g.fillRect(x, y, 1, 1);
        }
        g.setColor(gold);
        g.setStroke(new BasicStroke(.8f));
        for (int side : new int[]{-1, 1}) {
            g.draw(new QuadCurve2D.Double(145, 30+side*15.9, 145+side*42, 30+side*26.656,
                    145+side*84, 30+side*9.184));
        }
        g.drawPolyline(new int[]{218, 229, 243, 257}, new int[]{44, 30, 27, 17}, 4);
        int[][] stars = {{218, 44, 3}, {229, 30, 5}, {243, 27, 3}, {257, 17, 7}, {72, 20, 3}, {29, 34, 2}};
        for (var star : stars) {
            int x = star[0], y = star[1], r = star[2];
            g.fillPolygon(new int[]{x, x+1, x+r, x+1, x, x-1, x-r, x-1},
                    new int[]{y-r, y-1, y, y+1, y+r, y+1, y, y-1}, 8);
        }
        g.setPaint(new RadialGradientPaint(53, 30, 26, new float[]{0, 1},
                new Color[]{new Color(255, 205, 126, hover ? 140 : 72), new Color(255, 205, 126, 0)}));
        g.fillOval(27, 4, 52, 52);
        var moon = new Area(new Ellipse2D.Double(39, 16, 28, 28));
        double shift = round(52*p)/3;
        moon.subtract(new Area(new Ellipse2D.Double(58+shift-38.0/3, 26-shift-38.0/3, 76.0/3, 76.0/3)));
        g.setColor(gold);
        g.fill(moon);
        if (phase > 16) {
            g.setComposite(AlphaComposite.SrcOver.derive((phase-16)/8f));
            g.drawOval(35, 12, 36, 36);
            g.setColor(new Color(68, 24, 60));
            g.setStroke(new BasicStroke(3));
            g.drawPolyline(new int[]{45, 51, 61}, new int[]{30, 35, 24}, 3);
        }
        for (int i = 0; i < 24; i++) {
            float light = (float)((1-phase/24.0)*(.5+.5*cos(clock*2+i)));
            if (light <= .15) continue;
            g.setComposite(AlphaComposite.SrcOver.derive(light));
            g.setColor(GOLD);
            g.fillRect(19+i*17%63+169*(i%2)+(int)round(3*cos(clock+i)), 30+(int)round(17*sin(clock+i*2.4)), 1, 1);
        }
        g.setComposite(AlphaComposite.SrcOver);
        art.text(g, String.join(" ", title.split("")), 145, 30, 22, hover ? Color.WHITE : new Color(255, 237, 195));
        g.dispose();
    }
}
