<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Collection, Delete, MagicStick, Plus, Refresh, UploadFilled } from '@element-plus/icons-vue'
import { mediaApi } from '@/api/media'
import { wechatApi } from '@/api/wechat'
import { validationIssue, type ValidationIssue } from '@/utils/validationFocus'
import type {
  WeChatAttributeRule,
  WeChatCatalog,
  WeChatCategoryRule,
  WeChatExtraServiceRule,
  WeChatRuleCondition,
  WeChatShopOption,
  WechatProductForm,
} from '@/api/types'

const model = defineModel<WechatProductForm>({ required: true })
const props = defineProps<{
  fallbackHeadImages: string[]
  fallbackTitle?: string
  /** Generic product video, also used as WeChat head_videos. */
  promoVideoUrl?: string
  /** Existing products may be bound to one saved application shop only. */
  editing?: boolean
  lockSourceShop?: boolean
}>()

const uploading = ref<'' | 'head' | 'desc'>('')
const WECHAT_IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/bmp', 'image/webp']
const IMAGE_MAX_BYTES = 10 * 1024 * 1024

const DELIVER_METHODS = [
  { value: 0, label: '快递发货' },
  { value: 1, label: '无需快递 · 手机号发货' },
  { value: 3, label: '无需快递 · 可选发货账号' },
]
const DELIVER_ACCOUNTS = [
  { value: 1, label: '微信 openid' },
  { value: 2, label: 'QQ 号' },
  { value: 3, label: '手机号' },
  { value: 4, label: '邮箱' },
]
const RETURN_OPTIONS = [
  { value: 0, label: '不支持七天无理由' },
  { value: 1, label: '支持七天无理由' },
  { value: 2, label: '支持（定制商品除外）' },
  { value: 3, label: '支持（使用后不支持）' },
]
const LIMITED_OPTIONS = [
  { value: 0, label: '不限购' },
  { value: 1, label: '按自然日限购' },
  { value: 2, label: '按自然周限购' },
  { value: 3, label: '按自然月限购' },
  { value: 4, label: '按自然年限购' },
]
const FIXED_EXTRA_KEYS = new Set([
  'seven_day_return',
  'freight_insurance',
  'damage_guarantee',
  'fake_one_pay_three',
  'exchange_support',
  'onsite_installation',
])

interface CategoryNode {
  value: string
  label: string
  children?: CategoryNode[]
}

// ── 账号资料：只读取所选店铺的实时数据 ─────────────────────────
const shops = ref<WeChatShopOption[]>([])
const shopsLoaded = ref(false)
const shopsLoading = ref(false)
const shopsError = ref('')
const catalog = ref<WeChatCatalog | null>(null)
const catalogLoading = ref(false)
const catalogError = ref('')
const rule = ref<WeChatCategoryRule | null>(null)
const ruleLoading = ref(false)
const ruleError = ref('')
const pickedAfterSale = ref('')
let shopsRequest = 0
let catalogRequest = 0
let ruleRequest = 0

const currentCatalog = computed(() =>
  catalog.value && catalog.value.shopId === model.value.sourceShopId ? catalog.value : null,
)
const configuredShops = computed(() => shops.value.filter((shop) => shop.active && shop.configured))
const sourceLocked = computed(() => !!props.lockSourceShop && !!model.value.sourceShopId)
const sourceUnavailable = computed(
  () =>
    shopsLoaded.value &&
    !!model.value.sourceShopId &&
    !configuredShops.value.some((shop) => shop.id === model.value.sourceShopId),
)

const categoryTree = computed<CategoryNode[]>(() => {
  const entries = currentCatalog.value?.categories ?? []
  const nodes = new Map<string, CategoryNode>()
  for (const category of entries) {
    nodes.set(category.id, { value: category.id, label: category.name || category.id })
  }
  const roots: CategoryNode[] = []
  for (const category of entries) {
    const node = nodes.get(category.id)!
    const parent = category.parentId ? nodes.get(category.parentId) : undefined
    if (parent && parent !== node) {
      if (!parent.children) parent.children = []
      parent.children.push(node)
    } else {
      roots.push(node)
    }
  }
  // An empty children array makes Element Plus render an expand arrow with no
  // content; leaf categories must omit `children` entirely.
  const prune = (list: CategoryNode[]) => {
    for (const node of list) {
      if (node.children?.length) prune(node.children)
      else delete node.children
    }
  }
  prune(roots)
  return roots
})

const leafCategoryId = computed(() => {
  const ids = model.value.categoryIds.filter(Boolean)
  return ids[ids.length - 1] ?? ''
})
const categoryPath = computed(
  () => currentCatalog.value?.categories.find((item) => item.id === leafCategoryId.value)?.path ?? '',
)

const productRuleRows = computed(() =>
  (rule.value?.productAttributes ?? [])
    .map((definition) => ({
      definition,
      row: model.value.attributes.find((item) => item.key === definition.name),
    }))
    .filter((item): item is { definition: WeChatAttributeRule; row: { key: string; value: string } } => !!item.row),
)
const saleRuleRows = computed(() =>
  (rule.value?.saleAttributes ?? [])
    .map((definition) => ({
      definition,
      row: model.value.saleAttributes.find((item) => item.key === definition.name),
    }))
    .filter((item): item is { definition: WeChatAttributeRule; row: { key: string; value: string } } => !!item.row),
)
const customAttributes = computed(() =>
  rule.value
    ? model.value.attributes.filter((row) => !rule.value!.productAttributes.some((item) => item.name === row.key))
    : model.value.attributes,
)
/** Stable DOM anchors for attribute rows: index inside the persisted arrays. */
function attributeIndex(row: { key: string; value: string }): number {
  return model.value.attributes.indexOf(row)
}
function saleAttributeIndex(row: { key: string; value: string }): number {
  return model.value.saleAttributes.indexOf(row)
}
const dynamicExtraRules = computed<WeChatExtraServiceRule[]>(() =>
  (rule.value?.extraServices ?? []).filter((item) => !FIXED_EXTRA_KEYS.has(item.name)),
)
const sevenDayOptions = computed(() => {
  const service = rule.value?.extraServices.find((item) => item.name === 'seven_day_return')
  const allowed = new Set((service?.options ?? []).map((item) => Number(item)).filter((item) => Number.isInteger(item)))
  const filtered = RETURN_OPTIONS.filter((item) => allowed.has(item.value))
  return filtered.length ? filtered : RETURN_OPTIONS
})

function shopOptionLabel(shop: WeChatShopOption): string {
  if (!shop.configured) return `${shop.name} · 未配置凭据`
  if (!shop.active) return `${shop.name} · 已停用`
  return shop.name
}

function formatTime(value: string): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const pad = (num: number) => String(num).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

async function loadShops() {
  const seq = ++shopsRequest
  shopsLoading.value = true
  shopsError.value = ''
  try {
    const result = await wechatApi.shops()
    if (seq !== shopsRequest) return
    shops.value = result
    shopsLoaded.value = true
  } catch (error) {
    if (seq !== shopsRequest) return
    shopsError.value = error instanceof Error ? error.message : '读取微信小店列表失败'
  } finally {
    if (seq === shopsRequest) shopsLoading.value = false
  }
}

function chooseDefaultShop() {
  // Keep legacy products without sourceShopId in their previous fan-out mode
  // until the user explicitly binds an account. New products get a default.
  if (!props.editing && !model.value.sourceShopId && configuredShops.value.length) {
    model.value.sourceShopId = configuredShops.value[0].id
  }
}

