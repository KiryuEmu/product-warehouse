<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Connection, Document, Monitor, Refresh, Tickets, UserFilled } from '@element-plus/icons-vue'
import {
  networkApi,
  type DiscoveryView,
  type NetworkAssociation,
  type NetworkAudit,
  type NetworkDirectoryUser,
  type NetworkInvite,
  type NetworkNode,
  type NetworkOutgoing,
} from '@/api/network'
import SendShareDialog from '@/components/SendShareDialog.vue'
import { useNetworkStore } from '@/stores/network'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime, roleText } from '@/utils/dict'

const network = useNetworkStore()
const auth = useAuthStore()
const router = useRouter()

const nodes = ref<NetworkNode[]>([])
const directory = ref<NetworkDirectoryUser[]>([])
const outgoing = ref<NetworkOutgoing[]>([])
const auditRows = ref<NetworkAudit[]>([])
const discovery = ref<DiscoveryView | null>(null)
const associations = ref<NetworkAssociation[]>([])
const discoveryBusy = ref(false)
const shareOpen = ref(false)
const shareKind = ref<'SHOP' | 'MEMBER'>('SHOP')
const invite = ref<NetworkInvite | null>(null)
const loading = ref(false)
const syncing = ref(false)
const inviteLoading = ref(false)
const nowMs = ref(Date.now())
let timer: number | undefined

const isAdmin = computed(() => auth.hasRole('ADMIN'))
const canReadNodes = computed(() => network.initialized)
const canReadOutgoing = computed(
  () => auth.hasPerm('product:write') || auth.hasPerm('shop:write') || auth.hasPerm('user:read'),
)
const canShareShops = computed(() => network.initialized && auth.hasPerm('shop:write'))
const canShareMembers = computed(() => network.initialized && auth.hasPerm('user:read'))
const discoverablePeers = computed(() =>
  (discovery.value?.peers ?? []).filter((peer) => peer.nodeId !== status.value?.nodeId),
)
const status = computed(() => network.status)
const inviteRemaining = computed(() => {
  if (!invite.value) return 0
  return Math.max(0, Math.floor((invite.value.expiresAt - nowMs.value) / 1000))
})
const inviteExpired = computed(() => Boolean(invite.value) && inviteRemaining.value <= 0)
const roleName = computed(() => (status.value?.role === 'ROOT' ? '根节点' : '成员节点'))

const outgoingTone = (value: string): 'success' | 'warning' | 'danger' | 'info' => {
  if (value === 'DELIVERED') return 'success'
  if (value === 'FAILED') return 'danger'
  if (value === 'PENDING' || value === 'DELIVERING') return 'warning'
  return 'info'
}
const outgoingLabel = (value: string): string => {
  const labels: Record<string, string> = {
    PENDING: '待投递',
    DELIVERING: '投递中',
    DELIVERED: '已送达收件箱',
    FAILED: '投递失败',
  }
  return labels[value] ?? value
}
const auditActionLabel = (value: string): string => {
  const labels: Record<string, string> = {
    network_initialized: '创建网络',
    network_joined: '设备入网',
    invite_created: '生成邀请',
    sync: '同步目录',
    account_created: '创建成员账号',
    account_status_changed: '变更成员状态',
    transfer_sent: '发送共享信息',
    transfer_received: '收到共享信息',
    transfer_imported: '导入收件箱',
    transfer_rejected: '拒绝收件包',
    discovery_enabled: '开启局域网发现',
    discovery_disabled: '关闭局域网发现',
    network_joined_via_discovery: '通过发现入网',
    peer_associated: '关联发现的设备',
  }
  return labels[value] ?? value
}
const directoryStatusLabel = (value: string): string => (value === 'ACTIVE' ? '启用' : '停用')
const kindLabel = (value: string): string =>
  ({ PRODUCT: '商品', SHOP: '店铺', MEMBER: '成员名片' })[value] ?? value
const peerStatusLabel = (value: string): string => (value === 'ASSOCIATED' ? '已关联' : '已发现')
const peerStatusTone = (value: string): 'success' | 'info' => (value === 'ASSOCIATED' ? 'success' : 'info')

