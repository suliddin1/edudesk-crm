package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.Student;
import az.edudesk.model.StudentProfile;
import az.edudesk.model.StudentStatus;
import az.edudesk.service.StudentService;
import az.edudesk.util.QrCodeGenerator;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Side detail panel rendering a selected student's aggregated profile,
 * live ZXing QR ID card preview, PNG export, and RBAC-gated status switcher.
 */
public class StudentProfilePane extends VBox {

    private final StudentService studentService;
    private final Runnable onStudentUpdated;
    private final Consumer<String> onFeedback;

    public StudentProfilePane(
            StudentService studentService,
            Runnable onStudentUpdated,
            Consumer<String> onFeedback
    ) {
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");
        this.onStudentUpdated = Objects.requireNonNull(onStudentUpdated, "onStudentUpdated must not be null");
        this.onFeedback = Objects.requireNonNull(onFeedback, "onFeedback must not be null");

        getStyleClass().add("panel-card");
        setPrefWidth(340);
        setMinWidth(300);
        showEmptyState();
    }

    public final void showEmptyState() {
        getChildren().clear();
        Label title = new Label(I18n.t("students.profile.title"));
        title.getStyleClass().add("section-title");
        Label hint = new Label(I18n.t("students.profile.selectHint"));
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill: #64748B;");
        getChildren().addAll(title, hint);
    }

    public void loadStudent(long studentId) {
        getChildren().clear();
        try {
            Optional<StudentProfile> profileOpt = studentService.getStudentProfile(studentId);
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

    private void renderProfile(StudentProfile profile) {
        Student student = profile.student();

        Label header = new Label(student.fullName());
        header.setStyle("-fx-font-size: 17px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");

        Label parentLine = new Label(
                I18n.t("students.col.parent") + ": "
                        + (student.parentName() != null ? student.parentName() + " • " : "")
                        + student.parentPhone()
        );
        parentLine.setWrapText(true);
        parentLine.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px;");

        VBox qrBox = buildQrBadgeBox(student);

        Label groupsHeading = new Label(I18n.t("students.profile.groups"));
        groupsHeading.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #334155;");

        FlowPane groupPills = new FlowPane(6, 6);
        if (profile.enrolledGroups().isEmpty()) {
            Label none = new Label(I18n.t("students.profile.noGroups"));
            none.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
            groupPills.getChildren().add(none);
        } else {
            for (String group : profile.enrolledGroups()) {
                Label pill = new Label(group);
                pill.getStyleClass().add("badge-pill");
                groupPills.getChildren().add(pill);
            }
        }

        VBox statsBox = new VBox(6,
                metricRow(I18n.t("students.profile.totalPaid"), BrandConfig.get().formatMoney(profile.totalPaidAzn())),
                metricRow(I18n.t("students.profile.attendance"),
                        String.format("%.1f%% (%d/%d)", profile.attendanceRatePct(), profile.attendedLessons(), profile.totalLessons())),
                metricRow(I18n.t("students.profile.avgExam"),
                        profile.averageExamPct() == null ? "—" : String.format("%.1f%%", profile.averageExamPct()))
        );
        statsBox.getStyleClass().add("list-item-row");

        getChildren().addAll(header, parentLine, qrBox, groupsHeading, groupPills, statsBox);

        if (studentService.canManageStudents()) {
            ComboBox<StudentStatus> statusBox = new ComboBox<>();
            statusBox.getItems().addAll(StudentStatus.values());
            statusBox.setValue(student.status());
            statusBox.setMaxWidth(Double.MAX_VALUE);
            statusBox.setOnAction(e -> {
                StudentStatus chosen = statusBox.getValue();
                if (chosen != null && chosen != student.status()) {
                    try {
                        studentService.changeStatus(student.id(), chosen);
                        onFeedback.accept(I18n.t("students.profile.statusUpdated"));
                        onStudentUpdated.run();
                        loadStudent(student.id());
                    } catch (Exception ex) {
                        onFeedback.accept(ex.getMessage());
                    }
                }
            });
            getChildren().add(new VBox(4, new Label(I18n.t("students.col.status")), statusBox));
        }
    }

    private VBox buildQrBadgeBox(Student student) {
        byte[] pngBytes = QrCodeGenerator.generatePngBytes(student.qrToken(), 180);
        ImageView qrImage = new ImageView(new Image(new ByteArrayInputStream(pngBytes)));
        qrImage.setFitWidth(160);
        qrImage.setFitHeight(160);
        qrImage.setPreserveRatio(true);

        Label tokenLbl = new Label(student.qrToken());
        tokenLbl.setStyle("-fx-font-family: monospace; -fx-font-weight: bold; -fx-text-fill: #1E293B;");

        Button exportBtn = new Button(I18n.t("students.profile.exportQr"));
        exportBtn.getStyleClass().add("primary-button");
        exportBtn.setOnAction(e -> exportQrPng(student));

        VBox box = new VBox(8, qrImage, tokenLbl, exportBtn);
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("list-item-row");
        return box;
    }

    private void exportQrPng(Student student) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("students.profile.exportQr"));
        chooser.setInitialFileName(student.qrToken() + ".png");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG Image", "*.png"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            studentService.exportStudentQrBadge(student.id(), file.toPath());
            onFeedback.accept(I18n.t("students.profile.qrExported", file.getName()));
        } catch (Exception ex) {
            onFeedback.accept(ex.getMessage());
        }
    }

    private HBox metricRow(String label, String value) {
        Label k = new Label(label + ":");
        k.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
        Label v = new Label(value);
        v.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 12px;");
        return new HBox(8, k, v);
    }
}
