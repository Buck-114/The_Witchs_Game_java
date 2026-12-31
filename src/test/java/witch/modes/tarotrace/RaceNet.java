package witch.modes.tarotrace;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import witch.modes.common.*;

//====================塔罗竞速策略网络====================

public final class RaceNet implements RacePlayer {
    private final double[][] weights = new double[42][48];
    private final double[] policy = new double[48];

    //读取大端双精度参数，只加载策略分支
    public RaceNet(Path file) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != 0x54524E31) throw new IOException("模型版本错误");
            for (double[] row : weights) {
                for (int j = 0; j < row.length; j++) row[j] = in.readDouble();
            }
            for (int j = 0; j < policy.length; j++) policy[j] = in.readDouble();
            if (in.read() != -1) throw new IOException("权重长度错误");
        }
    }

    //未知位置共用一个动作，关联两端使用同一无序组合
    private static List<Integer> key(State m, int p) {
        int q = m.partner(p), x = m.value(p);
        if (q == 0) return List.of();
        if (q == p) return List.of(x);
        int y = m.value(q);
        return List.of(Math.min(x, y), Math.max(x, y));
    }

    //布尔特征与Python一致
    private static int bit(boolean flag) { return flag ? 1 : 0; }

    //直接比较策略分数，保留首个最大值
    private double score(double... x) {
        if (x.length != weights.length) throw new IllegalStateException("特征数量错误");
        double total = 0;
        for (int j = 0; j < policy.length; j++) {
            double sum = 0;
            for (int i = 0; i < x.length; i++) sum += x[i]*weights[i][j];
            total += Math.tanh(sum)*policy[j];
        }
        if (!Double.isFinite(total)) throw new IllegalStateException("网络分数异常");
        return total;
    }

    //按原候选顺序重建公开特征，首张和次张分别决策
    @Override
    public int choose(RaceView v, State m, List<Integer> options) {
        int n = m.size(), first = v.first() == null ? 0 : v.first().value();
        int limit = v.limit(), own = v.config().goal()-v.scores().get(v.current());
        int rival = v.config().goal()-v.scores().get(1-v.current());
        boolean full = limit == 0, awake = limit > 0 && v.rest() == 0;
        var actions = new LinkedHashMap<List<Integer>, Integer>();
        var pool = m.unused();
        int[] fixed = new int[n+1], stock = new int[n+1];
        int pairs = 0, count = 0, doubles = 0, win = 0, bonus = 0;
        for (int x : pool) if (++stock[x] == 2) doubles++;
        for (int p : options) {
            var k = key(m, p);
            if (k.size() != 1) full = false;
            else {
                int x = k.getFirst();
                count++;
                if (++fixed[x] == 2) pairs++;
                int points = v.destiny().contains(x) ? v.config().destinyScore() : 1;
                if (points > 1 && bonus == 0) bonus = p;
                if ((first == 0 ? actions.containsKey(k) : first == x)
                        && points >= own && (win == 0 || points > 1)) win = p;
            }
            actions.putIfAbsent(k, p);
        }
        if (win != 0) return win;
        if (actions.size() == 1) return options.getFirst();
        if (full && first != 0) return actions.get(List.of(first));
        if (full) return bonus == 0 ? options.getFirst() : bonus;

        //按每个可能结果的公开重数求平均
        int u = pool.size(), links = (options.size()-u-count)/2;
        double best = Double.NEGATIVE_INFINITY;
        int chosen = 0;
        for (var entry : actions.entrySet()) {
            var k = entry.getKey();
            var values = k.isEmpty() ? pool : k;
            int unknown = bit(k.isEmpty()), known = bit(k.size() == 1);
            double size = values.size(), match = 0, high = 0, ready = 0, hidden = 0, two = 0, paid = 0;
            for (int x : values) {
                boolean star = v.destiny().contains(x);
                match += bit(x == first);
                high += bit(star);
                ready += bit(fixed[x] > known);
                hidden += bit(stock[x] > unknown);
                two += bit(fixed[x] == 2);
                paid += bit(fixed[x] > known && star);
            }
            match /= size;
            ready /= size;
            hidden /= size;
            double linked = 1-ready-hidden-match;
            double hit = first != 0 ? match : ready+0.5*linked+hidden/Math.max(1, u-unknown);
            double value = score(
                1, bit(first != 0), bit(v.firstExplored()), bit(v.destiny().contains(first)),
                (double)own/n, (double)rival/n, 1.0/own, 1.0/rival, (double)(own-rival)/(own+rival),
                bit(own == 1), bit(rival == 1), options.size()/(2.0*n), (double)pairs/n,
                (double)(count-2*pairs)/n, (double)links/n, u/(2.0*n), bit(u == 3), bit(pairs > 0),
                (double)doubles/n, (double)v.destiny().size()/n, bit(limit == 0), bit(awake),
                (double)v.rest()/RaceConfig.DURATION, limit/(limit+1.0),
                (double)v.fatigue()/Math.max(1, limit), v.cycle()%RaceConfig.INTERVAL,
                bit(v.fatigue()+1 == (limit+1)/2), bit(v.fatigue()+1 == limit),
                unknown, known, bit(k.size() == 2), match, bit(match == 1), high/size,
                ready, bit(ready == 1), hidden, linked, hit, two/size, paid/size,
                bit(!k.isEmpty() && !v.firstExplored() && awake)
            );
            if (value > best) {
                best = value;
                chosen = entry.getValue();
            }
        }
        return chosen;
    }

    //====================跨语言对拍====================

    //Python贪心由原程序提供，双方共用正式Java循环
    public static void main(String[] args) throws IOException {
        var net = new RaceNet(Path.of(args[0]));
        var bot = new RaceBot();
        var in = new BufferedReader(new InputStreamReader(System.in));
        for (String line; (line = in.readLine()) != null; ) {
            String[] a = line.split(" ");
            String roles = a[0];
            var cfg = new RaceConfig(Integer.parseInt(a[1]), Integer.parseInt(a[2]), 0,
                    Integer.parseInt(a[3]), 2, Integer.parseInt(a[4]));
            int[] other = new int[2];
            RacePlayer player = (v, m, options) -> {
                char role = roles.charAt(v.current());
                if (role == 'P') {
                    try { return Integer.parseInt(in.readLine()); }
                    catch (IOException e) { throw new UncheckedIOException(e); }
                }
                int move = (role == 'N' ? net : bot).choose(v, m, options);
                if (!roles.contains("P")) {
                    int alt = (role == 'N' ? bot : net).choose(v, m, options);
                    other[bit(v.first() != null)] = key(m, move).equals(key(m, alt)) ? 0 : alt;
                }
                return move;
            };
            var game = new RaceGame(cfg, new Rng(Long.parseLong(a[5])), player, player);
            while (!game.finished()) {
                game.playOneTurn();
                var t = game.lastTurn();
                var v = game.view();
                var r = t.revelation();
                System.out.println(t.first().pos()+" "+t.first().value()+" "+t.second().pos()+" "
                        +t.second().value()+" "+v.scores().get(0)+" "+v.scores().get(1)+" "
                        +v.fatigue()+" "+v.rest()+" "+v.cycle()+" "+v.limit()+" "
                        +(r == null ? "0 0" : r.pos()+" "+r.value())+" "
                        +(game.finished() ? game.winner() : -2)+" "+other[0]+" "+other[1]);
            }
        }
    }
}