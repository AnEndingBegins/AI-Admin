"""Convert verified daily availability and dated promotion plans into ERP SQL."""

import argparse
import csv
from datetime import date
from decimal import Decimal
from pathlib import Path


def generate(source, output, tenant):
    if tenant < 1:
        raise ValueError("tenant must be positive")
    values = []
    seen = set()
    with source.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream):
            warehouse = int(row["warehouse_id"])
            product = int(row["product_id"])
            day = date.fromisoformat(row["date"])
            minutes = int(row["available_minutes"]) if row["available_minutes"] else None
            price = Decimal(row["discount_rate"]) if row["discount_rate"] else None
            phase = row["promo_phase"] or None
            known = date.fromisoformat(row["known_at"]) if row["known_at"] else None
            key = warehouse, product, day
            if key in seen or min(warehouse, product) < 1:
                raise ValueError(f"Duplicate or invalid key: {key}")
            seen.add(key)
            if minutes is not None and not 0 <= minutes <= 1440:
                raise ValueError(f"Invalid availability: {key}")
            if price is not None and (not price.is_finite() or not 0 <= price <= 1
                                      or price != price.quantize(Decimal("0.0001"))):
                raise ValueError(f"Invalid discount rate: {key}")
            if phase not in (None, "preview", "peak", "encore") or (price is not None or phase) and not known:
                raise ValueError(f"Detailed promotion plans require a phase from the accepted set and a known date: {key}")
            fields = (tenant, warehouse, product, f"'{day}'", minutes, price,
                      f"'{phase}'" if phase else None, f"'{known}'" if known else None)
            values.append("(" + ",".join("NULL" if value is None else str(value) for value in fields) + ")")
    with output.open("w", encoding="utf-8") as stream:
        stream.write("START TRANSACTION;\n")
        for start in range(0, len(values), 500):
            stream.write("INSERT IGNORE INTO erp_forecast_day_context "
                         "(tenant_id, warehouse_id, product_id, sale_date, available_minutes, "
                         "discount_rate, promo_phase, known_at) VALUES\n")
            stream.write(",\n".join(values[start:start + 500]) + ";\n")
        stream.write("COMMIT;\n")
    return len(values)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--tenant", type=int, required=True)
    args = parser.parse_args()
    print(f"Prepared {generate(args.source, args.output, args.tenant)} daily context rows")
