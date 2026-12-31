package witch.modes.tarotrace.algorithms;

import java.util.*;
import witch.modes.common.State;
import witch.modes.tarotrace.*;
import witch.modes.tarotrace.RaceBot.Model;
import static java.lang.Math.*;

//====================公开牌桌统计====================

public final class Greedy {
    private final RaceView view;
    private final State memory;
    private final List<Integer> options;
    private final int[] fixed, link, adjacent, stock, point;
    private final boolean awake, permanent, reveal, safeAfterHit, completes;
    private final int own, other, need, rival;
    private int unit, unknown, u, single, singles, direct, pairs, chain, chains, threats, block;

    //每个牌面至多连接两条边，异或另一端牌面即可在常数时间内排除来边
    public Greedy(RaceView v, State m, List<Integer> choices, Model model) {
        view = v;
        memory = m;
        options = choices;
        permanent = model == Model.TIRED || model == Model.GAME && v.limit() == 0;
        awake = model == Model.AWAKE || !permanent && v.rest() == 0;
        boolean advances = model == Model.GAME && awake && !v.firstExplored();
        reveal = advances && v.fatigue()+1 == v.limit()/2+v.limit()%2;
        safeAfterHit = permanent || model == Model.GAME && v.limit() == 1
                && (v.cycle()+1)%RaceConfig.INTERVAL == 0;
        int n = m.size()+1;
        fixed = new int[n];
        link = new int[n];
        adjacent = new int[n];
        stock = new int[n];
        point = new int[n];
        Arrays.fill(point, 1);
        for (int x : v.destiny()) point[x] = v.config().destinyScore();
        for (int x : m.unused()) stock[x]++;
        for (int p : choices) {
            int q = m.partner(p), x = m.value(p);
            if (q == 0) {
                if (u++ == 0) unknown = p;
            } else if (p == q) {
                if (fixed[x] == 0) {
                    fixed[x] = p;
                    if (singles++ == 0) single = p;
                }
            } else {
                link[x] = min(p, q);
                adjacent[x] ^= m.value(q);
            }
        }

        //先到目标或清桌严格领先均能锁定胜局，平分不算锁定
        long sum = 0;
        boolean closed = u == 3;
        int covered = 0, anchor = 0, lowest = Integer.MAX_VALUE;
        for (int x = 1; x < n; x++) {
            if (fixed[x]+link[x]+stock[x] == 0) continue;
            if (stock[x] > 0 && link[x] != 0) closed = false;
            if (stock[x] == 1 && fixed[x] != 0) {
                covered++;
                anchor = fixed[x];
                lowest = min(lowest, point[x]);
            }
            sum += point[x];
            if (unit == 0) unit = point[x];
            else if (unit != point[x]) unit = -1;
        }
        completes = closed;
        need = v.config().goal()-v.scores().get(v.current());
        rival = v.config().goal()-v.scores().get(1-v.current());
        own = (int)max(1, min(need, floorDiv(sum+need-rival, 2)+1));
        other = (int)max(1, min(rival, floorDiv(sum+rival-need, 2)+1));

        //整池均有对应明牌时，未知首张也能保证配对
        if (u > 0 && covered == u && lowest >= other) mark(anchor);
        for (int p : choices) {
            int q = m.partner(p), x = m.value(p);
            if (q == p && fixed[x] != p) {
                pairs++;
                if (direct == 0 || point[x] > point[m.value(direct)]) direct = fixed[x];
                if (point[x] >= other) mark(fixed[x]);
            } else if (q > p && fixed[x] != 0 && fixed[m.value(q)] != 0) {
                chains++;
                if (chain == 0 || worth(p) > worth(chain)) chain = p;
                if (min(point[x], point[m.value(q)]) >= other) mark(min(fixed[x], fixed[m.value(q)]));
            }
        }
    }

    //记录能在下一手直接结束比赛的独立资源
    private void mark(int pos) {
        threats++;
        block = pos;
    }

    //等值残局按配对计量，混合分值才按双方剩余目标截断
    private int gain(int x) {
        return unit > 0 ? 2 : min(own, point[x])+min(other, point[x]);
    }

    //确定位置按同值两端计价
    private int worth(int p) {
        return gain(memory.value(p))+gain(memory.value(memory.partner(p)));
    }

    //====================第二张与主动失配====================

    //永久疲倦，未知池再翻一张就会在启示后自动补全
    private boolean holdBonus(boolean half) {
        int high = view.config().destinyScore();
        if (u != 4 || singles+(half ? 1 : 0) != 2 || other <= 1 || max(own, other) > high) return false;

        //普通首张不能抢走命运牌时，先让对方接启示后的三张未知牌
        if (half) return point[view.first().value()] == 1;
        if (own <= 1) return false;
        for (int x = 1; x < fixed.length; x++) {
            if (fixed[x] != 0 && point[x] > 1) return false;
        }
        return true;
    }

