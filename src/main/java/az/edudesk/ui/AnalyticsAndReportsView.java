package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.ExecutiveAnalyticsReport;
import az.edudesk.model.GroupPerformanceRow;
import az.edudesk.model.MonthlyFinancialPoint;
import az.edudesk.service.ExecutiveAnalyticsService;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.time.YearMonth;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Executive Analytics & Reports workspace (ADMIN & MANAGER):
 * monthly P&L KPIs, Revenue vs Expenses bar chart, Attendance trend line chart,
 * CRM funnel breakdown, Group Performance table, and one-click CSV / Printable HTML (PDF) exports.
 */
public class AnalyticsAndReportsView extends VBox {

    private final ExecutiveAnalyticsService analyticsService;

    private final TextField monthField = new TextField(YearMonth.now().toString());
    private final Label statusLabel = new Label();
    private final HBox kpiRowTop = new HBox(14);
    private final HBox kpiRowBottom = new HBox(14);

    private final BarChart<String, Number> pnlChart;
    private final LineChart<String, Number> attendanceChart;
    private final BarChart<String, Number> funnelChart;
    private final TableView<GroupPerformanceRow> groupTable = new TableView<>();

    public AnalyticsAndReportsView(ExecutiveAnalyticsService analyticsService) {
        this.analyticsService = Objects.requireNonNull(analyticsService, "analyticsService must not be null");

        setSpacing(16);
        setPadding(new Insets(4, 0, 20, 0));

        this.pnlChart = buildPnlChart();
        this.attendanceChart = buildAttendanceChart();
        this.funnelChart = buildFunnelChart();
        configureGroupTable();

        getChildren().addAll(
                buildToolbar(),
                kpiRowTop,
                kpiRowBottom,
                buildChartsRow(),
                buildGroupPerformanceCard()
        );

        refreshReport();
    }

    private HBox buildToolbar() {
        HBox bar = new HBox(10);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("card");
        bar.setPadding(new Insets(12, 16, 12, 16));

        Label monthLbl = new Label(I18n.t("analytics.billingMonth"));
        monthLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #334155;");

        monthField.setPrefWidth(110);
        monthField.setPromptText("YYYY-MM");
        monthField.setOnAction(e -> refreshReport());

        Button refreshBtn = new Button(I18n.t("common.refresh"));
        refreshBtn.getStyleClass().add("secondary-button");
        refreshBtn.setOnAction(e -> refreshReport());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button csvBtn = new Button(I18n.t("analytics.exportCsv"));
        csvBtn.getStyleClass().add("secondary-button");
        csvBtn.setOnAction(e -> handleExportCsv());

        Button htmlBtn = new Button(I18n.t("analytics.exportPdfHtml"));
        htmlBtn.getStyleClass().add("primary-button");
        htmlBtn.setOnAction(e -> handleExportHtml());

        statusLabel.setStyle("-fx-font-size: 12px;");

        bar.getChildren().addAll(monthLbl, monthField, refreshBtn, statusLabel, spacer, csvBtn, htmlBtn);
        return bar;
    }

    private HBox buildChartsRow() {
        VBox pnlCard = wrapChartCard(I18n.t("analytics.chart.pnl"), pnlChart);
        VBox attCard = wrapChartCard(I18n.t("analytics.chart.attendance"), attendanceChart);
        VBox funnelCard = wrapChartCard(I18n.t("analytics.chart.crmFunnel"), funnelChart);

        HBox row = new HBox(14, pnlCard, attCard, funnelCard);
        HBox.setHgrow(pnlCard, Priority.ALWAYS);
        HBox.setHgrow(attCard, Priority.ALWAYS);
        HBox.setHgrow(funnelCard, Priority.ALWAYS);
        return row;
    }

