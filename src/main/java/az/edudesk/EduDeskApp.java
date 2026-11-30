package az.edudesk;

import az.edudesk.config.BrandConfig;
import az.edudesk.ui.MainShell;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.net.URL;

/**
 * Main JavaFX desktop application entry point for EduDesk CRM.
 */
public class EduDeskApp extends Application {

    @Override
    public void start(Stage primaryStage) {
        MainShell root = new MainShell();
        Scene scene = new Scene(root, 1280, 800);

        URL css = getClass().getResource("/css/theme.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }

        primaryStage.setTitle(BrandConfig.get().getAppName() + " — " + BrandConfig.get().getTagline());
        primaryStage.setMinWidth(1024);
        primaryStage.setMinHeight(680);
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
