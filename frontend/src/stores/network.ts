import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { networkApi } from '@/api/network'
import type { NetworkStatus } from '@/api/network'
import { TOKEN_KEY } from '@/utils/storage'

/**
 * 本机 PW-LAN 状态。仅缓存认证助手返回的“本机公开状态”，不保存任何密码、
 * 私钥或节点间凭据。网络模式是可选能力：status.enabled=false 时为原独立模式。
 */
export const useNetworkStore = defineStore('network', () => {
  const status = ref<NetworkStatus | null>(null)
  const loaded = ref(false)
  const loading = ref(false)
  const error = ref('')
  const inboxCount = ref(0)
  let inboxRefresh: Promise<void> | null = null

  const enabled = computed(() => status.value?.enabled === true)
  const initialized = computed(() => enabled.value && status.value?.initialized === true)
  const networkName = computed(() => status.value?.networkName || '')
  const nodeName = computed(() => status.value?.nodeName || '')
  const nodeCode = computed(() => status.value?.nodeCode || '')
  const nodeCount = computed(() => status.value?.nodeCount ?? 0)
  const accountCount = computed(() => status.value?.accountCount ?? 0)
  const nodeLabel = computed(() =>
    status.value?.nodeCode ? `${status.value.nodeName || '本机'} · ${status.value.nodeCode}` : '',
  )

  async function loadStatus(force = false): Promise<NetworkStatus | null> {
    if (loaded.value && !force) return status.value
    loading.value = true
    try {
      status.value = await networkApi.status()
      loaded.value = true
      error.value = ''
      if (!status.value.enabled || !status.value.initialized || !status.value.agentAvailable) {
        inboxCount.value = 0
      }
      return status.value
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : '无法读取认证助手状态'
      return status.value
    } finally {
      loading.value = false
    }
  }

  function applyStatus(next: NetworkStatus) {
    status.value = next
    loaded.value = true
    error.value = ''
  }

  /** 收件箱不能静默决定登录后是否可读；只有已登录且有操作权限时才请求。 */
  async function refreshInboxCount() {
    if (!initialized.value || !localStorage.getItem(TOKEN_KEY)) {
      inboxCount.value = 0
      return
    }
    if (inboxRefresh) return inboxRefresh
    inboxRefresh = (async () => {
      try {
        inboxCount.value = (await networkApi.inbox()).length
      } catch {
        // 收件箱角标读取失败不阻断页面；普通 401 仍由 http 拦截器处理。
      } finally {
        inboxRefresh = null
      }
    })()
    return inboxRefresh
  }

  function setInboxCount(count: number) {
    inboxCount.value = Math.max(0, count)
  }

  function reset() {
    inboxRefresh = null
    status.value = null
    loaded.value = false
    error.value = ''
    inboxCount.value = 0
  }

  return {
    status,
    loaded,
    loading,
    error,
    inboxCount,
    enabled,
    initialized,
    networkName,
    nodeName,
    nodeCode,
    nodeCount,
    accountCount,
    nodeLabel,
    loadStatus,
    applyStatus,
    refreshInboxCount,
    setInboxCount,
    reset,
  }
})
