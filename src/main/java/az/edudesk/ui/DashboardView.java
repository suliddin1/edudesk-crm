package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.DashboardMetrics;
import az.edudesk.model.NotificationLog;
import az.edudesk.model.User;
import az.edudesk.security.SessionManager;
import az.edudesk.service.DashboardService;
import javafx.geometry.Pos;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.Map;
import java.util.Objects;

/**
 * Live SQLite-backed executive dashboard displaying branch KPIs, monthly AZN revenue chart,
 * today's scheduled lessons, and recent SMS/WhatsApp notification activity.
 */
public class DashboardView extends VBox {

    private final DashboardService dashboardService;
    private final SessionManager sessionManager;

    public DashboardView(DashboardService dashboardService, SessionManager sessionManager) {
        this.dashboardService = Objects.requireNonNull(dashboardService, "dashboardService must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        setSpacing(20);
        reload();
    }

    public final void reload() {
        getChildren().clear();

        User user = sessionManager.requireCurrentUser();
        Label welcome = new Label(I18n.t("dashboard.welcome", user.fullName()));
        welcome.setStyle("-fx-font-size: 16px; -fx-text-fill: #334155;");

        Button refreshBtn = new Button(I18n.t("dashboard.refresh"));
        refreshBtn.getStyleClass().add("primary-button");
        refreshBtn.setOnAction(e -> reload());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox headerRow = new HBox(12, welcome, spacer, refreshBtn);
        headerRow.setAlignment(Pos.CENTER_LEFT);
        getChildren().add(headerRow);

        try {
            DashboardMetrics metrics = dashboardService.getCurrentSnapshot(sessionManager.getActiveBranchId());
            getChildren().addAll(
                    buildKpiRowPrimary(metrics),
                    buildKpiRowSecondary(metrics),
                    buildAnalyticsSplit(metrics)
            );
        } catch (SQLException e) {
            Label err = new Label("Failed to load dashboard metrics: " + e.getMessage());
            err.getStyleClass().add("error-label");
            getChildren().add(err);
        }
    }

    private HBox buildKpiRowPrimary(DashboardMetrics metrics) {
        HBox row = new HBox(16);
        row.getChildren().addAll(
                buildKpiCard(I18n.t("dashboard.kpi.students"), String.valueOf(metrics.activeStudents())),
                buildKpiCard(I18n.t("dashboard.kpi.teachers"), String.valueOf(metrics.activeTeachers())),
                buildKpiCard(I18n.t("dashboard.kpi.attendance"), String.format("%.1f%%", metrics.attendanceRatePct())),
                buildKpiCard(I18n.t("dashboard.kpi.revenue"), BrandConfig.get().formatMoney(metrics.monthlyRevenueAzn()))
        );
        return row;
    }

    private HBox buildKpiRowSecondary(DashboardMetrics metrics) {
        HBox row = new HBox(16);
        row.getChildren().addAll(
                buildKpiCard(I18n.t("dashboard.kpi.groups"), String.valueOf(metrics.activeGroups())),
                buildKpiCard(I18n.t("dashboard.kpi.leads"), String.valueOf(metrics.openLeads()))
        );
        return row;
    }

    private HBox buildAnalyticsSplit(DashboardMetrics metrics) {
        VBox chartCard = buildRevenueChartCard(metrics);
        HBox.setHgrow(chartCard, Priority.ALWAYS);

        VBox rightColumn = new VBox(16, buildTodaysLessonsCard(metrics), buildNotificationsCard(metrics));
        rightColumn.setPrefWidth(390);
        rightColumn.setMinWidth(320);

        HBox split = new HBox(16, chartCard, rightColumn);
        split.setFillHeight(true);
        return split;
    }

    private VBox buildRevenueChartCard(DashboardMetrics metrics) {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");

        Label title = new Label(I18n.t("dashboard.chart.revenue"));
        title.getStyleClass().add("section-title");

        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel(I18n.t("dashboard.chart.month"));
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel(I18n.t("dashboard.chart.amount"));

        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setPrefHeight(280);

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (Map.Entry<String, Double> entry : metrics.revenueByMonth().entrySet()) {
            series.getData().add(new XYChart.Data<>(entry.getKey(), entry.getValue()));
        }
        chart.getData().add(series);

        card.getChildren().addAll(title, chart);
        return card;
    }

    private VBox buildTodaysLessonsCard(DashboardMetrics metrics) {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");

        Label title = new Label(I18n.t("dashboard.todayLessons"));
        title.getStyleClass().add("section-title");
        card.getChildren().add(title);

        if (metrics.todaysLessons().isEmpty()) {
            Label empty = new Label(I18n.t("dashboard.todayLessons.empty"));
            empty.setStyle("-fx-text-fill: #64748B;");
            card.getChildren().add(empty);
            return card;
        }

        for (DashboardMetrics.LessonSummary lesson : metrics.todaysLessons()) {
            Label timeBadge = new Label(lesson.startTime() + " - " + lesson.endTime());
            timeBadge.getStyleClass().add("badge-pill");

            Label groupLbl = new Label(lesson.groupName());
            groupLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A;");

            Label metaLbl = new Label(lesson.teacherName() + " • " + lesson.roomName());
            metaLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");

            VBox row = new VBox(4, new HBox(8, timeBadge, groupLbl), metaLbl);
            row.getStyleClass().add("list-item-row");
            card.getChildren().add(row);
        }
        return card;
    }

    private VBox buildNotificationsCard(DashboardMetrics metrics) {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");

        Label title = new Label(I18n.t("dashboard.recentNotifications"));
        title.getStyleClass().add("section-title");
        card.getChildren().add(title);

        if (metrics.recentNotifications().isEmpty()) {
            Label empty = new Label(I18n.t("dashboard.recentNotifications.empty"));
            empty.setStyle("-fx-text-fill: #64748B;");
            card.getChildren().add(empty);
            return card;
        }

        for (NotificationLog log : metrics.recentNotifications()) {
            Label channelBadge = new Label(log.channel().name());
            channelBadge.getStyleClass().add("badge-pill");

            Label recipient = new Label(log.recipientName() != null ? log.recipientName() : log.recipientPhone());
            recipient.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A;");

            Label body = new Label(log.messageBody());
            body.setWrapText(true);
            body.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px;");

            VBox row = new VBox(4, new HBox(8, channelBadge, recipient), body);
            row.getStyleClass().add("list-item-row");
            card.getChildren().add(row);
        }
        return card;
    }

    private VBox buildKpiCard(String label, String value) {
        VBox card = new VBox(6);
        card.getStyleClass().add("kpi-card");
        HBox.setHgrow(card, Priority.ALWAYS);

        Label lbl = new Label(label);
        lbl.getStyleClass().add("kpi-label");
        Label val = new Label(value);
        val.getStyleClass().add("kpi-value");

        card.getChildren().addAll(lbl, val);
        return card;
    }
}
