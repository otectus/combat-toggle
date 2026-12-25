package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Optional soft adapters for third-party owned summons/companions that do not implement vanilla
 * {@code OwnableEntity}. Zero compile-time or runtime dependencies.
 *
 * <p>Currently supports:
 * <ul>
 *   <li><b>Iron's Spells 'n Spellbooks</b> ({@code irons_spellbooks}): {@code IMagicSummon#getSummoner()}</li>
 *   <li><b>Recruits</b> ({@code recruits}): {@code AbstractRecruitEntity#getOwner()} / {@code getOwnerUUID()}</li>
 * </ul>
 * Ars Nouveau's {@code ISummon} already extends {@code OwnableEntity} and is handled natively.
 * Unowned NPCs (e.g. wild Magic NPCs / MCA villagers) return null so normal PvE is unaffected.
 */
public final class ModCompatOwners {

    private static volatile boolean initialized;

    private static Class<?> ironsSummonClass;
    private static Method ironsGetSummoner;

    private static Class<?> recruitClass;
    private static Method recruitGetOwner;
    private static Method recruitGetOwnerUuid;

    private ModCompatOwners() {}

    private static void ensureInit() {
        if (initialized) return;
        synchronized (ModCompatOwners.class) {
            if (initialized) return;
            initIrons();
            initRecruits();
            initialized = true;
        }
    }

    private static void initIrons() {
        if (!ModList.get().isLoaded("irons_spellbooks")) return;
        try {
            Class<?> cls = Class.forName("io.redspace.ironsspellbooks.entity.mobs.IMagicSummon");
            Method m = cls.getMethod("getSummoner");
            ironsSummonClass = cls;
            ironsGetSummoner = m;
            CombatToggle.LOGGER.info("Iron's Spells 'n Spellbooks detected; summon ownership attribution enabled.");
        } catch (Throwable t) {
            CombatToggle.LOGGER.debug("Iron's Spells IMagicSummon adapter unavailable: {}", t.toString());
        }
    }

    private static void initRecruits() {
        if (!ModList.get().isLoaded("recruits")) return;
        try {
            Class<?> cls = Class.forName("com.talhanation.recruits.entities.AbstractRecruitEntity");
            Method mOwner = cls.getMethod("getOwner");
            Method mUuid = cls.getMethod("getOwnerUUID");
            recruitClass = cls;
            recruitGetOwner = mOwner;
            recruitGetOwnerUuid = mUuid;
            CombatToggle.LOGGER.info("Recruits detected; recruit ownership attribution enabled.");
        } catch (Throwable t) {
            CombatToggle.LOGGER.debug("Recruits AbstractRecruitEntity adapter unavailable: {}", t.toString());
        }
    }

    /** Returns the live owner entity of a supported modded summon/companion, or null. */
    public static @Nullable Entity resolveLiveOwner(Entity entity) {
        if (entity == null) return null;
        ensureInit();
        try {
            if (ironsSummonClass != null && ironsSummonClass.isInstance(entity)) {
                Object owner = ironsGetSummoner.invoke(entity);
                if (owner instanceof Entity e) return e;
            }
            if (recruitClass != null && recruitClass.isInstance(entity)) {
                Object owner = recruitGetOwner.invoke(entity);
                if (owner instanceof Entity e) return e;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** Returns the owner UUID of a supported modded summon/companion even when the owner is offline. */
    public static @Nullable UUID resolveOwnerUuid(Entity entity) {
        if (entity == null) return null;
        ensureInit();
        try {
            if (recruitClass != null && recruitClass.isInstance(entity)) {
                Object id = recruitGetOwnerUuid.invoke(entity);
                if (id instanceof UUID u) return u;
            }
            if (ironsSummonClass != null && ironsSummonClass.isInstance(entity)) {
                Object owner = ironsGetSummoner.invoke(entity);
                if (owner instanceof Entity e) return e.getUUID();
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
