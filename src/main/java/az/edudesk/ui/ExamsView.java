package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.Exam;
import az.edudesk.model.ExamScoreRow;
import az.edudesk.model.ExamSummary;
import az.edudesk.model.GroupSummary;
import az.edudesk.service.AcademicService;
import az.edudesk.service.ExamAnalyticsService;
import az.edudesk.service.ExamService;
import az.edudesk.service.StudentService;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * JavaFX Exams & Mock Tests workspace featuring:
 * 1) Exam creation, group filtering, inline ECTS grading sheet, parent WhatsApp alerts, and CSV import/export,
 * 2) Student progress dynamics LineChart, group benchmark BarChart, and ranked leaderboard.
 */
public class ExamsView extends VBox {

    private final ExamService examService;
    private final AcademicService academicService;
    private final ExamAnalyticsPane analyticsPane;

    private final ComboBox<GroupSummary> groupFilterBox = new ComboBox<>();
    private final Label statusBanner = new Label();

    // Collapsible Create Exam form
    private final VBox createFormCard = new VBox(10);
    private final ComboBox<GroupSummary> formGroupBox = new ComboBox<>();
    private final TextField formTitleField = new TextField();
    private final DatePicker formDatePicker = new DatePicker(LocalDate.now());
    private final TextField formMaxScoreField = new TextField("100");

    // Left: Exam list
    private final ListView<ExamSummary> examListView = new ListView<>();

    // Right: Grading Sheet
    private final VBox gradingPane = new VBox(12);
    private final Label sheetTitleLbl = new Label();
    private final Label sheetStatsBadge = new Label();
    private final VBox rowsHost = new VBox(8);
    private final CheckBox notifyParentsCheck = new CheckBox();
    private final Button importCsvBtn = new Button();
    private final Button exportCsvBtn = new Button();
    private final Button deleteExamBtn = new Button();
    private final Button saveGradesBtn = new Button();

    private ExamSummary selectedExam;
    private final Map<Long, TextField> scoreFields = new LinkedHashMap<>();
    private final Map<Long, TextField> remarkFields = new LinkedHashMap<>();

