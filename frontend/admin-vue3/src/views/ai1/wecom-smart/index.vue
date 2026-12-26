<template>
  <ContentWrap>
    <el-alert title="在企业微信中创建智能机器人，选择 API 模式和使用长连接，再填写 Bot ID、Secret 并绑定 Agent。支持文字单聊和群内 @机器人提问。" type="info" :closable="false" show-icon class="mb-20px" />
    <el-form ref="formRef" v-loading="loading" :model="form" :rules="rules" label-width="150px" class="max-w-800px">
      <el-form-item label="机器人名称" prop="name"><el-input v-model="form.name" maxlength="100" /></el-form-item>
      <el-form-item label="Bot ID" prop="botId"><el-input v-model="form.botId" placeholder="从企业微信智能机器人的 API 配置复制" maxlength="128" /></el-form-item>
      <el-form-item label="Secret" prop="secret">
        <el-input v-model="form.secret" type="password" show-password autocomplete="new-password" :placeholder="secretConfigured ? '已保存，留空保留；修改 Bot ID 时需重新填写' : '请输入长连接 Secret'" />
        <div class="help">Secret 加密保存，不会回显。使用长连接无需配置公网回调地址。</div>
      </el-form-item>
      <el-form-item label="绑定 Agent" prop="agentId"><AgentSelect v-model="form.agentId" :status="0" :admin="false" /></el-form-item>
      <el-form-item label="启用 / 自动连接"><el-switch v-model="form.enabled" /><div class="help">启用并保存后建立连接，后端重启时也会自动连接。</div></el-form-item>
      <el-form-item>
        <el-button v-hasPermi="['ai1:wecom-smart:update']" type="primary" :loading="saving" @click="save">保存配置</el-button>
        <el-button v-hasPermi="['ai1:wecom-smart:update']" :disabled="!secretConfigured" :loading="operating" @click="connect">连接 / 重连</el-button>
        <el-button v-hasPermi="['ai1:wecom-smart:update']" :disabled="!secretConfigured" :loading="operating" @click="disconnect">断开并停用</el-button>
        <div class="help">连接操作使用已保存的配置，修改字段后请先保存。</div>
      </el-form-item>
      <el-form-item label="连接状态">
        <el-tag :type="status.state === 'CONNECTED' ? 'success' : 'info'">{{ statusLabels[status.state] || status.state }}</el-tag>
        <el-button link class="ml-12px" @click="refreshStatus">刷新状态</el-button>
        <div v-if="status.message" class="help">{{ status.message }}</div>
      </el-form-item>
      <el-form-item v-if="status.lastUserId" label="最近企微成员 ID"><span>{{ status.lastUserId }}</span><el-button link type="primary" class="ml-12px" @click="binding.wecomUserId = status.lastUserId">填入下方绑定</el-button></el-form-item>
    </el-form>
  </ContentWrap>
  <ContentWrap title="企微成员与项目账号绑定">
    <el-alert title="成员必须绑定同一租户下的项目账号才能使用 Agent；账号需启用且有该 Agent 的使用权限。每位成员的单聊和群聊上下文分别保存。" type="info" :closable="false" class="mb-20px" />
    <el-form ref="bindingRef" :model="binding" :rules="bindingRules" inline>
      <el-form-item label="企微成员 ID" prop="wecomUserId"><el-input v-model="binding.wecomUserId" maxlength="128" placeholder="成员 userid，首次发消息后可在上方查看" class="!w-320px" /></el-form-item>
      <el-form-item label="项目账号" prop="userId"><el-select v-model="binding.userId" filterable placeholder="请选择项目账号" class="!w-240px"><el-option v-for="user in users" :key="user.id" :value="user.id" :label="`${user.nickname || user.username}（${user.id}）`" /></el-select></el-form-item>
      <el-form-item><el-button v-hasPermi="['ai1:wecom-smart:update']" type="primary" :loading="bindingSaving" @click="saveBinding">保存绑定</el-button></el-form-item>
    </el-form>
    <el-table :data="bindings" border>
      <el-table-column prop="wecomUserId" label="企微成员 ID" />
      <el-table-column prop="nickname" label="项目账号昵称" />
      <el-table-column prop="userId" label="项目账号 ID" width="140" />
      <el-table-column label="操作" width="100"><template #default="{ row }"><el-button v-hasPermi="['ai1:wecom-smart:update']" link type="danger" @click="removeBinding(row)">解除绑定</el-button></template></el-table-column>
    </el-table>
    <div class="help mt-12px">在企微发送 /clear 可开启新的对话上下文。需要多人使用私有 Agent 时，请先在 Agent 管理中配置适用的共享范围。</div>
  </ContentWrap>
