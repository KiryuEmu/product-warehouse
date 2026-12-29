package com.productwarehouse.shop.entity;

import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.common.persistence.BaseEntity;
import com.productwarehouse.common.persistence.ScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A target shop in the warehouse.
 *
 * <p>Platform API credentials are intentionally NOT stored in this base template.
 * Reserve a dedicated secret store (KMS / Vault / encrypted column) when connecting real APIs.</p>
 */
@Entity
@Table(name = "shop")
@Getter
@Setter
@NoArgsConstructor
public class Shop extends BaseEntity implements ScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PlatformType platform;

    @Column(name = "platform_shop_id", length = 128)
    private String platformShopId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShopStatus status = ShopStatus.ACTIVE;

    @Column(length = 500)
    private String remark;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "org_id", nullable = false)
    private Long orgId;

    @Version
    @Column(nullable = false)
    private Long version;
}
