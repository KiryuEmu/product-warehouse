<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { InfoFilled, List, Refresh, RefreshRight } from '@element-plus/icons-vue'
import { taskApi } from '@/api/task'
import { useAuthStore } from '@/stores/auth'
import type { Task, TaskStatus, TaskType } from '@/api/types'
import {
  formatDateTime,
  platformLabel,
  taskStatusLabel,
  taskStatusLabels,
  taskStatusTone,
  taskTypeLabel,
  taskTypeLabels,
  taskTypeTone,
} from '@/utils/dict'

const auth = useAuthStore()

const loading = ref(false)
const silentLoading = ref(false)
const items = ref<Task[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const lastUpdated = ref<Date | null>(null)
const retryingId = ref<number | null>(null)

const filters = reactive<{ status: TaskStatus | ''; type: TaskType | '' }>({
  status: '',
  type: '',
})

const statusOptions = (Object.keys(taskStatusLabels) as TaskStatus[]).map((value) => ({
  value,
  label: taskStatusLabels[value],
}))
const typeOptions = (Object.keys(taskTypeLabels) as TaskType[]).map((value) => ({
  value,
  label: taskTypeLabels[value],
}))

const hasActive = computed(() =>
  items.value.some((task) => task.status === 'PENDING' || task.status === 'RUNNING'),
)
const lastUpdatedText = computed(() => {
  if (!lastUpdated.value) return ''
  return lastUpdated.value.toLocaleTimeString('zh-CN', { hour12: false })
})

async function load(silent = false) {
  if (silent) {
    if (silentLoading.value) return
    silentLoading.value = true
  } else {
    loading.value = true
  }
  try {
    const result = await taskApi.list({
      page: page.value - 1,
      size: size.value,
      status: filters.status || undefined,
      type: filters.type || undefined,
    })
    items.value = result.items
    total.value = result.totalElements
    lastUpdated.value = new Date()
  } catch (error) {
    if (!silent) {
      ElMessage.error(error instanceof Error ? error.message : '加载任务列表失败')
    }
  } finally {
    loading.value = false
    silentLoading.value = false
  }
}

function handleSearch() {
  page.value = 1
  void load()
}

function resetFilters() {
  filters.status = ''
  filters.type = ''
  handleSearch()
}

function handleSizeChange() {
  page.value = 1
  void load()
}

async function handleRetry(row: Task) {
  if (retryingId.value !== null) return
  try {
    await ElMessageBox.confirm(
      `确定重试任务「${row.taskNo}」吗？任务将被重置为排队中并立即重新执行。`,
      '重试失败任务',
      { type: 'warning', confirmButtonText: '立即重试', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  retryingId.value = row.id
  try {
    await taskApi.retry(row.id)
    ElMessage.success('任务已重新排队')
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '重试任务失败')
  } finally {
    retryingId.value = null
  }
}

let timer: number | undefined

function stopTimer() {
  if (timer !== undefined) {
    window.clearInterval(timer)
    timer = undefined
  }
}

function startTimer() {
  stopTimer()
  timer = window.setInterval(() => {
    if (document.hidden || loading.value) return
    if (hasActive.value) {
      void load(true)
    }
  }, 4000)
}

onMounted(() => {
  void load()
  startTimer()
})

onBeforeUnmount(() => {
  stopTimer()
})
</script>

<template>
  <div class="tasks-page">
    <div class="page-head">
      <div>
        <h2>发布任务</h2>
        <p>查看每个商品在各目标店铺的上架 / 下架任务；任务由后台工作线程异步执行，列表在有进行中任务时自动刷新。</p>
      </div>
      <div class="page-actions">
        <span v-if="lastUpdatedText" class="updated-at">更新于 {{ lastUpdatedText }}</span>
        <el-button :icon="Refresh" :loading="loading" @click="load()">刷新列表</el-button>
      </div>
    </div>

    <div class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-select
            v-model="filters.status"
            placeholder="全部状态"
            clearable
            style="width: 136px"
            @change="handleSearch"
          >
            <el-option
              v-for="option in statusOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
          <el-select
            v-model="filters.type"
            placeholder="全部类型"
            clearable
            style="width: 124px"
            @change="handleSearch"
          >
            <el-option
              v-for="option in typeOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
          <el-button @click="handleSearch">查询</el-button>
          <el-button text @click="resetFilters">重置</el-button>
        </div>
        <div class="toolbar-right">
          <span v-if="hasActive" class="poll-hint live">
            <span class="pulse"></span>有进行中的任务，每 4 秒自动刷新
          </span>
          <span v-else class="poll-hint">当前列表没有进行中的任务</span>
        </div>
      </div>

      <div class="flow-tip">
        <el-icon :size="15"><InfoFilled /></el-icon>
        <span>
          任务流转：排队中 → 执行中 → 成功 / 失败。平台适配器失败时会按退避策略自动重试，达到最大次数后置为失败，可由具备
          <code>task:retry</code> 权限的成员手动重试。
        </span>
      </div>

      <el-table v-loading="loading || silentLoading" :data="items" row-key="id">
        <el-table-column label="任务编号 / 类型" min-width="206">
          <template #default="{ row }">
            <div class="task-id-cell">
              <el-tag :type="taskTypeTone(row.type)" size="small" effect="light">
                {{ taskTypeLabel(row.type) }}
              </el-tag>
              <span class="mono task-no">{{ row.taskNo }}</span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="商品 / 目标店铺" min-width="220">
          <template #default="{ row }">
            <span class="strong product-title">{{ row.productTitle || `商品 #${row.productId}` }}</span>
            <span class="sub-line">{{ row.shopName }} · {{ platformLabel(row.platform) }}</span>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="104">
          <template #default="{ row }">
            <el-tag :type="taskStatusTone(row.status)" size="small" :effect="row.status === 'RUNNING' ? 'dark' : 'light'">
              {{ taskStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="尝试次数" width="98" align="center">
          <template #default="{ row }">
            <span class="attempts mono">
              <strong :class="{ 'is-failed': row.status === 'FAILED' }">{{ row.attempts }}</strong>
              <span> / {{ row.maxAttempts }}</span>
            </span>
          </template>
        </el-table-column>

        <el-table-column label="结果信息" min-width="230">
          <template #default="{ row }">
            <div class="result-cell">
              <el-tooltip
                v-if="row.resultMessage"
                :content="row.resultMessage"
                placement="top"
                :show-after="250"
              >
                <span class="result-text" :class="{ failed: row.status === 'FAILED' }">{{ row.resultMessage }}</span>
              </el-tooltip>
              <span v-else class="muted">—</span>
              <span v-if="row.platformProductId" class="sub-line mono platform-goods">
                平台商品 ID：{{ row.platformProductId }}
              </span>
              <span v-if="row.status === 'FAILED' && row.nextRunAt" class="sub-line">
                最后调度：{{ formatDateTime(row.finishedAt) }}
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="时间" width="192">
          <template #default="{ row }">
            <span class="time-main">{{ formatDateTime(row.createdAt) }}</span>
            <span class="sub-line">
              {{ row.finishedAt ? `完成 ${formatDateTime(row.finishedAt)}` : row.startedAt ? `开始 ${formatDateTime(row.startedAt)}` : '等待执行' }}
            </span>
          </template>
        </el-table-column>

        <el-table-column v-if="auth.hasPerm('task:retry')" label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'FAILED'"
              link
              type="primary"
              :icon="RefreshRight"
              :loading="retryingId === row.id"
              :disabled="retryingId !== null && retryingId !== row.id"
              @click="handleRetry(row)"
            >
              重试
            </el-button>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>

        <template #empty>
          <div class="empty-block">
            <div class="empty-icon"><el-icon :size="26"><List /></el-icon></div>
            <p>{{ filters.status || filters.type ? '没有符合筛选条件的任务' : '暂无可见任务' }}</p>
            <span class="empty-hint">到「商品仓库」选择商品并点击「发布」，即可在这里跟踪异步上架进度。</span>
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
          @current-change="() => load()"
          @size-change="handleSizeChange"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.updated-at {
  font-size: 12px;
  color: #94a3b8;
  margin-right: 4px;
}
.toolbar {
  margin-bottom: 12px;
}
.poll-hint {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  color: #94a3b8;
  white-space: nowrap;
}
.poll-hint.live {
  color: #4f46e5;
  font-weight: 500;
}
.pulse {
  position: relative;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #6366f1;
}
.pulse::after {
  content: '';
  position: absolute;
  inset: -3px;
  border-radius: 50%;
  border: 1px solid rgba(99, 102, 241, 0.55);
  animation: pulse 1.4s ease-out infinite;
}
@keyframes pulse {
  0% {
    transform: scale(0.7);
    opacity: 1;
  }
  100% {
    transform: scale(1.5);
    opacity: 0;
  }
}

.flow-tip {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 14px;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #64748b;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 10px;
}
.flow-tip .el-icon {
  flex-shrink: 0;
  margin-top: 3px;
  color: #818cf8;
}
.flow-tip code {
  padding: 1px 5px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  color: #4338ca;
  background: #eef2ff;
  border-radius: 5px;
}

.task-id-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 5px;
}
.task-no {
  font-size: 11.5px;
  color: #64748b;
  letter-spacing: -0.01em;
  white-space: nowrap;
}
.product-title {
  display: block;
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 260px;
}
.attempts {
  font-size: 13px;
  color: #64748b;
}
.attempts strong {
  color: #1e293b;
  font-weight: 600;
}
.attempts strong.is-failed {
  color: #e11d48;
}
.result-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  min-width: 0;
}
.result-text {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 12.5px;
  line-height: 1.55;
  color: #475569;
  word-break: break-word;
}
.result-text.failed {
  color: #be123c;
}
.platform-goods {
  font-size: 10.5px;
  margin-top: 3px;
  color: #94a3b8;
  word-break: break-all;
}
.time-main {
  display: block;
  font-size: 12px;
  color: #475569;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.empty-block {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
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
  margin: 0;
  font-size: 13px;
  color: #64748b;
}
.empty-hint {
  font-size: 12px;
  color: #94a3b8;
}
</style>
