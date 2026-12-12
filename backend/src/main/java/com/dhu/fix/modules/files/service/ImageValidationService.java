package com.dhu.fix.modules.files.service;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.config.FileStorageProperties;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Iterator;
import java.util.Locale;
import java.util.zip.CRC32;

public class ImageValidationService {
    private final long maxPixels;

    public ImageValidationService(long maxPixels) {
        if (maxPixels <= 0) {
            throw new IllegalArgumentException("图片像素上限必须为正数");
        }
        this.maxPixels = maxPixels;
    }

    public record ProcessedImage(byte[] content, String mediaType, String extension) {
    }

    public ProcessedImage process(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "上传图片不能为空");
        }
        if (file.getSize() > FileStorageProperties.MAX_ORIGINAL_BYTES) {
            throw new BusinessException(413, "原始图片不能超过5 MiB");
        }
        try (InputStream input = file.getInputStream()) {
            byte[] original = input.readNBytes((int) FileStorageProperties.MAX_ORIGINAL_BYTES + 1);
            if (original.length > FileStorageProperties.MAX_ORIGINAL_BYTES) {
                throw new BusinessException(413, "原始图片不能超过5 MiB");
            }
            return decodeAndEncode(original);
        } catch (IOException invalid) {
            throw new BusinessException(400, "图片读取或解码失败");
        }
    }

    private ProcessedImage decodeAndEncode(byte[] original) throws IOException {
        try (MemoryCacheImageInputStream stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(original))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new BusinessException(415, "仅支持有效JPEG或PNG图片");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) {
                    throw new BusinessException(415, "仅支持有效JPEG或PNG图片");
                }
                if (format.equals("png")) {
                    validatePngChunks(original);
                }
                reader.setInput(stream, false, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > maxPixels) {
                    throw new BusinessException(413, "图片尺寸超过配置的像素上限");
                }
                // 尺寸检查后才完整解码，拒绝解码器容忍的截断或损坏图片。
                boolean[] warning = {false};
                reader.addIIOReadWarningListener((source, message) -> warning[0] = true);
                BufferedImage decoded = reader.read(0);
                if (decoded == null || warning[0]) {
                    throw new BusinessException(400, "图片内容损坏");
                }
                double ratio = Math.min(1.0, (double) FileStorageProperties.MAX_OUTPUT_EDGE / Math.max(width, height));
                int outWidth = Math.max(1, (int) Math.round(width * ratio));
                int outHeight = Math.max(1, (int) Math.round(height * ratio));
                BufferedImage clean = new BufferedImage(outWidth, outHeight,
                        format.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = clean.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(decoded, 0, 0, outWidth, outHeight, null);
                } finally {
                    graphics.dispose();
                }
                // 新像素画布重新编码，不复制来源 IIOMetadata，因此不保留 EXIF。
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                if (!ImageIO.write(clean, format, output)) {
                    throw new IllegalStateException("图片编码器不可用");
                }
                return new ProcessedImage(output.toByteArray(), "image/" + format,
                        format.equals("jpeg") ? ".jpg" : ".png");
            } finally {
                reader.dispose();
            }
        }
    }

    private void validatePngChunks(byte[] original) {
        // ImageIO 可容忍缺失 IEND 或部分 CRC 错误；上传端要求完整且校验通过的 PNG。
        int offset = 8;
        while (offset <= original.length - 12) {
            long length = Integer.toUnsignedLong(ByteBuffer.wrap(original).getInt(offset));
            long end = offset + 12L + length;
            if (end > original.length) {
                break;
            }
            CRC32 crc = new CRC32();
            crc.update(original, offset + 4, (int) length + 4);
            long expected = Integer.toUnsignedLong(ByteBuffer.wrap(original).getInt(offset + 8 + (int) length));
            if (crc.getValue() != expected) {
                break;
            }
            boolean isEnd = original[offset + 4] == 'I' && original[offset + 5] == 'E'
                    && original[offset + 6] == 'N' && original[offset + 7] == 'D';
            if (isEnd) {
                if (length == 0) return;
                break;
            }
            offset = (int) end;
        }
        throw new BusinessException(400, "PNG图片内容损坏或不完整");
    }
}