async function copyText(text: string, showSuccess = true): Promise<boolean> {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      const area = document.createElement('textarea')
      area.value = text
      area.style.position = 'fixed'
      area.style.opacity = '0'
      document.body.appendChild(area)
      area.select()
      document.execCommand('copy')
      document.body.removeChild(area)
    }
    if (showSuccess) ElMessage.success('已复制到剪贴板')
    return true
  } catch {
    ElMessage.error('浏览器未允许自动复制，请手动选择文本')
    return false
  }
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    await network.loadStatus(true)
    if (!network.enabled || !status.value?.initialized) return
    const jobs: Promise<unknown>[] = [
      networkApi.directory().then((rows) => {
        directory.value = rows
      }),
    ]
    if (canReadNodes.value) {
      jobs.push(networkApi.nodes().then((rows) => { nodes.value = rows }))
    } else {
      nodes.value = []
    }
    if (canReadOutgoing.value) {
      jobs.push(
        networkApi.outgoing().then((rows) => { outgoing.value = rows }),
        network.refreshInboxCount(),
      )
    } else {
      outgoing.value = []
    }
    if (isAdmin.value) {
      jobs.push(networkApi.audit().then((rows) => { auditRows.value = rows }))
    } else {
      auditRows.value = []
    }
    jobs.push(
      networkApi.discovery().then((view) => { discovery.value = view }).catch(() => { discovery.value = null }),
      networkApi.associations().then((rows) => { associations.value = rows }).catch(() => { associations.value = [] }),
    )
    await Promise.allSettled(jobs)
  } catch (error) {
    if (!silent) ElMessage.error(error instanceof Error ? error.message : '读取网络状态失败')
  } finally {
    if (!silent) loading.value = false
  }
}

async function syncNow() {
  if (syncing.value || !canReadNodes.value) return
  syncing.value = true
  try {
    const result = await networkApi.sync()
    ElMessage.success(`目录已同步：${result.nodeCount} 台设备、${result.accountCount} 个账号`)
    await load(true)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '同步失败，请检查节点连通性')
  } finally {
    syncing.value = false
  }
}

async function toggleDiscovery(value: string | number | boolean) {
  if (discoveryBusy.value || !isAdmin.value) return
  discoveryBusy.value = true
  try {
    discovery.value = await networkApi.setDiscovery(Boolean(value))
    ElMessage.success(discovery.value.enabled ? '已开启局域网设备发现' : '已关闭局域网设备发现')
    await load(true)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '切换局域网发现状态失败')
  } finally {
    discoveryBusy.value = false
  }
}

async function scanDiscovery() {
  if (discoveryBusy.value || !isAdmin.value) return
  discoveryBusy.value = true
  try {
    discovery.value = await networkApi.scanDiscovery()
    ElMessage.success(`扫描完成，当前发现 ${discoverablePeers.value.length} 台其他设备`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '扫描局域网设备失败')
  } finally {
    discoveryBusy.value = false
  }
}

