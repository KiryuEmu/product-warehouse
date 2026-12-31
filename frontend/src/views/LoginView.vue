<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import type { Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import {
  ArrowRight,
  Box,
  Connection,
  Goods,
  Lock,
  Right,
  SwitchButton,
  User,
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useNetworkStore } from '@/stores/network'
import { networkApi, type NetworkDirectoryUser } from '@/api/network'
import type { LoginPayload } from '@/api/types'
import { roleLabel } from '@/utils/dict'

interface Feature {
  icon: Component
  title: string
  desc: string
}

const features: Feature[] = [
  { icon: Goods, title: '统一商品仓库', desc: '标题、图片、分类、SKU、价格与库存集中维护，资料一处更新。' },
  { icon: Connection, title: '多平台适配与官方采集', desc: '抖音 / 微信 / 快手共用一套适配 SPI，支持官方商城主页与商品链接采集。' },
  { icon: Lock, title: '逐级开户与汇报链', desc: '管理员 → 主管 → 组长 → 组员，仅直属上级可创建下级，数据范围沿汇报链自动生效。' },
  { icon: SwitchButton, title: '局域网协作 · 签名投递', desc: '每台设备独立认证，mTLS 1.3 互信；跨设备开户与商品投递由对端确认后导入草稿。' },
]

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const network = useNetworkStore()

const formRef = ref<FormInstance>()
const loading = ref(false)
const networkMode = computed(() => network.enabled && network.initialized)
const directory = ref<NetworkDirectoryUser[]>([])
const directoryLoading = ref(false)
const directoryError = ref('')
const accounts = computed(() => directory.value.filter((account) => account.status === 'ACTIVE'))
const form = reactive<LoginPayload>({
  username: '',
  password: '',
})

const rules: FormRules<LoginPayload> = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

async function submit() {
  if (loading.value) return
  const loginName = form.username.trim()
  if (networkMode.value && !loginName.includes('@')) {
    ElMessage.warning('网络模式下请使用「用户名@节点码」登录')
    return
  }
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  try {
    const user = await auth.login({ username: loginName, password: form.password })
    ElMessage.success(`欢迎回来，${user.displayName}`)
    const raw = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    const target = raw.startsWith('/') && !raw.startsWith('//') ? raw : '/dashboard'
    await router.replace(target)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '登录失败，请检查账号或密码')
  } finally {
    loading.value = false
  }
}

function accountLogin(account: NetworkDirectoryUser): string {
  const handle = account.handle.trim().toLowerCase()
  // 目录中的 handle 可能已经是完整的「用户名@节点码」，避免重复拼接节点码
  return handle.includes('@') ? handle : `${handle}@${account.homeNodeCode.toLowerCase()}`
}

function accountTone(role: string): { background: string; color: string } {
  const tones: Record<string, { background: string; color: string }> = {
    ADMIN: { background: '#eef2ff', color: '#4338ca' },
    SUPERVISOR: { background: '#ecfeff', color: '#0e7490' },
    TEAM_LEAD: { background: '#fef3c7', color: '#b45309' },
    MEMBER: { background: '#dcfce7', color: '#15803d' },
  }
  return tones[role] ?? { background: '#f1f5f9', color: '#475569' }
}

async function loadDirectory(silent = false) {
  if (!silent) directoryLoading.value = true
  directoryError.value = ''
  try {
    directory.value = await networkApi.directory()
  } catch (error) {
    directoryError.value = error instanceof Error ? error.message : '读取网络账号目录失败'
  } finally {
    directoryLoading.value = false
  }
}

async function fillNetworkAccount(account: NetworkDirectoryUser) {
  if (loading.value || account.status !== 'ACTIVE') return
  form.username = accountLogin(account)
  form.password = ''
  await formRef.value?.clearValidate()
}

onMounted(async () => {
  if (!networkMode.value) return
  const preset = typeof route.query.username === 'string' ? route.query.username.trim() : ''
  form.username = preset.toLowerCase()
  form.password = ''
  await loadDirectory()
})
</script>

