<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Lock, Plus, Refresh, Search, User, UserFilled } from '@element-plus/icons-vue'
import { userApi } from '@/api/user'
import { useAuthStore } from '@/stores/auth'
import { useNetworkStore } from '@/stores/network'
import type { CreateUserPayload, UserStatus, UserSummary } from '@/api/types'
import {
  formatDateTime,
  roleLabel,
  roleTone,
  roleText,
} from '@/utils/dict'

interface TierMeta {
  code: string
  label: string
  caption: string
  index: string
}

const tiers: TierMeta[] = [
  { code: 'ADMIN', label: '管理员', caption: '全局 · 全部人员与数据', index: '01' },
  { code: 'SUPERVISOR', label: '主管', caption: '管理各组长及其汇报链', index: '02' },
  { code: 'TEAM_LEAD', label: '组长', caption: '管理组员与小组商品', index: '03' },
  { code: 'MEMBER', label: '组员', caption: '本人数据与上级下发商品', index: '04' },
]

const roleOrder = ['ADMIN', 'SUPERVISOR', 'TEAM_LEAD', 'MEMBER']

const nextRoleMap: Record<string, { code: string; label: string }> = {
  ADMIN: { code: 'SUPERVISOR', label: '主管' },
  SUPERVISOR: { code: 'TEAM_LEAD', label: '组长' },
  TEAM_LEAD: { code: 'MEMBER', label: '组员' },
}

const auth = useAuthStore()
const network = useNetworkStore()
const networkMode = computed(() => network.enabled && network.initialized)

const loading = ref(false)
const items = ref<UserSummary[]>([])
const savedAt = ref<string | null>(null)
const filters = reactive<{ keyword: string; status: UserStatus | '' }>({
  keyword: '',
  status: '',
})

const myRole = computed(() => roleOrder.find((code) => auth.user?.roles.includes(code)) ?? '')
const nextRole = computed(() => nextRoleMap[myRole.value] ?? null)
const canCreateAccount = computed(() => auth.hasPerm('user:create') && nextRole.value !== null)
const createButtonText = computed(() => (nextRole.value ? `新增${nextRole.value.label}` : '新增成员'))

const noneSelected = computed(() => !filters.keyword && !filters.status)

const filteredItems = computed(() => {
  const keyword = filters.keyword.trim().toLowerCase()
  return items.value.filter((item) => {
    if (filters.status && item.status !== filters.status) return false
    if (!keyword) return true
    const haystack = [
      item.displayName,
      item.username,
      item.orgName,
      item.parentName ?? '',
      roleText(item.roles),
    ]
      .join(' ')
      .toLowerCase()
    return haystack.includes(keyword)
  })
})

function resetFilters() {
  filters.keyword = ''
  filters.status = ''
}

async function load() {
  loading.value = true
  try {
    items.value = await userApi.list()
    savedAt.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加载人员列表失败')
  } finally {
    loading.value = false
  }
}

/* ── 新增下级账号 ─────────────────────────────────────── */
const createVisible = ref(false)
const creating = ref(false)
const createForm = reactive({
  username: '',
  displayName: '',
  password: '',
})

function resetCreateForm() {
  createForm.username = ''
  createForm.displayName = ''
  createForm.password = ''
}

function openCreate() {
  if (!canCreateAccount.value || !nextRole.value) return
  resetCreateForm()
  createVisible.value = true
}

function warn(message: string) {
  ElMessage.warning(message)
}

async function submitCreate() {
  if (creating.value || !nextRole.value) return
  const username = createForm.username.trim().toLowerCase()
  const displayName = createForm.displayName.trim()

  if (!username) {
    warn('请输入登录用户名')
    return
  }
  if (!/^[a-z][a-z0-9_.-]{2,31}$/.test(username)) {
    warn('用户名需以字母开头，长度 3-32 位，仅支持字母、数字、下划线、点和短横线')
    return
  }
  if (!displayName) {
    warn('请输入成员姓名')
    return
  }
  if (displayName.length > 60) {
    warn('成员姓名不能超过 60 个字符')
    return
  }
  const password = createForm.password
  if (!password) {
    warn('请设置初始密码')
    return
  }
  if (!/^(?=.*[A-Za-z])(?=.*\d).{8,64}$/.test(password)) {
    warn('初始密码需为 8-64 位，且同时包含字母和数字')
    return
  }

  const payload: CreateUserPayload = { username, displayName, password }
  creating.value = true
  try {
    await userApi.create(payload)
    ElMessage.success(`已创建${nextRole.value.label}账号「${displayName}」，现在可以使用该账号登录`)
    createVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建账号失败')
  } finally {
    creating.value = false
  }
}

