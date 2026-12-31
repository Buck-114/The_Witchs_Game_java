package witch.game.widgets;

import java.awt.*;
import java.awt.image.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.zip.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import witch.game.*;
import witch.game.scenes.Scene;

//====================入局与换位幕布====================

public final class Velvet implements AutoCloseable {
    private static final String DIR = "assets/animations/velvet/";
    private static final int CLOSE = 108, OPEN = 54;
    private static final double FPS = 30, HOLD = 1.5;
    private record Frame(int number, BufferedImage image) {}
    private final ArrayBlockingQueue<Frame> frames = new ArrayBlockingQueue<>(6);
    private final CompletableFuture<BufferedImage> after = new CompletableFuture<>();
    private final BufferedImage old;
    private final Thread loader;
    private volatile int wanted;
    private volatile BufferedImage closed;
    private volatile boolean missing;
    private BufferedImage frame, last, scaled;
    private int index = -1;
    private double elapsed;

    //后台只读取图片和已冻结的快照
    public Velvet(BufferedImage old) {
        this.old = old;
        loader = Thread.startVirtualThread(this::load);
    }

    //统一生成帧名
    private static String name(int i) {
        if (i == CLOSE) return "closed";
        return String.format(Locale.ROOT, i < CLOSE ? "close%03d" : "open%03d",
                i < CLOSE ? i : i-CLOSE-1);
    }

    //同时支持打包资源和开发目录
    private static InputStream open(String file) throws IOException {
        var in = Velvet.class.getResourceAsStream("/"+DIR+file);
        return in != null ? in : Files.newInputStream(Path.of(DIR, file));
    }

    //优先读取已有PNG，允许WebP直接解码
    private static BufferedImage source(String key) throws IOException {
        IOException failure = null;
        for (String ext : new String[]{".png", ".webp"}) {
            try (var in = open(key+ext)) {
                var image = ImageIO.read(new MemoryCacheImageInputStream(in));
                if (image != null) return image;
                failure = new IOException("无法解码 "+key+ext);
            } catch (NoSuchFileException absent) {
                //尝试下一种格式
            } catch (IOException error) {
                failure = error;
            }
        }
        if (failure != null) throw failure;
        throw new FileNotFoundException(key);
    }

    //将原始图片统一为预乘透明度格式
    private static BufferedImage convert(BufferedImage source) {
        var image = new BufferedImage(App.W, App.H, BufferedImage.TYPE_INT_ARGB_PRE);
        var g = image.createGraphics();
        Resources.smooth(g);
        g.setComposite(AlphaComposite.Src);
        g.drawImage(source, 0, 0, App.W, App.H, null);
        g.dispose();
        return image;
    }

    //只访问自己创建的整数像素缓冲
    private static int[] pixels(BufferedImage image) {
        return ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
    }

    //无参数保留原PNG转换功能，--cache生成可选的快速播放缓存
    public static void main(String[] args) throws IOException {
        boolean cache = args.length == 1 && args[0].equals("--cache");
        byte[] bytes = new byte[App.W*App.H*4];
        int count = 0;
        for (int i = 0; i <= CLOSE+OPEN; i++) {
            String key = name(i);
            Path path = Path.of(DIR, key+(cache ? ".argb.gz" : ".png"));
            if (!cache && Files.isRegularFile(path)) continue;
            var image = source(key);
            var temp = Files.createTempFile(path.getParent(), "frame", ".tmp");
            try {
                if (cache) {
                    ByteBuffer.wrap(bytes).asIntBuffer().put(pixels(convert(image)));
                    try (var out = new GZIPOutputStream(Files.newOutputStream(temp), 65536)) {
                        out.write(bytes);
                    }
                } else if (!ImageIO.write(image, "png", temp.toFile())) {
                    throw new IOException("无法写入 "+path);
                }
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
                count++;
            } finally {
                Files.deleteIfExists(temp);
            }
        }
        System.out.println("幕布已就绪，本次处理 "+count+" 帧");
    }

    //缓存缺失或损坏时自动回到原图
    private BufferedImage read(int i, byte[] bytes) throws IOException {
        String key = name(i);
        try (var file = open(key+".argb.gz"); var in = new GZIPInputStream(file, 65536)) {
            if (in.readNBytes(bytes, 0, bytes.length) != bytes.length || in.read() != -1) {
                throw new IOException("缓存尺寸错误");
            }
            var image = new BufferedImage(App.W, App.H, BufferedImage.TYPE_INT_ARGB_PRE);
            ByteBuffer.wrap(bytes).asIntBuffer().get(pixels(image));
            return image;
        } catch (NoSuchFileException absent) {
            //没有预转换缓存
        } catch (IOException error) {
            System.err.println("忽略幕布缓存 "+key+" "+error);
        }
        return convert(source(key));
    }

