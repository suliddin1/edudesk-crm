package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.ChatContact;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.MessageThreadItem;
import az.edudesk.model.TeacherWorkspaceSummary;
import az.edudesk.service.MessagingService;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Combined Teacher Personal Workspace & Parent-Teacher-Admin Direct Messaging view.
 */
public class TeacherAndMessagingView extends VBox {

    private final MessagingService messagingService;

    private final Label statusBanner = new Label();
    private final ListView<ChatContact> contactListView = new ListView<>();
    private final Label chatHeaderLbl = new Label();
    private final VBox messagesHost = new VBox(8);
    private final ScrollPane messagesScroll = new ScrollPane(messagesHost);
    private final TextField composerField = new TextField();
    private final Button sendBtn = new Button();
    private ChatContact selectedContact;

    // Teacher workspace tab
    private final VBox teacherWorkspaceHost = new VBox(14);

    public TeacherAndMessagingView(MessagingService messagingService) {
        this.messagingService = Objects.requireNonNull(messagingService, "messagingService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        Tab chatTab = new Tab(I18n.t("messages.tab.chat"), buildMessagingTab());
        chatTab.setClosable(false);

        TabPane tabPane = new TabPane(chatTab);
        if (messagingService.canViewTeacherWorkspace()) {
            Tab teacherTab = new Tab(I18n.t("messages.tab.teacherPortal"), buildTeacherPortalTab());
            teacherTab.setClosable(false);
            tabPane.getTabs().add(teacherTab);
            tabPane.getSelectionModel().selectedItemProperty().addListener((obs, o, n) -> {
                if (n == teacherTab) {
                    reloadTeacherWorkspace();
                } else {
                    reloadContacts(selectedContact != null ? selectedContact.userId() : null);
                }
            });
            reloadTeacherWorkspace();
        }

        VBox.setVgrow(tabPane, Priority.ALWAYS);
        getChildren().addAll(statusBanner, tabPane);
        reloadContacts(null);
    }

    private HBox buildMessagingTab() {
        Label contactsTitle = new Label(I18n.t("messages.contacts.title"));
        contactsTitle.getStyleClass().add("section-title");

        contactListView.setPrefWidth(290);
        contactListView.setMinWidth(260);
        contactListView.setPrefHeight(460);
        contactListView.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(ChatContact item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    return;
                }
                Label name = new Label(item.fullName());
                name.setStyle("-fx-font-weight: bold; -fx-text-fill: #0F172A; -fx-font-size: 13px;");
                Label role = new Label(item.role().name() + " • " + item.email());
                role.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");

                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                HBox row = new HBox(8, new VBox(2, name, role), sp);
                row.setAlignment(Pos.CENTER_LEFT);

                if (item.unreadCount() > 0) {
                    Label badge = new Label(String.valueOf(item.unreadCount()));
                    badge.setStyle("-fx-background-color: #2563EB; -fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 11px; -fx-padding: 2 7; -fx-background-radius: 10;");
                    row.getChildren().add(badge);
                }
                setGraphic(row);
            }
        });
        contactListView.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> openChat(sel));

        VBox leftCard = new VBox(10, contactsTitle, contactListView);
        leftCard.getStyleClass().add("panel-card");
        VBox.setVgrow(contactListView, Priority.ALWAYS);

        chatHeaderLbl.getStyleClass().add("section-title");
        chatHeaderLbl.setText(I18n.t("messages.selectContactHint"));

        messagesHost.setStyle("-fx-padding: 8;");
        messagesScroll.setFitToWidth(true);
        messagesScroll.setPrefHeight(380);
        messagesScroll.setStyle("-fx-background-color: #F8FAFC; -fx-background: #F8FAFC; -fx-border-color: #E2E8F0; -fx-border-radius: 8;");
        VBox.setVgrow(messagesScroll, Priority.ALWAYS);

        composerField.setPromptText(I18n.t("messages.composerPrompt"));
        composerField.setDisable(true);
        composerField.setOnAction(e -> handleSendMessage());
        HBox.setHgrow(composerField, Priority.ALWAYS);

        sendBtn.setText(I18n.t("messages.sendBtn"));
        sendBtn.getStyleClass().add("primary-button");
        sendBtn.setDisable(true);
        sendBtn.setOnAction(e -> handleSendMessage());

        HBox composerBar = new HBox(10, composerField, sendBtn);
        composerBar.setAlignment(Pos.CENTER_LEFT);

        VBox rightCard = new VBox(10, chatHeaderLbl, messagesScroll, composerBar);
        rightCard.getStyleClass().add("panel-card");
        HBox.setHgrow(rightCard, Priority.ALWAYS);

        HBox split = new HBox(14, leftCard, rightCard);
        split.setStyle("-fx-padding: 12 0 0 0;");
        return split;
    }

    private VBox buildTeacherPortalTab() {
        teacherWorkspaceHost.setStyle("-fx-padding: 12 0 0 0;");
        return teacherWorkspaceHost;
    }

    private void reloadContacts(Long selectUserId) {
        try {
            List<ChatContact> contacts = messagingService.listContacts();
            contactListView.setItems(FXCollections.observableArrayList(contacts));
            if (contacts.isEmpty()) {
                return;
            }
            ChatContact toSelect = contacts.get(0);
            if (selectUserId != null) {
                toSelect = contacts.stream()
                        .filter(c -> c.userId() == selectUserId)
                        .findFirst()
                        .orElse(contacts.get(0));
            }
            contactListView.getSelectionModel().select(toSelect);
            openChat(toSelect);
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage());
        }
    }

    private void openChat(ChatContact contact) {
        this.selectedContact = contact;
        messagesHost.getChildren().clear();
        if (contact == null) {
            chatHeaderLbl.setText(I18n.t("messages.selectContactHint"));
            composerField.setDisable(true);
            sendBtn.setDisable(true);
            return;
        }
        chatHeaderLbl.setText(contact.fullName() + " (" + contact.role().name() + ")");
        composerField.setDisable(false);
        sendBtn.setDisable(false);

        long myId = messagingService.getCurrentUser().id();
        try {
            List<MessageThreadItem> thread = messagingService.openConversation(contact.userId());
            if (thread.isEmpty()) {
                Label empty = new Label(I18n.t("messages.noMessagesYet"));
                empty.setStyle("-fx-text-fill: #64748B;");
                messagesHost.getChildren().add(empty);
            } else {
                for (MessageThreadItem msg : thread) {
                    messagesHost.getChildren().add(buildBubble(msg, msg.senderUserId() == myId));
                }
            }
            messagesScroll.setVvalue(1.0);
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage());
        }
    }

    private HBox buildBubble(MessageThreadItem msg, boolean mine) {
        Label body = new Label(msg.body());
        body.setWrapText(true);
        body.setMaxWidth(440);
        body.setStyle(mine ? "-fx-text-fill: white; -fx-font-size: 13px;" : "-fx-text-fill: #0F172A; -fx-font-size: 13px;");

        Label meta = new Label(msg.senderName() + " • " + (msg.sentAt() != null ? msg.sentAt() : ""));
        meta.setStyle(mine ? "-fx-text-fill: #DBEAFE; -fx-font-size: 10px;" : "-fx-text-fill: #64748B; -fx-font-size: 10px;");

        VBox bubble = new VBox(3, body, meta);
        bubble.setStyle(mine
                ? "-fx-background-color: #2563EB; -fx-background-radius: 12; -fx-padding: 8 12;"
                : "-fx-background-color: white; -fx-border-color: #E2E8F0; -fx-border-radius: 12; -fx-background-radius: 12; -fx-padding: 8 12;");

        HBox row = new HBox(bubble);
        row.setAlignment(mine ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        return row;
    }

    private void handleSendMessage() {
        if (selectedContact == null) {
            return;
        }
        String text = composerField.getText();
        if (text == null || text.isBlank()) {
            return;
        }
        try {
            messagingService.sendDirectMessage(selectedContact.userId(), text);
            composerField.clear();
            openChat(selectedContact);
            composerField.requestFocus();
        } catch (Exception ex) {
            showBanner(ex.getMessage());
        }
    }

    private void reloadTeacherWorkspace() {
        teacherWorkspaceHost.getChildren().clear();
        try {
            Optional<TeacherWorkspaceSummary> wsOpt = messagingService.getMyTeacherWorkspace();
            if (wsOpt.isEmpty()) {
                Label none = new Label(I18n.t("teacherPortal.noProfile"));
                none.setStyle("-fx-text-fill: #64748B;");
                teacherWorkspaceHost.getChildren().add(none);
                return;
            }
            TeacherWorkspaceSummary ws = wsOpt.get();

            HBox kpis = new HBox(12,
                    kpiCard(I18n.t("teacherPortal.kpi.groups"), String.valueOf(ws.assignedGroups().size()), "#1D4ED8"),
                    kpiCard(I18n.t("teacherPortal.kpi.students"), String.valueOf(ws.totalActiveStudents()), "#047857"),
                    kpiCard(I18n.t("teacherPortal.kpi.lessons"), String.valueOf(ws.weeklySchedule().size()), "#7C3AED"),
                    kpiCard(I18n.t("teacherPortal.kpi.unread"), String.valueOf(ws.unreadMessages()), "#B45309")
            );
            kpis.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));

            Label groupsTitle = new Label(I18n.t("teacherPortal.myGroups") + " — " + ws.teacher().fullName());
            groupsTitle.getStyleClass().add("section-title");
            VBox groupsBox = new VBox(8, groupsTitle);
            groupsBox.getStyleClass().add("panel-card");
            for (GroupSummary g : ws.assignedGroups()) {
                Label row = new Label(g.group().name() + " • " + g.subjectName()
                        + " (" + g.enrolledCount() + "/" + g.group().maxCapacity() + ")");
                row.getStyleClass().add("list-item-row");
                row.setMaxWidth(Double.MAX_VALUE);
                groupsBox.getChildren().add(row);
            }

            Label schedTitle = new Label(I18n.t("teacherPortal.mySchedule"));
            schedTitle.getStyleClass().add("section-title");
            HBox weekRow = new HBox(8);
            for (DayOfWeek dow : DayOfWeek.values()) {
                VBox col = new VBox(6);
                col.setStyle("-fx-background-color: #F8FAFC; -fx-border-color: #E2E8F0; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 8;");
                col.setMinHeight(170);
                HBox.setHgrow(col, Priority.ALWAYS);

                Label dh = new Label(I18n.t("schedule.day." + dow.getValue()));
                dh.setStyle("-fx-font-weight: bold; -fx-font-size: 11px;");
                col.getChildren().add(dh);

                List<ChildLessonSlot> daySlots = ws.weeklySchedule().stream()
                        .filter(s -> s.dayOfWeek() == dow.getValue()).toList();
                if (daySlots.isEmpty()) {
                    Label empty = new Label("—");
                    empty.setStyle("-fx-text-fill: #94A3B8;");
                    col.getChildren().add(empty);
                } else {
                    for (ChildLessonSlot slot : daySlots) {
                        Label slotLbl = new Label(slot.startTime() + "–" + slot.endTime()
                                + "\n" + slot.groupName() + "\n" + slot.roomName());
                        slotLbl.setWrapText(true);
                        slotLbl.setStyle("-fx-background-color: white; -fx-border-color: #CBD5E1; -fx-border-radius: 6; -fx-padding: 6; -fx-font-size: 11px;");
                        col.getChildren().add(slotLbl);
                    }
                }
                weekRow.getChildren().add(col);
            }
            VBox schedCard = new VBox(10, schedTitle, weekRow);
            schedCard.getStyleClass().add("panel-card");

            teacherWorkspaceHost.getChildren().addAll(kpis, groupsBox, schedCard);
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage());
        }
    }

    private VBox kpiCard(String title, String val, String accentHex) {
        Label t = new Label(title);
        t.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px; -fx-font-weight: bold;");
        Label v = new Label(val);
        v.setStyle("-fx-font-size: 20px; -fx-font-weight: bold; -fx-text-fill: " + accentHex + ";");
        VBox card = new VBox(5, t, v);
        card.getStyleClass().add("panel-card");
        return card;
    }

    private void showBanner(String message) {
        statusBanner.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;");
        statusBanner.setText(message);
        statusBanner.setVisible(true);
        statusBanner.setManaged(true);
    }
}