async function loadCatalog() {
  const shopId = model.value.sourceShopId
  if (!shopId) return
  const seq = ++catalogRequest
  ruleRequest += 1
  catalogLoading.value = true
  catalogError.value = ''
  rule.value = null
  ruleError.value = ''
  ruleLoading.value = false
  try {
    const result = await wechatApi.catalog(shopId)
    if (seq !== catalogRequest || model.value.sourceShopId !== shopId) return
    catalog.value = result
    const leaf = leafCategoryId.value
    if (leaf) {
      if (result.categories.some((item) => item.id === leaf && item.leaf)) {
        await loadRule(leaf)
      } else {
        // The refreshed account no longer offers the previous leaf.
        model.value.categoryIds = []
        model.value.attributes = []
        model.value.saleAttributes = []
        model.value.extraServices = {}
      }
    }
  } catch (error) {
    if (seq !== catalogRequest || model.value.sourceShopId !== shopId) return
    catalog.value = null
    catalogError.value = error instanceof Error ? error.message : '读取微信小店账号资料失败'
    rule.value = null
  } finally {
    if (seq === catalogRequest) catalogLoading.value = false
  }
}

async function refreshCatalog() {
  if (!model.value.sourceShopId || catalogLoading.value) {
    if (!model.value.sourceShopId) ElMessage.warning('请先选择已配置凭据的启用中微信小店')
    return
  }
  await loadCatalog()
}

function defaultRuleValue(definition: WeChatAttributeRule): string {
  if (definition.type === 'single_select' && definition.options.length === 1) return definition.options[0]
  return ''
}

function applyRule(next: WeChatCategoryRule) {
  const previous = rule.value
  const oldRuleNames = new Set([
    ...(previous?.productAttributes ?? []).map((item) => item.name),
    ...(previous?.saleAttributes ?? []).map((item) => item.name),
  ])
  const previousValues = new Map<string, string>()
  for (const row of model.value.attributes) previousValues.set(row.key, row.value)
  const existingSaleValues = new Map<string, string>()
  for (const row of model.value.saleAttributes) existingSaleValues.set(row.key, row.value)

  const newProductNames = new Set(next.productAttributes.map((item) => item.name))
  // On the first rule read, unmatched saved attributes are kept as custom
  // values. After a deliberate rule change, old rule rows are dropped but
  // explicitly added custom rows survive.
  const customRows = previous
    ? model.value.attributes.filter((row) => !oldRuleNames.has(row.key))
    : model.value.attributes.filter((row) => !newProductNames.has(row.key))
  for (const row of customRows) {
    if (previousValues.has(row.key) && !oldRuleNames.has(row.key)) {
      previousValues.set(row.key, row.value)
    }
  }
  model.value.attributes = [
    ...next.productAttributes.map((item) => ({
      key: item.name,
      value: previousValues.get(item.name) ?? defaultRuleValue(item),
    })),
    ...customRows.filter((row) => !newProductNames.has(row.key)),
  ]
  model.value.saleAttributes = next.saleAttributes.map((item) => ({
    key: item.name,
    value: existingSaleValues.get(item.name) ?? defaultRuleValue(item),
  }))
  const nextExtras: Record<string, string> = {}
  for (const service of next.extraServices) {
    if (FIXED_EXTRA_KEYS.has(service.name)) continue
    const existing = model.value.extraServices?.[service.name]
    nextExtras[service.name] = existing ?? (service.type === 'select_one' && service.options.length === 1 ? service.options[0] : '')
  }
  model.value.extraServices = nextExtras
  const allowedReturn = sevenDayOptionsFrom(next)
  if (allowedReturn.length && !allowedReturn.some((item) => item.value === model.value.sevenDayReturn)) {
    model.value.sevenDayReturn = allowedReturn[0].value
  }
  rule.value = next
}

function sevenDayOptionsFrom(source: WeChatCategoryRule) {
  const service = source.extraServices.find((item) => item.name === 'seven_day_return')
  const allowed = new Set((service?.options ?? []).map((item) => Number(item)).filter((item) => Number.isInteger(item)))
  const filtered = RETURN_OPTIONS.filter((item) => allowed.has(item.value))
  return filtered.length ? filtered : RETURN_OPTIONS
}

async function loadRule(categoryId = leafCategoryId.value, keepExistingRule = false) {
  const shopId = model.value.sourceShopId
  if (!shopId || !categoryId) return
  if (!currentCatalog.value) return
  const seq = ++ruleRequest
  ruleLoading.value = true
  ruleError.value = ''
  if (!keepExistingRule) rule.value = null
  try {
    const result = await wechatApi.categoryRule(shopId, categoryId, model.value.brandId)
    if (
      seq !== ruleRequest ||
      model.value.sourceShopId !== shopId ||
      leafCategoryId.value !== categoryId
    ) {
      return
    }
    applyRule(result)
  } catch (error) {
    if (seq !== ruleRequest) return
    rule.value = null
    ruleError.value = error instanceof Error ? error.message : '读取当前类目的填写规则失败'
  } finally {
    if (seq === ruleRequest) ruleLoading.value = false
  }
}

function refreshRule() {
  if (!currentCatalog.value) {
    ElMessage.warning('请先成功读取当前微信小店账号资料')
    return
  }
  if (!leafCategoryId.value) {
    ElMessage.warning('请先选择类目到末级')
    return
  }
  if (ruleLoading.value) return
  void loadRule(leafCategoryId.value, true)
}

function resetRuleValues() {
  model.value.attributes = []
  model.value.saleAttributes = []
  model.value.extraServices = {}
  rule.value = null
  ruleError.value = ''
}

function onCategoryChanged() {
  ruleError.value = ''
  if (!leafCategoryId.value) {
    resetRuleValues()
    return
  }
  resetRuleValues()
}

function onShopChanged() {
  // Account data and IDs are shop-specific. Switching stores starts a fresh
  // catalogue selection instead of silently reusing another store's IDs.
  model.value.categoryIds = []
  model.value.attributes = []
  model.value.saleAttributes = []
  model.value.extraServices = {}
  model.value.freightTemplateId = ''
  model.value.afterSaleAddressId = ''
  pickedAfterSale.value = ''
  rule.value = null
  ruleError.value = ''
}

watch(
  () => model.value.sourceShopId,
  (shopId, previous) => {
    if (shopId === previous) return
    catalogRequest += 1
    ruleRequest += 1
    catalog.value = null
    catalogError.value = ''
    catalogLoading.value = false
    rule.value = null
    ruleError.value = ''
    ruleLoading.value = false
    if (!shopId) {
      if (shopsLoaded.value) chooseDefaultShop()
      return
    }
    if (shopsLoaded.value) void loadCatalog()
  },
)

watch(leafCategoryId, (leaf, previous) => {
  if (leaf === previous) return
  ruleRequest += 1
  rule.value = null
  ruleError.value = ''
  ruleLoading.value = false
  if (!leaf || !currentCatalog.value) return
  if (!currentCatalog.value.categories.some((item) => item.id === leaf && item.leaf)) return
  void loadRule(leaf)
})

watch(sevenDayOptions, (options) => {
  if (!options.some((item) => item.value === model.value.sevenDayReturn)) {
    model.value.sevenDayReturn = options[0].value
  }
})

watch(
  () => currentCatalog.value?.afterSalesContents.join('\u0000') ?? '',
  () => {
    if (pickedAfterSale.value && !currentCatalog.value?.afterSalesContents.includes(pickedAfterSale.value)) {
      pickedAfterSale.value = ''
    }
  },
)

