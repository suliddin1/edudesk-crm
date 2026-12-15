package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.Room;
import az.edudesk.model.ScheduleEntry;
import az.edudesk.model.Teacher;
import az.edudesk.service.AcademicService;
import az.edudesk.service.ScheduleConflictException;
import az.edudesk.service.ScheduleService;
import az.edudesk.service.TeacherService;
import az.edudesk.util.TimetableFormatter;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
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
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Interactive weekly and daily timetable calendar with group/teacher/room filters
 * and a conflict-checked lesson slot creation form.
 */
public class ScheduleView extends VBox {

    private final ScheduleService scheduleService;
    private final AcademicService academicService;
    private final TeacherService teacherService;

    private final ToggleButton weeklyToggle = new ToggleButton();
    private final ToggleButton dailyToggle = new ToggleButton();
    private final ComboBox<Integer> dayFilterBox = new ComboBox<>();
    private final ComboBox<GroupSummary> groupFilterBox = new ComboBox<>();
    private final ComboBox<Teacher> teacherFilterBox = new ComboBox<>();
    private final ComboBox<Room> roomFilterBox = new ComboBox<>();
    private final Label summaryBadge = new Label();
    private final Label statusBanner = new Label();
    private final VBox addSlotCard = new VBox(12);
    private final HBox calendarHost = new HBox(12);

    private final ComboBox<GroupSummary> formGroupBox = new ComboBox<>();
    private final ComboBox<Teacher> formTeacherBox = new ComboBox<>();
    private final ComboBox<Room> formRoomBox = new ComboBox<>();
    private final ComboBox<Integer> formDayBox = new ComboBox<>();

