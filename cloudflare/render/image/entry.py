"""Container entry point: run one job, record how it ended, then wait.

The container has to outlive the job. When a container's main process exits, its
disk goes with it, and so would the result. So this process stays up until the
Durable Object has read /job/status.json and destroyed the container.
"""
import json, os, subprocess, sys, time
from pathlib import Path

LOG, STATUS = Path("/job/log.txt"), Path("/job/status.json")


def main() -> None:
    cmd = json.loads(os.environ.get("JOB_CMD", '["python3", "/render/runner.py"]'))
    started = time.time()
    with LOG.open("wb") as log:
        code = subprocess.run(cmd, stdout=log, stderr=subprocess.STDOUT).returncode
    tmp = STATUS.with_suffix(".tmp")
    tmp.write_text(json.dumps({"exitCode": code, "seconds": round(time.time() - started, 1)}))
    tmp.rename(STATUS)  # atomic: a reader never sees half a file
    if "--once" in sys.argv:
        sys.exit(code)
    while True:
        time.sleep(3600)


if __name__ == "__main__":
    main()
