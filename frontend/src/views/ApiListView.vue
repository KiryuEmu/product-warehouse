<script setup lang="ts">
import { computed, ref } from 'vue'
import type { Component } from 'vue'
import {
  Connection,
  Document,
  Goods,
  List,
  Monitor,
  Odometer,
  Picture,
  Promotion,
  Search,
  Shop,
  User,
} from '@element-plus/icons-vue'
import { apiEntries, apiGroups } from '@/data/apiList'
import type { ApiEntry } from '@/data/apiList'

interface GroupMeta {
  icon: Component
  desc: string
  tone: string
}

const groupMeta: Record<string, GroupMeta> = {
  认证: {
    icon: Document,
    desc: '登录换取 JWT 与当前用户的身份、角色、权限码和数据范围',
    tone: 'indigo',
  },
  '组织与用户': {
    icon: User,
    desc: '组织结构树与用户摘要，用于数据权限判定和表单选择',
    tone: 'sky',
  },
  平台适配器: {
    icon: Connection,
    desc: '已注册的平台适配器及其运行模式（未配置微信稳定版凭据时默认 MOCK 模式）',
    tone: 'violet',
  },
  '工作概览': {
    icon: Odometer,
    desc: '按当前账号的数据范围聚合的工作台统计指标',
    tone: 'amber',
  },
 商品仓库: {
    icon: Goods,
    desc: '统一商品档案与 SKU 的创建、编辑、查询、删除与分页',
    tone: 'emerald',
  },
  '素材与媒体': {
    icon: Picture,
    desc: '商品图片 / 视频上传与读取、AI 演示生成、热门商品候选采集',
    tone: 'sky',
  },
  商品下发: {
    icon: Promotion,
    desc: '上级将仓库商品下发给下辖成员，接收人获得查看与发布 / 下架能力',
    tone: 'amber',
  },
  店铺管理: {
    icon: Shop,
    desc: '已授权的目标店铺档案维护；平台凭证字段为预留扩展',
    tone: 'rose',
  },
  发布任务: {
    icon: List,
    desc: '一键上架 / 下架到多个店铺，查询异步任务并重试失败任务',
    tone: 'cyan',
  },
  局域网协作: {
    icon: Connection,
    desc: 'PW-LAN 认证助手、设备信任、网络账号登录与隔离收件箱商品投递',
    tone: 'sky',
  },
  系统端点: {
    icon: Monitor,
    desc: '健康检查、OpenAPI 描述与 Swagger UI 在线调试入口',
    tone: 'slate',
  },
}

const fallbackMeta: GroupMeta = { icon: Document, desc: '', tone: 'slate' }

const keyword = ref('')
const activeGroup = ref('')

const publicCount = computed(() => apiEntries.filter((entry) => entry.public).length)
const protectedCount = computed(() => apiEntries.length - publicCount.value)

const stats = computed(() => [
  {
    label: '端点总数',
    value: apiEntries.length,
    sub: '已登记的 REST 接口（不含内部 SPI 方法）',
    tone: 'indigo',
  },
  {
    label: '需鉴权端点',
    value: protectedCount.value,
    sub: 'JWT 身份认证 + RBAC 权限码 + 数据范围校验',
    tone: 'violet',
  },
  {
    label: '公开端点',
    value: publicCount.value,
    sub: '登录、健康检查与 OpenAPI / Swagger 文档',
    tone: 'emerald',
  },
])

const normalizedKeyword = computed(() => keyword.value.trim().toLowerCase())

const filteredEntries = computed(() => {
  const kw = normalizedKeyword.value
  return apiEntries.filter((entry) => {
    if (activeGroup.value && entry.group !== activeGroup.value) return false
    if (!kw) return true
    const haystack = [
      entry.group,
      entry.method,
      entry.path,
      entry.title,
      entry.description,
      entry.permission,
      entry.params ?? '',
      entry.requestBody ?? '',
      entry.response ?? '',
    ]
      .join(' ')
      .toLowerCase()
    return haystack.includes(kw)
  })
})

const visibleGroups = computed(() =>
  apiGroups.filter((group) => filteredEntries.value.some((entry) => entry.group === group)),
)

const hasFilter = computed(() => Boolean(normalizedKeyword.value || activeGroup.value))

function entriesOf(group: string): ApiEntry[] {
  return filteredEntries.value.filter((entry) => entry.group === group)
}

function countOf(group: string): number {
  return apiEntries.filter((entry) => entry.group === group).length
}

