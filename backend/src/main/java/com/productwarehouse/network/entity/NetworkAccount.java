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

/**
 * Projection of a directory account into the local monolith. The auth-agent is
 * the source of truth for passwords, roles and status; sys_user is kept only so
 * existing ownership, DataScope and JWT code can operate without a second model.
 */
@Entity
@Table(name = "network_account")
@Getter
@Setter
@NoArgsConstructor
public class NetworkAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "network_uid", nullable = false, unique = true, length = 64)
    private String networkUid;

    @Column(nullable = false, unique = true, length = 128)
    private String handle;

    @Column(nullable = false, length = 64)
    private String username;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "home_node_id", nullable = false, length = 64)
    private String homeNodeId;

    @Column(name = "home_node_code", nullable = false, length = 32)
    private String homeNodeCode;

    @Column(name = "home_node_name", length = 120)
    private String homeNodeName;

    @Column(nullable = false, length = 32)
    private String role;

    @Column(name = "parent_uid", length = 64)
    private String parentUid;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "record_version")
    private Long recordVersion;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "local_user_id", nullable = false, unique = true)
    private Long localUserId;
}
