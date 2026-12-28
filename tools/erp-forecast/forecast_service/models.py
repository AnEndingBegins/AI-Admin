"""Model adapters and causal daily data preparation."""

import logging
from collections import deque
from dataclasses import dataclass
from datetime import date, timedelta

import numpy as np

from .config import Settings
from .contracts import SeriesInput

log = logging.getLogger(__name__)
DAY = timedelta(days=1)
BASELINE = "WeightedAverage"
PHASES = ("preview", "peak", "encore")


@dataclass
class SeriesData:
    source: SeriesInput
    start: date
    observed: np.ndarray
    cleaned: np.ndarray
    features: dict
    audit: list[dict]
    calendar: dict
    enhanced: bool

    def flags(self, day, cutoff):
        entry = self.calendar.get(day)
        if entry and entry.known_at and entry.known_at > cutoff:
            return (0, 0)
        return self.features.get(day, (0, 0))

    def ml_features(self, day, cutoff):
        flags = self.flags(day, cutoff)
        if not self.enhanced:
            return flags
        entry = self.calendar.get(day)
        if not entry or not entry.known_at or entry.known_at > cutoff:
            return (*flags, -1.0, 0, 0, 0)
        # Negative is an unknown plan; a real discount is in [0, 1].
        rate = -1.0 if entry.discount_rate is None else entry.discount_rate
        return (*flags, rate, *(int(entry.promo_phase == phase) for phase in PHASES))

    def count_through(self, cutoff):
        return max(0, min(len(self.cleaned), (cutoff - self.start).days + 1))

    def actual(self, cutoff, horizon):
        result = np.full(horizon, np.nan)
        for index in range(horizon):
            position = (cutoff - self.start).days + 1 + index
            if 0 <= position < len(self.observed):
                result[index] = self.observed[position]
        return result


def prepare(source: SeriesInput, as_of: date, enhanced=False, min_available_minutes=720) -> SeriesData:
    history = {row.sale_date: row for row in source.history}
    calendar = {**history, **{row.sale_date: row for row in source.future_features}}
    features = {day: (row.promo_flag, row.holiday_flag) for day, row in calendar.items()}
    start = min(history, default=as_of + DAY)
    observed, cleaned, audit = [], [], []
    recent = deque(maxlen=28)
    for index in range((as_of - start).days + 1):
        day = start + DAY * index
        row = history.get(day)
        limited = row is not None and enhanced and row.available_minutes is not None and row.available_minutes < min_available_minutes
        if row is not None and row.stockout_flag != 1 and not limited:
            recent.append(row.sale_qty)
            observed.append(row.sale_qty)
            cleaned.append(row.sale_qty)
        else:
            # Impute from earlier observations only. Lead gaps have no training value.
            value = float(np.median(recent)) if recent else np.nan
            cleaned.append(value)
            observed.append(np.nan)
            audit.append({
                "date": day.isoformat(),
                "raw": row.sale_qty if row is not None else None,
                "cleaned": value if recent else None,
                "reason": "limited_availability" if limited else "stockout" if row is not None else "missing_date",
            })
    return SeriesData(source, start, np.array(observed, dtype=float), np.array(cleaned, dtype=float),
                      features, audit, calendar, enhanced)


@dataclass
class Prediction:
    model: str | None
    values: np.ndarray | None
    reason: str | None = None


def baseline(training, horizon, window, reason=None):
    valid = training[np.isfinite(training)][-window:]
    if not len(valid):
        return Prediction(None, None, "NO_USABLE_HISTORY")
    weights = np.arange(1, len(valid) + 1)
    return Prediction(BASELINE, np.full(horizon, np.average(valid, weights=weights)), reason)


def observed_training(series, cutoff):
    return series.observed[:series.count_through(cutoff)]


def candidate_names(series, cutoff, settings):
    raw = observed_training(series, cutoff)
    valid = raw[np.isfinite(raw)]
    share = float(np.mean(valid == 0)) if len(valid) else None
    sparse = share is not None and share >= settings.intermittent_zero_share
    return (settings.stats_intermittent if sparse else settings.stats_regular), share


def checked(values, horizon):
    result = np.asarray(values, dtype=float)
    if result.shape != (horizon,) or not np.isfinite(result).all():
        raise ValueError("Model did not return a finite forecast for every date")
    return np.maximum(result, 0)


def stats_point(name, training, horizon):
    from statsforecast.models import AutoARIMA, AutoETS, CrostonClassic, IMAPA, TSB

    models = {
        "AutoETS": lambda: AutoETS(season_length=7),
        "AutoARIMA": lambda: AutoARIMA(season_length=7, nmodels=24, approximation=True),
        "TSB": lambda: TSB(alpha_d=0.2, alpha_p=0.2),
        "IMAPA": IMAPA,
        "CrostonClassic": CrostonClassic,
    }
    return checked(models[name]().forecast(y=training, h=horizon)["mean"], horizon)


