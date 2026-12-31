package witch.game.widgets;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.*;
import static java.lang.Math.*;

//====================夜蝠迁徙====================

public final class Transition {
    private static final double DURATION = 0.8;
    private static final double[] U = {0, .23, .42, .53, .73, 1, .57, .13, .09, 0};
    private record Bat(double r, double offset, double y, double phase) {}
    private record Atlas(int w, int h, BufferedImage[][] images) {}
    private static volatile Atlas ready;
    private static Thread worker;
    private static int width, height;
    private final Bat[] bats = new Bat[180];
    private final BufferedImage old, next, veil;
    private final boolean back;
    private double time;

    //保留原始群落顺序和波浪遮罩
    public Transition(BufferedImage old, BufferedImage next, boolean back) {
        this.old = old;
        this.next = next;
        this.back = back;
        var rng = new Random(66);
        for (int i = 0; i < bats.length; i++) {
            bats[i] = new Bat(rng.nextDouble(7, 42), rng.nextDouble(-130, 130),
                    rng.nextDouble(-65, 465), rng.nextDouble(2*PI));
        }
        Arrays.sort(bats, Comparator.comparingDouble(Bat::r));
        int w = max(2, old.getWidth()/3);
        veil = new BufferedImage(w, 6, BufferedImage.TYPE_INT_ARGB_PRE);
        for (int x = 0; x < w; x++) {
            int alpha = (int)round(252*exp(-pow((2.0*x/w-1)*2.4, 2)));
            for (int y = 0; y < 6; y++) veil.setRGB(x, y, alpha << 24 | 0x10031f);
        }
    }

    //按原轮廓绘制单只蝙蝠
    private static void shape(Graphics2D g, double x, double y, double rx, double ry, double r, double flap) {
        double[] v = {.34, .09, .16, -.02, .03, -.5-.46*flap, -.37-.28*flap, -.07, -.27, -.15};
        var p = new Path2D.Double();
        p.moveTo(x, y+ry*v[0]);
        for (int j = 1; j < U.length; j++) p.lineTo(x+rx*U[j], y+ry*(v[j]+.14*U[j]));
        for (int j = U.length-2; j >= 0; j--) p.lineTo(x-rx*U[j], y+ry*(v[j]-.14*U[j]));
        g.setColor(new Color((int)(49-r), 4, (int)(78-1.3*r)));
        g.fill(p);
    }

    //窗口稳定后后台生成当前分辨率的尺寸和翼幅图集
    public static void prepare(int w, int h) {
        if (width == w && height == h) return;
        width = w;
        height = h;
        if (worker != null) worker.interrupt();
        ready = null;
        if ((long)w*h > 5_000_000) return;
        worker = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(180);
            } catch (InterruptedException error) {
                return;
            }
            var images = new BufferedImage[18][17];
            for (int i = 0; i < images.length; i++) {
                double r = 8+2*i, rx = w*r/640, ry = h*r/400;
                int x = (int)ceil(rx)+1, y = (int)ceil(1.1*ry)+1;
                for (int j = 0; j < images[i].length; j++) {
                    if (Thread.currentThread().isInterrupted()) return;
                    var image = new BufferedImage(2*x, y+(int)ceil(.34*ry)+1, BufferedImage.TYPE_INT_ARGB_PRE);
                    var g = image.createGraphics();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    shape(g, x, y, rx, ry, r, (j-8)/8.0);
                    g.dispose();
                    images[i][j] = image;
                }
            }
            if (!Thread.currentThread().isInterrupted()) ready = new Atlas(w, h, images);
        });
    }

    //保持原有转场时间
    public boolean update(double dt) { time += dt; return time >= DURATION; }

    //位置始终连续计算，图集未就绪时直接绘制轮廓
    public void draw(Graphics2D g) {
        int w = old.getWidth(), h = old.getHeight();
        double sx = w/640.0, sy = h/400.0, front = 1100*time/DURATION-230;
        g.drawImage(old, 0, 0, null);
        for (int y = 0; y < h; y += 6) {
            int x = (int)round(sx*(front+35*sin(y/sy/80+5*time)));
            if (back) x = w-x;
            int a = back ? max(0, x) : 0, b = back ? w : min(w, x);
            if (b > a) g.drawImage(next, a, y, b, y+6, a, y, b, y+6, null);
            int left = x-veil.getWidth()/2;
            if (left < w && left+veil.getWidth() > 0) g.drawImage(veil, left, y, null);
        }
        var atlas = ready;
        for (var bat : bats) {
            double r = bat.r, y = bat.y+26*sin(bat.phase+9*time);
            if (y+.34*r < 0 || y-1.1*r > 400) continue;
            double x = front+bat.offset+35*sin(y/80+5*time);
            if (back) x = 640-x;
            if (x+r < 0 || x-r > 640) continue;
            double flap = sin(23*time+bat.phase);
            if (atlas == null || atlas.w != w || atlas.h != h) {
                shape(g, x*sx, y*sy, r*sx, r*sy, r, flap);
            } else {
                int i = (int)round((r-8)/2);
                var image = atlas.images[i][8+(int)round(flap*8)];
                int top = (int)ceil(1.1*(8+2*i)*sy)+1;
                g.drawImage(image, (int)round(x*sx)-image.getWidth()/2, (int)round(y*sy)-top, null);
            }
        }
    }
}
