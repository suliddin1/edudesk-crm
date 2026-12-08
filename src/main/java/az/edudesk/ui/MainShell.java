package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.User;
import az.edudesk.security.SessionManager;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Primary desktop workspace shell with RBAC-filtered sidebar navigation, top bar,
 * live AZ/EN language switcher, user badge, and logout support.
 */
public class MainShell extends BorderPane {

    private final SessionManager sessionManager;
    private final Runnable onLogout;
    private final Map<NavItem, Button> navButtons = new EnumMap<>(NavItem.class);
    private final Label pageTitle = new Label();
    private final Label brandSubtitle = new Label();
    private final Label branchBadge = new Label();
    private final Button logoutButton = new Button();
    private final VBox contentHost = new VBox();
    private NavItem activeItem = NavItem.DASHBOARD;

    public MainShell(SessionManager sessionManager, Runnable onLogout) {
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        this.onLogout = Objects.requireNonNull(onLogout, "onLogout must not be null");

        setLeft(buildSidebar());
        setTop(buildTopbar());

        contentHost.getStyleClass().add("content-area");
        ScrollPane scrollPane = new ScrollPane(contentHost);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: transparent; -fx-background: #F8FAFC;");
        setCenter(scrollPane);

        selectModule(NavItem.DASHBOARD);
    }

    private VBox buildSidebar() {
        VBox sidebar = new VBox();
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(240);

        Label brandTitle = new Label(BrandConfig.get().getAppName());
        brandTitle.getStyleClass().add("brand-title");

        brandSubtitle.setText(I18n.t("app.subtitle"));
        brandSubtitle.getStyleClass().add("brand-subtitle");
        brandSubtitle.setWrapText(true);

        VBox headerBox = new VBox(4, brandTitle, brandSubtitle);
        headerBox.setStyle("-fx-padding: 0 6 18 6;");
        sidebar.getChildren().add(headerBox);

        for (NavItem item : NavItem.values()) {
            if (!sessionManager.canAccess(item)) {
                continue;
            }
            Button btn = new Button(I18n.t(item.getI18nKey()));
            btn.getStyleClass().add("nav-button");
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setOnAction(e -> selectModule(item));
            navButtons.put(item, btn);
            sidebar.getChildren().add(btn);
        }

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        logoutButton.setText(I18n.t("nav.logout"));
        logoutButton.getStyleClass().add("danger-outline-button");
        logoutButton.setMaxWidth(Double.MAX_VALUE);
        logoutButton.setOnAction(e -> onLogout.run());

        sidebar.getChildren().addAll(spacer, logoutButton);
        return sidebar;
    }

    private HBox buildTopbar() {
        HBox topbar = new HBox(16);
        topbar.getStyleClass().add("topbar");
        topbar.setAlignment(Pos.CENTER_LEFT);

        pageTitle.getStyleClass().add("page-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        branchBadge.setText(I18n.t("branch.main"));
        branchBadge.setStyle("-fx-background-color: #EFF6FF; -fx-text-fill: #1D4ED8; -fx-padding: 6 12; -fx-background-radius: 6; -fx-font-weight: bold;");

        User user = sessionManager.requireCurrentUser();
        Label userBadge = new Label(user.fullName() + " (" + user.role().name() + ")");
        userBadge.setStyle("-fx-background-color: #F1F5F9; -fx-text-fill: #334155; -fx-padding: 6 12; -fx-background-radius: 6;");

        ComboBox<I18n.Language> langSelector = new ComboBox<>();
        langSelector.getItems().addAll(I18n.Language.values());
        langSelector.setValue(I18n.getLanguage());
        langSelector.setOnAction(e -> {
            I18n.setLanguage(langSelector.getValue());
            refreshTexts();
        });

        topbar.getChildren().addAll(pageTitle, spacer, branchBadge, userBadge, langSelector);
        return topbar;
    }

    public void selectModule(NavItem item) {
        if (!sessionManager.canAccess(item)) {
            return;
        }
        this.activeItem = item;
        navButtons.forEach((nav, btn) -> {
            btn.getStyleClass().remove("nav-button-active");
            if (nav == item) {
                btn.getStyleClass().add("nav-button-active");
            }
        });

        pageTitle.setText(I18n.t(item.getI18nKey()));
        contentHost.getChildren().setAll(renderView(item));
    }

    private Node renderView(NavItem item) {
        if (item == NavItem.DASHBOARD) {
            return buildDashboardOverview();
        }
        VBox placeholder = new VBox(10);
        placeholder.getStyleClass().add("placeholder-card");
        Label title = new Label(I18n.t(item.getI18nKey()));
        title.setStyle("-fx-font-size: 18px; -fx-font-weight: bold;");
        Label desc = new Label(I18n.t("module.comingSoon"));
        desc.setStyle("-fx-text-fill: #64748B;");
        placeholder.getChildren().addAll(title, desc);
        return placeholder;
    }

    private Node buildDashboardOverview() {
        VBox wrapper = new VBox(20);

        User user = sessionManager.requireCurrentUser();
        Label welcome = new Label(I18n.t("dashboard.welcome", user.fullName()));
        welcome.setStyle("-fx-font-size: 16px; -fx-text-fill: #334155;");

        HBox kpiRow = new HBox(16);
        kpiRow.getChildren().addAll(
                buildKpiCard(I18n.t("dashboard.kpi.students"), "0"),
                buildKpiCard(I18n.t("dashboard.kpi.teachers"), "0"),
                buildKpiCard(I18n.t("dashboard.kpi.attendance"), "0%"),
                buildKpiCard(I18n.t("dashboard.kpi.revenue"), BrandConfig.get().formatMoney(0.0))
        );

        wrapper.getChildren().addAll(welcome, kpiRow);
        return wrapper;
    }

    private VBox buildKpiCard(String label, String value) {
        VBox card = new VBox(6);
        card.getStyleClass().add("kpi-card");
        HBox.setHgrow(card, Priority.ALWAYS);

        Label lbl = new Label(label);
        lbl.getStyleClass().add("kpi-label");
        Label val = new Label(value);
        val.getStyleClass().add("kpi-value");

        card.getChildren().addAll(lbl, val);
        return card;
    }

    private void refreshTexts() {
        brandSubtitle.setText(I18n.t("app.subtitle"));
        branchBadge.setText(I18n.t("branch.main"));
        logoutButton.setText(I18n.t("nav.logout"));
        navButtons.forEach((nav, btn) -> btn.setText(I18n.t(nav.getI18nKey())));
        selectModule(activeItem);
    }
}
