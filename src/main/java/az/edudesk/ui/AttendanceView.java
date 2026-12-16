package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.AttendanceHistoryEntry;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.GroupAttendanceStats;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.QrCheckInResult;
import az.edudesk.model.StudentAttendanceSummary;
import az.edudesk.service.AcademicService;
import az.edudesk.service.AttendanceService;
import az.edudesk.service.AttendanceService.RollCallSaveResult;
import az.edudesk.service.QrCheckInService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Attendance workspace combining:
 * 1) Manual electronic roll-call journal (bulk save + parent absence alerts),
 * 2) Fast QR-badge check-in kiosk (hardware scanner ready + instant feedback),
 * 3) Attendance history reports with per-student analytics and CSV export.
 */
public class AttendanceView extends VBox {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final AttendanceService attendanceService;
    private final QrCheckInService qrCheckInService;
    private final AcademicService academicService;

    // Shared group list cache
    private List<GroupSummary> cachedGroups = List.of();

    // Tab 1: Manual Roll Call
    private final ComboBox<GroupSummary> manualGroupBox = new ComboBox<>();
    private final DatePicker manualDatePicker = new DatePicker(LocalDate.now());
    private final Label statsBadge = new Label();
    private final Label manualBanner = new Label();
    private final VBox sheetHost = new VBox(10);
    private final Map<Long, AttendanceStatus> selectedStatuses = new LinkedHashMap<>();
    private final Map<Long, TextField> noteFields = new LinkedHashMap<>();

    // Tab 2: QR Check-in Kiosk
    private final ComboBox<GroupSummary> qrGroupBox = new ComboBox<>();
    private final DatePicker qrDatePicker = new DatePicker(LocalDate.now());
    private final TextField qrInputField = new TextField();
    private final CheckBox lateCheckBox = new CheckBox();
    private final Label qrFeedbackBanner = new Label();
    private final FlowPane quickTokensPane = new FlowPane(8, 8);
    private final VBox recentScansBox = new VBox(8);

    // Tab 3: History & Reports
    private final ComboBox<GroupSummary> reportGroupFilter = new ComboBox<>();
    private final ComboBox<AttendanceStatus> reportStatusFilter = new ComboBox<>();
    private final DatePicker reportFromDate = new DatePicker(LocalDate.now().withDayOfMonth(1));
    private final DatePicker reportToDate = new DatePicker(LocalDate.now());
    private final Label reportBanner = new Label();
    private final TableView<StudentAttendanceSummary> summaryTable = new TableView<>();
    private final TableView<AttendanceHistoryEntry> historyTable = new TableView<>();
    private List<AttendanceHistoryEntry> lastLoadedHistory = List.of();

