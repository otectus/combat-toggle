package com.runecraft.combattoggle.api.events;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Posted when a player's combat tag elapses naturally. Not cancelable.
 *
 * <p>Fired exactly once per tag, from one of two places:
 * <ul>
 *   <li>the per-tick expiry walker, at the deadline, while the player is online;</li>
 *   <li>the login path, if the tag elapsed while the player was disconnected. In that case
 *       {@link #isDeferred()} is true and the event arrives when the player next logs in, not at
 *       the instant the tag actually ran out. Anything that must act at the real expiry moment for
 *       offline players has to schedule its own work from {@link CombatTagAppliedEvent}.</li>
 * </ul>
 *
 * <p>Extending a tag before it elapses moves the deadline and does not post this event; an
 * administratively cleared tag ({@code /combattoggle untag}) does not post it either, because the
 * tag did not elapse.
 */
public class CombatTagExpiredEvent extends PlayerEvent {

    private final ServerPlayer serverPlayer;
    private final boolean deferred;

    public CombatTagExpiredEvent(ServerPlayer player, boolean deferred) {
        super(player);
        this.serverPlayer = player;
        this.deferred = deferred;
    }

    public ServerPlayer getServerPlayer() {
        return serverPlayer;
    }

    /** True if the tag actually elapsed while the player was offline and this is the catch-up notification. */
    public boolean isDeferred() {
        return deferred;
    }
}
