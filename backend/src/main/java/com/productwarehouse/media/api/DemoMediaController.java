package com.productwarehouse.media.api;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.media.service.DemoMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;

/**
 * 公开的演示素材：供热门采集样本、种子商品与 AI 演示视频直接通过 URL 引用。
 * 这些地址不包含任何业务数据，因此允许未携带 Authorization 头的 img/video 请求读取。
 */
@RestController
@RequestMapping("/api/media/demo")
@RequiredArgsConstructor
public class DemoMediaController {

    private static final Pattern SAFE_SEGMENT = Pattern.compile("[a-z0-9_-]{1,64}");

    private final DemoMediaService demoMediaService;

    @GetMapping(value = "/{theme}/{variant}", produces = "image/svg+xml;charset=UTF-8")
    public ResponseEntity<byte[]> demoImage(@PathVariable String theme, @PathVariable String variant) {
        if (!SAFE_SEGMENT.matcher(theme).matches() || !SAFE_SEGMENT.matcher(variant).matches()) {
            throw BusinessException.notFound("演示素材不存在");
        }
        return ResponseEntity.ok()
                .contentType(new MediaType("image", "svg+xml", StandardCharsets.UTF_8))
                .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic())
                .body(demoMediaService.renderSvg(theme, variant));
    }

    @GetMapping(value = "/video", produces = "video/webm")
    public ResponseEntity<byte[]> demoVideo() {
        ClassPathResource resource = new ClassPathResource("static/media/demo-promo.webm");
        try {
            if (!resource.exists()) {
                throw BusinessException.notFound("演示视频尚未安装");
            }
            byte[] bytes = resource.getContentAsByteArray();
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("video/webm"))
                    .contentLength(bytes.length)
                    .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic())
                    .body(bytes);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("读取演示视频失败", ex);
        }
    }
}
