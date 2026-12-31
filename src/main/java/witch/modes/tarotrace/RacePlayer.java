package witch.modes.tarotrace;

import java.util.List;
import witch.modes.common.State;

@FunctionalInterface
public interface RacePlayer {
    //本席只接收公开状态、记忆副本和可选位置
    int choose(
            RaceView view,
            State memory,
            List<Integer> available
    );
}