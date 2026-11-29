import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Tegner appikonet til Fyrtimer: moerk tile, orange flamme i en ur-ring.
 * Bruges til PNG-densiteterne (mipmap-*dpi); det adaptive ikon er vektorer i res/drawable.
 *
 * Koer fra repo-roden:
 *   java tools/MakeIcon.java fyrtimer-android/app/src/main/res [preview.png]
 */
public final class MakeIcon {

    /** Flamme i normaliserede koordinater: spids oeverst, bund i y=1, bredde 0.06..0.92. */
    private static final String FLAME =
            "M 0.34,0 C 0.40,0.12 0.52,0.22 0.54,0.40 C 0.56,0.30 0.62,0.19 0.74,0.22 "
                    + "C 0.68,0.34 0.80,0.42 0.86,0.58 C 0.92,0.80 0.78,1 0.50,1 "
                    + "C 0.22,1 0.06,0.84 0.10,0.60 C 0.13,0.42 0.26,0.28 0.34,0 Z";

    private static final Color BG_TOP = new Color(0x18, 0x21, 0x2B);
    private static final Color BG_BOTTOM = new Color(0x09, 0x0C, 0x10);
    private static final Color GLOW = new Color(0xFF, 0x8A, 0x3D);
    private static final Color RING_ARC = new Color(0xFF, 0xB0, 0x66);
    private static final Color FLAME_TIP = new Color(0xFF, 0x6E, 0x1E);
    private static final Color FLAME_MID = new Color(0xFF, 0xA1, 0x4F);
    private static final Color FLAME_BASE = new Color(0xFF, 0xE6, 0xBE);

    public static void main(String[] args) throws IOException {
        String res = args.length > 0 ? args[0] : "fyrtimer-android/app/src/main/res";
        String[][] densities = {
                {"mdpi", "48"}, {"hdpi", "72"}, {"xhdpi", "96"},
                {"xxhdpi", "144"}, {"xxxhdpi", "192"}
        };
        for (String[] density : densities) {
            int px = Integer.parseInt(density[1]);
            File dir = new File(res, "mipmap-" + density[0]);
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("Kan ikke oprette " + dir);
            }
            ImageIO.write(render(px, false), "png", new File(dir, "ic_launcher.png"));
            ImageIO.write(render(px, true), "png", new File(dir, "ic_launcher_round.png"));
            System.out.println("mipmap-" + density[0] + ": " + px + " px");
        }
        if (args.length > 1) {
            ImageIO.write(render(1024, false), "png", new File(args[1]));
            System.out.println("Forhaandsvisning: " + args[1]);
        }
    }

    private static BufferedImage render(int px, boolean round) {
        int big = px * 4;
        BufferedImage img = new BufferedImage(big, big, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        double s = big;
        Shape tile = round
                ? new Ellipse2D.Double(0, 0, s, s)
                : new RoundRectangle2D.Double(0, 0, s, s, 0.235 * s, 0.235 * s);
        g.clip(tile);
        g.setPaint(new GradientPaint(0, 0, BG_TOP, 0, (float) s, BG_BOTTOM));
        g.fill(tile);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(0.5 * s, 0.20 * s), (float) (0.55 * s),
                new float[]{0f, 1f},
                new Color[]{withAlpha(GLOW, 0x1C), withAlpha(GLOW, 0x00)}));
        g.fill(tile);
        drawMark(g, 0.5 * s, 0.5 * s, 0.66 * s);
        g.dispose();
        return halve(img, px);
    }

    /** Ur-ring med flamme. u = ringens ydre diameter. */
    private static void drawMark(Graphics2D g, double cx, double cy, double u) {
        double r = u / 2;
        g.setStroke(new BasicStroke((float) (0.062 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

        // Bue fra kl. 8 over venstre, top og hoejre til kl. 4 - aabent nederst.
        g.setColor(RING_ARC);
        g.draw(new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, 240, -300, Arc2D.OPEN));

        double h = 0.68 * u;
        double base = cy + 0.30 * u;
        Shape flame = transform(parse(FLAME), cx, base - h, h);
        g.setPaint(new LinearGradientPaint(new Point2D.Double(cx, base - h), new Point2D.Double(cx, base),
                new float[]{0f, 0.55f, 1f},
                new Color[]{FLAME_TIP, FLAME_MID, FLAME_BASE}));
        g.fill(flame);
    }

    private static Shape transform(Path2D path, double centerX, double topY, double size) {
        AffineTransform at = new AffineTransform();
        at.translate(centerX - 0.5 * size, topY);
        at.scale(size, size);
        return at.createTransformedShape(path);
    }

    private static Path2D parse(String d) {
        Path2D.Double path = new Path2D.Double();
        String[] tokens = d.replace(",", " ").trim().split("\\s+");
        int i = 0;
        while (i < tokens.length) {
            String cmd = tokens[i++];
            if ("M".equals(cmd)) {
                path.moveTo(num(tokens[i++]), num(tokens[i++]));
            } else if ("C".equals(cmd)) {
                double x1 = num(tokens[i++]);
                double y1 = num(tokens[i++]);
                double x2 = num(tokens[i++]);
                double y2 = num(tokens[i++]);
                double x3 = num(tokens[i++]);
                double y3 = num(tokens[i++]);
                path.curveTo(x1, y1, x2, y2, x3, y3);
            } else if ("Z".equals(cmd) || "z".equals(cmd)) {
                path.closePath();
            } else {
                throw new IllegalArgumentException("Ukendt kommando: " + cmd);
            }
        }
        return path;
    }

    private static double num(String token) {
        return Double.parseDouble(token);
    }

    private static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }

    /** Halverer trinvist, saa kanterne bliver rene. */
    private static BufferedImage halve(BufferedImage source, int target) {
        BufferedImage img = source;
        while (img.getWidth() > target) {
            int size = Math.max(target, img.getWidth() / 2);
            BufferedImage next = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img, 0, 0, size, size, null);
            g.dispose();
            img = next;
        }
        return img;
    }
}
