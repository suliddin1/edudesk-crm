package az.edudesk.service;

import az.edudesk.model.Lead;
import az.edudesk.model.LeadStage;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.LeadRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Branch-scoped CRM service powering prospective student capture, Kanban column grouping,
 * drag-and-drop stage transitions, and conversion funnel metrics.
 */
public final class LeadService {

    public record PipelineStats(
            int totalLeads,
            int activeLeads,
            int enrolledCount,
            int lostCount,
            double conversionRatePct
    ) {
    }

    private final LeadRepository leadRepository;
    private final SessionManager sessionManager;

    public LeadService(LeadRepository leadRepository, SessionManager sessionManager) {
        this.leadRepository = Objects.requireNonNull(leadRepository, "leadRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public boolean canManageLeads() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public List<Lead> listLeads(LeadStage stageFilter, String sourceFilter, String searchQuery) throws SQLException {
        sessionManager.requireCurrentUser();
        return leadRepository.findByBranch(
                sessionManager.getActiveBranchId(), stageFilter, sourceFilter, searchQuery
        );
    }

    public Map<LeadStage, List<Lead>> getKanbanColumns(String sourceFilter, String searchQuery) throws SQLException {
        List<Lead> leads = listLeads(null, sourceFilter, searchQuery);
        Map<LeadStage, List<Lead>> columns = new EnumMap<>(LeadStage.class);
        for (LeadStage stage : LeadStage.values()) {
            columns.put(stage, new ArrayList<>());
        }
        for (Lead lead : leads) {
            columns.get(lead.stage()).add(lead);
        }
        return columns;
    }

    public Lead createLead(
            String fullName,
            String phone,
            String source,
            String interestedSubject,
            LocalDate nextFollowUp,
            String notes
    ) throws SQLException {
        User actor = requireCrmPermission();
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Lead full name must not be blank");
        }
        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Lead phone must not be blank");
        }
        String cleanSource = (source == null || source.isBlank()) ? "INSTAGRAM" : source.trim().toUpperCase();
        String cleanSubject = (interestedSubject == null || interestedSubject.isBlank()) ? null : interestedSubject.trim();
        String followUpIso = nextFollowUp != null ? nextFollowUp.toString() : null;
        String cleanNotes = (notes == null || notes.isBlank()) ? null : notes.trim();

        return leadRepository.create(new Lead(
                0L,
                sessionManager.getActiveBranchId(),
                fullName.trim(),
                phone.trim(),
                cleanSource,
                cleanSubject,
                LeadStage.NEW,
                actor.id(),
                followUpIso,
                cleanNotes
        ));
    }

    public boolean moveToStage(long leadId, LeadStage newStage) throws SQLException {
        requireCrmPermission();
        Objects.requireNonNull(newStage, "newStage must not be null");
        return leadRepository.updateStage(leadId, sessionManager.getActiveBranchId(), newStage);
    }

    public boolean updateFollowUp(long leadId, LocalDate nextFollowUp, String notes) throws SQLException {
        requireCrmPermission();
        String followUpIso = nextFollowUp != null ? nextFollowUp.toString() : null;
        String cleanNotes = (notes == null || notes.isBlank()) ? null : notes.trim();
        return leadRepository.updateFollowUpAndNotes(leadId, sessionManager.getActiveBranchId(), followUpIso, cleanNotes);
    }

    public boolean deleteLead(long leadId) throws SQLException {
        requireCrmPermission();
        return leadRepository.delete(leadId, sessionManager.getActiveBranchId());
    }

    public List<String> listAvailableSources() throws SQLException {
        sessionManager.requireCurrentUser();
        return leadRepository.listDistinctSources(sessionManager.getActiveBranchId());
    }

    public PipelineStats getPipelineStats() throws SQLException {
        sessionManager.requireCurrentUser();
        Map<LeadStage, Integer> counts = leadRepository.countByStage(sessionManager.getActiveBranchId());
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        int enrolled = counts.getOrDefault(LeadStage.ENROLLED, 0);
        int lost = counts.getOrDefault(LeadStage.LOST, 0);
        int active = total - enrolled - lost;
        double rate = total == 0 ? 0.0 : Math.round((enrolled * 1000.0) / total) / 10.0;
        return new PipelineStats(total, active, enrolled, lost, rate);
    }

    private User requireCrmPermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can manage CRM leads");
        }
        return user;
    }
}
