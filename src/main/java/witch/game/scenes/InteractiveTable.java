package witch.game.scenes;

import java.awt.Graphics2D;
import java.util.Map;
import java.util.concurrent.*;
import javax.swing.SwingUtilities;
import witch.game.App;
import witch.game.modes.classic.PairTable;
import witch.game.modes.fatebattle.FateTable;
import witch.game.modes.tarotrace.RaceTable;
import witch.modes.common.Rng;

//====================本地对局输入====================

public final class InteractiveTable implements Scene {
    private final App app;
    private final Scene table;

    private Thread worker;
    private CompletableFuture<Integer> answer;

    //复用原准备页面，保留本局选项
    public InteractiveTable(
            App app,
            Ready ready,
            ReadyOptions mode,
            Map<String, Object> config
    ) {
        this.app = app;

        var options = Map.copyOf(config);

        table = switch (mode) {
            case PLAYER, WITCH, DUEL ->
                    new PairTable(app, ready, mode, options, this);

            case RACE ->
                    new RaceTable(app, ready, options, this);

            case FATE ->
                    new FateTable(app, ready, options, this);
        };
    }

    //====================对局线程====================

    //同步规则在独立虚拟线程运行
    @Override
    public void enter() {
        worker = Thread.ofVirtual().unstarted(() -> {
            try {
                var root = new Rng();

                if (table instanceof PairTable pair) {
                    pair.play(root);
                    finish("", "");
                } else if (table instanceof RaceTable race) {
                    finish(race.play(root), "");
                } else {
                    finish(((FateTable)table).play(root), "");
                }
            } catch (CancellationException ignored) {
                //主动返回时丢弃本局
            } catch (RuntimeException error) {
                error.printStackTrace();
                finish("对局中断", error.getMessage());
            }
        });

        worker.start();
    }

    //取消等待并防止旧线程写回新场景
    @Override
    public void leave() {
        if (worker != null) worker.interrupt();

        worker = null;

        if (answer != null) answer.cancel(false);

        answer = null;
    }

    //只向原牌桌提交终局提示
    private void finish(String result, String info) {
        Thread owner = Thread.currentThread();

        SwingUtilities.invokeLater(() -> {
            if (worker != owner) return;

            app.cancel();

            if (table instanceof PairTable pair) {
                pair.finish(result, info);
            } else if (table instanceof RaceTable race) {
                race.finish(result, info);
            } else {
                ((FateTable)table).finish(result, info);
            }
        });
    }

    //====================请求与答复====================

    //规则线程等待本次输入或动画，过期请求不再写入场景
    public int request(Runnable present) {
        Thread owner = Thread.currentThread();

        if (owner.isInterrupted()) {
            throw new CancellationException();
        }

        var reply = new CompletableFuture<Integer>();

        SwingUtilities.invokeLater(() -> {
            if (worker != owner) {
                reply.cancel(false);
                return;
            }

            app.cancel();
            answer = reply;

            try {
                present.run();
            } catch (RuntimeException error) {
                answer = null;
                reply.completeExceptionally(error);
            }
        });

        try {
            return reply.get();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (ExecutionException error) {
            throw new IllegalStateException(error);
        }
    }

    //清除操作入口后再唤醒规则线程
    public void reply(int value) {
        if (answer == null) return;

        var pending = answer;

        answer = null;
        pending.complete(value);
    }

    //====================场景事件====================

    //按视口坐标更新悬停位置
    public void move(double x, double y) {
        if (table instanceof PairTable pair) {
            pair.move(x, y);
        } else if (table instanceof RaceTable race) {
            race.move(x, y);
        } else {
            ((FateTable)table).move(x, y);
        }
    }

    //推进当前牌桌的动画
    @Override
    public void update(double dt) {
        table.update(dt);
    }

    //命中区域由牌桌提供
    @Override
    public Integer hit(double x, double y) {
        return table.hit(x, y);
    }

    //转交点击
    @Override
    public void click(int index) {
        table.click(index);
    }

    //转交键盘操作
    @Override
    public void key(int code) {
        table.key(code);
    }

    //转交滚轮操作
    @Override
    public void wheel(int steps) {
        table.wheel(steps);
    }

    //绘制对应玩法
    @Override
    public void draw(
            Graphics2D g,
            double width,
            double height
    ) {
        table.draw(g, width, height);
    }
}