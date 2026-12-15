package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.GroupAttendanceStats;
import az.edudesk.model.GroupSummary;
import az.edudesk.service.AcademicService;
import az.edudesk.service.AttendanceService;
import az.edudesk.service.AttendanceService.RollCallSaveResult;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Electronic manual attendance roll-call journal for a study group and lesson date,
 * supporting 1-click status toggles, optional notes, bulk saving, and parent absence alerts.
 */
public class AttendanceView extends VBox {

    private final AttendanceService attendanceService;
    private final AcademicService academicService;

    private final ComboBox<GroupSummary> groupBox = new ComboBox<>();
    private final DatePicker datePicker = new DatePicker(LocalDate.now());
    private final Label statsBadge = new Label();
    private final Label statusBanner = new Label();
    private final VBox sheetHost = new VBox(10);

    private final Map<Long, AttendanceStatus> selectedStatuses = new LinkedHashMap<>();
    private final Map<Long, TextField> noteFields = new LinkedHashMap<>();

    public AttendanceView(AttendanceService attendanceService, AcademicService academicService) {
        this.attendanceService = Objects.requireNonNull(attendanceService, "attendanceService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        configureGroupPicker();
        HBox toolbar = buildToolbar();

        sheetHost.getStyleClass().add("panel-card");
        getChildren().addAll(toolbar, statusBanner, sheetHost);

        loadGroups();
    }

    private void configureGroupPicker() {
        groupBox.setPrefWidth(250);
        groupBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                return g == null ? "" : g.group().name() + " (" + g.subjectName() + ")";
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        });
        groupBox.setOnAction(e -> reloadSheet());
        datePicker.setOnAction(e -> reloadSheet());
    }

    private HBox buildToolbar() {
        statsBadge.getStyleClass().add("badge-pill");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox toolbar = new HBox(12, groupBox, datePicker, statsBadge, spacer);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        if (attendanceService.canRecordAttendance()) {
            Button markAllBtn = new Button(I18n.t("attendance.markAllPresent"));
            markAllBtn.setStyle("-fx-background-color: #ECFDF5; -fx-text-fill: #065F46; -fx-border-color: #A7F3D0; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 9 14; -fx-cursor: hand; -fx-font-weight: bold;");
            markAllBtn.setOnAction(e -> handleMarkAllPresent());

            Button saveBtn = new Button(I18n.t("attendance.saveSheet"));
            saveBtn.getStyleClass().add("primary-button");
            saveBtn.setOnAction(e -> handleSaveSheet());

            toolbar.getChildren().addAll(markAllBtn, saveBtn);
        }
        return toolbar;
    }

    private void loadGroups() {
        try {
            List<GroupSummary> groups = academicService.listGroupSummaries(null, true);
            groupBox.setItems(FXCollections.observableArrayList(groups));
            if (!groups.isEmpty()) {
                groupBox.setValue(groups.get(0));
                reloadSheet();
            } else {
                showEmptySheet();
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    public final void reloadSheet() {
        sheetHost.getChildren().clear();
        selectedStatuses.clear();
        noteFields.clear();

        GroupSummary group = groupBox.getValue();
        LocalDate date = datePicker.getValue() != null ? datePicker.getValue() : LocalDate.now();
        if (group == null) {
            showEmptySheet();
            return;
        }

        try {
            GroupAttendanceStats stats = attendanceService.getGroupStats(group.group().id());
            statsBadge.setText(I18n.t("attendance.stats", stats.attendanceRatePct(), stats.totalRecorded()));

            List<AttendanceSheetRow> rows = attendanceService.loadRollCallSheet(group.group().id(), date);
            if (rows.isEmpty()) {
                showEmptySheet();
                return;
            }

            boolean editable = attendanceService.canRecordAttendance();
            for (AttendanceSheetRow row : rows) {
                sheetHost.getChildren().add(buildStudentRow(row, editable));
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private HBox buildStudentRow(AttendanceSheetRow row, boolean editable) {
        Label nameLbl = new Label(row.studentName());
        nameLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 13px;");

        String meta = row.qrToken() + " • " + row.parentPhone();
        if (row.isRecorded()) {
            meta += " • " + I18n.t(row.viaQr() ? "attendance.method.qr" : "attendance.method.manual");
        }
        Label metaLbl = new Label(meta);
        metaLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");

        VBox infoBox = new VBox(2, nameLbl, metaLbl);
        infoBox.setPrefWidth(240);

        AttendanceStatus initialStatus = row.status() != null ? row.status() : AttendanceStatus.PRESENT;
        selectedStatuses.put(row.studentId(), initialStatus);

        ToggleGroup statusGroup = new ToggleGroup();
        HBox toggleBox = new HBox(6);
        toggleBox.setAlignment(Pos.CENTER_LEFT);
        for (AttendanceStatus st : AttendanceStatus.values()) {
            ToggleButton btn = new ToggleButton(I18n.t("attendance.status." + st.name()));
            btn.setToggleGroup(statusGroup);
            btn.setDisable(!editable);
            btn.setSelected(st == initialStatus);
            btn.setOnAction(e -> {
                if (btn.isSelected()) {
                    selectedStatuses.put(row.studentId(), st);
                } else {
                    btn.setSelected(true);
                }
            });
            toggleBox.getChildren().add(btn);
        }

        TextField noteField = new TextField(row.notes() != null ? row.notes() : "");
        noteField.setPromptText(I18n.t("attendance.notePrompt"));
        noteField.setDisable(!editable);
        HBox.setHgrow(noteField, Priority.ALWAYS);
        noteFields.put(row.studentId(), noteField);

        HBox container = new HBox(14, infoBox, toggleBox, noteField);
        container.setAlignment(Pos.CENTER_LEFT);
        container.getStyleClass().add("list-item-row");
        return container;
    }

    private void handleMarkAllPresent() {
        GroupSummary group = groupBox.getValue();
        LocalDate date = datePicker.getValue() != null ? datePicker.getValue() : LocalDate.now();
        if (group == null) {
            return;
        }
        try {
            RollCallSaveResult res = attendanceService.markAllPresent(group.group().id(), date);
            showBanner(I18n.t("attendance.saved", res.savedCount()), false);
            reloadSheet();
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleSaveSheet() {
        GroupSummary group = groupBox.getValue();
        LocalDate date = datePicker.getValue() != null ? datePicker.getValue() : LocalDate.now();
        if (group == null || selectedStatuses.isEmpty()) {
            return;
        }
        Map<Long, String> notes = new LinkedHashMap<>();
        noteFields.forEach((studentId, field) -> notes.put(studentId, field.getText()));
        try {
            RollCallSaveResult res = attendanceService.saveManualRollCall(
                    group.group().id(), date, selectedStatuses, notes
            );
            String msg = res.absenceAlertsQueued() > 0
                    ? I18n.t("attendance.savedWithAlerts", res.savedCount(), res.absenceAlertsQueued())
                    : I18n.t("attendance.saved", res.savedCount());
            showBanner(msg, false);
            reloadSheet();
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void showEmptySheet() {
        sheetHost.getChildren().clear();
        Label empty = new Label(I18n.t("attendance.emptyGroup"));
        empty.setStyle("-fx-text-fill: #64748B;");
        sheetHost.getChildren().add(empty);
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
