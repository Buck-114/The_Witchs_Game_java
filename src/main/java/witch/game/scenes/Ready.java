package witch.game.scenes;

import java.awt.*;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.BiConsumer;
import javax.swing.JTextField;
import witch.game.App;
import witch.game.widgets.*;
import witch.modes.common.Setup;
import static java.awt.event.KeyEvent.*;
import static witch.game.scenes.OnlineLobby.*;

//====================准备界面====================

public final class Ready extends SceneUI {
    @FunctionalInterface
    public interface OnReady {
        //向房间提交当前配置快照
        void change(String mode, Map<String, Object> config, boolean ready);
    }

    private static final Rectangle TITLE = new Rectangle(100, 140, 480, 64);
    private static final Rectangle RETURN = new Rectangle(100, 777, 145, 56);
    private static final Rectangle CONFIRM = new Rectangle(290, 774, 290, 60);

    private static final int START = -1;
    private static final int PREV = -6;
    private static final int NEXT = -7;

    private final OnlineLobby lobby;
    private final OnReady onReady;
    private final BiConsumer<String, Map<String, Object>> onStart;

    private final EnumMap<ReadyOptions, Setup> settings =
            new EnumMap<>(ReadyOptions.class);

    private final OptionRoller roller;

    private Setup setup;
    private int selected, hold;
    private double clock, moon, wait;
    private boolean locked;
    private ReadyOptions mode;

    //默认本地入口
    public Ready(App app) {
        this(app, null);
    }

    //允许外部接管本地开局
    public Ready(App app, BiConsumer<String, Map<String, Object>> onStart) {
        this(app, null, ReadyOptions.PLAYER, null, onStart);
    }

    //大厅指定联机玩法
    public Ready(App app, OnlineLobby lobby, ReadyOptions mode,
                 OnReady onReady) {
        this(app, lobby, mode, onReady, null);
    }

    //初始化独立设置和滚筒
    private Ready(App app,
                  OnlineLobby lobby,
                  ReadyOptions mode,
                  OnReady onReady,
                  BiConsumer<String, Map<String, Object>> onStart) {
        super(app, "ready", 145);

        this.lobby = lobby;
        this.onReady = onReady;
        this.onStart = onStart;

        roller = new OptionRoller(lobby != null);

        load(mode);
    }

    //====================玩法管理====================

    //每种玩法独立保存修改
    private void load(ReadyOptions value) {
        mode = value;

        setup = settings.computeIfAbsent(
                mode,
                m -> m.create(lobby != null)
        );

        selected = hold = 0;

        roller.follow(setup.size(), selected, true);
    }

    //切换本地玩法
    private void changeMode(int delta) {
        if (lobby != null) return;

        var modes = ReadyOptions.values();

        load(modes[Math.floorMod(
                mode.ordinal()+delta,
                modes.length
        )]);
    }

    //跟随选中行
    private void select(int index) {
        selected = Math.floorMod(index, setup.size());
        roller.follow(setup.size(), selected, false);
    }

    //刷新联动选项后校正下标
    private void adjust(int delta) {
        setup.adjust(selected, delta);

        select(Math.min(
                selected,
                setup.size()-1
        ));
    }

    //====================对局入口====================

    //开局只传不可变的配置快照
    private void confirm() {
        release();

        var config = setup.export();

        if (lobby != null) {
            locked = !locked;

            if (onReady != null) {
                onReady.change(mode.id, config, locked);
            } else {
                lobby.receive(
                        "系统",
                        locked ? "已准备" : "已取消准备"
                );
            }
        } else if (onStart != null) {
            onStart.accept(mode.id, config);
        } else {
            app.change(new InteractiveTable(
                    app, this, mode, config
            ));
        }
    }

    //离开房间或关闭窗口时只撤销一次准备
    public void leave() {
        if (locked) confirm();
        super.leave();
    }

    //按入口原路返回
    private void back() {
        if (locked) confirm();

        app.change(lobby == null ? app.menu : lobby);
    }

    //复用大厅编辑器
    public JTextField editor() {
        return lobby == null ? null : lobby.editor();
    }

    //释放输入焦点
    public void blur() {
        if (lobby != null) lobby.blur();
    }

    //取消长按
    public void release() {
        hold = 0;
    }

    //====================键盘操作====================

