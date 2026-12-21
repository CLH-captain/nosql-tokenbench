#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
高并发压测脚本：aiohttp + asyncio 单进程打满并发。
测两条路径：
  1) /token/create  写入性能
  2) /token/verify  读取性能
统计 QPS、平均延迟、P50/P95/P99、错误数，结果落 CSV，供 analyze.py 画图。

用法：
  python bench.py --backend mysql --concurrency 200 --total 20000
  python bench.py --backend redis --concurrency 200 --total 20000
"""
import argparse
import asyncio
import csv
import random
import statistics
import time
from datetime import datetime

import aiohttp

BASE = "http://127.0.0.1:8080"
CSV_FILE = "bench_result.csv"


async def prepare_tokens(n: int) -> list[str]:
    """先造 n 个 token，供读测试使用；用中等并发分批写入。"""
    tokens: list[str] = []
    sem = asyncio.Semaphore(100)
    async with aiohttp.ClientSession() as session:
        async def one():
            async with sem:
                async with session.post(BASE + "/token/create", params={"userId": random.randint(1, 100000)}) as r:
                    data = await r.json()
                    return data["token"]
        tasks = [one() for _ in range(n)]
        tokens = await asyncio.gather(*tasks)
    return tokens


async def run(session, path, payload_fn, total, concurrency, label, backend):
    """通用压测核心：total 个请求，concurrency 并发，逐个记录延迟。"""
    latencies = []
    errors = 0
    sem = asyncio.Semaphore(concurrency)

    async def one():
        nonlocal errors
        try:
            async with sem:
                # 计时起点放在拿到并发许可之后，排除排队等待信号量的时间
                start = time.perf_counter()
                if payload_fn is None:
                    async with session.post(BASE + path) as r:
                        await r.read()
                        if r.status != 200:
                            errors += 1
                else:
                    async with session.post(BASE + path, json=payload_fn()) as r:
                        await r.read()
                        if r.status != 200:
                            errors += 1
                latencies.append((time.perf_counter() - start) * 1000)
        except Exception:
            errors += 1

    t0 = time.perf_counter()
    await asyncio.gather(*(one() for _ in range(total)))
    duration = time.perf_counter() - t0

    latencies.sort()
    n = len(latencies)
    def pct(q):
        return latencies[min(int(n * q), n - 1)]

    stat = {
        "backend": backend, "op": label, "concurrency": concurrency,
        "total": total, "duration": round(duration, 3),
        "qps": round(total / duration, 1),
        "avg_ms": round(statistics.mean(latencies), 2),
        "p50_ms": round(pct(0.50), 2),
        "p95_ms": round(pct(0.95), 2),
        "p99_ms": round(pct(0.99), 2),
        "errors": errors,
    }
    print(" | ".join(f"{k}={v}" for k, v in stat.items()))
    return stat


async def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--backend", default="mysql", choices=["mysql", "redis"], help="标签，需与 Java 配置一致（默认 mysql）")
    ap.add_argument("--concurrency", type=int, default=200, help="并发数")
    ap.add_argument("--total", type=int, default=20000, help="每种操作的总请求数")
    ap.add_argument("--prepare", type=int, default=3000, help="预生成 token 数（读测试用）")
    args = ap.parse_args()

    info_backend = None
    async with aiohttp.ClientSession() as s:
        try:
            async with s.get(BASE + "/token/info") as r:
                info_backend = (await r.json())["backend"]
        except Exception as e:
            print(f"[ERROR] 连不上 Java 服务: {e}")
            return
    if info_backend != args.backend:
        print(f"[WARN] 脚本标签={args.backend} 但服务端后端={info_backend}，请检查 application.yml 并重启服务！")
        return

    print(f"[INFO] 后端={args.backend} 并发={args.concurrency} 总量={args.total}，预热中...")
    tokens = await prepare_tokens(args.prepare)
    print(f"[INFO] 预生成 {len(tokens)} 个 token 完成\n")

    conn = aiohttp.TCPConnector(limit=args.concurrency + 50)
    results = []
    async with aiohttp.ClientSession(connector=conn) as session:
        print("--- 写入 create ---")
        results.append(await run(session, "/token/create", None, args.total, args.concurrency, "create", args.backend))
        print("--- 读取 verify ---")
        results.append(await run(session, "/token/verify",
                                  lambda: {"token": random.choice(tokens)},
                                  args.total, args.concurrency, "verify", args.backend))

    write_header = not __import__("os").path.exists(CSV_FILE)
    with open(CSV_FILE, "a", newline="", encoding="utf-8-sig") as f:
        w = csv.DictWriter(f, fieldnames=list(results[0].keys()))
        if write_header:
            w.writeheader()
        w.writerows(results)
    print(f"\n[OK] 结果已追加到 {CSV_FILE}  time={datetime.now():%H:%M:%S}")


if __name__ == "__main__":
    asyncio.run(main())
