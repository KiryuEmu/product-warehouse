package com.productwarehouse.network.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Request and response contracts for PW-LAN backend integration. */
public final class NetworkDtos {

    private NetworkDtos() {
    }

    public record PublicStatus(
            boolean enabled,
            boolean initialized,
            boolean agentAvailable,
            String error,
            String nodeId,
            String nodeCode,
            String nodeName,
            String networkId,
            String networkName,
            String role,
            String advertiseUrl,
            int nodeCount,
            int accountCount,
            String protocolVersion,
            boolean localLoginEnabled
    ) {
    }

    public record InitRequest(
            @NotBlank(message = "网络名称不能为空") @Size(max = 80) String networkName,
            @NotBlank(message = "设备名称不能为空") @Size(max = 80) String nodeName,
            @NotBlank(message = "管理员用户名不能为空") @Size(min = 3, max = 32) String adminUsername,
            @NotBlank(message = "管理员姓名不能为空") @Size(max = 80) String adminDisplayName,
            @NotBlank(message = "管理员密码不能为空") @Size(min = 8, max = 128) String adminPassword
    ) {
    }

    public record JoinRequest(
            @NotBlank(message = "邀请码不能为空") @Size(max = 16000) String inviteCode,
            @NotBlank(message = "设备名称不能为空") @Size(max = 80) String nodeName
    ) {
    }

    public record InviteRequest(Integer ttlSeconds) {
    }

    public record InviteResponse(String inviteId, String code, long expiresAt, long createdAt, int ttlSeconds) {
    }

    public record NodeView(
            String nodeId,
            String nodeCode,
            String nodeName,
            String role,
            String advertiseUrl,
            String certificateFingerprint,
            boolean local
    ) {
    }

    public record DirectoryUser(
            String handle,
            String displayName,
            String role,
            String homeNodeCode,
            String homeNodeName,
            String status
    ) {
    }

    public record SyncResult(int nodeCount, int accountCount, Instant syncedAt) {
    }

    public record TransferRequest(
            @NotEmpty(message = "请选择要发送的商品") @Size(max = 100, message = "一次最多发送 100 个商品")
            List<Long> productIds,
            @NotBlank(message = "请选择目标设备") String targetNodeId,
            @Size(max = 500, message = "留言最多 500 字") String note
    ) {
    }

    public record OutgoingView(
            String transferId,
            String packageKind,
            String targetNodeId,
            String targetNodeCode,
            String targetNodeName,
            String actorHandle,
            int productCount,
            List<String> productTitles,
            String note,
            String status,
            String lastError,
            String manifestHash,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record InboxProductView(
            String productUid,
            String productNo,
            String title,
            String listingTitle,
            String categoryName,
            String brand,
            int skuCount,
            int mediaCount,
            String status
    ) {
    }

    public record InboxShopView(
            String shopKey,
            String name,
            String platform,
            String platformShopId,
            String status,
            String remark,
            String ownerDisplayName,
            String orgName
    ) {
    }

    /**
     * A read-only directory card for a member of another node. Importing it never creates a
     * local account, never assigns roles and never imports any credential.
     */
    public record InboxMemberView(
            String memberKey,
            String handle,
            String displayName,
            String role,
            String homeNodeCode,
            String homeNodeName,
            String orgName,
            String parentHandle,
            String status
    ) {
    }

    public record InboxView(
            String transferId,
            String manifestHash,
            String packageKind,
            String senderNodeId,
            String senderNodeCode,
            String senderNodeName,
            String senderHandle,
            String note,
            long createdAt,
            long receivedAt,
            int productCount,
            long totalBytes,
            List<InboxProductView> products,
            List<InboxShopView> shops,
            List<InboxMemberView> members,
            List<String> warnings
    ) {
    }

    /**
     * Generic result for importing any package kind. Products, shops and directory cards are
     * all acknowledged only after every item was imported or skipped as an already-imported duplicate.
     */
    public record PackageImportResult(
            String transferId,
            String packageKind,
            List<String> importedRefs,
            List<String> importedTitles,
            List<String> skipped,
            boolean acknowledged
    ) {
    }

    public record ImportResult(
            String transferId,
            List<Long> importedProductIds,
            List<String> importedTitles,
            List<String> skipped,
            boolean acknowledged
    ) {
    }

    public record RejectResult(String transferId, boolean acknowledged) {
    }

    public record AuditView(
            Long id, Instant occurredAt, String actorUid, String actorHandle,
            String action, String target, String detail
    ) {
    }

    public record ShopTransferRequest(
            @NotEmpty(message = "请选择要发送的店铺") @Size(max = 100, message = "一次最多发送 100 个店铺")
            List<Long> shopIds,
            @NotBlank(message = "请选择目标设备") String targetNodeId,
            @Size(max = 500, message = "留言最多 500 字") String note
    ) {
    }

    public record MemberTransferRequest(
            @NotEmpty(message = "请选择要共享的成员") @Size(max = 100, message = "一次最多共享 100 个成员")
            List<Long> memberIds,
            @NotBlank(message = "请选择目标设备") String targetNodeId,
            @Size(max = 500, message = "留言最多 500 字") String note
    ) {
    }

    // ------------------------------------------------------------------ LAN discovery

    public record DiscoveryPeerView(
            String nodeId,
            String nodeCode,
            String nodeName,
            String role,
            String networkId,
            String networkName,
            String networkFingerprint,
            String rootUrl,
            String advertiseUrl,
            String certificateFingerprint,
            String protocolVersion,
            String address,
            int port,
            long lastSeen,
            long expiresAt,
            String status
    ) {
    }

    public record DiscoveryView(
            boolean supported,
            boolean enabled,
            int port,
            boolean running,
            int ttlSeconds,
            int scanIntervalSeconds,
            List<DiscoveryPeerView> peers
    ) {
    }

    public record DiscoveryConfigRequest(@NotNull(message = "缺少 enabled") Boolean enabled) {
    }

    public record DiscoveryJoinRequest(
            @NotBlank(message = "请选择已发现的设备") @Size(max = 64) String nodeId,
            @NotBlank(message = "邀请码不能为空") @Size(max = 16000) String inviteCode,
            @NotBlank(message = "设备名称不能为空") @Size(min = 2, max = 80) String nodeName
    ) {
    }

    public record DiscoveryAssociateRequest(
            @NotBlank(message = "请选择要关联的设备") @Size(max = 64) String nodeId
    ) {
    }

    public record AssociationView(
            String nodeId,
            String nodeCode,
            String nodeName,
            String advertiseUrl,
            String certificateFingerprint,
            String networkFingerprint,
            long associatedAt
    ) {
    }
}
