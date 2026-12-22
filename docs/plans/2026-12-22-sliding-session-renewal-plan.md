# Sliding Session Renewal Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将现有 Token 验证升级为带条件滑动续期的完整认证链路，并用固定的 80% 普通验证 + 20% 临近过期续期请求，公平比较 Redis 与 MySQL 的吞吐、尾延迟和续期结果。

**Architecture:** `TokenService` 负责 HMAC、Token hash、撤销/过期/绝对生命周期和续期阈值判断；`TokenStore` 只负责读取和条件写入。Redis 通过 `SET ... XX` 更新带 TTL 的 JSON，MySQL 通过带撤销与过期条件的 `UPDATE` 更新 `expires_at` 和 `last_seen_at`。Python runner 通过本机 fixture API 取得两类 Token 池，按固定位置调度续期请求，并把续期指标写入 CSV；Vue 直接消费正式 summary 展示续期命中、成功和尾延迟。

**Tech Stack:** Java 21、Spring Boot 3.5、JdbcTemplate、Spring Data Redis、JUnit 5/Mockito、Python 3、Vue 3、Vite、MySQL 8、Redis 7。

## Global Constraints

- 空闲会话 TTL 固定为 `7200` 秒；续期触发条件为剩余 TTL `<= 20%`，即 `1440` 秒。
- Token 签发后的绝对生命周期固定为 `86400` 秒；续期后的过期时间为 `min(now + 7200s, issuedAt + 86400s)`。
- 正式验证工作负载固定为 `80%` 普通验证和 `20%` 临近过期续期验证；每五个正式请求中的第五个使用续期池。
- 无效、已撤销、已过期或达到绝对生命周期上限的 Token 不得续期；有效 Token 的续期失败不能覆盖认证成功结果。
- 不新增业务数据库表；复用 `tb_login_session.last_seen_at`，保留数据库 `nosql_token_bench`、`tb_` 表前缀和 Redis `ntb:v2:` Key 前缀。
- Redis 续期必须使用仅更新已有 Key 的语义；MySQL 续期必须检查 `revoked_at IS NULL` 和 `expires_at > CURRENT_TIMESTAMP(3)`。
- setup、`warmup`、`warmup_verify` 不进入正式 QPS、延迟、错误率或续期指标；不把 Token 明文写入 raw、summary、manifest 或日志。
- 前端不新增第二个实验页面或第二种认证模式；在现有实验控制台和结果区域增加续期参数与指标。

---

## Task 1: Extend the session contract and implement the renewal policy

**Files:**
- Modify: `java-server/src/main/java/com/example/tokenbench/store/SessionRecord.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/store/TokenStore.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/service/TokenService.java`
- Modify: `java-server/src/main/resources/application.yml`
- Modify: `java-server/src/test/java/com/example/tokenbench/service/TokenServiceTest.java`

**Interfaces:**
- `SessionRecord` becomes `(String sessionId, String tokenHash, long userId, String device, long issuedAt, long expiresAt, Long lastSeenAt, boolean revoked)`; `lastSeenAt` is nullable for old Redis JSON and newly created sessions.
- `TokenStore` adds `boolean renew(SessionRecord session, long newExpiresAt, long lastSeenAt)`; stores do not decide whether renewal is allowed.
- `TokenService.verifyToken(String token, BackendType backend)` returns `VerificationResult` with `valid`, `userId`, `sessionId`, `expiresAt`, `verificationMs`, `renewalMs`, `renewed`, `renewalStatus`, and `backend`.
- `TokenService.RenewalStatus` has exactly `NOT_NEEDED`, `RENEWED`, `MAX_LIFETIME_REACHED`, and `RENEWAL_FAILED`.

- [ ] **Step 1: Write the policy tests first**

Update `TokenServiceTest` to use a fixed clock and a mocked `TokenStore`. The tests must cover the exact policy boundaries:

