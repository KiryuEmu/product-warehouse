<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { Component } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowRight,
  CircleCheck,
  CircleClose,
  Goods,
  Loading,
  Plus,
  Refresh,
  Shop,
} from '@element-plus/icons-vue'
import { dashboardApi } from '@/api/dashboard'
import { taskApi } from '@/api/task'
import { metaApi } from '@/api/meta'
import { useAuthStore } from '@/stores/auth'
import type { DashboardOverview, PlatformInfo, Task } from '@/api/types'
import {
  formatDateTime,
  platformLabel,
  roleLabel,
  roleText,
  scopeLabel,
  taskStatusLabel,
  taskStatusTone,
  taskTypeLabel,
  taskTypeTone,
} from '@/utils/dict'

interface StatCard {
  key: string
  label: string
  value: number | string
  hint: string
  icon: Component
  tone: 'indigo' | 'cyan' | 'amber' | 'green' | 'rose'
  to: string
}

const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const overview = ref<DashboardOverview | null>(null)
const recentTasks = ref<Task[]>([])
const platforms = ref<PlatformInfo[]>([])

const user = computed(() => auth.user)

const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '上午好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const todayText = computed(() => {
  const now = new Date()
  const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  return `${now.getMonth() + 1} 月 ${now.getDate()} 日 · ${weekdays[now.getDay()]}`
})

const rolesText = computed(() => roleText(user.value?.roles))
const scopes = computed(() => user.value?.dataScopes ?? [])
const scopeText = computed(() => {
  if (scopes.value.length === 0) return '未分配'
  return scopes.value.map((scope) => scopeLabel(scope)).join('、')
})

const stats = computed<StatCard[]>(() => {
  const data = overview.value
  return [
    {
      key: 'products',
      label: '商品总数',
      value: data?.productCount ?? '—',
      hint: '当前数据范围内的商品资料',
      icon: Goods,
      tone: 'indigo',
      to: '/products',
    },
    {
      key: 'shops',
      label: '店铺总数',
      value: data?.shopCount ?? '—',
      hint: '已接入的平台店铺',
      icon: Shop,
      tone: 'cyan',
      to: '/shops',
    },
    {
      key: 'active',
      label: '进行中任务',
      value: data ? data.pendingTaskCount + data.runningTaskCount : '—',
      hint: `排队 ${data?.pendingTaskCount ?? 0} · 执行中 ${data?.runningTaskCount ?? 0}`,
      icon: Loading,
      tone: 'amber',
      to: '/tasks',
    },
    {
      key: 'success',
      label: '成功任务',
      value: data?.successTaskCount ?? '—',
      hint: '已完成的上架 / 下架操作',
      icon: CircleCheck,
      tone: 'green',
      to: '/tasks',
    },
    {
      key: 'failed',
      label: '失败任务',
      value: data?.failedTaskCount ?? '—',
      hint: '可由有权限的成员查看并重试',
      icon: CircleClose,
      tone: 'rose',
      to: '/tasks',
    },
  ]
})

async function load(showError = true) {
  if (loading.value) return
  loading.value = true
  try {
    const [data, taskPage] = await Promise.all([
      dashboardApi.overview(),
      taskApi.list({ page: 0, size: 6 }),
    ])
    overview.value = data
    recentTasks.value = taskPage.items
  } catch (error) {
    if (showError) ElMessage.error(error instanceof Error ? error.message : '加载概览失败')
  } finally {
    loading.value = false
  }
}

async function loadPlatforms() {
  try {
    platforms.value = await metaApi.platforms()
  } catch {
    platforms.value = []
  }
}

function goCreate() {
  void router.push({ path: '/products', query: { create: '1' } })
}

onMounted(() => {
  void load()
  void loadPlatforms()
})
</script>

