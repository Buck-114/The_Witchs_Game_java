package witch.game.scenes;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Random;
import witch.game.App;
import witch.game.widgets.Roller;
import static java.awt.event.KeyEvent.*;
import static java.lang.Math.*;
import static witch.game.Resources.*;

//====================主菜单====================

public final class MainMenu implements Scene {
    private static final double INTRO = 1.87;
    private static final String ENGLISH = "THE WITCH’S GAME";
    private final App app;
    private final Roller roller;
    private record Dust(double u, double v, double speed, double frequency, double phase, double radius) {}
    private final Dust[] stars = new Dust[45];
    private BufferedImage bg, witch;
    private Shape title, subtitle, footer, hint;
    private double time, width, height, scale, left, top, witchY, until;
    private String notice = "";

    //星尘随机源与对局随机源独立
    public MainMenu(App app) {
        this.app = app;
        roller = new Roller(app.art.font, "开始游戏", "新手教程", "联机大厅", "收藏与装扮", "回放与统计", "游戏设置", "退出游戏");
        var rng = new Random();
        for (int i = 0; i < stars.length; i++) {
            stars[i] = new Dust(rng.nextDouble(), rng.nextDouble(), rng.nextDouble(0.012, 0.038),
                    rng.nextDouble(0.6, 1.5), rng.nextDouble(2*PI), rng.nextDouble(0.8, 2.2));
        }
    }

    //返回时保留选择，首屏只播放一次
    public void enter() {
        roller.settle();
        if (bg != null) skip();
        until = 0;
    }

    //独立计算各层三次缓出
    private double progress(double delay, double duration) {
        return 1-pow(1-clamp((time-delay)/duration, 0, 1), 3);
    }

    //更新入场和滚筒
    public void update(double dt) {
        time += dt;
        roller.update(dt);
    }

    //====================静态图层====================

    //从顶部居中裁剪，保留像素画的硬边
    private void background() {
        var image = app.art.image("images/intro_bg_high.png");
        int w = (int)round(width*scale), h = (int)round(height*scale);
        double factor = 0.935*min((double)image.getWidth()/w, (double)image.getHeight()/h);
        int sw = (int)round(factor*w), sx = (image.getWidth()-sw)/2;
        bg = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = bg.createGraphics();
        g.drawImage(image, 0, 0, w, h, sx, 0, sx+sw, (int)round(factor*h), null);
        g.setPaint(new GradientPaint(0, h*0.65f, new Color(22, 6, 32, 0), 0, h, new Color(22, 6, 32, 217)));
        g.fillRect(0, 0, w, h);
        g.setPaint(new LinearGradientPaint(0, 0, w, 0, new float[]{0, .25f, .5f, .75f, 1},
                new Color[]{new Color(16, 5, 31, 247), new Color(33, 13, 64, 222),
                        new Color(49, 17, 70, 89), new Color(57, 21, 86, 60), new Color(66, 25, 102, 37)}));
        g.fillRect(0, 0, w, h);
        g.dispose();
    }

    //从标题右侧推算立绘宽度并渐隐底部
    private void portrait() {
        var source = app.art.image("witch_wave.png");
        var b = title.getBounds2D();
        witchY = top+188-b.getHeight()/2-2;
        double fit = min((width-left-b.getWidth())/2/source.getWidth(), (height-52-witchY)/source.getHeight());
        int w = max(1, (int)round(fit*source.getWidth()*scale)), h = max(1, (int)round(fit*source.getHeight()*scale));
        witch = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        var g = witch.createGraphics();
        smooth(g);
        g.drawImage(source, 0, 0, w, h, null);
        g.setComposite(AlphaComposite.DstIn);
        g.setPaint(new GradientPaint(0, (float)max(0, h-96*scale), Color.BLACK, 0, h, new Color(0, true)));
        g.fillRect(0, 0, w, h);
        g.dispose();
    }

    //窗口或屏幕像素密度改变后重建图层
    private void layout(Graphics2D g, double w, double h) {
        width = w;
        height = h;
        scale = g.getTransform().getScaleX();
        left = w*0.1;
        top = (h-App.H)/2;
        var font = app.art.font;
        title = glyphs(g, font.deriveFont(81f), App.TITLE, 8);
        subtitle = glyphs(g, new Font(Font.SERIF, Font.BOLD, 18), ENGLISH, 6);
        footer = glyphs(g, font.deriveFont(16f), ENGLISH, 2);
        hint = glyphs(g, font.deriveFont(16f), "↑ ↓ / 滚轮选择    ·    Enter 确认    ·    Esc 退出", 0);
        background();
        portrait();
    }

    //====================动态绘制====================

    //绘制金紫双层光晕和上浮星尘
    private void dust(Graphics2D g) {
        for (var p : stars) {
            double wave = sin(time*p.frequency+p.phase);
            double x = p.u*width+12*wave, v = (p.v-time*p.speed+0.03)/1.06;
            double y = ((v-floor(v))*1.06-0.03)*height;
            g.setColor(p.phase < PI ? new Color(255, 220, 157) : new Color(215, 177, 255));
            for (int k = 4; k >= 1; k /= 2) {
                double r = p.radius*k;
                double opacity = (110+65*wave)/255/(k == 4 ? 10 : k == 2 ? 3 : 1);
                g.setComposite(AlphaComposite.SrcOver.derive((float)opacity));
                g.fill(new Ellipse2D.Double(x-r, y-r, 2*r, 2*r));
            }
        }
        g.setComposite(AlphaComposite.SrcOver);
    }

