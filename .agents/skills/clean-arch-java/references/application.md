# Application

## Ports

```java
package com.videomax.student.application.shared;

import java.util.function.Supplier;

public interface TransactionRunner {
    <T> T run(Supplier<T> work);
}
```

```java
package com.videomax.student.application.shared;

public record PageRequest(int page, int size) {
    public PageRequest {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Invalid page request");
        }
    }
}
```

```java
package com.videomax.student.application.shared;

import java.util.List;

public record PageResult<T>(List<T> items, int page, int size, long total) {
}
```

```java
package com.videomax.student.application.enrollment;

import com.videomax.student.domain.enrollment.CourseId;

public interface CourseCatalog {
    boolean isPublished(CourseId courseId);
}
```

## Command use case

```java
package com.videomax.student.application.enrollment;

import com.videomax.student.application.shared.TransactionRunner;
import com.videomax.student.domain.enrollment.AlreadyEnrolledException;
import com.videomax.student.domain.enrollment.CourseId;
import com.videomax.student.domain.enrollment.Enrollment;
import com.videomax.student.domain.enrollment.EnrollmentRepository;
import com.videomax.student.domain.enrollment.StudentId;
import java.time.Clock;
import java.util.UUID;

public final class EnrollStudent {
    public record Input(UUID actorId, UUID courseId) {}

    public record Output(UUID enrollmentId) {}

    private final EnrollmentRepository enrollments;
    private final CourseCatalog catalog;
    private final TransactionRunner transaction;
    private final Clock clock;

    public EnrollStudent(EnrollmentRepository enrollments, CourseCatalog catalog,
                         TransactionRunner transaction, Clock clock) {
        this.enrollments = enrollments;
        this.catalog = catalog;
        this.transaction = transaction;
        this.clock = clock;
    }

    public Output execute(Input input) {
        var studentId = new StudentId(input.actorId());
        var courseId = new CourseId(input.courseId());

        // remote call stays outside the transaction
        if (!catalog.isPublished(courseId)) {
            throw new CourseUnavailableException(courseId);
        }

        return transaction.run(() -> {
            if (enrollments.existsActive(studentId, courseId)) {
                throw new AlreadyEnrolledException();
            }
            var enrollment = Enrollment.create(studentId, courseId, clock.instant());
            enrollments.save(enrollment);
            return new Output(enrollment.id().value());
        });
    }
}
```

```java
package com.videomax.student.application.enrollment;

import com.videomax.student.domain.enrollment.CourseId;
import com.videomax.student.domain.shared.NotFoundException;

public final class CourseUnavailableException extends NotFoundException {
    public CourseUnavailableException(CourseId id) {
        super("COURSE_UNAVAILABLE", "Course not available: " + id.value());
    }
}
```

## Authorization

The controller takes the actor from the verified token, never from the request body. The use case checks ownership after loading.

```java
package com.videomax.student.application.enrollment;

import com.videomax.student.application.shared.TransactionRunner;
import com.videomax.student.domain.enrollment.EnrollmentId;
import com.videomax.student.domain.enrollment.EnrollmentNotFoundException;
import com.videomax.student.domain.enrollment.EnrollmentRepository;
import com.videomax.student.domain.enrollment.LessonId;
import com.videomax.student.domain.enrollment.StudentId;
import java.util.UUID;

public final class CompleteLesson {
    public record Input(UUID actorId, UUID enrollmentId, UUID lessonId) {}

    private final EnrollmentRepository enrollments;
    private final TransactionRunner transaction;

    public CompleteLesson(EnrollmentRepository enrollments, TransactionRunner transaction) {
        this.enrollments = enrollments;
        this.transaction = transaction;
    }

    public Void execute(Input input) {
        return transaction.run(() -> {
            var id = new EnrollmentId(input.enrollmentId());
            var actor = new StudentId(input.actorId());
            // same answer for "missing" and "not yours": do not leak existence
            var enrollment = enrollments.findById(id)
                    .filter(found -> found.studentId().equals(actor))
                    .orElseThrow(() -> new EnrollmentNotFoundException(id));
            enrollment.completeLesson(new LessonId(input.lessonId()));
            enrollments.save(enrollment);
            return null;
        });
    }
}
```

A real implementation must also ask the catalog whether the lesson belongs to the course.

Use `ForbiddenException` when the caller may know the resource exists (role checks).

## Query use case

```java
package com.videomax.student.application.enrollment;

import com.videomax.student.application.shared.PageRequest;
import com.videomax.student.application.shared.PageResult;
import java.time.Instant;
import java.util.UUID;

public interface EnrollmentQueries {
    record Item(UUID enrollmentId, UUID courseId, String status, Instant enrolledAt) {}

    PageResult<Item> byStudent(UUID studentId, PageRequest page);
}
```

```java
package com.videomax.student.application.enrollment;

import com.videomax.student.application.shared.PageRequest;
import com.videomax.student.application.shared.PageResult;
import java.util.UUID;

public final class ListEnrollments {
    public record Input(UUID actorId, int page, int size) {}

    private final EnrollmentQueries queries;

    public ListEnrollments(EnrollmentQueries queries) {
        this.queries = queries;
    }

    public PageResult<EnrollmentQueries.Item> execute(Input input) {
        return queries.byStudent(input.actorId(), new PageRequest(input.page(), input.size()));
    }
}
```

## Cross-feature flows

Put the use case in the feature of the main aggregate it changes. Another feature is reached through its repository or a port, never by one use case calling another.
