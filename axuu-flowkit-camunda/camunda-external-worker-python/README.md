# camunda-external-worker-python

Camunda 7 **External Task（拉任务模式）独立 Python 进程 Worker**（原内嵌在 `camunda-boot` 中的 `AuditReportWorker` 已彻底剥离至此）。

---

## 1. 为什么拆成独立进程？

Camunda 的 External Task 协议天然面向 **跨语言、独立部署、独立扩缩容** 的长耗时任务（如 Python 生成报表/AI 推理、Node.js 渲染 PDF、Go 调用外部网关）：

```text
Camunda 引擎 (:10081)
  ├── t14-t15-t17 流程走到 External Task (topic="audit-report")
  └── 仅在 ACT_RU_EXT_TASK 挂起等待，不占引擎线程
        ▲
        │ HTTP POST /engine-rest/external-task/fetchAndLock
        │ HTTP POST /engine-rest/external-task/{id}/complete (或 /failure)
        │
独立 Python 进程 (audit_report_worker.py，零第三方依赖)
```

---

## 2. 启动方式（Python 3.9+，无需 pip 安装任何依赖）

```bash
# 默认连接 http://localhost:10081/engine-rest，每 5 秒拉取 topic=audit-report
python audit_report_worker.py

# 自定义引擎地址、Worker ID 与轮询间隔
python audit_report_worker.py --base-url http://localhost:10081/engine-rest --worker-id py-worker-01 --poll-seconds 3

# 仅执行一轮拉取并退出（便于脚本/CI 联调）
python audit_report_worker.py --once
```

---

## 3. 配置项（命令行参数 / 环境变量）

| 参数 | 环境变量 | 默认值 | 说明 |
|---|---|---|---|
| `--base-url` | `CAMUNDA_REST_URL` | `http://localhost:10081/engine-rest` | Camunda 原生 REST 基址 |
| `--worker-id` | `WORKER_ID` | `python-audit-worker` | 当前 Worker 实例标识（锁任务与完成任务必须一致） |
| `--topic` | `TOPIC_NAME` | `audit-report` | 订阅的 External Task Topic |
| `--poll-seconds` | `POLL_SECONDS` | `5` | 空轮询间隔秒数 |
| `--lock-ms` | `LOCK_DURATION_MS` | `15000` | 拉取后的锁定时长（毫秒） |
| `--max-tasks` | `MAX_TASKS` | `3` | 单次 `fetchAndLock` 最大任务数 |
| `--once` | — | `false` | 单轮执行后退出 |

---

## 4. 联调示例（配合 `t14-t15-t17`）

```bash
# 1. 启动 Camunda 引擎（:10081）后，在另一个终端运行本 Python Worker
python axuu-flowkit-camunda/camunda-external-worker-python/audit_report_worker.py

# 2. 发起 t14-t15-t17 巡展实例（流转到 topic=audit-report 外部任务）
curl -X POST http://localhost:10081/api/tour/process/start \
  -H "Content-Type: application/json" \
  -d '{"processKey":"t14-t15-t17","businessKey":"EXT-001","variables":{"failOnce":false}}'

# 3. 观察 Python 终端自动拉取并回写变量 echo="audit-report-generated"、workerLang="python3"
```
