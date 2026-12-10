package az.edudesk.service;

import az.edudesk.model.Branch;
import az.edudesk.model.CenterType;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.BranchRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/**
 * RBAC-aware service for listing, switching, creating, and updating branches.
 */
public final class BranchService {

    private final BranchRepository branchRepository;
    private final SessionManager sessionManager;

    public BranchService(BranchRepository branchRepository, SessionManager sessionManager) {
        this.branchRepository = Objects.requireNonNull(branchRepository, "branchRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public List<Branch> listAccessibleBranches() throws SQLException {
        User current = sessionManager.requireCurrentUser();
        if (current.role() == Role.ADMIN) {
            return branchRepository.findAllActive();
        }
        return branchRepository.findById(current.branchId())
                .map(List::of)
                .orElseGet(List::of);
    }

    public Branch getActiveBranch() throws SQLException {
        long activeId = sessionManager.getActiveBranchId();
        return branchRepository.findById(activeId)
                .orElseThrow(() -> new IllegalStateException("Active branch not found: " + activeId));
    }

    public Branch switchActiveBranch(long branchId) throws SQLException {
        User current = sessionManager.requireCurrentUser();
        if (current.role() != Role.ADMIN && current.branchId() != branchId) {
            throw new SecurityException("Only ADMIN users can switch to another branch");
        }
        Branch target = branchRepository.findById(branchId)
                .orElseThrow(() -> new IllegalArgumentException("Branch not found: " + branchId));
        if (!target.active()) {
            throw new IllegalStateException("Cannot switch to inactive branch: " + target.name());
        }
        sessionManager.setActiveBranchId(target.id());
        return target;
    }

    public Branch createBranch(String name, CenterType centerType, String address, String phone) throws SQLException {
        requireAdmin();
        Branch branch = new Branch(0L, name, centerType, address, phone, true);
        return branchRepository.create(branch);
    }

    public Branch updateBranch(long id, String name, CenterType centerType, String address, String phone, boolean active)
            throws SQLException {
        requireAdmin();
        Branch updated = new Branch(id, name, centerType, address, phone, active);
        if (!branchRepository.update(updated)) {
            throw new IllegalArgumentException("Branch not found: " + id);
        }
        return updated;
    }

    private void requireAdmin() {
        User current = sessionManager.requireCurrentUser();
        if (current.role() != Role.ADMIN) {
            throw new SecurityException("Admin role required for branch management");
        }
    }
}
