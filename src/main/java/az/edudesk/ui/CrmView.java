package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadStage;
import az.edudesk.service.AcademicService;
import az.edudesk.service.CrmConversionService;
import az.edudesk.service.LeadService;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Interactive CRM Sales Pipeline combining:
 * 1) 5-column drag-and-drop Kanban board & lead capture,
 * 2) Call/meeting activity logging, due callback reminders, source analytics, and Lead -> Student conversion.
 */
public class CrmView extends VBox {

    private static final List<String> DEFAULT_SOURCES = List.of(
            "INSTAGRAM", "WHATSAPP", "TIKTOK", "WEBSITE", "REFERRAL", "WALK_IN", "CALL"
    );

    private final LeadService leadService;
    private final TabPane tabPane = new TabPane();
    private Tab activitiesTab;
    private CrmActivitiesAndAnalyticsPane activitiesPane;

    private final Label kpiTotalVal = new Label("0");
    private final Label kpiActiveVal = new Label("0");
    private final Label kpiEnrolledVal = new Label("0");
    private final Label kpiConversionVal = new Label("0.0%");

    private final ComboBox<String> sourceFilterBox = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final Label statusBanner = new Label();

    // Collapsible new lead form
    private final VBox formCard = new VBox(10);
    private final TextField formNameField = new TextField();
    private final TextField formPhoneField = new TextField();
    private final ComboBox<String> formSourceBox = new ComboBox<>();
    private final TextField formSubjectField = new TextField();
    private final DatePicker formFollowUpPicker = new DatePicker(LocalDate.now().plusDays(1));
    private final TextField formNotesField = new TextField();

    private final Map<LeadStage, VBox> columnBodies = new EnumMap<>(LeadStage.class);
    private final Map<LeadStage, Label> columnCounts = new EnumMap<>(LeadStage.class);

