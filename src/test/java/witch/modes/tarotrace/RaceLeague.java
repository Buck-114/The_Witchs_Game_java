package witch.modes.tarotrace;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import witch.modes.common.*;

//====================塔罗竞速联赛====================

public final class RaceLeague {
    private static final String[] NAME = {"Luna", "Mist", "Sol", "Raven"};
    private final int size = NAME.length;
    private final long[][] wins = new long[size][size];
    private final long[] firstWins = new long[size];
    private long id;

    //每局新建策略，交换先后手时保留各自的随机种子
    private RacePlayer player(int i, long seed) {
        long s = seed*size+i;
        return switch (i) {
            case 0 -> new Luna(s);
            case 1 -> new Mist(s);
            case 2 -> new Sol(s);
            case 3 -> new Raven(s);
            default -> throw new IllegalArgumentException("策略编号非法");
        };
    }

    //在每次选择前读取行动方自己的公开记忆
    private static final class Log {
        int d, half, streak, longest, all, permanent, rounds;
        State.Status first, second;

        RacePlayer watch(RacePlayer bot) {
            return (v, m, choices) -> {
                boolean start = v.first() == null;
                if (start) {
                    d = 0;
                    for (int p : choices) if (m.partner(p) == p) d++;
                }
                int p = bot.choose(v, m, choices);
                if (start) first = m.status(p);
                else second = m.status(p);
                return p;
            };
        }

        //只统计实际玩到的回合，终局结算刚触发永久疲倦不计入
        void count(RaceView v) {
            rounds++;
            if (v.limit() == 0) permanent++;
            if (d >= v.remaining()) {
                half++;
                longest = Math.max(longest, ++streak);
            } else streak = 0;
            if (d == 2*v.remaining()) all++;
        }
    }

    private static final class Stats {
        long games, rounds, per, both, half, repeat, all, bonus, first;

        void add(Log l, boolean scored, boolean wonFirst) {
            games++;
            rounds += l.rounds;
            if (l.permanent > 0) per++;
            if (l.permanent >= 2) both++;
            if (l.half > 0) half++;
            if (l.longest >= 2) repeat++;
            if (l.all > 0) all++;
            if (scored) bonus++;
            if (wonFirst) first++;
        }
    }

    //所有字段为数字、固定英文标识或用空格分隔的牌值
    private static void row(Writer out, Object... fields) throws IOException {
        StringJoiner line = new StringJoiner(",");
        for (Object x : fields) line.add(x.toString());
        out.write(line+"\n");
    }

    private void play(RaceConfig c, int a, int b, long seed, Stats stats,
                      Writer games, Writer turns) throws IOException {
        id++;
        var log = new Log();
        var game = new RaceGame(c, new Rng(seed), log.watch(player(a, seed)), log.watch(player(b, seed)));
        var destiny = game.view().destiny();
        String[] seat = {NAME[a], NAME[b]};
        boolean scored = false;
        while (!game.finished()) {
            var v = game.view();
            if (v.round() > 10000) throw new IllegalStateException("疑似死循环，局号 "+id);
            game.playOneTurn();
            log.count(v);
            var t = game.lastTurn();
            var r = t.revelation();
            var scores = game.view().scores();
            int points = scores.get(t.seat())-v.scores().get(t.seat());
            if (t.matched() && destiny.contains(t.first().value())) scored = true;
            row(turns, id, t.round(), seat[t.seat()], v.remaining(), log.d, v.limit(),
                    v.fatigue(), v.rest(), v.cycle(), log.first, t.first().pos(), t.first().value(),
                    log.second, t.second().pos(), t.second().value(), points, scores.get(0), scores.get(1),
                    r == null ? "" : r.pos(), r == null ? "" : r.value());
        }
        int w = game.winner();
        if (w < 0) throw new IllegalStateException("默认档出现平局，局号 "+id);
        int winner = w == 0 ? a : b;
        wins[winner][w == 0 ? b : a]++;
        if (w == c.first()) firstWins[winner]++;
        stats.add(log, scored, w == c.first());
        var score = game.view().scores();
        row(games, id, c.pairs(), c.goal(), c.initial(), c.destinyCount(), c.destinyScore(),
                String.join(" ", destiny.stream().map(String::valueOf).toList()),
                seat[0], seat[1], seat[c.first()], seat[w], score.get(0), score.get(1),
                log.rounds, log.permanent, log.half, log.longest, log.all, scored ? 1 : 0);
    }

