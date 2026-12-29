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

@Entity
@Table(name = "network_import", uniqueConstraints = @UniqueConstraint(
        name = "uk_network_import_transfer_product", columnNames = {"transfer_id", "product_uid"}))
@Getter
@Setter
@NoArgsConstructor
public class NetworkImport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_id", nullable = false, length = 36)
    private String transferId;

    @Column(name = "product_uid", nullable = false, length = 64)
    private String productUid;

    @Column(name = "origin_node_id", nullable = false, length = 64)
    private String originNodeId;

    @Column(name = "content_hash", length = 100)
    private String contentHash;

    @Column(name = "local_product_id", nullable = false)
    private Long localProductId;

    @Column(name = "imported_by", nullable = false, length = 128)
    private String importedBy;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;
}
