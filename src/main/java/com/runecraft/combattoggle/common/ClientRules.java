package com.runecraft.combattoggle.common;

import com.runecraft.combattoggle.CombatToggle;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * {@link ServerRules}' counterpart for the HUD config. The overlay renders every frame and used to
 * read five config values per frame to do it; it now reads this snapshot.
 *
 * <p>Lives in {@code common} (no client imports) so the dedicated server can classload it harmlessly.
 * The {@code ModConfigEvent} for the CLIENT spec only fires on a physical client, so on a server this
 * simply keeps its defaults and is never consulted.
 */
public final class ClientRules {

    private ClientRules() {}

    public static final class Rules {
        public boolean hudEnabled = true;
        public boolean showInCombat = true;
        public boolean showInPeace = true;
        public HudAnchor anchor = HudAnchor.TOP_CENTER;
        public int offsetX = 0;
        public int offsetY = 6;
        public double scale = 1.0D;
        public boolean showTimers = true;
        public boolean textOnly = false;
        public int tagColor = 0xFFFF5555;
        public int cooldownColor = 0xFFFFAA00;
        public boolean lowTimeFlash = true;
        public boolean soundOnModeChange = false;
        public boolean soundOnTagExpiry = false;
    }

    private static volatile Rules current = new Rules();

    public static Rules get() {
        return current;
    }

    public static void setForTesting(Rules rules) {
        current = rules == null ? new Rules() : rules;
    }

    /** Rebuild from the CLIENT spec. Called on config load/reload and after the in-game screen saves. */
    public static void rebuildFromConfig() {
        Rules r = new Rules();
        r.hudEnabled = CTConfig.hudEnabled.get();
        r.showInCombat = CTConfig.hudShowInCombatMode.get();
        r.showInPeace = CTConfig.hudShowInPeaceMode.get();
        r.anchor = CTConfig.hudAnchor.get();
        r.offsetX = CTConfig.hudOffsetX.get();
        r.offsetY = CTConfig.hudOffsetY.get();
        r.scale = Math.max(0.5D, Math.min(3.0D, CTConfig.hudScale.get()));
        r.showTimers = CTConfig.hudShowTimers.get();
        r.textOnly = CTConfig.hudTextOnly.get();
        r.tagColor = parseColor(CTConfig.hudTagColor.get(), 0xFFFF5555, "hudTagColor");
        r.cooldownColor = parseColor(CTConfig.hudCooldownColor.get(), 0xFFFFAA00, "hudCooldownColor");
        r.lowTimeFlash = CTConfig.hudLowTimeFlash.get();
        r.soundOnModeChange = CTConfig.hudSoundOnModeChange.get();
        r.soundOnTagExpiry = CTConfig.hudSoundOnTagExpiry.get();
        current = r;
    }

    /**
     * Accepts {@code RRGGBB} (opaque) or {@code AARRGGBB}, with or without a leading {@code #}.
     * Anything else falls back rather than rendering an invisible or garbage-coloured timer.
     */
    static int parseColor(String raw, int fallback, String key) {
        if (raw == null) return fallback;
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6 && s.length() != 8) {
            CombatToggle.LOGGER.warn("{} '{}' is not 6 or 8 hex digits; using the default colour.", key, raw);
            return fallback;
        }
        try {
            long v = Long.parseLong(s, 16);
            return s.length() == 6 ? (int) (0xFF000000L | v) : (int) v;
        } catch (NumberFormatException e) {
            CombatToggle.LOGGER.warn("{} '{}' is not valid hex; using the default colour.", key, raw);
            return fallback;
        }
    }

    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Sync {
        @SubscribeEvent
        public static void onLoad(ModConfigEvent.Loading event) {
            if (event.getConfig().getSpec() == CTConfig.CLIENT_SPEC) rebuildFromConfig();
        }

        @SubscribeEvent
        public static void onReload(ModConfigEvent.Reloading event) {
            if (event.getConfig().getSpec() == CTConfig.CLIENT_SPEC) rebuildFromConfig();
        }
    }
}