    //两个方向的胜场之和就是该组交手局数
    private String report(Stats[] data) {
        var out = new Formatter(Locale.ROOT);
        out.format("塔罗竞速  第二轮  共%d局%nLuna 月桂  Mist 雾铃  Sol 日芒  Raven 渡鸦%n", id);
        out.format("策略  局数  胜率  先手胜率  后手胜率  对各列胜场 %s%n", String.join(" ", NAME));
        for (int i = 0; i < size; i++) {
            long w = Arrays.stream(wins[i]).sum(), n = 2*id/size;
            out.format("%s %d %.2f%% %.2f%% %.2f%% %s%n", NAME[i], n, 100.0*w/n,
                    200.0*firstWins[i]/n, 200.0*(w-firstWins[i])/n, Arrays.toString(wins[i]));
        }
        out.format("%n除平均回合外，最后七列均为局数%n");
        out.format("n g M s 局数 平均回合 永久 双方永久 D过半含等号 连续至少两回合 全D 命运得分 先手胜%n");
        for (int k = 0; k < data.length; k++) {
            var c = RaceConfig.DEFAULTS.get(k);
            var x = data[k];
            out.format("%d %d %d %d %d %.2f %d %d %d %d %d %d %d%n",
                    c.pairs(), c.goal(), c.initial(), c.destinyCount(), x.games, (double)x.rounds/x.games,
                    x.per, x.both, x.half, x.repeat, x.all, x.bonus, x.first);
        }
        return out.toString();
    }

    //每组每档使用一个新种子，六组对手共享牌序并交换先手
    private void run(int groups, long base, Path dir) throws IOException {
        var data = new Stats[RaceConfig.DEFAULTS.size()];
        Arrays.setAll(data, i -> new Stats());
        Files.writeString(dir.resolve("private.txt"), "groups="+groups+"\nbase="+base+
                "\nseed=base+group*"+data.length+"+index (从0开始)\n"+RaceConfig.DEFAULTS);
        try (var games = Files.newBufferedWriter(dir.resolve("games.csv"));
             var turns = Files.newBufferedWriter(dir.resolve("turns.csv"))) {
            games.write("id,n,g,M,s,bonus,destiny,A,B,first,winner,scoreA,scoreB,rounds,permanent,half,longest,allD,scored\n");
            turns.write("id,round,actor,leftPairs,D,limit,fatigue,rest,cycle,state1,pos1,value1,state2,pos2,value2,points,scoreA,scoreB,revealPos,revealValue\n");
            for (int group = 0; group < groups; group++) {
                for (int k = 0; k < data.length; k++) {
                    var c = RaceConfig.DEFAULTS.get(k);
                    long seed = Math.addExact(base, (long)group*data.length+k);
                    for (int a = 0; a < size; a++) for (int b = a+1; b < size; b++) {
                        for (int f = 0; f < 2; f++) play(c.withFirst(f), a, b, seed, data[k], games, turns);
                    }
                }
                games.flush();
                turns.flush();
                if ((group+1)%10 == 0) System.out.println("已完成 "+(group+1)+"/"+groups+" 组");
            }
        }
        String text = report(data);
        Files.writeString(dir.resolve("report.txt"), text);
        try (var zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(dir.resolve("public.tmp"))))) {
            for (String file : List.of("report.txt", "games.csv", "turns.csv")) {
                zip.putNextEntry(new ZipEntry(file));
                Files.copy(dir.resolve(file), zip);
                zip.closeEntry();
            }
        }
        Files.move(dir.resolve("public.tmp"), dir.resolve("public.zip"));
        System.out.print(text);
    }

    public static void main(String[] args) throws IOException {
        int groups = args.length > 0 ? Integer.parseInt(args[0]) : 1;
        long seed = args.length > 1 ? Long.parseLong(args[1]) : new Random().nextLong();
        if (groups < 1 || args.length > 2) throw new IllegalArgumentException("用法 RaceLeague 正整数组数 [起始种子]");
        var root = Files.createDirectories(Path.of("runs", "race"));
        var dir = Files.createTempDirectory(root, "league-");
        System.out.println(dir.toAbsolutePath());
        new RaceLeague().run(groups, seed, dir);
    }
}