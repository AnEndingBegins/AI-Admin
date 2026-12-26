import request from '@/config/axios'

export interface WecomConfigVO {
  robotName: string
  webhookConfigured: boolean
  replyPushEnabled: boolean
}

export interface WecomConfigSaveVO {
  robotName: string
  webhookUrl?: string
  replyPushEnabled: boolean
}

export const WecomApi = {
  getConfig: (): Promise<WecomConfigVO> => request.get({ url: '/ai1/wecom/config' }),
  saveConfig: (data: WecomConfigSaveVO) => request.put({ url: '/ai1/wecom/config', data }),
  sendTest: () => request.post({ url: '/ai1/wecom/send-test' })
}