```java
@BeforeEach
void setUp() {
    clock = Clock.fixed(Instant.ofEpochMilli(1_700_000_000_000L), ZoneOffset.UTC);
    service = new TokenService(router, 7200, 86400, 0.20, clock);
}

@Test
void validSessionOutsideThresholdDoesNotRenew() {
    TokenService.CreatedToken created = createTokenWithSession(2_000_000L);

    TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

    assertTrue(result.valid());
    assertFalse(result.renewed());
    assertEquals(TokenService.RenewalStatus.NOT_NEEDED, result.renewalStatus());
    verify(store, never()).renew(any(SessionRecord.class), anyLong(), anyLong());
}

@Test
void nearExpirySessionRenewsWithoutPassingIdleOrAbsoluteLifetime() {
    TokenService.CreatedToken created = createTokenWithSession(1_000L);
    when(store.renew(any(SessionRecord.class), anyLong(), anyLong())).thenReturn(true);

    TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

    assertTrue(result.valid());
    assertTrue(result.renewed());
    assertEquals(TokenService.RenewalStatus.RENEWED, result.renewalStatus());
    assertEquals(7_200_000L, result.expiresAt() - 1_700_000_000_000L);
    verify(store).renew(any(SessionRecord.class), eq(result.expiresAt()), eq(1_700_000_000_000L));
}

@Test
void absoluteLifetimePreventsFurtherRenewal() {
    TokenService.CreatedToken created = createTokenWithSession(1_000L, 86_400_000L);

    TokenService.VerificationResult result = service.verifyToken(created.token(), BackendType.REDIS);

    assertTrue(result.valid());
    assertFalse(result.renewed());
    assertEquals(TokenService.RenewalStatus.MAX_LIFETIME_REACHED, result.renewalStatus());
    verify(store, never()).renew(any(SessionRecord.class), anyLong(), anyLong());
}

@Test
void revokedExpiredAndFailedRenewalNeverBecomeSuccessfulRenewals() {
    TokenService.CreatedToken revoked = createTokenWithSession(1_000L, 0L, true);
    assertFalse(service.verifyToken(revoked.token(), BackendType.REDIS).valid());

    TokenService.CreatedToken expired = createTokenWithSession(-1L);
    assertFalse(service.verifyToken(expired.token(), BackendType.REDIS).valid());

    TokenService.CreatedToken failed = createTokenWithSession(1_000L);
    when(store.renew(any(SessionRecord.class), anyLong(), anyLong())).thenReturn(false);
    TokenService.VerificationResult result = service.verifyToken(failed.token(), BackendType.REDIS);
    assertTrue(result.valid());
    assertFalse(result.renewed());
    assertEquals(TokenService.RenewalStatus.RENEWAL_FAILED, result.renewalStatus());
}
```

The helper `createTokenWithSession` must retain the token hash generated by `TokenService.createToken`, replace only the mocked stored record's timestamps/status, and return the original token. This avoids testing private hash helpers or putting plaintext tokens into records.

- [ ] **Step 2: Run the focused test and verify it fails for the missing contract**

Run:

```powershell
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' '-Dtest=TokenServiceTest' 'test'
```

Expected: compilation or assertion failure because `SessionRecord.lastSeenAt`, `TokenStore.renew`, renewal fields, and the policy constructor do not exist yet.

- [ ] **Step 3: Add configuration and the minimal implementation**

Add to `application.yml`:

```yaml
storage:
  session-ttl-seconds: 7200
  session-max-lifetime-seconds: 86400
  renewal-threshold-ratio: 0.20
```

Use an `@Autowired` constructor with these three values and `Clock.systemUTC()`, plus a test-friendly constructor accepting `Clock`. In `verifyToken`, use this order:

```java
long now = clock.millis();
if (value.revoked() || value.expiresAt() <= now) return invalid(...);
long absoluteExpiry = value.issuedAt() + maxLifetimeMs;
if (absoluteExpiry <= now) return validWith(MAX_LIFETIME_REACHED, value.expiresAt(), ...);
if (value.expiresAt() - now > renewalThresholdMs) return validWith(NOT_NEEDED, value.expiresAt(), ...);
long newExpiresAt = Math.min(now + idleTtlMs, absoluteExpiry);
if (newExpiresAt <= value.expiresAt()) return validWith(MAX_LIFETIME_REACHED, value.expiresAt(), ...);
long renewalStarted = System.nanoTime();
try {
    boolean renewed = store.renew(value, newExpiresAt, now);
    double renewalMs = elapsedMs(renewalStarted);
    return renewed
            ? validWith(RENEWED, newExpiresAt, renewalMs, true, ...)
            : validWith(RENEWAL_FAILED, value.expiresAt(), renewalMs, false, ...);
} catch (RuntimeException ignored) {
    return validWith(RENEWAL_FAILED, value.expiresAt(), elapsedMs(renewalStarted), false, ...);
}
```