<template>
  <div class="dashboard">
    <section class="hero-banner">
      <div class="hero-copy">
        <div class="hero-eyebrow">
          <span class="eyebrow-dot"></span>
          {{ greeting }}，{{ user?.displayName || '朋友' }}
          <span class="eyebrow-sep">·</span>
          {{ todayText }}
        </div>
        <h2>让每一份商品资料，<br class="br-wide" />都去往正确的店铺。</h2>
        <p class="hero-desc">
          你当前以「{{ rolesText }}」身份登录{{ user?.orgName ? `，所属组织为${user.orgName}` : '' }}，数据范围为「{{ scopeText }}」。
          在这里可以查看商品、店铺与任务的整体情况。
        </p>
        <div class="hero-actions">
          <button v-if="auth.hasPerm('product:write')" type="button" class="hero-btn primary" @click="goCreate">
            <el-icon><Plus /></el-icon>新建商品
          </button>
          <button type="button" class="hero-btn ghost" @click="router.push('/tasks')">
            查看任务中心<el-icon><ArrowRight /></el-icon>
          </button>
          <button
            v-if="auth.hasRole('ADMIN')"
            type="button"
            class="hero-btn ghost"
            @click="router.push('/api-list')"
          >
            接口一览<el-icon><ArrowRight /></el-icon>
          </button>
        </div>
      </div>

      <button type="button" class="hero-refresh" :disabled="loading" @click="load()">
        <el-icon :class="{ spin: loading }"><Refresh /></el-icon>
        {{ loading ? '刷新中' : '刷新数据' }}
      </button>

      <div class="hero-art" aria-hidden="true">
        <div class="art-orbit orbit-one"></div>
        <div class="art-orbit orbit-two"></div>
        <div class="art-card art-source">
          <span class="art-icon"><el-icon :size="20"><Goods /></el-icon></span>
          <div class="art-lines"><i class="w-70"></i><i class="w-45"></i></div>
          <span class="art-badge">商品资料</span>
        </div>
        <div class="art-link"><span></span><span></span><span></span></div>
        <div class="art-card art-target target-a">
          <span class="art-dot dot-pink"></span><span>抖音小店</span>
        </div>
        <div class="art-card art-target target-b">
          <span class="art-dot dot-green"></span><span>微信小店</span>
        </div>
        <div class="art-card art-target target-c">
          <span class="art-dot dot-amber"></span><span>快手小店</span>
        </div>
      </div>
    </section>

    <section class="stat-grid">
      <button
        v-for="item in stats"
        :key="item.key"
        type="button"
        class="stat-card"
        :class="item.tone"
        @click="router.push(item.to)"
      >
        <div class="stat-top">
          <span class="stat-label">{{ item.label }}</span>
          <span class="stat-icon"><el-icon :size="20"><component :is="item.icon" /></el-icon></span>
        </div>
        <div class="stat-value">{{ item.value }}</div>
        <div class="stat-hint">
          <span>{{ item.hint }}</span>
          <el-icon class="stat-go"><ArrowRight /></el-icon>
        </div>
      </button>
    </section>

    <div class="dash-grid">
      <section class="panel recent-panel">
        <div class="panel-head-row">
          <div>
            <h3>最近任务</h3>
            <p>最新 6 条发布 / 下架任务，按创建时间倒序</p>
          </div>
          <el-button link type="primary" @click="router.push('/tasks')">
            查看全部<el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
        <el-table v-loading="loading" :data="recentTasks" class="recent-table">
          <el-table-column label="任务" min-width="190">
            <template #default="{ row }">
              <div class="task-cell">
                <el-tag :type="taskTypeTone(row.type)" size="small" effect="light">
                  {{ taskTypeLabel(row.type) }}
                </el-tag>
                <span class="task-no mono">{{ row.taskNo }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="商品 / 目标店铺" min-width="200">
            <template #default="{ row }">
              <span class="strong">{{ row.productTitle || '—' }}</span>
              <span class="sub-line">{{ row.shopName }} · {{ platformLabel(row.platform) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="96">
            <template #default="{ row }">
              <el-tag :type="taskStatusTone(row.status)" size="small">
                {{ taskStatusLabel(row.status) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="创建时间" width="164">
            <template #default="{ row }">
              <span class="time-text">{{ formatDateTime(row.createdAt) }}</span>
            </template>
          </el-table-column>
          <template #empty>
            <div class="empty-note">
              还没有任务。到「商品仓库」选择商品并点击「发布」，任务会出现在这里。
            </div>
          </template>
        </el-table>
      </section>

      <div class="side-stack">
        <section class="panel account-panel">
          <div class="panel-head-row compact">
            <h3>当前账号与权限</h3>
            <el-tag size="small" type="primary" effect="light">{{ rolesText }}</el-tag>
          </div>
          <dl class="account-facts">
            <div>
              <dt>用户名</dt>
              <dd class="mono">{{ user?.username }}</dd>
            </div>
            <div>
              <dt>所属组织</dt>
              <dd>{{ user?.orgName }}</dd>
            </div>
            <div>
              <dt>数据范围</dt>
              <dd>
                <el-tag v-for="scope in scopes" :key="scope" size="small" type="warning" effect="light">
                  {{ scopeLabel(scope) }}
                </el-tag>
              </dd>
            </div>
            <div>
              <dt>角色</dt>
              <dd>
                <el-tag v-for="role in user?.roles ?? []" :key="role" size="small" type="primary" effect="plain">
                  {{ roleLabel(role) }}
                </el-tag>
              </dd>
            </div>
          </dl>
          <div class="perm-block">
            <span class="perm-label">已授予权限码</span>
            <div class="perm-tags">
              <el-tag v-for="code in user?.permissions ?? []" :key="code" size="small" type="info" effect="plain" class="perm-tag">
                {{ code }}
              </el-tag>
            </div>
          </div>
        </section>

        <section class="panel platform-panel">
          <div class="panel-head-row compact">
            <h3>平台适配器</h3>
            <span class="mini-note">SPI 注册表</span>
          </div>
          <div v-if="platforms.length" class="platform-list">
            <div v-for="item in platforms" :key="item.code" class="platform-row">
              <div class="platform-main">
                <span class="platform-dot" :class="item.code.toLowerCase()"></span>
                <div>
                  <strong>{{ item.label }}</strong>
                  <small class="mono">{{ item.code }}</small>
                </div>
              </div>
              <el-tag v-if="item.code === 'WECHAT'" size="small" type="success" effect="light">官方凭据店铺同步</el-tag>
              <el-tag v-else-if="item.mockEnabled" size="small" type="warning" effect="light">MOCK</el-tag>
              <el-tag v-else size="small" type="success" effect="light">已接入</el-tag>
            </div>
          </div>
          <p v-else class="platform-empty">暂无平台适配器信息</p>
          <p class="platform-foot">
            微信小店：已保存稳定版凭据且处于启用状态的店铺使用官方商品 API，未配置凭据时为 MOCK；抖音、快手仍为 MOCK。其他平台官方 API 待接入，接入时无需修改业务层。
          </p>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.dashboard {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

/* ── Hero ─────────────────────────────────────────── */
.hero-banner {
  position: relative;
  display: flex;
  justify-content: space-between;
  gap: 24px;
  padding: 28px 32px;
  min-height: 244px;
  border-radius: 22px;
  color: #fff;
  overflow: hidden;
  isolation: isolate;
  background:
    radial-gradient(420px 280px at 100% 0%, rgba(103, 232, 249, 0.24), transparent 68%),
    radial-gradient(380px 320px at 88% 110%, rgba(168, 85, 247, 0.34), transparent 70%),
    linear-gradient(128deg, #1c1a4b 0%, #2c2773 48%, #4037a8 100%);
  box-shadow: 0 24px 50px -28px rgba(49, 46, 129, 0.7);
}
.hero-banner::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.1) 1px, transparent 1px);
  background-size: 24px 24px;
  mask-image: linear-gradient(120deg, rgba(0, 0, 0, 0.5), transparent 58%);
  -webkit-mask-image: linear-gradient(120deg, rgba(0, 0, 0, 0.5), transparent 58%);
  z-index: -1;
}
.hero-copy {
  position: relative;
  z-index: 2;
  max-width: 640px;
}
.hero-eyebrow {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
  font-size: 12px;
  font-weight: 500;
  letter-spacing: 0.02em;
  color: #c7d2fe;
}
.eyebrow-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #6ee7b7;
  box-shadow: 0 0 0 3px rgba(110, 231, 183, 0.2);
}
.eyebrow-sep {
  color: #818cf8;
}
.hero-banner h2 {
  margin: 12px 0 10px;
  font-size: clamp(23px, 2.2vw, 29px);
  font-weight: 700;
  line-height: 1.35;
  letter-spacing: -0.015em;
  color: #fff;
}
.hero-desc {
  max-width: 560px;
  margin: 0 0 18px;
  font-size: 13px;
  line-height: 1.8;
  color: #c7d2fe;
}
.hero-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.hero-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 15px;
  font: inherit;
  font-size: 13px;
  font-weight: 500;
  border-radius: 10px;
  cursor: pointer;
  transition: transform 0.18s ease, background 0.18s ease, box-shadow 0.18s ease;
}
.hero-btn:hover {
  transform: translateY(-1px);
}
.hero-btn.primary {
  color: #3730a3;
  background: #fff;
  border: 1px solid #fff;
  box-shadow: 0 10px 22px -12px rgba(2, 6, 23, 0.7);
}
.hero-btn.primary:hover {
  background: #eef2ff;
}
.hero-btn.ghost {
  color: #e0e7ff;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.2);
}
.hero-btn.ghost:hover {
  background: rgba(255, 255, 255, 0.16);
  color: #fff;
}
.hero-refresh {
  position: absolute;
  top: 20px;
  right: 22px;
  z-index: 5;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  font: inherit;
  font-size: 11.5px;
  color: #c7d2fe;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: 999px;
  cursor: pointer;
  transition: background 0.18s ease;
}
.hero-refresh:hover:not(:disabled) {
  background: rgba(255, 255, 255, 0.16);
  color: #fff;
}
.hero-refresh:disabled {
  cursor: wait;
  opacity: 0.7;
}
.spin {
  animation: spin 0.9s linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.hero-art {
  position: relative;
  flex: 0 0 260px;
  width: 260px;
  min-height: 190px;
  margin-right: 4px;
  pointer-events: none;
}
.art-orbit {
  position: absolute;
  border-radius: 50%;
  border: 1px solid rgba(255, 255, 255, 0.13);
}
.orbit-one {
  width: 250px;
  height: 250px;
  right: -60px;
  top: -70px;
}
.orbit-two {
  width: 170px;
  height: 170px;
  right: 6px;
  top: -30px;
  border-style: dashed;
}
.art-card {
  position: absolute;
  display: flex;
  align-items: center;
  gap: 10px;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid rgba(255, 255, 255, 0.2);
  border-radius: 14px;
  backdrop-filter: blur(8px);
  box-shadow: 0 16px 30px -18px rgba(2, 6, 23, 0.6);
}
.art-source {
  top: 36px;
  left: 6px;
  width: 176px;
  padding: 12px 12px;
  z-index: 2;
}
.art-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  flex: 0 0 34px;
  border-radius: 10px;
  color: #fff;
  background: rgba(129, 140, 248, 0.55);
}
.art-lines {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
}
.art-lines i {
  display: block;
  height: 5px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.36);
}
.art-lines .w-70 {
  width: 76%;
}
.art-lines .w-45 {
  width: 48%;
  opacity: 0.7;
}
.art-badge {
  position: absolute;
  left: 12px;
  bottom: -10px;
  padding: 1px 7px;
  font-size: 9.5px;
  font-weight: 500;
  color: #312e81;
  background: #c7d2fe;
  border-radius: 999px;
}
.art-link {
  position: absolute;
  top: 86px;
  left: 184px;
  width: 58px;
  height: 60px;
  border-left: 1px dashed rgba(199, 210, 254, 0.45);
  border-top: 1px dashed rgba(199, 210, 254, 0.45);
  border-bottom: 1px dashed rgba(199, 210, 254, 0.45);
  border-radius: 14px 0 0 14px;
  z-index: 1;
}
.art-target {
  right: 0;
  padding: 8px 12px;
  font-size: 11.5px;
  font-weight: 500;
  color: #f1f5f9;
  white-space: nowrap;
}
.target-a {
  top: 34px;
  background: rgba(244, 63, 94, 0.24);
  border-color: rgba(251, 113, 133, 0.4);
}
.target-b {
  top: 88px;
  background: rgba(16, 185, 129, 0.22);
  border-color: rgba(110, 231, 183, 0.4);
}
.target-c {
  top: 142px;
  background: rgba(245, 158, 11, 0.22);
  border-color: rgba(252, 211, 77, 0.4);
}
.art-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: 0 0 7px;
}
.dot-pink {
  background: #fb7185;
}
.dot-green {
  background: #6ee7b7;
}
.dot-amber {
  background: #fcd34d;
}

