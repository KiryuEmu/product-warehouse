<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { mediaApi } from '@/api/media'
import type { HotLinkProduct, ShareImportResult, ShareImportStatus } from '@/api/types'

const props = defineProps<{ modelValue: boolean; editing?: boolean }>()
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'apply', candidate: HotLinkProduct): void
}>()

const text = ref('')
const loading = ref(false)
const capturing = ref(false)
const result = ref<ShareImportResult | null>(null)
const dialogBody = ref<HTMLElement | null>(null)

const statusTitles: Record<ShareImportStatus, string> = {
  RESOLVED: '商品信息已读取',
  INVALID_LINK: '没有识别到可读取的商品分享',
  NEEDS_PUBLIC_LINK: '这是微信内的小程序卡片，不能直接读取',
  NEEDS_AUTH: '需要更新平台授权或网页会话',
  UNSUPPORTED_PLATFORM: '暂不支持此链接来源',
  CONTENT_UNAVAILABLE: '暂时没有读到商品页面',
  UPSTREAM_CHANGED: '商品页面结构已变化',
  RATE_LIMITED: '平台请求过于频繁',
  BLOCKED_UNSAFE_TARGET: '链接未通过安全检查',
  CAPTURE_DISABLED: '本机微信小程序窗口读取未启用',
  CAPTURE_WINDOW_NOT_FOUND: '未找到已打开的快手小程序窗口',
  CAPTURE_PAGE_NOT_RECOGNIZED: '当前小程序页面未识别为商品详情',
  CAPTURE_FAILED: '读取微信小程序窗口失败',
}

const guidance = computed(() => {
  const current = result.value
  if (!current || current.success) return ''
  switch (current.status) {
    case 'NEEDS_PUBLIC_LINK':
      return '处理方式：在微信中打开该商品 → 使用右上角「…」复制链接，或在浏览器中打开官方商品页 → 复制以 https:// 开头的公开商品网址 → 回到这里粘贴。只有小程序卡片、没有公开链接时，请在商品表单手工录入；系统不会读取微信数据或绕过平台限制。'
    case 'NEEDS_AUTH':
      return '处理方式：请由管理员更新服务端平台授权或有效的网页登录会话后重试。不要把 Cookie、口令、Token 或密码发送到前端输入框或聊天中。'
    case 'UNSUPPORTED_PLATFORM':
      return '目前仅开放快手小店、拼多多的公开商品网页读取。其他平台或只有微信小程序口令的商品，请使用商品表单手工录入；也可回到「官方商城采集」使用其他已支持的入口。'
    case 'CONTENT_UNAVAILABLE':
      return current.retryable
        ? '可以稍后重新点击「读取商品信息」。若页面在浏览器中也需要登录或验证，请先由管理员在服务端更新有效会话；系统不会自动破解验证码。'
        : '请确认商品仍在售，并尝试在普通浏览器打开该网址、复制最终商品详情页地址后重试；也可以手工录入商品信息。'
    case 'UPSTREAM_CHANGED':
      return '平台页面字段可能已调整。请在浏览器核对商品页面后手工录入，并通知管理员检查适配器；不要重复粘贴私有口令尝试绕过。'
    case 'RATE_LIMITED':
      return '请等待一段时间后重试，不要连续快速点击。'
    case 'BLOCKED_UNSAFE_TARGET':
      return '请只粘贴平台官方公开商品详情页地址，不要使用带账号信息、非标准端口或内网地址的链接。'
    case 'CAPTURE_DISABLED':
      return '此功能仅在运行后端的 Windows 电脑上可用，且需要服务端设置 APP_WECHAT_CAPTURE_ENABLED=true 后重启。请先在该电脑的微信中打开快手商品详情；服务器或局域网其他节点不能读取你电脑上的微信窗口。也可继续粘贴文案或手工录入。'
    case 'CAPTURE_WINDOW_NOT_FOUND':
      return '请先在微信「文件传输助手」点击快手商品卡片，等待「快手短视频」小程序的商品详情页加载完成并保持窗口打开，再回到这里点击「读取已打开的快手商品」。'
    case 'CAPTURE_PAGE_NOT_RECOGNIZED':
      return '请确认快手短视频小程序当前停留在商品详情页，而不是首页、直播或店铺列表。停留后重试；若仍失败，可继续粘贴分享文案或手工录入。'
    case 'CAPTURE_FAILED':
      return '可稍后重试；若持续失败，请确认微信已登录、小程序窗口未关闭，或让管理员查看后端日志。'
    default:
      return '请粘贴包含完整公开商品网址的分享文案，或直接粘贴以 https:// 开头的商品详情链接。'
  }
})

