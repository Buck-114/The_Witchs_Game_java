package witch.modes.classic;

import java.util.List;

import witch.modes.common.*;

import static witch.modes.classic.ClassicGame.Mode.*;

//====================经典配对回归====================

public final class ClassicCheck {
    //使用固定的玩家选牌和魔女来源记录
    public static void main(String[] args) {
        var pos = List.of(
                1, 2, 1, 5, 2, 6, 3, 4
        ).iterator();

        var src = List.of(
                3, 2, 2, 5, 6
        ).iterator();

        var game = new ClassicGame(
                3,
                FULL,
                new Rng(114),
                (m, o, f) -> pos.next(),
                (m, t, o, f) -> src.next()
        );

        if (
                game.playOneTurn()
                || game.memory().partner(1) != 2
        ) {
            throw new AssertionError("关联");
        }

        if (
                game.run() != 4
                || !game.memory().active().isEmpty()
        ) {
            throw new AssertionError("完全配对");
        }

        //两局按分支使用不同牌序
        var a = List.of(1, 3).iterator();
        var b = List.of(1, 3, 1, 2).iterator();

        var sa = List.of(1, 3, 1, 2).iterator();
        var sb = List.of(1, 3).iterator();

        var result = ClassicGame.duel(
                2,
                SINGLE,
                new Rng(114),

                new ClassicGame.Side(
                        (m, o, f) -> a.next(),
                        (m, t, o, f) -> sa.next()
                ),

                new ClassicGame.Side(
                        (m, o, f) -> b.next(),
                        (m, t, o, f) -> sb.next()
                )
        );

        if (
                result.first() != 1
                || result.second() != 2
                || result.winner() != 0
        ) {
            throw new AssertionError("换位");
        }

        System.out.println("经典配对通过");
    }
}