package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.SalaryType;
import az.edudesk.model.Teacher;
import az.edudesk.service.TeacherService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/**
 * Interactive Teacher Directory view with live search, salary-type and active filtering,
 * registration form, and TeacherProfilePane inspector.
 */
public class TeachersView extends VBox {

    private final TeacherService teacherService;
    private final TextField searchField = new TextField();
    private final ComboBox<SalaryType> salaryFilter = new ComboBox<>();
    private final CheckBox activeOnlyCheck = new CheckBox();
    private final TableView<Teacher> table = new TableView<>();
    private final Label statusBanner = new Label();
    private final VBox addFormCard = new VBox(12);
    private final TeacherProfilePane profilePane;

    public TeachersView(TeacherService teacherService) {
        this.teacherService = Objects.requireNonNull(teacherService, "teacherService must not be null");
        this.profilePane = new TeacherProfilePane(
                teacherService,
                this::reloadTable,
                msg -> showBanner(msg, false)
        );
        setSpacing(16);

        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        HBox toolbar = buildToolbar();
        buildAddForm();
        configureTable();

        HBox.setHgrow(table, Priority.ALWAYS);
        HBox mainSplit = new HBox(16, table, profilePane);
        mainSplit.setFillHeight(true);

        table.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, selected) -> {
            if (selected != null) {
                profilePane.loadTeacher(selected.id());
            } else {
                profilePane.showEmptyState();
            }
        });

        getChildren().addAll(toolbar, statusBanner, addFormCard, mainSplit);
        reloadTable();
    }

    private HBox buildToolbar() {
        searchField.setPromptText(I18n.t("teachers.searchPrompt"));
        searchField.setPrefWidth(290);
        searchField.textProperty().addListener((obs, oldVal, newVal) -> reloadTable());

        salaryFilter.getItems().add(null);
        salaryFilter.getItems().addAll(SalaryType.values());
        salaryFilter.setValue(null);
        salaryFilter.setConverter(new StringConverter<>() {
            @Override
            public String toString(SalaryType type) {
                return type == null ? I18n.t("teachers.filter.allSalary") : type.name();
            }

            @Override
            public SalaryType fromString(String s) {
                return null;
            }
        });
        salaryFilter.setOnAction(e -> reloadTable());

        activeOnlyCheck.setText(I18n.t("teachers.filter.activeOnly"));
        activeOnlyCheck.setSelected(true);
        activeOnlyCheck.setOnAction(e -> reloadTable());

        HBox toolbar = new HBox(12, searchField, salaryFilter, activeOnlyCheck);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        if (teacherService.canManageTeachers()) {
            Button addBtn = new Button(I18n.t("teachers.addToggle"));
            addBtn.getStyleClass().add("primary-button");
            addBtn.setOnAction(e -> {
                boolean next = !addFormCard.isVisible();
                addFormCard.setVisible(next);
                addFormCard.setManaged(next);
            });
            toolbar.getChildren().add(addBtn);
        }
        return toolbar;
    }

    private void buildAddForm() {
        addFormCard.getStyleClass().add("panel-card");
        addFormCard.setVisible(false);
        addFormCard.setManaged(false);

        Label title = new Label(I18n.t("teachers.form.title"));
        title.getStyleClass().add("section-title");

        TextField fullNameField = new TextField();
        TextField phoneField = new TextField();
        phoneField.setPromptText("+994501234567");
        TextField emailField = new TextField();
        TextField specializationField = new TextField();

        ComboBox<SalaryType> salaryTypeBox = new ComboBox<>();
        salaryTypeBox.getItems().addAll(SalaryType.values());
        salaryTypeBox.setValue(SalaryType.FIXED);
        salaryTypeBox.setMaxWidth(Double.MAX_VALUE);

        TextField salaryRateField = new TextField("1000");

        Button submitBtn = new Button(I18n.t("teachers.form.submit"));
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.setOnAction(e -> {
            try {
                double rate = salaryRateField.getText().isBlank() ? 0.0 : Double.parseDouble(salaryRateField.getText().trim());
                teacherService.registerTeacher(
                        fullNameField.getText(),
                        phoneField.getText(),
                        emailField.getText(),
                        specializationField.getText(),
                        salaryTypeBox.getValue(),
                        rate
                );
                fullNameField.clear();
                phoneField.clear();
                emailField.clear();
                specializationField.clear();
                salaryTypeBox.setValue(SalaryType.FIXED);
                salaryRateField.setText("1000");
                addFormCard.setVisible(false);
                addFormCard.setManaged(false);
                showBanner(I18n.t("teachers.created"), false);
                reloadTable();
            } catch (Exception ex) {
                showBanner(ex.getMessage(), true);
            }
        });

        HBox row1 = new HBox(12,
                labeled(I18n.t("teachers.col.name"), fullNameField),
                labeled(I18n.t("teachers.col.phone"), phoneField),
                labeled(I18n.t("teachers.col.email"), emailField)
        );
        HBox row2 = new HBox(12,
                labeled(I18n.t("teachers.col.specialization"), specializationField),
                labeledControl(I18n.t("teachers.col.salaryType"), salaryTypeBox),
                labeled(I18n.t("teachers.col.salaryRate"), salaryRateField)
        );
        HBox row3 = new HBox(12, submitBtn);
        row3.setAlignment(Pos.CENTER_RIGHT);

        addFormCard.getChildren().addAll(title, row1, row2, row3);
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(460);
        table.setPlaceholder(new Label(I18n.t("teachers.empty")));

        TableColumn<Teacher, String> nameCol = new TableColumn<>(I18n.t("teachers.col.name"));
        nameCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().fullName()));

        TableColumn<Teacher, String> phoneCol = new TableColumn<>(I18n.t("teachers.col.phone"));
        phoneCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().phone()));

        TableColumn<Teacher, String> specCol = new TableColumn<>(I18n.t("teachers.col.specialization"));
        specCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().specialization())));

        TableColumn<Teacher, String> typeCol = new TableColumn<>(I18n.t("teachers.col.salaryType"));
        typeCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().salaryType().name()));

        TableColumn<Teacher, String> rateCol = new TableColumn<>(I18n.t("teachers.col.salaryRate"));
        rateCol.setCellValueFactory(d -> new SimpleStringProperty(formatRate(d.getValue())));

        TableColumn<Teacher, String> statusCol = new TableColumn<>(I18n.t("teachers.col.status"));
        statusCol.setCellValueFactory(d -> new SimpleStringProperty(
                I18n.t(d.getValue().active() ? "teachers.status.active" : "teachers.status.inactive")
        ));

        table.getColumns().setAll(List.of(nameCol, phoneCol, specCol, typeCol, rateCol, statusCol));
    }

    public final void reloadTable() {
        try {
            Boolean activeFilter = activeOnlyCheck.isSelected() ? Boolean.TRUE : null;
            List<Teacher> teachers = teacherService.listActiveBranchTeachers(
                    searchField.getText(),
                    salaryFilter.getValue(),
                    activeFilter
            );
            table.setItems(FXCollections.observableArrayList(teachers));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private String formatRate(Teacher teacher) {
        return switch (teacher.salaryType()) {
            case PERCENTAGE -> String.format("%.0f%%", teacher.salaryRate());
            case HOURLY -> BrandConfig.get().formatMoney(teacher.salaryRate()) + "/h";
            case FIXED -> BrandConfig.get().formatMoney(teacher.salaryRate());
        };
    }

    private VBox labeled(String text, TextField field) {
        return labeledControl(text, field);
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
