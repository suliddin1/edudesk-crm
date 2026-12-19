package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.DebtOverview;
import az.edudesk.model.DebtStatus;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.MonthlyRevenueSummary;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.Student;
import az.edudesk.model.StudentDebtRecord;
import az.edudesk.model.StudentStatus;
import az.edudesk.model.TuitionQuote;
import az.edudesk.service.AcademicService;
import az.edudesk.service.DebtService;
import az.edudesk.service.PaymentService;
import az.edudesk.service.PayrollAndExpenseService;
import az.edudesk.service.StudentService;
import az.edudesk.util.ReceiptFormatter;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.sql.SQLException;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Finance workspace combining:
 * 1) Tuition payments ledger, monthly revenue KPIs, discounted auto-quote form, and printable/HTML receipts,
 * 2) Automated monthly debt tracking, overdue detection, 1-click single/bulk WhatsApp/SMS reminders, and quick pay,
 * 3) Teacher payroll calculator & payout ledger,
 * 4) Operating expenses & monthly Kassa (Cashflow) report with CSV export.
 */
public class FinanceView extends VBox {

    private final PaymentService paymentService;
    private final DebtService debtService;
    private final PayrollAndExpenseService payrollAndExpenseService;
    private final StudentService studentService;
    private final AcademicService academicService;

    private final TabPane tabPane = new TabPane();
    private Tab paymentsTab;
    private Tab debtsTab;
    private Tab payrollTab;
    private Tab cashflowTab;
    private PayrollPane payrollPane;
    private CashflowAndExpensesPane cashflowPane;

    // Tab 1: Payments KPI values
    private final Label kpiTotalVal = new Label("0.00 AZN");
    private final Label kpiCashVal = new Label("0.00 AZN");
    private final Label kpiCardVal = new Label("0.00 AZN");
    private final Label kpiBankVal = new Label("0.00 AZN");

    // Tab 1: Payments filters & form
    private final ComboBox<String> monthFilterBox = new ComboBox<>();
    private final ComboBox<PaymentMethod> methodFilterBox = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final Label statusBanner = new Label();

    private final VBox formCard = new VBox(10);
    private final ComboBox<Student> formStudentBox = new ComboBox<>();
    private final ComboBox<GroupSummary> formGroupBox = new ComboBox<>();
    private final TextField formMonthField = new TextField(YearMonth.now().toString());
    private final TextField formAmountField = new TextField();
    private final ComboBox<PaymentMethod> formMethodBox = new ComboBox<>();
    private final TextField formNotesField = new TextField();
    private final Label quoteInfoLabel = new Label();

    private final TableView<PaymentEntry> paymentsTable = new TableView<>();
    private final TextArea receiptPreviewArea = new TextArea();
    private final Button printReceiptBtn = new Button();
    private final Button exportHtmlBtn = new Button();
    private PaymentEntry selectedPayment;

    // Tab 2: Debts & Overdue tracking
    private final Label debtKpiExpectedVal = new Label("0.00 AZN");
    private final Label debtKpiCollectedVal = new Label("0.00 AZN");
    private final Label debtKpiOutstandingVal = new Label("0.00 AZN");
    private final Label debtKpiOverdueCountVal = new Label("0");

    private final TextField debtMonthField = new TextField(YearMonth.now().toString());
    private final CheckBox debtorsOnlyCheck = new CheckBox();
    private final CheckBox overdueOnlyCheck = new CheckBox();
    private final TextField debtSearchField = new TextField();
    private final ComboBox<NotificationChannel> reminderChannelBox = new ComboBox<>();
    private final Label debtBanner = new Label();
    private final TableView<StudentDebtRecord> debtsTable = new TableView<>();