`verificationMs` remains the total elapsed time from request entry through the optional renewal; `renewalMs` measures only the store renewal call. Invalid signatures must return before `findByTokenHash`. Normal successful verification does not write the store; `lastSeenAt` is updated by an actual renewal.

- [ ] **Step 4: Run the policy tests and commit the service contract**

Run the focused test again and then all Java tests:

```powershell
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' '-Dtest=TokenServiceTest' 'test'
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' 'test'
```

Expected: all tests pass. Commit only the model, interface, service, config, and test files:

```powershell
git add java-server/src/main/java/com/example/tokenbench/store/SessionRecord.java java-server/src/main/java/com/example/tokenbench/store/TokenStore.java java-server/src/main/java/com/example/tokenbench/service/TokenService.java java-server/src/main/resources/application.yml java-server/src/test/java/com/example/tokenbench/service/TokenServiceTest.java
git commit -m "feat: add sliding session renewal policy"
```

## Task 2: Implement safe Redis and MySQL conditional renewal

**Files:**
- Modify: `java-server/src/main/java/com/example/tokenbench/store/MysqlTokenStore.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/store/RedisTokenStore.java`
- Create: `database/mysql/002_sliding_session_renewal.sql`
- Create: `java-server/src/test/java/com/example/tokenbench/store/TokenStoreRenewalTest.java`

**Interfaces:**
- Both stores implement `boolean renew(SessionRecord session, long newExpiresAt, long lastSeenAt)`.
- No new business table is created; `tb_login_session.last_seen_at` is reused and the migration only adds benchmark result columns if they are not already present.

- [ ] **Step 1: Add adapter-level tests for the conditional outcomes**

Mock `JdbcTemplate` and `StringRedisTemplate` so the tests assert the safety boundary rather than timing. The MySQL test must return `0` from `jdbc.update(...)` and assert `renew(...) == false`; the Redis test must return `false` from `opsForValue().setIfPresent(...)` and assert `renew(...) == false`. A successful Redis test must verify that the JSON contains the new expiry and `lastSeenAt`, and that the user-session sorted-set score and TTL are refreshed.

- [ ] **Step 2: Run the adapter tests and verify they fail**

Run:

```powershell
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' '-Dtest=TokenStoreRenewalTest' 'test'
```

Expected: compilation failure because the stores do not yet implement `renew` and MySQL does not select `last_seen_at`.

- [ ] **Step 3: Implement the MySQL adapter**

Select `last_seen_at` and map SQL NULL to Java `null`. Use this exact update shape and return `updated == 1`:

```sql
UPDATE tb_login_session
SET expires_at = ?, last_seen_at = ?
WHERE token_hash = ?
  AND revoked_at IS NULL
  AND expires_at > CURRENT_TIMESTAMP(3)
```

Use `Timestamp` values for both timestamps. `save` must preserve the nullable `last_seen_at` value when fixtures are inserted.

- [ ] **Step 4: Implement the Redis adapter**

Read the current record only through the existing `findByTokenHash` path when needed for revoke. For renewal, create a new `SessionRecord` with the same identity fields, the new expiry, `lastSeenAt`, and `revoked=false`; serialize it and call `ValueOperations.setIfPresent(key, json, Duration.ofMillis(newExpiresAt - System.currentTimeMillis()))`. If it returns false, return false and do not update the user index. If true, update the sorted-set score and its TTL, then return true. This is the `SET ... XX` guard and must not use `GETEX`.

- [ ] **Step 5: Add an idempotent benchmark-column migration and run the adapter tests**

`002_sliding_session_renewal.sql` must add the following nullable-safe/default-zero columns to `tb_benchmark_result` without adding a new table: `renewal_requests`, `renewal_success_requests`, `renewal_failed_requests`, `renewal_rate`, and `renewal_p99_ms`. Use an `information_schema.columns` check with prepared `ALTER TABLE` statements so running the script twice is safe.

Run:

```powershell
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' '-Dtest=TokenStoreRenewalTest' 'test'
git diff --check
```

Expected: adapter tests pass and the diff has no whitespace errors. Commit:

```powershell
git add java-server/src/main/java/com/example/tokenbench/store/MysqlTokenStore.java java-server/src/main/java/com/example/tokenbench/store/RedisTokenStore.java database/mysql/002_sliding_session_renewal.sql java-server/src/test/java/com/example/tokenbench/store/TokenStoreRenewalTest.java
git commit -m "feat: add safe backend session renewal"
```

