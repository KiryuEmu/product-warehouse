package com.productwarehouse.publish.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.common.api.PageResponse;
import com.productwarehouse.publish.dto.PublishTargetRequest;
import com.productwarehouse.publish.dto.TaskBatchResponse;
import com.productwarehouse.publish.dto.TaskResponse;
import com.productwarehouse.publish.entity.TaskStatus;
import com.productwarehouse.publish.entity.TaskType;
import com.productwarehouse.publish.service.TaskService;
import com.productwarehouse.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "发布任务", description = "批量发布/下架任务、查询与失败重试")
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;

    @Operation(summary = "创建批量发布任务（重复任务、停用店铺等会被跳过并在 skipped 中说明）")
    @PostMapping("/publish")
    @PreAuthorize("hasAuthority('product:publish')")
    public ApiResponse<TaskBatchResponse> publish(@Valid @RequestBody PublishTargetRequest request,
                                                  @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(taskService.createPublish(user, request));
    }

    @Operation(summary = "创建批量下架任务（仅对已上架店铺生效）")
    @PostMapping("/delist")
    @PreAuthorize("hasAuthority('product:publish')")
    public ApiResponse<TaskBatchResponse> delist(@Valid @RequestBody PublishTargetRequest request,
                                                 @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(taskService.createDelist(user, request));
    }

    @Operation(summary = "分页查询任务（受数据范围约束）")
    @GetMapping
    @PreAuthorize("hasAuthority('task:read')")
    public ApiResponse<PageResponse<TaskResponse>> list(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskType type,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(taskService.list(user, status, type, page, size));
    }

    @Operation(summary = "查询任务详情")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('task:read')")
    public ApiResponse<TaskResponse> get(@PathVariable Long id,
                                         @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(taskService.get(id, user));
    }

    @Operation(summary = "重试失败任务（仅 FAILED 状态可重试）")
    @PostMapping("/{id}/retry")
    @PreAuthorize("hasAuthority('task:retry')")
    public ApiResponse<TaskResponse> retry(@PathVariable Long id,
                                           @AuthenticationPrincipal UserPrincipal user) {
        return ApiResponse.ok(taskService.retry(id, user));
    }
}
