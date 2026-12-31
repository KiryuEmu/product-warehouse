package com.productwarehouse.agent;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Wire and persistence records of the standalone authentication agent. */
public final class Models {
    public static final String PROTOCOL_VERSION = "1.0";
    private Models() {}

    public record Status(boolean enabled, boolean initialized, String nodeId, String nodeCode, String nodeName,
                         String networkId, String networkName, String role, String rootUrl, String advertiseUrl,
                         String certificateFingerprint, int nodeCount, int accountCount, String protocolVersion,
                         long createdAt) {}

    public record NodeInfo(String nodeId, String nodeCode, String nodeName, String role, String advertiseUrl,
                           String certificateFingerprint, String certPem, long joinedAt) {}

    public record AccountRecord(String accountUid, String username, String handle, String displayName, String role,
                                String parentUid, String homeNodeId, String homeNodeCode, String status, long version,
                                long updatedAt, String signature) {
        public AccountRecord withSignature(String value) {
            return new AccountRecord(accountUid, username, handle, displayName, role, parentUid, homeNodeId,
                    homeNodeCode, status, version, updatedAt, value);
        }

        public AccountRecord withStatus(String value, long newVersion, long now) {
            return new AccountRecord(accountUid, username, handle, displayName, role, parentUid, homeNodeId,
                    homeNodeCode, value, newVersion, now, candidateSignature());
        }

        private String candidateSignature() { return signature; }
    }

    public record VerifierRecord(String encoded, int failures, long lockedUntil, long updatedAt) {}

    public record InviteRecord(String inviteId, String secretHash, long expiresAt, long createdAt, Long usedAt) {}

    public record InviteInfo(String inviteId, String code, long expiresAt, long createdAt, Long usedAt) {}

    public record Assertion(String issuerNodeId, String issuerNodeCode, String audienceNodeId, String nonce,
                            String accountUid, String handle, String role, String parentUid, long version,
                            String status, long iat, long exp, String signature) {
        public Assertion withSignature(String value) {
            return new Assertion(issuerNodeId, issuerNodeCode, audienceNodeId, nonce, accountUid, handle, role,
                    parentUid, version, status, iat, exp, value);
        }

        public Assertion unsigned() {
            return new Assertion(issuerNodeId, issuerNodeCode, audienceNodeId, nonce, accountUid, handle, role,
                    parentUid, version, status, iat, exp, null);
        }
    }

    public record InvitePayload(String inviteId, String secret, String rootUrl, String rootCertPem) {}

    public record InitRequest(String networkName, String nodeName, String adminUsername, String adminDisplayName,
                              String adminPassword) {}

    public record JoinRequest(String inviteCode, String nodeName) {}

    public record CreateAccountRequest(String actorUid, String username, String displayName, String password) {}

    public record UpdateStatusRequest(String actorUid, String status) {}

    public record LoginRequest(String login, String password) {}

    public record LoginResponse(AccountRecord account, Assertion assertion) {}

    public record EnrollRequest(String inviteId, String secret, String nodeName, String advertiseUrl,
                                String nodePublicKey) {}

    public record EnrollResponse(String protocolVersion, String networkId, String networkName, String rootCertPem,
                                 String nodeCertPem, String nodeId, String nodeCode, String nodeName,
                                 String advertiseUrl, String rootUrl, long createdAt, List<NodeInfo> nodes,
                                 List<AccountRecord> accounts) {}

    public record DirectoryPushRequest(AccountRecord account) {}

    public record DirectorySnapshot(String protocolVersion, String networkId, List<NodeInfo> nodes,
                                    List<AccountRecord> accounts, List<String> revokedNodeIds) {}

    public record VerifyRequest(String handle, String password, String audienceNodeId, String nonce) {}

    public record VerifyResponse(AccountRecord account, Assertion assertion) {}

    public record SendRequest(String transferId, String targetNodeId, String actorUid, JsonNode manifest,
                              List<Blob> blobs) {}

    public record Blob(String sha256, String mediaType, long size, String data) {}

    public record Envelope(JsonNode manifest, List<Blob> blobs) {}

    public record Receipt(boolean accepted, String transferId, String manifestHash, long receivedAt) {}

    public record InboxPackage(String transferId, JsonNode manifest, List<Blob> blobs, long receivedAt) {}

    // ---------------------------------------------------------------- LAN discovery (non-secret metadata only)

    /** A peer seen via the opt-in LAN UDP discovery beacon. Never contains credentials or account data. */
    public record DiscoveryPeer(String nodeId, String nodeCode, String nodeName, String role, String networkId,
                                String networkName, String networkFingerprint, String rootUrl, String advertiseUrl,
                                String certificateFingerprint, String protocolVersion, String address, int port,
                                long lastSeen, long expiresAt, String status, boolean self) {}

    public record DiscoveryState(boolean supported, boolean enabled, int port, boolean running,
                                 int ttlSeconds, int scanIntervalSeconds, List<DiscoveryPeer> peers) {}

    public record DiscoveryConfigRequest(Boolean enabled) {}

    public record DiscoveryJoinRequest(String nodeId, String inviteCode, String nodeName) {}

    public record DiscoveryAssociateRequest(String nodeId) {}

    /** mTLS-authenticated identity answer used to confirm a discovered beacon belongs to the trusted node. */
    public record IdentityResponse(String protocolVersion, String networkId, String networkFingerprint,
                                   String nodeId, String nodeCode, String nodeName, String role,
                                   String advertiseUrl, String certificateFingerprint) {}

    /** Persisted association between this node and a discovered, mTLS-verified node of the same network. */
    public record AssociationRecord(String nodeId, String nodeCode, String nodeName, String advertiseUrl,
                                    String certificateFingerprint, String networkFingerprint, long associatedAt) {}

    /** Mutable on-disk state. All access is serialized in AgentStore. */
    public static final class State {
        public String protocolVersion = PROTOCOL_VERSION;
        public String networkId;
        public String networkName;
        public String nodeId;
        public String nodeCode;
        public String nodeName;
        public String role;
        public String rootUrl;
        public String advertiseUrl;
        public String rootCertPem;
        public String nodeCertPem;
        public String certificateFingerprint;
        public long createdAt;
        public boolean initialized;
        public List<NodeInfo> nodes = new ArrayList<>();
        public List<AccountRecord> accounts = new ArrayList<>();
        public Map<String, VerifierRecord> verifiers = new LinkedHashMap<>();
        public List<InviteRecord> invites = new ArrayList<>();
        public List<String> revokedNodeIds = new ArrayList<>();
        public List<AssociationRecord> associations = new ArrayList<>();

        public boolean isInitialized() { return initialized; }
    }

    public static final class Vault {
        public int version = 1;
        public Map<String, String> keys = new LinkedHashMap<>();
        public Map<String, String> publicKeys = new LinkedHashMap<>();
    }

    public record ErrorBody(String error, String message) {}
}
