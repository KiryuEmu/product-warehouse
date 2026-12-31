<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { Connection, Key, Lock, Monitor, Plus, User } from '@element-plus/icons-vue'
import { networkApi } from '@/api/network'
import { useNetworkStore } from '@/stores/network'

type Mode = 'init' | 'join'
interface InitForm {
  networkName: string
  nodeName: string
  adminUsername: string
  adminDisplayName: string
  adminPassword: string
  confirmPassword: string
}
interface JoinForm {
  inviteCode: string
  nodeName: string
}

const router = useRouter()
const network = useNetworkStore()
const mode = ref<Mode>('init')
const submitting = ref(false)
const initFormRef = ref<FormInstance>()
const joinFormRef = ref<FormInstance>()

const initForm = reactive<InitForm>({
  networkName: '',
  nodeName: '',
  adminUsername: 'admin',
  adminDisplayName: '',
  adminPassword: '',
  confirmPassword: '',
})
const joinForm = reactive<JoinForm>({ inviteCode: '', nodeName: '' })

const initRules: FormRules<InitForm> = {
  networkName: [{ required: true, message: '请输入网络名称', trigger: 'blur' }],
  nodeName: [{ required: true, message: '请输入这台设备在网络中的名称', trigger: 'blur' }],
  adminUsername: [
    { required: true, message: '请输入管理员用户名', trigger: 'blur' },
    { min: 3, max: 32, message: '用户名长度为 3–32 位', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9._-]+$/, message: '仅支持字母、数字、点、下划线和短横线', trigger: 'blur' },
  ],
  adminDisplayName: [{ required: true, message: '请输入管理员姓名', trigger: 'blur' }],
  adminPassword: [
    { required: true, message: '请设置管理员密码', trigger: 'blur' },
    { min: 8, max: 128, message: '密码长度为 8–128 位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== initForm.adminPassword) callback(new Error('两次输入的密码不一致'))
        else callback()
      },
      trigger: 'blur',
    },
  ],
}
const joinRules: FormRules<JoinForm> = {
  inviteCode: [{ required: true, message: '请粘贴来自管理员的一次性邀请码', trigger: 'blur' }],
  nodeName: [{ required: true, message: '请输入这台设备的名称', trigger: 'blur' }],
}

const status = computed(() => network.status)
const needEnable = computed(() => network.loaded && status.value && !status.value.enabled)
const agentOffline = computed(
  () => network.loaded && status.value?.enabled && !status.value.agentAvailable,
)
const canSetup = computed(
  () =>
    Boolean(status.value?.enabled && status.value?.agentAvailable && !status.value?.initialized),
)
const title = computed(() => (mode.value === 'init' ? '创建新的局域网' : '加入现有局域网'))

onMounted(async () => {
  await network.loadStatus(true)
  if (network.enabled && status.value?.initialized) {
    await router.replace('/login')
  }
})

async function submitInit() {
  if (submitting.value) return
  const valid = await initFormRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const username = initForm.adminUsername.trim().toLowerCase()
    const result = await networkApi.init({
      networkName: initForm.networkName.trim(),
      nodeName: initForm.nodeName.trim(),
      adminUsername: username,
      adminDisplayName: initForm.adminDisplayName.trim(),
      adminPassword: initForm.adminPassword,
    })
    network.applyStatus(result)
    const handle = `${username}@${result.nodeCode.toLowerCase()}`
    ElMessage.success(`网络已建立，管理员账号：${handle}`)
    await router.replace({ path: '/login', query: { username: handle } })
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建网络失败，请检查认证助手日志')
  } finally {
    submitting.value = false
  }
}