async function associatePeer(peer: { nodeId: string; nodeName: string; nodeCode: string }) {
  if (discoveryBusy.value || !isAdmin.value) return
  try {
    await ElMessageBox.confirm(
      `将把「${peer.nodeName}」（${peer.nodeCode}）记录为本机关联设备。仅保存它的公开地址与证书指纹；关联本身不会授予网络访问权限，也不会同步任何数据。确定关联吗？`,
      '关联发现的设备',
      { type: 'info', confirmButtonText: '确认关联', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  discoveryBusy.value = true
  try {
    discovery.value = await networkApi.associateDiscovered(peer.nodeId)
    ElMessage.success('已关联该设备，可在发件或共享时看到它的公开地址与证书指纹')
    await load(true)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '关联设备失败，请重新扫描后再试')
  } finally {
    discoveryBusy.value = false
  }
}

function openShare(kind: 'SHOP' | 'MEMBER') {
  shareKind.value = kind
  shareOpen.value = true
}

async function createInvite() {
  if (inviteLoading.value || !isAdmin.value) return
  inviteLoading.value = true
  try {
    invite.value = await networkApi.invite(600)
    nowMs.value = Date.now()
    const copied = await copyText(invite.value.code, false)
    ElMessage.success(
      copied ? '一次性邀请码已生成并复制，有效期 10 分钟' : '一次性邀请码已生成，请手动复制，有效期 10 分钟',
    )
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '生成邀请码失败')
  } finally {
    inviteLoading.value = false
  }
}

function remainingText(seconds: number) {
  const m = Math.floor(seconds / 60).toString().padStart(2, '0')
  const s = (seconds % 60).toString().padStart(2, '0')
  return `${m}:${s}`
}

function toTime(value: string | number | undefined) {
  if (value === undefined || value === null || value === '') return '—'
  return formatDateTime(typeof value === 'number' ? new Date(value).toISOString() : value)
}

onMounted(async () => {
  await load()
  timer = window.setInterval(() => {
    if (!document.hidden) {
      nowMs.value = Date.now()
      void network.refreshInboxCount()
    }
  }, 30000)
})
onUnmounted(() => {
  if (timer) window.clearInterval(timer)
})
</script>

<template>
  <div class="network-page">
    <div class="page-head">
      <div>
        <h2>网络与设备</h2>
        <p>查看本机节点、已信任设备与账号目录；管理员可生成一次性邀请码。每台设备保留本地数据，网络协作需双方在线。</p>
      </div>
      <div class="page-actions">
        <el-button :icon="Refresh" :loading="loading" @click="load()">刷新状态</el-button>
        <el-button v-if="canReadNodes" type="primary" plain :loading="syncing" @click="syncNow">同步目录</el-button>
      </div>
    </div>

    <div v-if="!network.enabled" class="panel network-off">
      <el-icon :size="32"><Connection /></el-icon>
      <h3>当前以单机模式运行</h3>
      <p>启用局域网模式后，这里会显示本机节点、设备信任关系与邀请入口。现有商品、店铺和人员功能不受影响。</p>
      <el-button type="primary" @click="router.push('/dashboard')">回到工作概览</el-button>
    </div>

    <template v-else>
      <section class="network-hero">
        <div class="hero-top">
          <div class="hero-brand">
            <span class="hero-icon"><el-icon :size="22"><Connection /></el-icon></span>
            <div>
              <span class="hero-kicker">PW-LAN · 局域网协作节点</span>
              <h3>{{ status?.networkName || '未命名网络' }}</h3>
            </div>
          </div>
          <span class="hero-state" :class="{ offline: !status?.agentAvailable }">
            <i></i>{{ status?.agentAvailable ? '认证助手运行中' : '认证助手离线' }}
          </span>
        </div>
        <div class="hero-grid">
          <div class="hero-stat">
            <span>本机设备</span>
            <strong>{{ status?.nodeName || '—' }}</strong>
            <small>节点码 <code>{{ status?.nodeCode || '—' }}</code></small>
          </div>
          <div class="hero-stat">
            <span>网络身份</span>
            <strong>{{ roleName }}</strong>
            <small>本机角色 · 证书双向认证</small>
          </div>
          <div class="hero-stat">
            <span>已信任设备</span>
            <strong>{{ status?.nodeCount ?? 0 }} <em>台</em></strong>
            <small>{{ status?.accountCount ?? 0 }} 个网络账号</small>
          </div>
          <div class="hero-stat">
            <span>本机发布地址</span>
            <strong class="addr">{{ status?.advertiseUrl || '—' }}</strong>
            <small>协议版本 {{ status?.protocolVersion || '—' }}</small>
          </div>
        </div>
        <div class="hero-foot">
          <span>账号统一使用 <code>用户名@节点码</code> 登录，由归属设备核验密码。</span>
          <el-button class="hero-link" text @click="router.push('/inbox')">打开收到的共享信息 →</el-button>
        </div>
      </section>

      <div class="network-columns">
        <div class="col-main">
          <section v-if="isAdmin" class="panel invite-panel">
            <div class="panel-title">
              <div>
                <h3><span class="step-dot">1</span>邀请新设备加入</h3>
                <p>邀请码一次性有效，仅用于当前网络的设备认证。生成后可复制发给另一台设备的管理员。</p>
              </div>
              <el-button type="primary" :disabled="!status?.agentAvailable" :loading="inviteLoading" @click="createInvite">
                {{ invite ? '重新生成邀请码' : '生成一次性邀请码' }}
              </el-button>
            </div>
            <div v-if="invite" class="invite-box" :class="{ expired: inviteExpired }">
              <div class="invite-code">{{ invite.code }}</div>
              <div class="invite-meta">
                <div>
                  <strong v-if="!inviteExpired">剩余有效期 {{ remainingText(inviteRemaining) }}</strong>
                  <strong v-else>邀请码已过期，请重新生成</strong>
                  <span>有效期 {{ invite.ttlSeconds }} 秒 · 仅可使用一次</span>
                </div>
                <el-button :disabled="inviteExpired" plain @click="copyText(invite.code)">复制邀请码</el-button>
              </div>
            </div>
            <div v-else class="invite-empty">
              还没有待使用的邀请码。新设备打开本系统的「首次设置 / 加入网络」，粘贴邀请码并确认设备名称即可入网。
            </div>
          </section>

          <section v-if="network.initialized" class="panel discovery-panel">
            <div class="panel-title">
              <div>
                <h3><span class="step-dot">2</span>局域网自动发现</h3>
                <p>通过局域网 UDP 广播寻找运行本系统的其他设备。发现只交换节点名称、节点码、网络指纹、公开地址与证书指纹等最小公开信息，不会自动建立信任或同步数据。</p>
              </div>
              <div class="discovery-actions">
                <el-switch
                  :model-value="discovery?.enabled ?? false"
                  :disabled="!isAdmin || discoveryBusy || discovery?.supported === false || !status?.agentAvailable"
                  active-text="发现已开启"
                  inactive-text="发现已关闭"
                  @change="toggleDiscovery"
                />
                <el-button
                  size="small"
                  :disabled="!isAdmin || discoveryBusy || discovery?.enabled !== true || !status?.agentAvailable"
                  :loading="discoveryBusy"
                  @click="scanDiscovery"
                >立即扫描</el-button>
              </div>
            </div>
            <div v-if="discovery?.supported === false" class="empty-line">当前认证助手版本不支持局域网发现，请升级认证助手，或继续使用上面的邀请码方式入网。</div>
            <template v-else>
              <div class="discovery-meta">
                <span>UDP 端口 <code>{{ discovery?.port ?? '—' }}</code></span>
                <span>{{ discovery?.running ? '正在监听与广播' : '未开启（先打开左侧开关）' }}</span>
                <span v-if="discovery">设备记录 {{ discovery.ttlSeconds }} 秒后过期 · 每 {{ discovery.scanIntervalSeconds }} 秒广播一次</span>
              </div>
              <el-table v-if="discoverablePeers.length" :data="discoverablePeers" class="network-table">
                <el-table-column label="设备名称" min-width="170">
                  <template #default="{ row }">
                    <div class="device-cell">
                      <span class="device-icon"><el-icon><Monitor /></el-icon></span>
                      <div>
                        <strong>{{ row.nodeName || '未命名设备' }} <el-tag size="small" :type="row.role === 'ROOT' ? 'primary' : 'info'" effect="plain">{{ row.role === 'ROOT' ? '根节点' : '成员节点' }}</el-tag></strong>
                        <small>节点码 {{ row.nodeCode }} · {{ row.networkName || '未命名网络' }}</small>
                      </div>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="发现地址" min-width="150">
                  <template #default="{ row }"><code class="mono-small">{{ row.address }}:{{ row.port }}</code><br><code class="mono-small">{{ row.advertiseUrl }}</code></template>
                </el-table-column>
                <el-table-column label="最近发现" width="150">
                  <template #default="{ row }"><span class="mono-small">{{ toTime(row.lastSeen) }}</span></template>
                </el-table-column>
                <el-table-column label="状态与操作" width="150">
                  <template #default="{ row }">
                    <div class="peer-actions">
                      <el-tag size="small" :type="peerStatusTone(row.status)" effect="light">{{ peerStatusLabel(row.status) }}</el-tag>
                      <el-button
                        v-if="isAdmin && row.status !== 'ASSOCIATED'"
                        size="small"
                        type="primary"
                        plain
                        :disabled="discoveryBusy"
                        @click="associatePeer(row)"
                      >关联设备</el-button>
                    </div>
                  </template>
                </el-table-column>
              </el-table>
              <div v-else class="empty-line">还没有发现其他设备。开启发现后，请确认对方也开启发现且与本机在同一网段；Windows 防火墙可能需要放行认证助手的 UDP 端口。</div>
              <div v-if="associations.length" class="assoc-list">
                <strong>本机已关联设备</strong>
                <div v-for="item in associations" :key="item.nodeId" class="assoc-row">
                  <span>{{ item.nodeName }} <code>{{ item.nodeCode }}</code></span>
                  <code class="mono-small">{{ item.advertiseUrl }}</code>
                  <small>关联于 {{ toTime(item.associatedAt) }}</small>
                </div>
              </div>
            </template>
          </section>

          <section v-if="canReadNodes" class="panel">
            <div class="panel-title">
              <div>
                <h3><span class="step-dot">3</span>已信任设备</h3>
                <p>设备通过双向 TLS 证书相互认证。每台设备都有独立节点码，本机标记为当前设备。</p>
              </div>
              <el-tag round effect="plain">{{ nodes.length }} 台设备</el-tag>
            </div>
            <el-table :data="nodes" class="network-table">
              <el-table-column label="设备名称" min-width="190">
                <template #default="{ row }">
                  <div class="device-cell">
                    <span class="device-icon"><el-icon><Monitor /></el-icon></span>
                    <div>
                      <strong>{{ row.nodeName }} <el-tag v-if="row.local" size="small" type="primary" effect="plain">本机</el-tag></strong>
                      <small>节点码 {{ row.nodeCode }}</small>
                    </div>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="网络角色" width="100">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.role === 'ROOT' ? 'primary' : 'info'" effect="plain">{{ row.role === 'ROOT' ? '根节点' : '成员节点' }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="发布地址" min-width="170">
                <template #default="{ row }"><code class="mono-small">{{ row.advertiseUrl || '—' }}</code></template>
              </el-table-column>
              <el-table-column label="证书指纹" min-width="170">
                <template #default="{ row }"><span class="fingerprint" :title="row.certificateFingerprint">{{ row.certificateFingerprint || '—' }}</span></template>
              </el-table-column>
            </el-table>
          </section>

          <section v-if="canReadOutgoing" class="panel">
            <div class="panel-title">
              <div>
                <h3><span class="step-dot">4</span>共享信息与最近发件</h3>
                <p>可将商品、店铺资料或成员名片显式发送给已信任设备。送达后仅进入对方隔离收件箱，对方确认导入后才会写入其本地数据。</p>
              </div>
              <el-button text @click="router.push('/products')">前往商品仓库发送 →</el-button>
            </div>
            <div class="share-actions">
              <el-button type="primary" plain size="small" :disabled="!canShareShops" @click="openShare('SHOP')">发送店铺资料</el-button>
              <el-button type="primary" plain size="small" :disabled="!canShareMembers" @click="openShare('MEMBER')">共享成员名片</el-button>
              <span class="share-hint">店铺不含平台令牌/凭据；成员仅发送只读名片，不创建账号、不授予角色。</span>
            </div>
            <div v-if="outgoing.length === 0" class="empty-line">还没有发件记录。商品在「商品仓库」点击「发送到设备」；店铺与成员名片可使用上方按钮发送。</div>
            <div v-else class="outbox-list">
              <div v-for="item in outgoing" :key="item.transferId" class="outbox-row">
                <div class="outbox-main">
                  <div class="outbox-title">
                    <el-tag size="small" :type="outgoingTone(item.status)" effect="light">{{ outgoingLabel(item.status) }}</el-tag>
                    <el-tag size="small" type="info" effect="plain">{{ kindLabel(item.packageKind) }}</el-tag>
                    <strong>{{ item.productTitles?.slice(0, 2).join('、') || item.productCount + ' 项' }}<span v-if="item.productCount > 2"> 等 {{ item.productCount }} 件</span></strong>
                  </div>
                  <span class="outbox-meta">发往 {{ item.targetNodeName }}（{{ item.targetNodeCode }}） · {{ item.actorHandle }} · {{ toTime(item.updatedAt || item.createdAt) }}</span>
                  <span v-if="item.note" class="outbox-note">留言：{{ item.note }}</span>
                  <span v-if="item.lastError" class="outbox-error">{{ item.lastError }}</span>
                </div>
                <code class="outbox-id" :title="item.transferId">{{ item.transferId.slice(-8) }}</code>
              </div>
            </div>
          </section>
        </div>

        <div class="col-side">
          <section class="panel">
            <div class="panel-title compact">
              <div>
                <h3><el-icon class="title-icon"><UserFilled /></el-icon>已同步账号目录</h3>
                <p>目录只同步公开身份信息，不包含密码散列或登录凭据。</p>
              </div>
            </div>
            <div v-if="directory.length === 0" class="empty-line">目录为空，请点击「同步目录」。</div>
            <div v-else class="directory-list">
              <div v-for="item in directory" :key="item.handle" class="directory-row">
                <span class="dir-avatar">{{ item.displayName.slice(0, 1) }}</span>
                <div class="dir-main">
                  <strong>{{ item.displayName }} <el-tag size="small" effect="plain">{{ roleText([item.role]) }}</el-tag></strong>
                  <span class="dir-handle">{{ item.handle }}</span>
                  <small>归属 {{ item.homeNodeName || '—' }}（{{ item.homeNodeCode }}）</small>
                </div>
                <el-tag size="small" :type="item.status === 'ACTIVE' ? 'success' : 'info'" effect="light">{{ directoryStatusLabel(item.status) }}</el-tag>
              </div>
            </div>
          </section>

          <section v-if="isAdmin" class="panel audit-panel">
            <div class="panel-title compact">
              <div>
                <h3><el-icon class="title-icon"><Document /></el-icon>网络操作审计</h3>
                <p>仅记录网络身份和投递动作，不保存密码与素材内容。</p>
              </div>
            </div>
            <div v-if="auditRows.length === 0" class="empty-line">暂无审计记录。</div>
            <div v-else class="audit-list">
              <div v-for="row in auditRows.slice(0, 8)" :key="row.id" class="audit-row">
                <div class="audit-main">
                  <strong>{{ auditActionLabel(row.action) }}</strong>
                  <span>{{ row.actorHandle || '系统' }} → {{ row.target || '—' }}</span>
                  <small v-if="row.detail">{{ row.detail }}</small>
                </div>
                <time>{{ toTime(row.occurredAt) }}</time>
              </div>
            </div>
          </section>

          <section class="tips-card">
            <el-icon><Tickets /></el-icon>
            <div>
              <strong>使用提示</strong>
              <p>不同设备需在浏览器地址栏使用同一局域网访问；跨节点登录时，账号归属设备必须在线。归属设备离线时本机已登录用户与本地数据仍可使用。</p>
              <p>自动发现依赖局域网 UDP 广播，不会跨网段工作；多网卡、VPN 或 Windows 防火墙拦截时可能发现不到设备，此时请放行认证助手端口，或改用邀请码/手动地址继续协作。</p>
            </div>
          </section>
        </div>
      </div>
    </template>
    <SendShareDialog v-model="shareOpen" :kind="shareKind" @sent="load(true)" />
  </div>
</template>

<style scoped>
.network-page { padding-bottom: 8px; }
.network-off { display: flex; flex-direction: column; align-items: center; gap: 10px; padding: 50px 24px; text-align: center; color: #64748b; }
.network-off h3 { margin: 0; color: #1e293b; font-size: 18px; }
.network-off p { max-width: 480px; margin: 0 0 8px; line-height: 1.8; font-size: 13px; }

.network-hero {
  padding: 24px 28px 18px; color: #fff; border-radius: 22px; margin-bottom: 18px;
  background:
    radial-gradient(460px 240px at 104% -8%, rgba(103, 232, 249, 0.24), transparent 70%),
    radial-gradient(420px 260px at -8% 110%, rgba(129, 140, 248, 0.4), transparent 72%),
    linear-gradient(135deg, #17153f 0%, #272268 48%, #3b34a8 100%);
  box-shadow: 0 22px 44px -28px rgba(49, 46, 129, .78);
}
.hero-top { display: flex; align-items: flex-start; justify-content: space-between; gap: 14px; }
.hero-brand { display: flex; align-items: center; gap: 12px; }
.hero-icon { display: flex; align-items: center; justify-content: center; width: 42px; height: 42px; border-radius: 13px; background: rgba(255,255,255,.12); border: 1px solid rgba(255,255,255,.18); }
.hero-kicker { font-size: 11.5px; letter-spacing: .08em; color: #a5b4fc; }
.hero-brand h3 { margin: 4px 0 0; font-size: 22px; font-weight: 700; }
.hero-state { display: inline-flex; align-items: center; gap: 7px; padding: 6px 12px; border-radius: 999px; font-size: 11.5px; color: #d1fae5; background: rgba(16,185,129,.2); border: 1px solid rgba(110,231,183,.34); white-space: nowrap; }
.hero-state i { width: 6px; height: 6px; border-radius: 50%; background: #34d399; }
.hero-state.offline { color: #fecaca; background: rgba(239,68,68,.2); border-color: rgba(252,165,165,.3); }
.hero-state.offline i { background: #f87171; }
.hero-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin: 22px 0 18px; }
.hero-stat { display: flex; flex-direction: column; min-width: 0; padding: 12px 14px; background: rgba(255,255,255,.08); border: 1px solid rgba(255,255,255,.12); border-radius: 14px; }
.hero-stat span { font-size: 11.5px; color: #a5b4fc; }
.hero-stat strong { margin: 6px 0 4px; font-size: 18px; font-weight: 700; color: #fff; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.hero-stat strong em { font-style: normal; font-size: 12px; font-weight: 500; color: #c7d2fe; }
.hero-stat strong.addr { font-size: 12.5px; font-weight: 500; letter-spacing: -.01em; }
.hero-stat small { font-size: 11px; color: #c7d2fe; }
.hero-stat code { color: #fff; background: rgba(255,255,255,.15); padding: 1px 6px; border-radius: 5px; letter-spacing: .06em; }
.hero-foot { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding-top: 12px; border-top: 1px solid rgba(255,255,255,.14); font-size: 11.5px; color: #c7d2fe; }
.hero-foot code { padding: 1px 6px; border-radius: 5px; background: rgba(255,255,255,.14); color: #fff; }
.hero-link { color: #fff; font-weight: 600; }
.hero-link:hover { color: #c7d2fe; }

.network-columns { display: grid; grid-template-columns: minmax(0, 1.55fr) minmax(300px, .85fr); gap: 16px; align-items: start; }
.col-main, .col-side { display: flex; flex-direction: column; gap: 16px; min-width: 0; }
.panel { margin: 0 !important; }
.panel-title { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; margin-bottom: 14px; }
.panel-title.compact { margin-bottom: 12px; }
.panel-title h3 { display: flex; align-items: center; gap: 7px; margin: 0 0 5px; font-size: 15px; font-weight: 700; color: #1e293b; }
.panel-title p { margin: 0; font-size: 12px; line-height: 1.65; color: #64748b; }
.panel-title > .el-button { flex-shrink: 0; }
.step-dot { display: inline-flex; align-items: center; justify-content: center; width: 21px; height: 21px; border-radius: 7px; font-size: 11.5px; font-weight: 700; color: #4338ca; background: #eef2ff; }
.title-icon { color: #6366f1; }
.invite-panel { border-color: #e0e7ff !important; background: linear-gradient(180deg, #fbfcff, #fff); }
.invite-box { display: flex; align-items: center; gap: 18px; padding: 14px; background: #eef2ff; border: 1px solid #dfe5ff; border-radius: 13px; }
.invite-box.expired { opacity: .7; background: #f8fafc; border-color: #e2e8f0; }
.invite-code { flex: 1; min-width: 0; padding: 10px 12px; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 12px; line-height: 1.65; color: #3730a3; word-break: break-all; background: #fff; border: 1px solid #dbe2ff; border-radius: 9px; user-select: all; }
.invite-meta { display: flex; flex-direction: column; align-items: flex-end; gap: 8px; flex-shrink: 0; }
.invite-meta div { display: flex; flex-direction: column; align-items: flex-end; }
.invite-meta strong { font-size: 13px; color: #4338ca; white-space: nowrap; }
.invite-meta span { margin-top: 2px; font-size: 11px; color: #64748b; }
.invite-empty { padding: 13px 14px; font-size: 12px; line-height: 1.75; color: #64748b; background: #f8fafc; border: 1px dashed #dbe3ef; border-radius: 12px; }
.network-table { --el-table-bg-color: transparent; --el-table-tr-bg-color: transparent; width: 100%; }
.network-table :deep(th.el-table__cell) { background: #f8fafc !important; font-size: 12px; color: #64748b; }
.device-cell { display: flex; align-items: center; gap: 9px; min-width: 0; }
.device-icon { display: flex; align-items: center; justify-content: center; flex: 0 0 30px; width: 30px; height: 30px; border-radius: 9px; color: #4f46e5; background: #eef2ff; }
.device-cell div { display: flex; flex-direction: column; min-width: 0; }
.device-cell strong { font-size: 12.5px; color: #1e293b; white-space: nowrap; }
.device-cell small { margin-top: 2px; font-size: 11px; color: #64748b; }
.mono-small { font-size: 11px; color: #475569; word-break: break-all; }
.fingerprint { display: inline-block; max-width: 180px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 10.5px; color: #64748b; }
.discovery-actions { display: flex; align-items: center; gap: 10px; flex-shrink: 0; flex-wrap: wrap; justify-content: flex-end; }
.discovery-meta { display: flex; align-items: center; flex-wrap: wrap; gap: 6px 16px; margin-bottom: 10px; font-size: 11.5px; color: #64748b; }
.discovery-meta code { padding: 1px 5px; font-size: 11px; color: #4338ca; background: #eef2ff; border-radius: 4px; }
.peer-actions { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.assoc-list { margin-top: 12px; padding: 10px 12px; background: #f8fafc; border: 1px solid #e8eef6; border-radius: 12px; }
.assoc-list > strong { display: block; margin-bottom: 6px; font-size: 12px; color: #475569; }
.assoc-row { display: flex; align-items: center; flex-wrap: wrap; gap: 4px 12px; padding: 5px 0; font-size: 11.5px; color: #334155; border-top: 1px solid #eef2f7; }
.assoc-row:first-of-type { border-top: 0; }
.assoc-row code { padding: 1px 5px; font-size: 10.5px; color: #4338ca; background: #eef2ff; border-radius: 4px; }
.assoc-row small { color: #94a3b8; }
.share-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 10px; padding: 10px 12px; background: #f8fafc; border: 1px solid #e8eef6; border-radius: 12px; }
.share-hint { font-size: 11.5px; color: #64748b; }
.empty-line { padding: 12px 2px 4px; font-size: 12px; line-height: 1.7; color: #94a3b8; }
.outbox-list, .audit-list, .directory-list { display: flex; flex-direction: column; }
.outbox-row { display: flex; justify-content: space-between; gap: 12px; padding: 10px 0; border-top: 1px solid #f1f5f9; }
.outbox-row:first-child { border-top: 0; padding-top: 0; }
.outbox-main { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.outbox-title { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; }
.outbox-title strong { font-size: 12.5px; color: #1e293b; }
.outbox-meta { font-size: 11px; color: #64748b; }
.outbox-note { font-size: 11.5px; color: #475569; }
.outbox-error { font-size: 11.5px; color: #b91c1c; }
.outbox-id { flex-shrink: 0; align-self: center; padding: 3px 6px; font-size: 10.5px; color: #64748b; background: #f1f5f9; border-radius: 6px; }
.directory-row { display: flex; align-items: flex-start; gap: 9px; padding: 9px 0; border-top: 1px solid #f1f5f9; }
.directory-row:first-child { border-top: 0; padding-top: 0; }
.dir-avatar { display: flex; align-items: center; justify-content: center; flex: 0 0 30px; width: 30px; height: 30px; border-radius: 9px; font-size: 12px; font-weight: 700; color: #4338ca; background: #eef2ff; }
.dir-main { display: flex; flex-direction: column; flex: 1; min-width: 0; gap: 2px; }
.dir-main strong { display: flex; align-items: center; flex-wrap: wrap; gap: 5px; font-size: 12.5px; color: #1e293b; }
.dir-main .dir-handle { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 11px; color: #4338ca; word-break: break-all; }
.dir-main small { font-size: 11px; color: #94a3b8; }
.audit-row { display: flex; justify-content: space-between; gap: 12px; padding: 9px 0; border-top: 1px solid #f1f5f9; }
.audit-row:first-child { border-top: 0; padding-top: 0; }
.audit-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.audit-main strong { font-size: 12px; color: #334155; }
.audit-main span { font-size: 11px; color: #64748b; word-break: break-word; }
.audit-main small { font-size: 10.5px; color: #94a3b8; word-break: break-word; }
.audit-row time { flex-shrink: 0; font-size: 10.5px; color: #94a3b8; white-space: nowrap; }
.tips-card { display: flex; gap: 10px; padding: 14px 16px; color: #64748b; background: #f8fafc; border: 1px solid #e8eef6; border-radius: 16px; }
.tips-card > .el-icon { flex-shrink: 0; margin-top: 2px; color: #6366f1; font-size: 16px; }
.tips-card strong { display: block; margin-bottom: 3px; font-size: 12px; color: #475569; }
.tips-card p { margin: 0; font-size: 11.5px; line-height: 1.75; }
@media (max-width: 1100px) {
  .hero-grid { grid-template-columns: 1fr 1fr; }
  .network-columns { grid-template-columns: 1fr; }
  .col-side { display: grid; grid-template-columns: 1fr 1fr; align-items: start; }
  .col-side .panel { margin: 0 !important; }
  .tips-card { grid-column: 1 / -1; }
}
@media (max-width: 720px) {
  .hero-top { flex-direction: column; }
  .hero-grid { grid-template-columns: 1fr; }
  .hero-foot { align-items: flex-start; flex-direction: column; }
  .invite-box { flex-direction: column; align-items: stretch; }
  .invite-meta { align-items: flex-start; }
  .invite-meta div { align-items: flex-start; }
  .col-side { display: flex; }
}
</style>
