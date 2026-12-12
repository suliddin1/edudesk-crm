package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.SalaryType;
import az.edudesk.model.Teacher;
import az.edudesk.model.TeacherProfile;
import az.edudesk.service.TeacherService;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Side detail panel rendering a selected teacher's assigned groups, workload metrics,
 * estimated monthly AZN payroll, and RBAC-gated salary model / active status controls.
 */
public class TeacherProfilePane extends VBox {

    private final TeacherService teacherService;
    private final Runnable onTeacherUpdated;
    private final Consumer<String> onFeedback;

    public TeacherProfilePane(
            TeacherService teacherService,
            Runnable onTeacherUpdated,
            Consumer<String> onFeedback
    ) {
        this.teacherService = Objects.requireNonNull(teacherService, "teacherService must not be null");
        this.onTeacherUpdated = Objects.requireNonNull(onTeacherUpdated, "onTeacherUpdated must not be null");
        this.onFeedback = Objects.requireNonNull(onFeedback, "onFeedback must not be null");

        getStyleClass().add("panel-card");
        setPrefWidth(340);
        setMinWidth(300);
        showEmptyState();
    }

    public final void showEmptyState() {
        getChildren().clear();
        Label title = new Label(I18n.t("teachers.profile.title"));
        title.getStyleClass().add("section-title");
        Label hint = new Label(I18n.t("teachers.profile.selectHint"));
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill: #64748B;");
        getChildren().addAll(title, hint);
    }

    public void loadTeacher(long teacherId) {
        getChildren().clear();
        try {
            Optional<TeacherProfile> profileOpt = teacherService.getTeacherProfile(teacherId);
            if (profileOpt.isEmpty()) {
                showEmptyState();
                return;
            }
            renderProfile(profileOpt.get());
        } catch (SQLException e) {
            Label err = new Label("DB error: " + e.getMessage());
            err.getStyleClass().add("error-label");
            getChildren().add(err);
        }
    }

    private void renderProfile(TeacherProfile profile) {
        Teacher teacher = profile.teacher();

        Label header = new Label(teacher.fullName());
        header.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");

        String specText = (teacher.specialization() != null && !teacher.specialization().isBlank())
                ? teacher.specialization()
                : "—";
        Label specLine = new Label(I18n.t("teachers.col.specialization") + ": " + specText);
        specLine.setWrapText(true);
        specLine.setStyle("-fx-text-fill: #334155; -fx-font-size: 12px; -fx-font-weight: bold;");

        String contactText = teacher.phone()
                + ((teacher.email() != null && !teacher.email().isBlank()) ? " • " + teacher.email() : "");
        Label contactLine = new Label(contactText);
        contactLine.setWrapText(true);
        contactLine.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px;");

        Label groupsHeading = new Label(I18n.t("teachers.profile.groups"));
        groupsHeading.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #334155;");

        FlowPane groupPills = new FlowPane(6, 6);
        if (profile.assignedGroups().isEmpty()) {
            Label none = new Label(I18n.t("teachers.profile.noGroups"));
            none.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
            groupPills.getChildren().add(none);
        } else {
            for (String group : profile.assignedGroups()) {
                Label pill = new Label(group);
                pill.getStyleClass().add("badge-pill");
                groupPills.getChildren().add(pill);
            }
        }

        VBox statsBox = new VBox(6,
                metricRow(I18n.t("teachers.profile.students"), String.valueOf(profile.activeStudentCount())),
                metricRow(I18n.t("teachers.profile.weeklyLessons"), String.valueOf(profile.weeklyLessonsCount())),
                metricRow(I18n.t("teachers.profile.estimatedPay"), BrandConfig.get().formatMoney(profile.estimatedMonthlyPayAzn()))
        );
        statsBox.getStyleClass().add("list-item-row");

        getChildren().addAll(header, specLine, contactLine, groupsHeading, groupPills, statsBox);

        if (teacherService.canManageTeachers()) {
            getChildren().addAll(buildPayrollBox(teacher), buildActiveToggleButton(teacher));
        }
    }

    private VBox buildPayrollBox(Teacher teacher) {
        Label heading = new Label(I18n.t("teachers.profile.payrollSection"));
        heading.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #334155;");

        ComboBox<SalaryType> typeBox = new ComboBox<>();
        typeBox.getItems().addAll(SalaryType.values());
        typeBox.setValue(teacher.salaryType());
        typeBox.setMaxWidth(Double.MAX_VALUE);

        TextField rateField = new TextField(String.valueOf(teacher.salaryRate()));

        Button saveBtn = new Button(I18n.t("teachers.profile.savePayroll"));
        saveBtn.getStyleClass().add("primary-button");
        saveBtn.setMaxWidth(Double.MAX_VALUE);
        saveBtn.setOnAction(e -> {
            try {
                double rate = Double.parseDouble(rateField.getText().trim());
                teacherService.updateSalaryConfig(teacher.id(), typeBox.getValue(), rate);
                onFeedback.accept(I18n.t("teachers.profile.payrollSaved"));
                onTeacherUpdated.run();
                loadTeacher(teacher.id());
            } catch (Exception ex) {
                onFeedback.accept(ex.getMessage());
            }
        });

        VBox salaryTypeCol = new VBox(4, new Label(I18n.t("teachers.col.salaryType")), typeBox);
        HBox.setHgrow(salaryTypeCol, Priority.ALWAYS);
        VBox rateCol = new VBox(4, new Label(I18n.t("teachers.col.salaryRate")), rateField);
        HBox.setHgrow(rateCol, Priority.ALWAYS);

        VBox box = new VBox(8, heading, new HBox(8, salaryTypeCol, rateCol), saveBtn);
        box.getStyleClass().add("list-item-row");
        return box;
    }

    private Button buildActiveToggleButton(Teacher teacher) {
        boolean currentlyActive = teacher.active();
        Button toggleBtn = new Button(I18n.t(
                currentlyActive ? "teachers.profile.deactivate" : "teachers.profile.activate"
        ));
        toggleBtn.setMaxWidth(Double.MAX_VALUE);
        if (currentlyActive) {
            toggleBtn.setStyle("-fx-background-color: #FEF2F2; -fx-text-fill: #B91C1C; -fx-border-color: #FECACA; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 8 14; -fx-cursor: hand; -fx-font-weight: bold;");
        } else {
            toggleBtn.getStyleClass().add("primary-button");
        }
        toggleBtn.setOnAction(e -> {
            try {
                teacherService.setTeacherActive(teacher.id(), !currentlyActive);
                onFeedback.accept(I18n.t("teachers.profile.statusUpdated"));
                onTeacherUpdated.run();
                loadTeacher(teacher.id());
            } catch (Exception ex) {
                onFeedback.accept(ex.getMessage());
            }
        });
        return toggleBtn;
    }

    private HBox metricRow(String label, String value) {
        Label k = new Label(label + ":");
        k.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
        Label v = new Label(value);
        v.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 12px;");
        return new HBox(8, k, v);
    }
}
