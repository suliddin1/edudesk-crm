package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.Branch;
import az.edudesk.model.CenterType;
import az.edudesk.service.BranchService;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.Objects;

/**
 * Interactive Settings screen allowing ADMIN users to edit the active branch profile,
 * create additional branches (training centre, course, kindergarten), and preview runtime rebranding.
 */
public class SettingsView extends VBox {

    private final BranchService branchService;
    private final Runnable onWorkspaceUpdated;
    private final Label statusBanner = new Label();

    public SettingsView(BranchService branchService, Runnable onWorkspaceUpdated) {
        this.branchService = Objects.requireNonNull(branchService, "branchService must not be null");
        this.onWorkspaceUpdated = Objects.requireNonNull(onWorkspaceUpdated, "onWorkspaceUpdated must not be null");

        setSpacing(20);

        statusBanner.setVisible(false);
        statusBanner.setManaged(false);
        statusBanner.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;");

        HBox branchRow = new HBox(16, buildActiveBranchCard(), buildCreateBranchCard());
        branchRow.setFillHeight(true);

        getChildren().addAll(statusBanner, branchRow, buildBrandConfigCard());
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
                branchService.updateBranch(
                        branchId,
                        nameField.getText(),
                        typeBox.getValue(),
                        addressField.getText(),
                        phoneField.getText(),
                        true
                );
                showStatus(I18n.t("settings.saved"));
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
                branchService.createBranch(
                        nameField.getText(),
                        typeBox.getValue(),
                        addressField.getText(),
                        phoneField.getText()
                );
                nameField.clear();
                addressField.clear();
                phoneField.clear();
                showStatus(I18n.t("settings.branchCreated"));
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

    private VBox labeledField(String labelText, javafx.scene.Node control) {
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