<template>
  <div class="login-page">
    <div class="bg-glow glow-a"></div>
    <div class="bg-glow glow-b"></div>

    <div class="login-shell">
      <section class="hero">
        <div class="hero-top">
          <div class="hero-brand">
            <div class="hero-logo"><el-icon :size="20"><Box /></el-icon></div>
            <span>产品仓库&nbsp;·&nbsp;PRODUCT WAREHOUSE</span>
          </div>
        </div>

        <div class="hero-body">
      <div class="hero-chip">{{ networkMode ? '局域网协作版 v0.24.1' : '多平台商品中台 · 基础模板 v0.24.1' }}</div>
          <h1>把分散的商品资料，<br /><span>变成可执行的发布任务。</span></h1>
          <p class="hero-lead">
            统一沉淀抖音小店、微信小店与快手小店的商品信息；上级可以逐级开户并把商品下发给下辖成员，让选品、上架、下架有序流转。
          </p>
          <ul class="hero-points">
            <li v-for="feature in features" :key="feature.title">
              <span class="point-icon"><el-icon :size="16"><component :is="feature.icon" /></el-icon></span>
              <div>
                <strong>{{ feature.title }}</strong>
                <span>{{ feature.desc }}</span>
              </div>
            </li>
          </ul>
        </div>

        <div class="hero-foot">
          <div class="hero-stat"><strong>100–500</strong><span>设计用户规模</span></div>
          <div class="hero-stat"><strong>3</strong><span>平台适配器</span></div>
          <div class="hero-stat"><strong>4</strong><span>级账号体系</span></div>
        </div>
      </section>

      <section class="login-panel">
        <div class="panel-head">
          <h2>欢迎登录</h2>
          <p v-if="networkMode">账号由本机或同网络设备的管理员逐级创建；请使用「用户名@节点码」与密码登录。</p>
          <p v-else>请输入账号和密码进入管理后台；初始管理员账号为 admin</p>
        </div>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          @submit.prevent="submit"
        >
          <el-form-item :label="networkMode ? '账号（用户名@节点码）' : '用户名'" prop="username">
            <el-input
              v-model="form.username"
              :placeholder="networkMode ? '例如：admin@HQ01' : '请输入用户名'"
              autocomplete="username"
              :prefix-icon="User"
              clearable
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="请输入密码"
              autocomplete="current-password"
              :prefix-icon="Lock"
              show-password
              @keyup.enter="submit"
            />
          </el-form-item>
          <el-button
            class="login-btn"
            type="primary"
            size="large"
            :loading="loading"
            native-type="submit"
            @click.prevent="submit"
          >
            <span>进入系统</span>
            <el-icon v-if="!loading"><Right /></el-icon>
          </el-button>
        </el-form>

        <div v-if="networkMode" class="demo-block network-accounts">
          <div class="demo-title">
            <span>网络账号 · 点击填入</span>
            <span class="demo-pwd">{{ network.networkName || '局域网' }} · {{ network.nodeCode }}</span>
          </div>
          <div v-if="directoryLoading" class="directory-state">正在通过本机认证助手读取网络账号目录…</div>
          <div v-else-if="directoryError" class="directory-state error">
            {{ directoryError }}
            <el-button text size="small" @click="loadDirectory()">重试</el-button>
          </div>
          <div v-else-if="accounts.length" class="demo-grid">
            <button
              v-for="account in accounts"
              :key="accountLogin(account)"
              type="button"
              class="demo-card"
              :class="{ active: form.username.toLowerCase() === accountLogin(account) }"
              :disabled="loading"
              @click="fillNetworkAccount(account)"
            >
              <span class="demo-avatar" :style="accountTone(account.role)">
                {{ (account.displayName || account.handle).slice(0, 1) }}
              </span>
              <span class="demo-meta">
                <strong>{{ account.displayName || account.handle }} <em>{{ roleLabel(account.role) }}</em></strong>
                <small>{{ accountLogin(account) }} · {{ account.homeNodeName }}</small>
              </span>
              <el-icon class="demo-go"><ArrowRight /></el-icon>
            </button>
          </div>
          <div v-else class="directory-state">网络目录中暂无可用账号，请由管理员先创建账号并同步。</div>
          <p class="demo-tip">点击账号只填入登录名，不填充密码；密码由账号所属节点校验，跨设备登录需要所属节点在线。</p>
        </div>

        <div v-if="networkMode" class="network-banner">
          <span class="network-banner-icon"><el-icon :size="16"><Connection /></el-icon></span>
          <div>
            <strong>{{ network.networkName }} · {{ network.nodeName }}（{{ network.nodeCode }}）</strong>
            <span>当前设备已加入局域网 · 设备 {{ network.nodeCount }} 台 · 账号 {{ network.accountCount }} 个</span>
          </div>
          <el-button text size="small" :loading="directoryLoading" @click="loadDirectory()">刷新账号</el-button>
        </div>

        <div class="tech-line">
          <span>Vue 3</span><i></i><span>Spring Boot 3</span><i></i><span>{{ networkMode ? 'mTLS 1.3' : 'PostgreSQL 16' }}</span>
        </div>
      </section>
    </div>

    <p class="copyright">
      {{ networkMode ? '产品仓库管理系统 · PW-LAN 局域网协作 · mTLS 1.3 设备互信 · 跨设备登录与商品签收' : '产品仓库管理系统 · RBAC + 汇报链数据范围已启用 · 逐级开户与商品下发 · 已配置凭据的微信小店走官方 API，其他平台为 MOCK' }}
    </p>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 32px 20px;
  overflow: hidden;
  background:
    radial-gradient(circle at 12% 16%, #e0e7ff 0, transparent 42%),
    radial-gradient(circle at 88% 82%, #dbeafe 0, transparent 40%),
    #f4f6fb;
}
.bg-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
  opacity: 0.6;
  pointer-events: none;
}
.glow-a {
  width: 420px;
  height: 420px;
  top: -140px;
  left: -120px;
  background: #c7d2fe;
}
.glow-b {
  width: 380px;
  height: 380px;
  bottom: -140px;
  right: -80px;
  background: #bae6fd;
}

