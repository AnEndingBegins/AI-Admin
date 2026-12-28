from datetime import date, timedelta
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator

from .config import Engine, Settings

Code = Annotated[str, Field(min_length=1, max_length=120, pattern=r"\S")]
Quantity = Annotated[int, Field(ge=0, le=1_000_000_000, strict=True)]
Flag = Literal[0, 1]


class Record(BaseModel):
    model_config = ConfigDict(extra="forbid", allow_inf_nan=False)


class CalendarDay(Record):
    sale_date: date
    promo_flag: Flag = 0
    holiday_flag: Flag = 0
    event_name: str | None = Field(default=None, max_length=120)
    known_at: date | None = None
    discount_rate: float | None = Field(default=None, ge=0, le=1)
    promo_phase: Literal["preview", "peak", "encore"] | None = None

    @model_validator(mode="after")
    def dated_plan(self):
        if (self.discount_rate is not None or self.promo_phase is not None) and self.known_at is None:
            raise ValueError("Detailed promotion plans require known_at")
        return self


class History(CalendarDay):
    sale_qty: Quantity
    stockout_flag: Flag | None = None
    available_minutes: int | None = Field(default=None, ge=0, le=1440, strict=True)


class FutureFeatures(CalendarDay):
    promo_flag: Flag
    holiday_flag: Flag


class Receipt(Record):
    expected_date: date
    qty: Quantity


class Inventory(Record):
    lead_time: int = Field(ge=1, strict=True)
    moq: Quantity = 1
    order_multiple: int | None = Field(default=None, ge=1, le=1_000_000_000, strict=True)
    service_level: float | None = Field(default=None, gt=0.5, lt=1)
    current_stock: Quantity
    in_transit_qty: Quantity = 0
    receipts: list[Receipt] = Field(default_factory=list, max_length=200)

    @model_validator(mode="after")
    def no_double_counting(self):
        if self.receipts and self.in_transit_qty:
            raise ValueError("Provide receipts or in_transit_qty, not both")
        return self


class FreppleKey(Record):
    item: Code
    location: Code
    customer: Code


class SeriesInput(Record):
    sku: Code
    warehouse: Code
    category: Code | None = None
    channel: Code | None = None
    history: list[History]
    future_features: list[FutureFeatures] = Field(default_factory=list)
    inventory_snapshot: Inventory
    frepple: FreppleKey | None = None


class Options(Record):
    engine: Engine | None = None
    auto_select: bool = False
    history_days: int | None = Field(default=None, ge=1, strict=True)
    enhanced_features: bool = False
    selection_target: Literal["daily", "lead_time"] = "daily"
    horizon: int | None = Field(default=None, ge=1, strict=True)
    run_backtest: bool = True
    export_replenishment: bool | None = None
    export_frepple: bool | None = None


class TaskRequest(Record):
    as_of: date
    series: list[SeriesInput] = Field(min_length=1)
    options: Options = Field(default_factory=Options)


def validate_request(payload: TaskRequest, settings: Settings):
    """Check the batch before accepting a durable job."""
    if len(payload.series) > settings.max_series:
        raise ValueError("Too many SKU + warehouse series")
    if (payload.options.horizon or settings.horizon) > settings.max_horizon:
        raise ValueError("Forecast horizon exceeds max_horizon")
    if payload.options.history_days and payload.options.history_days > settings.max_history_days:
        raise ValueError("Lookback limit exceeds max_history_days")
    if not date(1900, 1, 1) <= payload.as_of <= date(2200, 1, 1):
        raise ValueError("as_of must be between 1900-01-01 and 2200-01-01")
    earliest = payload.as_of - timedelta(days=settings.max_history_days - 1)
    latest = payload.as_of + timedelta(days=settings.max_horizon)
    keys = set()
    for series in payload.series:
        key = (series.sku, series.warehouse)
        if key in keys:
            raise ValueError(f"Duplicate SKU + warehouse: {key}")
        keys.add(key)
        if series.inventory_snapshot.lead_time > settings.max_horizon:
            raise ValueError(f"Lead time exceeds max_horizon: {key}")
        for rows, low, high, label in (
            (series.history, earliest, payload.as_of, "history"),
            (series.future_features, payload.as_of + timedelta(days=1), latest, "future"),
        ):
            days = {row.sale_date for row in rows}
            if len(days) != len(rows) or any(not low <= day <= high for day in days):
                raise ValueError(f"Duplicate or out-of-range {label} dates: {key}")
