package com.productwarehouse.identity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "sys_permission")
@Getter
@Setter
@NoArgsConstructor
public class SysPermission {

    @Id
    @Column(length = 100)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 64)
    private String module;

    public SysPermission(String code, String name, String module) {
        this.code = code;
        this.name = name;
        this.module = module;
    }
}
