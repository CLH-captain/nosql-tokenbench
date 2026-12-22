#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""TokenBench v2.1 本机实验执行器。

它只通过 Java HTTP API 访问业务，不直连 MySQL/Redis。默认按实验设计生成
warmup + formal 两层记录，正式汇总只使用 phase=formal。
"""

from __future__ import annotations

import argparse
import csv
import http.client
import json
import math
import os
import platform
import random
import threading
import statistics
import tempfile
import time
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime
from pathlib import Path
from typing import Any
from urllib.parse import urlencode, urlsplit


RAW_FIELDS = [
    "run_id", "started_at", "backend", "operation", "concurrency", "repeat_index", "phase",
    "total_requests", "success_requests", "duration_ms", "qps", "avg_ms", "min_ms", "p50_ms",
    "p95_ms", "p99_ms", "max_ms", "errors", "error_rate", "timeout_count", "token_pool_size",
    "renewal_requests", "renewal_success_requests", "renewal_failed_requests", "renewal_rate",
    "renewal_p99_ms", "client_host",
]
SUMMARY_FIELDS = [
    "run_id", "backend", "operation", "concurrency", "repetitions", "qps_median", "qps_min",
    "qps_max", "avg_ms_median", "p50_ms_median", "p95_ms_median", "p99_ms_median",
    "error_rate_max", "renewal_requests_median", "renewal_success_requests_median",
    "renewal_failed_requests_median", "renewal_rate_median", "renewal_success_rate_median",
    "renewal_p99_ms_median", "renewal_failure_rate_max", "formal_sample_count", "success",
]


_THREAD_HTTP = threading.local()
_HTTP_CONNECTIONS: set[http.client.HTTPConnection] = set()
_HTTP_CONNECTIONS_LOCK = threading.Lock()
_ACTIVE_LOAD_POOL: ThreadPoolExecutor | None = None


def _register_http_connection(connection: http.client.HTTPConnection) -> None:
    """记录本次 run 创建的连接，run 结束后集中关闭，避免 Windows 端口回收滞后。"""
    with _HTTP_CONNECTIONS_LOCK:
        _HTTP_CONNECTIONS.add(connection)


def _close_registered_http_connections() -> None:
    """在线程池已经停止后关闭所有 worker 连接，避免下一阶段继承陈旧 socket。"""
    with _HTTP_CONNECTIONS_LOCK:
        connections = list(_HTTP_CONNECTIONS)
        _HTTP_CONNECTIONS.clear()
    for connection in connections:
        try:
            connection.close()
        except OSError:
            pass


def _shutdown_active_load_pool() -> None:
    """关闭整场实验共享的 worker，随后释放其 keep-alive 连接。"""
    global _ACTIVE_LOAD_POOL
    pool = _ACTIVE_LOAD_POOL
    _ACTIVE_LOAD_POOL = None
    if pool is not None:
        pool.shutdown(wait=True, cancel_futures=True)
    _close_registered_http_connections()


def now_iso() -> str:
    return datetime.now().astimezone().isoformat(timespec="seconds")


def write_json(path: Path, value: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    # Windows 下 Java 会定时读取 status.json，读取句柄释放和原子替换可能有很短的竞争窗口
    # 重试替换，避免一次 WinError 5 把整场实验误判为失败
    for attempt in range(12):
        temp = None
        try:
            with tempfile.NamedTemporaryFile("w", encoding="utf-8", delete=False,
                                             dir=path.parent, suffix=".tmp") as handle:
                json.dump(value, handle, ensure_ascii=False, indent=2)
                handle.write("\n")
                temp = Path(handle.name)
            temp.replace(path)
            return
        except PermissionError:
            if attempt == 11:
                raise
            time.sleep(0.08 * (attempt + 1))
        finally:
            if temp is not None and temp.exists():
                try:
                    temp.unlink()
                except OSError:
                    pass


def update_status(path: Path, run_id: str, state: str, backend: str, progress: int,
                  message: str, **extra: Any) -> None:
    payload = {
        "runId": run_id,
        "status": state,
        "backend": backend,
        "progress": max(0, min(100, int(progress))),
        "message": message,
        "updatedAt": now_iso(),
    }
    payload.update(extra)
    write_json(path, payload)


def _connection_for(url: str, timeout_ms: int) -> tuple[http.client.HTTPConnection, str]:
    parsed = urlsplit(url)
    if parsed.scheme not in {"http", "https"} or not parsed.hostname:
        raise ValueError(f"不支持的 baseUrl：{url}")
    port = parsed.port or (443 if parsed.scheme == "https" else 80)
    key = f"{parsed.scheme}://{parsed.hostname}:{port}"
    state = getattr(_THREAD_HTTP, "state", None)
    if state is None or state[0] != key:
        if state is not None:
            state[1].close()
        connection_type = http.client.HTTPSConnection if parsed.scheme == "https" else http.client.HTTPConnection
        connection = connection_type(parsed.hostname, port, timeout=timeout_ms / 1000)
        _register_http_connection(connection)
        _THREAD_HTTP.state = (key, connection)
    else:
        connection = state[1]
        connection.timeout = timeout_ms / 1000
        _register_http_connection(connection)
    target = parsed.path or "/"
    if parsed.query:
        target += "?" + parsed.query
    return connection, target


def post_json(url: str, payload: dict[str, Any], timeout_ms: int) -> tuple[bool, dict[str, Any], float, bool]:
    body = json.dumps(payload).encode("utf-8")
    started = time.perf_counter()
    connection = None
    try:
        connection, target = _connection_for(url, timeout_ms)
        connection.request(
            "POST", target, body=body,
            headers={
                "Content-Type": "application/json",
                "Content-Length": str(len(body)),
                "Connection": "keep-alive",
            })
        response = connection.getresponse()
        raw = response.read()
        try:
            data = json.loads(raw.decode("utf-8")) if raw else {}
        except (UnicodeDecodeError, ValueError):
            data = {"raw": raw.decode("utf-8", errors="replace")}
        return 200 <= response.status < 300, data, (time.perf_counter() - started) * 1000, False
    except TimeoutError as exc:
        if connection is not None:
            connection.close()
        return False, {
            "error": "timeout",
            "message": str(exc) or f"请求超过 {timeout_ms} ms",
        }, (time.perf_counter() - started) * 1000, True
    except (OSError, ValueError, http.client.HTTPException) as exc:
        if connection is not None:
            connection.close()
        return False, {
            "error": exc.__class__.__name__,
            "message": str(exc) or "HTTP 请求失败",
        }, (time.perf_counter() - started) * 1000, False


def _is_transient_setup_error(data: dict[str, Any]) -> bool:
    """只把准备阶段的短暂传输中断视为可重试，正式样本绝不自动重试。"""
    error = str(data.get("error", ""))
    message = str(data.get("message", ""))
    transient_errors = {
        "timeout", "ConnectionAbortedError", "ConnectionResetError",
        "BrokenPipeError", "RemoteDisconnected",
    }
    return error in transient_errors or any(code in message for code in ("10053", "10054", "远程主机", "连接被中止"))


def post_json_for_setup(url: str, payload: dict[str, Any], timeout_ms: int,
                        attempts: int = 3) -> tuple[bool, dict[str, Any], float, bool]:
    """准备池属于实验前置动作：允许短暂 socket 中断后重新请求，不污染正式统计。"""
    last: tuple[bool, dict[str, Any], float, bool] = (False, {"error": "setup_failed"}, 0.0, False)
    for attempt in range(max(1, attempts)):
        last = post_json(url, payload, timeout_ms)
        if last[0] or not _is_transient_setup_error(last[1]) or attempt == attempts - 1:
            return last
        time.sleep(0.8 * (attempt + 1))
    return last


def percentile(values: list[float], quantile: float) -> float:
    if not values:
        return 0.0
    values = sorted(values)
    index = min(len(values) - 1, max(0, math.ceil((len(values) - 1) * quantile)))
    return values[index]


def number(value: float) -> float:
    return round(float(value), 3)


def should_use_renewal(request_index: int, renewal_ratio: float = 0.80) -> bool:
    """用确定性累积分配续期请求，支持 20/80 等非倒数比例且不使用随机采样。"""
    renewal_ratio = max(0.0, min(1.0, float(renewal_ratio)))
    if renewal_ratio <= 0:
        return False
    if renewal_ratio >= 1:
        return True
    return math.floor((request_index + 1) * renewal_ratio) > math.floor(request_index * renewal_ratio)


def prepare_verification_fixture(base_url: str, backend: str, user_id: int,
                                 scene_prefix: str, count: int, code: str,
                                 ttl_seconds: int, timeout_ms: int) -> None:
    # 准备动作不计入正式统计；在高并发阶段结束后给本机连接回收留出余量，
    # 并允许一次短暂的 WinError 10053/10054 重试。
    setup_timeout_ms = max(timeout_ms, 60_000)
    ok, data, _, _ = post_json_for_setup(
        base_url + "/api/benchmark/verification/prepare",
        {
            "backend": backend,
            "userId": user_id,
            "scenePrefix": scene_prefix,
            "count": count,
            "code": code,
            "ttlSeconds": ttl_seconds,
        },
        setup_timeout_ms,
    )
    if not ok:
        raise RuntimeError(f"验证码固定测试池准备失败：{backend} / {data}")


def prepare_session_renewal_fixture(base_url: str, backend: str, user_id: int,
                                    count: int, remaining_ttl_seconds: int,
                                    timeout_ms: int) -> list[str]:
    setup_timeout_ms = max(timeout_ms, 60_000)
    ok, data, _, _ = post_json_for_setup(
        base_url + "/api/benchmark/session/prepare-renewal",
        {
            "backend": backend,
            "userId": user_id,
            "device": "bench-renewal",
            "count": count,
            "remainingTtlSeconds": remaining_ttl_seconds,
        },
        setup_timeout_ms,
    )
    if not ok:
        raise RuntimeError(f"Session 续期测试池准备失败：{backend} / {data}")
    tokens = [str(item.get("token")) for item in data.get("tokens", [])
              if isinstance(item, dict) and item.get("token")]
    if len(tokens) < count:
        raise RuntimeError(f"Session 续期测试池数量不足：{backend} / 需要 {count} / 实际 {len(tokens)}")
    return tokens


def run_requests(base_url: str, backend: str, operation: str, total: int, concurrency: int,
                 timeout_ms: int, token_pool: list[str], collect_tokens: bool,
                 rate_key: str = "", verification_prefix: str = "",
                 verification_code: str = "123456", verification_user_id: int = 10001,
                 renewal_token_pool: list[str] | None = None,
                 renewal_ratio: float = 0.80,
                 executor: ThreadPoolExecutor | None = None) -> tuple[dict[str, Any], list[str]]:
    latencies: list[float] = []
    renewal_latencies: list[float] = []
    new_tokens: list[str] = []
    errors = 0
    timeouts = 0
    renewal_requests = 0
    renewal_success_requests = 0
    renewal_failed_requests = 0
    started = time.perf_counter()
    safe_concurrency = max(1, min(concurrency, 5000))

    def one(request_index: int) -> tuple[bool, dict[str, Any], float, bool, bool]:
        renewal_request = operation == "verify" and renewal_token_pool is not None \
            and should_use_renewal(request_index, renewal_ratio)
        if operation == "create":
            url = base_url + "/token/create?" + urlencode({
                "backend": backend,
                "userId": random.randint(10001, 10020),
                "device": "bench-runner",
            })
            payload = {}
        elif operation == "verify":
            if renewal_request:
                renewal_index = math.floor(request_index * renewal_ratio)
                token = renewal_token_pool[renewal_index] if renewal_index < len(renewal_token_pool) else ""
            else:
                token = random.choice(token_pool) if token_pool else ""
            url = base_url + "/token/verify?" + urlencode({"backend": backend})
            payload = {"token": token}
        elif operation == "rate_limit":
            url = base_url + "/api/benchmark/rate-limit/check"
            payload = {
                "backend": backend,
                "subjectKey": rate_key or f"bench-{backend}-user",
                "route": "session/verify",
                "limit": 1_000_000,
                "windowSeconds": 60,
            }
        elif operation == "code_verify":
            url = base_url + "/api/benchmark/verification/verify"
            payload = {
                "backend": backend,
                "userId": verification_user_id,
                "scene": f"{verification_prefix}{request_index + 1:06d}",
                "code": verification_code,
            }
        else:
            raise ValueError(f"不支持的 benchmark operation：{operation}")
        ok, data, latency, timed_out = post_json(url, payload, timeout_ms)
        return ok, data, latency, timed_out, renewal_request

    # 整场正式实验共享一个 worker 池；否则每个阶段都会重新创建大量 socket，
    # Windows 在高并发长实验中容易把本地临时端口推入 10048。
    shared_executor = executor or _ACTIVE_LOAD_POOL
    owns_executor = shared_executor is None
    pool = shared_executor or ThreadPoolExecutor(max_workers=safe_concurrency, thread_name_prefix="tb-load")
    # 独立调用保留原来的分批策略；共享池必须按逻辑并发逐批提交，避免低并发档位
    # 因共享池上限较大而意外发出超过配置的请求。
    batch_size = safe_concurrency if not owns_executor else max(safe_concurrency * 4, 64)
    completed = 0
    try:
        while completed < total:
            count = min(batch_size, total - completed)
            futures = [pool.submit(one, completed + index) for index in range(count)]
            for future in as_completed(futures):
                ok, data, latency, timed_out, renewal_request = future.result()
                latencies.append(latency)
                if renewal_request:
                    renewal_requests += 1
                    renewal_latencies.append(latency)
                    renewal_status = str(data.get("renewalStatus", ""))
                    if renewal_status == "RENEWED":
                        renewal_success_requests += 1
                    elif renewal_status == "RENEWAL_FAILED":
                        renewal_failed_requests += 1
                if ok:
                    if collect_tokens and data.get("token"):
                        new_tokens.append(str(data["token"]))
                else:
                    errors += 1
                if timed_out:
                    timeouts += 1
            completed += count
    finally:
        if owns_executor:
            # 独立调用结束时才关闭自己的线程池；整场实验的共享池留给 run/main
            # 在所有阶段结束后统一关闭，确保连接被复用而不是反复进入 TIME_WAIT。
            pool.shutdown(wait=True, cancel_futures=True)
            _close_registered_http_connections()

    duration_ms = (time.perf_counter() - started) * 1000
    success = total - errors
    result = {
        "total_requests": total,
        "success_requests": success,
        "duration_ms": number(duration_ms),
        "qps": number(success / max(duration_ms / 1000, 0.000001)),
        "avg_ms": number(statistics.mean(latencies) if latencies else 0),
        "min_ms": number(min(latencies) if latencies else 0),
        "p50_ms": number(percentile(latencies, 0.50)),
        "p95_ms": number(percentile(latencies, 0.95)),
        "p99_ms": number(percentile(latencies, 0.99)),
        "max_ms": number(max(latencies) if latencies else 0),
        "errors": errors,
        "error_rate": number(errors / max(total, 1)),
        "timeout_count": timeouts,
        "renewal_requests": renewal_requests,
        "renewal_success_requests": renewal_success_requests,
        "renewal_failed_requests": renewal_failed_requests,
        "renewal_rate": number(renewal_requests / max(total, 1)),
        "renewal_p99_ms": number(percentile(renewal_latencies, 0.99)),
    }
    return result, new_tokens


def raw_row(run_id: str, started_at: str, backend: str, operation: str, concurrency: int,
            repeat_index: int, phase: str, result: dict[str, Any], token_pool_size: int) -> dict[str, Any]:
    row = {field: "" for field in RAW_FIELDS}
    row.update({
        "run_id": run_id,
        "started_at": started_at,
        "backend": backend,
        "operation": operation,
        "concurrency": concurrency,
        "repeat_index": repeat_index,
        "phase": phase,
        "token_pool_size": token_pool_size,
        "client_host": platform.node() or "local-workstation",
    })
    row.update(result)
    return row


def write_csv(path: Path, fields: list[str], rows: list[dict[str, Any]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, fieldnames=fields, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)


def summarize(run_id: str, rows: list[dict[str, Any]], repetitions: int) -> list[dict[str, Any]]:
    groups: dict[tuple[str, str, int], list[dict[str, Any]]] = defaultdict(list)
    for row in rows:
        if row["phase"] == "formal":
            groups[(row["backend"], row["operation"], int(row["concurrency"]))].append(row)
    output: list[dict[str, Any]] = []
    for (backend, operation, concurrency), values in sorted(groups.items()):
        def med(key: str) -> float:
            return number(statistics.median(float(item.get(key, 0) or 0) for item in values))

        def ratio(item: dict[str, Any], numerator: str) -> float:
            requests = float(item.get("renewal_requests", 0) or 0)
            return float(item.get(numerator, 0) or 0) / max(requests, 1.0)

        output.append({
            "run_id": run_id,
            "backend": backend,
            "operation": operation,
            "concurrency": concurrency,
            "repetitions": repetitions,
            "qps_median": med("qps"),
            "qps_min": number(min(float(item["qps"]) for item in values)),
            "qps_max": number(max(float(item["qps"]) for item in values)),
            "avg_ms_median": med("avg_ms"),
            "p50_ms_median": med("p50_ms"),
            "p95_ms_median": med("p95_ms"),
            "p99_ms_median": med("p99_ms"),
            "error_rate_max": number(max(float(item["error_rate"]) for item in values)),
            "renewal_requests_median": med("renewal_requests"),
            "renewal_success_requests_median": med("renewal_success_requests"),
            "renewal_failed_requests_median": med("renewal_failed_requests"),
            "renewal_rate_median": med("renewal_rate"),
            "renewal_success_rate_median": number(statistics.median(
                ratio(item, "renewal_success_requests") for item in values)),
            "renewal_p99_ms_median": med("renewal_p99_ms"),
            "renewal_failure_rate_max": number(max(
                ratio(item, "renewal_failed_requests") for item in values)),
            "formal_sample_count": len(values),
            "success": all(float(item["error_rate"]) == 0 for item in values),
        })
    return output


def run(config: dict[str, Any]) -> None:
    run_id = str(config["runId"])
    status_path = Path(config["statusPath"])
    raw_path = Path(config["rawPath"])
    summary_path = Path(config["summaryPath"])
    manifest_path = Path(config["manifestPath"])
    base_url = str(config["baseUrl"]).rstrip("/")
    operations = [str(item) for item in config.get("operations", ["verify", "rate_limit", "code_verify"])]
    backends = [str(item) for item in config.get("backends", ["mysql", "redis"])]
    concurrency_levels = [int(item) for item in config.get("concurrency", [10, 50, 100, 200, 400, 600, 800, 1000, 1500, 2000])]
    requests_per_level = int(config.get("requestsPerLevel", 2_000))
    repetitions = int(config.get("repetitions", 2))
    warmup_tokens = int(config.get("warmupTokens", 50_000))
    verify_warmup_requests = int(config.get("verifyWarmupRequests", 5_000))
    backend_order = str(config.get("backendOrder", "alternating-per-repeat"))
    timeout_ms = int(config.get("timeoutMs", 10_000))
    verification_user_id = int(config.get("verificationFixtureUserId", 10001))
    verification_code = str(config.get("verificationFixtureCode", "123456"))
    verification_ttl_seconds = int(config.get("verificationFixtureTtlSeconds", 300))
    renewal_ratio = max(0.0, min(1.0, float(config.get("renewalRequestRatio", 0.80))))
    renewal_remaining_ttl_seconds = int(config.get("renewalRemainingTtlSeconds", 600))
    session_idle_ttl_seconds = int(config.get("sessionIdleTtlSeconds", 7200))
    session_max_lifetime_seconds = int(config.get("sessionMaxLifetimeSeconds", 86400))
    renewal_threshold_ratio = float(config.get("renewalThresholdRatio", 0.20))
    started_at = now_iso()
    rows: list[dict[str, Any]] = []
    verify_warmup_enabled = "verify" in operations and warmup_tokens > 0 and verify_warmup_requests > 0
    warmup_steps = len(backends) * (1 if warmup_tokens > 0 else 0)
    warmup_steps += len(backends) if verify_warmup_enabled else 0
    formal_steps = len(backends) * len(operations) * len(concurrency_levels) * repetitions
    renewal_setup_steps = len(backends) * len(concurrency_levels) * repetitions \
        if "verify" in operations and renewal_ratio > 0 else 0
    total_steps = max(1, warmup_steps + renewal_setup_steps + formal_steps)
    completed_steps = 0

    global _ACTIVE_LOAD_POOL
    if _ACTIVE_LOAD_POOL is not None:
        _shutdown_active_load_pool()
    # 同一场实验只创建一次 worker 池，最大连接数与最高并发档位一致；
    # 后续阶段复用这些 worker/socket，避免每个阶段重复消耗 Windows 临时端口。
    pool_workers = max(1, min(max(concurrency_levels), 2_000))
    _ACTIVE_LOAD_POOL = ThreadPoolExecutor(max_workers=pool_workers, thread_name_prefix="tb-load")

    update_status(status_path, run_id, "running", "", 0, "runner 已启动", totalSteps=total_steps)
    token_pools: dict[str, list[str]] = {backend: [] for backend in backends}
    for backend in backends:
        token_pool = token_pools[backend]
        if warmup_tokens > 0:
            update_status(status_path, run_id, "running", backend, int(completed_steps * 100 / total_steps),
                          f"{backend} 预热 Token", totalSteps=total_steps)
            result, warmed = run_requests(base_url, backend, "create", warmup_tokens,
                                          min(100, max(1, max(concurrency_levels))), timeout_ms, token_pool, True)
            token_pool.extend(warmed)
            rows.append(raw_row(run_id, started_at, backend, "create", min(100, max(concurrency_levels)),
                                0, "warmup", result, len(token_pool)))
            completed_steps += 1

        if verify_warmup_enabled:
            warmup_concurrency = min(100, max(1, max(concurrency_levels)))
            update_status(status_path, run_id, "running", backend,
                          int(completed_steps * 100 / total_steps),
                          f"{backend} 预热 Token 验证", totalSteps=total_steps)
            result, _ = run_requests(
                base_url, backend, "verify", verify_warmup_requests, warmup_concurrency,
                timeout_ms, token_pool, False)
            rows.append(raw_row(run_id, started_at, backend, "verify", warmup_concurrency,
                                0, "warmup_verify", result, len(token_pool)))
            completed_steps += 1

    for operation in operations:
        for concurrency in concurrency_levels:
            for repeat_index in range(1, repetitions + 1):
                if backend_order == "alternating-per-repeat" and repeat_index % 2 == 0:
                    execution_backends = list(reversed(backends))
                else:
                    execution_backends = backends
                for backend in execution_backends:
                    token_pool = token_pools[backend]
                    renewal_token_pool: list[str] | None = None
                    update_status(status_path, run_id, "running", backend,
                                  int(completed_steps * 100 / total_steps),
                                  f"{backend} / {operation} / 并发 {concurrency} / 第 {repeat_index} 次",
                                  totalSteps=total_steps)
                    if operation == "verify" and renewal_ratio > 0:
                        renewal_count = math.ceil(requests_per_level * renewal_ratio)
                        update_status(status_path, run_id, "running", backend,
                                      int(completed_steps * 100 / total_steps),
                                      f"{backend} / 准备临近过期 Session / {renewal_count} 个",
                                      totalSteps=total_steps)
                        renewal_token_pool = prepare_session_renewal_fixture(
                            base_url, backend, verification_user_id, renewal_count,
                            renewal_remaining_ttl_seconds, timeout_ms)
                        completed_steps += 1
                    verification_prefix = ""
                    if operation == "code_verify":
                        verification_prefix = f"b{run_id[-8:]}_{backend[0]}_{concurrency}_"
                        prepare_verification_fixture(
                            base_url, backend, verification_user_id, verification_prefix,
                            requests_per_level, verification_code,
                            verification_ttl_seconds, timeout_ms)
                    rate_key = f"bench:{run_id[-8:]}:{backend}:{operation}:{concurrency}:{repeat_index}"
                    result, created = run_requests(
                        base_url, backend, operation, requests_per_level, concurrency,
                        timeout_ms, token_pool, operation == "create",
                        rate_key=rate_key,
                        verification_prefix=verification_prefix,
                        verification_code=verification_code,
                        verification_user_id=verification_user_id,
                        renewal_token_pool=renewal_token_pool,
                        renewal_ratio=renewal_ratio)
                    if created:
                        token_pool.extend(created)
                    rows.append(raw_row(run_id, started_at, backend, operation, concurrency,
                                        repeat_index, "formal", result, len(token_pool)))
                    completed_steps += 1

    summary = summarize(run_id, rows, repetitions)
    write_csv(raw_path, RAW_FIELDS, rows)
    write_csv(summary_path, SUMMARY_FIELDS, summary)
    manifest = {
        "runId": run_id,
        "status": "succeeded",
        "startedAt": started_at,
        "finishedAt": now_iso(),
        "machine": platform.node(),
        "pythonVersion": platform.python_version(),
        "baseUrl": base_url,
        "backends": backends,
        "operations": operations,
        "concurrency": concurrency_levels,
        "requestsPerLevel": requests_per_level,
        "repetitions": repetitions,
        "warmupTokens": warmup_tokens,
        "verifyWarmupRequests": verify_warmup_requests,
        "backendOrder": backend_order,
        "sessionIdleTtlSeconds": session_idle_ttl_seconds,
        "sessionMaxLifetimeSeconds": session_max_lifetime_seconds,
        "renewalThresholdRatio": renewal_threshold_ratio,
        "renewalRequestRatio": renewal_ratio,
        "renewalRemainingTtlSeconds": renewal_remaining_ttl_seconds,
        "verificationFixtureUserId": verification_user_id,
        "verificationFixtureCode": verification_code,
        "verificationFixtureTtlSeconds": verification_ttl_seconds,
        "excludeWarmup": bool(config.get("excludeWarmup", True)),
        "rawPath": str(raw_path),
        "summaryPath": str(summary_path),
        "rawRows": len(rows),
        "summaryRows": len(summary),
        "errors": [],
    }
    write_json(manifest_path, manifest)
    update_status(status_path, run_id, "succeeded", "", 100,
                  f"实验完成：{len(summary)} 条正式汇总", totalSteps=total_steps,
                  rawRows=len(rows), summaryRows=len(summary), finishedAt=manifest["finishedAt"])


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--config", required=True)
    args = parser.parse_args()
    config_path = Path(args.config)
    config = json.loads(config_path.read_text(encoding="utf-8"))
    try:
        run(config)
    except Exception as exc:
        _shutdown_active_load_pool()
        status_path = Path(config["statusPath"])
        update_status(status_path, str(config["runId"]), "failed", "", 0,
                      f"runner 失败：{exc}", error=str(exc), finishedAt=now_iso())
        raise
    else:
        _shutdown_active_load_pool()


if __name__ == "__main__":
    main()
