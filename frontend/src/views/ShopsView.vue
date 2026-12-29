<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Connection,
  Delete,
  EditPen,
  Plus,
  Promotion,
  Refresh,
  Search,
  Shop as ShopIcon,
} from '@element-plus/icons-vue'
import { shopDistributionApi } from '@/api/distribution'
import { shopApi } from '@/api/shop'
import { userApi } from '@/api/user'
import { useAuthStore } from '@/stores/auth'
import type {
  PlatformType,
  Shop,
  ShopDistributionBatchResult,
  ShopPayload,
  ShopStatus,
  UserSummary,
  WeChatCredentialInfo,
  WeChatCredentialPayload,
  WeChatTokenCheckResponse,
} from '@/api/types'
import {
  formatDateTime,
  platformLabel,
  platformLabels,
  platformTone,
  roleLabel,
  shopStatusLabel,
  shopStatusLabels,
  shopStatusTone,
} from '@/utils/dict'
import type { TagTone } from '@/utils/dict'

interface ShopFormModel {
  name: string
  platform: PlatformType
  platformShopId: string
  status: ShopStatus
  remark: string
  wechatAppId: string
  wechatAppSecret: string
  forceRefresh: boolean
}

const auth = useAuthStore()
const router = useRouter()

const loading = ref(false)
const items = ref<Shop[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const savedAt = ref<string | null>(null)
const tableRef = ref<{ clearSelection: () => void } | null>(null)
const selectedShops = ref<Shop[]>([])
const canWrite = computed(() => auth.hasPerm('shop:write'))
const canDistribute = computed(() => auth.hasPerm('shop:distribute'))
const hasRowActions = computed(() => canWrite.value || canDistribute.value)
const WECHAT_APP_ID_PATTERN = /^wx[0-9A-Za-z]{16}$/
const WECHAT_APP_SECRET_PATTERN = /^[0-9A-Fa-f]{32}$/

const filters = reactive<{ keyword: string; platform: PlatformType | ''; status: ShopStatus | '' }>({
  keyword: '',
  platform: '',
  status: '',
})

const platformOptions = (Object.keys(platformLabels) as PlatformType[]).map((value) => ({
  value,
  label: platformLabels[value],
}))
const statusOptions = (Object.keys(shopStatusLabels) as ShopStatus[]).map((value) => ({
  value,
  label: shopStatusLabels[value],
}))

async function load() {
  loading.value = true
  try {
    const result = await shopApi.list({
      page: page.value - 1,
      size: size.value,
      keyword: filters.keyword.trim() || undefined,
      platform: filters.platform || undefined,
      status: filters.status || undefined,
    })
    items.value = result.items
    total.value = result.totalElements
    savedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
    tableRef.value?.clearSelection()
    selectedShops.value = []
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载店铺列表失败')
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
  filters.platform = ''
  filters.status = ''
  handleSearch()
}

function handleSizeChange() {
  page.value = 1
  void load()
}

function handleSelectionChange(rows: Shop[]) {
  selectedShops.value = rows
}

/** 可直接管理或上级已下发的启用店铺均可继续向下级下发（与商品下发规则一致） */
function isRowDistributable(row: Shop): boolean {
  return row.status !== 'DISABLED'
}

/* ── 新建 / 编辑 ─────────────────────────────────── */
const dialogVisible = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
/** Non-secret status of the shop being edited; never holds the AppSecret or access_token. */
const editingWechatCredential = ref<WeChatCredentialInfo | null>(null)
const wechatCheckLoading = ref(false)
const wechatCheckResult = ref<WeChatTokenCheckResponse | null>(null)
let wechatCheckSeq = 0
const form = reactive<ShopFormModel>({
  name: '',
  platform: 'DOUYIN',
  platformShopId: '',
  status: 'ACTIVE',
  remark: '',
  wechatAppId: '',
  wechatAppSecret: '',
  forceRefresh: false,
})
const isWechatForm = computed(() => form.platform === 'WECHAT')
const hasSavedWechatSecret = computed(() => editingWechatCredential.value?.configured === true)

function resetForm() {
  wechatCheckSeq += 1
  wechatCheckLoading.value = false
  wechatCheckResult.value = null
  editingWechatCredential.value = null
  form.name = ''
  form.platform = 'DOUYIN'
  form.platformShopId = ''
  form.status = 'ACTIVE'
  form.remark = ''
  form.wechatAppId = ''
  form.wechatAppSecret = ''
  form.forceRefresh = false
}

function openCreate() {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: Shop) {
  resetForm()
  editingId.value = row.id
  form.name = row.name
  form.platform = row.platform
  form.platformShopId = row.platformShopId ?? ''
  form.status = row.status
  form.remark = row.remark ?? ''
  editingWechatCredential.value = row.wechatCredential ?? null
  form.wechatAppId = row.wechatCredential?.appId ?? ''
  dialogVisible.value = true
}

watch([() => form.platform, () => form.wechatAppId, () => form.wechatAppSecret], () => {
  wechatCheckSeq += 1
  wechatCheckLoading.value = false
  wechatCheckResult.value = null
})

interface WeChatValidation {
  appId: string
  appSecret: string
}

/** Client-side format checks aligned with the backend / official stable_token fields. */
function validateWechatInput(requireForCheck: boolean): WeChatValidation | null {
  const appId = form.wechatAppId.trim()
  const appSecret = form.wechatAppSecret.trim()
  if (requireForCheck) {
    if (!appId || !appSecret) {
      ElMessage.warning(
        hasSavedWechatSecret.value && !appSecret
          ? '已保存的 AppSecret 不会回显；重新检测请重新输入 Secret，或开启 force_refresh 后保存以复用服务端凭据'
          : '请同时填写 AppID（appid）与 AppSecret（secret）',
      )
      return null
    }
  } else if (!appId && !appSecret && !form.forceRefresh) {
    return { appId, appSecret }
  }
  if (!appId) {
    ElMessage.warning('请输入 AppID（appid）')
    return null
  }
  if (!WECHAT_APP_ID_PATTERN.test(appId)) {
    ElMessage.warning('AppID 格式不正确：应为 wx 开头的 18 位字符（wx + 16 位字母或数字）')
    return null
  }
  if (hasSavedWechatSecret.value && appId !== editingWechatCredential.value?.appId && !appSecret) {
    ElMessage.warning('更换 AppID 时必须同时填写新的 AppSecret')
    return null
  }
  if ((!hasSavedWechatSecret.value || appId !== editingWechatCredential.value?.appId) && !appSecret) {
    ElMessage.warning('请同时填写 AppSecret（secret）')
    return null
  }
  if (appSecret && !WECHAT_APP_SECRET_PATTERN.test(appSecret)) {
    ElMessage.warning('AppSecret 格式不正确：应为 32 位十六进制字符')
    return null
  }
  return { appId, appSecret }
}

async function handleWechatCheck() {
  if (wechatCheckLoading.value) return
  const input = validateWechatInput(true)
  if (!input) return
  const seq = ++wechatCheckSeq
  const requestedForceRefresh = form.forceRefresh
  wechatCheckLoading.value = true
  wechatCheckResult.value = null
  try {
    const result = await shopApi.checkWeChatCredential({
      appId: input.appId,
      appSecret: input.appSecret,
      forceRefresh: requestedForceRefresh,
    })
    if (seq !== wechatCheckSeq || !dialogVisible.value) return
    wechatCheckResult.value = result
    if (result.success) {
      ElMessage.success('检测通过：微信已签发稳定版 access_token（仅保存在服务端）')
      // A successful forced probe already rotated the token; let the following save reuse it
      // instead of consuming another force_refresh quota unit.
      if (requestedForceRefresh) form.forceRefresh = false
    } else {
      ElMessage.warning('微信接口检测未通过，请查看失败原因')
    }
  } catch (error) {
    if (seq !== wechatCheckSeq) return
    wechatCheckResult.value = null
    ElMessage.error(error instanceof Error ? error.message : '微信稳定版凭据检测失败')
  } finally {
    if (seq === wechatCheckSeq) wechatCheckLoading.value = false
  }
}

async function submit() {
  if (saving.value) return
  const name = form.name.trim()
  if (!name) {
    ElMessage.warning('请输入店铺名称')
    return
  }
  if (!form.platform) {
    ElMessage.warning('请选择所属平台')
    return
  }

  const payload: ShopPayload = {
    name,
    platform: form.platform,
    platformShopId: form.platformShopId.trim() || null,
    status: form.status,
    remark: form.remark.trim() || null,
  }
  if (form.platform === 'WECHAT') {
    const input = validateWechatInput(false)
    if (!input) return
    if (input.appId || input.appSecret || form.forceRefresh) {
      const credential: WeChatCredentialPayload = {
        appId: input.appId,
        forceRefresh: form.forceRefresh,
      }
      if (input.appSecret) credential.appSecret = input.appSecret
      payload.wechatCredential = credential
    }
  }

  saving.value = true
  try {
    if (editingId.value !== null) {
      await shopApi.update(editingId.value, payload)
      ElMessage.success('店铺信息已更新')
    } else {
      await shopApi.create(payload)
      ElMessage.success('店铺创建成功')
    }
    dialogVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存店铺失败')
  } finally {
    saving.value = false
  }
}

async function handleDelete(row: Shop) {
  try {
    await ElMessageBox.confirm(
      `确定删除店铺「${row.name}」吗？若店铺存在任务或上下架记录，系统将拒绝删除。`,
      '删除店铺',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await shopApi.remove(row.id)
    ElMessage.success('店铺已删除')
    if (items.value.length === 1 && page.value > 1) {
      page.value -= 1
    }
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除店铺失败')
  }
}

/* ── 下发给下辖成员 ──────────────────────────────── */
const distributeVisible = ref(false)
const distributeShops = ref<Shop[]>([])
const recipientOptions = ref<UserSummary[]>([])
const recipientsLoading = ref(false)
const selectedRecipientIds = ref<number[]>([])
const distributeNote = ref('')
const distributeSubmitting = ref(false)
const distributionResult = ref<ShopDistributionBatchResult | null>(null)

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

function shopNameOf(shopId: number): string {
  return distributeShops.value.find((shop) => shop.id === shopId)?.name ?? `店铺 #${shopId}`
}

function recipientNameOf(recipientId: number): string {
  return recipientOptions.value.find((user) => user.id === recipientId)?.displayName ?? `成员 #${recipientId}`
}

function toggleAllRecipients() {
  selectedRecipientIds.value = allRecipientsSelected.value
    ? []
    : eligibleRecipients.value.map((user) => user.id)
}

async function openShopDistribute(source: Shop | Shop[]) {
  const raw = Array.isArray(source) ? source : [source]
  const byId = new Map<number, Shop>()
  for (const shop of raw) {
    if (isRowDistributable(shop)) byId.set(shop.id, shop)
  }
  const shops = [...byId.values()]
  if (shops.length === 0) {
    ElMessage.warning('请选择启用中且在您管理范围内的店铺再下发')
    return
  }
  distributeShops.value = shops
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

async function submitShopDistribute() {
  if (distributeSubmitting.value) return
  if (selectedRecipientIds.value.length === 0) {
    ElMessage.warning('请至少选择一名接收成员')
    return
  }
  distributeSubmitting.value = true
  try {
    const result = await shopDistributionApi.create({
      shopIds: distributeShops.value.map((shop) => shop.id),
      recipientIds: selectedRecipientIds.value,
      note: distributeNote.value.trim() || null,
    })
    distributionResult.value = result
    if (result.created.length > 0) {
      ElMessage.success(`已成功下发 ${result.created.length} 条店铺记录`)
    } else {
      ElMessage.warning('本次没有新的下发记录，请查看下方跳过原因')
    }
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '下发店铺失败')
  } finally {
    distributeSubmitting.value = false
  }
}

function resetShopDistribute() {
  distributeShops.value = []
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

function toneOf(platform: string): TagTone {
  return platformTone(platform)
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="shops-page">
    <div class="page-head">
      <div>
        <h2>店铺管理</h2>
        <p>
          维护已接入的平台店铺；新建店铺自动归属当前用户与组织。上级可将名下店铺下发给下辖成员绑定使用，列表按数据范围及下发关系过滤。
        </p>
      </div>
      <div class="page-actions">
        <span v-if="savedAt" class="updated-at">更新于 {{ savedAt }}</span>
        <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
        <el-button
          v-if="canDistribute"
          type="primary"
          plain
          :icon="Promotion"
          :disabled="selectedShops.length === 0"
          @click="openShopDistribute(selectedShops)"
        >
          下发所选店铺<span v-if="selectedShops.length">（{{ selectedShops.length }}）</span>
        </el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openCreate">
          新建店铺
        </el-button>
      </div>
    </div>

    <div class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="filters.keyword"
            placeholder="搜索店铺名称 / 平台店铺 ID"
            :prefix-icon="Search"
            clearable
            style="width: 260px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
          <el-select
            v-model="filters.platform"
            placeholder="全部平台"
            clearable
            style="width: 132px"
            @change="handleSearch"
          >
            <el-option
              v-for="option in platformOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
          <el-select
            v-model="filters.status"
            placeholder="全部状态"
            clearable
            style="width: 122px"
            @change="handleSearch"
          >
            <el-option
              v-for="option in statusOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </div>
        <div class="toolbar-right">
          <el-button @click="handleSearch">查询</el-button>
          <el-button text @click="resetFilters">重置</el-button>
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
          v-if="canDistribute"
          type="selection"
          width="42"
          :selectable="isRowDistributable"
        />
        <el-table-column label="店铺名称" min-width="252">
          <template #default="{ row }">
            <div class="shop-cell">
              <span class="shop-logo" :class="row.platform.toLowerCase()">
                <el-icon :size="18"><ShopIcon /></el-icon>
              </span>
              <div class="shop-main">
                <span class="shop-title-line">
                  <span class="strong shop-name" :title="row.name">{{ row.name }}</span>
                  <span v-if="row.distributed" class="dist-badge">上级下发</span>
                </span>
                <span v-if="row.distributed" class="sub-line dist-by">
                  由 {{ row.distributedByName }} 下发 · 可查看并用于发布
                </span>
                <el-tooltip
                  v-if="row.remark"
                  :content="row.remark"
                  placement="top"
                  :show-after="250"
                >
                  <span class="sub-line remark-line">{{ row.remark }}</span>
                </el-tooltip>
                <span v-else-if="!row.distributed" class="sub-line">
                  创建于 {{ formatDateTime(row.createdAt) }}
                </span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="平台 / 接入" width="136">
          <template #default="{ row }">
            <div class="platform-cell">
              <el-tag :type="toneOf(row.platform)" effect="light" size="small">
                {{ platformLabel(row.platform) }}
              </el-tag>
              <span
                v-if="row.platform === 'WECHAT' && row.wechatCredential"
                class="wechat-api-state"
                :class="{
                  on: row.wechatCredential.tokenValid,
                  warn: row.wechatCredential.configured && !row.wechatCredential.tokenValid,
                }"
              >
                <i class="api-dot" aria-hidden="true"></i>
                {{
                  row.wechatCredential.tokenValid
                    ? 'API 已接入'
                    : row.wechatCredential.configured
                      ? 'token 已过期'
                      : 'API 未接入'
                }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="平台店铺 ID" min-width="156">
          <template #default="{ row }">
            <span v-if="row.platformShopId" class="mono shop-id">{{ row.platformShopId }}</span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="92">
          <template #default="{ row }">
            <el-tag :type="shopStatusTone(row.status)" size="small" effect="plain">
              <span class="status-dot" :class="row.status.toLowerCase()"></span>
              {{ shopStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="归属" min-width="150">
          <template #default="{ row }">
            <span class="strong owner-name">{{ row.ownerName }}</span>
            <span class="sub-line">{{ row.orgName }}</span>
          </template>
        </el-table-column>

        <el-table-column v-if="hasRowActions" label="操作" :width="canWrite ? 190 : 92" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                v-if="canDistribute && row.status !== 'DISABLED'"
                link
                type="success"
                @click="openShopDistribute(row)"
              >
                下发
              </el-button>
              <el-button
                v-if="canWrite && row.manageable !== false"
                link
                type="primary"
                :icon="EditPen"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="canWrite && row.manageable !== false"
                link
                type="danger"
                :icon="Delete"
                @click="handleDelete(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <div class="empty-block">
            <div class="empty-icon"><el-icon :size="26"><ShopIcon /></el-icon></div>
            <p>{{ filters.keyword || filters.platform || filters.status ? '没有符合筛选条件的店铺' : '暂无可见店铺' }}</p>
            <el-button v-if="!filters.keyword && !filters.platform && !filters.status && canWrite" type="primary" plain size="small" :icon="Plus" @click="openCreate">
              新建第一个店铺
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
          @current-change="load"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑店铺' : '新建店铺'"
      class="shop-edit-dialog"
      width="min(680px, 94vw)"
      :close-on-click-modal="false"
      @closed="resetForm"
      append-to-body
    >
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="店铺名称" required>
          <el-input v-model="form.name" maxlength="120" placeholder="例如：抖店·一组旗舰店" />
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="所属平台" required>
            <el-select v-model="form.platform" style="width: 100%">
              <el-option
                v-for="option in platformOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="平台店铺 ID">
            <el-input v-model="form.platformShopId" maxlength="128" placeholder="可选，平台侧店铺编号" />
          </el-form-item>
          <el-form-item label="店铺状态">
            <el-select v-model="form.status" style="width: 100%">
              <el-option
                v-for="option in statusOptions"
                :key="option.value"
                :label="option.label"
                :value="option.value"
              />
            </el-select>
          </el-form-item>
        </div>
        <div v-if="isWechatForm" class="wechat-credential">
          <div class="wc-head">
            <div class="wc-title">
              <span class="wc-icon"><el-icon :size="16"><Connection /></el-icon></span>
              <div>
                <strong>微信小店 · 稳定版接口凭据</strong>
                <span>getStableAccessToken · 由后端直接请求微信官方接口</span>
              </div>
            </div>
            <el-tag
              :type="editingWechatCredential?.tokenValid ? 'success' : editingWechatCredential?.configured ? 'warning' : 'info'"
              effect="light"
              size="small"
            >
              {{
                editingWechatCredential?.tokenValid
                  ? '凭据已生效'
                  : editingWechatCredential?.configured
                    ? 'token 已过期'
                    : '尚未接入'
              }}
            </el-tag>
          </div>

          <div class="wc-contract">
            <span class="wc-method">POST</span>
            <code class="wc-endpoint">{{
              wechatCheckResult?.endpoint || 'https://api.weixin.qq.com/cgi-bin/stable_token'
            }}</code>
          </div>
          <div class="wc-fields">
            <span><code>grant_type</code> = <strong>client_credential</strong>（固定）</span>
            <span>请求体：<code>appid</code> · <code>secret</code> · <code>force_refresh</code></span>
          </div>

          <div class="form-grid">
            <el-form-item label="AppID（appid）">
              <el-input
                v-model="form.wechatAppId"
                maxlength="18"
                placeholder="wx 开头的 18 位 AppID"
                autocomplete="off"
                spellcheck="false"
              />
            </el-form-item>
            <el-form-item label="AppSecret（secret）">
              <el-input
                v-model="form.wechatAppSecret"
                type="password"
                show-password
                maxlength="32"
                :placeholder="hasSavedWechatSecret ? '已加密保存，留空表示沿用' : '32 位十六进制密钥'"
                autocomplete="new-password"
                spellcheck="false"
              />
            </el-form-item>
          </div>

          <div class="wc-refresh">
            <div class="wc-refresh-toggle">
              <el-switch v-model="form.forceRefresh" />
              <code>force_refresh</code>
              <span>强制刷新（可选）</span>
            </div>
            <span class="wc-quota">每天最多 25 次且间隔 ≥ 30 秒；成功后旧 token 失效</span>
          </div>

          <div v-if="hasSavedWechatSecret" class="wc-saved">
            <span>
              已保存凭据：AppID <code>{{ editingWechatCredential?.appId }}</code> · 最近验证
              {{ formatDateTime(editingWechatCredential?.verifiedAt) }} · token 有效至
              {{ formatDateTime(editingWechatCredential?.tokenValidUntil) }}
            </span>
            <span>AppSecret 不回显，留空保存表示沿用；更换 AppID 时必须填写新的 AppSecret。</span>
          </div>

          <div class="wc-check-row">
            <el-button
              type="primary"
              plain
              :icon="Connection"
              :loading="wechatCheckLoading"
              @click="handleWechatCheck"
            >
              检测凭据（调用微信 stable_token）
            </el-button>
            <span class="wc-check-tip">检测只验证并签发 token，不保存店铺；点击保存后才会加密写入凭据。</span>
          </div>

          <div
            v-if="wechatCheckResult"
            class="wc-result"
            :class="wechatCheckResult.success ? 'success' : 'fail'"
          >
            <template v-if="wechatCheckResult.success">
              <div class="wc-result-title">检测通过 · {{ wechatCheckResult.apiMode }}</div>
              <div>{{ wechatCheckResult.message }}</div>
              <div class="wc-result-meta">
                expires_in：{{ wechatCheckResult.expiresIn }} 秒 · token 有效至
                {{ formatDateTime(wechatCheckResult.tokenValidUntil) }} · 检测时间
                {{ formatDateTime(wechatCheckResult.checkedAt) }}
              </div>
              <div v-if="!form.forceRefresh" class="wc-result-meta">
                保存时将再次校验凭据并写入加密凭据；如本次使用了 force_refresh，其开关已自动还原，保存不会重复强制刷新。
              </div>
            </template>
            <template v-else>
              <div class="wc-result-title">
                检测未通过<template v-if="wechatCheckResult.errCode">
                  · errcode {{ wechatCheckResult.errCode }}</template
                >
              </div>
              <div>errmsg：{{ wechatCheckResult.errMsg || wechatCheckResult.message }}</div>
              <div v-if="wechatCheckResult.solution" class="wc-result-meta">
                处理建议：{{ wechatCheckResult.solution }}
              </div>
            </template>
          </div>
          <p v-else class="wc-preview">
            检测通过后再保存。AppSecret 与 access_token 仅在后端以 AES-256-GCM 加密保存，页面与查询接口均不会回显；已配置凭据且处于启用状态的微信小店使用官方商品 API 同步，未配置凭据时仍使用 MOCK 模拟发布。
          </p>
        </div>
        <el-form-item label="备注">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="可选，记录店铺负责人或接入说明"
          />
        </el-form-item>
        <p class="dialog-note">
          店铺归属由当前登录用户与组织自动确定。微信小店的 AppSecret 与 access_token 仅在后端加密保存、永不回显；其他平台的凭证仍由正式适配器管理。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">
          {{ editingId ? '保存修改' : '创建店铺' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 下发给下辖成员 -->
    <el-dialog
      v-model="distributeVisible"
      title="下发店铺给下辖成员"
      width="min(700px, 94vw)"
      :close-on-click-modal="false"
      :show-close="!distributeSubmitting"
      append-to-body
      @closed="resetShopDistribute"
    >
      <div class="target-wrapper distribute-wrapper">
        <div class="dist-products">
          <div class="target-label">本次下发的店铺（{{ distributeShops.length }} 家）</div>
          <div class="dist-product-list">
            <div v-for="shop in distributeShops" :key="shop.id" class="dist-product-item">
              <div class="dp-icon"><el-icon :size="15"><ShopIcon /></el-icon></div>
              <div class="dp-main">
                <span class="dp-title">{{ shop.name }}</span>
                <span class="dp-meta">
                  {{ platformLabel(shop.platform) }}
                  <template v-if="shop.platformShopId"> · <span class="mono">{{ shop.platformShopId }}</span></template>
                  · {{ shop.ownerName }} 创建
                </span>
              </div>
              <span v-if="shop.distributed" class="dist-badge">上级下发</span>
            </div>
          </div>
        </div>

        <div class="target-notice distribute-notice">
          接收成员无需复制店铺，即可在「店铺管理」中查看，并在发布 / 下架有权操作的商品时将其选为目标店铺；店铺归属、编辑与删除权仍保留在原创建人。已能直接管理的成员以及已经下发过的组合会被自动跳过。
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
              <span>成员账号只能由上一级创建。请先在「人员管理」为您的下级开通并启用账号，再回来下发店铺。</span>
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
              placeholder="给接收成员的说明，例如：该店铺由你负责日常上架，请核对店铺状态"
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
                  <div class="dist-record">
                    <span class="dist-rec-title">{{ record.shopName }}</span>
                    <span class="dist-arrow">→</span>
                    <span class="dist-rec-user">{{ record.toUserName }}</span>
                  </div>
                  <div class="skip-reason record-note">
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
                  :key="`${skip.shopId}-${skip.recipientId}-${index}`"
                >
                  <div class="skip-shop">
                    {{ shopNameOf(skip.shopId) }} → {{ recipientNameOf(skip.recipientId) }}
                  </div>
                  <div class="skip-reason">{{ skip.reason }}</div>
                </li>
              </ul>
            </div>

            <p class="result-note">
              成功下发的店铺已立即出现在接收成员的「店铺管理」中，并标注「上级下发」。接收人可将其用于发布 / 下架自己有权操作的商品，但不能编辑或删除原店铺。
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
            @click="submitShopDistribute"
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
  </div>
</template>

<style scoped>
.updated-at {
  font-size: 12px;
  color: #94a3b8;
  margin-right: 4px;
}
.shop-cell {
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
}
.shop-logo {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 38px;
  width: 38px;
  height: 38px;
  border-radius: 11px;
}
.shop-logo.douyin {
  color: #e11d48;
  background: #ffe4e6;
}
.shop-logo.wechat {
  color: #059669;
  background: #d1fae5;
}
.shop-logo.kuaishou {
  color: #d97706;
  background: #fef3c7;
}
.shop-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.shop-name {
  display: block;
  font-size: 13.5px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.remark-line {
  display: block;
  max-width: 220px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.shop-id {
  font-size: 12.5px;
  color: #334155;
  background: #f1f5f9;
  padding: 3px 8px;
  border-radius: 7px;
  white-space: nowrap;
}
.owner-name {
  display: block;
  font-size: 13px;
}
.status-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  margin-right: 4px;
  border-radius: 50%;
  vertical-align: 1px;
}
.status-dot.active {
  background: #10b981;
}
.status-dot.disabled {
  background: #94a3b8;
}
.empty-block {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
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
  margin: 0 0 6px;
  font-size: 13px;
  color: #94a3b8;
}
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}
.dialog-note {
  margin: 0;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #64748b;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}

/* ── 微信小店稳定版凭据 ───────────────────────────── */
.platform-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 5px;
}
.wechat-api-state {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  line-height: 1.2;
  color: #94a3b8;
}
.api-dot {
  display: inline-block;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #cbd5e1;
}
.wechat-api-state.on {
  color: #059669;
}
.wechat-api-state.on .api-dot {
  background: #10b981;
}
.wechat-api-state.warn {
  color: #d97706;
}
.wechat-api-state.warn .api-dot {
  background: #f59e0b;
}
.wechat-credential {
  margin: 2px 0 14px;
  padding: 13px 14px;
  background: #f8faff;
  border: 1px solid #dbe3ff;
  border-radius: 12px;
}
.wc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.wc-title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.wc-title > div {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.wc-title strong {
  font-size: 13px;
  color: #1e293b;
}
.wc-title span {
  font-size: 11.5px;
  color: #64748b;
  margin-top: 1px;
}
.wc-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 30px;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  color: #4f46e5;
  background: #e0e7ff;
}
.wc-contract {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
  margin-top: 10px;
  padding: 7px 9px;
  background: #ffffff;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
}
.wc-method {
  flex: 0 0 auto;
  padding: 2px 6px;
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.3px;
  color: #4f46e5;
  background: #eef2ff;
  border-radius: 5px;
}
.wc-endpoint {
  font-family: 'Cascadia Code', Consolas, monospace;
  font-size: 11.5px;
  color: #334155;
  word-break: break-all;
}
.wc-fields {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 14px;
  margin: 7px 0 10px;
  font-size: 11.5px;
  color: #64748b;
}
.wc-fields code,
.wc-saved code,
.wc-refresh code {
  padding: 1px 4px;
  font-family: 'Cascadia Code', Consolas, monospace;
  font-size: 11px;
  color: #4f46e5;
  background: #eef2ff;
  border-radius: 4px;
}
.wechat-credential .form-grid {
  gap: 0 12px;
}
.wechat-credential :deep(.el-form-item) {
  margin-bottom: 12px;
}
.wechat-credential :deep(.el-form-item__label) {
  font-size: 12px;
  margin-bottom: 4px;
}
.wc-refresh {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin-bottom: 9px;
  padding: 7px 9px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 8px;
}
.wc-refresh-toggle {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #92400e;
}
.wc-quota {
  font-size: 11px;
  line-height: 1.5;
  color: #b45309;
}
.wc-saved {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-bottom: 9px;
  font-size: 11.5px;
  line-height: 1.65;
  color: #475569;
}
.wc-check-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 10px;
}
.wc-check-tip {
  font-size: 11px;
  line-height: 1.5;
  color: #94a3b8;
}
.wc-result {
  margin-top: 9px;
  padding: 8px 10px;
  font-size: 12px;
  line-height: 1.65;
  border: 1px solid transparent;
  border-radius: 9px;
  word-break: break-word;
}
.wc-result.success {
  color: #065f46;
  background: #ecfdf5;
  border-color: #a7f3d0;
}
.wc-result.fail {
  color: #991b1b;
  background: #fef2f2;
  border-color: #fecaca;
}
.wc-result-title {
  margin-bottom: 2px;
  font-weight: 700;
}
.wc-result-meta {
  margin-top: 3px;
  font-size: 11px;
  opacity: 0.9;
}
.wc-preview {
  margin: 9px 0 0;
  font-size: 11.5px;
  line-height: 1.7;
  color: #64748b;
}

/* ── 上级下发 ─────────────────────────────────────── */
.shop-title-line {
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
  max-width: 240px;
  margin-top: 1px;
  overflow: hidden;
  font-size: 10.5px;
  line-height: 1.5;
  color: #6366f1;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.row-actions {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  gap: 2px;
}
.row-actions :deep(.el-button + .el-button) {
  margin-left: 4px;
}
.target-wrapper {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.distribute-wrapper {
  gap: 14px;
}
.target-label {
  font-size: 12.5px;
  font-weight: 600;
  color: #334155;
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
.target-notice {
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #475569;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}
.distribute-notice {
  margin: 0;
  background: #f5f3ff;
  border-color: #e4e0ff;
  color: #64748b;
}
.target-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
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
.batch-result,
.distribution-result {
  display: flex;
  flex-direction: column;
  gap: 14px;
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
.dist-record {
  display: flex;
  align-items: center;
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
.record-note {
  color: #64748b;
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
@media (max-width: 640px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
  .recipient-list {
    grid-template-columns: 1fr;
  }
}
</style>

<style>
/* el-dialog is teleported to <body>, so its scroll container needs a global rule. */
.shop-edit-dialog .el-dialog__body {
  max-height: 64vh;
  overflow-y: auto;
  padding-right: 16px;
}
</style>
