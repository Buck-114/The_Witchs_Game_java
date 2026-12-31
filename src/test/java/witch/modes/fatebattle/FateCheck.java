package witch.modes.fatebattle;

import java.util.*;
import witch.modes.common.*;

//====================命运对决回归====================

public final class FateCheck {
    //只重放预先记录的下标，不推断任何操作
    private static FateGame replay(int count, Integer... indices) {
        var script = List.of(indices).iterator();

        FatePlayer.Input[] inputs = new FatePlayer.Input[count];

        Arrays.fill(
                inputs,
                (FatePlayer.Input)(a, o, v, m) -> script.next()
        );

        return new FateGame(new Rng(114), inputs);
    }

    //连续两次失配，第三动愚者正位，两次多余追加只折一次星尘
    private static void chain() {
        var flips = List.of(
                9, 32,
                9, 32,
                14, 38,
                9, 32,
                9, 32
        ).iterator();

        FatePlayer.Input input = (a, o, v, m) -> {
            if (a.equals("翻牌")) {
                return o.indexOf(flips.next());
            }

            if (a.equals("技能") && v.current() == 0 && v.round() == 1) {
                boolean buy = v.chain() == 1
                        && v.players().get(0).purchases() < 2;

                if (buy != o.contains("追加")) {
                    throw new AssertionError("追加购买限制");
                }

                if (buy) return o.indexOf("追加");
            }

            return 0;
        };

        var game = new FateGame(new Rng(114), input, input);

        var p = game.players.get(0);

        p.dust = 6;

        if (game.playOneTurn()
                || game.playOneTurn()
                || !game.playOneTurn()
                || p.slots[0] != 1
                || p.extra != 0
                || p.dust != 4) {
            throw new AssertionError("三连折尘");
        }

        game.playOneTurn();

        if (game.view().current() != 1) {
            throw new AssertionError("未换人");
        }

        game.playOneTurn();

        if (game.view().round() != 2
                || p.dust != 5
                || p.purchases != 0
                || game.players.get(1).dust != 2) {
            throw new AssertionError("轮次刷新");
        }
    }

    //====================完整对局测试====================

    public static void main(String[] args) {
        chain();

        //双方普通攻击、特效目标、裁判、轮回组合和终局
        var game = replay(
                2,
                0, 8, 23, 0, 0,
                0, 29, 29, 0, 0, 0,
                0, 24, 37, 0, 0,
                0, 8, 20, 1, 1, 1, 0,
                0, 11, 29, 0, 0,
                0, 26, 29, 0, 0,
                0, 5, 16, 0, 1
        );

        List<Integer> hits = new ArrayList<>();
        List<Integer> damage = new ArrayList<>();

        game.onEvent(e -> {
            if (e.name().equals("命中")) {
                hits.add(e.view().current());
            }

            if (e.name().equals("裁判")) {
                damage.add((int)e.data().get(1));
            }

            if (game.finished()) {
                throw new AssertionError("行动中提前终局");
            }
        });

        if (!game.run().equals(List.of(0))
                || !hits.equals(List.of(0, 0, 0, 1, 0, 0))
                || !damage.equals(List.of(6, 8))
                || game.players.get(0).shield != 4
                || game.view().turn() != 7
                || game.view().players().get(0).hp() != 19) {
            throw new AssertionError("双人攻击或终局错误");
        }

        //三人局覆盖窥视、逆位揭示、追加、洗牌、回复、献祭和淘汰
        var three = replay(
                3,
                2, 2, 0, 0, 0,
                0, 41, 42, 2, 1, 1, 0,
                1, 0, 6, 16, 2, 1, 1, 0,
                0, 5, 17, 1, 1, 1, 0,
                4, 0, 13, 17, 0, 1, 1, 0,
                3, 0, 14, 21, 1, 1, 1, 0,
                0, 11, 23, 0, 1, 1, 0, 3,
                0, 4, 22, 0, 1, 1, 0, 3,
                0, 1, 12, 0, 0,
                0, 17, 23, 0, 1, 1, 0
        );

        //测试预置一次免费窥视，保留初始星尘用于第二轮洗牌
        three.players.get(0).peeks = 1;

        three.playOneTurn();

        if (three.players.get(0).memory.value(3) != 16
                || three.players.get(1).memory.value(3) != 0
                || !three.view().uncertain().contains(3)) {
            throw new AssertionError("窥视泄露");
        }

        if (!three.run().equals(List.of(2))
                || three.view().turn() != 10) {
            throw new AssertionError("三人局");
        }

        //逆位死神允许同时失血出局
        var dead = replay(
                2,
                0, 6, 16, 2, 0, 1
        );

        for (var p : dead.players) {
            p.hp = 2;
        }

        if (!dead.run().isEmpty()) {
            throw new AssertionError("全灭");
        }

        System.out.println("命运对决通过");
    }
}