async function submitJoin() {
  if (submitting.value) return
  const valid = await joinFormRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const result = await networkApi.join({
      inviteCode: joinForm.inviteCode.trim(),
      nodeName: joinForm.nodeName.trim(),
    })
    network.applyStatus(result)
    ElMessage.success(`已加入「${result.networkName}」，本机节点码 ${result.nodeCode}`)
    await router.replace('/login')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '加入网络失败，请检查邀请码与节点连通性')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="setup-page">
    <div class="setup-glow glow-one"></div>
    <div class="setup-glow glow-two"></div>
    <div class="setup-shell">
      <section class="setup-intro">
        <div class="intro-brand">
          <span class="intro-mark"><el-icon :size="20"><Connection /></el-icon></span>
          <div><strong>PW-LAN</strong><small>局域网交互系统 · 本地优先</small></div>
        </div>
        <div class="intro-copy">
        <span class="intro-chip">PW-LAN v0.24.0 · 首次设置</span>
          <h1>让每台设备，<br />都是同一个网络里的节点。</h1>
          <p>
            首台设备创建网络并成为根节点；其他设备使用一次性邀请码入网。设备之间使用双向证书认证，
            账号保留归属节点，商品只进入对端隔离收件箱，由接收方确认后导入。
          </p>
          <ol class="steps">
            <li class="active"><span>1</span><div><strong>启动认证助手</strong><small>本机管理节点身份、证书与同步目录</small></div></li>
            <li class="active"><span>2</span><div><strong>创建或加入网络</strong><small>首台设备建网，后续设备凭邀请码加入</small></div></li>
            <li><span>3</span><div><strong>登录并开始协作</strong><small>使用 用户名@节点码 登录，跨设备发送商品</small></div></li>
          </ol>
        </div>
        <p class="intro-foot">仅监听你配置的局域网地址；当前模板使用本地签发证书，适合可信内网试用。</p>
      </section>

      <section class="setup-card">
        <div class="card-head">
          <div>
            <h2>{{ needEnable ? '局域网模式尚未启用' : agentOffline ? '认证助手暂时不可用' : title }}</h2>
            <p v-if="canSetup">选择创建新网络，或使用管理员生成的邀请码加入已有网络。</p>
          </div>
          <el-tag v-if="canSetup" round type="primary" effect="plain">本机认证助手运行中</el-tag>
        </div>

        <div v-if="!network.loaded" class="state-box">
          <el-icon class="state-icon loading" :size="30"><Connection /></el-icon>
          <strong>正在读取本机网络状态…</strong>
          <span>正在连接本机后端与 PW-LAN 认证助手</span>
        </div>

        <div v-else-if="needEnable" class="state-box warning">
          <el-icon class="state-icon" :size="30"><Lock /></el-icon>
          <strong>请先在后端启用网络模式</strong>
          <span>
            设置环境变量 <code>APP_NETWORK_ENABLED=true</code> 并启动认证助手后刷新本页。
            未启用时系统以原来的单机模式运行，不受任何影响。
          </span>
          <el-button type="primary" @click="router.replace('/login')">返回单机模式登录</el-button>
        </div>

        <div v-else-if="agentOffline" class="state-box danger">
          <el-icon class="state-icon" :size="30"><Monitor /></el-icon>
          <strong>本机认证助手未连接</strong>
          <span>{{ status?.error || '请确认 auth-agent 已启动，且 agent-control 控制端口可访问。' }}</span>
          <el-button :loading="network.loading" @click="network.loadStatus(true)">重新检测</el-button>
        </div>

        <template v-else-if="canSetup">
          <div class="mode-switch">
            <button type="button" :class="{ active: mode === 'init' }" @click="mode = 'init'">
              <el-icon><Plus /></el-icon>创建新网络
            </button>
            <button type="button" :class="{ active: mode === 'join' }" @click="mode = 'join'">
              <el-icon><Key /></el-icon>使用邀请码加入
            </button>
          </div>

          <el-form
            v-if="mode === 'init'"
            ref="initFormRef"
            :model="initForm"
            :rules="initRules"
            label-position="top"
            class="setup-form"
            @submit.prevent="submitInit"
          >
            <div class="form-row two">
              <el-form-item label="网络名称" prop="networkName">
                <el-input v-model="initForm.networkName" maxlength="80" placeholder="例如：齐步供应链局域网" :prefix-icon="Connection" />
              </el-form-item>
              <el-form-item label="本机设备名称" prop="nodeName">
                <el-input v-model="initForm.nodeName" maxlength="80" placeholder="例如：仓库主机" :prefix-icon="Monitor" />
              </el-form-item>
            </div>
            <div class="form-divider"><span>网络管理员账号</span><small>仅保存在本机认证助手，不随目录同步</small></div>
            <div class="form-row two">
              <el-form-item label="管理员用户名" prop="adminUsername">
                <el-input v-model="initForm.adminUsername" maxlength="32" placeholder="3–32 位字母数字" :prefix-icon="User" />
              </el-form-item>
              <el-form-item label="管理员姓名" prop="adminDisplayName">
                <el-input v-model="initForm.adminDisplayName" maxlength="80" placeholder="显示给网络成员的姓名" />
              </el-form-item>
            </div>
            <div class="form-row two">
              <el-form-item label="管理员密码" prop="adminPassword">
                <el-input v-model="initForm.adminPassword" type="password" show-password maxlength="128" placeholder="至少 8 位" autocomplete="new-password" :prefix-icon="Lock" />
              </el-form-item>
              <el-form-item label="确认密码" prop="confirmPassword">
                <el-input v-model="initForm.confirmPassword" type="password" show-password maxlength="128" placeholder="再次输入管理员密码" autocomplete="new-password" :prefix-icon="Lock" />
              </el-form-item>
            </div>
            <div class="form-note">
              创建后本机会记录根证书、节点身份与管理员凭据。请妥善保管管理员密码；其他设备需要由管理员生成一次性邀请码才能加入。
            </div>
            <el-button class="submit-btn" type="primary" size="large" :loading="submitting" @click="submitInit">
              创建网络并进入登录
            </el-button>
          </el-form>

          <el-form
            v-else
            ref="joinFormRef"
            :model="joinForm"
            :rules="joinRules"
            label-position="top"
            class="setup-form"
            @submit.prevent="submitJoin"
          >
            <el-form-item label="一次性设备邀请码" prop="inviteCode">
              <el-input
                v-model="joinForm.inviteCode"
                type="textarea"
                :rows="4"
                resize="none"
                placeholder="粘贴管理员在「网络与设备」中生成的邀请码"
              />
            </el-form-item>
            <el-form-item label="本机设备名称" prop="nodeName">
              <el-input v-model="joinForm.nodeName" maxlength="80" placeholder="例如：二号仓库电脑" :prefix-icon="Monitor" />
            </el-form-item>
            <div class="form-note">
              邀请码只能使用一次，过期或重复使用都会被拒绝。加入时本机将建立双向证书；登录使用网络账号
              <code>用户名@节点码</code>，密码只会在账号归属节点校验。请确保本机能通过网络地址访问根节点。
            </div>
            <el-button class="submit-btn" type="primary" size="large" :loading="submitting" @click="submitJoin">
              验证邀请码并加入网络
            </el-button>
          </el-form>
        </template>
      </section>
    </div>
  </div>
