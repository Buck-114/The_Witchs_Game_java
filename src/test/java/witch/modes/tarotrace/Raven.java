package witch.modes.tarotrace;

import java.util.*;
import witch.modes.common.State;
import witch.modes.common.State.Card;

//====================渡鸦====================

public final class Raven implements RacePlayer {
    private final RaceBot base = new RaceBot();

    //沿用统一构造接口，相同估值保留旧策略的确定性选择
    public Raven(long seed) {}

    // 对手仅差一分时，比较本手取胜与失手后能否再得到一回合。
    @Override
    public int choose(RaceView v, State m, List<Integer> opts) {
        int old = base.choose(v,m,opts), goal = v.config().goal();
        int need = goal-v.scores().get(v.current());
        if (v.first()!=null || goal-v.scores().get(1-v.current())!=1 ||
            need>2 || opts.size()>24 || m.unused().size()>9) return old;
        double best = open(v,m,opts,old,need)+0.025;
        if (best>=1) return old;
        int choice = old;
        boolean pool = m.partner(old) == 0;
        for (int a:opts) {
            int q=m.partner(a);
            if (a==old || q==old || q==a || q>0 && q<a || q==0 && pool) continue;
            pool |= q==0;
            double gain=open(v,m,opts,a,need);
            if (gain>best) { choice=a; best=gain; }
        }
        return choice;
    }
    // 未知池按剩余重数取样，关联两端等权。第二翻与实际策略保持一致。
    private List<Integer> values(State m,int a) {
        int b=m.partner(a);
        return b==0 ? m.unused() : b==a ? List.of(m.value(a)) : List.of(m.value(a),m.value(b));
    }

    //逐一模拟公开候选值，不读取真实牌序
    private double open(RaceView v,State m,List<Integer> opts,int a,int need) {
        var xs=values(m,a);
        var others=opts.stream().filter(i->i!=a).toList();
        double result=0;
        for (int x:xs) {
            State s = new State(m);
            Card first = new Card(a,x);
            s.observe(first);
            boolean fresh=m.partner(a)==0;
            var half=new RaceView(v.round(),v.current(),v.scores(),v.remaining(),v.config(),v.destiny(),
                    v.fatigue(),v.limit(),v.rest(),v.cycle(),first,fresh,v.revelation());
            int b=base.choose(half,s,others); boolean awake=v.rest()==0 && v.limit()>0;
            boolean trigger=awake && !fresh && m.partner(b)!=0 && v.fatigue()+1==(v.limit()+1)/2;
            var ys=values(s,b);
            for (int y:ys) {
                int left=need-(x!=y ? 0 : v.destiny().contains(x) ? v.config().destinyScore() : 1);
                if (left<=0) { result+=1.0/ys.size(); continue; }
                State t=new State(s);
                t.observe(new Card(b,y));
                t.finish(a,b,x==y,awake);
                // 反击落空后按自己还差的分数估计续局胜率。
                result+=(left==1 ? .62 : .21)*(1-danger(t,v.limit()==0 || x!=y && trigger))/ys.size();
            }
        }
        return result/xs.size();
    }
    // 启示从所有不确定位置等概率抽取，关联任一端公开都能解开整条边。
    private double danger(State s,boolean reveal) {
        if (reveal) {
            var cells=s.uncertain();
            double sum=0; boolean pool=false;
            for (int a:cells) {
                int b=s.partner(a);
                if (b==0 && pool || b>0 && b<a) continue;
                pool |= b==0;
                for (int x:b==0 ? s.unused() : List.of(s.value(a))) {
                    State t=new State(s);
                    t.observe(new Card(a,x));
                    sum+=(b==0 ? 1 : 2)*danger(t,false);
                }
            }
            if (!cells.isEmpty()) return sum/cells.size();
        }
        return reply(s);
    }
    // 计算反手最大配对概率。明牌可直接兑现，关联为一半，未知为池中一张。
    private double reply(State s) {
        var unused=s.unused(); int n=s.size(), u=unused.size();
        int[] known=new int[n+1];
        for (int i=1;i<=2*n;i++) if (s.partner(i)>0)
            if ((known[s.value(i)]+=s.partner(i)==i ? 2 : 1)>3) return 1;
        double pool=0;
        for (int x:unused) pool+=known[x]==2 ? 1 : known[x]==1 ? .5 : 1.0/(u-1);
        double best=u>0 ? pool/u : 0;
        for (int i=1;i<=2*n;i++) if (s.partner(i)>i) {
            int a=known[s.value(i)], b=known[s.value(s.partner(i))];
            best=Math.max(best,.5*((a==3 ? 1 : a==2 ? .5 : 1.0/u)+(b==3 ? 1 : b==2 ? .5 : 1.0/u)));
        }
        return best;
    }
}