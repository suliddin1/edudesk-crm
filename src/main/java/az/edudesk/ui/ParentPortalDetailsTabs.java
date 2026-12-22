package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.ChildExamResult;
import az.edudesk.model.ChildFinanceSnapshot;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.PaymentEntry;
import az.edudesk.service.ParentPortalService;
import az.edudesk.util.ReceiptFormatter;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Helper component providing Parent Portal II tabs:
 * - Child Exam Results & Progress LineChart,
 * - Tuition Payments, Monthly Debt Status & Printable HTML Receipt Export,
 * - Personal Parent Notifications Feed.
 */
final class ParentPortalDetailsTabs {

    private final ParentPortalService portalService;
    private final Consumer<String> onFeedback;

    // Exams tab
    private final LineChart<String, Number> examProgressChart;
    private final TableView<ChildExamResult> examTable = new TableView<>();

    // Finance tab
    private final Label finDueVal = new Label("0.00 AZN");
    private final Label finPaidVal = new Label("0.00 AZN");
    private final Label finDebtVal = new Label("0.00 AZN");
    private final Label finTotalVal = new Label("0.00 AZN");
    private final TableView<PaymentEntry> paymentsTable = new TableView<>();

    // Notifications tab
    private final TableView<NotificationEntry> notificationsTable = new TableView<>();

    private final Tab examsTab;
    private final Tab financeTab;
    private final Tab notificationsTab;

    ParentPortalDetailsTabs(ParentPortalService portalService, Consumer<String> onFeedback) {
        this.portalService = Objects.requireNonNull(portalService, "portalService must not be null");
        this.onFeedback = Objects.requireNonNull(onFeedback, "onFeedback must not be null");

        this.examProgressChart = createProgressChart();
        this.examsTab = new Tab(I18n.t("portal.tab.exams"), buildExamsPane());
        this.examsTab.setClosable(false);

        this.financeTab = new Tab(I18n.t("portal.tab.finance"), buildFinancePane());
        this.financeTab.setClosable(false);

        this.notificationsTab = new Tab(I18n.t("portal.tab.notifications"), buildNotificationsPane());
        this.notificationsTab.setClosable(false);
    }

    List<Tab> getTabs() {
        return List.of(examsTab, financeTab, notificationsTab);
    }

    void reloadForStudent(long studentId, String studentName) {
        reloadExams(studentId, studentName);
        reloadFinance(studentId);
        reloadNotifications(studentId);
    }

