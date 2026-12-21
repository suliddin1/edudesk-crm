package az.edudesk.service;

import az.edudesk.model.Lead;
import az.edudesk.model.LeadActivity;
import az.edudesk.model.LeadActivityType;
import az.edudesk.model.LeadSourceStat;
import az.edudesk.model.LeadStage;
import az.edudesk.model.Role;
import az.edudesk.model.Student;
import az.edudesk.model.User;
import az.edudesk.repository.LeadActivityRepository;
import az.edudesk.repository.LeadRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * CRM Sales II service handling call/meeting activity logging, callback reminders,
 * acquisition-source analytics, and 1-click Lead -> Student conversion (with optional group enrollment).
 */
public final class CrmConversionService {

    public record ConversionResult(Lead convertedLead, Student createdStudent, Long enrolledGroupId) {
    }

    private final LeadRepository leadRepository;
    private final LeadActivityRepository activityRepository;
    private final StudentService studentService;
    private final AcademicService academicService;
    private final SessionManager sessionManager;
    private final Clock clock;

    public CrmConversionService(
            LeadRepository leadRepository,
            LeadActivityRepository activityRepository,
            StudentService studentService,
            AcademicService academicService,
            SessionManager sessionManager
    ) {
        this(leadRepository, activityRepository, studentService, academicService, sessionManager, Clock.systemDefaultZone());
    }

    public CrmConversionService(
            LeadRepository leadRepository,
            LeadActivityRepository activityRepository,
            StudentService studentService,
            AcademicService academicService,
            SessionManager sessionManager,
            Clock clock
    ) {
        this.leadRepository = Objects.requireNonNull(leadRepository, "leadRepository must not be null");
        this.activityRepository = Objects.requireNonNull(activityRepository, "activityRepository must not be null");
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public boolean canManageCrm() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public LeadActivity logActivity(
            long leadId,
            LeadActivityType type,
            String summary,
            LocalDate nextFollowUp
    ) throws SQLException {
        User actor = requireCrmPermission();
        Lead lead = requireBranchLead(leadId);

        LeadActivity saved = activityRepository.recordActivity(leadId, type, summary, actor.id());

        // Automatically move NEW lead to CONTACTED once a call/meeting/WhatsApp is logged
        if (lead.stage() == LeadStage.NEW && type != LeadActivityType.NOTE) {
            leadRepository.updateStage(leadId, lead.branchId(), LeadStage.CONTACTED);
        }
        if (nextFollowUp != null) {
            leadRepository.updateFollowUpAndNotes(leadId, lead.branchId(), nextFollowUp.toString(), lead.notes());
        }
        return saved;
    }

    public List<LeadActivity> listActivities(long leadId) throws SQLException {
        sessionManager.requireCurrentUser();
        return activityRepository.findByLead(leadId);
    }

    public List<Lead> getDueFollowUps() throws SQLException {
        sessionManager.requireCurrentUser();
        return activityRepository.findDueFollowUps(
                sessionManager.getActiveBranchId(),
                LocalDate.now(clock).toString()
        );
    }

    public List<LeadSourceStat> getSourceAnalytics() throws SQLException {
        sessionManager.requireCurrentUser();
        return activityRepository.summarizeBySource(sessionManager.getActiveBranchId());
    }

    public ConversionResult convertLeadToStudent(
            long leadId,
            String parentName,
            String parentPhone,
            double monthlyDiscountPct,
            Long enrollGroupId
    ) throws SQLException {
        User actor = requireCrmPermission();
        Lead lead = requireBranchLead(leadId);
        if (lead.stage() == LeadStage.ENROLLED) {
            throw new IllegalStateException("Lead is already enrolled as a student: " + lead.fullName());
        }

        String effectiveParentPhone = (parentPhone == null || parentPhone.isBlank()) ? lead.phone() : parentPhone.trim();
        String effectiveParentName = (parentName == null || parentName.isBlank()) ? lead.fullName() : parentName.trim();
        String studentNotes = "CRM Lead #" + lead.id() + " (" + lead.source() + ")"
                + (lead.notes() != null && !lead.notes().isBlank() ? " — " + lead.notes() : "");

        Student createdStudent = studentService.registerStudent(
                lead.fullName(),
                null,
                lead.phone(),
                effectiveParentName,
                effectiveParentPhone,
                monthlyDiscountPct,
                studentNotes
        );

        if (enrollGroupId != null) {
            academicService.enrollStudent(enrollGroupId, createdStudent.id());
        }

        leadRepository.updateStage(leadId, lead.branchId(), LeadStage.ENROLLED);
        activityRepository.recordActivity(
                leadId,
                LeadActivityType.NOTE,
                "Tələbəyə çevrildi → " + createdStudent.qrToken()
                        + (enrollGroupId != null ? " (Qrup #" + enrollGroupId + ")" : ""),
                actor.id()
        );

        Lead updatedLead = leadRepository.findById(leadId).orElse(lead);
        return new ConversionResult(updatedLead, createdStudent, enrollGroupId);
    }

    private Lead requireBranchLead(long leadId) throws SQLException {
        Lead lead = leadRepository.findById(leadId)
                .orElseThrow(() -> new IllegalArgumentException("Lead not found: #" + leadId));
        if (lead.branchId() != sessionManager.getActiveBranchId()) {
            throw new IllegalStateException("Lead belongs to another branch");
        }
        return lead;
    }

    private User requireCrmPermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can manage CRM activities and conversions");
        }
        return user;
    }
}
