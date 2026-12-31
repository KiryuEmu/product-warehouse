<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import type { Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowDown,
  Box,
  Connection,
  Download,
  Document,
  Expand,
  Fold,
  Goods,
  List,
  Odometer,
  OfficeBuilding,
  Shop,
  SwitchButton,
  UserFilled,
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useNetworkStore } from '@/stores/network'
import { roleText } from '@/utils/dict'

interface MenuItem {
  path: string
  title: string
  icon: Component
  permission?: string
  adminOnly?: boolean
  networkOnly?: boolean
}

const allMenus: MenuItem[] = [
  { path: '/dashboard', title: '工作概览', icon: Odometer, permission: 'dashboard:view' },
  { path: '/users', title: '人员管理', icon: UserFilled, permission: 'user:read' },
  { path: '/products', title: '商品仓库', icon: Goods, permission: 'product:read' },
  { path: '/shops', title: '店铺管理', icon: Shop, permission: 'shop:read' },
  { path: '/tasks', title: '发布任务', icon: List, permission: 'task:read' },
  { path: '/network', title: '网络与设备', icon: Connection, networkOnly: true },
  { path: '/inbox', title: '收到的商品', icon: Download, permission: 'product:write', networkOnly: true },
  { path: '/api-list', title: '接口一览', icon: Document, adminOnly: true },
]

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const network = useNetworkStore()
const collapsed = ref(false)
let inboxTimer: number | undefined

const menus = computed(() =>
  allMenus.filter(
    (item) =>
      auth.hasPerm(item.permission) &&
      (!item.adminOnly || auth.hasRole('ADMIN')) &&
      (!item.networkOnly || network.initialized),
  ),
)
const activeMenu = computed(() => route.path)
const pageTitle = computed(() => String(route.meta.title ?? '产品仓库'))
const isApiPage = computed(() => route.name === 'api-list')
const avatarText = computed(() => {
  const name = auth.user?.displayName || auth.user?.username || '?'
  return name.slice(0, 1).toUpperCase()
})
const rolesText = computed(() => roleText(auth.user?.roles))
const inboxBadge = computed(() => (network.inboxCount > 99 ? '99+' : String(network.inboxCount)))

// InboxView (full list) and NetworkView (network widgets) already refresh the
// badge for their own pages. Keep one polling loop per visible page.
function viewOwnsInboxPolling() {
  return route.path === '/inbox' || route.path === '/network'
}

onMounted(async () => {
  if (!network.loaded) await network.loadStatus()
  if (network.initialized && !viewOwnsInboxPolling()) await network.refreshInboxCount()
  inboxTimer = window.setInterval(() => {
    if (!document.hidden && network.initialized && !viewOwnsInboxPolling()) {
      void network.refreshInboxCount()
    }
  }, 20000)
})
onUnmounted(() => {
  if (inboxTimer) window.clearInterval(inboxTimer)
})