/* ── 启用 / 停用 ─────────────────────────────────────── */
const statusLoadingId = ref<number | null>(null)

function countDescendants(rootId: number): number {
  let count = 0
  const queue = [rootId]
  const seen = new Set<number>(queue)
  while (queue.length) {
    const current = queue.shift() as number
    for (const item of items.value) {
      if (item.parentId === current && !seen.has(item.id)) {
        seen.add(item.id)
        count += 1
        queue.push(item.id)
      }
    }
  }
  return count
}

async function toggleStatus(row: UserSummary) {
  if (statusLoadingId.value !== null) return
  const disabling = row.status === 'ACTIVE'
  const nextStatus: UserStatus = disabling ? 'DISABLED' : 'ACTIVE'
  const descendants = disabling ? countDescendants(row.id) : 0
  const lines = disabling
    ? descendants > 0
      ? `停用「${row.displayName}」后，其下辖的 ${descendants} 名成员账号会被一并停用，相关账号将立即无法登录。`
      : `停用「${row.displayName}」后，该账号将立即无法登录。`
    : `重新启用「${row.displayName}」前，请确认其所有上级账号均已启用，否则系统会拒绝启用。`
  try {
    await ElMessageBox.confirm(lines, disabling ? '停用账号' : '启用账号', {
      type: 'warning',
      confirmButtonText: disabling ? '确认停用' : '确认启用',
      cancelButtonText: '取消',
      confirmButtonClass: disabling ? 'el-button--danger' : undefined,
    })
  } catch {
    return
  }
  statusLoadingId.value = row.id
  try {
    await userApi.updateStatus(row.id, nextStatus)
    ElMessage.success(`${row.displayName} 的账号已${disabling ? '停用' : '启用'}`)
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '更新账号状态失败')
  } finally {
    statusLoadingId.value = null
  }
}

function canToggle(row: UserSummary): boolean {
  if (!auth.hasPerm('user:manage')) return false
  if (row.id === auth.user?.id) return false
  if (row.roles.includes('ADMIN')) return false
  return true
}

/* ── 修改 / 删除账号（单机模式） ─────────────────────── */
const editVisible = ref(false)
const editing = ref(false)
const editingUser = ref<UserSummary | null>(null)
const editForm = reactive({
  displayName: '',
  password: '',
  confirmPassword: '',
})
const deletingId = ref<number | null>(null)

function canEditRow(row: UserSummary): boolean {
  if (!auth.hasPerm('user:manage') || networkMode.value) return false
  if (row.id === auth.user?.id) return false
  if (row.roles.includes('ADMIN')) return false
  return true
}

function resetEditForm() {
  editingUser.value = null
  editForm.displayName = ''
  editForm.password = ''
  editForm.confirmPassword = ''
}

function openEditUser(row: UserSummary) {
  if (!canEditRow(row)) return
  editingUser.value = row
  editForm.displayName = row.displayName
  editForm.password = ''
  editForm.confirmPassword = ''
  editVisible.value = true
}

async function submitEditUser() {
  if (editing.value || !editingUser.value) return
  const displayName = editForm.displayName.trim()
  const password = editForm.password
  if (!displayName) {
    warn('请输入成员姓名')
    return
  }
  if (displayName.length > 60) {
    warn('成员姓名不能超过 60 个字符')
    return
  }
  if (password && !/^(?=.*[A-Za-z])(?=.*\d).{8,64}$/.test(password)) {
    warn('新密码需为 8-64 位，且同时包含字母和数字；留空表示不修改')
    return
  }
  if (password && password !== editForm.confirmPassword) {
    warn('两次输入的新密码不一致')
    return
  }
  editing.value = true
  try {
    const updated = await userApi.update(editingUser.value.id, {
      displayName,
      ...(password ? { password } : {}),
    })
    ElMessage.success(
      `已修改「${updated.displayName}」的账号资料${password ? '，新密码已生效' : ''}`,
    )
    editVisible.value = false
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '修改账号失败')
  } finally {
    editing.value = false
  }
}

