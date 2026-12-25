package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.api.ToggleDirection;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.CooldownState;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.PolicySettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Server-to-client state sync (protocol v5).
 *
 * <p>Carries both preferred and effective mode, active zone/group override cause and label,
 * self-toggle permission flag, and clamped countdowns so the HUD never misrepresents policy.
 */
public final class S2CSyncStatePacket {

    public static final int MAX_SECONDS = 86_400;
    public static final int MAX_LABEL_LENGTH = 64;

    public final boolean enabled; // preferred (saved) mode
    public final boolean effectiveCombat;
    public final long combatTagRemainingMs;
    public final long cooldownRemainingMs;
    public final boolean cooldownBlocksNextToggle;
    public final CooldownSource cooldownSource;
    public final long warmupRemainingMs;
    public final boolean pendingCombat;
    public final boolean canSelfToggle;
    public final EffectiveModeResult.OverrideKind overrideKind;
    public final String overrideLabel;
    public final long graceRemainingMs;

    public S2CSyncStatePacket(boolean preferredCombat,
                              boolean effectiveCombat,
                              long combatTagRemainingMs,
                              long cooldownRemainingMs,
                              boolean cooldownBlocksNextToggle,
                              CooldownSource cooldownSource,
                              long warmupRemainingMs,
                              boolean pendingCombat,
                              boolean canSelfToggle,
                              EffectiveModeResult.OverrideKind overrideKind,
                              String overrideLabel,
                              long graceRemainingMs) {
        this.enabled = preferredCombat;
        this.effectiveCombat = effectiveCombat;
        this.combatTagRemainingMs = Math.max(0L, combatTagRemainingMs);
        this.cooldownRemainingMs = Math.max(0L, cooldownRemainingMs);
        this.cooldownBlocksNextToggle = cooldownBlocksNextToggle;
        this.cooldownSource = cooldownSource == null ? CooldownSource.NONE : cooldownSource;
        this.warmupRemainingMs = Math.max(0L, warmupRemainingMs);
        this.pendingCombat = pendingCombat;
        this.canSelfToggle = canSelfToggle;
        this.overrideKind = overrideKind == null ? EffectiveModeResult.OverrideKind.NONE : overrideKind;
        String lbl = overrideLabel == null ? "" : overrideLabel.trim();
        this.overrideLabel = lbl.length() > MAX_LABEL_LENGTH ? lbl.substring(0, MAX_LABEL_LENGTH) : lbl;
        this.graceRemainingMs = Math.max(0L, graceRemainingMs);
    }

    /** Builds the packet from authoritative state, resolving cooldown once. */
    public static S2CSyncStatePacket of(CombatToggleData data,
                                        EffectiveModeResult eff,
                                        boolean canSelfToggle,
                                        long nowTick,
                                        PolicySettings policy) {
        CooldownState cooldown = data.resolveCooldown(nowTick, policy);
        ToggleDirection next = ToggleDirection.nextFor(data.isEnabled());
        long graceTicks = Math.max(
                data.getRespawnProtectionRemainingTicks(nowTick),
                data.getArenaGraceRemainingTicks(nowTick));

        return new S2CSyncStatePacket(
                data.isEnabled(),
                eff.effectiveCombat(),
                data.getCombatTagRemainingMs(nowTick),
                cooldown.dominantRemainingMs(),
                cooldown.blocks(policy.cooldownScope(), next),
                cooldown.dominantSource(),
                data.getPendingRemainingTicks(nowTick) * CombatToggleData.MS_PER_TICK,
                data.isPendingModeCombat(),
                canSelfToggle,
                eff.overrideKind(),
                eff.label() == null ? "" : eff.label(),
                graceTicks * CombatToggleData.MS_PER_TICK);
    }

    public static void encode(S2CSyncStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.enabled);
        buf.writeBoolean(msg.effectiveCombat);
        buf.writeVarInt(msToSecondsCeil(msg.combatTagRemainingMs));
        buf.writeVarInt(msToSecondsCeil(msg.cooldownRemainingMs));
        buf.writeBoolean(msg.cooldownBlocksNextToggle);
        buf.writeByte(msg.cooldownSource.ordinal());
        buf.writeVarInt(msToSecondsCeil(msg.warmupRemainingMs));
        buf.writeBoolean(msg.pendingCombat);
        buf.writeBoolean(msg.canSelfToggle);
        buf.writeByte(msg.overrideKind.wireId());
        buf.writeUtf(msg.overrideLabel, MAX_LABEL_LENGTH);
        buf.writeVarInt(msToSecondsCeil(msg.graceRemainingMs));
    }

    public static S2CSyncStatePacket decode(FriendlyByteBuf buf) {
        boolean preferred = buf.readBoolean();
        boolean effective = buf.readBoolean();
        long tagMs = clampSeconds(buf.readVarInt()) * 1000L;
        long cooldownMs = clampSeconds(buf.readVarInt()) * 1000L;
        boolean blocks = buf.readBoolean();
        int sourceOrdinal = buf.readByte();
        CooldownSource[] sources = CooldownSource.values();
        CooldownSource source = sourceOrdinal >= 0 && sourceOrdinal < sources.length
                ? sources[sourceOrdinal]
                : CooldownSource.NONE;
        long warmupMs = clampSeconds(buf.readVarInt()) * 1000L;
        boolean pendingCombat = buf.readBoolean();
        boolean canSelfToggle = buf.readBoolean();
        EffectiveModeResult.OverrideKind overrideKind = EffectiveModeResult.OverrideKind.fromWireId(buf.readByte());
        String label = buf.readUtf(MAX_LABEL_LENGTH);
        long graceMs = clampSeconds(buf.readVarInt()) * 1000L;

        return new S2CSyncStatePacket(
                preferred, effective, tagMs, cooldownMs, blocks, source,
                warmupMs, pendingCombat, canSelfToggle, overrideKind, label, graceMs);
    }

    public static void handle(S2CSyncStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.runecraft.combattoggle.client.ClientPacketHandler.handleSync(msg));
    }

    public static int msToSecondsCeil(long ms) {
        if (ms <= 0L) return 0;
        long sec = (ms + 999L) / 1000L;
        return sec > MAX_SECONDS ? MAX_SECONDS : (int) sec;
    }

    public static int clampSeconds(int seconds) {
        if (seconds < 0) return 0;
        return Math.min(seconds, MAX_SECONDS);
    }
}
