package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.PayrollEntry;
import az.edudesk.model.PayrollStatus;
import az.edudesk.model.SalaryType;
import az.edudesk.service.PayrollAndExpenseService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;

/**
 * JavaFX tab pane for automated monthly teacher payroll calculation (fixed, hourly, percentage),
 * bonus adjustments, and payout settlement tracking.
 */
public class PayrollPane extends VBox {

    private final PayrollAndExpenseService service;
    private final Runnable onPayrollChanged;

    private final TextField periodMonthField = new TextField(YearMonth.now().toString());
    private final Label kpiTotalVal = new Label("0.00 AZN");
    private final Label kpiPaidVal = new Label("0.00 AZN");
    private final Label kpiPendingVal = new Label("0.00 AZN");
    private final Label statusBanner = new Label();
    private final TableView<PayrollEntry> table = new TableView<>();

    public PayrollPane(PayrollAndExpenseService service, Runnable onPayrollChanged) {
        this.service = Objects.requireNonNull(service, "service must not be null");
        this.onPayrollChanged = Objects.requireNonNull(onPayrollChanged, "onPayrollChanged must not be null");

        setSpacing(14);
        setStyle("-fx-padding: 12 0 0 0;");
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        HBox kpis = buildKpis();
        HBox toolbar = buildToolbar();
        configureTable();

        VBox tableCard = new VBox(8, table);
        tableCard.getStyleClass().add("panel-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        getChildren().addAll(kpis, toolbar, statusBanner, tableCard);
        reload();
    }

    private HBox buildKpis() {
        VBox totalCard = kpiCard(I18n.t("finance.payroll.kpi.total"), kpiTotalVal, "#0F172A");
        VBox paidCard = kpiCard(I18n.t("finance.payroll.kpi.paid"), kpiPaidVal, "#047857");
        VBox pendingCard = kpiCard(I18n.t("finance.payroll.kpi.pending"), kpiPendingVal, "#B45309");
        HBox row = new HBox(12, totalCard, paidCard, pendingCard);
        for (VBox card : List.of(totalCard, paidCard, pendingCard)) {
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
        periodMonthField.setPrefWidth(115);
        periodMonthField.setPromptText("YYYY-MM");
        periodMonthField.setOnAction(e -> reload());

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reload());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, new Label(I18n.t("finance.form.month")), periodMonthField, refreshBtn, spacer);
        bar.setAlignment(Pos.CENTER_LEFT);

        if (service.canManagePayrollAndExpenses()) {
            Button calcBtn = new Button(I18n.t("finance.payroll.calculate"));
            calcBtn.getStyleClass().add("primary-button");
            calcBtn.setOnAction(e -> handleGeneratePayroll());
            bar.getChildren().add(calcBtn);
        }
        return bar;
    }

    @SuppressWarnings("unchecked")
    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(420);

