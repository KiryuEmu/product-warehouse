package com.productwarehouse.identity.service;

import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.repository.SysUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reporting-line lookups over {@code sys_user.parent_id}.
 * Every account is created by its direct superior, so the parent chain is the team network.
 * With at most a few hundred accounts an in-memory breadth-first walk is fast and portable.
 */
@Service
@RequiredArgsConstructor
public class HierarchyService {

    private final SysUserRepository userRepository;

    @Transactional(readOnly = true)
    public Set<Long> selfAndDescendantIds(Long userId) {
        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        for (SysUser user : userRepository.findAllByOrderByIdAsc()) {
            if (user.getParentId() != null) {
                childrenByParent.computeIfAbsent(user.getParentId(), key -> new ArrayList<>()).add(user.getId());
            }
        }
        Set<Long> result = new LinkedHashSet<>();
        if (userId == null) {
            return result;
        }
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(userId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (result.add(current)) {
                queue.addAll(childrenByParent.getOrDefault(current, List.of()));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Set<Long> descendantIds(Long userId) {
        Set<Long> result = new LinkedHashSet<>(selfAndDescendantIds(userId));
        result.remove(userId);
        return result;
    }

    public boolean isStrictDescendant(Long ancestorId, Long candidateId) {
        return ancestorId != null && candidateId != null && !ancestorId.equals(candidateId)
                && selfAndDescendantIds(ancestorId).contains(candidateId);
    }
}
