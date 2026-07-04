# fuzentrix-backend

This is the backend for the Fuzentrix EdTech platform, built with **Spring Boot 3**, **PostgreSQL**, and **MinIO** for object storage. It relies on **Flyway** for automated database schema migrations.

---

## 🛠 Prerequisites

Before starting, ensure you have the following installed on your machine:
- **Java 21** or higher
- **Maven**
- **Docker** and **Docker Compose**
- *(Optional)* Database client like DBeaver or pgAdmin (for easily inspecting data)

---

## 🚀 Local Setup Instructions

### 1. Start Infrastructure Dependencies
The local environment utilizes Docker Compose to easily spin up dependencies without having to manually install PostgreSQL, MinIO, Redis, and a local SMTP catcher on your machine.

Run the following command from the root of the project:
```bash
docker-compose up -d
```
*(If you run into previous volume caching issues, run `docker-compose down -v` to clear old Postgres data, then `up -d` again).*

This will start:
- **PostgreSQL 15** on port `5432`
- **MinIO Server** on port `9000` (API) and `9001` (Console)
- **Redis 7** on port `6379`
- **Mailpit SMTP** on port `1025`
- **Mailpit UI** on port `8025`
- **Judge0 CE Server** on port `2358` (code execution API)
- **Judge0 CE Worker** (background sandbox runner, no port)

> **Code terminal runtime warning:** Docker Desktop can start the Judge0 containers on macOS/Windows, but code execution returns Judge0 status 13 because the sandbox needs Linux cgroup v1/hybrid behavior. OrbStack was also tested and still exposed cgroup v2 only for this Judge0 version. Use Colima/QEMU with cgroup v1 on macOS, or Docker Engine inside WSL2 Ubuntu on Windows. See [JUDGE0_SETUP.md](JUDGE0_SETUP.md) for the tested setup and smoke-test commands.

### 2. Run the Spring Boot Application
Once the infrastructure is up, simply start the Spring application:

```bash
mvn spring-boot:run
```

For local OTP development, prefer the local profile:
```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

> **Note on Database Migrations (Flyway):** You do NOT need to create tables manually. When the Spring Boot application boots up for the first time, Flyway will automatically execute the schema migrations.

### 3. Local OTP Testing
The OTP signup flow now depends on:
- PostgreSQL
- Redis
- SMTP delivery

For local testing, you do not need any alternate mail client and you do not need to install Redis separately on your machine.
Both are provided by Docker Compose.

Use this workflow:
1. Start Docker Compose.
2. Run the backend with the `local` profile.
3. Call `POST /api/auth/signup/request-otp`.
4. Read the OTP from the Mailpit UI at [http://localhost:8025](http://localhost:8025)
5. Call `POST /api/auth/signup/verify-otp`.
6. Call `POST /api/auth/signup/complete`.

Local defaults:
- Redis: `localhost:6379`
- SMTP: `localhost:1025`
- Mail UI: `http://localhost:8025`

Important:
- OTPs are not logged by the backend
- use Mailpit as the local OTP inbox for verification
- production uses the ZeptoMail API; SMTP is kept only for local Mailpit-based development

---

## 🧭 Navigating the Local Environment

After everything is running, here is how you can interact with the different pieces of the architecture:

### 🐘 PostgreSQL Database
- **Host**: `localhost`
- **Port**: `5432`
- **Database**: `fuzentrix_db`
- **Username**: `fuzentrix`
- **Password**: `fuzentrix@pass`
> Connect with DBeaver, pgAdmin, or 
run `docker exec -it fuzentrix-postgres psql -U fuzentrix -d fuzentrix_db`

### 🪣 MinIO (Object Storage)
The system is configured to emulate AWS S3 storage under a single local bucket (`fuzentrix`). Paths and directories inside the bucket are handled virtually by the `MinioService.java`.
- **MinIO Web Console UI**: Open [http://localhost:9001](http://localhost:9001) in your browser.
- **Access Key / Username**: `minio`
- **Secret Key / Password**: `minio123`

### 🔌 API Backend
The application runs locally on port 8080.
- **Base URL**: `http://localhost:8080`

### 🧾 Mailpit (Local OTP Inbox)
- **Web UI**: [http://localhost:8025](http://localhost:8025)
- **SMTP Host**: `localhost`
- **SMTP Port**: `1025`

### ⚡ Redis
- **Host**: `localhost`
- **Port**: `6379`
