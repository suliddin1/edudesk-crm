package az.edudesk;

/**
 * Non-Application launcher wrapper so shaded JARs start cleanly without module-path flags.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        EduDeskApp.main(args);
    }
}
