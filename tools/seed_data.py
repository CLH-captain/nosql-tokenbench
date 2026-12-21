#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""通过 Java HTTP API 为两个 backend 生成可重复的演示会话数据。"""

from __future__ import annotations

import argparse
import asyncio
import json
from datetime import datetime, timezone
from pathlib import Path

import aiohttp


async def seed_backend(
    session: aiohttp.ClientSession,
    base_url: str,
    backend: str,
    users: int,
    user_start: int,
    user_pool_size: int,
) -> dict:
    success = 0
    errors: list[dict] = []
    semaphore = asyncio.Semaphore(100)

    async def create_one(index: int) -> None:
        nonlocal success
        # 复用已注入的演示用户，扩大的是会话样本量，不强行扩大业务用户表。
        user_id = user_start + (index % user_pool_size)
        async with semaphore:
            try:
                url = f"{base_url}/token/create"
                params = {"userId": str(user_id), "device": "seed-script", "backend": backend}
                async with session.post(url, params=params) as response:
                    payload = await response.json(content_type=None)
                    if response.status != 200 or not payload.get("token"):
                        errors.append({"userId": user_id, "status": response.status, "payload": payload})
                        return
                    success += 1
            except Exception as exc:  # pragma: no cover - recorded for an operator, not hidden
                errors.append({"userId": user_id, "error": str(exc)})

    await asyncio.gather(*(create_one(index) for index in range(users)))
    return {"backend": backend, "requested": users, "success": success, "errors": errors[:20]}


async def main() -> None:
    parser = argparse.ArgumentParser(description="Seed TokenBench demo sessions through Java API")
    parser.add_argument("--base-url", default="http://127.0.0.1:8080")
    parser.add_argument("--users", type=int, default=5000)
    parser.add_argument("--user-start", type=int, default=10001)
    parser.add_argument("--user-pool-size", type=int, default=20)
    parser.add_argument("--backends", nargs="+", choices=("mysql", "redis"), default=["mysql", "redis"])
    args = parser.parse_args()

    if args.users < 1 or args.user_pool_size < 1:
        parser.error("--users 和 --user-pool-size 必须大于 0")

    started = datetime.now(timezone.utc)
    timeout = aiohttp.ClientTimeout(total=30)
    async with aiohttp.ClientSession(timeout=timeout) as session:
        results = [
            await seed_backend(
                session,
                args.base_url,
                backend,
                args.users,
                args.user_start,
                args.user_pool_size,
            )
            for backend in args.backends
        ]

    manifest = {
        "startedAt": started.isoformat(),
        "finishedAt": datetime.now(timezone.utc).isoformat(),
        "baseUrl": args.base_url,
        "requestedUsers": args.users,
        "userStart": args.user_start,
        "userPoolSize": args.user_pool_size,
        "backends": results,
    }
    output = Path(__file__).with_name("seed_manifest.json")
    output.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))
    if any(item["success"] != item["requested"] for item in results):
        raise SystemExit(1)


if __name__ == "__main__":
    asyncio.run(main())
