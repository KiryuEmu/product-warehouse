package com.productwarehouse.publish.repository;

import com.productwarehouse.publish.entity.PublishTask;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.entity.TaskType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PublishTaskRepository extends JpaRepository<PublishTask, Long>, JpaSpecificationExecutor<PublishTask> {

    List<PublishTask> findByStatusAndNextRunAtLessThanEqualOrderByIdAsc(TaskStatus status, Instant nextRunAt, Pageable pageable);

    Optional<PublishTask> findFirstByProductIdAndShopIdAndStatusIn(Long productId, Long shopId, Collection<TaskStatus> statuses);

    long countByShopIdAndTypeInAndCreatedAtGreaterThanEqual(Long shopId, Collection<TaskType> types, Instant createdAt);

    List<PublishTask> findByStatusIn(Collection<TaskStatus> statuses);

    boolean existsByTaskNo(String taskNo);

    boolean existsByProductId(Long productId);

    boolean existsByProductIdAndStatusIn(Long productId, Collection<TaskStatus> statuses);

    boolean existsByShopId(Long shopId);

    void deleteByProductId(Long productId);

    long countByOwnerId(Long ownerId);
}
