#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
把 bench_result.csv 画成报告用的对比图：
  图1: create（写）QPS 对比
  图2: verify（读）QPS 对比
  图3: P95 / P99 延迟对比
用法：python analyze.py
"""
import csv
from collections import defaultdict

import matplotlib.pyplot as plt
import matplotlib

matplotlib.rcParams["font.sans-serif"] = ["Microsoft YaHei", "SimHei"]
matplotlib.rcParams["axes.unicode_minus"] = False

rows = []
with open("bench_result.csv", encoding="utf-8-sig") as f:
    for r in csv.DictReader(f):
        for k in ("concurrency", "qps", "avg_ms", "p95_ms", "p99_ms"):
            r[k] = float(r[k])
        rows.append(r)

if not rows:
    print("没有数据，先跑 bench.py")
    raise SystemExit

# 按 op 分组，组内再按 backend + concurrency
def series(op):
    d = defaultdict(dict)
    concs = sorted({r["concurrency"] for r in rows if r["op"] == op})
    for r in rows:
        if r["op"] == op:
            d[r["backend"]][r["concurrency"]] = r
    return concs, d


def bar_by_op(op, field, title, ylabel):
    concs, d = series(op)
    if not concs:
        return
    x = range(len(concs))
    width = 0.36
    for i, be in enumerate(["mysql", "redis"]):
        vals = [d[be].get(c, {}).get(field, 0) for c in concs]
        plt.bar([xi + (i - 0.5) * width for xi in x], vals, width, label=be)
    plt.xticks(list(x), [str(int(c)) for c in concs])
    plt.xlabel("并发数")
    plt.ylabel(ylabel)
    plt.title(title)
    plt.legend()
    plt.tight_layout()


plt.figure(figsize=(10, 4))
plt.subplot(1, 2, 1); bar_by_op("create", "qps", "写入 QPS 对比", "QPS")
plt.subplot(1, 2, 2); bar_by_op("verify", "qps", "读取 QPS 对比", "QPS")
plt.savefig("chart_qps.png", dpi=150)

plt.figure(figsize=(10, 4))
plt.subplot(1, 2, 1); bar_by_op("verify", "p95_ms", "读取 P95 延迟对比", "P95 (ms)")
plt.subplot(1, 2, 2); bar_by_op("verify", "p99_ms", "读取 P99 延迟对比", "P99 (ms)")
plt.savefig("chart_latency.png", dpi=150)

print("已生成 chart_qps.png / chart_latency.png")
