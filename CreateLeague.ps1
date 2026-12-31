$ErrorActionPreference = "Stop"

$project = $PSScriptRoot

if ([string]::IsNullOrWhiteSpace($project)) {
    $project = (Get-Location).Path
}

$original = Join-Path $project "src\main\java\witch\modes"
$root = Join-Path (Split-Path $project -Parent) "FateLeague"
$common = Join-Path $root "src\witch\modes\common"
$fate = Join-Path $root "src\witch\modes\fatebattle"
$bots = Join-Path $root "bots"

$utf8 = New-Object System.Text.UTF8Encoding($false)

function Write-LeagueFile {
    param(
        [string]$Path,
        [string]$Text
    )

    [System.IO.File]::WriteAllText($Path, $Text, $utf8)
}

function Read-LeagueFile {
    param([string]$Path)

    return [System.IO.File]::ReadAllText($Path)
}

if (!(Test-Path (Join-Path $original "fatebattle\FateGame.java"))) {
    throw "未找到原游戏的 FateGame.java，请将脚本放在 The_Witchs_Game_java 根目录。"
}

$dirs = @(
    $root,
    $common,
    $fate,
    $bots,
    (Join-Path $root "reports")
)

foreach ($dir in $dirs) {
    [System.IO.Directory]::CreateDirectory($dir) | Out-Null
}

# 已有决策器先备份，避免覆盖后续手动优化的代码
if (Test-Path (Join-Path $bots "Jade.java")) {
    $stamp = Get-Date -Format "yyyyMMdd-HHmmss-fff"
    $backup = Join-Path $root "backup\$stamp"

    [System.IO.Directory]::CreateDirectory($backup) | Out-Null

    Copy-Item (Join-Path $bots "*.java") $backup

    Write-Host "已有决策器备份至 $backup"
}

Write-Host "复制游戏引擎..."

$commonFiles = @(
    "Blake2s.java",
    "Rng.java",
    "State.java"
)

$fateFiles = @(
    "Combos.java",
    "Effect.java",
    "FateConfig.java",
    "FateGame.java",
    "FatePlayer.java",
    "FateView.java",
    "FateWitch.java",
    "Status.java"
)

foreach ($file in $commonFiles) {
    $from = Join-Path $original "common\$file"
    Write-LeagueFile (Join-Path $common $file) (Read-LeagueFile $from)
}

foreach ($file in $fateFiles) {
    $from = Join-Path $original "fatebattle\$file"
    Write-LeagueFile (Join-Path $fate $file) (Read-LeagueFile $from)
}

#====================试行规则====================

Write-Host "写入试行规则..."

$configPath = Join-Path $fate "FateConfig.java"

Write-LeagueFile $configPath @'
package witch.modes.fatebattle;

import java.util.List;

//====================命运对决参数====================

public final class FateConfig {

    public static final int PAIRS = 22;
    public static final int MAX_HP = 20;
    public static final int MAX_SHIELD = 4;

    public static final int INITIAL_DUST = 1;
    public static final int MAX_DUST = 6;
    public static final int ROUND_DUST = 1;

    public static final int MAX_CHAIN = 3;
    public static final int CHAIN_START = 4;

    public static final double SWAP_RATE = 0.5;

    public static final int PEEK_COST = 1;
    public static final int HEAL_COST = 2;
    public static final int HEAL_AMOUNT = 2;
    public static final int SHUFFLE_COST = 2;

    public static final int ATTACK = 1;
    public static final int JUDGMENT = 2;
    public static final int PERFECT_BONUS = 1;
    public static final int SACRIFICE_DAMAGE = 2;
    public static final int SHIELD_REFUND = 2;

    public static final List<String> SLOTS =
        List.of("过去", "现在", "未来");

    public static final List<Integer> UPRIGHT =
        List.of(2, 1, 1);

    public static final List<Integer> REVERSED =
        List.of(4, 2, 2);

    public static final List<Integer> LIFE_COST =
        List.of(1, 2, 0);

    public static int home(int value) {
        return value <= 7 ? 0 : value <= 15 ? 1 : 2;
    }
}
'@

#====================修改对局循环====================

$gamePath = Join-Path $fate "FateGame.java"
$gameText = Read-LeagueFile $gamePath

$damagePattern = 'int\s+damage\s*=\s*JUDGMENT\s*\+\s*count\s*\+[^;]*Combos\.resolve\(p,\s*enemies\)\s*;'

if ($gameText -notmatch $damagePattern) {
    throw "FateGame.java 的裁判计算结构与当前版本不一致。"
}

$gameText = [regex]::Replace(
    $gameText,
    $damagePattern,
    'int damage = JUDGMENT + count + (count == 3 ? PERFECT_BONUS : 0) + Combos.resolve(p, enemies);'
)

if (!$gameText.Contains("opened.clear();")) {
    throw "未找到行动结束位置。"
}

if ($gameText -notmatch 'chain\s*>=\s*(MAX_CHAIN|3)\s*&&\s*p\.extra') {

    $gameText = $gameText.Replace(
        "opened.clear();",
@'
if (chain >= MAX_CHAIN && p.extra > 0) {
                p.gainDust(1);
                p.extra = 0;
            }

            opened.clear();
'@
    )
}

Write-LeagueFile $gamePath $gameText

$playerPath = Join-Path $fate "FatePlayer.java"
$playerText = Read-LeagueFile $playerPath

$skillPattern = '\breturn\s+ask\s*\(\s*"技能"\s*,\s*(\w+)\s*,\s*(\w+)\s*\)\s*;'

if ([regex]::Matches($playerText, $skillPattern).Count -eq 1) {

    $newSkill = 'var leagueSkills = new java.util.ArrayList<>($1);
        if ($2.chain() + extra >= FateConfig.MAX_CHAIN) {
            leagueSkills.remove("追加");
        }
        return ask("技能", leagueSkills, $2);'

    $playerText = [regex]::Replace(
        $playerText,
        $skillPattern,
        $newSkill
    )

    Write-Host "三连限制接入成功"

} else {

    Write-Host "当前 FatePlayer.java 的相关代码如下"

    $playerText -split "`n" |
        Select-String -Pattern 'skill|追加|技能|purchases' -Context 3,3

    throw "技能选择接口存在版本差异"
}

Write-LeagueFile $playerPath $playerText

#====================22张塔罗====================

$effectPath = Join-Path $fate "Effect.java"
$effectText = Read-LeagueFile $effectPath

$cardTable = @'
private static final List<Card> CARDS = of(
        new Card("愚者",
            of(EXTRA.n(1)),
            of(PAY.n(1), EXTRA.n(2))),

        new Card("魔术师",
            of(DUST.n(2)),
            of(PAY.n(1), DUST.n(3))),

        new Card("女祭司",
            of(PEEK.n(2)),
            of(ENEMY_DUST.n(1), PEEK.n(3))),

        new Card("皇后",
            of(HEAL.n(2)),
            of(ENEMY_HEAL.n(1), HEAL.n(4))),

        new Card("皇帝",
            of(SHIELD.n(2)),
            of(PAY.n(1), SHIELD.n(4))),

        new Card("教皇",
            of(HEAL.n(1), DUST.n(1)),
            of(ENEMY_DUST.n(1), HEAL.n(2), DUST.n(2))),

        new Card("恋人",
            of(HEAL.n(1), SHIELD.n(1)),
            of(ENEMY_SHIELD.n(1), HEAL.n(2), SHIELD.n(2))),

        new Card("战车",
            of(HIT.n(2)),
            of(PAY.n(2), HIT.n(4))),

        new Card("力量",
            of(BONUS.n(1)),
            of(PAY.n(2), BONUS.n(2))),

        new Card("隐者",
            of(PEEK.n(1), SHIELD.n(1)),
            of(PAY.n(1), PEEK.n(2), SHIELD.n(2))),

        new Card("命运之轮",
            of(),
            of()),

        new Card("正义",
            of(BREAK.n(2), HIT.n(1)),
            of(PAY.n(1), BREAK.n(4), HIT.n(2))),

        new Card("倒吊人",
            of(PEEK.n(1), DUST.n(1)),
            of(PAY.n(1), EXTRA.n(1), DUST.n(1))),

        new Card("死神",
            of(ENEMY_LOSS.n(1)),
            of(ALL_LOSS.n(2))),

        new Card("节制",
            of(HEAL.n(1), PEEK.n(1)),
            of(ENEMY_HEAL.n(1), HEAL.n(3), PEEK.n(2))),

        new Card("恶魔",
            of(DRAIN.n(1), DUST.n(1)),
            of(PAY.n(2), DRAIN.n(2), BONUS.n(1))),

        new Card("塔",
            of(ENEMY_BREAK.n(2)),
            of(ALL_BREAK.n(4), AREA.n(1))),

        new Card("星星",
            of(DUST.n(1), SHIELD.n(1)),
            of(ENEMY_DUST.n(1), DUST.n(2), SHIELD.n(2))),

        new Card("月亮",
            of(PEEK.n(1), DUST.n(1)),
            of(SHUFFLE.n(1), PEEK.n(3))),

        new Card("太阳",
            of(AREA.n(1)),
            of(PAY.n(2), AREA.n(2))),

        new Card("审判",
            of(BONUS.n(1), SHIELD.n(1)),
            of(ENEMY_SHIELD.n(1), BONUS.n(2))),

        new Card("世界",
            of(),
            of())
    );
