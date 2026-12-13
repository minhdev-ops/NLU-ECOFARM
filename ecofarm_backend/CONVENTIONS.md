# EcoFarm Backend Conventions

Reference sheet for the Jakarta EE 10 backend. Layer-first architecture with module-local DTOs. Keep it short; prefer existing patterns over new ones.

## Stack

- Jakarta EE 11 (CDI, REST, Persistence, Bean Validation, Transactions, Security), `jakarta.*` imports only
- PostgreSQL via JPA / Hibernate
- Lombok, MicroProfile OpenAPI, Config
- Liquibase changelogs under `src/main/resources/db/`
- Maven WAR; runs on Payara / WildFly

## Package Layout

```
jakarta.ecofarm_backend/
├── ApplicationConfig.java
├── config/                     # CORS, security, OpenAPI, mail, blockchain, env
├── common/
│   ├── annotation/             # @DatabaseTransactional, @RequireRoles (+ interceptor/)
│   ├── constant/
│   ├── dto/
│   │   ├── request/            # shared/cross-module request DTOs (rare)
│   │   └── response/           # BaseResponse + shared envelopes/pagination
│   ├── enums/
│   ├── exception/
│   └── util/
├── infrastructure/
│   ├── cors/
│   ├── handle_exception/       # JAX-RS ExceptionMapper classes
│   ├── interceptor/
│   ├── logging/
│   ├── persistence/
│   │   ├── entity/             # ALL JPA entities
│   │   └── repository/         # repository interfaces
│   │       └── impl/           # repository implementations
│   ├── security/
│   └── service/                # service interfaces (*Service.java)
│       └── impl/               # service implementations
└── modules/
    └── <module>/
        ├── <Module>Resource.java
        ├── dto/                  # module-local request/response DTOs
        └── facade/
            ├── <Module>Facade.java
            └── impl/
                └── <Module>FacadeImpl.java
```

## Request Flow

```
Resource → Facade → Service → Repository → JPA → PostgreSQL
```

- **Resource**: HTTP only — routing, status codes, headers, response wrapping. No business logic.
- **Facade**: orchestrates a use case; combines services, maps DTOs, applies validation/authorization. Lives per module.
- **Service**: business logic; the transaction boundary.
- **Repository**: persistence access only.

## Composition Rules

- **One service per repository**: each service wraps exactly one repository. Cross-entity operations go in facades.
- **Services don't inject other services**: if ServiceA needs ServiceB, that logic belongs in a facade.
- **Facades orchestrate**: coordinate multiple services, apply business rules spanning entities, map DTOs ↔ entities.
- **Facades do DTO mapping**: entities never leave the service layer; facades convert to request/response DTOs.
- **Resources are thin**: only HTTP concerns (routing, status codes, headers, `BaseResponse` wrapping). Delegate to facade immediately.
- **Repositories are data-only**: no join fetch, no `@EntityGraph`, no DTO projection building. Return entities or primitives; let services/facades handle composition.
- **Services are transaction boundaries**: mark mutating operations `@Transactional` (or `@DatabaseTransactional`).

Facades enforce the single-responsibility principle: services own their entity, facades own the use case.

## Placement Rules

| Concern | Location |
|---|---|
| REST endpoint | `modules/<module>/<Module>Resource.java` |
| Use-case orchestration | `modules/<module>/facade/<Module>Facade.java` + `facade/impl/<Module>FacadeImpl.java` |
| Request DTO | `modules/<module>/dto/` |
| Response DTO | `modules/<module>/dto/` |
| Shared DTO / envelope | `common/dto/` |
| JPA entity | `infrastructure/persistence/entity/` |
| Repository interface | `infrastructure/persistence/repository/` |
| Repository implementation | `infrastructure/persistence/repository/impl/` |
| Service interface | `infrastructure/service/` |
| Service implementation | `infrastructure/service/impl/` |
| Exception mapper | `infrastructure/handle_exception/` |

Rules:

- `modules/<module>/` holds the REST Resource, `dto/`, and `facade/` + `facade/impl/`. No `entity`, `repository`, or `service` packages inside a module.
- Request/response DTOs live in the owning module's `dto/` package. Only cross-module shared types (`BaseResponse`, pagination, base criteria) live in `common/dto/`.
- DTOs are module-owned: another module must not import them; go through that module's facade.
- Every repository interface has a matching implementation under `repository/impl` (1:1).
- Entities are never exposed through the API. Map to DTOs at the facade.
- Jakarta Bean Validation annotations go on request DTOs.

## Naming

| Kind | Convention | Example |
|---|---|---|
| Packages | lowercase | `greenhouses`, `persistence` |
| Classes / interfaces | PascalCase | `GreenhouseService`, `BatchFacade` |
| Methods | camelCase | `findById` |
| Constants | UPPER_SNAKE_CASE | `MAX_PAGE_SIZE` |
| DB columns / tables | snake_case | `create_at`, `is_active` |
| Request DTO | `*Request` | `LoginRequest` |
| Response DTO | `*Response` | `BatchDetailResponse` |
| Query criteria DTO | `*Criteria` | `AuditLogCriteria` |
| Query params DTO | `*Param` | `AuditLogParam` |
| Service impl | `*ServiceImpl` | `UserServiceImpl` |
| Facade impl | `*FacadeImpl` | `AuthFacadeImpl` |
| Repository impl | `*RepositoryImpl` | `UserRepositoryImpl` |
| REST endpoint | `/api/v1/<plural-noun>` | `/api/v1/greenhouses` |

## API Response Envelope

`common/dto/response/BaseResponse.java` is the single envelope:

```json
{ "isSuccess": true, "data": { } }
```

Generic `BaseResponse<T>` with two fields: `data` (payload) and `isSuccess` (Boolean). Build via `BaseResponse.build(data)` or `BaseResponse.build(data, isSuccess)`. Errors map to `ExceptionResponse` through the `handle_exception` mappers. Nest any message/status fields inside `data`; do not add top-level fields.

## Imports

- `jakarta.*` only. Never `javax.*`.
- Jakarta EE 10 needs a Java 11+ runtime although the POM targets Java 8.

## Database Migrations

- Change files in `src/main/resources/db/changes/`.
- Use ordered, descriptive filenames (`NNN-topic.sql`).
- One logical change per file.
- Never edit a changelog that has already been deployed. Add a new one.

## Tests

Tests live under `src/test/java/jakarta/ecofarm_backend/` in the same package as the class they cover. There is no `unit/`, `integration/`, or `resource/` split.

| Package | Covers |
|---|---|
| `common/…` | annotations, enums, utils |
| `infrastructure/…` | security, service implementations |
| `modules/<module>/…` | module facades and logic |
| `support/` | shared helpers (`TestDoubles`) |

Name tests `*Test` and write them with JUnit 5.

## Principles

1. Layer-first: put code where its layer lives, not where its feature lives.
2. Module-local DTOs: each module owns its request/response shapes; only shared envelopes live in `common/dto`.
3. Thin resources, orchestrated facades, transaction-bounded services.
4. DTOs at the API edge, never entities.
5. Validate at the boundary with Bean Validation; fail with the shared exception types.