function syncRowsForCurrentRule() {
  const activeRule = rule.value
  if (!activeRule) return
  for (const definition of activeRule.productAttributes) {
    if (!model.value.attributes.some((row) => row.key === definition.name)) {
      model.value.attributes.push({ key: definition.name, value: defaultRuleValue(definition) })
    }
  }
  for (const definition of activeRule.saleAttributes) {
    if (!model.value.saleAttributes.some((row) => row.key === definition.name)) {
      model.value.saleAttributes.push({ key: definition.name, value: defaultRuleValue(definition) })
    }
  }
  if (!model.value.extraServices) model.value.extraServices = {}
  for (const service of activeRule.extraServices) {
    if (FIXED_EXTRA_KEYS.has(service.name)) continue
    if (model.value.extraServices[service.name] === undefined) {
      model.value.extraServices[service.name] =
        service.type === 'select_one' && service.options.length === 1 ? service.options[0] : ''
    }
  }
}

// The parent replaces the whole form object when opening another product or a
// fresh create dialog. Re-attach missing rule rows to the new object without
// discarding saved values that already match the active category.
watch(
  () => model.value,
  () => {
    pickedAfterSale.value = ''
    if (rule.value) syncRowsForCurrentRule()
    else if (model.value.sourceShopId && leafCategoryId.value && currentCatalog.value) void loadRule()
    else if (model.value.sourceShopId && leafCategoryId.value && !catalogLoading.value) void loadCatalog()
  },
)

onMounted(async () => {
  await loadShops()
  if (!model.value.sourceShopId) chooseDefaultShop()
  else if (!sourceUnavailable.value) await loadCatalog()
})

// ── 图片 ──────────────────────────────────────────────────────
function lines(text: string): string[] {
  return text.split(/\r?\n/).map((line) => line.trim()).filter(Boolean)
}

function setLines(key: 'headImagesText' | 'descriptionImagesText', urls: string[]) {
  model.value[key] = [...new Set(urls)].join('\n')
}

function addAttribute() {
  if (model.value.attributes.length >= 50) {
    ElMessage.warning('微信小店商品参数最多填写 50 项')
    return
  }
  model.value.attributes.push({ key: '', value: '' })
}

function removeAttribute(row: { key: string; value: string }) {
  const index = model.value.attributes.indexOf(row)
  if (index >= 0) model.value.attributes.splice(index, 1)
}

function fillFromShared(description = false) {
  if (description) {
    const head = lines(model.value.headImagesText)
    if (!head.length) {
      ElMessage.warning('请先填写或带入微信小店主图')
      return
    }
    setLines('descriptionImagesText', head)
    ElMessage.success('已用主图填充详情图，可再追加')
    return
  }
  const sources = [...new Set(props.fallbackHeadImages.filter(Boolean))]
  if (!sources.length) {
    ElMessage.warning('通用主图和图库还没有图片，请先在上方上传')
    return
  }
  setLines('headImagesText', sources.slice(0, 9))
  if (sources.length < 3) {
    ElMessage.warning(`微信小店主图至少 3 张，当前通用素材只有 ${sources.length} 张，请继续上传补齐`)
  } else {
    ElMessage.success(`已带入 ${Math.min(sources.length, 9)} 张主图`)
  }
}

function chooseImages(kind: 'head' | 'desc') {
  if (uploading.value) return
  const input = document.createElement('input')
  input.type = 'file'
  input.accept = WECHAT_IMAGE_TYPES.join(',')
  input.multiple = true
  input.onchange = () => {
    const files = Array.from(input.files ?? [])
    if (files.length) void uploadFiles(kind, files)
  }
  input.click()
}

async function uploadFiles(kind: 'head' | 'desc', files: File[]) {
  const key = kind === 'head' ? 'headImagesText' : 'descriptionImagesText'
  const max = kind === 'head' ? 9 : 50
  const existing = lines(model.value[key])
  const accepted: File[] = []
  for (const file of files) {
    if (!WECHAT_IMAGE_TYPES.includes(file.type)) {
      ElMessage.warning(`「${file.name}」不是微信小店支持的 JPG / PNG / BMP / WEBP 图片`)
      continue
    }
    if (file.size > IMAGE_MAX_BYTES) {
      ElMessage.warning(`「${file.name}」超过 10MB，已跳过`)
      continue
    }
    if (existing.length + accepted.length >= max) {
      ElMessage.warning(`微信小店${kind === 'head' ? '主图最多 9 张' : '详情图最多 50 张'}，多出的文件已跳过`)
      break
    }
    accepted.push(file)
  }
  if (!accepted.length) return
  uploading.value = kind
  const uploaded: string[] = []
  try {
    for (const file of accepted) {
      const result = await mediaApi.upload(file)
      uploaded.push(result.url)
    }
    setLines(key, [...existing, ...uploaded])
    ElMessage.success(`已上传 ${uploaded.length} 张微信${kind === 'head' ? '主图' : '详情图'}素材`)
  } catch (error) {
    if (uploaded.length) setLines(key, [...existing, ...uploaded])
    ElMessage.error(error instanceof Error ? error.message : '图片上传失败，请重试')
  } finally {
    uploading.value = ''
  }
}

// ── 动态属性：类型、选项、多选值、条件必填 ───────────────────
function splitMulti(value: string): string[] {
  return value.split(';').map((item) => item.trim()).filter(Boolean)
}

/** Unit attributes are submitted as "<number> <unit>" with one ASCII space. */
function splitUnitValue(value: string): [string, string] {
  const trimmed = value.trim()
  const space = trimmed.indexOf(' ')
  if (space >= 0) return [trimmed.slice(0, space).trim(), trimmed.slice(space + 1).trim()]
  return /^[-+]?\d/.test(trimmed) ? [trimmed, ''] : ['', trimmed]
}

function isUnitAttribute(definition: WeChatAttributeRule): boolean {
  return (definition.rawType === 'integer_unit' || definition.rawType === 'decimal4_unit')
    && definition.options.length > 0
}

function unitNumber(value: string): string {
  return splitUnitValue(value)[0]
}

function unitName(value: string): string {
  return splitUnitValue(value)[1]
}

function setUnitNumber(row: { value: string }, value: string) {
  const numeric = (value ?? '').trim()
  const unit = unitName(row.value)
  row.value = numeric ? (unit ? `${numeric} ${unit}` : numeric) : (unit || '')
}

function setUnitName(row: { value: string }, value: string) {
  const unit = (value ?? '').trim()
  const numeric = unitNumber(row.value)
  row.value = numeric ? (unit ? `${numeric} ${unit}` : numeric) : unit
}

function attributeTypeLabel(definition: WeChatAttributeRule): string {
  switch (definition.rawType) {
    case 'select_one': return '单选'
    case 'select_many': return '多选'
    case 'integer': return '整数'
    case 'decimal4': return '最多 4 位小数'
    case 'integer_unit': return '整数 + 单位'
    case 'decimal4_unit': return '小数 + 单位'
    default: return '文本'
  }
}

function setMulti(row: { key: string; value: string }, values: string[]) {
  row.value = values.map((item) => item.trim()).filter(Boolean).join(';')
}

function setExtraService(name: string, value: string) {
  model.value.extraServices[name] = value
}

function serviceValue(name: string): string {
  return model.value.extraServices?.[name] ?? ''
}

function applyAfterSaleContent(value: string) {
  if (value) model.value.afterSalesDesc = value
}

function conditionText(field: string): string {
  if (field === 'key') return model.value.attributes.map((row) => row.key).filter(Boolean).join('\n')
  if (field === 'value') return model.value.attributes.map((row) => row.value).filter(Boolean).join('\n')
  if (field === 'title') return model.value.title.trim() || props.fallbackTitle?.trim() || ''
  return ''
}

