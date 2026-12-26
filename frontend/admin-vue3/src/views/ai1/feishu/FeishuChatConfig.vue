<template>
  <ContentWrap title="Agent 双向对话">
    <el-alert
      title="在飞书开放平台启用机器人，事件订阅选择长连接并添加 im.message.receive_v1，申请单聊接收、群聊 @机器人和发送消息权限，发布版本。先保存上方应用凭证，再启用对话。"
      type="info"
      :closable="false"
      show-icon
      class="mb-20px"
    />
    <el-form
      ref="formRef"
      v-loading="loading"
      :model="form"
      :rules="rules"
      label-width="150px"
      class="max-w-800px"
    >
      <el-form-item label="绑定 Agent" prop="agentId"
        ><AgentSelect v-model="form.agentId" :status="0" :admin="false"
      /></el-form-item>
      <el-form-item label="启用 / 自动连接"
        ><el-switch v-model="form.enabled" /><div class="help"
          >启用并保存后建立连接，后端重启时也会自动连接。</div
        ></el-form-item
      >
      <el-form-item>
        <el-button v-hasPermi="['ai1:feishu:update']" type="primary" :loading="saving" @click="save"
          >保存对话配置</el-button
        >
        <el-button
          v-hasPermi="['ai1:feishu:update']"
          :disabled="!form.agentId"
          :loading="operating"
          @click="connect"
          >连接 / 重连</el-button
        >
        <el-button
          v-hasPermi="['ai1:feishu:update']"
          :disabled="!form.agentId"
          :loading="operating"
          @click="disconnect"
          >断开并停用</el-button
        >
        <div class="help">连接操作使用已保存的配置，修改字段后请先保存。</div>
      </el-form-item>
      <el-form-item label="连接状态">
        <el-tag :type="status.state === 'CONNECTED' ? 'success' : 'info'">{{
          statusLabels[status.state] || status.state
        }}</el-tag>
        <el-button link class="ml-12px" @click="refreshStatus">刷新状态</el-button>
        <div v-if="status.message" class="help">{{ status.message }}</div>
      </el-form-item>
      <el-form-item v-if="status.lastUserId" label="最近飞书 open_id"
        ><span>{{ status.lastUserId }}</span
        ><el-button link type="primary" class="ml-12px" @click="binding.openId = status.lastUserId"
          >填入下方绑定</el-button
        ></el-form-item
      >
    </el-form>
  </ContentWrap>
  <ContentWrap title="飞书成员与项目账号绑定">
    <el-alert
      title="成员必须绑定同一租户下的项目账号才能使用 Agent；账号需启用且有该 Agent 的使用权限。每位成员的单聊和群聊上下文分别保存。"
      type="info"
      :closable="false"
      class="mb-20px"
    />
    <el-form ref="bindingRef" :model="binding" :rules="bindingRules" inline>
      <el-form-item label="飞书 open_id" prop="openId"
        ><el-input
          v-model="binding.openId"
          maxlength="128"
          placeholder="ou_ 开头，首次发消息后可在上方查看"
          class="!w-320px"
      /></el-form-item>
      <el-form-item label="项目账号" prop="userId"
        ><el-select
          v-model="binding.userId"
          filterable
          placeholder="请选择项目账号"
          class="!w-240px"
          ><el-option
            v-for="user in users"
            :key="user.id"
            :value="user.id"
            :label="`${user.nickname || user.username}（${user.id}）`" /></el-select
      ></el-form-item>
      <el-form-item
        ><el-button
          v-hasPermi="['ai1:feishu:update']"
          type="primary"
          :loading="bindingSaving"
          @click="saveBinding"
          >保存绑定</el-button
        ></el-form-item
      >
    </el-form>
    <el-table :data="bindings" border>
      <el-table-column prop="openId" label="飞书 open_id" />
      <el-table-column prop="nickname" label="项目账号昵称" />
      <el-table-column prop="userId" label="项目账号 ID" width="140" />
      <el-table-column label="操作" width="100"
        ><template #default="{ row }"
          ><el-button
            v-hasPermi="['ai1:feishu:update']"
            link
            type="danger"
            @click="removeBinding(row)"
            >解除绑定</el-button
          ></template
        ></el-table-column
      >
    </el-table>
    <div class="help mt-12px"
      >在飞书发送 /clear 可开启新的对话上下文。需要多人使用私有 Agent 时，请先在 Agent
      管理中配置适用的共享范围。</div
    >
  </ContentWrap>
