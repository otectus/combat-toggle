import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Regenerates the two compact HUD badges used when {@code compactHud = true}:
 * {@code assets/combattoggle/textures/gui/combat_compact.png} and {@code peace_compact.png}.
 *
 * <p>Both are 19x19 — the same height as the wide labelled badges, so the two modes line up
 * vertically and the timers beneath them do not jump when a player switches.
 *
 * <p>Run with the JDK's single-file source launcher:
 * <pre>java tools/GenerateCompactHudTextures.java src/main/resources/assets/combattoggle/textures/gui</pre>
 */
public final class GenerateCompactHudTextures {

    private static final int SIZE = 19;
    /** The glyph is drawn supersampled and downscaled, so its diagonals survive at 19 px. */
    private static final int SUPERSAMPLE = 8;

    private static final Color OUTLINE     = new Color(0x10, 0x10, 0x10);
    private static final Color BEVEL_LIGHT = new Color(0x9C, 0x9C, 0x9C);
    private static final Color BEVEL_DARK  = new Color(0x3A, 0x3A, 0x3A);

    private static final Color COMBAT_FILL = new Color(0x8E, 0x24, 0x24);
    private static final Color PEACE_FILL  = new Color(0x24, 0x46, 0x8E);
    private static final Color GLYPH       = new Color(0xF2, 0xF2, 0xF6);

    public static void main(String[] args) throws Exception {
        File dir = new File(args.length > 0 ? args[0] : "src/main/resources/assets/combattoggle/textures/gui");
        dir.mkdirs();

        ImageIO.write(badge(COMBAT_FILL, true), "PNG", new File(dir, "combat_compact.png"));
        ImageIO.write(badge(PEACE_FILL, false), "PNG", new File(dir, "peace_compact.png"));
        System.out.println("Wrote combat_compact.png and peace_compact.png to " + dir.getAbsolutePath());
    }

    private static BufferedImage badge(Color fill, boolean swords) {
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

        // Frame, matching the wide badges: black outline, light/dark bevel, then the tinted field.
        g.setColor(OUTLINE);
        g.fillRect(0, 0, SIZE, SIZE);
        g.setColor(BEVEL_LIGHT);
        g.fillRect(1, 1, SIZE - 2, SIZE - 2);
        g.setColor(BEVEL_DARK);
        g.fillRect(2, SIZE - 2, SIZE - 3, 1);
        g.fillRect(SIZE - 2, 2, 1, SIZE - 3);
        g.setColor(fill);
        g.fillRect(2, 2, SIZE - 4, SIZE - 4);

        g.drawImage(glyph(swords), 0, 0, null);
        g.dispose();
        return img;
    }

    /** The white emblem, rendered large and downscaled so its edges stay smooth at badge size. */
    private static BufferedImage glyph(boolean swords) {
        int big = SIZE * SUPERSAMPLE;
        BufferedImage hi = new BufferedImage(big, big, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = hi.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(GLYPH);
        g.scale(SUPERSAMPLE, SUPERSAMPLE);
        g.translate(SIZE / 2.0, SIZE / 2.0);

        if (swords) {
            drawBlade(g, Math.toRadians(32));
            drawBlade(g, Math.toRadians(-32));
        } else {
            Path2D shield = new Path2D.Double();
            shield.moveTo(0, -6.5);
            shield.lineTo(5, -4.8);
            shield.lineTo(5, 0.5);
            shield.curveTo(5, 4.2, 2.4, 5.8, 0, 6.8);
            shield.curveTo(-2.4, 5.8, -5, 4.2, -5, 0.5);
            shield.lineTo(-5, -4.8);
            shield.closePath();
            g.fill(shield);
        }
        g.dispose();

        BufferedImage out = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D dg = out.createGraphics();
        dg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        dg.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        dg.drawImage(hi, 0, 0, SIZE, SIZE, null);
        dg.dispose();
        return out;
    }

    private static void drawBlade(Graphics2D g, double angle) {
        Graphics2D b = (Graphics2D) g.create();
        b.rotate(angle);
        b.translate(0, 1.4);
        Path2D blade = new Path2D.Double();
        blade.moveTo(0, -7.4);
        blade.lineTo(0.9, -5.4);
        blade.lineTo(0.9, 1.3);
        blade.lineTo(-0.9, 1.3);
        blade.lineTo(-0.9, -5.4);
        blade.closePath();
        b.fill(blade);
        // At 19 px the guard is the only thing distinguishing crossed swords from a plain X, so it
        // is drawn wide enough to survive the downscale; the grip and pommel are dropped as they
        // would be sub-pixel noise.
        b.fill(new java.awt.geom.Rectangle2D.Double(-2.9, 1.3, 5.8, 1.2));
        b.fill(new java.awt.geom.Rectangle2D.Double(-0.9, 2.5, 1.8, 2.4));
        b.dispose();
    }

    private GenerateCompactHudTextures() {}
}
