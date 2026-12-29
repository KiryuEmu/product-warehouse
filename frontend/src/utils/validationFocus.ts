/**
 * Structured validation issues + "find & focus" helpers for long product forms.
 *
 * Every focusable field wrapper carries a stable `data-validate-anchor` attribute.
 * Validation code returns `{ message, anchor }` pairs, so we never parse our own
 * validation text to decide where to scroll.
 */
export interface ValidationIssue {
  message: string
  anchor: string
}

export const VALIDATION_ANCHOR_ATTR = 'data-validate-anchor'
export const INVALID_ANCHOR_CLASS = 'validation-anchor--invalid'

export function validationIssue(message: string, anchor: string): ValidationIssue {
  return { message, anchor }
}

function queryAnchor(anchor: string, root: ParentNode): HTMLElement | null {
  if (!anchor) return null
  const escaped = anchor.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
  return root.querySelector<HTMLElement>(`[${VALIDATION_ANCHOR_ATTR}="${escaped}"]`)
}

/**
 * Locate an anchor. If the exact anchor is not rendered (for example a dynamic
 * sub-field), fall back to its nearest rendered parent anchor (`a.b.c` → `a.b` → `a`).
 */
export function findValidationAnchor(anchor: string, root: ParentNode = document): HTMLElement | null {
  if (!anchor) return null
  let current = anchor
  while (current) {
    const found = queryAnchor(current, root)
    if (found) return found
    const dot = current.lastIndexOf('.')
    if (dot <= 0) break
    current = current.slice(0, dot)
  }
  return null
}

function isVisibleElement(element: HTMLElement): boolean {
  // Check ancestors too: Element Plus hides the inner input of non-filterable
  // selects with a display:none wrapper, yet getComputedStyle(input).display
  // still reports the input's own display value.
  let node: HTMLElement | null = element
  while (node && node !== document.body) {
    if (node.hidden || node.getAttribute('aria-hidden') === 'true') return false
    const style = window.getComputedStyle(node)
    if (style.display === 'none' || style.visibility === 'hidden') return false
    node = node.parentElement
  }
  return true
}

function focusTargetOf(anchor: HTMLElement): HTMLElement | null {
  if (anchor.matches('input, textarea, select, [contenteditable="true"]')) return anchor
  const candidates = anchor.querySelectorAll<HTMLElement>(
    'input:not([type="hidden"]):not([disabled]), textarea:not([disabled]), select:not([disabled]), [contenteditable="true"]',
  )
  for (const candidate of candidates) {
    if (isVisibleElement(candidate)) return candidate
  }
  // Element Plus select triggers render a focusable (often readonly) combobox input
  // when available; otherwise fall back to their clickable wrapper.
  const trigger = anchor.querySelector<HTMLElement>(
    '.el-select__wrapper, .el-input__wrapper, .el-textarea__inner, [tabindex]:not([tabindex="-1"])',
  )
  if (trigger && isVisibleElement(trigger)) {
    if (!trigger.hasAttribute('tabindex')) trigger.setAttribute('tabindex', '-1')
    return trigger
  }
  return null
}

export interface FocusValidationOptions {
  root?: ParentNode
  /** Element Plus dialog body (`.form-body`) that actually scrolls. */
  scrollContainer?: HTMLElement | null
}

/**
 * Scroll the dialog body so the invalid anchor is centered, then focus the first
 * usable control inside it. Never relies on `scrollIntoView` touching the page
 * behind the teleported dialog: scrollTop is computed against the dialog body.
 */
