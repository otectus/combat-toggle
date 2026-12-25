package com.runecraft.combattoggle.server;

import com.runecraft.combattoggle.CombatToggle;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Targeted optional ownership adapters for companion/summon mods that do not implement vanilla
 * {@code OwnableEntity}. Zero compile-time or runtime dependency; uses cached reflection only when
 * the target mod is actually loaded.
 *
 * <ul>
 *   <li><b>Iron's Spells 'n Spellbooks</b> ({@code irons_spellbooks}): {@code IMagicSummon#getSummoner()}</li>
 *   <li><b>Villager Recruits</b> ({@code recruits}): {@code AbstractRecruitEntity#getOwner()} / {@code getOwnerUUID()}</li>
 * </ul>
 * (Ars Nouveau {@code ISummon} already extends vanilla {@code OwnableEntity} and needs no adapter.)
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
        if (!initialized) init();
    }

    private static synchronized void init() {
        if (initialized) return;
        initialized = true;

        if (ModList.get().isLoaded("irons_spellbooks")) {
            try {
                ironsSummonClass = Class.forName("io.redspace.ironsspellbooks.entity.mobs.IMagicSummon");
                ironsGetSummoner = ironsSummonClass.getMethod("getSummoner");
                CombatToggle.LOGGER.info("Iron's Spells 'n Spellbooks detected; summon ownership adapter enabled.");
            } catch (Throwable t) {
                ironsSummonClass = null;
                ironsGetSummoner = null;
                CombatToggle.LOGGER.debug("Iron's Spells summon interface unavailable: {}", t.toString());
            }
        }

        if (ModList.get().isLoaded("recruits")) {
            try {
                recruitClass = Class.forName("com.talhanation.recruits.entities.AbstractRecruitEntity");
                recruitGetOwner = recruitClass.getMethod("getOwner");
                recruitGetOwnerUuid = recruitClass.getMethod("getOwnerUUID");
                CombatToggle.LOGGER.info("Recruits mod detected; companion ownership adapter enabled.");
            } catch (Throwable t) {
                recruitClass = null;
                recruitGetOwner = null;
                recruitGetOwnerUuid = null;
                CombatToggle.LOGGER.debug("Recruits entity interface unavailable: {}", t.toString());
            }
        }
    }

    public static @Nullable Entity resolveModdedOwnerEntity(Entity entity) {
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
        } catch (Throwable t) {
            CombatToggle.LOGGER.debug("ModCompatOwners entity resolution failed for {}: {}", entity.getType(), t.toString());
        }
        return null;
    }

    public static @Nullable UUID resolveModdedOwnerUuid(Entity entity) {
        if (entity == null) return null;
        ensureInit();
        try {
            if (recruitClass != null && recruitClass.isInstance(entity)) {
                Object uid = recruitGetOwnerUuid.invoke(entity);
                if (uid instanceof UUID u) return u;
            }
        } catch (Throwable t) {
            CombatToggle.LOGGER.debug("ModCompatOwners UUID resolution failed for {}: {}", entity.getType(), t.toString());
        }
        return null;
    }
}
