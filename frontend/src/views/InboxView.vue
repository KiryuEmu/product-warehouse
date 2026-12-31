<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Connection, Download, Refresh, Warning } from '@element-plus/icons-vue'
import { networkApi, type NetworkInboxItem, type PackageImportResult } from '@/api/network'
import { useAuthStore } from '@/stores/auth'
import { useNetworkStore } from '@/stores/network'
import { formatDateTime, roleText } from '@/utils/dict'

const network = useNetworkStore()
const auth = useAuthStore()
const router = useRouter()

type Kind = 'PRODUCT' | 'SHOP' | 'MEMBER' | 'UNKNOWN'
type Filter = 'ALL' | 'PRODUCT' | 'SHOP' | 'MEMBER'

const items = ref<NetworkInboxItem[]>([])
const loading = ref(false)
const actingId = ref('')
const lastImport = ref<PackageImportResult | null>(null)
const filter = ref<Filter>('ALL')
let timer: number | undefined

const canReadProduct = computed(() => auth.hasPerm('product:write'))
const canReadShop = computed(() => auth.hasPerm('shop:write'))
const canReadMember = computed(() => auth.hasPerm('user:read'))
/** Any of the three import permissions is enough to open the inbox; each card still checks its own kind. */
const canOperate = computed(
  () => network.initialized && (canReadProduct.value || canReadShop.value || canReadMember.value),
)

function kindOf(item: NetworkInboxItem): Kind {
  const kind = item.packageKind || 'UNKNOWN'
  return kind === 'PRODUCT' || kind === 'SHOP' || kind === 'MEMBER' ? kind : 'UNKNOWN'
}
function kindLabel(value: string): string {
  return ({ PRODUCT: '商品', SHOP: '店铺资料', MEMBER: '成员名片' } as Record<string, string>)[value] ?? '未知类型'
}
function kindTone(value: string): 'primary' | 'success' | 'warning' | 'info' {
  if (value === 'PRODUCT') return 'primary'
  if (value === 'SHOP') return 'success'
  if (value === 'MEMBER') return 'warning'
  return 'info'
}
function platformLabel(value: string): string {
  return ({ DOUYIN: '抖音', WECHAT: '微信小店', KUAISHOU: '快手' } as Record<string, string>)[value] ?? (value || '—')
}
function canImport(item: NetworkInboxItem): boolean {
  const kind = kindOf(item)
  if (kind === 'PRODUCT') return canReadProduct.value
  if (kind === 'SHOP') return canReadShop.value
  if (kind === 'MEMBER') return canReadMember.value
  return false
}
function importHint(item: NetworkInboxItem): string {
  const kind = kindOf(item)
  if (kind === 'PRODUCT') return '商品维护权限（product:write）'
  if (kind === 'SHOP') return '店铺维护权限（shop:write）'
  if (kind === 'MEMBER') return '成员查看权限（user:read）'
  return '当前版本不支持的类型'
}
function itemCount(item: NetworkInboxItem): number {
  const kind = kindOf(item)
  if (kind === 'PRODUCT') return item.productCount ?? item.products?.length ?? 0
  if (kind === 'SHOP') return item.shops?.length ?? 0
  if (kind === 'MEMBER') return item.members?.length ?? 0
  return 0
}
function itemUnit(item: NetworkInboxItem): string {
  const kind = kindOf(item)
  if (kind === 'SHOP') return '个店铺'
  if (kind === 'MEMBER') return '张名片'
  if (kind === 'PRODUCT') return '个商品'
  return '项'
}
function itemFootHint(item: NetworkInboxItem): string {
  const kind = kindOf(item)
  if (kind === 'PRODUCT') return '确认前不会写入你的商品仓库'
  if (kind === 'SHOP') return '确认前不会写入你的店铺列表'
  if (kind === 'MEMBER') return '确认前不会保存任何成员信息'
  return '未知类型无法导入，只能拒绝并清除'
}
function itemImportTip(item: NetworkInboxItem): string {
  const kind = kindOf(item)
  if (kind === 'PRODUCT') {
    return '导入会保留商品字段、SKU、平台规格与借由本系统发送的媒体副本，并将副本状态设为「草稿」、标记为上级设备来源。公开网络图片不会绕过本机上传校验。'
  }
  if (kind === 'SHOP') {
    return '店铺资料只包含名称、平台、平台店铺 ID、营业状态、备注、归属人显示名与组织名等前台元数据；不包含平台令牌、Cookie 或任何接入凭据。导入后新建为本机店铺资料，重复条目会自动跳过，不会自动绑定或登录任何平台账号。'
  }
  if (kind === 'MEMBER') {
    return '成员名片只包含姓名、账号名、角色名称、归属节点、组织、上级账号名与状态等只读参考信息；不包含密码散列、重置凭据、私钥、JWT 或任何登录凭据。保存后不会创建本地账号、不会自动授予角色或权限，也不会改变任何人的登录方式。'
  }
  return '该收件包的类型未被当前版本识别，无法导入。'
}