export function focusValidationIssue(issue: ValidationIssue, options: FocusValidationOptions = {}): boolean {
  const root = options.root ?? document
  const anchor = findValidationAnchor(issue.anchor, root)
  if (!anchor) return false

  const container =
    options.scrollContainer ??
    anchor.closest<HTMLElement>('.form-body') ??
    root.querySelector<HTMLElement>('.form-body')
  if (container) {
    const anchorRect = anchor.getBoundingClientRect()
    const containerRect = container.getBoundingClientRect()
    const reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false
    if (anchorRect.height > 0 && containerRect.height > 0) {
      const offset = anchorRect.top - containerRect.top + container.scrollTop
      const centered = offset - Math.max(0, (container.clientHeight - anchorRect.height) / 2)
      const top = Math.max(0, Math.min(centered, Math.max(0, container.scrollHeight - container.clientHeight)))
      if (typeof container.scrollTo === 'function') {
        container.scrollTo({ top, behavior: reducedMotion ? 'auto' : 'smooth' })
      } else {
        container.scrollTop = top
      }
    } else if (typeof anchor.scrollIntoView === 'function') {
      // Fallback for environments without layout information (or anchors inside
      // a nested scroller): still center the anchor in its scrollable ancestor.
      anchor.scrollIntoView({ block: 'center', behavior: reducedMotion ? 'auto' : 'smooth' })
    }
  }

  const target = focusTargetOf(anchor)
  if (target) {
    target.focus({ preventScroll: true })
    return true
  }
  if (!anchor.hasAttribute('tabindex')) anchor.setAttribute('tabindex', '-1')
  anchor.focus({ preventScroll: true })
  return true
}

/** Mark every anchor referenced by the given issues; returns the highlighted elements. */
export function highlightValidationIssues(
  issues: ValidationIssue[],
  root: ParentNode = document,
): HTMLElement[] {
  clearValidationHighlight(root)
  const highlighted: HTMLElement[] = []
  for (const issue of issues) {
    const anchor = findValidationAnchor(issue.anchor, root)
    if (!anchor) continue
    anchor.classList.add(INVALID_ANCHOR_CLASS)
    highlighted.push(anchor)
  }
  return highlighted
}

export function clearValidationHighlight(root: ParentNode = document): void {
  root.querySelectorAll<HTMLElement>(`.${INVALID_ANCHOR_CLASS}`).forEach((element) => {
    element.classList.remove(INVALID_ANCHOR_CLASS)
  })
}

// ── Backend error mapping ──────────────────────────────────────────────────
// The API currently returns one plain `Error.message` string. These mappings are
// deliberately best-effort: unknown messages still reach the inline summary, but
// have no anchor (so nothing misleading gets focused).

/** Small structural subset of the product form used to resolve server messages. */
export interface BackendValidationContext {
  skus?: Array<{ skuCode?: string; name?: string; price?: number | null; stock?: number | null }>
  platformSpecs?: Record<string, Array<{ name?: string; valuesText?: string }> | undefined>
  platformLabels?: Record<string, string>
  wechat?: {
    attributes?: Array<{ key?: string; value?: string }>
    saleAttributes?: Array<{ key?: string; value?: string }>
    extraServices?: Record<string, string>
  }
}

const DEFAULT_PLATFORM_LABELS: Record<string, string> = {
  DOUYIN: '抖音小店',
  WECHAT: '微信小店',
  KUAISHOU: '快手小店',
}

const SIMPLE_FIELD_ANCHORS: Record<string, string> = {
  title: 'product.title',
  listingTitle: 'product.listingTitle',
  listingQuantity: 'product.listingQuantity',
  stockCode: 'product.stockCode',
  subtitle: 'product.subtitle',
  categoryName: 'product.categoryName',
  brand: 'product.brand',
  mainImageUrl: 'product.mainImageUrl',
  promoVideoUrl: 'product.promoVideoUrl',
  description: 'product.description',
  images: 'product.imagesText',
  attributes: 'product.attributesText',
  skus: 'product.skus',
}

const SKU_FIELD_ANCHORS: Record<string, string> = {
  skuCode: 'skuCode',
  name: 'name',
  price: 'price',
  stock: 'stock',
  attributes: 'attributesText',
  barcode: 'wechatBarcode',
  wechatBarcode: 'wechatBarcode',
  image: 'wechatImage',
  wechatImage: 'wechatImage',
}

