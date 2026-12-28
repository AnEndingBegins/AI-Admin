<template>
  <ErpWorkspace
    section="forecast"
    title="智能补货"
    description="选择仓库和商品，查看销量预测、安全库存与建议补货量。"
  >
    <div class="preview-split">
      <section class="preview-panel"
        ><div class="preview-section-head"><h2>设置预测</h2></div>
        <el-alert
          v-if="!canForecast"
          title="使用智能补货需要库存查询和销售出库查询权限。"
          type="warning"
          :closable="false"
          show-icon
        />
        <template v-else>
          <el-form :model="form" label-position="top" :disabled="busy" @submit.prevent="submit">
            <div class="forecast-selection">
              <el-form-item label="仓库" required>
                <el-select
                  v-model="form.warehouseId"
                  filterable
                  :loading="loadingOptions"
                  placeholder="选择仓库"
                >
                  <el-option
                    v-for="item in warehouses"
                    :key="item.id"
                    :label="item.name"
                    :value="item.id"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="商品" required>
                <el-select
                  v-model="form.productIds"
                  multiple
                  filterable
                  collapse-tags
                  collapse-tags-tooltip
                  :multiple-limit="50"
                  :loading="loadingOptions"
                  placeholder="搜索商品，最多选 50 个"
                >
                  <el-option
                    v-for="item in products"
                    :key="item.id"
                    :label="item.name"
                    :value="item.id"
                  >
                    <span>{{ item.name }}</span>
                    <span v-if="item.barCode" class="sku-code">{{ item.barCode }}</span>
                  </el-option>
                </el-select>
              </el-form-item>
            </div>
            <div class="forecast-settings">
              <el-form-item label="采购提前期（天）">
                <el-input-number v-model="form.leadTime" :min="1" :max="90" :precision="0" />
              </el-form-item>
              <el-form-item label="最小起订量">
                <el-input-number v-model="form.moq" :min="1" :max="1000000" :precision="0" />
              </el-form-item>
              <el-form-item label="预测天数">
                <el-input-number v-model="form.horizon" :min="1" :max="90" :precision="0" />
              </el-form-item>
              <el-form-item label="最多回看天数">
                <el-input-number v-model="form.historyDays" :min="42" :max="730" :precision="0" />
              </el-form-item>
              <el-form-item label="选模依据">
                <el-select v-model="form.selectionTarget">
                  <el-option label="逐日销量误差" value="daily" />
                  <el-option label="提前期累计销量误差" value="lead_time" />
                </el-select>
              </el-form-item>
              <el-form-item label="目标服务水平">
                <el-select v-model="form.serviceLevel">
                  <el-option label="90%" :value="0.9" />
                  <el-option label="95%" :value="0.95" />
                  <el-option label="99%" :value="0.99" />
                </el-select>
              </el-form-item>
            </div>
            <el-button
              type="primary"
              native-type="submit"
              :disabled="!canSubmit"
              :loading="submitting"
            >
              <Icon icon="ep:data-line" class="mr-5px" /> 开始预测
            </el-button>
          </el-form>
          <el-alert v-if="optionsError" class="mt-12px" type="error" :closable="false" show-icon>
            仓库或商品列表加载失败。
            <el-button link type="primary" @click="loadOptions">重新加载</el-button>
          </el-alert>
        </template>
      </section>

      <section class="preview-panel" aria-label="任务状态">
        <div class="preview-section-head"><h2>任务状态</h2></div>
        <template v-if="task">
          <div class="task-status" aria-live="polite">
            <el-tag :type="stateLabels[task.status].type">{{
              stateLabels[task.status].label
            }}</el-tag>
            <span>{{ runWarehouse }}</span>
            <span>数据截至 {{ asOf }}</span>
            <span v-if="task.summary">
              成功 {{ task.summary.succeeded }} · 降级 {{ task.summary.degraded }} · 失败
              {{ task.summary.failed }}
            </span>
          </div>
          <el-progress
            v-if="isPending && !trackingError"
            :percentage="100"
            :indeterminate="true"
            :show-text="false"
            class="mt-12px"
          />
          <p v-if="trackingError" class="task-feedback">
            暂时无法读取任务状态或结果。
            <el-button link type="primary" @click="track">重新查询</el-button>
          </p>
          <p v-else-if="task.error" class="task-feedback">
            {{ reasonLabels[task.error] ?? '任务未生成完整结果，请稍后重试。' }}
          </p>
        </template>
        <el-empty v-else description="提交预测后将在这里显示进度" :image-size="64" />
      </section>
    </div>

    <ContentWrap v-if="result" title="补货建议">
      <el-table :data="result.series" row-key="sku" stripe>
        <el-table-column label="商品" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ productName(row.sku) }}</template>
        </el-table-column>
        <el-table-column
          label="当前库存"
          min-width="95"
          align="right"
          prop="replenishment.current_stock"
        />
        <el-table-column label="提前期需求" min-width="105" align="right">
          <template #default="{ row }">{{ quantity(row.replenishment.lead_time_demand) }}</template>
        </el-table-column>
        <el-table-column label="安全库存" min-width="95" align="right">
          <template #default="{ row }">{{ quantity(row.replenishment.safety_stock) }}</template>
        </el-table-column>
        <el-table-column label="建议补货量" min-width="112" align="right">
          <template #default="{ row }">
            <span v-if="row.replenishment.suggested_order_qty === null">待复核</span>
            <strong v-else>{{ quantity(row.replenishment.suggested_order_qty) }}</strong>
          </template>
        </el-table-column>
        <el-table-column label="模型 / 回看" min-width="165">
          <template #default="{ row }">
            <el-tooltip
              v-if="row.fallback_reason"
              :content="reasonLabels[row.fallback_reason] ?? '模型降级'"
            >
              <el-tag :type="row.status === 'failed' ? 'danger' : 'warning'" effect="plain">
                {{ row.model ?? '无法预测' }}
              </el-tag>
            </el-tooltip>
            <span v-else>{{ row.model }}</span>
            <span v-if="row.selection" class="ml-2">{{ row.selection.history_days }} 天</span>
          </template>
        </el-table-column>
        <el-table-column label="销量预测" width="112" align="center">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :disabled="!row.forecast.length"
              :aria-pressed="selectedSku === row.sku"
              @click="selectedSku = row.sku"
              >查看预测</el-button
            >
          </template>
        </el-table-column>
      </el-table>
    </ContentWrap>

    <ContentWrap v-if="selectedSeries" :title="`每日销量预测 · ${productName(selectedSeries.sku)}`">
      <ForecastDetail :series="selectedSeries" :as-of="asOf" :history-days="runHistoryDays" />
    </ContentWrap>
  </ErpWorkspace>
