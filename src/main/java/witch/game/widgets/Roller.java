package witch.game.widgets;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.HashMap;
import java.util.function.DoubleUnaryOperator;
import static java.lang.Math.*;
import static witch.game.Resources.*;

//====================透视滚筒====================

public final class Roller {
    private static final double HALF = 40, STEP = 2*PI/24, R = HALF/tan(STEP/2), F = 420;
    private final String[] items;
    private final Font font;
    private final HashMap<Integer, BufferedImage> labels = new HashMap<>(), cache = new HashMap<>();
    private int target;
    private double position, scale;

    //菜单逻辑位置可以跨越首尾
    public Roller(Font font, String... items) {
        this.font = font;
        this.items = items.clone();
    }

    //取得高亮项的名称
    public String selected() { return items[floorMod(target, items.length)]; }

    //返回主菜单时直接吸附
    public void settle() { position = target; }

    //按输入方向滚动
    public void move(int steps) { target += steps; }

    //只激活已静止的中央项
    public boolean confirm(int index) {
        if (index == target && position == target) return true;
        target = index;
        return false;
    }

    //指数缓动并吸附到整数位置
    static double step(double position, int target, double dt) {
        position += (target-position)*(1-exp(-14*dt));
        return abs(target-position) < 0.002 ? target : position;
    }

    //推进主菜单位置
    public void update(double dt) { position = step(position, target, dt); }

    //====================面片几何====================

    record Face(double cos, double sin, double depth) {
        //投影局部高度
        double edge(double h) { return F*(R*sin+h*cos)/(depth+h*sin); }

        //反求局部高度
        double local(double y) { return (y*depth-F*R*sin)/(F*cos-y*sin); }

        //求该行宽度比例
        double ratio(double h) { return F/(depth+h*sin); }
    }

    //排除不可见的背面
    static Face face(double d) {
        double c = cos(d*STEP);
        if (abs(d) >= 3.5 || (F+R)*c <= R) return null;
        return new Face(c, sin(d*STEP), F+R*(1-c));
    }

    //入场期间点击由场景消耗，完成后按投影宽度判断
    public Integer hit(double x, double y) {
        int first = (int)floor(position);
        for (int i = first-3; i <= first+4; i++) {
            var f = face(i-position);
            if (f != null && y >= f.edge(-HALF) && y < f.edge(HALF)
                    && abs(x) <= 216*f.ratio(f.local(y))) return i;
        }
        return null;
    }

    //生成双倍采样字形
    private BufferedImage label(int index) {
        var g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        smooth(g);
        Shape shape = glyphs(g, font.deriveFont((float)(64*scale)), items[index], 12*scale);
        g.dispose();
        var b = shape.getBounds();
        var mask = new BufferedImage(b.width+2, b.height+2, BufferedImage.TYPE_INT_ARGB);
        g = mask.createGraphics();
        smooth(g);
        g.translate(1, 1);
        g.fill(shape);
        g.dispose();
        return mask;
    }

    //逐扫描线投影，以四个子像素的平均覆盖率着色
    private BufferedImage project(int item, Face f, double offset) {
        var mask = labels.computeIfAbsent(item, this::label);
        int w = mask.getWidth(), h = mask.getHeight();
        int width = w/2+2, rows = max(1, (int)round((f.edge(HALF)-f.edge(-HALF))*scale));
        var image = new BufferedImage(width, rows, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = ((DataBufferInt)mask.getRaster().getDataBuffer()).getData();
        int[] alpha = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        double focus = max(0, 1-abs(offset));
        int rgb = new Color(255, (int)round(242-34*focus), (int)round(220-146*focus)).getRGB() & 0xffffff;
        double top = f.edge(-HALF);
        for (int j = 0; j < 2*rows; j++) {
            double local = f.local(top+(j+0.5)/(2*scale));
            int y = (int)floor(h/2.0+2*scale*local);
            if (y < 0 || y >= h) continue;
            double ratio = f.ratio(local);
            int src = y*w, dst = j/2*width;
            for (int i = 0; i < 2*width; i++) {
                int x = (int)floor(w/2.0+(i+0.5-width)/ratio);
                if (x >= 0 && x < w) alpha[dst+i/2] += pixels[src+x] >>> 24;
            }
        }
        for (int i = 0; i < alpha.length; i++) alpha[i] = (alpha[i]/4 << 24) | rgb;
        return image;
    }

    //按实际设备缩放重建字形，只缓存静止投影
    public void draw(Graphics2D g, DoubleUnaryOperator progress) {
        double s = g.getTransform().getScaleX();
        if (s != scale) {
            scale = s;
            cache.clear();
            labels.clear();
        }
        var base = g.getComposite();
        int first = (int)floor(position);
        for (int i = first-3; i <= first+4; i++) {
            double d = i-position, enter = progress.applyAsDouble(0.60+0.12*(i-first+3));
            var f = face(d);
            if (f == null || enter <= 0) continue;
            int item = floorMod(i, items.length), key = item*8+i-first;
            var image = position == target ? cache.get(key) : null;
            if (image == null) {
                image = project(item, f, d);
                if (position == target) cache.put(key, image);
            }
            g.setComposite(AlphaComposite.SrcOver.derive((float)(enter*(1-pow(d/3.5, 2)))));
            //对齐物理像素，避免双倍采样后再因半像素平移变模糊
            var device = g.getTransform();
            double x = device.getTranslateX(), y = device.getTranslateY();
            var t = AffineTransform.getTranslateInstance((round(x-32*(1-enter)*s-image.getWidth()/2.0)-x)/s,
                    (round(y+f.edge(-HALF)*s)-y)/s);
            t.scale(1/s, 1/s);
            g.drawImage(image, t, null);
        }
        g.setComposite(base);
    }
}
