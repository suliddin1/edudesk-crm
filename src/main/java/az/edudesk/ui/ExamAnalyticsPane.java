package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.GroupExamBenchmark;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.LeaderboardEntry;
import az.edudesk.model.Student;
import az.edudesk.model.StudentProgressPoint;
import az.edudesk.model.StudentStatus;
import az.edudesk.service.AcademicService;
import az.edudesk.service.ExamAnalyticsService;
import az.edudesk.service.StudentService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * JavaFX Exam Analytics tab combining:
 * 1) Student Progress LineChart (Student % vs Group Average % across exams),
 * 2) Group Benchmark BarChart (Group Average % vs ECTS Pass Rate %),
 * 3) Ranked Student Leaderboard with trend deltas and at-risk alert indicator.
 */
public class ExamAnalyticsPane extends VBox {

    private final ExamAnalyticsService analyticsService;
    private final AcademicService academicService;
    private final StudentService studentService;

    private final ComboBox<GroupSummary> groupFilterBox = new ComboBox<>();
    private final ComboBox<Student> studentPickerBox = new ComboBox<>();
    private final Label atRiskBadge = new Label();
    private final Label progressSummaryBadge = new Label();
    private final Label statusBanner = new Label();

    private final LineChart<String, Number> progressChart;
    private final BarChart<String, Number> groupBenchmarkChart;
    private final TableView<LeaderboardEntry> leaderboardTable = new TableView<>();

    public ExamAnalyticsPane(
            ExamAnalyticsService analyticsService,
            AcademicService academicService,
            StudentService studentService
    ) {
        this.analyticsService = Objects.requireNonNull(analyticsService, "analyticsService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");

        setSpacing(14);
        setStyle("-fx-padding: 12 0 0 0;");
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        progressChart = createProgressChart();
        groupBenchmarkChart = createGroupBenchmarkChart();

        HBox toolbar = buildToolbar();
        HBox chartsRow = buildChartsRow();
        VBox leaderboardCard = buildLeaderboardCard();
        VBox.setVgrow(leaderboardCard, Priority.ALWAYS);

        getChildren().addAll(toolbar, statusBanner, chartsRow, leaderboardCard);
        loadFiltersAndData();
    }

