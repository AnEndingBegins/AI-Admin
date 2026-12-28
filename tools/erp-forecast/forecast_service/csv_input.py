"""Convert a local CSV to the same request the Java ERP sends."""

import argparse
import csv
import json
from pathlib import Path
from urllib.request import Request, urlopen

from .config import load_settings
from .contracts import TaskRequest, validate_request


def integers(row, names):
    return {field: int(row[field]) for field in names if row.get(field)}


def read_csv(path: Path, **options) -> TaskRequest:
    groups = {}
    dates = set()
    with path.open(encoding="utf-8-sig", newline="") as stream:
        rows = csv.DictReader(stream)
        required = {"as_of", "sku", "warehouse", "sale_date", "sale_qty", "lead_time", "current_stock"}
        if not required.issubset(rows.fieldnames or ()):
            raise ValueError(f"Missing CSV columns: {', '.join(sorted(required - set(rows.fieldnames or ())))}")
        for line, row in enumerate(rows, 2):
            try:
                if None in row or any(value is None for value in row.values()):
                    raise ValueError("Column count does not match header")
                row = {key: value.strip() for key, value in row.items()}
                if row["as_of"]:
                    dates.add(row["as_of"])
                key = (row["sku"], row["warehouse"])
                group = groups.setdefault(key, {"sku": key[0], "warehouse": key[1],
                                                "history": [], "future_features": []})
                row_type = row.get("row_type") or "history"
                if row_type == "history":
                    group["history"].append({"sale_date": row["sale_date"], "sale_qty": int(row["sale_qty"])}
                                            | integers(row, ("promo_flag", "holiday_flag", "stockout_flag")))
                elif row_type == "future":
                    group["future_features"].append({"sale_date": row["sale_date"]}
                                                    | integers(row, ("promo_flag", "holiday_flag")))
                elif row_type != "inventory":
                    raise ValueError(f"Unrecognized row_type {row_type}")
                if row_type == "inventory" and not row["lead_time"]:
                    raise ValueError("An inventory row requires lead_time")
                if row["lead_time"]:
                    inventory = integers(row, ("lead_time", "current_stock", "in_transit_qty", "moq", "order_multiple"))
                    if row.get("service_level"):
                        inventory["service_level"] = float(row["service_level"])
                    if "inventory_snapshot" in group and group["inventory_snapshot"] != inventory:
                        raise ValueError("Conflicting inventory snapshots")
                    group["inventory_snapshot"] = inventory
                mapping = {field: row.get(f"frepple_{field}") for field in ("item", "location", "customer")}
                if any(mapping.values()):
                    if "frepple" in group and group["frepple"] != mapping:
                        raise ValueError("Conflicting Frepple mappings")
                    group["frepple"] = mapping
            except ValueError as exc:
                raise ValueError(f"CSV line {line}: {exc}") from exc
    if len(dates) != 1:
        raise ValueError("CSV must contain one common as_of date")
    return TaskRequest.model_validate({"as_of": dates.pop(), "series": list(groups.values()), "options": options})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path)
    parser.add_argument("--engine", choices=["statsforecast", "mlforecast"])
    parser.add_argument("--horizon", type=int)
    parser.add_argument("--frepple", action="store_true", default=None)
    parser.add_argument("--skip-backtest", action="store_true")
    parser.add_argument("--output", type=Path)
    parser.add_argument("--submit", help="Service URL, e.g. http://127.0.0.1:18765")
    args = parser.parse_args()
    try:
        payload = read_csv(args.csv, engine=args.engine, horizon=args.horizon,
                           export_frepple=args.frepple, run_backtest=not args.skip_backtest)
        validate_request(payload, load_settings())
    except ValueError as exc:
        parser.error(str(exc))
    body = payload.model_dump_json(indent=2)
    if args.output:
        args.output.write_text(body + "\n", encoding="utf-8")
    if args.submit:
        request = Request(args.submit.rstrip("/") + "/v1/tasks", data=body.encode("utf-8"),
                          headers={"Content-Type": "application/json"})
        with urlopen(request, timeout=30) as response:
            print(json.dumps(json.load(response), ensure_ascii=False))
    elif not args.output:
        print(body)


if __name__ == "__main__":
    main()