## Task 3: Expose a local benchmark renewal fixture API and the response contract

**Files:**
- Modify: `java-server/src/main/java/com/example/tokenbench/service/TokenService.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/controller/TokenController.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/controller/AuthController.java`
- Modify: `java-server/src/main/java/com/example/tokenbench/controller/BenchmarkController.java`
- Create: `java-server/src/test/java/com/example/tokenbench/controller/BenchmarkControllerTest.java`

**Interfaces:**
- Add `POST /api/benchmark/session/prepare-renewal` with JSON `{ "backend": "mysql|redis", "userId": 10001, "device": "bench-renewal", "count": 1000, "remainingTtlSeconds": 600 }`.
- The response contains `backend`, `count`, `remainingTtlSeconds`, and `tokens`; each token item contains the same token, sessionId, issuedAt, and expiresAt fields as `/token/create`. The response is setup data only and is never written to result CSV.
- `/token/verify` and `/api/auth/session/verify` expose `renewed`, `renewalStatus`, `expiresAt`, `verificationMs`/`lookupMs`, and `renewalMs`.

- [ ] **Step 1: Write the controller contract test**

Mock `TokenService.prepareRenewalTokens` to return two `CreatedToken` objects and assert the endpoint returns the requested backend, count, and token list. Also assert malformed count is clamped to a safe range and `remainingTtlSeconds` cannot exceed the configured renewal threshold.

- [ ] **Step 2: Implement fixture creation without changing normal create semantics**

Factor TokenService token construction into a private method accepting an explicit `issuedAt` and `expiresAt`. Normal create uses `now + idleTtlMs`; fixture creation uses `now + remainingTtlSeconds * 1000` with `issuedAt=now`, then saves the same `SessionRecord` model. Bound fixture count to `1..100000` and reject blank/unsupported backend using the existing `BackendType.parse` behavior.

- [ ] **Step 3: Add the endpoint and response fields**

Keep the benchmark controller free of per-request audit writes. Add the fixture endpoint and map all new `VerificationResult` fields in both token controllers without returning plaintext session data beyond the explicitly requested fixture tokens.

- [ ] **Step 4: Run controller/service tests and commit**

Run:

```powershell
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' '-Dtest=TokenServiceTest,BenchmarkControllerTest' 'test'
```

Expected: all selected tests pass. Commit:

```powershell
git add java-server/src/main/java/com/example/tokenbench/service/TokenService.java java-server/src/main/java/com/example/tokenbench/controller/TokenController.java java-server/src/main/java/com/example/tokenbench/controller/AuthController.java java-server/src/main/java/com/example/tokenbench/controller/BenchmarkController.java java-server/src/test/java/com/example/tokenbench/controller/BenchmarkControllerTest.java
git commit -m "feat: expose session renewal benchmark fixtures"
```

## Task 4: Add deterministic renewal-pool scheduling and result metrics to the Python runner

**Files:**
- Modify: `python-loadtest/runner.py`
- Create: `python-loadtest/test_runner.py`

**Interfaces:**
- `prepare_session_renewal_fixture(...) -> list[str]` calls the fixture endpoint and returns only token strings to the in-memory runner.
- `run_requests(...)` accepts an optional `renewal_token_pool` and fixed `renewal_ratio=0.20`; for `operation == "verify"`, request indices `4, 9, 14, ...` use the next renewal token.
- Result dictionaries add `renewal_requests`, `renewal_success_requests`, `renewal_failed_requests`, `renewal_rate`, and `renewal_p99_ms`.

- [ ] **Step 1: Write pure scheduling tests**

Create `test_runner.py` using `unittest` to assert that the first ten formal verify indices select normal, normal, normal, normal, renewal, normal, normal, normal, normal, renewal; and that summary rows include the renewal median fields and a maximum renewal failure rate.

- [ ] **Step 2: Run the Python tests before implementation**

Run:

```powershell
python -m unittest discover -s python-loadtest -p "test_*.py" -v
```

Expected: FAIL because the scheduling helper and new result fields do not exist.

- [ ] **Step 3: Implement the fixture call and deterministic dispatch**

Add the setup call outside `run_requests`, calculate `renewal_count = ceil(requestsPerLevel * 0.20)`, and use `renewal_token_pool[request_index // 5]` for every fifth request. Normal verify requests continue using the 50,000-token pool. Do not randomly choose renewal tokens and do not reuse a renewal fixture within the same backend/operation/concurrency/repeat group.

