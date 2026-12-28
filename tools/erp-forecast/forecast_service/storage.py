import json
import sqlite3
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path
from uuid import uuid4

from .config import Settings


def now():
    return datetime.now(timezone.utc).isoformat(timespec="milliseconds")


class QueueFull(Exception):
    pass


class KeyConflict(Exception):
    pass


class Store:
    def __init__(self, path: Path):
        self.path = path

    @contextmanager
    def session(self):
        connection = sqlite3.connect(self.path, timeout=5)
        connection.row_factory = sqlite3.Row
        try:
            yield connection
            connection.commit()
        except BaseException:
            connection.rollback()
            raise
        finally:
            connection.close()

    def initialize(self):
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.session() as db:
            db.execute("PRAGMA journal_mode = WAL")
            db.execute("""
                CREATE TABLE IF NOT EXISTS tasks (
                    id TEXT PRIMARY KEY, idem_key TEXT UNIQUE, status TEXT NOT NULL,
                    created_at TEXT NOT NULL, started_at TEXT, finished_at TEXT,
                    request TEXT NOT NULL, settings TEXT NOT NULL, result TEXT, meta TEXT, error TEXT
                )
            """)
            db.execute("CREATE INDEX IF NOT EXISTS tasks_queue ON tasks (status, created_at)")

    def recover(self):
        with self.session() as db:
            db.execute(
                "UPDATE tasks SET status='failed', finished_at=?, error='SERVICE_RESTART' WHERE status='running'",
                (now(),),
            )

    def enqueue(self, payload, settings: Settings, key):
        request = json.dumps(payload.model_dump(mode="json"), ensure_ascii=False, sort_keys=True)
        with self.session() as db:
            db.execute("BEGIN IMMEDIATE")
            if key:
                old = db.execute("SELECT id, request FROM tasks WHERE idem_key=?", (key,)).fetchone()
                if old:
                    if old["request"] != request:
                        raise KeyConflict
                    return old["id"]
            if db.execute("SELECT COUNT(*) FROM tasks WHERE status='queued'").fetchone()[0] >= settings.queue_size:
                raise QueueFull
            task_id = uuid4().hex
            db.execute(
                "INSERT INTO tasks (id, idem_key, status, created_at, request, settings) VALUES (?, ?, 'queued', ?, ?, ?)",
                (task_id, key, now(), request, settings.model_dump_json()),
            )
            return task_id

    def claim(self):
        with self.session() as db:
            db.execute("BEGIN IMMEDIATE")
            row = db.execute("SELECT id, settings FROM tasks WHERE status='queued' ORDER BY created_at, rowid LIMIT 1").fetchone()
            if row:
                db.execute("UPDATE tasks SET status='running', started_at=? WHERE id=?", (now(), row["id"]))
            return row

    def fetch(self, task_id, columns):
        # The column projection comes from fixed service code. Task IDs are bound parameters.
        with self.session() as db:
            return db.execute(f"SELECT {columns} FROM tasks WHERE id=?", (task_id,)).fetchone()

    def finish(self, task_id, status, *, result=None, meta=None, error=None):
        with self.session() as db:
            db.execute(
                """UPDATE tasks SET status=?, finished_at=?, result=?, meta=?, error=? WHERE id=? AND status='running'""",
                (status, now(), result, meta, error, task_id),
            )