const totalProducts = computed(() =>
  items.value.filter((item) => kindOf(item) === 'PRODUCT').reduce((sum, item) => sum + (item.productCount ?? 0), 0),
)
const totalShops = computed(() =>
  items.value.filter((item) => kindOf(item) === 'SHOP').reduce((sum, item) => sum + (item.shops?.length ?? 0), 0),
)
const totalMembers = computed(() =>
  items.value.filter((item) => kindOf(item) === 'MEMBER').reduce((sum, item) => sum + (item.members?.length ?? 0), 0),
)
const totalBytes = computed(() => items.value.reduce((sum, item) => sum + item.totalBytes, 0))
const counts = computed(() => ({
  ALL: items.value.length,
  PRODUCT: items.value.filter((item) => kindOf(item) === 'PRODUCT').length,
  SHOP: items.value.filter((item) => kindOf(item) === 'SHOP').length,
  MEMBER: items.value.filter((item) => kindOf(item) === 'MEMBER').length,
}))
const filteredItems = computed(() => {
  if (filter.value === 'ALL') return items.value
  return items.value.filter((item) => {
    const kind = kindOf(item)
    // Unknown packages stay visible only under "全部" so they can be rejected but never imported.
    return kind === filter.value
  })
})

function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`
}

function formatMillis(value: number): string {
  return value > 0 ? formatDateTime(new Date(value).toISOString()) : '—'
}

async function load(forceStatus = false, silent = false) {
  if (!silent) loading.value = true
  try {
    if (forceStatus || !network.loaded) await network.loadStatus(true)
    if (canOperate.value) {
      items.value = await networkApi.inbox()
      network.setInboxCount(items.value.length)
    } else {
      items.value = []
      network.setInboxCount(0)
    }
  } catch (error) {
    if (!silent) ElMessage.error(error instanceof Error ? error.message : '读取收件箱失败')
  } finally {
    if (!silent) loading.value = false
  }
}

function importConfirmText(item: NetworkInboxItem): { message: string; confirm: string } {
  const kind = kindOf(item)
  if (kind === 'SHOP') {
    return {
      message: `将把「${item.senderNodeName}」发来的 ${item.shops.length} 个店铺资料新建为本机店铺资料。只导入名称、平台、平台店铺 ID、状态、备注与归属显示信息，不包含任何平台令牌、Cookie 或接入凭据；已导入过的条目会自动跳过。确定导入吗？`,
      confirm: '确认导入店铺资料',
    }
  }
  if (kind === 'MEMBER') {
    return {
      message: `将把「${item.senderNodeName}」发来的 ${item.members.length} 张成员名片保存为本机只读参考信息。不会创建登录账号、不会授予角色或权限，也不包含密码或任何凭据；已保存过的名片会自动跳过。确定导入吗？`,
      confirm: '确认保存成员名片',
    }
  }
  return {
    message: `将把「${item.senderNodeName}」发来的 ${item.productCount} 个商品新建为本机草稿副本，图片、视频与 SKU 一并导入。重复商品会自动跳过，不会覆盖现有商品或自动上架。确定导入吗？`,
    confirm: '确认导入为草稿',
  }
}

async function importPackage(item: NetworkInboxItem) {
  if (actingId.value) return
  if (!canImport(item)) {
    ElMessage.warning(`当前账号没有${importHint(item)}，无法导入该收件包`)
    return
  }
  const confirm = importConfirmText(item)
  try {
    await ElMessageBox.confirm(confirm.message, '确认导入收件包', {
      type: 'info',
      confirmButtonText: confirm.confirm,
      cancelButtonText: '再看看',
    })
  } catch {
    return
  }
  actingId.value = item.transferId
  try {
    const result = await networkApi.importPackage(item.transferId)
    lastImport.value = result
    const n = result.importedRefs?.length ?? 0
    const skipped = result.skipped?.length ? `，跳过 ${result.skipped.length} 项` : ''
    if (result.packageKind === 'SHOP') ElMessage.success(`已导入 ${n} 个店铺资料${skipped}`)
    else if (result.packageKind === 'MEMBER') ElMessage.success(`已保存 ${n} 张成员名片${skipped}`)
    else ElMessage.success(`已导入 ${n} 个商品为草稿${skipped}`)
    await load(false, true)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导入失败，请检查内容、权限或磁盘空间')
  } finally {
    actingId.value = ''
  }
}

async function rejectPackage(item: NetworkInboxItem) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(
      `将拒绝并清除「${item.senderNodeName}」发来的收件包（${kindLabel(item.packageKind)}，共 ${itemCount(item)} ${itemUnit(item)}），包内内容不会写入本机。该操作不可撤销，确定拒绝吗？`,
      '拒绝收件包',
      { type: 'warning', confirmButtonText: '拒绝并清除', cancelButtonText: '保留' },
    )
  } catch {
    return
  }
  actingId.value = item.transferId
  try {
    await networkApi.rejectPackage(item.transferId)
    ElMessage.success('已拒绝并清除该收件包')
    await load(false, true)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '拒绝失败')
  } finally {
    actingId.value = ''
  }
}

function lastImportTitle(result: PackageImportResult): string {
  const n = result.importedRefs?.length ?? 0
  if (result.packageKind === 'SHOP') return `已导入 ${n} 个店铺资料`
  if (result.packageKind === 'MEMBER') return `已保存 ${n} 张成员名片（只读参考）`
  return `已导入 ${n} 个商品为本地草稿`
}

function goAfterImport() {
  if (!lastImport.value) return
  if (lastImport.value.packageKind === 'SHOP') router.push('/shops')
  else if (lastImport.value.packageKind === 'PRODUCT') router.push('/products')
  else router.push('/users')
}

function afterImportLabel(result: PackageImportResult): string {
  if (result.packageKind === 'SHOP') return '去店铺列表查看 →'
  if (result.packageKind === 'MEMBER') return '去人员列表查看 →'
  return '去商品仓库查看草稿 →'
}

onMounted(async () => {
  await load(true)
  timer = window.setInterval(() => {
    if (!document.hidden && canOperate.value && !actingId.value) void load(false, true)
  }, 20000)
})
onUnmounted(() => {
  if (timer) window.clearInterval(timer)
})
</script>

<template>
  <div class="inbox-page">
    <div class="page-head">
      <div>
        <h2>收到的共享信息</h2>
        <p>来自同网络设备的商品、店铺资料与成员名片先进入隔离收件箱，确认后才写入本地数据；未确认前不会出现在任何业务列表。</p>
      </div>
      <div class="page-actions">
        <el-button :icon="Refresh" :loading="loading" @click="load(true)">刷新收件箱</el-button>
        <el-button type="primary" plain @click="router.push('/network')">网络与设备</el-button>
      </div>
    </div>

    <div v-if="network.loaded && !network.enabled" class="panel empty-state">
      <span class="empty-icon"><el-icon :size="28"><Connection /></el-icon></span>
      <h3>当前是单机模式</h3>
      <p>启用局域网模式并加入网络后，这里会接收其他设备发来的商品、店铺资料与成员名片。</p>
      <el-button type="primary" @click="router.push('/dashboard')">回到工作概览</el-button>
    </div>

    <div v-else-if="network.loaded && network.enabled && !network.initialized" class="panel empty-state">
      <span class="empty-icon"><el-icon :size="28"><Connection /></el-icon></span>
      <h3>本机尚未加入网络</h3>
      <p>完成首次设置后即可接收网络内其他设备发来的共享信息。</p>
      <el-button type="primary" @click="router.push('/setup')">前往首次设置</el-button>
    </div>

    <div v-else-if="network.loaded && !canOperate" class="panel empty-state">
      <span class="empty-icon"><el-icon :size="28"><Warning /></el-icon></span>
      <h3>当前账号没有收件箱操作权限</h3>
      <p>导入或拒绝收件包需要商品维护（product:write）、店铺维护（shop:write）或成员查看（user:read）权限之一；不同收件包类型仍按各自权限校验。</p>
    </div>

    <template v-else>
      <div v-if="lastImport" class="import-result">
        <div class="import-result-head">
          <strong>{{ lastImportTitle(lastImport) }}</strong>
          <el-button text @click="lastImport = null">收起</el-button>
        </div>
        <p v-if="lastImport.importedTitles?.length">{{ lastImport.packageKind === 'PRODUCT' ? '商品' : lastImport.packageKind === 'SHOP' ? '店铺' : '成员' }}：{{ lastImport.importedTitles.join('、') }}</p>
        <p v-if="lastImport.skipped?.length" class="import-skipped">跳过：{{ lastImport.skipped.join('；') }}</p>
        <p v-if="lastImport.packageKind === 'MEMBER'" class="import-note">成员名片仅为只读参考信息，未创建账号，也未授予角色或权限。</p>
        <el-button type="primary" plain size="small" @click="goAfterImport">{{ afterImportLabel(lastImport) }}</el-button>
      </div>

      <div v-if="items.length" class="inbox-summary">
        <div class="summary-main">
          <span class="summary-icon"><el-icon :size="20"><Download /></el-icon></span>
          <div>
            <strong>待确认 {{ items.length }} 个收件包</strong>
            <span>共 {{ totalProducts }} 个商品 · {{ totalShops }} 个店铺 · {{ totalMembers }} 张名片 · {{ formatBytes(totalBytes) }} 媒体数据</span>
          </div>
        </div>
        <span class="summary-note">每 20 秒自动检查新到共享信息；也可以手动刷新</span>
      </div>

      <div v-if="items.length" class="filter-tabs">
        <el-radio-group v-model="filter" size="small">
          <el-radio-button value="ALL">全部（{{ counts.ALL }}）</el-radio-button>
          <el-radio-button value="PRODUCT">商品（{{ counts.PRODUCT }}）</el-radio-button>
          <el-radio-button value="SHOP">店铺资料（{{ counts.SHOP }}）</el-radio-button>
          <el-radio-button value="MEMBER">成员名片（{{ counts.MEMBER }}）</el-radio-button>
        </el-radio-group>
        <span class="filter-note">未知类型收件包只在「全部」中显示，且无法导入。</span>
      </div>

      <div v-if="loading && items.length === 0" class="panel empty-state">
        <span class="empty-icon loading"><el-icon :size="26"><Refresh /></el-icon></span>
        <h3>正在读取收件箱…</h3>
      </div>

      <div v-else-if="items.length === 0" class="panel empty-state">
        <span class="empty-icon"><el-icon :size="28"><Download /></el-icon></span>
        <h3>还没有待确认的收件包</h3>
        <p>当其他设备发送商品、店铺资料或成员名片并把本机作为目标后，会出现在这里。</p>
        <el-button type="primary" plain @click="router.push('/network')">去网络与设备发送</el-button>
      </div>

      <div v-else-if="filteredItems.length === 0" class="panel empty-state">
        <span class="empty-icon"><el-icon :size="28"><Download /></el-icon></span>
        <h3>当前分类下没有收件包</h3>
        <p>切换上方分类查看其他类型，或等待其他设备发送。</p>
      </div>

      <div v-else class="inbox-list">
        <article v-for="item in filteredItems" :key="item.transferId" class="panel inbox-card">
          <div class="card-head">
            <div class="sender">
              <span class="sender-avatar">{{ (item.senderNodeName || '设').slice(0, 1) }}</span>
              <div>
                <strong>{{ item.senderNodeName || '未知设备' }} <span class="node-code">{{ item.senderNodeCode }}</span></strong>
                <span class="sender-line">发送账号 <b>{{ item.senderHandle || '—' }}</b> · 接收时间 {{ formatMillis(item.receivedAt) }}</span>
              </div>
            </div>
            <div class="card-facts">
              <el-tag :type="kindTone(kindOf(item))" effect="plain" round size="small">{{ kindLabel(item.packageKind) }}</el-tag>
              <span><b>{{ itemCount(item) }}</b> {{ itemUnit(item) }}</span>
              <span v-if="item.totalBytes > 0"><b>{{ formatBytes(item.totalBytes) }}</b></span>
              <el-tag type="warning" effect="light" round size="small">待确认</el-tag>
            </div>
          </div>
          <div class="card-body">
            <div class="note-line" v-if="item.note"><span>留言</span>{{ item.note }}</div>
            <div class="hash-line">清单摘要 <code :title="item.manifestHash">{{ item.manifestHash }}</code></div>

            <div v-if="kindOf(item) === 'PRODUCT'" class="preview-grid">
              <div v-for="product in item.products" :key="product.productUid" class="preview-row">
                <div class="preview-main">
                  <strong>{{ product.title }}</strong>
                  <span class="preview-no">{{ product.productNo }} <template v-if="product.listingTitle && product.listingTitle !== product.title">· 上架名称：{{ product.listingTitle }}</template></span>
                  <span class="preview-meta">
                    {{ product.categoryName || '未分类' }} · {{ product.brand || '无品牌' }} · {{ product.skuCount }} 个 SKU · {{ product.mediaCount }} 个媒体文件
                  </span>
                </div>
                <el-tag size="small" effect="plain" type="info">导入后为草稿</el-tag>
              </div>
            </div>

            <div v-else-if="kindOf(item) === 'SHOP'" class="preview-grid">
              <div v-for="shop in item.shops" :key="shop.shopKey" class="preview-row">
                <div class="preview-main">
                  <strong>{{ shop.name }}</strong>
                  <span class="preview-no">平台：{{ platformLabel(shop.platform) }} · 平台店铺 ID：{{ shop.platformShopId || '未绑定' }}</span>
                  <span class="preview-meta">状态：{{ shop.status || '—' }} · 归属：{{ shop.ownerDisplayName || '—' }} · 组织：{{ shop.orgName || '—' }}</span>
                  <span v-if="shop.remark" class="preview-meta">备注：{{ shop.remark }}</span>
                </div>
                <el-tag size="small" effect="plain" type="success">仅店铺资料</el-tag>
              </div>
            </div>

            <div v-else-if="kindOf(item) === 'MEMBER'" class="preview-grid">
              <div v-for="member in item.members" :key="member.memberKey" class="preview-row">
                <div class="preview-main">
                  <strong>{{ member.displayName }} <code class="member-handle">{{ member.handle }}</code></strong>
                  <span class="preview-no">角色名称：{{ roleText(member.role ? [member.role] : []) }} · 归属：{{ member.homeNodeName || '—' }}（{{ member.homeNodeCode || '—' }}）</span>
                  <span class="preview-meta">组织：{{ member.orgName || '—' }} · 上级账号：{{ member.parentHandle || '—' }} · 状态：{{ member.status || '—' }}</span>
                </div>
                <el-tag size="small" effect="plain" type="warning">只读名片</el-tag>
              </div>
            </div>

            <div v-else class="unknown-box">
              <el-icon><Warning /></el-icon>该收件包类型「{{ item.packageKind || '未知' }}」未被当前版本识别，无法导入；可以拒绝并清除。
            </div>

            <div v-if="item.warnings?.length" class="warnings">
              <strong><el-icon><Warning /></el-icon>发送方提示</strong>
              <ul><li v-for="(warning, index) in item.warnings" :key="index">{{ warning }}</li></ul>
            </div>
            <p class="import-tip">{{ itemImportTip(item) }}</p>
          </div>
          <div class="card-foot">
            <span class="foot-hint">{{ itemFootHint(item) }}<template v-if="kindOf(item) !== 'UNKNOWN' && !canImport(item)"> · 需要{{ importHint(item) }}</template></span>
            <div class="foot-actions">
              <el-button :loading="actingId === item.transferId" @click="rejectPackage(item)">拒绝并清除</el-button>
              <el-button
                v-if="kindOf(item) !== 'UNKNOWN'"
                type="primary"
                :loading="actingId === item.transferId"
                :disabled="!canImport(item)"
                :title="canImport(item) ? '' : `需要${importHint(item)}`"
                @click="importPackage(item)"
              >
                {{ kindOf(item) === 'MEMBER' ? `确认保存本包（${itemCount(item)} 张）` : `确认导入本包（${itemCount(item)} 件）` }}
              </el-button>
            </div>
          </div>
        </article>
      </div>
    </template>
  </div>
</template>

<style scoped>
.inbox-page { padding-bottom: 8px; }
.inbox-summary { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 13px 18px; margin-bottom: 14px; background: #eef2ff; border: 1px solid #dfe5ff; border-radius: 15px; }
.summary-main { display: flex; align-items: center; gap: 11px; }
.summary-icon { display: flex; align-items: center; justify-content: center; width: 36px; height: 36px; border-radius: 11px; color: #4338ca; background: #fff; border: 1px solid #e0e7ff; }
.summary-main div { display: flex; flex-direction: column; }
.summary-main strong { font-size: 13px; color: #312e81; }
.summary-main span { margin-top: 2px; font-size: 11.5px; color: #6366f1; }
.summary-note { font-size: 11.5px; color: #6d72b8; }
.filter-tabs { display: flex; align-items: center; flex-wrap: wrap; gap: 8px 14px; margin-bottom: 14px; }
.filter-note { font-size: 11.5px; color: #94a3b8; }
.import-result { padding: 13px 16px; margin-bottom: 14px; background: #ecfdf5; border: 1px solid #a7f3d0; border-radius: 14px; }
.import-result-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.import-result-head strong { font-size: 13px; color: #047857; }
.import-result p { margin: 6px 0 0; font-size: 12px; line-height: 1.65; color: #065f46; word-break: break-word; }
.import-result p.import-skipped { color: #92400e; }
.import-result p.import-note { color: #475569; }
.import-result .el-button { margin-top: 9px; }
.empty-state { display: flex; flex-direction: column; align-items: center; gap: 9px; padding: 52px 24px; text-align: center; color: #64748b; }
.empty-icon { display: flex; align-items: center; justify-content: center; width: 58px; height: 58px; border-radius: 18px; color: #6366f1; background: #eef2ff; }
.empty-icon.loading { animation: spin 1.5s linear infinite; }
.empty-state h3 { margin: 4px 0 0; font-size: 16px; color: #1e293b; }
.empty-state p { max-width: 480px; margin: 0 0 8px; font-size: 12.5px; line-height: 1.8; }
@keyframes spin { to { transform: rotate(360deg); } }
.inbox-list { display: flex; flex-direction: column; gap: 14px; }
.inbox-card { padding: 0 !important; overflow: hidden; }
.card-head { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 16px 20px; background: linear-gradient(90deg, #fbfcff, #fff); border-bottom: 1px solid #f1f5f9; }
.sender { display: flex; align-items: center; gap: 11px; min-width: 0; }
.sender-avatar { display: flex; align-items: center; justify-content: center; flex: 0 0 38px; width: 38px; height: 38px; border-radius: 12px; font-size: 14px; font-weight: 700; color: #4338ca; background: linear-gradient(135deg, #e0e7ff, #c7d2fe); }
.sender div { display: flex; flex-direction: column; min-width: 0; }
.sender strong { font-size: 14px; color: #1e293b; }
.node-code { margin-left: 4px; padding: 2px 6px; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 10.5px; font-weight: 600; color: #4338ca; background: #eef2ff; border-radius: 5px; }
.sender-line { margin-top: 3px; font-size: 11.5px; color: #64748b; word-break: break-word; }
.sender-line b { font-weight: 600; color: #475569; }
.card-facts { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; flex-shrink: 0; font-size: 11.5px; color: #64748b; }
.card-facts b { color: #334155; font-weight: 600; }
.card-body { padding: 15px 20px 12px; }
.note-line { padding: 9px 12px; margin-bottom: 9px; font-size: 12.5px; line-height: 1.7; color: #334155; background: #fffbeb; border: 1px solid #fef3c7; border-radius: 10px; white-space: pre-wrap; word-break: break-word; }
.note-line span { display: inline-block; margin-right: 8px; padding: 1px 6px; font-size: 10.5px; font-weight: 600; color: #b45309; background: #fff; border-radius: 4px; }
.hash-line { margin-bottom: 11px; font-size: 10.5px; color: #94a3b8; }
.hash-line code { margin-left: 5px; padding: 1px 5px; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; color: #64748b; background: #f8fafc; border-radius: 4px; }
.preview-grid { overflow: hidden; border: 1px solid #eef2f7; border-radius: 11px; }
.preview-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 10px 12px; border-top: 1px solid #f1f5f9; }
.preview-row:first-child { border-top: 0; }
.preview-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.preview-main strong { font-size: 12.5px; color: #1e293b; word-break: break-word; }
.preview-no { font-size: 11px; color: #64748b; word-break: break-word; }
.preview-meta { font-size: 11.5px; color: #94a3b8; word-break: break-word; }
.member-handle { margin-left: 5px; padding: 1px 5px; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 10.5px; font-weight: 500; color: #4338ca; background: #eef2ff; border-radius: 4px; }
.unknown-box { display: flex; align-items: center; gap: 7px; padding: 12px; font-size: 12.5px; color: #92400e; background: #fffbeb; border: 1px dashed #fcd34d; border-radius: 11px; }
.warnings { margin-top: 10px; padding: 9px 12px; font-size: 11.5px; color: #92400e; background: #fffbeb; border: 1px solid #fde68a; border-radius: 10px; }
.warnings strong { display: flex; align-items: center; gap: 5px; }
.warnings ul { margin: 4px 0 0; padding-left: 18px; line-height: 1.7; }
.import-tip { margin: 10px 0 0; font-size: 11px; line-height: 1.7; color: #94a3b8; }
.card-foot { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 12px 20px; background: #fbfcfe; border-top: 1px solid #f1f5f9; }
.foot-hint { font-size: 11.5px; color: #94a3b8; }
.foot-actions { display: flex; gap: 8px; flex-shrink: 0; }
@media (max-width: 760px) {
  .card-head, .card-foot { align-items: flex-start; flex-direction: column; }
  .card-facts { flex-wrap: wrap; }
  .inbox-summary { align-items: flex-start; flex-direction: column; }
  .foot-actions { width: 100%; }
}
</style>
