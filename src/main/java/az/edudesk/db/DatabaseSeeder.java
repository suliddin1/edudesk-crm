package az.edudesk.db;

import az.edudesk.security.PasswordHasher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Idempotent database seeder that populates realistic Azerbaijani demo data
 * (branches, users, subjects, rooms, teachers, study groups, students with QR tokens,
 * schedules, attendance, AZN payments, exams, CRM leads, and notifications).
 */
public final class DatabaseSeeder {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatabaseSeeder.class);

    private final DatabaseManager databaseManager;

    public DatabaseSeeder(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    /**
     * Seeds demo data if the {@code branches} table is empty.
     *
     * @return true if seed data was inserted, false if data already existed
     */
    public boolean seedIfEmpty() throws SQLException {
        try (Connection conn = databaseManager.getConnection()) {
            if (countRows(conn, "branches") > 0) {
                return false;
            }

            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                long mainBranchId = insertAndGetId(conn,
                        "INSERT INTO branches (name, center_type, address, phone) VALUES (?, ?, ?, ?)",
                        "Baş Filial — Bakı (28 May)", "TRAINING_CENTER", "Bakı, Azadlıq pr. 45", "+994502001010");
                insertAndGetId(conn,
                        "INSERT INTO branches (name, center_type, address, phone) VALUES (?, ?, ?, ?)",
                        "Günəş Bağçası — Yasamal", "KINDERGARTEN", "Bakı, Yasamal r., Şərifzadə küç. 12", "+994502002020");

                long adminUserId = insertAndGetId(conn,
                        "INSERT INTO users (branch_id, full_name, email, phone, password_hash, role) VALUES (?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Nihad Məmmədov", "admin@edudesk.az", "+994503001122", PasswordHasher.hash("admin123"), "ADMIN");
                long teacherUserId = insertAndGetId(conn,
                        "INSERT INTO users (branch_id, full_name, email, phone, password_hash, role) VALUES (?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Aynur Əliyeva", "aynur.aliyeva@edudesk.az", "+994554002233", PasswordHasher.hash("teacher123"), "TEACHER");
                long parentUserId = insertAndGetId(conn,
                        "INSERT INTO users (branch_id, full_name, email, phone, password_hash, role) VALUES (?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Rəşad Həsənov", "reshad.hasanov@mail.az", "+994505003344", PasswordHasher.hash("parent123"), "PARENT");

                long javaSubjectId = insertAndGetId(conn,
                        "INSERT INTO subjects (branch_id, name, description, monthly_fee_azn) VALUES (?, ?, ?, ?)",
                        mainBranchId, "Java Backend Proqramlaşdırma", "Java 21, Spring Boot və SQLite/PostgreSQL", 280.0);
                long englishSubjectId = insertAndGetId(conn,
                        "INSERT INTO subjects (branch_id, name, description, monthly_fee_azn) VALUES (?, ?, ?, ?)",
                        mainBranchId, "IELTS & General English", "Akademik ingilis dili və IELTS hazırlığı", 180.0);

                long room101Id = insertAndGetId(conn,
                        "INSERT INTO rooms (branch_id, name, capacity, floor) VALUES (?, ?, ?, ?)",
                        mainBranchId, "Otaq 101 (IT Lab)", 16, "1-ci mərtəbə");
                long room202Id = insertAndGetId(conn,
                        "INSERT INTO rooms (branch_id, name, capacity, floor) VALUES (?, ?, ?, ?)",
                        mainBranchId, "Otaq 202 (Dil otağı)", 12, "2-ci mərtəbə");

                long teacher1Id = insertAndGetId(conn,
                        "INSERT INTO teachers (branch_id, user_id, full_name, phone, email, specialization, salary_type, salary_rate) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, teacherUserId, "Aynur Əliyeva", "+994554002233", "aynur.aliyeva@edudesk.az", "Java & Backend", "PERCENTAGE", 40.0);
                long teacher2Id = insertAndGetId(conn,
                        "INSERT INTO teachers (branch_id, user_id, full_name, phone, email, specialization, salary_type, salary_rate) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, null, "Elvin Quliyev", "+994516004455", "elvin.quliyev@edudesk.az", "IELTS Instructor", "FIXED", 1400.0);

                long javaGroupId = insertAndGetId(conn,
                        "INSERT INTO study_groups (branch_id, name, subject_id, teacher_id, room_id, max_capacity, monthly_fee_azn, start_date) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "JAVA-2026-A", javaSubjectId, teacher1Id, room101Id, 14, 280.0, "2026-10-01");
                long ieltsGroupId = insertAndGetId(conn,
                        "INSERT INTO study_groups (branch_id, name, subject_id, teacher_id, room_id, max_capacity, monthly_fee_azn, start_date) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "IELTS-INT-03", englishSubjectId, teacher2Id, room202Id, 10, 180.0, "2026-10-15");

                long student1Id = insertAndGetId(conn,
                        "INSERT INTO students (branch_id, full_name, birth_date, phone, parent_name, parent_phone, qr_token, status, monthly_discount_pct) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Murad Həsənov", "2008-04-14", "+994507112233", "Rəşad Həsənov", "+994505003344", "ED-STU-00001001", "ACTIVE", 10.0);
                long student2Id = insertAndGetId(conn,
                        "INSERT INTO students (branch_id, full_name, birth_date, phone, parent_name, parent_phone, qr_token, status, monthly_discount_pct) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Ləman İsmayılova", "2007-09-22", "+994557223344", "Təranə İsmayılova", "+994557008899", "ED-STU-00001002", "ACTIVE", 0.0);
                long student3Id = insertAndGetId(conn,
                        "INSERT INTO students (branch_id, full_name, birth_date, phone, parent_name, parent_phone, qr_token, status, monthly_discount_pct) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Tural Babayev", "2009-01-30", "+994708334455", "Kamran Babayev", "+994708001122", "ED-STU-00001003", "ACTIVE", 5.0);

                executeInsert(conn, "INSERT INTO group_enrollments (group_id, student_id) VALUES (?, ?)", javaGroupId, student1Id);
                executeInsert(conn, "INSERT INTO group_enrollments (group_id, student_id) VALUES (?, ?)", javaGroupId, student2Id);
                executeInsert(conn, "INSERT INTO group_enrollments (group_id, student_id) VALUES (?, ?)", ieltsGroupId, student3Id);

                executeInsert(conn, "INSERT INTO schedules (branch_id, group_id, teacher_id, room_id, day_of_week, start_time, end_time) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, javaGroupId, teacher1Id, room101Id, 1, "18:30", "20:30");
                executeInsert(conn, "INSERT INTO schedules (branch_id, group_id, teacher_id, room_id, day_of_week, start_time, end_time) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, javaGroupId, teacher1Id, room101Id, 3, "18:30", "20:30");
                executeInsert(conn, "INSERT INTO schedules (branch_id, group_id, teacher_id, room_id, day_of_week, start_time, end_time) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, ieltsGroupId, teacher2Id, room202Id, 2, "17:00", "18:30");

                executeInsert(conn, "INSERT INTO attendance (branch_id, group_id, student_id, lesson_date, status, check_in_method, recorded_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, javaGroupId, student1Id, "2026-12-01", "PRESENT", "QR", teacherUserId);
                executeInsert(conn, "INSERT INTO attendance (branch_id, group_id, student_id, lesson_date, status, check_in_method, recorded_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, javaGroupId, student2Id, "2026-12-01", "LATE", "MANUAL", teacherUserId);

                executeInsert(conn, "INSERT INTO payments (branch_id, student_id, group_id, amount_azn, payment_method, billing_month, receipt_no, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, student1Id, javaGroupId, 252.0, "CARD", "2026-12", "ED-RCP-202612-001", "10% ailə endirimi tətbiq olunub");
                executeInsert(conn, "INSERT INTO payments (branch_id, student_id, group_id, amount_azn, payment_method, billing_month, receipt_no, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, student2Id, javaGroupId, 280.0, "CASH", "2026-12", "ED-RCP-202612-002", "Tam aylıq ödəniş");

                executeInsert(conn, "INSERT INTO expenses (branch_id, category, title, amount_azn, expense_date, billing_month, notes) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "RENT", "Ofis icarəsi (28 May)", 650.0, "2026-12-01", "2026-12", "Dekabr ayı ofis icarəsi");
                executeInsert(conn, "INSERT INTO expenses (branch_id, category, title, amount_azn, expense_date, billing_month, notes) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "UTILITIES", "İnternet və kommunal xərclər", 95.0, "2026-12-05", "2026-12", "Fiber internet + elektrik");

                long examId = insertAndGetId(conn,
                        "INSERT INTO exams (branch_id, group_id, title, exam_date, max_score) VALUES (?, ?, ?, ?, ?)",
                        mainBranchId, javaGroupId, "Java OOP Aralıq Sınağı #1", "2026-12-05", 100.0);
                executeInsert(conn, "INSERT INTO exam_results (exam_id, student_id, score, remarks) VALUES (?, ?, ?, ?)",
                        examId, student1Id, 92.0, "Çox yaxşı nəticə");
                executeInsert(conn, "INSERT INTO exam_results (exam_id, student_id, score, remarks) VALUES (?, ?, ?, ?)",
                        examId, student2Id, 85.5, "Collections mövzusu təkrarlanmalıdır");

                executeInsert(conn, "INSERT INTO leads (branch_id, full_name, phone, source, interested_subject, stage, assigned_to, next_follow_up, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Fərid Kərimov", "+994509112233", "INSTAGRAM", "Java Backend", "TRIAL_SCHEDULED", adminUserId, "2026-12-08", "Şənbə günü sınaq dərsinə yazıldı");
                executeInsert(conn, "INSERT INTO leads (branch_id, full_name, phone, source, interested_subject, stage, assigned_to, next_follow_up, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "Nərmin Cəfərova", "+994558223344", "WHATSAPP", "IELTS", "NEW", adminUserId, "2026-12-08", "Qiymət və cədvəl soruşdu");

                executeInsert(conn, "INSERT INTO notifications (branch_id, recipient_phone, recipient_name, channel, template_code, message_body, status) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        mainBranchId, "+994505003344", "Rəşad Həsənov", "WHATSAPP", "ATTENDANCE_CHECKIN", "Övladınız Murad Həsənov 18:30 Java dərsinə QR kodla daxil oldu.", "SENT");

                executeInsert(conn, "INSERT INTO messages (branch_id, sender_user_id, receiver_user_id, body) VALUES (?, ?, ?, ?)",
                        mainBranchId, parentUserId, teacherUserId, "Salam Aynur müəllimə, Muradın sınaq nəticəsinə görə təşəkkür edirik!");

                conn.commit();
                LOGGER.info("Seeded EduDesk CRM database with initial Azerbaijani demo dataset.");
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
    }

    private long countRows(Connection conn, String tableName) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    private long insertAndGetId(Connection conn, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindParams(ps, params);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
            throw new SQLException("Failed to retrieve generated ID for SQL: " + sql);
        }
    }

    private void executeInsert(Connection conn, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            bindParams(ps, params);
            ps.executeUpdate();
        }
    }

    private void bindParams(PreparedStatement ps, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }
}
