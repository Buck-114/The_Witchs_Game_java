package witch.modes.common;

import java.util.*;
import java.util.stream.IntStream;

//====================准备配置====================

public abstract class Setup {
    public record Row(String key, String name, List<?> choices, List<String> labels, boolean cycle) {}

    protected final Map<String, Object> values = new HashMap<>();
    protected final boolean online;
    private final List<Row> rows = new ArrayList<>();

    //由玩法注册表在构造完成后生成选项
    protected Setup(boolean online) {
        this.online = online;
    }

    //由各玩法声明可见的设置行
    protected abstract void options();

    //重建可见行，保留暂时隐藏的配置
    public final void refresh() {
        rows.clear();
        options();
        add("assist", "辅助记忆", List.of(false, true), false,
                List.of("关闭", "开启"), true);
    }

    //添加一组候选值和对应文字
    protected void add(String key, String name, List<?> choices,
                       Object initial, List<String> labels, boolean cycle) {
        if (choices.size() != labels.size() || !choices.contains(initial)) {
            throw new IllegalArgumentException(key);
        }
        if (!choices.contains(values.getOrDefault(key, initial))) {
            values.remove(key);
        }
        values.putIfAbsent(key, initial);
        rows.add(new Row(key, name, List.copyOf(choices), List.copyOf(labels), cycle));
    }

    //生成整数范围
    protected List<Integer> range(int start, int end) {
        return IntStream.rangeClosed(start, end).boxed().toList();
    }

    //生成数值与单位
    protected void number(String key, String name, List<?> choices,
                          Object initial, String unit) {
        add(key, name, choices, initial,
                choices.stream().map(n -> n+unit).toList(), false);
    }

    //共用观察时间
    protected void observation() {
        number("obs_time", "观察时间",
                List.of(0.1, 0.3, 0.5, 1, 2, 3, 5, 10), 2, " 秒");
    }

    //读取可见行数
    public int size() {
        return rows.size();
    }

    //取得对应行
    public Row row(int i) {
        return rows.get(i);
    }

    //取得当前选项文字
    public String label(int i) {
        Row r = row(i);
        return r.labels.get(r.choices.indexOf(values.get(r.key)));
    }

    //已选数值发生改变时联动其他选项
    protected void changed(String key, Object old) {}

    //循环项首尾相接，普通数值在两端停止
    public void adjust(int i, int delta) {
        Row r = row(i);
        Object old = values.get(r.key);
        int index = r.choices.indexOf(old)+delta;
        int n = r.choices.size();

        values.put(r.key, r.choices.get(
                r.cycle ? Math.floorMod(index, n) : Math.clamp(index, 0, n-1)
        ));

        changed(r.key, old);
        refresh();
    }

    //只导出当前入口允许使用的选项
    public Map<String, Object> export() {
        var result = new LinkedHashMap<String, Object>();
        for (var r : rows) {
            result.put(r.key, values.get(r.key));
        }
        return Map.copyOf(result);
    }
}