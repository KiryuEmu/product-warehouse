package com.productwarehouse.identity.repository;

import com.productwarehouse.identity.entity.SysUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;
import java.util.List;

public interface SysUserRepository extends JpaRepository<SysUser, Long> {

    Optional<SysUser> findByUsername(String username);

    boolean existsByUsername(String username);

    long countByParentId(Long parentId);

    List<SysUser> findAllByOrderByIdAsc();

    /** Display-only lookup: avoids loading password hashes and eagerly fetched roles for every user. */
    @Query("select u.id as id, u.displayName as displayName from SysUser u")
    List<UserNameView> findDisplayNames();

    /** Bounded lookup used by entity responses so a page does not load every user name. */
    @Query("select u.id as id, u.displayName as displayName from SysUser u where u.id in :ids")
    List<UserNameView> findDisplayNamesByIds(@Param("ids") Collection<Long> ids);

    interface UserNameView {
        Long getId();
        String getDisplayName();
    }
}