'@

$tablePattern = '(?s)private\s+static\s+final\s+List<Card>\s+CARDS\s*=\s*of\(.*?\)\s*;'

if ($effectText -notmatch $tablePattern) {
    throw "未找到原有塔罗效果表。"
}

$effectText = [regex]::Replace(
    $effectText,
    $tablePattern,
    $cardTable
)

Write-LeagueFile $effectPath $effectText

#====================公共导入====================

$header = @'
package witch.modes.fatebattle;

import java.util.*;
import witch.modes.common.State;
import static witch.modes.fatebattle.FateConfig.home;

'@

#====================翡翠====================

Write-Host "写入翡翠..."

$jade = @'
public class Jade implements FatePlayer.Input {

    public static final String name = "翡翠";

    public String name() {
        return name;
    }

    private int slot, target;

    private double worth(int x, Status me) {
        return 10 + (me.slots().get(home(x)) == 0 ? 8 : 0)
            + switch (x) {
                case 3,19,21,10,18,5,2 -> 6;
                case 6,7,20,22,15 -> 4;
                case 4 -> me.hp() <= 17 ? 5 : 0;
                case 1,13 -> 2;
                default -> 0;
            };
    }

    private int pick(List<?> o, Object item) {
        return Math.max(0, o.indexOf(item));
    }

    public int choose(String action, List<?> o, FateView v, State m) {

        Status me = v.players().get(v.current());

        int hp = me.hp();
        int dust = me.dust();

        boolean full = !me.slots().contains(0);

        double best = -1;
        int selected = 0;

        switch (action) {

            case "技能", "窥视", "翻牌" -> {

                int[] d = new int[23];
                int[] p = new int[23];

                for (int i : m.active()) {
                    int r = m.partner(i);

                    if (r == i) d[m.value(i)]++;
                    else if (r > 0) p[m.value(i)]++;
                }

                double pair = 0;

                for (int x = 1; x <= 22; x++) {
                    if (d[x] == 2) {
                        pair = Math.max(pair, worth(x, me));
                    }
                }

                int peek = 0;
                double info = -1;

                for (int i : m.uncertain()) {

                    int r = m.partner(i);
                    double s = 1;

                    if (r > 0) {
                        s = 0;

                        for (int x : new int[]{m.value(i), m.value(r)}) {
                            s += worth(x, me)
                                * (d[x] > 0 ? 4 : p[x] == 2 ? 1 : 0);
                        }
                    }

                    if (s > info || s == info && r == 0) {
                        info = s;
                        peek = i;
                    }
                }

                if (action.equals("窥视")) {
                    return pick(o, peek);
                }

                if (action.equals("技能")) {

                    int left = v.remaining();
                    int known = 2 * left - m.unused().size();
                    int empty = Collections.frequency(me.slots(), 0);

                    int threats = 0;
                    int rich = 0;

                    for (Status t : v.players()) {
                        if (t != me && t.hp() > 0) {
                            if (Collections.frequency(t.slots(), 0) == 1) {
                                threats++;
                            }

                            rich += t.peeks() + t.dust();
                        }
                    }

                    boolean blind = pair == 0 && info <= 1;

                    boolean canBuy = o.contains("追加")
                        && me.extra() == 0
                        && me.purchases() == 0;

                    if (pair == 0 && me.peeks() > 0 && peek > 0) {
                        return pick(o, "窥视");
                    }

                    if (pair == 0 && info > 1 && o.contains("窥视")) {
                        return pick(o, "窥视");
                    }

                    //低血且对手即将完成牌阵时尝试洗牌
                    if (blind
                        && left >= 6
                        && known >= 6
                        && me.extra() == 0
                        && o.contains("洗牌")
                        && me.shield() <= 1
                        && empty > 1
                        && threats > 0
                        && hp <= 7
                        && rich >= 2
                        && known * 3 < 2 * left) {

                        return pick(o, "洗牌");
                    }

                    if (o.contains("回复")
                        && (hp <= 4
                        || hp <= 18 && (
                            left <= 2
                            || dust >= 5
                            || pair > 0 && (hp <= 10 || empty == 1)
                            || v.chain() >= 3 && hp <= 10 && empty > 1
                        ))) {

                        return pick(o, "回复");
                    }

                    if (pair > 0) {

                        if (canBuy && empty > 1 && pair < 18 && left > 1) {
                            return pick(o, "追加");
                        }

                        return pick(o, "翻牌");
                    }

                    if (known <= 5 && left > 15 && dust < 3) {
                        return pick(o, "翻牌");
                    }

                    if (canBuy && left >= 3
                        && (dust == 1 || empty == 1 && dust <= 2)
                        && known >= 3 && known * 3 < 2 * left) {
                        return pick(o, "追加");
                    }

                    if (peek > 0 && o.contains("窥视")
                        && (known >= 4 || dust >= 3
                        || me.extra() > 0 || left <= 6)) {
                        return pick(o, "窥视");
                    }

                    if (canBuy && known >= 3) {
                        return pick(o, "追加");
                    }

                    return pick(o, "翻牌");
                }

                boolean first = v.opened().isEmpty();
                List<Integer> pool = m.unused();

                for (int k = 0; k < o.size(); k++) {

                    int i = (int)o.get(k);
                    int r = m.partner(i);

                    List<Integer> vals = r == 0
                        ? pool
                        : r == i
                            ? List.of(m.value(i))
                            : List.of(m.value(i), m.value(r));

                    double score = 0;

                    for (int x : vals) {

                        if (first) {

                            double chance =
                                d[x] > (i == r ? 1 : 0) ? 1
                                : p[x] > (r > 0 && r != i ? 1 : 0) ? .5
                                : 1.0 / Math.max(
                                    1, pool.size() - (r == 0 ? 1 : 0)
                                );

                            score += chance * worth(x, me);

                        } else if (x == v.opened().getFirst().value()) {
                            score++;
                        }
                    }

                    score /= Math.max(1, vals.size());

                    if (r == 0) score += .001;

                    if (score > best) {
                        best = score;
                        selected = k;
                    }
                }

                return selected;
            }

            case "牌位" -> {

                int x = v.opened().getFirst().value();

                slot = home(x);

                if (o.contains(slot)) {
                    return pick(o, slot);
                }

                slot = o.contains(2) && me.extra() > 0
                    && v.chain() < 3 && o.size() > 1 ? 2
                    : o.contains(0) && me.shield() < 3 ? 0
                    : o.contains(2) ? 2
                    : (int)o.getFirst();

                return pick(o, slot);
            }

            case "逆位牌位" -> {

                if (v.remaining() == 0 && slot == 0) {
                    return pick(o, false);
                }

                boolean yes =
                    slot == 2
                        && (!full || v.remaining() >= 5 && hp > 6)
                        && v.remaining() > 1
                    || slot == 0 && hp >= 2 && me.shield() <= 2
                    || slot == 1 && full && hp >= 8;

                return pick(o, yes);
            }

            case "逆位特效" -> {

                int x = v.opened().getFirst().value();

                boolean yes = switch (x) {
                    case 2 -> v.remaining() > 0 && dust < 5 && hp >= 4;
                    case 3 -> v.remaining() > 1 && (!full || hp >= 9);
                    case 6 -> hp <= 18 || dust == 0;
                    case 7 -> hp <= 18 || me.shield() < 3;
                    case 18 -> me.shield() <= 2 || dust <= 1;

                    case 1,13 -> v.remaining() > 0 && hp >= 4
                        && (v.chain() < 3 || x == 13)
                        && (!full || me.shield() <= 2);

                    case 4 -> hp <= 18;
                    case 5 -> me.shield() <= 2 && v.remaining() > 0;

                    case 8 -> hp >= 8 || v.players().stream().anyMatch(
                        t -> t != me && t.hp() > 0
                            && t.hp() + t.shield() <= 4 + me.bonus()
                    );

                    case 9,16 -> hp >= 8 && full;

                    case 20 -> hp >= 7
                        && v.players().stream().filter(t -> t.hp() > 0).count() >= 3;

                    case 12 -> hp >= 5 || v.remaining() == 0 && hp > 2;

                    case 14 -> hp > 5 && v.players().stream().anyMatch(
                        t -> t != me && t.hp() > 0 && t.hp() <= 2
                    );

                    case 17 -> me.shield() <= 1;
                    case 19 -> v.remaining() >= 4 && (full || me.peeks() <= 2);
                    case 11,22 -> hp > 3;
                    default -> true;
                };

                return pick(o, yes);
            }

            case "目标" -> {

                for (int k = 0; k < o.size(); k++) {

                    Status t = v.players().get((int)o.get(k));

                    double s = t.hp()
                        + .35 * t.shield()
                        + .35 * t.dust()
                        - 2.5 * Collections.frequency(t.slots(), 0)
                        + (Collections.frequency(t.slots(), 0) == 1 ? 4 : 0);

                    int life = t.hp() + t.shield();
                    int val = v.opened().getFirst().value();

                    boolean single = (val == 8 || val == 12)
                        && v.effects().stream().noneMatch(c -> c.turn() == v.turn());

                    int hit = 1 + me.bonus();

                    if (single && val == 8) {
                        hit += slot == 1 ? 1 : 3;
                    }

                    if (single && val == 12) {
                        s += 2 * t.shield();
                        life -= Math.min(t.shield(), slot == 1 ? 2 : 4);
                        if (slot != 1) hit++;
                    }

                    if (life <= hit) s += 70;
                    else if (full && life <= 3 && hp >= 4) s += 43;
                    else if (v.remaining() > 2) {

                        s -= .52 * t.hp() + t.shield();
                        s += life <= 5 ? 11 : 0;

                        if (!v.pending().isEmpty()
                            && v.pending().getFirst().equals(o.get(k))) {
                            s += 3;
                        }
                    }

                    s += 32;

                    if (s > best) {
                        best = s;
                        selected = k;
                    }
                }

                target = (int)o.get(selected);

                return selected;
            }

            case "献祭" -> {

                Status t = v.players().get(target);

                int n = (int)o.getLast();

                int amount = hp > n && t.hp() + t.shield() <= 1 + 2 * n
                    ? (t.hp() + t.shield()) / 2
                    : v.players().stream().filter(a -> a.hp() > 0).count() == 2
                        && hp > 5 ? n : 0;

                return pick(o, amount);
            }

            case "世界" -> {

                for (int k = 0; k < o.size(); k++) {

                    Effect e = (Effect)o.get(k);

                    double s = 10 - e.cost() * 2 + (e.upright() ? 1 : 0)
                        + switch (e.value()) {
                            case 4,6,7,15 -> hp < 18 ? 7 : 2;
                            case 5,10,18 -> me.shield() <= 1 ? 5 : 2;
                            case 9,21 -> full ? 6 : 3;
                            case 14 -> e.upright() ? 4 : -12;
                            case 3,19,2 -> v.remaining() >= 3 ? 4 : 0;
                            case 8,12,20 -> 4;
                            default -> 1;
                        };

                    if (s > best) {
                        best = s;
                        selected = k;
                    }
                }

                return selected;
            }
        }

        return 0;
    }
}
'@

