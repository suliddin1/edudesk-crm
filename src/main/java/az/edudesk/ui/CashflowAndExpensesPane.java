package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.CashflowReport;
import az.edudesk.model.Expense;
import az.edudesk.model.ExpenseCategory;
import az.edudesk.service.PayrollAndExpenseService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;

/**
 * JavaFX tab pane displaying the monthly Kassa (Cashflow) report, center operating expense
 * ledger with quick-add form, and CSV export.
 */
public class CashflowAndExpensesPane extends VBox {

    private final PayrollAndExpenseService service;

    private final Label kpiRevenueVal = new Label("0.00 AZN");
    private final Label kpiPayrollVal = new Label("0.00 AZN");
    private final Label kpiExpensesVal = new Label("0.00 AZN");
    private final Label kpiNetCashVal = new Label("0.00 AZN");

    private final TextField monthField = new TextField(YearMonth.now().toString());
    private final ComboBox<ExpenseCategory> categoryFilterBox = new ComboBox<>();
    private final Label statusBanner = new Label();

    private final VBox formCard = new VBox(10);
    private final ComboBox<ExpenseCategory> formCategoryBox = new ComboBox<>();
    private final TextField formTitleField = new TextField();
    private final TextField formAmountField = new TextField();
    private final DatePicker formDatePicker = new DatePicker(LocalDate.now());
    private final TextField formNotesField = new TextField();

    private final TableView<Expense> expensesTable = new TableView<>();

    public CashflowAndExpensesPane(PayrollAndExpenseService service) {
        this.service = Objects.requireNonNull(service, "service must not be null");

        setSpacing(14);
        setStyle("-fx-padding: 12 0 0 0;");
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        HBox kpis = buildKpis();
        HBox toolbar = buildToolbar();
        buildExpenseForm();
        configureTable();

        VBox tableCard = new VBox(8, expensesTable);
        tableCard.getStyleClass().add("panel-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        getChildren().addAll(kpis, toolbar, statusBanner, formCard, tableCard);
        reload();
    }

    private HBox buildKpis() {
        VBox revCard = kpiCard(I18n.t("finance.cashflow.kpi.revenue"), kpiRevenueVal, "#047857");
        VBox payCard = kpiCard(I18n.t("finance.cashflow.kpi.payrollPaid"), kpiPayrollVal, "#1D4ED8");
        VBox expCard = kpiCard(I18n.t("finance.cashflow.kpi.expenses"), kpiExpensesVal, "#B45309");
        VBox netCard = kpiCard(I18n.t("finance.cashflow.kpi.netCash"), kpiNetCashVal, "#0F172A");

        HBox row = new HBox(12, revCard, payCard, expCard, netCard);
        for (VBox card : List.of(revCard, payCard, expCard, netCard)) {
            HBox.setHgrow(card, Priority.ALWAYS);
        }
        return row;
    }

    private VBox kpiCard(String title, Label valueLabel, String accentHex) {
        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px; -fx-font-weight: bold;");
        valueLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: " + accentHex + ";");
        VBox card = new VBox(6, titleLbl, valueLabel);
        card.getStyleClass().add("panel-card");
        return card;
    }

    private HBox buildToolbar() {
        monthField.setPrefWidth(115);
        monthField.setPromptText("YYYY-MM");
        monthField.setOnAction(e -> reload());

        categoryFilterBox.getItems().add(null);
        categoryFilterBox.getItems().addAll(ExpenseCategory.values());
        categoryFilterBox.setConverter(categoryConverter(true));
        categoryFilterBox.setValue(null);
        categoryFilterBox.setPrefWidth(170);
        categoryFilterBox.setOnAction(e -> reload());

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reload());

        Button exportBtn = new Button(I18n.t("finance.cashflow.exportCsv"));
        exportBtn.setOnAction(e -> handleExportCsv());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, monthField, categoryFilterBox, refreshBtn, exportBtn, spacer);
        bar.setAlignment(Pos.CENTER_LEFT);

