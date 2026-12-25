package com.runecraft.combattoggle.api.event;

import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Cancelable;

/**
 * Fired before a combat tag is applied to a player. Cancel to suppress the tag entirely, or adjust
 * {@link #setDurationTicks} to lengthen or shorten it — a safe-zone mod might zero it, an arena mod
 * might double it.
 *
 * <p>Not fired for admin {@code /combattoggle tag}, which is an explicit operator instruction.
 */
@Cancelable
public class CombatTagEvent extends PlayerEvent {

    private final boolean attacker;
    private final Player other;
    private long durationTicks;

    /**
     * @param player   the player being tagged
     * @param other    the other party in the exchange, or null when there isn't one
     * @param attacker true if {@code player} dealt the damage, false if they received it
     */
    public CombatTagEvent(Player player, Player other, boolean attacker, long durationTicks) {
        super(player);
        this.other = other;
        this.attacker = attacker;
        this.durationTicks = durationTicks;
    }

    /** The other party in the exchange. May be null. */
    public Player getOther() { return other; }

    /** True when the tagged player is the one who dealt the damage. */
    public boolean isAttacker() { return attacker; }

    public long getDurationTicks() { return durationTicks; }

    /** Values &lt;= 0 suppress the tag, exactly like cancelling. */
    public void setDurationTicks(long durationTicks) { this.durationTicks = durationTicks; }
}
