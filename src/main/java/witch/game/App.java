package witch.game;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.swing.*;
import witch.game.scenes.*;
import witch.game.widgets.*;

//====================应用程序====================

public final class App {
    public static final int W = 1440, H = 900;
    public static final String TITLE = "魔女的游戏";
    public final Resources art;
    public final MainMenu menu;
    private final Runnable quit;
    private int width = W, height = H;
    private double scale = 1, dpi = 1, left, top;
    private Integer down;
    Scene scene;
    Transition fx;
    private Shift shift;
    private Velvet curtain;

    //首次进入主菜单，之后始终复用该实例
    public App(Resources art, Runnable quit) {
        this.art = art;
        this.quit = quit;
        scene = menu = new MainMenu(this);
        scene.enter();
    }

    //在事件线程建立窗口
    public static void launch() {
        SwingUtilities.invokeLater(() -> {
            try {
                new Display(new Resources());
            } catch (IOException | FontFormatException | RuntimeException error) {
                error.printStackTrace();
                JOptionPane.showMessageDialog(null, "请检查 assets 目录\n"+error, TITLE, JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    //退出当前对局并关闭窗口
    public void close() {
        if (curtain != null) curtain.close();
        scene.leave();
        quit.run();
    }

    //按窗口尺寸计算实际画布和点击原点
    public void resize(int w, int h) {
        if (w <= 0 || h <= 0 || w == width && h == height) return;
        width = w;
        height = h;
        scale = Math.min((double)w/W, (double)h/H);
        left = (w-W*scale)/2;
        top = (h-H*scale)/2;
        fx = null;
        shift = null;
        cancel();
    }

    //截取包含留边的当前画面
    private BufferedImage snapshot() {
        var image = new BufferedImage((int)Math.ceil(width*dpi), (int)Math.ceil(height*dpi),
                BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.scale(dpi, dpi);
        draw(g);
        g.dispose();
        return image;
    }

    //转场中锁定场景输入
    boolean blocked() { return fx != null || shift != null || curtain != null; }

    //保留准备页或旧身份，闭幕后才显示新牌桌
    public void switchSides(Runnable swap) {
        cancel();
        var before = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        var g = before.createGraphics();
        Resources.smooth(g);
        scene.draw(g, W, H);
        g.dispose();
        swap.run();
        curtain = new Velvet(before);
    }

    //从准备页进入任意对局时播放幕布，局内重开不重复播放
    public void change(Scene next) {
        if (scene == next || blocked()) return;
        if (scene instanceof Ready && next instanceof InteractiveTable) {
            switchSides(() -> replace(next));
        } else replace(next);
    }

    //主菜单使用夜蝠，大厅与房间使用错层渐隐
    private void replace(Scene next) {
        cancel();
        boolean bats = scene == menu || next == menu;
        var before = bats ? snapshot() : null;
        if (scene instanceof SceneUI from && next instanceof SceneUI to) {
            shift = new Shift(from, to, next instanceof OnlineLobby);
        }
        scene.leave();
        scene = next;
        scene.enter();
        if (bats) fx = new Transition(before, snapshot(), next == menu);
    }

    //转场期间冻结场景时间
    public void update(double dt) {
        if (curtain != null) {
            if (curtain.update(dt)) {
                curtain.close();
                curtain = null;
            }
        } else if (fx != null) {
            if (fx.update(dt)) fx = null;
        } else if (shift != null) {
            if (shift.update(dt)) shift = null;
        } else scene.update(dt);
    }

    //保留主菜单的自适应布局，其他页面等比居中
    public void draw(Graphics2D target) {
        var g = (Graphics2D)target.create();
        Resources.smooth(g);
        double ratio = g.getTransform().getScaleX();
        if (ratio != dpi) {
            dpi = ratio;
            fx = null;
        }
        if (fx != null) {
            g.scale(1/dpi, 1/dpi);
            fx.draw(g);
        }
        else if (scene == menu) {
            Transition.prepare((int)Math.ceil(width*dpi), (int)Math.ceil(height*dpi));
            art.prepare(scale*dpi);
            g.scale(scale, scale);
            scene.draw(g, width/scale, height/scale);
        } else {
            g.setColor(new Color(25, 12, 42));
            g.fillRect(0, 0, width, height);
            g.translate(left, top);
            g.scale(scale, scale);
            g.clipRect(0, 0, W, H);
            if (curtain != null) curtain.draw(g, scene);
            else if (shift != null) shift.draw(g);
            else {
                if (scene instanceof InteractiveTable) art.layer(g, "game", 0);
                scene.draw(g, W, H);
            }
        }
        g.dispose();
    }

    //====================输入分发====================

    //窗口变化或失焦时清除残留按压
    public void cancel() {
        down = null;
        if (scene instanceof SceneUI ui) ui.release();
    }

    //同步鼠标与逻辑视口
    void move(int x, int y) {
        if (blocked()) return;
        if (scene instanceof SceneUI ui) ui.move((x-left)/scale, (y-top)/scale);
        else if (scene instanceof InteractiveTable table) table.move((x-left)/scale, (y-top)/scale);
    }

    //输入法按窗口实际尺寸定位
    JTextField editor() {
        if (blocked() || !(scene instanceof SceneUI ui)) return null;
        JTextField input = ui.editor();
        if (input != null) {
            float size = (float)(18*scale);
            if (input.getFont().getSize2D() != size || !input.getFont().getName().equals(art.font.getName())) {
                input.setFont(art.font.deriveFont(size));
            }
            input.setBounds((int)Math.round(left+118*scale), (int)Math.round(top+713*scale),
                    (int)Math.round(354*scale), (int)Math.round(48*scale));
        }
        return input;
    }

    //按键不能和鼠标组合产生重复确认
    public void key(int code) {
        cancel();
        if (!blocked() && (code != KeyEvent.VK_ENTER || !scene.skip())) scene.key(code);
    }

    //按滚轮实际步数移动
    public void wheel(int steps) {
        cancel();
        if (!blocked() && steps != 0) scene.wheel(steps);
    }

    //将按下和释放转换至相同的场景坐标系
    public void mouse(boolean pressed, int x, int y) {
        move(x, y);
        if (blocked() || pressed && scene.skip()) {
            cancel();
            return;
        }
        Integer index = scene == menu ? menu.hit(x/scale, y/scale)
                : scene.hit((x-left)/scale, (y-top)/scale);
        if (pressed) {
            cancel();
            if (index == null || !(scene instanceof SceneUI ui) || !ui.press(index)) down = index;
        }
        else {
            Integer start = down;
            cancel();
            if (index != null && index.equals(start)) scene.click(index);
        }
    }
}
