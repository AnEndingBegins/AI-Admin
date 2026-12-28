"""Time-ordered evaluation, empirical demand quantiles and purchasing advice."""

from dataclasses import dataclass
from datetime import date
from math import ceil

import numpy as np

from .auto_selection import select_automatically
from .contracts import TaskRequest
from .models import (
    DAY, Prediction, baseline, candidate_names, observed_training, predict_batch, prepare, select_stats,
)


@dataclass
class Fold:
    cutoff: date
    actual: np.ndarray
    point: Prediction
    comparison: Prediction


def quantile(samples, probability):
    return float(np.quantile(samples, probability, method="higher"))


def uncertainty(folds, series, cutoff, prediction, days, min_samples, step=None):
    """Calibrate errors for one forecast step or the entire lead-time window."""
    if prediction.values is None:
        return None, "unavailable", 0
    errors = []
    for fold in folds:
        if fold.point.model != prediction.model:
            continue
        if step is None:
            if np.isfinite(fold.actual[:days]).all():
                errors.append(float((fold.actual[:days] - fold.point.values[:days]).sum()))
        elif np.isfinite(fold.actual[step]):
            errors.append(float(fold.actual[step] - fold.point.values[step]))
    if len(errors) >= min_samples:
        return np.asarray(errors), "rolling_forecast_residuals", len(errors)

    # Keep demand autocorrelation by using consecutive historical totals.
    # Center on their own average so the current point prediction sets the level.
    raw = observed_training(series, cutoff)
    width = days if step is None else 1
    if len(raw) < width:
        return None, "unavailable", len(errors)
    windows = np.lib.stride_tricks.sliding_window_view(raw, width)
    totals = windows[np.isfinite(windows).all(axis=1)].sum(axis=1)
    if len(totals) < min_samples:
        return None, "unavailable", max(len(totals), len(errors))
    return totals - totals.mean(), "historical_demand_blocks", len(totals)


def metrics(folds, series, width, attribute):
    actuals, forecasts, scaled_errors = [], [], []
    for fold in folds:
        prediction = getattr(fold, attribute)
        if prediction.values is None:
            continue
        actual = fold.actual[:width]
        mask = np.isfinite(actual)
        actuals.extend(actual[mask])
        forecasts.extend(prediction.values[:width][mask])
        training = observed_training(series, fold.cutoff)
        seasonal_errors = np.abs(training[7:] - training[:-7])
        valid_scale = seasonal_errors[np.isfinite(seasonal_errors)]
        if len(valid_scale) and valid_scale.mean() > 0:
            scaled_errors.extend(np.abs(prediction.values[:width][mask] - actual[mask]) / valid_scale.mean())
    denominator = sum(actuals)
    errors = np.array(forecasts) - np.array(actuals)
    return {
        "sample_count": len(actuals),
        "actual_qty": float(denominator),
        "absolute_error_qty": float(np.abs(errors).sum()),
        "wape": float(np.abs(errors).sum() / denominator) if denominator else None,
        "mase": float(np.mean(scaled_errors)) if scaled_errors else None,
        "mase_sample_count": len(scaled_errors),
        "bias": float(errors.sum() / denominator) if denominator else None,
        "wape_bias_reason": None if denominator else ("ZERO_ACTUAL_TOTAL" if actuals else "NO_EVALUATION_POINTS"),
        "mase_reason": None if scaled_errors else ("NO_POSITIVE_SEASONAL_SCALE" if actuals else "NO_EVALUATION_POINTS"),
    }


def replenish(series, cutoff, point, lead_errors, method, samples, service):
    stock = series.source.inventory_snapshot
    protection_end = cutoff + DAY * stock.lead_time
    eligible = stock.in_transit_qty
    if stock.receipts:
        eligible = sum(row.qty for row in stock.receipts if cutoff < row.expected_date <= protection_end)
    excluded = sum(row.qty for row in stock.receipts) - eligible if stock.receipts else 0
    demand = float(point.values[:stock.lead_time].sum()) if point.values is not None else None
    upper = max(0.0, demand + quantile(lead_errors, service)) if lead_errors is not None else None
    safety = max(0.0, upper - demand) if upper is not None else None
    net = demand + safety - stock.current_stock - eligible if safety is not None else None
    multiple = stock.order_multiple if stock.order_multiple is not None else (stock.moq or 1)
    suggested = None
    if net is not None:
        suggested = ceil(max(stock.moq, net) / multiple) * multiple if net > 0 else 0
    return {
        "lead_time": stock.lead_time, "service_level": service,
        "protection_end": protection_end.isoformat(), "moq": stock.moq, "order_multiple": multiple,
        "current_stock": stock.current_stock, "eligible_in_transit": eligible, "excluded_in_transit": excluded,
        "in_transit_basis": "dated_receipts" if stock.receipts else "assumed_within_lead_time",
        "lead_time_demand": demand, "lead_time_demand_quantile": upper, "safety_stock": safety,
        "net_requirement": net, "suggested_order_qty": suggested,
        "uncertainty_method": method, "uncertainty_sample_count": samples,
        "reason": "NO_RELIABLE_LEAD_TIME_QUANTILE" if upper is None else None,
    }


