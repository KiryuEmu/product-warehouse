<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Collection,
  Connection,
  Delete,
  Goods,
  MagicStick,
  Picture,
  Plus,
  Promotion,
  Refresh,
  Search,
  UploadFilled,
  VideoCamera,
} from '@element-plus/icons-vue'
import { productApi } from '@/api/product'
import { mediaApi } from '@/api/media'
import { shopApi } from '@/api/shop'
import { taskApi } from '@/api/task'
import { userApi } from '@/api/user'
import { distributionApi } from '@/api/distribution'
import AiGenerateDialog from '@/components/AiGenerateDialog.vue'
import HotCollectDialog from '@/components/HotCollectDialog.vue'
import WechatShareImportDialog from '@/components/WechatShareImportDialog.vue'
import SendProductsDialog from '@/components/SendProductsDialog.vue'
import WechatProductFields from '@/components/WechatProductFields.vue'
import WechatSyncStatusCard from '@/components/WechatSyncStatusCard.vue'
import { useAuthStore } from '@/stores/auth'
import { useNetworkStore } from '@/stores/network'
import type {
  DistributionBatchResult,
  HotLinkProduct,
  HotSearchItem,
  PlatformSpecGroup,
  PlatformType,
  ProductDetail,
  ProductPayload,
  ProductSkuPayload,
  ProductStatus,
  ProductSummary,
  Shop,
  TaskBatchResult,
  UserSummary,
  WechatProductInfo,
} from '@/api/types'
import {
  formatDateTime,
  formatPrice,
  platformLabel,
  platformTone,
  productStatusLabel,
  productStatusLabels,
  productStatusTone,
  roleLabel,
  taskStatusLabel,
} from '@/utils/dict'
import {
  clearValidationHighlight,
  focusValidationIssue,
  highlightValidationIssues,
  mapBackendValidationMessage,
  validationIssue,
  type BackendValidationContext,
  type ValidationIssue,
} from '@/utils/validationFocus'

type TargetMode = 'PUBLISH' | 'DELIST'

interface SkuFormRow {
  skuCode: string
  name: string
  price: number | undefined
  stock: number | undefined
  attributesText: string
  wechatBarcode: string
  wechatImage: string
}

interface SpecGroupForm {
  name: string
  valuesText: string
}

type PlatformSpecsForm = Record<PlatformType, SpecGroupForm[]>

const PLATFORMS: PlatformType[] = ['DOUYIN', 'WECHAT', 'KUAISHOU']

function emptySpecs(): PlatformSpecsForm {
  return { DOUYIN: [], WECHAT: [], KUAISHOU: [] }
}

function emptyWechatForm() {
  return {
    title: '',
    shortTitle: '',
    headImagesText: '',
    descriptionImagesText: '',
    desc: '',
    categoryIds: ['', '', ''] as string[],
    attributes: [] as Array<{ key: string; value: string }>,
    saleAttributes: [] as Array<{ key: string; value: string }>,
    extraServices: {} as Record<string, string>,
    sourceShopId: undefined as number | undefined,
    brandId: '',
    deliverMethod: 0,
    deliverAcctTypes: [3] as number[],
    freightTemplateId: '',
    weightGrams: undefined as number | undefined,
    sevenDayReturn: 0,
    freightInsurance: 0,
    damageGuarantee: false,
    fakeOnePayThree: false,
    exchangeSupport: false,
    onsiteInstallation: false,
    afterSalesDesc: '',
    limitedPeriodType: 0,
    limitedBuyNum: undefined as number | undefined,
    afterSaleAddressId: '',
    hideInWindow: 0,
  }
}

type WechatForm = ReturnType<typeof emptyWechatForm>

interface ProductForm {
  title: string
  listingTitle: string
  listingQuantity: number | undefined
  stockCode: string
  subtitle: string
  categoryName: string
  brand: string
  mainImageUrl: string
  promoVideoUrl: string
  description: string
  status: ProductStatus
  listingPlatform: PlatformType | null
  imagesText: string
  attributesText: string
  platformSpecs: PlatformSpecsForm
  sourcePlatform: PlatformType | null
  sourceProductId: string | null
  wechat: WechatForm
  skus: SkuFormRow[]
}

/** 官方链接解析或关键词查找返回的商品：共用新建/编辑表单映射。 */
type CollectibleProduct = HotLinkProduct | HotSearchItem

const auth = useAuthStore()
const network = useNetworkStore()
const route = useRoute()
const router = useRouter()

