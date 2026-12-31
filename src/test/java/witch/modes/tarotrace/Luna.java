package witch.modes.tarotrace;

import java.util.List;
import java.util.SplittableRandom;
import witch.modes.common.State;

//====================月桂====================

// 月桂：快攻。首翻按两个落点分别估价，能靠秘密交换掩护时，避免白送明对。
public final class Luna implements RacePlayer {
    private final SplittableRandom random;

    public Luna(long seed) {
        random = new SplittableRandom(seed);
    }

    @Override
    public int choose(RaceView view, State memory, List<Integer> available) {
        int n = memory.size(), goal = view.config().goal();
        int need = goal - view.scores().get(view.current());
        int threat = goal - view.scores().get(1-view.current());
        boolean hide = view.limit() > 0 && view.rest() == 0;
        int[] fixed = new int[n+1], linked = new int[n+1], stock = new int[n+1];
        var pool = memory.unused();
        int u = pool.size();
        for (int x : pool) stock[x]++;
        for (int p : available) {
            int q = memory.partner(p), x = memory.value(p);
            if (q == p) fixed[x]++;
            else if (q > 0) linked[x] = memory.value(q);
        }
        // 命运计分以距终点的分数为限。一定获胜的选择单独优先。
        double[] reward = new double[n+1], risk = new double[n+1];
        int[] points = new int[n+1];
        for (int x = 1; x <= n; x++) {
            points[x] = view.destiny().contains(x) ? view.config().destinyScore() : 1;
            reward[x] = Math.min(points[x], need) + (points[x] >= need ? .55 : 0);
            risk[x] = Math.min(points[x], threat) * (points[x] >= threat ? 1.1 : .65);
        }
        // 第二翻已有目标。未命中时若另一端已留下明对，优先把其中一张重新盖住。
        if (view.first() != null) {
            int target = view.first().value(), cover = -1;
            double danger = 0;
            for (int p : available) {
                int x = memory.value(p), q = memory.partner(p);
                if (q == p && x == target) return p;
                if (hide && q == p && fixed[x] == 2 && risk[x] > danger) {
                    danger = risk[x];
                    cover = p;
                }
            }
            if (cover >= 0 && linked[target] == 0 && stock[target]*reward[target] < u*danger*.7)
                return cover;
        }
        double blind = 0;
        if (view.first() == null) {
            for (int x : pool)
                blind += attack(x, fixed[x], linked[x], stock[x]-1, u-1, reward, points, need) / u;
        }
        int choice = -1, ties = 0;
        double best = Double.NEGATIVE_INFINITY;
        for (int p : available) {
            int q = memory.partner(p), x = memory.value(p), y = memory.value(q);
            double score;
            if (view.first() != null) {
                int t = view.first().value();
                score = q == 0 ? (double)stock[t]/u : q == p ? -2 :
                        x == t || y == t ? .5 : -1;
            } else if (q == 0) {
                score = blind;
            } else if (q == p) {
                score = attack(x, fixed[x]-1, linked[x], stock[x], u, reward, points, need);
                // 从明牌追关联，猜错后其同值牌会在另一端确定。
                if (linked[x] != 0) score -= .48*risk[x];
            } else {
                if (fixed[x] > 0 && fixed[y] > 0 && points[x] >= need && points[y] >= need) return p;
                score = (branch(x,y,fixed,linked,stock,u,reward,points,need,risk,hide)
                       + branch(y,x,fixed,linked,stock,u,reward,points,need,risk,hide))/2;
            }
            if (score > best+1e-10) {
                choice = p;
                best = score;
                ties = 1;
            } else if (Math.abs(score-best) < 1e-10 && random.nextInt(++ties) == 0) choice = p;
        }
        return choice;
    }

    //翻开关联的一端后，估算留下另一端的代价
    private static double branch(int x, int y, int[] fixed, int[] linked, int[] stock, int u,
            double[] reward, int[] points, int need, double[] risk, boolean hide) {
        int other = stock[x] == 0 && fixed[x] == 0 ? linked[x] : 0;
        double score = attack(x,fixed[x],other,stock[x],u,reward,points,need);
        if (score >= 100) return reward[x];
        if (fixed[y] == 0) return score;
        return hide && other == 0 ? Math.max(score-risk[y], -.28*risk[y]) : score-risk[y];
    }

    //已确定的制胜牌获得最高优先级
    private static double attack(int x, int fixed, int linked, int stock, int u,
            double[] reward, int[] points, int need) {
        if (fixed > 0) return points[x] >= need ? 100 : reward[x];
        return reward[x] * (linked > 0 ? .5 : u == 0 ? 0 : (double)stock/u);
    }
}