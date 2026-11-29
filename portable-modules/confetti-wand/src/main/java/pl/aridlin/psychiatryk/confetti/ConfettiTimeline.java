package pl.aridlin.psychiatryk.confetti;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.util.ArrayList;

/** Server tick deadlines: repeated hits never postpone or duplicate a burst. */
public final class ConfettiTimeline {
    public static final int DELAY_TICKS = 30;
    private final Map<UUID, Long> deadlines = new HashMap<>();
    public boolean arm(UUID id, long tick) { return deadlines.putIfAbsent(id, tick + DELAY_TICKS) == null; }
    public List<UUID> due(long tick) {
        List<UUID> ready = new ArrayList<>();
        deadlines.entrySet().removeIf(e -> { if (e.getValue() <= tick) { ready.add(e.getKey()); return true; } return false; });
        return ready;
    }
    public void cancel(UUID id) { deadlines.remove(id); }
    public void clear() { deadlines.clear(); }
}
