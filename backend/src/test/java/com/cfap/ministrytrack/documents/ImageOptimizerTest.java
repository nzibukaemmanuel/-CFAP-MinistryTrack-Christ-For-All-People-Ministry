package com.cfap.ministrytrack.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageOptimizerTest {
    private static byte[] encode(int w, int h, String format) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    /** Inserts an EXIF block (orientation tag plus a GPS-like marker string) right after the JPEG start marker. */
    private static byte[] withExif(byte[] jpeg, int orientation) {
        byte[] marker = "GPS-LAT-1.2345".getBytes(StandardCharsets.US_ASCII);
        byte[] tiff = {'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0};
        int len = 2 + 6 + tiff.length + marker.length;
        var out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xFF); out.write(0xE1); out.write(len >> 8); out.write(len & 0xFF);
        out.writeBytes(new byte[] {'E', 'x', 'i', 'f', 0, 0});
        out.writeBytes(tiff); out.writeBytes(marker);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static BufferedImage read(byte[] b) throws Exception { return ImageIO.read(new ByteArrayInputStream(b)); }

    @Test
    void bigPhotosAreShrunkAndKeepTheirShape() throws Exception {
        for (String ext : new String[] {"jpg", "png"}) {
            BufferedImage out = read(ImageOptimizer.optimize(encode(3200, 2000, "jpg".equals(ext) ? "jpg" : "png"), ext));
            assertThat(out.getWidth()).isEqualTo(1600);
            assertThat(out.getHeight()).isEqualTo(1000);
        }
        BufferedImage small = read(ImageOptimizer.optimize(encode(300, 200, "jpg"), "jpg"));
        assertThat(small.getWidth()).isEqualTo(300);
    }

    @Test
    void locationAndOtherMetadataAreRemoved() throws Exception {
        byte[] tagged = withExif(encode(100, 50, "jpg"), 1);
        assertThat(new String(tagged, StandardCharsets.ISO_8859_1)).contains("GPS-LAT");
        byte[] clean = ImageOptimizer.optimize(tagged, "jpg");
        assertThat(new String(clean, StandardCharsets.ISO_8859_1)).doesNotContain("GPS-LAT").doesNotContain("Exif");
    }

    @Test
    void thePhonesRotationIsAppliedBeforeTheMetadataIsDropped() throws Exception {
        byte[] rotated = withExif(encode(100, 50, "jpg"), 6); // orientation 6: shown turned 90 degrees
        assertThat(ImageOptimizer.exifOrientation(rotated)).isEqualTo(6);
        assertThat(ImageOptimizer.exifOrientation(encode(10, 10, "jpg"))).isEqualTo(1);
        BufferedImage out = read(ImageOptimizer.optimize(rotated, "jpg"));
        assertThat(out.getWidth()).isEqualTo(50);
        assertThat(out.getHeight()).isEqualTo(100);
    }

    @Test
    void somethingThatIsNotAnImageIsRefused() {
        assertThatThrownBy(() -> ImageOptimizer.optimize("not an image at all".getBytes(StandardCharsets.UTF_8), "png"))
                .isInstanceOf(ApiException.class).hasMessageContaining("does not match");
    }
}
