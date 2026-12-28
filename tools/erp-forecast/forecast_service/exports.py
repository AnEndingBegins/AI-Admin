import csv
from datetime import date, timedelta
from pathlib import Path


def write_csv(path, columns, rows, encoding="utf-8"):
    with path.open("w", encoding=encoding, newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=columns)
        writer.writeheader()
        writer.writerows(rows)


def export_results(result, payload, settings, directory: Path):
    files = {}
    warnings = []
    options = payload.options
    replenish_enabled = settings.export_replenishment if options.export_replenishment is None else options.export_replenishment
    frepple_enabled = settings.export_frepple if options.export_frepple is None else options.export_frepple
    if replenish_enabled:
        columns = [
            "sku", "warehouse", "status", "model", "fallback_reason", "lead_time", "protection_end",
            "service_level", "moq", "order_multiple", "current_stock", "eligible_in_transit", "excluded_in_transit",
            "in_transit_basis", "lead_time_demand", "lead_time_demand_quantile", "safety_stock",
            "net_requirement", "suggested_order_qty", "uncertainty_method", "uncertainty_sample_count", "reason",
        ]
        write_csv(directory / "replenishment.csv", columns, (
            {column: row.get(column) for column in columns} | row["replenishment"] for row in result["series"]
        ), encoding="utf-8-sig")
        files["replenishment"] = "replenishment.csv"
    if options.run_backtest:
        columns = [
            "sku", "warehouse", "evaluation", "cutoff", "model", "sample_count", "wape", "mase", "bias",
            "actual_qty", "forecast_qty", "baseline_qty", "lead_time_actual", "lead_time_forecast",
            "lead_time_quantile", "lead_time_mae", "lead_time_bias_qty", "lead_time_quantile_coverage",
            "coverage_sample_count", "fallback_reason",
        ]
        rows = []
        for row in result["series"]:
            key = {column: row[column] for column in ("sku", "warehouse")}
            report = row["backtest"]
            for kind in ("forecast", "baseline"):
                summary = report[kind] | report
                rows.append(key | {"evaluation": kind} | {
                    column: summary[column] for column in columns if column in summary and column != "forecast"
                })
            rows.extend(key | {"evaluation": "window"} | window for window in report["windows"])
        write_csv(directory / "backtest.csv", columns, rows, encoding="utf-8-sig")
        files["backtest"] = "backtest.csv"
    if frepple_enabled:
        rows = []
        combinations = set()
        for source, row in zip(payload.series, result["series"], strict=True):
            if not row["forecast"]:
                warnings.append({"export": "frepple", "sku": source.sku, "warehouse": source.warehouse,
                                 "reason": "NO_POINT_FORECAST"})
                continue
            if source.frepple:
                combination = (source.frepple.item, source.frepple.location, source.frepple.customer)
            elif settings.frepple_default_customer:
                combination = (source.sku, source.warehouse, settings.frepple_default_customer)
            else:
                warnings.append({"export": "frepple", "sku": source.sku, "warehouse": source.warehouse,
                                 "reason": "MISSING_ITEM_LOCATION_CUSTOMER_MAPPING"})
                continue
            if combination in combinations:
                warnings.append({"export": "frepple", "reason": "DUPLICATE_FREPPLE_MAPPING"})
                rows = []
                break
            combinations.add(combination)
            for forecast in row["forecast"]:
                day = date.fromisoformat(forecast["date"])
                fields = (*combination, f"{day} 00:00:00", f"{day + timedelta(days=1)} 00:00:00", forecast["point"])
                rows.append(dict(zip(("item", "location", "customer", "start date", "end date", "forecastoverride"),
                                     fields, strict=True)))
        if rows:
            write_csv(directory / "forecastoverride.csv", list(rows[0]), rows)
            files["frepple"] = "forecastoverride.csv"
    return files, warnings