def collect_folds(payload, settings, series_list, predict, horizon, count, first_offset):
    all_folds = [[] for _ in series_list]
    for offset in reversed(range(first_offset, first_offset + count)):
        cutoff = payload.as_of - DAY * (horizon + offset * settings.backtest_stride)
        if not any(np.isfinite(observed_training(series, cutoff)).any() for series in series_list):
            continue
        points = predict(cutoff)
        for index, series in enumerate(series_list):
            all_folds[index].append(Fold(
                cutoff, series.actual(cutoff, horizon), points[index],
                baseline(observed_training(series, cutoff), horizon, settings.baseline_window),
            ))
    return all_folds


def evaluate(folds, calibration, data, display_horizon, settings, service):
    lead = data.source.inventory_snapshot.lead_time
    covered, lead_abs, lead_bias = [], [], []
    windows, event_folds = [], []
    for fold in folds:
        if fold.point.values is None:
            continue
        actual = fold.actual[:display_horizon]
        mask = np.isfinite(actual)
        event_days = [any(data.features.get(fold.cutoff + DAY * step, (0, 0)))
                      for step in range(1, display_horizon + 1)]
        event_folds.append(Fold(fold.cutoff, np.where(event_days, actual, np.nan), fold.point, fold.comparison))
        window = {
            "cutoff": fold.cutoff.isoformat(), "model": fold.point.model,
            "fallback_reason": fold.point.reason, "sample_count": int(mask.sum()),
            "actual_qty": float(actual[mask].sum()) if mask.any() else None,
            "forecast_qty": float(fold.point.values[:display_horizon][mask].sum()) if mask.any() else None,
            "baseline_qty": float(fold.comparison.values[:display_horizon][mask].sum())
            if mask.any() and fold.comparison.values is not None else None,
            "lead_time_actual": None, "lead_time_forecast": None, "lead_time_quantile": None,
        }
        if np.isfinite(fold.actual[:lead]).all():
            target = float(fold.actual[:lead].sum())
            mean = float(fold.point.values[:lead].sum())
            window.update(lead_time_actual=target, lead_time_forecast=mean)
            lead_abs.append(abs(mean - target))
            lead_bias.append(mean - target)
            # Only use calibration outcomes fully observed at this forecast origin.
            known = [row for row in calibration if row.cutoff + DAY * lead <= fold.cutoff]
            errors, _, _ = uncertainty(known, data, fold.cutoff, fold.point, lead, settings.min_calibration_samples)
            if errors is not None:
                limit = max(0.0, mean + quantile(errors, service))
                covered.append(target <= limit)
                window["lead_time_quantile"] = limit
        windows.append(window)
    return {
        "forecast": metrics(folds, data, display_horizon, "point"),
        "baseline": metrics(folds, data, display_horizon, "comparison"),
        "event_forecast": metrics(event_folds, data, display_horizon, "point"),
        "event_baseline": metrics(event_folds, data, display_horizon, "comparison"),
        "lead_time_mae": float(np.mean(lead_abs)) if lead_abs else None,
        "lead_time_bias_qty": float(np.mean(lead_bias)) if lead_bias else None,
        "lead_time_quantile_coverage": sum(covered) / len(covered) if covered else None,
        "coverage_sample_count": len(covered),
        "windows": windows,
    }


