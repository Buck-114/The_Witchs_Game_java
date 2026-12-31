package witch.game.scenes;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.text.*;
import witch.game.App;
import witch.game.widgets.SceneUI;
import static java.awt.event.KeyEvent.*;
import static witch.game.scenes.ReadyOptions.ONLINE;

//====================联机大厅====================

public final class OnlineLobby extends SceneUI {
    static final int FIELD = -2;
    static final int SEND = -3;
    static final int BACK = -4;
    static final int BLANK = -5;

    static final Rectangle HISTORY = new Rectangle(100, 555, 480, 154);

    private static final Rectangle INPUT = new Rectangle(100, 709, 390, 56);
    private static final Rectangle POST = new Rectangle(490, 709, 90, 56);
    private static final Rectangle RETURN = new Rectangle(100, 785, 150, 50);

    private final JTextField input = new JTextField();

    private final BufferedImage shade = new BufferedImage(
            64, 32, BufferedImage.TYPE_INT_ARGB
    );

    private final ArrayList<String> lines = new ArrayList<>();

    private final Consumer<String> onMode;
    private final Consumer<String> onSend;
    private final Ready.OnReady onReady;

    private boolean typing, composing;
    private int selected, scroll;

    //默认入口只在本地预览
    public OnlineLobby(App app) {
        this(app, null, null, null);
    }

    //允许外部接管模式选择、发送和准备通知
    public OnlineLobby(App app,
                       Consumer<String> onMode,
                       Consumer<String> onSend,
                       Ready.OnReady onReady) {
        super(app, "online", 130);

        this.onMode = onMode;
        this.onSend = onSend;
        this.onReady = onReady;

        //生成聊天区域四周渐隐遮罩
        for (int x = 0; x < 64; x++) {
            for (int y = 0; y < 32; y++) {
                double alpha = Math.min(
                        1,
                        Math.min(
                                Math.min(x, 63-x)/10.0,
                                Math.min(y, 31-y)/6.0
                        )
                );

                shade.setRGB(
                        x, y,
                        (int)Math.round(158*alpha) << 24 | 0x110420
                );
            }
        }

        bind();

        if (onSend == null) {
            receive("系统", "当前为本地预览，消息仅自己可见。");
        }
    }

    //====================聊天输入====================