/* ── Stats ────────────────────────────────────────── */
.stat-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 14px;
}
.stat-card {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  padding: 16px 16px 14px;
  font: inherit;
  color: inherit;
  text-align: left;
  cursor: pointer;
  background: #fff;
  border: 1px solid rgba(15, 23, 42, 0.06);
  border-radius: 18px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.03), 0 8px 24px -16px rgba(15, 23, 42, 0.12);
  transition: transform 0.18s ease, box-shadow 0.18s ease, border-color 0.18s ease;
}
.stat-card:hover {
  transform: translateY(-2px);
  border-color: rgba(79, 70, 229, 0.22);
  box-shadow: 0 4px 8px rgba(15, 23, 42, 0.03), 0 16px 32px -18px rgba(79, 70, 229, 0.35);
}
.stat-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.stat-label {
  font-size: 12.5px;
  font-weight: 500;
  color: #64748b;
}
.stat-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 11px;
}
.stat-card.indigo .stat-icon {
  color: #4f46e5;
  background: #eef2ff;
}
.stat-card.cyan .stat-icon {
  color: #0891b2;
  background: #ecfeff;
}
.stat-card.amber .stat-icon {
  color: #b45309;
  background: #fef3c7;
}
.stat-card.green .stat-icon {
  color: #15803d;
  background: #dcfce7;
}
.stat-card.rose .stat-icon {
  color: #be123c;
  background: #ffe4e6;
}
.stat-value {
  margin-top: 2px;
  font-size: 28px;
  font-weight: 700;
  line-height: 1.25;
  letter-spacing: -0.02em;
  color: var(--pw-text);
  font-variant-numeric: tabular-nums;
}
.stat-hint {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 6px;
  font-size: 11.5px;
  color: #94a3b8;
  line-height: 1.45;
}
.stat-go {
  flex-shrink: 0;
  font-size: 12px;
  color: #cbd5e1;
  transition: transform 0.18s ease, color 0.18s ease;
}
.stat-card:hover .stat-go {
  color: #4f46e5;
  transform: translateX(2px);
}

