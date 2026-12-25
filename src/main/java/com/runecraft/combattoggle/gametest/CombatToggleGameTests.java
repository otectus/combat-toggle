package com.runecraft.combattoggle.gametest;

import com.mojang.authlib.GameProfile;
import com.runecraft.combattoggle.api.ChangeCause;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.api.event.PvpBlockedEvent;
import com.runecraft.combattoggle.common.ServerRules;
import com.runecraft.combattoggle.common.data.CombatToggleData;
import com.runecraft.combattoggle.server.CombatLogBody;
import com.runecraft.combattoggle.server.CombatLogBodyData;
import com.runecraft.combattoggle.server.TeamManager;
import com.runecraft.combattoggle.server.ToggleService;
import com.runecraft.combattoggle.server.group.GroupSavedData;
import com.runecraft.combattoggle.server.group.ManagedGroup;
import com.runecraft.combattoggle.server.region.CombatRegion;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.server.region.RegionRule;
import com.runecraft.combattoggle.util.GameClock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * In-game verification suite for Forge 1.19.2 ({@code ./gradlew runGameTestServer}).
 *
 * <p>Uses a non-FakePlayer {@link TestServerPlayer} subclass with a no-op connection so production
 * {@link FakePlayer} exclusion remains active and verified alongside real PvP enforcement, arenas,
 * groups, pet/horse protection, wolf target suppression, upstream cancellation ordering, and
 * {@code KEEP_BODY} safety.
 */
@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
public final class CombatToggleGameTests {

    private CombatToggleGameTests() {}

    private static final String TEMPLATE = "ct_flat_5x5";

    private record Attempt(boolean allowed, List<PvpBlockedEvent> blocked) {
        PvpBlockedEvent.Reason reason() {
            return blocked.isEmpty() ? null : blocked.get(0).getReason();
        }
    }

    // ----- 2.0.0 baseline matrix (preserved + upgraded)

