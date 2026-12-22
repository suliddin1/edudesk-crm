package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.Branch;
import az.edudesk.model.ChildMood;
import az.edudesk.model.KindergartenDailyReport;
import az.edudesk.model.MealStatus;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import az.edudesk.service.KindergartenReportService;
import az.edudesk.service.StudentService;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Kindergarten Mode (Bağça Rejimi) daily care & activity report workspace:
 * meal consumption, nap duration, mood, daily activities, and one-click parent WhatsApp alerts.
 */
public class KindergartenDailyReportView extends VBox {

    private final KindergartenReportService reportService;
    private final StudentService studentService;

    private final DatePicker datePicker = new DatePicker(LocalDate.now());
    private final Label modeBadge = new Label();
    private final HBox kpiRow = new HBox(14);

    private final ComboBox<Student> studentCombo = new ComboBox<>();
    private final ComboBox<MealStatus> mealCombo = new ComboBox<>();
    private final TextField mealNotesField = new TextField();
    private final Spinner<Integer> napSpinner = new Spinner<>(0, 360, 60, 15);
    private final TextField napNotesField = new TextField();
    private final ComboBox<ChildMood> moodCombo = new ComboBox<>();
    private final TextArea activitiesArea = new TextArea();
    private final TextArea teacherNotesArea = new TextArea();
    private final CheckBox notifyParentCheck = new CheckBox();
    private final Label feedbackLabel = new Label();

    private final VBox reportsFeed = new VBox(10);

    public KindergartenDailyReportView(KindergartenReportService reportService, StudentService studentService) {
        this.reportService = Objects.requireNonNull(reportService, "reportService must not be null");
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");

        setSpacing(16);
        setPadding(new Insets(4, 0, 16, 0));

        getChildren().addAll(buildHeader(), kpiRow, buildWorkspaceBody());
        configureControls();
        loadStudents();
        refreshAll();
    }

    private HBox buildHeader() {
        HBox bar = new HBox(12);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("card");
        bar.setPadding(new Insets(12, 16, 12, 16));

        Label dateLabel = new Label(I18n.t("kindergarten.date"));
        dateLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #334155;");
        datePicker.setOnAction(e -> refreshAll());

        Button refreshBtn = new Button(I18n.t("common.refresh"));
        refreshBtn.getStyleClass().add("secondary-button");
        refreshBtn.setOnAction(e -> {
            loadStudents();
            refreshAll();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        modeBadge.setStyle("-fx-padding: 6 12; -fx-background-radius: 14; -fx-font-weight: bold; -fx-font-size: 12px;");

        bar.getChildren().addAll(dateLabel, datePicker, refreshBtn, spacer, modeBadge);
        return bar;
    }

    private HBox buildWorkspaceBody() {
        VBox formCard = buildEntryFormCard();
        formCard.setPrefWidth(410);
        formCard.setMinWidth(370);

        VBox feedCard = new VBox(12);
        feedCard.getStyleClass().add("card");
        feedCard.setPadding(new Insets(16));
        HBox.setHgrow(feedCard, Priority.ALWAYS);

        Label feedTitle = new Label(I18n.t("kindergarten.feed.title"));
        feedTitle.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");
        feedCard.getChildren().addAll(feedTitle, reportsFeed);

        HBox body = new HBox(16, formCard, feedCard);
        body.setAlignment(Pos.TOP_LEFT);
        return body;
    }

    private VBox buildEntryFormCard() {
        VBox card = new VBox(12);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(16));

        Label title = new Label(I18n.t("kindergarten.form.title"));
        title.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);

        studentCombo.setMaxWidth(Double.MAX_VALUE);
        mealCombo.setMaxWidth(Double.MAX_VALUE);
        moodCombo.setMaxWidth(Double.MAX_VALUE);
        napSpinner.setEditable(true);
        napSpinner.setMaxWidth(Double.MAX_VALUE);

        mealNotesField.setPromptText(I18n.t("kindergarten.form.mealNotesPrompt"));
        napNotesField.setPromptText(I18n.t("kindergarten.form.napNotesPrompt"));

        activitiesArea.setPrefRowCount(2);
        activitiesArea.setWrapText(true);
        activitiesArea.setPromptText(I18n.t("kindergarten.form.activitiesPrompt"));

        teacherNotesArea.setPrefRowCount(2);
        teacherNotesArea.setWrapText(true);
        teacherNotesArea.setPromptText(I18n.t("kindergarten.form.teacherNotesPrompt"));

        int row = 0;
        grid.add(new Label(I18n.t("kindergarten.form.child")), 0, row);
        grid.add(studentCombo, 1, row++);

        grid.add(new Label(I18n.t("kindergarten.form.mealStatus")), 0, row);
        grid.add(mealCombo, 1, row++);

        grid.add(new Label(I18n.t("kindergarten.form.mealNotes")), 0, row);
        grid.add(mealNotesField, 1, row++);

        grid.add(new Label(I18n.t("kindergarten.form.napMinutes")), 0, row);
        grid.add(napSpinner, 1, row++);

        grid.add(new Label(I18n.t("kindergarten.form.napNotes")), 0, row);
        grid.add(napNotesField, 1, row++);

        grid.add(new Label(I18n.t("kindergarten.form.mood")), 0, row);
        grid.add(moodCombo, 1, row++);

        grid.add(new Label(I18n.t("kindergarten.form.activities")), 0, row);
        grid.add(activitiesArea, 1, row++);

        grid.add(new Label(I18n.t("kindergarten.form.teacherNotes")), 0, row);
        grid.add(teacherNotesArea, 1, row);

        GridPane.setHgrow(studentCombo, Priority.ALWAYS);

        notifyParentCheck.setText(I18n.t("kindergarten.form.notifyParent"));
        notifyParentCheck.setSelected(true);

        Button saveBtn = new Button(I18n.t("kindergarten.form.saveBtn"));
        saveBtn.getStyleClass().add("primary-button");
        saveBtn.setMaxWidth(Double.MAX_VALUE);
        saveBtn.setOnAction(e -> handleSaveReport());

        feedbackLabel.setWrapText(true);
        feedbackLabel.setStyle("-fx-font-size: 12px;");

        card.getChildren().addAll(title, grid, notifyParentCheck, saveBtn, feedbackLabel);
        return card;
    }

