<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { MagicStick, VideoCamera } from '@element-plus/icons-vue'
import { mediaApi } from '@/api/media'
import type { AiGenerateResult } from '@/api/types'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'apply', payload: { kind: 'IMAGE' | 'VIDEO'; url: string }): void
}>()

const form = reactive({
  kind: 'IMAGE' as 'IMAGE' | 'VIDEO',
  prompt: '',
  style: '',
  aspectRatio: '1:1',
})
const loading = ref(false)
const result = ref<AiGenerateResult | null>(null)

function close() {
  if (loading.value) return
  emit('update:modelValue', false)
}

function reset() {
  loading.value = false
  result.value = null
}

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      result.value = null
      if (!form.prompt) {
        form.prompt = '秋冬新品主图：柔和棚拍光线，简约高级感，突出商品质感与保暖卖点'
      }
    }
  },
)

async function generate() {
  if (loading.value) return
  if (!form.prompt.trim()) {
    ElMessage.warning('请描述您想要的图片或视频画面')
    return
  }
  loading.value = true
  try {
    result.value = await mediaApi.aiGenerate({
      kind: form.kind,
      prompt: form.prompt.trim(),
      style: form.style.trim() || undefined,
      aspectRatio: form.kind === 'IMAGE' ? form.aspectRatio : undefined,
    })
    ElMessage.success(form.kind === 'IMAGE' ? '图片已生成' : '演示视频已就绪')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '生成失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

function applyResult() {
  if (!result.value) return
  emit('apply', { kind: result.value.kind, url: result.value.url })
  emit('update:modelValue', false)
  ElMessage.success(result.value.kind === 'IMAGE' ? '已应用到商品主图' : '已应用到宣传视频')
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    title="AI 素材工坊"
    width="min(680px, 94vw)"
    :close-on-click-modal="false"
    :show-close="!loading"
    @update:model-value="close"
    @closed="reset"
  >
    <div class="ai-dialog">
      <div class="ai-intro">
        <div class="ai-badge"><el-icon><MagicStick /></el-icon></div>
        <div>
          <strong>主图海报与宣传视频</strong>
          <p>
            图片默认由内置演示模式生成宣传海报；配置 <code>APP_AI_API_KEY</code> 后改由 OpenAI 兼容的图片模型生成。视频当前使用内置动画演示素材，真实视频生成服务为预留扩展。
          </p>
        </div>
      </div>

      <div class="ai-kind-row">
        <el-radio-group v-model="form.kind" :disabled="loading">
          <el-radio-button value="IMAGE">图片 · 主图海报</el-radio-button>
          <el-radio-button value="VIDEO"><el-icon><VideoCamera /></el-icon> 视频 · 宣传短片</el-radio-button>
        </el-radio-group>
      </div>

      <div class="ai-field">
        <label>画面描述 <span class="req">*</span></label>
        <el-input
          v-model="form.prompt"
          type="textarea"
          :rows="3"
          maxlength="600"
          show-word-limit
          :disabled="loading"
          placeholder="例如：秋季加绒卫衣主图，暖色调，突出面料质感"
        />
      </div>

      <div v-if="form.kind === 'IMAGE'" class="ai-grid">
        <div class="ai-field">
          <label>画面比例</label>
          <el-select v-model="form.aspectRatio" :disabled="loading" style="width: 100%">
            <el-option label="1:1 方形主图" value="1:1" />
            <el-option label="3:4 竖版海报" value="3:4" />
            <el-option label="16:9 横版海报" value="16:9" />
          </el-select>
        </div>
        <div class="ai-field">
          <label>视觉风格（可选）</label>
          <el-input v-model="form.style" maxlength="100" :disabled="loading" placeholder="例如：秋冬暖调 / 极简高级 / 国潮" />
        </div>
      </div>

      <div class="ai-actions">
        <el-button type="primary" :icon="MagicStick" :loading="loading" @click="generate">
          {{ loading ? '正在生成，请稍候…' : form.kind === 'IMAGE' ? '生成图片' : '生成演示视频' }}
        </el-button>
        <span class="ai-tip">视频约占几 MB，上传与生成受网络速度影响</span>
      </div>

      <div v-if="result" class="ai-result">
        <div class="ai-preview">
          <img v-if="result.kind === 'IMAGE'" :src="result.url" alt="AI 生成的宣传海报" />
          <video v-else :src="result.url" controls playsinline preload="metadata"></video>
        </div>
        <div class="ai-result-info">
          <div class="ai-result-head">
            <strong>{{ result.kind === 'IMAGE' ? '图片生成完成' : '演示视频已生成' }}</strong>
            <el-tag size="small" effect="light" :type="result.provider === 'DEMO' ? 'info' : 'success'">
              {{ result.provider === 'DEMO' ? '内置演示模式' : result.provider }}
            </el-tag>
          </div>
          <p>{{ result.message }}</p>
          <p class="ai-prompt">提示词：{{ result.prompt }}</p>
          <el-button type="primary" plain size="small" @click="applyResult">
            应用到商品{{ result.kind === 'IMAGE' ? '主图' : '宣传视频' }}
          </el-button>
        </div>
      </div>
    </div>
    <template #footer>
      <el-button :disabled="loading" @click="close">关闭</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.ai-dialog { display: flex; flex-direction: column; gap: 14px; }
.ai-intro {
  display: flex; gap: 12px; align-items: flex-start;
  padding: 12px 14px; border-radius: 12px;
  background: linear-gradient(135deg, #f5f3ff 0%, #eef2ff 100%);
  border: 1px solid #e4e0ff;
}
.ai-badge {
  flex: 0 0 auto; width: 38px; height: 38px; border-radius: 11px;
  display: flex; align-items: center; justify-content: center;
  background: #4f46e5; color: #fff; font-size: 19px;
}
.ai-intro strong { font-size: 13px; color: #1e1b4b; }
.ai-intro p { margin: 4px 0 0; font-size: 12px; line-height: 1.7; color: #5b6478; }
.ai-intro code { font-family: ui-monospace, Menlo, Consolas, monospace; font-size: 11px; color: #4338ca; }
.ai-field { display: flex; flex-direction: column; gap: 6px; min-width: 0; }
.ai-field label { font-size: 12px; font-weight: 600; color: #475569; }
.ai-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.req { color: #f43f5e; }
.ai-actions { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.ai-tip { font-size: 11.5px; color: #94a3b8; }
.ai-result {
  display: grid; grid-template-columns: 170px 1fr; gap: 16px;
  padding: 12px; border: 1px solid #e8edfb; border-radius: 14px; background: #fafbff;
}
.ai-preview {
  width: 170px; height: 170px; border-radius: 11px; overflow: hidden;
  background: #eef2ff; display: flex; align-items: center; justify-content: center;
}
.ai-preview img, .ai-preview video { width: 100%; height: 100%; object-fit: cover; display: block; }
.ai-result-info { display: flex; flex-direction: column; gap: 7px; min-width: 0; }
.ai-result-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.ai-result-head strong { font-size: 13px; color: #0f172a; }
.ai-result-info p { margin: 0; font-size: 12px; line-height: 1.65; color: #64748b; }
.ai-result-info .ai-prompt { word-break: break-all; color: #94a3b8; font-size: 11.5px; }
.ai-result-info .el-button { align-self: flex-start; margin-top: auto; }
@media (max-width: 620px) {
  .ai-result { grid-template-columns: 1fr; }
  .ai-grid { grid-template-columns: 1fr; }
}
</style>