def select_stats(series, cutoff, horizon, settings, names):
    """Rank candidates on a window earlier than calibration and evaluation."""
    if np.isfinite(observed_training(series, cutoff)).sum() < settings.min_history:
        return names
    target = series.actual(cutoff, horizon)
    valid = np.isfinite(target)
    if not valid.any():
        return names
    training = series.cleaned[:series.count_through(cutoff)]
    training = training[np.isfinite(training)]
    ranked = []
    for name in names:
        try:
            prediction = stats_point(name, training, horizon)
            ranked.append((float(np.mean(np.abs(prediction[valid] - target[valid]))), name))
        except Exception:
            log.exception("Selection failed sku=%r warehouse=%r model=%s",
                          series.source.sku, series.source.warehouse, name)
    ordered = [name for _, name in sorted(ranked)]
    return ordered + [name for name in names if name not in ordered]


def predict_batch(series_list, cutoff, horizon, settings: Settings, engine, rankings, final=False, display_width=None):
    predictions = {}
    ml_ready = {}
    for index, series in enumerate(series_list):
        raw = observed_training(series, cutoff)
        training = series.cleaned[:len(raw)]
        valid = np.isfinite(raw).sum()
        min_history = settings.min_history
        if engine == "mlforecast":
            min_history = max(min_history, max(settings.ml_lags) + 7)
        if valid < min_history:
            predictions[index] = baseline(raw, horizon, settings.baseline_window, "INSUFFICIENT_HISTORY")
        elif engine == "mlforecast":
            needed = max(display_width, series.source.inventory_snapshot.lead_time) if final else horizon
            if any(cutoff + DAY * step not in series.features for step in range(1, needed + 1)):
                predictions[index] = baseline(raw, horizon, settings.baseline_window, "MISSING_FUTURE_FEATURES")
            else:
                ml_ready[index] = (series, training)
        else:
            for name in rankings[index]:
                try:
                    values = stats_point(name, training[np.isfinite(training)], horizon)
                    predictions[index] = Prediction(name, values)
                    break
                except Exception:
                    log.exception("Forecast failed sku=%r warehouse=%r model=%s cutoff=%s",
                                  series.source.sku, series.source.warehouse, name, cutoff)
            if index not in predictions:
                predictions[index] = baseline(raw, horizon, settings.baseline_window, "MODEL_ERROR")
    if ml_ready:
        try:
            predictions.update(ml_points(ml_ready, cutoff, horizon, settings))
        except Exception:
            log.exception("Global LightGBM fit or prediction failed cutoff=%s", cutoff)
        for index, (series, _) in ml_ready.items():
            if index not in predictions:
                predictions[index] = baseline(
                    observed_training(series, cutoff), horizon, settings.baseline_window, "MODEL_ERROR"
                )
    if final:
        for index, result in predictions.items():
            source = series_list[index].source
            log.log(logging.WARNING if result.reason else logging.INFO,
                    "sku=%r warehouse=%r model=%s fallback=%s", source.sku, source.warehouse,
                    result.model, result.reason)
    return predictions


def ml_points(series_map, cutoff, horizon, settings):
    import lightgbm as lgb
    import pandas as pd
    from mlforecast import MLForecast
    from mlforecast.lag_transforms import RollingMean

    columns = ["unique_id", "ds", "promo_flag", "holiday_flag"]
    enhanced = next(iter(series_map.values()))[0].enhanced
    if enhanced:
        columns += ["discount_rate", *PHASES]
    history_rows, future_rows = [], []
    scales = {}
    for index, (series, training) in series_map.items():
        available = training[np.isfinite(training)]
        scale = max(float(available.mean()), 1.0) if enhanced and len(series_map) > 1 else 1.0
        scales[index] = scale
        for offset, qty in enumerate(training):
            if np.isfinite(qty):
                day = series.start + DAY * offset
                history_rows.append((index, day, *series.ml_features(day, cutoff), qty / scale))
        for offset in range(1, horizon + 1):
            day = cutoff + DAY * offset
            future_rows.append((index, day, *series.ml_features(day, cutoff)))
    training_frame = pd.DataFrame(history_rows, columns=[*columns, "y"])
    future_frame = pd.DataFrame(future_rows, columns=columns)
    for frame in (training_frame, future_frame):
        frame["ds"] = pd.to_datetime(frame["ds"])
    model = MLForecast(
        models={"LightGBM": lgb.LGBMRegressor(
            n_estimators=80, num_leaves=15, random_state=42, verbosity=-1, n_jobs=settings.threads
        )},
        freq="D", lags=settings.ml_lags, date_features=["dayofweek", "month"], num_threads=settings.threads,
        lag_transforms={1: [RollingMean(window_size=days) for days in (7, 14, 28)]} if enhanced else None,
    )
    model.fit(training_frame, static_features=[])
    output = model.predict(horizon, X_df=future_frame)
    result = {}
    for index, forecasts in output.groupby("unique_id"):
        try:
            values = forecasts.sort_values("ds")["LightGBM"].to_numpy() * scales[int(index)]
            result[int(index)] = Prediction("LightGBM", checked(values, horizon))
        except ValueError:
            log.exception("Invalid LightGBM output for series index %s", index)
    return result
