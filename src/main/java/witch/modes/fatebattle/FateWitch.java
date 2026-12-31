package witch.modes.fatebattle;

import java.util.List;

import witch.modes.common.*;

import static witch.modes.fatebattle.FateConfig.*;

//====================命运对决魔女====================

final class FateWitch {
    final State board;
    final Rng effect;

    private final Rng swap;
    private final Rng reveal;
    private final Rng shuffle;

    //实际牌值和公开关联共用位置编号
    FateWitch(Rng root) {
        board = new State(PAIRS, root.fork("deck"));

        swap = root.fork("swap");
        reveal = root.fork("reveal");
        shuffle = root.fork("shuffle");
        effect = root.fork("effect");
    }

    //私有观察不改变公共记忆
    void peek(FatePlayer player, int pos) {
        State.Card card = new State.Card(
                pos,
                board.value(pos)
        );

        player.memory.observe(card);

        player.input.peek(card);
    }

    //未来逆位从公共不确定位置抽取
    int revealPosition() {
        return reveal.choice(board.uncertain());
    }

    //只在失配时消耗交换随机数
    void finish(int a, int b, boolean matched) {
        board.finish(a, b, matched, true);

        if (!matched && swap.random() < SWAP_RATE) {
            board.swap(a, b);
        }
    }

    //洗牌后重新分发独立的记忆副本
    void shuffle(List<FatePlayer> players) {
        State blank = board.shuffle(shuffle);

        for (FatePlayer player : players) {
            player.memory = new State(blank);
        }
    }
}