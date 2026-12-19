package az.edudesk.model;

import java.util.Objects;

/**
 * Branch operating expense record in AZN.
 */
public record Expense(
        long id,
        long branchId,
        ExpenseCategory category,
        String title,
        double amountAzn,
        String expenseDate,
        String billingMonth,
        String notes
) {
    public Expense {
        Objects.requireNonNull(category, "category must not be null");
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Expense title must not be blank");
        }
        if (amountAzn <= 0.0) {
            throw new IllegalArgumentException("Expense amountAzn must be positive");
        }
        if (expenseDate == null || expenseDate.isBlank()) {
            throw new IllegalArgumentException("expenseDate must not be blank");
        }
        if (billingMonth == null || billingMonth.isBlank()) {
            throw new IllegalArgumentException("billingMonth must not be blank");
        }
    }
}
