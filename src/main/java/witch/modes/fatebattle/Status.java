package witch.modes.fatebattle;

import java.util.List;

//公开角色资源，牌位中的零代表空位
public record Status(
        int hp,
        int shield,
        int dust,
        int peeks,
        int bonus,
        int extra,
        int purchases,
        List<Integer> slots
) {}