    //按回合开始时的数量应用永久疲倦判据
    private boolean pass() {
        if (!permanent || pairs > 0 || single == 0 || u != options.size()-singles) return false;
        boolean half = view.first() != null, fresh = half && view.firstExplored();
        if (unit < 0) return holdBonus(half);
        return PermanentGreedy.pass(singles+(half && !fresh ? 1 : 0), u+(fresh ? 1 : 0),
                ceilDiv(need, unit), ceilDiv(rival, unit), fresh);
    }

    //拆对后对手可反复翻关联再拆回，按三分之一的反制机会估计
    private boolean deny(int x) {
        if (!awake || view.firstExplored() || pairs != 1 || chains != 0 || u <= 3) return false;
        if (point[x] >= own && point[x] > point[memory.value(direct)]) return false;
        if (!reveal) return true;

        //启示抽中新关联的两端、首张的同牌或其他单牌的同牌会送出稳定配对
        int total = options.size()-singles-pairs+2, bad = 3;
        for (int y = 1; y < fixed.length; y++) {
            if (fixed[y] != 0) bad += link[y] == 0 ? stock[y] : 2;
        }
        return u*(total-bad) > 3*total;
    }

    //仅当能秘密换牌时才允许用异牌拆对
    private int second(int x) {
        if (awake && threats == 1 && point[x] < own && (fixed[x] == 0 || point[x] < other)) return block;
        if (fixed[x] != 0) return fixed[x];
        if (link[x] != 0) {
            int y = adjacent[x];
            if (awake && point[x] < own && point[x] >= other && fixed[y] != 0
                    && point[y] >= other && !reveal) return fixed[y];
            return link[x];
        }
        if (pass()) return single;
        if (unknown == 0) return options.getFirst();

        //短休不换牌，已知异牌可消耗休息而不增加明对
        if (!awake && !permanent && view.firstExplored() && pairs == 0 && u > singles+1 && u+singles == options.size()
                && single != 0 && unit > 0 && (view.rest() > 1 || singles > 1)) return single;

        return deny(x) ? direct : unknown;
    }

    //====================双方只差一次配对====================

    //以二十四为一整份，按未知牌的另一张所在位置估计失配后的反击
    private long poolValue(int reply) {
        int fresh = 0, loose = 0, shortChain = 0;
        long value = 0;
        for (int x = 1; x < stock.length; x++) {
            if (stock[x] == 0) continue;
            if (stock[x] == 2) {
                fresh += 2;
            } else if (fixed[x] != 0) {
                loose++;
                value += 24;
            } else {
                int y = adjacent[x];
                if (fixed[y] != 0) shortChain++;
                value += !awake || fixed[y] != 0 ? 12 : stock[y] != 0 ? 16 : 15;
            }
        }
        long total = value*(u-1);
        if (fresh == 0) return total;

        //首张为全新牌时，第二张只有一个同牌位置，其余按新形成的链估值
        int miss = 0;
        if (awake) {
            miss = loose*(u == 3 ? 0 : u == 4 ? 6 : 8)+6*shortChain;
            miss += 9*(u-fresh-loose-shortChain);

            //两张全新异牌失配后，牌桌上未触及的环仍可用于反击
            miss += (fresh-2)*min(24-reply, u == 4 ? 12 : 10);
        } else if (u > 4 && !(permanent && u == 6)) {
            //不换牌时翻出两种新牌会留下两张明牌
            miss = (u-2-loose)*8;
        }
        return total+(long)fresh*(24+miss);
    }

    //按会形成明对或双端链的启示位置数折算反击价值
    private long retained(long value, int total, int exposed) {
        if (!awake) return 0;
        if (!reveal) return value;
        return value*max(0, total-exposed)/max(1, total);
    }

    //短链可通过拆对回到原结构，长链靠确定端开牌，两边平行的二环失配后必送分
    private int lastPoint() {
        long scale = (long)max(1, u)*max(1, u-1);
        int total = options.size()-singles, danger = 0;
        if (reveal) {
            for (int x = 1; x < fixed.length; x++) {
                if (fixed[x] != 0) danger += link[x] == 0 ? stock[x] : 2;
            }
        }
        int pos = unknown;
        long best = -1;
        for (int p : options) {
            int q = memory.partner(p);
            if (q <= p) continue;
            int x = memory.value(p), y = memory.value(q);
            long value;
            if (fixed[x] != 0 || fixed[y] != 0) {
                int z = fixed[x] != 0 ? y : x;
                value = stock[z] == 0 ? 18*scale
                        : 12*scale+max(12*scale/u, retained(4*scale, total, danger+1));
            } else {
                if (stock[x]+stock[y] > 0) continue;
                int a = adjacent[x]^y, b = adjacent[y]^x;

                //失配后原边的另一个位置和第二条边的同牌位置都已确定
                int exposed = danger+4+stock[a]+stock[b];
                long extra = stock[a] > 0 && stock[b] > 0 ? 4*scale : 3*scale;
                value = 12*scale+(a == y ? 0 : retained(extra, total-2, exposed));
            }
            if (value > best) {
                pos = p;
                best = value;
            }
        }
        if (u > 0 && poolValue((int)(best/scale)) >= best) return unknown;
        return pos;
    }