function metaOf(group: string): GroupMeta {
  return groupMeta[group] ?? fallbackMeta
}

function methodClass(method: string): string {
  return `method-${method.toLowerCase()}`
}

function permissionText(entry: ApiEntry): string {
  if (entry.permission === '公开' || entry.public) return '公开访问'
  if (entry.permission === '已登录') return '已登录即可'
  return entry.permission
}

function permissionTone(entry: ApiEntry): 'success' | 'info' | 'primary' {
  if (entry.public || entry.permission === '公开') return 'success'
  if (entry.permission === '已登录') return 'info'
  return 'primary'
}

function rowKey(row: ApiEntry): string {
  return `${row.method} ${row.path}`
}

function resetFilters() {
  keyword.value = ''
  activeGroup.value = ''
}
</script>

<template>
  <div class="api-page">
    <div class="page-head">
      <div>
        <h2>接口一览</h2>
        <p>
          后端对外 REST API 清单：共 <strong>{{ apiEntries.length }}</strong> 个端点，覆盖
          <strong>{{ apiGroups.length }}</strong> 个模块，其中 <strong>{{ publicCount }}</strong> 个为公开端点。本页与
          <code>docs/API_LIST.md</code>、后端 Controller 保持同步。
        </p>
      </div>
    </div>

    <div class="api-overview">
      <div v-for="stat in stats" :key="stat.label" class="overview-card" :class="`tone-${stat.tone}`">
        <span class="ov-bar"></span>
        <div class="ov-body">
          <div class="ov-label">{{ stat.label }}</div>
          <div class="ov-value">{{ stat.value }}</div>
          <div class="ov-sub">{{ stat.sub }}</div>
        </div>
      </div>
    </div>

    <div class="panel filter-panel">
      <div class="filter-row">
        <el-input
          v-model="keyword"
          class="api-search"
          placeholder="搜索路径、名称、说明或权限码，例如 /api/tasks 或 product:write"
          clearable
          size="large"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
        <div class="filter-summary">
          <template v-if="hasFilter">
            <span>筛选出 <strong>{{ filteredEntries.length }}</strong> / {{ apiEntries.length }} 个端点</span>
            <el-button text type="primary" @click="resetFilters">清空筛选</el-button>
          </template>
          <span v-else class="tip">点击任意表格行前的箭头可展开请求参数、请求体与响应说明</span>
        </div>
      </div>
      <div class="group-chips">
        <button type="button" class="chip" :class="{ active: activeGroup === '' }" @click="activeGroup = ''">
          全部模块 <span>{{ apiEntries.length }}</span>
        </button>
        <button
          v-for="group in apiGroups"
          :key="group"
          type="button"
          class="chip"
          :class="{ active: activeGroup === group }"
          @click="activeGroup = group"
        >
          {{ group }} <span>{{ countOf(group) }}</span>
        </button>
      </div>
    </div>

    <div v-if="visibleGroups.length === 0" class="panel empty-api">
      <div class="empty-icon"><el-icon :size="26"><Search /></el-icon></div>
      <p>没有匹配「{{ keyword }}」的接口</p>
      <span>试试搜索接口路径（如 /api/products）、业务名称（如 发布）或权限码（如 task:retry）。</span>
      <el-button type="primary" plain @click="resetFilters">清空筛选，查看全部接口</el-button>
    </div>

    <template v-else>
      <section
        v-for="group in visibleGroups"
        :key="group"
        class="panel group-panel"
        :class="`tone-${metaOf(group).tone}`"
      >
        <div class="group-head">
          <div class="group-icon">
            <el-icon :size="21"><component :is="metaOf(group).icon" /></el-icon>
          </div>
          <div class="group-title-wrap">
            <div class="group-title-line">
              <h3>{{ group }}</h3>
              <span class="count-pill">
                {{ hasFilter ? `${entriesOf(group).length} / ${countOf(group)}` : countOf(group) }} 个接口
              </span>
            </div>
            <p>{{ metaOf(group).desc }}</p>
          </div>
        </div>

        <el-table :data="entriesOf(group)" :row-key="rowKey" class="api-table">
          <el-table-column type="expand" width="42">
            <template #default="{ row }">
              <div class="expand-panel">
                <div v-if="row.params" class="expand-item">
                  <span class="expand-label">请求参数</span>
                  <code>{{ row.params }}</code>
                </div>
                <div v-if="row.requestBody" class="expand-item">
                  <span class="expand-label">请求体示例</span>
                  <code>{{ row.requestBody }}</code>
                </div>
                <div class="expand-item">
                  <span class="expand-label">响应数据</span>
                  <code>{{ row.response || '—' }}</code>
                </div>
                <div class="expand-item">
                  <span class="expand-label">认证 / 权限要求</span>
                  <code>{{ row.permission === '公开' ? '无需登录（公开端点）' : row.permission === '已登录' ? '需要有效 JWT，任意已登录账号均可访问' : `需要有效 JWT，且具备权限码 ${row.permission}` }}</code>
                </div>
              </div>
            </template>
          </el-table-column>

          <el-table-column label="方法" width="88">
            <template #default="{ row }">
              <span class="method-badge" :class="methodClass(row.method)">{{ row.method }}</span>
            </template>
          </el-table-column>

          <el-table-column label="接口路径" min-width="280">
            <template #default="{ row }">
              <code class="api-path">{{ row.path }}</code>
            </template>
          </el-table-column>

          <el-table-column label="名称与说明" min-width="360">
            <template #default="{ row }">
              <div class="api-name">{{ row.title }}</div>
              <div class="api-desc">{{ row.description }}</div>
            </template>
          </el-table-column>

          <el-table-column label="所需权限" width="184">
            <template #default="{ row }">
              <el-tag :type="permissionTone(row)" size="small" :effect="row.public ? 'light' : 'plain'">
                <span class="perm-text mono">{{ permissionText(row) }}</span>
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </template>

    <div class="api-footnote">
      <p>
        <strong>统一响应结构：</strong>
        <code>{ "code": 0, "message": "success", "data": { }, "timestamp": "2026-12-21T12:00:00Z" }</code>；分页响应的
        <code>data</code> 为 <code>{ items, page, size, totalElements, totalPages }</code>（<code>page</code> 从 0 开始）。
      </p>
      <p>
        <strong>错误约定：</strong>HTTP 状态码同时作为业务 <code>code</code>。400 参数校验失败、401 未登录或令牌失效、403 无权限、404
        资源不存在或不在当前账号数据范围内、409 业务冲突、429 超出单店铺每日发布任务配额、500 服务器内部错误。
      </p>
      <p>
        <strong>鉴权方式：</strong>登录接口返回 <code>accessToken</code> 后，在受保护请求中携带
        <code>Authorization: Bearer &lt;accessToken&gt;</code>。令牌默认 8 小时有效，权限与角色每次请求从数据库实时加载。
      </p>
    </div>
  </div>
