package com.dhu.fix.modules.files;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.config.FileStorageProperties;
import com.dhu.fix.modules.files.service.ImageValidationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class ImageValidationServiceTest {
    private final ImageValidationService images = new ImageValidationService(4_000_000);

    static byte[] image(String format, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height,
                format.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xff32ab55);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, bytes));
        return bytes.toByteArray();
    }

    static MockMultipartFile png() throws Exception {
        return new MockMultipartFile("file", "test.png", "image/png", image("png", 20, 10));
    }

    @ParameterizedTest
    @ValueSource(strings = {"jpeg", "png"})
    void acceptsValidContentAndReturnsReadableImage(String format) throws Exception {
        var result = images.process(new MockMultipartFile("file", "photo", "application/octet-stream", image(format, 20, 10)));
        assertEquals("image/" + format, result.mediaType());
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(result.content()));
        assertEquals(20, decoded.getWidth());
        assertEquals(10, decoded.getHeight());
    }

    @Test
    void ignoresForgedExtensionAndContentTypeAndUsesDecodedFormat() throws Exception {
        var result = images.process(new MockMultipartFile("file", "../../payload.exe", "text/html", image("png", 2, 2)));
        assertEquals("image/png", result.mediaType());
        assertEquals(".png", result.extension());
    }

    @ParameterizedTest
    @ValueSource(strings = {"<svg xmlns='http://www.w3.org/2000/svg'/>", "<script>bad()</script>", "not an image"})
    void rejectsNonImageEvenWithJpegNameAndMime(String content) {
        BusinessException error = assertThrows(BusinessException.class, () -> images.process(
                new MockMultipartFile("file", "safe.jpg", "image/jpeg", content.getBytes(StandardCharsets.UTF_8))));
        assertEquals(415, error.getCode());
    }

    @Test
    void rejectsUnsupportedActualImageFormat() throws Exception {
        BusinessException error = assertThrows(BusinessException.class, () -> images.process(
                new MockMultipartFile("file", "safe.png", "image/png", image("gif", 2, 2))));
        assertEquals(415, error.getCode());
    }

    @Test
    void rejectsEmptyFile() {
        assertEquals(400, assertThrows(BusinessException.class, () -> images.process(
                new MockMultipartFile("file", new byte[0]))).getCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"jpeg", "png"})
    void rejectsTruncatedContent(String format) throws Exception {
        byte[] original = image(format, 20, 20);
        byte[] truncated = Arrays.copyOf(original, original.length / 2);
        assertThrows(BusinessException.class, () -> images.process(new MockMultipartFile("file", truncated)));
    }

    @Test
    void enforcesFiveMibOriginalBoundaryAndRemovesTrailingPayload() throws Exception {
        byte[] padded = Arrays.copyOf(image("png", 2, 2), (int) FileStorageProperties.MAX_ORIGINAL_BYTES);
        assertTrue(images.process(new MockMultipartFile("file", padded)).content().length < padded.length);
        byte[] tooLarge = Arrays.copyOf(padded, padded.length + 1);
        assertEquals(413, assertThrows(BusinessException.class,
                () -> images.process(new MockMultipartFile("file", tooLarge))).getCode());
    }

    @Test
    void rejectsPngMissingEndChunk() throws Exception {
        byte[] png = image("png", 2, 2);
        byte[] truncated = Arrays.copyOf(png, png.length - 12);
        assertEquals(400, assertThrows(BusinessException.class,
                () -> images.process(new MockMultipartFile("file", truncated))).getCode());
    }

    @Test
    void rejectsPngWithInvalidChunkCrc() throws Exception {
        byte[] png = image("png", 2, 2);
        png[png.length - 1] ^= 1;
        assertEquals(400, assertThrows(BusinessException.class,
                () -> images.process(new MockMultipartFile("file", png))).getCode());
    }

    @Test
    void checksStreamSizeEvenIfMultipartReportsSmallerSize() {
        MockMultipartFile dishonest = new MockMultipartFile("file", new byte[(int) FileStorageProperties.MAX_ORIGINAL_BYTES + 1]) {
            @Override public long getSize() { return 1; }
        };
        assertEquals(413, assertThrows(BusinessException.class, () -> images.process(dishonest)).getCode());
    }

    @Test
    void rejectsOversizedHeaderBeforeFullDecode() throws Exception {
        byte[] png = image("png", 2, 2);
        ByteBuffer.wrap(png).putInt(16, 100_000).putInt(20, 100_000);
        CRC32 crc = new CRC32();
        crc.update(png, 12, 17);
        ByteBuffer.wrap(png).putInt(29, (int) crc.getValue());
        assertEquals(413, assertThrows(BusinessException.class,
                () -> images.process(new MockMultipartFile("file", png))).getCode());
    }

    @Test
    void respectsConfiguredPixelBoundary() throws Exception {
        byte[] png = image("png", 10, 10);
        assertNotNull(new ImageValidationService(100).process(new MockMultipartFile("file", png)));
        assertEquals(413, assertThrows(BusinessException.class,
                () -> new ImageValidationService(99).process(new MockMultipartFile("file", png))).getCode());
    }

    @Test
    void resizesLongestEdgeAndPreservesAspectRatio() throws Exception {
        var result = images.process(new MockMultipartFile("file", image("jpeg", 2000, 1000)));
        BufferedImage output = ImageIO.read(new ByteArrayInputStream(result.content()));
        assertEquals(1600, output.getWidth());
        assertEquals(800, output.getHeight());
    }

    @Test
    void stripsExifApp1Metadata() throws Exception {
        byte[] jpeg = image("jpeg", 10, 10);
        byte[] exif = {'E','x','i','f',0,0,'I','I',42,0,8,0,0,0,0,0,0,0,0,0};
        ByteArrayOutputStream source = new ByteArrayOutputStream();
        source.write(jpeg, 0, 2);
        source.write(new byte[]{(byte) 0xff, (byte) 0xe1, 0, (byte) (exif.length + 2)});
        source.write(exif);
        source.write(jpeg, 2, jpeg.length - 2);
        assertTrue(new String(source.toByteArray(), StandardCharsets.ISO_8859_1).contains("Exif"));
        byte[] result = images.process(new MockMultipartFile("file", source.toByteArray())).content();
        assertFalse(new String(result, StandardCharsets.ISO_8859_1).contains("Exif"));
        assertNotNull(ImageIO.read(new ByteArrayInputStream(result)));
    }
}
