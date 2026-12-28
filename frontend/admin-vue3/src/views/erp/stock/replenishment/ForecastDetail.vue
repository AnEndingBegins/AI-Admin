<template>
  <div class="forecast-context">
    {{ series.forecast.length }} 天预测 · 提前期 {{ replenishment.lead_time }} 天 · 服务水平
    {{ servicePercent }}%
  </div>
  <Echart :key="`${series.sku}:${quantileKey}`" :height="310" :options="chartOptions" />

  <details class="forecast-basis" open>
    <summary>预测原理与数据依据</summary>
    <dl>
      <dt>历史数据</dt>
      <dd>
        使用所选商品在所选仓库的 ERP 已审核销售出库明细，按出库日期汇总数量，回看最多
        {{ historyDays ?? 365 }} 天<span v-if="asOf">，截至 {{ asOf }}</span
        >。从窗口内首次出库起，未发生已审核出库的日期按 0 计。
        <span v-if="series.input_coverage">
          有 {{ series.input_coverage.availability_days }} 天可售记录，剔除
          {{ series.input_coverage.excluded_availability_days }} 天可售时间不足的实销量。
        </span>
      </dd>
      <dt>预测模型</dt>
      <dd>
        本次使用 <strong>{{ series.model ?? '无可用模型' }}</strong
        >。{{ modelDescription }}
        <span v-if="series.selection && !series.selection.reason">
          在较早的验证窗口比较 {{ series.selection.candidate_count }} 个组合，选定
          {{ series.selection.model }}，回看 {{ series.selection.history_days }} 天，实际训练
          {{ series.selection.training_days }} 天。选模依据为{{
            series.selection.target === 'lead_time' ? '提前期累计销量误差' : '逐日销量误差'
          }}。
        </span>
      </dd>
      <template v-if="series.calendar">
        <dt>节假日和大促</dt>
        <dd>
          该商品和仓库的历史中已登记 {{ series.calendar.history_event_days }} 个活动日。
          {{
            series.calendar.used_by_model
              ? '本次模型使用促销和节假日标记。'
              : '本次模型按销量序列预测。'
          }}
          <div v-if="series.calendar.future_events.length">
            预测期或提前期内的活动：{{ series.calendar.future_events.map(formatEvent).join('、') }}
          </div>
        </dd>
      </template>
      <dt>曲线与分位数</dt>
      <dd>
        蓝线连接每天的点预测，P10 和
        {{ quantileLabel }}
        分别表示每日需求的低、高分位。分位由历史预测误差估计，样本不足时使用历史需求波动估计。平滑只影响绘图，逐日数值以悬停提示和明细表为准。
      </dd>
      <dt>库存与采购参数</dt>
      <dd
        >ERP
        当前可用库存、在途量以及提前期、起订量和服务水平参与补货计算。销量曲线由历史出库量预测。</dd
      >
    </dl>
  </details>

  <details v-if="backtestRows.length" class="forecast-basis">
    <summary>历史回测 · 模型与加权平均</summary>
    <el-table :data="backtestRows" size="small">
      <el-table-column label="方法" prop="name" min-width="138" />
      <el-table-column label="WAPE" min-width="76" align="right">
        <template #default="{ row }">{{ percent(row.wape) }}</template>
      </el-table-column>
      <el-table-column label="MASE" min-width="76" align="right">
        <template #default="{ row }">{{ quantity(row.mase) }}</template>
      </el-table-column>
      <el-table-column label="偏差" min-width="76" align="right">
        <template #default="{ row }">{{ percent(row.bias) }}</template>
      </el-table-column>
      <el-table-column label="回测点数" prop="sample_count" min-width="92" align="right" />
    </el-table>
    <p class="calculation-note"
      >WAPE 和 MASE
      越低越好。偏差为正表示整体高估，为负表示整体低估。选模完成后用较新的窗口评估，滚动窗口内部分日期可能重复计入。</p
    >
  </details>

  <section class="replenishment-detail" aria-label="补货计算">
    <div class="calculation-heading">
      <h3>补货计算</h3>
      <span v-if="replenishment.uncertainty_method !== 'unavailable'">
        {{ uncertaintyLabel }} · {{ replenishment.uncertainty_sample_count }} 个样本
      </span>
    </div>
    <div class="calculation-steps">
      <div class="calculation-step">
        <div class="calculation-label">安全库存</div>
        <strong>{{ quantity(replenishment.safety_stock) }}</strong>
        <p v-if="replenishment.safety_stock === null"
          >提前期累计需求的 {{ quantileLabel }} 缺少有效样本。</p
        >
        <p v-else>
          提前期累计需求 {{ quantileLabel }}
          {{ quantity(replenishment.lead_time_demand_quantile) }} − 提前期预测需求
          {{ quantity(replenishment.lead_time_demand) }}，最小为 0。
        </p>
      </div>
      <div class="calculation-step">
        <div class="calculation-label">净需求</div>
        <strong>{{ quantity(replenishment.net_requirement) }}</strong>
        <p v-if="replenishment.net_requirement === null">安全库存确定后才能计算净需求。</p>
        <p v-else>
          提前期预测需求 {{ quantity(replenishment.lead_time_demand) }} ＋ 安全库存
          {{ quantity(replenishment.safety_stock) }} − 当前库存
          {{ quantity(replenishment.current_stock) }} − 提前期内可到货
          {{ quantity(replenishment.eligible_in_transit) }}。
        </p>
      </div>
      <div class="calculation-step recommendation">
        <div class="calculation-label">建议补货量</div>
        <strong>{{
          replenishment.suggested_order_qty === null
            ? '待复核'
            : quantity(replenishment.suggested_order_qty)
        }}</strong>
        <p v-if="replenishment.net_requirement === null">净需求确定后才能给出补货建议。</p>
        <p v-else-if="replenishment.net_requirement <= 0">净需求小于或等于 0，建议补货 0。</p>
        <p v-else>
          净需求 {{ quantity(replenishment.net_requirement) }} 和最小起订量
          {{ quantity(replenishment.moq) }} 取较大值，再向上对齐到
          {{ quantity(replenishment.order_multiple) }} 的倍数。
        </p>
      </div>
    </div>
    <p class="calculation-note">
      图中
      {{ quantileLabel }}
      是单日需求分位数，安全库存用整个提前期的累计需求分位数。展示值保留两位小数，计算使用原始精度。
    </p>
  </section>

  <el-table :data="series.forecast" max-height="320" stripe>
    <el-table-column label="日期" prop="date" min-width="110" />
    <el-table-column label="销量预测" align="right" min-width="85">
      <template #default="{ row }">{{ quantity(row.point) }}</template>
    </el-table-column>
    <el-table-column label="P10 需求" align="right" min-width="85">
      <template #default="{ row }">{{ quantity(row.quantiles?.['0.1']) }}</template>
    </el-table-column>
    <el-table-column :label="`${quantileLabel} 需求`" align="right" min-width="85">
      <template #default="{ row }">{{ quantity(row.quantiles?.[quantileKey]) }}</template>
    </el-table-column>
  </el-table>
