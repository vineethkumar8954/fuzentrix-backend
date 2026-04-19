# AI Agent Guidelines for Fuzentrix Backend

Welcome to the internal documentation intended for AI agents (and human developers) contributing to the `fuzentrix-backend`. When writing, refactoring, or reviewing code in this repository, strictly adhere to the rules outlined below.

## 🏗 Tech Stack & Architecture

- **Java**: 21
- **Framework**: Spring Boot 3.5
- **Database**: PostgreSQL 15.17
- **Migrations**: Flyway
- **Authentication**: JWT (Stateless REST) & Spring Security
- **Object Storage**: MinIO (S3 compatible API)
- **Data Access**: Spring Data JPA / Hibernate 6
- **Boilerplate Reduction**: Lombok

The architecture follows a standard tiered **Controller -> Service -> Repository** pattern.

## 🚨 Golden Rules for Agents

### 1. Database Management & Flyway
- **NEVER** rely on Hibernate's `ddl-auto=update` or `create`. The database schema is strictly managed by **Flyway**.
- If a schema change is needed, **always** write a new SQL script in `src/main/resources/db/migration/`. Use the sequential naming convention (e.g., `V<X>__description.sql`).
- The corresponding JPA `@Entity` mapping must perfectly mirror the SQL schema.
- PostgreSQL rules: Prefer `UUID` over integer sequences for primary keys on entities like Users. Prefer `JSONB` for unstructured JSON data. Uses `TIMESTAMP WITH TIME ZONE` for timestamps to map with `OffsetDateTime`.

### 2. JPA & Entities
- Avoid Lombok's `@Data` and `@EqualsAndHashCode` on `@Entity` classes, as they can cause infinite recursion and severe performance issues with lazy loading. Use explicit `@Getter`, `@Setter`, and `@Builder`.
- Strive to use `FetchType.LAZY` for associations (`@OneToMany`, `@ManyToMany`, `@OneToOne`) to avoid N+1 query problems. Only use eager fetching when explicitly necessary or use `JOIN FETCH` in JPQL.
- Maintain Bidirectional mappings where appropriate but keep parent collections up-to-date using helper methods or carefully handled cascades.
- Use `@CreationTimestamp` and `@UpdateTimestamp` alongside `OffsetDateTime` for auditable dates.

### 3. Application Security & IAM
- **NEVER** expose raw passwords, hashes, or overly permissive endpoints.
- Role-Based Access Control (RBAC) relies on `user_roles` and standard Spring Security contexts. Ensure that new controllers have proper `@PreAuthorize()` annotations securing the service layer mapping.
- JWT logic relies on `io.jsonwebtoken` (JJWT). Tokens must have a short lifespan and rely on a strict refresh-token rotation if applicable.

### 4. Code Style & Architecture
- **Dependency Injection**: Use **Constructor Injection** (often via Lombok's `@RequiredArgsConstructor`) instead of field injection (`@Autowired`).
- **RESTful Principles**: Resource endpoints should represent nouns (`/api/v1/courses`), not verbs. Use standard HTTP verbs (`GET`, `POST`, `PUT`, `DELETE`). Differentiate HTTP status codes correctly (`404` vs `400` vs `500`).
- Object Storage: S3 keys are purely referenced in the DB (e.g. `avatar_img_key`). File bytes flow out globally via `MinioService`. Do not store absolute `localhost:9000` URLs in the database to ensure environment portability.
- **DTOs vs Entities**: Do not expose raw Entities in REST Controllers. Always map domain entities to Data Transfer Objects (DTOs) for incoming Requests and outgoing Responses.

## 🤝 Collaboration & Workflow

- Focus entirely on the immediate goal requested by the user, but preserve existing architectural patterns.
- Read through recent Flyway migrations to understand the current persistence state before inferring missing relationships.
- Keep terminal commands specific and deliberate. Avoid auto-running bash loops without understanding the side effects.
