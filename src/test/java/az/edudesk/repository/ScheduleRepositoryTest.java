package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ScheduleEntry;
import az.edudesk.model.ScheduleSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleRepositoryTest {

    private ScheduleRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("schedule_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new ScheduleRepository(db);
    }

    @Test
    void filtersSeededWeeklyTimetableByDayTeacherGroupAndRoom() throws Exception {
        assertEquals(3, repository.findByBranch(1L, null, null, null, null).size());

        List<ScheduleEntry> monday = repository.findActiveEntriesForDay(1L, 1);
        assertEquals(1, monday.size());
        assertEquals("JAVA-2026-A", monday.get(0).groupName());
        assertEquals("18:30 - 20:30", monday.get(0).timeRange());

        assertEquals(2, repository.findByBranch(1L, null, null, 1L, null).size());
        assertEquals(1, repository.findByBranch(1L, null, 2L, null, 2L).size());
    }

    @Test
    void createsUpdatesAndDeactivatesScheduleSlot() throws Exception {
        ScheduleSlot created = repository.create(new ScheduleSlot(
                0L, 1L, 2L, 2L, 2L, 4, LocalTime.of(17, 0), LocalTime.of(18, 30), true
        ));
        assertTrue(created.id() > 0);
        assertEquals(4, repository.findByBranch(1L, null, null, null, null).size());

        ScheduleSlot shifted = new ScheduleSlot(
                created.id(), 1L, 2L, 2L, 2L, 4, LocalTime.of(19, 0), LocalTime.of(20, 30), true
        );
        assertTrue(repository.update(shifted));
        assertEquals(LocalTime.of(19, 0), repository.findById(created.id()).orElseThrow().startTime());

        assertTrue(repository.deactivate(created.id()));
        assertEquals(3, repository.findByBranch(1L, null, null, null, null).size());
    }
}
