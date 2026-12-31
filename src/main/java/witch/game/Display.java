package witch.game;

import java.awt.*;
import java.awt.event.*;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.locks.LockSupport;
import javax.swing.*;
import witch.game.widgets.SceneUI;
import static java.awt.event.KeyEvent.*;

//====================桌面窗口====================

@SuppressWarnings("serial")
public final class Display extends JPanel {
    private static final int[] WIDTHS = {1024, 1280, App.W, 1600, 1920};
    private final JFrame frame = new JFrame(App.TITLE);
    private final App app;
    private final Thread clock = Thread.ofPlatform().daemon().name("FrameClock").unstarted(this::pace);
    private volatile long period;
    private long last, sample, worst;
    private int frames;
    private boolean stats, closed;
    private Rectangle restore;
    private Dimension pending;
    private boolean held;
    private JTextField editor;

    //创建窗口并按实际桌面大小选择初始尺寸
    public Display(Resources art) {
        app = new App(art, this::close);
        frame.setIconImage(art.image("images/icon.png"));
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setContentPane(this);
        frame.setMinimumSize(new Dimension(640, 400));
        setFocusable(true);
        setLayout(null);
        setFocusTraversalKeysEnabled(false);
        bind();
        var area = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int width = Math.min(App.W, Math.min(area.width, (area.height-48)*App.W/App.H));
        sizeTo(width);
        frame.setVisible(true);
        requestFocusInWindow();
        refreshRate();
        last = sample = System.nanoTime();
        clock.start();
    }

    //关闭时停止刷新
    private void close() {
        closed = true;
        clock.interrupt();
        frame.dispose();
    }

    //全屏期间只记录退出后的目标尺寸
    private void sizeTo(int width) {
        Dimension size = new Dimension(width, width*App.H/App.W);
        if (restore != null) pending = size;
        else {
            frame.setExtendedState(Frame.NORMAL);
            setPreferredSize(size);
            frame.pack();
            frame.setLocationRelativeTo(null);
        }
    }

    //在当前显示器切换无边框全屏
    private void fullscreen() {
        var bounds = frame.getGraphicsConfiguration().getBounds();
        var previous = frame.getBounds();
        frame.dispose();
        frame.setExtendedState(Frame.NORMAL);
        frame.setUndecorated(restore == null);
        if (restore == null) {
            restore = previous;
            frame.setBounds(bounds);
        } else {
            frame.setBounds(restore);
            restore = null;
            if (pending != null) sizeTo(pending.width);
            pending = null;
        }
        frame.setVisible(true);
        requestFocusInWindow();
    }

    //统一处理窗口、键盘、滚轮和左键
    private void bind() {
        frame.addWindowFocusListener(new WindowAdapter() {
            //切到其他窗口时保留草稿并解除焦点
            public void windowLostFocus(WindowEvent e) {
                app.cancel();
                if (app.scene instanceof SceneUI ui) ui.blur();
            }
        });
        frame.addWindowListener(new WindowAdapter() {
            //关闭按钮允许中断转场
            public void windowClosing(WindowEvent e) { app.close(); }
        });
        addFocusListener(new FocusAdapter() {
            //失焦后不保留确认键或鼠标按压
            public void focusLost(FocusEvent e) { held = false; app.cancel(); }
        });
        addKeyListener(new KeyAdapter() {
            //避免按住回车连续进入两级页面
            public void keyPressed(KeyEvent e) {
                int key = e.getKeyCode();
                if (key == VK_F3) {
                    stats = !stats;
                    sample = System.nanoTime();
                    frames = 0;
                    worst = 0;
                    if (!stats) frame.setTitle(App.TITLE);
                    return;
                }
                if (key == VK_ENTER) {
                    if (held) return;
                    held = true;
                }
                app.cancel();
                if (app.blocked()) return;
                if (key == VK_ENTER && e.isAltDown()) fullscreen();
                else if (key >= VK_1 && key < VK_1+WIDTHS.length) sizeTo(WIDTHS[key-VK_1]);
                else app.key(key);
                syncEditor();
            }

            //释放确认键
            public void keyReleased(KeyEvent e) {
                if (e.getKeyCode() == VK_ENTER) held = false;
            }
        });
        addMouseWheelListener(e -> {
            app.move(e.getX(), e.getY());
            app.wheel(e.getWheelRotation());
        });
        addMouseMotionListener(new MouseMotionAdapter() {
            //更新按钮悬停状态
            public void mouseMoved(MouseEvent e) { app.move(e.getX(), e.getY()); }
        });
        addMouseListener(new MouseAdapter() {
            //指针离开时取消高亮
            public void mouseExited(MouseEvent e) { app.move(-1, -1); }

            //记录按下位置
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) app.mouse(true, e.getX(), e.getY());
            }

            //在相同目标上松开才生效
            public void mouseReleased(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) app.mouse(false, e.getX(), e.getY());
                syncEditor();
            }
        });
    }

    //只有聊天期间挂载透明编辑器，原生输入法跟随光标
    private void syncEditor() {
        var next = app.editor();
        if (next == editor) return;
        if (editor != null) remove(editor);
        editor = next;
        if (editor != null) {
            add(editor);
            editor.requestFocusInWindow();
        } else requestFocusInWindow();
        revalidate();
        repaint();
    }

    //默认跟随屏幕刷新率，可用启动参数限制帧率
    private void refreshRate() {
        int hz = frame.getGraphicsConfiguration().getDevice().getDisplayMode().getRefreshRate();
        int fps = Integer.getInteger("witch.fps", hz > 0 ? hz : 60);
        period = 1_000_000_000L/Math.clamp(fps, 30, 240);
    }

    //只允许一个待绘制任务，慢帧结束后直接进入下一帧
    private void pace() {
        long next = System.nanoTime();
        try {
            while (!Thread.currentThread().isInterrupted()) {
                long wait = next-System.nanoTime();
                if (wait > 0) {
                    LockSupport.parkNanos(wait);
                    continue;
                }
                next = Math.max(next+period, System.nanoTime()+period/2);
                SwingUtilities.invokeAndWait(this::tick);
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException error) {
            throw new IllegalStateException(error.getCause());
        }
    }

    //更新和绘制在同一次事件线程回调内完成
    private void tick() {
        if (closed) return;
        long now = System.nanoTime();
        app.resize(getWidth(), getHeight());
        app.update(Math.min(0.1, (now-last)/1e9));
        syncEditor();
        worst = Math.max(worst, now-last);
        last = now;
        boolean hidden = (frame.getExtendedState() & Frame.ICONIFIED) != 0;
        if (!hidden && isShowing()) {
            paintImmediately(0, 0, getWidth(), getHeight());
            frames++;
        }
        if (now-sample >= 1_000_000_000L) {
            if (stats) frame.setTitle(App.TITLE+"    %.1f FPS    最长帧间隔 %.1f ms".formatted(
                    frames*1e9/(now-sample), worst/1e6));
            refreshRate();
            sample = now;
            frames = 0;
            worst = 0;
        }
    }

    //绘制前同步实际内容区大小
    @Override
    protected void paintComponent(Graphics g) {
        app.resize(getWidth(), getHeight());
        app.draw((Graphics2D)g);
    }
}
