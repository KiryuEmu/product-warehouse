package com.productwarehouse.distribution.entity;

import com.productwarehouse.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A product data grant from a superior to one member of their reporting downline.
 * The product stays owned by its original owner; the recipient can view and publish/delist it.
 */
@Entity
@Table(name = "product_distribution",
        uniqueConstraints = @UniqueConstraint(name = "uk_distribution_product_to", columnNames = {"product_id", "to_user_id"}))
@Getter
@Setter
@NoArgsConstructor
public class ProductDistribution extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "from_user_id", nullable = false)
    private Long fromUserId;

    @Column(name = "to_user_id", nullable = false)
    private Long toUserId;

    @Column(length = 500)
    private String note;
}
