package com.runecraft.combattoggle.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server-to-client state sync (protocol v3).
 *
 * <p>Wire format (packed bitflags for compactness, ~7 bytes in normal open-world play):
 * {@code byte flags | varInt tagSec | varInt cooldownSec | varInt warmupSec [| varInt graceSec] [| byte overrideKind | utf(64) overrideLabel]}
 *
 * <p>All duration varints are clamped to {@link #MAX_SECONDS} on both encode and decode, and
 * {@code overrideLabel} is bounded to {@link #MAX_LABEL_LENGTH} characters.
 */
public final class S2CSyncStatePacket {

    public static final int MAX_SECONDS = 86_400;
    public static final int MAX_LABEL_LENGTH = 64;

    private static final int FLAG_PREFERRED_COMBAT = 1 << 0;
    private static final int FLAG_EFFECTIVE_COMBAT = 1 << 1;
    private static final int FLAG_PENDING_COMBAT   = 1 << 2;
    private static final int FLAG_SELF_TOGGLE_OK   = 1 << 3;
    private static final int FLAG_HAS_OVERRIDE     = 1 << 4;
    private static final int FLAG_HAS_GRACE        = 1 << 5;

    /** Saved player preference (kept as {@code enabled} for 2.0.0 source compatibility). */
    public final boolean enabled;
    /** Effective PvP state at current location & policy. */
    public final boolean effectiveCombat;
    public final long combatTagRemainingMs;
    public final long cooldownRemainingMs;
    public final long warmupRemainingMs;
    public final boolean pendingCombat;
    public final long arenaGraceRemainingMs;
    public final boolean selfToggleAllowed;
    public final byte overrideKind;
    public final String overrideLabel;

    public S2CSyncStatePacket(boolean enabled, long combatTagRemainingMs, long cooldownRemainingMs) {
        this(enabled, enabled, combatTagRemainingMs, cooldownRemainingMs, 0L, false, 0L, true, (byte) 0, "");
    }

    public S2CSyncStatePacket(boolean enabled, long combatTagRemainingMs, long cooldownRemainingMs,
                              long warmupRemainingMs, boolean pendingCombat) {
        this(enabled, enabled, combatTagRemainingMs, cooldownRemainingMs, warmupRemainingMs,
                pendingCombat, 0L, true, (byte) 0, "");
    }

    public S2CSyncStatePacket(boolean enabled, boolean effectiveCombat,
                              long combatTagRemainingMs, long cooldownRemainingMs,
                              long warmupRemainingMs, boolean pendingCombat,
                              long arenaGraceRemainingMs, boolean selfToggleAllowed,
                              byte overrideKind, String overrideLabel) {
        this.enabled = enabled;
        this.effectiveCombat = effectiveCombat;
        this.combatTagRemainingMs = combatTagRemainingMs;
        this.cooldownRemainingMs = cooldownRemainingMs;
        this.warmupRemainingMs = warmupRemainingMs;
        this.pendingCombat = pendingCombat;
        this.arenaGraceRemainingMs = arenaGraceRemainingMs;
        this.selfToggleAllowed = selfToggleAllowed;
        this.overrideKind = overrideKind;
        String clean = overrideLabel == null ? "" : overrideLabel;
        this.overrideLabel = clean.length() > MAX_LABEL_LENGTH ? clean.substring(0, MAX_LABEL_LENGTH) : clean;
    }

    public static void encode(S2CSyncStatePacket msg, FriendlyByteBuf buf) {
        int graceSec = msToSecondsCeil(msg.arenaGraceRemainingMs);
        boolean hasOverride = msg.overrideKind != 0;
        boolean hasGrace = graceSec > 0;

        int flags = 0;
        if (msg.enabled) flags |= FLAG_PREFERRED_COMBAT;
        if (msg.effectiveCombat) flags |= FLAG_EFFECTIVE_COMBAT;
        if (msg.pendingCombat) flags |= FLAG_PENDING_COMBAT;
        if (msg.selfToggleAllowed) flags |= FLAG_SELF_TOGGLE_OK;
        if (hasOverride) flags |= FLAG_HAS_OVERRIDE;
        if (hasGrace) flags |= FLAG_HAS_GRACE;

        buf.writeByte(flags);
        buf.writeVarInt(msToSecondsCeil(msg.combatTagRemainingMs));
        buf.writeVarInt(msToSecondsCeil(msg.cooldownRemainingMs));
        buf.writeVarInt(msToSecondsCeil(msg.warmupRemainingMs));
        if (hasGrace) {
            buf.writeVarInt(graceSec);
        }
        if (hasOverride) {
            buf.writeByte(msg.overrideKind);
            buf.writeUtf(msg.overrideLabel, MAX_LABEL_LENGTH);
        }
    }

    public static S2CSyncStatePacket decode(FriendlyByteBuf buf) {
        int flags = buf.readUnsignedByte();
        boolean preferred = (flags & FLAG_PREFERRED_COMBAT) != 0;
        boolean effective = (flags & FLAG_EFFECTIVE_COMBAT) != 0;
        boolean pendingCombat = (flags & FLAG_PENDING_COMBAT) != 0;
        boolean selfToggleAllowed = (flags & FLAG_SELF_TOGGLE_OK) != 0;
        boolean hasOverride = (flags & FLAG_HAS_OVERRIDE) != 0;
        boolean hasGrace = (flags & FLAG_HAS_GRACE) != 0;

        long tagMs = clampSeconds(buf.readVarInt()) * 1000L;
        long cdMs = clampSeconds(buf.readVarInt()) * 1000L;
        long warmupMs = clampSeconds(buf.readVarInt()) * 1000L;
        long graceMs = hasGrace ? clampSeconds(buf.readVarInt()) * 1000L : 0L;
        byte overrideKind = hasOverride ? buf.readByte() : 0;
        String overrideLabel = hasOverride ? buf.readUtf(MAX_LABEL_LENGTH) : "";

        return new S2CSyncStatePacket(preferred, effective, tagMs, cdMs, warmupMs, pendingCombat,
                graceMs, selfToggleAllowed, overrideKind, overrideLabel);
    }

    public static void handle(S2CSyncStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() ->
                com.runecraft.combattoggle.client.ClientCombatState.update(
                        msg.enabled, msg.effectiveCombat,
                        msg.combatTagRemainingMs, msg.cooldownRemainingMs,
                        msg.warmupRemainingMs, msg.pendingCombat,
                        msg.arenaGraceRemainingMs, msg.selfToggleAllowed,
                        msg.overrideKind, msg.overrideLabel));
        c.setPacketHandled(true);
    }

    static int msToSecondsCeil(long ms) {
        if (ms <= 0L) return 0;
        long sec = (ms + 999L) / 1000L;
        return sec > MAX_SECONDS ? MAX_SECONDS : (int) sec;
    }

    static int clampSeconds(int seconds) {
        if (seconds < 0) return 0;
        return Math.min(seconds, MAX_SECONDS);
    }
}