async function deleteUser(row: UserSummary) {
  if (!canEditRow(row) || deletingId.value !== null) return
  const descendants = countDescendants(row.id)
  const dependency = descendants > 0
    ? `该成员名下仍有 ${descendants} 个下级账号，系统会阻止删除；请先删除下级账号。`
    : '仅当该成员名下没有下级账号、商品、店铺和发布任务时才能删除。'
  try {
    await ElMessageBox.confirm(
      `确定删除账号「${row.displayName}」（${row.username}）吗？删除后该账号将不能登录，且不可恢复。${dependency}`,
      '删除账号',
      {
        type: 'warning',
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger',
      },
    )
  } catch {
    return
  }
  deletingId.value = row.id
  try {
    await userApi.remove(row.id)
    ElMessage.success(`账号「${row.displayName}」已删除`)
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除账号失败')
  } finally {
    deletingId.value = null
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="users-page">
    <div class="page-head">
      <div>
        <h2>人员管理</h2>
        <p>
          账号采用逐级开户模式：管理员单独设立并管理所有人员；主管、组长、组员均不能自行注册，只能由上一级启用并创建。数据可见范围与商品下发同样沿汇报链逐级向下。
        </p>
      </div>
      <div class="page-actions">
        <span v-if="savedAt" class="updated-at">更新于 {{ savedAt }}</span>
        <el-button :icon="Refresh" :loading="loading" @click="load()">刷新</el-button>
        <el-button
          v-if="canCreateAccount"
          type="primary"
          :icon="Plus"
          :disabled="!nextRole"
          @click="openCreate"
        >
          {{ createButtonText }}
        </el-button>
      </div>
    </div>

    <div class="panel">
      <div class="hierarchy-band">
        <div class="hb-intro">
          <span class="hb-kicker">ACCOUNT HIERARCHY</span>
          <h3>逐级开户 · 逐级管理</h3>
          <p>
            您的当前身份是
            <strong>{{ roleLabel(myRole) }}</strong>
            <template v-if="nextRole">
              ，可为直接上级为您的下级创建
              <strong>{{ nextRole.label }}</strong>
              账号。
            </template>
            <template v-else>，当前账号没有新增下级的权限。</template>
          </p>
        </div>
        <div class="tier-chain">
          <template v-for="(tier, index) in tiers" :key="tier.code">
            <div
              class="tier"
              :class="{
                'is-me': myRole === tier.code,
                'is-next': nextRole?.code === tier.code,
              }"
            >
              <div class="tier-top">
                <span class="tier-index">{{ tier.index }}</span>
                <el-tag v-if="myRole === tier.code" size="small" effect="light" round>当前身份</el-tag>
                <el-tag v-else-if="nextRole?.code === tier.code" size="small" type="primary" effect="plain" round>可创建</el-tag>
              </div>
              <strong>{{ tier.label }}</strong>
              <small>{{ tier.caption }}</small>
            </div>
            <span v-if="index < tiers.length - 1" class="chain-arrow">→</span>
          </template>
        </div>
      </div>

      <div class="toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="filters.keyword"
            placeholder="搜索姓名 / 用户名 / 角色 / 所属组织"
            :prefix-icon="Search"
            clearable
            style="width: 300px"
          />
          <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 126px">
            <el-option label="启用" value="ACTIVE" />
            <el-option label="停用" value="DISABLED" />
          </el-select>
          <el-button text :disabled="noneSelected" @click="resetFilters">重置</el-button>
        </div>
        <div class="toolbar-right">
          <span class="scope-tip">
            共 {{ items.length }} 个可见账号
            <template v-if="!noneSelected"> · 筛选出 {{ filteredItems.length }} 个</template>
          </span>
        </div>
      </div>

      <el-table v-loading="loading" :data="filteredItems" row-key="id">
        <el-table-column label="成员" min-width="220">
          <template #default="{ row }">
            <div class="member-cell">
              <span class="member-avatar" :class="row.roles[0]?.toLowerCase()">
                {{ (row.displayName || row.username || '?').slice(0, 1).toUpperCase() }}
              </span>
              <div class="member-main">
                <span class="member-name">
                  {{ row.displayName }}
                  <span v-if="row.id === auth.user?.id" class="self-mark">我</span>
                </span>
                <span class="member-username mono">{{ row.username }}</span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="角色" width="108">
          <template #default="{ row }">
            <el-tag v-if="row.roles[0]" :type="roleTone(row.roles[0])" size="small" effect="light">
              {{ roleText(row.roles) }}
            </el-tag>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="92">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'" size="small" effect="plain">
              <span class="status-dot" :class="row.status.toLowerCase()"></span>
              {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="所属组织" min-width="136">
          <template #default="{ row }">
            <span class="cell-main">{{ row.orgName || '—' }}</span>
            <span class="sub-line">按创建人组织自动归属</span>
          </template>
        </el-table-column>

        <el-table-column label="直接上级" min-width="128">
          <template #default="{ row }">
            <template v-if="row.parentName">
              <span class="cell-main">{{ row.parentName }}</span>
              <span class="sub-line">汇报与下发关系</span>
            </template>
            <span v-else class="top-node">
              <el-icon><UserFilled /></el-icon>
              顶层账号
            </span>
          </template>
        </el-table-column>

        <el-table-column label="创建时间" width="150">
          <template #default="{ row }">
            <span class="cell-time">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>

        <el-table-column v-if="auth.hasPerm('user:manage')" label="操作" width="204" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                v-if="canEditRow(row)"
                link
                type="primary"
                @click="openEditUser(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="canToggle(row)"
                link
                :type="row.status === 'ACTIVE' ? 'danger' : 'success'"
                :loading="statusLoadingId === row.id"
                @click="toggleStatus(row)"
              >
                {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
              </el-button>
              <el-button
                v-if="canEditRow(row)"
                link
                type="danger"
                :loading="deletingId === row.id"
                :disabled="deletingId !== null && deletingId !== row.id"
                @click="deleteUser(row)"
              >
                删除
              </el-button>
              <span v-if="row.id === auth.user?.id" class="muted">当前账号</span>
              <span v-else-if="row.roles.includes('ADMIN')" class="muted">受保护</span>
              <span v-else-if="networkMode" class="muted">网络目录管理</span>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <div class="empty-block">
            <div class="empty-icon"><el-icon :size="26"><UserFilled /></el-icon></div>
            <p>{{ noneSelected ? '暂无可见成员' : '没有符合筛选条件的成员' }}</p>
            <el-button v-if="!noneSelected" type="primary" plain size="small" @click="resetFilters">
              清空筛选
            </el-button>
            <el-button
              v-else-if="canCreateAccount"
              type="primary"
              plain
              size="small"
              :icon="Plus"
              @click="openCreate"
            >
              {{ createButtonText }}
            </el-button>
          </div>
        </template>
      </el-table>

      <div class="list-footnote">
        <el-icon><Lock /></el-icon>
        <span>
          停用账号会立即生效并级联停用其全部下级；重新启用需由上级逐级操作。管理员账号受保护，不能被停用、修改或删除；当前登录账号不能在人员管理中修改或删除自己。删除成员前须先处理其下级、名下商品、店铺与发布任务。
        </span>
      </div>
    </div>

    <el-dialog
      v-model="createVisible"
      :title="`新增${nextRole?.label ?? '成员'}账号`"
      width="min(560px, 94vw)"
      :close-on-click-modal="false"
      :show-close="!creating"
      @closed="resetCreateForm"
    >
      <div class="create-flow">
        <div class="cf-party">
          <span class="cf-label">创建人</span>
          <strong>{{ auth.user?.displayName }}</strong>
          <small>{{ roleLabel(myRole) }} · {{ auth.user?.orgName }}</small>
        </div>
        <span class="cf-arrow">→</span>
        <div class="cf-party target">
          <span class="cf-label">新账号身份</span>
          <strong>{{ nextRole?.label }}</strong>
          <small>直接上级为 {{ auth.user?.displayName }}</small>
        </div>
      </div>

      <el-form label-position="top" @submit.prevent="submitCreate">
        <el-form-item label="登录用户名" required>
          <el-input
            v-model="createForm.username"
            :prefix-icon="User"
            maxlength="32"
            placeholder="字母开头，如 zhangsan / li.si"
            autocomplete="off"
          />
          <span class="field-help">3-32 位，以字母开头，可包含字母、数字、下划线、点和短横线；创建后不可修改。</span>
        </el-form-item>
        <el-form-item label="成员姓名" required>
          <el-input v-model="createForm.displayName" maxlength="60" placeholder="用于列表、归属展示与审批提示" />
        </el-form-item>
        <el-form-item label="初始密码" required>
          <el-input
            v-model="createForm.password"
            type="password"
            show-password
            maxlength="64"
            placeholder="8-64 位，同时包含字母和数字"
            autocomplete="new-password"
          />
          <span class="field-help">密码以 BCrypt 加密保存，请通过线下或内网渠道告知成员本人。</span>
        </el-form-item>
        <p class="dialog-note">
          新账号启用后即可登录，归属组织自动为「{{ auth.user?.orgName }}」。系统没有自助注册入口，下级也只能在自己的下辖范围内继续创建再下一级账号。
        </p>
      </el-form>

      <template #footer>
        <el-button :disabled="creating" @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreate">
          创建并启用账号
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="editVisible"
      title="编辑成员"
      width="min(560px, 94vw)"
      :close-on-click-modal="false"
      :show-close="!editing"
      @closed="resetEditForm"
    >
      <div class="create-flow">
        <div class="cf-party">
          <span class="cf-label">登录用户名（不可修改）</span>
          <strong>{{ editingUser?.username }}</strong>
          <small>{{ editingUser?.roles[0] ? roleLabel(editingUser.roles[0]) : '' }} · {{ editingUser?.orgName }}</small>
        </div>
        <span class="cf-arrow">→</span>
        <div class="cf-party target">
          <span class="cf-label">当前上级</span>
          <strong>{{ editingUser?.parentName || '—' }}</strong>
          <small>角色与归属组织不可在此修改</small>
        </div>
      </div>

      <el-form label-position="top" @submit.prevent="submitEditUser">
        <el-form-item label="成员姓名" required>
          <el-input v-model="editForm.displayName" maxlength="60" placeholder="用于列表、归属展示与审批提示" />
        </el-form-item>
        <el-form-item label="新密码（可选）">
          <el-input
            v-model="editForm.password"
            type="password"
            show-password
            maxlength="64"
            placeholder="留空表示不修改；填写需 8-64 位且包含字母和数字"
            autocomplete="new-password"
          />
        </el-form-item>
        <el-form-item v-if="editForm.password" label="确认新密码" required>
          <el-input
            v-model="editForm.confirmPassword"
            type="password"
            show-password
            maxlength="64"
            placeholder="请再次输入新密码"
            autocomplete="new-password"
          />
        </el-form-item>
        <p class="dialog-note">
          登录用户名、角色和直属上级不会在这里改变。重置密码后，该成员下次登录需使用新密码；已签发的登录令牌在过期前仍可能有效。成员如需改回旧密码，可由上级再次编辑重置。
        </p>
      </el-form>

      <template #footer>
        <el-button :disabled="editing" @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editing" @click="submitEditUser">
          保存修改
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.row-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px 4px;
}
.row-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.row-actions :deep(.el-button.is-link) {
  padding: 4px 5px;
  height: auto;
  font-size: 12.5px;
}
.updated-at {
  margin-right: 4px;
  font-size: 12px;
  color: #94a3b8;
}
.users-page .page-head p {
  line-height: 1.7;
}
.scope-tip {
  font-size: 12px;
  color: #94a3b8;
}

.hierarchy-band {
  display: grid;
  grid-template-columns: 268px 1fr;
  gap: 22px;
  align-items: center;
  margin-bottom: 18px;
  padding: 18px 20px;
  border: 1px solid #e5e9fb;
  border-radius: 16px;
  background:
    radial-gradient(360px 170px at 0% 0%, rgba(129, 140, 248, 0.16), transparent 70%),
    linear-gradient(125deg, #f8faff 0%, #f3f5ff 55%, #f8fafc 100%);
}
.hb-kicker {
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.14em;
  color: #6366f1;
}
.hb-intro h3 {
  margin: 5px 0 6px;
  font-size: 17px;
  font-weight: 700;
  color: #1e1b4b;
  letter-spacing: 0.01em;
}
.hb-intro p {
  margin: 0;
  font-size: 12px;
  line-height: 1.75;
  color: #64748b;
}
.hb-intro strong {
  color: #4338ca;
  font-weight: 650;
}
.tier-chain {
  display: flex;
  align-items: stretch;
  gap: 6px;
  min-width: 0;
}
.tier {
  position: relative;
  flex: 1 1 0;
  min-width: 0;
  padding: 10px 11px 11px;
  border-radius: 12px;
  border: 1px solid #e2e8f0;
  background: rgba(255, 255, 255, 0.86);
  transition: border-color 0.15s, box-shadow 0.15s;
}
.tier.is-me {
  border-color: #818cf8;
  background: #ffffff;
  box-shadow: 0 8px 18px -12px rgba(79, 70, 229, 0.55);
}
.tier.is-next:not(.is-me) {
  border-style: dashed;
  border-color: #a5b4fc;
}
.tier-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  min-height: 22px;
  margin-bottom: 6px;
}
.tier-top :deep(.el-tag) {
  height: 20px;
  padding: 0 7px;
  font-size: 10.5px;
}
.tier-index {
  font-size: 10.5px;
  font-weight: 700;
  color: #94a3b8;
  letter-spacing: 0.06em;
  font-variant-numeric: tabular-nums;
}
.tier strong {
  display: block;
  margin-bottom: 2px;
  font-size: 13.5px;
  font-weight: 650;
  color: #1e293b;
  line-height: 1.5;
}
.tier small {
  display: block;
  font-size: 11px;
  line-height: 1.55;
  color: #94a3b8;
}
.chain-arrow {
  display: flex;
  align-items: center;
  flex: 0 0 auto;
  font-size: 14px;
  font-weight: 600;
  color: #a5b4fc;
}

.member-cell {
  display: flex;
  align-items: center;
  gap: 11px;
  min-width: 0;
}
.member-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 38px;
  width: 38px;
  height: 38px;
  border-radius: 11px;
  font-size: 14px;
  font-weight: 700;
  color: #4f46e5;
  background: #eef2ff;
}
.member-avatar.supervisor {
  color: #0369a1;
  background: #e0f2fe;
}
.member-avatar.team_lead {
  color: #b45309;
  background: #fef3c7;
}
.member-avatar.member {
  color: #047857;
  background: #d1fae5;
}
.member-avatar.admin {
  color: #b91c1c;
  background: #fee2e2;
}
.member-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.member-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13.5px;
  font-weight: 600;
  color: #1e293b;
  line-height: 1.5;
  white-space: nowrap;
}
.self-mark {
  padding: 0 5px;
  font-size: 10px;
  font-weight: 600;
  line-height: 16px;
  color: #4f46e5;
  background: #eef2ff;
  border-radius: 5px;
}
.member-username {
  font-size: 11.5px;
  color: #94a3b8;
  letter-spacing: -0.01em;
}
.cell-main {
  display: block;
  font-size: 13px;
  color: #334155;
  line-height: 1.5;
}
.cell-time {
  font-size: 12px;
  color: #64748b;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.top-node {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  color: #64748b;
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
.list-footnote {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  margin-top: 12px;
  padding: 10px 12px;
  font-size: 11.5px;
  line-height: 1.7;
  color: #64748b;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}
.list-footnote .el-icon {
  flex: 0 0 auto;
  margin-top: 3px;
  color: #818cf8;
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

.create-flow {
  display: flex;
  align-items: stretch;
  gap: 10px;
  margin-bottom: 16px;
}
.cf-party {
  display: flex;
  flex: 1 1 0;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  padding: 11px 13px;
  border: 1px solid #e8edfb;
  border-radius: 12px;
  background: #f8faff;
}
.cf-party.target {
  border-color: #c7d2fe;
  background: #f5f3ff;
}
.cf-label {
  font-size: 11px;
  color: #94a3b8;
}
.cf-party strong {
  font-size: 13.5px;
  font-weight: 650;
  color: #1e293b;
  line-height: 1.6;
}
.cf-party small {
  font-size: 11.5px;
  color: #64748b;
  line-height: 1.6;
}
.cf-arrow {
  display: flex;
  align-items: center;
  flex: 0 0 auto;
  font-size: 16px;
  font-weight: 600;
  color: #a5b4fc;
}
.field-help {
  display: block;
  margin-top: 4px;
  font-size: 11.5px;
  line-height: 1.6;
  color: #94a3b8;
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

@media (max-width: 1120px) {
  .hierarchy-band {
    grid-template-columns: 1fr;
    gap: 14px;
  }
}
@media (max-width: 760px) {
  .tier-chain {
    flex-wrap: wrap;
  }
  .tier {
    flex: 1 1 42%;
  }
  .chain-arrow {
    display: none;
  }
  .create-flow {
    flex-direction: column;
  }
  .cf-arrow {
    justify-content: center;
    transform: rotate(90deg);
  }
}
</style>
