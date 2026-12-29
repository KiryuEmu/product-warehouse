package com.productwarehouse.distribution.entity;

import com.productwarehouse.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

/**
 * A superior's grant of one warehouse shop to a direct or indirect subordinate.
 * The original owner keeps edit/delete rights; the recipient may view the shop and
 * select it as a target when publishing or delisting products.
 */
@Getter
@Setter
@Entity
@Table(name = "shop_distribution",
        uniqueConstraints = @UniqueConstraint(name = "uk_shop_distribution_shop_to",
                columnNames = {"shop_id", "to_user_id"}),
        indexes = {
                @Index(name = "idx_shop_distribution_from_user", columnList = "from_user_id"),
                @Index(name = "idx_shop_distribution_to_user", columnList = "to_user_id")
        })
public class ShopDistribution extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shop_id", nullable = false)
    private Long shopId;

    @Column(name = "from_user_id", nullable = false)
    private Long fromUserId;

    @Column(name = "to_user_id", nullable = false)
    private Long toUserId;

    @Column(name = "note", length = 500)
    private String note;
}
