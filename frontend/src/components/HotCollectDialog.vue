<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  Collection,
  DocumentCopy,
  Download,
  Link,
  Refresh,
  Search,
  TopRight,
  WarningFilled,
} from '@element-plus/icons-vue'
import { mediaApi } from '@/api/media'
import type { HotLinkProduct, HotPortal, HotSearchItem, PlatformType } from '@/api/types'
import { formatDateTime, formatPrice, platformTone } from '@/utils/dict'
import HotSearchPanel from './HotSearchPanel.vue'

type CollectPlatform = PlatformType | 'PINDUODUO'
type CollectPortal = Omit<HotPortal, 'platform'> & { platform: CollectPlatform }
const PINDUODUO_LINK_PORTAL: CollectPortal = {
  platform: 'PINDUODUO',
  platformLabel: '拼多多',
  title: '拼多多移动商城',
  homeUrl:
    'https://mobile.yangkeduo.com/portal.html?page_id=10002_1798110694639_mhv3fwa564&is_back=1&bsch_is_search_mall=&bsch_show_active_page=',
  description: '使用移动网页读取复制的商品链接；该来源仅用于采集，不代表开通拼多多商家发布能力。',
}

const props = defineProps<{ modelValue: boolean; editing?: boolean }>()
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'apply', candidate: HotLinkProduct): void
  (e: 'apply-search', items: HotSearchItem[]): void
}>()

const portals = ref<CollectPortal[]>([])
const portalsLoading = ref(false)
const portalError = ref('')
const activePlatform = ref<CollectPlatform>('DOUYIN')
const linkText = ref('')
const resolving = ref(false)
const result = ref<HotLinkProduct | null>(null)
const parseError = ref('')
const dialogBody = ref<HTMLElement | null>(null)
const mode = ref<'link' | 'search'>('link')
const searchBusy = ref(false)

const activePortal = computed(
  () => portals.value.find((item) => item.platform === activePlatform.value) ?? portals.value[0] ?? null,
)
const resultAssets = computed(() => result.value?.assets ?? [])
const resultImages = computed(() => resultAssets.value.filter((asset) => asset.kind === 'IMAGE'))
const resultVideos = computed(() => resultAssets.value.filter((asset) => asset.kind === 'VIDEO'))
const resultPreview = computed(
  () => resultImages.value.find((asset) => asset.role === 'MAIN')?.url ?? resultImages.value[0]?.url ?? result.value?.mainImageUrl,
)

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) void loadPortals()
  },
)

watch(linkText, () => {
  parseError.value = ''
  if (result.value) result.value = null
})

async function loadPortals() {
  if (portalsLoading.value) return
  portalsLoading.value = true
  portalError.value = ''
  try {
    const list: CollectPortal[] = [...(await mediaApi.hotPortals()), PINDUODUO_LINK_PORTAL]
    portals.value = list
    if (!list.some((item) => item.platform === activePlatform.value) && list.length) {
      activePlatform.value = list[0].platform
    }
  } catch (error) {
    portalError.value = error instanceof Error ? error.message : '加载官方商城入口失败'
  } finally {
    portalsLoading.value = false
  }
}

function close() {
  if (resolving.value || searchBusy.value) return
  emit('update:modelValue', false)
}

function reset() {
  if (resolving.value) return
  mode.value = 'link'
  searchBusy.value = false
  linkText.value = ''
  result.value = null
  parseError.value = ''
}

function switchMode(next: 'link' | 'search') {
  if (resolving.value || searchBusy.value || mode.value === next) return
  mode.value = next
  parseError.value = ''
}

function applySearchBatch(items: HotSearchItem[]) {
  if (!items.length) return
  emit('apply-search', items)
  emit('update:modelValue', false)
}

async function pasteFromClipboard() {
  if (!navigator.clipboard?.readText) {
    ElMessage.warning('当前浏览器不支持读取剪贴板，请点击输入框后使用 Ctrl+V 粘贴')
    return
  }
  try {
    const text = await navigator.clipboard.readText()
    if (!text.trim()) {
      ElMessage.warning('剪贴板里没有可粘贴的文本')
      return
    }
    linkText.value = text.trim().slice(0, 4000)
  } catch {
    ElMessage.warning('浏览器未允许读取剪贴板，请点击输入框后使用 Ctrl+V 粘贴')
  }
}

