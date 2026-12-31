package com.productwarehouse.network.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "network_transfer_out")
@Getter
@Setter
@NoArgsConstructor
public class NetworkOutgoing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_id", nullable = false, unique = true, length = 36)
    private String transferId;

    @Column(name = "target_node_id", nullable = false, length = 64)
    private String targetNodeId;

    @Column(name = "target_node_code", length = 32)
    private String targetNodeCode;

    @Column(name = "target_node_name", length = 120)
    private String targetNodeName;

    @Column(name = "actor_uid", nullable = false, length = 64)
    private String actorUid;

    @Column(name = "actor_handle", length = 128)
    private String actorHandle;

    /** PRODUCT, SHOP or MEMBER. Legacy rows default to PRODUCT. */
    @Column(name = "package_kind", nullable = false, length = 16)
    private String packageKind = "PRODUCT";

    @Column(name = "product_count", nullable = false)
    private Integer productCount = 0;

    @Column(name = "product_titles", length = 4000)
    private String productTitles;

    @Column(length = 500)
    private String note;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "manifest_hash", length = 128)
    private String manifestHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
