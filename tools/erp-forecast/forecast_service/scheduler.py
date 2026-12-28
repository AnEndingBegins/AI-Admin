import json
import logging
import os
import sqlite3
import subprocess
import sys
import sysconfig
import threading
import time
from pathlib import Path

from .config import ROOT, Settings
from .storage import Store

log = logging.getLogger(__name__)


class Scheduler:
    def __init__(self, store: Store):
        self.store = store
        self.stop = threading.Event()
        self.thread = threading.Thread(target=self.run, name="forecast-scheduler", daemon=True)
        self.lock = None

    def start(self):
        # Hold a separate OS-backed SQLite lock for the lifetime of the scheduler.
        self.lock = sqlite3.connect(str(self.store.path) + ".scheduler", timeout=0)
        try:
            self.lock.execute("BEGIN EXCLUSIVE")
            self.store.recover()
            self.thread.start()
        except BaseException:
            self.lock.close()
            raise

    def shutdown(self):
        self.stop.set()
        self.thread.join()
        self.lock.close()

    def run(self):
        while not self.stop.is_set():
            try:
                task = self.store.claim()
                if task:
                    self.execute(task["id"], Settings.model_validate_json(task["settings"]))
                    continue
            except Exception:
                log.exception("Forecast scheduler operation failed")
            self.stop.wait(0.2)

    def execute(self, task_id, settings):
        directory = settings.export_dir / task_id
        temp_result = directory / "worker-result.json"
        status, error, result, meta = "failed", None, None, None
        try:
            directory.mkdir(parents=True, exist_ok=True)
            env = os.environ.copy()
            for name in ("OMP_NUM_THREADS", "OPENBLAS_NUM_THREADS", "MKL_NUM_THREADS", "BLIS_NUM_THREADS",
                         "NUMEXPR_NUM_THREADS", "NUMBA_NUM_THREADS"):
                env[name] = str(settings.threads)
            env["PYTHONUNBUFFERED"] = "1"
            executable = sys.executable
            if os.name == "nt":
                # A Windows venv launcher can create a second process. Spawn the
                # actual interpreter so the timeout kills the compute process.
                executable = str(Path(sys.base_prefix) / "python.exe")
                env["PYTHONPATH"] = sysconfig.get_path("purelib")
            with (directory / "worker.log").open("a", encoding="utf-8") as worker_log, subprocess.Popen(
                [executable, "-m", "forecast_service.worker", task_id, str(self.store.path),
                 str(directory), str(os.getpid())],
                cwd=ROOT, env=env, stdin=subprocess.DEVNULL if os.name == "nt" else subprocess.PIPE,
                stdout=worker_log, stderr=subprocess.STDOUT,
                creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
            ) as process:
                deadline = time.monotonic() + settings.timeout_seconds
                while process.poll() is None:
                    remaining = deadline - time.monotonic()
                    if remaining <= 0 or self.stop.wait(min(0.1, remaining)):
                        error = "SERVICE_SHUTDOWN" if self.stop.is_set() else "TASK_TIMEOUT"
                        process.kill()
                        process.wait()
                        break
                if not error:
                    if process.returncode:
                        error = "WORKER_EXIT"
                        log.error("Worker exited taskId=%s code=%s", task_id, process.returncode)
                    else:
                        result = temp_result.read_text(encoding="utf-8")
                        parsed = json.loads(result)
                        status = "succeeded" if any(
                            parsed["summary"][key] for key in ("succeeded", "degraded")
                        ) else "failed"
                        error = "NO_SERIES_FORECAST" if status == "failed" else None
                        meta = json.dumps({key: parsed[key] for key in ("summary", "exports", "export_warnings")})
        except Exception:
            log.exception("Task execution failed taskId=%s", task_id)
            status, error, result, meta = "failed", "WORKER_ERROR", None, None
        self.store.finish(task_id, "timed_out" if error == "TASK_TIMEOUT" else status,
                          result=result, meta=meta, error=error)
        if temp_result.is_file():
            temp_result.unlink(missing_ok=True)
        (directory / "worker-result.tmp").unlink(missing_ok=True)
        log.info("Finished taskId=%s status=%s error=%s", task_id, status, error)
