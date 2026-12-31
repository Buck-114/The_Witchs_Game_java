package witch.game.widgets;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import witch.game.Resources;
import witch.modes.common.Setup;
import static java.lang.Math.*;

//====================选项滚筒====================

public final class OptionRoller {
    private record Band(int row, int y, int height, float alpha) {}

    public final Rectangle area;

    private double offset;
    private int target;

    //联机时为下方聊天框保留空间
    public OptionRoller(boolean online) {
        area = new Rectangle(100, 250, 480, online ? 240 : 462);
    }

    //选择最近的循环方向
    public void follow(int count, int selected, boolean snap) {
        if (snap || count == 1) {
            offset = target = selected;
        } else {
            int delta = floorMod(selected-target, count);
            target += delta > count/2 ? delta-count : delta;
        }
    }

    //复用主菜单缓动
    public void update(double dt) {
        offset = Roller.step(offset, target, dt);
    }

    //绘制与命中共用同一组投影区域
    private List<Band> bands(int count) {
        int visible = min(count, 7);
        int first = (int)round(offset-(visible-1)/2.0);

        var result = new ArrayList<Band>();

        for (int i = first; i < first+visible; i++) {
            double d = i-offset;
            var face = Roller.face(d);

            if (face == null) continue;

            int y = (int)round(area.getCenterY()+face.edge(-40));
            int end = (int)round(area.getCenterY()+face.edge(40));

            double alpha = 1-pow(d/3.5, 2);

            if (visible%2 == 1) {
                alpha *= clamp(visible-2*abs(d), 0, 1);
            }

            if (alpha > 0 && end > area.y && y < area.getMaxY()) {
                result.add(new Band(
                        floorMod(i, count),
                        y,
                        end-y,
                        (float)alpha
                ));
            }
        }

        return result;
    }

    //由真实显示行反查设置下标
    public int hit(int count, double x, double y) {
        if (area.contains(x, y)) {
            for (var b : bands(count)) {
                if (y >= b.y && y < b.y+b.height) return b.row;
            }
        }

        return -1;
    }

    //绘制渐变栏和按透视高度缩放的文字
    public void draw(Graphics2D target, Resources art,
                     Setup setup, boolean locked) {
        var g = (Graphics2D)target.create();
        g.clip(area);

        int y = (int)area.getCenterY()-37;
        var edge = new Color(168, 98, 220, 0);

        g.setPaint(new LinearGradientPaint(
                100, 0, 580, 0,
                new float[]{0, .25f, .5f, .75f, 1},
                new Color[]{
                        edge,
                        new Color(168, 98, 220, 74),
                        new Color(168, 98, 220, 105),
                        new Color(168, 98, 220, 74),
                        edge
                }
        ));

        g.fillRect(100, y, 480, 74);

        //选中栏上下金线
        edge = new Color(255, 209, 136, 0);

        g.setPaint(new LinearGradientPaint(
                100, 0, 580, 0,
                new float[]{0, .5f, 1},
                new Color[]{
                        edge,
                        new Color(255, 209, 136, 190),
                        edge
                }
        ));

        g.fillRect(100, y, 480, 1);
        g.fillRect(100, y+73, 480, 1);

        //逐行投影选项
        for (var b : bands(setup.size())) {
            var row = (Graphics2D)g.create();

            row.translate(100, b.y);
            row.scale(1, b.height/80.0);
            row.setComposite(AlphaComposite.SrcOver.derive(b.alpha));

            art.text(
                    row,
                    setup.row(b.row).name(),
                    102, 40, 19,
                    Resources.WHITE
            );

            art.text(
                    row,
                    setup.label(b.row),
                    338, 40, 19,
                    SceneUI.GOLD
            );

            if (!locked) {
                art.text(row, "◀", 225, 40, 15, SceneUI.GOLD);
                art.text(row, "▶", 451, 40, 15, SceneUI.GOLD);
            }

            row.dispose();
        }

        g.dispose();
    }
}