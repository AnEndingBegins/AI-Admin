"""Local, read-only MCP server for aggregate primate business data."""

from __future__ import annotations

import json
import os
from datetime import date
from pathlib import Path
from typing import Any, Literal
from urllib.parse import urlparse

import pymysql
import yaml
from mcp.server.fastmcp import FastMCP


ROOT = Path(__file__).resolve().parents[2]
DEFAULT_CONFIG = ROOT / "ai-admin-server" / "src" / "main" / "resources" / "application-local.yaml"
TENANT_ID = int(os.getenv("PRIMATE_TENANT_ID", "173"))
BIZ_CODE = "primate"
MAX_GROUPS = 100

# Only these tables, dimensions and measures can be queried. The model never sends SQL.
DATASETS: dict[str, dict[str, Any]] = {
    "animals": {
        "label": "猴只档案",
        "table": "primate_animal",
        "date_fields": ["created_at", "birth_date"],
        "dimensions": ["species", "sex", "status", "source", "owner_type", "created_at", "birth_date"],
        "filters": ["species", "sex", "status", "source", "owner_type"],
        "metrics": {"count": "COUNT(*)"},
        "note": "按建档时间统计的是档案新增，不代表动物实际入场时间。",
        "soft_delete": True,
    },
    "shipments": {
        "label": "猴只销售与实验出库记录",
        "table": "primate_shipment",
        "date_fields": ["shipped_at", "created_at", "approved_at"],
        "dimensions": ["shipment_type", "approval_status", "shipped_at", "created_at", "approved_at"],
        "filters": ["shipment_type", "approval_status"],
        "metrics": {"count": "COUNT(*)", "distinct_animals": "COUNT(DISTINCT animal_id)"},
        "note": "shipment_type=SALE 表示销售出库，shipment_type=EXPERIMENT 表示实验转出。实际出库按 shipped_at 统计；申请量可按 created_at 统计。",
        "soft_delete": False,
    },
    "experiment_assignments": {
        "label": "实验分配与回收记录",
        "table": "primate_experiment_assignment",
        "date_fields": ["assigned_at", "recovered_at"],
        "dimensions": ["project_code", "assigned_at", "recovered_at"],
        "filters": ["project_code"],
        "metrics": {"count": "COUNT(*)", "distinct_animals": "COUNT(DISTINCT animal_id)"},
        "note": "记录猴只分配到实验项目及回收时间；尚未回收的记录 recovered_at 为空。",
        "soft_delete": False,
    },
    "inventory_transactions": {
        "label": "物料库存流水（药品和耗材）",
        "table": "primate_inventory_txn",
        "date_fields": ["created_at"],
        "dimensions": ["txn_type", "item_id", "operator_id", "created_at"],
        "filters": ["txn_type", "item_id", "operator_id"],
        "metrics": {"count": "COUNT(*)", "sum_quantity": "SUM(quantity)"},
        "note": "这是药品/耗材物料流水，不是猴只入场记录。",
        "soft_delete": False,
    },
    "breeding_events": {
        "label": "繁育事件",
        "table": "primate_breed_record",
        "date_fields": ["event_date", "created_at"],
        "dimensions": ["event_type", "approval_status", "inbreeding_result", "event_date", "sire_id", "dam_id"],
        "filters": ["event_type", "approval_status", "inbreeding_result"],
        "metrics": {"count": "COUNT(*)"},
        "note": "按业务事件日期 event_date 统计。",
        "soft_delete": False,
    },
    "health_records": {
        "label": "健康记录",
        "table": "primate_health_record",
        "date_fields": ["record_time", "created_at"],
        "dimensions": ["record_type", "record_time"],
        "filters": ["record_type"],
        "metrics": {"count": "COUNT(*)"},
        "note": "按业务记录时间 record_time 统计。",
        "soft_delete": False,
    },
}

mcp = FastMCP(
    "primate-analytics",
    instructions=(
        "只读的猴只业务统计 MCP。先了解数据集口径，再按用户指定的时间范围、维度和条件汇总。"
        "不要把猴只档案创建时间当成实际入场时间；出库统计默认使用实际 shipped_at。"
        "物料库存流水统计的是药品耗材，不是猴只。"
    ),
    host="127.0.0.1",
    port=int(os.getenv("MCP_PORT", "18787")),
    streamable_http_path="/mcp",
    stateless_http=True,
    json_response=True,
)


def _db_config() -> dict[str, Any]:
    config_path = Path(os.getenv("YUDao_DB_CONFIG", str(DEFAULT_CONFIG)))
    documents = yaml.safe_load_all(config_path.read_text(encoding="utf-8-sig"))
    raw = next(
        (
            document
            for document in documents
            if isinstance(document, dict)
            and (((document.get("spring") or {}).get("datasource") or {}).get("dynamic") or {}).get("datasource")
        ),
        None,
    )
    if raw is None:
        raise RuntimeError(f"No Spring datasource config found in {config_path}")
    db = raw["spring"]["datasource"]["dynamic"]["datasource"]["master"]
    parsed = urlparse(db["url"].replace("jdbc:mysql://", "mysql://", 1))
    return {
        "host": os.getenv("MYSQL_HOST", parsed.hostname or "127.0.0.1"),
        "port": int(os.getenv("MYSQL_PORT", parsed.port or 3306)),
        "database": os.getenv("MYSQL_DATABASE", parsed.path.lstrip("/").split("?", 1)[0]),
        "user": os.getenv("MYSQL_USER", db["username"]),
        "password": str(os.getenv("MYSQL_PASSWORD", db["password"])),
        "connect_timeout": 5,
        "autocommit": True,
    }


