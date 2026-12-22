---
name: clean-arch-java
description: Use when creating, modifying, moving or renaming any Java/Spring backend artifact (entity, value object, aggregate, use case, repository, query, controller, DTO, error, mapper, gateway, configuration); when the user asks for a new endpoint, feature, CRUD or backend change in Java; or mentions clean architecture, DDD, domain, layer, use case or aggregate in a Java project.
---

# Clean Architecture + tactical DDD (Java)

Java 21+, Spring Boot, Maven, JPA. Read this file first, then load the reference for the task.

## Dependency rule

```
bootstrap  ->  infrastructure  ->  application  ->  domain
```

Arrows never reverse.

- `domain` imports only the JDK. No Spring, JPA, Jackson, Lombok or logging framework.
- `application` imports `domain` and the JDK. No Spring, no `@Service`, no `@Transactional`.
- `infrastructure` implements the ports and holds everything from a framework.
- `bootstrap` holds `@SpringBootApplication` and the `@Configuration` classes that wire use cases.

## Packages

Layer first, then feature, with the same feature name in every layer.

```
src/main/java/com/videomax/student/
  domain/
    shared/            DomainException and its categories only
    enrollment/        Enrollment, EnrollmentId, EnrollmentRepository, errors
  application/
    shared/            TransactionRunner, PageRequest, PageResult
    enrollment/        EnrollStudent, CompleteLesson, ListEnrollments,
                       EnrollmentQueries, CourseCatalog (ports)
  infrastructure/
    persistence/enrollment/   JpaEnrollmentRepository, EnrollmentJpaEntity, EnrollmentMapper
    web/enrollment/           EnrollStudentController
    web/                      ApiExceptionHandler, SecurityConfig
    gateway/                  HttpCourseCatalog
    transaction/              SpringTransactionRunner
  bootstrap/           Application, EnrollmentConfig
```

`shared` is closed: add to it only what at least two features need and no feature owns.

## Rules

### Domain
1. Entities are `final class`, private constructor, `create(...)` for new ones and `restore(...)` for rehydration. No setters; mutate through domain verbs (`completeLesson`, `cancel`).
2. Value objects and IDs are `record`s that validate in the compact constructor. One ID type per aggregate (`EnrollmentId`, `StudentId`).
3. Entity equality is by ID. Value equality is by value.
4. No `null` for absence in public returns: use `Optional`. Never `Optional` as a field or parameter.
5. Collections leave the entity as unmodifiable copies.
6. Time comes in as a parameter (`Instant now`). Never `Instant.now()` in the domain.
7. Aggregates reference each other by ID. One repository per aggregate root.
8. Exceptions carry a stable `code`, never an HTTP status.

### Application
9. One use case = one class, one public method `execute(Input): Output`, with `Input`/`Output` as nested records.
10. Constructor injection, `final` fields.
11. Use cases orchestrate: authorize, load, call domain behavior, save. Invariants of one aggregate stay in the domain.
12. Writes use `Repository` (domain, returns aggregates). Reads for screens use `Queries` (application, returns records).
13. Transaction boundary is explicit via the `TransactionRunner` port, only around the database work. No remote calls inside it.
14. `actorId` in `Input` for authenticated operations; ownership and role checks happen here.
15. An entity never leaves the use case.

### Infrastructure
16. JPA entities are separate classes from domain entities, joined by a mapper.
17. Controllers: one per use case, `@Valid` request record, call, respond. No `try/catch`, no business `if`.
18. One `@RestControllerAdvice` maps exception categories to status and `ProblemDetail`.
19. Uniqueness is guaranteed by a database constraint; a prior lookup only improves the message.
20. Configuration is read through `@ConfigurationProperties` records, only in `infrastructure`/`bootstrap`.

## Naming

| Artifact | Name |
|---|---|
| Use case | `EnrollStudent` (verb + noun, no suffix) |
| Repository port / adapter | `EnrollmentRepository` / `JpaEnrollmentRepository` |
| Queries port / adapter | `EnrollmentQueries` / `JpaEnrollmentQueries` |
| External port / adapter | `CourseCatalog` / `HttpCourseCatalog` |
| JPA entity | `EnrollmentJpaEntity` |
| Controller | `EnrollStudentController` |
| Web DTO | `EnrollStudentRequest`, `EnrollmentResponse` |
| Exception | `EnrollmentNotFoundException` |

No `I` prefix, no `Impl` suffix, no `*Service` in `application`.

## Before declaring done

1. `./mvnw verify` passes, including `ArchitectureTest` (copy from `templates/` if missing).
2. New behavior has a test.
3. Never skip with `-DskipTests` or weaken an ArchUnit rule to make the build pass; ask the user if a rule looks wrong.

## References

| Load | When |
|---|---|
| `references/domain.md` | entities, value objects, aggregates, exceptions, events |
| `references/application.md` | use cases, ports, transactions, authorization, pagination |
| `references/infrastructure.md` | JPA, controllers, errors, security, wiring |
| `references/anti-patterns.md` | before any non-trivial structural change |
| `references/testing.md` | writing tests and fakes |
