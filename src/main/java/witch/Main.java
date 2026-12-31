package witch;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Function;
import java.util.stream.IntStream;
import witch.game.App;
import witch.modes.common.*;
import witch.modes.common.State.Card;
import witch.modes.classic.*;
import witch.modes.tarotrace.*;
import witch.modes.fatebattle.*;

//====================对局控制台====================

public final class Main implements ClassicPlayer, RacePlayer, FatePlayer.Input {
    private static final Scanner IN = new Scanner(System.in);
    private final int seat;

    //控制台席位从一开始显示
    private Main(int seat) { this.seat = seat+1; }

    //读取合法数字，退出或输入结束时停止对局
    private static int read(String prompt, List<Integer> options) {
        while (true) {
            System.out.print(prompt+" "+options+" > ");
            if (!IN.hasNextLine()) throw new NoSuchElementException();
            String line = IN.nextLine().trim();
            if (line.equalsIgnoreCase("q")) throw new NoSuchElementException();
            try {
                int n = Integer.parseInt(line);
                if (options.contains(n)) return n;
            } catch (NumberFormatException ignored) {
                //非法输入留在本次选择
            }
            System.out.println("请在候选范围内输入数字");
        }
    }

    //命运对决使用零至二十一，其他模式保留原始牌值
    private static String card(Card c, boolean tarot) {
        String label = tarot ? (c.value()-1)+" "+Effect.name(c.value()) : String.valueOf(c.value());
        return "位置"+c.pos()+" · "+label;
    }

    //交接控制权后再进入终端备用屏幕
    private static void privacy(boolean enter) {
        if (System.console() == null) return;
        if (enter) {
            System.out.println("接手后按回车查看");
            IN.nextLine();
        }
        System.out.print(enter ? "\033[?1049h" : "\033[?1049l");
    }

    //====================经典配对与塔罗竞速====================

    //经典配对按位置输入
    @Override
    public int choose(State memory, List<Integer> options, int first) {
        if (first != 0) System.out.println("首张 "+card(new Card(first, memory.value(first)), false));
        return read("玩家"+seat+(first == 0 ? " 选第一张" : " 选第二张"), options);
    }

    //同屏传递控制权时仅魔女查看候选来源
    private int source(State board, int target, List<Integer> options, int first) {
        System.out.println("请交给魔女"+seat+"，其他人请回避");
        privacy(true);
        try {
            if (first != 0) System.out.println("首张 "+card(new Card(first, board.value(first)), false));
            for (int i : options) System.out.print(i+"="+board.value(i)+"  ");
            return read("魔女"+seat+" 为位置"+target+"选择来源", options);
        } finally {
            privacy(false);
        }
    }

    //经典模式的玩家和魔女可独立指定难度，零代表真人
    private static void classic(String[] args, int n, Rng root, boolean duel, Main a, Main b) {
        boolean menu = args.length == 0;
        var goal = menu
                ? (read("1.单次配对 2.完全配对", List.of(1, 2)) == 1
                    ? ClassicGame.Mode.SINGLE : ClassicGame.Mode.FULL)
                : ClassicGame.Mode.valueOf((args.length > 3 ? args[3] : "single").toUpperCase(Locale.ROOT));
        var options = List.of(0, 1, 2, 3, 4, 5);
        if (menu) {
            System.out.println(duel ? "设置对手换位前后的两个身份" : "分别设置双方身份");
            System.out.print("0.真人  ");
            for (var c : ClassicConfig.values()) System.out.print((c.ordinal()+1)+"."+c.label+"  ");
            System.out.println();
        }
        int p = menu ? read("玩家难度", options) : arg(args, 4, 0);
        int w = menu ? read("魔女难度", options) : arg(args, 5, 0);
        if (!options.contains(p) || !options.contains(w)) throw new IllegalArgumentException("难度应为0至5");
        Main seat = duel ? b : a;
        Function<Rng, ClassicPlayer> player = seed -> p == 0 ? seat
                : ClassicConfig.rank(p).player(goal, seed).onTurn(seat::result);
        Function<Rng, ClassicWitch> witch = seed -> w == 0 ? b::source : ClassicConfig.rank(w).witch(goal, seed);
        if (duel) {
            var r = ClassicGame.duel(n, goal, root, new ClassicGame.Side(a, a::source), player, witch);
            System.out.println("回合数 "+r.first()+" / "+r.second());
            winner(r.winner());
        } else {
            var game = new ClassicGame(n, goal, root, player.apply(root), witch.apply(root));
            System.out.println("完成，共"+game.run()+"回合");
        }
    }

