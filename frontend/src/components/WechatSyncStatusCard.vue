<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { productApi } from '@/api/product'
import type { WechatSyncState, WechatSyncStatusResponse } from '@/api/types'
import { formatDateTime } from '@/utils/dict'

const props = defineProps<{
  productId: number | null
  productTitle: string
}>()

const emit = defineEmits<{ close: [] }>()

const status = ref<WechatSyncStatusResponse | null>(null)
const loading = ref(false)
const retrying = ref(false)
const loadError = ref('')
let pollTimer: ReturnType<typeof setTimeout> | undefined
let context = 0

const labels: Record<WechatSyncState, string> = {
  NONE: '尚无同步任务',
  PENDING: '排队等待同步',
  RUNNING: '正在同步到微信',
  SYNCED: '微信同步成功',
  FAILED: '微信同步失败',
}

const tone = computed<'success' | 'danger' | 'warning' | 'info'>(() => {
  const state = status.value?.state
  if (state === 'SYNCED') return 'success'
  if (state === 'FAILED') return 'danger'
  if (state === 'PENDING') return 'warning'
  return 'info'
})

const title = computed(() => {
  if (status.value?.mode === 'SYNC' && status.value.state === 'NONE') return '实时同步模式'
  return status.value ? labels[status.value.state] : '正在读取微信同步状态'
})

const detail = computed(() => {
  const current = status.value
  if (!current) return ''
  if (current.mode === 'SYNC') {
    return '当前为保存时即时同步模式，没有待处理的后台任务；最终结果以保存时的提示为准。'
  }
  switch (current.state) {
    case 'PENDING':
      return '本地商品已保存，等待后台同步任务处理；关闭页面不会丢失任务。'
    case 'RUNNING':
      return '后台正在把当前商品资料同步到微信小店，请稍候。'
    case 'SYNCED':
      return '后台同步任务已完成，本地商品不会因微信暂时不可用而丢失。'
    case 'FAILED':
      return '本地商品已保存，但微信同步未成功。请根据下方原因修正后重试，或重新保存商品。'
    default:
      return '当前商品还没有后台同步记录，保存商品后会创建同步任务。'
  }
})

const active = computed(() => {
  const current = status.value
  return current?.mode === 'ASYNC' && (current.state === 'PENDING' || current.state === 'RUNNING')
})

function stopPolling() {
  if (pollTimer !== undefined) clearTimeout(pollTimer)
  pollTimer = undefined
}

function schedule(owner: number) {
  stopPolling()
  if (!active.value || owner !== context) return
  pollTimer = setTimeout(() => void refresh(owner), 1000)
}

async function refresh(owner = context) {
  const id = props.productId
  if (id == null || owner !== context) return
  loading.value = true
  try {
    const result = await productApi.getWechatSync(id)
    if (owner !== context || props.productId !== id) return
    status.value = result
    loadError.value = ''
    schedule(owner)
  } catch (error) {
    if (owner !== context) return
    loadError.value = error instanceof Error ? error.message : '读取微信同步状态失败'
    schedule(owner)
  } finally {
    if (owner === context) loading.value = false
  }
}

async function retry() {
  const id = props.productId
  if (id == null || retrying.value) return
  const owner = context
  retrying.value = true
  try {
    const result = await productApi.retryWechatSync(id)
    if (owner !== context) return
    status.value = result
    loadError.value = ''
    ElMessage.success('已重新进入微信同步队列')
    schedule(owner)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '重试微信同步失败')
  } finally {
    if (owner === context) retrying.value = false
  }
}

watch(
  () => props.productId,
  (id) => {
    context += 1
    stopPolling()
    status.value = null
    loadError.value = ''
    loading.value = false
    retrying.value = false
    if (id !== null) void refresh()
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  context += 1
  stopPolling()
})
</script>

