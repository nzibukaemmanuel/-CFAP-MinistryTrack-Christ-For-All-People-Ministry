package com.cfap.ministrytrack.documents;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import org.springframework.http.HttpStatus;

/**
 * Prepares an uploaded photo for the web. The image is decoded, turned upright according to the camera's orientation,
 * shrunk to at most {@value #MAX_SIDE} pixels on its longest side and written again. Writing a fresh file drops every piece of
 * metadata, including the GPS position and camera details phones embed, so a published photo never leaks where it was taken.
 * An undecodable file is refused, and a decompression bomb (huge pixel count) is refused before it is decoded.
 */
final class ImageOptimizer {
    static final int MAX_SIDE = 1600;
    private static final long MAX_PIXELS = 40_000_000L;
    private static final float JPEG_QUALITY = 0.85f;

    private ImageOptimizer() { }

    /** @param ext png, jpg or jpeg. @return the optimized bytes in the same format. */
    static byte[] optimize(byte[] original, String ext) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw mismatch();
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_PIXELS) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "IMAGE_TOO_LARGE", "This photo has too many pixels. Choose a smaller one");
                BufferedImage img = reader.read(0);
                boolean jpeg = !"png".equals(ext);
                if (jpeg) img = orient(img, exifOrientation(original));
                img = shrink(img, jpeg);
                return write(img, jpeg);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ApiException a) throw a;
            throw mismatch();
        }
    }

    private static ApiException mismatch() {
        return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_CONTENT_MISMATCH", "The file content does not match its extension");
    }

    private static BufferedImage shrink(BufferedImage src, boolean opaque) {
        int w = src.getWidth(), h = src.getHeight(), longest = Math.max(w, h);
        double scale = longest > MAX_SIDE ? (double) MAX_SIDE / longest : 1.0;
        int nw = Math.max(1, (int) Math.round(w * scale)), nh = Math.max(1, (int) Math.round(h * scale));
        boolean alpha = src.getColorModel().hasAlpha() && !opaque;
        if (scale == 1.0 && (alpha ? src.getType() == BufferedImage.TYPE_INT_ARGB : src.getType() == BufferedImage.TYPE_INT_RGB)) return src;
        BufferedImage out = new BufferedImage(nw, nh, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try {
            if (!alpha) { g.setColor(java.awt.Color.WHITE); g.fillRect(0, 0, nw, nh); }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, nw, nh, null);
        } finally { g.dispose(); }
        return out;
    }

    private static byte[] write(BufferedImage img, boolean jpeg) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!jpeg) {
            if (!ImageIO.write(img, "png", out)) throw mismatch();
            return out.toByteArray();
        }
        ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (var os = ImageIO.createImageOutputStream(out)) {
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(JPEG_QUALITY);
            w.setOutput(os);
            w.write(null, new IIOImage(img, null, null), p);
        } finally { w.dispose(); }
        return out.toByteArray();
    }

    /** Rotates or mirrors the picture the way the camera's EXIF orientation (1 to 8) asks. */
    static BufferedImage orient(BufferedImage src, int orientation) {
        if (orientation <= 1 || orientation > 8) return src;
        int w = src.getWidth(), h = src.getHeight();
        boolean swap = orientation >= 5;
        AffineTransform t = new AffineTransform();
        switch (orientation) {
            case 2 -> { t.scale(-1, 1); t.translate(-w, 0); }
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
            case 4 -> { t.scale(1, -1); t.translate(0, -h); }
            case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
            case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            default -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
        }
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        try { g.drawImage(src, t, null); } finally { g.dispose(); }
        return out;
    }

    /** Reads the orientation tag from a JPEG's EXIF block; 1 (upright) when there is none or it is unreadable. */
    static int exifOrientation(byte[] d) {
        try {
            if (d.length < 4 || (d[0] & 0xFF) != 0xFF || (d[1] & 0xFF) != 0xD8) return 1;
            int pos = 2;
            while (pos + 4 <= d.length && (d[pos] & 0xFF) == 0xFF) {
                int marker = d[pos + 1] & 0xFF;
                int len = ((d[pos + 2] & 0xFF) << 8) | (d[pos + 3] & 0xFF);
                if (marker == 0xDA) break; // start of image data
                if (marker == 0xE1 && len >= 16 && d[pos + 4] == 'E' && d[pos + 5] == 'x' && d[pos + 6] == 'i' && d[pos + 7] == 'f') {
                    int tiff = pos + 10;
                    boolean le = d[tiff] == 'I';
                    int ifd = tiff + u32(d, tiff + 4, le);
                    int n = u16(d, ifd, le);
                    for (int i = 0; i < n; i++) {
                        int e = ifd + 2 + i * 12;
                        if (u16(d, e, le) == 0x0112) return u16(d, e + 8, le);
                    }
                    return 1;
                }
                pos += 2 + len;
            }
        } catch (RuntimeException ignored) { /* a damaged EXIF block just means "upright" */ }
        return 1;
    }

    private static int u16(byte[] d, int p, boolean le) { return le ? (d[p] & 0xFF) | ((d[p + 1] & 0xFF) << 8) : ((d[p] & 0xFF) << 8) | (d[p + 1] & 0xFF); }

    private static int u32(byte[] d, int p, boolean le) { return le ? u16(d, p, true) | (u16(d, p + 2, true) << 16) : (u16(d, p, false) << 16) | u16(d, p + 2, false); }
}
