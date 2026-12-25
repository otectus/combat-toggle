package com.runecraft.combattoggle.api.event;

import com.runecraft.combattoggle.api.ChangeCause;
import com.runecraft.combattoggle.api.CombatMode;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Cancelable;

/**
 * Fired on the Forge event bus around every Combat Toggle mode change, whatever triggered it.
 *
 * <p>{@link Pre} is cancellable, which is the hook region, minigame, and claims mods want: veto the
 * change and Combat Toggle tells the player it was refused, leaving state untouched. {@link Post}
 * fires only after the change has actually been applied and synced.
 */
public abstract class CombatModeChangeEvent extends PlayerEvent {

    private final CombatMode from;
    private final CombatMode to;
    private final ChangeCause cause;

    protected CombatModeChangeEvent(Player player, CombatMode from, CombatMode to, ChangeCause cause) {
        super(player);
        this.from = from;
        this.to = to;
        this.cause = cause;
    }

    public CombatMode getFrom() { return from; }

    public CombatMode getTo() { return to; }

    public ChangeCause getCause() { return cause; }

    /**
     * Cancellable pre-change event. Cancelling leaves the player's mode untouched; the player is told
     * the change was blocked by another mod.
     */
    @Cancelable
    public static class Pre extends CombatModeChangeEvent {
        public Pre(Player player, CombatMode from, CombatMode to, ChangeCause cause) {
            super(player, from, to, cause);
        }
    }

    /** Fired after the mode change has been applied, teams updated, and the client synced. */
    public static class Post extends CombatModeChangeEvent {
        public Post(Player player, CombatMode from, CombatMode to, ChangeCause cause) {
            super(player, from, to, cause);
        }
    }
}