- [ ] **Step 4: Collect response statuses and client-side renewal P99**

For every fifth request, increment `renewal_requests` even if the HTTP request fails. Count `renewal_success_requests` only when the response has `renewalStatus == "RENEWED"`; count `renewal_failed_requests` only for `RENEWAL_FAILED`. Compute `renewal_rate = renewal_requests / total_requests` and compute `renewal_p99_ms` from the end-to-end client latencies of renewal requests. Keep ordinary error and timeout counters unchanged.

- [ ] **Step 5: Extend CSV fields, summary, and manifest**

Append the five renewal columns to `RAW_FIELDS`; add median renewal request/success/failure counts, median renewal rate, median renewal P99, and maximum renewal failure rate to `SUMMARY_FIELDS`. `summarize()` must continue filtering `phase == "formal"`. Add `sessionIdleTtlSeconds`, `sessionMaxLifetimeSeconds`, `renewalThresholdRatio`, `renewalRequestRatio`, `renewalRemainingTtlSeconds`, `verifyWarmupRequests`, and `backendOrder` to the manifest.

- [ ] **Step 6: Run Python tests, syntax checks, and commit**

Run:

```powershell
python -m unittest discover -s python-loadtest -p "test_*.py" -v
python -m py_compile python-loadtest/runner.py python-loadtest/test_runner.py
git diff --check
```

Expected: all Python tests pass and compilation exits with code 0. Commit:

```powershell
git add python-loadtest/runner.py python-loadtest/test_runner.py
git commit -m "feat: measure mixed session renewal workload"
```

## Task 5: Normalize experiment configuration and persist renewal metrics

**Files:**
- Modify: `java-server/src/main/java/com/example/tokenbench/service/ExperimentService.java`
- Modify: `java-server/src/main/resources/application.yml`
- Modify: `database/mysql/002_sliding_session_renewal.sql`

**Interfaces:**
- Experiment config always contains `sessionIdleTtlSeconds=7200`, `sessionMaxLifetimeSeconds=86400`, `renewalThresholdRatio=0.20`, `renewalRequestRatio=0.20`, and a bounded `renewalRemainingTtlSeconds=600`.
- `publicConfig()` exposes these values to recent-experiment history without exposing absolute file paths or secrets.

- [ ] **Step 1: Add normalized server-side values**

Inject the three storage policy values into `ExperimentService`, put them into the runner config, and clamp `renewalRemainingTtlSeconds` to `30..1439` seconds. Add a setup step per backend/concurrency/repeat to the total progress count so the UI does not jump backward while fixture tokens are being created.

- [ ] **Step 2: Persist the new raw columns when indexing results**

Extend `persistRawResults()` insert columns and values with the five renewal fields, defaulting missing old CSV columns to zero through the existing `value(...)` helper. Old result files remain readable; new result files are indexed with the same run_id and phase keys.

- [ ] **Step 3: Run Java tests and package the server**

Run:

```powershell
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' 'test'
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' '-DskipTests' 'package'
```

Expected: all tests pass and `java-server/target/token-bench-1.0.0.jar` is generated. Commit the service/config/migration changes:

```powershell
git add java-server/src/main/java/com/example/tokenbench/service/ExperimentService.java java-server/src/main/resources/application.yml database/mysql/002_sliding_session_renewal.sql
git commit -m "feat: persist renewal benchmark configuration"
```

## Task 6: Add renewal controls and result visualization to Experiment Lab

**Files:**
- Modify: `frontend/src/components/LabPage.vue`
- Modify: `frontend/src/components/ComparisonCharts.vue`
- Modify: `frontend/src/App.vue`
- Modify: `frontend/src/components/OverviewPage.vue`
- Modify: `frontend/src/data/previewData.js`
- Modify: `frontend/src/style.css`

**Interfaces:**
- Lab POST payload includes `renewalRequestRatio: 0.20` and `renewalRemainingTtlSeconds: 600`; users see the policy but do not accidentally create a different workload.
- Result rows are read directly from the existing `/api/experiments/{runId}/results` CSV endpoint and use `renewal_*` fields when present.

- [ ] **Step 1: Add visible run-plan policy rows**