</template>
<script setup lang="ts">
import AgentSelect from '@/views/ai1/agent/components/AgentSelect.vue'
import { FeishuApi, type FeishuBinding, type FeishuStatus } from '@/api/ai1/feishu'
import { getSimpleUserList } from '@/api/system/user'

defineOptions({ name: 'AiFeishuChatConfig' })
const message = useMessage()
const formRef = ref()
const bindingRef = ref()
const loading = ref(false)
const saving = ref(false)
const operating = ref(false)
const bindingSaving = ref(false)
const form = reactive({ agentId: undefined as number | undefined, enabled: false })
const status = reactive<FeishuStatus>({ state: 'STOPPED', message: '', lastUserId: '' })
const statusLabels: Record<string, string> = {
  STOPPED: '未连接',
  CONNECTING: '连接中',
  AUTHENTICATING: '认证中',
  CONNECTED: '已连接',
  AUTH_FAILED: '认证失败',
  CONFLICT: '被其他连接接管',
  RECONNECTING: '重连中',
  WAITING: '等待连接',
  FAILED: '连接失败'
}
const bindings = ref<FeishuBinding[]>([])
const users = ref<Array<{ id: number; nickname?: string; username?: string }>>([])
const binding = reactive({ openId: '', userId: undefined as number | undefined })
const rules = { agentId: [{ required: true, message: '请选择 Agent', trigger: 'change' }] }
const bindingRules = {
  openId: [{ required: true, message: '请输入飞书 open_id', trigger: 'blur' }],
  userId: [{ required: true, message: '请选择项目账号', trigger: 'change' }]
}
const refreshStatus = async () => {
  try {
    Object.assign(status, await FeishuApi.status())
  } catch {
    status.message = '状态查询失败，请稍后刷新'
  }
}
const loadBindings = async () => {
  bindings.value = await FeishuApi.bindings()
}
const save = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    await FeishuApi.saveChatConfig({ ...form })
    message.success('双向对话配置已保存')
    await refreshStatus()
  } finally {
    saving.value = false
  }
}
const connect = async () => {
  operating.value = true
  try {
    await FeishuApi.connect()
    form.enabled = true
    message.success('已提交连接请求，请查看连接状态')
    await refreshStatus()
  } finally {
    operating.value = false
  }
}
const disconnect = async () => {
  operating.value = true
  try {
    await FeishuApi.disconnect()
    form.enabled = false
    message.success('已停用双向对话')
    await refreshStatus()
  } finally {
    operating.value = false
  }
}
const saveBinding = async () => {
  await bindingRef.value?.validate()
  bindingSaving.value = true
  try {
    await FeishuApi.bind({ openId: binding.openId.trim(), userId: binding.userId! })
    binding.openId = ''
    binding.userId = undefined
    await loadBindings()
    message.success('成员绑定已保存')
  } finally {
    bindingSaving.value = false
  }
}
const removeBinding = async (row: FeishuBinding) => {
  await message.confirm(`解除成员 ${row.openId} 的绑定？`)
  await FeishuApi.unbind(row.openId)
  await loadBindings()
}
let timer: ReturnType<typeof setInterval> | undefined
const startPolling = () => {
  if (!timer)
    timer = setInterval(() => {
      if (!document.hidden) refreshStatus()
    }, 5000)
}
const stopPolling = () => {
  if (timer) clearInterval(timer)
  timer = undefined
}
onMounted(async () => {
  loading.value = true
  try {
    const c = await FeishuApi.getChatConfig()
    Object.assign(form, c)
    await loadBindings()
    users.value = await getSimpleUserList()
    await refreshStatus()
  } finally {
    loading.value = false
  }
  startPolling()
})
onActivated(startPolling)
onDeactivated(stopPolling)
onBeforeUnmount(stopPolling)
</script>
<style scoped>
.help {
  width: 100%;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}
</style>
