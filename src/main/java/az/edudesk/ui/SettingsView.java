package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.AuditLogEntry;
import az.edudesk.model.Branch;
import az.edudesk.model.CenterType;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.security.RoleAccessPolicy;
import az.edudesk.service.AuditAndAdminService;
import az.edudesk.service.BranchService;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Multi-tab Settings & System Administration workspace (ADMIN):
 * 1) Multi-Branch Management & Runtime Rebranding
 * 2) User Accounts & RBAC Role/Permission Administration
 * 3) Operational Audit Trail (AuditLog) with filtering and CSV export
 */
public class SettingsView extends VBox {

    private final BranchService branchService;
    private final AuditAndAdminService adminService;
    private final Runnable onWorkspaceUpdated;
    private final Label statusBanner = new Label();

    private final TableView<Branch> branchesTable = new TableView<>();
    private final TableView<User> usersTable = new TableView<>();
    private final TableView<AuditLogEntry> auditTable = new TableView<>();

    private final ComboBox<String> auditActionFilter = new ComboBox<>();
    private final TextField auditSearchField = new TextField();

    public SettingsView(
            BranchService branchService,
            AuditAndAdminService adminService,
            Runnable onWorkspaceUpdated
    ) {
        this.branchService = Objects.requireNonNull(branchService, "branchService must not be null");
        this.adminService = Objects.requireNonNull(adminService, "adminService must not be null");
        this.onWorkspaceUpdated = Objects.requireNonNull(onWorkspaceUpdated, "onWorkspaceUpdated must not be null");

        setSpacing(16);

        statusBanner.setVisible(false);
        statusBanner.setManaged(false);
        statusBanner.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        Tab branchesTab = new Tab(I18n.t("settings.tab.branches"), buildBranchesAndBrandTab());
        Tab usersTab = new Tab(I18n.t("settings.tab.users"), buildUsersAndPermissionsTab());
        Tab auditTab = new Tab(I18n.t("settings.tab.audit"), buildAuditTrailTab());
        auditTab.setOnSelectionChanged(e -> {
            if (auditTab.isSelected()) {
                refreshAuditLogs();
            }
        });

        tabs.getTabs().addAll(branchesTab, usersTab, auditTab);
        getChildren().addAll(statusBanner, tabs);

        refreshBranchesTable();
        refreshUsersTable();
        refreshAuditLogs();
    }

    private VBox buildBranchesAndBrandTab() {
        VBox container = new VBox(16);
        container.setPadding(new Insets(14, 0, 14, 0));

        HBox branchRow = new HBox(16, buildActiveBranchCard(), buildCreateBranchCard());
        branchRow.setFillHeight(true);

        container.getChildren().addAll(branchRow, buildAllBranchesTableCard(), buildBrandConfigCard());
        return container;
    }

