package az.edudesk.security;

import az.edudesk.model.Role;
import az.edudesk.ui.NavItem;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Role-Based Access Control (RBAC) policy mapping each user role to permitted navigation modules.
 */
public final class RoleAccessPolicy {

    private static final Map<Role, Set<NavItem>> ROLE_PERMISSIONS = new EnumMap<>(Role.class);

    static {
        ROLE_PERMISSIONS.put(Role.ADMIN, EnumSet.allOf(NavItem.class));
        ROLE_PERMISSIONS.put(Role.MANAGER, EnumSet.of(
                NavItem.DASHBOARD,
                NavItem.STUDENTS,
                NavItem.TEACHERS,
                NavItem.GROUPS,
                NavItem.SCHEDULE,
                NavItem.ATTENDANCE,
                NavItem.FINANCE,
                NavItem.EXAMS,
                NavItem.CRM,
                NavItem.NOTIFICATIONS,
                NavItem.PARENT_PORTAL,
                NavItem.MESSAGES,
                NavItem.KINDERGARTEN,
                NavItem.ANALYTICS
        ));
        ROLE_PERMISSIONS.put(Role.TEACHER, EnumSet.of(
                NavItem.DASHBOARD,
                NavItem.STUDENTS,
                NavItem.GROUPS,
                NavItem.SCHEDULE,
                NavItem.ATTENDANCE,
                NavItem.EXAMS,
                NavItem.NOTIFICATIONS,
                NavItem.MESSAGES,
                NavItem.KINDERGARTEN
        ));
        ROLE_PERMISSIONS.put(Role.PARENT, EnumSet.of(
                NavItem.PARENT_PORTAL,
                NavItem.MESSAGES,
                NavItem.DASHBOARD,
                NavItem.SCHEDULE,
                NavItem.ATTENDANCE,
                NavItem.FINANCE,
                NavItem.EXAMS,
                NavItem.NOTIFICATIONS
        ));
        ROLE_PERMISSIONS.put(Role.STUDENT, EnumSet.of(
                NavItem.PARENT_PORTAL,
                NavItem.MESSAGES,
                NavItem.DASHBOARD,
                NavItem.SCHEDULE,
                NavItem.ATTENDANCE,
                NavItem.EXAMS
        ));
    }

    private RoleAccessPolicy() {
    }

    public static boolean canAccess(Role role, NavItem item) {
        if (role == null || item == null) {
            return false;
        }
        return ROLE_PERMISSIONS.getOrDefault(role, Set.of()).contains(item);
    }

    public static Set<NavItem> allowedModules(Role role) {
        if (role == null) {
            return Set.of();
        }
        return Set.copyOf(ROLE_PERMISSIONS.getOrDefault(role, Set.of()));
    }
}
