package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.Room;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import az.edudesk.model.Subject;
import az.edudesk.model.Teacher;
import az.edudesk.service.AcademicService;
import az.edudesk.service.StudentService;
import az.edudesk.service.TeacherService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tabbed workspace managing study groups (with student enrollment roster & capacity checks),
 * subjects, and physical classrooms for the active branch.
 */
public class GroupsAndRoomsView extends VBox {

    private final AcademicService academicService;
    private final TeacherService teacherService;
    private final StudentService studentService;

    private final Label statusBanner = new Label();
    private final TextField groupSearchField = new TextField();
    private final TableView<GroupSummary> groupTable = new TableView<>();
    private final VBox rosterPane = new VBox(10);
    private final VBox addGroupCard = new VBox(12);
    private final ComboBox<Subject> groupSubjectBox = new ComboBox<>();
    private final ComboBox<Teacher> groupTeacherBox = new ComboBox<>();
    private final ComboBox<Room> groupRoomBox = new ComboBox<>();

    private final TableView<Subject> subjectTable = new TableView<>();
    private final TableView<Room> roomTable = new TableView<>();

    private Long selectedGroupId;

    public GroupsAndRoomsView(
            AcademicService academicService,
            TeacherService teacherService,
            StudentService studentService
    ) {
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");
        this.teacherService = Objects.requireNonNull(teacherService, "teacherService must not be null");
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        Tab groupsTab = new Tab(I18n.t("groups.tab.groups"), buildGroupsTab());
        Tab subjectsTab = new Tab(I18n.t("groups.tab.subjects"), buildSubjectsTab());
        Tab roomsTab = new Tab(I18n.t("groups.tab.rooms"), buildRoomsTab());
        tabs.getTabs().addAll(groupsTab, subjectsTab, roomsTab);

        getChildren().addAll(statusBanner, tabs);
        reloadAll();
    }

    private VBox buildGroupsTab() {
        VBox tabRoot = new VBox(14);
        tabRoot.setStyle("-fx-padding: 16 0 0 0;");

        groupSearchField.setPromptText(I18n.t("groups.searchPrompt"));
        groupSearchField.setPrefWidth(320);
        groupSearchField.textProperty().addListener((obs, o, n) -> reloadGroups());

        HBox toolbar = new HBox(12, groupSearchField);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        if (academicService.canManageAcademics()) {
            Button addBtn = new Button(I18n.t("groups.addToggle"));
            addBtn.getStyleClass().add("primary-button");
            addBtn.setOnAction(e -> {
                boolean next = !addGroupCard.isVisible();
                addGroupCard.setVisible(next);
                addGroupCard.setManaged(next);
            });
            toolbar.getChildren().add(addBtn);
        }

        buildAddGroupCard();
        configureGroupTable();

        rosterPane.getStyleClass().add("panel-card");
        rosterPane.setPrefWidth(340);
        rosterPane.setMinWidth(300);
        showEmptyRoster();

        HBox.setHgrow(groupTable, Priority.ALWAYS);
        HBox split = new HBox(16, groupTable, rosterPane);
        split.setFillHeight(true);

        groupTable.getSelectionModel().selectedItemProperty().addListener((obs, o, selected) -> {
            if (selected != null) {
                selectedGroupId = selected.group().id();
                loadRoster(selected);
            } else {
                selectedGroupId = null;
                showEmptyRoster();
            }
        });

        tabRoot.getChildren().addAll(toolbar, addGroupCard, split);
        return tabRoot;
    }