Write-LeagueFile (Join-Path $bots "Jade.java") ($header + "`n" + $jade)

#====================鸢尾====================

Write-Host "写入鸢尾..."

$iris = @'
public class Iris implements FatePlayer.Input {

    public static final String name = "鸢尾";

    public String name() {
        return name;
    }

    private int target, slot;

    private int pick(List<?> o, Object x) {
        return Math.max(0, o.indexOf(x));
    }

    private double worth(int x, Status s) {

        int h = home(x);
        int spaces = Collections.frequency(s.slots(), 0);

        boolean up = s.slots().get(h) == 0;

        double utility = switch (x) {
            case 2,3,6,13,18,19 -> spaces > 1 ? 4 : 2;
            case 1 -> spaces == 3 ? 3 : 1;
            case 4,7,15 -> s.hp() < 18 ? 3 : 1;
            case 5,10,21 -> s.shield() < 2 ? 2 : 1;
            case 22 -> 3;
            case 8,12,14,20 -> 2;
            default -> 1;
        };

        if (up && h == 0 && s.shield() < 2) utility++;

        if (!up && s.slots().get(0) == 0
            && s.shield() < 1 && s.hp() > 1) {
            utility += 1.3;
        }

        return 14 + (up ? (spaces == 1 ? 5 : 6) : 0) + utility;
    }

    private double copy(Effect e, Status s, int spaces) {

        boolean up = e.upright();

        int missing = 20 - s.hp();
        int shield = 4 - s.shield();
        int dust = 6 - s.dust();

        double raw = switch (e.value()) {
            case 1 -> spaces == 0 ? .4 : 1.6;
            case 2 -> Math.min(up ? 2 : 3, dust) * 1.45;
            case 3 -> up ? 2 : 2.3;
            case 4 -> Math.min(up ? 2 : 4, missing) - (up ? 0 : .6);
            case 5 -> Math.min(up ? 2 : 4, shield) * .85;

            case 6 -> Math.min(up ? 1 : 2, missing)
                + Math.min(up ? 1 : 2, dust) * 1.2;

            case 7 -> Math.min(up ? 1 : 2, missing)
                + .8 * Math.min(up ? 1 : 2, shield);

            case 8 -> up ? 1.5 : 3;
            case 9 -> (up ? 1 : 2) * (spaces == 0 ? 2 : .8);
            case 10 -> up ? 1.8 : 3.6;
            case 12 -> up ? 1.6 : 2.7;
            case 13,18,19 -> !up && e.value() == 19 ? 0 : 2.5;
            case 14 -> up ? 1.9 : -4;
            case 15 -> Math.min(up ? 1 : 3, missing) + (up ? 1 : 1.5);
            case 16 -> up ? 2 : 1.6;
            case 17 -> up ? 1.4 : 1.8 - s.shield();
            case 20 -> up ? 2 : 4;
            case 21 -> spaces == 0 ? 2.2 : 1.4;
            default -> 0;
        };

        return raw - e.cost() * 1.2;
    }