    //输出本局最新的公开结果
    @Override
    public void result(ClassicGame.Turn t) {
        System.out.println("玩家"+seat+" 第"+t.round()+"回合 "+card(t.first(), false)+" / "
                +card(t.second(), false)+(t.matched() ? " 成功" : " 失配")+" 余"+t.remaining()+"对");
    }

    //竞速在首选前显示魔女状态和分数
    @Override
    public int choose(RaceView v, State memory, List<Integer> options) {
        if (v.first() == null) {
            System.out.printf("第%d回合 %s 目标%d 疲倦%d/%d 休息%d%n",
                    v.round(), v.scores(), v.config().goal(), v.fatigue(), v.limit(), v.rest());
        } else System.out.println("首张 "+card(v.first(), false));
        return read("玩家"+seat+" 选位置", options);
    }

    //====================命运对决====================

    //将位置、席位和普通选项分开显示
    @Override
    public int choose(String action, List<?> options, FateView view, State memory) {
        if (action.equals("翻牌") || action.equals("窥视")) {
            var positions = options.stream().map(Integer.class::cast).toList();
            return options.indexOf(read("玩家"+seat+" "+action+"位置", positions));
        }
        for (int i = 0; i < options.size(); i++) {
            Object item = options.get(i);
            String label = switch (action) {
                case "牌位" -> FateConfig.SLOTS.get((int)item);
                case "目标" -> "玩家"+((int)item+1);
                case "逆位牌位", "逆位特效" -> (boolean)item ? "发动" : "放弃";
                case "献祭" -> item+"点生命";
                default -> item.toString();
            };
            System.out.print((i+1)+"."+label+"  ");
        }
        return read("玩家"+seat+" "+action+"序号",
                IntStream.rangeClosed(1, options.size()).boxed().toList())-1;
    }

    //只在私有回调展示窥视牌
    @Override
    public void peek(Card c) {
        System.out.println("请交给玩家"+seat+"，其他人请回避");
        privacy(true);
        try {
            System.out.println("玩家"+seat+" 私有窥视 "+card(c, true)+"，回车收起");
            IN.nextLine();
        } finally {
            privacy(false);
        }
    }

    //播报公开事件和最新资源
    private static void event(FateGame.Event e) {
        var v = e.view();
        if (e.name().equals("行动开始")) {
            System.out.printf("第%d轮 第%d次行动 玩家%d %s%n", v.round(), v.turn(), v.current()+1,
                    v.extra() ? "追加" : "基础");
        } else if (e.data().isEmpty()) System.out.println(e.name());
        else if (e.data().getFirst() instanceof Card c) System.out.println(e.name()+" "+card(c, true));
        else if (e.name().equals("命中") || e.name().equals("锁定")) {
            System.out.println(e.name()+" 玩家"+((int)e.data().getFirst()+1)+" 伤害"+e.data().get(1));
        } else if (e.name().equals("塔罗")) {
            System.out.println(((Effect.Cast)e.data().getFirst()).effect());
        } else if (e.name().equals("放置")) {
            System.out.println(FateConfig.SLOTS.get((int)e.data().getFirst())
                    +((boolean)e.data().get(1) ? "正位" : "逆位"));
        } else System.out.println(e.name()+" "+e.data());
        if (List.of("行动开始", "技能生效", "准备攻击", "命中", "塔罗", "清空牌阵").contains(e.name())) {
            for (int i = 0; i < v.players().size(); i++) {
                Status p = v.players().get(i);
                System.out.printf("玩家%d 生命%d 盾%d 尘%d 窥视%d 增伤%d 追加%d %s%n", i+1,
                        p.hp(), p.shield(), p.dust(), p.peeks(), p.bonus(), p.extra(),
                        p.slots().stream().map(n -> n == 0 ? "空" : Effect.name(n)).toList());
            }
        }
    }

