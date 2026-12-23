package az.edudesk.ui;

/**
 * Top-level navigation destinations in the EduDesk CRM desktop shell.
 */
public enum NavItem {
    DASHBOARD("nav.dashboard"),
    STUDENTS("nav.students"),
    TEACHERS("nav.teachers"),
    GROUPS("nav.groups"),
    SCHEDULE("nav.schedule"),
    ATTENDANCE("nav.attendance"),
    FINANCE("nav.finance"),
    EXAMS("nav.exams"),
    CRM("nav.crm"),
    NOTIFICATIONS("nav.notifications"),
    PARENT_PORTAL("nav.parentPortal"),
    MESSAGES("nav.messages"),
    KINDERGARTEN("nav.kindergarten"),
    ANALYTICS("nav.analytics"),
    SETTINGS("nav.settings");

    private final String i18nKey;

    NavItem(String i18nKey) {
        this.i18nKey = i18nKey;
    }

    public String getI18nKey() {
        return i18nKey;
    }
}
