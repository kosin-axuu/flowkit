#!/usr/bin/env python3
"""
FlowKit Camunda External Task 独立 Python Worker（topic: audit-report）

演示 Camunda 独有的 External Task「拉任务（fetchAndLock -> complete/failure）」跨语言解耦架构：
  - 独立于 JVM 进程运行，仅使用 Python 3 标准库，零第三方依赖；
  - 对接 t14-t15-t17.bpmn 中的 External Task（topic=audit-report）；
  - 支持环境变量配置、失败自动退避重试与 SIGINT/SIGTERM 优雅退出。

环境变量：
  CAMUNDA_REST_URL  Camunda 原生 REST 基址（默认 http://localhost:10081/engine-rest）
  WORKER_ID         Worker 标识（默认 python-audit-worker）
  TOPIC_NAME        订阅主题（默认 audit-report）
  POLL_SECONDS      空轮询间隔秒数（默认 5）
  LOCK_DURATION_MS  任务锁定时长毫秒（默认 15000）
  MAX_TASKS         单次最大拉取条数（默认 3）
"""

from __future__ import annotations

import argparse
import json
import logging
import os
import signal
import sys
import time
import urllib.error
import urllib.request
from typing import Any

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
    datefmt="%Y-%m-%d %H:%M:%S",
)
log = logging.getLogger("audit-report-worker")

_RUNNING = True


def _handle_signal(signum: int, _frame: Any) -> None:
    global _RUNNING
    log.info("收到退出信号 (%s)，当前批次结束后优雅停止...", signum)
    _RUNNING = False


def http_post_json(url: str, payload: dict[str, Any], timeout: float = 10.0) -> Any:
    data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/json", "Accept": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        raw = resp.read().decode("utf-8").strip()
        return json.loads(raw) if raw else None


def fetch_and_lock(
    base_url: str, worker_id: str, topic: str, max_tasks: int, lock_duration_ms: int
) -> list[dict[str, Any]]:
    url = f"{base_url.rstrip('/')}/external-task/fetchAndLock"
    payload = {
        "workerId": worker_id,
        "maxTasks": max_tasks,
        "usePriority": True,
        "topics": [
            {
                "topicName": topic,
                "lockDuration": lock_duration_ms,
            }
        ],
    }
    res = http_post_json(url, payload)
    return res if isinstance(res, list) else []


def complete_task(base_url: str, task_id: str, worker_id: str, variables: dict[str, Any]) -> None:
    url = f"{base_url.rstrip('/')}/external-task/{task_id}/complete"
    http_post_json(url, {"workerId": worker_id, "variables": variables})


def report_failure(
    base_url: str,
    task_id: str,
    worker_id: str,
    error_message: str,
    retries: int,
    retry_timeout_ms: int = 5000,
) -> None:
    url = f"{base_url.rstrip('/')}/external-task/{task_id}/failure"
    http_post_json(
        url,
        {
            "workerId": worker_id,
            "errorMessage": error_message[:500],
            "retries": max(0, retries),
            "retryTimeout": retry_timeout_ms,
        },
    )


def process_one(base_url: str, worker_id: str, task: dict[str, Any]) -> None:
    task_id = task["id"]
    pid = task.get("processInstanceId", "-")
    variables = task.get("variables") or {}
    simulate_fail = bool((variables.get("simulateWorkerFail") or {}).get("value"))
    log.info("拉取到外部任务 taskId=%s pid=%s topic=%s", task_id, pid, task.get("topicName"))

    try:
        if simulate_fail:
            raise RuntimeError("模拟外部报表生成服务失败（simulateWorkerFail=true）")
        # 模拟跨语言外部系统生成审计报告（如 PDF/BI 汇总）
        time.sleep(0.5)
        complete_task(
            base_url,
            task_id,
            worker_id,
            {
                "echo": {"value": "audit-report-generated", "type": "String"},
                "workerLang": {"value": "python3", "type": "String"},
                "workerId": {"value": worker_id, "type": "String"},
            },
        )
        log.info("外部任务已完成 taskId=%s pid=%s", task_id, pid)
    except Exception as exc:
        cur_retries = task.get("retries")
        next_retries = 2 if cur_retries is None else int(cur_retries) - 1
        log.warning("外部任务处理失败 taskId=%s，上报 failure (剩余重试=%s): %s", task_id, next_retries, exc)
        try:
            report_failure(base_url, task_id, worker_id, str(exc), next_retries)
        except Exception as rep_err:
            log.error("上报 failure 失败 taskId=%s: %s", task_id, rep_err)


def main() -> int:
    parser = argparse.ArgumentParser(description="FlowKit Camunda Python External Task Worker")
    parser.add_argument("--base-url", default=os.getenv("CAMUNDA_REST_URL", "http://localhost:10081/engine-rest"))
    parser.add_argument("--worker-id", default=os.getenv("WORKER_ID", "python-audit-worker"))
    parser.add_argument("--topic", default=os.getenv("TOPIC_NAME", "audit-report"))
    parser.add_argument("--poll-seconds", type=float, default=float(os.getenv("POLL_SECONDS", "5")))
    parser.add_argument("--lock-ms", type=int, default=int(os.getenv("LOCK_DURATION_MS", "15000")))
    parser.add_argument("--max-tasks", type=int, default=int(os.getenv("MAX_TASKS", "3")))
    parser.add_argument("--once", action="store_true", help="仅拉取处理一轮后立即退出（便于 CI/联调）")
    args = parser.parse_args()

    signal.signal(signal.SIGINT, _handle_signal)
    if hasattr(signal, "SIGTERM"):
        signal.signal(signal.SIGTERM, _handle_signal)

    log.info(
        "Python External Task Worker 已启动 baseUrl=%s workerId=%s topic=%s poll=%ss",
        args.base_url,
        args.worker_id,
        args.topic,
        args.poll_seconds,
    )

    while _RUNNING:
        try:
            tasks = fetch_and_lock(args.base_url, args.worker_id, args.topic, args.max_tasks, args.lock_ms)
            for task in tasks:
                process_one(args.base_url, args.worker_id, task)
        except urllib.error.URLError as err:
            log.warning("连接 Camunda REST 失败（下个周期继续）: %s", err)
        except Exception as err:
            log.warning("轮询异常（下个周期继续）: %s", err)

        if args.once:
            break
        # 分段休眠以便快速响应 SIGINT/SIGTERM
        deadline = time.monotonic() + args.poll_seconds
        while _RUNNING and time.monotonic() < deadline:
            time.sleep(min(0.5, max(0.0, deadline - time.monotonic())))

    log.info("Python External Task Worker 已停止")
    return 0


if __name__ == "__main__":
    sys.exit(main())