</template>

<script setup lang="ts">
import type { EChartsOption, LineSeriesOption } from 'echarts'
import type { ErpForecastSeries } from '@/api/erp/forecast'

const props = defineProps<{ series: ErpForecastSeries; asOf?: string; historyDays?: number }>()
const replenishment = computed(() => props.series.replenishment)
const servicePercent = computed(() => Math.round(replenishment.value.service_level * 100))
const quantileKey = computed(() => String(replenishment.value.service_level))
const quantileLabel = computed(() => `P${servicePercent.value}`)
const uncertaintyLabel = computed(() =>
  replenishment.value.uncertainty_method === 'rolling_forecast_residuals'
    ? '滚动预测残差'
    : '历史连续需求块'
)
const modelDescription = computed(() => {
  switch (props.series.model) {
    case 'AutoETS':
      return '用指数平滑估计销量的水平和趋势，再向未来推算。'
    case 'AutoARIMA':
      return '用销量历史的变化及其前后相关性估计后续需求。'
    case 'TSB':
    case 'IMAPA':
    case 'CrostonClassic':
      return '历史中有较多零销量日，使用适合间歇需求的统计模型。'
    case 'LightGBM':
      return '使用近期销量、星期、月份、促销和节假日标记预测需求。'
    case 'LightGBMGrouped':
      return '结合本批同仓同类商品的销量规律，以及已知的促销和节假日预测需求。'
    case 'WeightedAverage':
      return '使用近期销量的加权平均，越近的销量权重越高。'
    default:
      return ''
  }
})

const formatter = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 })
const quantity = (value?: number | null) => (value == null ? '—' : formatter.format(value))
const percent = (value?: number | null) => (value == null ? '—' : `${quantity(value * 100)}%`)
const phases = { preview: '预热', peak: '爆发', encore: '返场' }
const formatEvent = (event: NonNullable<ErpForecastSeries['calendar']>['future_events'][number]) =>
  [
    event.date,
    event.name ?? (event.holiday_flag ? '节假日' : '促销'),
    event.promo_phase ? phases[event.promo_phase] : '',
    event.discount_rate == null ? '' : `优惠 ${percent(event.discount_rate)}`
  ]
    .filter(Boolean)
    .join(' ')
