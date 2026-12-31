<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Connection, Promotion, Shop, UserFilled } from '@element-plus/icons-vue'
import { networkApi, type NetworkNode, type NetworkOutgoing } from '@/api/network'
import { shopApi } from '@/api/shop'
import { userApi } from '@/api/user'
import { useNetworkStore } from '@/stores/network'
import { roleText } from '@/utils/dict'

/**
 * Explicit sender dialog for the non-product package kinds. Only the ids of items the
 * signed-in account can see are loaded; the backend re-checks data scope and permissions
 * and builds the secret-free manifest (shops: storefront metadata only; members: read-only
 * directory card only). Nothing is sent until the user picks items, a trusted peer and
 * confirms.
 */
const props = defineProps<{ modelValue: boolean; kind: 'SHOP' | 'MEMBER' }>()
const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void; (e: 'sent'): void }>()

const router = useRouter()
const network = useNetworkStore()
const candidates = ref<{ id: number; title: string; meta: string }[]>([])
const nodes = ref<NetworkNode[]>([])
const selectedIds = ref<number[]>([])
const targetNodeId = ref('')
const note = ref('')
const keyword = ref('')
const loading = ref(false)
const sending = ref(false)
const result = ref<NetworkOutgoing | null>(null)
const errorText = ref('')

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})
const isShop = computed(() => props.kind === 'SHOP')
const noun = computed(() => (isShop.value ? '店铺' : '成员名片'))
const title = computed(() => (isShop.value ? '发送店铺资料到其他设备' : '共享成员名片到其他设备'))
const icon = computed(() => (isShop.value ? Shop : UserFilled))
const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return candidates.value
  return candidates.value.filter((item) =>
    `${item.title} ${item.meta}`.toLowerCase().includes(kw),
  )
})
const platformLabel = (value: string) =>
  ({ DOUYIN: '抖音', WECHAT: '微信小店', KUAISHOU: '快手' })[value] ?? value
async function load() {
  loading.value = true
  errorText.value = ''
  result.value = null
  selectedIds.value = []
  targetNodeId.value = ''
  note.value = ''
  keyword.value = ''
  try {
    await network.loadStatus(true)
    const [nodeList] = await Promise.all([networkApi.nodes()])
    nodes.value = nodeList.filter((node) => !node.local)
    if (isShop.value) {
      const page = await shopApi.list({ page: 0, size: 100 })
      candidates.value = page.items.map((shop) => ({
        id: shop.id,
        title: shop.name,
        meta: `${platformLabel(shop.platform)} · ${shop.platformShopId || '未绑定平台店铺 ID'} · ${shop.status === 'ACTIVE' ? '启用' : '停用'}`,
      }))
    } else {
      const users = await userApi.list()
      candidates.value = users.map((user) => ({
        id: user.id,
        title: `${user.displayName}（${user.username}）`,
        meta: `${user.roles?.length ? roleText(user.roles) : '成员'} · ${user.orgName || '未分组'} · ${user.status === 'ACTIVE' ? '启用' : '停用'}`,
      }))
    }
  } catch (error) {
    errorText.value = error instanceof Error ? error.message : '加载发送信息失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) void load()
  },
)

async function submit() {
  if (sending.value) return
  if (selectedIds.value.length === 0) {
    ElMessage.warning(`请先选择要发送的${noun.value}`)
    return
  }
  if (!targetNodeId.value) {
    ElMessage.warning('请选择接收设备')
    return
  }
  if (note.value.length > 500) {
    ElMessage.warning('留言不能超过 500 字')
    return
  }
  sending.value = true
  try {
    const base = {
      targetNodeId: targetNodeId.value,
      note: note.value.trim() || undefined,
    }
    result.value = isShop.value
      ? await networkApi.sendShops({ shopIds: selectedIds.value, ...base })
      : await networkApi.sendMembers({ memberIds: selectedIds.value, ...base })
    emit('sent')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '发送失败，请确认目标设备在线且已关联')
  } finally {
    sending.value = false
  }
}

function goOutgoing() {
  visible.value = false
  router.push('/network')
}
</script>

