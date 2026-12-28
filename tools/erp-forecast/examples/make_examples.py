"""Regenerate the deterministic example CSV and equivalent ERP JSON payload."""

import csv
import json
import sys
from datetime import date, timedelta
from pathlib import Path
from random import Random

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from forecast_service.csv_input import read_csv


def main():
    output = Path(__file__).resolve().parent
    as_of = date(2026, 6, 30)
    rng = Random(42)
    columns = [
        "row_type", "as_of", "sku", "warehouse", "sale_date", "sale_qty", "promo_flag", "holiday_flag",
        "stockout_flag", "lead_time", "moq", "order_multiple", "service_level", "current_stock",
        "in_transit_qty", "frepple_item", "frepple_location", "frepple_customer",
    ]
    with (output / "batch.csv").open("w", encoding="utf-8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=columns)
        writer.writeheader()
        for sku, warehouse, days, lead_time, stock, transit in (
            ("BAG-101", "US-LAX", 252, 14, 35, 20),
            ("TAPE-207", "DE-HAM", 252, 10, 12, 0),
            ("MUG-NEW", "US-LAX", 28, 5, 4, 1),
        ):
            key = {"sku": sku, "warehouse": warehouse}
            writer.writerow(key | {
                "row_type": "inventory", "as_of": as_of, "lead_time": lead_time,
                "moq": 12, "order_multiple": 6, "service_level": 0.95, "current_stock": stock,
                "in_transit_qty": transit, "frepple_item": sku, "frepple_location": warehouse,
                "frepple_customer": "ONLINE",
            })
            for offset in range(1 - days, 31):
                day = as_of + timedelta(days=offset)
                if sku == "BAG-101" and offset == -56:
                    continue
                promo = int(day.day in (9, 10, 11))
                holiday = int(day.strftime("%m-%d") in ("01-01", "05-01", "07-04"))
                base = key | {"sale_date": day, "promo_flag": promo, "holiday_flag": holiday}
                if offset > 0:
                    writer.writerow(base | {"row_type": "future"})
                    continue
                if sku == "TAPE-207":
                    qty = rng.randint(8, 24) if rng.random() < 0.22 else 0
                elif sku == "MUG-NEW":
                    qty = rng.randint(1, 7)
                else:
                    qty = 17 + 6 * (day.weekday() >= 4) + 10 * promo + 5 * holiday + rng.randint(-4, 4)
                stockout = int(sku == "BAG-101" and offset in (-38, -37))
                writer.writerow(base | {"row_type": "history", "stockout_flag": stockout,
                                        "sale_qty": 0 if stockout else qty})
    model = read_csv(output / "batch.csv", export_frepple=True)
    payload = model.model_dump(mode="json", exclude_none=True)
    # Keep one record per line so a reviewer can skim the sample quickly.
    entries = []
    for series in payload.pop("series"):
        headers = {key: value for key, value in series.items() if not isinstance(value, list)}
        parts = [f"      {json.dumps(key)}: {json.dumps(value)}" for key, value in headers.items()]
        for collection in ("history", "future_features"):
            rows = ",\n".join(f"        {json.dumps(row)}" for row in series[collection])
            parts.append(f'      "{collection}": [\n{rows}\n      ]')
        entries.append("    {\n" + ",\n".join(parts) + "\n    }")
    compact = ",\n".join(f"  {json.dumps(key)}: {json.dumps(value)}" for key, value in payload.items())
    example = "{\n" + compact + ',\n  "series": [\n' + ",\n".join(entries) + "\n  ]\n}\n"
    (output / "batch.json").write_text(example, encoding="utf-8")


if __name__ == "__main__":
    main()
