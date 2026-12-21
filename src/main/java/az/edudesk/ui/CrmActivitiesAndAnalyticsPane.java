package az.edudesk.ui;

import az.edudesk.config.I18n;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadActivity;
import az.edudesk.model.LeadActivityType;
import az.edudesk.model.LeadSourceStat;
import az.edudesk.model.LeadStage;
import az.edudesk.service.AcademicService;
import az.edudesk.service.CrmConversionService;
import az.edudesk.service.LeadService;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * CRM Sales II tab combining due callback reminders, channel conversion analytics,
 * call/meeting activity timeline logging, and 1-click Lead -> Student conversion.
 */
public class CrmActivitiesAndAnalyticsPane extends VBox {

    private final LeadService leadService;
    private final CrmConversionService conversionService;
    private final AcademicService academicService;
    private final Runnable onDataChanged;

    private final Label statusBanner = new Label();
    private final TableView<Lead> dueCallbacksTable = new TableView<>();
    private final TableView<LeadSourceStat> sourceStatsTable = new TableView<>();
    private final BarChart<String, Number> sourceChart;

    // Selected Lead Detail, Activity Logger & Lead -> Student Conversion
    private final ComboBox<Lead> leadPickerBox = new ComboBox<>();
    private final Label selectedLeadMeta = new Label();
    private final ComboBox<LeadActivityType> activityTypeBox = new ComboBox<>();
    private final TextField activitySummaryField = new TextField();
    private final DatePicker nextFollowUpPicker = new DatePicker();
    private final VBox timelineBox = new VBox(6);

    private final TextField convertParentName = new TextField();
    private final TextField convertParentPhone = new TextField();
    private final TextField convertDiscountPct = new TextField("0");
    private final ComboBox<GroupSummary> convertGroupBox = new ComboBox<>();
    private final Button convertBtn = new Button();

    public CrmActivitiesAndAnalyticsPane(
            LeadService leadService,
            CrmConversionService conversionService,
            AcademicService academicService,
            Runnable onDataChanged
    ) {
        this.leadService = Objects.requireNonNull(leadService, "leadService must not be null");
        this.conversionService = Objects.requireNonNull(conversionService, "conversionService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");
        this.onDataChanged = Objects.requireNonNull(onDataChanged, "onDataChanged must not be null");

        setSpacing(14);
        setStyle("-fx-padding: 12 0 0 0;");
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        sourceChart = createSourceChart();

        VBox callbacksCard = buildCallbacksCard();
        HBox bottomSplit = new HBox(14, buildSourceAnalyticsCard(), buildLeadActionCard());
        VBox.setVgrow(bottomSplit, Priority.ALWAYS);

        getChildren().addAll(statusBanner, callbacksCard, bottomSplit);
        reloadAll(null);
    }

