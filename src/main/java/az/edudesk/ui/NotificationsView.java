package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.NotificationStats;
import az.edudesk.model.NotificationTemplate;
import az.edudesk.service.AcademicService;
import az.edudesk.service.NotificationCenterService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * JavaFX SMS & WhatsApp Notification Center combining preset templates, live placeholder preview,
 * bulk study-group broadcasting, single-message dispatch, queue processing, and delivery journal.
 */
public class NotificationsView extends VBox {

    private final NotificationCenterService notificationService;
    private final AcademicService academicService;

    private final Label kpiTotalVal = new Label("0");
    private final Label kpiQueuedVal = new Label("0");
    private final Label kpiSentVal = new Label("0");
    private final Label kpiFailedVal = new Label("0");
    private final Label statusBanner = new Label();

    // Composer
    private final ComboBox<NotificationTemplate> templateBox = new ComboBox<>();
    private final ComboBox<NotificationChannel> channelBox = new ComboBox<>();
    private final ComboBox<GroupSummary> targetGroupBox = new ComboBox<>();
    private final TextField singlePhoneField = new TextField();
    private final TextField singleNameField = new TextField();
    private final TextArea messageBodyArea = new TextArea();
    private final Label previewLabel = new Label();
    private final CheckBox dispatchNowCheck = new CheckBox();

    // Delivery journal filters & table
    private final ComboBox<NotificationChannel> filterChannelBox = new ComboBox<>();
    private final ComboBox<String> filterStatusBox = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final TableView<NotificationEntry> journalTable = new TableView<>();

    public NotificationsView(
            NotificationCenterService notificationService,
            AcademicService academicService
    ) {
        this.notificationService = Objects.requireNonNull(notificationService, "notificationService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        HBox kpis = buildKpis();
        getChildren().addAll(kpis, statusBanner);

        if (notificationService.canSendNotifications()) {
            getChildren().add(buildComposerCard());
        }

        VBox journalCard = buildJournalCard();
        VBox.setVgrow(journalCard, Priority.ALWAYS);
        getChildren().add(journalCard);

        loadReferenceData();
        reloadJournal();
    }

    private HBox buildKpis() {
        VBox totalCard = kpiCard(I18n.t("notifications.kpi.total"), kpiTotalVal, "#0F172A");
        VBox queuedCard = kpiCard(I18n.t("notifications.kpi.queued"), kpiQueuedVal, "#B45309");
        VBox sentCard = kpiCard(I18n.t("notifications.kpi.sent"), kpiSentVal, "#047857");
        VBox failedCard = kpiCard(I18n.t("notifications.kpi.failed"), kpiFailedVal, "#DC2626");

        HBox row = new HBox(12, totalCard, queuedCard, sentCard, failedCard);
        for (VBox c : List.of(totalCard, queuedCard, sentCard, failedCard)) {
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

    private VBox buildComposerCard() {
        Label title = new Label(I18n.t("notifications.composer.title"));
        title.getStyleClass().add("section-title");

        templateBox.getItems().setAll(notificationService.getTemplates());
        templateBox.setPrefWidth(240);
        templateBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(NotificationTemplate t) {
                if (t == null) {
                    return "";
                }
                return I18n.getLanguage() == I18n.Language.EN ? t.titleEn() : t.titleAz();
            }

            @Override
            public NotificationTemplate fromString(String s) {
                return null;
            }
        });
        templateBox.setOnAction(e -> {
            NotificationTemplate selected = templateBox.getValue();
            if (selected != null) {
                channelBox.setValue(selected.defaultChannel());
                messageBodyArea.setText(selected.bodyTemplate());
                updatePreview();
            }
        });

        channelBox.getItems().setAll(NotificationChannel.values());
        channelBox.setValue(NotificationChannel.WHATSAPP);
        channelBox.setPrefWidth(135);

        targetGroupBox.setPrefWidth(230);
        targetGroupBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                return g == null ? "" : g.group().name() + " (" + g.subjectName() + ")";
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        });

        singlePhoneField.setPromptText("+994505003344");
        singlePhoneField.setPrefWidth(155);
        singleNameField.setPromptText(I18n.t("notifications.composer.recipientName"));
        singleNameField.setPrefWidth(170);

        HBox topControls = new HBox(10, templateBox, channelBox, targetGroupBox, singlePhoneField, singleNameField);
        topControls.setAlignment(Pos.CENTER_LEFT);

        messageBodyArea.setPrefRowCount(3);
        messageBodyArea.setWrapText(true);
        messageBodyArea.setPromptText(I18n.t("notifications.composer.bodyPrompt"));
        messageBodyArea.textProperty().addListener((obs, o, n) -> updatePreview());

