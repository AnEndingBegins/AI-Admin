"""Generate SQL from the annual retail fixture and optional ERP calendar CSV."""

import argparse
import csv
from datetime import date
from pathlib import Path


def entries(path, annual):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream):
            promo, holiday = int(row["promo_flag"]), int(row["holiday_flag"])
            if promo not in (0, 1) or holiday not in (0, 1):
                raise ValueError("Calendar flags must be 0 or 1")
            if annual and not (promo or holiday):
                continue
            key = int(row["warehouse_id"]), int(row["product_id"]), date.fromisoformat(row["date"])
            name = row["event" if annual else "event_name"].strip()
            if min(key[:2]) < 1 or not 1 <= len(name) <= 120:
                raise ValueError(f"Invalid calendar row: {key}")
            yield key, (name, promo, holiday)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--daily-sales", type=Path, help="Annual fixture from import_public_retail.py")
    parser.add_argument("--calendar", type=Path, help="Additional product/warehouse events")
    parser.add_argument("--tenant", type=int, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.tenant < 1 or not (args.daily_sales or args.calendar):
        parser.error("Provide a positive tenant and at least one source")
    events = {}
    if args.daily_sales:
        events.update(entries(args.daily_sales, annual=True))
    if args.calendar:
        events.update(entries(args.calendar, annual=False))
    values = []
    for (warehouse, product, day), (name, promo, holiday) in sorted(events.items()):
        encoded = name.encode("utf-8").hex()
        values.append(f"({args.tenant},{warehouse},{product},'{day}',CONVERT(X'{encoded}' USING utf8mb4),{promo},{holiday})")
    with args.output.open("w", encoding="utf-8") as output:
        for start in range(0, len(values), 500):
            output.write("INSERT IGNORE INTO erp_forecast_calendar "
                         "(tenant_id, warehouse_id, product_id, event_date, event_name, promo_flag, holiday_flag) VALUES\n")
            output.write(",\n".join(values[start:start + 500]) + ";\n")
    print(f"Prepared {len(values)} calendar records")


if __name__ == "__main__":
    main()