</template>

<style scoped>
.setup-page {
  position: relative;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 28px 20px;
  overflow: hidden;
  background:
    radial-gradient(circle at 10% 15%, #e0e7ff 0, transparent 42%),
    radial-gradient(circle at 90% 85%, #dbeafe 0, transparent 40%),
    #f4f6fb;
}
.setup-glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
  opacity: 0.55;
  pointer-events: none;
}
.glow-one { width: 420px; height: 420px; top: -150px; left: -120px; background: #c7d2fe; }
.glow-two { width: 380px; height: 380px; bottom: -140px; right: -80px; background: #bae6fd; }
.setup-shell {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: 0.9fr 1.1fr;
  width: 100%;
  max-width: 1160px;
  background: #fff;
  border-radius: 28px;
  overflow: hidden;
  box-shadow: 0 44px 90px -36px rgba(15, 23, 42, 0.42), 0 4px 16px rgba(15, 23, 42, 0.04);
}
.setup-intro {
  display: flex;
  flex-direction: column;
  padding: 34px 38px 28px;
  color: #fff;
  background:
    radial-gradient(460px 320px at 108% -6%, rgba(103, 232, 249, 0.25), transparent 68%),
    radial-gradient(420px 360px at -12% 108%, rgba(129, 140, 248, 0.42), transparent 70%),
    linear-gradient(150deg, #17153f 0%, #272268 46%, #3b34a8 100%);
}
.intro-brand { display: flex; align-items: center; gap: 11px; }
.intro-mark {
  display: flex; align-items: center; justify-content: center; width: 36px; height: 36px;
  border-radius: 11px; color: #fff; background: rgba(255,255,255,.12); border: 1px solid rgba(255,255,255,.2);
}
.intro-brand div { display: flex; flex-direction: column; line-height: 1.25; }
.intro-brand strong { font-size: 14px; letter-spacing: .08em; }
.intro-brand small { margin-top: 3px; font-size: 10.5px; color: #a5b4fc; }
.intro-copy { margin: auto 0; padding: 24px 0 18px; }
.intro-chip {
  display: inline-flex; padding: 5px 11px; border-radius: 999px; font-size: 11.5px;
  color: #e0e7ff; background: rgba(255,255,255,.09); border: 1px solid rgba(255,255,255,.16);
}
.intro-copy h1 { margin: 16px 0 12px; font-size: 31px; line-height: 1.32; letter-spacing: -.02em; }
.intro-copy p { margin: 0; max-width: 430px; font-size: 13px; line-height: 1.85; color: #c7d2fe; }
.steps { display: grid; gap: 12px; margin: 23px 0 0; padding: 0; list-style: none; }
.steps li { display: flex; align-items: flex-start; gap: 11px; opacity: .68; }
.steps li.active { opacity: 1; }
.steps li > span {
  display: flex; align-items: center; justify-content: center; flex: 0 0 25px; width: 25px; height: 25px;
  border-radius: 8px; font-size: 11.5px; font-weight: 700; color: #c7d2fe; background: rgba(255,255,255,.1);
  border: 1px solid rgba(255,255,255,.16);
}
.steps li.active > span { color: #fff; background: rgba(129,140,248,.76); border-color: rgba(199,210,254,.4); }
.steps div { display: flex; flex-direction: column; }
.steps strong { font-size: 13px; font-weight: 600; }
.steps small { margin-top: 2px; font-size: 11.5px; color: #a5b4fc; line-height: 1.55; }
.intro-foot { margin: 0; padding-top: 16px; border-top: 1px solid rgba(255,255,255,.13); font-size: 11px; line-height: 1.65; color: #a5b4fc; }

.setup-card { display: flex; flex-direction: column; padding: 34px 38px 28px; min-width: 0; }
.card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; margin-bottom: 18px; }
.card-head h2 { margin: 0 0 6px; font-size: 24px; font-weight: 700; letter-spacing: -.02em; color: #0f172a; }
.card-head p { margin: 0; font-size: 12.5px; line-height: 1.65; color: #64748b; }
.mode-switch { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; padding: 5px; margin-bottom: 18px; background: #f1f5f9; border-radius: 13px; }
.mode-switch button {
  display: flex; align-items: center; justify-content: center; gap: 6px; min-height: 38px; padding: 0 10px;
  font: inherit; font-size: 13px; font-weight: 600; color: #64748b; background: transparent; border: 1px solid transparent;
  border-radius: 10px; cursor: pointer; transition: all .18s ease;
}
.mode-switch button.active { color: #4338ca; background: #fff; border-color: #e0e7ff; box-shadow: 0 4px 12px -8px rgba(79,70,229,.55); }
.setup-form :deep(.el-form-item) { margin-bottom: 14px; }
.setup-form :deep(.el-form-item__label) { margin-bottom: 3px; font-size: 12px; font-weight: 600; color: #475569; }
.setup-form :deep(.el-input__wrapper) { min-height: 40px; border-radius: 10px; background: #f8fafc; box-shadow: 0 0 0 1px #e2e8f0 inset; }
.setup-form :deep(.el-textarea__inner) { border-radius: 10px; background: #f8fafc; box-shadow: 0 0 0 1px #e2e8f0 inset; font-size: 12px; }
.form-row.two { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
.form-divider { display: flex; align-items: center; gap: 8px; margin: 2px 0 11px; padding-top: 2px; border-top: 1px dashed #e2e8f0; padding-top: 12px; font-size: 12px; font-weight: 600; color: #475569; }
.form-divider small { font-weight: 400; color: #94a3b8; }
.form-note { padding: 10px 12px; margin: 2px 0 15px; font-size: 11.5px; line-height: 1.7; color: #64748b; background: #f8fafc; border: 1px solid #eef2f7; border-radius: 11px; }
.form-note code { padding: 1px 5px; color: #4338ca; background: #eef2ff; border-radius: 4px; }
.submit-btn { width: 100%; min-height: 44px; border-radius: 11px; font-weight: 600; }
.state-box { display: flex; flex-direction: column; align-items: center; gap: 10px; padding: 44px 28px; text-align: center; border: 1px solid #e2e8f0; border-radius: 16px; background: #f8fafc; }
.state-box strong { font-size: 16px; color: #1e293b; }
.state-box span { max-width: 440px; font-size: 12.5px; line-height: 1.8; color: #64748b; }
.state-icon { color: #6366f1; }
.state-icon.loading { animation: spin 1.5s linear infinite; }
.state-box.warning { border-color: #fde68a; background: #fffbeb; }
.state-box.warning .state-icon { color: #d97706; }
.state-box.danger { border-color: #fecaca; background: #fef2f2; }
.state-box.danger .state-icon { color: #dc2626; }
.state-box code { padding: 2px 6px; color: #b45309; background: #fef3c7; border-radius: 5px; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 960px) {
  .setup-shell { grid-template-columns: 1fr; max-width: 620px; }
  .setup-intro { padding: 24px 28px 20px; }
  .intro-copy { padding: 18px 0 4px; }
  .intro-copy h1 { font-size: 25px; }
  .steps, .intro-foot { display: none; }
  .setup-card { padding: 24px 28px; }
}
@media (max-width: 540px) {
  .setup-page { padding: 14px; }
  .setup-intro, .setup-card { padding: 22px 20px; }
  .form-row.two { grid-template-columns: 1fr; gap: 0; }
  .card-head { flex-direction: column; }
}
</style>
