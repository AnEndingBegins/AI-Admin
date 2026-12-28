import csv
import io
import json
import time
from pathlib import Path

import numpy as np
import pytest
from fastapi.testclient import TestClient

from forecast_service.api import create_app
from forecast_service.calculation import calculate, replenish
from forecast_service.config import Settings
from forecast_service.contracts import TaskRequest
from forecast_service.csv_input import read_csv
from forecast_service.models import DAY, Prediction, predict_batch, prepare

EXAMPLES = Path(__file__).resolve().parents[1] / "examples"


def sample():
    return json.loads((EXAMPLES / "batch.json").read_text(encoding="utf-8"))


def await_job(client, path, timeout=90):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        state = client.get(path).json()
        if state["status"] in {"succeeded", "failed", "timed_out"}:
            return state
        time.sleep(0.1)
    pytest.fail(f"Job still {state['status']}: {path}")


def test_csv_matches_json_and_cleaning_preserves_zeros():
    payload = TaskRequest.model_validate(sample())
    assert read_csv(EXAMPLES / "batch.csv", export_frepple=True) == payload
    regular = prepare(payload.series[0], payload.as_of)
    assert len(regular.audit) == 3 and np.isnan(regular.observed).sum() == 3
    assert {row["reason"] for row in regular.audit} == {"missing_date", "stockout"}
    sparse = prepare(payload.series[1], payload.as_of)
    assert (sparse.observed == 0).sum() > 150
    assert not sparse.audit


def test_buys_multiple_using_lead_time_total_and_dated_receipts():
    body = sample()
    body["series"][0]["inventory_snapshot"].update({
        "lead_time": 3, "current_stock": 8, "in_transit_qty": 0,
        "receipts": [{"expected_date": "2026-07-03", "qty": 3}, {"expected_date": "2026-07-04", "qty": 50}],
    })
    payload = TaskRequest.model_validate(body)
    data = prepare(payload.series[0], payload.as_of)
    point = Prediction("Example", np.array([10.0, 9.0, 11.0, 99.0]))
    result = replenish(data, payload.as_of, point, np.array([-5.0, 8.0]), "test", 2, 0.95)
    assert result["lead_time_demand"] == 30
    assert result["safety_stock"] == 8
    assert result["net_requirement"] == 27
    assert result["suggested_order_qty"] == 30
    assert result["excluded_in_transit"] == 50
    assert replenish(data, payload.as_of, point, None, "unavailable", 0, 0.95)["suggested_order_qty"] is None


def test_auto_selection_uses_earlier_validation_and_reports_calendar(monkeypatch):
    as_of = TaskRequest.model_validate(sample()).as_of
    body = sample()
    body["options"].update(auto_select=True, history_days=365)
    body["series"] = body["series"][:1]
    series = body["series"][0]
    series["history"] = [
        {"sale_date": as_of - DAY * offset, "sale_qty": 30 if offset < 58 else 20,
         "promo_flag": int(offset in (110, 10))}
        for offset in reversed(range(365))
    ]
    series["future_features"] = [
        {"sale_date": as_of + DAY, "promo_flag": 0, "holiday_flag": 1, "event_name": "Holiday"}
    ]
    calls = []

    def candidate_predict(series, cutoff, horizon, settings, candidate):
        calls.append((cutoff, candidate))
        value = 20 if candidate.model == "LightGBM" and candidate.days == 180 else 15
        return Prediction(candidate.model, np.full(horizon, value))

    monkeypatch.setattr("forecast_service.auto_selection.predict_candidate", candidate_predict)
    payload = TaskRequest.model_validate(body)
    result = calculate(payload, Settings(backtest_windows=3, backtest_stride=14))["series"][0]
    selected = result["selection"]
    earliest_evaluation = min(window["cutoff"] for window in result["backtest"]["windows"])
    assert max(selected["validation_windows"]) == (as_of - DAY * 88).isoformat()
    assert earliest_evaluation == (as_of - DAY * 58).isoformat()
    assert (selected["model"], selected["history_days"], selected["validation_wape"]) == ("LightGBM", 180, 0)
    assert all(option.model == "LightGBM" and option.days == 180
               for cutoff, option in calls if cutoff.isoformat() >= earliest_evaluation)
    assert result["backtest"]["forecast"]["sample_count"] == 90
    assert result["backtest"]["event_forecast"]["sample_count"] == 1
    assert result["calendar"]["future_events"][0]["name"] == "Holiday"
    assert result["calendar"]["used_by_model"]