const loading = ref(false)
const items = ref<ProductSummary[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const filters = reactive<{ keyword: string; status: ProductStatus | '' }>({
  keyword: '',
  status: '',
})
const deletingId = ref<number | null>(null)
const copyingId = ref<number | null>(null)
const tableRef = ref<{ clearSelection: () => void } | null>(null)
const selectedProducts = ref<ProductSummary[]>([])
const canDistribute = computed(() => auth.hasPerm('product:distribute'))
const canSendNetwork = computed(() => network.initialized && auth.hasPerm('product:write'))
const canSelectProducts = computed(() => canDistribute.value || canSendNetwork.value)
const selectedProductIds = computed(() => selectedProducts.value.map((item) => item.id))
const sendVisible = ref(false)
/** Inline, non-modal outbox tracker; set after a single save or by viewing a row. */
const syncTracker = ref<{ productId: number; productTitle: string } | null>(null)

const productStatusOptions = (Object.keys(productStatusLabels) as ProductStatus[]).map((value) => ({
  value,
  label: productStatusLabels[value],
}))

const hasAnyAction = computed(
  () =>
    auth.hasPerm('product:publish') ||
    auth.hasPerm('product:write') ||
    auth.hasPerm('product:delete') ||
    canDistribute.value ||
    canSendNetwork.value,
)

function handleSelectionChange(rows: ProductSummary[]) {
  selectedProducts.value = rows
}

function openSyncTracker(row: Pick<ProductSummary, 'id' | 'title'>) {
  syncTracker.value = { productId: row.id, productTitle: row.title }
}

function isRowDistributable(row: ProductSummary): boolean {
  return row.status !== 'ARCHIVED'
}

// ── 列表 ────────────────────────────────────────────────
async function load() {
  loading.value = true
  try {
    const result = await productApi.list({
      page: page.value - 1,
      size: size.value,
      keyword: filters.keyword.trim() || undefined,
      status: filters.status || undefined,
    })
    items.value = result.items
    total.value = result.totalElements
    tableRef.value?.clearSelection()
    selectedProducts.value = []
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载商品列表失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  page.value = 1
  void load()
}

function resetFilters() {
  filters.keyword = ''
  filters.status = ''
  handleSearch()
}

function handleSizeChange() {
  page.value = 1
  void load()
}

function priceRange(row: ProductSummary): string {
  if (row.minPrice == null) return '—'
  if (row.maxPrice == null || row.maxPrice === row.minPrice) return formatPrice(row.minPrice)
  return `${formatPrice(row.minPrice)} ~ ${formatPrice(row.maxPrice)}`
}

async function handleDelete(row: ProductSummary) {
  if (deletingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定删除商品「${row.title}」吗？删除后不可恢复；已同步微信小店的商品会先删除远端商品，有进行中的发布/下架任务时不能删除。`,
      '删除商品',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    await productApi.remove(row.id)
    ElMessage.success('商品已删除')
    if (items.value.length === 1 && page.value > 1) page.value -= 1
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除商品失败')
  } finally {
    deletingId.value = null
  }
}

// ── 新建 / 编辑表单 ─────────────────────────────────────
const formVisible = ref(false)
const formSubmitting = ref(false)
const editingId = ref<number | null>(null)
const wechatFieldsRef = ref<InstanceType<typeof WechatProductFields> | null>(null)
const editLoadingId = ref<number | null>(null)
const validationIssues = ref<ValidationIssue[]>([])
/** Client issues are re-checked on every edit; server issues stay until the next save. */
let validationOrigin: 'client' | 'server' | null = null

function setValidationIssues(issues: ValidationIssue[], origin: 'client' | 'server') {
  validationIssues.value = issues
  validationOrigin = issues.length ? origin : null
  highlightValidationIssues(issues)
}

function clearValidationIssues() {
  validationOrigin = null
  if (validationIssues.value.length) validationIssues.value = []
  clearValidationHighlight()
}

function showValidationIssue(issue: ValidationIssue) {
  setValidationIssues([issue], 'client')
  warn(issue.message)
  void nextTick(() => {
    focusValidationIssue(issue)
  })
}

function locateValidationIssue(issue: ValidationIssue) {
  void nextTick(() => {
    focusValidationIssue(issue)
  })
}

function backendValidationContext(): BackendValidationContext {
  return {
    skus: form.skus.map((sku) => ({
      skuCode: sku.skuCode,
      name: sku.name,
      price: sku.price,
      stock: sku.stock,
    })),
    platformSpecs: Object.fromEntries(
      PLATFORMS.map((platform) => [platform, form.platformSpecs[platform] ?? []]),
    ),
    platformLabels: Object.fromEntries(
      PLATFORMS.map((platform) => [platform, platformLabel(platform)]),
    ),
    wechat: {
      attributes: form.wechat.attributes.map((row) => ({ key: row.key, value: row.value })),
      saleAttributes: form.wechat.saleAttributes.map((row) => ({ key: row.key, value: row.value })),
      extraServices: { ...form.wechat.extraServices },
    },
  }
}

function emptySku(): SkuFormRow {
  return {
    skuCode: '',
    name: '',
    price: undefined,
    stock: undefined,
    attributesText: '',
    wechatBarcode: '',
    wechatImage: '',
  }
}

function createEmptyForm(): ProductForm {
  return {
    title: '',
    listingTitle: '',
    listingQuantity: 100,
    stockCode: '',
    subtitle: '',
    categoryName: '',
    brand: '',
    mainImageUrl: '',
    promoVideoUrl: '',
    description: '',
    status: 'DRAFT',
    listingPlatform: null,
    imagesText: '',
    attributesText: '',
    platformSpecs: emptySpecs(),
    sourcePlatform: null,
    sourceProductId: null,
    wechat: emptyWechatForm(),
    skus: [emptySku()],
  }
}

const form = reactive<ProductForm>(createEmptyForm())

function resetForm() {
  editingId.value = null
  clearValidationIssues()
  Object.assign(form, createEmptyForm())
}

const collectBatchRemaining = ref<CollectibleProduct[]>([])
const collectBatchTotal = ref(0)
const collectBatchSaved = ref(0)
const collectBatchSkipped = ref(0)
const collectBatchCurrent = computed(() => collectBatchRemaining.value[0] ?? null)
// While a batch is open, refresh the hidden table only once when the dialog closes.
let collectBatchRefreshPending = false
const collectBatchPosition = computed(
  () => collectBatchSaved.value + collectBatchSkipped.value + 1,
)
const collectBatchActive = computed(
  () => editingId.value === null && collectBatchRemaining.value.length > 0,
)

function clearCollectBatch() {
  collectBatchRemaining.value = []
  collectBatchTotal.value = 0
  collectBatchSaved.value = 0
  collectBatchSkipped.value = 0
}

function toWechatForm(info?: WechatProductInfo | null): WechatForm {
  const base = emptyWechatForm()
  if (!info) return base
  const categories = info.categoryIds ?? []
  return {
    ...base,
    title: info.title ?? '',
    shortTitle: info.shortTitle ?? '',
    headImagesText: (info.headImages ?? []).join('\n'),
    descriptionImagesText: (info.descriptionImages ?? []).join('\n'),
    desc: info.desc ?? '',
    categoryIds: [...categories],
    attributes: Object.entries(info.attributes ?? {}).map(([key, value]) => ({ key, value: String(value) })),
    saleAttributes: Object.entries(info.saleAttributes ?? {}).map(([key, value]) => ({ key, value: String(value) })),
    extraServices: { ...(info.extraServices ?? {}) },
    sourceShopId: info.sourceShopId,
    brandId: info.brandId ?? '',
    deliverMethod: info.deliverMethod ?? 0,
    deliverAcctTypes: info.deliverAcctTypes?.length ? [...info.deliverAcctTypes] : [3],
    freightTemplateId: info.freightTemplateId ?? '',
    weightGrams: info.weightGrams ?? undefined,
    sevenDayReturn: info.sevenDayReturn ?? 0,
    freightInsurance: info.freightInsurance ?? 0,
    damageGuarantee: info.damageGuarantee ?? false,
    fakeOnePayThree: info.fakeOnePayThree ?? false,
    exchangeSupport: info.exchangeSupport ?? false,
    onsiteInstallation: info.onsiteInstallation ?? false,
    afterSalesDesc: info.afterSalesDesc ?? '',
    limitedPeriodType: info.limitedPeriodType ?? 0,
    limitedBuyNum: info.limitedBuyNum ?? undefined,
    afterSaleAddressId: info.afterSaleAddressId ?? '',
    hideInWindow: info.hideInWindow ?? 0,
  }
}

function onFormClosed() {
  const refresh = collectBatchRefreshPending
  collectBatchRefreshPending = false
  resetForm()
  clearCollectBatch()
  if (refresh) void load()
}

function openCreate() {
  resetForm()
  clearCollectBatch()
  formVisible.value = true
}

async function openEdit(row: Pick<ProductSummary, 'id'>) {
  if (editLoadingId.value !== null) return
  clearCollectBatch()
  editLoadingId.value = row.id
  try {
    const detail = await productApi.get(row.id)
    editingId.value = detail.id
    form.title = detail.title
    form.listingTitle = detail.listingTitle ?? ''
    form.listingQuantity = detail.listingQuantity
    form.stockCode = detail.stockCode ?? ''
    form.subtitle = detail.subtitle ?? ''
    form.categoryName = detail.categoryName ?? ''
    form.brand = detail.brand ?? ''
    form.mainImageUrl = detail.mainImageUrl ?? ''
    form.promoVideoUrl = detail.promoVideoUrl ?? ''
    form.description = detail.description ?? ''
    form.status = detail.status
    form.listingPlatform = detail.listingPlatform ?? null
    form.imagesText = detail.images.join('\n')
    form.attributesText =
      detail.attributes && Object.keys(detail.attributes).length
        ? JSON.stringify(detail.attributes, null, 2)
        : ''
    const specs = emptySpecs()
    for (const platform of PLATFORMS) {
      specs[platform] = (detail.platformSpecs?.[platform] ?? []).map((group) => ({
        name: group.name,
        valuesText: group.values.join('，'),
      }))
    }
    form.platformSpecs = specs
    form.sourcePlatform = detail.sourcePlatform
    form.sourceProductId = detail.sourceProductId
    form.wechat = toWechatForm(detail.wechatInfo)
    form.skus = detail.skus.map((sku) => ({
      skuCode: sku.skuCode,
      name: sku.name,
      price: Number(sku.price),
      stock: sku.stock,
      attributesText:
        sku.attributes && Object.keys(sku.attributes).length
          ? JSON.stringify(sku.attributes, null, 2)
          : '',
      wechatBarcode: detail.wechatInfo?.skuBarcodes?.[sku.skuCode] ?? '',
      wechatImage: detail.wechatInfo?.skuImages?.[sku.skuCode] ?? '',
    }))
    clearValidationIssues()
    formVisible.value = true
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载商品详情失败')
  } finally {
    editLoadingId.value = null
  }
}

async function handleCopyLocal(row: ProductSummary) {
  if (copyingId.value !== null || editLoadingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `将「${row.title}」复制为您自己的本地草稿？\n商品内容、SKU 与媒体地址会复制到新商品；原商品及下发关系不变，发布/上架记录与微信同步状态不会复制。`,
      '复制为本地商品',
      { type: 'info', confirmButtonText: '复制为本地草稿', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  copyingId.value = row.id
  try {
    const copied = await productApi.copyLocal(row.id)
    ElMessage.success(`已复制为本地草稿 ${copied.productNo}，现在可修改并保存`)
    await load()
    await openEdit(copied)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '复制为本地商品失败')
  } finally {
    copyingId.value = null
  }
}

// ── 媒体上传 / AI 工坊 / 热门采集 ───────────────────────
const mainImageInput = ref<HTMLInputElement | null>(null)
const imageInput = ref<HTMLInputElement | null>(null)
const videoInput = ref<HTMLInputElement | null>(null)
const uploadingField = ref<'' | 'main' | 'gallery' | 'video'>('')
const uploadingSkuImage = ref<number | null>(null)
const aiVisible = ref(false)
const hotVisible = ref(false)
const shareImportVisible = ref(false)
const IMAGE_MAX_BYTES = 10 * 1024 * 1024
const VIDEO_MAX_BYTES = 200 * 1024 * 1024

function galleryLines(): string[] {
  return form.imagesText
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
}

const wechatFallbackImages = computed(() => {
  const main = form.mainImageUrl.trim()
  return [...new Set([...(main ? [main] : []), ...galleryLines()])]
})

function chooseSkuImage(index: number) {
  if (uploadingSkuImage.value !== null) return
  const input = document.createElement('input')
  input.type = 'file'
  input.accept = 'image/jpeg,image/png,image/bmp,image/webp'
  input.onchange = async () => {
    const file = input.files?.[0]
    if (!file) return
    if (file.size > IMAGE_MAX_BYTES) {
      ElMessage.warning('微信规格图不能超过 10MB')
      return
    }
    uploadingSkuImage.value = index
    try {
      const result = await mediaApi.upload(file)
      form.skus[index].wechatImage = result.url
      ElMessage.success('微信规格图已上传')
    } catch (error) {
      ElMessage.error(error instanceof Error ? error.message : '规格图上传失败')
    } finally {
      uploadingSkuImage.value = null
    }
  }
  input.click()
}

async function handleFileChange(event: Event, field: 'main' | 'gallery' | 'video') {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  const clear = () => {
    input.value = ''
  }
  if (field === 'video') {
    if (!file.type.startsWith('video/')) {
      warn('请选择视频文件（抖音、微信、快手使用 MP4 / WebM 等格式）')
      clear()
      return
    }
    if (file.size > VIDEO_MAX_BYTES) {
      warn('宣传视频不能超过 200MB')
      clear()
      return
    }
  } else {
    if (!file.type.startsWith('image/')) {
      warn('请选择图片文件（JPG / PNG / WebP / GIF）')
      clear()
      return
    }
    if (file.size > IMAGE_MAX_BYTES) {
      warn('单张图片不能超过 10MB')
      clear()
      return
    }
    if (field === 'gallery' && galleryLines().length >= 20) {
      warn('商品图片最多 20 张')
      clear()
      return
    }
  }
  if (uploadingField.value !== '') return
  uploadingField.value = field
  try {
    const result = await mediaApi.upload(file)
    if (field === 'main') {
      form.mainImageUrl = result.url
    } else if (field === 'video') {
      form.promoVideoUrl = result.url
    } else {
      const lines = galleryLines()
      if (lines.length >= 20) {
        warn('商品图片最多 20 张')
      } else {
        lines.push(result.url)
        form.imagesText = lines.join('\n')
      }
    }
    ElMessage.success('上传成功')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '文件上传失败')
  } finally {
    uploadingField.value = ''
    input.value = ''
  }
}

function onMainImageFile(event: Event) {
  void handleFileChange(event, 'main')
}

function onImageFile(event: Event) {
  void handleFileChange(event, 'gallery')
}

function onVideoFile(event: Event) {
  void handleFileChange(event, 'video')
}

function applyAi(result: { kind: 'IMAGE' | 'VIDEO'; url: string }) {
  if (result.kind === 'IMAGE') {
    form.mainImageUrl = result.url
    ElMessage.success('AI 图片已应用到商品主图')
  } else {
    form.promoVideoUrl = result.url
    ElMessage.success('AI 视频已应用到宣传视频')
  }
}

function sourcePlatformFor(candidate: CollectibleProduct): PlatformType | null {
  if (candidate.platform === 'PINDUODUO') return null
  return candidate.platform
}

function applyCandidateFields(candidate: CollectibleProduct, editing: boolean) {
  const assets = candidate.assets ?? []
  const images = assets.filter((asset) => asset.kind === 'IMAGE')
  const videos = assets.filter((asset) => asset.kind === 'VIDEO')
  const localMain = images.find((asset) => asset.role === 'MAIN') ?? images[0]
  const localDetails = images.filter((asset) => asset !== localMain).map((asset) => asset.url)
  if (!editing) {
    form.title = candidate.title
    form.listingTitle = candidate.listingTitle
    form.categoryName = candidate.categoryName ?? ''
    form.brand = candidate.brand ?? ''
    form.description = candidate.description ?? ''
  }
  form.mainImageUrl = localMain?.url ?? candidate.mainImageUrl ?? ''
  form.promoVideoUrl = videos[0]?.url ?? candidate.videoUrls?.[0] ?? ''
  form.imagesText = localMain
    ? localDetails.join('\n')
      : candidate.detailImages
          .filter((url) => url !== candidate.mainImageUrl)
          .join('\n')
  // 将 Goods 中下载的主图/详情图直接带入微信小店字段，避免运营再次手选。
  const importedImages = [
    ...new Set(
      (localMain
        ? [localMain.url, ...localDetails]
        : [candidate.mainImageUrl, ...candidate.detailImages]
      ).filter((url): url is string => Boolean(url)),
    ),
  ]
  form.wechat.headImagesText = importedImages.slice(0, 9).join('\n')
  form.wechat.descriptionImagesText = importedImages.slice(0, 50).join('\n')
  if (!editing) {
    form.attributesText = Object.keys(candidate.attributes ?? {}).length
      ? JSON.stringify(candidate.attributes, null, 2)
      : ''
    form.status = 'READY'
    form.sourcePlatform = sourcePlatformFor(candidate)
    form.sourceProductId = candidate.externalId || null
    form.platformSpecs = emptySpecs()
    // 官方商品页只公开部分字段：不复用演示规格/SKU，价格缺失时留给运营补录。
    form.skus = [{ ...emptySku(), price: candidate.price ?? undefined }]
  }
}

function fillNewFormWithCandidate(candidate: CollectibleProduct) {
  Object.assign(form, createEmptyForm())
  applyCandidateFields(candidate, false)
  clearValidationIssues()
  formVisible.value = true
}

function applyOfficialLink(candidate: HotLinkProduct) {
  const editing = editingId.value !== null
  const plainTextShare = candidate.dataSource?.includes('纯文字分享') === true
  const windowCaptureShare = candidate.dataSource?.includes('小程序窗口') === true
  const localNoMedia = plainTextShare || (windowCaptureShare && (candidate.assets?.length ?? 0) === 0)
  if (editing && localNoMedia) {
    ElMessage.warning('纯文字分享或本次窗口读取没有可下载素材，不能更新已有商品素材；请用于新建商品或先成功下载素材')
    return
  }
  if (editing) applyCandidateFields(candidate, true)
  else fillNewFormWithCandidate(candidate)
  const assets = candidate.assets ?? []
  const images = assets.filter((asset) => asset.kind === 'IMAGE')
  const videos = assets.filter((asset) => asset.kind === 'VIDEO')
  ElMessage.success(
    assets.length
      ? `已下载 ${images.length} 张图片、${videos.length} 个视频到 Goods/${candidate.goodsFolder ?? ''}，${editing ? '并更新当前商品素材' : '并映射到商品表单'}`
      : editing
        ? '已更新当前商品素材，请核对后保存'
        : plainTextShare
          ? '已从快手纯文字分享带入标题、参考价与文案信息；未生成 Goods 素材，请补充图片、SKU、库存与规格后保存'
          : windowCaptureShare
            ? '已从微信内快手小程序窗口带入标题、参考价、店铺与属性；本次未抓取图片/视频，请补充素材、SKU、库存后保存'
            : '已映射官方商品页面信息，请核对并补充价格、库存与规格后保存',
  )
}

function applySearchBatch(items: HotSearchItem[]) {
  if (!items.length) return
  if (editingId.value !== null || formVisible.value) {
    ElMessage.warning('请先关闭当前商品表单，再使用关键词查找的批量采集')
    return
  }
  clearCollectBatch()
  collectBatchRemaining.value = [...items]
  collectBatchTotal.value = items.length
  fillNewFormWithCandidate(items[0])
  const downloadWarnings = [
    ...new Set(items.flatMap((item) => item.downloadWarnings ?? []).filter(Boolean)),
  ]
  if (downloadWarnings.length) {
    ElMessage.warning({
      message: `部分素材未能保存到 Goods：${downloadWarnings.slice(0, 2).join('；')}${downloadWarnings.length > 2 ? ` 等 ${downloadWarnings.length} 项` : ''}。可先核对表单中的图片/视频地址。`,
      duration: 8000,
    })
  }
  ElMessage.success(`已带入 ${items.length} 件商品：正在编辑第 1 件，创建成功后将自动载入下一件`)
}

function skipCollectBatchItem() {
  if (formSubmitting.value || !collectBatchRemaining.value.length) return
  const skippedTitle = collectBatchRemaining.value[0].title
  collectBatchSkipped.value += 1
  collectBatchRemaining.value = collectBatchRemaining.value.slice(1)
  if (collectBatchRemaining.value.length) {
    fillNewFormWithCandidate(collectBatchRemaining.value[0])
    ElMessage.info(`已跳过「${skippedTitle}」，载入本批次第 ${collectBatchPosition.value} / ${collectBatchTotal.value} 件`)
    return
  }
  const saved = collectBatchSaved.value
  const skipped = collectBatchSkipped.value
  clearCollectBatch()
  formVisible.value = false
  if (saved > 0) ElMessage.success(`批次处理完成：已创建 ${saved} 件商品，跳过 ${skipped} 件`)
  else ElMessage.info(`已跳过全部 ${skipped} 件商品，本批次未创建商品`)
}

function cancelForm() {
  if (formSubmitting.value) return
  if (collectBatchActive.value) {
    const saved = collectBatchSaved.value
    const remaining = collectBatchRemaining.value.length
    clearCollectBatch()
    ElMessage.info(`已退出批量采集：本批次已创建 ${saved} 件，其余 ${remaining} 件未保存`)
  }
  formVisible.value = false
}

function addSku() {
  if (form.skus.length >= 100) {
    ElMessage.warning('最多添加 100 个 SKU')
    return
  }
  form.skus.push(emptySku())
}

function removeSku(index: number) {
  if (form.skus.length <= 1) {
    ElMessage.warning('至少保留一个 SKU')
    return
  }
  form.skus.splice(index, 1)
}

function parseJsonObject(text: string, label: string): Record<string, unknown> {
  const trimmed = text.trim()
  if (!trimmed) return {}
  let parsed: unknown
  try {
    parsed = JSON.parse(trimmed)
  } catch {
    throw new Error(`${label}不是合法的 JSON`)
  }
  if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new Error(`${label}必须是 JSON 对象，例如 {"颜色":"红色"}`)
  }
  return parsed as Record<string, unknown>
}

function warn(message: string) {
  ElMessage.warning(message)
}

/** Validation error that already knows which field wrapper should receive focus. */
class ProductValidationError extends Error {
  readonly anchor: string

  constructor(message: string, anchor: string) {
    super(message)
    this.name = 'ProductValidationError'
    this.anchor = anchor
  }
}

function buildWechatInfo(
  skuBarcodes: Record<string, string>,
  skuImages: Record<string, string>,
): WechatProductInfo {
  const w = form.wechat
  const lines = (text: string) => text.split(/\r?\n/).map((line) => line.trim()).filter(Boolean)
  const headImages = [...new Set(lines(w.headImagesText))]
  if (headImages.length < 3 || headImages.length > 9) {
    throw new ProductValidationError(
      '微信小店商品主图需要 3 ~ 9 张不重复图片，请在「微信小店商品资料」中上传或带入',
      'wechat.headImagesText',
    )
  }
  const descriptionImages = [...new Set(lines(w.descriptionImagesText))]
  if (descriptionImages.length > 50) {
    throw new ProductValidationError('微信小店商品详情图最多 50 张', 'wechat.descriptionImagesText')
  }
  const categoryIds = w.categoryIds.map((id) => id.trim()).filter(Boolean)
  if (categoryIds.length < 1 || categoryIds.length > 10 || categoryIds.some((id) => !/^\d+$/.test(id))) {
    throw new ProductValidationError(
      '请选择微信小店完整类目到末级；类目 ID 必须是数字',
      'wechat.categoryIds',
    )
  }
  const title = w.title.trim()
  if (title.length > 60) throw new ProductValidationError('微信小店商品标题不能超过 60 字符', 'wechat.title')
  const shortTitle = w.shortTitle.trim()
  if (shortTitle.length > 20) {
    throw new ProductValidationError('微信小店商品短标题不能超过 20 字符', 'wechat.shortTitle')
  }
  const attributes: Record<string, string> = {}
  for (const [rowIndex, row] of w.attributes.entries()) {
    const key = row.key.trim()
    const value = row.value.trim()
    if (!key && !value) continue
    if (!key || !value) {
      throw new ProductValidationError(
        '微信商品参数的参数名与参数值需要同时填写',
        `wechat.attributes.${rowIndex}`,
      )
    }
    if (attributes[key] !== undefined) {
      throw new ProductValidationError(`微信商品参数「${key}」重复`, `wechat.attributes.${rowIndex}`)
    }
    attributes[key] = value
  }
  const saleAttributes: Record<string, string> = {}
  for (const [rowIndex, row] of (w.saleAttributes ?? []).entries()) {
    const key = row.key.trim()
    const value = row.value.trim()
    if (!key && !value) continue
    if (!key || !value) {
      throw new ProductValidationError(
        '微信销售属性的属性名与属性值需要同时填写',
        `wechat.saleAttributes.${rowIndex}`,
      )
    }
    if (saleAttributes[key] !== undefined) {
      throw new ProductValidationError(
        `微信销售属性「${key}」重复`,
        `wechat.saleAttributes.${rowIndex}`,
      )
    }
    saleAttributes[key] = value
  }
  const fixedExtraKeys = new Set([
    'seven_day_return',
    'freight_insurance',
    'damage_guarantee',
    'fake_one_pay_three',
    'exchange_support',
    'onsite_installation',
  ])
  const extraServices: Record<string, string> = {}
  for (const [key, rawValue] of Object.entries(w.extraServices ?? {})) {
    const value = String(rawValue ?? '').trim()
    if (!value || fixedExtraKeys.has(key)) continue
    if (!/^[a-z][a-z0-9_]{0,63}$/.test(key)) {
      throw new ProductValidationError(`微信额外服务参数名「${key}」不合法`, `wechat.extraServices.${key}`)
    }
    extraServices[key] = value
  }
  if (w.deliverMethod === 3) {
    if (!w.deliverAcctTypes.length) {
      throw new ProductValidationError(
        '发货方式为可选发货账号时，至少勾选一种账号类型',
        'wechat.deliverAcctTypes',
      )
    }
    if (w.deliverAcctTypes.some((type) => ![1, 2, 3, 4].includes(type))) {
      throw new ProductValidationError('微信发货账号类型不合法', 'wechat.deliverAcctTypes')
    }
  }
  const afterSaleAddressId = w.afterSaleAddressId.trim()
  if (afterSaleAddressId && !/^\d+$/.test(afterSaleAddressId)) {
    throw new ProductValidationError(
      '微信售后地址 ID 应为数字（来自微信小店地址管理）',
      'wechat.afterSaleAddressId',
    )
  }
  if (w.limitedPeriodType > 0) {
    if (w.limitedBuyNum == null || !Number.isInteger(w.limitedBuyNum) || w.limitedBuyNum < 1) {
      throw new ProductValidationError('设置限购周期时，限购数量必须为正整数', 'wechat.limitedBuyNum')
    }
  }
  return {
    title: title || undefined,
    shortTitle: shortTitle || undefined,
    headImages,
    descriptionImages,
    desc: w.desc.trim() || undefined,
    categoryIds,
    attributes,
    saleAttributes,
    extraServices,
    sourceShopId: w.sourceShopId,
    brandId: w.brandId.trim() || undefined,
    deliverMethod: w.deliverMethod,
    deliverAcctTypes: w.deliverMethod === 3 ? [...new Set(w.deliverAcctTypes)] : [3],
    freightTemplateId: w.freightTemplateId.trim() || undefined,
    weightGrams: w.weightGrams ?? null,
    sevenDayReturn: w.sevenDayReturn,
    freightInsurance: w.freightInsurance,
    damageGuarantee: w.damageGuarantee,
    fakeOnePayThree: w.fakeOnePayThree,
    exchangeSupport: w.exchangeSupport,
    onsiteInstallation: w.onsiteInstallation,
    afterSalesDesc: w.afterSalesDesc.trim() || undefined,
    limitedPeriodType: w.limitedPeriodType,
    limitedBuyNum: w.limitedPeriodType > 0 ? w.limitedBuyNum ?? null : null,
    afterSaleAddressId: afterSaleAddressId || null,
    hideInWindow: w.hideInWindow,
    skuBarcodes,
    skuImages,
  }
}

interface BuildValidatedPayloadResult {
  issue: ValidationIssue | null
  payload: ProductPayload | null
}

/**
 * Pure client-side validation + payload build for the product form. Every failure
 * carries a structured anchor pointing at the corresponding `data-validate-anchor`
 * wrapper, so callers can scroll/focus without parsing messages.
 */
function buildValidatedPayload(): BuildValidatedPayloadResult {
  const fail = (message: string, anchor: string): BuildValidatedPayloadResult => ({
    issue: validationIssue(message, anchor),
    payload: null,
  })

  const title = form.title.trim()
  if (!title) return fail('请输入仓库名称', 'product.title')
  const listingTitle = form.listingTitle.trim()
  if (!listingTitle) return fail('请输入上架名称', 'product.listingTitle')
  if (listingTitle.length > 255) return fail('上架名称不能超过 255 个字符', 'product.listingTitle')
  if (
    form.listingQuantity == null ||
    !Number.isFinite(form.listingQuantity) ||
    !Number.isInteger(form.listingQuantity) ||
    form.listingQuantity < 0 ||
    form.listingQuantity > 99999999
  ) {
    return fail('上架数量必须为 0 ~ 99999999 的整数', 'product.listingQuantity')
  }
  if (form.stockCode.trim().length > 128) {
    return fail('库存代码不能超过 128 个字符', 'product.stockCode')
  }
  if (form.mainImageUrl.trim().length > 1024) {
    return fail('主图地址不能超过 1024 个字符', 'product.mainImageUrl')
  }
  if (form.promoVideoUrl.trim().length > 1024) {
    return fail('宣传视频地址不能超过 1024 个字符', 'product.promoVideoUrl')
  }

  const images = form.imagesText
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
  if (images.length > 20) return fail('商品图片最多 20 张（每行一个链接）', 'product.imagesText')
  if (images.some((url) => url.length > 1024)) {
    return fail('单张商品图片链接长度不能超过 1024 个字符', 'product.imagesText')
  }

  let attributes: Record<string, unknown>
  try {
    attributes = parseJsonObject(form.attributesText, '商品属性')
  } catch (error) {
    return fail(
      error instanceof Error ? error.message : '商品属性 JSON 格式错误',
      'product.attributesText',
    )
  }

  if (form.skus.length === 0) return fail('至少需要一个 SKU', 'product.skus')

  const seenCodes = new Set<string>()
  const skus: ProductSkuPayload[] = []
  const skuBarcodes: Record<string, string> = {}
  const skuImages: Record<string, string> = {}
  let index = 0
  for (const row of form.skus) {
    index += 1
    const skuAnchor = (field: string) => `sku.${index - 1}.${field}`
    const skuCode = row.skuCode.trim()
    if (!skuCode) return fail(`第 ${index} 个 SKU 的 SKU 编码不能为空`, skuAnchor('skuCode'))
    if (skuCode.length > 64) {
      return fail(`第 ${index} 个 SKU 的 SKU 编码不能超过 64 个字符`, skuAnchor('skuCode'))
    }
    if (seenCodes.has(skuCode)) {
      return fail(`SKU 编码「${skuCode}」重复，请保持唯一`, skuAnchor('skuCode'))
    }
    seenCodes.add(skuCode)
    const skuName = row.name.trim()
    if (!skuName) return fail(`第 ${index} 个 SKU 的规格名称不能为空`, skuAnchor('name'))
    if (skuName.length > 255) {
      return fail(`第 ${index} 个 SKU 的规格名称不能超过 255 个字符`, skuAnchor('name'))
    }
    if (row.price == null || !Number.isFinite(row.price) || row.price < 0) {
      return fail(`第 ${index} 个 SKU 的价格不能为空且不能小于 0`, skuAnchor('price'))
    }
    if (
      row.stock == null ||
      !Number.isFinite(row.stock) ||
      row.stock < 0 ||
      !Number.isInteger(row.stock)
    ) {
      return fail(`第 ${index} 个 SKU 的库存必须是非负整数`, skuAnchor('stock'))
    }
    let skuAttributes: Record<string, unknown>
    try {
      skuAttributes = parseJsonObject(row.attributesText, `第 ${index} 个 SKU 的规格属性`)
    } catch (error) {
      return fail(
        error instanceof Error ? error.message : `第 ${index} 个 SKU 的属性格式错误`,
        skuAnchor('attributesText'),
      )
    }
    const barcode = row.wechatBarcode.trim()
    if (barcode.length > 64) {
      return fail(`第 ${index} 个 SKU 的微信商品条码不能超过 64 个字符`, skuAnchor('wechatBarcode'))
    }
    if (barcode) skuBarcodes[skuCode] = barcode
    const wechatImage = row.wechatImage.trim()
    if (wechatImage.length > 1024) {
      return fail(
        `第 ${index} 个 SKU 的微信规格图地址不能超过 1024 个字符`,
        skuAnchor('wechatImage'),
      )
    }
    if (wechatImage) skuImages[skuCode] = wechatImage
    skus.push({
      skuCode,
      name: skuName,
      price: Number(row.price),
      stock: Number(row.stock),
      attributes: skuAttributes,
    })
  }

  const ruleIssue = wechatFieldsRef.value?.validateRulesIssue?.()
  if (ruleIssue) return { issue: ruleIssue, payload: null }

  let wechatInfo: WechatProductInfo
  try {
    wechatInfo = buildWechatInfo(skuBarcodes, skuImages)
  } catch (error) {
    if (error instanceof ProductValidationError) {
      return { issue: validationIssue(error.message, error.anchor), payload: null }
    }
    return fail(error instanceof Error ? error.message : '微信小店商品资料校验失败', '')
  }

  const platformSpecs: Partial<Record<PlatformType, PlatformSpecGroup[]>> = {}
  for (const platform of PLATFORMS) {
    const groups = form.platformSpecs[platform] ?? []
    if (groups.length > 5) {
      return fail(`${platformLabel(platform)} 规格维度最多 5 组`, `spec.${platform}`)
    }
    const built: PlatformSpecGroup[] = []
    const names = new Set<string>()
    let groupIndex = 0
    for (const group of groups) {
      groupIndex += 1
      const groupAnchor = (field: string) => `spec.${platform}.${groupIndex - 1}.${field}`
      const name = group.name.trim()
      if (!name) {
        return fail(`${platformLabel(platform)} 第 ${groupIndex} 个规格维度名称不能为空`, groupAnchor('name'))
      }
      if (name.length > 30) {
        return fail(`${platformLabel(platform)} 规格维度名称不能超过 30 个字符`, groupAnchor('name'))
      }
      if (names.has(name)) {
        return fail(`${platformLabel(platform)} 规格维度「${name}」重复`, groupAnchor('name'))
      }
      names.add(name)
      const values = [
        ...new Set(
          group.valuesText
            .split(/[\n,，、;；]+/)
            .map((value) => value.trim())
            .filter((value) => value.length > 0),
        ),
      ]
      if (values.length === 0) {
        return fail(
          `${platformLabel(platform)} 规格维度「${name}」至少填写一个规格值`,
          groupAnchor('valuesText'),
        )
      }
      if (values.length > 20) {
        return fail(
          `${platformLabel(platform)} 规格维度「${name}」最多 20 个规格值`,
          groupAnchor('valuesText'),
        )
      }
      if (values.some((value) => value.length > 50)) {
        return fail(`${platformLabel(platform)} 规格值不能超过 50 个字符`, groupAnchor('valuesText'))
      }
      built.push({ name, values })
    }
    if (built.length > 0) platformSpecs[platform] = built
  }

  const nullable = (value: string) => value.trim() || null
  const payload: ProductPayload = {
    title,
    listingTitle,
    listingQuantity: form.listingQuantity,
    stockCode: nullable(form.stockCode),
    subtitle: nullable(form.subtitle),
    categoryName: nullable(form.categoryName),
    brand: nullable(form.brand),
    description: nullable(form.description),
    mainImageUrl: nullable(form.mainImageUrl),
    promoVideoUrl: nullable(form.promoVideoUrl),
    images,
    attributes,
    platformSpecs,
    status: form.status,
    listingPlatform: form.listingPlatform,
    sourcePlatform: form.sourcePlatform,
    sourceProductId: form.sourceProductId,
    wechatInfo,
    skus,
  }
  return { issue: null, payload }
}

async function submitForm() {
  if (formSubmitting.value) return
  const result = buildValidatedPayload()
  if (result.issue || !result.payload) {
    showValidationIssue(result.issue ?? validationIssue('请检查表单填写后再保存', ''))
    return
  }
  const payload = result.payload
  const title = payload.title
  formSubmitting.value = true
  const targetId = editingId.value
  try {
    let savedForSync: { id: number; title: string } | null = null
    if (targetId !== null) {
      const saved = await productApi.update(targetId, payload)
      savedForSync = { id: saved.id, title: saved.title }
      ElMessage.success('商品已更新')
    } else {
      const saved = await productApi.create(payload)
      if (collectBatchRemaining.value.length) {
        collectBatchRefreshPending = true
        collectBatchSaved.value += 1
        collectBatchRemaining.value = collectBatchRemaining.value.slice(1)
        if (collectBatchRemaining.value.length) {
          fillNewFormWithCandidate(collectBatchRemaining.value[0])
          ElMessage.success(
            `「${title}」已创建，自动载入第 ${collectBatchPosition.value} / ${collectBatchTotal.value} 件，请继续核对并保存（可跳过或退出批次）`,
          )
          return
        }
        const saved = collectBatchSaved.value
        const skipped = collectBatchSkipped.value
        clearCollectBatch()
        clearValidationIssues()
        formVisible.value = false
        ElMessage.success(
          `批次处理完成：已创建 ${saved} 件商品${skipped ? `，跳过 ${skipped} 件` : ''}`,
        )
        return
      }
      savedForSync = { id: saved.id, title: saved.title }
      ElMessage.success('商品已创建')
    }
    clearValidationIssues()
    formVisible.value = false
    await load()
    if (savedForSync) openSyncTracker(savedForSync)
  } catch (error) {
    const rawMessage = error instanceof Error ? error.message : '保存商品失败'
    ElMessage.error(rawMessage)
    const mapped = mapBackendValidationMessage(rawMessage, backendValidationContext())
    const issues = mapped.length ? mapped : [validationIssue(rawMessage, '')]
    setValidationIssues(issues, 'server')
    void nextTick(() => {
      const firstAnchored = issues.find((issue) => issue.anchor)
      if (firstAnchored) focusValidationIssue(firstAnchored)
    })
  } finally {
    formSubmitting.value = false
  }
}

// Client validation issues stay visible until the underlying edit fixes them.
// Re-running the pure validator on every edit updates the summary and highlight
// without stealing focus or showing repeated toasts.
watch(
  form,
  () => {
    if (validationOrigin !== 'client' || formSubmitting.value) return
    const result = buildValidatedPayload()
    if (result.issue) {
      const current = validationIssues.value[0]
      if (
        validationIssues.value.length === 1 &&
        current?.message === result.issue.message &&
        current?.anchor === result.issue.anchor
      ) {
        // The same issue may sit in a re-rendered wrapper (v-if rows, etc.):
        // keep the highlight on the live element without stealing focus.
        highlightValidationIssues(validationIssues.value)
        return
      }
      setValidationIssues([result.issue], 'client')
      return
    }
    clearValidationIssues()
  },
  { deep: true },
)

// ── 发布 / 下架到店铺 ───────────────────────────────────
const targetVisible = ref(false)
const targetMode = ref<TargetMode>('PUBLISH')
const targetProduct = ref<ProductSummary | null>(null)
const targetDetail = ref<ProductDetail | null>(null)
const targetDetailLoading = ref(false)
const targetPlatform = ref<PlatformType | null>(null)
const targetSpecs = ref<SpecGroupForm[]>([])
const targetSkus = ref<SkuFormRow[]>([])
const targetLoadError = ref('')
const shopOptions = ref<Shop[]>([])
const shopsLoading = ref(false)
const selectedShopIds = ref<number[]>([])
const targetSubmitting = ref(false)
const batchResult = ref<TaskBatchResult | null>(null)
let targetRequestSeq = 0

const targetModeLabel = computed(() => (targetMode.value === 'PUBLISH' ? '发布' : '下架'))
const targetDialogTitle = computed(() =>
  targetMode.value === 'PUBLISH' ? '一键发布到店铺' : '一键下架',
)
const targetPlatformLabel = computed(() =>
  targetPlatform.value ? platformLabel(targetPlatform.value) : '未选择',
)
// PUBLISH uses the server-side platform filter; DELIST keeps all active shops.
const eligibleShopOptions = computed(() => shopOptions.value)
const allShopsSelected = computed(
  () => eligibleShopOptions.value.length > 0 && selectedShopIds.value.length === eligibleShopOptions.value.length,
)

function shopNameOf(shopId: number): string {
  return shopOptions.value.find((shop) => shop.id === shopId)?.name ?? `店铺 #${shopId}`
}

function toggleAll() {
  if (allShopsSelected.value) {
    selectedShopIds.value = []
  } else {
    selectedShopIds.value = eligibleShopOptions.value.map((shop) => shop.id)
  }
}

function targetSkuFromSku(sku: ProductDetail['skus'][number]): SkuFormRow {
  return {
    skuCode: sku.skuCode,
    name: sku.name,
    price: sku.price,
    stock: sku.stock,
    attributesText:
      sku.attributes && Object.keys(sku.attributes).length > 0 ? JSON.stringify(sku.attributes) : '',
    wechatBarcode: '',
    wechatImage: '',
  }
}

function resetTargetListingDraft(detail?: ProductDetail | null, platform?: PlatformType | null) {
  targetSpecs.value = (platform && detail?.platformSpecs?.[platform]
    ? detail.platformSpecs[platform]
    : []
  ).map((group) => ({ name: group.name, valuesText: group.values.join('\n') }))
}

async function loadTargetShops(platform: PlatformType | null) {
  const seq = ++targetRequestSeq
  shopOptions.value = []
  selectedShopIds.value = []
  if (targetMode.value === 'PUBLISH' && !platform) {
    shopsLoading.value = false
    return
  }
  shopsLoading.value = true
  try {
    const result = await shopApi.list({
      page: 0,
      size: 100,
      status: 'ACTIVE',
      platform: targetMode.value === 'PUBLISH' ? platform ?? undefined : undefined,
    })
    if (seq !== targetRequestSeq) return
    shopOptions.value = result.items
  } catch (error) {
    if (seq !== targetRequestSeq) return
    targetLoadError.value = error instanceof Error ? error.message : '加载可用店铺失败'
    ElMessage.error(targetLoadError.value)
  } finally {
    if (seq === targetRequestSeq) shopsLoading.value = false
  }
}

async function openTarget(row: ProductSummary, mode: TargetMode) {
  targetMode.value = mode
  targetProduct.value = row
  targetDetail.value = null
  targetDetailLoading.value = false
  targetPlatform.value = null
  targetSpecs.value = []
  targetSkus.value = []
  targetLoadError.value = ''
  selectedShopIds.value = []
  shopOptions.value = []
  batchResult.value = null
  targetVisible.value = true
  if (mode === 'DELIST') {
    await loadTargetShops(null)
    return
  }
  targetDetailLoading.value = true
  try {
    const detail = await productApi.get(row.id)
    if (targetProduct.value?.id !== row.id) return
    targetDetail.value = detail
    targetPlatform.value = detail.listingPlatform ?? null
    targetSkus.value = detail.skus.map(targetSkuFromSku)
    resetTargetListingDraft(detail, targetPlatform.value)
    await loadTargetShops(targetPlatform.value)
  } catch (error) {
    if (targetProduct.value?.id !== row.id) return
    targetLoadError.value = error instanceof Error ? error.message : '加载商品上架资料失败'
    ElMessage.error(targetLoadError.value)
  } finally {
    if (targetProduct.value?.id === row.id) targetDetailLoading.value = false
  }
}

function onTargetPlatformChange(platform: PlatformType | null) {
  batchResult.value = null
  targetLoadError.value = ''
  resetTargetListingDraft(targetDetail.value, platform)
  void loadTargetShops(platform)
}

function addTargetSpec() {
  if (targetSpecs.value.length >= 5) {
    ElMessage.warning('单个平台最多配置 5 个规格维度')
    return
  }
  targetSpecs.value.push({ name: '', valuesText: '' })
}

function removeTargetSpec(index: number) {
  targetSpecs.value.splice(index, 1)
}

function addTargetSku() {
  if (targetSkus.value.length >= 100) {
    ElMessage.warning('最多添加 100 个 SKU')
    return
  }
  targetSkus.value.push({
    skuCode: '',
    name: '',
    price: undefined,
    stock: undefined,
    attributesText: '',
    wechatBarcode: '',
    wechatImage: '',
  })
}

function removeTargetSku(index: number) {
  if (targetSkus.value.length <= 1) {
    ElMessage.warning('至少保留一个 SKU')
    return
  }
  targetSkus.value.splice(index, 1)
}

/** Validates only the generic listing fields edited in the publish dialog. */
function buildTargetListingPayload(): ProductPayload {
  const detail = targetDetail.value
  const platform = targetPlatform.value
  if (!detail || !platform) throw new Error('请先选择上架平台')
  if (targetSpecs.value.length > 5) throw new Error('平台规格维度最多 5 组')
  const builtSpecs: PlatformSpecGroup[] = []
  const specNames = new Set<string>()
  targetSpecs.value.forEach((group, index) => {
    const name = group.name.trim()
    if (!name) throw new Error(`第 ${index + 1} 个平台规格维度名称不能为空`)
    if (name.length > 30) throw new Error('平台规格维度名称不能超过 30 个字符')
    if (specNames.has(name)) throw new Error(`平台规格维度「${name}」重复`)
    specNames.add(name)
    const values = [
      ...new Set(
        group.valuesText
          .split(/[\n,，、;；]+/)
          .map((value) => value.trim())
          .filter(Boolean),
      ),
    ]
    if (values.length === 0) throw new Error(`平台规格维度「${name}」至少填写一个规格值`)
    if (values.length > 20) throw new Error(`平台规格维度「${name}」最多 20 个规格值`)
    if (values.some((value) => value.length > 50)) throw new Error('平台规格值不能超过 50 个字符')
    builtSpecs.push({ name, values })
  })
  if (targetSkus.value.length === 0) throw new Error('至少需要一个 SKU')
  const codes = new Set<string>()
  const skus: ProductSkuPayload[] = []
  targetSkus.value.forEach((row, index) => {
    const label = `第 ${index + 1} 个 SKU`
    const skuCode = row.skuCode.trim()
    if (!skuCode) throw new Error(`${label} 的 SKU 编码不能为空`)
    if (skuCode.length > 64) throw new Error(`${label} 的 SKU 编码不能超过 64 个字符`)
    if (codes.has(skuCode)) throw new Error(`SKU 编码「${skuCode}」重复，请保持唯一`)
    codes.add(skuCode)
    const name = row.name.trim()
    if (!name) throw new Error(`${label} 的规格名称不能为空`)
    if (name.length > 255) throw new Error(`${label} 的规格名称不能超过 255 个字符`)
    // el-input yields strings while the draft model type is numeric. Normalize once here
    // so typed values (including decimals) can be saved during publish preparation.
    const rawPrice: unknown = row.price
    const price = rawPrice === '' || rawPrice == null ? Number.NaN : Number(rawPrice)
    if (!Number.isFinite(price) || price < 0) {
      throw new Error(`${label} 的价格不能为空且不能小于 0`)
    }
    const rawStock: unknown = row.stock
    const stock = rawStock === '' || rawStock == null ? Number.NaN : Number(rawStock)
    if (!Number.isInteger(stock) || stock < 0) {
      throw new Error(`${label} 的库存必须是非负整数`)
    }
    let attributes: Record<string, unknown>
    try {
      attributes = parseJsonObject(row.attributesText, `${label} 的规格属性`)
    } catch (error) {
      throw new Error(error instanceof Error ? error.message : `${label} 的规格属性格式错误`)
    }
    skus.push({ skuCode, name, price, stock, attributes })
  })
  const platformSpecs: Partial<Record<PlatformType, PlatformSpecGroup[]>> = {}
  for (const key of PLATFORMS) {
    const source = key === platform ? builtSpecs : detail.platformSpecs?.[key] ?? []
    if (source.length > 0) platformSpecs[key] = source
  }
  return {
    title: detail.title,
    listingTitle: detail.listingTitle,
    listingQuantity: detail.listingQuantity,
    stockCode: detail.stockCode,
    subtitle: detail.subtitle,
    categoryName: detail.categoryName,
    brand: detail.brand,
    description: detail.description,
    mainImageUrl: detail.mainImageUrl,
    promoVideoUrl: detail.promoVideoUrl,
    images: detail.images ?? [],
    attributes: detail.attributes ?? {},
    platformSpecs,
    status: detail.status,
    listingPlatform: platform,
    sourcePlatform: detail.sourcePlatform,
    sourceProductId: detail.sourceProductId,
    wechatInfo: detail.wechatInfo ?? null,
    skus,
  }
}

async function submitTarget() {
  const product = targetProduct.value
  if (!product || targetSubmitting.value) return
  if (targetMode.value === 'PUBLISH') {
    if (!targetPlatform.value || !targetDetail.value) {
      warn('请先选择上架平台并等待商品资料加载完成')
      return
    }
    if (selectedShopIds.value.length === 0) {
      warn('请至少选择一个目标店铺')
      return
    }
  } else if (selectedShopIds.value.length === 0) {
    warn('请至少选择一个目标店铺')
    return
  }
  targetSubmitting.value = true
  try {
    if (targetMode.value === 'PUBLISH') {
      let listingPayload: ProductPayload
      try {
        listingPayload = buildTargetListingPayload()
      } catch (error) {
        ElMessage.error(error instanceof Error ? error.message : '请检查上架资料')
        return
      }
      await productApi.update(product.id, listingPayload)
      // The publish endpoint checks persisted listingPlatform, never a client-only value.
      targetPlatform.value = listingPayload.listingPlatform
    }
    const payload = { productId: product.id, shopIds: selectedShopIds.value }
    const result =
      targetMode.value === 'PUBLISH'
        ? await taskApi.createPublish(payload)
        : await taskApi.createDelist(payload)
    batchResult.value = result
    if (result.created.length > 0) {
      ElMessage.success(`已创建 ${result.created.length} 条${targetModeLabel.value}任务`)
    } else {
      ElMessage.warning('本次没有创建新任务，请查看下方跳过原因')
    }
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建任务失败')
  } finally {
    targetSubmitting.value = false
  }
}

function resetTarget() {
  targetRequestSeq += 1
  targetMode.value = 'PUBLISH'
  targetProduct.value = null
  targetDetail.value = null
  targetDetailLoading.value = false
  targetPlatform.value = null
  targetSpecs.value = []
  targetSkus.value = []
  targetLoadError.value = ''
  shopOptions.value = []
  selectedShopIds.value = []
  batchResult.value = null
  targetSubmitting.value = false
  shopsLoading.value = false
}

function goTasks() {
  targetVisible.value = false
  void router.push('/tasks')
}

function goShops() {
  targetVisible.value = false
  void router.push('/shops')
}

// ── 下发给下辖成员 ───────────────────────────────────────
const distributeVisible = ref(false)
const distributeProducts = ref<ProductSummary[]>([])
const recipientOptions = ref<UserSummary[]>([])
const recipientsLoading = ref(false)
const selectedRecipientIds = ref<number[]>([])
const distributeNote = ref('')
const distributeSubmitting = ref(false)
const distributionResult = ref<DistributionBatchResult | null>(null)

const eligibleRecipients = computed(() =>
  recipientOptions.value.filter(
    (user) =>
      user.status === 'ACTIVE' &&
      user.id !== auth.user?.id &&
      !user.roles.includes('ADMIN'),
  ),
)
const allRecipientsSelected = computed(
  () =>
    eligibleRecipients.value.length > 0 &&
    selectedRecipientIds.value.length === eligibleRecipients.value.length,
)

function productTitleOf(productId: number): string {
  return distributeProducts.value.find((product) => product.id === productId)?.title ?? `商品 #${productId}`
}

function recipientNameOf(recipientId: number): string {
  return recipientOptions.value.find((user) => user.id === recipientId)?.displayName ?? `成员 #${recipientId}`
}

function toggleAllRecipients() {
  selectedRecipientIds.value = allRecipientsSelected.value
    ? []
    : eligibleRecipients.value.map((user) => user.id)
}

async function openDistribute(source: ProductSummary | ProductSummary[]) {
  const raw = Array.isArray(source) ? source : [source]
  const byId = new Map<number, ProductSummary>()
  for (const product of raw) {
    if (product.status !== 'ARCHIVED') byId.set(product.id, product)
  }
  const products = [...byId.values()]
  if (products.length === 0) {
    warn('请选择未归档的商品再下发')
    return
  }
  distributeProducts.value = products
  recipientOptions.value = []
  selectedRecipientIds.value = []
  distributeNote.value = ''
  distributionResult.value = null
  distributeSubmitting.value = false
  distributeVisible.value = true
  recipientsLoading.value = true
  try {
    recipientOptions.value = await userApi.list()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载下辖成员失败')
  } finally {
    recipientsLoading.value = false
  }
}

async function submitDistribute() {
  if (distributeSubmitting.value) return
  if (selectedRecipientIds.value.length === 0) {
    warn('请至少选择一名接收成员')
    return
  }
  distributeSubmitting.value = true
  try {
    const result = await distributionApi.create({
      productIds: distributeProducts.value.map((product) => product.id),
      recipientIds: selectedRecipientIds.value,
      note: distributeNote.value.trim() || null,
    })
    distributionResult.value = result
    if (result.created.length > 0) {
      ElMessage.success(`已成功下发 ${result.created.length} 条商品记录`)
    } else {
      ElMessage.warning('本次没有新的下发记录，请查看下方跳过原因')
    }
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '下发商品失败')
  } finally {
    distributeSubmitting.value = false
  }
}

function resetDistribute() {
  distributeProducts.value = []
  recipientOptions.value = []
  selectedRecipientIds.value = []
  distributeNote.value = ''
  distributionResult.value = null
  distributeSubmitting.value = false
  recipientsLoading.value = false
}

function goUsers() {
  distributeVisible.value = false
  void router.push('/users')
}

onMounted(() => {
  void load()
  if (route.query.create === '1') {
    if (auth.hasPerm('product:write')) openCreate()
    void router.replace({ path: '/products' })
  }
})
</script>

<template>
  <div class="products-page">
    <div class="page-head">
      <div>
        <h2>商品仓库</h2>
        <p>
          统一管理本地商品档案与 SKU 规格；支持多店铺一键发布 / 下架，任务由后台异步执行并可在「发布任务」中跟踪结果。列表展示您与下辖成员的商品，以及上级下发给您查看的商品。
        </p>
      </div>
      <div class="page-actions">
        <el-button :icon="Refresh" :loading="loading" @click="load()">刷新</el-button>
        <el-button
          v-if="canDistribute"
          type="primary"
          plain
          :icon="Promotion"
          :disabled="selectedProducts.length === 0"
          @click="openDistribute(selectedProducts)"
        >
          下发所选商品<span v-if="selectedProducts.length">（{{ selectedProducts.length }}）</span>
        </el-button>
        <el-button
          v-if="canSendNetwork"
          type="primary"
          plain
          :icon="Connection"
          @click="sendVisible = true"
        >
          发送到设备<span v-if="selectedProducts.length">（{{ selectedProducts.length }}）</span>
        </el-button>
        <el-button
          v-if="auth.hasPerm('product:write')"
          type="primary"
          plain
          :icon="Collection"
          @click="hotVisible = true"
        >
          官方商城采集
        </el-button>
        <el-button
          v-if="auth.hasPerm('product:write')"
          type="primary"
          plain
          :icon="Promotion"
          @click="shareImportVisible = true"
        >
          微信分享导入
        </el-button>
        <el-button v-if="auth.hasPerm('product:write')" type="primary" :icon="Plus" @click="openCreate">
          新建商品
        </el-button>
      </div>
    </div>

    <div class="panel">
      <WechatSyncStatusCard
        v-if="syncTracker"
        :product-id="syncTracker.productId"
        :product-title="syncTracker.productTitle"
        @close="syncTracker = null"
      />
      <div class="toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="filters.keyword"
            placeholder="搜索商品标题、商品编号、品牌、分类"
            clearable
            style="width: 290px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <el-select
            v-model="filters.status"
            placeholder="全部状态"
            clearable
            style="width: 136px"
            @change="handleSearch"
          >
            <el-option
              v-for="option in productStatusOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
          <el-button type="primary" plain :icon="Search" @click="handleSearch">查询</el-button>
          <el-button text @click="resetFilters">重置</el-button>
        </div>
        <div class="toolbar-right">
          <span class="scope-tip">共 {{ total }} 个商品</span>
        </div>
      </div>

      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="items"
        row-key="id"
        @selection-change="handleSelectionChange"
      >
        <el-table-column
          v-if="canSelectProducts"
          type="selection"
          width="42"
          :selectable="isRowDistributable"
        />
        <el-table-column label="商品" min-width="232">
          <template #default="{ row }">
            <div class="product-cell">
              <el-image v-if="row.mainImageUrl" :src="row.mainImageUrl" fit="cover" class="p-thumb" lazy>
                <template #error>
                  <div class="p-thumb p-thumb-placeholder"><el-icon :size="18"><Picture /></el-icon></div>
                </template>
              </el-image>
              <div v-else class="p-thumb p-thumb-placeholder"><el-icon :size="18"><Picture /></el-icon></div>
              <div class="p-info">
                <span class="p-title-line">
                  <span class="p-title" :title="row.title">{{ row.title }}</span>
                  <span v-if="row.distributed" class="dist-badge">上级下发</span>
                </span>
                <span class="mono p-no">{{ row.productNo }}</span>
                <span class="sub-line p-platform">
                  上架平台：{{ row.listingPlatform ? platformLabel(row.listingPlatform) : '未选择（仅库存）' }}
                </span>
                <span v-if="row.distributed" class="dist-by">
                  由 {{ row.distributedByName }} 下发 · 可查看 / 发布
                </span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="分类 / 品牌" min-width="112">
          <template #default="{ row }">
            <span class="cell-main">{{ row.categoryName || '未分类' }}</span>
            <span class="sub-line">品牌：{{ row.brand || '—' }}</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="82">
          <template #default="{ row }">
            <el-tag :type="productStatusTone(row.status)" size="small" effect="light">
              {{ productStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="SKU / 价格" min-width="126">
          <template #default="{ row }">
            <span class="cell-main sku-count">{{ row.skuCount }} 个 SKU</span>
            <span class="sub-line price-range">{{ priceRange(row) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="归属" min-width="106">
          <template #default="{ row }">
            <span class="cell-main">{{ row.ownerName }}</span>
            <span class="sub-line">{{ row.orgName }}</span>
          </template>
        </el-table-column>

        <el-table-column label="更新时间" width="146">
          <template #default="{ row }">
            <span class="cell-time">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="微信同步" width="104">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openSyncTracker(row)">
              查看状态
            </el-button>
          </template>
        </el-table-column>

        <el-table-column v-if="hasAnyAction" label="操作" width="224" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                v-if="canDistribute && row.status !== 'ARCHIVED'"
                link
                type="success"
                size="small"
                @click="openDistribute(row)"
              >
                下发
              </el-button>
              <el-button
                v-if="auth.hasPerm('product:publish') && row.status !== 'ARCHIVED'"
                link
                type="primary"
                size="small"
                @click="openTarget(row, 'PUBLISH')"
              >
                发布
              </el-button>
              <el-button
                v-if="auth.hasPerm('product:publish') && row.status !== 'ARCHIVED'"
                link
                type="warning"
                size="small"
                @click="openTarget(row, 'DELIST')"
              >
                下架
              </el-button>
              <el-button
                v-if="auth.hasPerm('product:write') && row.distributed && row.status !== 'ARCHIVED'"
                link
                type="primary"
                size="small"
                :loading="copyingId === row.id"
                :disabled="copyingId !== null && copyingId !== row.id"
                @click="handleCopyLocal(row)"
              >
                复制本地
              </el-button>
              <el-button
                v-if="auth.hasPerm('product:write') && row.manageable"
                link
                type="primary"
                size="small"
                :loading="editLoadingId === row.id"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="auth.hasPerm('product:delete') && row.manageable"
                link
                type="danger"
                size="small"
                :loading="deletingId === row.id"
                @click="handleDelete(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <div class="empty-block">
            <div class="empty-icon"><el-icon :size="26"><Goods /></el-icon></div>
            <p>{{ filters.keyword || filters.status ? '没有符合筛选条件的商品' : '暂无可见商品' }}</p>
            <span class="empty-hint">
              {{ filters.keyword || filters.status ? '换个关键词或清空筛选条件后再试试。' : '点击右上角「新建商品」，录入商品档案与 SKU 后即可发布到店铺。' }}
            </span>
            <el-button
              v-if="filters.keyword || filters.status"
              type="primary"
              plain
              style="margin-top: 6px"
              @click="resetFilters"
            >
              清空筛选
            </el-button>
          </div>
        </template>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          background
          layout="total, sizes, prev, pager, next"
          @current-change="() => load()"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <!-- 新建 / 编辑商品 -->
    <el-dialog
      v-model="formVisible"
      :title="editingId !== null ? '编辑商品' : '新建商品'"
      width="min(840px, 94vw)"
      top="4vh"
      :close-on-click-modal="false"
      :show-close="!formSubmitting"
      @closed="onFormClosed"
    >
      <div class="form-body">
        <div v-if="collectBatchActive && collectBatchCurrent" class="form-batch-bar">
          <div class="form-batch-main">
            <span class="form-batch-badge">批量采集 {{ collectBatchPosition }} / {{ collectBatchTotal }}</span>
            <strong :title="collectBatchCurrent.title">{{ collectBatchCurrent.title }}</strong>
            <span>
              已创建 {{ collectBatchSaved }} 件{{ collectBatchSkipped ? `，已跳过 ${collectBatchSkipped} 件` : '' }}。完善本件必填项后点击「创建商品」，保存成功会自动载入下一件。
              <template v-if="collectBatchCurrent.platform === 'PINDUODUO'">拼多多目前仅用于选品采集，不写入店铺发布来源。</template>
            </span>
          </div>
          <div class="form-batch-actions">
            <el-button plain size="small" :disabled="formSubmitting" @click="skipCollectBatchItem">跳过此件</el-button>
            <el-button plain size="small" :disabled="formSubmitting" @click="cancelForm">退出批次</el-button>
          </div>
        </div>
        <div class="form-collect-bar">
          <div>
            <strong>从商品详情页采集宣传素材</strong>
            <span>下载主图、详情图、视频到 Goods 的独立目录；新建时带入商品信息，编辑时只更新当前商品素材，不覆盖已有规格。</span>
          </div>
          <el-button type="primary" plain size="small" :disabled="formSubmitting" @click="hotVisible = true">
            采集链接素材
          </el-button>
        </div>
        <div class="form-section-title">基础信息</div>
        <div class="form-grid">
          <div class="field span-2" data-validate-anchor="product.title">
            <label class="field-label">仓库名称 <span class="req">*</span></label>
            <el-input v-model="form.title" maxlength="255" show-word-limit placeholder="仓库内部使用的商品名称，如 2026秋季加绒卫衣" />
          </div>
          <div class="field span-2" data-validate-anchor="product.listingTitle">
            <label class="field-label">上架名称 <span class="req">*</span></label>
            <el-input
              v-model="form.listingTitle"
              maxlength="255"
              show-word-limit
              placeholder="发布到店铺时面向买家展示的标题，可针对卖点单独优化"
            />
          </div>
          <div class="field" data-validate-anchor="product.listingQuantity">
            <label class="field-label">上架数量 <span class="req">*</span></label>
            <el-input-number
              v-model="form.listingQuantity"
              :min="0"
              :max="99999999"
              :precision="0"
              :step="1"
              controls-position="right"
              placeholder="上架总数，如 100"
              style="width: 100%"
            />
          </div>
          <div class="field" data-validate-anchor="product.status">
            <label class="field-label">商品状态</label>
            <el-select v-model="form.status" style="width: 100%">
              <el-option
                v-for="option in productStatusOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </div>
          <div class="field span-2" data-validate-anchor="product.listingPlatform">
            <label class="field-label">上架平台（可选）</label>
            <el-select
              v-model="form.listingPlatform"
              clearable
              placeholder="仅在库管理可不选；要上架到店铺时必须选择对应平台"
              style="width: 100%"
            >
              <el-option
                v-for="platform in PLATFORMS"
                :key="platform"
                :label="platformLabel(platform)"
                :value="platform"
              />
            </el-select>
            <span class="field-note">
              上架平台由运营明确选择，不会根据采集来源自动推断；发布任务只会发往该平台的店铺。仅保存入库可以不选。
            </span>
          </div>
          <div class="field" data-validate-anchor="product.categoryName">
            <label class="field-label">商品分类</label>
            <el-input v-model="form.categoryName" maxlength="128" placeholder="例如：服饰 / 数码 / 家居" />
          </div>
          <div class="field" data-validate-anchor="product.brand">
            <label class="field-label">品牌</label>
            <el-input v-model="form.brand" maxlength="128" placeholder="例如：无品牌 / 自有品牌" />
          </div>
          <div class="field" data-validate-anchor="product.stockCode">
            <label class="field-label">库存代码（可选）</label>
            <el-input v-model="form.stockCode" maxlength="128" placeholder="预留 ERP 库存商品匹配，如 JST-SKU-001" />
          </div>
          <div class="field" data-validate-anchor="product.subtitle">
            <label class="field-label">副标题</label>
            <el-input v-model="form.subtitle" maxlength="255" placeholder="可选，例如：秋季新品 / 限时优惠" />
          </div>
          <div class="field span-2" data-validate-anchor="product.mainImageUrl">
            <label class="field-label">主图链接</label>
            <div class="media-input-row">
              <el-input v-model="form.mainImageUrl" maxlength="1024" placeholder="https://... 或点击右侧上传 / AI 生图" />
              <input ref="mainImageInput" class="hidden-file" type="file" accept="image/*" @change="onMainImageFile" />
              <el-button
                plain
                :icon="UploadFilled"
                :loading="uploadingField === 'main'"
                :disabled="uploadingField !== ''"
                @click="mainImageInput?.click()"
              >
                上传主图
              </el-button>
              <el-button plain type="primary" :icon="MagicStick" :disabled="uploadingField !== ''" @click="aiVisible = true">
                AI 生图
              </el-button>
            </div>
            <div v-if="form.mainImageUrl" class="media-preview-row">
              <el-image :src="form.mainImageUrl" fit="cover" class="main-preview" />
              <span class="media-preview-tip">主图预览 · 支持本地上传或 AI 工坊生成</span>
            </div>
          </div>
          <div class="field span-2" data-validate-anchor="product.promoVideoUrl">
            <label class="field-label">宣传视频链接</label>
            <div class="media-input-row">
              <el-input v-model="form.promoVideoUrl" maxlength="1024" placeholder="可选，https://... 视频地址（mp4 / webm）" />
              <input ref="videoInput" class="hidden-file" type="file" accept="video/*" @change="onVideoFile" />
              <el-button
                plain
                :icon="UploadFilled"
                :loading="uploadingField === 'video'"
                :disabled="uploadingField !== ''"
                @click="videoInput?.click()"
              >
                上传视频
              </el-button>
              <el-button plain type="primary" :icon="VideoCamera" :disabled="uploadingField !== ''" @click="aiVisible = true">
                AI 工坊
              </el-button>
            </div>
            <video v-if="form.promoVideoUrl" :src="form.promoVideoUrl" controls class="video-preview" preload="metadata" />
          </div>
          <div class="field span-2" data-validate-anchor="product.description">
            <label class="field-label">商品描述</label>
            <el-input
              v-model="form.description"
              type="textarea"
              :rows="3"
              maxlength="10000"
              show-word-limit
              placeholder="商品的卖点、材质、使用说明等"
            />
          </div>
        </div>

        <div class="form-section-title">图片与扩展属性</div>
        <div class="form-grid">
          <div class="field span-2" data-validate-anchor="product.imagesText">
            <div class="label-with-actions">
              <label class="field-label">商品图片链接（每行一个，最多 20 张）</label>
              <div class="field-actions">
                <input ref="imageInput" class="hidden-file" type="file" accept="image/*" @change="onImageFile" />
                <el-button
                  size="small"
                  plain
                  :icon="UploadFilled"
                  :loading="uploadingField === 'gallery'"
                  :disabled="uploadingField !== ''"
                  @click="imageInput?.click()"
                >
                  上传图片到图库
                </el-button>
              </div>
            </div>
            <el-input
              v-model="form.imagesText"
              type="textarea"
              :rows="3"
              placeholder="https://example.com/1.jpg&#10;https://example.com/2.jpg"
            />
          </div>
          <div class="field span-2" data-validate-anchor="product.attributesText">
            <label class="field-label">扩展属性（JSON 对象，可选）</label>
            <el-input
              v-model="form.attributesText"
              type="textarea"
              :rows="2"
              placeholder='例如：{"季节":"秋季","材质":"棉"}'
              class="mono-input"
            />
          </div>
        </div>

        <div class="form-section-title">微信小店商品资料（微信官方要素）</div>
        <div class="wechat-panel">
          <WechatProductFields
            ref="wechatFieldsRef"
            v-model="form.wechat"
            :fallback-head-images="wechatFallbackImages"
            :fallback-title="form.listingTitle || form.title"
            :promo-video-url="form.promoVideoUrl"
            :editing="editingId !== null"
            :lock-source-shop="editingId !== null && !!form.wechat.sourceShopId"
          />
        </div>

        <div class="form-section-title">平台规格（按平台分别配置）</div>
        <p class="spec-overview-hint">
          抖音、微信、快手可以各自配置规格维度与取值；发布任务会按目标平台读取对应那一组规格。未配置的平台沿用统一属性与 SKU。
        </p>
        <div
          v-for="platform in PLATFORMS"
          :key="platform"
          class="spec-platform-card"
          :data-validate-anchor="`spec.${platform}`"
        >
          <div class="spec-plat-head">
            <div class="spec-plat-name">
              <el-tag :type="platformTone(platform)" size="small" effect="light">{{ platformLabel(platform) }}</el-tag>
              <span class="spec-plat-sub">
                {{ form.platformSpecs[platform].length ? `已配置 ${form.platformSpecs[platform].length} 组规格维度` : '暂未配置该平台专属规格' }}
              </span>
            </div>
            <el-button
              link
              type="primary"
              size="small"
              :icon="Plus"
              :disabled="form.platformSpecs[platform].length >= 5"
              @click="form.platformSpecs[platform].push({ name: '', valuesText: '' })"
            >
              添加规格维度
            </el-button>
          </div>
          <div v-if="form.platformSpecs[platform].length === 0" class="spec-empty">
            暂无规格维度。可添加如「颜色分类」「尺码」「口味」等该平台需要的规格。
          </div>
          <div v-for="(group, groupIndex) in form.platformSpecs[platform]" :key="groupIndex" class="spec-row">
            <div class="spec-anchor-cell" :data-validate-anchor="`spec.${platform}.${groupIndex}.name`">
              <el-input v-model="group.name" maxlength="30" placeholder="维度名，如 颜色分类" />
            </div>
            <div class="spec-anchor-cell" :data-validate-anchor="`spec.${platform}.${groupIndex}.valuesText`">
              <el-input
                v-model="group.valuesText"
                maxlength="600"
                placeholder="规格值用逗号或换行分隔，如：黑色，灰色，白色"
              />
            </div>
            <el-button
              link
              type="danger"
              :icon="Delete"
              @click="form.platformSpecs[platform].splice(groupIndex, 1)"
            >
              移除
            </el-button>
          </div>
        </div>

        <div class="sku-head" data-validate-anchor="product.skus">
          <div>
            <span class="form-section-title inline">SKU 规格</span>
            <span class="sku-tip">至少 1 个，最多 100 个；SKU 编码在商品内唯一</span>
          </div>
          <el-button size="small" plain type="primary" :icon="Plus" @click="addSku">添加 SKU</el-button>
        </div>

        <div
          v-for="(sku, index) in form.skus"
          :key="index"
          class="sku-card"
          :data-validate-anchor="`sku.${index}`"
        >
          <div class="sku-card-head">
            <span class="sku-index">规格 {{ index + 1 }}</span>
            <el-button
              link
              type="danger"
              size="small"
              :icon="Delete"
              @click="removeSku(index)"
            >
              删除
            </el-button>
          </div>
          <div class="sku-row">
            <div class="mini-field" :data-validate-anchor="`sku.${index}.skuCode`">
              <label class="field-label">SKU 编码 <span class="req">*</span></label>
              <el-input v-model="sku.skuCode" maxlength="64" placeholder="如 SKU-RED-XL" />
            </div>
            <div class="mini-field" :data-validate-anchor="`sku.${index}.name`">
              <label class="field-label">规格名称 <span class="req">*</span></label>
              <el-input v-model="sku.name" maxlength="255" placeholder="如 加绒款 / 红色 XL" />
            </div>
            <div class="mini-field" :data-validate-anchor="`sku.${index}.price`">
              <label class="field-label">价格（元）<span class="req">*</span></label>
              <el-input-number
                v-model="sku.price"
                :min="0"
                :max="9999999999.99"
                :precision="2"
                :step="1"
                controls-position="right"
                placeholder="0.00"
              />
            </div>
            <div class="mini-field" :data-validate-anchor="`sku.${index}.stock`">
              <label class="field-label">库存 <span class="req">*</span></label>
              <el-input-number
                v-model="sku.stock"
                :min="0"
                :max="999999999"
                :precision="0"
                :step="1"
                controls-position="right"
              />
            </div>
          </div>
          <div class="sku-wechat-row">
            <div class="mini-field" :data-validate-anchor="`sku.${index}.wechatBarcode`">
              <label class="field-label">微信商品条码（选填）</label>
              <el-input v-model="sku.wechatBarcode" maxlength="64" placeholder="仅同步微信小店，如 6901234567890" />
            </div>
            <div class="mini-field" :data-validate-anchor="`sku.${index}.wechatImage`">
              <label class="field-label">微信规格图（选填）</label>
              <div class="media-input-row">
                <el-input v-model="sku.wechatImage" maxlength="1024" placeholder="上传或填写图片地址；留空使用主图首图" />
                <el-button
                  plain
                  :loading="uploadingSkuImage === index"
                  :disabled="uploadingSkuImage !== null"
                  @click="chooseSkuImage(index)"
                >
                  上传规格图
                </el-button>
              </div>
            </div>
          </div>
          <div class="sku-attr-row" :data-validate-anchor="`sku.${index}.attributesText`">
            <label class="field-label">规格属性（JSON 对象，可选）</label>
            <el-input
              v-model="sku.attributesText"
              placeholder='例如：{"颜色":"红色","尺码":"XL"}'
              class="mono-input"
            />
          </div>
        </div>

        <div class="form-footnote">
          <span>提示：商品编号由系统自动生成；仓库名称用于内部管理，上架名称用于买家侧展示。主图、宣传视频、图库图片与各平台规格会随商品模型保存。微信小店商品资料仅同步到已配置稳定版凭据且处于启用状态的微信小店，图片提交时转存至微信；抖音、快手沿用现有 MOCK 适配器。</span>
        </div>
      </div>
      <template #footer>
        <div v-if="validationIssues.length" class="validation-summary" role="alert" aria-live="assertive">
          <div class="validation-summary-title">无法保存，请修正以下问题：</div>
          <ul class="validation-summary-list">
            <li v-for="(issue, index) in validationIssues" :key="`${issue.anchor}-${index}`">
              <button
                v-if="issue.anchor"
                type="button"
                class="validation-summary-link"
                @click="locateValidationIssue(issue)"
              >
                {{ issue.message }}
              </button>
              <span v-else>{{ issue.message }}</span>
            </li>
          </ul>
        </div>
        <el-button :disabled="formSubmitting" @click="cancelForm">
          {{ collectBatchActive ? '退出批次' : '取消' }}
        </el-button>
        <el-button type="primary" :loading="formSubmitting" @click="submitForm">
          {{ editingId !== null ? '保存修改' : '创建商品' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 发布 / 下架到店铺 -->
    <el-dialog
      v-model="targetVisible"
      :title="targetDialogTitle"
      width="min(880px, 95vw)"
      :close-on-click-modal="false"
      :show-close="!targetSubmitting"
      @closed="resetTarget"
    >
      <div v-if="targetProduct" class="target-wrapper">
        <div class="target-product">
          <div class="tp-icon"><el-icon :size="20"><Goods /></el-icon></div>
          <div class="tp-info">
            <div class="tp-title">{{ targetProduct.title }}</div>
            <div class="tp-meta">
              <span class="mono">{{ targetProduct.productNo }}</span>
              <span>·</span>
              <span>{{ targetProduct.categoryName || '未分类' }}</span>
              <span>·</span>
              <span>{{ targetProduct.skuCount }} 个 SKU</span>
            </div>
          </div>
        </div>

        <div class="target-notice" :class="{ delist: targetMode === 'DELIST' }">
          <template v-if="targetMode === 'PUBLISH'">
            在发布阶段选择<strong>上架平台</strong>并拉取对应启用店铺，再填写本次发布使用的 <strong>SKU</strong>（编码、规格名称、价格、库存、规格属性）与所选平台的<strong>专属规格</strong>。确认时会先保存这些上架资料再创建异步发布任务；仅入库的商品可以暂不配置。
          </template>
          <template v-else>
            将为选中的店铺创建异步「下架」任务；仅在店铺已上架该商品且没有进行中任务时才会创建，其余店铺会被跳过并在结果中说明原因。
          </template>
        </div>

        <template v-if="!batchResult">
          <div
            v-if="targetMode === 'PUBLISH'"
            v-loading="targetDetailLoading"
            class="target-listing-config"
          >
            <div class="target-platform-row">
              <div>
                <div class="target-label">上架平台 <span class="required-dot">*</span></div>
                <div class="target-field-hint">选择后才拉取该平台的启用店铺；不会混入其他平台店铺。</div>
              </div>
              <el-select
                v-model="targetPlatform"
                placeholder="请选择上架平台"
                class="target-platform-select"
                :disabled="targetDetailLoading || targetSubmitting"
                @change="onTargetPlatformChange"
              >
                <el-option
                  v-for="platform in PLATFORMS"
                  :key="platform"
                  :label="platformLabel(platform)"
                  :value="platform"
                />
              </el-select>
            </div>

            <el-alert
              v-if="targetLoadError"
              :title="targetLoadError"
              type="error"
              :closable="false"
              show-icon
            />

            <div v-if="!targetPlatform && !targetDetailLoading" class="target-platform-hint">
              仅入库管理时可暂不选择平台；要创建发布任务，必须选择与商品上架目标一致的平台。
            </div>

            <template v-if="targetPlatform && targetDetail">
              <div class="target-config-heading">
                <span>上架前资料 · {{ targetPlatformLabel }}</span>
                <small>此处只编辑本次平台上架资料，其他平台配置与商品基础资料保持不变。</small>
              </div>

              <div class="target-subpanel">
                <div class="target-subhead">
                  <div>
                    <span class="target-label">{{ targetPlatformLabel }} 专属规格</span>
                    <small>最多 5 个维度，规格值用逗号或换行分隔</small>
                  </div>
                  <el-button link type="primary" :disabled="targetSubmitting" @click="addTargetSpec">
                    <el-icon><Plus /></el-icon>添加规格维度
                  </el-button>
                </div>
                <div v-if="targetSpecs.length === 0" class="target-subempty">
                  尚未配置 {{ targetPlatformLabel }} 专属规格，可点击右上角添加；不使用专属规格时可留空。
                </div>
                <div v-for="(group, groupIndex) in targetSpecs" :key="groupIndex" class="target-spec-row">
                  <el-input
                    v-model="group.name"
                    maxlength="30"
                    :placeholder="`规格维度名称，如「颜色」`"
                    :disabled="targetSubmitting"
                  />
                  <el-input
                    v-model="group.valuesText"
                    type="textarea"
                    :autosize="{ minRows: 1, maxRows: 3 }"
                    :placeholder="`规格值，如：红色,蓝色 或每行一个`"
                    :disabled="targetSubmitting"
                  />
                  <el-button
                    link
                    type="danger"
                    :disabled="targetSubmitting"
                    @click="removeTargetSpec(groupIndex)"
                  >移除</el-button>
                </div>
              </div>

              <div class="target-subpanel">
                <div class="target-subhead">
                  <div>
                    <span class="target-label">具体 SKU · {{ targetSkus.length }} 条</span>
                    <small>规格属性填 JSON 对象；保存前仍需通过通用及所选平台规则校验</small>
                  </div>
                  <el-button link type="primary" :disabled="targetSubmitting" @click="addTargetSku">
                    <el-icon><Plus /></el-icon>添加 SKU
                  </el-button>
                </div>
                <div
                  v-for="(row, skuIndex) in targetSkus"
                  :key="skuIndex"
                  class="target-sku-card"
                >
                  <div class="target-sku-fields">
                    <label>
                      <span>SKU 编码 <b>*</b></span>
                      <el-input v-model="row.skuCode" maxlength="64" placeholder="如 SKU-RED-XL" :disabled="targetSubmitting" />
                    </label>
                    <label class="wide">
                      <span>规格名称 <b>*</b></span>
                      <el-input v-model="row.name" maxlength="255" placeholder="如 红色 XL" :disabled="targetSubmitting" />
                    </label>
                    <label>
                      <span>价格（元） <b>*</b></span>
                      <el-input v-model="row.price" type="number" min="0" placeholder="0.00" :disabled="targetSubmitting" />
                    </label>
                    <label>
                      <span>库存 <b>*</b></span>
                      <el-input v-model="row.stock" type="number" min="0" step="1" placeholder="0" :disabled="targetSubmitting" />
                    </label>
                  </div>
                  <div class="target-sku-attrs">
                    <label>
                      <span>规格属性（JSON，可选）</span>
                      <el-input
                        v-model="row.attributesText"
                        :placeholder="targetPlatform === 'KUAISHOU' ? '如 {&quot;颜色&quot;:&quot;红色&quot;,&quot;尺码&quot;:&quot;XL&quot;}' : '如 {&quot;颜色&quot;:&quot;红色&quot;,&quot;尺码&quot;:&quot;XL&quot;}'"
                        :disabled="targetSubmitting"
                      />
                    </label>
                    <el-button
                      link
                      type="danger"
                      :disabled="targetSubmitting"
                      @click="removeTargetSku(skuIndex)"
                    >移除 SKU</el-button>
                  </div>
                </div>
              </div>
            </template>
          </div>

          <div class="target-toolbar">
            <span class="target-label">
              {{ targetMode === 'PUBLISH' ? `${targetPlatformLabel} · 目标店铺` : '目标店铺' }}
              <small class="target-filter-note">（拉取所选平台的已启用店铺）</small>
            </span>
            <div class="target-toolbar-actions">
              <span v-if="eligibleShopOptions.length" class="selected-count">已选 {{ selectedShopIds.length }} 家</span>
              <el-button v-if="eligibleShopOptions.length" link type="primary" @click="toggleAll">
                {{ allShopsSelected ? '取消全选' : '全选' }}
              </el-button>
            </div>
          </div>

          <div v-loading="shopsLoading" class="shop-list-wrap">
            <el-checkbox-group
              v-if="eligibleShopOptions.length"
              v-model="selectedShopIds"
              class="shop-list"
            >
              <el-checkbox
                v-for="shop in eligibleShopOptions"
                :key="shop.id"
                :value="shop.id"
                border
                class="shop-option"
              >
                <div class="shop-opt-body">
                  <div class="shop-opt-title">
                    <span class="shop-opt-name">{{ shop.name }}</span>
                    <el-tag :type="platformTone(shop.platform)" size="small" effect="light">
                      {{ platformLabel(shop.platform) }}
                    </el-tag>
                  </div>
                  <div class="shop-opt-meta">
                    {{ shop.orgName }} · 负责人 {{ shop.ownerName }}
                    <span v-if="shop.platformShopId"> · 平台店铺 ID {{ shop.platformShopId }}</span>
                  </div>
                </div>
              </el-checkbox>
            </el-checkbox-group>
            <div v-else-if="!shopsLoading" class="shop-empty">
              <template v-if="targetMode === 'PUBLISH' && !targetPlatform">
                <p>请先为商品选择上架平台</p>
                <span>选择后会自动拉取该平台的启用店铺；仅入库可暂不选择。</span>
              </template>
              <template v-else-if="targetMode === 'PUBLISH'">
                <p>没有符合「{{ targetPlatformLabel }}」的启用店铺</p>
                <span>请切换到其他上架平台，或先到「店铺管理」创建并启用对应平台的店铺。</span>
              </template>
              <template v-else>
                <p>暂无可用的启用店铺</p>
                <span>请先到「店铺管理」创建并启用店铺，再回来发布商品。</span>
              </template>
              <el-button
                v-if="targetMode === 'DELIST' || targetPlatform"
                type="primary"
                plain
                size="small"
                @click="goShops"
              >前往店铺管理</el-button>
            </div>
          </div>
        </template>

        <template v-else>
          <div class="batch-result">
            <div class="result-summary">
              <div class="rs-item created">
                <span class="rs-value">{{ batchResult.created.length }}</span>
                <span class="rs-label">已创建任务</span>
              </div>
              <div class="rs-item skipped">
                <span class="rs-value">{{ batchResult.skipped.length }}</span>
                <span class="rs-label">已跳过店铺</span>
              </div>
            </div>

            <div v-if="batchResult.created.length" class="result-block">
              <h4>已创建任务</h4>
              <ul>
                <li v-for="task in batchResult.created" :key="task.id">
                  <div class="task-main">
                    <span class="mono task-no">{{ task.taskNo }}</span>
                    <el-tag size="small" type="info" effect="light">{{ taskStatusLabel(task.status) }}</el-tag>
                  </div>
                  <div class="task-shop">{{ task.shopName }} · {{ platformLabel(task.platform) }}</div>
                </li>
              </ul>
            </div>

            <div v-if="batchResult.skipped.length" class="result-block skipped-block">
              <h4>已跳过店铺及原因</h4>
              <ul>
                <li v-for="skip in batchResult.skipped" :key="skip.shopId">
                  <div class="skip-shop">{{ shopNameOf(skip.shopId) }}</div>
                  <div class="skip-reason">
                    {{ skip.reason }}
                    <span v-if="skip.existingTaskId" class="skip-task">（关联任务 #{{ skip.existingTaskId }}）</span>
                  </div>
                </li>
              </ul>
            </div>

            <p class="result-note">
                任务已进入后台队列，由工作线程异步调用平台适配器。可前往「发布任务」查看实时状态；已配置稳定版凭据且处于启用状态的微信小店会提交微信上架审核，抖音、快手及未配置凭据的微信店铺仍使用 MOCK 模式。
            </p>
          </div>
        </template>
      </div>

      <template #footer>
        <template v-if="!batchResult">
          <el-button :disabled="targetSubmitting" @click="targetVisible = false">取消</el-button>
          <el-button
            :type="targetMode === 'DELIST' ? 'warning' : 'primary'"
            :loading="targetSubmitting"
            :disabled="targetDetailLoading || (targetMode === 'PUBLISH' && (!targetPlatform || !targetDetail)) || shopsLoading || eligibleShopOptions.length === 0 || selectedShopIds.length === 0"
            @click="submitTarget"
          >
            {{
              selectedShopIds.length > 0
                ? `确认创建 ${selectedShopIds.length} 条${targetModeLabel}任务`
                : '请选择目标店铺'
            }}
          </el-button>
        </template>
        <template v-else>
          <el-button @click="targetVisible = false">关闭</el-button>
          <el-button v-if="batchResult.created.length > 0" type="primary" @click="goTasks">
            前往任务中心
          </el-button>
        </template>
      </template>
    </el-dialog>

    <!-- 下发给下辖成员 -->
    <el-dialog
      v-model="distributeVisible"
      title="下发商品给下辖成员"
      width="min(700px, 94vw)"
      :close-on-click-modal="false"
      :show-close="!distributeSubmitting"
      @closed="resetDistribute"
    >
      <div class="target-wrapper distribute-wrapper">
        <div class="dist-products">
          <div class="target-label">本次下发的商品（{{ distributeProducts.length }} 件）</div>
          <div class="dist-product-list">
            <div v-for="product in distributeProducts" :key="product.id" class="dist-product-item">
              <div class="dp-icon"><el-icon :size="15"><Goods /></el-icon></div>
              <div class="dp-main">
                <span class="dp-title">{{ product.title }}</span>
                <span class="dp-meta">
                  <span class="mono">{{ product.productNo }}</span>
                  · {{ product.ownerName }} 创建
                </span>
              </div>
              <span v-if="product.distributed" class="dist-badge">上级下发</span>
            </div>
          </div>
        </div>

        <div class="target-notice distribute-notice">
          接收人无需复制即可在「商品仓库」查看，并将其发布 / 下架到自己的店铺；商品归属、编辑与删除权仍保留在原创建人。接收人如需修改内容，可将该下发商品「复制本地」为自己名下的新草稿，原商品不变。已能直接管理的成员以及已经下发过的组合会被自动跳过。
        </div>

        <template v-if="!distributionResult">
          <div class="target-toolbar">
            <span class="target-label">接收成员（仅显示您的在岗下辖成员）</span>
            <div class="target-toolbar-actions">
              <span v-if="eligibleRecipients.length" class="selected-count">
                已选 {{ selectedRecipientIds.length }} 人
              </span>
              <el-button v-if="eligibleRecipients.length" link type="primary" @click="toggleAllRecipients">
                {{ allRecipientsSelected ? '取消全选' : '全选' }}
              </el-button>
            </div>
          </div>

          <div v-loading="recipientsLoading" class="recipient-wrap">
            <el-checkbox-group
              v-if="eligibleRecipients.length"
              v-model="selectedRecipientIds"
              class="recipient-list"
            >
              <el-checkbox
                v-for="user in eligibleRecipients"
                :key="user.id"
                :value="user.id"
                border
                class="recipient-option"
              >
                <div class="recipient-body">
                  <div class="recipient-top">
                    <span class="recipient-name">{{ user.displayName }}</span>
                    <el-tag size="small" effect="light" round>
                      {{ roleLabel(user.roles[0] ?? '') }}
                    </el-tag>
                  </div>
                  <div class="recipient-meta">
                    {{ user.orgName }} · 账号 {{ user.username }}
                    <template v-if="user.parentName"> · 上级 {{ user.parentName }}</template>
                  </div>
                </div>
              </el-checkbox>
            </el-checkbox-group>
            <div v-else-if="!recipientsLoading" class="shop-empty">
              <p>暂无可下发的下辖成员</p>
              <span>成员账号只能由上一级创建。请先在「人员管理」为您的下级开通并启用账号，再回来下发商品。</span>
              <el-button type="primary" plain size="small" @click="goUsers">前往人员管理</el-button>
            </div>
          </div>

          <div class="dist-note-field">
            <div class="target-label">下发说明 <span class="optional">可选</span></div>
            <el-input
              v-model="distributeNote"
              type="textarea"
              :rows="2"
              maxlength="500"
              show-word-limit
              resize="none"
              placeholder="给接收成员的说明，例如：这批新品请在本周内完成上架"
            />
          </div>
        </template>

        <template v-else>
          <div class="batch-result distribution-result">
            <div class="result-summary">
              <div class="rs-item created">
                <span class="rs-value">{{ distributionResult.created.length }}</span>
                <span class="rs-label">已成功下发</span>
              </div>
              <div class="rs-item skipped">
                <span class="rs-value">{{ distributionResult.skipped.length }}</span>
                <span class="rs-label">已跳过</span>
              </div>
            </div>

            <div v-if="distributionResult.created.length" class="result-block">
              <h4>成功下发记录</h4>
              <ul>
                <li v-for="record in distributionResult.created" :key="record.id">
                  <div class="task-main dist-record">
                    <span class="dist-rec-title">{{ record.productTitle }}</span>
                    <span class="dist-arrow">→</span>
                    <span class="dist-rec-user">{{ record.toUserName }}</span>
                  </div>
                  <div class="skip-reason">
                    {{ record.fromUserName }} 下发<span v-if="record.note"> · {{ record.note }}</span>
                  </div>
                </li>
              </ul>
            </div>

            <div v-if="distributionResult.skipped.length" class="result-block skipped-block">
              <h4>已跳过及原因</h4>
              <ul>
                <li
                  v-for="(skip, index) in distributionResult.skipped"
                  :key="`${skip.productId}-${skip.recipientId}-${index}`"
                >
                  <div class="skip-shop">
                    {{ productTitleOf(skip.productId) }} → {{ recipientNameOf(skip.recipientId) }}
                  </div>
                  <div class="skip-reason">{{ skip.reason }}</div>
                </li>
              </ul>
            </div>

            <p class="result-note">
              成功下发的商品已立即出现在接收成员的「商品仓库」中，并标注「上级下发」。接收人可将其发布 / 下架到自己的店铺，但不能编辑或删除原商品；如需修改内容，可使用「复制本地」生成自己的草稿。
            </p>
          </div>
        </template>
      </div>

      <template #footer>
        <template v-if="!distributionResult">
          <el-button :disabled="distributeSubmitting" @click="distributeVisible = false">取消</el-button>
          <el-button
            type="primary"
            :loading="distributeSubmitting"
            :disabled="recipientsLoading || selectedRecipientIds.length === 0"
            @click="submitDistribute"
          >
            {{
              selectedRecipientIds.length > 0
                ? `确认下发给 ${selectedRecipientIds.length} 名成员`
                : '请选择接收成员'
            }}
          </el-button>
        </template>
        <template v-else>
          <el-button @click="distributeVisible = false">关闭</el-button>
          <el-button
            v-if="distributionResult.created.length > 0"
            type="primary"
            plain
            @click="goUsers"
          >
            查看人员管理
          </el-button>
        </template>
      </template>
    </el-dialog>
    <HotCollectDialog
      v-model="hotVisible"
      :editing="editingId !== null"
      @apply="applyOfficialLink"
      @apply-search="applySearchBatch"
    />
    <WechatShareImportDialog
      v-model="shareImportVisible"
      :editing="editingId !== null"
      @apply="applyOfficialLink"
    />
    <AiGenerateDialog v-model="aiVisible" @apply="applyAi" />
    <SendProductsDialog v-model="sendVisible" :preselect-ids="selectedProductIds" />
  </div>
</template>

<style scoped>
.products-page .page-head p {
  line-height: 1.7;
}
.scope-tip {
  font-size: 12px;
  color: #94a3b8;
}

.product-cell {
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
}
.p-thumb {
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  border-radius: 10px;
  overflow: hidden;
  background: #f1f5f9;
  border: 1px solid #eef2f7;
}
.p-thumb-placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
}
.p-info {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.p-title {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 280px;
}
.p-no {
  margin-top: 2px;
  font-size: 11px;
  color: #94a3b8;
  letter-spacing: -0.01em;
  white-space: nowrap;
}
.cell-main {
  display: block;
  font-size: 13px;
  color: #334155;
  line-height: 1.5;
}
.sku-count {
  font-weight: 500;
}
.price-range {
  font-variant-numeric: tabular-nums;
}
.cell-time {
  font-size: 12px;
  color: #64748b;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.row-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 1px 2px;
  margin-left: -6px;
}
.row-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.row-actions :deep(.el-button.is-link) {
  padding: 4px 6px;
  height: auto;
  font-size: 12.5px;
}
.empty-block {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 34px 0;
}
.empty-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 56px;
  margin-bottom: 4px;
  color: #818cf8;
  background: #eef2ff;
  border-radius: 16px;
}
.empty-block p {
  margin: 0;
  font-size: 13px;
  color: #64748b;
}
.empty-hint {
  font-size: 12px;
  color: #94a3b8;
}

/* ── 商品表单 ─────────────────────────────── */
.form-body {
  max-height: 68vh;
  overflow-y: auto;
  padding: 2px 6px 2px 2px;
}
.form-collect-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin: 0 0 16px;
  padding: 11px 13px;
  border: 1px solid #dfe3fb;
  border-radius: 10px;
  background: #f6f7ff;
}
.form-collect-bar > div { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.form-collect-bar strong { color: #3f46a8; font-size: 13px; }
.form-collect-bar span { color: #69708d; font-size: 12px; line-height: 1.6; }
.form-collect-bar .el-button { flex: 0 0 auto; }
.form-batch-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin: 0 0 12px;
  padding: 12px 13px;
  border: 1px solid #b9d7c5;
  border-radius: 10px;
  background: linear-gradient(105deg, #f1faf4 0%, #f8fcfa 100%);
}
.form-batch-main {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  min-width: 0;
  font-size: 12px;
  line-height: 1.65;
  color: #4b6357;
}
.form-batch-badge {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  background: #24764e;
  color: #fff;
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.02em;
}
.form-batch-main strong {
  max-width: 100%;
  overflow: hidden;
  color: #1e4635;
  font-size: 13px;
  font-weight: 650;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.form-batch-actions { display: flex; flex: 0 0 auto; gap: 6px; }
.form-batch-actions .el-button + .el-button { margin-left: 0; }
.form-section-title {
  display: flex;
  align-items: center;
  margin: 2px 0 12px;
  font-size: 12.5px;
  font-weight: 650;
  color: #334155;
  letter-spacing: 0.01em;
}
.form-section-title::before {
  content: '';
  width: 3px;
  height: 13px;
  margin-right: 7px;
  border-radius: 3px;
  background: #6366f1;
}
.form-section-title.inline {
  display: inline-flex;
  margin: 0;
}
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px 16px;
  margin-bottom: 20px;
}
.span-2 {
  grid-column: span 2;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}
.field-label {
  display: block;
  font-size: 12px;
  font-weight: 500;
  color: #64748b;
  line-height: 1.5;
}
.field-note {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.6;
  color: #64748b;
}
.req {
  color: #f43f5e;
}
.mono-input :deep(input),
.mono-input :deep(textarea) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
.sku-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin: 0 0 12px;
}
.sku-tip {
  margin-left: 8px;
  font-size: 11.5px;
  color: #94a3b8;
}
.sku-card {
  padding: 11px 13px 12px;
  margin-bottom: 10px;
  background: #fafbfe;
  border: 1px solid #eef2f7;
  border-radius: 12px;
}
.sku-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.sku-index {
  font-size: 11.5px;
  font-weight: 600;
  color: #6366f1;
  letter-spacing: 0.02em;
}
.sku-row {
  display: grid;
  grid-template-columns: minmax(120px, 1fr) minmax(150px, 1.4fr) 130px 118px;
  gap: 10px;
  align-items: start;
}
.mini-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}
.mini-field :deep(.el-input-number) {
  width: 100%;
}
.sku-attr-row {
  margin-top: 9px;
}
.sku-attr-row .field-label {
  margin-bottom: 5px;
}
.wechat-panel {
  margin-bottom: 22px;
}
.sku-wechat-row {
  display: grid;
  grid-template-columns: minmax(170px, 0.8fr) minmax(0, 1.6fr);
  gap: 12px;
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #e6e9f5;
}
.sku-wechat-row .field-label {
  margin-bottom: 5px;
}
.form-footnote {
  margin-top: 4px;
  padding: 10px 12px;
  font-size: 11.5px;
  line-height: 1.7;
  color: #64748b;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}

/* ── 发布 / 下架弹窗 ─────────────────────── */
.target-wrapper {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.target-product {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  background: #f8faff;
  border: 1px solid #e8edfb;
  border-radius: 12px;
}
.tp-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  color: #4f46e5;
  background: #eef2ff;
  border-radius: 11px;
}
.tp-info {
  min-width: 0;
}
.tp-title {
  font-size: 13.5px;
  font-weight: 650;
  color: #0f172a;
  line-height: 1.5;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.tp-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-top: 2px;
  font-size: 11.5px;
  color: #94a3b8;
}
.target-notice {
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #475569;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}
.target-notice.delist {
  color: #92400e;
  background: #fffbeb;
  border-color: #fde68a;
}
.target-listing-config {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 14px;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  background: #f8fafc;
}
.target-platform-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.target-platform-select {
  width: 220px;
  flex-shrink: 0;
}
.target-field-hint {
  margin-top: 4px;
  font-size: 12px;
  color: #64748b;
}
.required-dot {
  color: #dc2626;
}
.target-platform-hint {
  padding: 12px 14px;
  border: 1px dashed #cbd5e1;
  border-radius: 10px;
  background: #fff;
  color: #64748b;
  font-size: 12.5px;
  line-height: 1.7;
}
.target-config-heading {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
  color: #1e293b;
  font-size: 13px;
  font-weight: 700;
}
.target-config-heading small,
.target-subhead small {
  color: #64748b;
  font-size: 11.5px;
  font-weight: 400;
}
.target-subpanel {
  padding: 12px;
  border: 1px solid #e8edf5;
  border-radius: 10px;
  background: #fff;
}
.target-subhead {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}
.target-subempty {
  color: #94a3b8;
  font-size: 12px;
  line-height: 1.7;
}
.target-spec-row {
  display: grid;
  grid-template-columns: 180px minmax(0, 1fr) auto;
  align-items: start;
  gap: 8px;
  margin-top: 8px;
}
.target-sku-card {
  padding: 10px 0;
  border-top: 1px dashed #e2e8f0;
}
.target-sku-card:first-of-type {
  border-top: 0;
}
.target-sku-fields {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 1.15fr) 110px 90px;
  gap: 8px;
}
.target-sku-fields label,
.target-sku-attrs label {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  color: #64748b;
  font-size: 11.5px;
}
.target-sku-fields label b {
  color: #dc2626;
  font-weight: 500;
}
.target-sku-attrs {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  margin-top: 8px;
}
.target-sku-attrs label {
  flex: 1;
  min-width: 0;
}
.target-filter-note {
  color: #64748b;
  font-weight: 400;
}
.target-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.target-label {
  font-size: 12.5px;
  font-weight: 600;
  color: #334155;
}
.target-toolbar-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}
.selected-count {
  font-size: 12px;
  color: #64748b;
}
.shop-list-wrap {
  min-height: 64px;
  max-height: 300px;
  overflow-y: auto;
  padding: 2px;
}
.shop-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.shop-option {
  width: 100%;
  height: auto;
  margin: 0 !important;
  padding: 10px 12px;
  align-items: flex-start;
  border-radius: 12px;
  transition:
    border-color 0.15s,
    background-color 0.15s;
}
.shop-option :deep(.el-checkbox__input) {
  margin-top: 3px;
}
.shop-option :deep(.el-checkbox__label) {
  flex: 1;
  min-width: 0;
  padding-left: 10px;
  white-space: normal;
  line-height: 1.5;
}
.shop-option.is-checked {
  background: #f5f3ff;
  border-color: #818cf8;
}
.shop-option:hover {
  border-color: #a5b4fc;
}
.shop-opt-body {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}
.shop-opt-title {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
}
.shop-opt-name {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
}
.shop-opt-meta {
  font-size: 11.5px;
  line-height: 1.6;
  color: #94a3b8;
  word-break: break-word;
}
.shop-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 24px 12px;
  text-align: center;
}
.shop-empty p {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: #475569;
}
.shop-empty span {
  margin-bottom: 6px;
  font-size: 12px;
  color: #94a3b8;
}

.batch-result {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.result-summary {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}
.rs-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 1px;
  padding: 12px 10px;
  border-radius: 12px;
  border: 1px solid #eef2f7;
  background: #f8fafc;
}
.rs-item.created {
  background: #f0fdf4;
  border-color: #bbf7d0;
}
.rs-item.skipped {
  background: #fffbeb;
  border-color: #fde68a;
}
.rs-value {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.3;
  color: #0f172a;
  font-variant-numeric: tabular-nums;
}
.rs-item.created .rs-value {
  color: #15803d;
}
.rs-item.skipped .rs-value {
  color: #b45309;
}
.rs-label {
  font-size: 11.5px;
  color: #64748b;
}
.result-block h4 {
  margin: 0 0 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: #334155;
}
.result-block ul {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 168px;
  overflow-y: auto;
}
.result-block li {
  padding: 8px 10px;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}
.task-main {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.task-no {
  font-size: 11.5px;
  color: #475569;
  word-break: break-all;
}
.task-shop {
  margin-top: 3px;
  font-size: 11.5px;
  color: #94a3b8;
}
.skipped-block li {
  background: #fffdf5;
  border-color: #fef3c7;
}
.skip-shop {
  font-size: 12.5px;
  font-weight: 600;
  color: #475569;
}
.skip-reason {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.6;
  color: #b45309;
  word-break: break-word;
}
.skip-task {
  color: #94a3b8;
  font-size: 11px;
}
.result-note {
  margin: 0;
  padding: 10px 12px;
  font-size: 11.5px;
  line-height: 1.7;
  color: #64748b;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}

@media (max-width: 760px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
  .span-2 {
    grid-column: auto;
  }
  .sku-row {
    grid-template-columns: 1fr 1fr;
  }
}

/* ── 上级下发 ─────────────────────────────────────────── */
.p-title-line {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.dist-badge {
  display: inline-flex;
  align-items: center;
  flex: 0 0 auto;
  height: 19px;
  padding: 0 6px;
  font-size: 10px;
  font-weight: 600;
  line-height: 1;
  color: #4338ca;
  background: #eef2ff;
  border: 1px solid #c7d2fe;
  border-radius: 999px;
  white-space: nowrap;
}
.dist-by {
  display: block;
  margin-top: 1px;
  overflow: hidden;
  font-size: 10.5px;
  line-height: 1.5;
  color: #6366f1;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.distribute-wrapper {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.dist-products {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.dist-product-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 148px;
  padding: 7px;
  overflow-y: auto;
  background: #f8faff;
  border: 1px solid #e5eaf8;
  border-radius: 12px;
}
.dist-product-item {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 7px 9px;
  background: #ffffff;
  border: 1px solid #edf0f9;
  border-radius: 9px;
}
.dp-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 28px;
  width: 28px;
  height: 28px;
  color: #4f46e5;
  background: #eef2ff;
  border-radius: 8px;
}
.dp-main {
  display: flex;
  flex: 1 1 0;
  flex-direction: column;
  min-width: 0;
}
.dp-title {
  overflow: hidden;
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.5;
  color: #1e293b;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dp-meta {
  overflow: hidden;
  font-size: 10.5px;
  line-height: 1.55;
  color: #94a3b8;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.distribute-notice {
  margin: 0;
  background: #f5f3ff;
  border-color: #e4e0ff;
  color: #64748b;
}
.recipient-wrap {
  min-height: 98px;
}
.recipient-list {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  width: 100%;
  max-height: 210px;
  padding: 2px;
  overflow-y: auto;
}
.recipient-list :deep(.recipient-option) {
  width: 100%;
  height: auto;
  margin: 0;
  padding: 9px 10px;
  align-items: flex-start;
  border-radius: 11px;
  background: #ffffff;
  border-color: #e6eaf5;
}
.recipient-list :deep(.recipient-option.is-checked) {
  background: #f5f3ff;
  border-color: #818cf8;
}
.recipient-list :deep(.recipient-option .el-checkbox__input) {
  margin-top: 2px;
}
.recipient-list :deep(.recipient-option .el-checkbox__label) {
  flex: 1 1 0;
  min-width: 0;
  padding-left: 8px;
  white-space: normal;
  line-height: 1.5;
}
.recipient-body {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}
.recipient-top {
  display: flex;
  align-items: center;
  gap: 6px;
}
.recipient-name {
  overflow: hidden;
  font-size: 12.5px;
  font-weight: 600;
  color: #1e293b;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.recipient-top :deep(.el-tag) {
  height: 18px;
  padding: 0 6px;
  font-size: 10px;
}
.recipient-meta {
  overflow: hidden;
  font-size: 10.5px;
  line-height: 1.55;
  color: #94a3b8;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dist-note-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.dist-note-field .optional {
  margin-left: 4px;
  font-weight: 400;
  color: #94a3b8;
}
.distribution-result {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.dist-record {
  flex-wrap: wrap;
  gap: 6px;
  font-size: 12.5px;
}
.dist-rec-title {
  font-weight: 600;
  color: #1e293b;
}
.dist-rec-user {
  font-weight: 600;
  color: #4338ca;
}
.dist-arrow {
  color: #a5b4fc;
  font-weight: 600;
}

/* ── 商品媒体、AI 工坊与平台规格 ─────────────────────── */
.media-input-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.media-input-row > .el-input {
  flex: 1 1 260px;
  min-width: 180px;
}
.hidden-file {
  display: none;
}
.media-preview-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 7px;
}
.main-preview {
  width: 58px;
  height: 58px;
  flex: 0 0 auto;
  border-radius: 9px;
  border: 1px solid #e8edf7;
  background: #f8fafc;
}
.media-preview-tip {
  font-size: 11.5px;
  color: #94a3b8;
  line-height: 1.6;
}
.video-preview {
  margin-top: 8px;
  width: 248px;
  max-width: 100%;
  max-height: 150px;
  border-radius: 10px;
  background: #0f172a;
  object-fit: contain;
}
.label-with-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.field-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.spec-overview-hint {
  margin: -3px 0 10px;
  font-size: 11.5px;
  line-height: 1.7;
  color: #64748b;
}
.spec-platform-card {
  margin-bottom: 10px;
  padding: 10px 12px 12px;
  border: 1px solid #e8edf7;
  border-radius: 12px;
  background: #fafbfe;
}
.spec-plat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.spec-plat-name {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  flex-wrap: wrap;
}
.spec-plat-sub {
  font-size: 11.5px;
  color: #64748b;
}
.spec-empty {
  padding: 8px 1px 1px;
  font-size: 11.5px;
  line-height: 1.6;
  color: #94a3b8;
}
.spec-row {
  display: grid;
  grid-template-columns: 150px minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}
.spec-row :deep(.el-button) {
  height: auto;
  padding: 4px 0;
  font-size: 12px;
}
.spec-anchor-cell {
  min-width: 0;
}
.sku-head {
  margin-top: 20px;
}

/* ── 保存失败的字段定位与错误摘要 ─────────────────────── */
.form-body :deep(.validation-anchor--invalid) {
  outline: 2px solid #f56c6c;
  outline-offset: 3px;
  border-radius: 8px;
  background-color: rgba(245, 108, 108, 0.05);
  animation: product-validation-pulse 0.7s ease-out 1;
}
@keyframes product-validation-pulse {
  0% { box-shadow: 0 0 0 0 rgba(245, 108, 108, 0.45); }
  100% { box-shadow: 0 0 0 8px rgba(245, 108, 108, 0); }
}
.validation-summary {
  max-height: 118px;
  overflow-y: auto;
  margin-bottom: 10px;
  padding: 9px 12px;
  text-align: left;
  border: 1px solid #fbc4c4;
  border-radius: 10px;
  background: #fef0f0;
  color: #b03a3a;
  font-size: 12.5px;
  line-height: 1.65;
}
.validation-summary-title {
  margin-bottom: 2px;
  font-weight: 650;
}
.validation-summary-list {
  margin: 0;
  padding-left: 18px;
}
.validation-summary-list li + li {
  margin-top: 2px;
}
.validation-summary-link {
  padding: 0;
  border: 0;
  background: none;
  color: inherit;
  font: inherit;
  text-align: left;
  text-decoration: underline;
  text-underline-offset: 2px;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.validation-summary-link:hover {
  color: #d64545;
}
.validation-summary-link:focus-visible {
  outline: 2px solid #f56c6c;
  outline-offset: 2px;
  border-radius: 3px;
}
@media (prefers-reduced-motion: reduce) {
  .form-body :deep(.validation-anchor--invalid) {
    animation: none;
  }
}

@media (max-width: 760px) {
  .recipient-list {
    grid-template-columns: 1fr;
  }
  .spec-row {
    grid-template-columns: 1fr;
  }
}
</style>
