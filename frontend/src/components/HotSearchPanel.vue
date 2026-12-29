<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, ShoppingCart, WarningFilled } from '@element-plus/icons-vue'
import { mediaApi } from '@/api/media'
import type { HotSearchItem, HotSearchPlatform, HotSearchProviderStatus, HotSearchResponse } from '@/api/types'
import { formatPrice, platformTone } from '@/utils/dict'

const props = defineProps<{ editing?: boolean }>()
const emit = defineEmits<{
  (e: 'apply-batch', items: HotSearchItem[]): void
  (e: 'busy', value: boolean): void
}>()

const PAGE_SIZE = 20
const MAX_SELECTED = 30
const PLATFORMS: Array<{ value: HotSearchPlatform; label: string; desc: string }> = [
  { value: 'KUAISHOU', label: '快手小店', desc: '开放平台 · 分销精选商品' },
  { value: 'PINDUODUO', label: '拼多多', desc: '移动网页版 · 搜索结果首屏' },
]

const platform = ref<HotSearchPlatform>('KUAISHOU')
const keyword = ref('')
const searchedKeyword = ref('')
const searchId = ref('')
const nextPageToken = ref<string | null>(null)
const hasMore = ref(false)
const total = ref<number | null>(null)
const items = ref<HotSearchItem[]>([])
const warnings = ref<string[]>([])
const fetchedAt = ref('')
const loading = ref(false)
const loadingMore = ref(false)
const collecting = ref(false)
const error = ref('')
const selectedIds = ref<string[]>([])
const providerStatuses = ref<HotSearchProviderStatus[]>([])

const busy = computed(() => loading.value || loadingMore.value || collecting.value)
const activePlatform = computed(() => PLATFORMS.find((entry) => entry.value === platform.value) ?? PLATFORMS[0])
const activeProvider = computed(() => providerStatuses.value.find((entry) => entry.platform === platform.value) ?? null)
const providerUnavailable = computed(() => activeProvider.value !== null && !activeProvider.value.configured)
const selectedSet = computed(() => new Set(selectedIds.value))
const allVisibleSelected = computed(
  () => items.value.length > 0 && items.value.every((item) => selectedSet.value.has(item.externalId)),
)
const someVisibleSelected = computed(() => items.value.some((item) => selectedSet.value.has(item.externalId)))
const resultSummary = computed(() => {
  const totalText = total.value !== null ? `平台共约 ${total.value} 件 · ` : ''
  return `${totalText}已加载 ${items.value.length} 件，最多可批量选择 ${MAX_SELECTED} 件`
})

watch(busy, (value) => emit('busy', value))
onBeforeUnmount(() => emit('busy', false))
onMounted(async () => {
  try {
    providerStatuses.value = await mediaApi.hotSearchProviders()
  } catch {
    // Older services do not expose readiness; search remains available and reports its own error.
  }
})

function messageOf(reason: unknown, fallback: string): string {
  return reason instanceof Error && reason.message ? reason.message : fallback
}

function resetResult() {
  searchedKeyword.value = ''
  searchId.value = ''
  nextPageToken.value = null
  hasMore.value = false
  total.value = null
  items.value = []
  warnings.value = []
  fetchedAt.value = ''
  selectedIds.value = []
  error.value = ''
}

function choosePlatform(next: HotSearchPlatform) {
  if (busy.value || next === platform.value) return
  platform.value = next
  resetResult()
}

function clearSelection() {
  if (collecting.value) return
  selectedIds.value = []
}

function isSelected(externalId: string): boolean {
  return selectedSet.value.has(externalId)
}

function toggleSelection(item: HotSearchItem, checked: boolean) {
  if (collecting.value) return
  const id = item.externalId
  if (!checked) {
    selectedIds.value = selectedIds.value.filter((entry) => entry !== id)
    return
  }
  if (selectedSet.value.has(id)) return
  if (selectedIds.value.length >= MAX_SELECTED) {
    ElMessage.warning(`一次最多选择 ${MAX_SELECTED} 件商品，请先取消部分已选项`)
    return
  }
  selectedIds.value = [...selectedIds.value, id]
}

function toggleSelectAll() {
  if (collecting.value || !items.value.length) return
  if (allVisibleSelected.value) {
    const visible = new Set(items.value.map((item) => item.externalId))
    selectedIds.value = selectedIds.value.filter((id) => !visible.has(id))
    return
  }
  const next = [...selectedIds.value]
  const current = new Set(next)
  let skipped = 0
  for (const item of items.value) {
    if (current.has(item.externalId)) continue
    if (next.length >= MAX_SELECTED) {
      skipped += 1
      continue
    }
    next.push(item.externalId)
    current.add(item.externalId)
  }
  selectedIds.value = next
  if (skipped > 0) ElMessage.warning(`一次最多选择 ${MAX_SELECTED} 件，已选满并忽略 ${skipped} 件`)
}