    //====================第一张局部估值====================

    //给定首张牌面，计算同牌的命中份额及新暴露的稳定反击
    private long evaluate(int x, int y, long mass, boolean finishOnly) {
        boolean pool = y == 0;
        int left = stock[x]-(pool ? 1 : 0);
        boolean known = fixed[x] != 0;
        long hit = known ? mass : left > 0 ? mass/(u-(pool ? 1 : 0)) : mass/2;
        if (finishOnly) return point[x] >= own ? hit : 0;
        int z = known || left > 0 ? 0 : adjacent[x]^y;
        int tail = adjacent[y]^x;
        boolean exposed = y != 0 && (fixed[y] != 0 || fixed[tail] != 0);
        boolean loop = z != 0 && y != 0 && (y == z || tail != 0 && tail == (adjacent[z]^x));
        boolean gift = exposed || loop || pool && completes
                || z != 0 && (fixed[z] != 0 || fixed[adjacent[z]^x] != 0);

        //命中份额来自精确计数，反击扣分是局部估计
        int cost = other <= max(unit, 1) ? 2 : 1;
        long risk = 0;
        if (point[x] < own && gift) risk += cost*hit;

        //拿走低分牌会让关联中的命运牌变为明牌，计入对手从未知池兑现它的机会
        int freed = pool ? z : y;
        if (point[x] < own && stock[freed] == 1 && point[freed] > point[x]) {
            risk += hit*(gain(freed)-gain(x))/(u-(pool ? 1 : 0));
        }
        boolean chase = point[x] >= own && point[x] > point[y];
        if (!chase && exposed && left > 0 && awake && u > 3 && !reveal) risk += mass-hit;
        else if (exposed || y != 0 && y == z || pool && completes
                || z != 0 && (fixed[z] != 0 || permanent || !pool && reveal)) risk += cost*(mass-hit);
        return 2*hit*gain(x)-risk;
    }

    //未知池按牌面剩余张数计权，关联边两端等权，所有动作共用整数分母
    private int compare(boolean finishOnly) {
        long scale = 4L*max(1, u)*max(1, u-1);
        long best = finishOnly ? 0 : Long.MIN_VALUE;
        int pos = 0;
        if (u > 0) {
            long value = 0;
            for (int x = 1; x < stock.length; x++) {
                if (stock[x] > 0) value += evaluate(x, 0, scale/u*stock[x], finishOnly);
            }
            if (value > best) {
                best = value;
                pos = unknown;
            }
        }
        for (int p : options) {
            int q = memory.partner(p);
            if (q <= p) continue;
            int x = memory.value(p), y = memory.value(q);
            long value = evaluate(x, y, scale/2, finishOnly)+evaluate(y, x, scale/2, finishOnly);
            if (value > best) {
                best = value;
                pos = p;
            }
        }

        //唯一的明对能同时取分和解围时，至少有一半机会直接取胜才值得放弃它
        boolean canDefend = threats == 0 || threats == 1 && direct != 0 && point[memory.value(direct)] >= other;
        if (finishOnly && canDefend && 2*best < scale) return 0;
        return pos;
    }

    //先判胜负和稳定得分，再比较有风险的开牌
    public int choose() {
        if (view.first() != null) return second(view.first().value());
        int sure = direct;
        if (chain != 0 && (sure == 0 || worth(chain) > worth(sure))) sure = chain;
        if (sure != 0) {
            if (direct != 0 && point[memory.value(direct)] >= own) return direct;
            if (unit > 0) {
                int a = ceilDiv(own, unit), b = ceilDiv(other, unit);

                //一次失配至多触及两个独立资源，永久疲倦后每条双端链能保留两分
                int reserve = pairs+chains+(safeAfterHit ? chains : chains == 1 ? 1 : 0);
                if (a <= b && pairs < 2*a-1 && reserve >= 2*a-1) return chain;
            }
            if (min(point[memory.value(sure)], point[memory.value(memory.partner(sure))]) >= own) return sure;
            if (unit < 0) {
                int win = compare(true);
                if (win != 0) return win;
            }
            if (threats > 0) {
                if (threats == 1 && direct != 0 && point[memory.value(direct)] >= other) return direct;
                if (direct == 0 && awake && threats == 1 && !reveal) return block;
            }
            return sure;
        }
        if (pass()) return single;
        if (max(own, other) <= max(1, unit)) return lastPoint();
        if (awake && unit > 0 && own <= unit && other > unit && u == 3 && singles == 1
                && options.size() == 6 && link[memory.value(single)] != 0) return unknown;
        return compare(false);
    }
}