async function resolveLink() {
  const url = linkText.value.trim()
  if (!url) {
    ElMessage.warning('请先粘贴官方商品网页链接或商品分享文案')
    return
  }
  if (resolving.value) return
  resolving.value = true
  parseError.value = ''
  result.value = null
  try {
    const product = await mediaApi.resolveHotLink({ url })
    result.value = product
    activePlatform.value = product.platform ?? 'PINDUODUO'
    ElMessage.success(product.platform ? '已解析官方商品页面' : '已读取拼多多移动网页商品信息')
    await nextTick()
    dialogBody.value?.scrollTo({ top: dialogBody.value.scrollHeight, behavior: 'smooth' })
  } catch (error) {
    parseError.value = error instanceof Error ? error.message : '商品链接解析失败，请稍后重试'
  } finally {
    resolving.value = false
  }
}

function applyResolved() {
  if (!result.value) {
    ElMessage.warning('请先解析一个官方商品链接')
    return
  }
  emit('apply', result.value)
  emit('update:modelValue', false)
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="热门商品采集 · 官方商城选品"
    width="min(1000px, 96vw)"
    top="5vh"
    :close-on-click-modal="false"
    :show-close="!resolving && !searchBusy"
    @update:model-value="close"
    @closed="reset"
  >
    <div ref="dialogBody" class="hot-dialog">
      <div class="collect-mode-tabs" role="tablist" aria-label="采集方式">
        <button
          type="button"
          role="tab"
          class="collect-mode-tab"
          :class="{ active: mode === 'link' }"
          :aria-selected="mode === 'link'"
          :disabled="resolving || searchBusy"
          @click="switchMode('link')"
        >
          官方链接采集
          <span>粘贴商品详情页链接或分享文案</span>
        </button>
        <button
          type="button"
          role="tab"
          class="collect-mode-tab"
          :class="{ active: mode === 'search' }"
          :aria-selected="mode === 'search'"
          :disabled="resolving || searchBusy"
          @click="switchMode('search')"
        >
          关键词查找
          <span>快手小店 / 拼多多 · 支持批量选取</span>
        </button>
      </div>
      <div class="hot-intro">
        <div class="hot-intro-icon"><el-icon :size="18"><Collection /></el-icon></div>
        <div>
          <strong v-if="mode === 'link'">从官方商城选品，把商品网页链接变成可编辑的商品草稿</strong>
          <strong v-else>按关键词直接查找，一次勾选多件商品带入新建表单</strong>
          <p v-if="mode === 'link'">
            前往对应商城找到商品，直接复制商品详情页网址或 App 分享文案粘贴到下方；支持抖音小店、微信小店、快手小店，以及拼多多移动网页的商品链接。
            系统只读取页面可见的标题、图片、店铺等字段，再映射到「新建商品」表单，由您核对、补充并保存。
          </p>
          <p v-else>
            快手小店通过官方开放平台查询，拼多多读取其移动网页版的真实搜索结果首屏。可勾选最多 30 件，批量把所选商品的图片、视频保存到 Goods
            独立目录后逐件带入新建表单；不会自动保存、发布或编造价格、库存和规格。
          </p>
        </div>
      </div>

      <template v-if="mode === 'link'">
      <section class="hot-section">
        <div class="section-head">
          <div class="section-title">
            <span class="step-no">1</span>
            <strong>选择平台，打开官方商城主页</strong>
            <span class="section-tip">进入商品详情后，复制浏览器网址或分享链接</span>
          </div>
          <el-button text link type="primary" :icon="Refresh" :loading="portalsLoading" @click="loadPortals">刷新入口</el-button>
        </div>

        <div v-if="portalError && !portals.length" class="portal-error">
          <el-icon><WarningFilled /></el-icon>
          <span>{{ portalError }}</span>
          <el-button link type="primary" @click="loadPortals">重试</el-button>
        </div>
        <div v-else v-loading="portalsLoading" class="portal-grid">
          <div
            v-for="portal in portals"
            :key="portal.platform"
            class="portal-card"
            :class="{ active: portal.platform === activePlatform }"
            role="button"
            tabindex="0"
            @click="activePlatform = portal.platform"
            @keyup.enter="activePlatform = portal.platform"
          >
            <div class="portal-top">
              <div class="portal-name">
                <strong>{{ portal.title }}</strong>
                <el-tag :type="platformTone(portal.platform)" size="small" effect="light">{{ portal.platformLabel }}</el-tag>
              </div>
              <span v-if="portal.platform === activePlatform" class="portal-active-tag">当前平台</span>
            </div>
            <p class="portal-desc">{{ portal.description }}</p>
            <div class="portal-url">{{ portal.homeUrl }}</div>
            <el-button
              class="portal-open"
              type="primary"
              plain
              size="small"
              tag="a"
              :href="portal.homeUrl"
              target="_blank"
              rel="noopener noreferrer"
              :icon="TopRight"
              @click="activePlatform = portal.platform"
            >
              打开官方商城主页
            </el-button>
          </div>
          <div v-if="!portalsLoading && !portals.length && !portalError" class="portal-empty">暂未登记官方商城入口</div>
        </div>
      </section>

      <section class="hot-section">
        <div class="section-head">
          <div class="section-title">
            <span class="step-no">2</span>
            <strong>粘贴官方商品网页链接</strong>
            <span class="section-tip">支持直接粘贴商品详情页网址，或包含官方链接的整段分享文案</span>
          </div>
        </div>
        <el-input
          v-model="linkText"
          type="textarea"
          :rows="3"
          maxlength="4000"
          show-word-limit
          resize="none"
          :disabled="resolving"
          placeholder="在官方商城主页进入商品详情后，复制地址栏链接或分享文案粘贴到这里。例如：我发现一件好物 https://..."
        />
        <div class="link-actions">
          <el-button :icon="DocumentCopy" :disabled="resolving" @click="pasteFromClipboard">粘贴剪贴板</el-button>
          <span class="link-hint">
            当前平台：<b>{{ activePortal?.platformLabel ?? '未选择' }}</b>。仅接受该平台官方域名的商品链接；解析失败时可将链接内容复制到浏览器核对，或手动填写商品表单。
          </span>
          <el-button type="primary" :icon="Search" :loading="resolving" :disabled="!linkText.trim()" @click="resolveLink">
            解析商品链接
          </el-button>
        </div>
        <el-alert
          v-if="parseError"
          type="error"
          :closable="false"
          show-icon
          title="链接未能解析"
          :description="parseError"
        />
      </section>

      <section class="hot-section result-section">
        <div class="section-head">
          <div class="section-title">
            <span class="step-no">3</span>
            <strong>核对解析结果并映射到商品表单</strong>
            <span class="section-tip">未公开的价格、库存与规格不会自动编造，请在表单中补充</span>
          </div>
        </div>

        <div v-loading="resolving" class="result-zone">
          <div v-if="result" class="result-card">
            <div class="result-thumb">
              <el-image v-if="resultPreview" :src="resultPreview" fit="cover" class="result-img">
                <template #error><div class="result-img-fallback">主图加载失败</div></template>
              </el-image>
              <div v-else class="result-img-fallback">页面未公开主图</div>
            </div>
            <div class="result-info">
              <div class="result-title-row">
                <strong class="result-title">{{ result.title }}</strong>
                <el-tag :type="platformTone(result.platform ?? 'PINDUODUO')" size="small" effect="light">{{ result.platformLabel }}</el-tag>
                <el-tag type="success" size="small" effect="plain">官方公开页面</el-tag>
              </div>
              <div class="result-meta">
                <span>店铺 <b>{{ result.shopName || '页面未展示' }}</b></span>
                <span>品牌 <b>{{ result.brand || '页面未展示' }}</b></span>
                <span>分类 <b>{{ result.categoryName || '页面未展示' }}</b></span>
                <span>参考价 <b>{{ result.price !== null ? formatPrice(result.price) : '页面未展示' }}</b></span>
                <span>图片 <b>{{ resultImages.length || result.detailImages.length }} 张</b></span>
                <span>视频 <b>{{ resultVideos.length || result.videoUrls?.length || 0 }} 个</b></span>
              </div>
              <div v-if="result.goodsFolder" class="goods-result">
                <div class="goods-result-head">
                  <strong>商品素材已保存</strong>
                  <code>Goods/{{ result.goodsFolder }}/</code>
                </div>
                <span v-if="resultImages.length">已下载主图 {{ resultImages.filter((asset) => asset.role === 'MAIN').length }} 张、详情图 {{ resultImages.filter((asset) => asset.role !== 'MAIN').length }} 张</span>
                <span v-if="resultVideos.length"> · 视频 {{ resultVideos.length }} 个</span>
                <span v-if="resultAssets.length"> · 应用到表单时会使用这些本地素材，保存时仍可继续补图或替换。</span>
              </div>
              <p v-if="result.description" class="result-desc">{{ result.description }}</p>
              <div v-if="result.warnings.length" class="result-warnings">
                <div v-for="warning in result.warnings" :key="warning" class="result-warning">
                  <el-icon><WarningFilled /></el-icon>
                  <span>{{ warning }}</span>
                </div>
              </div>
              <div v-if="result.downloadWarnings?.length" class="result-warnings">
                <div v-for="warning in result.downloadWarnings" :key="warning" class="result-warning">
                  <el-icon><WarningFilled /></el-icon>
                  <span>{{ warning }}</span>
                </div>
              </div>
              <div class="result-foot">
                <span>数据来源：{{ result.provider }} · 解析时间 {{ formatDateTime(result.resolvedAt) }}</span>
                <el-button
                  link
                  type="primary"
                  tag="a"
                  :href="result.sourceUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                  :icon="TopRight"
                >
                  查看官方来源
                </el-button>
              </div>
            </div>
          </div>
          <div v-else-if="!resolving" class="hot-empty">
            <div class="hot-empty-icon"><el-icon :size="24"><Link /></el-icon></div>
            <p>还没有解析商品</p>
            <span>先打开上方官方商城主页找到喜欢的商品，复制其网页链接并点击「解析商品链接」，结果会显示在这里。</span>
          </div>
        </div>
      </section>
      </template>
      <HotSearchPanel
        v-else
        :editing="props.editing"
        @apply-batch="applySearchBatch"
        @busy="searchBusy = $event"
      />
    </div>

    <template #footer>
      <template v-if="mode === 'link'">
        <span class="hot-footer-tip">仅读取官方商品页公开展示的信息；商品真实性、价格、库存、规格与素材请在上架前人工核实。</span>
        <el-button :disabled="resolving" @click="close">取消</el-button>
        <el-button type="primary" :icon="Download" :disabled="!result || resolving" @click="applyResolved">
          {{ props.editing ? '导入素材到当前商品' : '应用到新建商品表单' }}
        </el-button>
      </template>
      <template v-else>
        <span class="hot-footer-tip">关键词结果来自对应平台，价格、库存与销量请以平台实时页面及最终结算为准；网页未返回的字段不补造。</span>
        <el-button :disabled="searchBusy" @click="close">取消</el-button>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
.hot-dialog {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 72vh;
  overflow-y: auto;
  padding: 1px 4px 1px 1px;
}
.collect-mode-tabs { display: flex; gap: 8px; flex-wrap: wrap; }
.collect-mode-tab {
  flex: 1 1 220px; display: flex; flex-direction: column; align-items: flex-start; gap: 2px;
  padding: 9px 13px; border: 1px solid #dbe3ef; border-radius: 10px; background: #fff; color: #1e293b;
  font-size: 13px; font-weight: 650; text-align: left; cursor: pointer; transition: border-color 0.15s, background 0.15s;
}
.collect-mode-tab span { font-size: 11px; font-weight: 400; color: #7c8aa0; }
.collect-mode-tab:hover:not(:disabled) { border-color: #a5b4fc; }
.collect-mode-tab.active { border-color: #6366f1; background: #eef2ff; box-shadow: 0 0 0 1px #6366f1 inset; color: #3730a3; }
.collect-mode-tab:disabled { cursor: not-allowed; opacity: 0.72; }
.hot-intro {
  display: flex;
  gap: 11px;
  align-items: flex-start;
  padding: 11px 13px;
  background: #f5f3ff;
  border: 1px solid #e4e0ff;
  border-radius: 12px;
}
.hot-intro-icon {
  flex: 0 0 auto;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  color: #fff;
  background: #6366f1;
  display: flex;
  align-items: center;
  justify-content: center;
}
.hot-intro strong { font-size: 13px; color: #1e1b4b; }
.hot-intro p { margin: 3px 0 0; font-size: 12px; line-height: 1.7; color: #5b6478; }
.hot-section { display: flex; flex-direction: column; gap: 9px; }
.section-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.section-title { display: flex; align-items: center; gap: 7px; flex-wrap: wrap; font-size: 13px; color: #1e293b; }
.step-no {
  display: inline-flex; width: 21px; height: 21px; align-items: center; justify-content: center;
  border-radius: 50%; background: #4f46e5; color: #fff; font-size: 11px; font-weight: 700; flex: 0 0 auto;
}
.section-tip { font-size: 11.5px; font-weight: 400; color: #8492a6; }
.portal-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 9px; min-height: 128px; }
.portal-card {
  display: flex; flex-direction: column; gap: 6px; cursor: pointer; outline: none;
  padding: 11px 12px; background: #fff; border: 1px solid #e8edf7; border-radius: 13px;
  transition: border-color 0.15s, background 0.15s, box-shadow 0.15s;
}
.portal-card:hover, .portal-card:focus-visible { border-color: #a5b4fc; }
.portal-card.active { border-color: #818cf8; background: #f8f7ff; box-shadow: 0 0 0 1px #c7d2fe inset; }
.portal-top { display: flex; align-items: center; justify-content: space-between; gap: 6px; }
.portal-name { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.portal-name strong { font-size: 13px; color: #1e1b4b; }
.portal-active-tag { font-size: 10.5px; color: #4f46e5; font-weight: 600; white-space: nowrap; }
.portal-desc { margin: 0; font-size: 11.5px; line-height: 1.65; color: #64748b; flex: 1 1 auto; }
.portal-url { font-size: 11px; word-break: break-all; color: #9aa5b8; }
.portal-open { align-self: flex-start; margin-top: 1px; text-decoration: none !important; }
.portal-open:hover { text-decoration: none !important; }
.portal-empty, .portal-error { display: flex; align-items: center; gap: 8px; padding: 14px; font-size: 12px; color: #64748b; }
.portal-error { color: #b91c1c; background: #fef2f2; border: 1px solid #fecaca; border-radius: 10px; }
.portal-grid .el-loading-mask { border-radius: 12px; }
.link-actions { display: flex; align-items: center; gap: 9px; flex-wrap: wrap; }
.link-hint { flex: 1 1 300px; font-size: 11.5px; line-height: 1.6; color: #64748b; }
.link-hint b { color: #4338ca; font-weight: 600; }
.result-zone { min-height: 132px; }
.result-card {
  display: flex; gap: 13px; align-items: flex-start; padding: 12px;
  background: #fff; border: 1px solid #e4e9f5; border-radius: 13px;
}
.result-thumb {
  flex: 0 0 auto; width: 96px; height: 96px; border-radius: 10px; overflow: hidden; background: #eef2ff;
}
.result-img { width: 100%; height: 100%; display: block; }
.result-img-fallback {
  width: 100%; height: 100%; display: flex; align-items: center; justify-content: center; text-align: center;
  padding: 6px; box-sizing: border-box; font-size: 11.5px; color: #94a3b8;
}
.result-info { flex: 1 1 0; min-width: 0; display: flex; flex-direction: column; gap: 6px; }
.result-title-row { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.result-title { font-size: 13.5px; color: #1e1b4b; line-height: 1.5; }
.result-meta { display: flex; flex-wrap: wrap; gap: 4px 14px; font-size: 11.5px; color: #64748b; }
.result-meta b { color: #334155; font-weight: 600; }
.goods-result {
  display: flex; flex-direction: column; gap: 3px; padding: 7px 9px;
  font-size: 11.5px; line-height: 1.6; color: #166534;
  background: #f0fdf4; border: 1px solid #bbf7d0; border-radius: 9px;
}
.goods-result-head { display: flex; align-items: center; gap: 7px; flex-wrap: wrap; }
.goods-result code { padding: 1px 5px; border-radius: 4px; background: #dcfce7; font-size: 11px; word-break: break-all; }
.result-desc {
  margin: 0; font-size: 11.5px; line-height: 1.65; color: #64748b;
  display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden;
}
.result-warnings {
  display: flex; flex-direction: column; gap: 3px; padding: 7px 9px;
  background: #fffbeb; border: 1px solid #fde68a; border-radius: 9px;
}
.result-warning { display: flex; gap: 5px; align-items: flex-start; font-size: 11.5px; line-height: 1.6; color: #92400e; }
.result-warning .el-icon { margin-top: 2px; flex: 0 0 auto; }
.result-foot {
  display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap;
  font-size: 11px; color: #94a3b8;
}
.result-foot .el-button { text-decoration: none !important; }
.hot-empty { text-align: center; padding: 24px 10px; color: #64748b; }
.hot-empty-icon {
  width: 48px; height: 48px; margin: 0 auto 8px; border-radius: 14px; display: flex;
  align-items: center; justify-content: center; color: #6366f1; background: #eef2ff;
}
.hot-empty p { margin: 0 0 5px; font-size: 13px; color: #334155; }
.hot-empty span { font-size: 12px; color: #94a3b8; line-height: 1.7; }
.hot-footer-tip { float: left; max-width: 46%; margin-top: 7px; text-align: left; font-size: 11px; line-height: 1.5; color: #94a3b8; }
@media (max-width: 820px) {
  .portal-grid { grid-template-columns: 1fr; }
  .hot-footer-tip { display: none; }
}
</style>
