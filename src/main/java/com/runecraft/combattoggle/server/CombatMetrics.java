package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.api.CombatDecision;
import com.runecraft.combattoggle.api.DenialReason;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Lightweight diagnostic counters for {@code /combattoggle debug}. */
public final class CombatMetrics {

    private static final AtomicLong ALLOWED = new AtomicLong();
    private static final AtomicLong DENIED = new AtomicLong();
    private static final AtomicLong DEFERRED = new AtomicLong();
    private static final Map<DenialReason, AtomicLong> BY_REASON = new EnumMap<>(DenialReason.class);

    static {
        for (DenialReason r : DenialReason.values()) {
            BY_REASON.put(r, new AtomicLong());
        }
    }

    private CombatMetrics() {}

    public static void recordDecision(CombatDecision d) {
        if (d == null) return;
        switch (d.verdict()) {
            case ALLOW -> ALLOWED.incrementAndGet();
            case DENY -> {
                DENIED.incrementAndGet();
                AtomicLong c = BY_REASON.get(d.reason());
                if (c != null) c.incrementAndGet();
            }
            case DEFER_TO_VANILLA -> DEFERRED.incrementAndGet();
        }
    }

    public static long allowedCount() { return ALLOWED.get(); }
    public static long deniedCount() { return DENIED.get(); }
    public static long deferredCount() { return DEFERRED.get(); }

    public static void reset() {
        ALLOWED.set(0);
        DENIED.set(0);
        DEFERRED.set(0);
        for (AtomicLong c : BY_REASON.values()) c.set(0);
    }
}