def _connect():
    return pymysql.connect(**_db_config(), cursorclass=pymysql.cursors.DictCursor)


@mcp.tool()
def list_primate_datasets() -> str:
    """列出可以统计的猴只业务数据集、可用统计指标及时间口径。"""
    return json.dumps(
        {
            key: {
                "name": spec["label"],
                "date_fields": spec["date_fields"],
                "dimensions": spec["dimensions"],
                "filters": spec["filters"],
                "fixed_filters": spec.get("fixed_filters", {}),
                "metrics": list(spec["metrics"]),
                "note": spec["note"],
            }
            for key, spec in DATASETS.items()
        },
        ensure_ascii=False,
    )


@mcp.tool()
def aggregate_primate_data(
    dataset: str,
    metric: str = "count",
    date_field: str | None = None,
    date_from: str | None = None,
    date_to: str | None = None,
    group_by: list[str] | None = None,
    filters: dict[str, str] | None = None,
) -> str:
    """按猴只业务数据集、日期范围、筛选条件和维度做只读统计。

    日期格式为 YYYY-MM-DD，起止日期均包含。filters 只支持精确匹配。最多返回 100 个分组。
    调用前可使用 list_primate_datasets 查看各数据集指标和字段。
    """
    spec = DATASETS.get(dataset)
    if spec is None:
        return json.dumps({"error": "未知数据集，请先调用 list_primate_datasets"}, ensure_ascii=False)
    expression = spec["metrics"].get(metric)
    if expression is None:
        return json.dumps({"error": f"数据集 {dataset} 不支持指标 {metric}"}, ensure_ascii=False)
    chosen_date = date_field or spec["date_fields"][0]
    if chosen_date not in spec["date_fields"]:
        return json.dumps({"error": f"日期字段必须是 {spec['date_fields']} 之一"}, ensure_ascii=False)
    groups = group_by or []
    invalid_groups = [field for field in groups if field not in spec["dimensions"]]
    if invalid_groups:
        return json.dumps({"error": f"不支持的分组字段: {invalid_groups}"}, ensure_ascii=False)
    filters = filters or {}
    invalid_filters = [field for field in filters if field not in spec["filters"]]
    if invalid_filters:
        return json.dumps({"error": f"不支持的筛选字段: {invalid_filters}"}, ensure_ascii=False)
    try:
        start = date.fromisoformat(date_from) if date_from else None
        end = date.fromisoformat(date_to) if date_to else None
    except ValueError:
        return json.dumps({"error": "日期格式应为 YYYY-MM-DD"}, ensure_ascii=False)
    if start and end and start > end:
        return json.dumps({"error": "date_from 不能晚于 date_to"}, ensure_ascii=False)

    select_groups = ", ".join(f"`{field}`" for field in groups)
    select_sql = (select_groups + ", " if select_groups else "") + f"{expression} AS value"
    sql = f"SELECT {select_sql} FROM `{spec['table']}` WHERE biz_code=%s AND tenant_id=%s"
    params: list[Any] = [BIZ_CODE, TENANT_ID]
    if spec["soft_delete"]:
        sql += " AND deleted=0"
    if start:
        sql += f" AND DATE(`{chosen_date}`) >= %s"
        params.append(start.isoformat())
    if end:
        sql += f" AND DATE(`{chosen_date}`) <= %s"
        params.append(end.isoformat())
    effective_filters = {**spec.get("fixed_filters", {}), **filters}
    for field, value in effective_filters.items():
        sql += f" AND `{field}` = %s"
        params.append(value)
    if groups:
        sql += " GROUP BY " + ", ".join(f"`{field}`" for field in groups)
        sql += " ORDER BY value DESC"
    sql += f" LIMIT {MAX_GROUPS}"

    try:
        with _connect() as connection:
            with connection.cursor() as cursor:
                cursor.execute(sql, params)
                rows = cursor.fetchall()
        return json.dumps(
            {
                "dataset": spec["label"],
                "metric": metric,
                "date_field": chosen_date,
                "date_from": date_from,
                "date_to": date_to,
                "filters": effective_filters,
                "group_by": groups,
                "tenant_id": TENANT_ID,
                "note": spec["note"],
                "rows": rows,
                "truncated": len(rows) == MAX_GROUPS,
            },
            ensure_ascii=False,
            default=str,
        )
    except Exception as exc:
        return json.dumps({"error": f"查询失败: {type(exc).__name__}: {exc}"}, ensure_ascii=False)


if __name__ == "__main__":
    mcp.run(transport="streamable-http")
