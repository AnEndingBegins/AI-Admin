import request from '@/config/axios'
export interface SmartConfig {
  name: string
  botId: string
  agentId?: number
  enabled: boolean
  secretConfigured: boolean
}
export interface SmartStatus { state: string; message: string; lastUserId: string }
export interface SmartBinding { wecomUserId: string; userId: number; nickname?: string }
export const WecomSmartApi = {
  getConfig: (): Promise<SmartConfig> => request.get({ url: '/ai1/wecom-smart/config' }),
  save: (data: Omit<SmartConfig, 'secretConfigured'> & { secret?: string }) => request.put({ url: '/ai1/wecom-smart/config', data }),
  status: (): Promise<SmartStatus> => request.get({ url: '/ai1/wecom-smart/status', silent: true }),
  connect: () => request.post({ url: '/ai1/wecom-smart/connect' }),
  disconnect: () => request.post({ url: '/ai1/wecom-smart/disconnect' }),
  bindings: (): Promise<SmartBinding[]> => request.get({ url: '/ai1/wecom-smart/bindings' }),
  bind: (data: SmartBinding) => request.put({ url: '/ai1/wecom-smart/binding', data }),
  unbind: (wecomUserId: string) => request.delete({ url: '/ai1/wecom-smart/binding', params: { wecomUserId } })
}
