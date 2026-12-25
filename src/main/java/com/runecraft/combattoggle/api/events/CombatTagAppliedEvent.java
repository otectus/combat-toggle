package com.runecraft.combattoggle.api.events;

import com.runecraft.combattoggle.api.TagChangeResult;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Posted after a player is freshly combat-tagged or has a running tag extended. Not cancelable —
 * the tag is already applied by the time this fires.
 *
 * <p>Posted only when the deadline actually moves. A tag request shorter than the tag already
 * running is a no-op and posts nothing, so listeners can treat every event as a real change.
 *
 * <p>{@link #getDurationTicks()} is the duration that was <em>requested</em>;
 * {@link #getDeadlineTick()} is the resulting absolute deadline. They differ whenever an existing
 * tag was extended, so anything scheduling work at expiry should use the deadline.
 */
public class CombatTagAppliedEvent extends PlayerEvent {

    private final ServerPlayer serverPlayer;
    private final long durationTicks;
    private final long deadlineTick;
    private final TagChangeResult.Outcome outcome;

    public CombatTagAppliedEvent(ServerPlayer player, long durationTicks, long deadlineTick,
                                 TagChangeResult.Outcome outcome) {
        super(player);
        this.serverPlayer = player;
        this.durationTicks = durationTicks;
        this.deadlineTick = deadlineTick;
        this.outcome = outcome;
    }

    public ServerPlayer getServerPlayer() {
        return serverPlayer;
    }

    /** Requested tag duration in ticks (50 ms per tick). */
    public long getDurationTicks() {
        return durationTicks;
    }

    /** Game-time tick at which the tag will expire. */
    public long getDeadlineTick() {
        return deadlineTick;
    }

    /** Whether this was a fresh tag or an extension of a running one. */
    public TagChangeResult.Outcome getOutcome() {
        return outcome;
    }

    /** True if the player was untagged immediately before this event. */
    public boolean isFreshTag() {
        return outcome == TagChangeResult.Outcome.APPLIED;
    }
}