    //原生文本框负责输入法、选区和光标定位
    private void bind() {
        input.setOpaque(false);
        input.setBorder(null);
        input.setForeground(WHITE);
        input.setCaretColor(GOLD);
        input.setFocusTraversalKeysEnabled(false);
        input.enableInputMethods(true);

        ((AbstractDocument)input.getDocument()).setDocumentFilter(
                new DocumentFilter() {
                    //粘贴与输入共用一百六十个字符的上限
                    public void replace(
                            FilterBypass fb,
                            int start,
                            int length,
                            String text,
                            AttributeSet attrs
                    ) throws BadLocationException {
                        String old = input.getText();

                        int left = 160
                                -old.codePointCount(0, start)
                                -old.codePointCount(start+length, old.length());

                        String value = text == null
                                ? ""
                                : text.replace("\0", "")
                                        .replaceAll("[\\r\\n]+", " ");

                        if (value.codePointCount(0, value.length()) > left) {
                            value = value.substring(
                                    0,
                                    value.offsetByCodePoints(0, Math.max(0, left))
                            );
                        }

                        fb.replace(start, length, value, attrs);
                    }

                    //输入法直接插入也要限制长度
                    public void insertString(
                            FilterBypass fb,
                            int start,
                            String text,
                            AttributeSet attrs
                    ) throws BadLocationException {
                        replace(fb, start, 0, text, attrs);
                    }
                }
        );

        input.addInputMethodListener(new InputMethodListener() {
            //组合文字未确认时不发送
            public void inputMethodTextChanged(InputMethodEvent e) {
                var text = e.getText();

                composing = text != null
                        && text.getEndIndex()-text.getBeginIndex()
                        > e.getCommittedCharacterCount();
            }

            //候选框位置由原生编辑器维护
            public void caretPositionChanged(InputMethodEvent e) {}
        });

        input.addActionListener(e -> submit());

        input.addKeyListener(new KeyAdapter() {
            //输入期间先退出编辑，再允许场景快捷键
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == VK_ESCAPE || e.getKeyCode() == VK_TAB) {
                    e.consume();
                    blur();
                }
            }
        });
    }

    //向窗口提供活动输入框
    public JTextField editor() {
        return typing ? input : null;
    }

    //保留已确认的草稿
    public void blur() {
        if (composing && input.getInputContext() != null) {
            input.getInputContext().endComposition();
        }

        typing = composing = false;
    }

    //清理并按实际字宽换行，保留最后两百行
    public void receive(String nick, String message) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> receive(nick, message));
            return;
        }

        var metrics = input.getFontMetrics(art.font.deriveFont(18f));
        StringBuilder line = new StringBuilder();

        String text = (nick+"　"+message)
                .replace("\0", "")
                .replace("\r", "");

        for (int c : text.codePoints().limit(256).toArray()) {
            if (c == '\n'
                    || metrics.stringWidth(line.toString())+metrics.charWidth(c)
                    > HISTORY.width-38) {
                lines.add(line.toString());
                line.setLength(0);
            }

            if (c != '\n') line.appendCodePoint(c);
        }

        if (!line.isEmpty()) lines.add(line.toString());

        if (lines.size() > 200) {
            lines.subList(0, lines.size()-200).clear();
        }

        scroll = 0;
    }

    //提交一条消息
    private void submit() {
        String text = input.getText().strip();

        if (!typing || text.isEmpty() || composing) return;

        if (onSend == null) receive("我", text);
        else onSend.accept(text);

        input.setText("");
    }

    //统一处理两页的输入焦点
    boolean chatKey(int code) {
        if (typing) {
            if (code == VK_ESCAPE || code == VK_TAB) blur();
            else if (code == VK_ENTER) submit();

            return true;
        }

        if (code == VK_TAB) typing = true;

        return typing;
    }

    //向上翻阅聊天历史
    void scroll(int steps) {
        scroll = Math.clamp(
                scroll-steps,
                0,
                Math.max(0, lines.size()-4)
        );
    }

    //取得聊天控件编号
    int chatHit(double x, double y) {
        return INPUT.contains(x, y)
                ? FIELD
                : POST.contains(x, y) ? SEND : BLANK;
    }

    //点击其他区域退出输入
    boolean chatClick(int index) {
        if (index != FIELD && index != SEND) {
            blur();
            return false;
        }

        typing = true;

        if (index == SEND) submit();

        return true;
    }

    //====================玩法选择====================

    //统一按钮位置
    private Rectangle button(int index) {
        return new Rectangle(100, 222+91*index, 480, 78);
    }

    //鼠标命中玩法或聊天控件
    public Integer hit(double x, double y) {
        if (RETURN.contains(x, y)) return BACK;

        for (int i = 0; i < ONLINE.size(); i++) {
            if (button(i).contains(x, y)) return i;
        }

        return chatHit(x, y);
    }

    //选择后向外发送大厅标识，或打开对应的准备页
    public void click(int index) {
        if (chatClick(index)) return;

        if (index == BACK) app.change(app.menu);

        if (index < 0) return;

        selected = index;

        var mode = ONLINE.get(index);

        if (onMode != null) onMode.accept(mode.lobbyKey);
        else open(mode);
    }

    //进入指定房间并保留大厅状态
    public void open(ReadyOptions mode) {
        if (!ONLINE.contains(mode)) {
            throw new IllegalArgumentException("无联机入口");
        }

        selected = ONLINE.indexOf(mode);

        app.change(new Ready(app, this, mode, onReady));
    }

    //仅聊天记录响应大厅滚轮
    public void wheel(int steps) {
        if (HISTORY.contains(mouse)) scroll(steps);
    }

    //键盘选择与返回
    public void key(int code) {
        if (chatKey(code)) return;

        switch (code) {
            case VK_ESCAPE -> app.change(app.menu);

            case VK_ENTER -> click(selected);

            case VK_UP, VK_DOWN -> selected = Math.floorMod(
                    selected+(code == VK_UP ? -1 : 1),
                    ONLINE.size()
            );
        }
    }

    //====================大厅绘制====================

    //按左侧或右侧定位文字
    private void text(Graphics2D g, String value, int size,
                      int x, int y, Color color, boolean right) {
        var metrics = g.getFontMetrics(
                art.font.deriveFont((float)size)
        );

        art.text(
                g,
                value,
                x+(right ? -1 : 1)*metrics.stringWidth(value)/2,
                y,
                size,
                color
        );
    }

    //金色分区标题
    private void section(Graphics2D g, String title, int y) {
        g.setColor(GOLD);

        g.fillPolygon(
                new int[]{100, 107, 114, 107},
                new int[]{y, y-8, y, y+8},
                4
        );

        text(g, title, 21, 130, y, GOLD, false);

        g.setColor(new Color(157, 103, 98));
        g.drawLine(235, y, 580, y);
    }

    //大厅与房间共享历史、草稿与滚动位置
    void drawChat(Graphics2D g, String title, Point pointer) {
        section(g, title, 525);

        g.drawImage(shade, 50, 530, 580, 260, null);

        int end = lines.size()-scroll;
        int start = Math.max(0, end-4);

        for (int i = start; i < end; i++) {
            text(
                    g,
                    lines.get(i),
                    18,
                    118,
                    579+34*(i-start),
                    MUTED,
                    false
            );
        }

        if (scroll > 0) {
            text(g, "上翻 "+scroll+" 行", 15, 580, 525, GOLD, true);
        }

        divider(g, 709, 480, typing ? 190 : 82);

        art.text(
                g,
                "发送",
                535, 737, 19,
                POST.contains(pointer) ? WHITE : GOLD
        );

        if (typing) return;

        //非输入状态显示保留的草稿
        var line = (Graphics2D)g.create();

        line.clipRect(114, 713, 362, 48);

        String draft = input.getText();

        int width = g.getFontMetrics(
                art.font.deriveFont(18f)
        ).stringWidth(draft);

        text(
                line,
                draft.isEmpty() ? "输入消息…" : draft,
                18,
                118-Math.max(0, width-352),
                737,
                draft.isEmpty() ? MUTED : WHITE,
                false
        );

        line.dispose();
    }

    //绘制模式面板、输入和返回操作
    protected void foreground(Graphics2D g) {
        heading(g, "联机大厅", "ONLINE LOBBY", 28);
        section(g, "游戏模式", 191);

        for (int i = 0; i < ONLINE.size(); i++) {
            var box = button(i);
            boolean active = i == selected || box.contains(mouse);
            int y = box.y+39;

            g.setColor(
                    active
                            ? new Color(85, 38, 86, 225)
                            : new Color(29, 12, 45, 220)
            );

            g.fill(box);

            g.setColor(active ? GOLD : new Color(118, 78, 109));

            g.drawRect(box.x, box.y, 479, 77);

            if (active) {
                g.setColor(new Color(168, 109, 99));
                g.drawRect(box.x+4, box.y+4, 471, 69);
            }

            //模式编号
            art.text(
                    g,
                    String.valueOf((char)(0x2160+i)),
                    145, y, 22, GOLD
            );

            //玩法名称
            text(
                    g,
                    ONLINE.get(i).title(true),
                    26,
                    190,
                    y,
                    WHITE,
                    false
            );

            //选中状态
            text(
                    g,
                    i == selected ? "已选择" : "选择",
                    17,
                    550,
                    y,
                    i == selected ? GOLD : MUTED,
                    true
            );
        }

        drawChat(g, "大厅聊天", mouse);

        text(
                g,
                "‹  返回主菜单",
                19,
                100, 810,
                RETURN.contains(mouse) ? WHITE : GOLD,
                false
        );

        text(
                g,
                typing ? "Enter 发送   Esc 退出输入" : "Tab 聊天   Esc 返回",
                16,
                580, 810,
                MUTED,
                true
        );
    }
}