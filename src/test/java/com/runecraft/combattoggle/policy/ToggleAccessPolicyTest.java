package com.runecraft.combattoggle.policy;

import com.runecraft.combattoggle.api.CooldownScope;
import com.runecraft.combattoggle.api.GroupModePolicy;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ToggleAccessPolicyTest {

    @Test
    void adminOnlyAlwaysDeniesSelfToggleEvenWithPermissionFlag() {
        assertFalse(TogglePolicy.isSelfToggleAllowed(ToggleAccessPolicy.ADMIN_ONLY, true));
        assertFalse(TogglePolicy.isSelfToggleAllowed(ToggleAccessPolicy.ADMIN_ONLY, false));
    }

    @Test
    void selfServiceAndPermissionGatedFollowResolvedPermission() {
        assertTrue(TogglePolicy.isSelfToggleAllowed(ToggleAccessPolicy.SELF_SERVICE, true));
        assertFalse(TogglePolicy.isSelfToggleAllowed(ToggleAccessPolicy.SELF_SERVICE, false));
        assertTrue(TogglePolicy.isSelfToggleAllowed(ToggleAccessPolicy.PERMISSION_GATED, true));
        assertFalse(TogglePolicy.isSelfToggleAllowed(ToggleAccessPolicy.PERMISSION_GATED, false));
    }

    @Test
    void authorizationAndDimensionTakePrecedenceBeforeGuards() {
        PolicySettings settings = PolicySettings.defaults();
        assertEquals(TogglePolicy.Gate.DENIED_POLICY,
                TogglePolicy.evaluate(false, true, false, CooldownState.NONE, settings,
                        TogglePolicy.Bypass.NONE, false, true));
        assertEquals(TogglePolicy.Gate.DENIED_DIMENSION,
                TogglePolicy.evaluate(false, true, false, CooldownState.NONE, settings,
                        TogglePolicy.Bypass.NONE, true, false));
    }

    @Test
    void adminBypassRespectsSeparateTagAndCooldownFlags() {
        PolicySettings noTagBypass = new PolicySettings(
                600, 30, true, true, false, true, false, true, CooldownScope.PEACE_ONLY, true, false,
                false, true, true, -1, -1,
                ToggleAccessPolicy.SELF_SERVICE, false, false, true, GroupModePolicy.INDIVIDUAL_OPT_IN);
        TogglePolicy.Bypass bypass = TogglePolicy.Bypass.forAdmin(true, noTagBypass);
        assertFalse(bypass.skipTagGuard());
        assertTrue(bypass.skipCooldown());

        assertEquals(TogglePolicy.Gate.DENIED_TAGGED,
                TogglePolicy.evaluate(true, false, true, CooldownState.NONE, noTagBypass, bypass));
    }
}