    private void buildAddGroupCard() {
        addGroupCard.getStyleClass().add("panel-card");
        addGroupCard.setVisible(false);
        addGroupCard.setManaged(false);

        Label title = new Label(I18n.t("groups.form.title"));
        title.getStyleClass().add("section-title");

        TextField nameField = new TextField();
        TextField capacityField = new TextField("12");
        TextField feeField = new TextField("200");
        TextField startDateField = new TextField();
        startDateField.setPromptText("2026-12-15");

        configureDropdownConverters();

        Button submitBtn = new Button(I18n.t("groups.form.submit"));
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.setOnAction(e -> {
            try {
                Subject subject = groupSubjectBox.getValue();
                if (subject == null) {
                    throw new IllegalArgumentException("Subject must be selected");
                }
                Teacher teacher = groupTeacherBox.getValue();
                Room room = groupRoomBox.getValue();
                int capacity = Integer.parseInt(capacityField.getText().trim());
                double fee = Double.parseDouble(feeField.getText().trim());

                academicService.createGroup(
                        nameField.getText(),
                        subject.id(),
                        teacher != null ? teacher.id() : null,
                        room != null ? room.id() : null,
                        capacity,
                        fee,
                        startDateField.getText()
                );
                nameField.clear();
                startDateField.clear();
                addGroupCard.setVisible(false);
                addGroupCard.setManaged(false);
                showBanner(I18n.t("groups.created"), false);
                reloadGroups();
            } catch (Exception ex) {
                showBanner(ex.getMessage(), true);
            }
        });

        HBox row1 = new HBox(12,
                labeledControl(I18n.t("groups.form.name"), nameField),
                labeledControl(I18n.t("groups.form.subject"), groupSubjectBox),
                labeledControl(I18n.t("groups.form.teacher"), groupTeacherBox)
        );
        HBox row2 = new HBox(12,
                labeledControl(I18n.t("groups.form.room"), groupRoomBox),
                labeledControl(I18n.t("groups.form.capacity"), capacityField),
                labeledControl(I18n.t("groups.form.fee"), feeField),
                labeledControl(I18n.t("groups.form.startDate"), startDateField)
        );
        HBox row3 = new HBox(submitBtn);
        row3.setAlignment(Pos.CENTER_RIGHT);

        addGroupCard.getChildren().addAll(title, row1, row2, row3);
    }

