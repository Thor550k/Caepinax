import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Deterministic pixel-art asset processor for the official Caepinax emblem.
 *
 * - Preserves exact 16-bit pixel art, dark outlines, compass star, and mountain shading.
 * - Removes low-alpha edge halos (alpha < 128) and isolated stray connected components (< 200 px).
 * - Scales all outputs exclusively with nearest-neighbor interpolation to keep pixel edges sharp.
 */
public class GenerateBrandingAssets {

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("Usage: java GenerateBrandingAssets.java <masterPng> <caepinaxRoot> <previewOutPng>");
            System.exit(1);
        }
        File masterFile = new File(args[0]);
        File projectRoot = new File(args[1]);
        File previewOut = new File(args[2]);
        File resDir = new File(projectRoot, "app/src/main/res");

        BufferedImage src = ImageIO.read(masterFile);
        BufferedImage cleaned = cleanEmblem(src);

        File cleanRef = new File(projectRoot, "branding/Caepinax_Logo_clean.png");
        cleanRef.getParentFile().mkdirs();
        ImageIO.write(cleaned, "png", cleanRef);

        BufferedImage monochromeSource = buildMonochromeSource(cleaned);

        // Adaptive foreground (108dp canvas; emblem at 60% = 64.8dp inside 66dp circle safe zone)
        // Adaptive monochrome (same 60% safe zone)
        int[][] adaptiveDensities = {
            {108, 48},   // mdpi
            {162, 72},   // hdpi
            {216, 96},   // xhdpi
            {324, 144},  // xxhdpi
            {432, 192}   // xxxhdpi
        };
        String[] buckets = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};

        for (int i = 0; i < buckets.length; i++) {
            File mipmapDir = new File(resDir, "mipmap-" + buckets[i]);
            mipmapDir.mkdirs();

            int adaptiveSize = adaptiveDensities[i][0];
            int legacySize = adaptiveDensities[i][1];

            BufferedImage fg = renderCenteredNearest(cleaned, adaptiveSize, (int) Math.round(adaptiveSize * 0.60));
            ImageIO.write(fg, "png", new File(mipmapDir, "ic_launcher_foreground.png"));

            BufferedImage mono = renderCenteredNearest(monochromeSource, adaptiveSize, (int) Math.round(adaptiveSize * 0.60));
            ImageIO.write(mono, "png", new File(mipmapDir, "ic_launcher_monochrome.png"));

            BufferedImage legacySquare = renderLegacyIcon(cleaned, legacySize, false);
            ImageIO.write(legacySquare, "png", new File(mipmapDir, "ic_launcher.png"));

            BufferedImage legacyRound = renderLegacyIcon(cleaned, legacySize, true);
            ImageIO.write(legacyRound, "png", new File(mipmapDir, "ic_launcher_round.png"));
        }

        // Splash screen emblems (576x576 transparent canvas; emblem 288px inside 160/288dp safe circle)
        File nodpiDir = new File(resDir, "drawable-nodpi");
        nodpiDir.mkdirs();

        BufferedImage splashDark = renderSplashDark(cleaned, 576);
        ImageIO.write(splashDark, "png", new File(nodpiDir, "caepinax_splash_emblem_dark.png"));

        BufferedImage splashLight = renderCenteredNearest(cleaned, 576, 288);
        ImageIO.write(splashLight, "png", new File(nodpiDir, "caepinax_splash_emblem_light.png"));

        // In-app About screen crisp pixel-art emblem (256x256)
        BufferedImage brandEmblem = renderCenteredNearest(cleaned, 256, 240);
        ImageIO.write(brandEmblem, "png", new File(nodpiDir, "caepinax_brand_emblem.png"));

        // Deterministic mask & contrast verification contact sheet
        previewOut.getParentFile().mkdirs();
        BufferedImage previewSheet = renderVerificationSheet(cleaned, monochromeSource);
        ImageIO.write(previewSheet, "png", previewOut);

        System.out.println("Generated all branding assets cleanly. Clean square size: "
            + cleaned.getWidth() + "x" + cleaned.getHeight());
    }

    private static BufferedImage cleanEmblem(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        boolean[][] mask = new boolean[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = (src.getRGB(x, y) >>> 24) & 0xFF;
                mask[y][x] = (a >= 128);
            }
        }

        // 8-connected component filtering: drop isolated stray specks (< 200 px)
        boolean[][] vis = new boolean[h][w];
        boolean[][] keep = new boolean[h][w];
        int[] dx = {1, -1, 0, 0, 1, 1, -1, -1};
        int[] dy = {0, 0, 1, -1, 1, -1, 1, -1};

        int minX = w, maxX = -1, minY = h, maxY = -1;
        int droppedComponents = 0, droppedPixels = 0;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (mask[y][x] && !vis[y][x]) {
                    List<int[]> comp = new ArrayList<>();
                    ArrayDeque<int[]> q = new ArrayDeque<>();
                    q.add(new int[]{x, y});
                    vis[y][x] = true;
                    while (!q.isEmpty()) {
                        int[] p = q.poll();
                        comp.add(p);
                        for (int d = 0; d < 8; d++) {
                            int nx = p[0] + dx[d], ny = p[1] + dy[d];
                            if (nx >= 0 && nx < w && ny >= 0 && ny < h && mask[ny][nx] && !vis[ny][nx]) {
                                vis[ny][nx] = true;
                                q.add(new int[]{nx, ny});
                            }
                        }
                    }
                    if (comp.size() >= 200) {
                        for (int[] p : comp) {
                            keep[p[1]][p[0]] = true;
                            if (p[0] < minX) minX = p[0];
                            if (p[0] > maxX) maxX = p[0];
                            if (p[1] < minY) minY = p[1];
                            if (p[1] > maxY) maxY = p[1];
                        }
                    } else {
                        droppedComponents++;
                        droppedPixels += comp.size();
                    }
                }
            }
        }

        int cropW = maxX - minX + 1;
        int cropH = maxY - minY + 1;
        int square = Math.max(cropW, cropH);
        int offX = (square - cropW) / 2;
        int offY = (square - cropH) / 2;

        BufferedImage out = new BufferedImage(square, square, BufferedImage.TYPE_INT_ARGB);
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                if (keep[y][x]) {
                    int rgb = src.getRGB(x, y) & 0x00FFFFFF;
                    out.setRGB(x - minX + offX, y - minY + offY, 0xFF000000 | rgb);
                }
            }
        }
        System.out.printf("Cleaned emblem bbox=(%d,%d)-(%d,%d) crop=%dx%d square=%dx%d droppedComps=%d droppedPx=%d%n",
            minX, minY, maxX, maxY, cropW, cropH, square, square, droppedComponents, droppedPixels);
        return out;
    }

    /**
     * Builds a crisp monochrome Material You themed-icon source preserving the outer ring,
     * 4-point compass star, and snow-capped mountain peaks as white-with-alpha.
     */
    private static BufferedImage buildMonochromeSource(BufferedImage cleaned) {
        int w = cleaned.getWidth(), h = cleaned.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = cleaned.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a >= 128) {
                    int r = (argb >>> 16) & 0xFF;
                    int g = (argb >>> 8) & 0xFF;
                    int b = argb & 0xFF;
                    // Differentiate bright snow caps/star highlights slightly via alpha cutout for crisp detail
                    double lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
                    int outAlpha = (lum > 205.0) ? 140 : 255;
                    out.setRGB(x, y, (outAlpha << 24) | 0x00FFFFFF);
                }
            }
        }
        return out;
    }

    private static BufferedImage renderCenteredNearest(BufferedImage src, int canvasSize, int emblemSize) {
        BufferedImage out = new BufferedImage(canvasSize, canvasSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
        int offset = (canvasSize - emblemSize) / 2;
        g.drawImage(src, offset, offset, emblemSize, emblemSize, null);
        g.dispose();
        return out;
    }

    private static BufferedImage renderLegacyIcon(BufferedImage cleaned, int size, boolean round) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Shape clip = round
            ? new Ellipse2D.Double(1, 1, size - 2, size - 2)
            : new RoundRectangle2D.Double(1, 1, size - 2, size - 2, size * 0.22, size * 0.22);
        g.setClip(clip);

        RadialGradientPaint bg = new RadialGradientPaint(
            size / 2f, size / 2f, size * 0.7f,
            new float[]{0f, 1f},
            new Color[]{new Color(0xEE, 0xF6, 0xFC), new Color(0xD6, 0xE8, 0xF6)}
        );
        g.setPaint(bg);
        g.fillRect(0, 0, size, size);

        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int emblemSize = (int) Math.round(size * (round ? 0.78 : 0.82));
        int offset = (size - emblemSize) / 2;
        g.drawImage(cleaned, offset, offset, emblemSize, emblemSize, null);

        g.setClip(null);
        g.setColor(new Color(0x16, 0x32, 0x56, 70));
        g.setStroke(new BasicStroke(Math.max(1f, size / 48f)));
        g.draw(clip);
        g.dispose();
        return out;
    }

    private static BufferedImage renderSplashDark(BufferedImage cleaned, int canvasSize) {
        BufferedImage out = new BufferedImage(canvasSize, canvasSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int discSize = 352; // Safely inside 160/288dp (320-384px) Android 12+ splash icon circle
        int discOff = (canvasSize - discSize) / 2;
        RadialGradientPaint bg = new RadialGradientPaint(
            canvasSize / 2f, canvasSize / 2f, discSize * 0.6f,
            new float[]{0f, 1f},
            new Color[]{new Color(0xEE, 0xF6, 0xFC), new Color(0xD8, 0xEA, 0xF7)}
        );
        g.setPaint(bg);
        g.fill(new Ellipse2D.Double(discOff, discOff, discSize, discSize));

        g.setColor(new Color(0x4F, 0xB8, 0xFF, 165));
        g.setStroke(new BasicStroke(4f));
        g.draw(new Ellipse2D.Double(discOff + 2, discOff + 2, discSize - 4, discSize - 4));

        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        int emblemSize = 276;
        int offset = (canvasSize - emblemSize) / 2;
        g.drawImage(cleaned, offset, offset, emblemSize, emblemSize, null);
        g.dispose();
        return out;
    }

    private static BufferedImage renderVerificationSheet(BufferedImage cleaned, BufferedImage mono) {
        int w = 960, h = 520;
        BufferedImage sheet = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // Top half: AMOLED Black background; Bottom half: High-Contrast Light background
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, w, h / 2);
        g.setColor(new Color(0xF4, 0xF7, 0xFA));
        g.fillRect(0, h / 2, w, h / 2);

        String[] labels = {"Circle Mask", "Squircle Mask", "Rounded Square", "Monochrome (Themed)"};
        int iconSize = 148;
        int spacing = (w - 4 * iconSize) / 5;

        for (int row = 0; row < 2; row++) {
            int y = (row == 0) ? 46 : (h / 2 + 46);
            for (int col = 0; col < 4; col++) {
                int x = spacing + col * (iconSize + spacing);
                drawMaskedPreview(g, cleaned, mono, x, y, iconSize, col, row == 0);
                g.setColor(row == 0 ? new Color(0xE8, 0xF0, 0xF8) : new Color(0x10, 0x20, 0x34));
                g.setFont(new Font("SansSerif", Font.BOLD, 15));
                FontMetrics fm = g.getFontMetrics();
                int tx = x + (iconSize - fm.stringWidth(labels[col])) / 2;
                g.drawString(labels[col], tx, y + iconSize + 28);
            }
        }
        g.dispose();
        return sheet;
    }

    private static void drawMaskedPreview(
        Graphics2D g, BufferedImage cleaned, BufferedImage mono,
        int x, int y, int size, int mode, boolean onDark
    ) {
        Shape clip;
        if (mode == 0 || mode == 3) {
            clip = new Ellipse2D.Double(x, y, size, size);
        } else if (mode == 1) {
            clip = new RoundRectangle2D.Double(x, y, size, size, size * 0.44, size * 0.44);
        } else {
            clip = new RoundRectangle2D.Double(x, y, size, size, size * 0.24, size * 0.24);
        }
        Shape oldClip = g.getClip();
        g.setClip(clip);

        if (mode == 3) {
            // Material You themed monochrome preview
            g.setColor(onDark ? new Color(0x17, 0x29, 0x3D) : new Color(0xD4, 0xE6, 0xF6));
            g.fillRect(x, y, size, size);
            BufferedImage tinted = tintMonochrome(mono, onDark ? new Color(0x88, 0xCE, 0xFF) : new Color(0x0D, 0x3B, 0x66));
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            int pad = (int) Math.round(size * 0.12);
            g.drawImage(tinted, x + pad, y + pad, size - 2 * pad, size - 2 * pad, null);
        } else {
            RadialGradientPaint bg = new RadialGradientPaint(
                x + size / 2f, y + size / 2f, size * 0.65f,
                new float[]{0f, 1f},
                new Color[]{new Color(0xEE, 0xF6, 0xFC), new Color(0xD6, 0xE8, 0xF6)}
            );
            g.setPaint(bg);
            g.fillRect(x, y, size, size);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            int pad = (int) Math.round(size * 0.10);
            g.drawImage(cleaned, x + pad, y + pad, size - 2 * pad, size - 2 * pad, null);
        }
        g.setClip(oldClip);
    }

    private static BufferedImage tintMonochrome(BufferedImage mono, Color tint) {
        int w = mono.getWidth(), h = mono.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int rgb = tint.getRGB() & 0x00FFFFFF;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = (mono.getRGB(x, y) >>> 24) & 0xFF;
                if (a > 0) out.setRGB(x, y, (a << 24) | rgb);
            }
        }
        return out;
    }
}
