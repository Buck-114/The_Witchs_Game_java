package witch.modes.tarotrace;

import java.util.List;
import java.util.Random;
import witch.modes.common.State;
import static witch.modes.common.State.Status.*;

//====================雾铃====================

// 雾铃：先估算探索整片未知区的收益，再比较逐组解开的机会。
public final class Mist implements RacePlayer {
    private final Random random;

    public Mist(long seed) {
        random = new Random(seed);
    }

    // 每个值有两张牌。link 存两张牌各自关联的另一候选值之和。
    private record Table(RaceView view, int[] known, int[] linked, int[] link, int unknown) {
        // 假设第一张翻到 x。mate 是解除关联后留在桌上的另一张，零表示无关联。
        double branch(int x, int mate, boolean exploring) {
            int d = known[x] - (!exploring && mate == 0 ? 1 : 0);
            int p = linked[x] - (mate == 0 ? 0 : 1);
            int pool = unknown - (exploring ? 1 : 0);
            double hit = d > 0 ? 1 : p > 0 ? .5 : 1.0 / pool;
            int goal = view.config().goal();
            int need = goal - view.scores().get(view.current());
            int rival = goal - view.scores().get(1 - view.current());
            int points = view.destiny().contains(x) ? view.config().destinyScore() : 1;
            // 赛点重命中率，对手也在赛点时优先争取本回合结束。
            double gain = points >= need ? (need == 1 ? 4 : rival == 1 ? 8 : 3)
                                         : 1 + 1.2 * (points - 1);
            boolean swap = view.limit() > 0 && view.rest() == 0;
            // 首翻解开关联会留下 mate，次翻猜中关联还会留下 other。
            int other = p > 0 ? link[x] - mate : 0;
            double risk = 0;
            if (mate != 0 && known[mate] > 0)
                risk += points >= need ? 1 - hit : 1;
            if (other != 0 && (other == mate || known[other] > 0) && points < need)
                risk += hit;
            // 魔女休息时猜错关联，目标的两张牌都会变成明牌。
            if (!swap && p > 0) risk += 1 - hit;
            if (mate != 0 && linked[mate] == 2 && points < need) risk += .18;
            return hit * gain - (rival == 1 ? .39 : .28) * Math.min(1, risk);
        }
    }

    @Override
    public int choose(RaceView view, State memory, List<Integer> available) {
        int n = memory.size() + 1;
        int[] known = new int[n], linked = new int[n], link = new int[n];
        int target = view.first() == null ? 0 : view.first().value();
        double explore = 0;
        Table table = null;
        if (target == 0) {
            for (int pos : available) {
                int x = memory.value(pos);
                if (memory.status(pos) == D) known[x]++;
                if (memory.status(pos) == P) {
                    linked[x]++;
                    link[x] += memory.value(memory.partner(pos));
                }
            }
            var unseen = memory.unused();
            table = new Table(view, known, linked, link, unseen.size());
            // 按实际剩余张数加权，未知区只需计算一次。
            for (int x : unseen) explore += table.branch(x, 0, true) / unseen.size();
        }

        double best = Double.NEGATIVE_INFINITY;
        int choice = -1, ties = 0;
        for (int pos : available) {
            int x = memory.value(pos);
            int y = memory.status(pos) == P ? memory.value(memory.partner(pos)) : 0;
            double rank;
            if (target != 0) {
                // 第二张优先确定配对，其次二选一，最后探新。
                rank = memory.status(pos) == U ? 1 : x != target && y != target ? 0
                        : memory.status(pos) == D ? 3 : 2;
            } else if (memory.status(pos) == U) {
                rank = explore;
            } else if (y != 0) {
                rank = (table.branch(x, y, false) + table.branch(y, x, false)) / 2;
            } else {
                rank = table.branch(x, 0, false);
            }
            if (rank > best + 1e-10) {
                best = rank;
                choice = pos;
                ties = 1;
            } else if (Math.abs(rank - best) < 1e-10 && random.nextInt(++ties) == 0) {
                choice = pos;
            }
        }
        return choice;
    }
}