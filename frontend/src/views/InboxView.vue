<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Connection, Download, Refresh, Warning } from '@element-plus/icons-vue'
import { networkApi, type NetworkImportResult, type NetworkInboxItem } from '@/api/network'
import { useAuthStore } from '@/stores/auth'
import { useNetworkStore } from '@/stores/network'
import { formatDateTime } from '@/utils/dict'

const network = useNetworkStore()
const auth = useAuthStore()
const router = useRouter()

const items = ref<NetworkInboxItem[]>([])
const loading = ref(false)
const actingId = ref('')
const lastImport = ref<NetworkImportResult | null>(null)
let timer: number | undefined

const canOperate = computed(
  () => network.initialized && auth.hasPerm('product:write'),
)
const totalProducts = computed(() => items.value.reduce((sum, item) => sum + item.productCount, 0))
const totalBytes = computed(() => items.value.reduce((sum, item) => sum + item.totalBytes, 0))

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

async function importPackage(item: NetworkInboxItem) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(
      `将把「${item.senderNodeName}」发来的 ${item.productCount} 个商品新建为本机草稿副本，图片、视频与 SKU 一并导入。重复商品会自动跳过，不会覆盖现有商品或自动上架。确定导入吗？`,
      '确认导入收件包',
      { type: 'info', confirmButtonText: '确认导入为草稿', cancelButtonText: '再看看' },
    )
  } catch {
    return
  }
  actingId.value = item.transferId
  try {
    const result = await networkApi.importPackage(item.transferId)
    lastImport.value = result
    ElMessage.success(`已导入 ${result.importedProductIds.length} 个商品为草稿${result.skipped.length ? `，跳过 ${result.skipped.length} 项` : ''}`)
    await load(false, true)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导入失败，请检查媒体文件或磁盘空间')
  } finally {
    actingId.value = ''
  }
}

