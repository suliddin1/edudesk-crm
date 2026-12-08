package az.edudesk.security;

import az.edudesk.model.User;
import az.edudesk.ui.NavItem;

import java.util.Objects;
import java.util.Optional;

/**
 * Holds the currently authenticated desktop user session and active branch context.
 */
public final class SessionManager {

    private User currentUser;
    private Long activeBranchId;

    public void startSession(User user) {
        this.currentUser = Objects.requireNonNull(user, "user must not be null");
        this.activeBranchId = user.branchId();
    }

    public void clearSession() {
        this.currentUser = null;
        this.activeBranchId = null;
    }

    public boolean isAuthenticated() {
        return currentUser != null;
    }

    public Optional<User> getCurrentUser() {
        return Optional.ofNullable(currentUser);
    }

    public User requireCurrentUser() {
        if (currentUser == null) {
            throw new IllegalStateException("No authenticated user in session");
        }
        return currentUser;
    }

    public long getActiveBranchId() {
        if (activeBranchId == null) {
            throw new IllegalStateException("No active branch in session");
        }
        return activeBranchId;
    }

    public void setActiveBranchId(long branchId) {
        if (branchId <= 0) {
            throw new IllegalArgumentException("branchId must be positive");
        }
        this.activeBranchId = branchId;
    }

    public boolean canAccess(NavItem item) {
        return currentUser != null && RoleAccessPolicy.canAccess(currentUser.role(), item);
    }
}