<template>
  <el-dialog v-model="visible" width="760px" top="5vh" :close-on-click-modal="false">
    <template #header>
      <div class="dlg-head">
        <span class="dlg-icon"><el-icon :size="19"><component :is="icon" /></el-icon></span>
        <div>
          <h3>{{ title }}</h3>
          <p>对端确认前只进入隔离收件箱，不会直接写入对方数据</p>
        </div>
      </div>
    </template>

    <div v-if="errorText" class="dlg-error">{{ errorText }} <el-button text size="small" @click="load">重试</el-button></div>

    <div v-else-if="result" class="sent-result">
      <span class="sent-mark">✓</span>
      <h4>{{ result.status === 'DELIVERED' ? `${noun}已送达对方收件箱` : result.status === 'FAILED' ? '发送未送达' : '正在发送' }}</h4>
      <p v-if="result.status === 'DELIVERED'">
        已将 {{ result.productCount }} 个{{ noun }}发送至「{{ result.targetNodeName }}」的隔离收件箱，对方需在「收到的共享信息」中确认导入。
      </p>
      <p v-else-if="result.status === 'FAILED'">
        {{ result.lastError || '目标设备暂时不可达，可在网络与设备的发件记录中查看。' }}
      </p>
      <p v-else>发件记录已创建，后台正在投递，可在「网络与设备」中查看状态。</p>
      <div class="sent-meta">
        <span>目标：{{ result.targetNodeName }}（{{ result.targetNodeCode }}）</span>
        <span>内容：{{ result.productTitles.join('、') }}</span>
      </div>
      <p v-if="isShop" class="sent-tip">仅发送店铺名称、平台、平台店铺 ID、状态、备注、归属人与组织名，不包含任何平台令牌、Cookie 或接入凭据。</p>
      <p v-else class="sent-tip">仅发送姓名、账号、角色名称、组织与归属节点等只读名片信息，不包含密码散列、重置凭据、令牌或私钥；对方导入不会创建账号或授予角色。</p>
    </div>

    <div v-else v-loading="loading" class="dlg-body">
      <section class="dlg-section">
        <div class="sec-head">
          <strong><span>1</span>选择{{ noun }}</strong>
          <span class="sec-hint">已选 {{ selectedIds.length }} 项</span>
        </div>
        <div class="filter-row">
          <el-input v-model="keyword" size="small" clearable placeholder="筛选名称或说明" />
          <el-button text size="small" :disabled="!filtered.length" @click="selectedIds = filtered.map((item) => item.id)">全选当前结果</el-button>
          <el-button text size="small" :disabled="!selectedIds.length" @click="selectedIds = []">清空</el-button>
        </div>
        <el-checkbox-group v-if="filtered.length" v-model="selectedIds" class="option-list">
          <el-checkbox v-for="item in filtered" :key="item.id" :value="item.id" class="option">
            <span class="option-title">{{ item.title }}</span>
            <span class="option-meta">{{ item.meta }}</span>
          </el-checkbox>
        </el-checkbox-group>
        <div v-else class="option-empty">
          <el-icon><component :is="icon" /></el-icon>{{ loading ? '正在载入…' : `没有可发送的${noun}` }}
        </div>
      </section>

      <section class="dlg-section">
        <div class="sec-head">
          <strong><span>2</span>接收设备</strong>
          <span class="sec-hint">仅可发送到本网络内其他已信任设备</span>
        </div>
        <div v-if="nodes.length" class="node-options">
          <button
            v-for="node in nodes"
            :key="node.nodeId"
            type="button"
            class="node-option"
            :class="{ active: targetNodeId === node.nodeId }"
            @click="targetNodeId = node.nodeId"
          >
            <span class="node-radio"></span>
            <span class="node-main"><strong>{{ node.nodeName }} <small>{{ node.nodeCode }}</small></strong><span>{{ node.advertiseUrl }} · {{ node.role === 'ROOT' ? '根签发节点' : '成员节点' }}</span></span>
          </button>
        </div>
        <div v-else class="option-empty"><el-icon><Connection /></el-icon>当前网络中没有其他已信任设备，请先到「网络与设备」完成关联或入网并同步设备。</div>
      </section>

      <section class="dlg-section">
        <div class="sec-head">
          <strong><span>3</span>给对方的留言（可选）</strong>
          <span class="sec-hint">{{ note.length }}/500</span>
        </div>
        <el-input v-model="note" type="textarea" :rows="2" maxlength="500" placeholder="例如：这是本季度可共享的店铺/成员名录，请核对后确认导入" />
      </section>

      <div class="dlg-tip">
        <template v-if="isShop">只发送店铺前台的公开资料：名称、平台、平台店铺 ID、营业状态、备注、归属人显示名与组织名。平台令牌、Cookie、密码等接入凭据永远不会离开本机；对方确认后只会新建店铺元数据，不会自动登录或绑定你的平台账号。</template>
        <template v-else>只发送成员只读名片：姓名、账号名、角色名称、归属节点码与名称、组织、上级账号名、状态。不发送密码散列、密码重置凭据、私钥、JWT 或任何登录凭据；对方确认后仅保存只读参考信息，不会创建本地账号、不会授予角色或权限。</template>
      </div>
    </div>

    <template #footer>
      <template v-if="result">
        <el-button @click="visible = false">关闭</el-button>
        <el-button type="primary" plain @click="goOutgoing">查看发件记录</el-button>
      </template>
      <template v-else>
        <el-button :disabled="sending" @click="visible = false">取消</el-button>
        <el-button
          type="primary"
          :icon="Promotion"
          :loading="sending"
          :disabled="loading || !!errorText || selectedIds.length === 0 || !targetNodeId || !network.initialized"
          @click="submit"
        >
          发送 {{ selectedIds.length || '' }} 项{{ noun }}
        </el-button>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
