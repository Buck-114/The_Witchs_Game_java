package witch.game;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.HashMap;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

//====================界面资源====================

public final class Resources {
    public static final Color GOLD = new Color(255, 208, 74), WHITE = new Color(255, 242, 220);
    public static final Color DIM = new Color(225, 209, 239);
    private final HashMap<String, BufferedImage> images = new HashMap<>();
    private final HashMap<String, BufferedImage> layers = new HashMap<>();
    private Thread loader;
    private int width, height;
    public final Font font;

    //使用项目原字体，缺失时准确报告资源名
    public Resources() throws IOException, FontFormatException {
        try (var stream = open("fonts/SourceHanSerifSC-Bold.otf")) {
            font = Font.createFont(Font.TRUETYPE_FONT, stream);
        }
        //启动时检查场景素材，避免在转场第一帧解码大图
        image("witch_wave.png");
        for (String name : new String[]{"icon", "intro_bg_high", "ready_bg", "game_bg", "online_bg"}) {
            image("images/"+name+".png");
        }
        image("cards/backs/simple.png");
    }

    //优先读取包内文件，开发时从工程目录读取
    private InputStream open(String name) throws IOException {
        var stream = Resources.class.getResourceAsStream("/assets/"+name);
        return stream != null ? stream : Files.newInputStream(Path.of("assets", name));
    }

    //每种素材只解码一次
    public BufferedImage image(String name) {
        if (name.equals("images/game_bg.png") && layers.containsKey("game")) return layers.get("game");
        return images.computeIfAbsent(name, path -> {
            try (var stream = open(path)) {
                var picture = ImageIO.read(stream);
                if (picture == null) throw new IOException("图片格式错误");
                return picture;
            } catch (IOException error) {
                throw new UncheckedIOException("无法加载 "+path, error);
            }
        });
    }

    //窗口稳定后预备两个入口的背景，只向事件线程发布已完成的底图
    public void prepare(double scale) {
        int w = Math.max(1, (int)Math.round(App.W*scale));
        int h = Math.max(1, (int)Math.round(App.H*scale));
        if (w == width && h == height) return;
        width = w;
        height = h;
        if (loader != null) loader.interrupt();
        if ((long)w*h > 5_000_000) return;
        var online = images.get("images/online_bg.png");
        var ready = images.get("images/ready_bg.png");
        loader = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(320);
            } catch (InterruptedException error) {
                return;
            }
            var a = build(online, w, h, 130);
            if (Thread.currentThread().isInterrupted()) return;
            var b = build(ready, w, h, 145);
            SwingUtilities.invokeLater(() -> {
                if (width == w && height == h) {
                    layers.put("online", a);
                    layers.put("ready", b);
                }
            });
        });
    }

    //按设备像素缓存丝绒底图，原画始终作为缩放来源
    public BufferedImage layer(Graphics2D target, String name, int opacity) {
        var t = target.getTransform();
        int w = Math.max(1, (int)Math.round(App.W*t.getScaleX()));
        int h = Math.max(1, (int)Math.round(App.H*t.getScaleY()));
        var image = layers.get(name);
        if (image != null && image.getWidth() == w && image.getHeight() == h) return image;
        image = build(images.get("images/"+name+"_bg.png"), w, h, opacity);
        layers.put(name, image);
        return image;
    }

    //预先合成遮罩，原图始终只读
    private static BufferedImage build(BufferedImage source, int w, int h, int opacity) {
        var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        smooth(g);
        g.drawImage(source, 0, 0, w, h, null);
        if (opacity > 0) {
            g.scale((double)w/App.W, (double)h/App.H);
            g.setPaint(new GradientPaint(800-2*opacity, 0, new Color(13, 3, 25, opacity),
                    800, 0, new Color(13, 3, 25, 0)));
            g.fillRect(0, 0, 800, App.H);
        }
        g.dispose();
        return image;
    }

    //统一启用图形和文字抗锯齿
    public static void smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    //逐字增加间距，按字形实际边界定位
    public static Shape glyphs(Graphics2D g, Font font, String value, double gap) {
        var vector = font.createGlyphVector(g.getFontRenderContext(), value);
        for (int i = 0; i < vector.getNumGlyphs(); i++) {
            var p = vector.getGlyphPosition(i);
            vector.setGlyphPosition(i, new Point2D.Double(p.getX()+i*gap, p.getY()));
        }
        Shape shape = vector.getOutline();
        var b = shape.getBounds2D();
        return AffineTransform.getTranslateInstance(-b.getX(), -b.getY()).createTransformedShape(shape);
    }

    //绘制准备页和牌桌的居中文字
    public void text(Graphics2D g, String value, int x, int y, int size, Color color) {
        g.setColor(color);
        g.setFont(font.deriveFont((float)size));
        var m = g.getFontMetrics();
        g.drawString(value, x-m.stringWidth(value)/2, y+(m.getAscent()-m.getDescent())/2);
    }

    //为固定画布铺设背景
    public void background(Graphics2D g, String name) {
        g.drawImage(image("images/"+name+"_bg.png"), 0, 0, App.W, App.H, null);
        g.setColor(new Color(18, 4, 31, 118));
        g.fillRect(0, 0, App.W, App.H);
    }
}