    //====================启动参数====================

    //解析可选数值
    private static int arg(String[] args, int i, int fallback) {
        return i < args.length ? Integer.parseInt(args[i]) : fallback;
    }

    //输出两人模式胜方
    private static void winner(int seat) {
        System.out.println(seat < 0 ? "平局" : "玩家"+(seat+1)+"获胜");
    }

    //无参数启动图形界面，保留控制台菜单和指定模式
    public static void main(String[] args) {
        if (args.length == 0 && !java.awt.GraphicsEnvironment.isHeadless()) {
            App.launch();
            return;
        }
        if (args.length > 0 && args[0].equals("--console")) args = Arrays.copyOfRange(args, 1, args.length);
        try {
            System.out.println("同屏调试，私密信息请其他人回避。输入 q 退出。");
            if (System.console() == null) System.out.println("当前终端会保留所有私密信息，请仅用于调试。");
            String mode = args.length > 0 ? args[0] : List.of("classic", "duel", "race", "fate").get(
                    read("1.经典 2.两局换位 3.竞速 4.命运对决", List.of(1, 2, 3, 4))-1);
            int n = arg(args, 1, mode.equals("fate") ? 2 : mode.equals("race") ? RaceConfig.DEFAULT_N : 12);
            Rng root = args.length > 2 ? new Rng(new BigInteger(args[2])) : new Rng();
            Main a = new Main(0), b = new Main(1);
            switch (mode) {
                case "classic", "duel" -> classic(args, n, root, mode.equals("duel"), a, b);
                case "race" -> {
                    var base = RaceConfig.preset(n);
                    int g = arg(args, 3, base.goal());
                    var c = new RaceConfig(n, g, arg(args, 6, base.first()),
                            arg(args, 4, RaceConfig.defaultDestiny(g)), arg(args, 5, base.destinyScore()),
                            arg(args, 7, base.initial()));
                    var game = new RaceGame(c, root, a, b);
                    System.out.println("命运牌 "+game.view().destiny()+" 每对"+c.destinyScore()+"分");
                    while (!game.finished()) {
                        game.playOneTurn();
                        var t = game.lastTurn();
                        System.out.println("次张 "+card(t.second(), false)+(t.matched() ? " 成功" : " 失配")
                                +" "+game.view().scores());
                        if (t.revelation() != null) System.out.println("启示 "+card(t.revelation(), false));
                    }
                    winner(game.winner());
                }
                case "fate" -> {
                    if (n < 2 || n > 4) throw new IllegalArgumentException("命运对决需要二至四人");
                    var game = new FateGame(root, IntStream.range(0, n).mapToObj(Main::new).toArray(Main[]::new));
                    game.onEvent(Main::event);
                    var winners = game.run().stream().map(i -> i+1).toList();
                    System.out.println(winners.isEmpty() ? "全员出局" : "获胜玩家 "+winners);
                }
                default -> throw new IllegalArgumentException("可用模式 classic / duel / race / fate");
            }
            System.out.println("本局种子 "+root.seed());
        } catch (NoSuchElementException ex) {
            System.out.println("已退出");
        } catch (IllegalArgumentException ex) {
            System.out.println("参数错误 "+ex.getMessage());
        }
    }
}