.dlg-head { display: flex; align-items: center; gap: 11px; }
.dlg-icon { display: flex; align-items: center; justify-content: center; width: 38px; height: 38px; border-radius: 12px; color: #fff; background: linear-gradient(135deg, #4f46e5, #7c3aed); flex-shrink: 0; }
.dlg-head h3 { margin: 0 0 3px; font-size: 16px; color: #1e293b; }
.dlg-head p { margin: 0; font-size: 12px; color: #64748b; }
.dlg-error { padding: 12px 14px; font-size: 13px; color: #b91c1c; background: #fef2f2; border: 1px solid #fecaca; border-radius: 12px; }
.dlg-body { display: flex; flex-direction: column; gap: 16px; }
.dlg-section { display: flex; flex-direction: column; gap: 9px; }
.sec-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.sec-head strong { display: flex; align-items: center; gap: 7px; font-size: 13.5px; color: #1e293b; }
.sec-head strong span { display: inline-flex; align-items: center; justify-content: center; width: 19px; height: 19px; border-radius: 6px; font-size: 11px; font-weight: 700; color: #4338ca; background: #eef2ff; }
.sec-hint { font-size: 12px; color: #94a3b8; }
.filter-row { display: flex; align-items: center; gap: 8px; }
.filter-row .el-input { max-width: 320px; }
.option-list { display: flex; flex-direction: column; max-height: 220px; overflow: auto; padding: 4px 10px; border: 1px solid #e2e8f0; border-radius: 12px; background: #fff; }
.option { display: flex; align-items: flex-start; height: auto; padding: 7px 0; margin-right: 0; white-space: normal; border-bottom: 1px solid #f1f5f9; }
.option:last-child { border-bottom: 0; }
.option :deep(.el-checkbox__label) { display: flex; flex-direction: column; gap: 2px; white-space: normal; line-height: 1.4; }
.option-title { font-size: 13px; font-weight: 600; color: #1e293b; }
.option-meta { font-size: 11.5px; color: #64748b; }
.option-empty { display: flex; align-items: center; gap: 7px; padding: 16px 12px; font-size: 12.5px; color: #94a3b8; background: #f8fafc; border: 1px dashed #dbe3ef; border-radius: 12px; }
.node-options { display: flex; flex-direction: column; gap: 7px; }
.node-option { display: flex; align-items: flex-start; gap: 9px; width: 100%; padding: 10px 12px; text-align: left; background: #fff; border: 1px solid #e2e8f0; border-radius: 12px; cursor: pointer; }
.node-option.active { border-color: #6366f1; background: #eef2ff; }
.node-radio { flex: 0 0 14px; width: 14px; height: 14px; margin-top: 2px; border-radius: 50%; border: 2px solid #cbd5e1; }
.node-option.active .node-radio { border-color: #4f46e5; background: radial-gradient(circle, #4f46e5 0 4px, transparent 5px); }
.node-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.node-main strong { font-size: 13px; color: #1e293b; }
.node-main small { margin-left: 4px; padding: 1px 5px; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 10.5px; color: #4338ca; background: #eef2ff; border-radius: 4px; }
.node-main span { font-size: 11.5px; color: #64748b; word-break: break-all; }
.dlg-tip { padding: 10px 12px; font-size: 12px; line-height: 1.7; color: #64748b; background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 12px; }
.sent-result { display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 12px 6px; text-align: center; }
.sent-mark { display: flex; align-items: center; justify-content: center; width: 46px; height: 46px; border-radius: 50%; font-size: 22px; font-weight: 700; color: #047857; background: #d1fae5; }
.sent-result h4 { margin: 0; font-size: 15px; color: #1e293b; }
.sent-result p { margin: 0; max-width: 560px; font-size: 12.5px; line-height: 1.75; color: #475569; }
.sent-result p.sent-tip { font-size: 11.5px; color: #64748b; }
.sent-meta { display: flex; flex-direction: column; gap: 3px; padding: 9px 12px; font-size: 12px; color: #475569; background: #f8fafc; border-radius: 10px; }
</style>
