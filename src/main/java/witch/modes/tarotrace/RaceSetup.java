package witch.modes.tarotrace;

import witch.modes.common.Setup;

//====================竞速准备选项====================

public final class RaceSetup extends Setup {
    private boolean customGoal, customLimit, customDestiny;

    public RaceSetup(boolean online) {
        super(online);
        refresh();
    }

    //联机仍然只传牌数，双方由牌数取得相同默认参数
    protected void options() {
        number("n", "卡牌对数", RaceConfig.SIZES, RaceConfig.DEFAULT_N, " 对");
        if (!online) {
            int n = (int)values.get("n");
            var c = RaceConfig.preset(n);
            number("g", "目标分数 g", range(1, n), c.goal(), " 分");
            number("s", "命运牌数 s", range(0, n),
                    RaceConfig.defaultDestiny((int)values.get("g")), " 对");
            number("M", "魔女初始上限 M", range(0, 22), c.initial(), "");
        }
        observation();
    }

    //手动调回本档默认值后，恢复对应项的自动联动
    protected void changed(String key, Object old) {
        if (online || old.equals(values.get(key))) return;
        int n = (int)values.get("n");
        var c = RaceConfig.preset(n);
        switch (key) {
            case "g" -> customGoal = !values.get("g").equals(c.goal());
            case "M" -> customLimit = !values.get("M").equals(c.initial());
            case "n" -> {
                values.put("g", customGoal ? Math.min((int)values.get("g"), n) : c.goal());
                if (!customLimit) values.put("M", c.initial());
            }
        }
        int s = RaceConfig.defaultDestiny((int)values.get("g"));
        if (key.equals("s")) customDestiny = !values.get("s").equals(s);
        values.put("s", customDestiny ? Math.min((int)values.get("s"), n) : s);
    }
}