/* ── Lower grid ───────────────────────────────────── */
.dash-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.62fr) minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}
.panel-head-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.panel-head-row.compact {
  align-items: center;
  margin-bottom: 14px;
}
.panel-head-row h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: -0.01em;
  color: var(--pw-text);
}
.panel-head-row p {
  margin: 3px 0 0;
  font-size: 12px;
  color: #94a3b8;
}
.recent-panel {
  padding-bottom: 14px;
}
.recent-table :deep(td.el-table__cell) {
  padding: 11px 0;
}
.task-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}
.task-no {
  font-size: 11px;
  color: #94a3b8;
  letter-spacing: -0.01em;
}
.time-text {
  font-size: 12px;
  color: #64748b;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.empty-note {
  max-width: 360px;
  margin: 0 auto;
  padding: 22px 0;
  font-size: 12.5px;
  line-height: 1.8;
  color: #94a3b8;
  white-space: normal;
}

.side-stack {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.side-stack .panel + .panel {
  margin-top: 0;
}
.account-facts {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin: 0 0 14px;
}
.account-facts > div {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}
.account-facts dt {
  flex: 0 0 66px;
  padding-top: 1px;
  font-size: 12px;
  color: #94a3b8;
}
.account-facts dd {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin: 0;
  min-height: 22px;
  font-size: 13px;
  font-weight: 500;
  color: #1e293b;
}
.perm-block {
  padding-top: 12px;
  border-top: 1px dashed #e2e8f0;
}
.perm-label {
  display: block;
  margin-bottom: 8px;
  font-size: 12px;
  color: #94a3b8;
}
.perm-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.perm-tag {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  border-radius: 7px;
  font-weight: 500;
}
.mini-note {
  padding: 2px 8px;
  font-size: 10.5px;
  color: #64748b;
  background: #f1f5f9;
  border-radius: 999px;
}
.platform-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.platform-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px 11px;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 12px;
}
.platform-main {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.platform-main > div {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
  min-width: 0;
}
.platform-dot {
  width: 9px;
  height: 9px;
  flex: 0 0 9px;
  border-radius: 50%;
}
.platform-dot.douyin {
  background: #f43f5e;
  box-shadow: 0 0 0 3px rgba(244, 63, 94, 0.12);
}
.platform-dot.wechat {
  background: #10b981;
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.12);
}
.platform-dot.kuaishou {
  background: #f59e0b;
  box-shadow: 0 0 0 3px rgba(245, 158, 11, 0.14);
}
.platform-main strong {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
}
.platform-main small {
  margin-top: 2px;
  font-size: 10.5px;
  color: #94a3b8;
  letter-spacing: 0.03em;
}
.platform-foot {
  margin: 12px 0 0;
  font-size: 11.5px;
  line-height: 1.7;
  color: #94a3b8;
}
.platform-empty {
  margin: 0;
  font-size: 12.5px;
  color: #94a3b8;
}

@media (max-width: 1240px) {
  .stat-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 1120px) {
  .dash-grid {
    grid-template-columns: 1fr;
  }
  .side-stack {
    display: grid;
    grid-template-columns: 1fr 1fr;
    align-items: start;
  }
}
@media (max-width: 900px) {
  .hero-art {
    display: none;
  }
  .hero-banner {
    padding: 24px 22px;
  }
}
@media (max-width: 760px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .side-stack {
    display: flex;
  }
  .br-wide {
    display: none;
  }
}
@media (max-width: 480px) {
  .hero-banner {
    padding: 22px 18px;
  }
  .hero-refresh {
    position: static;
    align-self: flex-start;
    order: 3;
    margin-top: 0;
  }
  .stat-card {
    padding: 14px 13px 12px;
  }
  .stat-value {
    font-size: 24px;
  }
}
</style>
