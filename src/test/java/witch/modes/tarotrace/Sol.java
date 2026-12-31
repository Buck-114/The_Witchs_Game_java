package witch.modes.tarotrace;

import java.util.List;
import java.util.SplittableRandom;
import witch.modes.common.State;

//====================日芒====================

// 日芒：按牌值衡量得分和反击，优先避免留给对手能直接获胜的明对。
public final class Sol implements RacePlayer {
    private final SplittableRandom random;

    public Sol(long seed) { random = new SplittableRandom(seed); }

    @Override
    public int choose(RaceView v, State m, List<Integer> positions) {
        int n = m.size()+1, need = v.config().goal()-v.scores().get(v.current());
        int gap = v.config().goal()-v.scores().get(1-v.current());
        boolean swap = v.limit() > 0 && v.rest() == 0;
        int[] fixed = new int[n], link = new int[n], stock = new int[n], points = new int[n];
        double[] gain = new double[n], risk = new double[n];
        for (int x = 1; x < n; x++) {
            int s = points[x] = v.destiny().contains(x) ? v.config().destinyScore() : 1;
            gain[x] = s >= need ? 3.0 : s;
            risk[x] = s >= gap ? 2.4 : .80*s;
        }
        int direct = 0, unknown = 0, u = 0;
        var pool = m.unused();
        for (int x : pool) stock[x]++;
        for (int p : positions) {
            int q = m.partner(p), x = m.value(p);
            if (q == 0) {
                if (random.nextInt(++u) == 0) unknown = p;
            } else if (q == p) {
                if (fixed[x] != 0 && points[x] > points[direct]) direct = x;
                fixed[x] = p;
            } else link[x] = p;
        }
        if (v.first() != null) {
            int x = v.first().value();
            if (fixed[x] != 0) return fixed[x];
            // 可以交换时，用首翻拆除对方明对。自己有机会终局时先争胜。
            if (swap && direct != 0 && points[x] < need
                    && (points[direct] >= gap || link[x] == 0)) return fixed[direct];
            if (link[x] != 0) {
                int y = m.value(m.partner(link[x]));
                // 猜中也会释放致胜明对时，先拆掉另一端的确定牌。
                if (swap && fixed[y] != 0 && points[y] >= gap && points[x] < need) return fixed[y];
                return link[x];
            }
            return u > 0 ? unknown : positions.get(0);
        }
        if (direct != 0) return fixed[direct];

        // 未知首翻：猜关联失手且不能交换时，首张必成明对。猜中也可能放出另一对。
        double best = -100;
        int choice = positions.get(0);
        if (u > 0) {
            double sum = 0, exposed = 0;
            for (int x : pool) if (fixed[x] != 0) exposed += risk[x];
            for (int x : pool) {
                if (fixed[x] != 0) sum += gain[x];
                else if (link[x] != 0) {
                    int y = m.value(m.partner(link[x]));
                    double leak = fixed[y] == 0 ? 0 : risk[y];
                    sum += .5*(gain[x] - (points[x] >= need ? 0 : leak)
                            - (swap ? 0 : Math.max(risk[x], leak)));
                } else sum += (gain[x] - (swap ? 0 : exposed))/(u-1);
            }
            best = sum/u - (u == 3 && need > 1 ? .15 : 0);
            choice = unknown;
        }
        for (int p : positions) {
            int q = m.partner(p);
            if (q <= p) continue;
            int a = m.value(p), b = m.value(q);
            double score = 0;
            for (int x : new int[]{a,b}) {
                int y = x == a ? b : a;
                double hit = fixed[x] != 0 ? 1 : stock[x] != 0 ? 1.0/u : .5;
                double leak = fixed[y] != 0 ? 1 : stock[y] != 0 ? 1.0/u : .35;
                score += .5*(hit*gain[x] - leak*risk[y]*(points[x] >= need ? 1-hit : 1));
                // 先翻确定端，失手时交换可遮住两张，尤其适合抢命运牌。
                if (fixed[x] == 0) continue;
                double spill = fixed[y] == 0 ? 0 : risk[y];
                double lead = .5*(gain[x] - (points[x] >= need ? 0 : spill)
                        - (swap ? 0 : Math.max(risk[x], spill)));
                if (lead > best) { best = lead; choice = fixed[x]; }
            }
            if (score > best) {
                best = score;
                choice = random.nextBoolean() ? p : q;
            }
        }
        return choice;
    }
}