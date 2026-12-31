package witch.game.widgets;

import java.awt.*;
import java.awt.image.BufferedImage;
import witch.game.*;
import static java.lang.Math.*;

//====================错层渐隐====================

public final class Shift {
    private static final int[] CUTS = {0, 144, 504, 768, App.H};
    private final SceneUI[] pages;
    private final BufferedImage[] ui;
    private final int direction;
    private final BufferedImage[] layers = new BufferedImage[4];
    private double time;

    //在旧页面离开前保存前景和背景
    public Shift(SceneUI from, SceneUI to, boolean back) {
        direction = back ? -1 : 1;
        pages = new SceneUI[]{from, to};
        ui = new BufferedImage[]{capture(from), capture(to)};
    }

    //独立截取左侧前景
    private BufferedImage capture(SceneUI page) {
        var layer = new BufferedImage(650, App.H, BufferedImage.TYPE_INT_ARGB_PRE);
        var g = layer.createGraphics();
        Resources.smooth(g);
        page.foreground(g);
        g.dispose();
        return layer;
    }

    //每层按实际显示尺寸缩放一次，透明前景保留预乘颜色
    private BufferedImage fit(BufferedImage source, int w, int h) {
        if (source.getWidth() == w && source.getHeight() == h) return source;
        var image = new BufferedImage(w, h, source.getType());
        var g = image.createGraphics();
        Resources.smooth(g);
        g.setComposite(AlphaComposite.Src);
        g.drawImage(source, 0, 0, w, h, null);
        g.dispose();
        return image;
    }

    //平滑起止
    private float ease(double progress) {
        double p = clamp(progress, 0, 1);
        return (float)(p*p*(3-2*p));
    }

    //转场时间为零点五六秒
    public boolean update(double dt) {
        time += dt/0.56;
        return time >= 1;
    }

    //使用设备像素合成，避免每帧同时缩放多个半透明图层
    public void draw(Graphics2D target) {
        var t = target.getTransform();
        int w = max(1, (int)round(App.W*t.getScaleX()));
        int h = max(1, (int)round(App.H*t.getScaleY()));
        int width = max(1, (int)round(ui[0].getWidth()*t.getScaleX()));
        if (layers[0] == null || layers[0].getWidth() != w || layers[0].getHeight() != h) {
            for (int i = 0; i < 2; i++) {
                layers[i] = pages[i].layer(target);
                layers[i+2] = fit(ui[i], width, h);
            }
        }
        var g = (Graphics2D)target.create();
        t.setToTranslation(round(t.getTranslateX()), round(t.getTranslateY()));
        g.setTransform(t);
        g.drawImage(layers[0], 0, 0, null);
        g.setComposite(AlphaComposite.SrcOver.derive(ease(time)));
        g.drawImage(layers[1], 0, 0, null);

        //聊天区域只改变透明度，其他各层依次滑动
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < CUTS.length-1; i++) {
                float p = ease(i == 2 ? time : (time-.06*i-.34*side)/.48);
                float alpha = side == 0 ? 1-p : p;
                if (alpha <= 0) continue;
                int x = i == 2 ? 0 : round(direction*(2*side-1)*80*(1-alpha)*w/App.W);
                int y = round((float)CUTS[i]*h/App.H), bottom = round((float)CUTS[i+1]*h/App.H);
                g.setComposite(AlphaComposite.SrcOver.derive(alpha));
                g.drawImage(layers[side+2], x, y, x+width, bottom, 0, y, width, bottom, null);
            }
        }
        g.dispose();
    }
}
