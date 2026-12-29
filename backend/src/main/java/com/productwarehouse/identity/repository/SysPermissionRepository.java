package com.productwarehouse.identity.repository;

import com.productwarehouse.identity.entity.SysPermission;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SysPermissionRepository extends JpaRepository<SysPermission, String> {
}