    public int choose(String a, List<?> o, FateView v, State m) {

        Status s = v.players().get(v.current());

        int hp = s.hp();
        int empty = Collections.frequency(s.slots(), 0);

        int x = v.opened().isEmpty()
            ? 0 : v.opened().getFirst().value();

        if (a.equals("技能") || a.equals("翻牌") || a.equals("窥视")) {

            List<Integer> cells = m.active();
            List<Integer> pool = m.unused();

            double[][] prob = new double[45][23];
            int[] counts = new int[23];

            for (int k : pool) counts[k]++;

            for (int i : cells) {

                int j = m.partner(i);

                if (j == 0) {
                    for (int k : pool) {
                        prob[i][k] += 1.0 / pool.size();
                    }
                } else {
                    prob[i][m.value(i)] += .5;
                    prob[i][m.value(j)] += .5;
                }
            }

            double best = -1, scan = -1;
            int first = 0, peek = 0;

            boolean certain = false, link = false;

            for (int i : cells) {

                double score = 0, info = 0;
                boolean useful = false;

                for (int k = 1; k <= 22; k++) {

                    if (prob[i][k] <= 0) continue;

                    double q = 0;

                    for (int j : cells) {

                        if (j == i || j == m.partner(i)) continue;

                        double b = prob[j][k];

                        if (m.partner(i) == 0 && m.partner(j) == 0) {
                            b = (counts[k] - 1.0) / (pool.size() - 1);
                        }

                        q = Math.max(q, b);
                    }

                    score += prob[i][k] * q * worth(k, s);

                    if (m.partner(i) == i && q == 1) {
                        certain = true;
                    }

                    if (m.partner(i) > 0 && m.partner(i) != i) {

                        info += q * worth(k, s);

                        if (q >= .5) {
                            link = true;
                            useful = true;
                            info += q == 1 ? 120 : 40;
                        }

                    } else if (m.partner(i) == 0) {
                        info += prob[i][k] * q * worth(k, s);
                    }
                }

                if (m.partner(i) == 0) score += .01;

                if (m.partner(i) > 0
                    && m.partner(i) != i && !useful) {
                    info = 0;
                }

                if (m.partner(i) == i && score < 14) {
                    score -= .01;
                }

                if (score > best) {
                    best = score;
                    first = i;
                }

                if (m.partner(i) != i && info > scan) {
                    scan = info;
                    peek = i;
                }
            }

            if (a.equals("技能")) {

                boolean canPeek = peek > 0 && o.contains("窥视");
                boolean canBuy = s.extra() == 0 && o.contains("追加");
                boolean heal = o.contains("回复") && hp <= 18;

                if (!certain && canPeek && s.peeks() > 0) {
                    return pick(o, "窥视");
                }

                if (certain) {

                    int k = m.value(first);

                    if (canBuy && empty > 1
                        && s.slots().get(home(k)) != 0
                        && k != 1 && k != 13) {
                        return pick(o, "追加");
                    }

                    if (heal && (
                        v.remaining() <= 3
                        || hp < 6
                        || s.dust() >= 5
                        || empty == 1 && hp <= 17
                        || k == 2 && s.dust() >= 4
                        || k == 18 && s.slots().get(2) != 0 && hp <= 13
                    )) {
                        return pick(o, "回复");
                    }

                } else {

                    if (canPeek && link && (
                        scan >= 100 || s.dust() >= 2
                        || s.extra() > 0 || !canBuy || empty == 1
                    )) {
                        return pick(o, "窥视");
                    }

                    if (heal && hp <= 2 && empty > 1 && v.remaining() > 3) {
                        return pick(o, "回复");
                    }

                    if (canBuy && s.dust() == 1
                        && (v.turn() >= 4 || empty != 3 || best > 2)) {
                        return pick(o, "追加");
                    }

                    if (canPeek && (
                        s.dust() > 1 || s.extra() > 0
                        || !canBuy || v.remaining() < 9
                    )) {
                        return pick(o, "窥视");
                    }

                    if (canBuy && v.turn() >= 4) {
                        return pick(o, "追加");
                    }
                }

                return pick(o, "翻牌");
            }

            if (a.equals("窥视")) return pick(o, peek);

            if (x == 0) return pick(o, first);

            int second = 0;
            double high = -1;

            for (Object z : o) {

                int i = (Integer)z;
                double q = prob[i][x] + (m.partner(i) == 0 ? .00001 : 0);

                if (q > high) {
                    high = q;
                    second = i;
                }
            }

            return pick(o, second);
        }

        if (a.equals("牌位")) {

            slot = o.contains(home(x)) ? home(x)
                : o.contains(0) && s.shield() < 3 ? 0
                : o.contains(2) ? 2
                : (Integer)o.getFirst();

            return pick(o, slot);
        }

        if (a.equals("逆位牌位")) {

            boolean use =
                slot == 2 && (
                    s.extra() > 0 && empty > 0
                    || v.remaining() > 4 && s.peeks() <= 1
                )
                || slot == 0 && s.shield() <= 2
                    && hp > 2 && v.remaining() > 0
                || slot == 1 && empty == 0
                    && hp > 9 && x != 8 && x != 12;

            return pick(o, use);
        }

        if (a.equals("逆位特效")) {

            boolean use = switch (x) {
                case 4 -> hp < 19;
                case 15 -> hp < 19 || empty > 0;
                case 5 -> s.shield() <= 2 && v.remaining() > 0;
                case 7 -> hp < 20 || s.shield() <= 2;
                case 9,20 -> empty == 0 && hp > 6;

                case 14 -> hp > 8 && v.players().stream().anyMatch(
                    t -> t.hp() > 0 && t.hp() <= 5
                );

                case 17 -> s.shield() < 3;
                case 18 -> s.dust() <= 4 || s.shield() < 2;

                case 19 -> s.peeks() <= 1 && v.remaining() > 3
                    && m.active().stream().noneMatch(j -> j == m.partner(j));

                case 1,13 -> empty > 0 && hp > 1
                    && v.chain() < 3 && s.extra() == 0;

                case 8 -> hp > 13 || v.players().stream().anyMatch(
                    t -> t != s && t.hp() > 0 && t.hp() + t.shield() <= 4
                );

                case 16 -> hp > 14 && empty == 0;

                case 11,22 -> hp > 3
                    && (x != 22 || empty > 0 || hp > 5);

                default -> true;
            };

            return pick(o, use);
        }

        if (a.equals("世界")) {

            double high = -999;
            int ans = 0;

            for (int i = 0; i < o.size(); i++) {

                Effect e = (Effect)o.get(i);
                double score = copy(e, s, empty);

                if (score > high) {
                    high = score;
                    ans = i;
                }
            }

            return ans;
        }

        if (a.equals("目标")) {

            double high = -999;

            for (Object z : o) {

                int i = (Integer)z;
                Status t = v.players().get(i);

                double score = -.75 * t.hp()
                    - .8 * t.shield()
                    + .6 * t.dust()
                    - 1.6 * Collections.frequency(t.slots(), 0)
                    + (v.pending().contains(i) ? 1 : 0);

                if (v.pending().stream()
                    .filter(j -> v.players().get(j).hp() > 0)
                    .findFirst().orElse(-1) == i) {

                    score += 3 + (x == 16 ? 6 : 0);
                }

                if (x == 16 && t.dust() == 0) score -= 4;

                if (t.hp() + t.shield() <= 1 + s.bonus()) {
                    score += 100;
                }

                boolean reversed = empty == 0
                    && s.slots().stream().anyMatch(
                        c -> !s.slots().get(home(c)).equals(c)
                    );

                if (reversed && hp > 1
                    && t.hp() + t.shield() <= 3
                    && t.hp() + t.shield() > 1
                    && (v.pending().isEmpty() ? v.order() : v.pending())
                        .stream()
                        .filter(j -> v.players().get(j).hp() > 0)
                        .findFirst().orElse(-1) == i) {

                    score += 90;
                }

                if (reversed && hp >= 2 && t.hp() + t.shield() <= 3) {
                    score += 35;
                }

                if (v.remaining() <= 1) {
                    score = 25 - 3 * Math.abs(t.hp() - hp - 1)
                        - t.shield() + (t.hp() >= hp ? 6 : 0);
                }

                if (score > high) {
                    high = score;
                    target = i;
                }
            }

            return pick(o, target);
        }

        if (a.equals("献祭")) {

            Status t = v.players().get(target);

            int n = (t.hp() + t.shield() - s.bonus()) / 2;

            if (v.remaining() == 0) {

                int best = 0;
                double max = -100;

                for (Object z : o) {

                    int amount = (Integer)z;
                    double rank = 0;

                    for (Status q : v.players()) {

                        if (q == s || q.hp() <= 0) continue;

                        int other = q == t
                            ? q.hp() - Math.max(0, 1 + 2 * amount - q.shield())
                            : q.hp();

                        rank += Math.signum(hp - amount - other);
                    }

                    if (rank > max) {
                        best = amount;
                        max = rank;
                    }
                }

                return pick(o, best);
            }

            if (o.contains(n) && n > 0 && (
                hp + s.shield() > n + 4
                || v.pending().stream()
                    .filter(j -> v.players().get(j).hp() > 0)
                    .findFirst().orElse(-1) == target
                || v.players().stream().filter(p -> p.hp() > 0).count() == 2
            )) {
                return pick(o, n);
            }

            return pick(o, 0);
        }

        return 0;
    }
}
'@

Write-LeagueFile (Join-Path $bots "Iris.java") ($header + "`n" + $iris)

#====================琥珀====================

Write-Host "写入琥珀..."

$amber = @'
public class Amber implements FatePlayer.Input {

    public static final String name = "琥珀";

    public String name() {
        return name;
    }

    private int target, slot;

    private int lane(int p) {
        return (p * 31 + 13) % 47;
    }

    private int pick(List<?> o, Object x) {
        return Math.max(0, o.indexOf(x));
    }

    private double worth(int v, Status s) {

        double a = s.slots().get(home(v)) == 0 ? 6 : 0;

        return a + switch (v) {
            case 3,19 -> 7;
            case 21 -> 4;
            case 2,10,13,18,22 -> 5;
            case 1 -> 2;
            case 4,6,7,15 -> s.hp() < 18 ? 3 : 1;
            case 20 -> 3 + s.bonus();
            default -> 1;
        };
    }

