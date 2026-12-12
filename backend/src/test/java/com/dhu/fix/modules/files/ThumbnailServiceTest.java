package com.dhu.fix.modules.files;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.service.ThumbnailService;
import com.dhu.fix.modules.files.service.ImageValidationService.ProcessedImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import static org.junit.jupiter.api.Assertions.*;

class ThumbnailServiceTest {
    private final ThumbnailService service = new ThumbnailService();
    private ProcessedImage image(String format, int width, int height) throws Exception {
        var pixels = new BufferedImage(width, height, format.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(pixels, format, bytes));
        return new ProcessedImage(bytes.toByteArray(), "image/" + format, format.equals("png") ? ".png" : ".jpg");
    }
    @ParameterizedTest
    @CsvSource({"jpeg,800,400,320,160", "jpeg,400,800,160,320", "png,800,400,320,160", "png,400,800,160,320",
            "png,600,600,320,320", "jpeg,1600,1,320,1", "png,1,1600,1,320", "jpeg,100,50,100,50", "png,50,100,50,100"})
    void preservesFormatAspectAndInput(String format, int width, int height, int expectedWidth, int expectedHeight) throws Exception {
        var source = image(format, width, height); byte[] original = source.content().clone();
        var thumbnail = service.createThumbnail(source);
        var decoded = ImageIO.read(new ByteArrayInputStream(thumbnail.content()));
        assertNotNull(decoded);assertEquals(expectedWidth, decoded.getWidth());assertEquals(expectedHeight, decoded.getHeight());
        assertTrue(Math.max(decoded.getWidth(), decoded.getHeight()) <= 320);
        double ratio = Math.min(1.0, 320.0 / Math.max(width, height));
        assertEquals(Math.max(1, (int) Math.round(width * ratio)), decoded.getWidth());
        assertEquals(Math.max(1, (int) Math.round(height * ratio)), decoded.getHeight());
        assertEquals(source.mediaType(), thumbnail.mediaType());assertEquals(source.extension(), thumbnail.extension());
        assertEquals(format.equals("png"), decoded.getColorModel().hasAlpha());
        assertEquals(format.equals("png") ? 4 : 3, decoded.getColorModel().getNumComponents());
        assertArrayEquals(original, source.content());assertNotSame(source.content(), thumbnail.content());
        System.out.printf("THUMBNAIL %s %dx%d -> %dx%d%n",format,width,height,decoded.getWidth(),decoded.getHeight());
    }
    @Test void keepsPngTransparentBackground() throws Exception {
        var result = service.createThumbnail(image("png", 640, 640));
        var decoded = ImageIO.read(new ByteArrayInputStream(result.content()));
        assertEquals(0, decoded.getRGB(100, 100) >>> 24);
    }
    @Test void permitsSmallerExplicitEdge() throws Exception {
        var decoded = ImageIO.read(new ByteArrayInputStream(service.createThumbnail(image("jpeg", 800, 400), 160).content()));
        assertEquals(160, decoded.getWidth());assertEquals(80, decoded.getHeight());
    }
    @ParameterizedTest @ValueSource(ints={0,-1,321,Integer.MAX_VALUE})
    void refusesInvalidEdge(int edge) throws Exception {
        var source=image("png",10,10);
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(source,edge)).getCode());
    }
    @Test void refusesNullSourceAndContent() {
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(null)).getCode());
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(new ProcessedImage(null,"image/png",".png"))).getCode());
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(new ProcessedImage(new byte[0],"image/png",".png"))).getCode());
    }
    @Test void refusesNonImageAndInconsistentLabels() throws Exception {
        assertEquals(415,assertThrows(BusinessException.class,()->service.createThumbnail(new ProcessedImage("not image".getBytes(StandardCharsets.UTF_8),"image/png",".png"))).getCode());
        var png=image("png",10,10);
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(new ProcessedImage(png.content(),"image/jpeg",".jpg"))).getCode());
    }
    @Test void refusesTruncatedAndCrcCorruptedPng() throws Exception {
        var source=image("png",10,10);
        byte[] truncated=Arrays.copyOf(source.content(),source.content().length-12);
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(new ProcessedImage(truncated,"image/png",".png"))).getCode());
        byte[] corrupted=source.content().clone();corrupted[29]^=1;
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(new ProcessedImage(corrupted,"image/png",".png"))).getCode());
    }
    @Test void refusesHugeHeaderBeforeFullDecode() throws Exception {
        byte[] bytes=image("png",2,2).content();
        ByteBuffer.wrap(bytes).putInt(16,100_000).putInt(20,100_000);
        CRC32 crc=new CRC32();crc.update(bytes,12,17);ByteBuffer.wrap(bytes).putInt(29,(int)crc.getValue());
        assertEquals(413,assertThrows(BusinessException.class,()->service.createThumbnail(new ProcessedImage(bytes,"image/png",".png"))).getCode());
    }
    @Test void refusesTruncatedJpeg() throws Exception {
        var source=image("jpeg",30,30);
        var truncated=new ProcessedImage(Arrays.copyOf(source.content(),source.content().length-2),"image/jpeg",".jpg");
        assertEquals(400,assertThrows(BusinessException.class,()->service.createThumbnail(truncated)).getCode());
    }
    @Test void onePixelTargetRemainsNonzero() throws Exception {
        var output=ImageIO.read(new ByteArrayInputStream(service.createThumbnail(image("png",1600,1),1).content()));
        assertEquals(1,output.getWidth());assertEquals(1,output.getHeight());
    }
    @Test void doesNotCopyPngTextMetadata() throws Exception {
        var source=image("png",20,20);
        byte[] text="Comment\0thumbnail-private-metadata".getBytes(StandardCharsets.ISO_8859_1);
        var chunk=new ByteArrayOutputStream();var data=new DataOutputStream(chunk);
        data.writeInt(text.length);data.writeBytes("tEXt");data.write(text);
        CRC32 crc=new CRC32();crc.update(chunk.toByteArray(),4,text.length+4);data.writeInt((int)crc.getValue());
        var bytes=new ByteArrayOutputStream();bytes.write(source.content(),0,source.content().length-12);
        bytes.write(chunk.toByteArray());bytes.write(source.content(),source.content().length-12,12);
        var input=new ProcessedImage(bytes.toByteArray(),"image/png",".png");
        assertTrue(new String(input.content(),StandardCharsets.ISO_8859_1).contains("thumbnail-private-metadata"));
        var output=service.createThumbnail(input);
        assertNotNull(ImageIO.read(new ByteArrayInputStream(output.content())));
        assertFalse(new String(output.content(),StandardCharsets.ISO_8859_1).contains("thumbnail-private-metadata"));
    }
    @Test void refusesUnprocessedDimensionsAndExcessiveByteCount() throws Exception {
        var source=image("jpeg",1601,1);
        assertEquals(413,assertThrows(BusinessException.class,()->service.createThumbnail(source)).getCode());
        var oversized=new ProcessedImage(new byte[1600*1600*8+1],"image/png",".png");
        assertEquals(413,assertThrows(BusinessException.class,()->service.createThumbnail(oversized)).getCode());
    }
    @Test void doesNotCopyExifMetadata() throws Exception {
        var source=image("jpeg",640,320);
        byte[] exif={'E','x','i','f',0,0,'I','I',42,0,8,0,0,0,0,0,0,0,0,0};
        var bytes=new ByteArrayOutputStream();bytes.write(source.content(),0,2);
        bytes.write(new byte[]{(byte)0xff,(byte)0xe1,0,(byte)(exif.length+2)});bytes.write(exif);
        bytes.write(source.content(),2,source.content().length-2);
        var withExif=new ProcessedImage(bytes.toByteArray(),"image/jpeg",".jpg");byte[] original=withExif.content().clone();
        assertTrue(new String(original,StandardCharsets.ISO_8859_1).contains("Exif"));
        var result=service.createThumbnail(withExif);
        assertFalse(new String(result.content(),StandardCharsets.ISO_8859_1).contains("Exif"));
        assertNotNull(ImageIO.read(new ByteArrayInputStream(result.content())));assertArrayEquals(original,withExif.content());
    }
}
