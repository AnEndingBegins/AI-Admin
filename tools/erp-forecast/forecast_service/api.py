import json
import logging
from contextlib import asynccontextmanager
from typing import Annotated, Literal
from uuid import UUID

from fastapi import FastAPI, Header, HTTPException, Request
from fastapi.responses import FileResponse, JSONResponse, Response

from .config import Settings, load_settings
from .contracts import TaskRequest, validate_request
from .scheduler import Scheduler
from .storage import KeyConflict, QueueFull, Store

log = logging.getLogger(__name__)


class RequestLimit:
    def __init__(self, app, limit):
        self.app = app
        self.limit = limit

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http" or scope["method"] != "POST":
            await self.app(scope, receive, send)
            return
        length = dict(scope["headers"]).get(b"content-length", b"")
        if length.isdigit() and int(length) > self.limit:
            await JSONResponse({"detail": "Request body too large"}, status_code=413)(scope, receive, send)
            return
        size = 0

        async def limited_receive():
            nonlocal size
            message = await receive()
            size += len(message.get("body", b""))
            if size > self.limit:
                raise HTTPException(413, "Request body too large")
            return message

        await self.app(scope, limited_receive, send)


def create_app(settings: Settings | None = None):
    settings = settings or load_settings()
    store = Store(settings.database)
    scheduler = Scheduler(store)

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        store.initialize()
        scheduler.start()
        try:
            yield
        finally:
            scheduler.shutdown()

    app = FastAPI(title="ERP Forecast & Replenishment", version="1.0.0", lifespan=lifespan)
    app.add_middleware(RequestLimit, limit=settings.max_request_bytes)

    def find(task_id, columns):
        row = store.fetch(task_id.hex, columns)
        if not row:
            raise HTTPException(404, "Unknown task")
        return row

    @app.get("/health")
    def health():
        return {"status": "ok", "engine": settings.engine}

    @app.post("/v1/tasks", status_code=202)
    def submit(payload: TaskRequest, request: Request,
               idempotency_key: Annotated[str | None, Header(max_length=120, min_length=1)] = None):
        try:
            validate_request(payload, settings)
            task_id = store.enqueue(payload, settings, idempotency_key)
        except ValueError as exc:
            raise HTTPException(422, str(exc)) from exc
        except KeyConflict as exc:
            raise HTTPException(409, "Idempotency-Key was used with a different request") from exc
        except QueueFull as exc:
            raise HTTPException(429, "Forecast queue is full", headers={"Retry-After": "5"}) from exc
        path = request.url_for("get_task", task_id=task_id).path
        return JSONResponse({"taskId": task_id, "statusUrl": path}, status_code=202, headers={"Location": path})

    @app.get("/v1/tasks/{task_id}")
    def get_task(task_id: UUID):
        row = find(task_id, "id, status, created_at, started_at, finished_at, error, meta")
        response = {key: row[key] for key in ("status", "created_at", "started_at", "finished_at", "error")}
        response["taskId"] = row["id"]
        if row["meta"]:
            result = json.loads(row["meta"])
            response.update(result)
            response["exports"] = {kind: f"/v1/tasks/{row['id']}/exports/{kind}" for kind in result["exports"]}
            if settings.json_enabled:
                response["resultUrl"] = f"/v1/tasks/{row['id']}/result"
        return response

    @app.get("/v1/tasks/{task_id}/result")
    def get_result(task_id: UUID):
        if not settings.json_enabled:
            raise HTTPException(404, "JSON result output is disabled")
        row = find(task_id, "status, result")
        if row["result"] is None:
            raise HTTPException(409, f"Result unavailable: {row['status']}")
        return Response(row["result"], media_type="application/json")

    @app.get("/v1/tasks/{task_id}/exports/{kind}")
    def export(task_id: UUID, kind: Literal["replenishment", "backtest", "frepple"]):
        row = find(task_id, "meta, settings")
        name = json.loads(row["meta"])["exports"].get(kind) if row["meta"] else None
        if name is None:
            raise HTTPException(404, "Export unavailable")
        directory = Settings.model_validate_json(row["settings"]).export_dir / task_id.hex
        path = directory / name
        if not path.is_file():
            raise HTTPException(404, "Export file not found")
        return FileResponse(path, filename=name, media_type="text/csv")

    return app


app = create_app()