function conditionMatches(condition: WeChatRuleCondition): boolean {
  const text = conditionText(condition.field)
  if (!text || !condition.keywords.length) return false
  if (condition.operator === 'contains') return condition.keywords.some((word) => text.includes(word))
  if (condition.operator === 'not_contains') return condition.keywords.every((word) => !text.includes(word))
  if (condition.operator === 'regex') {
    return condition.keywords.some((word) => {
      try {
        return new RegExp(word).test(text)
      } catch {
        return false
      }
    })
  }
  return false
}

function isRuleRequired(definition: WeChatAttributeRule): boolean {
  if (definition.required) return true
  return definition.requiredWhen.some((group) => group.length > 0 && group.every(conditionMatches))
}

function validateRuleValue(definition: WeChatAttributeRule, value: string, prefix: string): string | null {
  const trimmed = value.trim()
  if (!trimmed) {
    return isRuleRequired(definition) ? `${prefix}「${definition.name}」为必填项` : null
  }
  if (definition.type === 'single_select' && definition.options.length && !definition.appendAllowed) {
    if (!definition.options.includes(trimmed)) return `${prefix}「${definition.name}」请选择类目规则提供的选项`
  }
  if (definition.type === 'multi_select' && definition.options.length && !definition.appendAllowed) {
    const invalid = splitMulti(trimmed).find((item) => !definition.options.includes(item))
    if (invalid) return `${prefix}「${definition.name}」的选项「${invalid}」不在类目规则中`
  }
  if (definition.rawType === 'integer_unit' || definition.rawType === 'decimal4_unit') {
    const [numeric, unit] = splitUnitValue(trimmed)
    const integer = definition.rawType === 'integer_unit'
    const numberPattern = integer ? /^-?\d+$/ : /^-?\d+(\.\d{1,4})?$/
    const numberLabel = integer ? '整数' : '最多 4 位小数的数字'
    if (!numberPattern.test(numeric)) {
      return `${prefix}「${definition.name}」数值部分必须填写${numberLabel}，再选择单位（格式：数值 单位）`
    }
    if (!unit) return `${prefix}「${definition.name}」请选择单位`
    if (definition.options.length && !definition.options.includes(unit)) {
      return `${prefix}「${definition.name}」的单位不在类目规则中`
    }
    return null
  }
  if (definition.type === 'integer' && !/^-?\d+$/.test(trimmed)) {
    return `${prefix}「${definition.name}」必须填写整数`
  }
  if (definition.type === 'decimal' && !/^-?\d+(\.\d{1,4})?$/.test(trimmed)) {
    return `${prefix}「${definition.name}」必须是最多 4 位小数的数字`
  }
  return null
}

/**
 * Collect category-rule validation errors as structured issues anchored to the
 * field wrappers rendered below. The first issue is the one the parent should focus.
 */
function validateRulesIssues(): ValidationIssue[] {
  const activeRule = rule.value
  if (!currentCatalog.value) return []
  if (!activeRule || activeRule.shopId !== model.value.sourceShopId || activeRule.categoryId !== leafCategoryId.value) {
    return [validationIssue('请等待当前类目的官方填写规则读取成功；若失败请点击「重试读取规则」', 'wechat.rulePanel')]
  }
  for (const { definition, row } of productRuleRows.value) {
    const error = validateRuleValue(definition, row.value, '商品参数')
    if (error) return [validationIssue(error, `wechat.attributes.${attributeIndex(row)}`)]
  }
  for (const { definition, row } of saleRuleRows.value) {
    const error = validateRuleValue(definition, row.value, '销售属性')
    if (error) return [validationIssue(error, `wechat.saleAttributes.${saleAttributeIndex(row)}`)]
  }
  for (const service of dynamicExtraRules.value) {
    const value = serviceValue(service.name).trim()
    if (service.type === 'select_one' && service.options.length && value && !service.options.includes(value)) {
      return [validationIssue(`额外服务「${service.name}」请选择当前类目规则提供的选项`, `wechat.extraServices.${service.name}`)]
    }
    if (service.type === 'integer' && value && !/^-?\d+$/.test(value)) {
      return [validationIssue(`额外服务「${service.name}」必须填写整数`, `wechat.extraServices.${service.name}`)]
    }
  }
  const names = new Set<string>()
  for (const row of model.value.attributes) {
    const key = row.key.trim()
    const value = row.value.trim()
    if (!key && !value) continue
    if (!key || !value) {
      return [validationIssue('微信商品参数的参数名与参数值需要同时填写', `wechat.attributes.${attributeIndex(row)}`)]
    }
    if (names.has(key)) return [validationIssue(`微信商品参数「${key}」重复`, `wechat.attributes.${attributeIndex(row)}`)]
    names.add(key)
  }
  return []
}

/** Backwards-compatible string API. */
function validateRules(): string | null {
  return validateRulesIssues()[0]?.message ?? null
}

/** Structured API used by the product form to scroll/focus the invalid rule control. */
function validateRulesIssue(): ValidationIssue | null {
  return validateRulesIssues()[0] ?? null
}

function locateRuleError(): ValidationIssue | null {
  return validateRulesIssue()
}

defineExpose({ validateRules, validateRulesIssue, locateRuleError })
</script>

