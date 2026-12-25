package com.runecraft.combattoggle.api;

import java.util.Optional;

/**
 * Immutable read-only view of a resolved player group/team identity.
 *
 * @param providerId           provider slug (e.g. {@code "ct"}, {@code "vanilla"}, {@code "ftbteams"})
 * @param groupId              stable group identifier within the provider
 * @param displayName          human-readable display name
 * @param friendlyFireOverride explicit per-group friendly-fire override, or empty to inherit server default
 * @param policyMode           effective mode overlay when {@link GroupModePolicy#GROUP_CONTROLLED} is enabled
 */
public record GroupInfo(
        String providerId,
        String groupId,
        String displayName,
        Optional<Boolean> friendlyFireOverride,
        GroupPolicyMode policyMode
) {
    public GroupInfo {
        friendlyFireOverride = friendlyFireOverride == null ? Optional.empty() : friendlyFireOverride;
        policyMode = policyMode == null ? GroupPolicyMode.INDIVIDUAL : policyMode;
    }

    /** Canonical stable ID across providers ({@code providerId:groupId}). */
    public String qualifiedId() {
        return providerId + ":" + groupId;
    }
}
