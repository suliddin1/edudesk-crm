package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.User;
import az.edudesk.service.AuthService;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Desktop login screen backed by {@link AuthService} with live AZ/EN localization.
 */
public class LoginView extends StackPane {

    private final AuthService authService;
    private final Consumer<User> onLoginSuccess;

    private final Label titleLabel = new Label();
    private final Label subtitleLabel = new Label();
    private final Label emailLabel = new Label();
    private final Label passwordLabel = new Label();
    private final Label errorLabel = new Label();
    private final Label demoHintLabel = new Label();
    private final TextField emailField = new TextField();
    private final PasswordField passwordField = new PasswordField();
    private final Button submitButton = new Button();

    public LoginView(AuthService authService, Consumer<User> onLoginSuccess) {
        this.authService = Objects.requireNonNull(authService, "authService must not be null");
        this.onLoginSuccess = Objects.requireNonNull(onLoginSuccess, "onLoginSuccess must not be null");

        getStyleClass().add("login-shell");
        setAlignment(Pos.CENTER);

        VBox card = new VBox(14);
        card.getStyleClass().add("login-card");
        card.setMaxWidth(400);
        card.setMaxHeight(440);

        Label brandLabel = new Label(BrandConfig.get().getAppName());
        brandLabel.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: #0F172A;");

        subtitleLabel.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
        subtitleLabel.setWrapText(true);

        titleLabel.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #1E293B; -fx-padding: 8 0 0 0;");

        emailField.setPromptText("admin@edudesk.az");
        passwordField.setPromptText("••••••••");
        passwordField.setOnAction(e -> handleLogin());

        submitButton.getStyleClass().add("primary-button");
        submitButton.setMaxWidth(Double.MAX_VALUE);
        submitButton.setOnAction(e -> handleLogin());

        errorLabel.getStyleClass().add("error-label");
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);

        demoHintLabel.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");

        ComboBox<I18n.Language> langBox = new ComboBox<>();
        langBox.getItems().addAll(I18n.Language.values());
        langBox.setValue(I18n.getLanguage());
        langBox.setOnAction(e -> {
            I18n.setLanguage(langBox.getValue());
            refreshTexts();
        });

        HBox footerRow = new HBox(10, demoHintLabel, langBox);
        footerRow.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(
                brandLabel,
                subtitleLabel,
                titleLabel,
                new VBox(6, emailLabel, emailField),
                new VBox(6, passwordLabel, passwordField),
                errorLabel,
                submitButton,
                footerRow
        );

        getChildren().add(card);
        refreshTexts();
    }

    private void handleLogin() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
        try {
            Optional<User> user = authService.login(emailField.getText(), passwordField.getText());
            if (user.isPresent()) {
                onLoginSuccess.accept(user.get());
            } else {
                showError(I18n.t("login.error.invalid"));
            }
        } catch (SQLException e) {
            showError("DB error: " + e.getMessage());
        }
    }

    private void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void refreshTexts() {
        subtitleLabel.setText(I18n.t("app.subtitle"));
        titleLabel.setText(I18n.t("login.title"));
        emailLabel.setText(I18n.t("login.email"));
        passwordLabel.setText(I18n.t("login.password"));
        submitButton.setText(I18n.t("login.submit"));
        demoHintLabel.setText(I18n.t("login.demoHint"));
    }
}
