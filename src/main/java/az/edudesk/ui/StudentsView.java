package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import az.edudesk.service.StudentService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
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
 * Interactive Student Database view with live search, status filtering,
 * TableView directory, and RBAC-gated registration form.
 */
public class StudentsView extends VBox {

    private final StudentService studentService;
    private final TextField searchField = new TextField();
    private final ComboBox<StudentStatus> statusFilter = new ComboBox<>();
    private final TableView<Student> table = new TableView<>();
    private final Label statusBanner = new Label();
    private final VBox addFormCard = new VBox(12);
    private final StudentProfilePane profilePane;

    public StudentsView(StudentService studentService) {
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");
        this.profilePane = new StudentProfilePane(
                studentService,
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
                profilePane.loadStudent(selected.id());
            } else {
                profilePane.showEmptyState();
            }
        });

        getChildren().addAll(toolbar, statusBanner, addFormCard, mainSplit);
        reloadTable();
    }

    private HBox buildToolbar() {
        searchField.setPromptText(I18n.t("students.searchPrompt"));
        searchField.setPrefWidth(320);
        searchField.textProperty().addListener((obs, oldVal, newVal) -> reloadTable());

        statusFilter.getItems().add(null);
        statusFilter.getItems().addAll(StudentStatus.values());
        statusFilter.setValue(null);
        statusFilter.setConverter(new StringConverter<>() {
            @Override
            public String toString(StudentStatus status) {
                return status == null ? I18n.t("students.filter.all") : status.name();
            }

            @Override
            public StudentStatus fromString(String s) {
                return null;
            }
        });
        statusFilter.setOnAction(e -> reloadTable());

        HBox toolbar = new HBox(12, searchField, statusFilter);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        if (studentService.canManageStudents()) {
            Button addBtn = new Button(I18n.t("students.addToggle"));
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

        Label title = new Label(I18n.t("students.form.title"));
        title.getStyleClass().add("section-title");

        TextField fullNameField = new TextField();
        TextField phoneField = new TextField();
        TextField birthDateField = new TextField();
        birthDateField.setPromptText("2009-05-15");

        TextField parentNameField = new TextField();
        TextField parentPhoneField = new TextField();
        parentPhoneField.setPromptText("+994501234567");

        TextField discountField = new TextField("0");
        TextField notesField = new TextField();

        Button submitBtn = new Button(I18n.t("students.form.submit"));
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.setOnAction(e -> {
            try {
                double discount = discountField.getText().isBlank() ? 0.0 : Double.parseDouble(discountField.getText().trim());
                studentService.registerStudent(
                        fullNameField.getText(),
                        birthDateField.getText(),
                        phoneField.getText(),
                        parentNameField.getText(),
                        parentPhoneField.getText(),
                        discount,
                        notesField.getText()
                );
                fullNameField.clear();
                phoneField.clear();
                birthDateField.clear();
                parentNameField.clear();
                parentPhoneField.clear();
                discountField.setText("0");
                notesField.clear();
                addFormCard.setVisible(false);
                addFormCard.setManaged(false);
                showBanner(I18n.t("students.created"), false);
                reloadTable();
            } catch (Exception ex) {
                showBanner(ex.getMessage(), true);
            }
        });

        HBox row1 = new HBox(12,
                labeled(I18n.t("students.col.name"), fullNameField),
                labeled(I18n.t("students.col.phone"), phoneField),
                labeled(I18n.t("students.form.birthDate"), birthDateField)
        );
        HBox row2 = new HBox(12,
                labeled(I18n.t("students.col.parent"), parentNameField),
                labeled(I18n.t("students.col.parentPhone"), parentPhoneField),
                labeled(I18n.t("students.col.discount"), discountField)
        );
        HBox row3 = new HBox(12, labeled(I18n.t("students.form.notes"), notesField), submitBtn);
        row3.setAlignment(Pos.BOTTOM_LEFT);

        addFormCard.getChildren().addAll(title, row1, row2, row3);
    }

    private void configureTable() {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(460);
        table.setPlaceholder(new Label(I18n.t("students.empty")));

        TableColumn<Student, String> nameCol = new TableColumn<>(I18n.t("students.col.name"));
        nameCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().fullName()));

        TableColumn<Student, String> phoneCol = new TableColumn<>(I18n.t("students.col.phone"));
        phoneCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().phone())));

        TableColumn<Student, String> parentCol = new TableColumn<>(I18n.t("students.col.parent"));
        parentCol.setCellValueFactory(d -> new SimpleStringProperty(orDash(d.getValue().parentName())));

        TableColumn<Student, String> parentPhoneCol = new TableColumn<>(I18n.t("students.col.parentPhone"));
        parentPhoneCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().parentPhone()));

        TableColumn<Student, String> qrCol = new TableColumn<>(I18n.t("students.col.qr"));
        qrCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().qrToken()));

        TableColumn<Student, String> discountCol = new TableColumn<>(I18n.t("students.col.discount"));
        discountCol.setCellValueFactory(d -> new SimpleStringProperty(String.format("%.0f%%", d.getValue().monthlyDiscountPct())));

        TableColumn<Student, String> statusCol = new TableColumn<>(I18n.t("students.col.status"));
        statusCol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().status().name()));

        table.getColumns().setAll(List.of(nameCol, phoneCol, parentCol, parentPhoneCol, qrCol, discountCol, statusCol));
    }

    public final void reloadTable() {
        try {
            List<Student> students = studentService.listActiveBranchStudents(searchField.getText(), statusFilter.getValue());
            table.setItems(FXCollections.observableArrayList(students));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private VBox labeled(String text, TextField field) {
        Label lbl = new Label(text);
        lbl.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px; -fx-font-weight: bold;");
        VBox box = new VBox(4, lbl, field);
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
