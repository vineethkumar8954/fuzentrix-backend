# Judge0 CE — Code Execution Engine Setup

**Stack:** Judge0 CE 1.13.1 · Spring Boot 3.5 · PostgreSQL 15 · Redis 7
**Mode implemented:** Practice (Part 1) — ephemeral, no persistence  
**Assessment mode (Part 2):** Planned — see `docs/code-execution-engine.md`

---

## Overview

The Fuzentrix LMS uses **[Judge0 CE](https://github.com/judge0/judge0)** as its sandboxed code execution engine. Student code runs inside an `isolate` sandbox with strict CPU, memory, and wall-time limits. The backend communicates with Judge0 over its REST API.

```
Frontend (Monaco editor)
  └── POST /api/v1/student/execute/run
        └── Spring Boot (PracticeExecutionService)
              └── POST http://localhost:2358/submissions  (async, no wait)
                    └── Judge0 Server → Resque job queue (Redis DB 1)
                          └── Judge0 Worker → isolate sandbox → runs code
                                └── result written back to judge0 DB (PostgreSQL)

Frontend polls GET /api/v1/student/execute/{executionId} every 1s until status != RUNNING
```

**Key design decisions:**
- **Async + polling** — POST returns immediately with an `executionId`; frontend polls until done
- **Shared local infrastructure** — in local development Judge0 reuses the compose PostgreSQL (`judge0` DB) and Redis (DB index 1)
- **Ephemeral** — no submission history stored; execution tokens expire from Redis after 5 minutes
- **Rate limiting** — 10 executions per user per minute enforced in Redis before hitting Judge0

> Production note: do not run this as a privileged workload on the application node pool. Judge0 should run in an isolated namespace/node pool or separate cluster with its own datastore/queue and private API access only.

---

## Infrastructure

### Docker Compose Services

Judge0 is defined as two services inside the main `docker-compose.yml`:

| Service | Container | Role | Port |
|---------|-----------|------|------|
| `judge0-server` | `fuzentrix-judge0-server` | Receives API requests, stores submissions, enqueues jobs | `2358` |
| `judge0-worker` | `fuzentrix-judge0-worker` | Picks jobs from Redis, runs `isolate` sandbox, writes results | none |

Both services mount `./judge0.conf:/judge0.conf:ro`. Without this mount on the **worker**, it defaults to `localhost:6379` for Redis and fails silently (submissions stay `RUNNING` forever).

Both services depend on `postgres` and `redis` health checks, so they start only after the database and cache are ready.

Only the worker runs privileged. The server API is bound to `127.0.0.1:2358` for local development.

### Shared PostgreSQL

Judge0 uses a separate **`judge0` database** inside the same PostgreSQL instance as `fuzentrix_db`. It is auto-created by the init script at `init/01-judge0-db.sql` which runs once when the postgres volume is first created:

```sql
CREATE DATABASE judge0;
```

Judge0 manages its own schema migrations inside that database — completely isolated from `fuzentrix_db`.

To inspect Judge0's submissions directly:
```bash
docker exec -it fuzentrix-postgres psql -U fuzentrix -d judge0 \
  -c "SELECT id, status_id, created_at, message FROM submissions ORDER BY created_at DESC LIMIT 10;"
```

### Shared Redis

Judge0 uses **DB index 1** on the same Redis instance the Spring application uses (DB 0):

| Redis DB | User |
|----------|------|
| DB 0 | Spring Boot — rate limits, OTP tokens, session caches |
| DB 1 | Judge0 — Resque job queue (submissions) |

---

## judge0.conf

Configuration file mounted read-only into both Judge0 containers. Lives at the project root.

```ini
# PostgreSQL — shared instance, dedicated judge0 DB
POSTGRES_HOST=postgres        # Docker service name (internal network)
POSTGRES_PORT=5432
POSTGRES_DB=judge0
POSTGRES_USER=fuzentrix
POSTGRES_PASSWORD=fuzentrix@pass

# Redis — shared instance, DB 1 to avoid key collisions with Spring app (DB 0)
REDIS_HOST=redis              # Docker service name (internal network)
REDIS_PORT=6379
REDIS_DB=1

COUNT_OF_WORKERS=2            # number of parallel sandbox processes
CPU_TIME_LIMIT=5              # seconds
WALL_TIME_LIMIT=10            # seconds
MEMORY_LIMIT=512000           # kilobytes (Judge0 CE max accepted value)
MAX_STDOUT_LENGTH=65536       # bytes
ENABLE_BATCHED_SUBMISSIONS=true
ENABLE_WAIT_RESULT=false
AUTH_TOKEN=                   # empty = no auth required locally
```

---

## Supported Languages

Seeded by Flyway migration `V26__coding_languages.sql` into the `coding_languages` table. Production migration `V27__disable_nodejs_until_runner_upgrade.sql` currently disables `nodejs` because Node.js 12 in Judge0 CE 1.13.1 times out/crashes under isolate on the current DOKS cgroup-v2 node pool.

| Language | Identifier | Judge0 ID | Time Limit | Memory | Status |
|----------|------------|-----------|------------|--------|--------|
| Python 3 | `python3` | 71 | 3 s | 256 MB | Active |
| JavaScript (Node.js) | `nodejs` | 63 | 3 s | 256 MB | Disabled until runner upgrade |
| Java | `java21` | 62 | 5 s | 512 MB | Planned |
| C (GCC) | `c_gcc` | 50 | 3 s | 256 MB | Planned |
| C++17 | `cpp17` | 54 | 3 s | 256 MB | Planned |
| Go | `golang` | 60 | 3 s | 256 MB | Planned |
| Rust | `rust` | 73 | 5 s | 256 MB | Planned |

To add more languages: insert a row into `coding_languages` (`identifier` must match what the frontend sends in the `language` field).

---

## API Endpoints

All endpoints require `COURSE_ACCESS` permission (student role) and the `access_token` HTTP-only cookie.

### List Languages

```
GET /api/v1/student/execute/languages
```

Response is cached in Redis (`lms:lang:list`, 1-hour TTL):
```json
[
  { "id": 1, "name": "Python 3", "identifier": "python3", "fileExtension": "py" },
  ...
]
```

### Submit Code (async)

```
POST /api/v1/student/execute/run
Content-Type: application/json

{
  "language": "python3",
  "sourceCode": "print('Hello, World!')",
  "stdin": ""
}
```

Returns `202 Accepted`:
```json
{ "executionId": "044d92c1-e0cb-4cfd-bcf5-48ba0b25046d" }
```

The `executionId` maps to a Judge0 token and owner user ID stored in Redis (`lms:exec:token:{executionId}`, 5-minute TTL). After 5 minutes the token expires and polling returns 404. A student can poll only their own execution ID.

### Poll Result

```
GET /api/v1/student/execute/{executionId}
```

While running:
```json
{ "status": "RUNNING" }
```

When complete:
```json
{
  "status": "ACCEPTED",
  "stdout": "Hello, World!\n",
  "stderr": null,
  "compileOutput": null,
  "timeMs": 42.0,
  "memoryKb": 8192
}
```

**Status values:** `RUNNING` · `ACCEPTED` · `WRONG_ANSWER` · `TIME_LIMIT_EXCEEDED` · `COMPILE_ERROR` · `RUNTIME_ERROR` · `INTERNAL_ERROR`

---

## Application Configuration

In `application.yml` under `app.judge0`:

| Property | Default | Env var override |
|----------|---------|-----------------|
| `base-url` | `http://localhost:2358` | `JUDGE0_BASE_URL` |
| `auth-token` | _(empty)_ | `JUDGE0_AUTH_TOKEN` |
| `connect-timeout-seconds` | `5` | — |
| `read-timeout-seconds` | `30` | — |
| `practice-time-limit-seconds` | `5` | — |
| `practice-memory-limit-kb` | `131072` | — |
| `practice-exec-rate-limit` | `10` | — |

---

## Redis Key Schema (Practice)

| Key | TTL | Purpose |
|-----|-----|---------|
| `lms:exec:rate:{userId}` | 60 s | Rate limit counter — incremented each submission, 429 after 10 |
| `lms:exec:token:{executionId}` | 5 min | Redis hash mapping frontend `executionId` → Judge0 token + owner user ID |
| `lms:lang:list` | 1 hour | Cached active language list JSON |

---

## Judge0 Status Code Mapping

| Judge0 status ID | Our status |
|-----------------|------------|
| 1, 2 | `RUNNING` |
| 3 | `ACCEPTED` |
| 4 | `WRONG_ANSWER` |
| 5 | `TIME_LIMIT_EXCEEDED` |
| 6 | `COMPILE_ERROR` |
| 7–12 | `RUNTIME_ERROR` |
| 13 | `INTERNAL_ERROR` |

---

## Local Runtime Compatibility

### Quick Matrix

| Host | Runtime | Judge0 code execution |
|------|---------|-----------------------|
| macOS + Docker Desktop | Starts containers, but code execution fails | Not supported for Judge0 CE `isolate` |
| macOS + OrbStack | Starts containers, but current tested setup still exposes cgroup v2 only | Not sufficient for Judge0 CE 1.13.1 on this machine |
| macOS + Colima/QEMU with cgroup v1 | Works | Good fallback |
| Windows + Docker Desktop only | Usually fails like macOS | Not recommended |
| Windows + WSL2 Ubuntu Docker Engine | Works | Recommended |
| Native Linux Docker | Works | Best baseline |

### macOS Docker Desktop Incompatibility

### The Problem

Judge0's `isolate` sandbox creates Linux **cgroup v1** directories for every submission:
```
isolate --init --box-id=N
  → mkdir /sys/fs/cgroup/memory/box-N/   ← FAILS on cgroup v2
```

Docker Desktop on macOS runs a Linux VM using **cgroup v2 unified hierarchy only** — the `/sys/fs/cgroup/memory/` path does not exist. Even with `privileged: true`, mounting cgroup v1 controllers is blocked by the kernel when v2 already claims those controllers.

**Symptom:** All submissions immediately return `INTERNAL_ERROR` (status 13). Worker logs show:
```
Failed to create control group /sys/fs/cgroup/memory/box-N/: No such file or directory
message: "No such file or directory @ rb_sysopen - /box/script.py"
```

This was reproduced locally on this machine with Docker Desktop:
```json
{
  "message": "No such file or directory @ rb_sysopen - /box/script.py",
  "status": { "id": 13, "description": "Internal Error" }
}
```

This is an infrastructure issue — the application code, docker-compose, and Judge0 configuration are all correct.

### macOS: OrbStack Result

[OrbStack](https://orbstack.dev/) is a Docker Desktop replacement and is excellent for normal local containers. It was tested for this project, but the current OrbStack Docker VM still exposed cgroup v2 only inside the Judge0 worker:

```bash
docker exec fuzentrix-judge0-worker sh -lc 'ls /sys/fs/cgroup/memory || true; mount | grep cgroup'
```

Observed result:

```text
ls: cannot access '/sys/fs/cgroup/memory': No such file or directory
cgroup on /sys/fs/cgroup type cgroup2 (...)
```

Judge0 submissions still failed with:

```json
{
  "message": "No such file or directory @ rb_sysopen - /box/script.py",
  "status": { "id": 13, "description": "Internal Error" }
}
```

So do not rely on OrbStack for Judge0 CE 1.13.1 unless a future OrbStack/Judge0 version exposes a compatible cgroup layout.

### macOS Fix: Colima with QEMU

```bash
brew install colima
colima start --cpu 4 --memory 8 --vm-type qemu \
  --extra-args='systemd.unified_cgroup_hierarchy=0'
docker context use colima

cd "/Users/sbadarinath/Desktop/LMS /fuzentrix-backend"
docker compose up -d postgres redis judge0-server judge0-worker
```

If the image is missing in the Colima context, pull it manually:

```bash
docker pull judge0/judge0:1.13.1
```

### Windows Setup

Do not run Judge0 CE directly through Windows Docker Desktop for this LMS setup. Use Docker inside WSL2 Ubuntu so Judge0 runs on a real Linux kernel:

1. Install WSL2 and Ubuntu.
2. Open Ubuntu terminal.
3. Install Docker Engine inside Ubuntu.
4. Clone or mount the LMS repository inside the WSL filesystem.
5. From `fuzentrix-backend`, run:

```bash
docker compose up -d postgres redis judge0-server judge0-worker
curl http://localhost:2358/system_info
```

If submissions return status 13 with `/box/script.py`, the Docker daemon is still not exposing the cgroup layout Judge0 needs.

### Linux / Production Runtime

Native Linux is the cleanest local runtime. In production, use isolated infrastructure: a private Judge0 API, privileged workers only on dedicated nodes, separate queue/datastore if possible, and network policies limiting all traffic.

---

## Local Testing

```bash
# 1. Start the execution dependencies
docker compose up -d postgres redis judge0-server judge0-worker

# 2. Verify Judge0 is reachable
curl http://localhost:2358/system_info

# 3. Verify Judge0 can actually execute code through the worker
SUBMIT_RESPONSE=$(curl -sS -X POST "http://localhost:2358/submissions" \
  -H "Content-Type: application/json" \
  -d '{"language_id":71,"source_code":"print(\"Hello\")","stdin":"","cpu_time_limit":3,"memory_limit":262144}')
TOKEN=$(echo "$SUBMIT_RESPONSE" | sed -E 's/.*"token":"([^"]+)".*/\1/')
sleep 3
curl -sS "http://localhost:2358/submissions/$TOKEN"
```

Expected direct Judge0 result:
```json
{ "stdout": "Hello\n", "status": { "id": 3, "description": "Accepted" } }
```

Then verify through the LMS backend:

```bash
# 4. Login to get a session cookie
curl -s -c /tmp/cookies.txt -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"student1@fuzentrix.com","password":"password123"}'

# 5. Submit code through Spring Boot
TOKEN=$(grep access_token /tmp/cookies.txt | awk '{print $NF}')
RESULT=$(curl -s -X POST http://localhost:8080/api/v1/student/execute/run \
  -H "Content-Type: application/json" \
  -H "Cookie: access_token=$TOKEN" \
  -d '{"language":"python3","sourceCode":"print(\"Hello\")","stdin":""}')
echo $RESULT
EXEC_ID=$(echo $RESULT | grep -o '"executionId":"[^"]*"' | cut -d'"' -f4)

# 6. Poll for result
sleep 3
curl -s "http://localhost:8080/api/v1/student/execute/$EXEC_ID" \
  -H "Cookie: access_token=$TOKEN"
```

Expected final response:
```json
{ "status": "ACCEPTED", "stdout": "Hello\n", "timeMs": 42.0, "memoryKb": 8192 }
```