    @SuppressWarnings("unchecked")
    private VBox buildExamsPane() {
        Label chartTitle = new Label(I18n.t("portal.exams.chartTitle"));
        chartTitle.getStyleClass().add("section-title");
        VBox chartCard = new VBox(8, chartTitle, examProgressChart);
        chartCard.getStyleClass().add("panel-card");

        examTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        examTable.setPrefHeight(220);

        TableColumn<ChildExamResult, String> dateCol = new TableColumn<>(I18n.t("exams.form.date"));
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().examDate()));

        TableColumn<ChildExamResult, String> titleCol = new TableColumn<>(I18n.t("exams.form.name"));
        titleCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().examTitle()));

        TableColumn<ChildExamResult, String> scoreCol = new TableColumn<>(I18n.t("portal.exams.col.score"));
        scoreCol.setCellValueFactory(c -> new SimpleStringProperty(
                String.format(Locale.US, "%.1f / %.0f (%.1f%%)", c.getValue().score(), c.getValue().maxScore(), c.getValue().percentage())
        ));

        TableColumn<ChildExamResult, String> gradeCol = new TableColumn<>(I18n.t("exams.analytics.col.grade"));
        gradeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().letterGrade()));

        TableColumn<ChildExamResult, String> remarkCol = new TableColumn<>(I18n.t("attendance.reports.col.notes"));
        remarkCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().remarks() != null ? c.getValue().remarks() : ""));

        examTable.getColumns().setAll(dateCol, titleCol, scoreCol, gradeCol, remarkCol);

        VBox tableCard = new VBox(8, examTable);
        tableCard.getStyleClass().add("panel-card");

        VBox wrapper = new VBox(12, chartCard, tableCard);
        wrapper.setStyle("-fx-padding: 12 0 0 0;");
        return wrapper;
    }

    @SuppressWarnings("unchecked")
    private VBox buildFinancePane() {
        VBox dueCard = kpiCard(I18n.t("finance.debt.col.netDue"), finDueVal, "#0F172A");
        VBox paidCard = kpiCard(I18n.t("finance.debt.col.paid"), finPaidVal, "#047857");
        VBox debtCard = kpiCard(I18n.t("finance.debt.col.debt"), finDebtVal, "#DC2626");
        VBox totalCard = kpiCard(I18n.t("portal.finance.totalAllTime"), finTotalVal, "#1D4ED8");

        HBox kpis = new HBox(12, dueCard, paidCard, debtCard, totalCard);
        for (VBox c : List.of(dueCard, paidCard, debtCard, totalCard)) {
            HBox.setHgrow(c, Priority.ALWAYS);
        }

        paymentsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        paymentsTable.setPrefHeight(280);

        TableColumn<PaymentEntry, String> rcpCol = new TableColumn<>(I18n.t("finance.col.receipt"));
        rcpCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().receiptNo()));

        TableColumn<PaymentEntry, String> monthCol = new TableColumn<>(I18n.t("finance.col.month"));
        monthCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().billingMonth()));

        TableColumn<PaymentEntry, String> groupCol = new TableColumn<>(I18n.t("finance.col.group"));
        groupCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName() != null ? c.getValue().groupName() : "—"));

        TableColumn<PaymentEntry, String> methodCol = new TableColumn<>(I18n.t("finance.col.method"));
        methodCol.setCellValueFactory(c -> new SimpleStringProperty(I18n.t("finance.method." + c.getValue().method().name())));

        TableColumn<PaymentEntry, String> amtCol = new TableColumn<>(I18n.t("finance.col.amount"));
        amtCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().amountAzn())));

        TableColumn<PaymentEntry, Void> dlCol = new TableColumn<>(I18n.t("finance.debt.col.actions"));
        dlCol.setCellFactory(col -> new TableCell<>() {
            private final Button btn = new Button(I18n.t("finance.receipt.exportHtml"));

            {
                btn.setStyle("-fx-background-color: #EFF6FF; -fx-text-fill: #1D4ED8; -fx-border-color: #BFDBFE; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 3 8; -fx-cursor: hand; -fx-font-size: 11px;");
                btn.setOnAction(e -> exportReceipt(getTableView().getItems().get(getIndex())));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : btn);
            }
        });

        paymentsTable.getColumns().setAll(rcpCol, monthCol, groupCol, methodCol, amtCol, dlCol);

        VBox tableCard = new VBox(8, paymentsTable);
        tableCard.getStyleClass().add("panel-card");

        VBox wrapper = new VBox(12, kpis, tableCard);
        wrapper.setStyle("-fx-padding: 12 0 0 0;");
        return wrapper;
    }

    @SuppressWarnings("unchecked")
    private VBox buildNotificationsPane() {
        Label title = new Label(I18n.t("portal.notifications.title"));
        title.getStyleClass().add("section-title");

        notificationsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        notificationsTable.setPrefHeight(340);

        TableColumn<NotificationEntry, String> chCol = new TableColumn<>(I18n.t("notifications.col.channel"));
        chCol.setMaxWidth(100);
        chCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().channel().name()));

        TableColumn<NotificationEntry, String> tplCol = new TableColumn<>(I18n.t("notifications.col.template"));
        tplCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().templateCode()));

        TableColumn<NotificationEntry, String> msgCol = new TableColumn<>(I18n.t("notifications.col.message"));
        msgCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().messageBody()));

        TableColumn<NotificationEntry, String> dateCol = new TableColumn<>(I18n.t("attendance.date"));
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().createdAt() != null ? c.getValue().createdAt() : ""));

        notificationsTable.getColumns().setAll(chCol, tplCol, msgCol, dateCol);

        VBox card = new VBox(10, title, notificationsTable);
        card.getStyleClass().add("panel-card");
        VBox wrapper = new VBox(12, card);
        wrapper.setStyle("-fx-padding: 12 0 0 0;");
        return wrapper;
    }

    @SuppressWarnings("unchecked")
    private void reloadExams(long studentId, String studentName) {
        examProgressChart.getData().clear();
        try {
            List<ChildExamResult> results = portalService.getChildExamResults(studentId);
            examTable.setItems(FXCollections.observableArrayList(results));
            if (results.isEmpty()) {
                return;
            }
            XYChart.Series<String, Number> childSeries = new XYChart.Series<>();
            childSeries.setName(studentName);
            XYChart.Series<String, Number> avgSeries = new XYChart.Series<>();
            avgSeries.setName(I18n.t("exams.analytics.groupAvgSeries"));

            for (ChildExamResult r : results) {
                String x = r.examDate() + "\n" + r.examTitle();
                childSeries.getData().add(new XYChart.Data<>(x, r.percentage()));
                avgSeries.getData().add(new XYChart.Data<>(x, r.groupAveragePct()));
            }
            examProgressChart.getData().addAll(childSeries, avgSeries);
        } catch (SQLException e) {
            onFeedback.accept("DB error: " + e.getMessage());
        }
    }

    private void reloadFinance(long studentId) {
        try {
            ChildFinanceSnapshot snap = portalService.getChildFinanceSnapshot(studentId, YearMonth.now());
            BrandConfig brand = BrandConfig.get();
            finDueVal.setText(brand.formatMoney(snap.monthlyNetDueAzn()));
            finPaidVal.setText(brand.formatMoney(snap.monthlyPaidAzn()));
            finDebtVal.setText(brand.formatMoney(snap.monthlyRemainingDebtAzn()));
            finTotalVal.setText(brand.formatMoney(snap.totalPaidAllTimeAzn()));
            paymentsTable.setItems(FXCollections.observableArrayList(snap.payments()));
        } catch (SQLException e) {
            onFeedback.accept("DB error: " + e.getMessage());
        }
    }

    private void reloadNotifications(long studentId) {
        try {
            List<NotificationEntry> alerts = portalService.getChildParentNotifications(studentId, 50);
            notificationsTable.setItems(FXCollections.observableArrayList(alerts));
        } catch (SQLException e) {
            onFeedback.accept("DB error: " + e.getMessage());
        }
    }

    private void exportReceipt(PaymentEntry entry) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("finance.receipt.exportHtml"));
        chooser.setInitialFileName(entry.receiptNo() + ".html");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("HTML Receipt", "*.html"));
        File file = chooser.showSaveDialog(paymentsTable.getScene() != null ? paymentsTable.getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            ReceiptFormatter.exportReceiptHtmlToFile(entry, file.toPath());
            onFeedback.accept(I18n.t("finance.receipt.exported", file.getName()));
        } catch (Exception ex) {
            onFeedback.accept(ex.getMessage());
        }
    }

    private LineChart<String, Number> createProgressChart() {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis(0, 100, 20);
        y.setLabel("%");
        LineChart<String, Number> chart = new LineChart<>(x, y);
        chart.setAnimated(false);
        chart.setPrefHeight(220);
        return chart;
    }

    private VBox kpiCard(String title, Label valueLabel, String accentHex) {
        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px; -fx-font-weight: bold;");
        valueLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: " + accentHex + ";");
        VBox card = new VBox(5, titleLbl, valueLabel);
        card.setAlignment(Pos.CENTER_LEFT);
        card.getStyleClass().add("panel-card");
        return card;
    }
}