    private void configureControls() {
        studentCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(Student s) {
                return s == null ? "" : s.fullName();
            }

            @Override
            public Student fromString(String s) {
                return null;
            }
        });

        mealCombo.getItems().setAll(MealStatus.values());
        mealCombo.setValue(MealStatus.FULL);
        mealCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(MealStatus status) {
                return status == null ? "" : I18n.t("kindergarten.meal." + status.name());
            }

            @Override
            public MealStatus fromString(String s) {
                return null;
            }
        });

        moodCombo.getItems().setAll(ChildMood.values());
        moodCombo.setValue(ChildMood.HAPPY);
        moodCombo.setConverter(new StringConverter<>() {
            @Override
            public String toString(ChildMood mood) {
                return mood == null ? "" : I18n.t("kindergarten.mood." + mood.name());
            }

            @Override
            public ChildMood fromString(String s) {
                return null;
            }
        });
    }

    private void loadStudents() {
        try {
            List<Student> students = studentService.listActiveBranchStudents("", StudentStatus.ACTIVE);
            studentCombo.getItems().setAll(students);
            if (!students.isEmpty() && studentCombo.getValue() == null) {
                studentCombo.setValue(students.get(0));
            }
        } catch (SQLException e) {
            setFeedback(e.getMessage(), true);
        }
    }

    private void refreshAll() {
        LocalDate date = datePicker.getValue() == null ? LocalDate.now() : datePicker.getValue();
        try {
            updateBranchModeBadge();
            KindergartenReportService.KindergartenDailySummary summary = reportService.summarizeForDate(date);
            kpiRow.getChildren().setAll(
                    buildKpiCard(I18n.t("kindergarten.kpi.logged"), String.valueOf(summary.totalReports()), "#2563EB"),
                    buildKpiCard(I18n.t("kindergarten.kpi.fullMeal"), String.valueOf(summary.fullMealCount()), "#059669"),
                    buildKpiCard(I18n.t("kindergarten.kpi.avgNap"), summary.averageNapMinutes() + " min", "#7C3AED"),
                    buildKpiCard(I18n.t("kindergarten.kpi.positiveMood"), String.valueOf(summary.happyOrCalmCount()), "#D97706")
            );

            List<KindergartenDailyReport> reports = reportService.listReportsForDate(date);
            reportsFeed.getChildren().clear();
            if (reports.isEmpty()) {
                Label empty = new Label(I18n.t("kindergarten.feed.empty"));
                empty.setStyle("-fx-text-fill: #64748B; -fx-padding: 16 0;");
                reportsFeed.getChildren().add(empty);
                return;
            }
            for (KindergartenDailyReport report : reports) {
                reportsFeed.getChildren().add(buildReportCard(report));
            }
        } catch (Exception e) {
            setFeedback(e.getMessage(), true);
        }
    }

    private void updateBranchModeBadge() throws SQLException {
        Optional<Branch> branchOpt = reportService.getActiveBranch();
        boolean isKg = reportService.isActiveBranchKindergarten();
        String branchName = branchOpt.map(Branch::name).orElse("");
        if (isKg) {
            modeBadge.setText(I18n.t("kindergarten.mode.active") + " — " + branchName);
            modeBadge.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 6 12; -fx-background-radius: 14; -fx-font-weight: bold; -fx-font-size: 12px;");
        } else {
            modeBadge.setText(I18n.t("kindergarten.mode.courseNotice") + " (" + branchName + ")");
            modeBadge.setStyle("-fx-background-color: #FEF3C7; -fx-text-fill: #92400E; -fx-padding: 6 12; -fx-background-radius: 14; -fx-font-weight: bold; -fx-font-size: 12px;");
        }
    }

    private VBox buildReportCard(KindergartenDailyReport report) {
        VBox card = new VBox(8);
        card.setStyle("-fx-background-color: #F8FAFC; -fx-border-color: #E2E8F0; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 12;");

        Label nameLbl = new Label(report.studentName());
        nameLbl.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-text-fill: #0F172A;");

        Label mealPill = new Label(I18n.t("kindergarten.form.mealStatus") + ": " + I18n.t("kindergarten.meal." + report.mealStatus().name()));
        mealPill.setStyle("-fx-background-color: #DBEAFE; -fx-text-fill: #1E40AF; -fx-padding: 3 8; -fx-background-radius: 10; -fx-font-size: 11px;");

        Label napPill = new Label(I18n.t("kindergarten.form.napMinutes") + ": " + report.napMinutes() + " min");
        napPill.setStyle("-fx-background-color: #EDE9FE; -fx-text-fill: #5B21B6; -fx-padding: 3 8; -fx-background-radius: 10; -fx-font-size: 11px;");

        Label moodPill = new Label(I18n.t("kindergarten.mood." + report.mood().name()));
        moodPill.setStyle("-fx-background-color: #FEF3C7; -fx-text-fill: #92400E; -fx-padding: 3 8; -fx-background-radius: 10; -fx-font-size: 11px;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button editBtn = new Button(I18n.t("common.edit"));
        editBtn.getStyleClass().add("secondary-button");
        editBtn.setOnAction(e -> populateFormForEdit(report));

        HBox top = new HBox(8, nameLbl, mealPill, napPill, moodPill, spacer, editBtn);
        top.setAlignment(Pos.CENTER_LEFT);
        card.getChildren().add(top);

        if (!report.mealNotes().isBlank() || !report.napNotes().isBlank()) {
            String details = (report.mealNotes().isBlank() ? "" : report.mealNotes())
                    + (!report.mealNotes().isBlank() && !report.napNotes().isBlank() ? " • " : "")
                    + (report.napNotes().isBlank() ? "" : report.napNotes());
            Label detailLbl = new Label(details);
            detailLbl.setWrapText(true);
            detailLbl.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px;");
            card.getChildren().add(detailLbl);
        }
        if (!report.activitiesSummary().isBlank()) {
            Label actLbl = new Label(I18n.t("kindergarten.form.activities") + ": " + report.activitiesSummary());
            actLbl.setWrapText(true);
            actLbl.setStyle("-fx-text-fill: #1E293B; -fx-font-size: 12px;");
            card.getChildren().add(actLbl);
        }
        if (!report.teacherNotes().isBlank()) {
            Label noteLbl = new Label(I18n.t("kindergarten.form.teacherNotes") + ": " + report.teacherNotes());
            noteLbl.setWrapText(true);
            noteLbl.setStyle("-fx-text-fill: #64748B; -fx-font-style: italic; -fx-font-size: 12px;");
            card.getChildren().add(noteLbl);
        }
        return card;
    }

    private void populateFormForEdit(KindergartenDailyReport report) {
        studentCombo.getItems().stream()
                .filter(s -> s.id() == report.studentId())
                .findFirst()
                .ifPresent(studentCombo::setValue);
        mealCombo.setValue(report.mealStatus());
        mealNotesField.setText(report.mealNotes());
        napSpinner.getValueFactory().setValue(report.napMinutes());
        napNotesField.setText(report.napNotes());
        moodCombo.setValue(report.mood());
        activitiesArea.setText(report.activitiesSummary());
        teacherNotesArea.setText(report.teacherNotes());
    }

    private void handleSaveReport() {
        Student selected = studentCombo.getValue();
        if (selected == null) {
            setFeedback(I18n.t("kindergarten.error.selectChild"), true);
            return;
        }
        LocalDate date = datePicker.getValue() == null ? LocalDate.now() : datePicker.getValue();
        try {
            KindergartenReportService.DailyReportSaveResult result = reportService.saveDailyReport(
                    selected.id(),
                    date,
                    mealCombo.getValue(),
                    mealNotesField.getText(),
                    napSpinner.getValue(),
                    napNotesField.getText(),
                    moodCombo.getValue(),
                    activitiesArea.getText(),
                    teacherNotesArea.getText(),
                    notifyParentCheck.isSelected()
            );
            String msg = result.parentNotified()
                    ? I18n.t("kindergarten.savedAndNotified")
                    : I18n.t("kindergarten.saved");
            setFeedback(msg, false);
            refreshAll();
        } catch (Exception e) {
            setFeedback(e.getMessage(), true);
        }
    }

    private VBox buildKpiCard(String title, String value, String accentHex) {
        VBox card = new VBox(6);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(12, 16, 12, 16));
        HBox.setHgrow(card, Priority.ALWAYS);

        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
        Label valueLbl = new Label(value);
        valueLbl.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: " + accentHex + ";");
        card.getChildren().addAll(titleLbl, valueLbl);
        return card;
    }

    private void setFeedback(String message, boolean error) {
        feedbackLabel.setText(message == null ? "" : message);
        feedbackLabel.setStyle(error
                ? "-fx-text-fill: #DC2626; -fx-font-size: 12px; -fx-font-weight: bold;"
                : "-fx-text-fill: #15803D; -fx-font-size: 12px; -fx-font-weight: bold;");
    }
}