    //按左侧中点定位字形
    private void words(Graphics2D g, Shape shape, double x, double y, Color color, double alpha) {
        g.setComposite(AlphaComposite.SrcOver.derive((float)alpha));
        g.setColor(color);
        g.fill(AffineTransform.getTranslateInstance(x, y-shape.getBounds2D().getHeight()/2).createTransformedShape(shape));
        g.setComposite(AlphaComposite.SrcOver);
    }

    //绘制标题、阴影和展开的金线
    private void heading(Graphics2D g) {
        double a = progress(0, 0.85), b = progress(0.25, 0.65), y = top+186+24*(1-a);
        words(g, title, left, y+4, new Color(50, 16, 63), a);
        words(g, title, left, y, WHITE, a);
        words(g, subtitle, left+3, top+266+14*(1-b), GOLD, b);
        g.setPaint(new GradientPaint((float)left, 0, new Color(255, 208, 74, 220),
                (float)left+424, 0, new Color(255, 208, 74, 0)));
        g.fill(new Rectangle2D.Double(left, top+307, 424*progress(0.4, 0.7), 1));
    }

    //绘制内凹四芒星、选中栏和两端刻度
    private void bar(Graphics2D g) {
        var edge = new Color(171, 109, 227, 0);
        g.setPaint(new LinearGradientPaint(-216, 0, 216, 0, new float[]{0, .5f, 1},
                new Color[]{edge, new Color(171, 109, 227, 85), edge}));
        g.setComposite(AlphaComposite.SrcOver.derive((float)progress(0.96, 0.55)));
        g.fillRect(-216, -37, 432, 74);
        g.setComposite(AlphaComposite.SrcOver);
        if (time < 0.96) return;
        var star = new Path2D.Double();
        star.moveTo(0, -8);
        star.quadTo(1.28, -1.28, 8, 0);
        star.quadTo(1.28, 1.28, 0, 8);
        star.quadTo(-1.28, 1.28, -8, 0);
        star.quadTo(-1.28, -1.28, 0, -8);
        for (int side : new int[]{-1, 1}) {
            g.setColor(GOLD);
            g.fill(AffineTransform.getTranslateInstance(side*168, 0).createTransformedShape(star));
            g.setColor(new Color(151, 112, 66));
            for (int y : new int[]{-37, 37}) g.drawLine(side*116, y, side*192, y);
        }
    }

    //按原始图层顺序合成页面
    public void draw(Graphics2D g, double w, double h) {
        if (w != width || h != height || scale != g.getTransform().getScaleX()) layout(g, w, h);
        g.drawImage(bg, AffineTransform.getScaleInstance(1/scale, 1/scale), null);
        dust(g);
        heading(g);
        var wheel = (Graphics2D)g.create();
        wheel.translate(left+216, top+561);
        bar(wheel);
        roller.draw(wheel, delay -> progress(delay, 0.55));
        wheel.dispose();
        double p = progress(0.30, 1.10), foot = progress(1.15, 0.55);
        var t = AffineTransform.getTranslateInstance(w-84-witch.getWidth()/scale+36*(1-p), witchY);
        t.scale(1/scale, 1/scale);
        g.setComposite(AlphaComposite.SrcOver.derive((float)p));
        g.drawImage(witch, t, null);
        words(g, footer, 27, h-26, DIM, foot);
        words(g, hint, w-30-hint.getBounds2D().getWidth(), h-26, DIM, foot);
        if (time < until) app.art.text(g, notice, (int)left+216, (int)top+802, 19, GOLD);
    }

    //====================交互====================

    //跳过入场的操作不激活菜单
    public boolean skip() {
        if (time >= INTRO) return false;
        time = INTRO;
        return true;
    }

    //按当前项目启动场景
    private void activate() {
        switch (roller.selected()) {
            case "开始游戏" -> app.change(new Ready(app));
            case "联机大厅" -> app.change(new OnlineLobby(app));
            case "退出游戏" -> app.close();
            default -> {
                notice = roller.selected().equals("游戏设置") ? "1 至 5 切换分辨率    Alt + Enter 全屏"
                        : roller.selected()+" · 暂未开放";
                until = time+3;
            }
        }
    }

    //上下来回循环，右方向键或回车确认
    public void key(int code) {
        switch (code) {
            case VK_UP -> wheel(-1);
            case VK_DOWN -> wheel(1);
            case VK_RIGHT, VK_ENTER -> { skip(); activate(); }
            case VK_SPACE -> skip();
            case VK_ESCAPE -> app.close();
        }
    }

    //滚动立即结束入场
    public void wheel(int steps) {
        skip();
        until = 0;
        roller.move(steps);
    }

    //转换为滚筒局部坐标
    public Integer hit(double x, double y) { return roller.hit(x-left-216, y-top-561); }

    //第一次点非中央项只滚动
    public void click(int index) {
        until = 0;
        if (roller.confirm(index)) activate();
    }
}