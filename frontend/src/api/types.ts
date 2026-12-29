export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  timestamp: string
}

export interface PageResult<T> {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export type PlatformType = 'DOUYIN' | 'WECHAT' | 'KUAISHOU'
export type ProductStatus = 'DRAFT' | 'READY' | 'ARCHIVED'
export type ShopStatus = 'ACTIVE' | 'DISABLED'
export type TaskStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED'
export type TaskType = 'PUBLISH' | 'DELIST'

export interface LoginPayload {
  username: string
  password: string
}

export interface CurrentUser {
  id: number
  username: string
  displayName: string
  orgId: number
  orgName: string
  roles: string[]
  permissions: string[]
  dataScopes: string[]
}

export interface LoginResult {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: CurrentUser
}

export interface ProductSku {
  id?: number
  skuCode: string
  name: string
  price: number
  stock: number
  attributes: Record<string, unknown>
}

export interface ProductSkuPayload {
  skuCode: string
  name: string
  price: number
  stock: number
  attributes: Record<string, unknown>
}

export interface PlatformSpecGroup {
  name: string
  values: string[]
}

/** WeChat Shop official product fields. Keys intentionally mirror the form model, not the wire payload. */
export interface WechatProductInfo {
  title?: string
  shortTitle?: string
  headImages?: string[]
  descriptionImages?: string[]
  desc?: string
  categoryIds?: string[]
  attributes?: Record<string, string>
  brandId?: string
  deliverMethod?: number
  deliverAcctTypes?: number[]
  freightTemplateId?: string
  weightGrams?: number | null
  sevenDayReturn?: number
  freightInsurance?: number
  damageGuarantee?: boolean
  fakeOnePayThree?: boolean
  exchangeSupport?: boolean
  onsiteInstallation?: boolean
  afterSalesDesc?: string
  limitedPeriodType?: number
  limitedBuyNum?: number | null
  afterSaleAddressId?: string | null
  hideInWindow?: number
  skuBarcodes?: Record<string, string>
  skuImages?: Record<string, string>
  /** 账号资料和填写规则所属的微信小店；多店存在时只同步到这一家。 */
  sourceShopId?: number
  /** 商品级销售属性默认值，SKU 自身属性可覆盖同名项。 */
  saleAttributes?: Record<string, string>
  /** 类目规则返回的额外服务动态值（select_one 选项或 integer）。 */
  extraServices?: Record<string, string>
}

/** Editable form model for WeChat Shop fields (kept beside the shared warehouse product form). */
export interface WechatProductForm {
  title: string
  shortTitle: string
  headImagesText: string
  descriptionImagesText: string
  desc: string
  categoryIds: string[]
  attributes: Array<{ key: string; value: string }>
  saleAttributes: Array<{ key: string; value: string }>
  extraServices: Record<string, string>
  sourceShopId?: number
  brandId: string
  deliverMethod: number
  deliverAcctTypes: number[]
  freightTemplateId: string
  weightGrams: number | undefined
  sevenDayReturn: number
  freightInsurance: number
  damageGuarantee: boolean
  fakeOnePayThree: boolean
  exchangeSupport: boolean
  onsiteInstallation: boolean
  afterSalesDesc: string
  limitedPeriodType: number
  limitedBuyNum: number | undefined
  afterSaleAddressId: string
  hideInWindow: number
}

export interface ProductPayload {
  title: string
  listingTitle: string
  listingQuantity: number
  stockCode: string | null
  subtitle: string | null
  categoryName: string | null
  brand: string | null
  description: string | null
  mainImageUrl: string | null
  promoVideoUrl: string | null
  images: string[]
  attributes: Record<string, unknown>
  platformSpecs: Partial<Record<PlatformType, PlatformSpecGroup[]>>
  status: ProductStatus
  /** 运营选择的上架平台；仅入库管理的商品可以为空。 */
  listingPlatform: PlatformType | null
  sourcePlatform: PlatformType | null
  sourceProductId: string | null
  wechatInfo?: WechatProductInfo | null
  skus: ProductSkuPayload[]
}

export interface ProductSummary {
  id: number
  productNo: string
  title: string
  listingTitle: string
  listingQuantity: number
  stockCode: string | null
  stockQuantity: number
  categoryName: string | null
  brand: string | null
  mainImageUrl: string | null
  promoVideoUrl: string | null
  status: ProductStatus
  listingPlatform: PlatformType | null
  skuCount: number
  minPrice: number | null
  maxPrice: number | null
  ownerId: number
  ownerName: string
  orgId: number
  orgName: string
  /** 是否可直接编辑、删除（本人或下辖汇报链的商品） */
  manageable: boolean
  /** 是否由上级下发而来（仅可查看、发布/下架） */
  distributed: boolean
  /** 下发人姓名，未下发时为 null */
  distributedByName: string | null
  createdAt: string
  updatedAt: string
}

export interface ProductDetail extends ProductSummary {
  subtitle: string | null
  description: string | null
  images: string[]
  attributes: Record<string, unknown>
  platformSpecs: Partial<Record<PlatformType, PlatformSpecGroup[]>>
  sourcePlatform: PlatformType | null
  sourceProductId: string | null
  wechatInfo?: WechatProductInfo | null
  skus: ProductSku[]
  version: number
}

export interface ProductQuery {
  page: number
  size: number
  keyword?: string
  status?: ProductStatus
}

export type WechatSyncJobStatus = 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'FAILED'
export type WechatSyncState = 'NONE' | 'PENDING' | 'RUNNING' | 'SYNCED' | 'FAILED'

/** Safe progress projection from the durable outbox; never includes credentials or payloads. */
export interface WechatSyncStatusResponse {
  mode: 'ASYNC' | 'SYNC'
  state: WechatSyncState
  latestJob: {
    id: number
    jobNo: string
    status: WechatSyncJobStatus
    attempts: number
    nextRunAt: string | null
    lastAttemptAt: string | null
    finishedAt: string | null
    lastError: string | null
  } | null
  shops: Array<{
    shopId: number
    platformProductId: string | null
    status: string | null
    lastSyncAction: string | null
    lastSyncedAt: string | null
    lastSyncError: string | null
  }>
}

/** Live merchant account data; never a bundled category/brand lookup table. */
export interface WeChatShopOption {
  id: number
  name: string
  platformShopId: string | null
  status: string
  active: boolean
  configured: boolean
}

export interface WeChatCategoryOption {
  id: string
  name: string
  parentId: string | null
  level: number | null
  path: string
  leaf: boolean
}

export interface WeChatCatalogOption {
  id: string
  name: string
  detail: string | null
}

export interface WeChatCatalog {
  shopId: number
  shopName: string
  configured: boolean
  categories: WeChatCategoryOption[]
  freightTemplates: WeChatCatalogOption[]
  addresses: WeChatCatalogOption[]
  afterSalesContents: string[]
  warnings: string[]
  fetchedAt: string
}

export interface WeChatRuleCondition {
  field: 'key' | 'value' | 'title' | 'unknown'
  operator: 'contains' | 'not_contains' | 'regex' | 'unknown'
  keywords: string[]
}

export interface WeChatAttributeRule {
  name: string
  type: 'single_select' | 'multi_select' | 'integer' | 'decimal' | 'text'
  rawType: string
  hint: string | null
  appendAllowed: boolean
  options: string[]
  required: boolean
  /** OR of AND groups; each inner group must match all conditions. */
  requiredWhen: WeChatRuleCondition[][]
}

export interface WeChatExtraServiceRule {
  name: string
  type: 'select_one' | 'integer' | string
  options: string[]
}

export interface WeChatCategoryRule {
  shopId: number
  categoryId: string
  categoryName: string
  productAttributes: WeChatAttributeRule[]
  saleAttributes: WeChatAttributeRule[]
  extraServices: WeChatExtraServiceRule[]
  warnings: string[]
}

/** Fields sent to WeChat's stable_token API; grant_type is fixed by the backend. */
export interface WeChatCredentialPayload {
  appId: string
  /** Omit on edit to keep the already encrypted secret stored on the server. */
  appSecret?: string
  forceRefresh?: boolean
}

/** Non-secret credential status; distributed recipients never receive this object. */
export interface WeChatCredentialInfo {
  appId: string | null
  configured: boolean
  verified: boolean
  apiMode: string
  verifiedAt: string | null
  tokenValidUntil: string | null
  tokenValid: boolean
}

export interface WeChatTokenCheckResponse {
  success: boolean
  message: string
  errCode: string | null
  errMsg: string | null
  solution: string | null
  expiresIn: number | null
  checkedAt: string
  tokenValidUntil: string | null
  endpoint: string
  apiMode: string
}

export interface ShopPayload {
  name: string
  platform: PlatformType
  platformShopId: string | null
  status: ShopStatus
  remark: string | null
  /** Present only for WECHAT shops that supply a credential during this save. */
  wechatCredential?: WeChatCredentialPayload
}

export interface Shop {
  id: number
  name: string
  platform: PlatformType
  platformShopId: string | null
  status: ShopStatus
  remark: string | null
  ownerId: number
  ownerName: string
  orgId: number
  orgName: string
  createdAt: string
  updatedAt: string
  version: number
  /** 是否可直接编辑、删除（本人或下辖汇报链的店铺） */
  manageable?: boolean
  /** 是否由上级下发绑定（仅可查看并用于发布/下架） */
  distributed?: boolean
  /** 下发人姓名，未下发时为 null */
  distributedByName?: string | null
  /** 仅店铺管理人的微信小店返回非敏感接入状态；下发接收人为 null/缺省 */
  wechatCredential?: WeChatCredentialInfo | null
}

export interface ShopQuery {
  page: number
  size: number
  keyword?: string
  platform?: PlatformType
  status?: ShopStatus
}

export interface PublishTargetPayload {
  productId: number
  shopIds: number[]
}

export interface SkippedTask {
  shopId: number
  reason: string
  existingTaskId: number | null
}

export interface Task {
  id: number
  taskNo: string
  type: TaskType
  status: TaskStatus
  productId: number | null
  productTitle: string | null
  shopId: number
  shopName: string
  platform: PlatformType
  platformProductId: string | null
  resultMessage: string | null
  attempts: number
  maxAttempts: number
  nextRunAt: string
  startedAt: string | null
  finishedAt: string | null
  ownerId: number
  ownerName: string
  orgId: number
  orgName: string
  createdAt: string
  updatedAt: string
  version: number
}

export interface TaskBatchResult {
  created: Task[]
  skipped: SkippedTask[]
}

export interface TaskQuery {
  page: number
  size: number
  status?: TaskStatus
  type?: TaskType
}

export interface DashboardOverview {
  productCount: number
  shopCount: number
  pendingTaskCount: number
  runningTaskCount: number
  successTaskCount: number
  failedTaskCount: number
  generatedAt: string
}

export interface PlatformInfo {
  code: PlatformType
  label: string
  mockEnabled: boolean
}

export interface OrgNode {
  id: number
  parentId: number | null
  name: string
  path: string
  sortOrder: number
  children: OrgNode[]
}

export type UserStatus = 'ACTIVE' | 'DISABLED'

export interface UserSummary {
  id: number
  username: string
  displayName: string
  orgId: number
  orgName: string
  status: UserStatus
  roles: string[]
  parentId: number | null
  parentName: string | null
  createdAt: string
}

export interface CreateUserPayload {
  username: string
  displayName: string
  password: string
}

export interface UpdateUserPayload {
  displayName: string
  /** Leave empty/omitted to keep the existing password. */
  password?: string
}

export interface DistributionPayload {
  productIds: number[]
  recipientIds: number[]
  note?: string | null
}

export interface DistributionRecord {
  id: number
  productId: number
  productTitle: string
  fromUserId: number
  fromUserName: string
  toUserId: number
  toUserName: string
  note: string | null
  createdAt: string
}

export interface SkippedDistribution {
  productId: number
  recipientId: number
  reason: string
}

export interface DistributionBatchResult {
  created: DistributionRecord[]
  skipped: SkippedDistribution[]
}

export interface ShopDistributionPayload {
  shopIds: number[]
  recipientIds: number[]
  note?: string | null
}

export interface ShopDistributionRecord {
  id: number
  shopId: number
  shopName: string
  fromUserId: number
  fromUserName: string
  toUserId: number
  toUserName: string
  note: string | null
  createdAt: string
}

export interface SkippedShopDistribution {
  shopId: number
  recipientId: number
  reason: string
}

export interface ShopDistributionBatchResult {
  created: ShopDistributionRecord[]
  skipped: SkippedShopDistribution[]
}

export interface MediaUploadResult {
  url: string
  fileName: string
  originalName: string
  mediaType: 'IMAGE' | 'VIDEO'
  size: number
  contentType: string
}

export interface AiGeneratePayload {
  kind: 'IMAGE' | 'VIDEO'
  prompt: string
  style?: string
  aspectRatio?: string
}

export interface AiGenerateResult {
  url: string
  fileName: string
  kind: 'IMAGE' | 'VIDEO'
  provider: string
  prompt: string
  aspectRatio: string
  message: string
}

/** 官方商城入口：前端只展示后端登记的平台自有域名，不代理第三方榜单。 */
export interface HotPortal {
  platform: PlatformType
  platformLabel: string
  title: string
  homeUrl: string
  description: string
}

/**
 * 从官方商城公开商品页解析出的字段。页面未公开的价格/规格/库存保持缺省，
 * 由运营在新建商品表单里手动补充，不做推测或伪造。
 */
export interface HotLinkAsset {
  kind: 'IMAGE' | 'VIDEO'
  role: 'MAIN' | 'DETAIL' | 'VIDEO'
  fileName: string
  relativePath: string
  url: string
  sourceUrl: string
  sizeBytes: number
}

export interface HotLinkProduct {
  /** Pinduoduo copied-link results are media-only and do not extend the publishing platform enum. */
  platform: PlatformType | null
  platformLabel: string
  provider: string
  dataSource: string
  sourceUrl: string
  externalId: string
  title: string
  listingTitle: string
  shopName: string | null
  brand: string | null
  categoryName: string | null
  description: string | null
  price: number | null
  mainImageUrl: string | null
  detailImages: string[]
  videoUrls: string[]
  attributes: Record<string, unknown>
  warnings: string[]
  resolvedAt: string
  goodsFolder: string | null
  assets: HotLinkAsset[]
  downloadWarnings: string[]
}

/** 关键词查找平台：只用于选品采集，不等同于本系统可发布的店铺平台。 */
export type HotSearchPlatform = 'KUAISHOU' | 'PINDUODUO'
export interface HotSearchProviderStatus {
  platform: HotSearchPlatform
  label: string
  provider: string
  configured: boolean
  accessTokenRequired: boolean
  missingConfiguration: string[]
  apiBaseUrl: string
  storefrontUrl: string
}

export interface HotSearchRequest {
  keyword: string
  platform: HotSearchPlatform
  searchId?: string
  pageToken?: string
  pageSize?: number
}

export interface HotSearchCollectRequest {
  searchId: string
  platform: HotSearchPlatform
  externalIds: string[]
}

/** 关键词查找返回的选品线索；与 HotLinkProduct 共用表单映射字段，拼多多网页来源的佣金字段为 null。 */
export interface HotSearchItem {
  platform: HotSearchPlatform
  platformLabel: string
  provider: string
  dataSource: string
  sourceUrl: string
  externalId: string
  title: string
  listingTitle: string
  shopName: string | null
  brand: string | null
  categoryName: string | null
  description: string | null
  price: number | null
  originalPrice: number | null
  commissionRate: number | null
  commissionAmount: number | null
  salesTip: string | null
  mainImageUrl: string | null
  detailImages: string[]
  videoUrls: string[]
  attributes: Record<string, unknown>
  warnings: string[]
  resolvedAt: string
  goodsFolder: string | null
  assets: HotLinkAsset[]
  downloadWarnings: string[]
}

export interface HotSearchResponse {
  searchId: string
  platform: HotSearchPlatform
  keyword: string
  items: HotSearchItem[]
  nextPageToken: string | null
  hasMore: boolean
  total: number | null
  warnings: string[]
  fetchedAt: string
}

/** Domain outcomes of the independent share-import module. */
export type ShareImportStatus =
  | 'RESOLVED'
  | 'INVALID_LINK'
  | 'NEEDS_PUBLIC_LINK'
  | 'NEEDS_AUTH'
  | 'UNSUPPORTED_PLATFORM'
  | 'CONTENT_UNAVAILABLE'
  | 'UPSTREAM_CHANGED'
  | 'RATE_LIMITED'
  | 'BLOCKED_UNSAFE_TARGET'
  | 'CAPTURE_DISABLED'
  | 'CAPTURE_WINDOW_NOT_FOUND'
  | 'CAPTURE_PAGE_NOT_RECOGNIZED'
  | 'CAPTURE_FAILED'

export interface ShareImportResult {
  status: ShareImportStatus
  success: boolean
  platform: 'KUAISHOU' | 'PINDUODUO' | null
  message: string
  retryable: boolean
  nextAction: string
  product: HotLinkProduct | null
}
