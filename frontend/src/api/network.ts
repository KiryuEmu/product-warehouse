import { getData, postData } from './http'

export interface NetworkStatus {
  enabled: boolean
  initialized: boolean
  agentAvailable: boolean
  error: string | null
  nodeId: string
  nodeCode: string
  nodeName: string
  networkId: string
  networkName: string
  role: string
  advertiseUrl: string
  nodeCount: number
  accountCount: number
  protocolVersion: string
  localLoginEnabled: boolean
}

export interface NetworkDirectoryUser {
  handle: string
  displayName: string
  role: string
  homeNodeCode: string
  homeNodeName: string
  status: string
}

export interface NetworkNode {
  nodeId: string
  nodeCode: string
  nodeName: string
  role: string
  advertiseUrl: string
  certificateFingerprint: string
  local: boolean
}

export interface NetworkInitPayload {
  networkName: string
  nodeName: string
  adminUsername: string
  adminDisplayName: string
  adminPassword: string
}

export interface NetworkJoinPayload {
  inviteCode: string
  nodeName: string
}

export interface NetworkInvite {
  inviteId: string
  code: string
  expiresAt: number
  createdAt: number
  ttlSeconds: number
}

export interface NetworkSyncResult {
  nodeCount: number
  accountCount: number
  syncedAt: string
}

export interface NetworkOutgoing {
  transferId: string
  /** PRODUCT | SHOP | MEMBER */
  packageKind: string
  targetNodeId: string
  targetNodeCode: string
  targetNodeName: string
  actorHandle: string
  productCount: number
  productTitles: string[]
  note: string | null
  status: string
  lastError: string | null
  manifestHash: string
  createdAt: string
  updatedAt: string
}

export interface NetworkInboxProduct {
  productUid: string
  productNo: string
  title: string
  listingTitle: string | null
  categoryName: string | null
  brand: string | null
  skuCount: number
  mediaCount: number
  status: string
}

export interface NetworkInboxShop {
  shopKey: string
  name: string
  platform: string
  platformShopId: string | null
  status: string | null
  remark: string | null
  ownerDisplayName: string | null
  orgName: string | null
}

/**
 * Read-only directory card received from another node. Importing it never creates a local
 * account and never grants a role; it is only a reference for contacting the member.
 */
export interface NetworkInboxMember {
  memberKey: string
  handle: string
  displayName: string
  role: string | null
  homeNodeCode: string | null
  homeNodeName: string | null
  orgName: string | null
  parentHandle: string | null
  status: string | null
}

export interface NetworkInboxItem {
  transferId: string
  manifestHash: string
  /** PRODUCT | SHOP | MEMBER | UNKNOWN */
  packageKind: string
  senderNodeId: string
  senderNodeCode: string
  senderNodeName: string
  senderHandle: string
  note: string | null
  createdAt: number
  receivedAt: number
  productCount: number
  totalBytes: number
  products: NetworkInboxProduct[]
  shops: NetworkInboxShop[]
  members: NetworkInboxMember[]
  warnings: string[]
}

/** Result of importing any package kind; shares never contain passwords or account secrets. */
export interface PackageImportResult {
  transferId: string
  packageKind: string
  importedRefs: string[]
  importedTitles: string[]
  skipped: string[]
  acknowledged: boolean
}

/** Kept as an alias so older imports keep compiling. */
export type NetworkImportResult = PackageImportResult

export interface NetworkRejectResult {
  transferId: string
  acknowledged: boolean
}

export interface NetworkAudit {
  id: number
  occurredAt: string
  actorHandle: string
  action: string
  target: string
  detail: string
}

export interface NetworkSendPayload {
  productIds: number[]
  targetNodeId: string
  note?: string
}

export interface ShopSendPayload {
  shopIds: number[]
  targetNodeId: string
  note?: string
}

export interface MemberSendPayload {
  memberIds: number[]
  targetNodeId: string
  note?: string
}

export interface DiscoveryPeer {
  nodeId: string
  nodeCode: string
  nodeName: string
  role: string
  networkId: string
  networkName: string
  networkFingerprint: string
  rootUrl: string
  advertiseUrl: string
  certificateFingerprint: string
  protocolVersion: string
  address: string
  port: number
  lastSeen: number
  expiresAt: number
  /** DISCOVERED | ASSOCIATED */
  status: string
}

export interface DiscoveryView {
  supported: boolean
  enabled: boolean
  port: number
  running: boolean
  ttlSeconds: number
  scanIntervalSeconds: number
  peers: DiscoveryPeer[]
}

export interface NetworkAssociation {
  nodeId: string
  nodeCode: string
  nodeName: string
  advertiseUrl: string
  certificateFingerprint: string
  networkFingerprint: string
  associatedAt: number
}

export interface DiscoveryJoinPayload {
  nodeId: string
  inviteCode: string
  nodeName: string
}

export const networkApi = {
  status: () => getData<NetworkStatus>('/network/status'),
  directory: () => getData<NetworkDirectoryUser[]>('/network/directory'),
  init: (payload: NetworkInitPayload) => postData<NetworkStatus>('/network/setup/init', payload),
  join: (payload: NetworkJoinPayload) => postData<NetworkStatus>('/network/setup/join', payload),
  invite: (ttlSeconds = 600) => postData<NetworkInvite>('/network/invite', { ttlSeconds }),
  nodes: () => getData<NetworkNode[]>('/network/nodes'),
  sync: () => postData<NetworkSyncResult>('/network/sync'),
  audit: () => getData<NetworkAudit[]>('/network/audit'),
  send: (payload: NetworkSendPayload) => postData<NetworkOutgoing>('/network/transfers/send', payload),
  sendShops: (payload: ShopSendPayload) =>
    postData<NetworkOutgoing>('/network/transfers/send-shops', payload),
  sendMembers: (payload: MemberSendPayload) =>
    postData<NetworkOutgoing>('/network/transfers/send-members', payload),
  outgoing: () => getData<NetworkOutgoing[]>('/network/transfers/outgoing'),
  inbox: () => getData<NetworkInboxItem[]>('/network/inbox'),
  importPackage: (transferId: string) =>
    postData<NetworkImportResult>(
      `/network/inbox/${encodeURIComponent(transferId)}/import`,
    ),
  rejectPackage: (transferId: string) =>
    postData<NetworkRejectResult>(
      `/network/inbox/${encodeURIComponent(transferId)}/reject`,
    ),
  discovery: () => getData<DiscoveryView>('/network/discovery'),
  setDiscovery: (enabled: boolean) =>
    postData<DiscoveryView>('/network/discovery/config', { enabled }),
  scanDiscovery: () => postData<DiscoveryView>('/network/discovery/scan'),
  joinDiscovered: (payload: DiscoveryJoinPayload) =>
    postData<NetworkStatus>('/network/discovery/join', payload),
  associateDiscovered: (nodeId: string) =>
    postData<DiscoveryView>('/network/discovery/associate', { nodeId }),
  associations: () => getData<NetworkAssociation[]>('/network/associations'),
}
