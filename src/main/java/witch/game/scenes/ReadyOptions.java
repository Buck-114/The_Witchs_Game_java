package witch.game.scenes;

import java.util.List;
import java.util.function.Function;
import witch.modes.common.Setup;
import witch.modes.classic.ClassicSetup;
import witch.modes.tarotrace.RaceSetup;
import witch.modes.fatebattle.FateSetup;

//====================玩法注册表====================

public enum ReadyOptions {
    PLAYER(
            "tarot_player",
            "塔罗配对 · 玩家",
            null,
            online -> new ClassicSetup(ClassicSetup.Role.PLAYER, online)
    ),

    WITCH(
            "tarot_witch",
            "塔罗配对 · 魔女",
            null,
            online -> new ClassicSetup(ClassicSetup.Role.WITCH, online)
    ),

    DUEL(
            "tarot_duel",
            "塔罗配对 · 双人",
            "duel",
            online -> new ClassicSetup(ClassicSetup.Role.DUEL, online)
    ),

    RACE(
            "tarot_race",
            "塔罗竞速",
            "race",
            RaceSetup::new
    ),

    FATE(
            "fate_battle",
            "命运对决",
            "fate",
            FateSetup::new
    );

    public static final List<ReadyOptions> ONLINE = List.of(DUEL, RACE, FATE);

    public final String id;
    public final String title;
    public final String lobbyKey;

    private final Function<Boolean, Setup> factory;

    //保存配置标识和大厅入口
    ReadyOptions(String id, String title, String lobbyKey,
                 Function<Boolean, Setup> factory) {
        this.id = id;
        this.title = title;
        this.lobbyKey = lobbyKey;
        this.factory = factory;
    }

    //联机双人模式使用大厅标题
    public String title(boolean online) {
        return online && this == DUEL ? "双人对战" : title;
    }

    //每次创建独立的配置
    public Setup create(boolean online) {
        if (online && lobbyKey == null) {
            throw new IllegalArgumentException("仅支持本地对局");
        }
        return factory.apply(online);
    }
}