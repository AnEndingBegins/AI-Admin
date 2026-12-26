<template>
  <ContentWrap title="飞书应用与推送">
    <el-alert
      title="通过飞书应用机器人向指定用户发送消息。App Secret 会加密保存，读取配置时不会返回密钥。"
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
      class="max-w-760px"
    >
      <el-form-item label="App ID" prop="appId">
        <el-input v-model="form.appId" placeholder="请输入飞书应用 App ID" />
      </el-form-item>
      <el-form-item label="App Secret" prop="appSecret">
        <el-input
          v-model="form.appSecret"
          type="password"
          show-password
          autocomplete="new-password"
          :placeholder="secretConfigured ? '已保存，留空表示不修改' : '请输入飞书应用 App Secret'"
        />
        <div class="form-help">
          {{
            secretConfigured ? '密钥已保存。重新输入新密钥即可替换。' : '密钥会加密保存，不会回显。'
          }}
        </div>
      </el-form-item>
      <el-form-item label="接收人 open_id" prop="receiverOpenId">
        <el-input v-model="form.receiverOpenId" placeholder="仅用于原推送和测试；双向对话可留空" />
      </el-form-item>
      <el-form-item label="自动推送回复">
        <el-switch v-model="form.autoPushEnabled" />
        <div class="form-help"
          >默认关闭。开启后将其他会话的回复额外推送给上方接收人；飞书对话只在原聊天回复。手动测试发送不受影响。</div
        >
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="saving" @click="handleSave">保存应用配置</el-button>
        <el-button :loading="sending" :disabled="!saved" @click="handleSendTest">
          发送测试消息
        </el-button>
      </el-form-item>
    </el-form>
  </ContentWrap>
  <FeishuChatConfig />
</template>

<script setup lang="ts">
import FeishuChatConfig from './FeishuChatConfig.vue'
import { FeishuApi } from '@/api/ai1/feishu'

defineOptions({ name: 'AiFeishuConfig' })

const message = useMessage()
const formRef = ref()
const loading = ref(false)
const saving = ref(false)
const sending = ref(false)
const saved = ref(false)
const secretConfigured = ref(false)
const form = reactive({ appId: '', appSecret: '', receiverOpenId: '', autoPushEnabled: false })

const rules = reactive({
  appId: [{ required: true, message: '请输入 App ID', trigger: 'blur' }],
  appSecret: [
    {
      validator: (_rule: unknown, value: string, callback: (error?: Error) => void) => {
        if (!secretConfigured.value && !value?.trim()) callback(new Error('请输入 App Secret'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
})

const getConfig = async () => {
  loading.value = true
  try {
    const data = await FeishuApi.getConfig()
    form.appId = data.appId || ''
    form.receiverOpenId = data.receiverOpenId || ''
    form.autoPushEnabled = !!data.autoPushEnabled
    form.appSecret = ''
    secretConfigured.value = !!data.appSecretConfigured
    saved.value = !!(form.appId && form.receiverOpenId && secretConfigured.value)
  } finally {
    loading.value = false
  }
}

const handleSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    await FeishuApi.saveConfig({
      appId: form.appId.trim(),
      appSecret: form.appSecret.trim(),
      receiverOpenId: form.receiverOpenId.trim(),
      autoPushEnabled: form.autoPushEnabled
    })
    if (form.appSecret.trim()) secretConfigured.value = true
    form.appSecret = ''
    saved.value = !!form.receiverOpenId.trim()
    message.success('飞书配置已保存')
  } finally {
    saving.value = false
  }
}

const handleSendTest = async () => {
  sending.value = true
  try {
    await FeishuApi.sendTest('AI-Admin 飞书消息发送测试成功。')
    message.success('测试消息已发送，请检查飞书')
  } finally {
    sending.value = false
  }
}

onMounted(getConfig)
</script>

<style scoped>
.form-help {
  width: 100%;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}
</style>
