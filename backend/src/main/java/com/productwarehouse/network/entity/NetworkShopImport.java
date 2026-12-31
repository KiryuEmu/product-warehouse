package com.productwarehouse.network.entity;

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

import java.time.Instant;

/**
 * Idempotency ledger for shop packages: one row per (transferId, shopKey). Re-importing a
 * package skips shops already recorded here instead of creating duplicates.
 */
@Entity
@Table(name = "network_shop_import", uniqueConstraints = @UniqueConstraint(
        name = "uk_network_shop_import_transfer_shop", columnNames = {"transfer_id", "shop_key"}))
@Getter
@Setter
@NoArgsConstructor
public class NetworkShopImport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_id", nullable = false, length = 36)
    private String transferId;

    @Column(name = "shop_key", nullable = false, length = 64)
    private String shopKey;

    @Column(name = "origin_node_id", nullable = false, length = 64)
    private String originNodeId;

    @Column(name = "content_hash", length = 100)
    private String contentHash;

    @Column(name = "local_shop_id", nullable = false)
    private Long localShopId;

    @Column(name = "imported_by", nullable = false, length = 128)
    private String importedBy;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;
}
