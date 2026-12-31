package witch.modes.tarotrace.algorithms;

//====================永久疲倦的等值残局====================

final class PermanentGreedy {
    //仅提供纯未知池的整数判据
    private PermanentGreedy() {}

    //四缺口同分时，主动失配与探索的价值差分子
    private static boolean fourMiss(long s, int own) {
        long e = s+4-2*own;
        long base = (((((7*s+160)*s+1325)*s+5325)*s+11028)*s+11060)*s+4080;
        return base-12*s*e*e*e*e*e+(15*s-60)*e*e*e*e
                -(40*s*s+100*s+40)*e*e*e+180*e*e+(40*s*s+112*s+40)*e > 0;
    }

    //数量取自回合开始，fresh 表示首张探索翻出了全新牌面
    static boolean pass(int x, int u, int a, int b, boolean fresh) {
        int y = (u-x)/2;
        if (x < (fresh ? 1 : 2) || y < 3 || x+y < a+b || x+y > 22) return false;
        if (!fresh) {
            if (a == b && y == 3) return x == a && a <= 3;
            if (a == b && y == 4) return x <= 4 && a >= x-1;
            return a == 1 && b == 2 && x == 2 && y == 7;
        }
        if (a == b && y == 3) {
            long n = x+3, e = n-2*a;
            return n*n*n+3*n*n-22*n+24 > 4*e*(e-1)*(e+1);
        }
        if (a == b && y == 4) return fourMiss(x, a);

        //原仓库的小目标有限边界，宽度只作必要条件
        if (y-3*Math.abs(a-b) < 3) return false;
        if (a == 1 && b == 1) return x+1 < 4*(y-2)*(y-2);
        if (a == 2 && b == 2) return x+Math.abs(y-7) >= 3;
        if (a == 1 && b == 2) {
            if (x == 1) return y != 11;
            return x <= y-4-(y == 6 || y >= 12 ? 1 : 0);
        }

        //未解析区域采用保守策略，同分五缺口尝试少送一次启示配对
        return a == b && y == 5;
    }
}