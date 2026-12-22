package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.ChildAttendanceDay;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.ChildSummary;
import az.edudesk.service.ParentPortalService;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Parent & Student Portal desktop view providing a multi-child selector,
 * visual monthly attendance calendar grid, and 7-day weekly lesson timetable.
 */
public class ParentPortalView extends VBox {

    private final ParentPortalService portalService;
    private final ParentPortalDetailsTabs detailsTabs;

    private final ComboBox<ChildSummary> childSelector = new ComboBox<>();
    private final Label childGroupsLbl = new Label();
    private final Label childRateBadge = new Label();
    private final Label childQrBadge = new Label();
    private final Label statusBanner = new Label();

    // Tab 1: Monthly Attendance Calendar
    private YearMonth activeMonth = YearMonth.now();
    private final Label monthTitleLbl = new Label();
    private final Label calStatsSummary = new Label();
    private final GridPane calendarGrid = new GridPane();

    // Tab 2: Weekly Schedule
    private final HBox weeklyBoard = new HBox(10);

    public ParentPortalView(ParentPortalService portalService) {
        this.portalService = Objects.requireNonNull(portalService, "portalService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        VBox headerCard = buildChildHeaderCard();

        Tab calendarTab = new Tab(I18n.t("portal.tab.attendance"), buildAttendanceCalendarTab());
        calendarTab.setClosable(false);

        Tab scheduleTab = new Tab(I18n.t("portal.tab.schedule"), buildWeeklyScheduleTab());
        scheduleTab.setClosable(false);

        this.detailsTabs = new ParentPortalDetailsTabs(portalService, msg -> showBanner(msg, false));

        TabPane tabPane = new TabPane(calendarTab, scheduleTab);
        tabPane.getTabs().addAll(detailsTabs.getTabs());
        VBox.setVgrow(tabPane, Priority.ALWAYS);

        getChildren().addAll(headerCard, statusBanner, tabPane);
        loadChildren();
    }

    private VBox buildChildHeaderCard() {
        Label heading = new Label(I18n.t("portal.childSelector"));
        heading.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px; -fx-font-weight: bold;");

        childSelector.setPrefWidth(280);
        childSelector.setConverter(new StringConverter<>() {
            @Override
            public String toString(ChildSummary c) {
                if (c == null) {
                    return "";
                }
                String groups = c.enrolledGroups().isEmpty() ? "" : " — " + String.join(", ", c.enrolledGroups());
                return c.student().fullName() + groups;
            }

            @Override
            public ChildSummary fromString(String s) {
                return null;
            }
        });
        childSelector.setOnAction(e -> refreshChildData());

        childQrBadge.setStyle("-fx-background-color: #F1F5F9; -fx-text-fill: #1E293B; -fx-font-family: monospace; -fx-font-weight: bold; -fx-padding: 6 10; -fx-background-radius: 8;");
        childRateBadge.getStyleClass().add("badge-pill");
        childGroupsLbl.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px;");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox topRow = new HBox(12, childSelector, childQrBadge, spacer, childRateBadge);
        topRow.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(8, heading, topRow, childGroupsLbl);
        card.getStyleClass().add("panel-card");
        return card;
    }

    private VBox buildAttendanceCalendarTab() {
        Button prevBtn = new Button("←");
        prevBtn.setOnAction(e -> {
            activeMonth = activeMonth.minusMonths(1);
            reloadAttendanceCalendar();
        });

        monthTitleLbl.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");
        monthTitleLbl.setMinWidth(110);
        monthTitleLbl.setAlignment(Pos.CENTER);

        Button nextBtn = new Button("→");
        nextBtn.setOnAction(e -> {
            activeMonth = activeMonth.plusMonths(1);
            reloadAttendanceCalendar();
        });

        Button todayBtn = new Button(I18n.t("portal.calendar.thisMonth"));
        todayBtn.setOnAction(e -> {
            activeMonth = YearMonth.now();
            reloadAttendanceCalendar();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        calStatsSummary.getStyleClass().add("badge-pill");

        HBox navBar = new HBox(8, prevBtn, monthTitleLbl, nextBtn, todayBtn, spacer, calStatsSummary);
        navBar.setAlignment(Pos.CENTER_LEFT);

        calendarGrid.setHgap(8);
        calendarGrid.setVgap(8);
        for (int i = 0; i < 7; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / 7.0);
            calendarGrid.getColumnConstraints().add(cc);
        }

        VBox card = new VBox(12, navBar, calendarGrid);
        card.getStyleClass().add("panel-card");

        VBox wrapper = new VBox(12, card);
        wrapper.setStyle("-fx-padding: 12 0 0 0;");
        return wrapper;
    }

    private VBox buildWeeklyScheduleTab() {
        Label title = new Label(I18n.t("portal.schedule.title"));
        title.getStyleClass().add("section-title");

        weeklyBoard.setFillHeight(true);
        VBox card = new VBox(12, title, weeklyBoard);
        card.getStyleClass().add("panel-card");
        VBox.setVgrow(card, Priority.ALWAYS);

        VBox wrapper = new VBox(12, card);
        wrapper.setStyle("-fx-padding: 12 0 0 0;");
        return wrapper;
    }

    private void loadChildren() {
        try {
            List<ChildSummary> children = portalService.listAccessibleChildren();
            childSelector.setItems(FXCollections.observableArrayList(children));
            if (children.isEmpty()) {
                showBanner(I18n.t("portal.noChildren"), true);
                childGroupsLbl.setText("");
                childQrBadge.setText("");
                childRateBadge.setText("");
                return;
            }
            childSelector.setValue(children.get(0));
            refreshChildData();
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void refreshChildData() {
        ChildSummary child = childSelector.getValue();
        if (child == null) {
            return;
        }
        childQrBadge.setText(child.student().qrToken());
        childRateBadge.setText(I18n.t(
                "portal.childAttendanceBadge",
                String.format(Locale.US, "%.1f", child.attendanceRatePct()),
                child.attendedCount(),
                child.totalRecordedCount()
        ));
        String groupsText = child.enrolledGroups().isEmpty()
                ? I18n.t("students.profile.noGroups")
                : String.join(" • ", child.enrolledGroups());
        childGroupsLbl.setText(I18n.t("portal.childMeta", groupsText, child.weeklyLessonCount()));

        reloadAttendanceCalendar();
        reloadWeeklySchedule();
        detailsTabs.reloadForStudent(child.student().id(), child.student().fullName());
    }

    private void reloadAttendanceCalendar() {
        calendarGrid.getChildren().clear();
        monthTitleLbl.setText(activeMonth.toString());

        // Weekday headers (Monday = 1 .. Sunday = 7)
        for (int col = 0; col < 7; col++) {
            Label dayHdr = new Label(I18n.t("schedule.day." + (col + 1)));
            dayHdr.setMaxWidth(Double.MAX_VALUE);
            dayHdr.setAlignment(Pos.CENTER);
            dayHdr.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #475569; -fx-padding: 4 0;");
            calendarGrid.add(dayHdr, col, 0);
        }

        ChildSummary child = childSelector.getValue();
        if (child == null) {
            return;
        }

        try {
            ParentPortalService.MonthlyAttendanceCalendar cal =
                    portalService.getMonthlyAttendanceCalendar(child.student().id(), activeMonth);
            calStatsSummary.setText(I18n.t(
                    "portal.calendar.stats",
                    cal.presentCount(), cal.lateCount(), cal.absentCount(), cal.excusedCount(),
                    String.format(Locale.US, "%.1f", cal.attendanceRatePct())
            ));

            LocalDate firstOfMonth = activeMonth.atDay(1);
            int startCol = firstOfMonth.getDayOfWeek().getValue() - 1; // 0 = Monday
            int daysInMonth = activeMonth.lengthOfMonth();
            LocalDate today = LocalDate.now();

            int row = 1;
            int col = startCol;
            for (int day = 1; day <= daysInMonth; day++) {
                LocalDate date = activeMonth.atDay(day);
                List<ChildAttendanceDay> entries = cal.entriesByDate().getOrDefault(date, List.of());
                calendarGrid.add(buildCalendarCell(date, date.equals(today), entries), col, row);
                col++;
                if (col == 7) {
                    col = 0;
                    row++;
                }
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private VBox buildCalendarCell(LocalDate date, boolean isToday, List<ChildAttendanceDay> entries) {
        Label dayNum = new Label(String.valueOf(date.getDayOfMonth()));
        dayNum.setStyle(isToday
                ? "-fx-font-weight: bold; -fx-text-fill: #1D4ED8; -fx-font-size: 12px;"
                : "-fx-font-weight: bold; -fx-text-fill: #334155; -fx-font-size: 12px;");

        VBox cell = new VBox(4, dayNum);
        cell.setMinHeight(72);
        String border = isToday ? "#2563EB" : "#E2E8F0";
        String bg = isToday ? "#EFF6FF" : "#FFFFFF";
        cell.setStyle("-fx-background-color: " + bg + "; -fx-border-color: " + border
                + "; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 6;");

        for (ChildAttendanceDay entry : entries) {
            String tag = I18n.t("attendance.status." + entry.status().name()) + (entry.viaQr() ? " (QR)" : "");
            Label pill = new Label(tag);
            pill.setMaxWidth(Double.MAX_VALUE);
            pill.setStyle(statusPillStyle(entry.status()));

            Label grp = new Label(entry.groupName());
            grp.setStyle("-fx-text-fill: #64748B; -fx-font-size: 10px;");
            cell.getChildren().addAll(pill, grp);
        }
        return cell;
    }

    private void reloadWeeklySchedule() {
        weeklyBoard.getChildren().clear();
        ChildSummary child = childSelector.getValue();
        if (child == null) {
            return;
        }
        try {
            Map<DayOfWeek, List<ChildLessonSlot>> weekly = portalService.getChildWeeklySchedule(child.student().id());
            for (DayOfWeek dow : DayOfWeek.values()) {
                VBox col = new VBox(8);
                col.setStyle("-fx-background-color: #F8FAFC; -fx-border-color: #E2E8F0; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 10;");
                col.setMinHeight(240);
                HBox.setHgrow(col, Priority.ALWAYS);

                Label dayTitle = new Label(I18n.t("schedule.day." + dow.getValue()));
                dayTitle.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #0F172A;");
                col.getChildren().add(dayTitle);

                List<ChildLessonSlot> lessons = weekly.getOrDefault(dow, List.of());
                if (lessons.isEmpty()) {
                    Label none = new Label(I18n.t("schedule.emptyDay"));
                    none.setStyle("-fx-text-fill: #94A3B8; -fx-font-size: 11px;");
                    col.getChildren().add(none);
                } else {
                    for (ChildLessonSlot slot : lessons) {
                        Label timeLbl = new Label(slot.startTime() + " – " + slot.endTime());
                        timeLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #1D4ED8; -fx-font-size: 12px;");
                        Label subjLbl = new Label(slot.groupName() + " • " + slot.subjectName());
                        subjLbl.setWrapText(true);
                        subjLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 11px;");
                        Label metaLbl = new Label(slot.teacherName() + "\n" + slot.roomName());
                        metaLbl.setWrapText(true);
                        metaLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 10px;");

                        VBox card = new VBox(3, timeLbl, subjLbl, metaLbl);
                        card.setStyle("-fx-background-color: white; -fx-border-color: #CBD5E1; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 8;");
                        col.getChildren().add(card);
                    }
                }
                weeklyBoard.getChildren().add(col);
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private String statusPillStyle(AttendanceStatus status) {
        return switch (status) {
            case PRESENT -> "-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 2 5; -fx-background-radius: 4;";
            case LATE -> "-fx-background-color: #FEF3C7; -fx-text-fill: #92400E; -fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 2 5; -fx-background-radius: 4;";
            case ABSENT -> "-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 2 5; -fx-background-radius: 4;";
            case EXCUSED -> "-fx-background-color: #E0E7FF; -fx-text-fill: #3730A3; -fx-font-size: 10px; -fx-font-weight: bold; -fx-padding: 2 5; -fx-background-radius: 4;";
        };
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