const backtestRows = computed(() => {
  const backtest = props.series.backtest
  if (!backtest?.forecast.sample_count) return []
  const rows = [
    { name: '本次预测', ...backtest.forecast },
    { name: '近期加权平均', ...backtest.baseline }
  ]
  if (backtest.event_forecast?.sample_count && backtest.event_baseline) {
    rows.push(
      { name: '本次预测 · 活动日', ...backtest.event_forecast },
      { name: '近期加权平均 · 活动日', ...backtest.event_baseline }
    )
  }
  return rows
})

const chartOptions = computed<EChartsOption>(() => {
  const days = props.series.forecast
  const points = days.map((day) => day.point)
  const lower = days.map((day) => day.quantiles?.['0.1'] ?? null)
  const upper = days.map((day) => day.quantiles?.[quantileKey.value] ?? null)
  const bands = upper.map((value, index) => {
    const low = lower[index]
    return value != null && low != null ? Math.max(0, value - low) : null
  })
  const upperName = `${quantileLabel.value} 需求`
  const curve = { smooth: 0.32, smoothMonotone: 'x' } as const
  const series: LineSeriesOption[] = [
    {
      name: '销量预测',
      type: 'line',
      ...curve,
      showSymbol: days.length <= 3,
      lineStyle: { color: '#326ce5', width: 3 },
      itemStyle: { color: '#326ce5' },
      z: 5,
      data: points
    }
  ]
  const legend = ['销量预测']
  if (bands.some((value) => value !== null)) {
    legend.push('P10 需求', upperName)
    series.push(
      {
        name: 'P10 需求',
        type: 'line',
        ...curve,
        stack: '日需求区间',
        showSymbol: false,
        itemStyle: { color: '#788aa8' },
        lineStyle: { type: 'dashed', width: 1 },
        data: lower
      },
      {
        name: '需求区间',
        type: 'line',
        ...curve,
        stack: '日需求区间',
        silent: true,
        showSymbol: false,
        tooltip: { show: false },
        areaStyle: { color: '#6491ed', opacity: 0.16 },
        lineStyle: { opacity: 0 },
        data: bands
      },
      {
        name: upperName,
        type: 'line',
        ...curve,
        showSymbol: false,
        itemStyle: { color: '#6c60c6' },
        lineStyle: { type: 'dashed', width: 2 },
        z: 4,
        data: upper
      }
    )
  }
  return {
    animationDuration: 400,
    animationDurationUpdate: 250,
    grid: { left: 48, right: 24, top: 56, bottom: 35 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { lineStyle: { type: 'dashed' } },
      valueFormatter: (value) => (typeof value === 'number' ? quantity(value) : '—')
    },
    legend: { left: 12, top: 10, data: legend, selectedMode: false },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: days.map((day) => day.date),
      axisLabel: { formatter: (label: string) => label.slice(5) },
      axisTick: { show: false }
    },
    yAxis: { type: 'value', min: 0 },
    series
  }
})
</script>

<style scoped>
.forecast-context,
.calculation-heading span,
.calculation-note {
  color: var(--el-text-color-secondary);
}

.forecast-context {
  margin: 8px 10px 2px;
}

.forecast-basis {
  padding: 14px;
  margin-bottom: 14px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.forecast-basis summary {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  cursor: pointer;
}

.forecast-basis dl {
  display: grid;
  grid-template-columns: minmax(0, 7.5em) minmax(0, 1fr);
  gap: 8px 14px;
  margin: 10px 0 0;
  font-size: 13px;
  line-height: 1.6;
}

.forecast-basis dt {
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.forecast-basis dd {
  margin: 0;
  color: var(--el-text-color-regular);
}

@media (width <= 560px) {
  .forecast-basis dl {
    grid-template-columns: minmax(0, 1fr);
    gap: 5px;
  }
}

.replenishment-detail {
  padding: 14px;
  margin: 4px 0 18px;
  background: var(--el-fill-color-extra-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.calculation-heading {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 16px;
  align-items: baseline;
  margin-bottom: 12px;
}

.calculation-heading h3 {
  margin: 0;
  font-size: 15px;
}

.calculation-heading span,
.calculation-note {
  font-size: 12px;
}

.calculation-steps {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.calculation-step {
  padding: 13px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}

.calculation-step.recommendation {
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-7);
}

.calculation-label {
  color: var(--el-text-color-regular);
}

.calculation-step strong {
  display: block;
  margin: 4px 0;
  font-size: 24px;
  font-variant-numeric: tabular-nums;
}

.calculation-step.recommendation strong {
  color: var(--el-color-primary);
}

.calculation-step p {
  margin: 0;
  font-size: 13px;
  line-height: 1.55;
  color: var(--el-text-color-regular);
}

.calculation-note {
  margin: 10px 0 0;
}

@media (width <= 750px) {
  .calculation-steps {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