    public ExamsView(
            ExamService examService,
            ExamAnalyticsService examAnalyticsService,
            AcademicService academicService,
            StudentService studentService
    ) {
        this.examService = Objects.requireNonNull(examService, "examService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");
        Objects.requireNonNull(examAnalyticsService, "examAnalyticsService must not be null");
        Objects.requireNonNull(studentService, "studentService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        HBox toolbar = buildToolbar();
        buildCreateExamForm();
        HBox mainSplit = buildMainSplit();
        VBox.setVgrow(mainSplit, Priority.ALWAYS);

        VBox gradingTabContent = new VBox(14, toolbar, statusBanner, createFormCard, mainSplit);
        gradingTabContent.setStyle("-fx-padding: 12 0 0 0;");

        Tab gradingTab = new Tab(I18n.t("exams.tab.grading"), gradingTabContent);
        gradingTab.setClosable(false);

        this.analyticsPane = new ExamAnalyticsPane(examAnalyticsService, academicService, studentService);
        Tab analyticsTab = new Tab(I18n.t("exams.tab.analytics"), analyticsPane);
        analyticsTab.setClosable(false);

        TabPane tabPane = new TabPane(gradingTab, analyticsTab);
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == analyticsTab) {
                analyticsPane.reloadAnalytics();
            }
        });
        VBox.setVgrow(tabPane, Priority.ALWAYS);
        getChildren().add(tabPane);

        loadGroupsAndExams();
    }

    private HBox buildToolbar() {
        configureGroupCombo(groupFilterBox, true);
        groupFilterBox.setOnAction(e -> reloadExams(null));

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reloadExams(selectedExam != null ? selectedExam.exam().id() : null));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, groupFilterBox, refreshBtn, spacer);
        bar.setAlignment(Pos.CENTER_LEFT);

        if (examService.canManageExams()) {
            Button addBtn = new Button(I18n.t("exams.addToggle"));
            addBtn.getStyleClass().add("primary-button");
            addBtn.setOnAction(e -> toggleCreateForm());
            bar.getChildren().add(addBtn);
        }
        return bar;
    }

    private void buildCreateExamForm() {
        createFormCard.getStyleClass().add("panel-card");
        createFormCard.setVisible(false);
        createFormCard.setManaged(false);

        Label title = new Label(I18n.t("exams.form.title"));
        title.getStyleClass().add("section-title");

        configureGroupCombo(formGroupBox, false);
        formTitleField.setPromptText(I18n.t("exams.form.namePrompt"));
        formTitleField.setPrefWidth(260);
        formMaxScoreField.setPrefWidth(100);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.add(new Label(I18n.t("attendance.group")), 0, 0);
        grid.add(formGroupBox, 0, 1);
        grid.add(new Label(I18n.t("exams.form.name")), 1, 0);
        grid.add(formTitleField, 1, 1);
        grid.add(new Label(I18n.t("exams.form.date")), 2, 0);
        grid.add(formDatePicker, 2, 1);
        grid.add(new Label(I18n.t("exams.form.maxScore")), 3, 0);
        grid.add(formMaxScoreField, 3, 1);

        Button submitBtn = new Button(I18n.t("exams.form.submit"));
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.setOnAction(e -> handleCreateExam());

        Button cancelBtn = new Button(I18n.t("schedule.cancelBtn"));
        cancelBtn.setOnAction(e -> toggleCreateForm());

        createFormCard.getChildren().setAll(title, grid, new HBox(10, submitBtn, cancelBtn));
    }

    private HBox buildMainSplit() {
        examListView.setPrefWidth(340);
        examListView.setMinWidth(300);
        examListView.setPrefHeight(480);
        examListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ExamSummary item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    return;
                }
                Label t = new Label(item.exam().title());
                t.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 13px;");
                Label sub = new Label(item.groupName() + " • " + item.exam().examDate());
                sub.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");
                Label stats = new Label(I18n.t(
                        "exams.list.meta",
                        item.gradedCount(), item.enrolledCount(), item.averagePct()
                ));
                stats.setStyle("-fx-text-fill: #1D4ED8; -fx-font-size: 11px; -fx-font-weight: bold;");
                VBox box = new VBox(3, t, sub, stats);
                box.setStyle("-fx-padding: 6 4;");
                setGraphic(box);
            }
        });
        examListView.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> loadSelectedExam(sel));

        Label listHeading = new Label(I18n.t("exams.list.title"));
        listHeading.getStyleClass().add("section-title");
        VBox leftCard = new VBox(10, listHeading, examListView);
        leftCard.getStyleClass().add("panel-card");
        VBox.setVgrow(examListView, Priority.ALWAYS);

        // Right grading pane
        sheetTitleLbl.getStyleClass().add("section-title");
        sheetTitleLbl.setText(I18n.t("exams.sheet.selectHint"));
        sheetStatsBadge.getStyleClass().add("badge-pill");
        sheetStatsBadge.setVisible(false);

        importCsvBtn.setText(I18n.t("exams.csv.import"));
        importCsvBtn.setDisable(true);
        importCsvBtn.setOnAction(e -> handleImportCsv());

        exportCsvBtn.setText(I18n.t("exams.csv.export"));
        exportCsvBtn.setDisable(true);
        exportCsvBtn.setOnAction(e -> handleExportCsv());

        deleteExamBtn.setText(I18n.t("finance.cashflow.delete"));
        deleteExamBtn.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-background-radius: 6; -fx-padding: 6 10; -fx-cursor: hand;");
        deleteExamBtn.setVisible(examService.canDeleteExams());
        deleteExamBtn.setManaged(examService.canDeleteExams());
        deleteExamBtn.setDisable(true);
        deleteExamBtn.setOnAction(e -> handleDeleteExam());

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        HBox headerRow = new HBox(10, sheetTitleLbl, sheetStatsBadge, headerSpacer);
        headerRow.setAlignment(Pos.CENTER_LEFT);
        if (examService.canManageExams()) {
            headerRow.getChildren().add(importCsvBtn);
        }
        headerRow.getChildren().addAll(exportCsvBtn, deleteExamBtn);

        notifyParentsCheck.setText(I18n.t("exams.notifyParents"));
        saveGradesBtn.setText(I18n.t("exams.saveGrades"));
        saveGradesBtn.getStyleClass().add("primary-button");
        saveGradesBtn.setDisable(true);
        saveGradesBtn.setOnAction(e -> handleSaveGrades());

        Region footerSpacer = new Region();
        HBox.setHgrow(footerSpacer, Priority.ALWAYS);
        HBox footerRow = new HBox(12, notifyParentsCheck, footerSpacer, saveGradesBtn);
        footerRow.setAlignment(Pos.CENTER_LEFT);
        footerRow.setVisible(examService.canManageExams());
        footerRow.setManaged(examService.canManageExams());

        gradingPane.getStyleClass().add("panel-card");
        gradingPane.getChildren().setAll(headerRow, rowsHost, footerRow);
        HBox.setHgrow(gradingPane, Priority.ALWAYS);

        return new HBox(14, leftCard, gradingPane);
    }

    private void loadGroupsAndExams() {
        try {
            List<GroupSummary> groups = academicService.listGroupSummaries(null, true);
            groupFilterBox.getItems().clear();
            groupFilterBox.getItems().add(null);
            groupFilterBox.getItems().addAll(groups);
            groupFilterBox.setValue(null);

            formGroupBox.setItems(FXCollections.observableArrayList(groups));
            if (!groups.isEmpty()) {
                formGroupBox.setValue(groups.get(0));
            }
            reloadExams(null);
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void reloadExams(Long selectExamId) {
        GroupSummary filter = groupFilterBox.getValue();
        Long groupId = filter != null ? filter.group().id() : null;
        try {
            List<ExamSummary> exams = examService.listExams(groupId);
            examListView.setItems(FXCollections.observableArrayList(exams));
            if (exams.isEmpty()) {
                loadSelectedExam(null);
                return;
            }
            ExamSummary toSelect = exams.get(0);
            if (selectExamId != null) {
                toSelect = exams.stream()
                        .filter(e -> e.exam().id() == selectExamId)
                        .findFirst()
                        .orElse(exams.get(0));
            }
            examListView.getSelectionModel().select(toSelect);
            loadSelectedExam(toSelect);
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void loadSelectedExam(ExamSummary summary) {
        this.selectedExam = summary;
        rowsHost.getChildren().clear();
        scoreFields.clear();
        remarkFields.clear();

        if (summary == null) {
            sheetTitleLbl.setText(I18n.t("exams.sheet.selectHint"));
            sheetStatsBadge.setVisible(false);
            importCsvBtn.setDisable(true);
            exportCsvBtn.setDisable(true);
            deleteExamBtn.setDisable(true);
            saveGradesBtn.setDisable(true);
            return;
        }

        sheetTitleLbl.setText(summary.exam().title() + " (" + summary.groupName() + ")");
        sheetStatsBadge.setText(I18n.t("exams.sheet.stats", summary.averagePct(), summary.highestScore(), summary.exam().maxScore()));
        sheetStatsBadge.setVisible(true);
        importCsvBtn.setDisable(false);
        exportCsvBtn.setDisable(false);
        deleteExamBtn.setDisable(false);
        saveGradesBtn.setDisable(false);

        try {
            List<ExamScoreRow> rows = examService.loadGradingSheet(summary.exam().id());
            if (rows.isEmpty()) {
                Label empty = new Label(I18n.t("attendance.emptyGroup"));
                empty.setStyle("-fx-text-fill: #64748B;");
                rowsHost.getChildren().add(empty);
                return;
            }
            boolean editable = examService.canManageExams();
            for (ExamScoreRow row : rows) {
                rowsHost.getChildren().add(buildScoreRow(row, editable));
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private HBox buildScoreRow(ExamScoreRow row, boolean editable) {
        Label nameLbl = new Label(row.studentName());
        nameLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 13px;");
        Label tokenLbl = new Label(row.qrToken());
        tokenLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px; -fx-font-family: monospace;");
        VBox studentBox = new VBox(2, nameLbl, tokenLbl);
        studentBox.setPrefWidth(210);

        TextField scoreField = new TextField(row.score() != null ? String.format(Locale.US, "%.1f", row.score()) : "");
        scoreField.setPromptText("0 - " + String.format(Locale.US, "%.0f", row.maxScore()));
        scoreField.setPrefWidth(88);
        scoreField.setDisable(!editable);
        scoreFields.put(row.studentId(), scoreField);

        Label maxLbl = new Label("/ " + String.format(Locale.US, "%.0f", row.maxScore()));
        maxLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");

        Label gradeBadge = new Label(formatGradeBadge(row.score(), row.maxScore()));
        gradeBadge.getStyleClass().add("badge-pill");
        gradeBadge.setMinWidth(85);
        gradeBadge.setAlignment(Pos.CENTER);

        scoreField.textProperty().addListener((obs, o, newText) -> {
            Double parsed = tryParseScore(newText);
            gradeBadge.setText(formatGradeBadge(parsed, row.maxScore()));
        });

        TextField remarkField = new TextField(row.remarks() != null ? row.remarks() : "");
        remarkField.setPromptText(I18n.t("exams.remarksPrompt"));
        remarkField.setDisable(!editable);
        HBox.setHgrow(remarkField, Priority.ALWAYS);
        remarkFields.put(row.studentId(), remarkField);

        HBox container = new HBox(10, studentBox, scoreField, maxLbl, gradeBadge, remarkField);
        container.setAlignment(Pos.CENTER_LEFT);
        container.getStyleClass().add("list-item-row");
        return container;
    }

    private void handleCreateExam() {
        GroupSummary group = formGroupBox.getValue();
        if (group == null) {
            showBanner(I18n.t("exams.error.selectGroup"), true);
            return;
        }
        double maxScore;
        try {
            maxScore = Double.parseDouble(formMaxScoreField.getText().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            showBanner(I18n.t("exams.error.invalidScore"), true);
            return;
        }
        LocalDate date = formDatePicker.getValue() != null ? formDatePicker.getValue() : LocalDate.now();
        try {
            Exam created = examService.createExam(group.group().id(), formTitleField.getText(), date, maxScore);
            formTitleField.clear();
            toggleCreateForm();
            reloadExams(created.id());
            showBanner(I18n.t("exams.created", created.title()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleSaveGrades() {
        if (selectedExam == null) {
            return;
        }
        Map<Long, Double> scores = new LinkedHashMap<>();
        Map<Long, String> remarks = new LinkedHashMap<>();
        for (Map.Entry<Long, TextField> entry : scoreFields.entrySet()) {
            String raw = entry.getValue().getText().trim();
            if (raw.isEmpty()) {
                continue;
            }
            Double val = tryParseScore(raw);
            if (val == null) {
                showBanner(I18n.t("exams.error.invalidScore"), true);
                return;
            }
            scores.put(entry.getKey(), val);
            TextField remarkField = remarkFields.get(entry.getKey());
            if (remarkField != null) {
                remarks.put(entry.getKey(), remarkField.getText());
            }
        }
        try {
            ExamService.GradeSaveResult res = examService.saveGrades(
                    selectedExam.exam().id(), scores, remarks, notifyParentsCheck.isSelected()
            );
            String msg = res.notificationsQueued() > 0
                    ? I18n.t("exams.savedWithAlerts", res.savedCount(), res.notificationsQueued())
                    : I18n.t("exams.saved", res.savedCount());
            showBanner(msg, false);
            reloadExams(selectedExam.exam().id());
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleExportCsv() {
        if (selectedExam == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("exams.csv.export"));
        chooser.setInitialFileName("exam-" + selectedExam.exam().id() + "-" + selectedExam.exam().examDate() + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV File", "*.csv"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            examService.exportGradesToCsv(selectedExam.exam().id(), file.toPath());
            showBanner(I18n.t("exams.csv.exported", file.getName()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleImportCsv() {
        if (selectedExam == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("exams.csv.import"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV File", "*.csv"));
        File file = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            ExamService.CsvImportSummary summary = examService.importGradesFromCsv(
                    selectedExam.exam().id(), file.toPath(), notifyParentsCheck.isSelected()
            );
            showBanner(I18n.t("exams.csv.imported", summary.importedCount(), summary.skippedCount()), summary.importedCount() == 0);
            reloadExams(selectedExam.exam().id());
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleDeleteExam() {
        if (selectedExam == null) {
            return;
        }
        String title = selectedExam.exam().title();
        try {
            if (examService.deleteExam(selectedExam.exam().id())) {
                showBanner(I18n.t("exams.deleted", title), false);
                reloadExams(null);
            }
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void toggleCreateForm() {
        boolean show = !createFormCard.isVisible();
        createFormCard.setVisible(show);
        createFormCard.setManaged(show);
    }

    private void configureGroupCombo(ComboBox<GroupSummary> combo, boolean allowAll) {
        combo.setPrefWidth(230);
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                if (g == null) {
                    return allowAll ? I18n.t("schedule.filter.allGroups") : "";
                }
                return g.group().name() + " (" + g.subjectName() + ")";
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        });
    }

    private Double tryParseScore(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String formatGradeBadge(Double score, double maxScore) {
        if (score == null || score < 0.0 || score > maxScore) {
            return "—";
        }
        ExamScoreRow probe = new ExamScoreRow(1L, "x", "x", "", score, maxScore, null);
        return String.format(Locale.US, "%.1f%% • %s", probe.percentage(), probe.letterGrade());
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
