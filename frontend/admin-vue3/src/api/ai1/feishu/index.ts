import request from '@/config/axios'

export interface FeishuConfigVO {
  appId: string
  receiverOpenId: string
  autoPushEnabled: boolean
  appSecretConfigured: boolean
}

export interface FeishuConfigSaveVO {
  appId: string
  appSecret?: string
  receiverOpenId: string
  autoPushEnabled: boolean
}

export interface FeishuBinding {
  openId: string
  userId: number
  nickname?: string
}
export interface FeishuStatus {
  state: string
  message: string
  lastUserId: string
}
export interface FeishuChatConfig {
  agentId?: number
  enabled: boolean
}

export const FeishuApi = {
  getChatConfig: (): Promise<FeishuChatConfig> => request.get({ url: '/ai1/feishu/chat-config' }),
  saveChatConfig: (data: FeishuChatConfig) => request.put({ url: '/ai1/feishu/chat-config', data }),
  status: (): Promise<FeishuStatus> => request.get({ url: '/ai1/feishu/status' }),
  connect: () => request.post({ url: '/ai1/feishu/connect' }),
  disconnect: () => request.post({ url: '/ai1/feishu/disconnect' }),
  bindings: (): Promise<FeishuBinding[]> => request.get({ url: '/ai1/feishu/bindings' }),
  bind: (data: FeishuBinding) => request.put({ url: '/ai1/feishu/binding', data }),
  unbind: (openId: string) => request.delete({ url: '/ai1/feishu/binding', params: { openId } }),
  getConfig: async (): Promise<FeishuConfigVO> => {
    return await request.get({ url: '/ai1/feishu/config' })
  },
  saveConfig: async (data: FeishuConfigSaveVO) => {
    return await request.put({ url: '/ai1/feishu/config', data })
  },
  sendTest: async (text?: string) => {
    return await request.post({ url: '/ai1/feishu/send-test', data: { text } })
  }
}
