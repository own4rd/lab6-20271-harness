# Infrastructure

## Persistence

```java
package com.videomax.student.infrastructure.persistence.enrollment;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "enrollment")
class EnrollmentJpaEntity {
    @Id UUID id;
    @Column(nullable = false) UUID studentId;
    @Column(nullable = false) UUID courseId;
    @Column(nullable = false) String status;
    @Column(nullable = false) Instant enrolledAt;

    @ElementCollection
    @CollectionTable(name = "completed_lesson", joinColumns = @JoinColumn(name = "enrollment_id"))
    @Column(name = "lesson_id")
    Set<UUID> completedLessons = new HashSet<>();

    @Version Long version;
}
```

`@Version` gives optimistic locking. The adapter loads the managed row and updates it, so the version survives. Building a new JPA entity on every save would break it.

```java
package com.videomax.student.infrastructure.persistence.enrollment;

import com.videomax.student.domain.enrollment.CourseId;
import com.videomax.student.domain.enrollment.Enrollment;
import com.videomax.student.domain.enrollment.EnrollmentId;
import com.videomax.student.domain.enrollment.LessonId;
import com.videomax.student.domain.enrollment.StudentId;
import java.util.stream.Collectors;

final class EnrollmentMapper {
    private EnrollmentMapper() {}

    static Enrollment toDomain(EnrollmentJpaEntity row) {
        return Enrollment.restore(
                new EnrollmentId(row.id),
                new StudentId(row.studentId),
                new CourseId(row.courseId),
                Enrollment.Status.valueOf(row.status),
                row.completedLessons.stream().map(LessonId::new).collect(Collectors.toSet()),
                row.enrolledAt);
    }

    static void copy(Enrollment source, EnrollmentJpaEntity row) {
        row.id = source.id().value();
        row.studentId = source.studentId().value();
        row.courseId = source.courseId().value();
        row.status = source.status().name();
        row.enrolledAt = source.enrolledAt();
        row.completedLessons.clear();
        source.completedLessons().forEach(lesson -> row.completedLessons.add(lesson.value()));
    }
}
```

```java
package com.videomax.student.infrastructure.persistence.enrollment;

import com.videomax.student.domain.enrollment.CourseId;
import com.videomax.student.domain.enrollment.Enrollment;
import com.videomax.student.domain.enrollment.EnrollmentId;
import com.videomax.student.domain.enrollment.EnrollmentRepository;
import com.videomax.student.domain.enrollment.StudentId;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
class JpaEnrollmentRepository implements EnrollmentRepository {
    private final EntityManager entityManager;

    JpaEnrollmentRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<Enrollment> findById(EnrollmentId id) {
        return Optional.ofNullable(entityManager.find(EnrollmentJpaEntity.class, id.value()))
                .map(EnrollmentMapper::toDomain);
    }

    @Override
    public boolean existsActive(StudentId studentId, CourseId courseId) {
        return entityManager.createQuery("""
                select count(e) from EnrollmentJpaEntity e
                where e.studentId = :student and e.courseId = :course and e.status = 'ACTIVE'
                """, Long.class)
                .setParameter("student", studentId.value())
                .setParameter("course", courseId.value())
                .getSingleResult() > 0;
    }

    @Override
    public void save(Enrollment enrollment) {
        var row = entityManager.find(EnrollmentJpaEntity.class, enrollment.id().value());
        if (row == null) {
            row = new EnrollmentJpaEntity();
            EnrollmentMapper.copy(enrollment, row);
            entityManager.persist(row);
        } else {
            EnrollmentMapper.copy(enrollment, row);
        }
    }
}
```

The schema is owned by migrations (Flyway), with `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.open-in-view=false`. The "one active enrollment" rule needs a constraint, because two concurrent requests both pass `existsActive`:

```sql
create unique index enrollment_active_uk
    on enrollment (student_id, course_id) where status = 'ACTIVE';
```

(PostgreSQL syntax.) Translate that constraint's violation to `AlreadyEnrolledException`, or a 409 in the advice. Do not map every `DataIntegrityViolationException` to 409: other violations are bugs.

`JpaEnrollmentQueries` implements the queries port with JPQL constructor expressions or projections. It does not load aggregates.

## Transaction

```java
package com.videomax.student.infrastructure.transaction;

import com.videomax.student.application.shared.TransactionRunner;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class SpringTransactionRunner implements TransactionRunner {
    private final TransactionTemplate template;

    SpringTransactionRunner(TransactionTemplate template) {
        this.template = template;
    }

    @Override
    public <T> T run(Supplier<T> work) {
        return template.execute(status -> work.get());
    }
}
```

## Controller

```java
package com.videomax.student.infrastructure.web.enrollment;

import com.videomax.student.application.enrollment.EnrollStudent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class EnrollStudentController {
    record Request(@NotNull UUID courseId) {}

    record Response(UUID enrollmentId) {}

    private final EnrollStudent enrollStudent;

    EnrollStudentController(EnrollStudent enrollStudent) {
        this.enrollStudent = enrollStudent;
    }

    @PostMapping("/enrollments")
    @ResponseStatus(HttpStatus.CREATED)
    Response handle(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Request request) {
        var output = enrollStudent.execute(new EnrollStudent.Input(
                UUID.fromString(jwt.getSubject()), request.courseId()));
        return new Response(output.enrollmentId());
    }
}
```

Nested `Request`/`Response` are fine for one controller. Name them `EnrollStudentRequest` in their own files once shared or large.

## Errors

```java
package com.videomax.student.infrastructure.web;

import com.videomax.student.domain.shared.ConflictException;
import com.videomax.student.domain.shared.DomainException;
import com.videomax.student.domain.shared.ForbiddenException;
import com.videomax.student.domain.shared.NotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    @ExceptionHandler(DomainException.class)
    ProblemDetail handle(DomainException exception) {
        var status = switch (exception) {
            case NotFoundException ignored -> HttpStatus.NOT_FOUND;
            case ConflictException ignored -> HttpStatus.CONFLICT;
            case ForbiddenException ignored -> HttpStatus.FORBIDDEN;
            default -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
        var problem = ProblemDetail.forStatusAndDetail(status, exception.getMessage());
        problem.setProperty("code", exception.code());
        return problem;
    }
}
```

Extending `ResponseEntityExceptionHandler` keeps validation errors at 400. Never add an `Exception.class` handler that echoes the message.

## Security

Spring Security as an OAuth2 resource server: stateless, deny by default, public routes listed explicitly. Authentication lives here; ownership lives in the use case. The Next.js BFF keeps the session cookie and forwards the token.

## Wiring

```java
package com.videomax.student.bootstrap;

import com.videomax.student.application.enrollment.CourseCatalog;
import com.videomax.student.application.enrollment.EnrollStudent;
import com.videomax.student.application.shared.TransactionRunner;
import com.videomax.student.domain.enrollment.EnrollmentRepository;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class EnrollmentConfig {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    EnrollStudent enrollStudent(EnrollmentRepository enrollments, CourseCatalog catalog,
                                TransactionRunner transaction, Clock clock) {
        return new EnrollStudent(enrollments, catalog, transaction, clock);
    }
}
```

`Application` sits in `bootstrap`, so it needs `@SpringBootApplication(scanBasePackages = "com.videomax.student")`, plus `@EntityScan` pointing at `infrastructure.persistence`. Move `Clock` to its own config once a second feature needs it.
