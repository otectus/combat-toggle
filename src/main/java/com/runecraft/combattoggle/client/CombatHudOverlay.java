package com.runecraft.combattoggle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.config.CTConfig;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import com.runecraft.combattoggle.util.TextUtil;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * On-screen mode indicator registered via NeoForge 1.21.1 {@link RegisterGuiLayersEvent}.
 */
@EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
public final class CombatHudOverlay {

    private static final ResourceLocation LAYER_ID =
            ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "hud");
    private static final ResourceLocation PEACE_TEX =
            ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "textures/gui/peace.png");
    private static final ResourceLocation COMBAT_TEX =
            ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "textures/gui/combat.png");
    private static final ResourceLocation PEACE_COMPACT_TEX =
            ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "textures/gui/peace_compact.png");
    private static final ResourceLocation COMBAT_COMPACT_TEX =
            ResourceLocation.fromNamespaceAndPath(CombatToggle.MODID, "textures/gui/combat_compact.png");

    private static final int WIDE_WIDTH = 51;
    private static final int COMPACT_WIDTH = 19;
    private static final int HEIGHT = 19;

    private static final int LINE_HEIGHT = 11;
    private static final int TEXT_GAP = 2;

    private static final int TAG_COLOR = 0xFFFF6B6B;
    private static final int COOLDOWN_COLOR = 0xFFFFD35C;
    private static final int WARMUP_COLOR = 0xFFAAFFAA;
    private static final int GRACE_COLOR = 0xFF7FD8FF;
    private static final int POLICY_COLOR = 0xFFE6E6E6;
    private static final int ARENA_COLOR = 0xFFFFB070;

    private static long lastTagSecond = Long.MIN_VALUE;
    private static Component tagTextCached = Component.empty();
    private static long lastCooldownSecond = Long.MIN_VALUE;
    private static Component cooldownTextCached = Component.empty();
    private static long lastWarmupSecond = Long.MIN_VALUE;
    private static Component warmupTextCached = Component.empty();
    private static long lastGraceSecond = Long.MIN_VALUE;
    private static Component graceTextCached = Component.empty();

    private CombatHudOverlay() {}

    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(LAYER_ID, CombatHudOverlay::render);
    }

    private static void render(GuiGraphics g, DeltaTracker deltaTracker) {
        if (!CTConfig.showHud.get()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) return;
        if (!ClientCombatState.isInitialized()) return;

        int screenW = g.guiWidth();
        int screenH = g.guiHeight();
        boolean compact = CTConfig.compactHud.get();
        int width = compact ? COMPACT_WIDTH : WIDE_WIDTH;

        int x = anchorX(screenW, width) + CTConfig.hudXOffset.get();
        int y = CTConfig.hudYOffset.get();

        x = clamp(x, 0, Math.max(0, screenW - width));
        y = clamp(y, 0, Math.max(0, screenH - HEIGHT));

        float alpha = CTConfig.hudOpacityPercent.get() / 100.0F;
        ResourceLocation texture = texture(compact, ClientCombatState.isEffectiveCombat());

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);

        g.blit(texture, x, y, 0, 0, width, HEIGHT, width, HEIGHT);

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        int centerX = x + (width / 2);
        int line = 0;

        if (CTConfig.showRegionAndPolicyStatus.get()) {
            line = renderPolicyStatus(mc, g, centerX, y, line, screenW, screenH);
        }

        if (CTConfig.showHudTimers.get()) {
            renderTimers(mc, g, centerX, y, line, screenW, screenH);
        }

        RenderSystem.disableBlend();
    }

    private static int renderPolicyStatus(Minecraft mc, GuiGraphics g, int centerX, int hudY,
                                          int line, int screenW, int screenH) {
        EffectiveModeResult.OverrideKind kind = ClientCombatState.getOverrideKind();
        String label = ClientCombatState.getOverrideLabel();

        if (kind != EffectiveModeResult.OverrideKind.NONE) {
            Component text = switch (kind) {
                case COMBAT_ARENA -> Component.translatable("combattoggle.hud.arena", label);
                case OPTIONAL_ARENA -> Component.translatable("combattoggle.hud.optional_arena", label);
                case SAFE_REGION -> Component.translatable("combattoggle.hud.safe_region", label);
                case SPAWN_SAFE -> Component.translatable("combattoggle.hud.spawn_safe");
                case GROUP_POLICY -> Component.translatable("combattoggle.hud.group_policy", label);
                case ARENA_ONLY_WORLD -> Component.translatable("combattoggle.hud.arena_only");
                case NONE -> Component.empty();
            };
            int color = kind == EffectiveModeResult.OverrideKind.COMBAT_ARENA ? ARENA_COLOR : POLICY_COLOR;
            drawLine(mc, g, text, centerX, hudY, line++, color, screenW, screenH);

            if (ClientCombatState.isEffectiveCombat() != ClientCombatState.isPreferredCombat()) {
                Component saved = Component.translatable("combattoggle.hud.saved_mode",
                        TextUtil.modeName(ClientCombatState.isPreferredCombat()));
                drawLine(mc, g, saved, centerX, hudY, line++, POLICY_COLOR, screenW, screenH);
            }
        }

        if (!ClientCombatState.canSelfToggle()) {
            drawLine(mc, g, Component.translatable("combattoggle.hud.locked"),
                    centerX, hudY, line++, POLICY_COLOR, screenW, screenH);
        }
        return line;
    }

    private static void renderTimers(Minecraft mc, GuiGraphics g, int centerX, int hudY, int line,
                                     int screenW, int screenH) {
        long now = Util.getMillis();
        long tagUntil = ClientCombatState.getCombatTagUntilMs();
        long cooldownUntil = ClientCombatState.getCooldownUntilMs();
        long warmupUntil = ClientCombatState.getWarmupUntilMs();
        long graceUntil = ClientCombatState.getGraceUntilMs();

        if (tagUntil > now) {
            long seconds = (tagUntil - now + 999L) / 1000L;
            if (seconds != lastTagSecond) {
                lastTagSecond = seconds;
                tagTextCached = Component.translatable(
                        "combattoggle.hud.tag", TextUtil.formatRemaining(seconds * 1000L));
            }
            drawLine(mc, g, tagTextCached, centerX, hudY, line++, TAG_COLOR, screenW, screenH);
        }

        boolean cooldownActive = cooldownUntil > now
                && (ClientCombatState.cooldownBlocksNextToggle() || CTConfig.showInformationalCooldown.get());
        if (cooldownActive) {
            long seconds = (cooldownUntil - now + 999L) / 1000L;
            if (seconds != lastCooldownSecond) {
                lastCooldownSecond = seconds;
                cooldownTextCached = Component.translatable(
                        "combattoggle.hud.cooldown", TextUtil.formatRemaining(seconds * 1000L));
            }
            drawLine(mc, g, cooldownTextCached, centerX, hudY, line++, COOLDOWN_COLOR, screenW, screenH);
        }

        if (warmupUntil > now) {
            long seconds = (warmupUntil - now + 999L) / 1000L;
            if (seconds != lastWarmupSecond) {
                lastWarmupSecond = seconds;
                warmupTextCached = Component.translatable(
                        "combattoggle.hud.warmup",
                        TextUtil.modeName(ClientCombatState.isPendingCombat()),
                        TextUtil.formatRemaining(seconds * 1000L));
            }
            drawLine(mc, g, warmupTextCached, centerX, hudY, line++, WARMUP_COLOR, screenW, screenH);
        }

        if (graceUntil > now) {
            long seconds = (graceUntil - now + 999L) / 1000L;
            if (seconds != lastGraceSecond) {
                lastGraceSecond = seconds;
                graceTextCached = Component.translatable(
                        "combattoggle.hud.grace", TextUtil.formatRemaining(seconds * 1000L));
            }
            drawLine(mc, g, graceTextCached, centerX, hudY, line, GRACE_COLOR, screenW, screenH);
        }
    }

    private static ResourceLocation texture(boolean compact, boolean combat) {
        if (compact) return combat ? COMBAT_COMPACT_TEX : PEACE_COMPACT_TEX;
        return combat ? COMBAT_TEX : PEACE_TEX;
    }

    private static int anchorX(int screenW, int width) {
        return switch (CTConfig.hudAnchor.get()) {
            case LEFT -> 2;
            case RIGHT -> screenW - width - 2;
            case CENTER -> (screenW / 2) - (width / 2);
        };
    }

    private static void drawLine(Minecraft mc, GuiGraphics g, Component text, int centerX, int hudY,
                                 int line, int color, int screenW, int screenH) {
        int textWidth = mc.font.width(text);
        int x = clamp(centerX - (textWidth / 2), 1, Math.max(1, screenW - textWidth - 1));
        int y = clamp(hudY + HEIGHT + TEXT_GAP + (line * LINE_HEIGHT), 0,
                Math.max(0, screenH - mc.font.lineHeight));
        g.drawString(mc.font, text, x, y, color, true);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
