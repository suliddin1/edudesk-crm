package az.edudesk.ui;

import az.edudesk.config.BrandConfig;
import az.edudesk.config.I18n;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.MonthlyRevenueSummary;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import az.edudesk.model.TuitionQuote;
import az.edudesk.service.AcademicService;
import az.edudesk.service.PaymentService;
import az.edudesk.service.StudentService;
import az.edudesk.util.ReceiptFormatter;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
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
 * Finance & tuition payments desktop view with monthly revenue KPI cards,
 * discounted tuition plan auto-quote form, payment ledger table, and printable/HTML receipt pane.
 */
public class FinanceView extends VBox {

    private final PaymentService paymentService;
    private final StudentService studentService;
    private final AcademicService academicService;

    // KPI values
    private final Label kpiTotalVal = new Label("0.00 AZN");
    private final Label kpiCashVal = new Label("0.00 AZN");
    private final Label kpiCardVal = new Label("0.00 AZN");
    private final Label kpiBankVal = new Label("0.00 AZN");

    // Filters
    private final ComboBox<String> monthFilterBox = new ComboBox<>();
    private final ComboBox<PaymentMethod> methodFilterBox = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final Label statusBanner = new Label();

    // Collapsible new payment form
    private final VBox formCard = new VBox(10);
    private final ComboBox<Student> formStudentBox = new ComboBox<>();
    private final ComboBox<GroupSummary> formGroupBox = new ComboBox<>();
    private final TextField formMonthField = new TextField(YearMonth.now().toString());
    private final TextField formAmountField = new TextField();
    private final ComboBox<PaymentMethod> formMethodBox = new ComboBox<>();
    private final TextField formNotesField = new TextField();
    private final Label quoteInfoLabel = new Label();

    // Ledger & Receipt preview
    private final TableView<PaymentEntry> paymentsTable = new TableView<>();
    private final TextArea receiptPreviewArea = new TextArea();
    private final Button printReceiptBtn = new Button();
    private final Button exportHtmlBtn = new Button();
    private PaymentEntry selectedPayment;

    public FinanceView(
            PaymentService paymentService,
            StudentService studentService,
            AcademicService academicService
    ) {
        this.paymentService = Objects.requireNonNull(paymentService, "paymentService must not be null");
        this.studentService = Objects.requireNonNull(studentService, "studentService must not be null");
        this.academicService = Objects.requireNonNull(academicService, "academicService must not be null");

        setSpacing(14);
        statusBanner.setVisible(false);
        statusBanner.setManaged(false);

        HBox kpiRow = buildKpiRow();
        HBox toolbar = buildToolbar();
        buildNewPaymentForm();
        HBox mainSplit = buildMainSplit();
        VBox.setVgrow(mainSplit, Priority.ALWAYS);

        getChildren().addAll(kpiRow, toolbar, statusBanner, formCard, mainSplit);
        loadReferenceData();
        reloadPayments();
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
            addBtn.setOnAction(e -> toggleForm());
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
        cancelBtn.setOnAction(e -> toggleForm());

        HBox actions = new HBox(10, submitBtn, cancelBtn);
        formCard.getChildren().setAll(title, grid, quoteInfoLabel, actions);
    }

    @SuppressWarnings("unchecked")
    private HBox buildMainSplit() {
        paymentsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        paymentsTable.setPrefHeight(420);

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

        // Receipt preview pane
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
            showBanner("DB error: " + e.getMessage(), true);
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
            showBanner("DB error: " + e.getMessage(), true);
        }
    }

    private void handleRecordPayment() {
        Student student = formStudentBox.getValue();
        GroupSummary group = formGroupBox.getValue();
        if (student == null) {
            showBanner(I18n.t("finance.error.selectStudent"), true);
            return;
        }
        YearMonth billingMonth;
        try {
            billingMonth = YearMonth.parse(formMonthField.getText().trim());
        } catch (DateTimeParseException ex) {
            showBanner(I18n.t("finance.error.invalidMonth"), true);
            return;
        }
        double amount;
        try {
            amount = Double.parseDouble(formAmountField.getText().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            showBanner(I18n.t("finance.error.invalidAmount"), true);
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
            toggleForm();
            refreshMonthFilterOptions();
            reloadPayments();
            showReceipt(saved);
            showBanner(I18n.t("finance.recorded", saved.receiptNo(), BrandConfig.get().formatMoney(saved.amountAzn())), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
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
            showBanner(I18n.t("finance.receipt.noPrinter"), true);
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
            showBanner(I18n.t("finance.receipt.printed", selectedPayment.receiptNo()), false);
        } else {
            showBanner(I18n.t("finance.receipt.printFailed"), true);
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
            showBanner(I18n.t("finance.receipt.exported", file.getName()), false);
        } catch (Exception ex) {
            showBanner(ex.getMessage(), true);
        }
    }

    private void toggleForm() {
        boolean show = !formCard.isVisible();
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
