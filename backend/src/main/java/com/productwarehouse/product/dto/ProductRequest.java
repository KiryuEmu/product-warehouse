package com.productwarehouse.product.dto;

import com.productwarehouse.product.entity.ProductStatus;
import com.productwarehouse.product.model.PlatformSpecGroup;
import com.productwarehouse.common.model.PlatformType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public record ProductRequest(
        @NotBlank(message = "仓库名称不能为空")
        @Size(max = 255, message = "仓库名称不能超过 255 个字符")
        String title,

        @NotBlank(message = "上架名称不能为空")
        @Size(max = 255, message = "上架名称不能超过 255 个字符")
        String listingTitle,

        @NotNull(message = "上架数量不能为空")
        @Min(value = 0, message = "上架数量不能小于 0")
        @Max(value = 99999999, message = "上架数量不能超过 99999999")
        Integer listingQuantity,

        @Size(max = 255, message = "副标题不能超过 255 个字符")
        String subtitle,

        @Size(max = 128, message = "分类名称不能超过 128 个字符")
        String categoryName,

        @Size(max = 128, message = "品牌不能超过 128 个字符")
        String brand,

        @Size(max = 10000, message = "商品描述不能超过 10000 个字符")
        String description,

        @Size(max = 128, message = "商品库存代码不能超过 128 个字符")
        String stockCode,

        @Size(max = 1024, message = "主图地址不能超过 1024 个字符")
        String mainImageUrl,

        @Size(max = 1024, message = "宣传视频地址不能超过 1024 个字符")
        String promoVideoUrl,

        @Size(max = 20, message = "图片地址最多 20 个")
        List<@Size(max = 1024, message = "图片地址不能超过 1024 个字符") String> images,

        Map<String, Object> attributes,

        Map<String, List<PlatformSpecGroup>> platformSpecs,

        ProductStatus status,

        /** 可留空表示仅在库管理；真正发布到店铺时必须已选择，不能由采集来源推断。 */
        PlatformType listingPlatform,

        PlatformType sourcePlatform,

        @Size(max = 128, message = "来源商品 ID 不能超过 128 个字符")
        String sourceProductId,

        @NotEmpty(message = "至少需要一个 SKU")
        @Size(max = 100, message = "SKU 最多 100 个")
        @Valid
        List<ProductSkuRequest> skus,

        /** 微信小店官方商品要素；null 表示旧客户端未提交，编辑时保留原值。 */
        Map<String, Object> wechatInfo
) {
    /** 兼容 v0.8 及更早版本的请求构造方式。 */
    public ProductRequest(String title, String listingTitle, Integer listingQuantity, String subtitle,
                          String categoryName, String brand, String description, String stockCode,
                          String mainImageUrl, String promoVideoUrl, List<String> images,
                          Map<String, Object> attributes, Map<String, List<PlatformSpecGroup>> platformSpecs,
                          ProductStatus status, PlatformType sourcePlatform, String sourceProductId,
                          List<ProductSkuRequest> skus) {
        this(title, listingTitle, listingQuantity, subtitle, categoryName, brand, description, stockCode,
                mainImageUrl, promoVideoUrl, images, attributes, platformSpecs, status, null, sourcePlatform,
                sourceProductId, skus, null);
    }
}
