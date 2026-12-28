"""Select a model and lookback before the rolling evaluation starts."""

from collections import defaultdict
from dataclasses import dataclass, replace
import logging

import numpy as np

from .models import BASELINE, DAY, baseline, candidate_names, observed_training, predict_batch

log = logging.getLogger(__name__)
LIGHTGBM = "LightGBM"
GROUPED_LIGHTGBM = "LightGBMGrouped"


@dataclass(frozen=True)
class Candidate:
    model: str
    days: int


def training_window(series, cutoff, days):
    end = series.count_through(cutoff)
    start = max(0, end - days)
    return replace(series, start=series.start + DAY * start,
                   observed=series.observed[start:end], cleaned=series.cleaned[start:end])


def ml_training_window(training, cutoff, horizon):
    dates = (cutoff + DAY * step for step in range(1, horizon + 1))
    return replace(training, features={**training.features,
                                       **{day: training.features.get(day, (0, 0)) for day in dates}})


def predict_candidate(series, cutoff, horizon, settings, candidate):
    training = training_window(series, cutoff, candidate.days)
    if candidate.model == BASELINE:
        return baseline(training.observed, horizon, settings.baseline_window)
    engine = "mlforecast" if candidate.model == LIGHTGBM else "statsforecast"
    if engine == "mlforecast":
        # The ERP sends explicit forecast dates. An absent entry on an older
        # cutoff's calendar means no event was recorded for that date.
        training = ml_training_window(training, cutoff, horizon)
    return predict_batch([training], cutoff, horizon, settings, engine, {0: [candidate.model]})[0]


def choose(series, holdout_start, horizon, cap, settings, predict, grouped, selection_target):
    short = min(cap, 180 if cap > 180 else 90)
    lookbacks = sorted({short, cap})
    min_history = settings.min_history
    validation = []
    lead_time = series.source.inventory_snapshot.lead_time
    for offset in (settings.backtest_stride, 0):
        cutoff = holdout_start - DAY * (horizon + offset)
        actual = series.actual(cutoff, horizon)
        complete = np.isfinite(actual[:lead_time]).all() if selection_target == "lead_time" else np.isfinite(actual).any()
        if complete and np.isfinite(observed_training(series, cutoff)[-short:]).sum() >= min_history:
            validation.append((cutoff, actual))

    fallback = Candidate(BASELINE, min(cap, settings.baseline_window))
    scored = []
    demand = 0.0
    if validation:
        earliest = validation[0][0]
        names, _ = candidate_names(series, earliest, settings)
        candidates = [fallback]
        for days in lookbacks:
            for name in names:
                candidates.append(Candidate(name, days))
            first_day = max(series.start, earliest - DAY * (days - 1))
            if series.enhanced or any(first_day <= day <= earliest and any(series.flags(day, earliest))
                                      for day in series.features):
                candidates.append(Candidate(LIGHTGBM, days))
                if grouped:
                    candidates.append(Candidate(GROUPED_LIGHTGBM, days))

        target_days = lead_time if selection_target == "lead_time" else horizon
        demand = sum(float(np.nansum(actual[:target_days])) for _, actual in validation)
        for candidate in candidates:
            errors = []
            for cutoff, actual in validation:
                prediction = predict(cutoff, candidate)
                if prediction.model != candidate.model or prediction.values is None or prediction.reason:
                    break
                if selection_target == "lead_time":
                    errors.append(float(abs((prediction.values[:lead_time] - actual[:lead_time]).sum())))
                else:
                    mask = np.isfinite(actual)
                    errors.append(float(np.abs(prediction.values[mask] - actual[mask]).sum()))
            if len(errors) == len(validation):
                scored.append((sum(errors), candidate))
        scored.sort(key=lambda row: (row[0], row[1].days, row[1].model))
    winner = scored[0][1] if scored else fallback
    return winner, {
        "model": winner.model,
        "history_days": winner.days,
        "candidate_count": len(scored),
        "validation_windows": [cutoff.isoformat() for cutoff, _ in validation],
        "validation_wape": scored[0][0] / demand if scored and demand else None,
        "target": selection_target,
        "reason": None if scored else "INSUFFICIENT_SELECTION_HISTORY",
    }


def select_automatically(series_list, payload, settings, horizon, evaluation_count):
    # A validation target can end at the oldest evaluation origin but cannot
    # extend into any evaluation target. Refit with newer observations at each origin.
    holdout_start = payload.as_of - DAY * (horizon + (max(1, evaluation_count) - 1) * settings.backtest_stride)
    cap = payload.options.history_days or min(365, settings.max_history_days)
    peer_groups = defaultdict(list)
    keys = {}
    for index, series in enumerate(series_list):
        source = series.source
        if series.enhanced and source.category:
            key = (source.warehouse, source.category, source.channel)
            keys[index] = key
            peer_groups[key].append(index)
    grouped_cache = {}

    def forecast(index, cutoff, candidate):
        if candidate.model != GROUPED_LIGHTGBM:
            return predict_candidate(series_list[index], cutoff, horizon, settings, candidate)
        key = (keys[index], cutoff, candidate.days)
        if key not in grouped_cache:
            indices = peer_groups[keys[index]]
            training = [ml_training_window(training_window(series_list[peer], cutoff, candidate.days), cutoff, horizon)
                        for peer in indices]
            points = predict_batch(training, cutoff, horizon, settings, "mlforecast", {})
            if sum(point.model == LIGHTGBM for point in points.values()) > 1:
                for point in points.values():
                    if point.model == LIGHTGBM:
                        point.model = GROUPED_LIGHTGBM
            grouped_cache[key] = {peer: points[position] for position, peer in enumerate(indices)}
        return grouped_cache[key][index]

    choices = [
        choose(series, holdout_start, horizon, cap, settings,
               lambda cutoff, candidate: forecast(index, cutoff, candidate),
               grouped=len(peer_groups.get(keys.get(index), [])) > 1,
               selection_target=payload.options.selection_target)
        for index, series in enumerate(series_list)
    ]

    def predict(cutoff):
        predictions = {}
        for index, (series, (candidate, detail)) in enumerate(zip(series_list, choices)):
            point = forecast(index, cutoff, candidate)
            if point.values is not None and detail["reason"]:
                point.reason = detail["reason"]
            predictions[index] = point
        return predictions

    live = predict(payload.as_of)
    for index, series in enumerate(series_list):
        candidate, detail = choices[index]
        detail["training_days"] = len(training_window(series, payload.as_of, candidate.days).observed)
        point = live[index]
        log.log(logging.WARNING if point.reason else logging.INFO,
                "sku=%r warehouse=%r selected=%s history_days=%s model=%s fallback=%s",
                series.source.sku, series.source.warehouse, candidate.model, candidate.days, point.model, point.reason)
    return predict, live, [detail for _, detail in choices]