async function onCommand(command: string | number | object) {
  if (command !== 'logout') return
  try {
    await ElMessageBox.confirm('退出后需要重新登录才能继续操作，确定退出当前账号吗？', '退出登录', {
      type: 'warning',
      confirmButtonText: '退出登录',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  auth.logout()
  network.reset()
  ElMessage.success('已安全退出')
  await router.replace('/login')
}
</script>

<template>
  <div class="app-shell">
    <aside class="app-aside" :class="{ 'is-collapsed': collapsed }">
      <div class="brand" @click="router.push('/dashboard')">
        <div class="brand-mark">
          <el-icon :size="22"><Box /></el-icon>
        </div>
        <div v-show="!collapsed" class="brand-text">
          <strong>产品仓库</strong>
          <span>PRODUCT WAREHOUSE</span>
        </div>
      </div>

      <el-menu
        class="side-menu"
        :default-active="activeMenu"
        :collapse="collapsed"
        :collapse-transition="false"
        router
        background-color="transparent"
        text-color="#cbd5e1"
        active-text-color="#ffffff"
      >
        <el-menu-item v-for="item in menus" :key="item.path" :index="item.path">
          <el-icon><component :is="item.icon" /></el-icon>
          <template #title>
            <span class="menu-item-title">
              {{ item.title }}
              <span v-if="item.path === '/inbox' && network.inboxCount > 0" class="menu-count">{{ inboxBadge }}</span>
            </span>
          </template>
        </el-menu-item>
      </el-menu>

      <div v-show="!collapsed" class="aside-foot">
        <div class="mock-badge"><span class="dot"></span>多平台适配 · 微信小店官方同步</div>
      <p>Product Warehouse v0.24.0</p>
      </div>
      <div v-show="collapsed" class="aside-foot mini">v0.9</div>
    </aside>

    <div class="app-main">
      <header class="app-header">
        <div class="header-left">
          <el-button class="collapse-btn" text circle @click="collapsed = !collapsed">
            <el-icon :size="19"><Fold v-if="!collapsed" /><Expand v-else /></el-icon>
          </el-button>
          <div class="heading">
            <h1>{{ pageTitle }}</h1>
            <span class="crumb">产品仓库&nbsp;/&nbsp;{{ pageTitle }}</span>
          </div>
        </div>

        <div class="header-right">
          <el-button
            v-if="network.initialized"
            class="network-chip"
            round
            :icon="Connection"
            @click="router.push('/network')"
          >
            {{ network.networkName || '局域网' }} · {{ network.nodeCode || '本机' }}
          </el-button>
          <el-tag v-if="!isApiPage" type="primary" effect="plain" round class="org-chip">
            <el-icon><OfficeBuilding /></el-icon>
            <span>{{ auth.user?.orgName || '—' }}</span>
          </el-tag>
          <el-dropdown trigger="click" @command="onCommand">
            <div class="user-box">
              <div class="avatar">{{ avatarText }}</div>
              <div class="user-meta">
                <strong>{{ auth.user?.displayName || auth.user?.username }}</strong>
                <span>{{ rolesText }}</span>
              </div>
              <el-icon class="caret"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled>
                  <span class="menu-note">{{ auth.user?.username }} · {{ auth.user?.orgName }}</span>
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </header>

      <main class="app-content">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  display: flex;
  min-height: 100vh;
  height: 100%;
}

.app-aside {
  position: sticky;
  top: 0;
  align-self: flex-start;
  display: flex;
  flex-direction: column;
  flex: 0 0 244px;
  width: 244px;
  height: 100vh;
  padding: 18px 0 14px;
  color: #e2e8f0;
  background:
    radial-gradient(420px 260px at -10% -8%, rgba(99, 102, 241, 0.42), transparent 70%),
    radial-gradient(300px 240px at 110% 110%, rgba(56, 189, 248, 0.14), transparent 70%),
    #0f172a;
  transition: flex-basis 0.22s ease, width 0.22s ease;
  overflow: hidden;
  z-index: 20;
}
.app-aside.is-collapsed {
  flex-basis: 76px;
  width: 76px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 2px 20px 20px;
  cursor: pointer;
  min-height: 68px;
  white-space: nowrap;
}
.is-collapsed .brand {
  padding-left: 20px;
}
.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 36px;
  width: 36px;
  height: 36px;
  border-radius: 11px;
  color: #fff;
  background: linear-gradient(135deg, #818cf8, #4f46e5);
  box-shadow: 0 8px 18px -8px rgba(99, 102, 241, 0.9);
}
.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}
.brand-text strong {
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: #fff;
}
.brand-text span {
  margin-top: 4px;
  font-size: 9px;
  font-weight: 600;
  letter-spacing: 0.16em;
  color: #94a3b8;
}

.side-menu {
  border-right: none;
  background: transparent;
  padding: 8px 0 0;
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
}
.side-menu:not(.el-menu--collapse) {
  width: 100%;
}
.side-menu :deep(.el-menu-item) {
  height: 46px;
  line-height: 46px;
  margin: 5px 14px;
  padding: 0 14px !important;
  border-radius: 12px;
  font-size: 14px;
  font-weight: 500;
  letter-spacing: 0.01em;
  color: #cbd5e1;
  transition: background 0.18s ease, color 0.18s ease;
}
.side-menu :deep(.el-menu-item .el-icon) {
  font-size: 18px;
  color: #94a3b8;
}
.side-menu :deep(.el-menu-item:hover) {
  background: rgba(148, 163, 184, 0.12);
  color: #fff;
}
.side-menu :deep(.el-menu-item.is-active) {
  background: linear-gradient(135deg, rgba(99, 102, 241, 0.95), rgba(79, 70, 229, 0.85));
  color: #fff;
  box-shadow: 0 10px 22px -12px rgba(79, 70, 229, 0.95);
}
.side-menu :deep(.el-menu-item.is-active .el-icon) {
  color: #fff;
}
.side-menu.el-menu--collapse :deep(.el-menu-item) {
  margin: 5px 12px;
  padding: 0 !important;
  justify-content: center;
}
.menu-item-title {
  display: inline-flex;
  align-items: center;
  justify-content: space-between;
  flex: 1;
  min-width: 0;
  gap: 8px;
}
.menu-item-title .menu-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 19px;
  padding: 0 6px;
  font-size: 10.5px;
  font-weight: 700;
  line-height: 1;
  color: #4338ca;
  background: #e0e7ff;
  border-radius: 999px;
}
.side-menu :deep(.el-menu-item.is-active) .menu-count {
  color: #312e81;
  background: #fff;
}