    public FinanceView(
            PaymentService paymentService,
            DebtService debtService,
            PayrollAndExpenseService payrollAndExpenseService,
            StudentService studentService,
            AcademicService academicService
    ) {
        this.paymentService = Objects.requireNonNull(paymentService, "paymentService must not be null");
        this.debtService = Objects.requireNonNull(debtService, "debtService must not be null");
        this.payrollAndExpenseService = Objects.requireNonNull(payrollAndExpenseService, "payrollAndExpenseService must not be null");
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");

        setSpacing(14);
        hideBanner(statusBanner);
        hideBanner(debtBanner);

        paymentsTab = new Tab(I18n.t("finance.tab.payments"), buildPaymentsTab());
        paymentsTab.setClosable(false);

        debtsTab = new Tab(I18n.t("finance.tab.debts"), buildDebtsTab());
        debtsTab.setClosable(false);

        cashflowPane = new CashflowAndExpensesPane(payrollAndExpenseService);
        payrollPane = new PayrollPane(payrollAndExpenseService, () -> cashflowPane.reload());

        payrollTab = new Tab(I18n.t("finance.tab.payroll"), payrollPane);
        payrollTab.setClosable(false);

        cashflowTab = new Tab(I18n.t("finance.tab.cashflow"), cashflowPane);
        cashflowTab.setClosable(false);

        tabPane.getTabs().setAll(paymentsTab, debtsTab, payrollTab, cashflowTab);
        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab == paymentsTab) {
                reloadPayments();
            } else if (newTab == debtsTab) {
                reloadDebts();
            } else if (newTab == payrollTab) {
                payrollPane.reload();
            } else if (newTab == cashflowTab) {
                cashflowPane.reload();
            }
        });
        VBox.setVgrow(tabPane, Priority.ALWAYS);
        getChildren().add(tabPane);

        loadReferenceData();
        reloadPayments();
        reloadDebts();
    }

    // ==================== TAB 1: PAYMENTS & RECEIPTS ====================

    private VBox buildPaymentsTab() {
        HBox kpiRow = buildKpiRow();
        HBox toolbar = buildToolbar();
        buildNewPaymentForm();
        HBox mainSplit = buildMainSplit();
        VBox.setVgrow(mainSplit, Priority.ALWAYS);

        VBox content = new VBox(14, kpiRow, toolbar, statusBanner, formCard, mainSplit);
        content.setStyle("-fx-padding: 12 0 0 0;");
        return content;
    }

    private HBox buildKpiRow() {
        VBox totalCard = kpiCard(I18n.t("finance.kpi.total"), kpiTotalVal, "#1D4ED8");
        VBox cashCard = kpiCard(I18n.t("finance.method.CASH"), kpiCashVal, "#047857");
        VBox cardCard = kpiCard(I18n.t("finance.method.CARD"), kpiCardVal, "#0369A1");
        VBox bankCard = kpiCard(I18n.t("finance.method.BANK_TRANSFER"), kpiBankVal, "#6D28D9");

        HBox row = new HBox(12, totalCard, cashCard, cardCard, bankCard);
        for (VBox card : List.of(totalCard, cashCard, cardCard, bankCard)) {
            HBox.setHgrow(card, Priority.ALWAYS);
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
        monthFilterBox.setPrefWidth(150);
        monthFilterBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(String month) {
                return month == null ? I18n.t("finance.filter.allMonths") : month;
            }

            @Override
            public String fromString(String s) {
                return null;
            }
        });
        monthFilterBox.setOnAction(e -> reloadPayments());

        methodFilterBox.setPrefWidth(160);
        methodFilterBox.getItems().add(null);
        methodFilterBox.getItems().addAll(PaymentMethod.values());
        methodFilterBox.setConverter(methodConverter(true));
        methodFilterBox.setValue(null);
        methodFilterBox.setOnAction(e -> reloadPayments());

        searchField.setPromptText(I18n.t("finance.searchPrompt"));
        searchField.setPrefWidth(240);
        searchField.textProperty().addListener((obs, o, n) -> reloadPayments());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(10, monthFilterBox, methodFilterBox, searchField, spacer);
        bar.setAlignment(Pos.CENTER_LEFT);

        if (paymentService.canRecordPayments()) {
            Button addBtn = new Button(I18n.t("finance.addToggle"));
            addBtn.getStyleClass().add("primary-button");
            addBtn.setOnAction(e -> setFormVisible(!formCard.isVisible()));
            bar.getChildren().add(addBtn);
        }
        return bar;
    }

    private void buildNewPaymentForm() {
        formCard.getStyleClass().add("panel-card");
        formCard.setVisible(false);
        formCard.setManaged(false);

        Label title = new Label(I18n.t("finance.form.title"));
        title.getStyleClass().add("section-title");

        formStudentBox.setPrefWidth(220);
        formStudentBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(Student s) {
                return s == null ? "" : s.fullName() + " (" + s.qrToken() + ")";
            }

            @Override
            public Student fromString(String s) {
                return null;
            }
        });
        formStudentBox.setOnAction(e -> refreshTuitionQuote());

        formGroupBox.setPrefWidth(220);
        formGroupBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(GroupSummary g) {
                return g == null ? "" : g.group().name() + " (" + BrandConfig.get().formatMoney(g.group().monthlyFeeAzn()) + ")";
            }

            @Override
            public GroupSummary fromString(String s) {
                return null;
            }
        });
        formGroupBox.setOnAction(e -> refreshTuitionQuote());

        formMonthField.setPromptText("YYYY-MM");
        formMonthField.setPrefWidth(120);
        formMonthField.textProperty().addListener((obs, o, n) -> refreshTuitionQuote());

        formAmountField.setPromptText("250.00");
        formAmountField.setPrefWidth(130);

        formMethodBox.getItems().setAll(PaymentMethod.values());
        formMethodBox.setConverter(methodConverter(false));
        formMethodBox.setValue(PaymentMethod.CASH);
        formMethodBox.setPrefWidth(160);

        formNotesField.setPromptText(I18n.t("finance.form.notesPrompt"));
        formNotesField.setPrefWidth(260);

        quoteInfoLabel.setStyle("-fx-background-color: #EFF6FF; -fx-text-fill: #1E40AF; -fx-padding: 8 12; -fx-background-radius: 6; -fx-font-size: 12px;");
        quoteInfoLabel.setVisible(false);
        quoteInfoLabel.setManaged(false);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        grid.add(new Label(I18n.t("finance.form.student")), 0, 0);
        grid.add(formStudentBox, 0, 1);
        grid.add(new Label(I18n.t("finance.form.group")), 1, 0);
        grid.add(formGroupBox, 1, 1);
        grid.add(new Label(I18n.t("finance.form.month")), 2, 0);
        grid.add(formMonthField, 2, 1);

        grid.add(new Label(I18n.t("finance.form.amount")), 0, 2);
        grid.add(formAmountField, 0, 3);
        grid.add(new Label(I18n.t("finance.form.method")), 1, 2);
        grid.add(formMethodBox, 1, 3);
        grid.add(new Label(I18n.t("finance.form.notes")), 2, 2);
        grid.add(formNotesField, 2, 3);

        Button submitBtn = new Button(I18n.t("finance.form.submit"));
        submitBtn.getStyleClass().add("primary-button");
        submitBtn.setOnAction(e -> handleRecordPayment());

        Button cancelBtn = new Button(I18n.t("schedule.cancelBtn"));
        cancelBtn.setOnAction(e -> setFormVisible(false));

        HBox actions = new HBox(10, submitBtn, cancelBtn);
        formCard.getChildren().setAll(title, grid, quoteInfoLabel, actions);
    }

    @SuppressWarnings("unchecked")
    private HBox buildMainSplit() {
        paymentsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        paymentsTable.setPrefHeight(400);

        TableColumn<PaymentEntry, String> rcpCol = new TableColumn<>(I18n.t("finance.col.receipt"));
        rcpCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().receiptNo()));

        TableColumn<PaymentEntry, String> studentCol = new TableColumn<>(I18n.t("finance.col.student"));
        studentCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().studentName()));

        TableColumn<PaymentEntry, String> groupCol = new TableColumn<>(I18n.t("finance.col.group"));
        groupCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName() != null ? c.getValue().groupName() : "—"));

        TableColumn<PaymentEntry, String> monthCol = new TableColumn<>(I18n.t("finance.col.month"));
        monthCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().billingMonth()));

        TableColumn<PaymentEntry, String> methodCol = new TableColumn<>(I18n.t("finance.col.method"));
        methodCol.setCellValueFactory(c -> new SimpleStringProperty(I18n.t("finance.method." + c.getValue().method().name())));

        TableColumn<PaymentEntry, String> amountCol = new TableColumn<>(I18n.t("finance.col.amount"));
        amountCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().amountAzn())));

        paymentsTable.getColumns().setAll(rcpCol, studentCol, groupCol, monthCol, methodCol, amountCol);
        paymentsTable.getSelectionModel().selectedItemProperty().addListener((obs, o, selected) -> showReceipt(selected));

        VBox tableCard = new VBox(8, paymentsTable);
        tableCard.getStyleClass().add("panel-card");
        HBox.setHgrow(tableCard, Priority.ALWAYS);

        Label receiptTitle = new Label(I18n.t("finance.receipt.title"));
        receiptTitle.getStyleClass().add("section-title");

        receiptPreviewArea.setEditable(false);
        receiptPreviewArea.setWrapText(false);
        receiptPreviewArea.setPrefRowCount(18);
        receiptPreviewArea.setStyle("-fx-font-family: monospace; -fx-font-size: 12px;");
        receiptPreviewArea.setText(I18n.t("finance.receipt.selectHint"));
        VBox.setVgrow(receiptPreviewArea, Priority.ALWAYS);

        printReceiptBtn.setText(I18n.t("finance.receipt.print"));
        printReceiptBtn.setDisable(true);
        printReceiptBtn.setOnAction(e -> handlePrintReceipt());

        exportHtmlBtn.setText(I18n.t("finance.receipt.exportHtml"));
        exportHtmlBtn.getStyleClass().add("primary-button");
        exportHtmlBtn.setDisable(true);
        exportHtmlBtn.setOnAction(e -> handleExportReceiptHtml());

        HBox receiptActions = new HBox(8, printReceiptBtn, exportHtmlBtn);
        VBox receiptCard = new VBox(10, receiptTitle, receiptPreviewArea, receiptActions);
        receiptCard.getStyleClass().add("panel-card");
        receiptCard.setPrefWidth(390);
        receiptCard.setMinWidth(340);

        return new HBox(14, tableCard, receiptCard);
    }

    // ==================== TAB 2: DEBTS & OVERDUE PANEL ====================

    @SuppressWarnings("unchecked")
    private VBox buildDebtsTab() {
        VBox expectedCard = kpiCard(I18n.t("finance.debt.kpi.expected"), debtKpiExpectedVal, "#0F172A");
        VBox collectedCard = kpiCard(I18n.t("finance.debt.kpi.collected"), debtKpiCollectedVal, "#047857");
        VBox outstandingCard = kpiCard(I18n.t("finance.debt.kpi.outstanding"), debtKpiOutstandingVal, "#DC2626");
        VBox overdueCard = kpiCard(I18n.t("finance.debt.kpi.overdueCount"), debtKpiOverdueCountVal, "#B45309");

        HBox debtKpis = new HBox(12, expectedCard, collectedCard, outstandingCard, overdueCard);
        for (VBox card : List.of(expectedCard, collectedCard, outstandingCard, overdueCard)) {
            HBox.setHgrow(card, Priority.ALWAYS);
        }

        debtMonthField.setPrefWidth(110);
        debtMonthField.setPromptText("YYYY-MM");
        debtMonthField.setOnAction(e -> reloadDebts());

        debtorsOnlyCheck.setText(I18n.t("finance.debt.debtorsOnly"));
        debtorsOnlyCheck.setSelected(true);
        debtorsOnlyCheck.setOnAction(e -> reloadDebts());

        overdueOnlyCheck.setText(I18n.t("finance.debt.overdueOnly"));
        overdueOnlyCheck.setSelected(false);
        overdueOnlyCheck.setOnAction(e -> reloadDebts());

        debtSearchField.setPromptText(I18n.t("finance.debt.searchPrompt"));
        debtSearchField.setPrefWidth(200);
        debtSearchField.textProperty().addListener((obs, o, n) -> reloadDebts());

        Button refreshBtn = new Button(I18n.t("attendance.reports.refresh"));
        refreshBtn.setOnAction(e -> reloadDebts());

        reminderChannelBox.getItems().setAll(NotificationChannel.WHATSAPP, NotificationChannel.SMS);
        reminderChannelBox.setValue(NotificationChannel.WHATSAPP);
        reminderChannelBox.setPrefWidth(130);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox toolbar = new HBox(10, debtMonthField, debtorsOnlyCheck, overdueOnlyCheck, debtSearchField, refreshBtn, spacer);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        if (debtService.canSendReminders()) {
            Button bulkRemindBtn = new Button(I18n.t("finance.debt.bulkRemind"));
            bulkRemindBtn.setStyle("-fx-background-color: #DC2626; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 9 14; -fx-background-radius: 8; -fx-cursor: hand;");
            bulkRemindBtn.setOnAction(e -> handleBulkReminders());
            toolbar.getChildren().addAll(reminderChannelBox, bulkRemindBtn);
        }

        debtsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        debtsTable.setPrefHeight(420);

        TableColumn<StudentDebtRecord, String> studentCol = new TableColumn<>(I18n.t("finance.col.student"));
        studentCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().studentName()));

        TableColumn<StudentDebtRecord, String> parentCol = new TableColumn<>(I18n.t("finance.debt.col.parent"));
        parentCol.setCellValueFactory(c -> new SimpleStringProperty(
                (c.getValue().parentName() != null ? c.getValue().parentName() + " • " : "")
                        + (c.getValue().parentPhone() != null ? c.getValue().parentPhone() : "")
        ));

        TableColumn<StudentDebtRecord, String> groupCol = new TableColumn<>(I18n.t("finance.col.group"));
        groupCol.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().groupName()));

        TableColumn<StudentDebtRecord, String> netCol = new TableColumn<>(I18n.t("finance.debt.col.netDue"));
        netCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().netDueAzn())));

        TableColumn<StudentDebtRecord, String> paidCol = new TableColumn<>(I18n.t("finance.debt.col.paid"));
        paidCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().paidAzn())));

        TableColumn<StudentDebtRecord, String> debtCol = new TableColumn<>(I18n.t("finance.debt.col.debt"));
        debtCol.setCellValueFactory(c -> new SimpleStringProperty(BrandConfig.get().formatMoney(c.getValue().remainingDebtAzn())));

        TableColumn<StudentDebtRecord, String> statusCol = new TableColumn<>(I18n.t("finance.debt.col.status"));
        statusCol.setCellValueFactory(c -> new SimpleStringProperty(formatDebtStatus(c.getValue())));

        TableColumn<StudentDebtRecord, Void> actionsCol = new TableColumn<>(I18n.t("finance.debt.col.actions"));
        actionsCol.setCellFactory(col -> new TableCell<>() {
            private final Button remindBtn = new Button(I18n.t("finance.debt.remindOne"));
            private final Button payBtn = new Button(I18n.t("finance.debt.quickPay"));
            private final HBox box = new HBox(6, remindBtn, payBtn);

            {
                remindBtn.setStyle("-fx-background-color: #FEF3C7; -fx-text-fill: #92400E; -fx-border-color: #FDE68A; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 4 8; -fx-cursor: hand; -fx-font-size: 11px; -fx-font-weight: bold;");
                payBtn.setStyle("-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-border-color: #BBF7D0; -fx-border-radius: 6; -fx-background-radius: 6; -fx-padding: 4 8; -fx-cursor: hand; -fx-font-size: 11px; -fx-font-weight: bold;");

                remindBtn.setOnAction(e -> {
                    StudentDebtRecord rec = getTableView().getItems().get(getIndex());
                    handleSingleReminder(rec);
                });
                payBtn.setOnAction(e -> {
                    StudentDebtRecord rec = getTableView().getItems().get(getIndex());
                    openQuickPayForDebt(rec);
                });
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getIndex() >= getTableView().getItems().size()) {
                    setGraphic(null);
                    return;
                }
                StudentDebtRecord rec = getTableView().getItems().get(getIndex());
                boolean actionable = rec.hasDebt() && debtService.canSendReminders();
                setGraphic(actionable ? box : null);
            }
        });

        debtsTable.getColumns().setAll(studentCol, parentCol, groupCol, netCol, paidCol, debtCol, statusCol, actionsCol);

        VBox tableCard = new VBox(8, debtsTable);
        tableCard.getStyleClass().add("panel-card");
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        VBox content = new VBox(14, debtKpis, toolbar, debtBanner, tableCard);
        content.setStyle("-fx-padding: 12 0 0 0;");
        return content;
    }

    public final void reloadDebts() {
        YearMonth ym;
        try {
            ym = YearMonth.parse(debtMonthField.getText().trim());
        } catch (DateTimeParseException ex) {
            showBanner(debtBanner, I18n.t("finance.error.invalidMonth"), true);
            return;
        }
        try {
            DebtOverview overview = debtService.getDebtOverview(ym);
            BrandConfig brand = BrandConfig.get();
            debtKpiExpectedVal.setText(brand.formatMoney(overview.expectedRevenueAzn()));
            debtKpiCollectedVal.setText(brand.formatMoney(overview.collectedAzn()) + " (" + overview.collectionRatePct() + "%)");
            debtKpiOutstandingVal.setText(brand.formatMoney(overview.totalOutstandingDebtAzn()));
            debtKpiOverdueCountVal.setText(String.valueOf(overview.overdueCount()));

            List<StudentDebtRecord> rows = debtService.listMonthlyBalances(
                    ym, debtorsOnlyCheck.isSelected(), overdueOnlyCheck.isSelected(), debtSearchField.getText()
            );
            debtsTable.setItems(FXCollections.observableArrayList(rows));
        } catch (SQLException e) {
            showBanner(debtBanner, "DB error: " + e.getMessage(), true);
        }
    }

    private void handleSingleReminder(StudentDebtRecord rec) {
        try {
            YearMonth ym = YearMonth.parse(rec.billingMonth());
            NotificationChannel channel = reminderChannelBox.getValue() != null
                    ? reminderChannelBox.getValue() : NotificationChannel.WHATSAPP;
            debtService.sendDebtReminder(ym, rec.studentId(), rec.groupId(), channel);
            showBanner(debtBanner, I18n.t("finance.debt.remindedOne",
                    rec.studentName(), channel.name(), BrandConfig.get().formatMoney(rec.remainingDebtAzn())), false);
        } catch (Exception ex) {
            showBanner(debtBanner, ex.getMessage(), true);
        }
    }

    private void handleBulkReminders() {
        YearMonth ym;
        try {
            ym = YearMonth.parse(debtMonthField.getText().trim());
        } catch (DateTimeParseException ex) {
            showBanner(debtBanner, I18n.t("finance.error.invalidMonth"), true);
            return;
        }
        try {
            NotificationChannel channel = reminderChannelBox.getValue() != null
                    ? reminderChannelBox.getValue() : NotificationChannel.WHATSAPP;
            DebtService.BulkReminderResult res = debtService.sendBulkReminders(
                    ym, overdueOnlyCheck.isSelected(), channel
            );
            if (res.notificationsQueued() == 0) {
                showBanner(debtBanner, I18n.t("finance.debt.noDebtorsToRemind"), true);
            } else {
                showBanner(debtBanner, I18n.t("finance.debt.remindedBulk",
                        res.notificationsQueued(), channel.name(), BrandConfig.get().formatMoney(res.totalDebtCoveredAzn())), false);
            }
        } catch (Exception ex) {
            showBanner(debtBanner, ex.getMessage(), true);
        }
    }

    private void openQuickPayForDebt(StudentDebtRecord rec) {
        tabPane.getSelectionModel().select(paymentsTab);
        setFormVisible(true);

        formStudentBox.getItems().stream()
                .filter(s -> s.id() == rec.studentId())
                .findFirst()
                .ifPresent(formStudentBox::setValue);
        formGroupBox.getItems().stream()
                .filter(g -> g.group().id() == rec.groupId())
                .findFirst()
                .ifPresent(formGroupBox::setValue);
        formMonthField.setText(rec.billingMonth());
        formAmountField.setText(String.format("%.2f", rec.remainingDebtAzn()));
        formNotesField.setText(I18n.t("finance.debt.quickPayNote", rec.billingMonth()));
    }

    private String formatDebtStatus(StudentDebtRecord rec) {
        if (rec.status() == DebtStatus.OVERDUE) {
            return I18n.t("finance.debt.status.OVERDUE", rec.overdueDays());
        }
        return I18n.t("finance.debt.status." + rec.status().name());
    }

    // ==================== SHARED DATA & PAYMENT ACTIONS ====================

    private void loadReferenceData() {
        try {
            List<Student> students = studentService.listActiveBranchStudents(null, StudentStatus.ACTIVE);
            formStudentBox.setItems(FXCollections.observableArrayList(students));
            if (!students.isEmpty()) {
                formStudentBox.setValue(students.get(0));
            }

            List<GroupSummary> groups = academicService.listGroupSummaries(null, true);
            formGroupBox.setItems(FXCollections.observableArrayList(groups));
            if (!groups.isEmpty()) {
                formGroupBox.setValue(groups.get(0));
            }

            refreshMonthFilterOptions();
            refreshTuitionQuote();
        } catch (SQLException e) {
            showBanner(statusBanner, "DB error: " + e.getMessage(), true);
        }
    }

    private void refreshMonthFilterOptions() throws SQLException {
        String currentSelection = monthFilterBox.getValue();
        Set<String> months = new LinkedHashSet<>();
        months.add(YearMonth.now().toString());
        months.addAll(paymentService.listAvailableBillingMonths());

        monthFilterBox.getItems().clear();
        monthFilterBox.getItems().add(null);
        monthFilterBox.getItems().addAll(months);
        monthFilterBox.setValue(currentSelection);
    }

    private void refreshTuitionQuote() {
        Student student = formStudentBox.getValue();
        GroupSummary group = formGroupBox.getValue();
        if (student == null || group == null) {
            quoteInfoLabel.setVisible(false);
            quoteInfoLabel.setManaged(false);
            return;
        }
        YearMonth ym;
        try {
            ym = YearMonth.parse(formMonthField.getText().trim());
        } catch (DateTimeParseException ex) {
            quoteInfoLabel.setVisible(false);
            quoteInfoLabel.setManaged(false);
            return;
        }

        try {
            Optional<TuitionQuote> quoteOpt = paymentService.calculateTuitionQuote(
                    student.id(), group.group().id(), ym
            );
            if (quoteOpt.isEmpty()) {
                return;
            }
            TuitionQuote q = quoteOpt.get();
            BrandConfig brand = BrandConfig.get();
            quoteInfoLabel.setText(I18n.t(
                    "finance.quote.summary",
                    brand.formatMoney(q.baseMonthlyFeeAzn()),
                    q.discountPct(),
                    brand.formatMoney(q.netMonthlyFeeAzn()),
                    brand.formatMoney(q.alreadyPaidAzn()),
                    brand.formatMoney(q.remainingDueAzn())
            ));
            quoteInfoLabel.setVisible(true);
            quoteInfoLabel.setManaged(true);

            if (q.remainingDueAzn() > 0) {
                formAmountField.setText(String.format("%.2f", q.remainingDueAzn()));
            } else {
                formAmountField.setText(String.format("%.2f", q.netMonthlyFeeAzn()));
            }
        } catch (SQLException ignored) {
            // Non-blocking helper
        }
    }

    public final void reloadPayments() {
        try {
            String monthFilter = monthFilterBox.getValue();
            List<PaymentEntry> rows = paymentService.listPayments(
                    monthFilter, methodFilterBox.getValue(), searchField.getText(), 250
            );
            paymentsTable.setItems(FXCollections.observableArrayList(rows));

            MonthlyRevenueSummary summary = paymentService.getMonthlySummary(monthFilter);
            BrandConfig brand = BrandConfig.get();
            kpiTotalVal.setText(brand.formatMoney(summary.totalAzn()));
            kpiCashVal.setText(brand.formatMoney(summary.cashAzn()));
            kpiCardVal.setText(brand.formatMoney(summary.cardAzn()));
            kpiBankVal.setText(brand.formatMoney(summary.bankTransferAzn()));

            if (!rows.isEmpty() && selectedPayment == null) {
                paymentsTable.getSelectionModel().select(0);
            }
        } catch (SQLException e) {
            showBanner(statusBanner, "DB error: " + e.getMessage(), true);
        }
    }

    private void handleRecordPayment() {
        Student student = formStudentBox.getValue();
        GroupSummary group = formGroupBox.getValue();
        if (student == null) {
            showBanner(statusBanner, I18n.t("finance.error.selectStudent"), true);
            return;
        }
        YearMonth billingMonth;
        try {
            billingMonth = YearMonth.parse(formMonthField.getText().trim());
        } catch (DateTimeParseException ex) {
            showBanner(statusBanner, I18n.t("finance.error.invalidMonth"), true);
            return;
        }
        double amount;
        try {
            amount = Double.parseDouble(formAmountField.getText().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            showBanner(statusBanner, I18n.t("finance.error.invalidAmount"), true);
            return;
        }

        try {
            PaymentEntry saved = paymentService.recordPayment(
                    student.id(),
                    group != null ? group.group().id() : null,
                    amount,
                    formMethodBox.getValue(),
                    billingMonth,
                    formNotesField.getText()
            );
            formNotesField.clear();
            setFormVisible(false);
            refreshMonthFilterOptions();
            reloadPayments();
            reloadDebts();
            showReceipt(saved);
            showBanner(statusBanner, I18n.t("finance.recorded", saved.receiptNo(), BrandConfig.get().formatMoney(saved.amountAzn())), false);
        } catch (Exception ex) {
            showBanner(statusBanner, ex.getMessage(), true);
        }
    }

    private void showReceipt(PaymentEntry entry) {
        this.selectedPayment = entry;
        if (entry == null) {
            receiptPreviewArea.setText(I18n.t("finance.receipt.selectHint"));
            printReceiptBtn.setDisable(true);
            exportHtmlBtn.setDisable(true);
            return;
        }
        receiptPreviewArea.setText(ReceiptFormatter.formatPlainText(entry));
        printReceiptBtn.setDisable(false);
        exportHtmlBtn.setDisable(false);
    }

    private void handlePrintReceipt() {
        if (selectedPayment == null) {
            return;
        }
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            showBanner(statusBanner, I18n.t("finance.receipt.noPrinter"), true);
            return;
        }
        boolean proceed = job.showPrintDialog(getScene() != null ? getScene().getWindow() : null);
        if (!proceed) {
            return;
        }
        Text printable = new Text(ReceiptFormatter.formatPlainText(selectedPayment));
        printable.setFont(Font.font("Monospaced", 10));
        if (job.printPage(printable)) {
            job.endJob();
            showBanner(statusBanner, I18n.t("finance.receipt.printed", selectedPayment.receiptNo()), false);
        } else {
            showBanner(statusBanner, I18n.t("finance.receipt.printFailed"), true);
        }
    }

    private void handleExportReceiptHtml() {
        if (selectedPayment == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("finance.receipt.exportHtml"));
        chooser.setInitialFileName(selectedPayment.receiptNo() + ".html");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Printable HTML Receipt", "*.html"));
        File file = chooser.showSaveDialog(getScene() != null ? getScene().getWindow() : null);
        if (file == null) {
            return;
        }
        try {
            paymentService.exportReceiptHtml(selectedPayment.id(), file.toPath());
            showBanner(statusBanner, I18n.t("finance.receipt.exported", file.getName()), false);
        } catch (Exception ex) {
            showBanner(statusBanner, ex.getMessage(), true);
        }
    }

    private void setFormVisible(boolean show) {
        formCard.setVisible(show);
        formCard.setManaged(show);
        if (show) {
            refreshTuitionQuote();
        }
    }

    private StringConverter<PaymentMethod> methodConverter(boolean allowAll) {
        return new StringConverter<>() {
            @Override
            public String toString(PaymentMethod method) {
                if (method == null) {
                    return allowAll ? I18n.t("finance.filter.allMethods") : "";
                }
                return I18n.t("finance.method." + method.name());
            }

            @Override
            public PaymentMethod fromString(String s) {
                return null;
            }
        };
    }

    private void hideBanner(Label banner) {
        banner.setVisible(false);
        banner.setManaged(false);
    }

    private void showBanner(Label banner, String message, boolean error) {
        String style = error
                ? "-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;"
                : "-fx-background-color: #DCFCE7; -fx-text-fill: #166534; -fx-padding: 10 14; -fx-background-radius: 8; -fx-font-weight: bold;";
        banner.setStyle(style);
        banner.setText(message);
        banner.setVisible(true);
        banner.setManaged(true);
    }
}