        previewLabel.setWrapText(true);
        previewLabel.setStyle("-fx-background-color: #F8FAFC; -fx-border-color: #E2E8F0; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 8 12; -fx-text-fill: #334155; -fx-font-size: 12px;");

        dispatchNowCheck.setText(I18n.t("notifications.composer.dispatchNow"));
        dispatchNowCheck.setSelected(true);

        Button broadcastGroupBtn = new Button(I18n.t("notifications.composer.broadcastGroup"));
        broadcastGroupBtn.getStyleClass().add("primary-button");
        broadcastGroupBtn.setOnAction(e -> handleGroupBroadcast());

        Button sendSingleBtn = new Button(I18n.t("notifications.composer.sendSingle"));
        sendSingleBtn.setOnAction(e -> handleSingleSend());

        Button dispatchQueueBtn = new Button(I18n.t("notifications.composer.dispatchQueue"));
        dispatchQueueBtn.setStyle("-fx-background-color: #059669; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 8 14; -fx-background-radius: 8; -fx-cursor: hand;");
        dispatchQueueBtn.setOnAction(e -> handleDispatchQueue());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox actions = new HBox(10, dispatchNowCheck, spacer, sendSingleBtn, broadcastGroupBtn, dispatchQueueBtn);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(10, title, topControls, messageBodyArea, previewLabel, actions);
        card.getStyleClass().add("panel-card");

