package com.runecraft.combattoggle.api.events;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Posted on the Forge event bus immediately before a Combat Toggle mode change is applied.
 * Cancelling it prevents the change.
 *
 * <p>Guarantees:
 * <ul>
 *   <li>Posted on the server thread, from {@code CombatStateService}, for <em>every</em> real mode
 *       change — player toggle, admin command, force-combat flip, first-join assignment, and the
 *       post-expiry restore alike.</li>
 *   <li>Posted exactly once per change, and only when the mode actually differs. Setting a player
 *       to the mode they are already in is not a change and posts nothing.</li>
 *   <li>Posted <em>before</em> any state is written, so querying {@code CombatToggleAPI} from a
 *       listener still returns the old mode. {@link #getOldCombatState()} gives it to you directly
 *       rather than relying on that ordering.</li>
 *   <li>If cancelled, no state is written, no cooldown starts, no nameplate changes, and the
 *       requesting player is told the change was refused.</li>
 * </ul>
 *
 * <p>Typical use is a safe-zone mod refusing Combat mode inside a protected region.
 */
public class CombatToggleStateChangeEvent extends PlayerEvent implements ICancellableEvent {

    /** Why the mode change was attempted. */
    public enum Reason {
        /** The player pressed the toggle keybind. */
        PLAYER_TOGGLE,
        /** An admin invoked {@code /combattoggle set}. */
        ADMIN_SET,
        /** {@code forceCombatWhileTagged} flipped the player after a PvP interaction tagged them. */
        FORCE_COMBAT_WHILE_TAGGED,
        /** {@code forceCombatWhileTagged} flipped the player because an admin applied a tag. */
        FORCE_COMBAT_ADMIN_TAG,
        /** {@code forceCombatWhileTagged} flipped the player because they logged in still tagged. */
        FORCE_COMBAT_ON_LOGIN,
        /** {@code restoreModeAfterTag} is returning the player to the mode they held before a force flip. */
        TAG_EXPIRED_RESTORE,
        /** {@code defaultCombatMode} is being applied to a player joining for the first time. */
        INITIAL_ASSIGNMENT,
        /** A delayed toggle warm-up completed and is committing the requested mode. */
        WARMUP_COMMIT,
        /** {@code resetModeOnJoin} is resetting the player's mode on login. */
        JOIN_RESET,
        /** An administrator ran a group bulk mode change. */
        GROUP_BULK_SET
    }

    private final ServerPlayer serverPlayer;
    private final boolean oldCombatState;
    private final boolean newCombatState;
    private final Reason reason;

    public CombatToggleStateChangeEvent(ServerPlayer player, boolean oldCombatState, boolean newCombatState, Reason reason) {
        super(player);
        this.serverPlayer = player;
        this.oldCombatState = oldCombatState;
        this.newCombatState = newCombatState;
        this.reason = reason;
    }

    /**
     * The affected player. Combat Toggle state is server-side only, so this is always a
     * {@link ServerPlayer}; the inherited {@code getEntity()} is kept for {@code PlayerEvent}
     * compatibility but returns the same object typed as the base class.
     */
    public ServerPlayer getServerPlayer() {
        return serverPlayer;
    }

    /** The player's mode before the change. True means Combat. */
    public boolean getOldCombatState() {
        return oldCombatState;
    }

    /** True if the player is about to enter Combat mode; false if entering Peace. */
    public boolean isNewCombatState() {
        return newCombatState;
    }

    public Reason getReason() {
        return reason;
    }
}
