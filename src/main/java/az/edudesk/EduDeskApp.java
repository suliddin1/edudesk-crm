package az.edudesk;

import az.edudesk.config.BrandConfig;
import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.repository.AcademicRepository;
import az.edudesk.repository.AttendanceRepository;
import az.edudesk.repository.AuditLogRepository;
import az.edudesk.repository.BranchRepository;
import az.edudesk.repository.DashboardRepository;
import az.edudesk.repository.DebtRepository;
import az.edudesk.repository.ExamAnalyticsRepository;
import az.edudesk.repository.ExamRepository;
import az.edudesk.repository.ExecutiveAnalyticsRepository;
import az.edudesk.repository.KindergartenReportRepository;
import az.edudesk.repository.LeadActivityRepository;
import az.edudesk.repository.LeadRepository;
import az.edudesk.repository.MessagingAndTeacherRepository;
import az.edudesk.repository.NotificationRepository;
import az.edudesk.repository.ParentPortalRepository;
import az.edudesk.repository.PaymentRepository;
import az.edudesk.repository.PayrollAndExpenseRepository;
import az.edudesk.repository.ScheduleRepository;
import az.edudesk.repository.StudentRepository;
import az.edudesk.repository.TeacherRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.service.AcademicService;
import az.edudesk.service.AttendanceService;
import az.edudesk.service.AuditAndAdminService;
import az.edudesk.service.AuthService;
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
import az.edudesk.ui.LoginView;
import az.edudesk.ui.MainShell;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.net.URL;
import java.sql.SQLException;

/**
 * Main JavaFX desktop application entry point for EduDesk CRM.
 * Bootstraps SQLite migrations, seeds demo data on first launch, and manages login/workspace scenes.
 */
public class EduDeskApp extends Application {

    private Stage primaryStage;
    private SessionManager sessionManager;
    private AuthService authService;
    private DashboardService dashboardService;
    private BranchService branchService;
    private StudentService studentService;
    private TeacherService teacherService;
    private AcademicService academicService;
    private ScheduleService scheduleService;
    private AttendanceService attendanceService;
    private QrCheckInService qrCheckInService;
    private PaymentService paymentService;
    private DebtService debtService;
    private PayrollAndExpenseService payrollAndExpenseService;
    private ExamService examService;
    private ExamAnalyticsService examAnalyticsService;
    private LeadService leadService;
    private CrmConversionService crmConversionService;
    private NotificationCenterService notificationCenterService;
    private ParentPortalService parentPortalService;
    private MessagingService messagingService;
    private KindergartenReportService kindergartenReportService;
    private ExecutiveAnalyticsService executiveAnalyticsService;
    private AuditAndAdminService auditAndAdminService;

    @Override
    public void start(Stage primaryStage) {
        this.primaryStage = primaryStage;
        BrandConfig.loadExternalOverridesIfPresent();
        initializeBackend();

        primaryStage.setTitle(BrandConfig.get().getAppName() + " — " + BrandConfig.get().getTagline());
        primaryStage.setMinWidth(1024);
        primaryStage.setMinHeight(680);

        showLoginScene();
        primaryStage.show();
    }

    private void initializeBackend() {
        try {
            DatabaseManager db = DatabaseManager.forDefaultFile();
            new MigrationRunner(db).migrate();
            new DatabaseSeeder(db).seedIfEmpty();

            this.sessionManager = new SessionManager();
            UserRepository userRepository = new UserRepository(db);
            BranchRepository branchRepository = new BranchRepository(db);
            StudentRepository studentRepository = new StudentRepository(db);
            AttendanceRepository attendanceRepository = new AttendanceRepository(db);
            AcademicRepository academicRepository = new AcademicRepository(db);
            LeadRepository leadRepository = new LeadRepository(db);

            this.authService = new AuthService(userRepository, sessionManager);
            this.dashboardService = new DashboardService(new DashboardRepository(db));
            this.branchService = new BranchService(branchRepository, sessionManager);
            this.studentService = new StudentService(studentRepository, sessionManager);
            this.teacherService = new TeacherService(new TeacherRepository(db), sessionManager);
            this.academicService = new AcademicService(academicRepository, sessionManager);
            this.scheduleService = new ScheduleService(new ScheduleRepository(db), sessionManager);
            this.attendanceService = new AttendanceService(attendanceRepository, sessionManager);
            this.qrCheckInService = new QrCheckInService(attendanceRepository, studentRepository, sessionManager);
            this.paymentService = new PaymentService(new PaymentRepository(db), studentRepository, sessionManager);
            this.debtService = new DebtService(new DebtRepository(db), sessionManager);
            this.payrollAndExpenseService = new PayrollAndExpenseService(new PayrollAndExpenseRepository(db), sessionManager);
            this.examService = new ExamService(new ExamRepository(db), sessionManager);
            this.examAnalyticsService = new ExamAnalyticsService(new ExamAnalyticsRepository(db), sessionManager);
            this.leadService = new LeadService(leadRepository, sessionManager);
            this.crmConversionService = new CrmConversionService(
                    leadRepository, new LeadActivityRepository(db), studentService, academicService, sessionManager
            );
            this.notificationCenterService = new NotificationCenterService(
                    new NotificationRepository(db), academicRepository, sessionManager
            );
            this.parentPortalService = new ParentPortalService(new ParentPortalRepository(db), sessionManager);
            this.messagingService = new MessagingService(new MessagingAndTeacherRepository(db), sessionManager);
            this.kindergartenReportService = new KindergartenReportService(
                    new KindergartenReportRepository(db), branchRepository, sessionManager
            );
            this.executiveAnalyticsService = new ExecutiveAnalyticsService(
                    new ExecutiveAnalyticsRepository(db), sessionManager
            );
            this.auditAndAdminService = new AuditAndAdminService(
                    new AuditLogRepository(db), userRepository, sessionManager
            );
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize EduDesk database", e);
        }
    }

    private void showLoginScene() {
        LoginView loginView = new LoginView(authService, user -> showWorkspaceScene());
        applyScene(loginView);
    }

    private void showWorkspaceScene() {
        MainShell shell = new MainShell(
                sessionManager, dashboardService, branchService, studentService,
                teacherService, academicService, scheduleService, attendanceService,
                qrCheckInService, paymentService, debtService, payrollAndExpenseService,
                examService, examAnalyticsService, leadService, crmConversionService,
                notificationCenterService, parentPortalService, messagingService,
                kindergartenReportService, executiveAnalyticsService, auditAndAdminService,
                () -> {
                    authService.logout();
                    showLoginScene();
                }
        );
        applyScene(shell);
    }

    private void applyScene(Parent root) {
        Scene scene = primaryStage.getScene();
        if (scene == null) {
            scene = new Scene(root, 1280, 800);
            URL css = getClass().getResource("/css/theme.css");
            if (css != null) {
                scene.getStylesheets().add(css.toExternalForm());
            }
            primaryStage.setScene(scene);
        } else {
            scene.setRoot(root);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
