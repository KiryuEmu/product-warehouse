package com.productwarehouse.organization.repository;

import com.productwarehouse.organization.entity.SysOrg;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface SysOrgRepository extends JpaRepository<SysOrg, Long> {

    List<SysOrg> findByPathStartingWith(String pathPrefix);

    List<SysOrg> findAllByOrderBySortOrderAscIdAsc();

    boolean existsByParentId(Long parentId);

    @Query("select o.id as id, o.name as name from SysOrg o")
    List<OrgNameView> findOrgNames();

    @Query("select o.id as id, o.name as name from SysOrg o where o.id in :ids")
    List<OrgNameView> findOrgNamesByIds(@Param("ids") Collection<Long> ids);

    interface OrgNameView {
        Long getId();
        String getName();
    }
}
