<template>
  <ContentWrap>
    <el-alert
      title="向企业微信群机器人发送消息。在企业微信群中添加机器人，复制其 Webhook 地址后填写。"
      type="info"
      :closable="false"
      show-icon
      class="mb-20px"
    />
    <el-form ref="formRef" v-loading="loading" :model="form" :rules="rules" label-width="180px" class="max-w-800px">
      <el-form-item label="机器人名称" prop="robotName">
        <el-input v-model="form.robotName" maxlength="100" placeholder="例如：业务统计通知群" />
        <div class="form-help">用于在当前配置中识别机器人。</div>
      </el-form-item>
      <el-form-item label="Webhook 地址" prop="webhookUrl">
        <el-input
          v-model="form.webhookUrl"
          type="password"
          show-password
          autocomplete="new-password"
          :placeholder="webhookConfigured ? '已保存，留空表示不修改' : 'https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=...'"
        />
        <div class="form-help">地址包含机器人的密钥，会加密保存且不回显。更换机器人时重新填写完整地址。</div>
      </el-form-item>
      <el-form-item label="自动推送 Agent 回复">
        <el-switch v-model="form.replyPushEnabled" />
        <div class="form-help">启用并保存后，每次 Agent 成功回复都会发送到该群。支持 Markdown 表格，长消息会分段发送。</div>
      </el-form-item>
      <el-form-item>
        <el-button v-hasPermi="['ai1:wecom:update']" type="primary" :loading="saving" :disabled="loading" @click="handleSave">保存配置</el-button>
        <el-button v-hasPermi="['ai1:wecom:update']" :loading="sending" :disabled="!webhookConfigured || loading || saving" @click="handleSendTest">发送测试消息</el-button>
        <div class="form-help">测试消息使用已保存的地址发送；修改地址后请先保存。</div>
      </el-form-item>
    </el-form>
  </ContentWrap>
</template>

<script setup lang="ts">
import { WecomApi } from '@/api/ai1/wecom'

defineOptions({ name: 'AiWecomConfig' })
const message = useMessage()
const formRef = ref()
const loading = ref(false)
const saving = ref(false)
const sending = ref(false)
const webhookConfigured = ref(false)
const form = reactive({ robotName: 'AI-Admin', webhookUrl: '', replyPushEnabled: false })
const rules = {
  robotName: [{ required: true, message: '请输入机器人名称', trigger: 'blur' }],
  webhookUrl: [{
    validator: (_rule: unknown, value: string, callback: (error?: Error) => void) => {
      if (!value?.trim()) {
        callback(webhookConfigured.value ? undefined : new Error('请输入 Webhook 地址'))
      } else if (!/^https:\/\/qyapi\.weixin\.qq\.com\/cgi-bin\/webhook\/send\?key=[A-Za-z0-9_-]{1,256}$/.test(value.trim())) {
        callback(new Error('请输入企业微信官方群机器人的完整 Webhook 地址'))
      } else {
        callback()
      }
    },
    trigger: 'blur'
  }]
}
const getConfig = async () => {
  loading.value = true
  try {
    const data = await WecomApi.getConfig()
    form.robotName = data.robotName || 'AI-Admin'
    form.webhookUrl = ''
    form.replyPushEnabled = !!data.replyPushEnabled
    webhookConfigured.value = !!data.webhookConfigured
  } finally {
    loading.value = false
  }
}
const handleSave = async () => {
  await formRef.value?.validate()
  saving.value = true
  try {
    await WecomApi.saveConfig({ ...form, robotName: form.robotName.trim(), webhookUrl: form.webhookUrl.trim() })
    form.webhookUrl = ''
    webhookConfigured.value = true
    message.success('企业微信机器人配置已保存')
  } finally {
    saving.value = false
  }
}
const handleSendTest = async () => {
  sending.value = true
  try {
    await WecomApi.sendTest()
    message.success('测试消息已发送，请检查企业微信群')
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