        TableColumn<PayrollEntry, String> teacherCol = new TableColumn<>(I18n.t("finance.payroll.col.teacher"));
        teacherCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().teacherName()));

        TableColumn<PayrollEntry, String> modelCol = new TableColumn<>(I18n.t("finance.payroll.col.model"));
        modelCol.setCellValueFactory(c -> new SimpleStringProperty(formatSalaryModel(c.getValue())));

        TableColumn<PayrollEntry, String> baseCol = new TableColumn<>(I18n.t("finance.payroll.col.base"));
        baseCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().baseAmountAzn())));

        TableColumn<PayrollEntry, String> bonusCol = new TableColumn<>(I18n.t("finance.payroll.col.bonus"));
        bonusCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().bonusAzn())));

        TableColumn<PayrollEntry, String> totalCol = new TableColumn<>(I18n.t("finance.payroll.col.total"));
        totalCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().totalAzn())));

        TableColumn<PayrollEntry, String> statusCol = new TableColumn<>(I18n.t("finance.debt.col.status"));
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(I18n.t("finance.payroll.status." + c.getValue().status().name())));

        TableColumn<PayrollEntry, Void> actionsCol = new TableColumn<>(I18n.t("finance.debt.col.actions"));
        actionsCol.setCellFactory(col -> new TableCell<>() {
            private final Button bonusBtn = new Button(I18n.t("finance.payroll.editBonus"));
            private final Button payBtn = new Button(I18n.t("finance.payroll.markPaid"));
            private final HBox box = new HBox(6, bonusBtn, payBtn);

            {
                bonusBtn.setStyle("-fx-background-color: #EEF2FF; -fx-text-fill: #3730A3; -fx-border-color: #C7D2FE; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 4 8; -fx-cursor: hand; -fx-font-size: 11px; -fx-font-weight: bold;");
                payBtn.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-border-color: #BBF7D0; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 4 8; -fx-cursor: hand; -fx-font-size: 11px; -fx-font-weight: bold;");

                bonusBtn.setOnAction(e -> handleEditBonus(getTableView().getItems().get(getIndex())));
                payBtn.setOnAction(e -> handleMarkPaid(getTableView().getItems().get(getIndex())));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getIndex() >= getTableView().getItems().size()) {
                    setGraphic(null);
                    return;
                }
                PayrollEntry entry = getTableView().getItems().get(getIndex());
                boolean pending = entry.status() == PayrollStatus.PENDING && service.canManagePayrollAndExpenses();
                setGraphic(pending ? box : null);
            }
        });

        table.getColumns().setAll(teacherCol, modelCol, baseCol, bonusCol, totalCol, statusCol, actionsCol);
    }

    public final void reload() {
        YearMonth ym = parseMonth();
        if (ym == null) {
            return;
        }
        try {
            List<PayrollEntry> rows = service.listPayroll(ym);
            table.setItems(FXCollections.observableArrayList(rows));
            updateKpis(rows);
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void handleGeneratePayroll() {
        YearMonth ym = parseMonth();
        if (ym == null) {
            return;
        }
        try {
            List<PayrollEntry> rows = service.generateOrRefreshMonthlyPayroll(ym);
            table.setItems(FXCollections.observableArrayList(rows));
            updateKpis(rows);
            onPayrollChanged.run();
            showBanner(I18n.t("finance.payroll.calculated", rows.size(), ym.toString()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleEditBonus(PayrollEntry entry) {
        TextInputDialog dialog = new TextInputDialog(String.format("%.2f", entry.bonusAzn()));
        dialog.setTitle(I18n.t("finance.payroll.editBonus"));
        dialog.setHeaderText(entry.teacherName() + " — " + entry.periodMonth());
        dialog.setContentText(I18n.t("finance.payroll.bonusPrompt"));
        dialog.showAndWait().ifPresent(raw -> {
            try {
                double bonus = Double.parseDouble(raw.trim().replace(',', '.'));
                service.updateBonus(entry.id(), bonus);
                reload();
                onPayrollChanged.run();
                showBanner(I18n.t("finance.payroll.bonusUpdated", entry.teacherName(), BrandConfig.get().formatMoney(bonus)), false);
            } catch (Exception ex) {
                showBanner(ex.getMessage(), true);
            }
        });
    }

    private void handleMarkPaid(PayrollEntry entry) {
        try {
            if (service.markPayrollPaid(entry.id())) {
                reload();
                onPayrollChanged.run();
                showBanner(I18n.t("finance.payroll.paidSuccess", entry.teacherName(), BrandConfig.get().formatMoney(entry.totalAzn())), false);
            }
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void updateKpis(List<PayrollEntry> rows) {
        double paid = 0.0;
        double pending = 0.0;
        for (PayrollEntry r : rows) {
            if (r.status() == PayrollStatus.PAID) {
                paid += r.totalAzn();
            } else {
                pending += r.totalAzn();
            }
        }
        BrandConfig brand = BrandConfig.get();
        kpiTotalVal.setText(brand.formatMoney(paid + pending));
        kpiPaidVal.setText(brand.formatMoney(paid));
        kpiPendingVal.setText(brand.formatMoney(pending));
    }

    private String formatSalaryModel(PayrollEntry entry) {
        BrandConfig brand = BrandConfig.get();
        if (entry.salaryType() == SalaryType.PERCENTAGE) {
            return String.format("%.0f%% (%s)", entry.salaryRate(), brand.formatMoney(entry.attributedRevenueAzn()));
        }
        if (entry.salaryType() == SalaryType.HOURLY) {
            return String.format("%s × %d", brand.formatMoney(entry.salaryRate()), entry.lessonSessions());
        }
        return I18n.t("finance.payroll.model.FIXED") + " (" + brand.formatMoney(entry.salaryRate()) + ")";
    }

    private YearMonth parseMonth() {
        try {
            return YearMonth.parse(periodMonthField.getText().trim());
        } catch (DateTimeParseException ex) {
            showBanner(I18n.t("finance.error.invalidMonth"), true);
            return null;
        }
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
