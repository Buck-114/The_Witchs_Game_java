package witch.game;

import java.awt.image.BufferedImage;
import javax.swing.SwingUtilities;
import witch.game.scenes.*;
import static java.awt.event.KeyEvent.*;

//====================主界面回归====================

public final class MenuCheck {
    //检查点击、转场、窗口变化、五种玩法及退出
    private static void check(Resources art) {
        boolean[] closed = {false};
        App app = new App(art, () -> closed[0] = true);
        var g = new BufferedImage(App.W, App.H, BufferedImage.TYPE_INT_RGB).createGraphics();
        app.draw(g);
        app.mouse(true, 360, 561);
        app.mouse(false, 360, 561);
        if (app.scene != app.menu || app.menu.skip()) throw new AssertionError("跳过入场");
        app.mouse(true, 360, 561);
        app.mouse(false, 360, 638);
        if (app.scene != app.menu) throw new AssertionError("拖动误触");
        if (app.menu.hit(150, 699) != null || app.menu.hit(360, 699) != 2) throw new AssertionError("透视范围");
        app.mouse(true, 360, 699);
        app.mouse(false, 360, 699);
        if (app.scene != app.menu) throw new AssertionError("非中央项误触");
        app.update(1);
        app.mouse(true, 360, 561);
        app.mouse(false, 360, 561);
        app.key(VK_ESCAPE);
        app.update(0.4);
        app.draw(g);
        if (!(app.scene instanceof OnlineLobby) || app.fx == null) throw new AssertionError("转场锁定");
        app.resize(1280, 800);
        if (app.fx != null) throw new AssertionError("尺寸变化");
        app.key(VK_ESCAPE);
        app.update(1);
        if (app.menu.skip() || app.menu.hit(320, 561) != 2) throw new AssertionError("返回菜单");
        app.wheel(-2);
        app.update(1);
        app.mouse(true, 320, 499);
        app.mouse(false, 320, 499);
        app.update(1);
        if (!(app.scene instanceof Ready)) throw new AssertionError("启动入口");
        var ready = app.scene;
        for (int i = 0; i < 5; i++) {
            app.key(VK_ENTER);
            if (!(app.scene instanceof InteractiveTable)) throw new AssertionError("对局入口");
            app.key(VK_ESCAPE);
            if (app.scene != ready) throw new AssertionError("返回准备");
            app.key(VK_RIGHT);
        }
        app.key(VK_ESCAPE);
        app.update(1);
        app.key(VK_UP);
        app.key(VK_ENTER);
        if (!closed[0]) throw new AssertionError("循环及退出");
        g.dispose();
    }

    //无需图形桌面
    public static void main(String[] args) throws Exception {
        Resources art = new Resources();
        SwingUtilities.invokeAndWait(() -> check(art));
        System.out.println("主界面通过");
    }
}