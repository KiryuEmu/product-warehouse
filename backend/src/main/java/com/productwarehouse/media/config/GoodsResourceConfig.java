package com.productwarehouse.media.config;

import com.productwarehouse.media.service.GoodsMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.TimeUnit;

/**
 * Read-only access to downloaded Goods material. The directory is separate
 * from uploaded product media so operators can find and reuse the originals.
 */
@Configuration
@RequiredArgsConstructor
public class GoodsResourceConfig implements WebMvcConfigurer {

    private final GoodsMediaService goodsMediaService;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = goodsMediaService.root().toUri().toString();
        if (!location.endsWith("/")) {
            location += "/";
        }
        registry.addResourceHandler("/api/goods/files/**")
                .addResourceLocations(location)
                .setCacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic());
    }
}
