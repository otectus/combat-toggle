package com.runecraft.combattoggle.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.runecraft.combattoggle.CombatToggle;
import com.runecraft.combattoggle.common.CTConfig;
import com.runecraft.combattoggle.common.ClientRules;
import com.runecraft.combattoggle.common.HudAnchor;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * In-game HUD configuration, reachable from Mods → Combat Toggle → Config.
 *
 * <p>The headline feature is the <b>draggable preview</b>. The anchor-plus-offset model is precise but
 * genuinely hard to reason about in a TOML file — "is +6 on a BOTTOM_RIGHT anchor up or down?" is the
 * single most predictable support question this design generates. Here the user drags the indicator to
 * where they want it, and the screen back-solves the offsets for the current anchor via
 * {@link HudAnchor#computeOffsets}, so the stored config stays anchor-relative and still behaves
 * correctly when the window is resized.
 *
 * <p>Hand-built on vanilla widgets — no Cloth Config or other third-party dependency.
 */
public final class CombatToggleConfigScreen extends Screen {

    private static final ResourceLocation PEACE_TEX = new ResourceLocation(CombatToggle.MODID, "textures/gui/peace.png");
    private static final ResourceLocation COMBAT_TEX = new ResourceLocation(CombatToggle.MODID, "textures/gui/combat.png");
    private static final int HUD_W = 51;
    private static final int HUD_H = 19;

    private final Screen parent;

    // Working copy; only written to the config file when Done is pressed.
    private boolean hudEnabled;
    private boolean showInCombat;
    private boolean showInPeace;
    private boolean showTimers;
    private boolean textOnly;
    private boolean lowTimeFlash;
    private boolean soundOnModeChange;
    private boolean soundOnTagExpiry;
    private HudAnchor anchor;
    private int offsetX;
    private int offsetY;
    private double scale;

    private boolean dragging;
    private int dragGrabX;
    private int dragGrabY;
    private boolean previewCombat = true;

    public CombatToggleConfigScreen(Screen parent) {
        super(Component.translatable("combattoggle.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        ClientRules.Rules r = ClientRules.get();
        hudEnabled = r.hudEnabled;
        showInCombat = r.showInCombat;
        showInPeace = r.showInPeace;
        showTimers = r.showTimers;
        textOnly = r.textOnly;
        lowTimeFlash = r.lowTimeFlash;
        soundOnModeChange = r.soundOnModeChange;
        soundOnTagExpiry = r.soundOnTagExpiry;
        anchor = r.anchor;
        offsetX = r.offsetX;
        offsetY = r.offsetY;
        scale = r.scale;

        int col1 = this.width / 2 - 155;
        int col2 = this.width / 2 + 5;
        int w = 150;
        int y = 40;

        addRenderableWidget(toggle(col1, y, w, "combattoggle.config.hud_enabled", () -> hudEnabled, v -> hudEnabled = v));
        addRenderableWidget(toggle(col2, y, w, "combattoggle.config.show_timers", () -> showTimers, v -> showTimers = v));
        y += 24;
        addRenderableWidget(toggle(col1, y, w, "combattoggle.config.show_combat", () -> showInCombat, v -> showInCombat = v));
        addRenderableWidget(toggle(col2, y, w, "combattoggle.config.show_peace", () -> showInPeace, v -> showInPeace = v));
        y += 24;
        addRenderableWidget(toggle(col1, y, w, "combattoggle.config.text_only", () -> textOnly, v -> textOnly = v));
        addRenderableWidget(toggle(col2, y, w, "combattoggle.config.low_time_flash", () -> lowTimeFlash, v -> lowTimeFlash = v));
        y += 24;
        addRenderableWidget(toggle(col1, y, w, "combattoggle.config.sound_mode", () -> soundOnModeChange, v -> soundOnModeChange = v));
        addRenderableWidget(toggle(col2, y, w, "combattoggle.config.sound_expiry", () -> soundOnTagExpiry, v -> soundOnTagExpiry = v));
        y += 24;

        addRenderableWidget(new Button(col1, y, w, 20,
                Component.translatable("combattoggle.config.anchor", anchor.name()),
                b -> {
                    anchor = anchor.next();
                    // Keep the preview where it is on screen while the anchor changes underneath it.
                    int[] xy = previewPosition();
                    int[] offs = HudAnchor.computeOffsets(anchor, xy[0], xy[1], this.width, this.height,
                            scaledW(), scaledH());
                    offsetX = offs[0];
                    offsetY = offs[1];
                    b.setMessage(Component.translatable("combattoggle.config.anchor", anchor.name()));
                }));
        addRenderableWidget(new Button(col2, y, w, 20,
                Component.translatable("combattoggle.config.preview_mode",
                        Component.translatable(previewCombat ? "combattoggle.msg.mode_combat" : "combattoggle.msg.mode_peace")),
                b -> {
                    previewCombat = !previewCombat;
                    b.setMessage(Component.translatable("combattoggle.config.preview_mode",
                            Component.translatable(previewCombat ? "combattoggle.msg.mode_combat" : "combattoggle.msg.mode_peace")));
                }));
        y += 24;

        addRenderableWidget(new DoubleSlider(col1, y, w, 20, "combattoggle.config.scale",
                scale, 0.5D, 3.0D, v -> scale = v));
        addRenderableWidget(new Button(col2, y, w, 20,
                Component.translatable("combattoggle.config.reset"),
                b -> {
                    anchor = HudAnchor.TOP_CENTER;
                    offsetX = 0;
                    offsetY = 6;
                    scale = 1.0D;
                    rebuildWidgets();
                }));
        y += 30;

        addRenderableWidget(new Button(this.width / 2 - 100, y, 200, 20,
                CommonComponents.GUI_DONE, b -> onClose()));
    }

    private Button toggle(int x, int y, int w, String key, java.util.function.BooleanSupplier getter,
                          java.util.function.Consumer<Boolean> setter) {
        return new Button(x, y, w, 20, label(key, getter.getAsBoolean()), b -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            b.setMessage(label(key, next));
        });
    }

    private static Component label(String key, boolean value) {
        return Component.translatable(key)
                .append(": ")
                .append(Component.translatable(value ? "combattoggle.config.on" : "combattoggle.config.off"));
    }

    // ----- preview + dragging

    private int scaledW() {
        return (int) (HUD_W * scale);
    }

    private int scaledH() {
        return (int) (HUD_H * scale);
    }

    private int[] previewPosition() {
        return HudAnchor.computeXY(anchor, offsetX, offsetY, this.width, this.height, scaledW(), scaledH());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int[] xy = previewPosition();
            if (mouseX >= xy[0] && mouseX <= xy[0] + scaledW()
                    && mouseY >= xy[1] && mouseY <= xy[1] + scaledH()) {
                dragging = true;
                dragGrabX = (int) (mouseX - xy[0]);
                dragGrabY = (int) (mouseY - xy[1]);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging) {
            int newX = (int) mouseX - dragGrabX;
            int newY = (int) mouseY - dragGrabY;
            // Keep the whole indicator on screen; an off-screen HUD is indistinguishable from a broken one.
            newX = Math.max(0, Math.min(this.width - scaledW(), newX));
            newY = Math.max(0, Math.min(this.height - scaledH(), newY));
            int[] offs = HudAnchor.computeOffsets(anchor, newX, newY, this.width, this.height, scaledW(), scaledH());
            offsetX = offs[0];
            offsetY = offs[1];
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging && button == 0) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void render(PoseStack ps, int mouseX, int mouseY, float partialTick) {
        renderBackground(ps);
        drawCenteredString(ps, this.font, this.title, this.width / 2, 14, 0xFFFFFF);
        super.render(ps, mouseX, mouseY, partialTick);

        renderPreview(ps);

        drawCenteredString(ps, this.font,
                Component.translatable("combattoggle.config.drag_hint").getString(),
                this.width / 2, this.height - 34, 0xA0A0A0);
        drawCenteredString(ps, this.font,
                Component.translatable("combattoggle.config.offsets", offsetX, offsetY).getString(),
                this.width / 2, this.height - 22, 0xA0A0A0);
    }

    private void renderPreview(PoseStack ps) {
        int[] xy = previewPosition();
        int x = xy[0];
        int y = xy[1];

        // A dashed-looking bounding box makes the draggable target obvious even when the HUD is hidden.
        int border = dragging ? 0xFFFFFF55 : 0x80FFFFFF;
        GuiComponent.fill(ps, x - 1, y - 1, x + scaledW() + 1, y, border);
        GuiComponent.fill(ps, x - 1, y + scaledH(), x + scaledW() + 1, y + scaledH() + 1, border);
        GuiComponent.fill(ps, x - 1, y, x, y + scaledH(), border);
        GuiComponent.fill(ps, x + scaledW(), y, x + scaledW() + 1, y + scaledH(), border);

        if (textOnly) {
            String label = Component.translatable(previewCombat
                    ? "combattoggle.msg.mode_combat" : "combattoggle.msg.mode_peace").getString();
            this.font.drawShadow(ps, label, x + (scaledW() / 2f) - (this.font.width(label) / 2f), y, 0xFFFF5555);
            return;
        }

        ps.pushPose();
        ps.translate(x, y, 0);
        ps.scale((float) scale, (float) scale, 1.0f);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderTexture(0, previewCombat ? COMBAT_TEX : PEACE_TEX);
        GuiComponent.blit(ps, 0, 0, 0, 0, HUD_W, HUD_H, HUD_W, HUD_H);
        ps.popPose();
        RenderSystem.disableBlend();
    }

    @Override
    public void onClose() {
        save();
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    private void save() {
        CTConfig.hudEnabled.set(hudEnabled);
        CTConfig.hudShowInCombatMode.set(showInCombat);
        CTConfig.hudShowInPeaceMode.set(showInPeace);
        CTConfig.hudShowTimers.set(showTimers);
        CTConfig.hudTextOnly.set(textOnly);
        CTConfig.hudLowTimeFlash.set(lowTimeFlash);
        CTConfig.hudSoundOnModeChange.set(soundOnModeChange);
        CTConfig.hudSoundOnTagExpiry.set(soundOnTagExpiry);
        CTConfig.hudAnchor.set(anchor);
        CTConfig.hudOffsetX.set(offsetX);
        CTConfig.hudOffsetY.set(offsetY);
        CTConfig.hudScale.set(scale);
        CTConfig.CLIENT_SPEC.save();
        ClientRules.rebuildFromConfig();
    }

    /** Minimal double slider; vanilla's own sliders are all bound to specific options. */
    private static final class DoubleSlider extends AbstractSliderButton {
        private final String key;
        private final double min;
        private final double max;
        private final java.util.function.DoubleConsumer sink;

        DoubleSlider(int x, int y, int w, int h, String key, double initial, double min, double max,
                     java.util.function.DoubleConsumer sink) {
            super(x, y, w, h, Component.empty(), (initial - min) / (max - min));
            this.key = key;
            this.min = min;
            this.max = max;
            this.sink = sink;
            updateMessage();
        }

        private double actual() {
            return min + (max - min) * this.value;
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable(key).append(": " + String.format("%.2f", actual())));
        }

        @Override
        protected void applyValue() {
            sink.accept(actual());
        }
    }
}