def test_enhanced_features_mask_partial_stock_and_future_plan():
    body = sample()
    source = body["series"][0]
    source["history"][0]["available_minutes"] = 120
    first = source["future_features"][0]
    first.update(promo_flag=1, discount_rate=0.2, promo_phase="preview", known_at=first["sale_date"])
    payload = TaskRequest.model_validate(body)
    data = prepare(payload.series[0], payload.as_of, enhanced=True)
    assert np.isnan(data.observed[0])
    assert data.audit[0]["reason"] == "limited_availability"
    upcoming = payload.as_of + DAY
    assert data.ml_features(upcoming, payload.as_of)[:2] == (0, 0)
    assert data.ml_features(upcoming, payload.as_of)[2] == -1
    assert data.ml_features(upcoming, upcoming) == (1, first["holiday_flag"], 0.2, 1, 0, 0)
    group = [data, prepare(payload.series[1], payload.as_of, enhanced=True)]
    forecasts = predict_batch(group, payload.as_of, 30, Settings(), "mlforecast", {})
    assert all(result.model == "LightGBM" for result in forecasts.values())


@pytest.mark.parametrize("engine", ["statsforecast", "mlforecast"])
def test_real_job_and_exports(tmp_path, engine):
    settings = Settings(
        engine=engine, database=tmp_path / "jobs.db", export_dir=tmp_path / "exports",
        stats_regular=["AutoETS"], stats_intermittent=["TSB"], calibration_windows=2, backtest_windows=2,
    )
    body = sample()
    with TestClient(create_app(settings)) as client:
        headers = {"Idempotency-Key": "ERP-invoice-2026-06-30"}
        accepted = client.post("/v1/tasks", json=body, headers=headers)
        assert accepted.status_code == 202, accepted.text
        assert client.post("/v1/tasks", json=body, headers=headers).json() == accepted.json()
        body["options"]["horizon"] = 15
        assert client.post("/v1/tasks", json=body, headers=headers).status_code == 409
        state = await_job(client, accepted.headers["Location"])
        assert state["status"] == "succeeded", state
        assert state["summary"] == {"succeeded": 2, "degraded": 1, "failed": 0}
        result = client.get(state["resultUrl"]).json()
        assert result["engine"] == engine
        regular, sparse, short = result["series"]
        assert regular["model"] == ("AutoETS" if engine == "statsforecast" else "LightGBM")
        assert sparse["model"] == ("TSB" if engine == "statsforecast" else "LightGBM")
        assert regular["backtest"]["forecast"]["sample_count"] > 0
        assert len(regular["forecast"]) == 30 and regular["forecast"][0]["quantiles"] is not None
        assert regular["replenishment"]["suggested_order_qty"] > 0
        assert short["fallback_reason"] == "INSUFFICIENT_HISTORY"
        for kind, url in state["exports"].items():
            response = client.get(url)
            assert response.status_code == 200
            rows = list(csv.DictReader(io.StringIO(response.content.decode("utf-8-sig"))))
            assert rows
            if kind == "frepple":
                assert len(rows) == 90 and rows[0]["customer"] == "ONLINE"
                assert float(rows[0]["forecastoverride"]) == regular["forecast"][0]["point"]
    with TestClient(create_app(settings)) as client:
        assert client.get(state["resultUrl"]).json()["taskId"] == state["taskId"]


def test_timeout_and_request_bounds(tmp_path):
    settings = Settings(database=tmp_path / "jobs.db", export_dir=tmp_path / "exports", timeout_seconds=0.01,
                        max_request_bytes=100_000, max_series=1)
    with TestClient(create_app(settings)) as client:
        assert client.post("/v1/tasks", content=b"x" * 100_001).status_code == 413
        body = sample()
        assert client.post("/v1/tasks", json=body).status_code == 422
        body["series"] = body["series"][:1]
        accepted = client.post("/v1/tasks", json=body)
        assert accepted.status_code == 202
        state = await_job(client, accepted.headers["Location"], timeout=10)
        assert state["status"] == "timed_out"
        assert state["error"] == "TASK_TIMEOUT"
        assert client.get(accepted.headers["Location"] + "/result").status_code == 409