async function rejectPackage(item: NetworkInboxItem) {
  if (actingId.value) return
  try {
    await ElMessageBox.confirm(
      `将拒绝并清除「${item.senderNodeName}」发来的收件包，包内 ${item.productCount} 个商品不会进入本机仓库。该操作不可撤销，确定拒绝吗？`,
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
        <h2>收到的商品</h2>
        <p>来自同网络设备的商品先进入隔离收件箱，确认后才在本地新建为草稿副本；未确认前不会出现在商品仓库。</p>
      </div>
      <div class="page-actions">
        <el-button :icon="Refresh" :loading="loading" @click="load(true)">刷新收件箱</el-button>
        <el-button type="primary" plain @click="router.push('/network')">网络与设备</el-button>
      </div>
    </div>

    <div v-if="network.loaded && !network.enabled" class="panel empty-state">
      <span class="empty-icon"><el-icon :size="28"><Connection /></el-icon></span>
      <h3>当前是单机模式</h3>
      <p>启用局域网模式并加入网络后，这里会接收其他设备发来的商品。</p>
      <el-button type="primary" @click="router.push('/dashboard')">回到工作概览</el-button>
    </div>

    <div v-else-if="network.loaded && network.enabled && !network.initialized" class="panel empty-state">
      <span class="empty-icon"><el-icon :size="28"><Connection /></el-icon></span>
      <h3>本机尚未加入网络</h3>
      <p>完成首次设置后即可接收网络内其他设备发来的商品。</p>
      <el-button type="primary" @click="router.push('/setup')">前往首次设置</el-button>
    </div>

    <div v-else-if="network.loaded && !auth.hasPerm('product:write')" class="panel empty-state">
      <span class="empty-icon"><el-icon :size="28"><Warning /></el-icon></span>
      <h3>当前账号没有入库操作权限</h3>
      <p>收件包导入与拒绝需要商品维护权限。</p>
    </div>

    <template v-else>
      <div v-if="lastImport" class="import-result">
        <div class="import-result-head">
          <strong>已导入 {{ lastImport.importedProductIds.length }} 个商品为本地草稿</strong>
          <el-button text @click="lastImport = null">收起</el-button>
        </div>
        <p v-if="lastImport.importedTitles.length">商品：{{ lastImport.importedTitles.join('、') }}</p>
        <p v-if="lastImport.skipped.length" class="import-skipped">跳过：{{ lastImport.skipped.join('；') }}</p>
        <el-button type="primary" plain size="small" @click="router.push('/products')">去商品仓库查看草稿 →</el-button>
      </div>

      <div v-if="items.length" class="inbox-summary">
        <div class="summary-main">
          <span class="summary-icon"><el-icon :size="20"><Download /></el-icon></span>
          <div><strong>待确认 {{ items.length }} 个收件包</strong><span>共 {{ totalProducts }} 个商品 · {{ formatBytes(totalBytes) }} 媒体数据</span></div>
        </div>
        <span class="summary-note">每 20 秒自动检查新到商品；也可以手动刷新</span>
      </div>

      <div v-if="loading && items.length === 0" class="panel empty-state">
        <span class="empty-icon loading"><el-icon :size="26"><Refresh /></el-icon></span>
        <h3>正在读取收件箱…</h3>
      </div>

      <div v-else-if="items.length === 0" class="panel empty-state">
        <span class="empty-icon"><el-icon :size="28"><Download /></el-icon></span>
        <h3>还没有待确认的商品</h3>
        <p>当其他设备在商品仓库选择「发送到设备」并把本机作为目标后，商品会出现在这里。</p>
        <el-button type="primary" plain @click="router.push('/products')">去商品仓库看看</el-button>
      </div>

      <div v-else class="inbox-list">
        <article v-for="item in items" :key="item.transferId" class="panel inbox-card">
          <div class="card-head">
            <div class="sender">
              <span class="sender-avatar">{{ (item.senderNodeName || '设').slice(0, 1) }}</span>
              <div>
                <strong>{{ item.senderNodeName || '未知设备' }} <span class="node-code">{{ item.senderNodeCode }}</span></strong>
                <span class="sender-line">发送账号 <b>{{ item.senderHandle || '—' }}</b> · 接收时间 {{ formatMillis(item.receivedAt) }}</span>
              </div>
            </div>
            <div class="card-facts">
              <span><b>{{ item.productCount }}</b> 个商品</span>
              <span><b>{{ formatBytes(item.totalBytes) }}</b></span>
              <el-tag type="warning" effect="light" round size="small">待确认</el-tag>
            </div>
          </div>
          <div class="card-body">
            <div class="note-line" v-if="item.note"><span>留言</span>{{ item.note }}</div>
            <div class="hash-line">清单摘要 <code :title="item.manifestHash">{{ item.manifestHash }}</code></div>
            <div class="preview-grid">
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
            <div v-if="item.warnings?.length" class="warnings">
              <strong><el-icon><Warning /></el-icon>发送方提示</strong>
              <ul><li v-for="(warning, index) in item.warnings" :key="index">{{ warning }}</li></ul>
            </div>
            <p class="import-tip">导入会保留商品字段、SKU、平台规格与借由本系统发送的媒体副本，并将副本状态设为「草稿」、标记为上级设备来源。公开网络图片不会绕过本机上传校验。</p>
          </div>
          <div class="card-foot">
            <span class="foot-hint">确认前不会写入你的商品仓库</span>
            <div class="foot-actions">
              <el-button :loading="actingId === item.transferId" @click="rejectPackage(item)">拒绝并清除</el-button>
              <el-button type="primary" :loading="actingId === item.transferId" @click="importPackage(item)">
                确认导入本包（{{ item.productCount }} 件）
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
.import-result { padding: 13px 16px; margin-bottom: 14px; background: #ecfdf5; border: 1px solid #a7f3d0; border-radius: 14px; }
.import-result-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.import-result-head strong { font-size: 13px; color: #047857; }
.import-result p { margin: 6px 0 0; font-size: 12px; line-height: 1.65; color: #065f46; word-break: break-word; }
.import-result p.import-skipped { color: #92400e; }
.import-result .el-button { margin-top: 9px; }
.empty-state { display: flex; flex-direction: column; align-items: center; gap: 9px; padding: 52px 24px; text-align: center; color: #64748b; }
.empty-icon { display: flex; align-items: center; justify-content: center; width: 58px; height: 58px; border-radius: 18px; color: #6366f1; background: #eef2ff; }
.empty-icon.loading { animation: spin 1.5s linear infinite; }
.empty-state h3 { margin: 4px 0 0; font-size: 16px; color: #1e293b; }
.empty-state p { max-width: 440px; margin: 0 0 8px; font-size: 12.5px; line-height: 1.8; }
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
.card-facts { display: flex; align-items: center; gap: 12px; flex-shrink: 0; font-size: 11.5px; color: #64748b; }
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
.preview-meta { font-size: 11.5px; color: #94a3b8; }
.warnings { margin-top: 10px; padding: 9px 12px; font-size: 11.5px; color: #92400e; background: #fffbeb; border: 1px solid #fde68a; border-radius: 10px; }
.warnings strong { display: flex; align-items: center; gap: 5px; }
.warnings ul { margin: 4px 0 0; padding-left: 18px; line-height: 1.7; }
.import-tip { margin: 10px 0 0; font-size: 11px; line-height: 1.7; color: #94a3b8; }
.card-foot { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 12px 20px; background: #fbfcfe; border-top: 1px solid #f1f5f9; }
.foot-hint { font-size: 11.5px; color: #94a3b8; }
.foot-actions { display: flex; gap: 8px; }
@media (max-width: 760px) {
  .card-head, .card-foot { align-items: flex-start; flex-direction: column; }
  .card-facts { flex-wrap: wrap; }
  .inbox-summary { align-items: flex-start; flex-direction: column; }
  .foot-actions { width: 100%; }
}
</style>
