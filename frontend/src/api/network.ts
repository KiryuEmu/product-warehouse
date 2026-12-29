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

export interface NetworkInboxItem {
  transferId: string
  manifestHash: string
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
  warnings: string[]
}

export interface NetworkImportResult {
  transferId: string
  importedProductIds: number[]
  importedTitles: string[]
  skipped: string[]
  acknowledged: boolean
}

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
}
