<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Connection, Goods, Promotion } from '@element-plus/icons-vue'
import { networkApi, type NetworkNode, type NetworkOutgoing } from '@/api/network'
import { productApi } from '@/api/product'
import type { ProductSummary } from '@/api/types'
import { useNetworkStore } from '@/stores/network'

const props = withDefaults(defineProps<{ modelValue: boolean; preselectIds?: number[] }>(), {
  preselectIds: () => [],
})
const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void; (e: 'sent'): void }>()

const router = useRouter()
const network = useNetworkStore()
const products = ref<ProductSummary[]>([])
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
const selectableProducts = computed(() => products.value.filter((item) => item.status !== 'ARCHIVED'))
const filteredProducts = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return selectableProducts.value
  return selectableProducts.value.filter((item) =>
    [item.title, item.productNo, item.brand ?? '', item.categoryName ?? ''].some((text) =>
      text.toLowerCase().includes(kw),
    ),
  )
})
const remoteNodes = computed(() => nodes.value.filter((node) => !node.local))
async function load() {
  loading.value = true
  errorText.value = ''
  try {
    await network.loadStatus(true)
    const [page, nodeList] = await Promise.all([
      productApi.list({ page: 0, size: 100 }),
      networkApi.nodes(),
    ])
    products.value = page.items
    nodes.value = nodeList
    const available = new Set(selectableProducts.value.map((item) => item.id))
    selectedIds.value = (props.preselectIds ?? []).filter((id) => available.has(id))
    targetNodeId.value = ''
    note.value = ''
    result.value = null
  } catch (error) {
    errorText.value = error instanceof Error ? error.message : '加载发送信息失败'
  } finally {
    loading.value = false
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) load()
  },
)