function resolveSkuFieldAnchor(index: number, field: string): string {
  const part = SKU_FIELD_ANCHORS[field]
  if (!part) return `sku.${index}`
  return `sku.${index}.${part}`
}

function resolveWechatFieldPath(path: string): string {
  const head = path.split('.')[0] ?? ''
  const indexed = path.match(/^(attributes|saleAttributes)\[(\d+)\]/)
  if (indexed) {
    const prefix = indexed[1] === 'saleAttributes' ? 'wechat.saleAttributes' : 'wechat.attributes'
    return `${prefix}.${indexed[2]}`
  }
  const map: Record<string, string> = {
    title: 'wechat.title',
    shortTitle: 'wechat.shortTitle',
    brandId: 'wechat.brandId',
    desc: 'wechat.desc',
    headImages: 'wechat.headImagesText',
    headImagesText: 'wechat.headImagesText',
    descriptionImages: 'wechat.descriptionImagesText',
    descriptionImagesText: 'wechat.descriptionImagesText',
    categoryIds: 'wechat.categoryIds',
    attributes: 'wechat.attributes',
    saleAttributes: 'wechat.saleAttributes',
    extraServices: 'wechat.extraServices',
    deliverMethod: 'wechat.deliverMethod',
    deliverAcctTypes: 'wechat.deliverAcctTypes',
    freightTemplateId: 'wechat.freightTemplateId',
    weightGrams: 'wechat.weightGrams',
    sevenDayReturn: 'wechat.sevenDayReturn',
    freightInsurance: 'wechat.freightInsurance',
    damageGuarantee: 'wechat.damageGuarantee',
    fakeOnePayThree: 'wechat.fakeOnePayThree',
    exchangeSupport: 'wechat.exchangeSupport',
    onsiteInstallation: 'wechat.onsiteInstallation',
    afterSalesDesc: 'wechat.afterSalesDesc',
    limitedPeriodType: 'wechat.limitedPeriodType',
    limitedBuyNum: 'wechat.limitedBuyNum',
    afterSaleAddressId: 'wechat.afterSaleAddressId',
    hideInWindow: 'wechat.hideInWindow',
    sourceShopId: 'wechat.sourceShopId',
  }
  if (map[path]) return map[path]
  return map[head] ?? ''
}

