package com.productwarehouse.organization.entity;

import com.productwarehouse.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Organization tree using a materialized path ("/1/2/3/") so subtree queries are a simple prefix scan.
 */
@Entity
@Table(name = "sys_org")
@Getter
@Setter
@NoArgsConstructor
public class SysOrg extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 512)
    private String path;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    public SysOrg(Long parentId, String name, int sortOrder) {
        this.parentId = parentId;
        this.name = name;
        this.sortOrder = sortOrder;
    }
}
