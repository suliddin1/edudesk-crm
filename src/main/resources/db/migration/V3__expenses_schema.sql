-- V3: Center operating expenses & payroll reporting indexes for EduDesk CRM

CREATE TABLE IF NOT EXISTS expenses (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    branch_id INTEGER NOT NULL,
    category TEXT NOT NULL CHECK (category IN ('RENT', 'UTILITIES', 'MARKETING', 'SUPPLIES', 'EQUIPMENT', 'OTHER')),
    title TEXT NOT NULL,
    amount_azn REAL NOT NULL CHECK (amount_azn > 0),
    expense_date TEXT NOT NULL,
    billing_month TEXT NOT NULL,
    notes TEXT,
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    FOREIGN KEY (branch_id) REFERENCES branches(id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_expenses_branch_month ON expenses(branch_id, billing_month);
CREATE INDEX IF NOT EXISTS idx_payroll_branch_month ON payroll(branch_id, period_month);