<template>
  <div class="wx-fields">
    <div class="wx-guide">
      <div class="wx-guide-icon"><el-icon :size="19"><MagicStick /></el-icon></div>
      <div>
        <strong>微信小店商品资料 · 按所选账号实时读取并校验</strong>
        <p>
          从所选微信小店读取可用类目、运费模板、售后地址和已有售后内容；选择末级类目后实时加载官方商品/销售属性规则与额外服务。
          保存时只向该账号同步，抖音、快手原有字段与流程不变。
        </p>
      </div>
    </div>

    <div class="wx-account-card">
      <div class="wx-account-row">
        <div class="wx-account-pick" data-validate-anchor="wechat.sourceShopId">
          <label class="wx-label">
            应用账号（已保存稳定版凭据且启用的微信小店）
            <span v-if="!editing || model.sourceShopId" class="wx-req">*</span>
          </label>
          <el-select
            v-model="model.sourceShopId"
            :loading="shopsLoading"
            :disabled="!shopsLoaded || shopsLoading || sourceLocked"
            placeholder="选择微信小店"
            style="width: 100%"
            @change="onShopChanged"
          >
            <el-option
              v-for="shop in shops"
              :key="shop.id"
              :label="shopOptionLabel(shop)"
              :value="shop.id"
              :disabled="!shop.active || !shop.configured"
            />
          </el-select>
        </div>
        <el-button
          plain
          :icon="Refresh"
          :loading="catalogLoading"
          :disabled="!model.sourceShopId || catalogLoading"
          @click="refreshCatalog"
        >
          刷新账号资料
        </el-button>
      </div>
      <div v-if="sourceLocked" class="wx-help">
        已保存商品已绑定该应用账号，账号不可直接更换；将按此账号的实时类目、规则、物流与售后资料修改。要使用其他账号，请新建商品。
      </div>
      <div v-if="shopsError" class="wx-banner error">
        <span>微信小店列表读取失败：{{ shopsError }}</span>
        <el-button link type="primary" @click="loadShops">重试</el-button>
      </div>
      <div v-else-if="shopsLoaded && configuredShops.length === 0" class="wx-banner info">
        当前账号可见的微信小店中，没有已保存稳定版凭据且处于启用状态的店铺。下方可手工填写；保存时不会进行真实微信同步，未配置凭据的店铺仍使用 MOCK。
      </div>
      <div v-else-if="sourceUnavailable" class="wx-banner error">
        <span v-if="sourceLocked">当前商品关联的微信小店已停用、未配置凭据或不可见。请先恢复该店铺凭据并刷新账号资料；恢复前仅更新本地资料，不会同步微信，也不能直接改绑其他账号。</span>
        <span v-else>当前商品关联的微信小店已停用、未配置凭据或不可见。请改选其他可用微信小店，或恢复该店铺凭据后刷新账号资料。</span>
      </div>
      <div v-else-if="shopsLoaded && configuredShops.length && !model.sourceShopId" class="wx-banner info">
        <span v-if="editing">这是旧版商品，尚未绑定应用账号。不选择可保留原先的多店铺同步；选择后商品将只绑定并同步到这个账号。</span>
        <span v-else>请先选择要读取哪一个微信小店账号的资料。</span>
      </div>
      <div v-if="catalogLoading" class="wx-banner info">正在从所选微信小店实时读取类目、运费模板、售后地址与已有售后内容，接口较多时可能需要一些时间…</div>
      <div v-else-if="catalogError" class="wx-banner error">
        <span>账号资料读取失败：{{ catalogError }}</span>
        <el-button link type="primary" @click="refreshCatalog">重试</el-button>
      </div>
      <div v-else-if="currentCatalog" class="wx-account-summary">
        <el-tag type="success" size="small" effect="light">{{ currentCatalog.shopName }}</el-tag>
        <span>类目 {{ currentCatalog.categories.length }} 个</span>
        <span>运费模板 {{ currentCatalog.freightTemplates.length }} 个</span>
        <span>售后地址 {{ currentCatalog.addresses.length }} 个</span>
        <span>账号售后内容 {{ currentCatalog.afterSalesContents.length }} 条</span>
        <span class="wx-refreshed-at">读取于 {{ formatTime(currentCatalog.fetchedAt) }}</span>
      </div>
      <div v-for="(warning, index) in currentCatalog?.warnings ?? []" :key="index" class="wx-banner warning">{{ warning }}</div>
    </div>

    <div class="wx-grid">
      <div class="wx-field" data-validate-anchor="wechat.title">
        <label class="wx-label">微信商品标题</label>
        <el-input v-model="model.title" maxlength="60" show-word-limit placeholder="留空使用仓库「上架名称」；最多 60 字符" />
      </div>
      <div class="wx-field" data-validate-anchor="wechat.shortTitle">
        <label class="wx-label">商品短标题（短标题 / 礼物单场景）</label>
        <el-input v-model="model.shortTitle" maxlength="20" show-word-limit placeholder="选填，最多 20 字符" />
      </div>
      <div class="wx-field" data-validate-anchor="wechat.brandId">
        <label class="wx-label">品牌 ID（brand_id）</label>
        <el-input v-model="model.brandId" maxlength="32" placeholder="选填；没有品牌时按微信要求填写 2100000000" />
      </div>
      <div class="wx-field" data-validate-anchor="wechat.categoryIds">
        <label class="wx-label">微信小店类目 <span class="wx-req">*</span></label>
        <el-cascader
          v-if="currentCatalog"
          v-model="model.categoryIds"
          :options="categoryTree"
          :props="{ expandTrigger: 'click' }"
          filterable
          clearable
          separator=" / "
          placeholder="请选择到末级类目（可按名称搜索）"
          style="width: 100%"
          @change="onCategoryChanged"
        />
        <template v-else>
          <div class="wx-category-row">
            <el-input v-model="model.categoryIds[0]" maxlength="20" placeholder="一级类目 ID" />
            <el-input v-model="model.categoryIds[1]" maxlength="20" placeholder="二级类目 ID" />
            <el-input v-model="model.categoryIds[2]" maxlength="20" placeholder="三级类目 ID" />
          </div>
          <div class="wx-help">账号资料不可用时保留手工输入兜底；可选择可用账号并刷新后改为官方类目树选择。</div>
        </template>
        <div v-if="leafCategoryId" class="wx-help">
          已选末级：<strong>{{ categoryPath || leafCategoryId }}</strong>（ID {{ leafCategoryId }}）
        </div>
        <div v-else-if="currentCatalog" class="wx-help">类目来自当前账号的官方类目树（优先 cats_v2，兼容旧版 cats），按完整路径提交到叶子。</div>
      </div>

      <div v-if="currentCatalog" class="wx-field span-2" data-validate-anchor="wechat.rulePanel">
        <div class="wx-rule-panel">
          <div class="wx-label-row">
            <label class="wx-label">当前类目填写要求 <span class="wx-req">*</span></label>
            <div class="wx-actions">
              <el-button size="small" link type="primary" :icon="Refresh" :loading="ruleLoading" :disabled="!leafCategoryId" @click="refreshRule">
                按当前类目 / 品牌重读规则
              </el-button>
            </div>
          </div>
          <div v-if="!leafCategoryId" class="wx-empty">先选择到末级类目，再读取该账号返回的商品参数、销售属性与额外服务规则。</div>
          <div v-else-if="ruleLoading" class="wx-banner info">正在实时读取该类目的填写要求…</div>
          <div v-else-if="ruleError" class="wx-banner error">
            <span>类目填写要求读取失败：{{ ruleError }}</span>
            <el-button link type="primary" @click="refreshRule">重试读取规则</el-button>
          </div>
          <template v-else-if="rule">
            <div class="wx-rule-summary">
              <strong>{{ rule.categoryName || rule.categoryId }}</strong>
              <span>商品参数 {{ rule.productAttributes.length }} 项</span>
              <span>销售属性 {{ rule.saleAttributes.length }} 项</span>
              <span>额外服务 {{ rule.extraServices.length }} 项</span>
            </div>
            <div v-for="(warning, index) in rule.warnings" :key="index" class="wx-banner warning">{{ warning }}</div>

            <div class="wx-rule-title">商品参数（attrs）</div>
            <div v-if="!productRuleRows.length" class="wx-empty">当前类目没有返回额外商品参数。</div>
            <div
              v-for="{ definition, row } in productRuleRows"
              :key="definition.name"
              class="wx-rule-field"
              :data-validate-anchor="`wechat.attributes.${attributeIndex(row)}`"
            >
              <div class="wx-rule-label">
                <span>{{ definition.name }} <span v-if="isRuleRequired(definition)" class="wx-req">*</span></span>
                <el-tag size="small" effect="plain" type="info">{{ attributeTypeLabel(definition) }}</el-tag>
                <el-tag v-if="definition.required" size="small" type="danger" effect="plain">必填</el-tag>
                <el-tag v-else-if="isRuleRequired(definition)" size="small" type="warning" effect="plain">当前条件必填</el-tag>
                <el-tag v-else size="small" type="info" effect="plain">选填</el-tag>
                <el-tag v-if="definition.appendAllowed" size="small" effect="plain">允许自定义</el-tag>
              </div>
              <div v-if="definition.hint" class="wx-help">{{ definition.hint }}</div>
              <el-select
                v-if="definition.type === 'single_select' && definition.options.length"
                v-model="row.value"
                filterable
                clearable
                :allow-create="definition.appendAllowed"
                :default-first-option="definition.appendAllowed"
                :placeholder="definition.appendAllowed ? '请选择，或输入允许的自定义值' : '请选择官方选项'"
                style="width: 100%"
              >
                <el-option v-for="option in definition.options" :key="option" :label="option" :value="option" />
              </el-select>
              <el-select
                v-else-if="definition.type === 'multi_select' && definition.options.length"
                :model-value="splitMulti(row.value)"
                multiple
                filterable
                clearable
                :allow-create="definition.appendAllowed"
                :default-first-option="definition.appendAllowed"
                :placeholder="definition.appendAllowed ? '请选择多项，或输入允许的自定义值' : '请选择官方选项（可多选）'"
                style="width: 100%"
                @update:model-value="setMulti(row, $event)"
              >
                <el-option v-for="option in definition.options" :key="option" :label="option" :value="option" />
              </el-select>
              <el-input
                v-else-if="isUnitAttribute(definition)"
                :model-value="unitNumber(row.value)"
                :placeholder="definition.rawType === 'integer_unit' ? '填写整数，再选择单位' : '填写最多 4 位小数，再选择单位'"
                @update:model-value="setUnitNumber(row, $event)"
              />
              <el-input
                v-else
                v-model="row.value"
                :placeholder="definition.type === 'integer' ? '请填写整数' : definition.type === 'decimal' ? '最多 4 位小数' : '请输入'"
              />
              <el-select
                v-if="isUnitAttribute(definition)"
                :model-value="unitName(row.value)"
                placeholder="选择规则提供的单位"
                style="width: 100%"
                @update:model-value="setUnitName(row, $event)"
              >
                <el-option v-for="unit in definition.options" :key="unit" :label="unit" :value="unit" />
              </el-select>
            </div>

            <template v-if="saleRuleRows.length">
              <div class="wx-rule-title">销售属性（商品级默认值，应用到每个 SKU）</div>
              <div class="wx-help wx-sale-help">SKU 的 JSON 规格属性中若有同名项会覆盖此默认值；请至少为每个 SKU 补齐必填的销售属性。</div>
              <div
                v-for="{ definition, row } in saleRuleRows"
                :key="`sale-${definition.name}`"
                class="wx-rule-field"
                :data-validate-anchor="`wechat.saleAttributes.${saleAttributeIndex(row)}`"
              >
                <div class="wx-rule-label">
                  <span>{{ definition.name }} <span v-if="isRuleRequired(definition)" class="wx-req">*</span></span>
                  <el-tag size="small" effect="plain" type="info">{{ attributeTypeLabel(definition) }}</el-tag>
                  <el-tag v-if="definition.required" size="small" type="danger" effect="plain">必填</el-tag>
                  <el-tag v-else-if="isRuleRequired(definition)" size="small" type="warning" effect="plain">当前条件必填</el-tag>
                  <el-tag v-else size="small" type="info" effect="plain">选填</el-tag>
                  <el-tag v-if="definition.appendAllowed" size="small" effect="plain">允许自定义</el-tag>
                </div>
                <div v-if="definition.hint" class="wx-help">{{ definition.hint }}</div>
                <el-select
                  v-if="definition.type === 'single_select' && definition.options.length"
                  v-model="row.value"
                  filterable
                  clearable
                  :allow-create="definition.appendAllowed"
                  :default-first-option="definition.appendAllowed"
                  :placeholder="definition.appendAllowed ? '请选择，或输入允许的自定义值' : '请选择官方选项'"
                  style="width: 100%"
                >
                  <el-option v-for="option in definition.options" :key="option" :label="option" :value="option" />
                </el-select>
                <el-select
                  v-else-if="definition.type === 'multi_select' && definition.options.length"
                  :model-value="splitMulti(row.value)"
                  multiple
                  filterable
                  clearable
                  :allow-create="definition.appendAllowed"
                  :default-first-option="definition.appendAllowed"
                  :placeholder="definition.appendAllowed ? '请选择多项，或输入允许的自定义值' : '请选择官方选项（可多选）'"
                  style="width: 100%"
                  @update:model-value="setMulti(row, $event)"
                >
                  <el-option v-for="option in definition.options" :key="option" :label="option" :value="option" />
                </el-select>
                <el-input
                  v-else-if="isUnitAttribute(definition)"
                  :model-value="unitNumber(row.value)"
                  :placeholder="definition.rawType === 'integer_unit' ? '填写整数，再选择单位' : '填写最多 4 位小数，再选择单位'"
                  @update:model-value="setUnitNumber(row, $event)"
                />
                <el-input
                  v-else
                  v-model="row.value"
                  :placeholder="definition.type === 'integer' ? '请填写整数' : definition.type === 'decimal' ? '最多 4 位小数' : '请输入'"
                />
                <el-select
                  v-if="isUnitAttribute(definition)"
                  :model-value="unitName(row.value)"
                  placeholder="选择规则提供的单位"
                  style="width: 100%"
                  @update:model-value="setUnitName(row, $event)"
                >
                  <el-option v-for="unit in definition.options" :key="unit" :label="unit" :value="unit" />
                </el-select>
              </div>
            </template>
          </template>
        </div>
      </div>

      <div class="wx-field span-2" data-validate-anchor="wechat.attributes">
        <div class="wx-label-row">
          <label class="wx-label">{{ rule ? '补充商品参数（类目规则之外的自定义 attrs）' : '商品参数（微信 attrs，手动兜底）' }}</label>
          <el-button size="small" link type="primary" :icon="Plus" @click="addAttribute">添加自定义参数</el-button>
        </div>
        <div v-if="customAttributes.length === 0" class="wx-empty">
          {{ rule ? '尚无额外自定义参数。优先填写上面的类目规则项，确需补充时再添加。' : '尚未读取到账号类目规则；可手工添加参数，或选择可用微信小店并刷新账号资料。' }}
        </div>
        <div
          v-for="(row, index) in customAttributes"
          :key="index"
          class="wx-param-row"
          :data-validate-anchor="`wechat.attributes.${attributeIndex(row)}`"
        >
          <el-input v-model="row.key" maxlength="64" placeholder="参数名（attr_key）" />
          <el-input v-model="row.value" maxlength="255" placeholder="参数值（attr_value）" />
          <el-button link type="danger" :icon="Delete" @click="removeAttribute(row)">移除</el-button>
        </div>
        <div class="wx-help">多选参数值保存为以分号“;”连接的值；自定义参数名不得与上方规则项重复。</div>
      </div>

      <div class="wx-field span-2" data-validate-anchor="wechat.headImagesText">
        <div class="wx-label-row">
          <label class="wx-label">商品主图（3 ~ 9 张，JPG / PNG / BMP / WEBP）<span class="wx-req">*</span></label>
          <div class="wx-actions">
            <el-button size="small" plain :icon="UploadFilled" :loading="uploading === 'head'" :disabled="!!uploading" @click="chooseImages('head')">
              上传主图
            </el-button>
            <el-button size="small" link type="primary" :icon="Collection" @click="fillFromShared(false)">带入通用主图与图库</el-button>
          </div>
        </div>
        <el-input v-model="model.headImagesText" type="textarea" :rows="3" placeholder="每行一个本机上传地址或微信官方图片地址；至少 3 张且不可重复" />
        <div v-if="lines(model.headImagesText).length" class="wx-thumb-row">
          <el-image
            v-for="(url, index) in lines(model.headImagesText)"
            :key="`${url}-${index}`"
            :src="url"
            fit="cover"
            class="wx-thumb"
            :preview-src-list="lines(model.headImagesText)"
            :initial-index="index"
            preview-teleported
          />
        </div>
        <div class="wx-help">本机已上传素材会在同步时自动调用微信图片上传接口转存；每个 SKU 默认使用第一张主图作为小图。自动下载的商品素材会放在本机 Goods 素材目录并在保存时转存。</div>
      </div>

      <div class="wx-field span-2" data-validate-anchor="wechat.descriptionImagesText">
        <div class="wx-label-row">
          <label class="wx-label">商品详情图片（最多 50 张，至少 1 张）</label>
          <div class="wx-actions">
            <el-button size="small" plain :icon="UploadFilled" :loading="uploading === 'desc'" :disabled="!!uploading" @click="chooseImages('desc')">
              上传详情图
            </el-button>
            <el-button size="small" link type="primary" :icon="Collection" @click="fillFromShared(true)">沿用主图</el-button>
          </div>
        </div>
        <el-input v-model="model.descriptionImagesText" type="textarea" :rows="2" placeholder="每行一张详情图地址；留空时由后端沿用主图" />
        <div class="wx-help">留空时自动沿用主图（不额外保存）；若填写则最多 50 张且不可重复。</div>
      </div>

      <div class="wx-field span-2" data-validate-anchor="wechat.desc">
        <label class="wx-label">商品详情文本（desc_info.desc）</label>
        <el-input v-model="model.desc" type="textarea" :rows="3" maxlength="10000" show-word-limit placeholder="留空使用仓库「商品描述」；用于微信商品详情的文字说明" />
      </div>

      <div class="wx-field span-2">
        <label class="wx-label">商品头图视频（沿用上方「宣传视频」，可选）</label>
        <video v-if="props.promoVideoUrl" :src="props.promoVideoUrl" controls preload="metadata" class="wx-video-preview" />
        <div v-else class="wx-help">未设置宣传视频；可在上方「宣传视频」中上传或由官方商品详情下载。</div>
        <div class="wx-help">目前仅同步本机上传或 Goods 目录中的 MP4（微信小店商品视频限 500MB、180 秒）。保存时会调用微信分片上传并重新获取临时播放地址；不会把微信临时地址写入本机素材字段。</div>
      </div>
    </div>

    <div class="wx-subtitle">发货、运费与售后（店铺资料来自当前账号）</div>
    <div class="wx-grid">
      <div class="wx-field" data-validate-anchor="wechat.deliverMethod">
        <label class="wx-label">发货方式（deliver_method）<span class="wx-req">*</span></label>
        <el-select v-model="model.deliverMethod" style="width: 100%">
          <el-option v-for="item in DELIVER_METHODS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </div>
      <div v-if="model.deliverMethod === 3" class="wx-field" data-validate-anchor="wechat.deliverAcctTypes">
        <label class="wx-label">可选发货账号类型</label>
        <el-checkbox-group v-model="model.deliverAcctTypes" class="wx-check-group">
          <el-checkbox v-for="item in DELIVER_ACCOUNTS" :key="item.value" :value="item.value">{{ item.label }}</el-checkbox>
        </el-checkbox-group>
        <div class="wx-help">deliver_method=3 时有效；未勾选时默认使用「手机号」。</div>
      </div>
      <template v-else-if="model.deliverMethod === 0">
        <div class="wx-field" data-validate-anchor="wechat.freightTemplateId">
          <label class="wx-label">运费模板（freight_template_id）</label>
          <el-select
            v-if="currentCatalog"
            v-model="model.freightTemplateId"
            filterable
            clearable
            allow-create
            default-first-option
            :placeholder="currentCatalog.freightTemplates.length ? '选择当前账号的运费模板，或输入模板 ID' : '当前账号未返回模板，可手工输入模板 ID'"
            style="width: 100%"
          >
            <el-option v-for="item in currentCatalog.freightTemplates" :key="item.id" :label="`${item.name}（ID ${item.id}）`" :value="item.id" />
          </el-select>
          <el-input v-else v-model="model.freightTemplateId" maxlength="32" placeholder="选填；读取可用账号后可从账号模板选择" />
          <div class="wx-help">模板列表从所选微信小店读取；选择后保存的就是该模板 ID，类目或店铺变化时请重新确认。</div>
        </div>
        <div class="wx-field" data-validate-anchor="wechat.weightGrams">
          <label class="wx-label">商品重量（克，express_info.weight）</label>
          <el-input-number v-model="model.weightGrams" :min="0" :max="99999999" :precision="0" :step="10" controls-position="right" placeholder="按重量计费时必填" style="width: 100%" />
        </div>
      </template>
      <div v-if="model.deliverMethod !== 0" class="wx-field"></div>

      <div class="wx-field" data-validate-anchor="wechat.sevenDayReturn">
        <label class="wx-label">七天无理由退货（seven_day_return）</label>
        <el-select v-model="model.sevenDayReturn" style="width: 100%">
          <el-option v-for="item in sevenDayOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <div v-if="rule" class="wx-help">选项已按当前类目返回的额外服务规则过滤。</div>
      </div>
      <div class="wx-field" data-validate-anchor="wechat.freightInsurance">
        <label class="wx-label">运费险（freight_insurance）</label>
        <div class="wx-switch-line">
          <el-switch v-model="model.freightInsurance" :active-value="1" :inactive-value="0" />
          <span>{{ model.freightInsurance ? '支持运费险（需先在微信小店开通）' : '不支持运费险' }}</span>
        </div>
      </div>

      <div class="wx-field span-2">
        <label class="wx-label">常用服务（extra_service 固定字段）</label>
        <div class="wx-service-grid">
          <el-checkbox v-model="model.damageGuarantee">坏损包退</el-checkbox>
          <el-checkbox v-model="model.fakeOnePayThree">假一赔三</el-checkbox>
          <el-checkbox v-model="model.exchangeSupport">支持换货</el-checkbox>
          <el-checkbox v-model="model.onsiteInstallation">上门安装</el-checkbox>
        </div>
        <div class="wx-help">仅勾选的服务会作为支持项提交；未勾选不提交，由平台按类目规则处理。</div>
      </div>

      <div v-if="rule" class="wx-field span-2" data-validate-anchor="wechat.extraServices">
        <div class="wx-rule-title">当前类目可选的其他服务（extra_service_list）</div>
        <div v-if="!dynamicExtraRules.length" class="wx-empty">当前类目规则未返回额外自定义服务。</div>
        <div v-else class="wx-extra-grid">
          <div
            v-for="service in dynamicExtraRules"
            :key="service.name"
            class="wx-rule-field"
            :data-validate-anchor="`wechat.extraServices.${service.name}`"
          >
            <div class="wx-rule-label">
              <span>{{ service.name }}</span>
              <el-tag size="small" effect="plain" type="info">{{ service.type === 'select_one' ? '单选' : service.type === 'integer' ? '整数' : service.type }}</el-tag>
            </div>
            <el-select
              v-if="service.type === 'select_one'"
              :model-value="serviceValue(service.name)"
              filterable
              clearable
              placeholder="选择服务取值；留空不提交"
              style="width: 100%"
              @update:model-value="setExtraService(service.name, $event ?? '')"
            >
              <el-option v-for="option in service.options" :key="option" :label="option" :value="option" />
            </el-select>
            <el-input
              v-else
              :model-value="serviceValue(service.name)"
              clearable
              placeholder="输入整数；留空不提交"
              @update:model-value="setExtraService(service.name, $event)"
            />
          </div>
        </div>
      </div>

      <div class="wx-field span-2" data-validate-anchor="wechat.afterSalesDesc">
        <label class="wx-label">售后说明（aftersale_desc）</label>
        <div v-if="currentCatalog?.afterSalesContents.length" class="wx-after-sale-pick">
          <el-select v-model="pickedAfterSale" filterable clearable placeholder="从当前账号已有售后内容选择一条，再保存或继续编辑" style="width: 100%" @change="applyAfterSaleContent">
            <el-option v-for="(text, index) in currentCatalog.afterSalesContents" :key="index" :label="text.length > 72 ? text.slice(0, 72) + '…' : text" :value="text">
              <span :title="text">{{ text.length > 72 ? text.slice(0, 72) + '…' : text }}</span>
            </el-option>
          </el-select>
          <span class="wx-help">来源：当前账号最近读取到的商品售后内容（最多读取 2 页 / 每页 30 个商品）。选择后会填入下方文本框，可继续修改。</span>
        </div>
        <el-input v-model="model.afterSalesDesc" type="textarea" :rows="2" maxlength="500" show-word-limit placeholder="从上方账号已有售后内容选择，或手工填写；保存后写入当前商品" />
      </div>

      <div class="wx-field" data-validate-anchor="wechat.limitedPeriodType">
        <label class="wx-label">限购周期（limited_info.period_type）</label>
        <el-select v-model="model.limitedPeriodType" style="width: 100%">
          <el-option v-for="item in LIMITED_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </div>
      <div class="wx-field" data-validate-anchor="wechat.limitedBuyNum">
        <label class="wx-label">限购数量（limited_buy_num）</label>
        <el-input-number v-model="model.limitedBuyNum" :min="1" :max="99999999" :precision="0" :disabled="model.limitedPeriodType === 0" controls-position="right" placeholder="限购时必填" style="width: 100%" />
      </div>

      <div class="wx-field" data-validate-anchor="wechat.afterSaleAddressId">
        <label class="wx-label">售后 / 退货地址（after_sale_address_id）</label>
        <el-select
          v-if="currentCatalog"
          v-model="model.afterSaleAddressId"
          filterable
          clearable
          allow-create
          default-first-option
          :placeholder="currentCatalog.addresses.length ? '选择当前账号的售后地址，或输入地址 ID' : '当前账号未返回地址，可手工输入地址 ID'"
          style="width: 100%"
        >
          <el-option v-for="item in currentCatalog.addresses" :key="item.id" :label="`${item.name}${item.detail ? ' · ' + item.detail : ''}（ID ${item.id}）`" :value="item.id" />
        </el-select>
        <el-input v-else v-model="model.afterSaleAddressId" maxlength="32" placeholder="选填；读取可用账号后可从账号地址选择" />
        <div v-if="currentCatalog" class="wx-help">来自所选微信小店地址列表；选择后保存的数字地址 ID 将随商品提交。</div>
      </div>
      <div class="wx-field" data-validate-anchor="wechat.hideInWindow">
        <label class="wx-label">店铺首页展示</label>
        <div class="wx-switch-line">
          <el-switch v-model="model.hideInWindow" :active-value="1" :inactive-value="0" />
          <span>{{ model.hideInWindow ? '在店铺首页隐藏' : '在店铺首页展示' }}</span>
        </div>
      </div>
    </div>
    <div class="wx-note">
      字段名与微信小店「添加 / 更新商品」接口保持一致；价格在提交时由元转换为分。账号类目、选项、模板、地址与售后内容均为实时读取的快照，平台审核及最终可用性以微信返回为准。若账号资料或规则读取失败，可刷新重试；保存前会校验当前类目规则。
    </div>
  </div>