async function submit() {
  if (sending.value) return
  if (selectedIds.value.length === 0) {
    ElMessage.warning('请先选择要发送的商品')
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
    result.value = await networkApi.send({
      productIds: selectedIds.value,
      targetNodeId: targetNodeId.value,
      note: note.value.trim() || undefined,
    })
    emit('sent')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '发送失败，请确认目标设备在线')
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
  <el-dialog v-model="visible" width="760px" top="5vh" :close-on-click-modal="false" class="network-dialog">
    <template #header>
      <div class="dlg-head">
        <span class="dlg-icon"><el-icon :size="19"><Promotion /></el-icon></span>
        <div>
          <h3>发送商品到其他设备</h3>
          <p>对端确认前商品只进入隔离收件箱，不会直接写入对方仓库</p>
        </div>
      </div>
    </template>

    <div v-if="errorText" class="dlg-error">{{ errorText }} <el-button text size="small" @click="load">重试</el-button></div>

    <div v-else-if="result" class="sent-result">
      <span class="sent-mark">✓</span>
      <h4>{{ result.status === 'DELIVERED' ? '商品已送达对方收件箱' : result.status === 'FAILED' ? '发送未送达' : '商品正在发送' }}</h4>
      <p v-if="result.status === 'DELIVERED'">
        已将 {{ result.productCount }} 个商品发送至「{{ result.targetNodeName }}」的隔离收件箱。
        对方需要在「收到的商品」中确认导入后，才会生成草稿副本进入其商品仓库。
      </p>
      <p v-else-if="result.status === 'FAILED'">
        {{ result.lastError || '目标设备暂时不可达，可在网络与设备的发件记录中查看并重试。' }}
      </p>
      <p v-else>发件记录已创建，后台正在投递，可在「网络与设备」中查看状态。</p>
      <div class="sent-meta">
        <span>目标：{{ result.targetNodeName }}（{{ result.targetNodeCode }}）</span>
        <span>商品：{{ result.productTitles.join('、') }}</span>
      </div>
    </div>

    <div v-else v-loading="loading" class="dlg-body">
      <section class="dlg-section">
        <div class="sec-head">
          <strong><span>1</span>选择商品</strong>
          <span class="sec-hint">已选 {{ selectedIds.length }} 件 · 归档商品不可发送</span>
        </div>
        <div class="product-filter">
          <el-input v-model="keyword" size="small" clearable placeholder="筛选标题、商品编号、分类或品牌" />
          <el-button text size="small" :disabled="!filteredProducts.length" @click="selectedIds = filteredProducts.map((item) => item.id)">全选当前结果</el-button>
          <el-button text size="small" :disabled="!selectedIds.length" @click="selectedIds = []">清空</el-button>
        </div>
        <el-checkbox-group v-if="filteredProducts.length" v-model="selectedIds" class="product-options">
          <el-checkbox v-for="item in filteredProducts" :key="item.id" :value="item.id" class="product-option">
            <span class="option-title">{{ item.title }}</span>
            <span class="option-meta">{{ item.productNo }} · {{ item.status === 'READY' ? '可发布' : '草稿' }} · {{ item.skuCount }} 个 SKU</span>
          </el-checkbox>
        </el-checkbox-group>
        <div v-else class="option-empty"><el-icon><Goods /></el-icon>{{ loading ? '正在载入商品…' : '没有符合条件的可发送商品' }}</div>
      </section>

      <section class="dlg-section">
        <div class="sec-head">
          <strong><span>2</span>接收设备</strong>
          <span class="sec-hint">仅可发送到其他已信任设备</span>
        </div>
        <div v-if="remoteNodes.length" class="node-options">
          <button
            v-for="node in remoteNodes"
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
        <div v-else class="option-empty"><el-icon><Connection /></el-icon>当前网络中没有其他已信任设备，请先到「网络与设备」邀请并同步设备。</div>
      </section>

      <section class="dlg-section">
        <div class="sec-head">
          <strong><span>3</span>给对方的留言（可选）</strong>
          <span class="sec-hint">{{ note.length }}/500</span>
        </div>
        <el-input v-model="note" type="textarea" :rows="2" maxlength="500" placeholder="例如：这批新品请先核对图片和价格，确认后再上架到本店" />
      </section>

      <div class="dlg-tip">
        将发送所选商品的字段、SKU、平台规格、主图/细节图和宣传视频的签名快照。接收方导入后会得到本机草稿副本，不会覆盖已存在商品，也不会自动上架。请仅发送你有权共享的商品资料。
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
          发送 {{ selectedIds.length || '' }} 件商品
        </el-button>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
.dlg-head { display: flex; align-items: flex-start; gap: 11px; }
.dlg-icon { display: flex; align-items: center; justify-content: center; flex: 0 0 36px; width: 36px; height: 36px; border-radius: 11px; color: #4f46e5; background: #eef2ff; }
.dlg-head h3 { margin: 1px 0 0; font-size: 17px; color: #111827; }
.dlg-head p { margin: 4px 0 0; font-size: 12px; color: #64748b; }
.dlg-body { max-height: 62vh; overflow-y: auto; padding-right: 4px; }
.dlg-section { margin-bottom: 17px; }
.sec-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 9px; }
.sec-head strong { display: inline-flex; align-items: center; gap: 7px; font-size: 13px; color: #1e293b; }
.sec-head strong span { display: inline-flex; align-items: center; justify-content: center; width: 18px; height: 18px; font-size: 10px; color: #4f46e5; background: #eef2ff; border-radius: 50%; }
.sec-hint { font-size: 11px; color: #94a3b8; }
.product-filter { display: flex; align-items: center; gap: 6px; margin-bottom: 8px; }
.product-filter .el-input { max-width: 330px; }
.product-options { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; max-height: 190px; overflow-y: auto; padding: 2px; }
.product-option { height: auto !important; width: 100%; margin: 0 !important; padding: 9px 10px; border: 1px solid #e8ecf4; border-radius: 10px; background: #fff; align-items: flex-start !important; }
.product-option.is-checked { border-color: #a5b4fc; background: #f5f7ff; }
.product-option :deep(.el-checkbox__input) { margin-top: 2px; }
.product-option :deep(.el-checkbox__label) { display: flex; flex-direction: column; gap: 2px; min-width: 0; white-space: normal; line-height: 1.45; color: #334155; }
.option-title { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 12.5px; font-weight: 600; color: #1e293b; }
.option-meta { font-size: 11px; color: #94a3b8; }
.node-options { display: flex; flex-direction: column; gap: 8px; }
.node-option { display: flex; align-items: center; gap: 10px; width: 100%; padding: 10px 12px; text-align: left; border: 1px solid #e8ecf4; border-radius: 11px; background: #fff; cursor: pointer; transition: all .15s; }
.node-option:hover { border-color: #c7d2fe; background: #fafbff; }
.node-option.active { border-color: #818cf8; background: #f5f7ff; box-shadow: 0 0 0 2px rgba(99, 102, 241, .1); }
.node-radio { flex: 0 0 15px; width: 15px; height: 15px; border-radius: 50%; border: 1.5px solid #cbd5e1; background: #fff; }
.node-option.active .node-radio { border: 4px solid #4f46e5; }
.node-main { display: flex; flex-direction: column; gap: 3px; }
.node-main strong { font-size: 12.5px; color: #1e293b; }
.node-main small { margin-left: 5px; padding: 2px 6px; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 10px; color: #4338ca; background: #eef2ff; border-radius: 4px; }
.node-main span { font-size: 11px; color: #94a3b8; }
.option-empty { display: flex; align-items: center; gap: 8px; padding: 18px; font-size: 12px; color: #94a3b8; background: #f8fafc; border: 1px dashed #e2e8f0; border-radius: 10px; }
.dlg-tip { padding: 10px 12px; font-size: 11.5px; line-height: 1.75; color: #6366f1; background: #f5f7ff; border: 1px solid #e0e7ff; border-radius: 10px; }
.dlg-error { padding: 30px 16px; text-align: center; font-size: 13px; color: #dc2626; }
.sent-result { padding: 22px 18px 12px; text-align: center; }
.sent-mark { display: inline-flex; align-items: center; justify-content: center; width: 48px; height: 48px; border-radius: 50%; font-size: 22px; color: #059669; background: #d1fae5; }
.sent-result h4 { margin: 12px 0 7px; font-size: 17px; color: #1e293b; }
.sent-result p { max-width: 560px; margin: 0 auto; font-size: 12.5px; line-height: 1.85; color: #64748b; }
.sent-meta { display: flex; flex-direction: column; gap: 4px; margin: 14px auto 0; padding: 10px 14px; font-size: 12px; color: #475569; background: #f8fafc; border: 1px solid #eef2f7; border-radius: 10px; text-align: left; }
@media (max-width: 700px) { .product-options { grid-template-columns: 1fr; } }
</style>