    //先生成完全不透明的闭幕帧，再按序预读动画
    private void load() {
        byte[] bytes = new byte[App.W*App.H*4];
        try {
            BufferedImage cover;
            try {
                cover = read(CLOSE, bytes);
            } catch (FileNotFoundException absent) {
                cover = read(CLOSE-1, bytes);
            }
            var safe = new BufferedImage(App.W, App.H, BufferedImage.TYPE_INT_RGB);
            var g = safe.createGraphics();
            g.drawImage(cover, 0, 0, null);
            g.dispose();
            closed = safe;
            for (int i = wanted; i <= CLOSE+OPEN; i = Math.max(i+1, wanted)) {
                if (Thread.currentThread().isInterrupted()) return;
                if (i == CLOSE) {
                    frames.put(new Frame(i, safe));
                    continue;
                }
                try {
                    var base = i < CLOSE ? old : after.get();
                    var layer = read(i, bytes);
                    if (i < CLOSE && wanted >= CLOSE) continue;
                    var draw = layer.createGraphics();
                    draw.setComposite(AlphaComposite.DstOver);
                    draw.drawImage(base, 0, 0, null);
                    draw.dispose();
                    frames.put(new Frame(i, layer));
                } catch (FileNotFoundException absent) {
                    System.err.println("跳过缺失帧 "+absent.getMessage());
                }
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        } catch (IOException | ExecutionException | RuntimeException error) {
            System.err.println("幕布不可用，使用渐隐 "+error);
            missing = true;
        }
    }

    //按实际时间取最新已完成的帧，窗口线程不等待解码
    public boolean update(double dt) {
        elapsed += dt;
        double opening = elapsed-CLOSE/FPS-HOLD;
        wanted = elapsed < CLOSE/FPS ? (int)(elapsed*FPS)
                : opening < 0 ? CLOSE : CLOSE+1+(int)(opening*FPS);
        Frame next;
        while ((next = frames.peek()) != null && next.number <= wanted) {
            frame = frames.remove().image;
            index = next.number;
        }
        return opening >= OPEN/FPS;
    }

    //闭幕时在事件线程截取新牌桌，整个开幕阶段只使用该快照
    public void draw(Graphics2D g, Scene scene) {
        if (wanted >= CLOSE && !after.isDone()) {
            var image = new BufferedImage(App.W, App.H, BufferedImage.TYPE_INT_RGB);
            var draw = image.createGraphics();
            Resources.smooth(draw);
            scene.draw(draw, App.W, App.H);
            draw.dispose();
            after.complete(image);
        }
        if (closed == null && !missing && wanted < CLOSE) {
            g.drawImage(old, 0, 0, null);
            return;
        }
        if (missing || closed == null) {
            g.drawImage(wanted < CLOSE ? old : after.getNow(old), 0, 0, null);
            double p = wanted < CLOSE ? elapsed*FPS/CLOSE : 1-(elapsed-CLOSE/FPS-HOLD)*FPS/OPEN;
            g.setColor(new Color(27, 5, 35, (int)(255*Math.clamp(p, 0, 1))));
            g.fillRect(0, 0, App.W, App.H);
            return;
        }
        var image = wanted >= CLOSE && index <= CLOSE ? closed : frame == null ? old : frame;
        var t = g.getTransform();
        int w = Math.max(1, (int)Math.round(App.W*t.getScaleX()));
        int h = Math.max(1, (int)Math.round(App.H*t.getScaleY()));
        if (w == App.W && h == App.H) {
            g.drawImage(image, 0, 0, null);
            return;
        }
        if (scaled == null || scaled.getWidth() != w || scaled.getHeight() != h) {
            scaled = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            last = null;
        }
        if (last != image) {
            var draw = scaled.createGraphics();
            Resources.smooth(draw);
            draw.setComposite(AlphaComposite.Src);
            draw.drawImage(image, 0, 0, w, h, null);
            draw.dispose();
            last = image;
        }
        t.setToTranslation(Math.round(t.getTranslateX()), Math.round(t.getTranslateY()));
        g.setTransform(t);
        g.drawImage(scaled, 0, 0, null);
    }

    //中断等待队列或新画面的后台线程
    public void close() { loader.interrupt(); }
}