    public int choose(String action, List<?> o, FateView view, State m) {

        var s = view.players().get(view.current());

        int v = view.opened().isEmpty()
            ? 0 : view.opened().getFirst().value();

        int hp = s.hp();
        int left = view.remaining();

        if (action.equals("技能")
            || action.equals("窥视")
            || action.equals("翻牌")) {

            int[] d = new int[23];
            int[] l = new int[23];
            int[] u = new int[23];

            var pool = m.unused();

            for (int x : pool) u[x]++;

            for (int p : m.active()) {

                int q = m.partner(p);

                if (q == p) d[m.value(p)]++;
                else if (q > 0) l[m.value(p)]++;
            }

            boolean sure = false;
            boolean near = false;
            boolean link = false;

            int seen = 0;
            int single = 0;

            for (int x = 1; x <= 22; x++) {

                sure |= d[x] == 2;
                near |= l[x] > 0 && d[x] > 0;
                link |= l[x] == 2;

                if (d[x] > 0 && u[x] > 0) single++;
                if (l[x] > 0 && u[x] > 0) seen++;
            }

            boolean blind = !sure && !near && !link;
            boolean room = !m.uncertain().isEmpty();

            if (action.equals("技能")) {

                if (sure
                    && Collections.frequency(s.slots(), 0) == 2
                    && s.extra() == 0
                    && s.purchases() == 0
                    && o.contains("追加")
                    && java.util.stream.IntStream.rangeClosed(1, 22)
                        .noneMatch(x -> d[x] == 2
                            && s.slots().get(home(x)) == 0)) {

                    return pick(o, "追加");
                }

                if (o.contains("回复") && hp <= 18 && (
                    left <= 2
                    || hp <= 14 && (sure || s.peeks() >= 2 || s.dust() >= 5)
                    || hp <= 6 && s.dust() >= 3
                    || hp <= 16 && sure && s.dust() >= 3
                )) {
                    return pick(o, "回复");
                }

                if (!sure && !near
                    && s.extra() == 0
                    && s.purchases() == 0
                    && o.contains("追加")
                    && s.peeks() == 0
                    && s.dust() == 1
                    && (blind && (view.round() > 1 || left <= 16)
                        || link && view.chain() == 1 && left > 10
                        && Collections.frequency(s.slots(), 0) < 3)) {

                    return pick(o, "追加");
                }

                if (!sure && room && o.contains("窥视")) {

                    if (near || link || s.peeks() > 0
                        || s.dust() >= 2 || left <= 14
                        || single + seen >= 7 || s.extra() > 0) {

                        return pick(o, "窥视");
                    }
                }

                if (!sure && o.contains("追加")
                    && s.extra() == 0 && s.purchases() == 0
                    && (left <= 12 || single >= 2)
                    && !link && !near) {

                    return pick(o, "追加");
                }

                return pick(o, "翻牌");
            }

            boolean peek = action.equals("窥视");

            int best = 0;
            double high = -1;

            for (int i = 0; i < o.size(); i++) {

                int p = (int)o.get(i);
                int q = m.partner(p);

                List<Integer> vals = q == 0
                    ? pool
                    : q == p
                        ? List.of(m.value(p))
                        : List.of(m.value(p), m.value(q));

                double score = 0;

                for (int x : vals) {

                    if (v > 0) {
                        score += x == v ? 1 : 0;
                        continue;
                    }

                    double prob =
                        d[x] > (q == p ? 1 : 0) ? 1
                        : l[x] > (q > 0 && q != p ? 1 : 0) ? .5
                        : 1.0 / Math.max(
                            1, pool.size() - (q == 0 ? 1 : 0)
                        );

                    score += prob * (1 + worth(x, s) * .027);
                }

                score /= vals.size();

                if (v == 0) {

                    if (peek) {

                        if (q == p) score = -2;
                        else if (q == 0) score += .06;
                        else {

                            int x = m.value(p);
                            int y = m.value(q);

                            score += 3 * (d[x] + d[y])
                                + .8 * ((l[x] == 2 ? 1 : 0)
                                + (l[y] == 2 ? 1 : 0));

                            if (!near && !link) score *= .3;
                        }

                    } else if (q == 0) score += .001;
                    else if (q != p) score += .0005;
                }

                if (q == 0) score += .000001 * lane(p);

                if (score > high) {
                    high = score;
                    best = i;
                }
            }

            return best;
        }

        switch (action) {

            case "牌位":
                slot = o.contains(home(v)) ? home(v)
                    : o.contains(2) ? 2
                    : o.contains(0) ? 0 : 1;

                return pick(o, slot);

            case "逆位牌位":
                return pick(o,
                    slot == 2
                        && (v != 15 && v != 3
                            || s.extra() > 0 && s.slots().contains(0))
                        && (left > 6 || s.peeks() == 0
                            || s.slots().contains(0) && s.extra() > 0)
                    || slot == 0 && hp > 1 && s.shield() < 3 && left > 0
                    || slot == 1 && hp > 10
                        && !s.slots().contains(0)
                        && left > 1 && v != 8 && v != 12
                );

            case "逆位特效":

                boolean use = switch (v) {
                    case 2 -> hp > 6 || s.extra() > 0 && s.slots().contains(0);
                    case 14 -> false;
                    case 17 -> s.shield() < 2 || s.bonus() > 0;
                    case 4 -> hp < 20;

                    case 1,13 -> hp > 3 && s.slots().contains(0)
                        && left > 0 && view.chain() < 3;

                    case 8 -> hp > 3 && view.players().stream().anyMatch(
                        t -> t != s && t.hp() > 0
                            && t.hp() + t.shield() <= 5 + s.bonus()
                    );

                    case 9,20 -> hp > 11 && left > 1
                        && (v == 20 || !s.slots().contains(0));

                    case 16 -> false;
                    case 18 -> left > 1 && (s.shield() < 3 || s.dust() < 2);
                    case 6 -> hp <= 17 || s.dust() == 0;
                    case 5 -> hp > 1 && s.shield() <= 2 && left > 0;
                    case 10 -> s.shield() < 3 && left > 0 && hp > 2;

                    case 12 -> view.players().stream().anyMatch(
                        t -> t != s && t.hp() > 0
                            && (t.shield() > 0 || t.hp() <= 3 + s.bonus())
                    );

                    case 19 -> left > 1 && (s.extra() > 0 || s.peeks() < 2);
                    case 11,22 -> hp > 2;
                    default -> true;
                };

                return pick(o, use);

            case "目标":

                double high = -100;

                for (Object obj : o) {

                    int i = (int)obj;
                    var t = view.players().get(i);

                    int life = t.hp() + t.shield();

                    double score = -.65 * life
                        + .2 * t.dust()
                        + .3 * t.peeks()
                        + 1.75 * t.slots().stream().filter(z -> z != 0).count();

                    if (t.hp() <= 6) score += 3;

                    if (s.slots().contains(0)
                        && s.extra() > 0 && life <= 6) {
                        score += 2;
                    }

                    if (!view.pending().isEmpty()
                        && view.pending().getFirst() == i) {
                        score += 2;
                    }

                    if (left <= 2) {
                        score = -Math.abs(t.hp() - hp) - .6 * t.shield();
                    }

                    int sacrifice = 3 - (int)java.util.stream.IntStream
                        .range(0, 3)
                        .filter(k -> home(s.slots().get(k)) == k)
                        .count();

                    if (!s.slots().contains(0)
                        && life <= 1 + s.bonus()
                        + 2 * Math.min(hp - 1, sacrifice)) {
                        score += 20;
                    }

                    if (life <= 1 + s.bonus() && left > 1) {
                        score += 40;
                    }

                    if (score > high) {
                        target = i;
                        high = score;
                    }
                }

                return pick(o, target);

            case "献祭":

                var enemy = view.players().get(target);

                int need = (enemy.hp() + enemy.shield() - s.bonus()) / 2;
                int max = o.size() - 1;

                int amount = view.players().stream()
                    .filter(z -> z.hp() > 0).count() == 2
                        ? max
                        : need <= max && hp > need
                            && left > 0 && hp > need + 1 ? need : 0;

                return pick(o, Math.max(0, Math.min(need, amount)));

            case "世界":

                Effect a = (Effect)o.get(0);
                Effect b = (Effect)o.get(1);

                if (b.value() == 1
                    && s.slots().stream().filter(z -> z == 0).count() <= 1
                    && s.extra() > 0) {

                    return 0;
                }

                return worth(a.value(), s)
                    >= worth(b.value(), s) + 1 - b.cost() ? 0 : 1;

            default:
                return 0;
        }
    }
}
'@

Write-LeagueFile (Join-Path $bots "Amber.java") ($header + "`n" + $amber)

#====================黑曜====================

Write-Host "写入黑曜..."

$onyx = @'
public class Onyx implements FatePlayer.Input {

    public static final String name = "黑曜";

    public String name() {
        return name;
    }

    private int slot, target;

    private int pick(List<?> o, Object x) {
        return Math.max(0, o.indexOf(x));
    }

    private double worth(int x, Status s) {

        double w = s.slots().get(home(x)) == 0 ? 11 : 0;

        w += switch (x) {
            case 19,3,2 -> 6;
            case 1,22,5 -> 4;
            case 13,15,10,18 -> 4;
            case 4,6,7 -> s.hp() < 19 ? 3 : 1;
            case 9,21 -> Collections.frequency(s.slots(), 0) == 1 ? 5 : 1;
            case 14,20 -> 2;
            default -> 1;
        };

        return w;
    }

    private double spell(Effect ef, Status s, FateView v) {

        boolean up = ef.upright();

        int lost = 20 - s.hp();

        boolean follow = v.chain() < 3
            && s.extra() > 0 && s.slots().contains(0);

        double w = switch (ef.value()) {
            case 1 -> follow ? 2 : .7;
            case 2 -> up ? 3.4 : 4.5;
            case 3 -> follow ? 4 : 2;
            case 4 -> Math.min(lost, up ? 2 : 4) * 1.6 - (up ? 0 : 1);
            case 5 -> Math.min(4 - s.shield(), up ? 2 : 4);
            case 6 -> 1.6 * (up ? 1 : 1.5) + Math.min(lost, up ? 1 : 2);
            case 7 -> up ? 2 : 2.5;
            case 8 -> up ? 2 : 4;
            case 9,21 -> s.slots().contains(0) ? 1 : 2.6;
            case 10 -> up ? 2 : 4;
            case 12 -> up ? 2 : 3.5;
            case 13 -> up ? 3 : 3.4;
            case 14 -> up ? 2.6 : -6;
            case 15 -> up ? 1.5 + Math.min(lost, 1) : 2 + Math.min(lost, 3);
            case 16 -> up ? 2.5 : 2;
            case 17 -> up ? 1 : 2 - s.shield();
            case 18 -> up ? 2.5 : 4;
            case 19 -> up ? 3 : 2;
            case 20 -> up ? 2.2 : 4;
            default -> 1;
        };

        return w - ef.cost() * 1.55;
    }

