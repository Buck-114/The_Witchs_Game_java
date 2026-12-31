package witch.game.scenes;

import java.awt.Graphics2D;
import java.awt.event.KeyEvent;

//====================场景接口====================

public interface Scene {
    //进入及离开场景
    default void enter() {}

    //离开时释放独占资源
    default void leave() {}

    //更新当前动画
    default void update(double dt) {}

    //主菜单使用完整视口，其他场景使用设计尺寸
    void draw(Graphics2D g, double width, double height);

    //处理场景按键
    void key(int code);

    //滚轮默认对应上下方向键
    default void wheel(int steps) {
        key(steps > 0 ? KeyEvent.VK_DOWN : KeyEvent.VK_UP);
    }

    //返回命中的对象，允许滚筒使用负下标
    Integer hit(double x, double y);

    //按下时可消耗本次点击
    default boolean skip() { return false; }

    //只有按下和释放位于同一对象时触发
    void click(int index);
}