    @GameTest(template = TEMPLATE)
    public static void pvpBlockedWhenVictimInPeace(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_1", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_1", false, 3, 1, 3);
        try {
            Attempt attempt = attack(attacker, victim);
            checkNot(attempt.allowed(), "expected the hit on a Peace victim to be refused");
            check(attempt.reason() == PvpBlockedEvent.Reason.VICTIM_PEACE,
                    "expected VICTIM_PEACE, got " + attempt.reason());
            checkNot(CombatToggleData.get(victim).isTagged(now(helper)),
                    "a refused hit must not tag the victim");
        } finally {
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void pvpBlockedWhenAttackerInPeace(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_2", false, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_2", true, 3, 1, 3);
        try {
            Attempt attempt = attack(attacker, victim);
            checkNot(attempt.allowed(), "a Peace attacker should not be able to land a hit");
            check(attempt.reason() == PvpBlockedEvent.Reason.ATTACKER_PEACE,
                    "expected ATTACKER_PEACE, got " + attempt.reason());
        } finally {
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void pvpAllowedAndTagsBothWhenBothInCombat(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_3", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_3", true, 3, 1, 3);
        try {
            Attempt attempt = attack(attacker, victim);
            check(attempt.allowed(), "two Combat players should be free to fight");
            check(attempt.blocked().isEmpty(), "no block should be reported");

            long tick = now(helper);
            check(CombatToggleData.get(attacker).isTagged(tick), "the attacker should be tagged");
            check(CombatToggleData.get(victim).isTagged(tick), "the victim should be tagged");
        } finally {
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void attackerOnlyModeDoesNotConscriptPeaceVictim(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerRules.Rules test = new ServerRules.Rules();
        test.requireBoth = false;
        test.tagVictimOnlyIfInCombat = true;
        ServerRules.setForTesting(test);

        ServerPlayer attacker = testPlayer(helper, "ct_atk_4", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_4", false, 3, 1, 3);
        try {
            Attempt attempt = attack(attacker, victim);
            long tick = now(helper);
            check(attempt.allowed(), "attacker-only mode should let the hit land");
            check(CombatToggleData.get(attacker).isTagged(tick), "the aggressor should be tagged");
            checkNot(CombatToggleData.get(victim).isTagged(tick), "the Peace victim must not be tagged");
            checkNot(CombatToggleData.get(victim).isEnabled(), "the Peace victim must not be flipped into Combat");
        } finally {
            cleanUp(attacker, victim);
            ServerRules.rebuildFromConfig();
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void respawnProtectionBlocksEvenBetweenCombatPlayers(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_5", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_5", true, 3, 1, 3);
        CombatToggleData.get(victim).setRespawnProtectionUntilTick(now(helper) + 200L);
        try {
            Attempt attempt = attack(attacker, victim);
            checkNot(attempt.allowed(), "respawn protection should beat any mode combination");
            check(attempt.reason() == PvpBlockedEvent.Reason.RESPAWN_PROTECTION,
                    "expected RESPAWN_PROTECTION, got " + attempt.reason());
        } finally {
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void attackingForfeitsYourOwnRespawnProtection(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_6", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_6", true, 3, 1, 3);
        CombatToggleData attackerData = CombatToggleData.get(attacker);
        attackerData.setRespawnProtectionUntilTick(now(helper) + 200L);
        try {
            check(attackerData.isRespawnProtected(now(helper)), "precondition: attacker is protected");
            attack(attacker, victim);
            checkNot(attackerData.isRespawnProtected(now(helper)),
                    "the protection window is for getting your bearings, not for a free first strike");
        } finally {
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void petProtectionBlocksHitOnPeacePlayersWolf(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_7", true, 1, 1, 1);
        ServerPlayer owner = testPlayer(helper, "ct_vic_7", false, 3, 1, 3);
        Wolf wolf = helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2));
        wolf.tame(owner);
        try {
            List<PvpBlockedEvent> blocked = whileRecording(() ->
                    wolf.hurt(DamageSource.playerAttack(attacker), 2.0F));
            check(blocked.size() >= 1, "a Peace player's wolf should not be free to kill");
            check(blocked.get(0).isIndirect(), "the block should be reported as indirect");
            check(blocked.get(0).getVictim() == owner, "the owner should be named as the victim");
        } finally {
            wolf.discard();
            cleanUp(attacker, owner);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void mountProtectionBlocksHitOnRiddenHorse(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_8", true, 1, 1, 1);
        ServerPlayer rider = testPlayer(helper, "ct_vic_8", false, 3, 1, 3);
        Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(3, 1, 3));
        rider.startRiding(horse, true);
        try {
            check(horse.hasPassenger(rider), "precondition: the rider is mounted");
            List<PvpBlockedEvent> blocked = whileRecording(() ->
                    horse.hurt(DamageSource.playerAttack(attacker), 2.0F));
            check(blocked.size() >= 1, "killing someone's mount out from under them is an attack on them");
        } finally {
            rider.stopRiding();
            horse.discard();
            cleanUp(attacker, rider);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    // ----- 2.1.0 regression & feature tests

    @GameTest(template = TEMPLATE)
    public static void vanillaPvpDisabledHonoredEvenInForcedArena(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        boolean prevPvp = level.getServer().isPvpAllowed();
        level.getServer().setPvpAllowed(false);

        BlockPos min = helper.absolutePos(new BlockPos(0, 0, 0));
        BlockPos max = helper.absolutePos(new BlockPos(4, 4, 4));
        RegionManager.add(level, new CombatRegion("gt_pvp_off_arena", min, max, RegionRule.FORCE_COMBAT, 10), "TEST");

        ServerPlayer attacker = testPlayer(helper, "ct_atk_vp", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_vp", true, 3, 1, 3);
        try {
            Attempt attempt = attack(attacker, victim);
            checkNot(attempt.allowed(), "vanilla pvp=false must never be overridden by a forced arena");
            check(attempt.reason() == PvpBlockedEvent.Reason.VANILLA_PVP_DISABLED,
                    "expected VANILLA_PVP_DISABLED, got " + attempt.reason());
        } finally {
            RegionManager.remove(level, "gt_pvp_off_arena", "TEST");
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void upstreamCancelledAttackNeverAppliesTags(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_up", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_up", true, 3, 1, 3);

        Consumer<LivingAttackEvent> claimCanceller = e -> {
            if (e.getEntity() == victim) e.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingAttackEvent.class, claimCanceller);
        try {
            Attempt attempt = attack(attacker, victim);
            checkNot(attempt.allowed(), "upstream claim cancellation must be honored");
            long tick = now(helper);
            checkNot(CombatToggleData.get(attacker).isTagged(tick), "upstream-cancelled attack must not tag attacker");
            checkNot(CombatToggleData.get(victim).isTagged(tick), "upstream-cancelled attack must not tag victim");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(claimCanceller);
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void forcedArenaSameArenaAllowsAndCrossBorderDenies(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerLevel level = helper.getLevel();
        BlockPos min = helper.absolutePos(new BlockPos(0, 0, 0));
        BlockPos max = helper.absolutePos(new BlockPos(2, 4, 4));
        RegionManager.add(level, new CombatRegion("gt_arena_1", min, max, RegionRule.FORCE_COMBAT, 10), "TEST");

        // Both saved in PEACE; attacker inside arena, victim inside arena first, then moved outside
        ServerPlayer attacker = testPlayer(helper, "ct_atk_ar", false, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_vic_ar", false, 2, 1, 2);
        try {
            Attempt inside = attack(attacker, victim);
            check(inside.allowed(), "two Peace players inside the same FORCE_COMBAT arena should fight");
            checkNot(CombatToggleData.get(attacker).isEnabled(),
                    "arena fight must not permanently flip saved Peace preference");
            checkNot(CombatToggleData.get(victim).isEnabled(),
                    "arena fight must not permanently flip victim saved Peace preference");

            // Move victim outside the arena border -> cross-border shot must be denied!
            BlockPos out = helper.absolutePos(new BlockPos(4, 1, 4));
            victim.moveTo(out.getX() + 0.5D, out.getY(), out.getZ() + 0.5D);
            Attempt cross = attack(attacker, victim);
            checkNot(cross.allowed(), "cross-border arena attack must be denied by default");
            check(cross.reason() == PvpBlockedEvent.Reason.ARENA_CROSS_BORDER,
                    "expected ARENA_CROSS_BORDER, got " + cross.reason());
        } finally {
            RegionManager.remove(level, "gt_arena_1", "TEST");
            cleanUp(attacker, victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void safeRegionBlocksBothDirections(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerLevel level = helper.getLevel();
        BlockPos min = helper.absolutePos(new BlockPos(0, 0, 0));
        BlockPos max = helper.absolutePos(new BlockPos(2, 4, 4));
        RegionManager.add(level, new CombatRegion("gt_safe_1", min, max, RegionRule.FORCE_PEACE, 10), "TEST");

        ServerPlayer inside = testPlayer(helper, "ct_safe_in", true, 1, 1, 1);
        ServerPlayer outside = testPlayer(helper, "ct_safe_out", true, 4, 1, 4);
        try {
            Attempt inToOut = attack(inside, outside);
            checkNot(inToOut.allowed(), "attacking OUT of a FORCE_PEACE region must be denied");
            check(inToOut.reason() == PvpBlockedEvent.Reason.REGION, "expected REGION, got " + inToOut.reason());

            Attempt outToIn = attack(outside, inside);
            checkNot(outToIn.allowed(), "attacking INTO a FORCE_PEACE region must be denied");
            check(outToIn.reason() == PvpBlockedEvent.Reason.REGION, "expected REGION, got " + outToIn.reason());
        } finally {
            RegionManager.remove(level, "gt_safe_1", "TEST");
            cleanUp(inside, outside);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void adminOnlyPolicyBlocksSelfToggle(GameTestHelper helper) {
        ServerRules.Rules test = new ServerRules.Rules();
        test.toggleAccessPolicy = ToggleAccessPolicy.ADMIN_ONLY;
        ServerRules.setForTesting(test);

        ServerPlayer player = testPlayer(helper, "ct_admin_only", false, 2, 1, 2);
        try {
            ToggleService.Result res = ToggleService.toggle(player, ChangeCause.KEYBIND);
            check(res.status() == ToggleService.Status.BLOCKED_PERMISSION,
                    "expected BLOCKED_PERMISSION under ADMIN_ONLY, got " + res.status());
            checkNot(CombatToggleData.get(player).isEnabled(), "mode must remain unchanged");
        } finally {
            cleanUp(player);
            ServerRules.rebuildFromConfig();
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void groupFriendlyFireDeniedAndForeignScoreboardPreserved(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        MinecraftServer server = helper.getLevel().getServer();
        Scoreboard sb = server.getScoreboard();
        PlayerTeam foreign = sb.getPlayerTeam("gt_foreign");
        if (foreign == null) foreign = sb.addPlayerTeam("gt_foreign");

        ServerPlayer a = testPlayer(helper, "ct_grp_a", true, 1, 1, 1);
        ServerPlayer b = testPlayer(helper, "ct_grp_b", true, 3, 1, 3);
        sb.addPlayerToTeam(a.getScoreboardName(), foreign);

        GroupSavedData groupData = GroupSavedData.get(server);
        ManagedGroup grp = new ManagedGroup("gt_squad", "GT Squad");
        grp.addMember(a.getUUID());
        grp.addMember(b.getUUID());
        grp.setFriendlyFireOverride(Boolean.FALSE);
        groupData.create(grp);
        try {
            // TeamManager must NOT evict player `a` from foreign team under default PRESERVE_EXISTING
            TeamManager.updatePlayerTeam(a, true);
            PlayerTeam after = sb.getPlayersTeam(a.getScoreboardName());
            check(after != null && "gt_foreign".equals(after.getName()),
                    "foreign scoreboard team must be preserved, got " + (after == null ? "null" : after.getName()));

            // Shared group with friendlyFire=false must deny PvP even when both are in Combat
            Attempt ff = attack(a, b);
            checkNot(ff.allowed(), "friendly fire must be denied within shared group");
            check(ff.reason() == PvpBlockedEvent.Reason.FRIENDLY_FIRE_DISABLED,
                    "expected FRIENDLY_FIRE_DISABLED, got " + ff.reason());
        } finally {
            groupData.delete("gt_squad");
            sb.removePlayerTeam(foreign);
            cleanUp(a, b);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    /** Explicitly verifies the 1.19.2 AbstractHorse fix (AbstractHorse does NOT implement OwnableEntity in 1.19.2). */
    @GameTest(template = TEMPLATE)
    public static void unriddenTamedHorseProtectedOn1192(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_atk_h", true, 1, 1, 1);
        ServerPlayer owner = testPlayer(helper, "ct_own_h", false, 3, 1, 3);
        Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(2, 1, 2));
        horse.tameWithName(owner);
        try {
            check(horse.getPassengers().isEmpty(), "precondition: horse is unridden");
            check(owner.getUUID().equals(horse.getOwnerUUID()), "precondition: horse is owned by Peace player");

            List<PvpBlockedEvent> blocked = whileRecording(() ->
                    horse.hurt(DamageSource.playerAttack(attacker), 2.0F));
            check(blocked.size() >= 1, "unridden tamed horse of Peace owner must be protected on 1.19.2");
            check(blocked.get(0).getVictim() == owner, "owner should be resolved from AbstractHorse#getOwnerUUID");
        } finally {
            horse.discard();
            cleanUp(attacker, owner);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void wolfPvpTargetingSuppressedWhilePveTargetingPreserved(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer owner = testPlayer(helper, "ct_wolf_own", true, 1, 1, 1);
        ServerPlayer peaceTarget = testPlayer(helper, "ct_wolf_vic", false, 3, 1, 3);
        Wolf wolf = helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2));
        wolf.tame(owner);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 3));
        try {
            // Attempting to target a Peace player must be suppressed!
            wolf.setTarget(peaceTarget);
            check(wolf.getTarget() == null, "tamed wolf must not acquire a Peace player as PvP target");

            // Attempting to target a PvE hostile zombie must remain completely allowed!
            wolf.setTarget(zombie);
            check(wolf.getTarget() == zombie, "tamed wolf must remain free to target hostile PvE mobs");
        } finally {
            wolf.discard();
            zombie.discard();
            cleanUp(owner, peaceTarget);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void fakePlayerAttackerDeferredToVanilla(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerLevel level = helper.getLevel();
        FakePlayer fake = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ct_fake_deployer"));
        ServerPlayer victim = testPlayer(helper, "ct_fake_vic", false, 3, 1, 3);
        try {
            Attempt attempt = attack(fake, victim);
            check(attempt.allowed(), "FakePlayer attacks must defer to vanilla rather than impersonating human PvP");
            check(attempt.blocked().isEmpty(), "FakePlayer must not emit PvpBlockedEvent");
        } finally {
            cleanUp(victim);
            restorePvp(helper, prevPvp);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void keepBodySkipsWhenKeepInventoryTrue(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GameRules.BooleanValue rule = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean prevKeep = rule.get();
        rule.set(true, level.getServer());

        ServerPlayer player = testPlayer(helper, "ct_body_ki", true, 2, 1, 2);
        player.getInventory().add(new ItemStack(Items.DIAMOND, 4));
        try {
            CombatLogBody.spawnFor(player, 200L);
            check(CombatLogBodyData.get(level.getServer()).get(player.getUUID()) == null,
                    "KEEP_BODY must not spawn or steal items when keepInventory=true");
            check(!player.getInventory().isEmpty(), "player inventory must remain intact under keepInventory=true");
        } finally {
            rule.set(prevKeep, level.getServer());
            cleanUp(player);
        }
        helper.succeed();
    }

    // ----- helpers

    private static boolean enablePvp(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        boolean prev = server.isPvpAllowed();
        server.setPvpAllowed(true);
        return prev;
    }

    private static void restorePvp(GameTestHelper helper, boolean prev) {
        helper.getLevel().getServer().setPvpAllowed(prev);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(message);
    }

    private static void checkNot(boolean condition, String message) {
        check(!condition, message);
    }

    private static long now(GameTestHelper helper) {
        return GameClock.now(helper.getLevel());
    }

    private static final class NoOpConnection extends Connection {
        NoOpConnection() {
            super(PacketFlow.SERVERBOUND);
        }
    }

    private static final class NoOpPacketListener extends ServerGamePacketListenerImpl {
        NoOpPacketListener(MinecraftServer server, ServerPlayer player) {
            super(server, new NoOpConnection(), player);
        }

        @Override
        public void send(Packet<?> packet) {
            // no-op in headless GameTest
        }

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
            // no-op in headless GameTest
        }
    }

    /** Real ServerPlayer (not FakePlayer!) with no-op connection for honest GameTest coverage. */
    private static final class TestServerPlayer extends ServerPlayer {
        TestServerPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
            super(server, level, profile, null);
            this.connection = new NoOpPacketListener(server, this);
        }

        @Override
        public boolean isInvulnerableTo(DamageSource source) {
            return false;
        }

        @Override
        public boolean canHarmPlayer(Player other) {
            return true;
        }
    }

    private static ServerPlayer testPlayer(GameTestHelper helper, String name, boolean combat,
                                           int x, int y, int z) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("ct-gametest-" + name).getBytes()), name);
        TestServerPlayer player = new TestServerPlayer(level.getServer(), level, profile);

        BlockPos pos = helper.absolutePos(new BlockPos(x, y, z));
        player.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
        player.setHealth(player.getMaxHealth());
        level.addFreshEntity(player);

        CombatToggleData data = CombatToggleData.get(player);
        data.setEnabled(combat);
        data.setPreTagEnabled(combat);
        data.clearTag();
        data.resetCooldown();
        data.clearRespawnProtection();
        data.clearArenaGrace();
        data.clearPendingMode();
        return player;
    }

    private static void cleanUp(ServerPlayer... players) {
        for (ServerPlayer p : players) {
            if (p != null) p.discard();
        }
    }

    private static Attempt attack(ServerPlayer attacker, LivingEntity victim) {
        List<PvpBlockedEvent> seen = new ArrayList<>();
        boolean allowed;
        Consumer<PvpBlockedEvent> listener = seen::add;
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PvpBlockedEvent.class, listener);
        try {
            DamageSource source = DamageSource.playerAttack(attacker);
            allowed = victim instanceof Player
                    ? ForgeHooks.onPlayerAttack(victim, source, 4.0F)
                    : ForgeHooks.onLivingAttack(victim, source, 4.0F);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        return new Attempt(allowed, seen);
    }

    private static List<PvpBlockedEvent> whileRecording(Runnable action) {
        List<PvpBlockedEvent> seen = new ArrayList<>();
        Consumer<PvpBlockedEvent> listener = seen::add;
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PvpBlockedEvent.class, listener);
        try {
            action.run();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        return seen;
    }
}