    public CrmView(
            LeadService leadService,
            CrmConversionService crmConversionService,
            AcademicService academicService
    ) {
        this.leadService = Objects.requireNonNull(leadService, "leadService must not be null");
        Objects.requireNonNull(crmConversionService, "crmConversionService must not be null");
        Objects.requireNonNull(academicService, "academicService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        HBox kpis = buildKpiRow();
        HBox toolbar = buildToolbar();
        buildCreateLeadForm();
        ScrollPane boardScroll = buildKanbanBoard();
        VBox.setVgrow(boardScroll, Priority.ALWAYS);

        VBox kanbanContent = new VBox(14, kpis, toolbar, statusBanner, formCard, boardScroll);
        kanbanContent.setStyle("-fx-padding: 12 0 0 0;");

        Tab kanbanTab = new Tab(I18n.t("crm.tab.kanban"), kanbanContent);
        kanbanTab.setClosable(false);

        activitiesPane = new CrmActivitiesAndAnalyticsPane(
                leadService, crmConversionService, academicService, this::reloadBoard
        );
        activitiesTab = new Tab(I18n.t("crm.tab.activities"), activitiesPane);
        activitiesTab.setClosable(false);

        tabPane.getTabs().setAll(kanbanTab, activitiesTab);
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == kanbanTab) {
                reloadBoard();
            } else if (newTab == activitiesTab) {
                activitiesPane.reloadAll(null);
            }
        });
        VBox.setVgrow(tabPane, Priority.ALWAYS);
        getChildren().add(tabPane);
        reloadBoard();
    }

    private HBox buildKpiRow() {
        VBox totalCard = kpiCard(I18n.t("crm.kpi.total"), kpiTotalVal, "#0F172A");
        VBox activeCard = kpiCard(I18n.t("crm.kpi.active"), kpiActiveVal, "#1D4ED8");
        VBox enrolledCard = kpiCard(I18n.t("crm.kpi.enrolled"), kpiEnrolledVal, "#047857");
        VBox convCard = kpiCard(I18n.t("crm.kpi.conversion"), kpiConversionVal, "#7C3AED");

        HBox row = new HBox(12, totalCard, activeCard, enrolledCard, convCard);
        for (VBox c : List.of(totalCard, activeCard, enrolledCard, convCard)) {
            HBox.setHgrow(c, Priority.ALWAYS);
        }
        return row;
    }

    private VBox kpiCard(String title, Label valueLabel, String accentHex) {
        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px; -fx-font-weight: bold;");
        valueLabel.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: " + accentHex + ";");
        VBox card = new VBox(6, titleLbl, valueLabel);
        card.getStyleClass().add("panel-card");
        return card;
    }

    private HBox buildToolbar() {
        sourceFilterBox.getItems().add(null);
        sourceFilterBox.getItems().addAll(DEFAULT_SOURCES);
        sourceFilterBox.setPromptText(I18n.t("crm.filter.allSources"));
        sourceFilterBox.setPrefWidth(170);
        sourceFilterBox.setOnAction(e -> reloadBoard());

        searchField.setPromptText(I18n.t("crm.searchPrompt"));
        searchField.setPrefWidth(240);
        searchField.textProperty().addListener((obs, o, n) -> reloadBoard());

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reloadBoard());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, sourceFilterBox, searchField, refreshBtn, spacer);
        bar.setAlignment(Pos.CENTER_LEFT);

        if (leadService.canManageLeads()) {
            Button addBtn = new Button(I18n.t("crm.addToggle"));
            addBtn.getStyleClass().add("primary-button");
            addBtn.setOnAction(e -> toggleForm());
            bar.getChildren().add(addBtn);
        }
        return bar;
    }

    private void buildCreateLeadForm() {
        formCard.getStyleClass().add("panel-card");
        formCard.setVisible(false);
        formCard.setManaged(false);

        Label title = new Label(I18n.t("crm.form.title"));
        title.getStyleClass().add("section-title");

        formNameField.setPromptText(I18n.t("crm.form.namePrompt"));
        formNameField.setPrefWidth(210);
        formPhoneField.setPromptText("+994501234567");
        formPhoneField.setPrefWidth(160);
        formSourceBox.getItems().setAll(DEFAULT_SOURCES);
        formSourceBox.setValue("INSTAGRAM");
        formSourceBox.setPrefWidth(150);
        formSubjectField.setPromptText(I18n.t("crm.form.subjectPrompt"));
        formSubjectField.setPrefWidth(210);
        formNotesField.setPromptText(I18n.t("crm.form.notesPrompt"));
        formNotesField.setPrefWidth(240);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.add(new Label(I18n.t("crm.form.name")), 0, 0);
        grid.add(formNameField, 0, 1);
        grid.add(new Label(I18n.t("crm.form.phone")), 1, 0);
        grid.add(formPhoneField, 1, 1);
        grid.add(new Label(I18n.t("crm.form.source")), 2, 0);
        grid.add(formSourceBox, 2, 1);

        grid.add(new Label(I18n.t("crm.form.subject")), 0, 2);
        grid.add(formSubjectField, 0, 3);
        grid.add(new Label(I18n.t("crm.form.followUp")), 1, 2);
        grid.add(formFollowUpPicker, 1, 3);
        grid.add(new Label(I18n.t("finance.form.notes")), 2, 2);
        grid.add(formNotesField, 2, 3);

        Button submitBtn = new Button(I18n.t("crm.form.submit"));
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.setOnAction(e -> handleCreateLead());

        Button cancelBtn = new Button(I18n.t("schedule.cancelBtn"));
        cancelBtn.setOnAction(e -> toggleForm());

        formCard.getChildren().setAll(title, grid, new HBox(10, submitBtn, cancelBtn));
    }

    private ScrollPane buildKanbanBoard() {
        HBox board = new HBox(12);
        board.setStyle("-fx-padding: 4;");
        for (LeadStage stage : LeadStage.values()) {
            VBox col = buildStageColumn(stage);
            HBox.setHgrow(col, Priority.ALWAYS);
            board.getChildren().add(col);
        }
        ScrollPane scroll = new ScrollPane(board);
        scroll.setFitToHeight(true);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        return scroll;
    }

    private VBox buildStageColumn(LeadStage stage) {
        Label stageTitle = new Label(I18n.t("crm.stage." + stage.name()));
        stageTitle.setStyle("-fx-font-weight: bold; -fx-font-size: 13px; -fx-text-fill: " + stageAccent(stage) + ";");

        Label countBadge = new Label("0");
        countBadge.getStyleClass().add("badge-pill");
        columnCounts.put(stage, countBadge);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, stageTitle, spacer, countBadge);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("-fx-padding: 0 0 6 0; -fx-border-color: transparent transparent #E2E8F0 transparent;");

        VBox body = new VBox(8);
        body.setMinHeight(380);
        columnBodies.put(stage, body);

        VBox column = new VBox(10, header, body);
        column.setMinWidth(210);
        column.setPrefWidth(240);
        column.setStyle("-fx-background-color: #F1F5F9; -fx-background-radius: 10; -fx-padding: 12; -fx-border-color: #E2E8F0; -fx-border-radius: 10;");

        // Enable drag-and-drop drop target on column
        column.setOnDragOver(event -> {
            if (leadService.canManageLeads() && event.getDragboard().hasString()) {
                event.acceptTransferModes(TransferMode.MOVE);
                column.setStyle("-fx-background-color: #EFF6FF; -fx-background-radius: 10; -fx-padding: 12; -fx-border-color: #3B82F6; -fx-border-width: 2; -fx-border-radius: 10;");
            }
            event.consume();
        });
        column.setOnDragExited(event -> {
            column.setStyle("-fx-background-color: #F1F5F9; -fx-background-radius: 10; -fx-padding: 12; -fx-border-color: #E2E8F0; -fx-border-radius: 10;");
            event.consume();
        });
        column.setOnDragDropped(event -> {
            Dragboard db = event.getDragboard();
            boolean success = false;
            if (db.hasString()) {
                try {
                    long leadId = Long.parseLong(db.getString());
                    handleMoveStage(leadId, stage);
                    success = true;
                } catch (NumberFormatException ignored) {
                    // ignore invalid payload
                }
            }
            event.setDropCompleted(success);
            event.consume();
        });

        return column;
    }

    public final void reloadBoard() {
        try {
            LeadService.PipelineStats stats = leadService.getPipelineStats();
            kpiTotalVal.setText(String.valueOf(stats.totalLeads()));
            kpiActiveVal.setText(String.valueOf(stats.activeLeads()));
            kpiEnrolledVal.setText(String.valueOf(stats.enrolledCount()));
            kpiConversionVal.setText(String.format("%.1f%%", stats.conversionRatePct()));

            Map<LeadStage, List<Lead>> columns = leadService.getKanbanColumns(
                    sourceFilterBox.getValue(), searchField.getText()
            );
            for (LeadStage stage : LeadStage.values()) {
                List<Lead> leads = columns.getOrDefault(stage, List.of());
                columnCounts.get(stage).setText(String.valueOf(leads.size()));
                VBox body = columnBodies.get(stage);
                body.getChildren().clear();
                for (Lead lead : leads) {
                    body.getChildren().add(buildLeadCard(lead));
                }
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private VBox buildLeadCard(Lead lead) {
        Label nameLbl = new Label(lead.fullName());
        nameLbl.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 13px;");
        nameLbl.setWrapText(true);

        Label phoneLbl = new Label(lead.phone());
        phoneLbl.setStyle("-fx-text-fill: #475569; -fx-font-size: 11px;");

        String meta = lead.source() + (lead.interestedSubject() != null ? " • " + lead.interestedSubject() : "");
        Label metaLbl = new Label(meta);
        metaLbl.setWrapText(true);
        metaLbl.setStyle("-fx-text-fill: #1D4ED8; -fx-font-size: 11px; -fx-font-weight: bold;");

        VBox card = new VBox(5, nameLbl, phoneLbl, metaLbl);
        if (lead.nextFollowUp() != null && !lead.nextFollowUp().isBlank()) {
            Label fuLbl = new Label("📅 " + lead.nextFollowUp());
            fuLbl.setStyle("-fx-text-fill: #B45309; -fx-font-size: 11px;");
            card.getChildren().add(fuLbl);
        }

        if (leadService.canManageLeads()) {
            HBox moveRow = new HBox(4);
            moveRow.setAlignment(Pos.CENTER_RIGHT);
            LeadStage[] stages = LeadStage.values();
            int idx = lead.stage().ordinal();
            if (idx > 0) {
                Button prevBtn = new Button("←");
                prevBtn.setStyle("-fx-padding: 2 7; -fx-font-size: 11px; -fx-cursor: hand;");
                prevBtn.setOnAction(e -> handleMoveStage(lead.id(), stages[idx - 1]));
                moveRow.getChildren().add(prevBtn);
            }
            if (idx < stages.length - 1) {
                Button nextBtn = new Button("→");
                nextBtn.setStyle("-fx-padding: 2 7; -fx-font-size: 11px; -fx-cursor: hand;");
                nextBtn.setOnAction(e -> handleMoveStage(lead.id(), stages[idx + 1]));
                moveRow.getChildren().add(nextBtn);
            }
            card.getChildren().add(moveRow);

            // Enable drag source
            card.setOnDragDetected(event -> {
                Dragboard db = card.startDragAndDrop(TransferMode.MOVE);
                ClipboardContent content = new ClipboardContent();
                content.putString(String.valueOf(lead.id()));
                db.setContent(content);
                event.consume();
            });
        }

        card.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                tabPane.getSelectionModel().select(activitiesTab);
                activitiesPane.reloadAll(lead.id());
            }
        });

        card.setStyle("-fx-background-color: white; -fx-background-radius: 8; -fx-padding: 10; -fx-border-color: #E2E8F0; -fx-border-radius: 8; -fx-cursor: hand;");
        return card;
    }

    private void handleCreateLead() {
        try {
            Lead created = leadService.createLead(
                    formNameField.getText(),
                    formPhoneField.getText(),
                    formSourceBox.getValue(),
                    formSubjectField.getText(),
                    formFollowUpPicker.getValue(),
                    formNotesField.getText()
            );
            formNameField.clear();
            formPhoneField.clear();
            formSubjectField.clear();
            formNotesField.clear();
            toggleForm();
            reloadBoard();
            showBanner(I18n.t("crm.created", created.fullName()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleMoveStage(long leadId, LeadStage targetStage) {
        try {
            if (leadService.moveToStage(leadId, targetStage)) {
                reloadBoard();
                showBanner(I18n.t("crm.moved", I18n.t("crm.stage." + targetStage.name())), false);
            }
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void toggleForm() {
        boolean show = !formCard.isVisible();
        formCard.setVisible(show);
        formCard.setManaged(show);
    }

    private String stageAccent(LeadStage stage) {
        return switch (stage) {
            case NEW -> "#2563EB";
            case CONTACTED -> "#0284C7";
            case TRIAL_SCHEDULED -> "#D97706";
            case ENROLLED -> "#059669";
            case LOST -> "#DC2626";
        };
    }

    private void showBanner(String message, boolean error) {
        String style = error
                ? "-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;"
                : "-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;";
        statusBanner.setStyle(style);
        statusBanner.setText(message);
        statusBanner.setVisible(true);
        statusBanner.setManaged(true);
    }
}
