package com.productwarehouse.publish.entity;

import com.productwarehouse.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
/**
 * Current listing state of a warehouse product on one shop.
 * (product_id, shop_id) is unique: one product has at most one listing per shop.
 */
@Entity
@Table(name = "product_listing", uniqueConstraints =
        @UniqueConstraint(name = "uk_listing_shop_product", columnNames = {"shop_id", "product_id"}))
@Getter
@Setter
@NoArgsConstructor
public class ProductListing extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "shop_id", nullable = false)
    private Long shopId;

    @Column(name = "platform_product_id", length = 128)
    private String platformProductId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ListingStatus status;

    /** 微信小店 out_sku_id → 官方 sku_id，更新草稿时用于保留已有 SKU。 */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sku_map")
    private Map<String, String> skuMap = new LinkedHashMap<>();

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "last_sync_action", length = 32)
    private String lastSyncAction;

    @Column(name = "last_sync_error", length = 1000)
    private String lastSyncError;
}
