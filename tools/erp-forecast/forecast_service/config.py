import os
from pathlib import Path
from typing import Literal

import yaml
from pydantic import BaseModel, ConfigDict, Field, model_validator

ROOT = Path(__file__).resolve().parents[1]
Engine = Literal["statsforecast", "mlforecast"]


class Settings(BaseModel):
    model_config = ConfigDict(extra="forbid")

    engine: Engine = "statsforecast"
    horizon: int = Field(30, ge=1)
    default_service_level: float = Field(0.95, gt=0.5, lt=1)
    stats_regular: list[Literal["AutoETS", "AutoARIMA"]] = Field(
        default_factory=lambda: ["AutoETS", "AutoARIMA"], min_length=1
    )
    stats_intermittent: list[Literal["TSB", "IMAPA", "CrostonClassic"]] = Field(
        default_factory=lambda: ["TSB", "IMAPA", "CrostonClassic"], min_length=1
    )
    min_history: int = Field(42, ge=14)
    min_available_minutes: int = Field(720, ge=1, le=1440)
    intermittent_zero_share: float = Field(0.60, ge=0, le=1)
    baseline_window: int = Field(28, ge=1)
    ml_lags: list[int] = Field(default_factory=lambda: [1, 7, 14, 28], min_length=1)
    backtest_windows: int = Field(3, ge=1, le=12)
    backtest_stride: int = Field(14, ge=1)
    calibration_windows: int = Field(8, ge=1, le=30)
    min_calibration_samples: int = Field(20, ge=2)
    max_series: int = Field(500, ge=1)
    max_history_days: int = Field(730, ge=14)
    max_horizon: int = Field(90, ge=1, le=365)
    max_request_bytes: int = Field(33554432, ge=1024)
    queue_size: int = Field(4, ge=1)
    timeout_seconds: float = Field(900, gt=0)
    threads: int = Field(1, ge=1, le=8)
    database: Path = ROOT / "data/forecast.sqlite3"
    export_dir: Path = ROOT / "data/exports"
    json_enabled: bool = True
    export_replenishment: bool = True
    export_frepple: bool = False
    frepple_default_customer: str | None = None

    @model_validator(mode="after")
    def check_limits(self):
        if self.horizon > self.max_horizon or self.min_history > self.max_history_days:
            raise ValueError("Default horizon and history must fit the configured limits")
        if min(self.ml_lags) < 1 or max(self.ml_lags) >= self.max_history_days:
            raise ValueError("ML lags must fit the configured history limit")
        return self


def load_settings() -> Settings:
    path = Path(os.environ.get("ERP_FORECAST_CONFIG", ROOT / "config.yaml")).resolve()
    with path.open(encoding="utf-8") as source:
        values = yaml.safe_load(source) or {}
    for key in ("database", "export_dir"):
        if key in values:
            values[key] = (path.parent / values[key]).resolve()
    return Settings.model_validate(values)