</template>

<script setup lang="ts">
import ErpWorkspace from '../../components/ErpWorkspace.vue'
import { ForecastApi, type ErpForecastResult, type ErpForecastTask } from '@/api/erp/forecast'
import { ProductApi, type ProductVO } from '@/api/erp/product/product'
import { WarehouseApi, type WarehouseVO } from '@/api/erp/stock/warehouse'
import { checkPermi } from '@/utils/permission'
import ForecastDetail from './ForecastDetail.vue'

defineOptions({ name: 'ErpSmartReplenishment' })

const stateLabels = {
  queued: { label: '排队中', type: 'info' },
  running: { label: '预测中', type: 'primary' },
  succeeded: { label: '已完成', type: 'success' },
  failed: { label: '任务失败', type: 'danger' },
  timed_out: { label: '已超时', type: 'warning' }
} as const

const reasonLabels: Record<string, string> = {
  INSUFFICIENT_HISTORY: '有效销售历史不足，已使用加权平均预测。',
  NO_USABLE_HISTORY: '商品在该仓库没有可用的已审核出库记录。',
  MODEL_ERROR: '预测模型异常，已使用加权平均预测。',
  INSUFFICIENT_SELECTION_HISTORY: '可用于选模的历史窗口不足，已使用近期加权平均。',
  NO_SERIES_FORECAST: '这批商品都没有生成可用的预测。',
  SERVICE_RESTART: '预测服务重启，请重新提交任务。',
  SERVICE_SHUTDOWN: '预测服务已停止，请重新提交任务。',
  TASK_TIMEOUT: '预测计算超时，可以缩小商品批次后再试。'
}

const route = useRoute()
const canForecast = computed(
  () => checkPermi(['erp:stock:query']) && checkPermi(['erp:sale-out:query'])
)
const warehouses = ref<WarehouseVO[]>([])
const products = ref<ProductVO[]>([])
const loadingOptions = ref(false)
const optionsError = ref(false)
const submitting = ref(false)
const trackingError = ref(false)
const task = ref<ErpForecastTask>()
const result = ref<ErpForecastResult>()
const selectedSku = ref('')
const runWarehouse = ref('')
const asOf = ref('')
const runHistoryDays = ref(365)
const form = reactive({
  warehouseId: undefined as number | undefined,
  productIds: [] as number[],
  leadTime: 7 as number | undefined,
  moq: 1 as number | undefined,
  horizon: 30 as number | undefined,
  historyDays: 365 as number | undefined,
  selectionTarget: 'daily' as 'daily' | 'lead_time',
  serviceLevel: 0.95
})

