package com.productwarehouse.network.api;

import com.productwarehouse.common.api.ApiResponse;
import com.productwarehouse.network.api.NetworkDtos.AuditView;
import com.productwarehouse.network.api.NetworkDtos.AssociationView;
import com.productwarehouse.network.api.NetworkDtos.DirectoryUser;
import com.productwarehouse.network.api.NetworkDtos.DiscoveryAssociateRequest;
import com.productwarehouse.network.api.NetworkDtos.DiscoveryConfigRequest;
import com.productwarehouse.network.api.NetworkDtos.DiscoveryJoinRequest;
import com.productwarehouse.network.api.NetworkDtos.DiscoveryView;
import com.productwarehouse.network.api.NetworkDtos.InitRequest;
import com.productwarehouse.network.api.NetworkDtos.InboxView;
import com.productwarehouse.network.api.NetworkDtos.InviteRequest;
import com.productwarehouse.network.api.NetworkDtos.InviteResponse;
import com.productwarehouse.network.api.NetworkDtos.JoinRequest;
import com.productwarehouse.network.api.NetworkDtos.MemberTransferRequest;
import com.productwarehouse.network.api.NetworkDtos.NodeView;
import com.productwarehouse.network.api.NetworkDtos.OutgoingView;
import com.productwarehouse.network.api.NetworkDtos.PackageImportResult;
import com.productwarehouse.network.api.NetworkDtos.PublicStatus;
import com.productwarehouse.network.api.NetworkDtos.RejectResult;
import com.productwarehouse.network.api.NetworkDtos.ShopTransferRequest;
import com.productwarehouse.network.api.NetworkDtos.SyncResult;
import com.productwarehouse.network.api.NetworkDtos.TransferRequest;
import com.productwarehouse.network.service.NetworkService;
import com.productwarehouse.network.service.NetworkTransferService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Browser-facing facade for the local auth-agent. This controller never proxies
 * arbitrary peer URLs or agent paths; every operation is a bounded use case.
 */
@Tag(name = "局域网协作", description = "PW-LAN 认证助手、设备信任、跨设备登录与商品投递")
@RestController
@RequestMapping("/api/network")
@RequiredArgsConstructor
public class NetworkController {

    private final NetworkService networkService;
    private final NetworkTransferService transferService;

    @Operation(summary = "网络模式与认证助手状态（公开，仅本机信息）")
    @GetMapping("/status")
    public ApiResponse<PublicStatus> status() {
        return ApiResponse.ok(networkService.status());
    }

    @Operation(summary = "已同步的可用网络账号目录（公开，仅展示字段）")
    @GetMapping("/directory")
    public ApiResponse<List<DirectoryUser>> directory() {
        return ApiResponse.ok(networkService.directory());
    }

    @Operation(summary = "首次设置：创建新网络并初始化管理员（仅未初始化时可用）")
    @PostMapping("/setup/init")
    public ApiResponse<PublicStatus> init(@Valid @RequestBody InitRequest request) {
        return ApiResponse.ok(networkService.initialize(request));
    }

    @Operation(summary = "首次设置：使用一次性邀请码加入现有网络")
    @PostMapping("/setup/join")
    public ApiResponse<PublicStatus> join(@Valid @RequestBody JoinRequest request) {
        return ApiResponse.ok(networkService.join(request));
    }

    @Operation(summary = "生成一次性设备邀请码（仅网络管理员）")
    @PostMapping("/invite")
    @PreAuthorize("hasAuthority('user:create')")
    public ApiResponse<InviteResponse> invite(@AuthenticationPrincipal UserPrincipal actor,
                                              @RequestBody(required = false) InviteRequest request) {
        return ApiResponse.ok(networkService.createInvite(actor, request));
    }

    // ------------------------------------------------------------------ LAN discovery

    @Operation(summary = "局域网设备发现状态（首次初始化前或已登录用户可见；配置/扫描/关联仅管理员）")
    @GetMapping("/discovery")
    public ApiResponse<DiscoveryView> discovery(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(networkService.discovery(actor));
    }

    @Operation(summary = "开启或关闭局域网 UDP 发现（首次初始化前或网络管理员）")
    @PostMapping("/discovery/config")
    public ApiResponse<DiscoveryView> discoveryConfig(@AuthenticationPrincipal UserPrincipal actor,
                                                      @Valid @RequestBody DiscoveryConfigRequest request) {
        return ApiResponse.ok(networkService.setDiscoveryEnabled(actor, Boolean.TRUE.equals(request.enabled())));
    }

    @Operation(summary = "立即广播探测并收取局域网内运行本系统的设备")
    @PostMapping("/discovery/scan")
    public ApiResponse<DiscoveryView> discoveryScan(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(networkService.scanDiscovery(actor));
    }

