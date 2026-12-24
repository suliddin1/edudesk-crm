package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.Branch;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.security.SessionManager;
import az.edudesk.service.AcademicService;
import az.edudesk.service.AttendanceService;
import az.edudesk.service.AuditAndAdminService;
import az.edudesk.service.BranchService;
import az.edudesk.service.CrmConversionService;
import az.edudesk.service.DashboardService;
import az.edudesk.service.DebtService;
import az.edudesk.service.ExamAnalyticsService;
import az.edudesk.service.ExamService;
import az.edudesk.service.ExecutiveAnalyticsService;
import az.edudesk.service.KindergartenReportService;
import az.edudesk.service.LeadService;
import az.edudesk.service.MessagingService;
import az.edudesk.service.NotificationCenterService;
import az.edudesk.service.ParentPortalService;
import az.edudesk.service.PaymentService;
import az.edudesk.service.PayrollAndExpenseService;
import az.edudesk.service.QrCheckInService;
import az.edudesk.service.ScheduleService;
import az.edudesk.service.StudentService;
import az.edudesk.service.TeacherService;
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
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Primary desktop workspace shell with RBAC-filtered sidebar navigation, live multi-branch
 * selector, AZ/EN language switcher, user badge, and logout support.
 */
public class MainShell extends BorderPane {

    private final SessionManager sessionManager;
    private final DashboardService dashboardService;
    private final BranchService branchService;
    private final StudentService studentService;
    private final TeacherService teacherService;
    private final AcademicService academicService;
    private final ScheduleService scheduleService;
    private final AttendanceService attendanceService;
    private final QrCheckInService qrCheckInService;
    private final PaymentService paymentService;
    private final DebtService debtService;
    private final PayrollAndExpenseService payrollAndExpenseService;
    private final ExamService examService;
    private final ExamAnalyticsService examAnalyticsService;
    private final LeadService leadService;
    private final CrmConversionService crmConversionService;
    private final NotificationCenterService notificationCenterService;
    private final ParentPortalService parentPortalService;
    private final MessagingService messagingService;
    private final KindergartenReportService kindergartenReportService;
    private final ExecutiveAnalyticsService executiveAnalyticsService;
    private final AuditAndAdminService auditAndAdminService;
    private final Runnable onLogout;
    private final Map<NavItem, Button> navButtons = new EnumMap<>(NavItem.class);
    private final Label brandTitle = new Label();
    private final Label pageTitle = new Label();
    private final Label brandSubtitle = new Label();
    private final ComboBox<Branch> branchSelector = new ComboBox<>();
    private final Button logoutButton = new Button();
    private final VBox contentHost = new VBox();
    private NavItem activeItem = NavItem.DASHBOARD;
    private boolean updatingBranchSelector = false;

    public MainShell(
            SessionManager sessionManager,
            DashboardService dashboardService,
            BranchService branchService,
            StudentService studentService,
            TeacherService teacherService,
            AcademicService academicService,
            ScheduleService scheduleService,
            AttendanceService attendanceService,
            QrCheckInService qrCheckInService,
            PaymentService paymentService,
            DebtService debtService,
            PayrollAndExpenseService payrollAndExpenseService,
            ExamService examService,
            ExamAnalyticsService examAnalyticsService,
            LeadService leadService,
            CrmConversionService crmConversionService,
            NotificationCenterService notificationCenterService,
            ParentPortalService parentPortalService,
            MessagingService messagingService,
            KindergartenReportService kindergartenReportService,
            ExecutiveAnalyticsService executiveAnalyticsService,
            AuditAndAdminService auditAndAdminService,
            Runnable onLogout
    ) {
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        this.dashboardService = Objects.requireNonNull(dashboardService, "dashboardService must not be null");
        this.branchService = Objects.requireNonNull(branchService, "branchService must not be null");
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");
        this.teacherService = Objects.requireNonNull(teacherService, "teacherService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");
        this.scheduleService = Objects.requireNonNull(scheduleService, "scheduleService must not be null");
        this.attendanceService = Objects.requireNonNull(attendanceService, "attendanceService must not be null");
        this.qrCheckInService = Objects.requireNonNull(qrCheckInService, "qrCheckInService must not be null");
        this.paymentService = Objects.requireNonNull(paymentService, "paymentService must not be null");
        this.debtService = Objects.requireNonNull(debtService, "debtService must not be null");
        this.payrollAndExpenseService = Objects.requireNonNull(payrollAndExpenseService, "payrollAndExpenseService must not be null");
        this.examService = Objects.requireNonNull(examService, "examService must not be null");
        this.examAnalyticsService = Objects.requireNonNull(examAnalyticsService, "examAnalyticsService must not be null");
        this.leadService = Objects.requireNonNull(leadService, "leadService must not be null");
        this.crmConversionService = Objects.requireNonNull(crmConversionService, "crmConversionService must not be null");
        this.notificationCenterService = Objects.requireNonNull(notificationCenterService, "notificationCenterService must not be null");
        this.parentPortalService = Objects.requireNonNull(parentPortalService, "parentPortalService must not be null");
        this.messagingService = Objects.requireNonNull(messagingService, "messagingService must not be null");
        this.kindergartenReportService = Objects.requireNonNull(kindergartenReportService, "kindergartenReportService must not be null");
        this.executiveAnalyticsService = Objects.requireNonNull(executiveAnalyticsService, "executiveAnalyticsService must not be null");
        this.auditAndAdminService = Objects.requireNonNull(auditAndAdminService, "auditAndAdminService must not be null");
        this.onLogout = Objects.requireNonNull(onLogout, "onLogout must not be null");

        setLeft(buildSidebar());
        setTop(buildTopbar());

        contentHost.getStyleClass().add("content-area");
        ScrollPane scrollPane = new ScrollPane(contentHost);
        scrollPane.setFitToWidth(true);
        scrollPane.setStyle("-fx-background-color: transparent; -fx-background: #F8FAFC;");
        setCenter(scrollPane);

        reloadBranches();
        selectModule(parentPortalService.isPortalPrimaryRole() ? NavItem.PARENT_PORTAL : NavItem.DASHBOARD);
    }