    private HBox buildToolbar() {
        groupFilterBox.setPrefWidth(220);
        groupFilterBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                return g == null ? I18n.t("schedule.filter.allGroups") : g.group().name() + " (" + g.subjectName() + ")";
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        });
        groupFilterBox.setOnAction(e -> reloadAnalytics());

        studentPickerBox.setPrefWidth(220);
        studentPickerBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Student s) {
                return s == null ? "" : s.fullName() + " (" + s.qrToken() + ")";
            }

            @Override
            public Student fromString(String s) {
                return null;
            }
        });
        studentPickerBox.setOnAction(e -> reloadStudentProgressChart());

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reloadAnalytics());

        atRiskBadge.setVisible(false);
        atRiskBadge.setManaged(false);
        atRiskBadge.setStyle("-fx-background-color: #FEF2F2; -fx-text-fill: #B91C1C; -fx-border-color: #FECACA; -fx-border-radius: 14; -fx-background-radius: 14; -fx-padding: 5 12; -fx-font-size: 12px; -fx-font-weight: bold;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, groupFilterBox, studentPickerBox, refreshBtn, spacer, atRiskBadge);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private HBox buildChartsRow() {
        Label progressTitle = new Label(I18n.t("exams.analytics.progressTitle"));
        progressTitle.getStyleClass().add("section-title");
        progressSummaryBadge.getStyleClass().add("badge-pill");
        Region pSpacer = new Region();
        HBox.setHgrow(pSpacer, Priority.ALWAYS);
        HBox progressHeader = new HBox(8, progressTitle, pSpacer, progressSummaryBadge);
        progressHeader.setAlignment(Pos.CENTER_LEFT);

        VBox progressCard = new VBox(8, progressHeader, progressChart);
        progressCard.getStyleClass().add("panel-card");
        HBox.setHgrow(progressCard, Priority.ALWAYS);

        Label benchmarkTitle = new Label(I18n.t("exams.analytics.benchmarkTitle"));
        benchmarkTitle.getStyleClass().add("section-title");
        VBox benchmarkCard = new VBox(8, benchmarkTitle, groupBenchmarkChart);
        benchmarkCard.getStyleClass().add("panel-card");
        HBox.setHgrow(benchmarkCard, Priority.ALWAYS);

        return new HBox(14, progressCard, benchmarkCard);
    }

    @SuppressWarnings("unchecked")
    private VBox buildLeaderboardCard() {
        Label title = new Label(I18n.t("exams.analytics.leaderboardTitle"));
        title.getStyleClass().add("section-title");

        leaderboardTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        leaderboardTable.setPrefHeight(260);

        TableColumn<LeaderboardEntry, String> rankCol = new TableColumn<>("#");
        rankCol.setMaxWidth(60);
        rankCol.setCellValueFactory(c -> new SimpleStringProperty(formatRank(c.getValue().rank())));

        TableColumn<LeaderboardEntry, String> studentCol = new TableColumn<>(I18n.t("attendance.reports.col.student"));
        studentCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().studentName()));

        TableColumn<LeaderboardEntry, String> groupCol = new TableColumn<>(I18n.t("attendance.group"));
        groupCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName()));

        TableColumn<LeaderboardEntry, String> examsCol = new TableColumn<>(I18n.t("exams.analytics.col.exams"));
        examsCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().examsTaken())));

        TableColumn<LeaderboardEntry, String> avgCol = new TableColumn<>(I18n.t("exams.analytics.col.avgPct"));
        avgCol.setCellValueFactory(c -> new SimpleStringProperty(String.format(Locale.US, "%.1f%%", c.getValue().averagePct())));

        TableColumn<LeaderboardEntry, String> bestCol = new TableColumn<>(I18n.t("exams.analytics.col.bestPct"));
        bestCol.setCellValueFactory(c -> new SimpleStringProperty(String.format(Locale.US, "%.1f%%", c.getValue().bestPct())));

        TableColumn<LeaderboardEntry, String> trendCol = new TableColumn<>(I18n.t("exams.analytics.col.trend"));
        trendCol.setCellValueFactory(c -> new SimpleStringProperty(formatTrend(c.getValue().trendDeltaPct())));

        TableColumn<LeaderboardEntry, String> gradeCol = new TableColumn<>(I18n.t("exams.analytics.col.grade"));
        gradeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().letterGrade()));

        leaderboardTable.getColumns().setAll(rankCol, studentCol, groupCol, examsCol, avgCol, bestCol, trendCol, gradeCol);
        leaderboardTable.getSelectionModel().selectedItemProperty().addListener((obs, o, selected) -> {
            if (selected != null) {
                studentPickerBox.getItems().stream()
                        .filter(s -> s.id() == selected.studentId())
                        .findFirst()
                        .ifPresent(studentPickerBox::setValue);
            }
        });

        VBox card = new VBox(8, title, leaderboardTable);
        card.getStyleClass().add("panel-card");
        VBox.setVgrow(leaderboardTable, Priority.ALWAYS);
        return card;
    }

    private LineChart<String, Number> createProgressChart() {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis(0, 100, 20);
        yAxis.setLabel("%");
        LineChart<String, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setPrefHeight(260);
        chart.setLegendVisible(true);
        return chart;
    }

    private BarChart<String, Number> createGroupBenchmarkChart() {
        CategoryAxis xAxis = new CategoryAxis();
        NumberAxis yAxis = new NumberAxis(0, 100, 20);
        yAxis.setLabel("%");
        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setAnimated(false);
        chart.setPrefHeight(260);
        chart.setLegendVisible(true);
        return chart;
    }

    private void loadFiltersAndData() {
        try {
            List<GroupSummary> groups = academicService.listGroupSummaries(null, true);
            groupFilterBox.getItems().clear();
            groupFilterBox.getItems().add(null);
            groupFilterBox.getItems().addAll(groups);
            groupFilterBox.setValue(null);

            List<Student> students = studentService.listActiveBranchStudents(null, StudentStatus.ACTIVE);
            studentPickerBox.setItems(FXCollections.observableArrayList(students));
            if (!students.isEmpty()) {
                studentPickerBox.setValue(students.get(0));
            }
            reloadAnalytics();
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage());
        }
    }

    public final void reloadAnalytics() {
        reloadStudentProgressChart();
        reloadGroupBenchmarks();
        reloadLeaderboard();
    }

    private void reloadStudentProgressChart() {
        progressChart.getData().clear();
        Student student = studentPickerBox.getValue();
        if (student == null) {
            progressSummaryBadge.setText(I18n.t("exams.analytics.noData"));
            return;
        }
        GroupSummary groupFilter = groupFilterBox.getValue();
        Long groupId = groupFilter != null ? groupFilter.group().id() : null;
        try {
            ExamAnalyticsService.StudentProgressReport report = analyticsService.getStudentProgress(student.id(), groupId);
            if (!report.hasData()) {
                progressSummaryBadge.setText(I18n.t("exams.analytics.noData"));
                return;
            }

            XYChart.Series<String, Number> studentSeries = new XYChart.Series<>();
            studentSeries.setName(student.fullName());

            XYChart.Series<String, Number> groupSeries = new XYChart.Series<>();
            groupSeries.setName(I18n.t("exams.analytics.groupAvgSeries"));

            for (StudentProgressPoint pt : report.points()) {
                String label = pt.examDate() + "\n" + truncate(pt.examTitle(), 16);
                studentSeries.getData().add(new XYChart.Data<>(label, pt.studentPct()));
                groupSeries.getData().add(new XYChart.Data<>(label, pt.groupAveragePct()));
            }
            progressChart.getData().addAll(studentSeries, groupSeries);
            progressSummaryBadge.setText(I18n.t(
                    "exams.analytics.progressSummary",
                    report.averagePct(), report.latestPct(), formatTrend(report.trendDeltaPct())
            ));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage());
        }
    }

    private void reloadGroupBenchmarks() {
        groupBenchmarkChart.getData().clear();
        try {
            List<GroupExamBenchmark> benchmarks = analyticsService.getGroupBenchmarks();
            if (benchmarks.isEmpty()) {
                return;
            }
            XYChart.Series<String, Number> avgSeries = new XYChart.Series<>();
            avgSeries.setName(I18n.t("exams.analytics.col.avgPct"));

            XYChart.Series<String, Number> passSeries = new XYChart.Series<>();
            passSeries.setName(I18n.t("exams.analytics.passRateSeries"));

            for (GroupExamBenchmark b : benchmarks) {
                avgSeries.getData().add(new XYChart.Data<>(b.groupName(), b.averagePct()));
                passSeries.getData().add(new XYChart.Data<>(b.groupName(), b.passRatePct()));
            }
            groupBenchmarkChart.getData().addAll(avgSeries, passSeries);
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage());
        }
    }

    private void reloadLeaderboard() {
        GroupSummary groupFilter = groupFilterBox.getValue();
        Long groupId = groupFilter != null ? groupFilter.group().id() : null;
        try {
            List<LeaderboardEntry> entries = analyticsService.getLeaderboard(groupId, 50);
            leaderboardTable.setItems(FXCollections.observableArrayList(entries));

            List<LeaderboardEntry> atRisk = analyticsService.findAtRiskStudents(
                    groupId, ExamAnalyticsService.DEFAULT_AT_RISK_THRESHOLD_PCT
            );
            if (atRisk.isEmpty()) {
                atRiskBadge.setVisible(false);
                atRiskBadge.setManaged(false);
            } else {
                atRiskBadge.setText(I18n.t("exams.analytics.atRiskBadge", atRisk.size()));
                atRiskBadge.setVisible(true);
                atRiskBadge.setManaged(true);
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage());
        }
    }

    private String formatRank(int rank) {
        return switch (rank) {
            case 1 -> "🥇 1";
            case 2 -> "🥈 2";
            case 3 -> "🥉 3";
            default -> "#" + rank;
        };
    }

    private String formatTrend(double delta) {
        if (delta > 0.0) {
            return String.format(Locale.US, "+%.1f%%", delta);
        }
        return String.format(Locale.US, "%.1f%%", delta);
    }

    private String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text != null ? text : "";
        }
        return text.substring(0, maxLen - 1) + "…";
    }

    private void showBanner(String message) {
        statusBanner.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;");
        statusBanner.setText(message);
        statusBanner.setVisible(true);
        statusBanner.setManaged(true);
    }
}
