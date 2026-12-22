# Domain

## Exceptions (`domain/shared`)

```java
package com.videomax.student.domain.shared;

public abstract class DomainException extends RuntimeException {
    private final String code;

    protected DomainException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
```

```java
package com.videomax.student.domain.shared;

public abstract class NotFoundException extends DomainException {
    protected NotFoundException(String code, String message) {
        super(code, message);
    }
}
```

```java
package com.videomax.student.domain.shared;

public abstract class ConflictException extends DomainException {
    protected ConflictException(String code, String message) {
        super(code, message);
    }
}
```

```java
package com.videomax.student.domain.shared;

public final class ForbiddenException extends DomainException {
    public ForbiddenException(String message) {
        super("FORBIDDEN", message);
    }
}
```

One file per exception (Java requires it for public classes):

```java
package com.videomax.student.domain.enrollment;

import com.videomax.student.domain.shared.ConflictException;

public final class EnrollmentNotActiveException extends ConflictException {
    public EnrollmentNotActiveException(EnrollmentId id) {
        super("ENROLLMENT_NOT_ACTIVE", "Enrollment is not active: " + id.value());
    }
}
```

```java
package com.videomax.student.domain.enrollment;

import com.videomax.student.domain.shared.ConflictException;

public final class AlreadyEnrolledException extends ConflictException {
    public AlreadyEnrolledException() {
        super("ALREADY_ENROLLED", "Student is already enrolled in this course");
    }
}
```

```java
package com.videomax.student.domain.enrollment;

import com.videomax.student.domain.shared.NotFoundException;

public final class EnrollmentNotFoundException extends NotFoundException {
    public EnrollmentNotFoundException(EnrollmentId id) {
        super("ENROLLMENT_NOT_FOUND", "Enrollment not found: " + id.value());
    }
}
```

## IDs and value objects

```java
package com.videomax.student.domain.enrollment;

import java.util.Objects;
import java.util.UUID;

public record EnrollmentId(UUID value) {
    public EnrollmentId {
        Objects.requireNonNull(value);
    }

    public static EnrollmentId generate() {
        return new EnrollmentId(UUID.randomUUID());
    }
}
```

`StudentId`, `CourseId` and `LessonId` follow the same shape, one file each.

A record has a public constructor, so validation goes in the compact constructor, where no caller can skip it. `IllegalArgumentException` is for programmer errors; a rule the user can break throws a `DomainException`.

## Aggregate

```java
package com.videomax.student.domain.enrollment;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

public final class Enrollment {
    public enum Status { ACTIVE, CANCELLED }

    private final EnrollmentId id;
    private final StudentId studentId;
    private final CourseId courseId;
    private final Instant enrolledAt;
    private final Set<LessonId> completedLessons;
    private Status status;

    private Enrollment(EnrollmentId id, StudentId studentId, CourseId courseId,
                       Status status, Set<LessonId> completedLessons, Instant enrolledAt) {
        this.id = Objects.requireNonNull(id);
        this.studentId = Objects.requireNonNull(studentId);
        this.courseId = Objects.requireNonNull(courseId);
        this.status = Objects.requireNonNull(status);
        this.completedLessons = new HashSet<>(completedLessons);
        this.enrolledAt = Objects.requireNonNull(enrolledAt);
    }

    public static Enrollment create(StudentId studentId, CourseId courseId, Instant now) {
        return new Enrollment(EnrollmentId.generate(), studentId, courseId,
                Status.ACTIVE, Set.of(), now);
    }

    /** Only for persistence adapters. */
    public static Enrollment restore(EnrollmentId id, StudentId studentId, CourseId courseId,
                                     Status status, Set<LessonId> completedLessons, Instant enrolledAt) {
        return new Enrollment(id, studentId, courseId, status, completedLessons, enrolledAt);
    }

    public void completeLesson(LessonId lessonId) {
        requireActive();
        completedLessons.add(lessonId);
    }

    public void cancel() {
        requireActive();
        status = Status.CANCELLED;
    }

    private void requireActive() {
        if (status != Status.ACTIVE) {
            throw new EnrollmentNotActiveException(id);
        }
    }

    public EnrollmentId id() { return id; }
    public StudentId studentId() { return studentId; }
    public CourseId courseId() { return courseId; }
    public Status status() { return status; }
    public Instant enrolledAt() { return enrolledAt; }
    public Set<LessonId> completedLessons() { return Set.copyOf(completedLessons); }

    @Override
    public boolean equals(Object other) {
        return other instanceof Enrollment enrollment && id.equals(enrollment.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
```

## Repository port

Only what writes need. Listings belong in `Queries`.

```java
package com.videomax.student.domain.enrollment;

import java.util.Optional;

public interface EnrollmentRepository {
    Optional<Enrollment> findById(EnrollmentId id);

    boolean existsActive(StudentId studentId, CourseId courseId);

    void save(Enrollment enrollment);
}
```

Add `delete` only when the domain actually deletes.

## Aggregate boundaries

Ask whether an invariant needs both objects consistent at the moment of a change. Yes: one aggregate. No: two, linked by ID. Prefer small ones. Course and lesson authoring belong to another context; this one only knows their IDs.

## Domain events (opt-in)

Use only when a reaction is a separate concern. An event is a past-tense record with IDs (`LessonCompleted(EnrollmentId, LessonId, Instant)`). The use case publishes it through an `EventPublisher` port; the adapter delivers after commit (`@TransactionalEventListener(phase = AFTER_COMMIT)`, publishing inside the transaction). An after-commit listener can be lost on a crash: if loss is unacceptable, use an outbox table.