def calculate(payload: TaskRequest, settings):
    engine = payload.options.engine or settings.engine
    width = payload.options.horizon or settings.horizon
    horizon = max(width, max(item.inventory_snapshot.lead_time for item in payload.series))
    series_list = [prepare(source, payload.as_of, payload.options.enhanced_features, settings.min_available_minutes)
                   for source in payload.series]
    # Separate the full date ranges of selection, calibration and evaluation.
    evaluation_count = settings.backtest_windows if payload.options.run_backtest else 0
    gap = ceil(horizon / settings.backtest_stride) - 1
    calibration_offset = evaluation_count + gap if evaluation_count else 0
    selection_offset = calibration_offset + settings.calibration_windows + gap
    selection_cutoff = payload.as_of - DAY * (horizon + selection_offset * settings.backtest_stride)
    live_rankings, honest_rankings = {}, {}
    selections = [None] * len(series_list)
    if payload.options.auto_select:
        engine = "auto"
        predict, live, selections = select_automatically(series_list, payload, settings, horizon, evaluation_count)
    elif engine == "statsforecast":
        for index, data in enumerate(series_list):
            names, zero_share = candidate_names(data, selection_cutoff, settings)
            honest_rankings[index] = select_stats(data, selection_cutoff, horizon, settings, names)
            current_names, _ = candidate_names(data, payload.as_of, settings)
            live_rankings[index] = honest_rankings[index] if zero_share is not None and names == current_names else current_names
    if not payload.options.auto_select:
        def predict(cutoff):
            return predict_batch(series_list, cutoff, horizon, settings, engine, honest_rankings)

        live = predict_batch(series_list, payload.as_of, horizon, settings, engine, live_rankings,
                             final=True, display_width=width)
    calibration = collect_folds(
        payload, settings, series_list, predict, horizon,
        # Each fold provides at most one sample for any given prediction step
        # or lead-time total. Auto mode can skip fits that cannot reach the minimum.
        0 if payload.options.auto_select and settings.calibration_windows < settings.min_calibration_samples
        else settings.calibration_windows, calibration_offset,
    )
    evaluation = collect_folds(payload, settings, series_list, predict, horizon, evaluation_count, 0)
    results = []
    for index, data in enumerate(series_list):
        point = live[index]
        _, zero_share = candidate_names(data, payload.as_of, settings)
        inventory = data.source.inventory_snapshot
        service = inventory.service_level or settings.default_service_level
        probabilities = sorted({0.1, 0.5, 0.9, 0.95, service})
        forecasts = []
        if point.values is not None:
            for step, value in enumerate(point.values[:width]):
                errors, method, sample_count = uncertainty(
                    calibration[index], data, payload.as_of, point, 1, settings.min_calibration_samples, step
                )
                forecasts.append({
                    "date": (payload.as_of + DAY * (step + 1)).isoformat(),
                    "point": float(value),
                    "quantiles": {str(p): max(0.0, float(value) + quantile(errors, p)) for p in probabilities}
                    if errors is not None else None,
                    "uncertainty_method": method,
                    "uncertainty_sample_count": sample_count,
                })
        lead_estimate = uncertainty(
            calibration[index], data, payload.as_of, point, inventory.lead_time, settings.min_calibration_samples
        )
        results.append({
            "sku": data.source.sku, "warehouse": data.source.warehouse,
            "status": "failed" if point.values is None else "degraded" if point.reason else "succeeded",
            "model": point.model, "fallback_reason": point.reason,
            "selection": selections[index],
            "calendar": {
                "history_event_days": sum(bool(row.promo_flag or row.holiday_flag) for row in data.source.history),
                "future_events": [
                    {"date": row.sale_date.isoformat(), "name": row.event_name,
                     "promo_flag": row.promo_flag, "holiday_flag": row.holiday_flag,
                     "discount_rate": row.discount_rate, "promo_phase": row.promo_phase}
                    for row in sorted(data.source.future_features, key=lambda row: row.sale_date)
                    if row.sale_date <= payload.as_of + DAY * max(width, inventory.lead_time)
                    and (row.known_at is None or row.known_at <= payload.as_of)
                    and (row.promo_flag or row.holiday_flag or row.promo_phase or row.discount_rate)
                ],
                "used_by_model": point.model in ("LightGBM", "LightGBMGrouped"),
            },
            "intermittent_demand": zero_share is not None and zero_share >= settings.intermittent_zero_share,
            "observed_zero_share": zero_share,
            "stockout_data_available": any(row.stockout_flag is not None or row.available_minutes is not None
                                           for row in data.source.history),
            "input_coverage": {
                "availability_days": sum(row.available_minutes is not None for row in data.source.history),
                "excluded_availability_days": sum(row["reason"] == "limited_availability" for row in data.audit),
                "category": data.source.category,
                "channel": data.source.channel,
            },
            "cleaning": data.audit, "forecast": forecasts,
            "replenishment": replenish(data, payload.as_of, point, *lead_estimate, service),
            "backtest": evaluate(
                evaluation[index], calibration[index], data, width, settings, service
            ) if evaluation_count else None,
        })
    return {
        "as_of": payload.as_of.isoformat(), "engine": engine, "horizon": width, "internal_horizon": horizon,
        "summary": {state: sum(row["status"] == state for row in results)
                    for state in ("succeeded", "degraded", "failed")},
        "series": results,
    }
