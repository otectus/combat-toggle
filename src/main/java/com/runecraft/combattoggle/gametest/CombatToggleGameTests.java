package com.runecraft.combattoggle.gametest;

import com.mojang.authlib.GameProfile;
import com.runecraft.combattoggle.api.DenialReason;
import com.runecraft.combattoggle.api.ModeChangeOutcome;
import com.runecraft.combattoggle.api.ModeChangeResult;
import com.runecraft.combattoggle.api.RegionPolicy;
import com.runecraft.combattoggle.api.ToggleAccessPolicy;
import com.runecraft.combattoggle.api.events.CombatToggleStateChangeEvent;
import com.runecraft.combattoggle.api.events.PvpBlockedEvent;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.config.ServerSettings;
import com.runecraft.combattoggle.data.CombatToggleData;
import com.runecraft.combattoggle.policy.PolicySettings;
import com.runecraft.combattoggle.policy.RegionBounds;
import com.runecraft.combattoggle.server.CombatLogBody;
import com.runecraft.combattoggle.server.CombatLogBodyData;
import com.runecraft.combattoggle.server.CombatStateService;
import com.runecraft.combattoggle.server.DamageAttribution;
import com.runecraft.combattoggle.server.group.GroupSavedData;
import com.runecraft.combattoggle.server.group.ManagedGroup;
import com.runecraft.combattoggle.server.region.RegionManager;
import com.runecraft.combattoggle.util.GameClock;
import com.runecraft.combattoggle.util.TeamManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * In-world NeoForge 1.21.1 GameTest suite verifying full behavioral parity with Forge 1.20.1 &amp; 1.19.2.
 */
@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
public final class CombatToggleGameTests {

    private static final String TEMPLATE = "ct_flat_5x5";

    private CombatToggleGameTests() {}

    private record Attempt(boolean allowed, List<PvpBlockedEvent> blocked) {
        DenialReason reason() {
            return blocked.isEmpty() ? DenialReason.NONE : blocked.get(0).getReason();
        }
    }

