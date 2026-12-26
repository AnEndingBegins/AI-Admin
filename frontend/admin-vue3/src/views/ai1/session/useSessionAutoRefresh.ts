import { computed, onActivated, onBeforeUnmount, onDeactivated, ref, watch } from 'vue'
import { useDocumentVisibility, useIntervalFn } from '@vueuse/core'

/** 同步企微等外部入口的会话；页面隐藏、缓存失活或弹窗关闭时暂停。 */
export const useSessionAutoRefresh = (
  refresh: (isCurrent: () => boolean) => Promise<void>,
  enabled: () => boolean = () => true
) => {
  const active = ref(true)
  const visibility = useDocumentVisibility()
  const polling = computed(() => active.value && visibility.value === 'visible' && enabled())
  let refreshing = false
  let version = 0
  const { pause, resume } = useIntervalFn(
    async () => {
      if (!polling.value || refreshing) return
      const currentVersion = version
      refreshing = true
      try {
        await refresh(() => polling.value && currentVersion === version)
      } catch {
        // 后台刷新失败保留当前内容，等待下轮重试；手动操作仍正常提示错误。
      } finally {
        refreshing = false
      }
    },
    3000,
    { immediate: false, immediateCallback: true }
  )
  watch(
    polling,
    (value) => {
      version++
      if (value) resume()
      else pause()
    },
    { immediate: true }
  )
  onActivated(() => (active.value = true))
  onDeactivated(() => (active.value = false))
  onBeforeUnmount(() => {
    active.value = false
    version++
    pause()
  })
}
