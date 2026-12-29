import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useNetworkStore } from '@/stores/network'

const routes: RouteRecordRaw[] = [
  {
    path: '/setup',
    name: 'setup',
    component: () => import('@/views/SetupView.vue'),
    meta: { public: true, title: '首次设置' },
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { public: true, title: '登录' },
  },
  {
    path: '/',
    component: () => import('@/layout/MainLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: '工作概览', permission: 'dashboard:view' },
      },
      {
        path: 'users',
        name: 'users',
        component: () => import('@/views/UsersView.vue'),
        meta: { title: '人员管理', permission: 'user:read' },
      },
      {
        path: 'products',
        name: 'products',
        component: () => import('@/views/ProductsView.vue'),
        meta: { title: '商品仓库', permission: 'product:read' },
      },
      {
        path: 'shops',
        name: 'shops',
        component: () => import('@/views/ShopsView.vue'),
        meta: { title: '店铺管理', permission: 'shop:read' },
      },
      {
        path: 'tasks',
        name: 'tasks',
        component: () => import('@/views/TasksView.vue'),
        meta: { title: '发布任务', permission: 'task:read' },
      },
      {
        path: 'network',
        name: 'network',
        component: () => import('@/views/NetworkView.vue'),
        meta: { title: '网络与设备', networkOnly: true },
      },
      {
        path: 'inbox',
        name: 'inbox',
        component: () => import('@/views/InboxView.vue'),
        meta: { title: '收到的商品', permission: 'product:write', networkOnly: true },
      },
      {
        path: 'api-list',
        name: 'api-list',
        component: () => import('@/views/ApiListView.vue'),
        meta: { title: '接口一览', requiresAdmin: true },
      },
    ],
  },
  { path: '/:pathMatch(.*)*', redirect: '/' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  const network = useNetworkStore()

  if (!network.loaded) await network.loadStatus()

  if (network.enabled && !network.initialized && to.name !== 'setup') {
    return { path: '/setup', query: { redirect: to.fullPath } }
  }
  if (to.name === 'setup') {
    if (!network.enabled || network.initialized) {
      return auth.isAuthenticated ? { path: '/dashboard' } : { path: '/login' }
    }
    return true
  }

  if (to.meta.public) {
    if (auth.isAuthenticated && to.path === '/login') {
      return { path: '/dashboard' }
    }
    return true
  }

  if (!auth.isAuthenticated) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  if (!auth.user) {
    try {
      await auth.fetchMe()
    } catch {
      auth.logout()
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }

  const permission = to.meta.permission as string | undefined
  if (permission && !auth.hasPerm(permission)) {
    return { path: '/dashboard' }
  }
  // 接口文档只服务于系统管理员，其他职级直接访问时也回到工作概览。
  if (to.meta.requiresAdmin && !auth.hasRole('ADMIN')) {
    return { path: '/dashboard' }
  }
  if (to.meta.networkOnly && !network.enabled) {
    return { path: '/dashboard' }
  }
  return true
})

router.afterEach((to) => {
  const title = String(to.meta.title ?? '')
  document.title = title ? `${title} · 产品仓库` : '产品仓库'
})

export default router
