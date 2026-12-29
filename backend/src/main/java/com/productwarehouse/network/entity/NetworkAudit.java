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
@Table(name = "network_audit_log")
@Getter
@Setter
@NoArgsConstructor
public class NetworkAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "actor_uid", length = 64)
    private String actorUid;

    @Column(name = "actor_handle", length = 128)
    private String actorHandle;

    @Column(nullable = false, length = 48)
    private String action;

    @Column(length = 200)
    private String target;

    @Column(length = 1000)
    private String detail;
}
