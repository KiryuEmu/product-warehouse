package com.productwarehouse.product.entity;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.common.persistence.BaseEntity;
import com.productwarehouse.common.persistence.ScopedEntity;
import com.productwarehouse.product.model.PlatformSpecGroup;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "product")
@Getter
@Setter
@NoArgsConstructor
public class Product extends BaseEntity implements ScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_no", nullable = false, unique = true, length = 64)
    private String productNo;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(name = "listing_title", nullable = false, length = 255)
    private String listingTitle;

    @Column(name = "listing_quantity", nullable = false)
    private Integer listingQuantity = 0;

    /** 商品库存代码，预留给聚水潭等 ERP 的库存商品映射。 */
    @Column(name = "stock_code", length = 128)
    private String stockCode;

    @Column(length = 255)
    private String subtitle;

    @Column(name = "category_name", length = 128)
    private String categoryName;

    @Column(length = 128)
    private String brand;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "main_image_url", length = 1024)
    private String mainImageUrl;

    @Column(name = "promo_video_url", length = 1024)
    private String promoVideoUrl;

    /**
     * 微信小店商品要素（官方字段名，前端「微信小店」表单维护）。
     * 独立于通用商品资料保存，避免影响抖音 / 快手现有字段与适配器。
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "wechat_info")
    private Map<String, Object> wechatInfo = new LinkedHashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<String> images = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "platform_specs")
    private Map<String, List<PlatformSpecGroup>> platformSpecs = new LinkedHashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> attributes = new LinkedHashMap<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductStatus status = ProductStatus.DRAFT;

    /**
     * 运营明确选择的上架平台；与采集来源 sourcePlatform 完全独立。
     * 在库草稿允许为空；创建发布任务时必须指定，且只能选择该平台的店铺。
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "listing_platform", length = 32)
    private PlatformType listingPlatform;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_platform", length = 32)
    private PlatformType sourcePlatform;

    @Column(name = "source_product_id", length = 128)
    private String sourceProductId;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "org_id", nullable = false)
    private Long orgId;

    /** Stable identity used by PW-LAN manifests. Allocated lazily for older rows. */
    @Column(name = "network_uid", unique = true, length = 36)
    private String networkUid;

    @Column(name = "origin_node_id", length = 64)
    private String originNodeId;

    @Column(name = "origin_node_name", length = 120)
    private String originNodeName;

    @Column(name = "origin_product_uid", length = 64)
    private String originProductUid;

    @Column(name = "origin_product_no", length = 64)
    private String originProductNo;

    @Column(name = "received_transfer_id", length = 36)
    private String receivedTransferId;

    @Column(name = "received_at")
    private java.time.Instant receivedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("id asc")
    @BatchSize(size = 50)
    private List<ProductSku> skus = new ArrayList<>();
}
