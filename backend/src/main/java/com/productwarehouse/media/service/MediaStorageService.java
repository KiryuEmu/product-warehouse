package com.productwarehouse.media.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.media.dto.MediaUploadResponse;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 商品图片与视频的本地存储。模板默认使用服务器本地目录，部署时可挂载为
 * 持久卷；若需要对象存储（OSS / COS / S3），只需替换本类的 store 方法。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaStorageService {

    private static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");
    private static final Set<String> VIDEO_EXTENSIONS = Set.of("mp4", "webm");
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png", "webp", "image/webp",
            "gif", "image/gif", "mp4", "video/mp4", "webm", "video/webm", "svg", "image/svg+xml");

    private final AppProperties properties;

    @PostConstruct
    void initialize() {
        try {
            Files.createDirectories(root());
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建媒体存储目录: " + root(), ex);
        }
    }

    public Path root() {
        return Paths.get(properties.getMedia().getStorageDir()).toAbsolutePath().normalize();
    }

    public MediaUploadResponse storeUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BusinessException.badRequest("请选择要上传的图片或视频文件");
        }
        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = extensionOf(originalName);
        boolean image = IMAGE_EXTENSIONS.contains(ext);
        boolean video = VIDEO_EXTENSIONS.contains(ext);
        if (!image && !video) {
            throw BusinessException.badRequest("仅支持 jpg、jpeg、png、webp、gif 图片或 mp4、webm 视频");
        }
        long max = image ? properties.getMedia().getMaxImageBytes() : properties.getMedia().getMaxVideoBytes();
        if (file.getSize() > max) {
            throw new BusinessException(HttpStatus.PAYLOAD_TOO_LARGE,
                    (image ? "图片" : "视频") + "大小不能超过 " + (max / 1024 / 1024) + "MB");
        }
        String declaredType = file.getContentType();
        String normalizedType = declaredType == null ? "" : declaredType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (!normalizedType.isEmpty()
                && !CONTENT_TYPES.get(ext).equals(normalizedType)
                && !"application/octet-stream".equals(normalizedType)) {
            throw BusinessException.badRequest("文件类型与扩展名不匹配");
        }
        // 不只信任浏览器声明的 Content-Type，还检查文件头（魔数），拒绝伪装成图片/视频的任意内容。
        byte[] header = new byte[12];
        int headerLength;
        try (InputStream probe = file.getInputStream()) {
            headerLength = probe.readNBytes(header, 0, header.length);
        } catch (IOException ex) {
            log.error("Failed to read uploaded media header", ex);
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "读取上传文件失败，请稍后重试");
        }
        if (!hasValidSignature(ext, header, headerLength)) {
            throw BusinessException.badRequest("文件内容与扩展名不匹配，请上传真实的图片或视频文件");
        }
        String fileName = UUID.randomUUID() + "." + ext;
        Path target = root().resolve(fileName).normalize();
        if (!target.startsWith(root())) {
            throw BusinessException.badRequest("文件名不合法");
        }
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            log.error("Failed to store uploaded media", ex);
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "保存上传文件失败，请稍后重试");
        }
        return new MediaUploadResponse(urlOf(fileName), fileName, originalName,
                image ? "IMAGE" : "VIDEO", file.getSize(), CONTENT_TYPES.get(ext));
    }

    /** 保存服务端生成的图片（例如 AI 演示海报）。返回生成的文件名。 */
    public String storeGenerated(String ext, byte[] bytes) {
        String fileName = UUID.randomUUID() + "." + ext;
        Path target = root().resolve(fileName).normalize();
        try {
            Files.write(target, bytes);
        } catch (IOException ex) {
            log.error("Failed to store generated media", ex);
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "保存生成文件失败，请稍后重试");
        }
        return fileName;
    }

    public String urlOf(String fileName) {
        return "/api/media/files/" + fileName;
    }

    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean hasValidSignature(String ext, byte[] header, int length) {
        return switch (ext) {
            case "png" -> length >= 8
                    && (header[0] & 0xFF) == 0x89 && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47
                    && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A;
            case "jpg", "jpeg" -> length >= 3
                    && (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
            case "gif" -> length >= 6
                    && (ascii(header, 0, "GIF87a") || ascii(header, 0, "GIF89a"));
            case "webp" -> length >= 12 && ascii(header, 0, "RIFF") && ascii(header, 8, "WEBP");
            case "mp4" -> length >= 8 && ascii(header, 4, "ftyp");
            case "webm" -> length >= 4
                    && header[0] == 0x1A && header[1] == 0x45 && (header[2] & 0xFF) == 0xDF && (header[3] & 0xFF) == 0xA3;
            default -> false;
        };
    }

    private static boolean ascii(byte[] header, int offset, String expected) {
        for (int i = 0; i < expected.length(); i++) {
            if (header[offset + i] != (byte) expected.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