</template>

<style scoped>
.api-page .page-head p {
  line-height: 1.7;
}
.api-page .page-head p strong {
  color: #334155;
}
.api-page .page-head p code {
  padding: 1px 6px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11.5px;
  color: #4338ca;
  background: #eef2ff;
  border-radius: 5px;
}

.api-overview {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}
.overview-card {
  position: relative;
  display: flex;
  align-items: stretch;
  gap: 14px;
  padding: 18px 20px;
  background: #fff;
  border: 1px solid #eef1f6;
  border-radius: 16px;
  box-shadow: 0 8px 24px -20px rgba(15, 23, 42, 0.25);
}
.ov-bar {
  width: 4px;
  border-radius: 99px;
  background: #6366f1;
  flex-shrink: 0;
}
.tone-violet .ov-bar {
  background: #8b5cf6;
}
.tone-emerald .ov-bar {
  background: #10b981;
}
.ov-label {
  font-size: 12px;
  color: #64748b;
  letter-spacing: 0.02em;
}
.ov-value {
  margin: 2px 0 1px;
  font-size: 28px;
  font-weight: 700;
  line-height: 1.25;
  color: #0f172a;
  font-variant-numeric: tabular-nums;
}
.ov-sub {
  font-size: 11.5px;
  color: #94a3b8;
  line-height: 1.5;
}

