"""One isolated computation per process, supervised by the API scheduler."""

import json
import logging
import os
import sys
import threading
from pathlib import Path

from .config import Settings
from .contracts import TaskRequest
from .storage import Store


def main(task_id, database, directory):
    logging.info("Started computation taskId=%s", task_id)
    from .calculation import calculate
    from .exports import export_results

    row = Store(Path(database)).fetch(task_id, "request, settings")
    payload = TaskRequest.model_validate_json(row["request"])
    settings = Settings.model_validate_json(row["settings"])
    result = calculate(payload, settings)
    directory = Path(directory)
    result["exports"], result["export_warnings"] = export_results(result, payload, settings, directory)
    result["taskId"] = task_id
    with (directory / "worker-result.tmp").open("w", encoding="utf-8") as stream:
        json.dump(result, stream, ensure_ascii=False, allow_nan=False)
    (directory / "worker-result.tmp").replace(directory / "worker-result.json")


def watch_parent(parent_pid):
    if os.name == "nt":
        from ctypes import WinDLL, wintypes

        kernel = WinDLL("kernel32", use_last_error=True)
        kernel.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
        kernel.OpenProcess.restype = wintypes.HANDLE
        kernel.WaitForSingleObject.argtypes = [wintypes.HANDLE, wintypes.DWORD]
        kernel.WaitForSingleObject.restype = wintypes.DWORD
        handle = kernel.OpenProcess(0x00100000, False, parent_pid)  # SYNCHRONIZE
        if handle:
            kernel.WaitForSingleObject(handle, 0xFFFFFFFF)  # INFINITE
    else:
        os.read(0, 1)
    os._exit(1)


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    task_id, database, directory, parent_pid = sys.argv[1:]
    threading.Thread(target=watch_parent, args=(int(parent_pid),), daemon=True).start()
    main(task_id, database, directory)