        if (!templateBox.getItems().isEmpty()) {
            templateBox.setValue(templateBox.getItems().get(0));
            messageBodyArea.setText(templateBox.getItems().get(0).bodyTemplate());
            updatePreview();
        }
        return card;
    }

    @SuppressWarnings("unchecked")
    private VBox buildJournalCard() {
        Label title = new Label(I18n.t("notifications.journal.title"));
        title.getStyleClass().add("section-title");

        filterChannelBox.getItems().add(null);
        filterChannelBox.getItems().addAll(NotificationChannel.values());
        filterChannelBox.setValue(null);
        filterChannelBox.setPrefWidth(145);
        filterChannelBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(NotificationChannel c) {
                return c == null ? I18n.t("notifications.filter.allChannels") : c.name();
            }

            @Override
            public NotificationChannel fromString(String s) {
                return null;
            }
        });
        filterChannelBox.setOnAction(e -> reloadJournal());

        filterStatusBox.getItems().addAll(null, "QUEUED", "SENT", "FAILED");
        filterStatusBox.setValue(null);
        filterStatusBox.setPrefWidth(135);
        filterStatusBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(String s) {
                return s == null ? I18n.t("attendance.reports.allStatuses") : s;
            }

            @Override
            public String fromString(String s) {
                return null;
            }
        });
        filterStatusBox.setOnAction(e -> reloadJournal());

        searchField.setPromptText(I18n.t("notifications.searchPrompt"));
        searchField.setPrefWidth(220);
        searchField.textProperty().addListener((obs, o, n) -> reloadJournal());

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reloadJournal());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(10, title, spacer, filterChannelBox, filterStatusBox, searchField, refreshBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        journalTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        journalTable.setPrefHeight(300);

        TableColumn<NotificationEntry, String> channelCol = new TableColumn<>(I18n.t("notifications.col.channel"));
        channelCol.setMaxWidth(100);
        channelCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().channel().name()));

        TableColumn<NotificationEntry, String> recipientCol = new TableColumn<>(I18n.t("notifications.col.recipient"));
        recipientCol.setCellValueFactory(c -> new SimpleStringProperty(
                (c.getValue().recipientName() != null ? c.getValue().recipientName() + " • " : "") + c.getValue().recipientPhone()
        ));

        TableColumn<NotificationEntry, String> templateCol = new TableColumn<>(I18n.t("notifications.col.template"));
        templateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().templateCode()));

        TableColumn<NotificationEntry, String> bodyCol = new TableColumn<>(I18n.t("notifications.col.message"));
        bodyCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().messageBody()));

        TableColumn<NotificationEntry, String> statusCol = new TableColumn<>(I18n.t("finance.debt.col.status"));
        statusCol.setMaxWidth(95);
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().status()));

        TableColumn<NotificationEntry, Void> actionCol = new TableColumn<>(I18n.t("finance.debt.col.actions"));
        actionCol.setMaxWidth(100);
        actionCol.setCellFactory(col -> new TableCell<>() {
            private final Button retryBtn = new Button(I18n.t("notifications.sendNow"));

            {
                retryBtn.setStyle("-fx-background-color: #EEF2FF; -fx-text-fill: #3730A3; -fx-border-color: #C7D2FE; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 3 8; -fx-cursor: hand; -fx-font-size: 11px; -fx-font-weight: bold;");
                retryBtn.setOnAction(e -> handleRetrySingle(getTableView().getItems().get(getIndex())));
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getIndex() >= getTableView().getItems().size()) {
                    setGraphic(null);
                    return;
                }
                NotificationEntry row = getTableView().getItems().get(getIndex());
                boolean actionable = !"SENT".equalsIgnoreCase(row.status()) && notificationService.canSendNotifications();
                setGraphic(actionable ? retryBtn : null);
            }
        });

        journalTable.getColumns().setAll(channelCol, recipientCol, templateCol, bodyCol, statusCol, actionCol);

        VBox card = new VBox(10, header, journalTable);
        card.getStyleClass().add("panel-card");
        VBox.setVgrow(journalTable, Priority.ALWAYS);
        return card;
    }

    private void loadReferenceData() {
        try {
            List<GroupSummary> groups = academicService.listGroupSummaries(null, true);
            targetGroupBox.setItems(FXCollections.observableArrayList(groups));
            if (!groups.isEmpty()) {
                targetGroupBox.setValue(groups.get(0));
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    public final void reloadJournal() {
        try {
            NotificationStats stats = notificationService.getStats();
            kpiTotalVal.setText(String.valueOf(stats.totalCount()));
            kpiQueuedVal.setText(String.valueOf(stats.queuedCount()));
            kpiSentVal.setText(String.valueOf(stats.sentCount()));
            kpiFailedVal.setText(String.valueOf(stats.failedCount()));

            List<NotificationEntry> entries = notificationService.listNotifications(
                    filterChannelBox.getValue(), filterStatusBox.getValue(), searchField.getText(), 200
            );
            journalTable.setItems(FXCollections.observableArrayList(entries));
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void updatePreview() {
        String body = messageBodyArea.getText();
        if (body == null || body.isBlank()) {
            previewLabel.setText("");
            return;
        }
        NotificationTemplate previewTpl = new NotificationTemplate(
                "PREVIEW", "Preview", "Preview", NotificationChannel.WHATSAPP, body
        );
        String rendered = previewTpl.render(Map.of(
                "parentName", "Rəşad Həsənov",
                "studentName", "Murad Həsənov",
                "groupName", targetGroupBox.getValue() != null ? targetGroupBox.getValue().group().name() : "JAVA-2026-A",
                "date", LocalDate.now().toString(),
                "amount", BrandConfig.get().formatMoney(250.0),
                "brandName", BrandConfig.get().getAppName()
        ));
        previewLabel.setText(I18n.t("notifications.composer.preview", rendered));
    }

    private void handleGroupBroadcast() {
        GroupSummary group = targetGroupBox.getValue();
        if (group == null) {
            showBanner(I18n.t("exams.error.selectGroup"), true);
            return;
        }
        String tplCode = templateBox.getValue() != null ? templateBox.getValue().code() : "GENERAL_ANNOUNCEMENT";
        try {
            NotificationCenterService.BroadcastResult res = notificationService.broadcastToGroup(
                    group.group().id(), channelBox.getValue(), tplCode, messageBodyArea.getText(), dispatchNowCheck.isSelected()
            );
            reloadJournal();
            showBanner(I18n.t("notifications.broadcastDone", res.queuedCount(), res.sentCount(), res.failedCount()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleSingleSend() {
        String tplCode = templateBox.getValue() != null ? templateBox.getValue().code() : "GENERAL_ANNOUNCEMENT";
        try {
            NotificationEntry res = notificationService.sendSingle(
                    singlePhoneField.getText(),
                    singleNameField.getText(),
                    channelBox.getValue(),
                    tplCode,
                    messageBodyArea.getText(),
                    dispatchNowCheck.isSelected()
            );
            singlePhoneField.clear();
            singleNameField.clear();
            reloadJournal();
            showBanner(I18n.t("notifications.singleDone", res.recipientPhone(), res.status()), "FAILED".equals(res.status()));
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleDispatchQueue() {
        try {
            NotificationCenterService.DispatchSummary sum = notificationService.dispatchAllQueued();
            reloadJournal();
            showBanner(I18n.t("notifications.dispatchDone", sum.processed(), sum.sent(), sum.failed()), sum.failed() > 0 && sum.sent() == 0);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleRetrySingle(NotificationEntry entry) {
        try {
            boolean delivered = notificationService.retryOrDispatchSingle(entry.id());
            reloadJournal();
            showBanner(I18n.t("notifications.singleDone", entry.recipientPhone(), delivered ? "SENT" : "FAILED"), !delivered);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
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
