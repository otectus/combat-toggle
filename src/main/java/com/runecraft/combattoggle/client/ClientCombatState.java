package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.policy.EffectiveModeResult;
import net.minecraft.Util;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Client-side cache populated by {@link com.runecraft.combattoggle.common.network.S2CSyncStatePacket}.
 *
 * <p>Tracks {@code initialized} so the HUD never displays a misleading default mode before the
 * server sends the first authoritative sync packet.
 */
public final class ClientCombatState {
    private static volatile boolean initialized = false;
    private static volatile boolean preferredCombat = false;
    private static volatile boolean effectiveCombat = false;
    private static volatile long combatTagUntilMs = 0L;
    private static volatile long cooldownUntilMs = 0L;
    private static volatile long warmupUntilMs = 0L;
    private static volatile long arenaGraceUntilMs = 0L;
    private static volatile boolean pendingCombat = false;
    private static volatile boolean selfToggleAllowed = true;
    private static volatile EffectiveModeResult.OverrideKind overrideKind = EffectiveModeResult.OverrideKind.NONE;
    private static volatile String overrideLabel = "";

    private ClientCombatState() {}

    public static void update(boolean enabledIn, long tagRemainingMs, long cooldownRemainingMs) {
        update(enabledIn, enabledIn, tagRemainingMs, cooldownRemainingMs, 0L, false, 0L, true, (byte) 0, "");
    }

    public static void update(boolean enabledIn, long tagRemainingMs, long cooldownRemainingMs,
                              long warmupRemainingMs, boolean pendingCombatIn) {
        update(enabledIn, enabledIn, tagRemainingMs, cooldownRemainingMs, warmupRemainingMs,
                pendingCombatIn, 0L, true, (byte) 0, "");
    }

    public static void update(boolean preferredIn, boolean effectiveIn,
                              long tagRemainingMs, long cooldownRemainingMs,
                              long warmupRemainingMs, boolean pendingCombatIn,
                              long graceRemainingMs, boolean selfToggleAllowedIn,
                              byte overrideKindWire, String overrideLabelIn) {
        long now = Util.getMillis();
        boolean wasInit = initialized;
        boolean modeChanged = wasInit && (effectiveCombat != effectiveIn);
        boolean tagJustEnded = wasInit && combatTagUntilMs > now && tagRemainingMs <= 0;

        initialized = true;
        preferredCombat = preferredIn;
        effectiveCombat = effectiveIn;
        combatTagUntilMs = tagRemainingMs > 0 ? now + tagRemainingMs : 0L;
        cooldownUntilMs = cooldownRemainingMs > 0 ? now + cooldownRemainingMs : 0L;
        warmupUntilMs = warmupRemainingMs > 0 ? now + warmupRemainingMs : 0L;
        arenaGraceUntilMs = graceRemainingMs > 0 ? now + graceRemainingMs : 0L;
        pendingCombat = pendingCombatIn;
        selfToggleAllowed = selfToggleAllowedIn;
        overrideKind = EffectiveModeResult.OverrideKind.fromWireId(overrideKindWire);
        overrideLabel = overrideLabelIn == null ? "" : overrideLabelIn;

        if (wasInit) {
            ClientSounds.onStateUpdate(modeChanged, tagJustEnded);
        }
    }

    public static void reset() {
        initialized = false;
        preferredCombat = false;
        effectiveCombat = false;
        combatTagUntilMs = 0L;
        cooldownUntilMs = 0L;
        warmupUntilMs = 0L;
        arenaGraceUntilMs = 0L;
        pendingCombat = false;
        selfToggleAllowed = true;
        overrideKind = EffectiveModeResult.OverrideKind.NONE;
        overrideLabel = "";
        CombatHudOverlay.resetCaches();
    }

    public static boolean isInitialized() { return initialized; }
    /** Saved preference (kept as {@code isEnabled} for backwards compatibility). */
    public static boolean isEnabled() { return preferredCombat; }
    public static boolean isEffectiveCombat() { return effectiveCombat; }
    public static long getCombatTagUntilMs() { return combatTagUntilMs; }
    public static long getCooldownUntilMs() { return cooldownUntilMs; }
    public static long getWarmupUntilMs() { return warmupUntilMs; }
    public static long getArenaGraceUntilMs() { return arenaGraceUntilMs; }
    public static boolean isPendingCombat() { return pendingCombat; }
    public static boolean isSelfToggleAllowed() { return selfToggleAllowed; }
    public static EffectiveModeResult.OverrideKind getOverrideKind() { return overrideKind; }
    public static String getOverrideLabel() { return overrideLabel; }
}

@Mod.EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
final class ClientNetworkLifecycle {
    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn e) {
        ClientCombatState.reset();
        ClientHello.sendHello();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        ClientCombatState.reset();
    }
}
