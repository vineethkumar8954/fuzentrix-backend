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
- **Shared infrastructure** — Judge0 reuses the existing PostgreSQL (`judge0` DB) and Redis (DB index 1), no extra containers needed in production
- **Ephemeral** — no submission history stored; execution tokens expire from Redis after 5 minutes
- **Rate limiting** — 10 executions per user per minute enforced in Redis before hitting Judge0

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

COUNT_OF_WORKERS=4            # number of parallel sandbox processes
CPU_TIME_LIMIT=5              # seconds
WALL_TIME_LIMIT=10            # seconds
MEMORY_LIMIT=131072           # kilobytes (= 128 MB)
MAX_STDOUT_LENGTH=65536       # bytes
ENABLE_BATCHED_SUBMISSIONS=true
ENABLE_WAIT_RESULT=true
AUTH_TOKEN=                   # empty = no auth required locally
```

---

## Supported Languages

Seeded by Flyway migration `V26__extend_coding_tasks_add_languages.sql` into the `coding_languages` table:

| Language | Identifier | Judge0 ID | Time Limit | Memory |
|----------|------------|-----------|------------|--------|
| Python 3 | `python3` | 71 | 3 s | 256 MB |
| JavaScript (Node.js) | `nodejs` | 63 | 3 s | 256 MB |
| Java | `java21` | 62 | 5 s | 512 MB |
| C (GCC) | `c_gcc` | 50 | 3 s | 256 MB |
| C++17 | `cpp17` | 54 | 3 s | 256 MB |
| Go | `golang` | 60 | 3 s | 256 MB |
| Rust | `rust` | 73 | 5 s | 256 MB |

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

The `executionId` maps to a Judge0 token stored in Redis (`lms:exec:token:{executionId}`, 5-minute TTL). After 5 minutes the token expires and polling returns 404.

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
| `lms:exec:token:{executionId}` | 5 min | Maps frontend `executionId` → Judge0 token |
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

## macOS Docker Desktop Incompatibility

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

This is an infrastructure issue — the application code, docker-compose, and Judge0 configuration are all correct.

### Fix: OrbStack (recommended)

[OrbStack](https://orbstack.dev/) is a Docker Desktop replacement that runs a Linux VM in cgroup v1/v2 hybrid mode by default:

```bash
brew install orbstack
# Restart your terminal — Docker context switches to OrbStack automatically
docker compose up -d
```

No changes to `docker-compose.yml` or `judge0.conf` needed. OrbStack exposes `/sys/fs/cgroup/memory/` inside containers and Judge0 works correctly.

### Alternative: Colima with QEMU

```bash
brew install colima
colima start --cpu 4 --memory 8 --vm-type qemu \
  --extra-args='systemd.unified_cgroup_hierarchy=0'
docker compose up -d
```

### Linux / Production

This issue does not exist on Linux. cgroup v1 is available and `privileged: true` is sufficient.

---

## Local Testing

```bash
# 1. Start all containers
docker compose up -d

# 2. Verify Judge0 is reachable
curl http://localhost:2358/system_info

# 3. Login to get a session cookie
curl -s -c /tmp/cookies.txt -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"student1@fuzentrix.com","password":"password123"}'

# 4. Submit code
TOKEN=$(grep access_token /tmp/cookies.txt | awk '{print $NF}')
RESULT=$(curl -s -X POST http://localhost:8080/api/v1/student/execute/run \
  -H "Content-Type: application/json" \
  -H "Cookie: access_token=$TOKEN" \
  -d '{"language":"python3","sourceCode":"print(\"Hello\")","stdin":""}')
echo $RESULT
EXEC_ID=$(echo $RESULT | grep -o '"executionId":"[^"]*"' | cut -d'"' -f4)

# 5. Poll for result
sleep 3
curl -s "http://localhost:8080/api/v1/student/execute/$EXEC_ID" \
  -H "Cookie: access_token=$TOKEN"
```

Expected final response:
```json
{ "status": "ACCEPTED", "stdout": "Hello\n", "timeMs": 42.0, "memoryKb": 8192 }
```
