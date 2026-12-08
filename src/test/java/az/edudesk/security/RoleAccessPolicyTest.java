package az.edudesk.security;

import az.edudesk.model.Role;
import az.edudesk.ui.NavItem;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleAccessPolicyTest {

    @Test
    void adminHasFullModuleAccess() {
        for (NavItem item : NavItem.values()) {
            assertTrue(RoleAccessPolicy.canAccess(Role.ADMIN, item));
        }
    }

    @Test
    void teacherAndParentHaveRestrictedModuleAccess() {
        assertTrue(RoleAccessPolicy.canAccess(Role.TEACHER, NavItem.ATTENDANCE));
        assertFalse(RoleAccessPolicy.canAccess(Role.TEACHER, NavItem.FINANCE));
        assertFalse(RoleAccessPolicy.canAccess(Role.TEACHER, NavItem.SETTINGS));

        assertTrue(RoleAccessPolicy.canAccess(Role.PARENT, NavItem.FINANCE));
        assertFalse(RoleAccessPolicy.canAccess(Role.PARENT, NavItem.CRM));
        assertFalse(RoleAccessPolicy.canAccess(Role.STUDENT, NavItem.FINANCE));
    }
}
