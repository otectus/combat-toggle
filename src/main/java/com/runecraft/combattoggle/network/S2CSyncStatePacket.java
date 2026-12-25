package com.runecraft.combattoggle.network;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.api.ToggleDirection;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.CooldownState;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.policy.PolicySettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Server-to-client state sync payload (protocol v5).
 *
 * <p>Carries preferred mode, effective mode, bounded millisecond remainders, cooldown source,
 * override kind &amp; label, and self-toggle permission flag.
 */
public final class S2CSyncStatePacket implements CustomPacketPayload {

    public static final Type<S2CSyncStatePacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "sync_state"));

    public static final long MAX_REMAINING_MS = 86_400_000L;
    public static final int MAX_LABEL_LEN = 64;

    private static final int FLAG_PREFERRED_COMBAT = 1 << 0;
    private static final int FLAG_EFFECTIVE_COMBAT = 1 << 1;
    private static final int FLAG_CD_BLOCKS_NEXT   = 1 << 2;
    private static final int FLAG_CAN_SELF_TOGGLE  = 1 << 3;
    private static final int FLAG_PENDING_COMBAT   = 1 << 4;

    public static final StreamCodec<FriendlyByteBuf, S2CSyncStatePacket> STREAM_CODEC =
            StreamCodec.of(S2CSyncStatePacket::encode, S2CSyncStatePacket::decode);

    public final boolean enabled;
    public final boolean effectiveCombat;
    public final long combatTagRemainingMs;
    public final long cooldownRemainingMs;
    public final boolean cooldownBlocksNextToggle;
    public final CooldownSource cooldownSource;
    public final boolean canSelfToggle;
    public final long warmupRemainingMs;
    public final boolean pendingCombat;
    public final long graceRemainingMs;
    public final EffectiveModeResult.OverrideKind overrideKind;
    public final String overrideLabel;

    public S2CSyncStatePacket(boolean enabled,
                              boolean effectiveCombat,
                              long combatTagRemainingMs,
                              long cooldownRemainingMs,
                              boolean cooldownBlocksNextToggle,
                              CooldownSource cooldownSource,
                              boolean canSelfToggle,
                              long warmupRemainingMs,
                              boolean pendingCombat,
                              long graceRemainingMs,
                              EffectiveModeResult.OverrideKind overrideKind,
                              String overrideLabel) {
        this.enabled = enabled;
        this.effectiveCombat = effectiveCombat;
        this.combatTagRemainingMs = clamp(combatTagRemainingMs);
        this.cooldownRemainingMs = clamp(cooldownRemainingMs);
        this.cooldownBlocksNextToggle = cooldownBlocksNextToggle;
        this.cooldownSource = cooldownSource == null ? CooldownSource.NONE : cooldownSource;
        this.canSelfToggle = canSelfToggle;
        this.warmupRemainingMs = clamp(warmupRemainingMs);
        this.pendingCombat = pendingCombat;
        this.graceRemainingMs = clamp(graceRemainingMs);
        this.overrideKind = overrideKind == null ? EffectiveModeResult.OverrideKind.NONE : overrideKind;
        String clean = overrideLabel == null ? "" : overrideLabel;
        this.overrideLabel = clean.length() > MAX_LABEL_LEN ? clean.substring(0, MAX_LABEL_LEN) : clean;
    }

    public static S2CSyncStatePacket of(CombatToggleData data,
                                        EffectiveModeResult eff,
                                        boolean canSelfToggle,
                                        long nowTick,
                                        PolicySettings policy) {
        CooldownState cd = data.resolveCooldown(nowTick, policy);
        ToggleDirection nextDir = data.isEnabled() ? ToggleDirection.TO_PEACE : ToggleDirection.TO_COMBAT;
        boolean blocksNext = cd.blocks(policy.cooldownScope(), nextDir);
        return new S2CSyncStatePacket(
                data.isEnabled(),
                eff.effectiveCombat(),
                data.getCombatTagRemainingMs(nowTick),
                cd.dominantRemainingMs(),
                blocksNext,
                cd.dominantSource(),
                canSelfToggle,
                data.getPendingRemainingTicks(nowTick) * CombatToggleData.MS_PER_TICK,
                data.isPendingModeCombat(),
                data.getArenaGraceRemainingTicks(nowTick) * CombatToggleData.MS_PER_TICK,
                eff.overrideKind(),
                eff.label() != null ? eff.label() : ""
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, S2CSyncStatePacket msg) {
        int flags = 0;
        if (msg.enabled) flags |= FLAG_PREFERRED_COMBAT;
        if (msg.effectiveCombat) flags |= FLAG_EFFECTIVE_COMBAT;
        if (msg.cooldownBlocksNextToggle) flags |= FLAG_CD_BLOCKS_NEXT;
        if (msg.canSelfToggle) flags |= FLAG_CAN_SELF_TOGGLE;
        if (msg.pendingCombat) flags |= FLAG_PENDING_COMBAT;

        buf.writeByte(flags);
        buf.writeByte(msg.cooldownSource.ordinal());
        buf.writeVarLong(msg.combatTagRemainingMs);
        buf.writeVarLong(msg.cooldownRemainingMs);
        buf.writeVarLong(msg.warmupRemainingMs);
        buf.writeVarLong(msg.graceRemainingMs);
        buf.writeByte(msg.overrideKind.wireId());
        buf.writeUtf(msg.overrideLabel, MAX_LABEL_LEN);
    }

    public static S2CSyncStatePacket decode(FriendlyByteBuf buf) {
        int flags = buf.readUnsignedByte();
        boolean enabled = (flags & FLAG_PREFERRED_COMBAT) != 0;
        boolean effective = (flags & FLAG_EFFECTIVE_COMBAT) != 0;
        boolean cdBlocks = (flags & FLAG_CD_BLOCKS_NEXT) != 0;
        boolean canSelf = (flags & FLAG_CAN_SELF_TOGGLE) != 0;
        boolean pendingCombat = (flags & FLAG_PENDING_COMBAT) != 0;

        int srcOrd = buf.readUnsignedByte();
        CooldownSource[] sources = CooldownSource.values();
        CooldownSource src = (srcOrd >= 0 && srcOrd < sources.length) ? sources[srcOrd] : CooldownSource.NONE;

        long tagMs = clamp(buf.readVarLong());
        long cdMs = clamp(buf.readVarLong());
        long warmupMs = clamp(buf.readVarLong());
        long graceMs = clamp(buf.readVarLong());
        EffectiveModeResult.OverrideKind kind = EffectiveModeResult.OverrideKind.fromWireId(buf.readByte());
        String label = buf.readUtf(MAX_LABEL_LEN);

        return new S2CSyncStatePacket(enabled, effective, tagMs, cdMs, cdBlocks, src, canSelf,
                warmupMs, pendingCombat, graceMs, kind, label);
    }

    public static void handle(S2CSyncStatePacket msg, IPayloadContext ctx) {
        com.runecraft.combattoggle.client.ClientPacketHandler.handleSync(msg);
    }

    private static long clamp(long ms) {
        if (ms <= 0L) return 0L;
        return Math.min(ms, MAX_REMAINING_MS);
    }
}