    public ScheduleView(
            ScheduleService scheduleService,
            AcademicService academicService,
            TeacherService teacherService
    ) {
        this.scheduleService = Objects.requireNonNull(scheduleService, "scheduleService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");
        this.teacherService = Objects.requireNonNull(teacherService, "teacherService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        configureConverters();
        VBox controls = buildControlsBar();
        buildAddSlotCard();

        calendarHost.setFillHeight(true);
        ScrollPane calendarScroll = new ScrollPane(calendarHost);
        calendarScroll.setFitToHeight(true);
        calendarScroll.setFitToWidth(true);
        calendarScroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");

        getChildren().addAll(controls, statusBanner, addSlotCard, calendarScroll);
        loadReferenceData();
        reloadCalendar();
    }

    private VBox buildControlsBar() {
        ToggleGroup modeGroup = new ToggleGroup();
        weeklyToggle.setText(I18n.t("schedule.mode.weekly"));
        weeklyToggle.setToggleGroup(modeGroup);
        weeklyToggle.setSelected(true);
        dailyToggle.setText(I18n.t("schedule.mode.daily"));
        dailyToggle.setToggleGroup(modeGroup);

        dayFilterBox.getItems().addAll(1, 2, 3, 4, 5, 6, 7);
        dayFilterBox.setValue(LocalDate.now().getDayOfWeek().getValue());
        dayFilterBox.setVisible(false);
        dayFilterBox.setManaged(false);
        dayFilterBox.setOnAction(e -> reloadCalendar());

        modeGroup.selectedToggleProperty().addListener((obs, o, n) -> {
            if (n == null) {
                weeklyToggle.setSelected(true);
                return;
            }
            boolean isDaily = dailyToggle.isSelected();
            dayFilterBox.setVisible(isDaily);
            dayFilterBox.setManaged(isDaily);
            reloadCalendar();
        });

        summaryBadge.getStyleClass().add("badge-pill");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox topRow = new HBox(10, weeklyToggle, dailyToggle, dayFilterBox, summaryBadge, spacer);
        topRow.setAlignment(Pos.CENTER_LEFT);

        if (scheduleService.canManageSchedule()) {
            Button addBtn = new Button(I18n.t("schedule.addToggle"));
            addBtn.getStyleClass().add("primary-button");
            addBtn.setOnAction(e -> {
                boolean next = !addSlotCard.isVisible();
                addSlotCard.setVisible(next);
                addSlotCard.setManaged(next);
            });
            topRow.getChildren().add(addBtn);
        }

        groupFilterBox.setOnAction(e -> reloadCalendar());
        teacherFilterBox.setOnAction(e -> reloadCalendar());
        roomFilterBox.setOnAction(e -> reloadCalendar());

        HBox filterRow = new HBox(10, groupFilterBox, teacherFilterBox, roomFilterBox);
        filterRow.setAlignment(Pos.CENTER_LEFT);

        return new VBox(10, topRow, filterRow);
    }

    private void buildAddSlotCard() {
        addSlotCard.getStyleClass().add("panel-card");
        addSlotCard.setVisible(false);
        addSlotCard.setManaged(false);

        Label title = new Label(I18n.t("schedule.form.title"));
        title.getStyleClass().add("section-title");

        formDayBox.getItems().addAll(1, 2, 3, 4, 5, 6, 7);
        formDayBox.setValue(1);
        formDayBox.setMaxWidth(Double.MAX_VALUE);

        TextField startField = new TextField("18:30");
        TextField endField = new TextField("20:00");

        // Auto-select group's default teacher and room when user chooses a group
        formGroupBox.setOnAction(e -> {
            GroupSummary chosen = formGroupBox.getValue();
            if (chosen == null) {
                return;
            }
            if (chosen.group().teacherId() != null) {
                formTeacherBox.getItems().stream()
                        .filter(t -> t.id() == chosen.group().teacherId())
                        .findFirst()
                        .ifPresent(formTeacherBox::setValue);
            }
            if (chosen.group().roomId() != null) {
                formRoomBox.getItems().stream()
                        .filter(r -> r.id() == chosen.group().roomId())
                        .findFirst()
                        .ifPresent(formRoomBox::setValue);
            }
        });

        Button submitBtn = new Button(I18n.t("schedule.form.submit"));
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.setOnAction(e -> {
            try {
                GroupSummary grp = formGroupBox.getValue();
                Teacher teacher = formTeacherBox.getValue();
                Room room = formRoomBox.getValue();
                Integer day = formDayBox.getValue();
                if (grp == null || teacher == null || room == null || day == null) {
                    throw new IllegalArgumentException("Group, teacher, room, and day must all be selected");
                }
                LocalTime start = TimetableFormatter.parseTimeStrict(startField.getText());
                LocalTime end = TimetableFormatter.parseTimeStrict(endField.getText());

                scheduleService.createSlot(grp.group().id(), teacher.id(), room.id(), day, start, end);
                addSlotCard.setVisible(false);
                addSlotCard.setManaged(false);
                showBanner(I18n.t("schedule.created"), false);
                reloadCalendar();
            } catch (ScheduleConflictException conflictEx) {
                showBanner(conflictEx.getMessage(), true);
            } catch (Exception ex) {
                showBanner(ex.getMessage(), true);
            }
        });

        HBox row1 = new HBox(12,
                labeledControl(I18n.t("groups.form.name"), formGroupBox),
                labeledControl(I18n.t("groups.form.teacher"), formTeacherBox),
                labeledControl(I18n.t("groups.form.room"), formRoomBox)
        );
        HBox row2 = new HBox(12,
                labeledControl(I18n.t("schedule.form.day"), formDayBox),
                labeledControl(I18n.t("schedule.form.start"), startField),
                labeledControl(I18n.t("schedule.form.end"), endField),
                submitBtn
        );
        row2.setAlignment(Pos.BOTTOM_LEFT);

        addSlotCard.getChildren().addAll(title, row1, row2);
    }

    private void loadReferenceData() {
        try {
            List<GroupSummary> groups = academicService.listGroupSummaries(null, true);
            List<Teacher> teachers = teacherService.listActiveBranchTeachers(null, null, true);
            List<Room> rooms = academicService.listRooms(true);

            groupFilterBox.getItems().setAll((GroupSummary) null);
            groupFilterBox.getItems().addAll(groups);
            groupFilterBox.setValue(null);

            teacherFilterBox.getItems().setAll((Teacher) null);
            teacherFilterBox.getItems().addAll(teachers);
            teacherFilterBox.setValue(null);

            roomFilterBox.getItems().setAll((Room) null);
            roomFilterBox.getItems().addAll(rooms);
            roomFilterBox.setValue(null);

            formGroupBox.setItems(FXCollections.observableArrayList(groups));
            formTeacherBox.setItems(FXCollections.observableArrayList(teachers));
            formRoomBox.setItems(FXCollections.observableArrayList(rooms));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    public final void reloadCalendar() {
        calendarHost.getChildren().clear();
        try {
            Integer dayFilter = dailyToggle.isSelected() ? dayFilterBox.getValue() : null;
            Long groupId = groupFilterBox.getValue() != null ? groupFilterBox.getValue().group().id() : null;
            Long teacherId = teacherFilterBox.getValue() != null ? teacherFilterBox.getValue().id() : null;
            Long roomId = roomFilterBox.getValue() != null ? roomFilterBox.getValue().id() : null;

            List<ScheduleEntry> entries = scheduleService.listWeeklySchedule(dayFilter, groupId, teacherId, roomId);
            double hours = TimetableFormatter.totalWeeklyHours(entries);
            summaryBadge.setText(I18n.t("schedule.summary", entries.size(), hours));

            Map<Integer, List<ScheduleEntry>> byDay = TimetableFormatter.groupByDayOfWeek(entries);
            if (dailyToggle.isSelected() && dayFilter != null) {
                VBox dayCol = buildDayColumn(dayFilter, byDay.getOrDefault(dayFilter, List.of()), true);
                HBox.setHgrow(dayCol, Priority.ALWAYS);
                calendarHost.getChildren().add(dayCol);
            } else {
                for (int day = 1; day <= 7; day++) {
                    VBox dayCol = buildDayColumn(day, byDay.getOrDefault(day, List.of()), false);
                    HBox.setHgrow(dayCol, Priority.ALWAYS);
                    calendarHost.getChildren().add(dayCol);
                }
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private VBox buildDayColumn(int dayOfWeek, List<ScheduleEntry> lessons, boolean expanded) {
        VBox col = new VBox(8);
        col.getStyleClass().add("day-column");
        col.setMinWidth(expanded ? 420 : 165);
        col.setPrefHeight(450);

        Label header = new Label(TimetableFormatter.dayName(dayOfWeek) + " (" + lessons.size() + ")");
        header.getStyleClass().add("day-header");
        header.setMaxWidth(Double.MAX_VALUE);
        col.getChildren().add(header);

        if (lessons.isEmpty()) {
            Label empty = new Label(I18n.t("schedule.emptyDay"));
            empty.setStyle("-fx-text-fill: #94A3B8; -fx-font-size: 12px;");
            col.getChildren().add(empty);
            return col;
        }

        for (ScheduleEntry entry : lessons) {
            col.getChildren().add(buildLessonCard(entry));
        }
        return col;
    }

    private VBox buildLessonCard(ScheduleEntry entry) {
        Label timeLbl = new Label(entry.timeRange());
        timeLbl.getStyleClass().add("badge-pill");

        Label groupLbl = new Label(entry.groupName());
        groupLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 13px;");
        groupLbl.setWrapText(true);

        Label metaLbl = new Label(entry.teacherName() + "\n" + entry.roomName());
        metaLbl.setStyle("-fx-text-fill: #475569; -fx-font-size: 11px;");
        metaLbl.setWrapText(true);

        VBox card = new VBox(4, timeLbl, groupLbl, metaLbl);
        card.getStyleClass().add("lesson-card");

        if (scheduleService.canManageSchedule()) {
            Button cancelBtn = new Button(I18n.t("schedule.cancelBtn"));
            cancelBtn.setStyle("-fx-background-color: transparent; -fx-text-fill: #B91C1C; -fx-font-size: 11px; -fx-padding: 2 0; -fx-cursor: hand;");
            cancelBtn.setOnAction(e -> {
                try {
                    scheduleService.cancelSlot(entry.slot().id());
                    showBanner(I18n.t("schedule.cancelled"), false);
                    reloadCalendar();
                } catch (Exception ex) {
                    showBanner(ex.getMessage(), true);
                }
            });
            card.getChildren().add(cancelBtn);
        }
        return card;
    }

    private void configureConverters() {
        StringConverter<Integer> dayConv = new StringConverter<>() {
            @Override
            public String toString(Integer day) {
                return day == null ? I18n.t("schedule.filter.allDays") : TimetableFormatter.dayName(day);
            }

            @Override
            public Integer fromString(String s) {
                return null;
            }
        };
        dayFilterBox.setConverter(dayConv);
        formDayBox.setConverter(dayConv);

        StringConverter<GroupSummary> groupConv = new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                return g == null ? I18n.t("schedule.filter.allGroups") : g.group().name();
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        };
        groupFilterBox.setConverter(groupConv);
        formGroupBox.setConverter(groupConv);
        formGroupBox.setMaxWidth(Double.MAX_VALUE);

        StringConverter<Teacher> teacherConv = new StringConverter<>() {
            @Override
            public String toString(Teacher t) {
                return t == null ? I18n.t("schedule.filter.allTeachers") : t.fullName();
            }

            @Override
            public Teacher fromString(String s) {
                return null;
            }
        };
        teacherFilterBox.setConverter(teacherConv);
        formTeacherBox.setConverter(teacherConv);
        formTeacherBox.setMaxWidth(Double.MAX_VALUE);

        StringConverter<Room> roomConv = new StringConverter<>() {
            @Override
            public String toString(Room r) {
                return r == null ? I18n.t("schedule.filter.allRooms") : r.name();
            }

            @Override
            public Room fromString(String s) {
                return null;
            }
        };
        roomFilterBox.setConverter(roomConv);
        formRoomBox.setConverter(roomConv);
        formRoomBox.setMaxWidth(Double.MAX_VALUE);
    }

    private VBox labeledControl(String text, javafx.scene.Node control) {
        Label lbl = new Label(text);
        lbl.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px; -fx-font-weight: bold;");
        VBox box = new VBox(4, lbl, control);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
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