const product = computed(() => result.value?.product ?? null)
const plainTextShare = computed(() => Boolean(product.value?.dataSource?.includes('纯文字分享')))
const windowCapture = computed(() => Boolean(product.value?.dataSource?.includes('小程序窗口')))
const plainTextHighlights = computed(() => {
  const attrs = product.value?.attributes ?? {}
  const sales = attrs['销量提示']
  const rating = attrs['好评率']
  return [sales, rating ? `${rating}好评` : ''].filter(Boolean).join(' · ')
})
const windowCaptureHighlights = computed(() => {
  const attrs = product.value?.attributes ?? {}
  const sold = attrs['已售']
  const rating = attrs['近30天好评率']
  return [sold ? String(sold) : '', rating ? `好评率 ${String(rating)}` : ''].filter(Boolean).join(' · ')
})
const windowPageImageCount = computed(() => {
  const value = product.value?.attributes?.['页面图片数']
  return typeof value === 'number' || typeof value === 'string' ? String(value) : ''
})
const assets = computed(() => product.value?.assets ?? [])
const images = computed(() => assets.value.filter((asset) => asset.kind === 'IMAGE'))
const videos = computed(() => assets.value.filter((asset) => asset.kind === 'VIDEO'))
// A window capture can now carry real Goods media; only block editing when it has no media to apply.
const localTextOnly = computed(() => plainTextShare.value || (windowCapture.value && assets.value.length === 0))
const preview = computed(
  () =>
    images.value.find((asset) => asset.role === 'MAIN')?.url ??
    images.value[0]?.url ??
    product.value?.mainImageUrl ??
    '',
)
const platformLabel = computed(() => {
  const current = result.value
  if (!current?.product) return current?.platform === 'PINDUODUO' ? '拼多多' : current?.platform === 'KUAISHOU' ? '快手小店' : ''
  return current.product.platformLabel || current.product.provider
})

watch(text, () => {
  if (result.value && !loading.value && !capturing.value) result.value = null
})

function close() {
  if (loading.value || capturing.value) return
  emit('update:modelValue', false)
}

function reset() {
  if (loading.value || capturing.value) return
  text.value = ''
  result.value = null
}