const isPending = computed(
  () => task.value?.status === 'queued' || task.value?.status === 'running'
)
const busy = computed(() => submitting.value || isPending.value)
const canSubmit = computed(
  () =>
    canForecast.value &&
    !busy.value &&
    !loadingOptions.value &&
    !optionsError.value &&
    Boolean(
      form.warehouseId &&
      form.productIds.length &&
      form.leadTime &&
      form.moq &&
      form.horizon &&
      form.historyDays
    )
)
const selectedSeries = computed(() =>
  result.value?.series.find((row) => row.sku === selectedSku.value)
)
const productNames = computed(
  () => new Map(products.value.map(({ id, name }) => [String(id), name]))
)
const productName = (sku: string) => productNames.value.get(sku) ?? `商品 ${sku}`
const quantityFormatter = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 })
const quantity = (value?: number | null) => (value == null ? '—' : quantityFormatter.format(value))

const loadOptions = async () => {
  if (!canForecast.value) return
  loadingOptions.value = true
  optionsError.value = false
  try {
    const [warehouseList, productList] = await Promise.all([
      WarehouseApi.getWarehouseSimpleList(),
      ProductApi.getProductSimpleList()
    ])
    warehouses.value = warehouseList
    products.value = productList
    const warehouseId = Number(route.query.warehouseId)
    const productId = Number(route.query.productId)
    if (warehouses.value.some(({ id }) => id === warehouseId)) form.warehouseId = warehouseId
    if (products.value.some(({ id }) => id === productId)) form.productIds = [productId]
  } catch {
    optionsError.value = true
  } finally {
    loadingOptions.value = false
  }
}

let timer: ReturnType<typeof setTimeout> | undefined
let request: AbortController | undefined
let active = true
let disposed = false

const track = async () => {
  const id = task.value?.taskId
  if (!active || !id || request) return
  clearTimeout(timer)
  trackingError.value = false
  const controller = new AbortController()
  request = controller
  try {
    const current = await ForecastApi.getStatus(id, controller.signal)
    if (controller.signal.aborted) return
    task.value = current
    if (current.status === 'succeeded' || (current.status === 'failed' && current.summary)) {
      const outcome = await ForecastApi.getResult(id, controller.signal)
      if (controller.signal.aborted) return
      result.value = outcome
      selectedSku.value = outcome.series.find((row) => row.forecast.length)?.sku ?? ''
    }
  } catch {
    if (!controller.signal.aborted) trackingError.value = true
  } finally {
    if (request === controller) {
      request = undefined
      if (active && isPending.value && !trackingError.value) timer = setTimeout(track, 1200)
    }
  }
}

const submit = async () => {
  const {
    warehouseId,
    productIds,
    leadTime,
    moq,
    horizon,
    historyDays,
    serviceLevel,
    selectionTarget
  } = form
  if (!canSubmit.value || !warehouseId || !leadTime || !moq || !horizon || !historyDays) return
  submitting.value = true
  try {
    const accepted = await ForecastApi.submit({
      warehouseId,
      horizon,
      historyDays,
      selectionTarget,
      items: productIds.map((productId) => ({
        productId,
        leadTime,
        moq,
        orderMultiple: 1,
        serviceLevel
      }))
    })
    if (disposed) return
    clearTimeout(timer)
    request?.abort()
    request = undefined
    runWarehouse.value =
      warehouses.value.find(({ id }) => id === warehouseId)?.name ?? String(warehouseId)
    asOf.value = accepted.asOf
    runHistoryDays.value = historyDays
    result.value = undefined
    selectedSku.value = ''
    task.value = { taskId: accepted.taskId, status: 'queued' }
    void track()
  } catch {
    // The shared request client displays ERP validation and service errors.
  } finally {
    submitting.value = false
  }
}

const pause = () => {
  active = false
  clearTimeout(timer)
  request?.abort()
  request = undefined
}

onMounted(loadOptions)
onActivated(() => {
  active = true
  if (isPending.value || (task.value?.summary && !result.value)) void track()
})
onDeactivated(pause)
onBeforeUnmount(() => {
  disposed = true
  pause()
})
</script>

<style scoped>
.forecast-selection,
.forecast-settings {
  display: grid;
  gap: 0 16px;
}

.forecast-selection {
  grid-template-columns: minmax(180px, 1fr) minmax(240px, 2fr);
}

.forecast-settings {
  grid-template-columns: repeat(4, minmax(135px, 1fr));
  max-width: 760px;
}

.forecast-selection .el-select,
.forecast-settings .el-select,
.forecast-settings .el-input-number {
  width: 100%;
}

.sku-code {
  margin-left: 12px;
  color: var(--el-text-color-secondary);
}

.task-status {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  align-items: center;
}

.task-feedback {
  margin: 10px 0;
  color: var(--el-text-color-secondary);
}

@media (width <= 650px) {
  .forecast-selection {
    grid-template-columns: minmax(0, 1fr);
  }

  .forecast-settings {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