    @SuppressWarnings("unchecked")
    private VBox buildCallbacksCard() {
        Label title = new Label(I18n.t("crm.callbacks.title"));
        title.getStyleClass().add("section-title");
        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reloadAll(getSelectedLeadId()));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox header = new HBox(10, title, spacer, refreshBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        dueCallbacksTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        dueCallbacksTable.setPrefHeight(165);

        TableColumn<Lead, String> nameCol = new TableColumn<>(I18n.t("crm.form.name"));
        nameCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().fullName()));

        TableColumn<Lead, String> phoneCol = new TableColumn<>(I18n.t("crm.form.phone"));
        phoneCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().phone()));

        TableColumn<Lead, String> subjectCol = new TableColumn<>(I18n.t("crm.form.subject"));
        subjectCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().interestedSubject() != null ? c.getValue().interestedSubject() : "—"));

        TableColumn<Lead, String> stageCol = new TableColumn<>(I18n.t("finance.debt.col.status"));
        stageCol.setCellValueFactory(c -> new SimpleStringProperty(I18n.t("crm.stage." + c.getValue().stage().name())));

        TableColumn<Lead, String> dateCol = new TableColumn<>(I18n.t("crm.form.followUp"));
        dateCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().nextFollowUp()));

        dueCallbacksTable.getColumns().setAll(nameCol, phoneCol, subjectCol, stageCol, dateCol);
        dueCallbacksTable.getSelectionModel().selectedItemProperty().addListener((obs, o, sel) -> {
            if (sel != null) {
                selectLead(sel.id());
            }
        });

        VBox card = new VBox(8, header, dueCallbacksTable);
        card.getStyleClass().add("panel-card");
        return card;
    }

    @SuppressWarnings("unchecked")
    private VBox buildSourceAnalyticsCard() {
        Label title = new Label(I18n.t("crm.analytics.sourceTitle"));
        title.getStyleClass().add("section-title");

        sourceStatsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        sourceStatsTable.setPrefHeight(150);

        TableColumn<LeadSourceStat, String> srcCol = new TableColumn<>(I18n.t("crm.form.source"));
        srcCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().source()));

        TableColumn<LeadSourceStat, String> totalCol = new TableColumn<>(I18n.t("crm.kpi.total"));
        totalCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().totalLeads())));

        TableColumn<LeadSourceStat, String> enrolledCol = new TableColumn<>(I18n.t("crm.kpi.enrolled"));
        enrolledCol.setCellValueFactory(c -> new SimpleStringProperty(String.valueOf(c.getValue().enrolledCount())));

        TableColumn<LeadSourceStat, String> convCol = new TableColumn<>(I18n.t("crm.kpi.conversion"));
        convCol.setCellValueFactory(c -> new SimpleStringProperty(String.format(Locale.US, "%.1f%%", c.getValue().conversionRatePct())));

        sourceStatsTable.getColumns().setAll(srcCol, totalCol, enrolledCol, convCol);

        VBox card = new VBox(10, title, sourceChart, sourceStatsTable);
        card.getStyleClass().add("panel-card");
        HBox.setHgrow(card, Priority.ALWAYS);
        return card;
    }

    private VBox buildLeadActionCard() {
        Label title = new Label(I18n.t("crm.activity.panelTitle"));
        title.getStyleClass().add("section-title");

        leadPickerBox.setMaxWidth(Double.MAX_VALUE);
        leadPickerBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Lead l) {
                return l == null ? "" : l.fullName() + " (" + l.phone() + " • " + I18n.t("crm.stage." + l.stage().name()) + ")";
            }

            @Override
            public Lead fromString(String s) {
                return null;
            }
        });
        leadPickerBox.setOnAction(e -> refreshSelectedLead());

        selectedLeadMeta.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px;");
        selectedLeadMeta.setWrapText(true);

        // Activity log form
        activityTypeBox.getItems().setAll(LeadActivityType.values());
        activityTypeBox.setValue(LeadActivityType.CALL);
        activityTypeBox.setPrefWidth(120);

        activitySummaryField.setPromptText(I18n.t("crm.activity.summaryPrompt"));
        HBox.setHgrow(activitySummaryField, Priority.ALWAYS);

        nextFollowUpPicker.setPromptText(I18n.t("crm.form.followUp"));
        nextFollowUpPicker.setPrefWidth(140);

        Button logBtn = new Button(I18n.t("crm.activity.logBtn"));
        logBtn.getStyleClass().add("primary-button");
        logBtn.setDisable(!conversionService.canManageCrm());
        logBtn.setOnAction(e -> handleLogActivity());

        HBox logRow = new HBox(8, activityTypeBox, activitySummaryField);
        HBox logRow2 = new HBox(8, nextFollowUpPicker, logBtn);
        logRow2.setAlignment(Pos.CENTER_LEFT);

        // Lead -> Student conversion section
        Label convTitle = new Label(I18n.t("crm.convert.title"));
        convTitle.setStyle("-fx-font-weight: bold; -fx-text-fill: #065F46; -fx-font-size: 13px;");

        convertParentName.setPromptText(I18n.t("crm.convert.parentName"));
        convertParentPhone.setPromptText(I18n.t("crm.convert.parentPhone"));
        convertDiscountPct.setPromptText("0");
        convertDiscountPct.setPrefWidth(70);

        convertGroupBox.setMaxWidth(Double.MAX_VALUE);
        convertGroupBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                return g == null ? I18n.t("crm.convert.noGroup") : g.group().name() + " (" + g.subjectName() + ")";
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        });

        convertBtn.setText(I18n.t("crm.convert.submitBtn"));
        convertBtn.setStyle("-fx-background-color: #059669; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 9 14; -fx-background-radius: 8; -fx-cursor: hand;");
        convertBtn.setDisable(!conversionService.canManageCrm());
        convertBtn.setOnAction(e -> handleConvertLead());

        HBox parentRow = new HBox(8, convertParentName, convertParentPhone);
        HBox.setHgrow(convertParentName, Priority.ALWAYS);
        HBox.setHgrow(convertParentPhone, Priority.ALWAYS);

        HBox enrollRow = new HBox(8, convertGroupBox, new Label("%"), convertDiscountPct, convertBtn);
        HBox.setHgrow(convertGroupBox, Priority.ALWAYS);
        enrollRow.setAlignment(Pos.CENTER_LEFT);

        VBox convertBox = new VBox(8, convTitle, parentRow, enrollRow);
        convertBox.setStyle("-fx-background-color: #ECFDF5; -fx-border-color: #A7F3D0; -fx-border-radius: 8; -fx-background-radius: 8; -fx-padding: 10;");

        Label histHeading = new Label(I18n.t("crm.activity.historyTitle"));
        histHeading.setStyle("-fx-font-weight: bold; -fx-text-fill: #334155; -fx-font-size: 12px;");

        VBox card = new VBox(10, title, leadPickerBox, selectedLeadMeta, logRow, logRow2, convertBox, histHeading, timelineBox);
        card.getStyleClass().add("panel-card");
        card.setPrefWidth(460);
        card.setMinWidth(400);
        return card;
    }

    private BarChart<String, Number> createSourceChart() {
        CategoryAxis x = new CategoryAxis();
        NumberAxis y = new NumberAxis();
        BarChart<String, Number> chart = new BarChart<>(x, y);
        chart.setAnimated(false);
        chart.setPrefHeight(220);
        return chart;
    }

    public final void reloadAll(Long selectLeadId) {
        try {
            List<Lead> due = conversionService.getDueFollowUps();
            dueCallbacksTable.setItems(FXCollections.observableArrayList(due));

            List<LeadSourceStat> sourceStats = conversionService.getSourceAnalytics();
            sourceStatsTable.setItems(FXCollections.observableArrayList(sourceStats));
            updateSourceChart(sourceStats);

            List<GroupSummary> groups = academicService.listGroupSummaries(null, true);
            convertGroupBox.getItems().clear();
            convertGroupBox.getItems().add(null);
            convertGroupBox.getItems().addAll(groups);
            convertGroupBox.setValue(groups.isEmpty() ? null : groups.get(0));

            List<Lead> allLeads = leadService.listLeads(null, null, null);
            leadPickerBox.setItems(FXCollections.observableArrayList(allLeads));
            if (selectLeadId != null) {
                selectLead(selectLeadId);
            } else if (!allLeads.isEmpty() && leadPickerBox.getValue() == null) {
                leadPickerBox.setValue(allLeads.get(0));
                refreshSelectedLead();
            } else {
                refreshSelectedLead();
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    public void selectLead(long leadId) {
        leadPickerBox.getItems().stream()
                .filter(l -> l.id() == leadId)
                .findFirst()
                .ifPresent(l -> {
                    leadPickerBox.setValue(l);
                    refreshSelectedLead();
                });
    }

    private void refreshSelectedLead() {
        timelineBox.getChildren().clear();
        Lead lead = leadPickerBox.getValue();
        if (lead == null) {
            selectedLeadMeta.setText("");
            convertBtn.setDisable(true);
            return;
        }
        selectedLeadMeta.setText(lead.source()
                + (lead.interestedSubject() != null ? " • " + lead.interestedSubject() : "")
                + (lead.nextFollowUp() != null ? " • 📅 " + lead.nextFollowUp() : ""));
        convertParentPhone.setText(lead.phone());
        convertBtn.setDisable(!conversionService.canManageCrm() || lead.stage() == LeadStage.ENROLLED);

        try {
            List<LeadActivity> activities = conversionService.listActivities(lead.id());
            if (activities.isEmpty()) {
                Label none = new Label(I18n.t("crm.activity.none"));
                none.setStyle("-fx-text-fill: #64748B; -fx-font-size: 12px;");
                timelineBox.getChildren().add(none);
            } else {
                for (LeadActivity act : activities) {
                    Label line = new Label("[" + act.type().name() + "] " + act.summary());
                    line.setWrapText(true);
                    line.setStyle("-fx-font-weight: bold; -fx-font-size: 12px; -fx-text-fill: #0F172A;");
                    Label sub = new Label((act.createdByName() != null ? act.createdByName() + " • " : "")
                            + (act.createdAt() != null ? act.createdAt() : ""));
                    sub.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");
                    VBox item = new VBox(2, line, sub);
                    item.getStyleClass().add("list-item-row");
                    timelineBox.getChildren().add(item);
                }
            }
        } catch (SQLException e) {
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void handleLogActivity() {
        Lead lead = leadPickerBox.getValue();
        if (lead == null) {
            return;
        }
        try {
            conversionService.logActivity(
                    lead.id(), activityTypeBox.getValue(), activitySummaryField.getText(), nextFollowUpPicker.getValue()
            );
            activitySummaryField.clear();
            nextFollowUpPicker.setValue(null);
            reloadAll(lead.id());
            onDataChanged.run();
            showBanner(I18n.t("crm.activity.logged", lead.fullName()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void handleConvertLead() {
        Lead lead = leadPickerBox.getValue();
        if (lead == null) {
            return;
        }
        double discount;
        try {
            discount = Double.parseDouble(convertDiscountPct.getText().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            showBanner(I18n.t("finance.error.invalidAmount"), true);
            return;
        }
        GroupSummary chosenGroup = convertGroupBox.getValue();
        Long groupId = chosenGroup != null ? chosenGroup.group().id() : null;
        try {
            CrmConversionService.ConversionResult res = conversionService.convertLeadToStudent(
                    lead.id(), convertParentName.getText(), convertParentPhone.getText(), discount, groupId
            );
            convertParentName.clear();
            reloadAll(lead.id());
            onDataChanged.run();
            showBanner(I18n.t("crm.convert.success", res.createdStudent().fullName(), res.createdStudent().qrToken()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    @SuppressWarnings("unchecked")
    private void updateSourceChart(List<LeadSourceStat> stats) {
        sourceChart.getData().clear();
        if (stats.isEmpty()) {
            return;
        }
        XYChart.Series<String, Number> totalSeries = new XYChart.Series<>();
        totalSeries.setName(I18n.t("crm.kpi.total"));
        XYChart.Series<String, Number> enrolledSeries = new XYChart.Series<>();
        enrolledSeries.setName(I18n.t("crm.kpi.enrolled"));

        for (LeadSourceStat s : stats) {
            totalSeries.getData().add(new XYChart.Data<>(s.source(), s.totalLeads()));
            enrolledSeries.getData().add(new XYChart.Data<>(s.source(), s.enrolledCount()));
        }
        sourceChart.getData().addAll(totalSeries, enrolledSeries);
    }

    private Long getSelectedLeadId() {
        Lead l = leadPickerBox.getValue();
        return l != null ? l.id() : null;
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