    public int choose(String a, List<?> o, FateView v, State m) {

        Status s = v.players().get(v.current());

        int card = v.opened().isEmpty()
            ? 0 : v.opened().getFirst().value();

        boolean full = !s.slots().contains(0);

        switch (a) {

            case "牌位":

                slot = o.contains(home(card)) ? home(card)
                    : o.contains(2)
                        && (s.extra() > 0 || card == 1 || card == 13)
                        && v.chain() < 3 ? 2
                    : o.contains(0) ? 0
                    : o.contains(2) ? 2 : 1;

                return pick(o, slot);

            case "逆位牌位":

                if (slot == 1 && full && card == 21 && s.hp() > 3
                    && v.players().stream().allMatch(
                        t -> t == s || t.hp() == 0
                            || t.hp() + Math.min(4, t.shield() + 1) <= 11
                    )
                    && v.players().stream().filter(
                        t -> t != s && t.hp() > 0
                            && t.hp() + Math.min(4, t.shield() + 1) > 8
                    ).count() <= 1) {

                    return pick(o, true);
                }

                boolean use =
                    slot == 2 && !full
                        && (s.extra() > 0 || card == 1 || card == 13)
                        && v.chain() < 3
                    || slot == 0 && s.shield() < 3 && v.remaining() > 0
                    || slot == 1 && full && s.hp() > 14 && v.remaining() > 0;

                return pick(o, use);

            case "逆位特效":

                if (full && card == 9
                    && (s.slots().get(0) <= 7
                        || s.slots().get(2) > 15
                        || s.slots().get(1) >= 8 && s.slots().get(1) <= 15)
                    && v.players().stream().allMatch(
                        t -> t == s || t.hp() == 0
                            || t.hp() + t.shield() <= 3
                    )) {
                    return pick(o, false);
                }

                boolean ok = switch (card) {

                    case 1 -> v.chain() < 3 && s.extra() == 0
                        && !full && s.hp() > 2 && v.remaining() > 1;

                    case 2 -> s.hp() > 2 && v.remaining() > 0;

                    case 10 -> s.hp() > 1 && v.remaining() > 0
                        && (s.shield() < 3 || s.peeks() < 2);

                    case 5 -> s.shield() < 3 && v.remaining() > 0;
                    case 4,15 -> s.hp() < 20;
                    case 6 -> s.hp() < 19 || s.extra() > 0 && v.chain() < 3;
                    case 7 -> s.hp() < 19 || s.shield() < 2 && v.remaining() > 0;
                    case 9,20 -> full && s.hp() > 8 && v.remaining() > 0;
                    case 16 -> full && s.hp() > 13 && v.remaining() > 1;
                    case 19 -> v.remaining() > 4 && s.peeks() < 2;

                    case 3 -> s.extra() > 0 && v.chain() < 3 && !full
                        || v.remaining() > 8 && s.peeks() == 0;

                    case 12 -> s.hp() > 5;
                    case 13 -> v.chain() < 3 && !full && s.hp() > 2;

                    case 8 -> full && s.hp() >= 10
                        && v.players().stream().anyMatch(
                            t -> t != s && t.hp() + t.shield() >= 6
                                && t.hp() + t.shield() <= 12
                        );

                    case 14 -> false;
                    case 17 -> s.shield() <= 1;
                    case 22,11 -> s.hp() > 3;
                    default -> true;
                };

                return pick(o, ok);

            case "世界":

                Effect up = (Effect)o.get(0);
                Effect down = (Effect)o.get(1);

                return pick(o, spell(down, s, v) > spell(up, s, v)
                    ? down : up);

            case "目标":

                double threat = -100;

                for (Object z : o) {

                    int i = (Integer)z;
                    Status enemy = v.players().get(i);

                    double t = enemy.hp() + .25 * enemy.shield()
                        + (v.remaining() < 3 ? 0
                            : 1.4 * (3 - Collections.frequency(enemy.slots(), 0))
                            + .45 * (enemy.peeks() + enemy.dust()));

                    if (o.size() > 1 && v.remaining() > 2) {

                        int life = enemy.hp() + enemy.shield();

                        t = life <= 7 ? 24 - life
                            : .18 * life
                            + .8 * enemy.dust()
                            + 1.4 * enemy.peeks()
                            + 2.1 * (3 - Collections.frequency(enemy.slots(), 0));

                        if (!v.pending().isEmpty()
                            && v.pending().getFirst() == i) {
                            t += 2;
                        }
                    }

                    if (v.remaining() == 0) {

                        t = 20 - Math.abs(enemy.hp() - s.hp())
                            - 2 * enemy.shield()
                            + (enemy.hp() >= s.hp() ? 1 : 0);
                    }

                    int upright = full
                        ? (s.slots().get(0) <= 7 ? 1 : 0)
                            + (home(s.slots().get(1)) == 1 ? 1 : 0)
                            + (home(s.slots().get(2)) == 2 ? 1 : 0)
                        : 0;

                    if (enemy.hp() + enemy.shield()
                        <= 1 + s.bonus() + (full ? 2 * (3 - upright) : 0)) {
                        t += 40;
                    }

                    if (t > threat) {
                        threat = t;
                        target = i;
                    }
                }

                return pick(o, target);

            case "献祭":

                Status e = v.players().get(target);

                int n = (e.hp() + e.shield()) / 2;

                if (n > 0 && o.contains(n) && s.hp() > n) {
                    return pick(o, n);
                }

                if (v.players().stream().filter(t -> t.hp() > 0).count() == 2
                    && e.shield() == 0 && s.hp() > 5
                    && v.remaining() <= 5 && o.contains(1) && n > 1) {

                    return pick(o, 1);
                }

                return pick(o, 0);
        }

        List<Integer> cells = m.active();

        int[] fixed = new int[23];
        int[] linked = new int[23];

        int unknown = 0;
        int exposed = 0;
        int concealed = 0;

        for (int p : cells) {

            if (m.partner(p) == 0) {
                unknown = p;
                concealed++;
            } else if (m.partner(p) == p) {
                fixed[m.value(p)]++;
            } else {
                linked[m.value(p)]++;
            }
        }

        for (int k = 1; k <= 22; k++) {
            if (fixed[k] + linked[k] == 1) exposed++;
        }

        int peek = unknown;
        int first = 0;
        int second = 0;

        double best = -1;
        double bp = 0;
        double bs = -1;

        boolean sure = false;

        for (int p : cells) {

            int q = m.partner(p);
            int x = m.value(p);

            double score = 0;

            if (q == p) {

                if (fixed[x] == 2) {
                    score = 100 + worth(x, s);
                    sure = true;
                }

            } else if (q > 0) {

                double probe = 0;

                for (int k : new int[]{x, m.value(q)}) {

                    double w = worth(k, s);

                    if (fixed[k] > 0) {
                        score += 30 + w;
                        probe += 50 + w;
                    } else if (linked[k] == 2) {
                        score += 15 + w * .5;
                        probe += 15 + w;
                    }
                }

                if (score == 0 && unknown == 0) score = .5;

                if (probe > bp) {
                    bp = probe;
                    peek = p;
                }

            } else {
                score = 1;
            }

            if (score > best) {
                first = p;
                best = score;
            }

            if (o.contains(p) && card > 0) {

                double chance = q == 0 ? .01
                    : q == p ? (x == card ? 1 : 0)
                    : (x == card || m.value(q) == card ? .5 : 0);

                if (chance > bs) {
                    second = p;
                    bs = chance;
                }
            }
        }

        if (a.equals("技能")) {

            int empty = Collections.frequency(s.slots(), 0);

            if (!sure && s.peeks() > 0 && peek != 0 && o.contains("窥视")) {
                return pick(o, "窥视");
            }

            if (!sure && bp > 0 && bp < 50
                && o.contains("追加") && s.dust() == 1
                && s.extra() == 0 && v.chain() == 1 && empty >= 2) {
                return pick(o, "追加");
            }

            if (!sure && bp > 0 && o.contains("窥视")) {
                return pick(o, "窥视");
            }

            if (!sure && bp == 0 && s.extra() == 0
                && s.dust() <= 2 && v.remaining() > 15
                && exposed < 6 && v.round() < 4) {
                return pick(o, "翻牌");
            }

            if (!sure && bp == 0 && s.extra() == 0
                && s.dust() > 0 && o.contains("追加")
                && v.chain() == 1 && v.remaining() > 2
                && v.round() > 1 && concealed > 3
                && exposed >= 5 && concealed > exposed + 2) {
                return pick(o, "追加");
            }

            if (sure && s.hp() <= 18 && o.contains("回复")
                && (v.chain() == 3 || empty == 1 || v.remaining() <= 3)) {
                return pick(o, "回复");
            }

            if (!sure && s.hp() <= 3 && s.dust() == 2
                && s.extra() == 0 && o.contains("追加")
                && v.players().stream().filter(t -> t.hp() > 0).count() == 2
                && v.players().stream().anyMatch(t -> t.hp() > s.hp() + 5)) {
                return pick(o, "追加");
            }

            if (o.contains("回复") && (
                s.hp() <= 3 || v.remaining() <= 2
                || s.hp() <= 18 && sure
                && (full || s.hp() <= 6 || s.dust() >= 4 || empty == 1)
            )) {
                return pick(o, "回复");
            }

            if (s.extra() == 0 && o.contains("追加")
                && m.value(first) != 1 && m.value(first) != 13
                && empty == 2 && v.remaining() > 1
                && sure && s.slots().get(home(m.value(first))) != 0) {
                return pick(o, "追加");
            }

            if (!sure && bp == 0 && s.dust() == 1
                && s.extra() == 0 && s.peeks() == 0
                && v.remaining() <= 7 && v.remaining() > 1
                && o.contains("追加")) {
                return pick(o, "追加");
            }

            if (!sure && o.contains("窥视") && peek != 0 && (
                concealed <= exposed + 2
                || bp > 0 || s.peeks() > 0
                || s.dust() > 1 || s.extra() > 0
                || v.round() > 1 && !s.slots().equals(List.of(0,0,0))
            )) {
                return pick(o, "窥视");
            }

            if (!sure && s.extra() == 0 && o.contains("追加")
                && v.remaining() > 1 && v.round() > 1 && v.chain() < 3) {
                return pick(o, "追加");
            }

            return pick(o, "翻牌");
        }

        if (a.equals("窥视")) return pick(o, peek);

        if (card == 0) return pick(o, first);

        return pick(o, second);
    }
}
'@