</template>

<style scoped>
.wx-fields { margin-top: 4px; }
.wx-guide { display: flex; gap: 11px; padding: 13px 15px; border-radius: 14px; border: 1px solid #dbe0ff; background: linear-gradient(135deg, #f5f6ff, #eef4ff); margin-bottom: 16px; }
.wx-guide-icon { flex: none; width: 36px; height: 36px; border-radius: 10px; background: #fff; color: #5b5ce2; display: flex; align-items: center; justify-content: center; box-shadow: 0 4px 12px rgba(79,70,229,.12); }
.wx-guide strong { display: block; color: #2f3260; font-size: 14px; margin-bottom: 4px; }
.wx-guide p { margin: 0; color: #646b8d; font-size: 12px; line-height: 1.65; }
.wx-account-card { padding: 14px 16px; margin-bottom: 18px; border-radius: 14px; border: 1px solid #e2e6f5; background: #fbfcff; }
.wx-account-row { display: flex; align-items: flex-end; gap: 10px; }
.wx-account-pick { flex: 1; min-width: 0; }
.wx-account-summary { display: flex; flex-wrap: wrap; gap: 8px 16px; align-items: center; margin-top: 10px; color: #586080; font-size: 12px; }
.wx-refreshed-at { color: #959bb0; }
.wx-banner { margin-top: 10px; padding: 8px 11px; border-radius: 9px; font-size: 12px; line-height: 1.65; display: flex; flex-wrap: wrap; gap: 4px 10px; align-items: center; }
.wx-banner.info { background: #eef5ff; border: 1px solid #d5e4fb; color: #3f5f8e; }
.wx-banner.warning { background: #fff8e8; border: 1px solid #ffe3ac; color: #875f12; }
.wx-banner.error { background: #fff0f0; border: 1px solid #ffd5d5; color: #a33b3b; }
.wx-subtitle { font-size: 14px; font-weight: 700; color: #303348; margin: 20px 0 12px; padding-left: 10px; border-left: 3px solid #6263e8; }
.wx-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px 16px; }
.wx-field { min-width: 0; }
.wx-field.span-2 { grid-column: 1 / -1; }
.wx-label-row { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 6px; flex-wrap: wrap; }
.wx-label { display: block; font-size: 13px; font-weight: 600; color: #454867; margin-bottom: 6px; }
.wx-label-row .wx-label { margin-bottom: 0; }
.wx-req { color: #e15555; margin-left: 2px; }
.wx-actions { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.wx-help { margin-top: 5px; color: #9096ae; font-size: 12px; line-height: 1.6; }
.wx-category-row { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; }
.wx-rule-panel { padding: 13px 14px; border-radius: 12px; border: 1px solid #e4e6f6; background: #fafbff; }
.wx-rule-summary { display: flex; flex-wrap: wrap; gap: 6px 15px; align-items: center; margin-bottom: 6px; color: #69708d; font-size: 12px; }
.wx-rule-summary strong { color: #3e4470; font-size: 13px; }
.wx-rule-title { font-size: 13px; font-weight: 700; color: #444b76; margin: 14px 0 8px; }
.wx-rule-field { padding: 10px 11px; margin-top: 8px; border-radius: 10px; background: #fff; border: 1px solid #e9ecf8; }
.wx-rule-label { display: flex; flex-wrap: wrap; align-items: center; gap: 6px 8px; margin-bottom: 6px; font-weight: 600; font-size: 13px; color: #4c5274; }
.wx-sale-help { margin: -3px 0 6px; }
.wx-extra-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 12px; }
.wx-thumb-row { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 9px; }
.wx-thumb { width: 54px; height: 54px; border-radius: 9px; border: 1px solid #e6e8f4; background: #f7f8fd; overflow: hidden; }
.wx-video-preview { display: block; width: min(100%, 360px); max-height: 200px; margin-top: 8px; border-radius: 9px; background: #111827; }
.wx-empty { padding: 10px 12px; border-radius: 9px; background: #f8f9fe; border: 1px dashed #dfe2f2; color: #9298b1; font-size: 12px; }
.wx-param-row { display: grid; grid-template-columns: 1fr 1.4fr auto; gap: 8px; margin-top: 8px; align-items: center; }
.wx-check-group { display: flex; flex-wrap: wrap; gap: 4px 12px; padding-top: 3px; }
.wx-switch-line { display: flex; align-items: center; gap: 9px; min-height: 32px; color: #5d6382; font-size: 13px; }
.wx-service-grid { display: flex; flex-wrap: wrap; gap: 8px 22px; padding: 8px 12px; border-radius: 10px; background: #f8f9fe; border: 1px solid #eef0fa; }
.wx-after-sale-pick { margin-bottom: 8px; }
.wx-note { margin-top: 14px; padding: 10px 12px; border-radius: 10px; background: #fffaf0; border: 1px solid #ffedc9; color: #916626; font-size: 12px; line-height: 1.7; }
@media (max-width: 720px) {
  .wx-grid, .wx-extra-grid { grid-template-columns: 1fr; }
  .wx-category-row { grid-template-columns: 1fr; }
  .wx-account-row { flex-wrap: wrap; align-items: stretch; }
}
</style>