    @SuppressWarnings("unchecked")
    private VBox buildAllBranchesTableCard() {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");

        Label title = new Label(I18n.t("settings.allBranches"));
        title.getStyleClass().add("section-title");

        TableColumn<Branch, String> idCol = new TableColumn<>("ID");
        idCol.setCellValueFactory(c -> new SimpleStringProperty("#" + c.getValue().id()));
        idCol.setMaxWidth(70);

        TableColumn<Branch, String> nameCol = new TableColumn<>(I18n.t("settings.branchName"));
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name()));

        TableColumn<Branch, String> typeCol = new TableColumn<>(I18n.t("settings.centerType"));
        typeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().centerType().name()));

        TableColumn<Branch, String> addrCol = new TableColumn<>(I18n.t("settings.address"));
        addrCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().address() != null ? c.getValue().address() : ""));

        TableColumn<Branch, String> phoneCol = new TableColumn<>(I18n.t("settings.phone"));
        phoneCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().phone() != null ? c.getValue().phone() : ""));

        branchesTable.getColumns().setAll(idCol, nameCol, typeCol, addrCol, phoneCol);
        branchesTable.setPrefHeight(160);
        branchesTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        card.getChildren().addAll(title, branchesTable);
        return card;
    }

    private VBox buildActiveBranchCard() {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");
        HBox.setHgrow(card, Priority.ALWAYS);

        Label title = new Label(I18n.t("settings.branchSection"));
        title.getStyleClass().add("section-title");

        TextField nameField = new TextField();
        ComboBox<CenterType> typeBox = new ComboBox<>();
        typeBox.getItems().addAll(CenterType.values());
        TextField addressField = new TextField();
        TextField phoneField = new TextField();

        Branch activeBranch;
        try {
            activeBranch = branchService.getActiveBranch();
            nameField.setText(activeBranch.name());
            typeBox.setValue(activeBranch.centerType());
            addressField.setText(activeBranch.address() != null ? activeBranch.address() : "");
            phoneField.setText(activeBranch.phone() != null ? activeBranch.phone() : "");
        } catch (SQLException e) {
            card.getChildren().addAll(title, errorLabel(e.getMessage()));
            return card;
        }

        final long branchId = activeBranch.id();
        Button saveBtn = new Button(I18n.t("settings.save"));
        saveBtn.getStyleClass().add("primary-button");
        saveBtn.setOnAction(e -> {
            try {
                Branch updated = branchService.updateBranch(
                        branchId,
                        nameField.getText(),
                        typeBox.getValue(),
                        addressField.getText(),
                        phoneField.getText(),
                        true
                );
                adminService.logAction("BRANCH_UPDATED", "BRANCH", String.valueOf(branchId),
                        "Updated branch '" + updated.name() + "' (" + updated.centerType() + ")");
                showStatus(I18n.t("settings.saved"));
                refreshBranchesTable();
                onWorkspaceUpdated.run();
            } catch (Exception ex) {
                showError(ex.getMessage());
            }
        });

        card.getChildren().addAll(
                title,
                labeledField(I18n.t("settings.branchName"), nameField),
                labeledField(I18n.t("settings.centerType"), typeBox),
                labeledField(I18n.t("settings.address"), addressField),
                labeledField(I18n.t("settings.phone"), phoneField),
                saveBtn
        );
        return card;
    }

    private VBox buildCreateBranchCard() {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");
        HBox.setHgrow(card, Priority.ALWAYS);

        Label title = new Label(I18n.t("settings.newBranchSection"));
        title.getStyleClass().add("section-title");

        TextField nameField = new TextField();
        ComboBox<CenterType> typeBox = new ComboBox<>();
        typeBox.getItems().addAll(CenterType.values());
        typeBox.setValue(CenterType.TRAINING_CENTER);
        TextField addressField = new TextField();
        TextField phoneField = new TextField();

        Button createBtn = new Button(I18n.t("settings.createBranch"));
        createBtn.getStyleClass().add("primary-button");
        createBtn.setOnAction(e -> {
            try {
                Branch created = branchService.createBranch(
                        nameField.getText(),
                        typeBox.getValue(),
                        addressField.getText(),
                        phoneField.getText()
                );
                adminService.logAction("BRANCH_CREATED", "BRANCH", String.valueOf(created.id()),
                        "Created branch '" + created.name() + "' (" + created.centerType() + ")");
                nameField.clear();
                addressField.clear();
                phoneField.clear();
                showStatus(I18n.t("settings.branchCreated"));
                refreshBranchesTable();
                onWorkspaceUpdated.run();
            } catch (Exception ex) {
                showError(ex.getMessage());
            }
        });

        card.getChildren().addAll(
                title,
                labeledField(I18n.t("settings.branchName"), nameField),
                labeledField(I18n.t("settings.centerType"), typeBox),
                labeledField(I18n.t("settings.address"), addressField),
                labeledField(I18n.t("settings.phone"), phoneField),
                createBtn
        );
        return card;
    }

    private VBox buildBrandConfigCard() {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");

        Label title = new Label(I18n.t("settings.brandSection"));
        title.getStyleClass().add("section-title");

        BrandConfig cfg = BrandConfig.get();
        TextField appNameField = new TextField(cfg.getAppName());
        TextField taglineField = new TextField(cfg.getTagline());
        TextField emailField = new TextField(cfg.getSupportEmail());
        TextField phoneField = new TextField(cfg.getSupportPhone());

        Button saveBrandBtn = new Button(I18n.t("settings.save"));
        saveBrandBtn.getStyleClass().add("primary-button");
        saveBrandBtn.setOnAction(e -> {
            try {
                BrandConfig updated = new BrandConfig(
                        appNameField.getText(),
                        taglineField.getText(),
                        cfg.getVersion(),
                        cfg.getCurrencyCode(),
                        cfg.getCurrencySymbol(),
                        cfg.getPrimaryColorHex(),
                        cfg.getAccentColorHex(),
                        emailField.getText(),
                        phoneField.getText()
                );
                BrandConfig.override(updated);
                adminService.logAction("BRANDING_UPDATED", "BRAND", updated.getAppName(),
                        "Updated runtime branding to " + updated.getAppName());
                showStatus(I18n.t("settings.saved"));
                onWorkspaceUpdated.run();
            } catch (Exception ex) {
                showError(ex.getMessage());
            }
        });

        HBox row1 = new HBox(12,
                labeledField(I18n.t("settings.appName"), appNameField),
                labeledField(I18n.t("settings.tagline"), taglineField)
        );
        HBox row2 = new HBox(12,
                labeledField(I18n.t("settings.supportEmail"), emailField),
                labeledField(I18n.t("settings.phone"), phoneField)
        );
        row1.setAlignment(Pos.CENTER_LEFT);
        row2.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(title, row1, row2, saveBrandBtn);
        return card;
    }

    @SuppressWarnings("unchecked")
    private VBox buildUsersAndPermissionsTab() {
        VBox container = new VBox(16);
        container.setPadding(new Insets(14, 0, 14, 0));

        // Users table
        VBox tableCard = new VBox(10);
        tableCard.getStyleClass().add("panel-card");
        Label tableTitle = new Label(I18n.t("settings.users.title"));
        tableTitle.getStyleClass().add("section-title");

        TableColumn<User, String> nameCol = new TableColumn<>(I18n.t("settings.users.fullName"));
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().fullName()));

        TableColumn<User, String> emailCol = new TableColumn<>(I18n.t("settings.users.email"));
        emailCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().email()));

        TableColumn<User, String> branchCol = new TableColumn<>(I18n.t("settings.users.branch"));
        branchCol.setCellValueFactory(c -> new SimpleStringProperty("#" + c.getValue().branchId()));

        TableColumn<User, String> roleCol = new TableColumn<>(I18n.t("settings.users.role"));
        roleCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().role().name()));

        TableColumn<User, String> activeCol = new TableColumn<>(I18n.t("settings.users.status"));
        activeCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().active() ? I18n.t("settings.users.active") : I18n.t("settings.users.disabled")
        ));

        usersTable.getColumns().setAll(nameCol, emailCol, branchCol, roleCol, activeCol);
        usersTable.setPrefHeight(220);
        usersTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        // Selected user permission editor bar
        ComboBox<Role> editRoleBox = new ComboBox<>();
        editRoleBox.getItems().setAll(Role.values());
        ComboBox<Branch> editBranchBox = buildBranchCombo();
        CheckBox editActiveCheck = new CheckBox(I18n.t("settings.users.active"));
        Button updatePermBtn = new Button(I18n.t("settings.users.updateBtn"));
        updatePermBtn.getStyleClass().add("primary-button");

        usersTable.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, sel) -> {
            if (sel != null) {
                editRoleBox.setValue(sel.role());
                editActiveCheck.setSelected(sel.active());
                editBranchBox.getItems().stream()
                        .filter(b -> b.id() == sel.branchId())
                        .findFirst()
                        .ifPresent(editBranchBox::setValue);
            }
        });

        updatePermBtn.setOnAction(e -> {
            User selected = usersTable.getSelectionModel().getSelectedItem();
            if (selected == null || editBranchBox.getValue() == null || editRoleBox.getValue() == null) {
                showError(I18n.t("settings.users.selectPrompt"));
                return;
            }
            try {
                adminService.updateUserPermissions(
                        selected.id(), editBranchBox.getValue().id(), editRoleBox.getValue(), editActiveCheck.isSelected()
                );
                showStatus(I18n.t("settings.users.updated"));
                refreshUsersTable();
                refreshAuditLogs();
            } catch (Exception ex) {
                showError(ex.getMessage());
            }
        });

        HBox permBar = new HBox(10,
                new Label(I18n.t("settings.users.role") + ":"), editRoleBox,
                new Label(I18n.t("settings.users.branch") + ":"), editBranchBox,
                editActiveCheck, updatePermBtn
        );
        permBar.setAlignment(Pos.CENTER_LEFT);
        tableCard.getChildren().addAll(tableTitle, usersTable, permBar);

        // Create user card + RBAC matrix card side by side
        HBox lowerRow = new HBox(16, buildCreateUserCard(), buildRbacMatrixCard());
        lowerRow.setFillHeight(true);

        container.getChildren().addAll(tableCard, lowerRow);
        return container;
    }

    private VBox buildCreateUserCard() {
        VBox card = new VBox(10);
        card.getStyleClass().add("panel-card");
        HBox.setHgrow(card, Priority.ALWAYS);

        Label title = new Label(I18n.t("settings.users.createTitle"));
        title.getStyleClass().add("section-title");

        TextField nameField = new TextField();
        TextField emailField = new TextField();
        TextField phoneField = new TextField();
        PasswordField passField = new PasswordField();
        ComboBox<Role> roleBox = new ComboBox<>();
        roleBox.getItems().setAll(Role.values());
        roleBox.setValue(Role.MANAGER);
        ComboBox<Branch> branchBox = buildBranchCombo();

        Button createBtn = new Button(I18n.t("settings.users.createBtn"));
        createBtn.getStyleClass().add("primary-button");
        createBtn.setOnAction(e -> {
            if (branchBox.getValue() == null) {
                showError(I18n.t("settings.users.selectBranch"));
                return;
            }
            try {
                adminService.createUser(
                        branchBox.getValue().id(),
                        nameField.getText(),
                        emailField.getText(),
                        phoneField.getText(),
                        passField.getText(),
                        roleBox.getValue()
                );
                nameField.clear();
                emailField.clear();
                phoneField.clear();
                passField.clear();
                showStatus(I18n.t("settings.users.created"));
                refreshUsersTable();
                refreshAuditLogs();
            } catch (Exception ex) {
                showError(ex.getMessage());
            }
        });

        HBox row1 = new HBox(10,
                labeledField(I18n.t("settings.users.fullName"), nameField),
                labeledField(I18n.t("settings.users.email"), emailField)
        );
        HBox row2 = new HBox(10,
                labeledField(I18n.t("settings.phone"), phoneField),
                labeledField(I18n.t("settings.users.password"), passField)
        );
        HBox row3 = new HBox(10,
                labeledField(I18n.t("settings.users.role"), roleBox),
                labeledField(I18n.t("settings.users.branch"), branchBox)
        );

        card.getChildren().addAll(title, row1, row2, row3, createBtn);
        return card;
    }

    private VBox buildRbacMatrixCard() {
        VBox card = new VBox(8);
        card.getStyleClass().add("panel-card");
        card.setPrefWidth(360);

        Label title = new Label(I18n.t("settings.rbac.title"));
        title.getStyleClass().add("section-title");
        card.getChildren().add(title);

        for (Role role : Role.values()) {
            String modules = RoleAccessPolicy.allowedModules(role).stream()
                    .map(Enum::name)
                    .sorted()
                    .collect(Collectors.joining(", "));
            Label roleLbl = new Label(role.name());
            roleLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #1E293B; -fx-font-size: 12px;");
            Label modLbl = new Label(modules);
            modLbl.setWrapText(true);
            modLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");
            VBox item = new VBox(2, roleLbl, modLbl);
            item.setStyle("-fx-background-color: #F8FAFC; -fx-padding: 6 8; -fx-background-radius: 6;");
            card.getChildren().add(item);
        }
        return card;
    }

    @SuppressWarnings("unchecked")
    private VBox buildAuditTrailTab() {
        VBox container = new VBox(12);
        container.setPadding(new Insets(14, 0, 14, 0));

        HBox filterBar = new HBox(10);
        filterBar.setAlignment(Pos.CENTER_LEFT);
        filterBar.getStyleClass().add("panel-card");

        auditActionFilter.getItems().setAll(
                "ALL", "USER_CREATED", "USER_PERMISSIONS_UPDATED",
                "BRANCH_CREATED", "BRANCH_UPDATED", "BRANCH_SWITCHED", "BRANDING_UPDATED"
        );
        auditActionFilter.setValue("ALL");
        auditActionFilter.setOnAction(e -> refreshAuditLogs());

        auditSearchField.setPromptText(I18n.t("settings.audit.searchPrompt"));
        auditSearchField.setPrefWidth(220);
        auditSearchField.setOnAction(e -> refreshAuditLogs());

        Button refreshBtn = new Button(I18n.t("common.refresh"));
        refreshBtn.getStyleClass().add("secondary-button");
        refreshBtn.setOnAction(e -> refreshAuditLogs());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button exportBtn = new Button(I18n.t("settings.audit.exportCsv"));
        exportBtn.getStyleClass().add("primary-button");
        exportBtn.setOnAction(e -> handleExportAuditCsv());

        filterBar.getChildren().addAll(
                new Label(I18n.t("settings.audit.actionFilter")), auditActionFilter,
                auditSearchField, refreshBtn, spacer, exportBtn
        );

        TableColumn<AuditLogEntry, String> timeCol = new TableColumn<>(I18n.t("settings.audit.col.time"));
        timeCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().createdAt()));
        timeCol.setPrefWidth(150);

        TableColumn<AuditLogEntry, String> actorCol = new TableColumn<>(I18n.t("settings.audit.col.actor"));
        actorCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().actorName() + " (" + c.getValue().actorRole() + ")"
        ));

        TableColumn<AuditLogEntry, String> actionCol = new TableColumn<>(I18n.t("settings.audit.col.action"));
        actionCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().action()));

        TableColumn<AuditLogEntry, String> entityCol = new TableColumn<>(I18n.t("settings.audit.col.entity"));
        entityCol.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().entityType() + (c.getValue().entityId().isBlank() ? "" : " #" + c.getValue().entityId())
        ));

        TableColumn<AuditLogEntry, String> detailsCol = new TableColumn<>(I18n.t("settings.audit.col.details"));
        detailsCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().details()));

        auditTable.getColumns().setAll(timeCol, actorCol, actionCol, entityCol, detailsCol);
        auditTable.setPrefHeight(360);
        auditTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        auditTable.setPlaceholder(new Label(I18n.t("settings.audit.empty")));

        VBox tableCard = new VBox(auditTable);
        tableCard.getStyleClass().add("panel-card");

        container.getChildren().addAll(filterBar, tableCard);
        return container;
    }

    private void handleExportAuditCsv() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("settings.audit.exportCsv"));
        chooser.setInitialFileName("audit_logs.csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV (*.csv)", "*.csv"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            adminService.exportAuditCsv(auditActionFilter.getValue(), auditSearchField.getText(), file.toPath());
            showStatus(I18n.t("settings.audit.exported") + " " + file.getName());
        } catch (Exception ex) {
            showError(ex.getMessage());
        }
    }

    private ComboBox<Branch> buildBranchCombo() {
        ComboBox<Branch> box = new ComboBox<>();
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(Branch branch) {
                return branch == null ? "" : branch.name();
            }

            @Override
            public Branch fromString(String string) {
                return null;
            }
        });
        try {
            List<Branch> branches = branchService.listAccessibleBranches();
            box.getItems().setAll(branches);
            if (!branches.isEmpty()) {
                box.setValue(branches.get(0));
            }
        } catch (SQLException ignored) {
        }
        return box;
    }

    private void refreshBranchesTable() {
        try {
            branchesTable.getItems().setAll(branchService.listAccessibleBranches());
        } catch (SQLException e) {
            showError(e.getMessage());
        }
    }

    private void refreshUsersTable() {
        try {
            usersTable.getItems().setAll(adminService.listAllUsers());
        } catch (Exception e) {
            showError(e.getMessage());
        }
    }

    private void refreshAuditLogs() {
        try {
            auditTable.getItems().setAll(
                    adminService.listAuditLogs(auditActionFilter.getValue(), auditSearchField.getText(), 200)
            );
        } catch (Exception e) {
            showError(e.getMessage());
        }
    }

    private VBox labeledField(String labelText, Node control) {
        Label label = new Label(labelText);
        label.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px; -fx-font-weight: bold;");
        VBox box = new VBox(4, label, control);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    private Label errorLabel(String message) {
        Label label = new Label(message);
        label.getStyleClass().add("error-label");
        return label;
    }

    private void showStatus(String message) {
        statusBanner.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;");
        statusBanner.setText(message);
        statusBanner.setVisible(true);
        statusBanner.setManaged(true);
    }

    private void showError(String message) {
        statusBanner.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;");
        statusBanner.setText(message);
        statusBanner.setVisible(true);
        statusBanner.setManaged(true);
    }
}