Write-LeagueFile (Join-Path $bots "Onyx.java") ($header + "`n" + $onyx)

#====================对战平台====================

Write-Host "写入四人对战平台..."

$tournament = @'
package witch.modes.fatebattle;

import witch.modes.common.*;

import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

import static java.util.Comparator.comparingDouble;

//====================四人排位赛====================

public final class Tournament {

    static final List<String> NAMES = List.of(
        Jade.name, Iris.name, Amber.name, Onyx.name
    );

    static final String[] FILES = {
        "actions.txt",
        "turns.csv",
        "scores.csv",
        "report.txt",
        "games.csv"
    };

    static final Locale LOCALE = Locale.ROOT;

    //====================单局统计====================

    static final class Player {

        final String name;

        int turns;
        int hits;
        int judges;
        int buys;
        int peeks;
        int heals;
        int shuffles;
        int fall;
        int hp;
        int sacrifice;

        double rank;
        double win;
        double top;
        double last;

        Player(String name) {
            this.name = name;
        }
    }

    //====================累计统计====================

    static final class Total {

        final String name;

        double rank;
        double win;
        double top;
        double last;

        int shuffles;
        int hits;
        int judges;

        Total(String name) {
            this.name = name;
        }

        void add(Player p) {

            rank += p.rank;
            win += p.win;
            top += p.top;
            last += p.last;

            shuffles += p.shuffles;
            hits += p.hits;
            judges += p.judges;
        }
    }

    final Map<String, Total> totals = new LinkedHashMap<>();

    final Player[] seats = new Player[4];

    StringJoiner row;

    int games;
    int exhausted;
    int tied;

    BufferedWriter log;
    BufferedWriter turns;
    BufferedWriter scores;
    BufferedWriter summary;

    String id;

    Tournament() {

        if (new HashSet<>(NAMES).size() != 4) {
            throw new IllegalArgumentException("参赛者名称重复");
        }

        NAMES.forEach(n -> totals.put(n, new Total(n)));
    }

    //====================公开事件====================

    void event(FateGame.Event e) {

        var v = e.view();
        var p = seats[v.current()];
        var d = e.data();

        switch (e.name()) {

            case "行动开始" -> {

                p.turns++;

                row = new StringJoiner(" ");

                row.add("尘" + v.players().get(v.current()).dust());
            }

            case "技能生效" -> {

                String k = (String)d.getFirst();

                row.add(k);

                switch (k) {
                    case "窥视" -> p.peeks++;
                    case "追加" -> p.buys++;
                    case "回复" -> p.heals++;
                    case "洗牌" -> p.shuffles++;
                }
            }

            case "翻牌", "公开揭示" -> {

                var card = (State.Card)d.getFirst();

                row.add(
                    (e.name().equals("翻牌") ? "" : "公开")
                    + card.pos()
                    + Effect.name(card.value())
                );
            }

            case "放置" -> {

                p.hits++;

                row.add(
                    FateConfig.SLOTS.get((int)d.get(0))
                    + ((boolean)d.get(1) ? "正" : "逆")
                );
            }

            case "塔罗" -> {

                var cast = (Effect.Cast)d.getFirst();

                row.add(
                    cast.effect()
                    + (cast.target() == null
                        ? ""
                        : "对" + seats[cast.target()].name)
                );
            }

            case "裁判" -> {

                p.judges++;

                row.add("裁判" + d.get(1) + "(" + d.get(0) + "正)");
            }

            case "锁定" -> {

                p.sacrifice += (int)d.get(2);

                row.add(
                    "攻" + seats[(int)d.get(0)].name
                    + "-" + d.get(1)
                    + "祭" + d.get(2)
                );
            }
        }
    }

    //====================名次结算====================

    void rank(List<Integer> winners) {

        for (int i = 0; i < 4; i++) {

            var p = seats[i];

            int ahead = 0;
            int equal = 0;

            for (var q : seats) {

                if (q.hp > p.hp || q.hp == p.hp && q.fall > p.fall) {
                    ahead++;
                }

                if (q.hp == p.hp && q.fall == p.fall) {
                    equal++;
                }
            }

            p.rank = ahead + (equal + 1) / 2.0;

            p.win = winners.contains(i)
                ? 1.0 / winners.size() : 0;

            p.top = Math.clamp(2 - ahead, 0, equal) / (double)equal;

            p.last = ahead + equal == 4 ? 1.0 / equal : 0;

            totals.get(p.name).add(p);
        }

        double sum = Arrays.stream(seats)
            .mapToDouble(p -> p.rank).sum();

        if (sum != 10) {
            throw new IllegalStateException("名次结算异常");
        }
    }

    //====================CSV输出====================

    static void csv(BufferedWriter out, Object... fields)
        throws IOException {

        var line = new StringJoiner(",");

        for (Object f : fields) {

            String value = String.valueOf(f).replace("\"", "\"\"");

            line.add("\"" + value + "\"");
        }

        out.write(line + "\r\n");
    }

    //====================单局运行====================