    private VBox buildSidebar() {
        VBox sidebar = new VBox();
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(240);

        brandTitle.setText(BrandConfig.get().getAppName());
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

        branchSelector.setConverter(new StringConverter<>() {
            @Override
            public String toString(Branch branch) {
                return branch == null ? "" : branch.name();
            }

            @Override
            public Branch fromString(String string) {
                return null;
            }
        });
        User user = sessionManager.requireCurrentUser();
        branchSelector.setDisable(user.role() != Role.ADMIN);
        branchSelector.setOnAction(e -> {
            if (updatingBranchSelector) {
                return;
            }
            Branch selected = branchSelector.getValue();
            if (selected != null && selected.id() != sessionManager.getActiveBranchId()) {
                try {
                    branchService.switchActiveBranch(selected.id());
                    auditAndAdminService.logAction("BRANCH_SWITCHED", "BRANCH", String.valueOf(selected.id()),
                            "Switched active workspace to " + selected.name());
                    selectModule(activeItem);
                } catch (Exception ignored) {
                    reloadBranches();
                }
            }
        });

        Label userBadge = new Label(user.fullName() + " (" + user.role().name() + ")");
        userBadge.setStyle("-fx-background-color: #F1F5F9; -fx-text-fill: #334155; -fx-padding: 6 12; -fx-background-radius: 6;");

        ComboBox<I18n.Language> langSelector = new ComboBox<>();
        langSelector.getItems().addAll(I18n.Language.values());
        langSelector.setValue(I18n.getLanguage());
        langSelector.setOnAction(e -> {
            I18n.setLanguage(langSelector.getValue());
            refreshTexts();
        });

        topbar.getChildren().addAll(pageTitle, spacer, branchSelector, userBadge, langSelector);
        return topbar;
    }

    private void reloadBranches() {
        updatingBranchSelector = true;
        try {
            List<Branch> branches = branchService.listAccessibleBranches();
            branchSelector.getItems().setAll(branches);
            long activeId = sessionManager.getActiveBranchId();
            branches.stream()
                    .filter(b -> b.id() == activeId)
                    .findFirst()
                    .ifPresent(branchSelector::setValue);
        } catch (SQLException ignored) {
            branchSelector.getItems().clear();
        } finally {
            updatingBranchSelector = false;
        }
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
            return new DashboardView(dashboardService, sessionManager);
        }
        if (item == NavItem.STUDENTS) {
            return new StudentsView(studentService);
        }
        if (item == NavItem.TEACHERS) {
            return new TeachersView(teacherService);
        }
        if (item == NavItem.GROUPS) {
            return new GroupsAndRoomsView(academicService, teacherService, studentService);
        }
        if (item == NavItem.SCHEDULE) {
            return new ScheduleView(scheduleService, academicService, teacherService);
        }
        if (item == NavItem.ATTENDANCE) {
            return new AttendanceView(attendanceService, qrCheckInService, academicService);
        }
        if (item == NavItem.FINANCE) {
            return new FinanceView(paymentService, debtService, payrollAndExpenseService, studentService, academicService);
        }
        if (item == NavItem.EXAMS) {
            return new ExamsView(examService, examAnalyticsService, academicService, studentService);
        }
        if (item == NavItem.CRM) {
            return new CrmView(leadService, crmConversionService, academicService);
        }
        if (item == NavItem.NOTIFICATIONS) {
            return new NotificationsView(notificationCenterService, academicService);
        }
        if (item == NavItem.PARENT_PORTAL) {
            return new ParentPortalView(parentPortalService);
        }
        if (item == NavItem.MESSAGES) {
            return new TeacherAndMessagingView(messagingService);
        }
        if (item == NavItem.KINDERGARTEN) {
            return new KindergartenDailyReportView(kindergartenReportService, studentService);
        }
        if (item == NavItem.ANALYTICS) {
            return new AnalyticsAndReportsView(executiveAnalyticsService);
        }
        if (item == NavItem.SETTINGS) {
            return new SettingsView(branchService, auditAndAdminService, () -> {
                brandTitle.setText(BrandConfig.get().getAppName());
                reloadBranches();
            });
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

    private void refreshTexts() {
        brandTitle.setText(BrandConfig.get().getAppName());
        brandSubtitle.setText(I18n.t("app.subtitle"));
        logoutButton.setText(I18n.t("nav.logout"));
        navButtons.forEach((nav, btn) -> btn.setText(I18n.t(nav.getI18nKey())));
        selectModule(activeItem);
    }
}