.aside-foot {
  padding: 14px 20px 2px;
  border-top: 1px solid rgba(148, 163, 184, 0.12);
  margin: 8px 14px 0;
}
.aside-foot.mini {
  text-align: center;
  font-size: 11px;
  color: #64748b;
  padding: 14px 0 2px;
  margin: 8px 12px 0;
}
.mock-badge {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
  color: #cbd5e1;
  white-space: nowrap;
}
.mock-badge .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #34d399;
  box-shadow: 0 0 0 3px rgba(52, 211, 153, 0.18);
}
.aside-foot p {
  margin: 6px 0 0;
  font-size: 10px;
  letter-spacing: 0.04em;
  color: #64748b;
}

.app-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
}

.app-header {
  position: sticky;
  top: 0;
  z-index: 15;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 72px;
  padding: 0 28px;
  background: rgba(244, 246, 251, 0.86);
  backdrop-filter: blur(12px);
  border-bottom: 1px solid rgba(15, 23, 42, 0.05);
}
.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.collapse-btn {
  color: #64748b;
}
.heading {
  min-width: 0;
}
.heading h1 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  letter-spacing: -0.01em;
  line-height: 1.3;
  color: var(--pw-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.crumb {
  display: block;
  margin-top: 2px;
  font-size: 11.5px;
  color: #94a3b8;
  white-space: nowrap;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-shrink: 0;
}
.network-chip {
  height: 32px;
  padding: 0 13px;
  font-size: 12px;
  font-weight: 500;
  color: #4338ca !important;
  background: #eef2ff !important;
  border: 1px solid #dbe2ff !important;
}
.network-chip:hover {
  background: #e0e7ff !important;
  border-color: #a5b4fc !important;
}
.network-chip :deep(.el-icon) {
  margin-right: 5px;
}
.org-chip {
  background: #fff;
  border-color: rgba(79, 70, 229, 0.18);
  color: #4338ca;
  font-weight: 500;
}
.org-chip .el-icon {
  margin-right: 5px;
  font-size: 13px;
}
.user-box {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 5px 8px 5px 6px;
  border-radius: 14px;
  cursor: pointer;
  transition: background 0.18s ease;
  outline: none;
}
.user-box:hover {
  background: rgba(148, 163, 184, 0.14);
}
.avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 11px;
  font-size: 14px;
  font-weight: 700;
  color: #4338ca;
  background: linear-gradient(135deg, #e0e7ff, #c7d2fe);
  flex-shrink: 0;
}
.user-meta {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
  max-width: 140px;
}
.user-meta strong {
  font-size: 13px;
  font-weight: 600;
  color: #1e293b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.user-meta span {
  margin-top: 2px;
  font-size: 11px;
  color: #64748b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.caret {
  font-size: 12px;
  color: #94a3b8;
}
.menu-note {
  font-size: 12px;
  color: #64748b;
}

.app-content {
  flex: 1;
  width: 100%;
  max-width: 1480px;
  margin: 0 auto;
  padding: 26px 28px 40px;
}

@media (max-width: 900px) {
  .app-aside {
    flex-basis: 76px;
    width: 76px;
  }
  .app-header {
    padding: 0 16px;
  }
  .app-content {
    padding: 18px 16px 32px;
  }
  .org-chip,
  .network-chip,
  .crumb,
  .user-meta {
    display: none;
  }
}
</style>