    private void configureGroupTable() {
        groupTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        groupTable.setPrefHeight(430);
        groupTable.setPlaceholder(new Label(I18n.t("groups.empty")));

        TableColumn<GroupSummary, String> nameCol = new TableColumn<>(I18n.t("groups.form.name"));
        nameCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().group().name()));

        TableColumn<GroupSummary, String> subjectCol = new TableColumn<>(I18n.t("groups.form.subject"));
        subjectCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().subjectName())));

        TableColumn<GroupSummary, String> teacherCol = new TableColumn<>(I18n.t("groups.form.teacher"));
        teacherCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().teacherName())));

        TableColumn<GroupSummary, String> roomCol = new TableColumn<>(I18n.t("groups.form.room"));
        roomCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().roomName())));

        TableColumn<GroupSummary, String> occCol = new TableColumn<>(I18n.t("groups.col.occupancy"));
        occCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().occupancyLabel()));

        TableColumn<GroupSummary, String> feeCol = new TableColumn<>(I18n.t("groups.form.fee"));
        feeCol.setCellValueFactory(d -> new SimpleStringProperty(BrandConfig.get().formatMoney(d.getValue().group().monthlyFeeAzn())));

        groupTable.getColumns().setAll(List.of(nameCol, subjectCol, teacherCol, roomCol, occCol, feeCol));
    }

    private void showEmptyRoster() {
        rosterPane.getChildren().clear();
        Label title = new Label(I18n.t("groups.roster.title"));
        title.getStyleClass().add("section-title");
        Label hint = new Label(I18n.t("groups.roster.selectHint"));
        hint.setWrapText(true);
        hint.setStyle("-fx-text-fill: #64748B;");
        rosterPane.getChildren().addAll(title, hint);
    }

    private void loadRoster(GroupSummary summary) {
        rosterPane.getChildren().clear();
        Label title = new Label(summary.group().name() + " — " + I18n.t("groups.roster.title"));
        title.getStyleClass().add("section-title");

        Label seatsBadge = new Label(I18n.t("groups.roster.seatsLeft", summary.remainingSeats()));
        seatsBadge.getStyleClass().add("badge-pill");
        rosterPane.getChildren().addAll(title, seatsBadge);

        try {
            List<Student> enrolled = academicService.listEnrolledStudents(summary.group().id());
            if (enrolled.isEmpty()) {
                Label empty = new Label(I18n.t("groups.roster.empty"));
                empty.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
                rosterPane.getChildren().add(empty);
            } else {
                for (Student st : enrolled) {
                    Label nameLbl = new Label(st.fullName());
                    nameLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A;");
                    Region spacer = new Region();
                    HBox.setHgrow(spacer, Priority.ALWAYS);
                    HBox row = new HBox(8, nameLbl, spacer);
                    row.setAlignment(Pos.CENTER_LEFT);
                    row.getStyleClass().add("list-item-row");

                    if (academicService.canManageAcademics()) {
                        Button removeBtn = new Button(I18n.t("groups.roster.remove"));
                        removeBtn.setStyle("-fx-background-color: #FEF2F2; -fx-text-fill: #B91C1C; -fx-background-radius: 6; -fx-cursor: hand; -fx-font-size: 11px;");
                        removeBtn.setOnAction(e -> {
                            try {
                                academicService.removeStudentFromGroup(summary.group().id(), st.id());
                                showBanner(I18n.t("groups.roster.removed"), false);
                                reloadGroupsAndKeepSelection(summary.group().id());
                            } catch (Exception ex) {
                                showBanner(ex.getMessage(), true);
                            }
                        });
                        row.getChildren().add(removeBtn);
                    }
                    rosterPane.getChildren().add(row);
                }
            }

            if (academicService.canManageAcademics() && !summary.isFull()) {
                Set<Long> enrolledIds = enrolled.stream().map(Student::id).collect(Collectors.toSet());
                List<Student> available = studentService.listActiveBranchStudents(null, StudentStatus.ACTIVE)
                        .stream()
                        .filter(s -> !enrolledIds.contains(s.id()))
                        .toList();

                ComboBox<Student> studentPicker = new ComboBox<>(FXCollections.observableArrayList(available));
                studentPicker.setMaxWidth(Double.MAX_VALUE);
                studentPicker.setConverter(new StringConverter<>() {
                    @Override
                    public String toString(Student s) {
                        return s == null ? "" : s.fullName();
                    }

                    @Override
                    public Student fromString(String s) {
                        return null;
                    }
                });

                Button enrollBtn = new Button(I18n.t("groups.roster.addStudent"));
                enrollBtn.getStyleClass().add("primary-button");
                enrollBtn.setMaxWidth(Double.MAX_VALUE);
                enrollBtn.setDisable(available.isEmpty());
                enrollBtn.setOnAction(e -> {
                    Student chosen = studentPicker.getValue();
                    if (chosen == null) {
                        return;
                    }
                    try {
                        academicService.enrollStudent(summary.group().id(), chosen.id());
                        showBanner(I18n.t("groups.roster.enrolled"), false);
                        reloadGroupsAndKeepSelection(summary.group().id());
                    } catch (Exception ex) {
                        showBanner(ex.getMessage(), true);
                    }
                });

                rosterPane.getChildren().addAll(studentPicker, enrollBtn);
            }
        } catch (SQLException e) {
            Label err = new Label("DB error: " + e.getMessage());
            err.getStyleClass().add("error-label");
            rosterPane.getChildren().add(err);
        }
    }

    private VBox buildSubjectsTab() {
        VBox root = new VBox(14);
        root.setStyle("-fx-padding: 16 0 0 0;");

        subjectTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        subjectTable.setPrefHeight(340);

        TableColumn<Subject, String> nameCol = new TableColumn<>(I18n.t("groups.form.subject"));
        nameCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().name()));
        TableColumn<Subject, String> descCol = new TableColumn<>(I18n.t("groups.subject.description"));
        descCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().description())));
        TableColumn<Subject, String> feeCol = new TableColumn<>(I18n.t("groups.form.fee"));
        feeCol.setCellValueFactory(d -> new SimpleStringProperty(BrandConfig.get().formatMoney(d.getValue().monthlyFeeAzn())));
        subjectTable.getColumns().setAll(List.of(nameCol, descCol, feeCol));

        if (academicService.canManageAcademics()) {
            VBox card = new VBox(10);
            card.getStyleClass().add("panel-card");
            Label title = new Label(I18n.t("groups.subject.newTitle"));
            title.getStyleClass().add("section-title");

            TextField nameField = new TextField();
            TextField descField = new TextField();
            TextField feeField = new TextField("200");

            Button createBtn = new Button(I18n.t("groups.subject.submit"));
            createBtn.getStyleClass().add("primary-button");
            createBtn.setOnAction(e -> {
                try {
                    double fee = Double.parseDouble(feeField.getText().trim());
                    academicService.createSubject(nameField.getText(), descField.getText(), fee);
                    nameField.clear();
                    descField.clear();
                    showBanner(I18n.t("groups.subject.created"), false);
                    reloadAll();
                } catch (Exception ex) {
                    showBanner(ex.getMessage(), true);
                }
            });

            HBox row = new HBox(12,
                    labeledControl(I18n.t("groups.form.subject"), nameField),
                    labeledControl(I18n.t("groups.subject.description"), descField),
                    labeledControl(I18n.t("groups.form.fee"), feeField),
                    createBtn
            );
            row.setAlignment(Pos.BOTTOM_LEFT);
            card.getChildren().addAll(title, row);
            root.getChildren().add(card);
        }

        root.getChildren().add(subjectTable);
        return root;
    }

    private VBox buildRoomsTab() {
        VBox root = new VBox(14);
        root.setStyle("-fx-padding: 16 0 0 0;");

        roomTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        roomTable.setPrefHeight(340);

        TableColumn<Room, String> nameCol = new TableColumn<>(I18n.t("groups.form.room"));
        nameCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().name()));
        TableColumn<Room, String> capCol = new TableColumn<>(I18n.t("groups.form.capacity"));
        capCol.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().capacity())));
        TableColumn<Room, String> floorCol = new TableColumn<>(I18n.t("groups.room.floor"));
        floorCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().floor())));
        TableColumn<Room, String> statusCol = new TableColumn<>(I18n.t("teachers.col.status"));
        statusCol.setCellValueFactory(d -> new SimpleStringProperty(
                I18n.t(d.getValue().active() ? "teachers.status.active" : "teachers.status.inactive")
        ));
        roomTable.getColumns().setAll(List.of(nameCol, capCol, floorCol, statusCol));

        if (academicService.canManageAcademics()) {
            VBox card = new VBox(10);
            card.getStyleClass().add("panel-card");
            Label title = new Label(I18n.t("groups.room.newTitle"));
            title.getStyleClass().add("section-title");

            TextField nameField = new TextField();
            TextField capField = new TextField("15");
            TextField floorField = new TextField();

            Button createBtn = new Button(I18n.t("groups.room.submit"));
            createBtn.getStyleClass().add("primary-button");
            createBtn.setOnAction(e -> {
                try {
                    int cap = Integer.parseInt(capField.getText().trim());
                    academicService.createRoom(nameField.getText(), cap, floorField.getText());
                    nameField.clear();
                    floorField.clear();
                    showBanner(I18n.t("groups.room.created"), false);
                    reloadAll();
                } catch (Exception ex) {
                    showBanner(ex.getMessage(), true);
                }
            });

            HBox row = new HBox(12,
                    labeledControl(I18n.t("groups.form.room"), nameField),
                    labeledControl(I18n.t("groups.form.capacity"), capField),
                    labeledControl(I18n.t("groups.room.floor"), floorField),
                    createBtn
            );
            row.setAlignment(Pos.BOTTOM_LEFT);
            card.getChildren().addAll(title, row);
            root.getChildren().add(card);
        }

        root.getChildren().add(roomTable);
        return root;
    }

    private void configureDropdownConverters() {
        groupSubjectBox.setMaxWidth(Double.MAX_VALUE);
        groupSubjectBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Subject s) {
                return s == null ? "" : s.name();
            }

            @Override
            public Subject fromString(String s) {
                return null;
            }
        });

        groupTeacherBox.setMaxWidth(Double.MAX_VALUE);
        groupTeacherBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Teacher t) {
                return t == null ? "" : t.fullName();
            }

            @Override
            public Teacher fromString(String s) {
                return null;
            }
        });

        groupRoomBox.setMaxWidth(Double.MAX_VALUE);
        groupRoomBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Room r) {
                return r == null ? "" : r.name() + " (" + r.capacity() + ")";
            }

            @Override
            public Room fromString(String s) {
                return null;
            }
        });
    }

    public final void reloadAll() {
        try {
            List<Subject> subjects = academicService.listSubjects();
            List<Room> rooms = academicService.listRooms(false);
            List<Room> activeRooms = rooms.stream().filter(Room::active).toList();
            List<Teacher> teachers = teacherService.listActiveBranchTeachers(null, null, true);

            subjectTable.setItems(FXCollections.observableArrayList(subjects));
            roomTable.setItems(FXCollections.observableArrayList(rooms));
            groupSubjectBox.setItems(FXCollections.observableArrayList(subjects));
            groupRoomBox.setItems(FXCollections.observableArrayList(activeRooms));
            groupTeacherBox.setItems(FXCollections.observableArrayList(teachers));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
        reloadGroups();
    }

    private void reloadGroups() {
        try {
            List<GroupSummary> groups = academicService.listGroupSummaries(groupSearchField.getText(), true);
            groupTable.setItems(FXCollections.observableArrayList(groups));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void reloadGroupsAndKeepSelection(long groupId) {
        reloadGroups();
        groupTable.getItems().stream()
                .filter(g -> g.group().id() == groupId)
                .findFirst()
                .ifPresent(g -> {
                    groupTable.getSelectionModel().select(g);
                    loadRoster(g);
                });
    }

    private VBox labeledControl(String text, javafx.scene.Node control) {
        Label lbl = new Label(text);
        lbl.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px; -fx-font-weight: bold;");
        VBox box = new VBox(4, lbl, control);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    private String orDash(String value) {
        return (value == null || value.isBlank()) ? "—" : value;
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
