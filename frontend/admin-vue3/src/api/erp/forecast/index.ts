import request from '@/config/axios'

export interface ErpForecastRequest {
  warehouseId: number
  historyDays?: number
  autoSelect?: boolean
  selectionTarget?: 'daily' | 'lead_time'
  horizon: number
  items: {
    productId: number
    leadTime: number
    moq: number
    orderMultiple?: number
    serviceLevel: number
  }[]
}

export interface ErpForecastSubmission {
  taskId: string
  asOf: string
}

export type ErpForecastState = 'queued' | 'running' | 'succeeded' | 'failed' | 'timed_out'

export interface ErpForecastSummary {
  succeeded: number
  degraded: number
  failed: number
}

export interface ErpForecastTask {
  taskId: string
  status: ErpForecastState
  finished_at?: string | null
  error?: string | null
  summary?: ErpForecastSummary
}

export interface ErpForecastDay {
  date: string
  point: number
  quantiles: Record<string, number> | null
}

export interface ErpForecastMetrics {
  sample_count: number
  wape: number | null
  mase: number | null
  bias: number | null
}

export interface ErpForecastSeries {
  sku: string
  warehouse: string
  model: string | null
  status: 'succeeded' | 'degraded' | 'failed'
  fallback_reason: string | null
  forecast: ErpForecastDay[]
  selection?: {
    model: string
    history_days: number
    training_days: number
    candidate_count: number
    validation_wape: number | null
    target?: 'daily' | 'lead_time'
    reason: string | null
  } | null
  calendar?: {
    history_event_days: number
    used_by_model: boolean
    future_events: {
      date: string
      name: string | null
      promo_flag: number
      holiday_flag: number
      discount_rate?: number | null
      promo_phase?: 'preview' | 'peak' | 'encore' | null
    }[]
  }
  input_coverage?: {
    availability_days: number
    excluded_availability_days: number
  }
  backtest?: {
    forecast: ErpForecastMetrics
    baseline: ErpForecastMetrics
    event_forecast?: ErpForecastMetrics
    event_baseline?: ErpForecastMetrics
  } | null
  replenishment: {
    lead_time: number
    service_level: number
    current_stock: number
    eligible_in_transit: number
    moq: number
    order_multiple: number
    lead_time_demand: number | null
    lead_time_demand_quantile: number | null
    safety_stock: number | null
    net_requirement: number | null
    suggested_order_qty: number | null
    uncertainty_method: 'rolling_forecast_residuals' | 'historical_demand_blocks' | 'unavailable'
    uncertainty_sample_count: number
  }
}

export interface ErpForecastResult {
  taskId: string
  as_of: string
  horizon: number
  summary: ErpForecastSummary
  series: ErpForecastSeries[]
}

const tasksUrl = '/erp/forecast/tasks'

export const ForecastApi = {
  submit: (data: ErpForecastRequest) =>
    request.post<ErpForecastSubmission>({ url: tasksUrl, data, timeout: 35_000 }),
  getStatus: (taskId: string, signal: AbortSignal) =>
    request.get<ErpForecastTask>({ url: `${tasksUrl}/${taskId}`, signal }),
  getResult: (taskId: string, signal: AbortSignal) =>
    request.get<ErpForecastResult>({ url: `${tasksUrl}/${taskId}/result`, signal })
}