    @Operation(summary = "使用邀请码加入发现到的设备（仅本机尚未初始化时）")
    @PostMapping("/discovery/join")
    public ApiResponse<PublicStatus> discoveryJoin(@Valid @RequestBody DiscoveryJoinRequest request) {
        return ApiResponse.ok(networkService.joinDiscovered(request));
    }

    @Operation(summary = "把已发现的设备地址与证书指纹固定为关联设备（网络管理员）")
    @PostMapping("/discovery/associate")
    public ApiResponse<DiscoveryView> discoveryAssociate(@AuthenticationPrincipal UserPrincipal actor,
                                                         @Valid @RequestBody DiscoveryAssociateRequest request) {
        return ApiResponse.ok(networkService.associateDiscovered(actor, request.nodeId()));
    }

    @Operation(summary = "已持久化的关联设备列表（含发现时固定的地址与证书指纹）")
    @GetMapping("/associations")
    public ApiResponse<List<AssociationView>> associations(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(networkService.associations(actor));
    }

    @Operation(summary = "查看已信任设备（含本机标识）")
    @GetMapping("/nodes")
    public ApiResponse<List<NodeView>> nodes(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(networkService.nodes(actor));
    }

    @Operation(summary = "立即从网络拉取目录和成员状态")
    @PostMapping("/sync")
    public ApiResponse<SyncResult> sync(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(networkService.sync(actor));
    }

    @Operation(summary = "查看网络操作审计（仅网络管理员）")
    @GetMapping("/audit")
    @PreAuthorize("hasAuthority('user:manage')")
    public ApiResponse<List<AuditView>> audit(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(networkService.audit(actor));
    }

    @Operation(summary = "发送商品到同网络的目标设备（生成签名快照并进入对端待确认收件箱）")
    @PostMapping("/transfers/send")
    @PreAuthorize("hasAuthority('product:write')")
    public ApiResponse<OutgoingView> send(@AuthenticationPrincipal UserPrincipal actor,
                                          @Valid @RequestBody TransferRequest request) {
        return ApiResponse.ok(transferService.send(actor, request));
    }

    @Operation(summary = "发送店铺的非机密门店信息到同网络目标设备（不含平台凭据）")
    @PostMapping("/transfers/send-shops")
    @PreAuthorize("hasAuthority('shop:write')")
    public ApiResponse<OutgoingView> sendShops(@AuthenticationPrincipal UserPrincipal actor,
                                               @Valid @RequestBody ShopTransferRequest request) {
        return ApiResponse.ok(transferService.sendShops(actor, request));
    }

    @Operation(summary = "发送成员的安全目录名片到同网络目标设备（只读参考，不创建账号或角色）")
    @PostMapping("/transfers/send-members")
    @PreAuthorize("hasAuthority('user:read')")
    public ApiResponse<OutgoingView> sendMembers(@AuthenticationPrincipal UserPrincipal actor,
                                                 @Valid @RequestBody MemberTransferRequest request) {
        return ApiResponse.ok(transferService.sendMembers(actor, request));
    }

    @Operation(summary = "本机发件记录")
    @GetMapping("/transfers/outgoing")
    @PreAuthorize("hasAnyAuthority('product:write','shop:write','user:read')")
    public ApiResponse<List<OutgoingView>> outgoing(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(transferService.listOutgoing(actor));
    }

    @Operation(summary = "待确认收件箱（隔离区清单，不自动写入商品仓库）")
    @GetMapping("/inbox")
    @PreAuthorize("hasAnyAuthority('product:write','shop:write','user:read')")
    public ApiResponse<List<InboxView>> inbox(@AuthenticationPrincipal UserPrincipal actor) {
        return ApiResponse.ok(transferService.inbox(actor));
    }

    @Operation(summary = "确认导入收件包：按清单逐件新建为草稿，自动创建本机媒体副本并去重")
    @PostMapping("/inbox/{transferId}/import")
    @PreAuthorize("hasAnyAuthority('product:write','shop:write','user:read')")
    public ApiResponse<PackageImportResult> importPackage(@AuthenticationPrincipal UserPrincipal actor,
                                                          @PathVariable String transferId) {
        return ApiResponse.ok(transferService.importPackage(actor, transferId));
    }

    @Operation(summary = "拒绝并清除收件包（不导入任何商品）")
    @PostMapping("/inbox/{transferId}/reject")
    @PreAuthorize("hasAnyAuthority('product:write','shop:write','user:read')")
    public ApiResponse<RejectResult> reject(@AuthenticationPrincipal UserPrincipal actor,
                                            @PathVariable String transferId) {
        return ApiResponse.ok(transferService.reject(actor, transferId));
    }
}
