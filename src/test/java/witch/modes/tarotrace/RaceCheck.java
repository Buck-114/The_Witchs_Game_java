package witch.modes.tarotrace;

import java.util.List;

import witch.modes.common.*;

//====================塔罗竞速回归====================

public final class RaceCheck {
    //固定失配、启示、休息、命运牌和清桌记录
    public static void main(String[] args) {
        var pos = List.of(
                1, 2,
                1, 2,
                1, 2,
                1, 2,
                1, 2,
                1, 2,
                1, 2,
                3, 6,
                4, 7,
                1, 5,
                2, 8
        ).iterator();

        RacePlayer input = (v, m, o) -> {
            if (
                    v.round() == 4
                    && v.first() == null
                    && m.partner(1) != 2
            ) {
                throw new AssertionError("关联");
            }

            if (
                    v.round() == 5
                    && m.partner(1) != 1
            ) {
                throw new AssertionError("休息中换牌");
            }

            return pos.next();
        };

        var game = new RaceGame(
                new RaceConfig(4, 4, -1, 1, 2, 2),
                new Rng(114),
                input,
                input
        );

        game.playOneTurn();

        if (game.view().fatigue() != 0) {
            throw new AssertionError("探索");
        }

        game.playOneTurn();

        if (!new State.Card(3, 4).equals(game.view().revelation())) {
            throw new AssertionError("启示");
        }

        //检查临时疲倦完整持续时间
        for (int rest = 4; rest >= 0; rest--) {
            game.playOneTurn();

            if (game.view().rest() != rest) {
                throw new AssertionError("疲倦时长");
            }
        }

        if (
                game.run() != 1
                || game.view().round() != 11
                || game.view().limit() != 0
                || !game.view().scores().equals(List.of(2, 3))
        ) {
            throw new AssertionError("清桌");
        }

        //检查达到目标分后的提前终局
        var end = List.of(1, 4).iterator();

        RacePlayer player = (v, m, o) -> end.next();

        var early = new RaceGame(
                new RaceConfig(2, 1, 0, 0, 2, 0),
                new Rng(114),
                player,
                player
        );

        if (
                early.run() != 0
                || early.view().current() != 0
                || early.view().remaining() != 1
                || early.view().revelation() != null
        ) {
            throw new AssertionError("提前获胜");
        }

        System.out.println("塔罗竞速通过");
    }
}