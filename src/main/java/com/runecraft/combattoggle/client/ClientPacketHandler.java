package com.runecraft.combattoggle.client;

import com.runecraft.combattoggle.network.S2CSyncStatePacket;

/**
 * Client-only landing point for incoming packets reached via {@code DistExecutor}.
 */
public final class ClientPacketHandler {

    private ClientPacketHandler() {}

    public static void handleSync(S2CSyncStatePacket msg) {
        ClientCombatState.update(
                msg.enabled,
                msg.effectiveCombat,
                msg.combatTagRemainingMs,
                msg.cooldownRemainingMs,
                msg.cooldownBlocksNextToggle,
                msg.cooldownSource,
                msg.warmupRemainingMs,
                msg.pendingCombat,
                msg.canSelfToggle,
                msg.overrideKind,
                msg.overrideLabel,
                msg.graceRemainingMs);
    }
}