    @GameTest(template = TEMPLATE)
    public static void pvpModeMatrixAndNoBlockedSideEffects(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer peaceA = testPlayer(helper, "ct_m_pa", false, 1, 1, 1);
        ServerPlayer peaceB = testPlayer(helper, "ct_m_pb", false, 3, 1, 3);
        ServerPlayer combatA = testPlayer(helper, "ct_m_ca", true, 1, 1, 3);
        ServerPlayer combatB = testPlayer(helper, "ct_m_cb", true, 3, 1, 1);
        try {
            long tick = GameClock.now(helper.getLevel().getServer());

            Attempt pOnP = attack(peaceA, peaceB);
            check(!pOnP.allowed(), "Peace -> Peace must be blocked");
            check(pOnP.reason() == DenialReason.BOTH_PEACE, "Expected BOTH_PEACE, got " + pOnP.reason());
            check(!CombatToggleData.get(peaceB).isTagged(tick), "Blocked hit must not tag victim");

            Attempt cOnP = attack(combatA, peaceB);
            check(!cOnP.allowed(), "Combat -> Peace must be blocked");
            check(cOnP.reason() == DenialReason.VICTIM_PEACE, "Expected VICTIM_PEACE, got " + cOnP.reason());

            Attempt pOnC = attack(peaceA, combatB);
            check(!pOnC.allowed(), "Peace -> Combat must be blocked");
            check(pOnC.reason() == DenialReason.ATTACKER_PEACE, "Expected ATTACKER_PEACE, got " + pOnC.reason());

            Attempt cOnC = attack(combatA, combatB);
            check(cOnC.allowed(), "Combat -> Combat must be allowed");
            commitDamage(combatA, combatB, 4.0F);
            check(CombatToggleData.get(combatA).isTagged(tick), "Allowed damage must tag attacker");
            check(CombatToggleData.get(combatB).isTagged(tick), "Allowed damage must tag victim");
        } finally {
            restorePvp(helper, prevPvp);
            cleanUp(peaceA, peaceB, combatA, combatB);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void vanillaPvpDisabledHonoredEvenInForcedArena(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        boolean prevPvp = level.getServer().isPvpAllowed();
        level.getServer().setPvpAllowed(false);
        BlockPos min = helper.absolutePos(new BlockPos(0, 0, 0));
        BlockPos max = helper.absolutePos(new BlockPos(4, 4, 4));
        RegionManager.add(level, new RegionBounds("gt_vpvp_arena", "VPvP Arena",
                min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ(),
                RegionPolicy.FORCE_COMBAT, 50, Set.of(), false));
        ServerPlayer a = testPlayer(helper, "ct_vp_a", true, 1, 1, 1);
        ServerPlayer b = testPlayer(helper, "ct_vp_b", true, 3, 1, 3);
        try {
            Attempt blocked = attack(a, b);
            check(!blocked.allowed() && blocked.reason() == DenialReason.VANILLA_PVP_DISABLED,
                    "Expected VANILLA_PVP_DISABLED when server pvp=false, got " + blocked.reason());
        } finally {
            RegionManager.remove(level, "gt_vpvp_arena");
            level.getServer().setPvpAllowed(prevPvp);
            cleanUp(a, b);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void upstreamCancelRespectedAndNeverTagged(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerSettings prev = CTConfig.server();
        CTConfig.setServerSettingsForTesting(withAttemptedTag(prev, true));
        ServerPlayer attacker = testPlayer(helper, "ct_up_a", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_up_v", true, 3, 1, 3);
        Consumer<LivingIncomingDamageEvent> claimCanceller = e -> {
            if (e.getEntity() == victim) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingIncomingDamageEvent.class, claimCanceller);
        try {
            Attempt a = attack(attacker, victim);
            check(!a.allowed(), "Upstream claim cancellation must be honored");
            long tick = GameClock.now(helper.getLevel().getServer());
            check(!CombatToggleData.get(attacker).isTagged(tick), "Cancelled attack must never tag attacker");
            check(!CombatToggleData.get(victim).isTagged(tick), "Cancelled attack must never tag victim");
        } finally {
            NeoForge.EVENT_BUS.unregister(claimCanceller);
            CTConfig.setServerSettingsForTesting(prev);
            restorePvp(helper, prevPvp);
            cleanUp(attacker, victim);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void arenaForcesSameZoneWithoutMutatingSavedPreferenceAndBlocksCrossBorder(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerLevel level = helper.getLevel();
        BlockPos min = helper.absolutePos(new BlockPos(0, 0, 0));
        BlockPos max = helper.absolutePos(new BlockPos(2, 4, 2));
        RegionBounds arena = new RegionBounds("gt_arena_1", "GT Arena",
                min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ(),
                RegionPolicy.FORCE_COMBAT, 20, Set.of(), false);
        RegionManager.add(level, arena);

        ServerPlayer insideA = testPlayer(helper, "ct_ar_a", false, 1, 1, 1);
        ServerPlayer insideB = testPlayer(helper, "ct_ar_b", false, 2, 1, 2);
        ServerPlayer outsideC = testPlayer(helper, "ct_ar_c", true, 4, 1, 4);
        Arrow arrowFromArena = new Arrow(level, insideA, new ItemStack(Items.ARROW), null);
        try {
            Attempt insideFight = attack(insideA, insideB);
            check(insideFight.allowed(), "Same-arena forced fight should be allowed");
            commitDamage(insideA, insideB, 3.0F);
            long tick = GameClock.now(level.getServer());
            check(CombatToggleData.get(insideA).isTagged(tick), "Arena attacker should be tagged");
            check(CombatToggleData.get(insideB).isTagged(tick), "Arena victim should be tagged");
            check(!CombatToggleData.get(insideA).isEnabled(), "Arena fight must NEVER overwrite saved Peace preference");
            check(!CombatToggleData.get(insideB).isEnabled(), "Arena fight must NEVER overwrite saved Peace preference");

            Attempt outHit = attack(insideA, outsideC);
            check(!outHit.allowed(), "Attacker inside forced arena cannot hit player outside");
            check(outHit.reason() == DenialReason.ARENA_CROSS_BORDER, "Expected ARENA_CROSS_BORDER, got " + outHit.reason());

            DamageAttribution.writeSnapshot(arrowFromArena, insideA, false);
            DamageSource arrowSrc = outsideC.damageSources().arrow(arrowFromArena, insideA);
            List<PvpBlockedEvent> arrowBlocked = whileRecording(() ->
                    CommonHooks.onEntityIncomingDamage(outsideC, new DamageContainer(arrowSrc, 4.0F)));
            check(!arrowBlocked.isEmpty() && arrowBlocked.get(0).getReason() == DenialReason.ARENA_CROSS_BORDER,
                    "Arrow fired from arena outside must be blocked with ARENA_CROSS_BORDER");
        } finally {
            arrowFromArena.discard();
            RegionManager.remove(level, "gt_arena_1");
            restorePvp(helper, prevPvp);
            cleanUp(insideA, insideB, outsideC);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void safeRegionBlocksBothDirections(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerLevel level = helper.getLevel();
        BlockPos min = helper.absolutePos(new BlockPos(0, 0, 0));
        BlockPos max = helper.absolutePos(new BlockPos(2, 4, 2));
        RegionBounds safe = new RegionBounds("gt_safe_1", "Safe",
                min.getX(), min.getY(), min.getZ(), max.getX(), max.getY(), max.getZ(),
                RegionPolicy.FORCE_PEACE, 10, Set.of(), false);
        RegionManager.add(level, safe);

        ServerPlayer insideCombat = testPlayer(helper, "ct_sf_in", true, 1, 1, 1);
        ServerPlayer outsideCombat = testPlayer(helper, "ct_sf_out", true, 4, 1, 4);
        try {
            Attempt inToOut = attack(insideCombat, outsideCombat);
            check(!inToOut.allowed() && inToOut.reason() == DenialReason.SAFE_REGION,
                    "Combat player inside safe region must not hit outside");
            Attempt outToIn = attack(outsideCombat, insideCombat);
            check(!outToIn.allowed() && outToIn.reason() == DenialReason.SAFE_REGION,
                    "Combat player outside must not hit inside safe region");
        } finally {
            RegionManager.remove(level, "gt_safe_1");
            restorePvp(helper, prevPvp);
            cleanUp(insideCombat, outsideCombat);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void adminOnlyPolicyDeniesSelfToggleWhileAdminSetWorks(GameTestHelper helper) {
        ServerSettings prev = CTConfig.server();
        CTConfig.setServerSettingsForTesting(withToggleAccess(prev, ToggleAccessPolicy.ADMIN_ONLY));
        ServerPlayer player = testPlayer(helper, "ct_adm_1", false, 2, 1, 2);
        try {
            ModeChangeResult self = CombatStateService.requestSelfToggle(player);
            check(self.outcome() == ModeChangeOutcome.DENIED_POLICY,
                    "Expected DENIED_POLICY under ADMIN_ONLY, got " + self.outcome());
            check(!CombatToggleData.get(player).isEnabled(), "Player must remain Peace");

            ModeChangeResult admin = CombatStateService.requestModeChange(player, true,
                    CombatToggleStateChangeEvent.Reason.ADMIN_SET,
                    CombatStateService.ChangeOptions.adminSet(false, CTConfig.server().policy(), false, "Console"));
            check(admin.changed(), "Admin set must still work under ADMIN_ONLY");
            check(CombatToggleData.get(player).isEnabled(), "Player must now be Combat");
        } finally {
            CTConfig.setServerSettingsForTesting(prev);
            cleanUp(player);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void groupFriendlyFireBlocksTeammatesAndPreservesForeignScoreboardTeam(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerLevel level = helper.getLevel();
        ServerPlayer a = testPlayer(helper, "ct_grp_a", true, 1, 1, 1);
        ServerPlayer b = testPlayer(helper, "ct_grp_b", true, 3, 1, 3);
        ServerPlayer enemy = testPlayer(helper, "ct_grp_e", true, 2, 1, 3);

        GroupSavedData groups = GroupSavedData.get(level.getServer());
        ManagedGroup squad = new ManagedGroup("gt_squad", "GT Squad");
        squad.setFriendlyFireOverride(Boolean.FALSE);
        squad.addMember(a.getUUID());
        squad.addMember(b.getUUID());
        groups.create(squad);

        Scoreboard sb = level.getServer().getScoreboard();
        PlayerTeam foreignTeam = sb.addPlayerTeam("gt_foreign_fac");
        sb.addPlayerToTeam(a.getScoreboardName(), foreignTeam);
        try {
            Attempt ff = attack(a, b);
            check(!ff.allowed() && ff.reason() == DenialReason.FRIENDLY_FIRE_DISABLED,
                    "Expected FRIENDLY_FIRE_DISABLED, got " + ff.reason());

            Attempt vsEnemy = attack(a, enemy);
            check(vsEnemy.allowed(), "Attacking non-group Combat player must remain allowed");

            TeamManager.reconcile(level.getServer());
            TeamManager.updatePlayerTeam(a, true);
            PlayerTeam after = sb.getPlayersTeam(a.getScoreboardName());
            check(after != null && "gt_foreign_fac".equals(after.getName()),
                    "Combat Toggle must preserve third-party scoreboard team under PRESERVE_EXISTING");
        } finally {
            groups.delete("gt_squad");
            sb.removePlayerTeam(foreignTeam);
            restorePvp(helper, prevPvp);
            cleanUp(a, b, enemy);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void petProtectionAndAiTargetSuppressionPreservePve(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_pet_a", true, 1, 1, 1);
        ServerPlayer peaceOwner = testPlayer(helper, "ct_pet_p", false, 3, 1, 3);
        Wolf peaceWolf = helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2));
        peaceWolf.tame(peaceOwner);
        Wolf combatWolf = helper.spawn(EntityType.WOLF, new BlockPos(1, 1, 2));
        combatWolf.tame(attacker);
        Horse horse = helper.spawn(EntityType.HORSE, new BlockPos(3, 1, 2));
        peaceOwner.startRiding(horse, true);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 4));
        try {
            List<PvpBlockedEvent> wolfBlocked = whileRecording(() ->
                    peaceWolf.hurt(peaceWolf.damageSources().playerAttack(attacker), 3.0F));
            check(!wolfBlocked.isEmpty() && wolfBlocked.get(0).isIndirect(),
                    "Peace player's wolf must be protected");

            List<PvpBlockedEvent> horseBlocked = whileRecording(() ->
                    horse.hurt(horse.damageSources().playerAttack(attacker), 3.0F));
            check(!horseBlocked.isEmpty(), "Peace player's ridden horse must be protected");

            combatWolf.setTarget(peaceOwner);
            check(combatWolf.getTarget() == null,
                    "Combat player's wolf must not acquire Peace player as target");

            peaceWolf.setTarget(attacker);
            check(peaceWolf.getTarget() == null,
                    "Peace player's wolf must not acquire Combat player as target");

            peaceWolf.setTarget(zombie);
            check(peaceWolf.getTarget() == zombie,
                    "Peace player's wolf must still be able to target hostile PvE mobs");
        } finally {
            peaceOwner.stopRiding();
            peaceWolf.discard();
            combatWolf.discard();
            horse.discard();
            zombie.discard();
            restorePvp(helper, prevPvp);
            cleanUp(attacker, peaceOwner);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void fakePlayerDefersToVanillaWithoutCrashing(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerLevel level = helper.getLevel();
        FakePlayer fake = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ct_fake_deployer"));
        ServerPlayer peaceVictim = testPlayer(helper, "ct_fk_v", false, 2, 1, 2);
        try {
            DamageSource src = peaceVictim.damageSources().playerAttack(fake);
            boolean canceled = CommonHooks.onEntityIncomingDamage(peaceVictim, new DamageContainer(src, 2.0F));
            check(!canceled, "FakePlayer should defer to vanilla and never crash or impersonate human PvP");
        } finally {
            restorePvp(helper, prevPvp);
            cleanUp(peaceVictim);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void respawnProtectionBlocksAndAttackingForfeitsIt(GameTestHelper helper) {
        boolean prevPvp = enablePvp(helper);
        ServerPlayer attacker = testPlayer(helper, "ct_rp_a", true, 1, 1, 1);
        ServerPlayer victim = testPlayer(helper, "ct_rp_v", true, 3, 1, 3);
        long now = GameClock.now(helper.getLevel().getServer());
        CombatToggleData.get(victim).setRespawnProtectionUntilTick(now + 200L);
        try {
            Attempt blocked = attack(attacker, victim);
            check(!blocked.allowed() && blocked.reason() == DenialReason.RESPAWN_PROTECTION,
                    "Respawn protection must block even Combat vs Combat");

            CombatToggleData.get(victim).clearRespawnProtection();
            CombatToggleData.get(attacker).setRespawnProtectionUntilTick(now + 200L);
            Attempt allowed = attack(attacker, victim);
            check(allowed.allowed(), "Protected attacker's own attack is allowed");
            check(!CombatToggleData.get(attacker).isRespawnProtected(now),
                    "Attacking must immediately forfeit attacker's own respawn protection");
        } finally {
            restorePvp(helper, prevPvp);
            cleanUp(attacker, victim);
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE)
    public static void combatLogBodyRespectsKeepInventoryAndTransfersWithoutDupe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GameRules.BooleanValue keepInv = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean prevKeepInv = keepInv.get();

        ServerPlayer victim = testPlayer(helper, "ct_kb_v", true, 2, 1, 2);
        victim.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        try {
            keepInv.set(true, level.getServer());
            check(!CombatLogBody.spawnFor(victim, 200L), "KEEP_BODY must skip when keepInventory=true");
            check(!victim.getInventory().getItem(0).isEmpty(), "Inventory must remain intact under keepInventory");

            keepInv.set(false, level.getServer());
            check(CombatLogBody.spawnFor(victim, 200L), "KEEP_BODY should spawn stand-in");
            check(victim.getInventory().isEmpty(), "Player inventory must be cleared after custody transfer");

            CombatLogBodyData bodyData = CombatLogBodyData.get(level.getServer());
            CombatLogBodyData.Record rec = bodyData.get(victim.getUUID());
            check(rec != null && !rec.looted && rec.inventory != null, "SavedData must hold inventory custody");

            CombatLogBody.resolveOnLogin(victim);
            check(victim.getInventory().getItem(0).is(Items.DIAMOND_SWORD), "Player must recover exact item on login");
            check(bodyData.get(victim.getUUID()) == null, "Custody record must be removed after recovery");
        } finally {
            keepInv.set(prevKeepInv, level.getServer());
            CombatLogBodyData.get(level.getServer()).remove(victim.getUUID());
            cleanUp(victim);
        }
        helper.succeed();
    }

    // ------------------------------------------------------------- helpers

    private static void check(boolean condition, String msg) {
        if (!condition) throw new GameTestAssertException(msg);
    }

    private static boolean enablePvp(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        boolean prev = server.isPvpAllowed();
        server.setPvpAllowed(true);
        return prev;
    }

    private static void restorePvp(GameTestHelper helper, boolean prev) {
        helper.getLevel().getServer().setPvpAllowed(prev);
    }

    private static final class TestServerPlayer extends ServerPlayer {
        TestServerPlayer(ServerLevel level, GameProfile profile) {
            super(level.getServer(), level, profile, ClientInformation.createDefault());
            this.connection = new NoOpPacketListener(level.getServer(), this, profile);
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

    private static final class NoOpConnection extends Connection {
        NoOpConnection() {
            super(PacketFlow.SERVERBOUND);
        }

        @Override
        public void send(Packet<?> packet) {}

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}
    }

    private static final class NoOpPacketListener extends ServerGamePacketListenerImpl {
        NoOpPacketListener(MinecraftServer server, ServerPlayer player, GameProfile profile) {
            super(server, new NoOpConnection(), player, CommonListenerCookie.createInitial(profile, false));
        }

        @Override
        public void send(Packet<?> packet) {}

        @Override
        public void send(Packet<?> packet, @Nullable PacketSendListener listener) {}

        @Override
        public boolean hasChannel(net.minecraft.resources.ResourceLocation payloadId) {
            return false;
        }
    }

    private static ServerPlayer testPlayer(GameTestHelper helper, String name, boolean combat,
                                           int x, int y, int z) {
        ServerLevel level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("ct-gt121-" + name).getBytes()), name);
        TestServerPlayer player = new TestServerPlayer(level, profile);
        BlockPos pos = helper.absolutePos(new BlockPos(x, y, z));
        player.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
        player.setHealth(player.getMaxHealth());
        level.addFreshEntity(player);

        CombatToggleData data = CombatToggleData.get(player);
        data.setEnabled(combat);
        data.setInitialized(true);
        data.setSeenWelcome(true);
        data.setCombatTagUntilTick(com.runecraft.combattoggle.policy.TagPolicy.NO_TAG_TICK);
        data.setTagExpiryNotified(true);
        data.clearForcedByTag();
        data.clearRespawnProtection();
        data.clearArenaGrace();
        data.clearPendingMode();
        return player;
    }

    private static void cleanUp(ServerPlayer... players) {
        for (ServerPlayer p : players) {
            if (p != null) {
                CombatStateService.forgetPlayer(p.getUUID());
                p.discard();
            }
        }
    }

    /** Fires NeoForge's LivingIncomingDamageEvent (returns true = cancelled; we invert to allowed). */
    private static Attempt attack(ServerPlayer attacker, LivingEntity victim) {
        List<PvpBlockedEvent> seen = new ArrayList<>();
        Consumer<PvpBlockedEvent> listener = seen::add;
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PvpBlockedEvent.class, listener);
        boolean canceled;
        try {
            DamageSource src = victim.damageSources().playerAttack(attacker);
            canceled = CommonHooks.onEntityIncomingDamage(victim, new DamageContainer(src, 4.0F));
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        return new Attempt(!canceled, seen);
    }

    private static void commitDamage(ServerPlayer attacker, LivingEntity victim, float amount) {
        DamageSource src = victim.damageSources().playerAttack(attacker);
        DamageContainer container = new DamageContainer(src, amount);
        CommonHooks.onLivingDamagePre(victim, container);
        CommonHooks.onLivingDamagePost(victim, container);
    }

    private static List<PvpBlockedEvent> whileRecording(Runnable action) {
        List<PvpBlockedEvent> seen = new ArrayList<>();
        Consumer<PvpBlockedEvent> listener = seen::add;
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PvpBlockedEvent.class, listener);
        try {
            action.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        return seen;
    }

    private static ServerSettings withToggleAccess(ServerSettings s, ToggleAccessPolicy access) {
        PolicySettings p = s.policy();
        PolicySettings np = new PolicySettings(
                p.cooldownSeconds(), p.combatTagSeconds(), p.requireBothCombatEnabled(),
                p.forceCombatWhileTagged(), p.allowToggleWhileTagged(), p.allowAdminBypassCooldown(),
                p.cooldownTriggersOnToggle(), p.cooldownTriggersOnPvp(), p.cooldownScope(),
                p.restoreModeAfterTag(), p.defaultCombatMode(),
                p.allowAdminBypassTag(), p.tagVictimOnlyIfInCombat(), p.cooldownAppliesToVictim(),
                p.combatTagSecondsAttacker(), p.combatTagSecondsVictim(),
                access, p.arenaOnlyWorld(), p.allowCrossBorderArenaPvp(),
                p.groupFriendlyFireEnabled(), p.groupModePolicy());
        return new ServerSettings(
                np, s.blockedDamageTypes(), s.useScoreboardTeams(), s.teamConflictPolicy(),
                s.combatTeamName(), s.peaceTeamName(), s.useNameplateColors(), s.useEmojiPrefixes(),
                s.combatPrefix(), s.peacePrefix(), s.teamNamesUsable(), s.adminPermissionLevel(),
                s.announceAdminActionsToTarget(), s.sendWelcomeMessage(), s.playToggleSounds(),
                s.enableShortCommandAliases(), s.resetModeOnJoin(), s.auditLog(),
                s.toggleWarmupSeconds(), s.toggleRateLimitMs(),
                s.enabledDimensions(), s.spawnSafeRadius(), s.arenaEntryGraceSeconds(), s.arenaEntryGraceCooldownSeconds(),
                s.enableVanillaTeamGroups(), s.enableFtbTeamsIntegration(), s.allowGroupLeadersToggleGroupMode(),
                s.groupProviderOrder(), s.protectPeacePlayersPets(), s.protectOfflineOwnersPets(),
                s.suppressPetPvpTargeting(), s.gatePotionsAndHooks(), s.blockUnattributedExplosionsNearPeace(),
                s.tagOnAttemptedHit(), s.combatLogAction(), s.freezeCooldownOffline(), s.announceCombatLog(),
                s.combatLogBodyHealthMultiplier(), s.combatLogBodyDurationSeconds(), s.clearTagOnDeath(),
                s.respawnProtectionSeconds(), s.taggedBlockedCommands(), s.taggedBlockEnderTeleport(),
                s.taggedBlockPortals(), s.taggedBlockElytra(), s.taggedBlockRiptide(),
                s.useActionBarTimers(), s.useTitleOnModeChange(), s.useBossBarTimer(), s.notifyVictimOnBlockedPvp(),
                s.clientModNotice(), s.clientModNoticeDelayTicks(), s.clientModDownloadUrl());
    }

    private static ServerSettings withAttemptedTag(ServerSettings s, boolean value) {
        return new ServerSettings(
                s.policy(), s.blockedDamageTypes(), s.useScoreboardTeams(), s.teamConflictPolicy(),
                s.combatTeamName(), s.peaceTeamName(), s.useNameplateColors(), s.useEmojiPrefixes(),
                s.combatPrefix(), s.peacePrefix(), s.teamNamesUsable(), s.adminPermissionLevel(),
                s.announceAdminActionsToTarget(), s.sendWelcomeMessage(), s.playToggleSounds(),
                s.enableShortCommandAliases(), s.resetModeOnJoin(), s.auditLog(),
                s.toggleWarmupSeconds(), s.toggleRateLimitMs(),
                s.enabledDimensions(), s.spawnSafeRadius(), s.arenaEntryGraceSeconds(), s.arenaEntryGraceCooldownSeconds(),
                s.enableVanillaTeamGroups(), s.enableFtbTeamsIntegration(), s.allowGroupLeadersToggleGroupMode(),
                s.groupProviderOrder(), s.protectPeacePlayersPets(), s.protectOfflineOwnersPets(),
                s.suppressPetPvpTargeting(), s.gatePotionsAndHooks(), s.blockUnattributedExplosionsNearPeace(),
                value, s.combatLogAction(), s.freezeCooldownOffline(), s.announceCombatLog(),
                s.combatLogBodyHealthMultiplier(), s.combatLogBodyDurationSeconds(), s.clearTagOnDeath(),
                s.respawnProtectionSeconds(), s.taggedBlockedCommands(), s.taggedBlockEnderTeleport(),
                s.taggedBlockPortals(), s.taggedBlockElytra(), s.taggedBlockRiptide(),
                s.useActionBarTimers(), s.useTitleOnModeChange(), s.useBossBarTimer(), s.notifyVictimOnBlockedPvp(),
                s.clientModNotice(), s.clientModNoticeDelayTicks(), s.clientModDownloadUrl());
    }
}