        if (service.canManagePayrollAndExpenses()) {
            Button addBtn = new Button(I18n.t("finance.cashflow.addExpense"));
            addBtn.getStyleClass().add("primary-button");
            addBtn.setOnAction(e -> toggleForm());
            bar.getChildren().add(addBtn);
        }
        return bar;
    }

    private void buildExpenseForm() {
        formCard.getStyleClass().add("panel-card");
        formCard.setVisible(false);
        formCard.setManaged(false);

        Label title = new Label(I18n.t("finance.cashflow.formTitle"));
        title.getStyleClass().add("section-title");

        formCategoryBox.getItems().setAll(ExpenseCategory.values());
        formCategoryBox.setConverter(categoryConverter(false));
        formCategoryBox.setValue(ExpenseCategory.RENT);
        formCategoryBox.setPrefWidth(170);

        formTitleField.setPromptText(I18n.t("finance.cashflow.titlePrompt"));
        formTitleField.setPrefWidth(240);

        formAmountField.setPromptText("150.00");
        formAmountField.setPrefWidth(120);

        formNotesField.setPromptText(I18n.t("finance.form.notes"));
        formNotesField.setPrefWidth(240);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.add(new Label(I18n.t("finance.cashflow.col.category")), 0, 0);
        grid.add(formCategoryBox, 0, 1);
        grid.add(new Label(I18n.t("finance.cashflow.col.title")), 1, 0);
        grid.add(formTitleField, 1, 1);
        grid.add(new Label(I18n.t("finance.form.amount")), 2, 0);
        grid.add(formAmountField, 2, 1);

        grid.add(new Label(I18n.t("attendance.date")), 0, 2);
        grid.add(formDatePicker, 0, 3);
        grid.add(new Label(I18n.t("finance.form.notes")), 1, 2);
        grid.add(formNotesField, 1, 3);

        Button saveBtn = new Button(I18n.t("finance.cashflow.saveExpense"));
        saveBtn.getStyleClass().add("primary-button");
        saveBtn.setOnAction(e -> handleRecordExpense());

        Button cancelBtn = new Button(I18n.t("schedule.cancelBtn"));
        cancelBtn.setOnAction(e -> toggleForm());

        formCard.getChildren().setAll(title, grid, new HBox(10, saveBtn, cancelBtn));
    }

    @SuppressWarnings("unchecked")
    private void configureTable() {
        expensesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        expensesTable.setPrefHeight(390);

        TableColumn<Expense, String> dateCol = new TableColumn<>(I18n.t("attendance.date"));
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().expenseDate()));

        TableColumn<Expense, String> catCol = new TableColumn<>(I18n.t("finance.cashflow.col.category"));
        catCol.setCellValueFactory(c -> new SimpleStringProperty(I18n.t("finance.expense.cat." + c.getValue().category().name())));

        TableColumn<Expense, String> titleCol = new TableColumn<>(I18n.t("finance.cashflow.col.title"));
        titleCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().title()));

        TableColumn<Expense, String> amountCol = new TableColumn<>(I18n.t("finance.col.amount"));
        amountCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().amountAzn())));

        TableColumn<Expense, String> notesCol = new TableColumn<>(I18n.t("finance.form.notes"));
        notesCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().notes() != null ? c.getValue().notes() : ""));

        TableColumn<Expense, Void> actionCol = new TableColumn<>(I18n.t("finance.debt.col.actions"));
        actionCol.setCellFactory(col -> new TableCell<>() {
            private final Button delBtn = new Button(I18n.t("finance.cashflow.delete"));

            {
                delBtn.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 4 8; -fx-cursor: hand; -fx-font-size: 11px;");
                delBtn.setOnAction(e -> handleDeleteExpense(getTableView().getItems().get(getIndex())));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(!empty && service.canManagePayrollAndExpenses() ? delBtn : null);
            }
        });

        expensesTable.getColumns().setAll(dateCol, catCol, titleCol, amountCol, notesCol, actionCol);
    }

    public final void reload() {
        YearMonth ym = parseMonth();
        if (ym == null) {
            return;
        }
        try {
            CashflowReport report = service.getCashflowReport(ym);
            BrandConfig brand = BrandConfig.get();
            kpiRevenueVal.setText(brand.formatMoney(report.tuitionRevenueAzn()));
            kpiPayrollVal.setText(brand.formatMoney(report.payrollPaidAzn()));
            kpiExpensesVal.setText(brand.formatMoney(report.operatingExpensesAzn()));
            kpiNetCashVal.setText(brand.formatMoney(report.netCashflowAzn()));
            String netColor = report.netCashflowAzn() >= 0.0 ? "#047857" : "#DC2626";
            kpiNetCashVal.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: " + netColor + ";");

            List<Expense> expenses = service.listExpenses(ym, categoryFilterBox.getValue());
            expensesTable.setItems(FXCollections.observableArrayList(expenses));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void handleRecordExpense() {
        double amount;
        try {
            amount = Double.parseDouble(formAmountField.getText().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            showBanner(I18n.t("finance.error.invalidAmount"), true);
            return;
        }
        LocalDate date = formDatePicker.getValue() != null ? formDatePicker.getValue() : LocalDate.now();
        try {
            Expense saved = service.recordExpense(
                    formCategoryBox.getValue(), formTitleField.getText(), amount, date, formNotesField.getText()
            );
            formTitleField.clear();
            formAmountField.clear();
            formNotesField.clear();
            toggleForm();
            monthField.setText(saved.billingMonth());
            reload();
            showBanner(I18n.t("finance.cashflow.expenseSaved", saved.title(), BrandConfig.get().formatMoney(saved.amountAzn())), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleDeleteExpense(Expense expense) {
        try {
            if (service.deleteExpense(expense.id())) {
                reload();
                showBanner(I18n.t("finance.cashflow.expenseDeleted", expense.title()), false);
            }
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleExportCsv() {
        YearMonth ym = parseMonth();
        if (ym == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("finance.cashflow.exportCsv"));
        chooser.setInitialFileName("kassa-report-" + ym + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV File", "*.csv"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            service.exportCashflowCsvToFile(ym, file.toPath());
            showBanner(I18n.t("finance.cashflow.csvExported", file.getName()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void toggleForm() {
        boolean show = !formCard.isVisible();
        formCard.setVisible(show);
        formCard.setManaged(show);
    }

    private YearMonth parseMonth() {
        try {
            return YearMonth.parse(monthField.getText().trim());
        } catch (DateTimeParseException ex) {
            showBanner(I18n.t("finance.error.invalidMonth"), true);
            return null;
        }
    }

    private StringConverter<ExpenseCategory> categoryConverter(boolean allowAll) {
        return new StringConverter<>() {
            @Override
            public String toString(ExpenseCategory cat) {
                if (cat == null) {
                    return allowAll ? I18n.t("finance.cashflow.allCategories") : "";
                }
                return I18n.t("finance.expense.cat." + cat.name());
            }

            @Override
            public ExpenseCategory fromString(String s) {
                return null;
            }
        };
    }

    private void showBanner(String message, boolean error) {
        String style = error
                ? "-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;"
                : "-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;";
        statusBanner.setStyle(style);
        statusBanner.setText(message);
        statusBanner.setVisible(true);
        statusBanner.setManaged(true);
    }
}
