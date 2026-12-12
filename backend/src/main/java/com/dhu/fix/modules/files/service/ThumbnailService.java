package com.dhu.fix.modules.files.service;

import com.dhu.fix.common.exception.BusinessException;
import com.dhu.fix.modules.files.config.FileStorageProperties;
import com.dhu.fix.modules.files.service.ImageValidationService.ProcessedImage;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.zip.CRC32;

/** 仅内存生成，输入为既有处理链输出；不读写存储，不创建元数据或URL。 */
@Service
public class ThumbnailService {
    public static final int DEFAULT_MAX_EDGE = 320;
    private static final int INPUT_EDGE = FileStorageProperties.MAX_OUTPUT_EDGE;
    // 安全处理后的PNG可能比原始上传文件更大，不复用原始5MiB限制。
    private static final long MAX_INPUT_BYTES = (long) INPUT_EDGE * INPUT_EDGE * 8;

    public ProcessedImage createThumbnail(ProcessedImage source) {
        return createThumbnail(source, DEFAULT_MAX_EDGE);
    }

    public ProcessedImage createThumbnail(ProcessedImage source, int maxEdge) {
        if (maxEdge < 1 || maxEdge > DEFAULT_MAX_EDGE) throw new BusinessException(400, "缩略图最长边必须在1到320之间");
        if (source == null || source.content() == null || source.content().length == 0)
            throw new BusinessException(400, "缩略图输入不能为空");
        if (source.content().length > MAX_INPUT_BYTES) throw new BusinessException(413, "缩略图输入超过安全限制");
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(source.content()))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new BusinessException(415, "缩略图仅支持有效JPEG或PNG");
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) throw new BusinessException(415, "缩略图仅支持有效JPEG或PNG");
                String extension = format.equals("jpeg") ? ".jpg" : ".png";
                if (!("image/" + format).equals(source.mediaType()) || !extension.equals(source.extension()))
                    throw new BusinessException(400, "缩略图输入格式信息不一致");
                if (format.equals("png")) validatePng(source.content());
                reader.setInput(stream, false, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > INPUT_EDGE || height > INPUT_EDGE
                        || (long) width * height > (long) INPUT_EDGE * INPUT_EDGE)
                    throw new BusinessException(413, "缩略图输入须先完成1600px安全处理");
                boolean[] warned = {false};
                reader.addIIOReadWarningListener((r, message) -> warned[0] = true);
                BufferedImage decoded = reader.read(0);
                if (decoded == null || warned[0]) throw new BusinessException(400, "缩略图图片内容损坏");
                double ratio = Math.min(1.0, (double) maxEdge / Math.max(width, height));
                int outputWidth = Math.max(1, (int) Math.round(width * ratio));
                int outputHeight = Math.max(1, (int) Math.round(height * ratio));
                BufferedImage clean = new BufferedImage(outputWidth, outputHeight,
                        format.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = clean.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(decoded, 0, 0, outputWidth, outputHeight, null);
                } finally { graphics.dispose(); }
                var output = new ByteArrayOutputStream();
                if (!ImageIO.write(clean, format, output)) throw new IllegalStateException("缩略图编码器不可用");
                return new ProcessedImage(output.toByteArray(), "image/" + format, extension);
            } finally { reader.dispose(); }
        } catch (IOException invalid) {
            throw new BusinessException(400, "缩略图图片读取或解码失败");
        }
    }

    private void validatePng(byte[] bytes) {
        int offset = 8;
        while (offset <= bytes.length - 12) {
            long length = Integer.toUnsignedLong(ByteBuffer.wrap(bytes).getInt(offset));
            long end = offset + 12L + length;
            if (end > bytes.length) break;
            CRC32 crc = new CRC32();
            crc.update(bytes, offset + 4, (int) length + 4);
            if (crc.getValue() != Integer.toUnsignedLong(ByteBuffer.wrap(bytes).getInt(offset + 8 + (int) length))) break;
            if (bytes[offset + 4] == 'I' && bytes[offset + 5] == 'E' && bytes[offset + 6] == 'N' && bytes[offset + 7] == 'D') {
                if (length == 0) return;
                break;
            }
            offset = (int) end;
        }
        throw new BusinessException(400, "缩略图PNG损坏或不完整");
    }
}