    void play(long seed, int index, int shift)
        throws IOException {

        id = String.format(LOCALE, "%06d", ++games);

        var all = new FatePlayer.Input[]{
            new Jade(),
            new Iris(),
            new Amber(),
            new Onyx()
        };

        var inputs = new FatePlayer.Input[4];

        int[] order = {0,1,2,3};

        new Rng(seed).fork("order").shuffle(order);

        var sequence = new StringJoiner(" → ");

        //轮换实际行动顺序
        for (int i = 0; i < 4; i++) {

            int j = (i + shift) % 4;
            int selected = index % 2 == 0 ? j : 3 - j;

            int seat = order[i];

            seats[seat] = new Player(NAMES.get(selected));

            sequence.add(seats[seat].name);

            inputs[seat] = all[selected];
        }

        var game = new FateGame(new Rng(seed), inputs);

        game.onEvent(this::event);

        log.write("【" + id + "】 " + sequence + "\n");

        var previous = game.view();

        while (!game.finished()) {

            if (previous.turn() >= 500) {
                throw new IllegalStateException("行动超限 " + id);
            }

            game.playOneTurn();

            var v = game.view();

            if (v.chain() > FateConfig.MAX_CHAIN) {
                throw new IllegalStateException("连动超限 " + id);
            }

            for (int j = 0; j < 4; j++) {

                var p = seats[j];

                p.hp = v.players().get(j).hp();

                if (p.hp == 0 && previous.players().get(j).hp() > 0) {

                    p.fall = v.turn();

                    row.add("出局" + p.name);
                }
            }

            var state = new StringJoiner("  ");

            for (var n : NAMES) {

                for (int j = 0; j < 4; j++) {

                    if (!seats[j].name.equals(n)) continue;

                    var s = v.players().get(j);

                    state.add(
                        n + " "
                        + s.hp() + "血+"
                        + s.shield() + "盾 "
                        + s.dust() + "尘"
                    );
                }
            }

            var actor = seats[v.current()].name;

            log.write(
                v.turn() + " R" + v.round() + " "
                + actor + (v.extra() ? "* " : "  ")
                + row + " | " + state + "\n"
            );

            csv(
                turns,
                id,
                v.round(),
                v.turn(),
                actor,
                v.extra() ? "追加" : "基础",
                v.chain(),
                row,
                state,
                v.remaining()
            );

            previous = v;
        }

        var winners = game.winners();

        rank(winners);

        if (previous.remaining() == 0) exhausted++;

        if (winners.size() > 1) tied++;

        var podium = new StringJoiner("  ");

        for (int i = 0; i < 4; i++) {

            var p = seats[order[i]];

            csv(
                scores,
                id,
                p.name,
                i + 1,
                p.rank,
                p.win,
                p.top,
                p.last,
                p.hp,
                p.fall,
                p.turns,
                p.hits,
                p.judges,
                p.buys,
                p.peeks,
                p.heals,
                p.shuffles,
                p.sacrifice
            );

            podium.add(p.name + " " + p.rank);
        }

        String winner = String.join(
            "、",
            winners.stream().map(i -> seats[i].name).toList()
        );

        if (winner.isEmpty()) winner = "全灭";

        csv(
            summary,
            id,
            index + 1,
            shift + 1,
            sequence,
            winner,
            previous.round(),
            previous.turn(),
            previous.remaining(),
            podium
        );

        log.write(
            "胜者 " + winner
            + "  余" + previous.remaining()
            + "对  名次 " + podium + "\n\n"
        );
    }

    //====================阶段战报====================

    String report() {

        var s = new StringBuilder("命运对决 · 四人排位赛\n");

        s.append("总局数 ").append(games)
            .append("  牌尽 ").append(exhausted)
            .append("  并列 ").append(tied)
            .append("\n");

        s.append(
            "玩家   平均名次   前二率    胜率    末位率"
            + "    洗牌次数    场均配对   场均裁判\n"
        );

        totals.values().stream()
            .sorted(comparingDouble(t -> t.rank))
            .forEach(t -> s.append(
                String.format(
                    LOCALE,
                    "%s   %.3f     %6.2f%%   %6.2f%%   %6.2f%%"
                    + "    %5d        %.2f      %.2f%n",
                    t.name,
                    t.rank / games,
                    100 * t.top / games,
                    100 * t.win / games,
                    100 * t.last / games,
                    t.shuffles,
                    t.hits / (double)games,
                    t.judges / (double)games
                )
            ));

        s.append("\n并列时平分名次对应的份额。\n");
        s.append("洗牌仅统计主动技能。\n");
        s.append("星号表示追加行动。\n");

        return s.toString();
    }

    static BufferedWriter writer(Path path) throws IOException {

        var w = Files.newBufferedWriter(
            path, StandardCharsets.UTF_8
        );

        if (path.toString().endsWith(".csv")) {
            w.write('\ufeff');
        }

        return w;
    }

    //====================批量运行====================

    void run(int groups, long start, Path dir)
        throws IOException {

        Files.createDirectories(dir);

        var tmp = Files.createTempDirectory(dir, "pending-");

        try (
            var a = writer(tmp.resolve("actions.txt"));
            var t = writer(tmp.resolve("turns.csv"));
            var s = writer(tmp.resolve("scores.csv"));
            var g = writer(tmp.resolve("games.csv"))
        ) {

            log = a;
            turns = t;
            scores = s;
            summary = g;

            csv(
                turns,
                "局", "轮次", "行动", "玩家",
                "行动类型", "第几动",
                "操作与结算", "行动后状态", "剩余对数"
            );

            csv(
                summary,
                "局", "组", "轮换", "行动顺序",
                "胜者", "轮次", "总行动",
                "剩余对数", "各席名次"
            );

            csv(
                scores,
                "局", "玩家", "顺位", "名次",
                "胜份", "前二份额", "末位份额",
                "终血", "出局行动", "行动",
                "配对", "裁判", "购买追加",
                "窥视", "回复", "主动洗牌", "献祭生命"
            );

            for (int i = 0; i < groups; i++) {

                for (int j = 0; j < 4; j++) {
                    play(Math.addExact(start, i), i, j);
                }

                if ((i + 1) % 16 == 0 || i + 1 == groups) {

                    a.flush();
                    t.flush();
                    s.flush();
                    g.flush();

                    System.out.printf(
                        LOCALE,
                        "已完成 %d / %d 局  %.2f%%%n",
                        games,
                        groups * 4,
                        100.0 * games / (groups * 4)
                    );
                }
            }
        }

        Files.writeString(
            tmp.resolve("report.txt"),
            report()
        );

        //仅主持人保留种子
        Files.writeString(
            tmp.resolve("host-only.txt"),
            "groups=" + groups + "\nseed=" + start + "\n"
        );

        //公开数据包不含代码和种子
        try (
            var zip = new ZipOutputStream(
                Files.newOutputStream(tmp.resolve("public.zip"))
            )
        ) {

            for (String file : FILES) {

                zip.putNextEntry(new ZipEntry(file));

                Files.copy(tmp.resolve(file), zip);

                zip.closeEntry();
            }
        }

        String stamp = java.time.LocalDateTime.now().format(
            java.time.format.DateTimeFormatter.ofPattern(
                "yyyyMMdd-HHmmss-SSS"
            )
        );

        Path dest = Files.move(
            tmp, dir.resolve("stage-" + stamp)
        );

        System.out.print(report());

        System.out.println("导出位置 " + dest.toAbsolutePath());
    }

    public static void main(String[] args) throws Exception {

        int groups = args.length > 0
            ? Integer.parseInt(args[0]) : 128;

        if (groups < 1 || groups > 1000000) {
            throw new IllegalArgumentException(
                "种子组数须在1至1000000之间"
            );
        }

        long seed = args.length > 1
            ? Long.parseLong(args[1])
            : new java.security.SecureRandom().nextLong() >>> 1;

        Path dir = Path.of(
            args.length > 2 ? args[2] : "reports"
        );

        new Tournament().run(groups, seed, dir);
    }
}
'@

Write-LeagueFile (Join-Path $fate "Tournament.java") $tournament

#====================生成编译清单====================

$sources = @()

foreach ($file in $commonFiles) {
    $sources += "src/witch/modes/common/$file"
}

foreach ($file in $fateFiles) {
    $sources += "src/witch/modes/fatebattle/$file"
}

$sources += "src/witch/modes/fatebattle/Tournament.java"
$sources += "bots/Jade.java"
$sources += "bots/Iris.java"
$sources += "bots/Amber.java"
$sources += "bots/Onyx.java"

Write-LeagueFile (
    Join-Path $root "sources.txt"
) ($sources -join "`r`n")

#====================生成运行脚本====================

$cmd = @'
@echo off
setlocal

chcp 65001 >nul

pushd "%~dp0"

if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\javac.exe" (
        set "PATH=%JAVA_HOME%\bin;%PATH%"
    )
)

where javac >nul 2>nul

if errorlevel 1 goto missing

if not exist build mkdir build

echo Compiling FateLeague...

javac -encoding UTF-8 --release 21 -d build @sources.txt

if errorlevel 1 goto fail

echo Running tournament...

java -Xmx512m -Dfile.encoding=UTF-8 -cp build witch.modes.fatebattle.Tournament %*

if errorlevel 1 goto fail

popd

if "%~1"=="" pause

exit /b 0

:missing
echo Please install JDK 21 or newer.
echo Check your JAVA_HOME and PATH.

:fail
popd
pause
exit /b 1
'@

$cmd = $cmd -replace '\r?\n', "`r`n"

Write-LeagueFile (Join-Path $root "run.cmd") $cmd

Write-Host ""
Write-Host "========================================"
Write-Host "命运对决四人排位赛平台生成完成"
Write-Host "========================================"
Write-Host ""
Write-Host "目录 $root"
Write-Host ""
Write-Host "参赛者"
Write-Host "  Jade   翡翠"
Write-Host "  Iris   鸢尾"
Write-Host "  Amber  琥珀"
Write-Host "  Onyx   黑曜"
Write-Host ""
Write-Host "进入平台目录..."

Set-Location $root

if (Get-Command javac -ErrorAction SilentlyContinue) {

    Write-Host "正在进行首次编译和4局测试..."

    & ".\run.cmd" 1 1252000

    if ($LASTEXITCODE -ne 0) {
        throw "首次编译或测试失败，请检查上面的报错。"
    }

    Write-Host "首次测试通过。"

} else {

    Write-Host "未找到 javac，请检查 JDK 21 环境。"
}