Show `空闲 TTL 7200 秒`, `绝对生命周期 24 小时`, `续期阈值 20%`, `续期请求比例 20%`, `续期池剩余 TTL 600 秒`, `Token 池 50,000`, `验证预热 5,000`, and `按重复交替执行` in the existing Run Plan. Keep the new controls in the existing form grid and make the values readable without crowding the panel.

- [ ] **Step 2: Add a session-renewal result card**

In `ComparisonCharts.vue`, add a card below the existing P99/QPS/scenario cards. At the selected concurrency, show two grouped bars for Redis and MySQL: renewal hit rate (`renewal_rate_median`), renewal success rate (`renewal_success_requests_median / renewal_requests_median`), and renewal P99 (`renewal_p99_ms_median`). Label all axes and units and show `formal / median` as the statistic source. If old rows have no renewal fields, render an empty explanation instead of zeros masquerading as real data.

- [ ] **Step 3: Keep overview metrics truthful**

Do not replace the existing three-stage overview chart with a renewal-only chart. Add a compact renewal annotation to the latest-result area only when formal rows contain `renewal_requests > 0`; preserve the actual QPS winner and P99 winner from the selected operation. Ensure labels such as “成功率” and “续期成功率” do not wrap into the neighboring metric tile.

- [ ] **Step 4: Build the frontend and inspect the real route**

Run:

```powershell
Push-Location frontend
npm.cmd run build
Pop-Location
```

Expected: Vite build exits 0. Start the local Vite server and inspect `/` and `/lab` at the actual browser viewport; fix any overflow, small text, or card collisions caused by the new policy/result content. Commit:

```powershell
git add frontend/src/components/LabPage.vue frontend/src/components/ComparisonCharts.vue frontend/src/App.vue frontend/src/components/OverviewPage.vue frontend/src/data/previewData.js frontend/src/style.css
git commit -m "feat: visualize session renewal results"
```

## Task 7: Update project documentation and the detailed upgrade log

**Files:**
- Modify: `docs/EXPERIMENT_DESIGN.md`
- Modify: `docs/DEMO_RUNBOOK.md`
- Modify: `README.md`
- Modify: `UPGRADE_CHANGELOG.md`
- Create: `docs/TEST_REPORT_SLIDING_RENEWAL.md`

**Interfaces:**
- Documentation names the exact chain, policy values, fixture/setup exclusion, CSV fields, and interpretation boundary.
- The changelog records every changed file, configuration value, test command, actual run id, raw/summary row counts, error counts, renewal rate, and observed Redis/MySQL result; no vague “优化若干” wording.

- [ ] **Step 1: Update the experiment design and runbook**

Document the full chain `HMAC → SHA-256 hash → backend lookup → revoked/expiry → absolute lifetime → conditional renewal`, the Redis `SET XX` guard, the MySQL conditional update, the 80/20 deterministic schedule, and the fact that setup/warmup are excluded from formal statistics. Add the exact API example for the fixture endpoint and the default formal run parameters.

- [ ] **Step 2: Record the implementation change in `UPGRADE_CHANGELOG.md`**

Add a new dated entry with change id `CHG-AUTH-034` (or the next unused id), listing each Java/Python/Vue/document file changed, why the old verify-only path could not expose TTL semantics, why this implementation remains a complete login-authentication chain, and how renewal failure is separated from authentication failure.

- [ ] **Step 3: Create the test report template with actual commands**

The report must include sections for unit tests, MySQL/Redis fixture checks, formal run configuration, acceptance thresholds, and a table with Redis/MySQL QPS, P99, renewal rate, renewal success rate, and error rate per concurrency. Leave only values that can be filled after the real run as explicit `待实测` labels; do not invent measurements.

- [ ] **Step 4: Review documentation for secret/token leakage**

Run `rg -n "token\":|bench-secret|MYSQL_PASSWORD|REDIS_PASSWORD" README.md docs UPGRADE_CHANGELOG.md` and remove any plaintext token or password if found. Run `git diff --check` and commit:

```powershell
git add README.md docs/EXPERIMENT_DESIGN.md docs/DEMO_RUNBOOK.md docs/TEST_REPORT_SLIDING_RENEWAL.md UPGRADE_CHANGELOG.md
git commit -m "docs: record sliding session renewal upgrade"
```

## Task 8: Apply the local migration, run integration checks, and perform one formal verification experiment