    //处理键盘操作，已准备时保持设置锁定
    public void key(int code) {
        release();

        if (lobby != null && lobby.chatKey(code)) return;

        if (code == VK_ESCAPE) {
            back();
        } else if (code == VK_ENTER) {
            confirm();
        } else if (!locked) {
            switch (code) {
                case VK_Q, VK_E -> changeMode(code == VK_E ? 1 : -1);

                case VK_R -> {
                    settings.remove(mode);
                    load(mode);
                }

                case VK_UP, VK_DOWN -> select(
                        selected+(code == VK_DOWN ? 1 : -1)
                );

                case VK_HOME -> select(0);

                case VK_END -> select(-1);

                case VK_LEFT, VK_RIGHT -> adjust(
                        code == VK_RIGHT ? 1 : -1
                );
            }
        }
    }

    //按鼠标所在分区处理滚轮
    public void wheel(int steps) {
        release();

        if (lobby != null && HISTORY.contains(mouse)) {
            lobby.scroll(steps);
        } else if (!locked && editor() == null) {
            if (TITLE.contains(mouse)) {
                changeMode(steps);
            } else if (roller.area.contains(mouse)) {
                select(selected+steps);
            }
        }
    }

    //====================鼠标操作====================

    //每一行分左箭头、行体、右箭头
    public Integer hit(double x, double y) {
        if (RETURN.contains(x, y)) return BACK;
        if (CONFIRM.contains(x, y)) return START;

        if (lobby != null && lobby.chatHit(x, y) != BLANK) {
            return lobby.chatHit(x, y);
        }

        if (locked) return BLANK;

        if (TITLE.contains(x, y)) {
            return x < 340 ? PREV : NEXT;
        }

        int row = roller.hit(setup.size(), x, y);

        if (row < 0) return BLANK;

        return row*3+(
                x >= 302 && x <= 348
                        ? 0
                        : x >= 528 && x <= 574 ? 2 : 1
        );
    }

    //箭头先调整一次，按住后开始重复
    public boolean press(int index) {
        if (locked || index < 0 || index%3 == 1) return false;

        blur();

        select(index/3);

        hold = index%3-1;
        adjust(hold);

        wait = 0.45;

        return true;
    }

    //按钮按下和释放在同一控件上才生效
    public void click(int index) {
        if (lobby != null && lobby.chatClick(index)) return;

        if (index == BACK) {
            back();
        } else if (index == START) {
            confirm();
        } else if (!locked) {
            if (index == PREV || index == NEXT) {
                changeMode(index == NEXT ? 1 : -1);
            } else if (index >= 0) {
                select(index/3);
            }
        }
    }

    //====================场景更新====================

    //更新长按、月相和滚筒
    public void update(double dt) {
        clock += dt;

        moon = Math.clamp(
                moon+(locked ? dt : -dt),
                0,
                0.35
        );

        if (hold == 0) {
            roller.update(dt);
        } else if ((wait -= dt) <= 0) {
            adjust(hold);
            wait = 0.1;
        }
    }

    //====================界面绘制====================

    //绘制独立前景供错层转场截取
    protected void foreground(Graphics2D g) {
        boolean online = lobby != null;
        boolean hover = CONFIRM.contains(mouse);

        heading(g, "对局准备", "GAME SETUP", 18);

        art.text(
                g,
                mode.title(online),
                340, 172, 32,
                GOLD
        );

        //玩法切换箭头
        if (!online) {
            art.text(g, "◀", 130, 172, 18, GOLD);
            art.text(g, "▶", 550, 172, 18, GOLD);
        }

        //配置项序号
        art.text(
                g,
                "游戏配置    %02d / %02d".formatted(
                        selected+1,
                        setup.size()
                ),
                340, 226, 18,
                GOLD
        );

        roller.draw(g, art, setup, locked);

        //联机聊天区域
        if (online) {
            lobby.drawChat(g, "房间聊天", mouse);
        }

        //尚未区分正式难度的基础策略提示
        if (!online && mode == ReadyOptions.FATE) {
            art.text(
                    g,
                    "当前各档人机共用基础策略",
                    340, 732, 16,
                    MUTED
            );
        }

        //返回入口
        art.text(
                g,
                online ? "返回大厅" : "返回主菜单",
                172, 805, 19,
                RETURN.contains(mouse) ? WHITE : GOLD
        );

        //月相确认按钮
        String title = locked
                ? hover ? "取消准备" : "已准备"
                : online ? "确认准备" : "开始游戏";

        moon(
                g,
                title,
                hover,
                clock,
                (int)Math.round(24*moon/0.35)
        );

        //底部操作提示
        art.text(
                g,
                online
                        ? "Tab 聊天    Enter 准备    Esc 返回"
                        : "Q E 切换玩法    方向键调整    R 重置",
                340, 857, 15,
                GOLD
        );
    }
}