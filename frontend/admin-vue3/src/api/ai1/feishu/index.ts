import request from '@/config/axios'

export interface FeishuConfigVO {
  appId: string
  receiverOpenId: string
  appSecretConfigured: boolean
}

export interface FeishuConfigSaveVO {
  appId: string
  appSecret?: string
  receiverOpenId: string
}

export const FeishuApi = {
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