**Files:**
- Modify: `docs/TEST_REPORT_SLIDING_RENEWAL.md`
- Modify: `UPGRADE_CHANGELOG.md`
- Generated runtime artifacts only: `python-loadtest/bench_raw.csv`, `python-loadtest/bench_summary.csv`, `python-loadtest/bench_manifest.json`, `python-loadtest/runs/*` (do not commit generated files unless the repository policy already tracks them).

**Interfaces:**
- Local MySQL schema contains the new benchmark result columns; Redis and MySQL both support fixture creation and conditional renewal.
- Formal default run is `operations=verify`, concurrency `800,1000,1500,2000`, `requestsPerLevel=5000`, repetitions `3`, warmupTokens `50000`, verifyWarmupRequests `5000`, renewalRequestRatio `.20`, backendOrder `alternating-per-repeat`.

- [ ] **Step 1: Apply the idempotent MySQL migration after checking the target database**

Use the configured local MySQL client and `nosql_token_bench`; first query `SHOW COLUMNS FROM tb_login_session` and `SHOW COLUMNS FROM tb_benchmark_result`, then apply `database/mysql/002_sliding_session_renewal.sql`. Verify the new result columns and `last_seen_at` exist. Do not drop or truncate user data.

- [ ] **Step 2: Start or verify Redis and the Java API**

Verify Redis at `D:\Redis`, MySQL connectivity through `/api/health/ready`, and Java API health before running the fixture test. If a required service is unavailable, report the exact error and ask before installing or changing anything outside the project.

- [ ] **Step 3: Run one fixture-level acceptance script**

Create one normal session and one near-expiry session on each backend. Verify normal response is `NOT_NEEDED`, near-expiry response is `RENEWED` with a later `expiresAt`, MySQL `last_seen_at` changes, Redis TTL remains positive and reflects the new expiry, and a revoked token returns invalid without renewal. Record the four backend checks in the test report.

- [ ] **Step 4: Run the formal verify experiment at the approved reduced scale**

Start the run from Experiment Lab or the existing API with the exact configuration in this task. Wait for `status=succeeded`, then verify:

```powershell
python -m py_compile python-loadtest/runner.py
Import-Csv python-loadtest/bench_raw.csv | Group-Object phase | Select-Object Name,Count
Import-Csv python-loadtest/bench_summary.csv | Measure-Object
```

Expected: raw contains `warmup`, `warmup_verify`, `setup` is not a formal row, and `formal`; summary contains only formal rows. Formal verify rows have renewal rate close to `0.20`, error rate `0`, and non-zero renewal P99.

- [ ] **Step 5: Complete the test report and changelog with measured evidence**

Copy the actual run id, configuration, row counts, per-backend metrics, fixture checks, build/test results, and any failure explanation into the report and changelog. If Redis does not lead on every verify level, record that fact and explain it from measured renewal/lookup metrics rather than changing the workload after the result.

- [ ] **Step 6: Run final repository checks and commit the evidence**

Run:

```powershell
& 'D:\apache-maven\bin\mvn.cmd' '-q' '-Dmaven.repo.local=D:\maven-repository-tokenbench' 'test'
Push-Location frontend; npm.cmd run build; Pop-Location
python -m unittest discover -s python-loadtest -p "test_*.py" -v
git diff --check
git status --short
```

Expected: Java tests, frontend build, Python tests, and whitespace checks pass; only intended source/documentation changes remain. Commit the final evidence if runtime artifacts are intentionally tracked:

```powershell
git add docs/TEST_REPORT_SLIDING_RENEWAL.md UPGRADE_CHANGELOG.md
git commit -m "test: verify sliding session renewal benchmark"
```

---

## Self-review against the approved design

- **Spec coverage:** Tasks 1–2 cover the model, policy, absolute lifetime, Redis `SET XX`, MySQL conditional update, compatibility, and unit boundaries. Tasks 3–5 cover the fixture API, deterministic 80/20 runner, raw/summary/manifest contract, and persistence. Task 6 covers the existing Lab/overview presentation without adding a second experiment mode. Tasks 7–8 cover runbook, detailed changelog, local integration, formal acceptance, and evidence.
- **Placeholder scan:** No implementation task uses `TBD`, `TODO`, or an unspecified “handle edge cases” instruction; all deferred values are explicitly marked `待实测` only in the post-run report template.
- **Type consistency:** `SessionRecord.lastSeenAt` is `Long`; `TokenStore.renew` returns `boolean`; `VerificationResult.renewalStatus` is the nested `RenewalStatus` enum; runner field names match the CSV and frontend names exactly.

