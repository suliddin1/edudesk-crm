-- EduDesk CRM V4 Schema: Kindergarten Daily Care & Activity Reports

CREATE TABLE IF NOT EXISTS kindergarten_daily_reports (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    branch_id INTEGER NOT NULL REFERENCES branches(id) ON DELETE CASCADE,
    student_id INTEGER NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    report_date TEXT NOT NULL,
    meal_status TEXT NOT NULL CHECK (meal_status IN ('FULL', 'PARTIAL', 'MINIMAL', 'SKIPPED')),
    meal_notes TEXT,
    nap_minutes INTEGER NOT NULL DEFAULT 0 CHECK (nap_minutes >= 0),
    nap_notes TEXT,
    mood TEXT NOT NULL CHECK (mood IN ('HAPPY', 'CALM', 'TIRED', 'FUSSY')),
    activities_summary TEXT,
    teacher_notes TEXT,
    recorded_by INTEGER REFERENCES users(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    UNIQUE(student_id, report_date)
);

CREATE INDEX IF NOT EXISTS idx_kg_reports_branch_date ON kindergarten_daily_reports(branch_id, report_date);
CREATE INDEX IF NOT EXISTS idx_kg_reports_student_date ON kindergarten_daily_reports(student_id, report_date);
