package witch.modes.fatebattle;

import java.util.List;

import witch.modes.common.State.Card;

//公开快照不含真实牌序和私有窥视
public record FateView(
        int round,
        int turn,
        int current,
        boolean extra,
        int chain,
        int remaining,
        List<Integer> order,
        List<Integer> pending,
        List<Status> players,
        List<Card> opened,
        List<Integer> uncertain,
        List<Effect.Cast> effects
) {}