async function resolveShare() {
  const raw = text.value.trim()
  if (!raw) {
    ElMessage.warning('请先粘贴快手纯文字商品分享、微信商品分享文案或公开商品链接')
    return
  }
  if (loading.value || capturing.value) return
  loading.value = true
  result.value = null
  try {
    const response = await mediaApi.resolveShareImport({ text: raw })
    result.value = response
    if (response.success && response.product) {
      const localText = response.product.dataSource?.includes('纯文字分享')
      ElMessage.success(localText ? '已识别快手纯文字分享，请核对标题和参考价后用于新建表单' : '已读取分享商品信息，请核对后应用到表单')
    }
    await nextTick()
    dialogBody.value?.scrollTo({ top: dialogBody.value.scrollHeight, behavior: 'smooth' })
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '商品分享读取失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

async function captureWindowProduct() {
  if (loading.value || capturing.value) return
  capturing.value = true
  result.value = null
  try {
    const response = await mediaApi.captureKuaishouFromWechatWindow()
    result.value = response
    if (response.success && response.product) {
      ElMessage.success(response.product.assets?.length
        ? '已读取快手小程序窗口，本次主图/详情图/视频已保存为新的 Goods 快照，请核对后应用到表单'
        : '已读取微信内快手小程序窗口，请核对后应用到表单')
    }
    await nextTick()
    dialogBody.value?.scrollTo({ top: dialogBody.value.scrollHeight, behavior: 'smooth' })
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '读取微信小程序窗口失败，请稍后重试')
  } finally {
    capturing.value = false
  }
}

function applyResolved() {
  if (!result.value?.success || !result.value.product) {
    ElMessage.warning('请先成功读取一个商品分享')
    return
  }
  if (props.editing && localTextOnly.value) {
    ElMessage.warning('纯文字/小程序窗口读取不含可下载素材，不能更新已有商品素材；请用于新建商品')
    return
  }
  emit('apply', result.value.product)
  emit('update:modelValue', false)
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="微信分享导入 · 快手小店 / 拼多多"
    width="min(880px, 96vw)"
    top="5vh"
    class="share-import-dialog"
    :close-on-click-modal="false"
    :show-close="!loading && !capturing"
    @update:model-value="close"
    @closed="reset"
  >
    <div ref="dialogBody" class="share-dialog">
      <section class="share-guide">
        <div class="share-guide-mark">享</div>
        <div>
          <h3>把微信里的快手商品分享，变成可编辑的商品草稿</h3>
          <p>直接粘贴从微信复制的快手纯文字商品分享、拼多多分享文字，或其中的公开商品链接。快手纯文字在服务端本地提取标题、参考价及文案信息；公开网页则读取页面真实返回的主图、详情图和视频。Windows 桌面还可在微信里打开快手商品小程序后，由本机插件读取窗口当前可见文本，并从本机微信缓存定位主图、详情图、视频地址，下载原文件到 Goods。结果只映射到商品表单，不会保存或发布商品。</p>
          <div class="share-boundary">
            <span>快手纯文字本地解析</span>
            <span>公开链接才访问网页</span>
            <span>不读取微信聊天记录</span>
            <span>不自动访问剪贴板</span>
            <span>私有小程序卡片不发起外网请求</span>
            <span>小程序窗口读取仅 Windows 桌面</span>
          </div>
        </div>
      </section>

      <section class="share-window-capture">
        <div class="share-window-copy">
          <h4>方式二 · 读取微信里已打开的快手商品小程序</h4>
          <p>先在微信「文件传输助手」点开快手商品卡片，停留在「快手短视频」小程序的商品详情页，再回到这里点击读取。仅支持运行后端的同一台 Windows 电脑上已登录的微信窗口；读取窗口可见文本，并从本机微信 WebView 缓存定位该商品的主图、详情图、视频原始地址，经快手 CDN 下载原文件到 Goods；不调用快手商品接口，也不读取聊天记录或剪贴板。</p>
          <div class="share-boundary">
            <span>不调用快手接口</span>
            <span>不读取聊天记录 / 剪贴板</span>
            <span>主图 / 详情图 / 视频下载原文件</span>
            <span>缓存媒体按当前店铺校验，仅作草稿</span>
          </div>
        </div>
        <el-button type="primary" plain :loading="capturing" :disabled="loading || capturing" @click="captureWindowProduct">
          {{ capturing ? '正在读取窗口…' : '读取已打开的快手商品' }}
        </el-button>
      </section>

      <label class="share-input-label" for="share-import-text">商品分享文案 / 纯文字口令 / 公开商品链接</label>
      <el-input
        id="share-import-text"
        v-model="text"
        type="textarea"
        :rows="5"
        maxlength="4000"
        show-word-limit
        resize="vertical"
        :disabled="loading || capturing"
        placeholder="例如：冬季加绒针织毛线帽 ￥7.58 好物推荐，已售300+，100%好评… 长按复制此条消息，打开【快手】查看商品详情…；也支持 https://mobile.yangkeduo.com/goods.html?goods_id=…"
        @keydown.ctrl.enter.prevent="resolveShare"
      />
      <div class="share-input-actions">
        <span>方式一：粘贴快手纯文字商品分享（本地解析）或混排公开链接；每次读取 1 件商品。Ctrl + Enter 可快速读取。</span>
        <div>
          <el-button :disabled="loading || capturing || !text" @click="text = ''">清空</el-button>
          <el-button type="primary" :loading="loading" :disabled="capturing || !text.trim()" @click="resolveShare">
            {{ loading ? '正在识别商品分享…' : '读取商品信息' }}
          </el-button>
        </div>
      </div>

      <section v-if="result && !result.success" class="share-issue" :data-status="result.status" role="alert">
        <div class="share-issue-icon">!</div>
        <div class="share-issue-body">
          <div class="share-issue-title">
            <strong>{{ statusTitles[result.status] }}</strong>
            <code>{{ result.status }}</code>
          </div>
          <p>{{ result.message }}</p>
          <p class="share-issue-guidance">{{ guidance }}</p>
        </div>
      </section>

      <section v-if="result?.success && product" class="share-result">
        <div class="share-result-head">
          <span class="share-result-badge">{{ windowCapture ? '已读取小程序窗口' : plainTextShare ? '已识别分享文案' : '读取成功' }}</span>
          <div>
            <h3>{{ product.title }}</h3>
            <p>{{ product.provider }} · {{ product.dataSource }}</p>
          </div>
          <el-tag effect="plain" round>{{ platformLabel }}</el-tag>
        </div>
        <div class="share-result-main">
          <el-image v-if="preview" class="share-result-cover" :src="preview" fit="cover">
            <template #error><div class="share-cover-fallback">暂无预览</div></template>
          </el-image>
          <div v-else class="share-result-cover share-cover-fallback">暂无预览</div>
          <div class="share-result-fields">
            <div><span>来源平台</span><strong>{{ platformLabel }}（{{ windowCapture ? '微信小程序窗口读取' : plainTextShare ? '纯文字本地解析' : '公开网页读取' }}）</strong></div>
            <div><span>商品 ID</span><strong>{{ product.externalId || '—' }}</strong></div>
            <div><span>店铺</span><strong>{{ product.shopName || '页面未提供' }}</strong></div>
            <div><span>参考价</span><strong>{{ product.price != null ? `¥${Number(product.price).toFixed(2)}` : '页面未提供，请手工填写' }}</strong></div>
            <div><span>分类 / 品牌</span><strong>{{ [product.categoryName, product.brand].filter(Boolean).join(' / ') || '页面未提供' }}</strong></div>
            <div v-if="windowCapture && assets.length === 0"><span>图片 / 视频</span><strong>{{ windowPageImageCount ? `页面轮播 ${windowPageImageCount} 张，未抓取文件` : '未抓取图片 / 视频文件' }}</strong></div>
            <div v-else><span>图片 / 视频</span><strong>{{ images.length }} 张图片 · {{ videos.length }} 个视频</strong></div>
            <div v-if="plainTextShare"><span>文案信息</span><strong>{{ plainTextHighlights || '文案未标明销量或好评率' }}</strong></div>
            <div v-if="windowCapture"><span>页面数据</span><strong>{{ windowCaptureHighlights || '页面未显示销量或好评率' }}</strong></div>
          </div>
        </div>
        <p v-if="product.description" class="share-result-desc">{{ product.description }}</p>
        <div v-if="product.goodsFolder" class="share-goods-saved">
          <strong>素材已保存到 Goods/{{ product.goodsFolder }}/</strong>
          <span>已真实下载主图 {{ images.filter((item) => item.role === 'MAIN').length }} 张、详情图 {{ images.filter((item) => item.role === 'DETAIL').length }} 张、视频 {{ videos.length }} 个；应用后可在新建表单中继续核对或替换。</span>
        </div>
        <div v-else class="share-result-note">{{ windowCapture ? '这是从微信内快手小程序窗口读取的可见文本；本次未能从本机微信缓存定位并下载该商品的媒体文件，未生成 Goods 素材。应用后会带入标题、参考价、店铺、描述/卖点、商品编号与属性；请在表单补充主图、详情图、SKU、库存与类目后再保存。' : plainTextShare ? '这是纯文字分享，不包含图片、视频地址或商品编号，也没有生成 Goods 素材。应用后会带入已识别的标题、参考价与文案信息；请在表单补充主图、详情图、SKU 与库存后再保存。' : '未生成本地 Goods 素材。应用表单时会保留页面返回的公开素材地址，请核对后再保存。' }}</div>
        <div v-if="product.downloadWarnings?.length || product.warnings?.length || result.message" class="share-result-message">
          <p v-if="result.message">{{ result.message }}</p>
          <p v-for="warning in product.warnings" :key="warning" class="share-warning">{{ warning }}</p>
          <p v-for="warning in product.downloadWarnings" :key="warning" class="share-warning">{{ warning }}</p>
        </div>
        <p v-if="localTextOnly && props.editing" class="share-result-note">当前正在编辑已有商品：纯文字分享或小程序窗口读取不含可下载素材，不能更新已有商品的宣传素材。请取消此窗口，回到商品仓库点击「新建商品」后再导入；已有商品可继续使用公开商品链接采集图片或视频。</p>
        <p class="share-disclaimer">{{ windowCapture ? '标题、参考价、店铺、销量与属性来自小程序页面当前可见文本（本地 UI Automation），未调用快手官方接口，可能与实际下单页有差异；主图/详情图/视频来自本机微信 WebView 缓存的快手 CDN 原文件，仅在定位与下载成功时出现，顺序以缓存为准；请核对后保存。缺失的 SKU 规格/条码/库存、类目和平台规格不会自动补造。' : plainTextShare ? '标题、参考价与文案信息来自本地解析，未经平台页面复核；尾部口令不会保存。缺失的图片、SKU、库存、类目和平台规格不会自动补造。' : '价格、标题、图片均来自实际读取结果；缺失的 SKU、库存、平台规格不会自动补造。来源商品信息仅作为草稿参考，请在商品表单核对后保存。' }}</p>
      </section>
    </div>
    <template #footer>
      <el-button :disabled="loading || capturing" @click="close">取消</el-button>
      <el-button v-if="result?.success" type="primary" :disabled="loading || capturing || !result.product || (props.editing && localTextOnly)" @click="applyResolved">
        {{ props.editing ? '更新当前商品素材' : '应用到新建商品表单' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.share-import-dialog :deep(.el-dialog__header) {
  padding: 22px 26px 12px;
  margin-right: 0;
}
.share-import-dialog :deep(.el-dialog__title) {
  font-size: 19px;
  font-weight: 750;
  color: #17203f;
}
.share-import-dialog :deep(.el-dialog__body) {
  padding: 8px 26px 14px;
}
.share-import-dialog :deep(.el-dialog__footer) {
  padding: 12px 26px 20px;
  border-top: 1px solid #eef0f7;
}
.share-dialog {
  max-height: 69vh;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 2px 1px;
}
.share-guide {
  display: flex;
  gap: 14px;
  padding: 16px 18px;
  border: 1px solid #ddd9ff;
  border-radius: 14px;
  background: linear-gradient(115deg, #f6f3ff 0%, #f5f8ff 100%);
}
.share-guide-mark {
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 11px;
  display: grid;
  place-items: center;
  color: #fff;
  font-weight: 800;
  background: linear-gradient(140deg, #7869f5, #4e60df);
  box-shadow: 0 6px 14px rgba(92, 86, 220, 0.22);
}
.share-guide h3 {
  margin: 0 0 6px;
  font-size: 15px;
  color: #1f2853;
}
.share-guide p {
  margin: 0;
  color: #566080;
  line-height: 1.75;
  font-size: 13px;
}
.share-boundary {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-top: 10px;
}
.share-boundary span {
  padding: 3px 9px;
  border: 1px solid #d9dff8;
  border-radius: 99px;
  color: #40528d;
  background: rgba(255, 255, 255, 0.72);
  font-size: 12px;
}
.share-window-capture {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 18px;
  border: 1px solid #bfe3d8;
  border-radius: 14px;
  background: linear-gradient(115deg, #f0fbf7 0%, #f5faff 100%);
}
.share-window-copy {
  min-width: 0;
}
.share-window-copy h4 {
  margin: 0 0 5px;
  font-size: 14px;
  color: #164c47;
}
.share-window-copy p {
  margin: 0;
  color: #4f6a70;
  line-height: 1.7;
  font-size: 12.5px;
}
.share-window-copy .share-boundary {
  margin-top: 8px;
}
.share-window-copy .share-boundary span {
  border-color: #c5e6df;
  color: #2b6560;
}
.share-window-capture > .el-button {
  flex: none;
}
.share-input-label {
  margin-bottom: -6px;
  color: #303b62;
  font-size: 13px;
  font-weight: 650;
}
.share-input-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.share-input-actions > span {
  color: #7a849f;
  font-size: 12px;
}
.share-input-actions > div {
  display: flex;
  gap: 8px;
  margin-left: auto;
}
.share-issue {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  padding: 14px 16px;
  border: 1px solid #ffd9a7;
  border-radius: 13px;
  background: #fffaf0;
}
.share-issue[data-status="NEEDS_AUTH"],
.share-issue[data-status="CONTENT_UNAVAILABLE"],
.share-issue[data-status="RATE_LIMITED"],
.share-issue[data-status="UPSTREAM_CHANGED"] {
  border-color: #ffd3dc;
  background: #fff7f8;
}
.share-issue-icon {
  flex: none;
  width: 23px;
  height: 23px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #fff;
  background: #ed9a32;
  font-family: Georgia, serif;
  font-weight: 800;
}
.share-issue[data-status="NEEDS_AUTH"] .share-issue-icon,
.share-issue[data-status="CONTENT_UNAVAILABLE"] .share-issue-icon,
.share-issue[data-status="RATE_LIMITED"] .share-issue-icon,
.share-issue[data-status="UPSTREAM_CHANGED"] .share-issue-icon {
  background: #e26a7c;
}
.share-issue-body {
  min-width: 0;
}
.share-issue-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 9px;
  color: #7b4a0e;
}
.share-issue-title code {
  padding: 2px 7px;
  border-radius: 5px;
  color: #916c40;
  background: #fff0d7;
  font-size: 11px;
  letter-spacing: 0.3px;
}
.share-issue[data-status="NEEDS_AUTH"] .share-issue-title,
.share-issue[data-status="CONTENT_UNAVAILABLE"] .share-issue-title,
.share-issue[data-status="RATE_LIMITED"] .share-issue-title,
.share-issue[data-status="UPSTREAM_CHANGED"] .share-issue-title {
  color: #9e3448;
}
.share-issue p {
  margin: 7px 0 0;
  color: #6c4c28;
  line-height: 1.7;
  font-size: 13px;
  word-break: break-word;
}
.share-issue[data-status="NEEDS_AUTH"] p,
.share-issue[data-status="CONTENT_UNAVAILABLE"] p,
.share-issue[data-status="RATE_LIMITED"] p,
.share-issue[data-status="UPSTREAM_CHANGED"] p {
  color: #7e4450;
}
.share-issue .share-issue-guidance {
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px dashed rgba(157, 110, 54, 0.24);
  font-weight: 500;
}
.share-result {
  border: 1px solid #dce6f6;
  border-radius: 15px;
  padding: 16px;
  background: #fff;
  box-shadow: 0 6px 22px rgba(48, 70, 130, 0.06);
}
.share-result-head {
  display: flex;
  align-items: flex-start;
  gap: 11px;
}
.share-result-badge {
  flex: none;
  margin-top: 2px;
  padding: 3px 8px;
  border-radius: 6px;
  color: #157153;
  background: #e5f8ef;
  font-size: 12px;
  font-weight: 650;
}
.share-result-head h3 {
  margin: 0 0 4px;
  font-size: 16px;
  line-height: 1.5;
  color: #192346;
  word-break: break-word;
}
.share-result-head p {
  margin: 0;
  color: #7b86a0;
  font-size: 12px;
}
.share-result-head .el-tag {
  margin-left: auto;
  flex: none;
}
.share-result-main {
  display: flex;
  gap: 16px;
  margin-top: 14px;
}
.share-result-cover {
  flex: none;
  width: 116px;
  height: 116px;
  border-radius: 11px;
  overflow: hidden;
  background: #f1f4fb;
}
.share-cover-fallback {
  display: grid;
  place-items: center;
  color: #8793ad;
  font-size: 12px;
  height: 116px;
}
.share-result-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 18px;
  flex: 1;
  min-width: 0;
}
.share-result-fields div {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}
.share-result-fields span {
  color: #8792ac;
  font-size: 12px;
}
.share-result-fields strong {
  color: #2d385a;
  font-size: 13px;
  font-weight: 600;
  line-height: 1.5;
  word-break: break-word;
}
.share-result-desc {
  margin: 12px 0 0;
  color: #5e6b89;
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 58px;
  overflow: hidden;
}
.share-goods-saved {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 12px;
  padding: 10px 12px;
  border: 1px solid #d4eee2;
  border-radius: 9px;
  background: #f2fbf7;
  color: #23715a;
  line-height: 1.65;
  font-size: 12px;
  word-break: break-word;
}
.share-goods-saved strong {
  font-weight: 650;
}
.share-result-note,
.share-result-message {
  margin-top: 10px;
  color: #687590;
  font-size: 12px;
  line-height: 1.65;
}
.share-result-message p {
  margin: 4px 0 0;
}
.share-warning {
  color: #a06625;
}
.share-disclaimer {
  margin: 12px 0 0;
  color: #919ab0;
  font-size: 12px;
  line-height: 1.6;
}
@media (max-width: 620px) {
  .share-window-capture {
    align-items: stretch;
    flex-direction: column;
  }
  .share-result-main {
    flex-direction: column;
  }
  .share-result-cover {
    width: 96px;
    height: 96px;
  }
}
</style>
