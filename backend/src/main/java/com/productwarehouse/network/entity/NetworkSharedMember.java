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
 * Read-only directory/contact card imported from another node. It deliberately has no relation
 * to sys_user, sys_role or any credential: importing a card never provisions an account, never
 * grants permissions and never allows login.
 */
@Entity
@Table(name = "network_shared_member", uniqueConstraints = @UniqueConstraint(
        name = "uk_network_shared_member_transfer_key", columnNames = {"transfer_id", "member_key"}))
@Getter
@Setter
@NoArgsConstructor
public class NetworkSharedMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_id", nullable = false, length = 36)
    private String transferId;

    @Column(name = "member_key", nullable = false, length = 64)
    private String memberKey;

    @Column(nullable = false, length = 128)
    private String handle;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(length = 32)
    private String role;

    @Column(name = "home_node_code", length = 32)
    private String homeNodeCode;

    @Column(name = "home_node_name", length = 120)
    private String homeNodeName;

    @Column(name = "org_name", length = 120)
    private String orgName;

    @Column(name = "parent_handle", length = 128)
    private String parentHandle;

    @Column(length = 16)
    private String status;

    @Column(name = "origin_node_id", length = 64)
    private String originNodeId;

    @Column(name = "origin_node_name", length = 120)
    private String originNodeName;

    @Column(name = "shared_by", length = 128)
    private String sharedBy;

    @Column(name = "imported_by", nullable = false, length = 128)
    private String importedBy;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    @Column(name = "content_hash", length = 100)
    private String contentHash;
}