<template>
  <section v-if="productId !== null" class="sync-monitor" role="status" aria-live="polite">
    <div class="sync-monitor-head">
      <div class="sync-monitor-title">
        <span class="sync-dot" :class="status?.state?.toLowerCase() || 'none'" />
        <strong>微信同步 · {{ title }}</strong>
        <el-tag v-if="status" :type="tone" size="small" effect="light">{{ labels[status.state] }}</el-tag>
      </div>
      <div class="sync-monitor-actions">
        <el-button
          v-if="status?.mode === 'ASYNC' && status.state === 'FAILED'"
          type="primary"
          plain
          size="small"
          :loading="retrying"
          @click="retry"
        >
          重试同步
        </el-button>
        <el-button link size="small" @click="refresh()">刷新状态</el-button>
        <el-button link size="small" @click="emit('close')">收起</el-button>
      </div>
    </div>
    <div class="sync-product" :title="productTitle">{{ productTitle }}</div>
    <div v-if="loadError" class="sync-error">
      读取同步状态失败：{{ loadError }}（稍后将自动重试）
    </div>
    <template v-else-if="status">
      <p class="sync-detail">{{ detail }}</p>
      <div v-if="status.latestJob" class="sync-meta">
        <span>任务 {{ status.latestJob.jobNo.slice(0, 8) }}</span>
        <span>已尝试 {{ status.latestJob.attempts }} 次</span>
        <span v-if="status.latestJob.lastAttemptAt">最近尝试：{{ formatDateTime(status.latestJob.lastAttemptAt) }}</span>
        <span v-if="status.latestJob.finishedAt">结束时间：{{ formatDateTime(status.latestJob.finishedAt) }}</span>
      </div>
      <div v-if="status.latestJob?.lastError" class="sync-error" role="alert">
        {{ status.latestJob.lastError }}
      </div>
      <ul v-if="status.shops.length" class="sync-shops">
        <li v-for="shop in status.shops" :key="shop.shopId">
          <span>店铺 #{{ shop.shopId }}</span>
          <span v-if="shop.platformProductId">微信商品 ID：{{ shop.platformProductId }}</span>
          <span v-if="shop.lastSyncAction">最近动作：{{ shop.lastSyncAction }}</span>
          <span v-if="shop.lastSyncedAt">同步时间：{{ formatDateTime(shop.lastSyncedAt) }}</span>
          <span v-if="shop.lastSyncError" class="shop-error">{{ shop.lastSyncError }}</span>
        </li>
      </ul>
      <div v-else-if="status.state === 'SYNCED'" class="sync-meta">
        没有已同步到微信的店铺记录；未填写微信资料或未启用微信店铺时属于正常情况。
      </div>
    </template>
    <p v-else-if="loading" class="sync-detail">正在读取远程返回的安全状态摘要（不包含凭据和访问令牌）。</p>
  </section>
</template>

<style scoped>
.sync-monitor {
  margin-bottom: 14px;
  padding: 13px 16px;
  border: 1px solid #dbe5ff;
  border-radius: 12px;
  background: linear-gradient(120deg, #f6f8ff, #fbfcff);
  color: #303a55;
}
.sync-monitor-head,
.sync-monitor-title,
.sync-monitor-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}
.sync-monitor-head {
  justify-content: space-between;
  flex-wrap: wrap;
}
.sync-monitor-title {
  flex-wrap: wrap;
  font-size: 14px;
}
.sync-monitor-actions {
  gap: 2px;
}
.sync-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #9ca3af;
  box-shadow: 0 0 0 4px rgb(156 163 175 / 14%);
}
.sync-dot.pending {
  background: #e6a23c;
  box-shadow: 0 0 0 4px rgb(230 162 60 / 16%);
}
.sync-dot.running {
  background: #4f6ef7;
  box-shadow: 0 0 0 4px rgb(79 110 247 / 16%);
  animation: sync-pulse 1.2s ease-in-out infinite;
}
.sync-dot.synced {
  background: #34a86b;
  box-shadow: 0 0 0 4px rgb(52 168 107 / 15%);
}
.sync-dot.failed {
  background: #e55252;
  box-shadow: 0 0 0 4px rgb(229 82 82 / 15%);
}
.sync-product {
  margin: 7px 0 0 19px;
  color: #2e3a59;
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sync-detail {
  margin: 5px 0 0 19px;
  color: #64708b;
  font-size: 12px;
  line-height: 1.65;
}
.sync-meta,
.sync-shops {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 16px;
  margin: 7px 0 0 19px;
  color: #74809b;
  font-size: 12px;
}
.sync-shops {
  display: grid;
  padding: 0;
  list-style: none;
}
.sync-shops li {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
}
.sync-error {
  margin: 8px 0 0 19px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff4f2;
  color: #b83b32;
  font-size: 12px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.shop-error {
  color: #c1473e;
}
@keyframes sync-pulse {
  50% {
    box-shadow: 0 0 0 8px rgb(79 110 247 / 4%);
  }
}
@media (prefers-reduced-motion: reduce) {
  .sync-dot.running {
    animation: none;
  }
}
</style>
