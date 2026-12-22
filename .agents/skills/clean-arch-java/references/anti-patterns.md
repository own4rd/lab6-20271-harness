# Anti-patterns

| Smell | Why it hurts | Fix |
|---|---|---|
| `@Entity` on a domain class | Schema drives the model | Separate JPA entity + mapper |
| Lombok `@Data`/`@Setter` on an entity | Public mutation, invariants bypassed | Domain verbs, explicit accessors |
| `@Service`/`@Transactional` in `application` | Framework leaks inward | `@Bean` wiring, `TransactionRunner` |
| `FooService` with many methods | Unrelated reasons to change | One class per use case |
| `Foo` interface + `FooImpl` with no second use | Noise | Interface only for ports |
| Spring Data interface used by a use case | Persistence API leaks inward | Domain port; Spring Data stays inside the adapter |
| `findByStatusAndDateOrderBy...` on a domain repository | Write port doing reads | `Queries` |
| Listing through aggregates | Loads what nobody uses, N+1 | Projection in `Queries` |
| Returning a domain or JPA entity from a controller | Leaks fields, lazy-loading errors | Response record |
| `if (enrollment.status() == ...)` in a use case | Anemic domain | Method on the entity |
| Mapper calling `create` | New ID on every read | `restore` |
| `Instant.now()` in domain | Untestable | Pass the time in |
| `UUID` for every ID in domain signatures | Swapped arguments compile | Typed ID records |
| `try/catch` in a controller | Scattered error mapping | `@RestControllerAdvice` |
| HTTP status inside an exception | Domain knows the web | Category, mapped in the advice |
| `actorId` or role read from the body | Anyone impersonates anyone | Token claims |
| Check-then-insert with no constraint | Race creates duplicates | Unique index |
| `catch (Exception e) {}` | Hides real failures | Let it propagate |
| HTTP call inside a transaction | Holds connections and locks | Call before or after |
| Field `@Autowired` | Hidden dependencies | Constructor |
| `shared`/`utils` growing | Junk drawer | Put it in the feature that owns it |
| In-memory fake in `src/main` | Test code ships to production | `src/test` |
