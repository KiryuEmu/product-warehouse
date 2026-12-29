package com.productwarehouse.identity.service;

import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.organization.repository.SysOrgRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.Collection;

/**
 * Small cached-per-call lookup used only for display names in DTOs.
 */
@Service
@RequiredArgsConstructor
public class DirectoryService {

    private final SysUserRepository userRepository;
    private final SysOrgRepository orgRepository;

    @Transactional(readOnly = true)
    public Map<Long, String> userDisplayNames() {
        Map<Long, String> result = new HashMap<>();
        userRepository.findDisplayNames().forEach(user -> result.put(user.getId(), user.getDisplayName()));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<Long, String> orgNames() {
        Map<Long, String> result = new HashMap<>();
        orgRepository.findOrgNames().forEach(org -> result.put(org.getId(), org.getName()));
        return result;
    }

    /** Display names for only the users referenced by one response page. */
    @Transactional(readOnly = true)
    public Map<Long, String> userDisplayNamesByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        userRepository.findDisplayNamesByIds(ids)
                .forEach(user -> result.put(user.getId(), user.getDisplayName()));
        return result;
    }

    /** Organization names for only the organizations referenced by one response page. */
    @Transactional(readOnly = true)
    public Map<Long, String> orgNamesByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        orgRepository.findOrgNamesByIds(ids)
                .forEach(org -> result.put(org.getId(), org.getName()));
        return result;
    }
}
