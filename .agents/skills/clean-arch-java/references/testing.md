# Testing

| Target | Kind | Tools |
|---|---|---|
| domain | unit, no mocks | JUnit 5, AssertJ |
| use case | unit with fakes of the ports | JUnit 5 |
| persistence adapter | integration, real database | `@DataJpaTest` + Testcontainers |
| controller | slice | `@WebMvcTest` |
| layering | architecture | ArchUnit |

Tests mirror the package under `src/test/java`. Fakes live there too.

```java
package com.videomax.student.application.enrollment;

import com.videomax.student.domain.enrollment.CourseId;
import com.videomax.student.domain.enrollment.Enrollment;
import com.videomax.student.domain.enrollment.EnrollmentId;
import com.videomax.student.domain.enrollment.EnrollmentRepository;
import com.videomax.student.domain.enrollment.StudentId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

final class InMemoryEnrollmentRepository implements EnrollmentRepository {
    private final Map<EnrollmentId, Enrollment> store = new HashMap<>();

    @Override
    public Optional<Enrollment> findById(EnrollmentId id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public boolean existsActive(StudentId studentId, CourseId courseId) {
        return store.values().stream().anyMatch(e -> e.studentId().equals(studentId)
                && e.courseId().equals(courseId) && e.status() == Enrollment.Status.ACTIVE);
    }

    @Override
    public void save(Enrollment enrollment) {
        store.put(enrollment.id(), enrollment);
    }
}
```

```java
package com.videomax.student.application.enrollment;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.videomax.student.application.shared.TransactionRunner;
import com.videomax.student.domain.enrollment.AlreadyEnrolledException;
import java.time.Clock;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class EnrollStudentTest {
    private final TransactionRunner direct = new TransactionRunner() {
        @Override
        public <T> T run(Supplier<T> work) {
            return work.get();
        }
    };

    @Test
    void rejectsSecondEnrollment() {
        var useCase = new EnrollStudent(new InMemoryEnrollmentRepository(), id -> true,
                direct, Clock.systemUTC());
        var input = new EnrollStudent.Input(UUID.randomUUID(), UUID.randomUUID());
        useCase.execute(input);

        assertThatThrownBy(() -> useCase.execute(input))
                .isInstanceOf(AlreadyEnrolledException.class);
    }
}
```
