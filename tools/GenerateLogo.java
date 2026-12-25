import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Regenerates {@code src/main/resources/logo.png}, the Forge mod-list logo.
 *
 * <p>The asset is committed, so this generator is only needed when the artwork changes. Keeping it
 * in the repository means the logo is reproducible instead of being an opaque binary nobody can edit.
 *
 * <p>Run with the JDK's single-file source launcher:
 * <pre>java tools/GenerateLogo.java src/main/resources/logo.png</pre>
 *
 * <p>The design deliberately echoes the two HUD badges in
 * {@code assets/combattoggle/textures/gui}: a beveled stone frame around a two-tone field, red
 * (Combat, crossed swords) on the left and blue (Peace, shield) on the right.
 */
public final class GenerateLogo {

    private static final int SIZE = 128;

    private static final Color OUTLINE      = new Color(0x10, 0x10, 0x10);
    private static final Color BEVEL_LIGHT  = new Color(0x9C, 0x9C, 0x9C);
    private static final Color BEVEL_DARK   = new Color(0x3A, 0x3A, 0x3A);
    private static final Color STONE        = new Color(0x6B, 0x6B, 0x6B);

    private static final Color COMBAT_TOP   = new Color(0xB8, 0x33, 0x33);
    private static final Color COMBAT_BOTsp = new Color(0x64, 0x17, 0x17);
    private static final Color PEACE_TOP    = new Color(0x33, 0x5F, 0xB8);
    private static final Color PEACE_BOT    = new Color(0x17, 0x2A, 0x64);

    private static final Color BLADE        = new Color(0xEC, 0xEC, 0xF2);
    private static final Color BLADE_SHADE  = new Color(0xA8, 0xA8, 0xB4);
    private static final Color GOLD         = new Color(0xD8, 0xA8, 0x2E);
    private static final Color GOLD_SHADE   = new Color(0x8C, 0x6A, 0x18);
    private static final Color SHIELD_FACE  = new Color(0xDC, 0xE6, 0xF4);
    private static final Color SHIELD_SHADE = new Color(0x8F, 0xA8, 0xC8);

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "src/main/resources/logo.png");

        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();

        // The frame is axis-aligned, so it is drawn with antialiasing off to keep the bevel
        // crisp at every mod-list scale. The emblems turn it back on for their diagonals.
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        drawFrame(g);
        drawField(g);

        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        drawCrossedSwords(g, 36, 64);
        drawShield(g, 92, 64);

        g.dispose();

        File parent = out.getParentFile();
        if (parent != null) parent.mkdirs();
        ImageIO.write(img, "PNG", out);
        System.out.println("Wrote " + out.getAbsolutePath() + " (" + SIZE + "x" + SIZE + ")");
    }

    /** Black outline, then a light/dark bevel pair, then the stone ring. */
    private static void drawFrame(Graphics2D g) {
        g.setColor(OUTLINE);
        g.fillRect(0, 0, SIZE, SIZE);

        g.setColor(BEVEL_LIGHT);
        g.fillRect(2, 2, SIZE - 4, SIZE - 4);
        g.setColor(BEVEL_DARK);
        // Bottom and right edges of the bevel band read as the shadowed side.
        g.fillRect(4, SIZE - 4, SIZE - 4, 2);
        g.fillRect(SIZE - 4, 4, 2, SIZE - 4);

        g.setColor(STONE);
        g.fillRect(4, 4, SIZE - 8, SIZE - 8);

        g.setColor(OUTLINE);
        g.fillRect(7, 7, SIZE - 14, SIZE - 14);
    }

    /** The two-tone interior: Combat red on the left, Peace blue on the right. */
    private static void drawField(Graphics2D g) {
        int x = 8, y = 8, w = SIZE - 16, h = SIZE - 16;
        int half = w / 2;

        g.setPaint(new GradientPaint(0, y, COMBAT_TOP, 0, y + h, COMBAT_BOTsp));
        g.fillRect(x, y, half - 1, h);

        g.setPaint(new GradientPaint(0, y, PEACE_TOP, 0, y + h, PEACE_BOT));
        g.fillRect(x + half + 1, y, half - 1, h);

        g.setPaint(OUTLINE);
        g.fillRect(x + half - 1, y, 2, h);
    }

    private static void drawCrossedSwords(Graphics2D g, int cx, int cy) {
        drawSword(g, cx, cy, Math.toRadians(28));
        drawSword(g, cx, cy, Math.toRadians(-28));
    }

    /** One sword, drawn pointing up around the origin and then rotated into place. */
    private static void drawSword(Graphics2D g, int cx, int cy, double angleRad) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);
        g.rotate(angleRad);
        // Slide the sword down its own axis after rotating, so the blades cross near mid-blade
        // instead of at the guards -- crossing at the guards reads as a pair of scissors.
        g.translate(0, 12);

        Path2D blade = new Path2D.Double();
        blade.moveTo(0, -40);      // point
        blade.lineTo(4.5, -30);
        blade.lineTo(4.5, 8);
        blade.lineTo(-4.5, 8);
        blade.lineTo(-4.5, -30);
        blade.closePath();

        g.setColor(BLADE);
        g.fill(blade);

        // Fuller: a darker stripe down the right side of the blade gives it depth.
        Path2D fuller = new Path2D.Double();
        fuller.moveTo(1.4, -31);
        fuller.lineTo(4.5, -27);
        fuller.lineTo(4.5, 8);
        fuller.lineTo(1.4, 8);
        fuller.closePath();
        g.setColor(BLADE_SHADE);
        g.fill(fuller);

        g.setColor(GOLD);
        g.fillRect(-13, 8, 26, 6);          // cross guard
        g.fillRect(-3, 14, 6, 12);          // grip
        g.setColor(GOLD_SHADE);
        g.fillRect(6, 8, 7, 6);             // shaded half of the guard
        g.fill(new Ellipse2D.Double(-5, 24, 10, 10));
        g.setColor(GOLD);
        g.fill(new Ellipse2D.Double(-5, 24, 7, 7));   // pommel highlight

        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(1.6f));
        g.draw(blade);

        g.setTransform(saved);
    }

    private static void drawShield(Graphics2D g, int cx, int cy) {
        AffineTransform saved = g.getTransform();
        g.translate(cx, cy);

        Path2D shield = new Path2D.Double();
        shield.moveTo(0, -40);
        shield.lineTo(26, -30);
        shield.lineTo(26, 2);
        shield.curveTo(26, 24, 12, 34, 0, 40);
        shield.curveTo(-12, 34, -26, 24, -26, 2);
        shield.lineTo(-26, -30);
        shield.closePath();

        g.setColor(SHIELD_FACE);
        g.fill(shield);

        // Right half in shade, so the shield reads as a solid object rather than a flat cutout.
        Shape savedClip = g.getClip();
        g.clip(shield);
        g.setColor(SHIELD_SHADE);
        g.fillRect(2, -42, 40, 84);
        g.setClip(savedClip);

        g.setColor(OUTLINE);
        g.setStroke(new BasicStroke(2.4f));
        g.draw(shield);

        // Inner chevron emblem.
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D chevron = new Path2D.Double();
        chevron.moveTo(-13, -4);
        chevron.lineTo(0, 12);
        chevron.lineTo(13, -4);
        g.draw(chevron);

        g.setTransform(saved);
    }

    private GenerateLogo() {}
}