async function runSearch() {
  if (props.editing || busy.value) return
  if (providerUnavailable.value) {
    ElMessage.warning(platform.value === 'PINDUODUO'
      ? '请先在服务端配置拼多多网页登录会话（APP_PINDUODUO_H5_COOKIE）并重启服务'
      : `请先在服务端配置 ${activePlatform.value.label}开放平台凭据并重启服务`)
    return
  }
  const query = keyword.value.trim()
  if (!query) {
    ElMessage.warning('请输入要查找的商品关键词')
    return
  }
  if (query.length > 80) {
    ElMessage.warning('商品关键词不能超过 80 个字符')
    return
  }
  resetResult()
  const requestPlatform = platform.value
  loading.value = true
  try {
    const response: HotSearchResponse = await mediaApi.searchHotProducts({
      keyword: query,
      platform: requestPlatform,
      pageSize: PAGE_SIZE,
    })
    if (requestPlatform !== platform.value) return
    searchId.value = response.searchId
    searchedKeyword.value = response.keyword
    items.value = response.items
    nextPageToken.value = response.nextPageToken
    hasMore.value = response.hasMore
    total.value = response.total
    warnings.value = response.warnings
    fetchedAt.value = response.fetchedAt
    if (!response.items.length) {
      ElMessage.info('没有查找到匹配商品，可以换个关键词再试')
    }
  } catch (reason) {
    error.value = messageOf(reason, '关键词查找失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

async function loadMore() {
  if (busy.value || !hasMore.value || !nextPageToken.value || !searchId.value) return
  loadingMore.value = true
  error.value = ''
  try {
    const response = await mediaApi.searchHotProducts({
      keyword: searchedKeyword.value,
      platform: platform.value,
      searchId: searchId.value,
      pageToken: nextPageToken.value,
      pageSize: PAGE_SIZE,
    })
    const known = new Set(items.value.map((item) => item.externalId))
    const incoming = response.items.filter((item) => !known.has(item.externalId))
    items.value = [...items.value, ...incoming]
    nextPageToken.value = response.nextPageToken
    hasMore.value = response.hasMore
    if (response.total !== null) total.value = response.total
    warnings.value = [...new Set([...warnings.value, ...response.warnings])]
    if (!incoming.length && !response.hasMore) {
      ElMessage.info('没有更多可选商品了')
    }
  } catch (reason) {
    error.value = messageOf(reason, '加载更多商品失败，请稍后重试')
  } finally {
    loadingMore.value = false
  }
}

async function collectSelected() {
  if (props.editing || busy.value) return
  if (!searchId.value) {
    ElMessage.warning('请先搜索商品，再勾选要采集的商品')
    return
  }
  if (!selectedIds.value.length) {
    ElMessage.warning('请先勾选至少一件商品')
    return
  }
  collecting.value = true
  error.value = ''
  try {
    const collected = await mediaApi.collectHotSearch({
      searchId: searchId.value,
      platform: platform.value,
      externalIds: [...selectedIds.value],
    })
    if (!collected.length) throw new Error('没有可采集的商品，请重新搜索')
    emit('apply-batch', collected)
  } catch (reason) {
    error.value = messageOf(reason, '批量采集商品素材失败，请稍后重试')
  } finally {
    collecting.value = false
  }
}

function rateText(value: number | null): string {
  if (value === null || value === undefined) return ''
  return `${Number(value).toFixed(2).replace(/\.?0+$/, '')}%`
}
</script>

<template>
  <div v-if="props.editing" class="search-edit-notice">
    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="当前正在编辑已有商品"
      description="关键词查找与批量采集只适用于新建商品。请取消编辑，返回商品列表点击「新建商品」后再使用；编辑已有商品可切换到「官方链接采集」，仅导入宣传素材，不覆盖规格与属性。"
    />
  </div>
  <div v-else class="search-panel">
    <section class="search-controls">
      <div class="platform-switch" role="tablist" aria-label="关键词查找平台">
        <button
          v-for="entry in PLATFORMS"
          :key="entry.value"
          type="button"
          role="tab"
          class="platform-tab"
          :class="{ active: platform === entry.value }"
          :aria-selected="platform === entry.value"
          :disabled="busy"
          @click="choosePlatform(entry.value)"
        >
          <strong>{{ entry.label }}</strong>
          <span>{{ entry.desc }}</span>
        </button>
      </div>
      <div class="keyword-row">
        <el-input
          v-model="keyword"
          size="large"
          maxlength="80"
          clearable
          :disabled="busy"
          placeholder="输入商品关键词，例如：连帽卫衣"
          @keyup.enter="runSearch"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button
          type="primary"
          size="large"
          :icon="Search"
          :loading="loading"
          :disabled="busy || !keyword.trim()"
          @click="runSearch"
        >
          {{ loading ? '正在查找…' : `查找${activePlatform.label}商品` }}
        </el-button>
      </div>
      <el-alert
        v-if="providerUnavailable && activeProvider"
        type="warning"
        :closable="false"
        show-icon
        class="provider-missing"
        :title="activeProvider.platform === 'PINDUODUO' ? '拼多多网页会话尚未配置' : `${activePlatform.label}尚未配置真实开放平台凭据`"
        :description="activeProvider.platform === 'PINDUODUO'
          ? `缺少服务端环境变量：${activeProvider.missingConfiguration.join('、')}。请配置已登录拼多多移动网页版的会话 Cookie 后重启；若网页要求安全验证，请先在普通浏览器完成验证。前端不会接收或保存登录信息。`
          : `缺少服务端环境变量：${activeProvider.missingConfiguration.join('、')}。填写后重启服务即可重新检测；前端不会接收或保存任何商户密钥。`"
      />
      <p class="search-hint">
        <template v-if="platform === 'PINDUODUO'">读取<strong>拼多多移动网页版</strong>的真实搜索结果（首屏，仅展示网页返回的字段），不使用开放平台佣金接口。</template>
        <template v-else>通过<strong>{{ activePlatform.label }}开放平台</strong>按关键词查找并分页加载。</template>
        搜索结果不会直接保存为商品；勾选后先由服务端把所选素材保存到 Goods
        的独立目录，再为每件商品打开可编辑表单，由您补全并确认。
        <a
          v-if="activeProvider?.storefrontUrl"
          :href="activeProvider.storefrontUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="storefront-link"
        >打开{{ activePlatform.label }}商城入口</a>
      </p>
    </section>

    <el-alert
      v-if="error"
      type="error"
      :closable="false"
      show-icon
      title="查找或采集未完成"
      :description="error"
    />

    <template v-if="searchedKeyword">
      <section class="result-head">
        <div class="result-headline">
          <strong>“{{ searchedKeyword }}”的{{ activePlatform.label }}结果</strong>
          <span>{{ resultSummary }}</span>
        </div>
        <div class="selection-tools">
          <el-checkbox
            :model-value="allVisibleSelected"
            :indeterminate="someVisibleSelected && !allVisibleSelected"
            :disabled="busy || !items.length"
            @change="toggleSelectAll"
          >
            全选已加载
          </el-checkbox>
          <button v-if="selectedIds.length" type="button" class="clear-link" :disabled="busy" @click="clearSelection">
            清空已选
          </button>
          <span>已选 <b>{{ selectedIds.length }}</b> / {{ MAX_SELECTED }}</span>
        </div>
      </section>

      <div v-if="warnings.length" class="search-warnings">
        <div v-for="warning in warnings" :key="warning" class="search-warning">
          <el-icon><WarningFilled /></el-icon><span>{{ warning }}</span>
        </div>
      </div>

      <div v-if="items.length" v-loading="loadingMore" class="result-grid">
        <article
          v-for="item in items"
          :key="item.externalId"
          class="search-card"
          :class="{ selected: isSelected(item.externalId) }"
        >
          <div class="card-check">
            <el-checkbox
              :model-value="isSelected(item.externalId)"
              :disabled="collecting"
              :aria-label="`选择 ${item.title}`"
              @change="toggleSelection(item, $event === true)"
            />
          </div>
          <div class="card-thumb">
            <el-image v-if="item.mainImageUrl" :src="item.mainImageUrl" fit="cover" lazy class="card-image">
              <template #error><div class="thumb-fallback">主图加载失败</div></template>
            </el-image>
            <div v-else class="thumb-fallback">平台未返回主图</div>
          </div>
          <div class="card-content">
            <div class="card-title" :title="item.title">{{ item.title }}</div>
            <div class="card-price-row">
              <strong class="card-price">{{ item.price !== null ? formatPrice(item.price) : '价格待确认' }}</strong>
              <span
                v-if="item.originalPrice !== null && item.price !== null && item.originalPrice > item.price"
                class="card-original"
              >
                {{ formatPrice(item.originalPrice) }}
              </span>
              <span v-if="item.commissionRate !== null" class="card-commission">
                佣金率约 {{ rateText(item.commissionRate) }}
              </span>
            </div>
            <div class="card-meta">
              <span v-if="item.shopName">店铺 {{ item.shopName }}</span>
              <span v-if="item.salesTip">销量 {{ item.salesTip }}</span>
              <span v-if="item.categoryName">{{ item.categoryName }}</span>
            </div>
            <div v-if="item.warnings.length" class="card-warning" :title="item.warnings.join('；')">
              <el-icon><WarningFilled /></el-icon><span>{{ item.warnings[0] }}</span>
            </div>
            <div class="card-foot">
              <el-tag :type="platformTone(item.platform)" size="small" effect="light">{{ item.platformLabel }}</el-tag>
              <span class="card-id">商品 ID {{ item.externalId }}</span>
            <a :href="item.sourceUrl" target="_blank" rel="noopener noreferrer" class="card-source">打开商城首页</a>
            </div>
          </div>
        </article>
      </div>

      <div v-else-if="!loading" class="search-empty">
        <el-icon :size="26"><Search /></el-icon>
        <strong>没有找到匹配商品</strong>
        <span>{{ platform === 'PINDUODUO' ? '请更换更具体的关键词、确认拼多多网页会话已登录且通过安全验证，或稍后重试。' : '请更换更具体的关键词、检查服务端开放平台凭据与权限，或稍后重试。' }}</span>
      </div>

      <div v-if="items.length" class="load-more">
        <el-button v-if="hasMore" :loading="loadingMore" :disabled="busy" @click="loadMore">
          {{ loadingMore ? '正在加载下一页…' : '加载更多商品' }}
        </el-button>
        <span v-else>已加载本页全部结果</span>
        <span v-if="fetchedAt" class="fetched-at">查询时间 {{ new Date(fetchedAt).toLocaleString('zh-CN') }}</span>
      </div>

      <div v-if="items.length" class="batch-bar">
        <div class="batch-copy">
          <strong>已选 {{ selectedIds.length }} 件</strong>
          <span>采集结果会保留商品标题、参考价、图片与视频，并逐件带入新建商品表单；不会自动保存或发布。</span>
        </div>
        <el-button
          type="primary"
          :icon="ShoppingCart"
          :loading="collecting"
          :disabled="busy || !selectedIds.length"
          @click="collectSelected"
        >
          {{ collecting ? '正在保存素材并整理商品…' : `批量采集并带入表单（${selectedIds.length}）` }}
        </el-button>
      </div>
    </template>

    <div v-else class="search-empty">
      <el-icon :size="26"><Search /></el-icon>
      <strong>输入关键词，直接查找{{ activePlatform.label }}商品</strong>
      <span>支持从结果中跨分页勾选多件商品，再一次性带入新建商品表单逐件核对保存。</span>
    </div>
  </div>
</template>

<style scoped>
.search-panel { display: flex; flex-direction: column; gap: 12px; min-width: 0; }
.search-controls {
  display: flex; flex-direction: column; gap: 10px; padding: 13px;
  background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 12px;
}
.platform-switch { display: flex; gap: 8px; flex-wrap: wrap; }
.platform-tab {
  flex: 1 1 210px; display: flex; flex-direction: column; align-items: flex-start; gap: 2px;
  padding: 9px 12px; border: 1px solid #dbe3ef; border-radius: 10px; background: #fff;
  cursor: pointer; text-align: left; color: #475569; transition: border-color 0.15s, background 0.15s;
}
.platform-tab strong { font-size: 13px; color: #1e293b; }
.platform-tab span { font-size: 11px; color: #7c8aa0; }
.platform-tab:hover:not(:disabled) { border-color: #a5b4fc; }
.platform-tab.active { border-color: #6366f1; background: #eef2ff; box-shadow: 0 0 0 1px #6366f1 inset; }
.platform-tab.active strong { color: #3730a3; }
.platform-tab:disabled { cursor: not-allowed; opacity: 0.7; }
.keyword-row { display: flex; gap: 9px; align-items: center; }
.keyword-row .el-input { flex: 1 1 auto; min-width: 0; }
.keyword-row .el-button { flex: 0 0 auto; }
.search-hint { margin: 0; font-size: 11.5px; line-height: 1.7; color: #64748b; }
.search-hint strong { color: #4338ca; }
.storefront-link { margin-left: 8px; color: #4f46e5; font-weight: 600; text-decoration: none; white-space: nowrap; }
.storefront-link:hover { text-decoration: underline; }
.result-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.result-headline { display: flex; flex-direction: column; gap: 2px; }
.result-headline strong { font-size: 13px; color: #1e293b; }
.result-headline span { font-size: 11.5px; color: #7b8aa1; }
.selection-tools { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; font-size: 12px; color: #64748b; }
.selection-tools b { color: #4338ca; }
.clear-link { border: 0; background: transparent; color: #4f46e5; cursor: pointer; padding: 0; font-size: 12px; }
.clear-link:disabled { opacity: 0.5; cursor: not-allowed; }
.search-warnings { display: flex; flex-direction: column; gap: 3px; padding: 8px 10px; background: #fffbeb; border: 1px solid #fde68a; border-radius: 9px; }
.search-warning { display: flex; align-items: flex-start; gap: 5px; font-size: 11.5px; line-height: 1.6; color: #92400e; }
.search-warning .el-icon { flex: 0 0 auto; margin-top: 2px; }
.result-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; min-height: 130px; }
.search-card {
  display: flex; align-items: flex-start; gap: 9px; padding: 9px; min-width: 0;
  border: 1px solid #e5eaf3; border-radius: 12px; background: #fff; transition: border-color 0.15s, background 0.15s;
}
.search-card.selected { border-color: #818cf8; background: #f8f7ff; }
.card-check { flex: 0 0 auto; padding-top: 2px; }
.card-check :deep(.el-checkbox) { height: 20px; }
.card-thumb { flex: 0 0 auto; width: 88px; height: 88px; border-radius: 9px; overflow: hidden; background: #eef2ff; }
.card-image { width: 100%; height: 100%; display: block; }
.thumb-fallback {
  width: 100%; height: 100%; display: flex; align-items: center; justify-content: center; text-align: center;
  padding: 5px; box-sizing: border-box; font-size: 11px; color: #94a3b8;
}
.card-content { flex: 1 1 0; min-width: 0; display: flex; flex-direction: column; gap: 4px; }
.card-title {
  font-size: 12.5px; font-weight: 600; color: #1e293b; line-height: 1.5;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden;
}
.card-price-row { display: flex; align-items: baseline; gap: 6px; flex-wrap: wrap; }
.card-price { color: #dc2626; font-size: 14px; }
.card-original { color: #94a3b8; font-size: 11px; text-decoration: line-through; }
.card-commission { font-size: 10.5px; color: #b45309; background: #fffbeb; border: 1px solid #fde68a; border-radius: 4px; padding: 0 4px; }
.card-meta { display: flex; flex-wrap: wrap; gap: 2px 9px; font-size: 11px; line-height: 1.5; color: #64748b; }
.card-meta span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 100%; }
.card-warning { display: flex; gap: 3px; align-items: flex-start; font-size: 10.5px; line-height: 1.45; color: #92400e; }
.card-warning .el-icon { flex: 0 0 auto; margin-top: 1px; }
.card-warning span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.card-foot { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; font-size: 10.5px; color: #94a3b8; margin-top: auto; }
.card-id { white-space: nowrap; }
.card-source { color: #4f46e5; text-decoration: none; margin-left: auto; white-space: nowrap; }
.card-source:hover { text-decoration: underline; }
.search-empty {
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 6px; min-height: 130px;
  padding: 20px; text-align: center; color: #64748b; background: #f8fafc; border: 1px dashed #dbe3ef; border-radius: 12px;
}
.search-empty .el-icon { color: #818cf8; }
.search-empty strong { font-size: 13px; color: #334155; }
.search-empty span { font-size: 12px; line-height: 1.7; color: #8492a6; max-width: 560px; }
.load-more { display: flex; align-items: center; justify-content: center; gap: 10px; flex-wrap: wrap; font-size: 11.5px; color: #94a3b8; }
.fetched-at { color: #a8b3c4; }
.batch-bar {
  position: sticky; bottom: 0; z-index: 2; display: flex; align-items: center; justify-content: space-between; gap: 12px;
  padding: 10px 12px; background: #fff; border: 1px solid #c7d2fe; border-radius: 11px;
  box-shadow: 0 -4px 12px rgba(79, 70, 229, 0.07);
}
.batch-copy { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.batch-copy strong { font-size: 12.5px; color: #3730a3; }
.batch-copy span { font-size: 11px; line-height: 1.55; color: #64748b; }
.batch-bar .el-button { flex: 0 0 auto; }
.search-edit-notice { padding: 4px 0; }
@media (max-width: 760px) {
  .result-grid { grid-template-columns: 1fr; }
  .keyword-row { flex-wrap: wrap; }
  .keyword-row .el-button { width: 100%; }
  .batch-bar { flex-direction: column; align-items: stretch; }
  .batch-bar .el-button { width: 100%; }
  .card-thumb { width: 72px; height: 72px; }
}
</style>
