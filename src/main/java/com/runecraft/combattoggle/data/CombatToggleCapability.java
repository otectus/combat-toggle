package com.runecraft.combattoggle.data;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.INBTSerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Forge capability that hosts {@link CombatToggleData} on every {@link Player} entity.
 *
 * <p>Attached at entity-construction time via {@link AttachCapabilitiesEvent}; vanilla persists the
 * capability NBT in playerdata, so state survives logout and login automatically. On respawn,
 * {@link PlayerEvent.Clone} fires and the old player's state is copied into the new entity so death
 * does not wipe Combat Toggle state.
 *
 * <p>Because the provider is attached rather than owned by the entity, it is responsible for
 * invalidating its own {@link LazyOptional} when the entity's lifetime ends — see
 * {@link Provider#invalidate()} and the {@code addListener} call in {@link ForgeBus#onAttach}.
 * Without that, holders of the {@code LazyOptional} keep resolving state for a dead entity.
 */
public final class CombatToggleCapability {

    public static final Capability<CombatToggleData> CAPABILITY =
            CapabilityManager.get(new CapabilityToken<>() {});

    private static final ResourceLocation ID = new ResourceLocation(MODID, "state");

    private CombatToggleCapability() {}

    /**
     * Mod-bus subscriber: registers the capability class with Forge during mod setup.
     * Without this, {@code AttachCapabilitiesEvent.addCapability} silently fails to resolve.
     */
    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        @SubscribeEvent
        public static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
            event.register(CombatToggleData.class);
        }
    }

    /** Forge-bus subscriber: attaches the capability to every Player and propagates state across clone. */
    @Mod.EventBusSubscriber(modid = MODID)
    public static final class ForgeBus {
        @SubscribeEvent
        public static void onAttach(AttachCapabilitiesEvent<Entity> event) {
            if (!(event.getObject() instanceof Player)) return;
            Provider provider = new Provider();
            event.addCapability(ID, provider);
            event.addListener(provider::invalidate);
        }

        /**
         * Fires for both death respawn and dimension travel. Both need the state carried over, so
         * neither branch is special-cased — {@code event.isWasDeath()} is deliberately not consulted.
         */
        @SubscribeEvent
        public static void onClone(PlayerEvent.Clone event) {
            Player oldPlayer = event.getOriginal();
            Player newPlayer = event.getEntity();
            boolean wasDeath = event.isWasDeath();
            boolean clearTag = com.runecraft.combattoggle.config.CTConfig.server().clearTagOnDeath();
            // Caps on the original player are invalidated immediately after death; revive briefly to read them.
            oldPlayer.reviveCaps();
            try {
                oldPlayer.getCapability(CAPABILITY).ifPresent(oldData ->
                        newPlayer.getCapability(CAPABILITY).ifPresent(newData ->
                                newData.copyFrom(oldData, wasDeath, clearTag)));
            } finally {
                oldPlayer.invalidateCaps();
            }
        }
    }

    /** Lazily-served, NBT-serializable wrapper around a single {@link CombatToggleData} instance. */
    private static final class Provider implements ICapabilityProvider, INBTSerializable<CompoundTag> {
        private final CombatToggleData instance = new CombatToggleData();
        private LazyOptional<CombatToggleData> handle = LazyOptional.of(() -> instance);

        @Override
        public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
            return CAPABILITY.orEmpty(cap, handle);
        }

        /**
         * Invalidates the served handle at the end of the host entity's lifetime, then re-arms it.
         *
         * <p>The re-arm is not optional. {@code CapabilityProvider#reviveCaps()} only flips the
         * provider's {@code valid} flag; it does not restore any {@code LazyOptional} a provider
         * handed out. Since the old player's caps are invalidated <em>before</em>
         * {@link PlayerEvent.Clone} fires, a handle left permanently dead would make
         * {@code getCapability(...).ifPresent(...)} in {@link ForgeBus#onClone} a silent no-op, and
         * every player would lose their mode, tag and cooldowns on death.
         */
        void invalidate() {
            handle.invalidate();
            handle = LazyOptional.of(() -> instance);
        }

        @Override
        public CompoundTag serializeNBT() {
            return instance.serializeNBT();
        }

        @Override
        public void deserializeNBT(CompoundTag tag) {
            instance.deserializeNBT(tag);
        }
    }
}