.login-shell {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: 1.06fr 0.94fr;
  width: 100%;
  max-width: 1120px;
  min-height: 656px;
  background: #fff;
  border-radius: 28px;
  overflow: hidden;
  box-shadow: 0 44px 90px -36px rgba(15, 23, 42, 0.42), 0 4px 16px rgba(15, 23, 42, 0.04);
}

.hero {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 34px 40px 30px;
  color: #fff;
  overflow: hidden;
  isolation: isolate;
  background:
    radial-gradient(460px 320px at 108% -6%, rgba(103, 232, 249, 0.3), transparent 68%),
    radial-gradient(420px 360px at -12% 108%, rgba(129, 140, 248, 0.45), transparent 70%),
    linear-gradient(150deg, #17153f 0%, #272268 46%, #3b34a8 100%);
}
.hero::before {
  content: '';
  position: absolute;
  right: -120px;
  bottom: 42px;
  width: 320px;
  height: 320px;
  border-radius: 50%;
  border: 1px solid rgba(255, 255, 255, 0.1);
  box-shadow: 0 0 0 42px rgba(255, 255, 255, 0.03), 0 0 0 90px rgba(255, 255, 255, 0.025);
  z-index: -1;
}
.hero::after {
  content: '';
  position: absolute;
  inset: 0;
  background-image: radial-gradient(rgba(255, 255, 255, 0.11) 1px, transparent 1px);
  background-size: 26px 26px;
  mask-image: linear-gradient(160deg, rgba(0, 0, 0, 0.55), transparent 62%);
  -webkit-mask-image: linear-gradient(160deg, rgba(0, 0, 0, 0.55), transparent 62%);
  z-index: -1;
  opacity: 0.5;
}
.hero-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.14em;
  color: #c7d2fe;
  white-space: nowrap;
}
.hero-logo {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  color: #fff;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.2);
}
.hero-body {
  margin: auto 0;
  padding: 30px 0 26px;
}
.hero-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  font-size: 11.5px;
  font-weight: 500;
  letter-spacing: 0.03em;
  color: #e0e7ff;
  background: rgba(255, 255, 255, 0.09);
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: 999px;
}
.hero h1 {
  margin: 20px 0 16px;
  font-size: clamp(28px, 3vw, 38px);
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: -0.02em;
  color: #fff;
}
.hero h1 span {
  background: linear-gradient(92deg, #c7d2fe 0%, #93c5fd 45%, #67e8f9 100%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.hero-lead {
  max-width: 450px;
  margin-bottom: 28px;
  font-size: 13.5px;
  line-height: 1.85;
  color: #c7d2fe;
}
.hero-points {
  display: grid;
  gap: 14px;
  margin: 0;
  padding: 0;
  list-style: none;
  max-width: 470px;
}
.hero-points li {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}
.point-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 34px;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  color: #c7d2fe;
  background: rgba(255, 255, 255, 0.09);
  border: 1px solid rgba(255, 255, 255, 0.14);
}
.hero-points div {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.hero-points strong {
  font-size: 13.5px;
  font-weight: 600;
  color: #f1f5f9;
  line-height: 1.4;
}
.hero-points div span {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.65;
  color: #a5b4fc;
}
.hero-foot {
  display: flex;
  gap: 34px;
  padding-top: 20px;
  border-top: 1px solid rgba(255, 255, 255, 0.13);
}
.hero-stat {
  display: flex;
  flex-direction: column;
}
.hero-stat strong {
  font-size: 21px;
  font-weight: 700;
  letter-spacing: -0.01em;
  color: #fff;
}
.hero-stat span {
  margin-top: 2px;
  font-size: 11px;
  letter-spacing: 0.04em;
  color: #a5b4fc;
}

.login-panel {
  display: flex;
  flex-direction: column;
  padding: 42px 42px 30px;
  background: #fff;
}
.panel-head h2 {
  margin: 0 0 8px;
  font-size: 25px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--pw-text);
}
.panel-head p {
  margin: 0 0 24px;
  font-size: 13px;
  color: var(--pw-muted);
}
.login-panel :deep(.el-form-item__label) {
  font-size: 12.5px;
  font-weight: 600;
  color: #475569;
  margin-bottom: 4px;
}
.login-panel :deep(.el-input__wrapper) {
  padding: 4px 14px;
  border-radius: 12px;
  background: #f8fafc;
  box-shadow: 0 0 0 1px #e2e8f0 inset;
  min-height: 46px;
}
.login-panel :deep(.el-input__wrapper.is-focus) {
  background: #fff;
  box-shadow: 0 0 0 1px var(--pw-primary) inset, 0 0 0 4px rgba(79, 70, 229, 0.1);
}
.login-btn {
  width: 100%;
  height: 46px;
  margin-top: 4px;
  border-radius: 12px;
  font-size: 14.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
}
.login-btn :deep(span) {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.demo-block {
  margin-top: 24px;
  padding: 16px 14px 12px;
  background: #f8fafc;
  border: 1px solid #eef2f7;
  border-radius: 16px;
}
.demo-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12px;
  font-weight: 600;
  color: #475569;
}
.demo-pwd {
  padding: 3px 8px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  font-weight: 500;
  color: #64748b;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 6px;
}
.demo-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  margin-top: 12px;
}
.demo-card {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  padding: 8px 9px;
  font: inherit;
  color: inherit;
  text-align: left;
  cursor: pointer;
  background: #fff;
  border: 1px solid #e8ecf3;
  border-radius: 12px;
  transition: border-color 0.18s ease, box-shadow 0.18s ease, transform 0.18s ease;
}
.demo-card:hover:not(:disabled) {
  border-color: #a5b4fc;
  box-shadow: 0 8px 18px -12px rgba(79, 70, 229, 0.55);
  transform: translateY(-1px);
}
.demo-card.active {
  border-color: #4f46e5;
  background: #f5f5ff;
}
.demo-card:disabled {
  opacity: 0.65;
  cursor: wait;
}
.demo-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 30px;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  font-size: 12px;
  font-weight: 700;
}
.demo-meta {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}
.demo-meta strong {
  font-size: 12.5px;
  font-weight: 600;
  color: #1e293b;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.demo-meta em {
  margin-left: 2px;
  font-style: normal;
  font-size: 10px;
  font-weight: 500;
  color: #6366f1;
}
.demo-meta small {
  margin-top: 1px;
  font-size: 10.5px;
  color: #94a3b8;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.demo-go {
  flex-shrink: 0;
  font-size: 12px;
  color: #cbd5e1;
  transition: color 0.18s ease, transform 0.18s ease;
}
.demo-card:hover .demo-go {
  color: #4f46e5;
  transform: translateX(2px);
}
.demo-tip {
  margin: 11px 0 0;
  font-size: 11.5px;
  line-height: 1.6;
  color: #94a3b8;
}
.network-accounts .demo-grid {
  max-height: 204px;
  overflow-y: auto;
  padding: 2px;
}
.directory-state {
  margin-top: 11px;
  padding: 16px 12px;
  font-size: 12px;
  line-height: 1.7;
  color: #64748b;
  text-align: center;
  background: #fff;
  border: 1px dashed #dbe3ef;
  border-radius: 11px;
}
.directory-state.error {
  color: #b45309;
  background: #fffbeb;
  border-color: #fde68a;
}
.network-banner {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-top: 13px;
  padding: 9px 11px;
  background: #eef2ff;
  border: 1px solid #dfe5ff;
  border-radius: 12px;
}
.network-banner-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 28px;
  width: 28px;
  height: 28px;
  color: #4338ca;
  background: #fff;
  border-radius: 8px;
}
.network-banner div {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}
.network-banner strong {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 11.5px;
  font-weight: 600;
  color: #3730a3;
}
.network-banner div span {
  margin-top: 1px;
  font-size: 10.5px;
  color: #6366f1;
}