    private VBox wrapChartCard(String title, Region chart) {
        VBox card = new VBox(8);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(14));
        Label lbl = new Label(title);
        lbl.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");
        chart.setPrefHeight(250);
        card.getChildren().addAll(lbl, chart);
        return card;
    }

    private BarChart<String, Number> buildPnlChart() {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setLegendVisible(true);
        return chart;
    }

    private LineChart<String, Number> buildAttendanceChart() {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis(0, 100, 20);
        LineChart<String, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setLegendVisible(false);
        return chart;
    }

    private BarChart<String, Number> buildFunnelChart() {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setLegendVisible(false);
        return chart;
    }

    private VBox buildGroupPerformanceCard() {
        VBox card = new VBox(10);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(16));

        Label title = new Label(I18n.t("analytics.groupTable.title"));
        title.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");
        groupTable.setPrefHeight(240);
        groupTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        card.getChildren().addAll(title, groupTable);
        return card;
    }

    @SuppressWarnings("unchecked")
    private void configureGroupTable() {
        TableColumn<GroupPerformanceRow, String> groupCol = new TableColumn<>(I18n.t("analytics.col.group"));
        groupCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName()));

        TableColumn<GroupPerformanceRow, String> subjectCol = new TableColumn<>(I18n.t("analytics.col.subject"));
        subjectCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().subjectName()));

        TableColumn<GroupPerformanceRow, String> enrolledCol = new TableColumn<>(I18n.t("analytics.col.enrolled"));
        enrolledCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().enrolledStudents() + " / " + c.getValue().maxCapacity()
                        + " (" + String.format(Locale.US, "%.1f%%", c.getValue().occupancyPct()) + ")"
        ));

        TableColumn<GroupPerformanceRow, String> attCol = new TableColumn<>(I18n.t("analytics.col.attendance"));
        attCol.setCellValueFactory(c -> new SimpleStringProperty(
                String.format(Locale.US, "%.1f%%", c.getValue().attendanceRatePct())
        ));

        TableColumn<GroupPerformanceRow, String> examCol = new TableColumn<>(I18n.t("analytics.col.examAvg"));
        examCol.setCellValueFactory(c -> new SimpleStringProperty(
                String.format(Locale.US, "%.1f%%", c.getValue().averageExamPct())
        ));

        TableColumn<GroupPerformanceRow, String> revCol = new TableColumn<>(I18n.t("analytics.col.revenue"));
        revCol.setCellValueFactory(c -> new SimpleStringProperty(
                String.format(Locale.US, "%.2f AZN", c.getValue().monthlyRevenueAzn())
        ));

        groupTable.getColumns().setAll(groupCol, subjectCol, enrolledCol, attCol, examCol, revCol);
        groupTable.setPlaceholder(new Label(I18n.t("analytics.groupTable.empty")));
    }

    private void refreshReport() {
        try {
            ExecutiveAnalyticsReport report = analyticsService.loadCurrentBranchReport(monthField.getText());
            populateKpis(report);
            populateCharts(report);
            groupTable.getItems().setAll(report.groupPerformance());
            setStatus("", false);
        } catch (Exception e) {
            setStatus(e.getMessage(), true);
        }
    }

    private void populateKpis(ExecutiveAnalyticsReport report) {
        String profitColor = report.netProfitAzn() >= 0.0 ? "#059669" : "#DC2626";
        kpiRowTop.getChildren().setAll(
                buildKpiCard(I18n.t("analytics.kpi.revenue"), String.format(Locale.US, "%.2f AZN", report.monthlyRevenueAzn()), "#2563EB"),
                buildKpiCard(I18n.t("analytics.kpi.expenses"), String.format(Locale.US, "%.2f AZN", report.monthlyExpensesAzn()), "#D97706"),
                buildKpiCard(
                        I18n.t("analytics.kpi.netProfit"),
                        String.format(Locale.US, "%.2f AZN (%.1f%%)", report.netProfitAzn(), report.profitMarginPct()),
                        profitColor
                )
        );
        kpiRowBottom.getChildren().setAll(
                buildKpiCard(I18n.t("analytics.kpi.attendance"), String.format(Locale.US, "%.1f%%", report.attendanceRatePct()), "#0891B2"),
                buildKpiCard(I18n.t("analytics.kpi.examAvg"), String.format(Locale.US, "%.1f%%", report.averageExamPct()), "#7C3AED"),
                buildKpiCard(
                        I18n.t("analytics.kpi.crmConversion"),
                        String.format(Locale.US, "%.1f%% (%d/%d)", report.crmConversionPct(), report.enrolledLeads(), report.totalLeads()),
                        "#0F766E"
                )
        );
    }

    @SuppressWarnings("unchecked")
    private void populateCharts(ExecutiveAnalyticsReport report) {
        XYChart.Series<String, Number> revSeries = new XYChart.Series<>();
        revSeries.setName(I18n.t("analytics.kpi.revenue"));
        XYChart.Series<String, Number> expSeries = new XYChart.Series<>();
        expSeries.setName(I18n.t("analytics.kpi.expenses"));
        for (MonthlyFinancialPoint pt : report.financialTrend()) {
            revSeries.getData().add(new XYChart.Data<>(pt.billingMonth(), pt.revenueAzn()));
            expSeries.getData().add(new XYChart.Data<>(pt.billingMonth(), pt.expensesAzn()));
        }
        pnlChart.getData().setAll(revSeries, expSeries);

        XYChart.Series<String, Number> attSeries = new XYChart.Series<>();
        for (Map.Entry<String, Double> entry : report.attendanceTrendByMonth().entrySet()) {
            attSeries.getData().add(new XYChart.Data<>(entry.getKey(), entry.getValue()));
        }
        attendanceChart.getData().setAll(attSeries);

        XYChart.Series<String, Number> funnelSeries = new XYChart.Series<>();
        for (Map.Entry<String, Integer> entry : report.leadStageCounts().entrySet()) {
            funnelSeries.getData().add(new XYChart.Data<>(entry.getKey(), entry.getValue()));
        }
        funnelChart.getData().setAll(funnelSeries);
    }

    private void handleExportCsv() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("analytics.exportCsv"));
        chooser.setInitialFileName("executive_report_" + safeMonthSlug() + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV (*.csv)", "*.csv"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            analyticsService.exportReportCsv(monthField.getText(), file.toPath());
            setStatus(I18n.t("analytics.exportSuccess") + " " + file.getName(), false);
        } catch (Exception e) {
            setStatus(e.getMessage(), true);
        }
    }

    private void handleExportHtml() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("analytics.exportPdfHtml"));
        chooser.setInitialFileName("executive_report_" + safeMonthSlug() + ".html");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Printable HTML / PDF (*.html)", "*.html"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            analyticsService.exportPrintableHtml(monthField.getText(), file.toPath());
            setStatus(I18n.t("analytics.exportSuccess") + " " + file.getName(), false);
        } catch (Exception e) {
            setStatus(e.getMessage(), true);
        }
    }

    private String safeMonthSlug() {
        String text = monthField.getText();
        return (text == null || text.isBlank()) ? YearMonth.now().toString() : text.trim().replaceAll("[^0-9A-Za-z_-]", "_");
    }

    private VBox buildKpiCard(String title, String value, String accentHex) {
        VBox card = new VBox(6);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(12, 16, 12, 16));
        HBox.setHgrow(card, Priority.ALWAYS);

        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
        Label valueLbl = new Label(value);
        valueLbl.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: " + accentHex + ";");
        card.getChildren().addAll(titleLbl, valueLbl);
        return card;
    }

    private void setStatus(String message, boolean error) {
        statusLabel.setText(message == null ? "" : message);
        statusLabel.setStyle(error
                ? "-fx-text-fill: #DC2626; -fx-font-weight: bold; -fx-font-size: 12px;"
                : "-fx-text-fill: #15803D; -fx-font-weight: bold; -fx-font-size: 12px;");
    }
}
