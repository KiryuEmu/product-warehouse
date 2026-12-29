package com.productwarehouse.identity.entity;

import lombok.Getter;

/**
 * Row-level data scope attached to a role.
 * <ul>
 *   <li>ALL - every record (administrator)</li>
 *   <li>TEAM_SUBTREE - the user and all accounts in the reporting hierarchy below them</li>
 *   <li>ORG_SUBTREE / ORG_ONLY - legacy values kept for upgrade compatibility; resolved as the reporting subtree</li>
 *   <li>SELF - only records owned by the current user</li>
 * </ul>
 */
@Getter
public enum DataScopeType {
    ALL("全部数据"),
    TEAM_SUBTREE("本团队汇报链"),
    ORG_SUBTREE("本组织及下级"),
    ORG_ONLY("本组织"),
    SELF("仅本人");

    private final String label;

    DataScopeType(String label) {
        this.label = label;
    }
}
