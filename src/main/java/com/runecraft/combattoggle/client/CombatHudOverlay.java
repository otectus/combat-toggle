package com.runecraft.combattoggle.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.ClientRules;
import com.runecraft.combattoggle.common.HudAnchor;
import com.runecraft.combattoggle.common.TextHelper;
import com.runecraft.combattoggle.policy.EffectiveModeResult;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.runecraft.combattoggle.CombatToggle.MODID;

/**
 * Anchor-aware HUD indicator on Forge 1.19.2.
 *
 * <p>Renders the player's <em>effective</em> PvP state (never showing a misleading Peace badge
 * inside a forced Combat arena), waits until initial server sync before drawing, and surfaces
 * region/group override cues, saved preference when overridden, self-toggle lock, and live timers.
 */
@Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CombatHudOverlay {

    private CombatHudOverlay() {}

    private static final ResourceLocation PEACE_TEX = new ResourceLocation(CombatToggle.MODID, "textures/gui/peace.png");
    private static final ResourceLocation COMBAT_TEX = new ResourceLocation(CombatToggle.MODID, "textures/gui/combat.png");

    private static final int WIDTH = 51;
    private static final int HEIGHT = 19;
    private static final long LOW_TIME_SECONDS = 5;

    private static long lastTagSecond = Long.MIN_VALUE;
    private static String tagTextCached = "";
    private static long lastCdSecond = Long.MIN_VALUE;
    private static String cdTextCached = "";
    private static long lastWarmupSecond = Long.MIN_VALUE;
    private static String warmupTextCached = "";
    private static long lastGraceSecond = Long.MIN_VALUE;
    private static String graceTextCached = "";

    static void resetCaches() {
        lastTagSecond = Long.MIN_VALUE;
        lastCdSecond = Long.MIN_VALUE;
        lastWarmupSecond = Long.MIN_VALUE;
        lastGraceSecond = Long.MIN_VALUE;
        tagTextCached = "";
        cdTextCached = "";
        warmupTextCached = "";
        graceTextCached = "";
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("combat_toggle", CombatHudOverlay::render);
    }

    private static void render(ForgeGui gui, PoseStack ps, float partialTick, int screenW, int screenH) {
        ClientRules.Rules rules = ClientRules.get();
        if (!rules.hudEnabled) return;
        if (!ClientCombatState.isInitialized()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.options.hideGui) return;
        if (mc.screen != null) return;

        boolean effectiveCombat = ClientCombatState.isEffectiveCombat();
        if (effectiveCombat && !rules.showInCombat) return;
        if (!effectiveCombat && !rules.showInPeace) return;

        float scale = (float) rules.scale;
        int scaledW = (int) (WIDTH * scale);
        int scaledH = (int) (HEIGHT * scale);
        int[] xy = HudAnchor.computeXY(rules.anchor, rules.offsetX, rules.offsetY,
                screenW, screenH, scaledW, scaledH);
        int x = xy[0];
        int y = xy[1];

        if (rules.textOnly) {
            String label = TextHelper.modeName(effectiveCombat).getString();
            int labelX = x + (scaledW / 2) - (mc.font.width(label) / 2);
            mc.font.drawShadow(ps, label, labelX, y, effectiveCombat ? rules.tagColor : 0xFF77AAFF);
        } else {
            ps.pushPose();
            ps.translate(x, y, 0);
            ps.scale(scale, scale, 1.0f);

            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderTexture(0, effectiveCombat ? COMBAT_TEX : PEACE_TEX);
            GuiComponent.blit(ps, 0, 0, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);

            ps.popPose();
            RenderSystem.disableBlend();
        }

        int textCenterX = x + (scaledW / 2);
        int line = 0;

        // Context sublines: region/group override, saved mode when overridden, self-toggle lock
        EffectiveModeResult.OverrideKind kind = ClientCombatState.getOverrideKind();
        if (kind != EffectiveModeResult.OverrideKind.NONE) {
            String contextLine = buildOverrideCue(kind, ClientCombatState.getOverrideLabel());
            int color = (kind == EffectiveModeResult.OverrideKind.COMBAT_ARENA) ? 0xFFFF7755 : 0xFF88CCFF;
            drawCentered(mc, ps, contextLine, textCenterX, y + scaledH + 2 + (line++ * 11), color);

            boolean saved = ClientCombatState.isEnabled();
            if (saved != effectiveCombat) {
                String savedLine = Component.translatable("combattoggle.hud.saved_mode",
                        TextHelper.modeName(saved).getString()).getString();
                drawCentered(mc, ps, savedLine, textCenterX, y + scaledH + 2 + (line++ * 11), 0xFFAAAAAA);
            }
        }

        if (!ClientCombatState.isSelfToggleAllowed()) {
            String locked = Component.translatable("combattoggle.hud.locked").getString();
            drawCentered(mc, ps, locked, textCenterX, y + scaledH + 2 + (line++ * 11), 0xFFCCCCCC);
        }

        if (rules.showTimers) {
            renderTimers(mc, ps, rules, textCenterX, y + scaledH + 2, line);
        }
    }

    private static String buildOverrideCue(EffectiveModeResult.OverrideKind kind, String label) {
        String name = (label == null || label.isEmpty()) ? kind.name() : label;
        return switch (kind) {
            case COMBAT_ARENA -> Component.translatable("combattoggle.hud.arena", name).getString();
            case SAFE_REGION -> Component.translatable("combattoggle.hud.safe_region", name).getString();
            case SPAWN_SAFE -> Component.translatable("combattoggle.hud.spawn_safe").getString();
            case OPTIONAL_ARENA -> Component.translatable("combattoggle.hud.optional_arena", name).getString();
            case GROUP_POLICY -> Component.translatable("combattoggle.hud.group_policy", name).getString();
            case ARENA_ONLY_WORLD -> Component.translatable("combattoggle.hud.arena_only").getString();
            case NONE -> "";
        };
    }

    private static void renderTimers(Minecraft mc, PoseStack ps, ClientRules.Rules rules,
                                     int textCenterX, int baseY, int startLine) {
        long now = Util.getMillis();
        long tagUntil = ClientCombatState.getCombatTagUntilMs();
        long cdUntil = ClientCombatState.getCooldownUntilMs();
        long warmupUntil = ClientCombatState.getWarmupUntilMs();
        long graceUntil = ClientCombatState.getArenaGraceUntilMs();

        boolean tagActive = tagUntil > now;
        boolean cdActive = cdUntil > now;
        boolean warmupActive = warmupUntil > now;
        boolean graceActive = graceUntil > now;
        if (!tagActive && !cdActive && !warmupActive && !graceActive) return;

        int line = startLine;

        if (graceActive) {
            long graceSec = (graceUntil - now + 999L) / 1000L;
            if (graceSec != lastGraceSecond) {
                lastGraceSecond = graceSec;
                graceTextCached = Component.translatable("combattoggle.hud.grace",
                        TextHelper.formatRemaining(graceSec * 1000L)).getString();
            }
            drawCentered(mc, ps, graceTextCached, textCenterX, baseY + (line++ * 11), 0xFF77FFCC);
        }

        if (tagActive) {
            long tagSec = (tagUntil - now + 999L) / 1000L;
            if (tagSec != lastTagSecond) {
                lastTagSecond = tagSec;
                tagTextCached = Component.translatable("combattoggle.hud.tag",
                        TextHelper.formatRemaining(tagSec * 1000L)).getString();
            }
            int color = rules.tagColor;
            if (rules.lowTimeFlash && tagSec <= LOW_TIME_SECONDS && ((now / 250L) % 2L == 0L)) {
                color = 0xFFFFFFFF;
            }
            drawCentered(mc, ps, tagTextCached, textCenterX, baseY + (line++ * 11), color);
        }

        if (cdActive) {
            long cdSec = (cdUntil - now + 999L) / 1000L;
            if (cdSec != lastCdSecond) {
                lastCdSecond = cdSec;
                cdTextCached = Component.translatable("combattoggle.hud.cooldown",
                        TextHelper.formatRemaining(cdSec * 1000L)).getString();
            }
            drawCentered(mc, ps, cdTextCached, textCenterX, baseY + (line++ * 11), rules.cooldownColor);
        }

        if (warmupActive) {
            long warmupSec = (warmupUntil - now + 999L) / 1000L;
            if (warmupSec != lastWarmupSecond) {
                lastWarmupSecond = warmupSec;
                warmupTextCached = Component.translatable("combattoggle.hud.warmup",
                        TextHelper.modeName(ClientCombatState.isPendingCombat()).getString(),
                        TextHelper.formatRemaining(warmupSec * 1000L)).getString();
            }
            drawCentered(mc, ps, warmupTextCached, textCenterX, baseY + (line * 11), 0xFFAAFFAA);
        }
    }

    private static void drawCentered(Minecraft mc, PoseStack ps, String text, int centerX, int y, int color) {
        mc.font.drawShadow(ps, text, centerX - (mc.font.width(text) / 2f), y, color);
    }
}