.tech-line {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: auto;
  padding-top: 22px;
  font-size: 11.5px;
  letter-spacing: 0.02em;
  color: #94a3b8;
}
.tech-line i {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: #cbd5e1;
}
.copyright {
  position: relative;
  z-index: 1;
  margin: 18px 0 0;
  font-size: 12px;
  color: #94a3b8;
  text-align: center;
}

@media (max-width: 980px) {
  .login-shell {
    grid-template-columns: 1fr;
    max-width: 520px;
    min-height: auto;
  }
  .hero {
    padding: 26px 28px 22px;
  }
  .hero-body {
    padding: 22px 0 8px;
  }
  .hero-points,
  .hero-foot {
    display: none;
  }
  .hero h1 {
    margin: 16px 0 10px;
    font-size: 25px;
  }
  .hero-lead {
    margin-bottom: 0;
    font-size: 12.5px;
  }
  .login-panel {
    padding: 26px 28px 24px;
  }
  .panel-head h2 {
    font-size: 22px;
  }
  .panel-head p {
    margin-bottom: 18px;
  }
  .tech-line {
    padding-top: 18px;
  }
}
@media (max-width: 480px) {
  .login-page {
    padding: 16px 14px;
  }
  .login-shell {
    border-radius: 22px;
  }
  .hero {
    padding: 22px 20px 18px;
  }
  .hero-brand {
    white-space: normal;
    font-size: 10.5px;
  }
  .hero h1 {
    font-size: 22px;
  }
  .login-panel {
    padding: 22px 20px 20px;
  }
  .demo-grid {
    grid-template-columns: 1fr;
  }
  .demo-tip {
    display: none;
  }
}
</style>