</template>
<script setup lang="ts">
import AgentSelect from '@/views/ai1/agent/components/AgentSelect.vue'
import { WecomSmartApi, type SmartBinding, type SmartStatus } from '@/api/ai1/wecom-smart'
import { getSimpleUserList } from '@/api/system/user'

defineOptions({ name: 'AiWecomSmartConfig' })
const message = useMessage()
const formRef = ref()
const bindingRef = ref()
const loading = ref(false)
const saving = ref(false)
const operating = ref(false)
const bindingSaving = ref(false)
const secretConfigured = ref(false)
const form = reactive({ name: 'AI-Admin 智能机器人', botId: '', secret: '', agentId: undefined as number | undefined, enabled: false })
const status = reactive<SmartStatus>({ state: 'STOPPED', message: '', lastUserId: '' })
const statusLabels: Record<string, string> = { STOPPED: '未连接', CONNECTING: '连接中', AUTHENTICATING: '认证中', CONNECTED: '已连接', AUTH_FAILED: '认证失败', CONFLICT: '被其他连接接管', RECONNECTING: '重连中', WAITING: '等待连接' }
const bindings = ref<SmartBinding[]>([])
const users = ref<Array<{ id: number; nickname?: string; username?: string }>>([])
const binding = reactive({ wecomUserId: '', userId: undefined as number | undefined })
const rules = {
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }],
  botId: [{ required: true, message: '请输入 Bot ID', trigger: 'blur' }],
  agentId: [{ required: true, message: '请选择 Agent', trigger: 'change' }],
  secret: [{ validator: (_r: unknown, value: string, callback: (error?: Error) => void) => callback(!secretConfigured.value && !value.trim() ? new Error('请输入 Secret') : undefined), trigger: 'blur' }]
}
const bindingRules = { wecomUserId: [{ required: true, message: '请输入企微成员 ID', trigger: 'blur' }], userId: [{ required: true, message: '请选择项目账号', trigger: 'change' }] }
const refreshStatus = async () => { try { Object.assign(status, await WecomSmartApi.status()) } catch { status.message = '状态查询失败，请稍后刷新' } }
const loadBindings = async () => { bindings.value = await WecomSmartApi.bindings() }
const save = async () => {
  await formRef.value?.validate(); saving.value = true
  try { await WecomSmartApi.save({ ...form, secret: form.secret.trim(), name: form.name.trim(), botId: form.botId.trim() }); secretConfigured.value = true; form.secret = ''; message.success('智能机器人配置已保存'); await refreshStatus() } finally { saving.value = false }
}
const connect = async () => { operating.value = true; try { await WecomSmartApi.connect(); form.enabled = true; message.success('已提交连接请求，请查看连接状态'); await refreshStatus() } finally { operating.value = false } }
const disconnect = async () => { operating.value = true; try { await WecomSmartApi.disconnect(); form.enabled = false; message.success('已停用智能机器人'); await refreshStatus() } finally { operating.value = false } }
const saveBinding = async () => {
  await bindingRef.value?.validate(); bindingSaving.value = true
  try { await WecomSmartApi.bind({ wecomUserId: binding.wecomUserId.trim(), userId: binding.userId! }); binding.wecomUserId = ''; binding.userId = undefined; await loadBindings(); message.success('成员绑定已保存') } finally { bindingSaving.value = false }
}
const removeBinding = async (row: SmartBinding) => { await message.confirm(`解除成员 ${row.wecomUserId} 的绑定？`); await WecomSmartApi.unbind(row.wecomUserId); await loadBindings() }
let timer: ReturnType<typeof setInterval> | undefined
const startPolling = () => { if (!timer) timer = setInterval(refreshStatus, 5000) }
const stopPolling = () => { if (timer) clearInterval(timer); timer = undefined }
onMounted(async () => {
  loading.value = true
  try { const c = await WecomSmartApi.getConfig(); Object.assign(form, { name: c.name, botId: c.botId, agentId: c.agentId, enabled: c.enabled, secret: '' }); secretConfigured.value = c.secretConfigured; await loadBindings(); users.value = await getSimpleUserList(); await refreshStatus() } finally { loading.value = false }
  startPolling()
})
onActivated(startPolling)
onDeactivated(stopPolling)
onBeforeUnmount(stopPolling)
</script>
<style scoped>
.help { width: 100%; color: var(--el-text-color-secondary); font-size: 12px; line-height: 1.6; }
</style>