function resolveBackendFieldPath(path: string, context: BackendValidationContext): string {
  const skuMatch = path.match(/^skus\[(\d+)\](?:\.(.+))?$/)
  if (skuMatch) {
    const index = Number(skuMatch[1])
    const field = (skuMatch[2] ?? '').split('.')[0] ?? ''
    return field ? resolveSkuFieldAnchor(index, field) : `sku.${index}`
  }
  if (/^images(?:\[.*\])?$/.test(path)) return 'product.imagesText'
  if (/^attributes(?:\[|\.|$)/.test(path)) return 'product.attributesText'
  if (/^platformSpecs\b/.test(path)) {
    const platformMatch = path.match(/^platformSpecs\.([A-Za-z]+)/)
    return platformMatch ? `spec.${platformMatch[1].toUpperCase()}` : ''
  }
  const wechatMatch = path.match(/^(?:wechatInfo|wechat)\.(.+)$/)
  if (wechatMatch) return resolveWechatFieldPath(wechatMatch[1])
  void context
  return SIMPLE_FIELD_ANCHORS[path] ?? ''
}

function splitSpecValues(text = ''): string[] {
  return text
    .split(/[\n,，、;；]+/)
    .map((value) => value.trim())
    .filter(Boolean)
}

function platformCodeOf(message: string, context: BackendValidationContext): string {
  const labels = { ...DEFAULT_PLATFORM_LABELS, ...(context.platformLabels ?? {}) }
  for (const [code, label] of Object.entries(labels)) {
    if (label && message.includes(label)) return code.toUpperCase()
  }
  return ''
}

function anchorForSpec(code: string, groups: Array<{ name?: string; valuesText?: string }>, part: 'name' | 'valuesText'): string {
  if (!code) return ''
  if (part === 'name') {
    const nameIndex = groups.findIndex((group) => !(group.name ?? '').trim())
    return nameIndex >= 0 ? `spec.${code}.${nameIndex}.name` : `spec.${code}`
  }
  return `spec.${code}`
}

function resolveWechatRowAnchor(
  rows: Array<{ key?: string; value?: string }> | undefined,
  prefix: string,
  message: string,
): string {
  if (!rows || rows.length === 0) return prefix
  const quoted = message.match(/「(.+?)」/)?.[1]
  let index = -1
  if (quoted) index = rows.findIndex((row) => (row.key ?? '').trim() === quoted)
  if (index >= 0 && /重复/.test(message)) {
    const duplicate = rows.findIndex((row, rowIndex) => rowIndex > index && (row.key ?? '').trim() === quoted)
    if (duplicate >= 0) index = duplicate
  }
  if (index < 0) index = rows.findIndex((row) => !(row.key ?? '').trim() || !(row.value ?? '').trim())
  if (index < 0) {
    // Duplicate keys: point at the second occurrence.
    const seen = new Set<string>()
    index = rows.findIndex((row) => {
      const key = (row.key ?? '').trim()
      if (!key) return false
      if (seen.has(key)) return true
      seen.add(key)
      return false
    })
  }
  return index >= 0 ? `${prefix}.${index}` : prefix
}

function mapSpecMessage(message: string, context: BackendValidationContext): string | null {
  if (!/规格维度|规格值|平台规格/.test(message)) return null
  const code = platformCodeOf(message, context)
  if (!code) return ''
  const groups = context.platformSpecs?.[code] ?? []
  if (/规格维度名称不能为空/.test(message)) return anchorForSpec(code, groups, 'name')
  if (/规格维度名称不能超过/.test(message)) {
    const index = groups.findIndex((group) => (group.name ?? '').trim().length > 30)
    return index >= 0 ? `spec.${code}.${index}.name` : `spec.${code}`
  }
  if (/规格维度「(.+?)」重复/.test(message)) {
    const target = message.match(/规格维度「(.+?)」重复/)?.[1]
    const first = groups.findIndex((group) => (group.name ?? '').trim() === target)
    const duplicate = groups.findIndex((group, index) => index > first && (group.name ?? '').trim() === target)
    return duplicate >= 0 ? `spec.${code}.${duplicate}.name` : `spec.${code}`
  }
  if (/规格维度「(.+?)」(?:至少需要(?:一个)?|至少填写一个|最多\s*20\s*个)规格值/.test(message)) {
    const target = message.match(/规格维度「(.+?)」/)?.[1]
    const index = groups.findIndex((group) => (group.name ?? '').trim() === target)
    return index >= 0 ? `spec.${code}.${index}.valuesText` : `spec.${code}`
  }
  if (/规格值不能为空|规格值「(.+?)」不能为空/.test(message)) {
    const index = groups.findIndex((group) => !(group.valuesText ?? '').trim())
    return index >= 0 ? `spec.${code}.${index}.valuesText` : `spec.${code}`
  }
  if (/规格值「(.+?)」不能超过|规格值不能超过/.test(message)) {
    const target = message.match(/规格值「(.+?)」不能超过/)?.[1]
    let index = target ? groups.findIndex((group) => splitSpecValues(group.valuesText).includes(target)) : -1
    if (index < 0) index = groups.findIndex((group) => splitSpecValues(group.valuesText).some((value) => value.length > 50))
    return index >= 0 ? `spec.${code}.${index}.valuesText` : `spec.${code}`
  }
  return `spec.${code}`
}

function mapSkuMessage(message: string, context: BackendValidationContext): string | null {
  const skus = context.skus ?? []
  const quoted = message.match(/SKU「(.+?)」/)?.[1]
  const nameIndex = quoted ? skus.findIndex((sku) => (sku.name ?? '').trim() === quoted) : -1
  const nameAnchor = (part: string) => (nameIndex >= 0 ? `sku.${nameIndex}.${part}` : 'product.skus')
  const firstIndex = (predicate: (sku: { skuCode?: string; name?: string; price?: number | null; stock?: number | null }) => boolean) =>
    skus.findIndex(predicate)
  const codeAnchor = (index: number) => (index >= 0 ? `sku.${index}.skuCode` : 'product.skus')

  // SKU 编码 ---------------------------------------------------------------
  if (/SKU 编码重复/.test(message)) {
    const code = message.match(/SKU 编码重复\s*[:：]\s*(.+)$/)?.[1]?.trim()
    const first = code ? skus.findIndex((sku) => (sku.skuCode ?? '').trim() === code) : -1
    const duplicate = code
      ? skus.findIndex((sku, index) => index > first && (sku.skuCode ?? '').trim() === code)
      : -1
    return codeAnchor(duplicate >= 0 ? duplicate : first)
  }
  if (/SKU 编码不能为空|无法映射微信小店 SKU/.test(message)) {
    return codeAnchor(firstIndex((sku) => !(sku.skuCode ?? '').trim()))
  }
  if (/SKU 编码「(.+?)」|out_sku_id/.test(message)) {
    const code = message.match(/SKU 编码「(.+?)」/)?.[1]
    const index = code ? skus.findIndex((sku) => (sku.skuCode ?? '').trim() === code) : -1
    return index >= 0 ? `sku.${index}.skuCode` : codeAnchor(firstIndex((sku) => (sku.skuCode ?? '').trim().length > 64))
  }
  if (/SKU 编码不能超过|SKU 编码.*超过/.test(message)) {
    return codeAnchor(firstIndex((sku) => (sku.skuCode ?? '').trim().length > 64))
  }

  // SKU 名称 / 价格 / 库存 ----------------------------------------------------
  if (/SKU 名称|SKU.*规格名称/.test(message)) {
    if (/不能为空/.test(message)) {
      const i = firstIndex((sku) => !(sku.name ?? '').trim())
      return i >= 0 ? `sku.${i}.name` : 'product.skus'
    }
    if (/不能超过/.test(message)) {
      const i = firstIndex((sku) => (sku.name ?? '').trim().length > 255)
      return i >= 0 ? `sku.${i}.name` : 'product.skus'
    }
    return nameAnchor('name')
  }
  if (/SKU 价格|缺少有效售卖价格|售卖价格|SKU.*价格/.test(message)) {
    let i = nameIndex
    if (i < 0 && /不能为空/.test(message)) i = firstIndex((sku) => sku.price == null)
    if (i < 0 && /不能为负数/.test(message)) i = firstIndex((sku) => typeof sku.price === 'number' && sku.price < 0)
    if (i < 0 && /超过|超出/.test(message)) i = firstIndex((sku) => typeof sku.price === 'number' && sku.price > 10000000)
    return i >= 0 ? `sku.${i}.price` : 'product.skus'
  }
  if (/SKU 库存|库存超出微信小店范围|SKU.*库存/.test(message)) {
    let i = nameIndex
    if (i < 0 && /不能为空/.test(message)) i = firstIndex((sku) => sku.stock == null)
    if (i < 0 && /不能为负数/.test(message)) i = firstIndex((sku) => typeof sku.stock === 'number' && sku.stock < 0)
    if (i < 0 && /超出|超过|范围/.test(message)) i = firstIndex((sku) => typeof sku.stock === 'number' && sku.stock > 999999999)
    return i >= 0 ? `sku.${i}.stock` : 'product.skus'
  }
  if (/SKU.*(?:规格图|图片|素材|尺寸)/.test(message)) {
    const i = nameIndex >= 0 ? nameIndex : 0
    return skus.length ? `sku.${i}.wechatImage` : 'product.skus'
  }
  if (/SKU.*(?:条码|barcode)/i.test(message)) {
    const i = nameIndex >= 0 ? nameIndex : 0
    return skus.length ? `sku.${i}.wechatBarcode` : 'product.skus'
  }
  if (/至少需要\s*(?:一个|1\s*个)\s*SKU|SKU\s*最多\s*100/.test(message)) return 'product.skus'
  if (nameIndex >= 0) return `sku.${nameIndex}`
  if (/SKU/.test(message)) return 'product.skus'
  return null
}

function mapBackendMessageText(message: string, context: BackendValidationContext): string {
  // Product-level Bean Validation / local wording ---------------------------------
  if (/仓库名称/.test(message)) return 'product.title'
  if (/上架名称/.test(message)) return 'product.listingTitle'
  if (/上架数量/.test(message)) return 'product.listingQuantity'
  if (/副标题/.test(message)) return 'product.subtitle'
  if (/分类名称/.test(message)) return 'product.categoryName'
  if (/库存代码/.test(message)) return 'product.stockCode'
  if (/主图地址/.test(message)) return 'product.mainImageUrl'
  if (/宣传视频地址/.test(message)) return 'product.promoVideoUrl'
  if (/图片地址/.test(message)) return 'product.imagesText'
  if (/商品描述/.test(message)) return 'product.description'

  // Platform specs -----------------------------------------------------------------
  const specAnchor = mapSpecMessage(message, context)
  if (specAnchor !== null) return specAnchor

  // SKU messages (including WeChat sync messages) -----------------------------------
  const skuAnchor = mapSkuMessage(message, context)
  if (skuAnchor !== null) return skuAnchor

  // WeChat rules / sync messages -----------------------------------------------------
  if (/短标题/.test(message)) return 'wechat.shortTitle'
  if (/商品标题|标题不能超过\s*60|标题.*(?:为空|过长|超过)/.test(message)) return 'wechat.title'
  if (/品牌\s*ID|brand_id/i.test(message)) return 'wechat.brandId'
  if (/主图.*(?:至少|需要|最多|不重复|3\s*[~～\-]\s*9|上传)|至少\s*3\s*张.*(?:不重复)?图片|上传.*主图/.test(message)) {
    return 'wechat.headImagesText'
  }
  if (/详情图|详情图片|详情.*最多\s*50/.test(message)) return 'wechat.descriptionImagesText'
  if (/请等待当前类目|填写规则读取成功|重试读取规则/.test(message)) return 'wechat.rulePanel'
  if (/完整类目|类目\s*ID|类目.*(?:末级|叶子|不存在|不合法|无效|不能为空)|类目树/.test(message)) return 'wechat.categoryIds'
  if (/desc_info|详情文本/.test(message)) return 'wechat.desc'
  if (/微信销售属性|销售属性|sale_attrs?/i.test(message)) {
    return resolveWechatRowAnchor(context.wechat?.saleAttributes, 'wechat.saleAttributes', message)
  }
  if (/微信商品参数|商品参数「|属性名与属性值|attr_key/.test(message)) {
    return resolveWechatRowAnchor(context.wechat?.attributes, 'wechat.attributes', message)
  }
  if (/seven_day_return|七天无理由/.test(message)) return 'wechat.sevenDayReturn'
  if (/freight_insurance|运费险/.test(message)) return 'wechat.freightInsurance'
  if (/damage_guarantee|坏损包退/.test(message)) return 'wechat.damageGuarantee'
  if (/fake_one_pay_three|假一赔三/.test(message)) return 'wechat.fakeOnePayThree'
  if (/exchange_support|换货/.test(message)) return 'wechat.exchangeSupport'
  if (/onsite_installation|上门安装/.test(message)) return 'wechat.onsiteInstallation'
  if (/额外服务|extra_service_list|extra_services?/i.test(message)) {
    const name = message.match(/额外服务(?:参数名)?「(.+?)」/)?.[1]
    if (name) return `wechat.extraServices.${name}`
    const fallbackName = Object.keys(context.wechat?.extraServices ?? {}).find((key) => message.includes(key))
    if (fallbackName) return `wechat.extraServices.${fallbackName}`
    return 'wechat.extraServices'
  }
  if (/发货账号类型|deliver_acct_type|至少勾选一种账号类型/.test(message)) return 'wechat.deliverAcctTypes'
  if (/发货方式|deliver_method/.test(message)) return 'wechat.deliverMethod'
  if (/运费模板|freight_template/.test(message)) return 'wechat.freightTemplateId'
  if (/重量|weight_grams|express_info\.weight/.test(message)) return 'wechat.weightGrams'
  if (/限购数量|limited_buy_num/.test(message)) return 'wechat.limitedBuyNum'
  if (/限购周期|limited_info|period_type/.test(message)) return 'wechat.limitedPeriodType'
  if (/售后说明|aftersale_desc|售后内容/.test(message)) return 'wechat.afterSalesDesc'
  if (/售后.*地址|after_sale_address/.test(message)) return 'wechat.afterSaleAddressId'
  if (/应用账号|source_shop|不能直接更换.*账号|店铺凭据/.test(message)) return 'wechat.sourceShopId'
  if (/头图视频|商品视频|本机视频|视频.*(?:500MB|180\s*秒|MP4|为空)/.test(message)) return 'product.promoVideoUrl'
  if (/品牌/.test(message)) return /微信|小店/.test(message) ? 'wechat.brandId' : 'product.brand'
  return ''
}

/**
 * Convert the backend's plain error message into anchored issues. It understands
 * Bean Validation's `field: message；field2: message2` format and known business
 * messages from ProductService / WeChatProductSyncService. Unknown messages are
 * kept in the summary with an empty anchor.
 */
export function mapBackendValidationMessage(
  rawMessage: string,
  context: BackendValidationContext = {},
): ValidationIssue[] {
  const message = String(rawMessage ?? '').trim()
  if (!message) return []
  const issues: ValidationIssue[] = []
  const add = (text: string, anchor: string) => {
    const trimmed = text.trim()
    if (!trimmed) return
    const existing = anchor ? issues.find((item) => item.anchor === anchor) : undefined
    if (existing) {
      if (!existing.message.includes(trimmed)) existing.message = `${existing.message}；${trimmed}`
      return
    }
    issues.push({ message: trimmed, anchor })
  }
  // Bean Validation errors are joined with a full-width semicolon; some business
  // messages also contain one, so each fragment is mapped independently (and
  // fragments resolving to the same anchor are merged again).
  const fragments = message
    .split(/[；;]/)
    .map((fragment) => fragment.trim())
    .filter(Boolean)
  for (const fragment of fragments) {
    const fieldMatch = fragment.match(
      /^([A-Za-z][A-Za-z0-9_]*(?:\[[^\]]+\])?(?:\.[A-Za-z][A-Za-z0-9_]*(?:\[[^\]]+\])?)*)\s*[:：]\s*(.+)$/,
    )
    if (fieldMatch) {
      const [, fieldPath, fieldMessage] = fieldMatch
      let anchor = resolveBackendFieldPath(fieldPath, context)
      if (!anchor) anchor = mapBackendMessageText(fieldMessage, context)
      add(fragment, anchor)
      continue
    }
    add(fragment, mapBackendMessageText(fragment, context))
  }
  if (!issues.length) issues.push({ message, anchor: '' })
  return issues
}
