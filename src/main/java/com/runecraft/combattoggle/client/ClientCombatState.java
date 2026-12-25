package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.api.CooldownSource;
import com.runecraft.combattoggle.network.C2SClientHelloPacket;
import com.runecraft.combattoggle.network.PacketHandler;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import net.minecraft.Util;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Client-side mirror of authoritative server state, fed by {@code S2CSyncStatePacket}.
 */
public final class ClientCombatState {

    private static volatile boolean initialized;
    private static volatile boolean preferredCombat;
    private static volatile boolean effectiveCombat;
    private static volatile long combatTagUntilMs;
    private static volatile long cooldownUntilMs;
    private static volatile boolean cooldownBlocksNextToggle;
    private static volatile CooldownSource cooldownSource = CooldownSource.NONE;
    private static volatile long warmupUntilMs;
    private static volatile boolean pendingCombat;
    private static volatile boolean canSelfToggle = true;
    private static volatile EffectiveModeResult.OverrideKind overrideKind = EffectiveModeResult.OverrideKind.NONE;
    private static volatile String overrideLabel = "";
    private static volatile long graceUntilMs;

    private ClientCombatState() {}

    public static void update(boolean preferredIn,
                              boolean effectiveIn,
                              long combatTagRemainingMs,
                              long cooldownRemainingMs,
                              boolean blocksNextToggle,
                              CooldownSource source,
                              long warmupRemainingMs,
                              boolean pendingCombatIn,
                              boolean canSelfToggleIn,
                              EffectiveModeResult.OverrideKind overrideKindIn,
                              String overrideLabelIn,
                              long graceRemainingMs) {
        long now = Util.getMillis();
        preferredCombat = preferredIn;
        effectiveCombat = effectiveIn;
        combatTagUntilMs = combatTagRemainingMs > 0 ? now + combatTagRemainingMs : 0L;
        cooldownUntilMs = cooldownRemainingMs > 0 ? now + cooldownRemainingMs : 0L;
        cooldownBlocksNextToggle = blocksNextToggle;
        cooldownSource = source == null ? CooldownSource.NONE : source;
        warmupUntilMs = warmupRemainingMs > 0 ? now + warmupRemainingMs : 0L;
        pendingCombat = pendingCombatIn;
        canSelfToggle = canSelfToggleIn;
        overrideKind = overrideKindIn == null ? EffectiveModeResult.OverrideKind.NONE : overrideKindIn;
        overrideLabel = overrideLabelIn == null ? "" : overrideLabelIn;
        graceUntilMs = graceRemainingMs > 0 ? now + graceRemainingMs : 0L;
        initialized = true;
    }

    public static void reset() {
        initialized = false;
        preferredCombat = false;
        effectiveCombat = false;
        combatTagUntilMs = 0L;
        cooldownUntilMs = 0L;
        cooldownBlocksNextToggle = false;
        cooldownSource = CooldownSource.NONE;
        warmupUntilMs = 0L;
        pendingCombat = false;
        canSelfToggle = true;
        overrideKind = EffectiveModeResult.OverrideKind.NONE;
        overrideLabel = "";
        graceUntilMs = 0L;
    }

    public static boolean isInitialized() { return initialized; }
    public static boolean isEnabled() { return effectiveCombat; }
    public static boolean isPreferredCombat() { return preferredCombat; }
    public static boolean isEffectiveCombat() { return effectiveCombat; }
    public static long getCombatTagUntilMs() { return combatTagUntilMs; }
    public static long getCooldownUntilMs() { return cooldownUntilMs; }
    public static boolean cooldownBlocksNextToggle() { return cooldownBlocksNextToggle; }
    public static CooldownSource getCooldownSource() { return cooldownSource; }
    public static long getWarmupUntilMs() { return warmupUntilMs; }
    public static boolean isPendingCombat() { return pendingCombat; }
    public static boolean canSelfToggle() { return canSelfToggle; }
    public static EffectiveModeResult.OverrideKind getOverrideKind() { return overrideKind; }
    public static String getOverrideLabel() { return overrideLabel; }
    public static long getGraceUntilMs() { return graceUntilMs; }

    @Mod.EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
    public static final class Lifecycle {
        @SubscribeEvent
        public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn e) {
            ClientCombatState.reset();
            String ver = ModList.get().getModContainerById(CombatToggle.MODID)
                    .map(c -> c.getModInfo().getVersion().toString())
                    .orElse("unknown");
            try {
                PacketHandler.sendToServer(new C2SClientHelloPacket(ver));
            } catch (Exception ignored) {
                // Connecting to a vanilla server without the channel: quietly skip hello.
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
            ClientCombatState.reset();
        }
    }
}
