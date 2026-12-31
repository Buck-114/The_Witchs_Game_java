package witch.modes.tarotrace;

import java.util.List;
import witch.modes.common.State.Card;

//首张与启示均为空时表示当前没有对应的公开记录
public record RaceView(
        int round,
        int current,
        List<Integer> scores,
        int remaining,
        RaceConfig config,
        List<Integer> destiny,
        int fatigue,
        int limit,
        int rest,
        int cycle,
        Card first,
        boolean firstExplored,
        Card revelation
) {}