    public AttendanceView(
            AttendanceService attendanceService,
            QrCheckInService qrCheckInService,
            AcademicService academicService
    ) {
        this.attendanceService = Objects.requireNonNull(attendanceService, "attendanceService must not be null");
        this.qrCheckInService = Objects.requireNonNull(qrCheckInService, "qrCheckInService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");

        setSpacing(14);
        hideBanner(manualBanner);
        hideBanner(qrFeedbackBanner);
        hideBanner(reportBanner);

        Tab manualTab = new Tab(I18n.t("attendance.tab.manual"), buildManualTab());
        manualTab.setClosable(false);

        Tab qrTab = new Tab(I18n.t("attendance.tab.qr"), buildQrTab());
        qrTab.setClosable(false);

        Tab reportsTab = new Tab(I18n.t("attendance.tab.reports"), buildReportsTab());
        reportsTab.setClosable(false);

        TabPane tabPane = new TabPane(manualTab, qrTab, reportsTab);
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == manualTab) {
                reloadSheet();
            } else if (newTab == qrTab) {
                refreshQuickQrTokens();
                qrInputField.requestFocus();
            } else if (newTab == reportsTab) {
                reloadReports();
            }
        });
        VBox.setVgrow(tabPane, Priority.ALWAYS);
        getChildren().add(tabPane);

        loadGroups();
    }

    // ==================== TAB 1: MANUAL ROLL CALL ====================

    private VBox buildManualTab() {
        configureGroupCombo(manualGroupBox, false);
        manualGroupBox.setOnAction(e -> reloadSheet());
        manualDatePicker.setOnAction(e -> reloadSheet());

        statsBadge.getStyleClass().add("badge-pill");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox toolbar = new HBox(12, manualGroupBox, manualDatePicker, statsBadge, spacer);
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

        sheetHost.getStyleClass().add("panel-card");
        VBox container = new VBox(12, toolbar, manualBanner, sheetHost);
        container.setStyle("-fx-padding: 12 0 0 0;");
        return container;
    }

    public final void reloadSheet() {
        sheetHost.getChildren().clear();
        selectedStatuses.clear();
        noteFields.clear();

        GroupSummary group = manualGroupBox.getValue();
        LocalDate date = manualDatePicker.getValue() != null ? manualDatePicker.getValue() : LocalDate.now();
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
            showBanner(manualBanner, "DB error: " + e.getMessage(), true);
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
        GroupSummary group = manualGroupBox.getValue();
        LocalDate date = manualDatePicker.getValue() != null ? manualDatePicker.getValue() : LocalDate.now();
        if (group == null) {
            return;
        }
        try {
            RollCallSaveResult res = attendanceService.markAllPresent(group.group().id(), date);
            showBanner(manualBanner, I18n.t("attendance.saved", res.savedCount()), false);
            reloadSheet();
        } catch (Exception ex) {
            showBanner(manualBanner, ex.getMessage(), true);
        }
    }

    private void handleSaveSheet() {
        GroupSummary group = manualGroupBox.getValue();
        LocalDate date = manualDatePicker.getValue() != null ? manualDatePicker.getValue() : LocalDate.now();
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
            showBanner(manualBanner, msg, false);
            reloadSheet();
        } catch (Exception ex) {
            showBanner(manualBanner, ex.getMessage(), true);
        }
    }

    private void showEmptySheet() {
        sheetHost.getChildren().clear();
        Label empty = new Label(I18n.t("attendance.emptyGroup"));
        empty.setStyle("-fx-text-fill: #64748B;");
        sheetHost.getChildren().add(empty);
    }

    // ==================== TAB 2: QR CHECK-IN KIOSK ====================

    private VBox buildQrTab() {
        configureGroupCombo(qrGroupBox, false);
        qrGroupBox.setOnAction(e -> refreshQuickQrTokens());

        lateCheckBox.setText(I18n.t("attendance.qr.markLate"));
        HBox topRow = new HBox(12, qrGroupBox, qrDatePicker, lateCheckBox);
        topRow.setAlignment(Pos.CENTER_LEFT);

        Label title = new Label(I18n.t("attendance.qr.title"));
        title.getStyleClass().add("section-title");
        Label subtitle = new Label(I18n.t("attendance.qr.subtitle"));
        subtitle.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");

        qrInputField.setPromptText(I18n.t("attendance.qr.inputPrompt"));
        qrInputField.setStyle("-fx-font-family: monospace; -fx-font-size: 14px; -fx-padding: 10 14;");
        qrInputField.setDisable(!qrCheckInService.canCheckIn());
        HBox.setHgrow(qrInputField, Priority.ALWAYS);
        qrInputField.setOnAction(e -> handleQrScan(qrInputField.getText()));

        Button checkInBtn = new Button(I18n.t("attendance.qr.checkInBtn"));
        checkInBtn.getStyleClass().add("primary-button");
        checkInBtn.setDisable(!qrCheckInService.canCheckIn());
        checkInBtn.setOnAction(e -> handleQrScan(qrInputField.getText()));

        HBox scanBar = new HBox(10, qrInputField, checkInBtn);
        scanBar.setAlignment(Pos.CENTER_LEFT);

        Label quickHint = new Label(I18n.t("attendance.qr.quickHint"));
        quickHint.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px; -fx-font-weight: bold;");

        VBox scannerCard = new VBox(12, title, subtitle, scanBar, qrFeedbackBanner, quickHint, quickTokensPane);
        scannerCard.getStyleClass().add("panel-card");

        Label feedTitle = new Label(I18n.t("attendance.qr.recentScans"));
        feedTitle.getStyleClass().add("section-title");
        Label emptyFeed = new Label(I18n.t("attendance.qr.noScansYet"));
        emptyFeed.setStyle("-fx-text-fill: #64748B;");
        recentScansBox.getChildren().setAll(emptyFeed);

        VBox feedCard = new VBox(10, feedTitle, recentScansBox);
        feedCard.getStyleClass().add("panel-card");

        VBox container = new VBox(14, topRow, scannerCard, feedCard);
        container.setStyle("-fx-padding: 12 0 0 0;");
        return container;
    }

    private void refreshQuickQrTokens() {
        quickTokensPane.getChildren().clear();
        GroupSummary group = qrGroupBox.getValue();
        LocalDate date = qrDatePicker.getValue() != null ? qrDatePicker.getValue() : LocalDate.now();
        if (group == null) {
            return;
        }
        try {
            List<AttendanceSheetRow> rows = attendanceService.loadRollCallSheet(group.group().id(), date);
            for (AttendanceSheetRow row : rows) {
                Button chip = new Button(row.studentName() + " (" + row.qrToken() + ")");
                chip.setDisable(!qrCheckInService.canCheckIn());
                chip.setStyle("-fx-background-color: #EEF2FF; -fx-text-fill: #3730A3; -fx-border-color: #C7D2FE; -fx-border-radius: 16; -fx-background-radius: 16; -fx-padding: 6 12; -fx-cursor: hand; -fx-font-size: 12px;");
                chip.setOnAction(e -> handleQrScan(row.qrToken()));
                quickTokensPane.getChildren().add(chip);
            }
        } catch (SQLException e) {
            showBanner(qrFeedbackBanner, "DB error: " + e.getMessage(), true);
        }
    }

    private void handleQrScan(String rawPayload) {
        GroupSummary group = qrGroupBox.getValue();
        LocalDate date = qrDatePicker.getValue() != null ? qrDatePicker.getValue() : LocalDate.now();
        if (group == null) {
            showBanner(qrFeedbackBanner, I18n.t("attendance.emptyGroup"), true);
            return;
        }
        try {
            QrCheckInResult res = qrCheckInService.checkInByQr(
                    group.group().id(), date, rawPayload, lateCheckBox.isSelected()
            );
            String statusText = I18n.t("attendance.status." + res.status().name());
            if (res.alreadyCheckedIn()) {
                showWarningBanner(qrFeedbackBanner, I18n.t("attendance.qr.duplicate", res.studentName(), statusText));
            } else {
                showBanner(qrFeedbackBanner, I18n.t("attendance.qr.success",
                        res.studentName(), statusText, res.checkInTime().format(TIME_FMT)), false);
            }
            prependRecentScanRow(res);
            qrInputField.clear();
            qrInputField.requestFocus();
        } catch (Exception ex) {
            showBanner(qrFeedbackBanner, ex.getMessage(), true);
            qrInputField.selectAll();
            qrInputField.requestFocus();
        }
    }

    private void prependRecentScanRow(QrCheckInResult res) {
        if (recentScansBox.getChildren().size() == 1 && recentScansBox.getChildren().get(0) instanceof Label) {
            recentScansBox.getChildren().clear();
        }
        Label nameLbl = new Label(res.studentName() + " • " + res.qrToken());
        nameLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A;");
        Label detailLbl = new Label(res.groupName() + " • " + res.lessonDate() + " @ " + res.checkInTime().format(TIME_FMT));
        detailLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        String badgeText = I18n.t("attendance.status." + res.status().name())
                + (res.alreadyCheckedIn() ? " (" + I18n.t("attendance.qr.alreadyTag") + ")" : "");
        Label badge = new Label(badgeText);
        badge.getStyleClass().add("badge-pill");

        HBox row = new HBox(12, new VBox(2, nameLbl, detailLbl), spacer, badge);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("list-item-row");
        recentScansBox.getChildren().add(0, row);
        if (recentScansBox.getChildren().size() > 12) {
            recentScansBox.getChildren().remove(recentScansBox.getChildren().size() - 1);
        }
    }

    // ==================== TAB 3: HISTORY & REPORTS ====================

    private VBox buildReportsTab() {
        configureGroupCombo(reportGroupFilter, true);
        reportGroupFilter.setOnAction(e -> reloadReports());

        reportStatusFilter.getItems().add(null);
        reportStatusFilter.getItems().addAll(AttendanceStatus.values());
        reportStatusFilter.setConverter(new StringConverter<>() {
            @Override
            public String toString(AttendanceStatus status) {
                return status == null ? I18n.t("attendance.reports.allStatuses") : I18n.t("attendance.status." + status.name());
            }

            @Override
            public AttendanceStatus fromString(String s) {
                return null;
            }
        });
        reportStatusFilter.setValue(null);
        reportStatusFilter.setOnAction(e -> reloadReports());

        reportFromDate.setOnAction(e -> reloadReports());
        reportToDate.setOnAction(e -> reloadReports());

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reloadReports());

        Button exportCsvBtn = new Button(I18n.t("attendance.reports.exportCsv"));
        exportCsvBtn.getStyleClass().add("primary-button");
        exportCsvBtn.setOnAction(e -> handleExportCsv());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox filters = new HBox(10, reportGroupFilter, reportStatusFilter, reportFromDate, reportToDate, spacer, refreshBtn, exportCsvBtn);
        filters.setAlignment(Pos.CENTER_LEFT);

        configureSummaryTable();
        configureHistoryTable();

        Label summaryTitle = new Label(I18n.t("attendance.reports.studentSummary"));
        summaryTitle.getStyleClass().add("section-title");
        VBox summaryCard = new VBox(8, summaryTitle, summaryTable);
        summaryCard.getStyleClass().add("panel-card");

        Label historyTitle = new Label(I18n.t("attendance.reports.detailedLog"));
        historyTitle.getStyleClass().add("section-title");
        VBox historyCard = new VBox(8, historyTitle, historyTable);
        historyCard.getStyleClass().add("panel-card");

        VBox container = new VBox(14, filters, reportBanner, summaryCard, historyCard);
        container.setStyle("-fx-padding: 12 0 0 0;");
        return container;
    }

    @SuppressWarnings("unchecked")
    private void configureSummaryTable() {
        summaryTable.setPrefHeight(200);
        summaryTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<StudentAttendanceSummary, String> studentCol = new TableColumn<>(I18n.t("attendance.reports.col.student"));
        studentCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().studentName()));

        TableColumn<StudentAttendanceSummary, String> presentCol = new TableColumn<>(I18n.t("attendance.status.PRESENT"));
        presentCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().presentCount())));

        TableColumn<StudentAttendanceSummary, String> lateCol = new TableColumn<>(I18n.t("attendance.status.LATE"));
        lateCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().lateCount())));

        TableColumn<StudentAttendanceSummary, String> absentCol = new TableColumn<>(I18n.t("attendance.status.ABSENT"));
        absentCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().absentCount())));

        TableColumn<StudentAttendanceSummary, String> qrCol = new TableColumn<>(I18n.t("attendance.method.qr"));
        qrCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().qrCheckInCount())));

        TableColumn<StudentAttendanceSummary, String> rateCol = new TableColumn<>(I18n.t("attendance.reports.col.rate"));
        rateCol.setCellValueFactory(c -> new SimpleStringProperty(String.format("%.1f%%", c.getValue().attendanceRatePct())));

        summaryTable.getColumns().setAll(studentCol, presentCol, lateCol, absentCol, qrCol, rateCol);
    }

    @SuppressWarnings("unchecked")
    private void configureHistoryTable() {
        historyTable.setPrefHeight(260);
        historyTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<AttendanceHistoryEntry, String> dateCol = new TableColumn<>(I18n.t("attendance.date"));
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().lessonDate()));

        TableColumn<AttendanceHistoryEntry, String> groupCol = new TableColumn<>(I18n.t("attendance.group"));
        groupCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName()));

        TableColumn<AttendanceHistoryEntry, String> studentCol = new TableColumn<>(I18n.t("attendance.reports.col.student"));
        studentCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().studentName()));

        TableColumn<AttendanceHistoryEntry, String> statusCol = new TableColumn<>(I18n.t("attendance.reports.col.status"));
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(I18n.t("attendance.status." + c.getValue().status().name())));

        TableColumn<AttendanceHistoryEntry, String> methodCol = new TableColumn<>(I18n.t("attendance.reports.col.method"));
        methodCol.setCellValueFactory(c -> new SimpleStringProperty(
                I18n.t(c.getValue().viaQr() ? "attendance.method.qr" : "attendance.method.manual")
        ));

        TableColumn<AttendanceHistoryEntry, String> notesCol = new TableColumn<>(I18n.t("attendance.reports.col.notes"));
        notesCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().notes() != null ? c.getValue().notes() : ""));

        historyTable.getColumns().setAll(dateCol, groupCol, studentCol, statusCol, methodCol, notesCol);
    }

    private void reloadReports() {
        hideBanner(reportBanner);
        GroupSummary selectedGroup = reportGroupFilter.getValue();
        Long groupId = selectedGroup != null ? selectedGroup.group().id() : null;
        try {
            List<StudentAttendanceSummary> summaries = qrCheckInService.getStudentSummaries(
                    groupId, reportFromDate.getValue(), reportToDate.getValue()
            );
            summaryTable.setItems(FXCollections.observableArrayList(summaries));

            lastLoadedHistory = qrCheckInService.getHistory(
                    groupId, reportFromDate.getValue(), reportToDate.getValue(), reportStatusFilter.getValue(), 250
            );
            historyTable.setItems(FXCollections.observableArrayList(lastLoadedHistory));
        } catch (Exception ex) {
            showBanner(reportBanner, ex.getMessage(), true);
        }
    }

    private void handleExportCsv() {
        if (lastLoadedHistory.isEmpty()) {
            showBanner(reportBanner, I18n.t("attendance.reports.noDataExport"), true);
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("attendance.reports.exportCsv"));
        chooser.setInitialFileName("attendance-report-" + LocalDate.now() + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV File", "*.csv"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            qrCheckInService.exportHistoryCsvToFile(lastLoadedHistory, file.toPath());
            showBanner(reportBanner, I18n.t("attendance.reports.csvExported", file.getName(), lastLoadedHistory.size()), false);
        } catch (Exception ex) {
            showBanner(reportBanner, ex.getMessage(), true);
        }
    }

    // ==================== SHARED HELPERS ====================

    private void loadGroups() {
        try {
            cachedGroups = academicService.listGroupSummaries(null, true);
            manualGroupBox.setItems(FXCollections.observableArrayList(cachedGroups));
            qrGroupBox.setItems(FXCollections.observableArrayList(cachedGroups));

            reportGroupFilter.getItems().clear();
            reportGroupFilter.getItems().add(null);
            reportGroupFilter.getItems().addAll(cachedGroups);
            reportGroupFilter.setValue(null);

            if (!cachedGroups.isEmpty()) {
                manualGroupBox.setValue(cachedGroups.get(0));
                qrGroupBox.setValue(cachedGroups.get(0));
                reloadSheet();
                refreshQuickQrTokens();
            } else {
                showEmptySheet();
            }
            reloadReports();
        } catch (SQLException e) {
            showBanner(manualBanner, "DB error: " + e.getMessage(), true);
        }
    }

    private void configureGroupCombo(ComboBox<GroupSummary> combo, boolean allowAllOption) {
        combo.setPrefWidth(240);
        combo.setConverter(new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                if (g == null) {
                    return allowAllOption ? I18n.t("schedule.filter.allGroups") : "";
                }
                return g.group().name() + " (" + g.subjectName() + ")";
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        });
    }

    private void hideBanner(Label banner) {
        banner.setVisible(false);
        banner.setManaged(false);
    }

    private void showBanner(Label banner, String message, boolean error) {
        String style = error
                ? "-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;"
                : "-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;";
        banner.setStyle(style);
        banner.setText(message);
        banner.setVisible(true);
        banner.setManaged(true);
    }

    private void showWarningBanner(Label banner, String message) {
        banner.setStyle("-fx-background-color: #FEF3C7; -fx-text-fill: #92400E; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;");
        banner.setText(message);
        banner.setVisible(true);
        banner.setManaged(true);
    }
}
