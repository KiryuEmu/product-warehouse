package com.productwarehouse.network.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.identity.api.CreateUserRequest;
import com.productwarehouse.identity.api.CurrentUserResponse;
import com.productwarehouse.identity.api.LoginRequest;
import com.productwarehouse.identity.api.LoginResponse;
import com.productwarehouse.identity.api.UserSummaryResponse;
import com.productwarehouse.identity.entity.SysUser;
import com.productwarehouse.identity.entity.UserStatus;
import com.productwarehouse.identity.repository.SysUserRepository;
import com.productwarehouse.identity.service.UserAccountService;
import com.productwarehouse.identity.service.UserService;
import com.productwarehouse.network.agent.AgentControlClient;
import com.productwarehouse.network.api.NetworkDtos.AuditView;
import com.productwarehouse.network.api.NetworkDtos.AssociationView;
import com.productwarehouse.network.api.NetworkDtos.DirectoryUser;
import com.productwarehouse.network.api.NetworkDtos.DiscoveryJoinRequest;
import com.productwarehouse.network.api.NetworkDtos.DiscoveryPeerView;
import com.productwarehouse.network.api.NetworkDtos.DiscoveryView;
import com.productwarehouse.network.api.NetworkDtos.InitRequest;
import com.productwarehouse.network.api.NetworkDtos.InviteRequest;
import com.productwarehouse.network.api.NetworkDtos.InviteResponse;
import com.productwarehouse.network.api.NetworkDtos.JoinRequest;
import com.productwarehouse.network.api.NetworkDtos.NodeView;
import com.productwarehouse.network.api.NetworkDtos.PublicStatus;
import com.productwarehouse.network.api.NetworkDtos.SyncResult;
import com.productwarehouse.network.entity.NetworkAccount;
import com.productwarehouse.network.entity.NetworkAudit;
import com.productwarehouse.network.repository.NetworkAccountRepository;
import com.productwarehouse.network.repository.NetworkAuditRepository;
import com.productwarehouse.security.IssuedToken;
import com.productwarehouse.security.JwtService;
import com.productwarehouse.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Local facade for the PW-LAN identity network.
 *
 * <p>The auth-agent is the source of truth for network keys, account records,
 * assertions and invitation tickets. This service only bridges it to the
 * local warehouse application: it never stores passwords, private keys or
 * peer tokens. The local {@code sys_user} rows are projections used by the
 * existing RBAC/data-scope code unchanged.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NetworkService {

    private static final String NETWORK_MODE_TIP = "未启用局域网模式，请先配置 APP_NETWORK_ENABLED=true";
    private volatile long lastDirectoryRefreshNanos;

    private final AppProperties properties;
    private final AgentControlClient agent;
    private final NetworkProjectionService projection;
    private final NetworkAccountRepository accountRepository;
    private final NetworkAuditRepository auditRepository;
    private final SysUserRepository userRepository;
    private final UserService userService;
    private final UserAccountService userAccountService;
    private final JwtService jwtService;

    public boolean isEnabled() {
        return properties.getNetwork().isEnabled();
    }

    public PublicStatus status() {
        if (!isEnabled()) {
            return new PublicStatus(false, false, false, null, "", "", "", "", "", "",
                    "", 0, 0, "", true);
        }
        try {
            return toStatus(agent.status());
        } catch (BusinessException ex) {
            return new PublicStatus(true, false, false, ex.getMessage(), "", "", "", "", "", "",
                    "", 0, 0, "", false);
        }
    }

    private PublicStatus toStatus(JsonNode json) {
        return new PublicStatus(true,
                json.path("initialized").asBoolean(false), true, null,
                text(json, "nodeId"), text(json, "nodeCode"), text(json, "nodeName"),
                text(json, "networkId"), text(json, "networkName"), text(json, "role"),
                text(json, "advertiseUrl"), json.path("nodeCount").asInt(0),
                json.path("accountCount").asInt(0), text(json, "protocolVersion"), false);
    }

    public PublicStatus initialize(InitRequest request) {
        requireEnabled();
        JsonNode before = agent.status();
        if (before.path("initialized").asBoolean(false)) {
            throw BusinessException.conflict("认证助手已经加入网络，不能重复初始化");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("networkName", request.networkName().trim());
        payload.put("nodeName", request.nodeName().trim());
        payload.put("adminUsername", request.adminUsername().trim().toLowerCase(Locale.ROOT));
        payload.put("adminDisplayName", request.adminDisplayName().trim());
        payload.put("adminPassword", request.adminPassword());
        JsonNode after = agent.initNetwork(payload);
        projection.sync(agent.accounts(), agent.nodes());
        String adminHandle = request.adminUsername().trim().toLowerCase(Locale.ROOT) + "@"
                + text(after, "nodeCode").toLowerCase(Locale.ROOT);
        writeAudit(null, adminHandle, "network_initialized", text(after, "nodeCode"),
                "network=" + text(after, "networkName") + ", node=" + text(after, "nodeName"));
        return toStatus(after);
    }

    public PublicStatus join(JoinRequest request) {
        requireEnabled();
        JsonNode before = agent.status();
        if (before.path("initialized").asBoolean(false)) {
            throw BusinessException.conflict("本机已经加入网络，不能重复加入");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inviteCode", request.inviteCode().trim());
        payload.put("nodeName", request.nodeName().trim());
        JsonNode after = agent.joinNetwork(payload);
        try {
            agent.sync();
        } catch (BusinessException ex) {
            log.warn("Joined network but initial directory pull failed: {}", ex.getMessage());
        }
        projection.sync(agent.accounts(), agent.nodes());
        writeAudit(null, "", "network_joined", text(after, "nodeCode"),
                "network=" + text(after, "networkName") + ", node=" + text(after, "nodeName"));
        return toStatus(after);
    }

    public InviteResponse createInvite(UserPrincipal actor, InviteRequest request) {
        requireEnabled();
        JsonNode status = agent.status();
        requireInitialized(status);
        requireAdmin(actor);
        int ttl = request == null || request.ttlSeconds() == null ? 600 : Math.max(60, Math.min(3600, request.ttlSeconds()));
        JsonNode invite = agent.createInvite(ttl);
        NetworkAccount account = requireAccount(actor);
        writeAudit(account.getNetworkUid(), account.getHandle(), "invite_created",
                text(invite, "inviteId"), "ttlSeconds=" + ttl);
        return new InviteResponse(text(invite, "inviteId"), text(invite, "code"),
                invite.path("expiresAt").asLong(), invite.path("createdAt").asLong(), ttl);
    }

    // ------------------------------------------------------------------ LAN discovery

    /** Discovery state; visible during first-run setup and to signed-in users afterwards. */
    public DiscoveryView discovery(UserPrincipal actor) {
        requireEnabled();
        JsonNode status = agent.status();
        if (status.path("initialized").asBoolean(false) && actor == null) {
            throw BusinessException.unauthorized("请先登录后再查看局域网设备发现列表");
        }
        return toDiscovery(agent.discovery());
    }

    public DiscoveryView setDiscoveryEnabled(UserPrincipal actor, boolean enabled) {
        requireEnabled();
        requireSetupOrAdmin(actor);
        DiscoveryView view = toDiscovery(agent.setDiscoveryEnabled(enabled));
        NetworkAccount account = actor == null ? null : accountRepository.findByLocalUserId(actor.id()).orElse(null);
        writeAudit(account == null ? null : account.getNetworkUid(),
                account == null ? (actor == null ? "" : actor.username()) : account.getHandle(),
                enabled ? "discovery_enabled" : "discovery_disabled", "udp:" + view.port(), "");
        return view;
    }

    public DiscoveryView scanDiscovery(UserPrincipal actor) {
        requireEnabled();
        requireSetupOrAdmin(actor);
        return toDiscovery(agent.scanDiscovery());
    }

    public PublicStatus joinDiscovered(DiscoveryJoinRequest request) {
        requireEnabled();
        JsonNode before = agent.status();
        if (before.path("initialized").asBoolean(false)) {
            throw BusinessException.conflict("本机已经加入网络，不能重复加入");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("nodeId", request.nodeId().trim());
        payload.put("inviteCode", request.inviteCode().trim());
        payload.put("nodeName", request.nodeName().trim());
        JsonNode after = agent.joinDiscovered(payload);
        try {
            agent.sync();
        } catch (BusinessException ex) {
            log.warn("Joined discovered network but initial directory pull failed: {}", ex.getMessage());
        }
        projection.sync(agent.accounts(), agent.nodes());
        writeAudit(null, "", "network_joined_via_discovery", text(after, "nodeCode"),
                "network=" + text(after, "networkName") + ", via=" + request.nodeId().trim());
        return toStatus(after);
    }

    public DiscoveryView associateDiscovered(UserPrincipal actor, String nodeId) {
        requireEnabled();
        requireInitialized(agent.status());
        requireAdmin(actor);
        NetworkAccount account = requireAccount(actor);
        String target = nodeId == null ? "" : nodeId.trim();
        DiscoveryView view = toDiscovery(agent.associateDiscovered(target));
        writeAudit(account.getNetworkUid(), account.getHandle(), "peer_associated", target,
                "address=" + view.peers().stream().filter(p -> p.nodeId().equals(target))
                        .map(DiscoveryPeerView::advertiseUrl).findFirst().orElse(""));
        return view;
    }

    public List<AssociationView> associations(UserPrincipal actor) {
        requireEnabled();
        requireInitialized(agent.status());
        if (actor == null) {
            throw BusinessException.unauthorized("请先登录后再查看已关联设备");
        }
        List<AssociationView> result = new ArrayList<>();
        for (JsonNode row : agent.associations()) {
            result.add(new AssociationView(text(row, "nodeId"), text(row, "nodeCode"), text(row, "nodeName"),
                    text(row, "advertiseUrl"), text(row, "certificateFingerprint"),
                    text(row, "networkFingerprint"), row.path("associatedAt").asLong(0)));
        }
        return result;
    }

    private DiscoveryView toDiscovery(JsonNode json) {
        List<DiscoveryPeerView> peers = new ArrayList<>();
        for (JsonNode p : json.path("peers")) {
            peers.add(new DiscoveryPeerView(text(p, "nodeId"), text(p, "nodeCode"), text(p, "nodeName"),
                    text(p, "role"), text(p, "networkId"), text(p, "networkName"),
                    text(p, "networkFingerprint"), text(p, "rootUrl"), text(p, "advertiseUrl"),
                    text(p, "certificateFingerprint"), text(p, "protocolVersion"), text(p, "address"),
                    p.path("port").asInt(0), p.path("lastSeen").asLong(0), p.path("expiresAt").asLong(0),
                    text(p, "status")));
        }
        return new DiscoveryView(json.path("supported").asBoolean(true), json.path("enabled").asBoolean(false),
                json.path("port").asInt(0), json.path("running").asBoolean(false),
                json.path("ttlSeconds").asInt(20), json.path("scanIntervalSeconds").asInt(5), peers);
    }

    private void requireSetupOrAdmin(UserPrincipal actor) {
        JsonNode status = agent.status();
        if (!status.path("initialized").asBoolean(false)) {
            return;
        }
        requireAdmin(actor);
    }

    public List<NodeView> nodes(UserPrincipal actor) {
        requireEnabled();
        JsonNode status = agent.status();
        requireInitialized(status);
        refreshQuietly();
        String localId = text(status, "nodeId");
        List<NodeView> result = new ArrayList<>();
        for (JsonNode node : agent.nodes()) {
            result.add(new NodeView(text(node, "nodeId"), text(node, "nodeCode"), text(node, "nodeName"),
                    text(node, "role"), text(node, "advertiseUrl"), text(node, "certificateFingerprint"),
                    localId.equals(text(node, "nodeId"))));
        }
        return result;
    }

    public SyncResult sync(UserPrincipal actor) {
        requireEnabled();
        JsonNode status = agent.status();
        requireInitialized(status);
        agent.sync();
        JsonNode accounts = agent.accounts();
        JsonNode nodes = agent.nodes();
        projection.sync(accounts, nodes);
        NetworkAccount account = requireAccount(actor);
        writeAudit(account.getNetworkUid(), account.getHandle(), "directory_synced", text(status, "nodeCode"),
                "nodes=" + nodes.size() + ", accounts=" + accounts.size());
        return new SyncResult(nodes.size(), accounts.size(), Instant.now());
    }

    /** Public login-page directory; contains only display fields, never secrets or signatures. */
    public List<DirectoryUser> directory() {
        if (!isEnabled()) {
            return List.of();
        }
        refreshQuietly();
        return accountRepository.findAllByOrderByLocalUserIdAsc().stream()
                .filter(account -> "ACTIVE".equalsIgnoreCase(account.getStatus()))
                .map(account -> new DirectoryUser(account.getHandle(), account.getDisplayName(), account.getRole(),
                        account.getHomeNodeCode(), account.getHomeNodeName(), account.getStatus()))
                .toList();
    }

    public LoginResponse login(LoginRequest request) {
        requireEnabled();
        String login = request.username().trim().toLowerCase(Locale.ROOT);
        JsonNode response = agent.login(login, request.password());
        JsonNode record = response.path("account");
        String uid = text(record, "accountUid");
        refreshQuietly();
        NetworkAccount account = accountRepository.findByNetworkUid(uid).orElse(null);
        if (account == null) {
            // The login may be the very first request after the node joined or the root was restored.
            try {
                projection.sync(agent.accounts(), agent.nodes());
                account = accountRepository.findByNetworkUid(uid).orElse(null);
            } catch (RuntimeException ex) {
                log.warn("Could not project account after network login: {}", ex.getMessage());
            }
        }
        if (account == null) {
            throw BusinessException.unauthorized("网络账号尚未同步到本机，请稍后重试");
        }
        if (!"ACTIVE".equalsIgnoreCase(account.getStatus())) {
            throw BusinessException.forbidden("账号已停用");
        }
        SysUser user = userRepository.findById(account.getLocalUserId())
                .orElseThrow(() -> BusinessException.unauthorized("网络账号投影不存在，请重试"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw BusinessException.forbidden("账号已停用");
        }
        UserPrincipal principal = userAccountService.toPrincipal(user);
        Duration ttl = properties.getNetwork().getTokenTtl();
        IssuedToken token = jwtService.issue(principal, ttl);
        writeAudit(account.getNetworkUid(), account.getHandle(), "network_login", "node:" + account.getHomeNodeCode(), "");
        return new LoginResponse(token.value(), "Bearer", token.expiresInSeconds(), CurrentUserResponse.from(principal));
    }

    public List<UserSummaryResponse> listUsers(UserPrincipal actor) {
        requireEnabled();
        refreshQuietly();
        return userService.list(actor);
    }

    public UserSummaryResponse createUser(UserPrincipal actor, CreateUserRequest request) {
        requireEnabled();
        NetworkAccount actorAccount = requireAccount(actor);
        JsonNode created = agent.createAccount(actorAccount.getNetworkUid(), request.username().trim().toLowerCase(Locale.ROOT),
                request.displayName().trim(), request.password());
        String uid = text(created, "accountUid");
        projection.sync(agent.accounts(), agent.nodes());
        NetworkAccount account = accountRepository.findByNetworkUid(uid)
                .orElseThrow(() -> new IllegalStateException("新账号已创建但尚未投影"));
        writeAudit(actorAccount.getNetworkUid(), actorAccount.getHandle(), "account_created",
                account.getHandle(), "role=" + account.getRole() + ", homeNode=" + account.getHomeNodeCode());
        return findVisibleUser(actor, account.getLocalUserId());
    }

    public UserSummaryResponse updateStatus(UserPrincipal actor, Long targetId, UserStatus newStatus) {
        requireEnabled();
        NetworkAccount actorAccount = requireAccount(actor);
        NetworkAccount target = accountRepository.findByLocalUserId(targetId)
                .orElseThrow(() -> BusinessException.notFound("成员不存在或无权管理"));
        agent.updateAccountStatus(target.getNetworkUid(), actorAccount.getNetworkUid(), newStatus.name());
        projection.sync(agent.accounts(), agent.nodes());
        writeAudit(actorAccount.getNetworkUid(), actorAccount.getHandle(),
                newStatus == UserStatus.ACTIVE ? "account_enabled" : "account_disabled",
                target.getHandle(), "homeNode=" + target.getHomeNodeCode());
        return findVisibleUser(actor, target.getLocalUserId());
    }

    public List<AuditView> audit(UserPrincipal actor) {
        requireEnabled();
        requireAdmin(actor);
        return auditRepository.findTop100ByOrderByOccurredAtDesc().stream()
                .map(row -> new AuditView(row.getId(), row.getOccurredAt(), row.getActorUid(),
                        row.getActorHandle(), row.getAction(), row.getTarget(), row.getDetail()))
                .toList();
    }

    @Scheduled(fixedDelayString = "${app.network.sync-interval-ms:30000}", initialDelayString = "${app.network.sync-initial-delay-ms:10000}")
    public void backgroundSync() {
        if (!isEnabled()) {
            return;
        }
        try {
            JsonNode status = agent.status();
            if (!status.path("initialized").asBoolean(false)) {
                return;
            }
            agent.sync();
            projection.sync(agent.accounts(), agent.nodes());
            lastDirectoryRefreshNanos = System.nanoTime();
        } catch (RuntimeException ex) {
            // The UI renders agentAvailable from the live status call; a periodic sync failure must not
            // interrupt the local process. Log a short line only (never credentials or tokens).
            log.debug("Periodic PW-LAN directory sync skipped: {}", ex.getMessage());
        }
    }

    /**
     * Passive reads (dashboard/network/user list) share one short-lived snapshot.
     * Login still retries directly when an account is missing from it.
     */
    private synchronized void refreshQuietly() {
        long now = System.nanoTime();
        long throttleNanos = Math.max(0, properties.getNetwork().getRefreshThrottleMs()) * 1_000_000L;
        if (lastDirectoryRefreshNanos != 0 && throttleNanos > 0
                && now - lastDirectoryRefreshNanos < throttleNanos) {
            return;
        }
        try {
            agent.sync();
            projection.sync(agent.accounts(), agent.nodes());
            lastDirectoryRefreshNanos = System.nanoTime();
        } catch (RuntimeException ex) {
            log.debug("Directory refresh skipped, serving local projection: {}", ex.getMessage());
        }
    }

    private UserSummaryResponse findVisibleUser(UserPrincipal actor, Long localUserId) {
        return userService.list(actor).stream()
                .filter(user -> user.id().equals(localUserId))
                .findFirst()
                .orElseThrow(() -> BusinessException.notFound("成员不存在或无权管理"));
    }

    private NetworkAccount requireAccount(UserPrincipal actor) {
        return accountRepository.findByLocalUserId(actor.id())
                .orElseThrow(() -> BusinessException.forbidden("当前账号没有对应的网络身份，无法执行该操作"));
    }

    private void requireAdmin(UserPrincipal actor) {
        if (actor == null || actor.roles() == null || !actor.roles().contains("ADMIN")) {
            throw BusinessException.forbidden("仅网络管理员可执行此操作");
        }
    }

    private void requireEnabled() {
        if (!isEnabled()) {
            throw BusinessException.badRequest(NETWORK_MODE_TIP);
        }
    }

    private void requireInitialized(JsonNode status) {
        if (!status.path("initialized").asBoolean(false)) {
            throw BusinessException.conflict("本机尚未创建或加入网络，请先完成初始化");
        }
    }

    private void writeAudit(String actorUid, String actorHandle, String action, String target, String detail) {
        NetworkAudit audit = new NetworkAudit();
        audit.setOccurredAt(Instant.now());
        audit.setActorUid(actorUid == null ? null : truncate(actorUid, 64));
        audit.setActorHandle(truncate(actorHandle, 128));
        audit.setAction(action);
        audit.setTarget(truncate(target, 200));
        audit.setDetail(truncate(detail, 1000));
        auditRepository.save(audit);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asText();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