.filter-panel {
  padding: 16px 18px;
  margin-bottom: 16px;
  border-radius: 16px;
}
.filter-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
}
.api-search {
  max-width: 540px;
  flex: 1;
  min-width: 240px;
}
.filter-summary {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: #64748b;
}
.filter-summary strong {
  color: #4338ca;
}
.filter-summary .tip {
  color: #94a3b8;
}
.group-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 13px;
}
.chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px;
  font-family: inherit;
  font-size: 12.5px;
  line-height: 1.5;
  color: #475569;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 999px;
  cursor: pointer;
  transition:
    background-color 0.15s,
    border-color 0.15s,
    color 0.15s,
    box-shadow 0.15s;
}
.chip span {
  font-size: 11px;
  opacity: 0.7;
}
.chip:hover {
  border-color: #c7d2fe;
  color: #4338ca;
  background: #f5f3ff;
}
.chip.active {
  border-color: #4f46e5;
  color: #fff;
  background: #4f46e5;
  box-shadow: 0 6px 14px -6px rgba(79, 70, 229, 0.55);
}

.group-panel {
  padding: 0;
  margin-bottom: 16px;
  overflow: hidden;
  border-radius: 16px;
}
.group-head {
  display: flex;
  align-items: center;
  gap: 13px;
  padding: 16px 20px;
  border-bottom: 1px solid #f1f5f9;
}
.group-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  border-radius: 12px;
  color: #4f46e5;
  background: #eef2ff;
}
.tone-sky .group-icon {
  color: #0284c7;
  background: #e0f2fe;
}
.tone-violet .group-icon {
  color: #7c3aed;
  background: #f3e8ff;
}
.tone-amber .group-icon {
  color: #d97706;
  background: #fef3c7;
}
.tone-emerald .group-icon {
  color: #059669;
  background: #d1fae5;
}
.tone-rose .group-icon {
  color: #e11d48;
  background: #ffe4e6;
}
.tone-cyan .group-icon {
  color: #0891b2;
  background: #cffafe;
}
.tone-slate .group-icon {
  color: #475569;
  background: #e2e8f0;
}
.group-title-wrap {
  min-width: 0;
}
.group-title-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.group-title-line h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  color: #0f172a;
}
.count-pill {
  padding: 2px 9px;
  font-size: 11px;
  font-weight: 500;
  color: #64748b;
  background: #f1f5f9;
  border-radius: 999px;
}
.group-title-wrap p {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: #94a3b8;
}
.api-table {
  width: 100%;
}
.api-path {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12.5px;
  color: #1e293b;
  letter-spacing: -0.01em;
  word-break: break-all;
}
.method-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 52px;
  padding: 3px 8px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.02em;
  border-radius: 6px;
  border: 1px solid transparent;
}
.method-get {
  color: #047857;
  background: #ecfdf5;
  border-color: #a7f3d0;
}
.method-post {
  color: #4338ca;
  background: #eef2ff;
  border-color: #c7d2fe;
}
.method-put {
  color: #b45309;
  background: #fffbeb;
  border-color: #fde68a;
}
.method-delete {
  color: #be123c;
  background: #fff1f2;
  border-color: #fecdd3;
}
.api-name {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
  line-height: 1.6;
}
.api-desc {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.65;
  color: #64748b;
}
.perm-text {
  font-size: 11px;
  letter-spacing: 0;
}
.expand-panel {
  display: grid;
  gap: 11px;
  padding: 4px 16px 8px 52px;
}
.expand-label {
  display: block;
  margin-bottom: 4px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: #94a3b8;
}
.expand-item code {
  display: block;
  padding: 8px 11px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.7;
  color: #475569;
  white-space: pre-wrap;
  word-break: break-word;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 9px;
}

.empty-api {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 46px 20px;
  text-align: center;
}
.empty-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 58px;
  height: 58px;
  margin-bottom: 6px;
  color: #818cf8;
  background: #eef2ff;
  border-radius: 16px;
}
.empty-api p {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #334155;
}
.empty-api span {
  max-width: 460px;
  margin-bottom: 10px;
  font-size: 12.5px;
  line-height: 1.7;
  color: #94a3b8;
}

.api-footnote {
  margin-top: 4px;
  padding: 16px 20px;
  background: #fff;
  border: 1px solid #eef2f7;
  border-radius: 16px;
}
.api-footnote p {
  margin: 0;
  font-size: 12.5px;
  line-height: 2;
  color: #64748b;
}
.api-footnote p + p {
  margin-top: 4px;
}
.api-footnote strong {
  color: #334155;
  font-weight: 600;
}
.api-footnote code {
  padding: 2px 6px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11.5px;
  color: #4338ca;
  background: #f5f5ff;
  border: 1px solid #eef2ff;
  border-radius: 6px;
  word-break: break-word;
}

@media (max-width: 1100px) {
  .api-overview {
    grid-template-columns: 1fr;
  }
}
</style>
