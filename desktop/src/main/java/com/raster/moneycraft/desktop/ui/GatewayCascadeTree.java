package com.raster.moneycraft.desktop.ui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * Complete Level 1 -> Level 2 -> Level 3 cascading menu model for Gateway of MoneyCraft (UM-110-01).
 * Supports single-letter mnemonic selection, Up/Down/Enter drill-down in place, live breadcrumb
 * path formatting, and Escape step-back (Level 3 -> Level 2 -> Level 1).
 */
public final class GatewayCascadeTree {

    private List<MenuNode> rootItems;
    private final Deque<MenuLevelFrame> stack = new ArrayDeque<>();
    private int selectedIndex;
    private boolean showMoreMasters;
    private boolean showInactiveMasters;
    private boolean superAdmin;

    public GatewayCascadeTree() {
        this.rootItems = buildGatewayRootItems(false);
        resetToRoot();
    }

    public boolean isSuperAdmin() {
        return superAdmin;
    }

    public void setSuperAdmin(boolean superAdmin) {
        if (this.superAdmin == superAdmin) {
            return;
        }
        List<String> priorPath = new ArrayList<>();
        List<MenuLevelFrame> ordered = new ArrayList<>(stack);
        Collections.reverse(ordered);
        for (int i = 1; i < ordered.size(); i++) {
            priorPath.add(ordered.get(i).title());
        }
        this.superAdmin = superAdmin;
        this.rootItems = buildGatewayRootItems(superAdmin);
        resetToRoot();
        for (String title : priorPath) {
            boolean found = false;
            List<MenuNode> items = currentItems();
            for (int i = 0; i < items.size(); i++) {
                MenuNode n = items.get(i);
                if (!n.children().isEmpty() && n.label().equals(title)) {
                    activateNode(n, i);
                    found = true;
                    break;
                }
            }
            if (!found) {
                break;
            }
        }
    }

    public boolean isShowMoreMasters() {
        return showMoreMasters;
    }

    public boolean isShowInactiveMasters() {
        return showInactiveMasters;
    }

    public boolean toggleShowMoreMasters() {
        this.showMoreMasters = !this.showMoreMasters;
        return this.showMoreMasters;
    }

    public boolean toggleShowInactiveMasters() {
        this.showInactiveMasters = !this.showInactiveMasters;
        return this.showInactiveMasters;
    }

    public void resetToRoot() {
        stack.clear();
        stack.push(new MenuLevelFrame("Gateway", rootItems, 0));
        this.selectedIndex = 0;
    }

    public int currentLevelDepth() {
        return stack.size();
    }

    public List<MenuNode> currentItems() {
        return stack.isEmpty() ? rootItems : stack.peek().items();
    }

    public int selectedIndex() {
        return selectedIndex;
    }

    public void moveSelection(int delta) {
        List<MenuNode> items = currentItems();
        if (items.isEmpty()) {
            return;
        }
        int size = items.size();
        this.selectedIndex = ((selectedIndex + delta) % size + size) % size;
    }

    public void setSelectedIndex(int idx) {
        List<MenuNode> items = currentItems();
        if (idx >= 0 && idx < items.size()) {
            this.selectedIndex = idx;
        }
    }

    public String breadcrumbPath() {
        List<MenuLevelFrame> ordered = new ArrayList<>(stack);
        Collections.reverse(ordered);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ordered.size(); i++) {
            if (i > 0) {
                sb.append(" > ");
            }
            sb.append(ordered.get(i).title());
        }
        return sb.toString();
    }

    /**
     * Activates the currently highlighted menu item: drills in-place if it owns child items,
     * or returns the leaf target workbench/report route identifier.
     */
    public DrillOutcome activateSelected() {
        List<MenuNode> items = currentItems();
        if (items.isEmpty()) {
            return new DrillOutcome(false, null, breadcrumbPath());
        }
        return activateNode(items.get(selectedIndex), selectedIndex);
    }

    /**
     * Activates an item at the current menu level by its case-insensitive single-letter mnemonic.
     */
    public DrillOutcome activateByMnemonic(char ch) {
        char upper = Character.toUpperCase(ch);
        List<MenuNode> items = currentItems();
        for (int i = 0; i < items.size(); i++) {
            MenuNode node = items.get(i);
            if (Character.toUpperCase(node.mnemonic()) == upper) {
                this.selectedIndex = i;
                return activateNode(node, i);
            }
        }
        if (upper == 'H') {
            for (int i = 0; i < items.size(); i++) {
                MenuNode node = items.get(i);
                if ("REPORT:SCHEDULE_III".equals(node.targetActionId())) {
                    this.selectedIndex = i;
                    return activateNode(node, i);
                }
            }
        }
        if (upper == 'Q') {
            for (int i = 0; i < items.size(); i++) {
                MenuNode node = items.get(i);
                if ("STAT_REPORT:TDS_26Q".equals(node.targetActionId())) {
                    this.selectedIndex = i;
                    return activateNode(node, i);
                }
            }
        }
        if (upper == 'A') {
            for (int i = 0; i < items.size(); i++) {
                MenuNode node = items.get(i);
                if ("AUDIT:HASH_CHAIN".equals(node.targetActionId())) {
                    this.selectedIndex = i;
                    return activateNode(node, i);
                }
            }
        }
        if (upper == 'R' && "Gateway > Banking".equals(breadcrumbPath())) {
            return new DrillOutcome(false, "BANKING:CHEQUE_REGISTER", breadcrumbPath() + " > Cheque Register");
        }
        return new DrillOutcome(false, null, breadcrumbPath());
    }

    /**
     * Steps back one level on Escape (Level 3 -> Level 2 -> Level 1).
     *
     * @return true if a child menu level was popped; false if already at Level 1 root
     */
    public boolean stepBackOnEscape() {
        if (stack.size() <= 1) {
            return false;
        }
        MenuLevelFrame popped = stack.pop();
        this.selectedIndex = Math.min(popped.parentSelectedIndex(), currentItems().size() - 1);
        return true;
    }

    private DrillOutcome activateNode(MenuNode node, int parentIndex) {
        if (!node.children().isEmpty()) {
            stack.push(new MenuLevelFrame(node.label(), node.children(), parentIndex));
            this.selectedIndex = 0;
            return new DrillOutcome(true, null, breadcrumbPath());
        }
        return new DrillOutcome(false, node.targetActionId(), breadcrumbPath() + " > " + node.label());
    }

    private static List<MenuNode> buildMasterCategoryChildren(String masterPrefix, String statutoryPrefix) {
        return List.of(
            MenuNode.branch('A', "Accounting Masters", List.of(
                MenuNode.leaf('G', "Group", masterPrefix + "GROUP"),
                MenuNode.leaf('L', "Ledger", masterPrefix + "LEDGER"),
                MenuNode.leaf('C', "Currency", masterPrefix + "CURRENCY"),
                MenuNode.leaf('R', "Rates of Exchange", masterPrefix + "FOREX_RATES"),
                MenuNode.leaf('Y', "Cost Category", masterPrefix + "COST_CATEGORY"),
                MenuNode.leaf('O', "Cost Centre", masterPrefix + "COST_CENTRE"),
                MenuNode.leaf('V', "Voucher Type", masterPrefix + "VOUCHER_TYPE")
            )),
            MenuNode.branch('I', "Inventory Masters", List.of(
                MenuNode.leaf('G', "Stock Group", masterPrefix + "STOCK_GROUP"),
                MenuNode.leaf('C', "Stock Category", masterPrefix + "STOCK_CATEGORY"),
                MenuNode.leaf('I', "Stock Item", masterPrefix + "STOCK_ITEM"),
                MenuNode.leaf('U', "Unit (UOM)", masterPrefix + "UOM"),
                MenuNode.leaf('D', "Godown / Location", masterPrefix + "GODOWN"),
                MenuNode.leaf('P', "Price Levels & Price List", masterPrefix + "PRICE_LIST"),
                MenuNode.leaf('B', "Bill of Materials (BOM)", masterPrefix + "BOM")
            )),
            MenuNode.branch('S', "Statutory Masters & Details", List.of(
                MenuNode.leaf('G', "GST Registrations (Multi-GSTIN)", statutoryPrefix + "GST_REGISTRATIONS"),
                MenuNode.leaf('D', "Company GST Details", statutoryPrefix + "GST_DETAILS"),
                MenuNode.leaf('T', "TDS Nature of Payment", statutoryPrefix + "TDS_NATURE"),
                MenuNode.leaf('P', "Company PAN / CIN Details", statutoryPrefix + "COMPANY_PAN_CIN")
            ))
        );
    }

    private static List<MenuNode> buildGatewayRootItems(boolean includeSuperAdminVault) {
        List<MenuNode> createChildren = new ArrayList<>(buildMasterCategoryChildren("MASTER_CREATE:", "STATUTORY_CREATE:"));
        createChildren.add(MenuNode.leaf('M', "Show More (Advanced Masters)", "GATEWAY_TOGGLE:SHOW_MORE"));
        createChildren.add(MenuNode.leaf('X', "Show Inactive (Inactive Masters / F11 Features)", "GATEWAY_TOGGLE:SHOW_INACTIVE"));

        List<MenuNode> alterChildren = new ArrayList<>(buildMasterCategoryChildren("MASTER_ALTER:", "STATUTORY_ALTER:"));
        alterChildren.add(MenuNode.leaf('M', "Show More (Advanced Masters)", "GATEWAY_TOGGLE:SHOW_MORE"));
        alterChildren.add(MenuNode.leaf('X', "Show Inactive (Inactive Masters / F11 Features)", "GATEWAY_TOGGLE:SHOW_INACTIVE"));

        List<MenuNode> exploreChildren = buildMasterCategoryChildren("MASTER:", "STATUTORY:");

        List<MenuNode> statutoryReportsChildren = List.of(
            MenuNode.leaf('1', "GSTR-1 Outward Supplies", "STAT_REPORT:GSTR_1"),
            MenuNode.leaf('2', "GSTR-2B Reconciliation", "STAT_REPORT:GSTR_2B"),
            MenuNode.leaf('3', "GSTR-3B Monthly Summary", "STAT_REPORT:GSTR_3B"),
            MenuNode.leaf('9', "One-Click GSTR-9 Annual", "STAT_REPORT:GSTR_9"),
            MenuNode.leaf('I', "IMS Inward Workbench", "STAT_REPORT:IMS"),
            MenuNode.leaf('E', "e-Invoice Register", "STAT_REPORT:EINVOICE"),
            MenuNode.leaf('W', "e-Way Bill Register", "STAT_REPORT:EWAY_BILL"),
            MenuNode.leaf('U', "Uncertain Transactions (GST)", "STAT_REPORT:GST_UNCERTAIN"),
            MenuNode.leaf('H', "HSN / SAC Summary (Phase III)", "STAT_REPORT:HSN_SUMMARY"),
            MenuNode.leaf('T', "Form 26Q Quarterly TDS", "STAT_REPORT:TDS_26Q"),
            MenuNode.leaf('C', "Challan Reconciliation (ITNS 281)", "STAT_REPORT:TDS_CHALLAN"),
            MenuNode.leaf('O', "TDS Outstandings / Deduction Register", "STAT_REPORT:TDS_OUTSTANDINGS"),
            MenuNode.leaf('S', "TCS Reports (Form 27EQ)", "STAT_REPORT:TCS_27EQ"),
            MenuNode.leaf('G', "GST Registrations (Multi-GSTIN)", "STATUTORY:GST_REGISTRATIONS")
        );

        List<MenuNode> displayMoreChildren = List.of(
            MenuNode.leaf('T', "Trial Balance", MoneyCraftDesktopFrame.VIEW_TRIAL_BALANCE),
            MenuNode.leaf('D', "Day Book", MoneyCraftDesktopFrame.VIEW_DAY_BOOK),
            MenuNode.leaf('C', "Cash Flow", "REPORT:CASH_FLOW"),
            MenuNode.leaf('F', "Funds Flow", "REPORT:FUNDS_FLOW"),
            MenuNode.leaf('3', "Schedule III (Div I / NCE)", "REPORT:SCHEDULE_III"),
            MenuNode.branch('A', "Account Books", List.of(
                MenuNode.leaf('C', "Cash/Bank Book(s)", "BOOK:CASH_BANK_SUMMARY"),
                MenuNode.leaf('L', "Ledger Vouchers", "BOOK:LEDGER_VOUCHERS"),
                MenuNode.leaf('G', "Group Summary", "BOOK:GROUP_SUMMARY"),
                MenuNode.leaf('V', "Group Vouchers", "BOOK:GROUP_VOUCHERS"),
                MenuNode.leaf('O', "Contra Register", "BOOK:CONTRA_REGISTER"),
                MenuNode.leaf('P', "Payment Register", "BOOK:PAYMENT_REGISTER"),
                MenuNode.leaf('R', "Receipt Register", "BOOK:RECEIPT_REGISTER"),
                MenuNode.leaf('S', "Sales Register", "BOOK:SALES_REGISTER"),
                MenuNode.leaf('U', "Purchase Register", "BOOK:PURCHASE_REGISTER"),
                MenuNode.leaf('J', "Journal Register", "BOOK:JOURNAL_REGISTER"),
                MenuNode.leaf('B', "Debit Note Register", "BOOK:DEBIT_NOTE_REGISTER"),
                MenuNode.leaf('N', "Credit Note Register", "BOOK:CREDIT_NOTE_REGISTER")
            )),
            MenuNode.branch('S', "Statements of Accounts", List.of(
                MenuNode.leaf('R', "Bills Receivable", "STATEMENT:BILLS_RECEIVABLE"),
                MenuNode.leaf('P', "Bills Payable", "STATEMENT:BILLS_PAYABLE"),
                MenuNode.leaf('L', "Ledger Outstandings", "STATEMENT:LEDGER_OUTSTANDINGS"),
                MenuNode.leaf('G', "Group Outstandings", "STATEMENT:GROUP_OUTSTANDINGS"),
                MenuNode.leaf('A', "Ageing Analysis", "STATEMENT:AGEING"),
                MenuNode.leaf('C', "Cost Centre Summary", "STATEMENT:COST_CENTRES"),
                MenuNode.leaf('T', "Statistics", "STATEMENT:STATISTICS")
            )),
            MenuNode.branch('I', "Inventory Books", List.of(
                MenuNode.leaf('I', "Stock Item Monthly Summary", "INV_BOOK:ITEM_MONTHLY"),
                MenuNode.leaf('G', "Stock Group Summary", "INV_BOOK:GROUP_SUMMARY"),
                MenuNode.leaf('T', "Stock Transfers Register", "INV_BOOK:STOCK_TRANSFERS"),
                MenuNode.leaf('P', "Physical Stock Register", "INV_BOOK:PHYSICAL_STOCK"),
                MenuNode.leaf('M', "Movement Analysis", "INV_BOOK:MOVEMENT_ANALYSIS"),
                MenuNode.leaf('B', "Batch & Expiry Ageing", "INV_BOOK:BATCH_AGEING"),
                MenuNode.leaf('S', "Sales Order Outstandings", "INV_BOOK:SALES_ORDERS"),
                MenuNode.leaf('U', "Purchase Order Outstandings", "INV_BOOK:PURCHASE_ORDERS"),
                MenuNode.leaf('R', "Sales Bills Pending", "INV_BOOK:SALES_BILLS_PENDING"),
                MenuNode.leaf('E', "Purchase Bills Pending", "INV_BOOK:PURCHASE_BILLS_PENDING")
            )),
            MenuNode.branch('E', "Statements of Inventory", List.of(
                MenuNode.leaf('G', "Godown / Location Summary", "INV_STMT:GODOWN_SUMMARY"),
                MenuNode.leaf('C', "Stock Category Summary", "INV_STMT:CATEGORY_SUMMARY"),
                MenuNode.leaf('Q', "Stock Query", "INV_STMT:STOCK_QUERY"),
                MenuNode.leaf('B', "BOM Cost Estimation", "INV_STMT:BOM_ESTIMATION")
            )),
            MenuNode.branch('O', "Statutory Reports", statutoryReportsChildren),
            MenuNode.branch('X', "Exception Reports", List.of(
                MenuNode.leaf('S', "Negative Stock", "EXCEPTION:NEGATIVE_STOCK"),
                MenuNode.leaf('L', "Negative Ledgers", "EXCEPTION:NEGATIVE_LEDGERS"),
                MenuNode.leaf('R', "Overdue Receivables", "EXCEPTION:OVERDUE_RECEIVABLES"),
                MenuNode.leaf('P', "Overdue Payables", "EXCEPTION:OVERDUE_PAYABLES"),
                MenuNode.leaf('O', "Optional Vouchers", "EXCEPTION:OPTIONAL_VOUCHERS"),
                MenuNode.leaf('C', "Cancelled Vouchers", "EXCEPTION:CANCELLED_VOUCHERS"),
                MenuNode.leaf('T', "Post-Dated Vouchers", "EXCEPTION:POST_DATED_VOUCHERS"),
                MenuNode.leaf('M', "Memorandum Vouchers", "EXCEPTION:MEMORANDUM_VOUCHERS"),
                MenuNode.leaf('J', "Reversing Journals", "EXCEPTION:REVERSING_JOURNALS"),
                MenuNode.leaf('A', "Voucher Approval Queue", "EXCEPTION:APPROVAL_QUEUE")
            )),
            MenuNode.branch('V', "Analysis & Verification", buildAuditVerificationChildren(includeSuperAdminVault))
        );

        List<MenuNode> chartOfAccountsChildren = new ArrayList<>();
        chartOfAccountsChildren.add(MenuNode.leaf('T', "Chart of Accounts Tree Explorer", "MASTER:COA_TREE"));
        chartOfAccountsChildren.addAll(exploreChildren);

        return List.of(
            MenuNode.branch('C', "Create", createChildren),
            MenuNode.branch('A', "Alter", alterChildren),
            MenuNode.branch('H', "Chart of Accounts", List.copyOf(chartOfAccountsChildren)),
            MenuNode.leaf('V', "Vouchers", MoneyCraftDesktopFrame.VIEW_VOUCHER_ENTRY),
            MenuNode.leaf('K', "Day Book", MoneyCraftDesktopFrame.VIEW_DAY_BOOK),
            MenuNode.branch('N', "Banking", List.of(
                MenuNode.leaf('B', "Bank Reconciliation (Auto / Manual BRS)", "BANKING:BRS"),
                MenuNode.branch('C', "Cheque Register & Printing", List.of(
                    MenuNode.leaf('R', "Cheque Register (7 Status Buckets)", "BANKING:CHEQUE_REGISTER"),
                    MenuNode.leaf('P', "Cheque Printing (CTS-2010 A/c Payee PDF)", "BANKING:CHEQUE_PRINT")
                )),
                MenuNode.leaf('D', "Deposit Slips (Cash & Cheque)", "BANKING:DEPOSIT_SLIP"),
                MenuNode.leaf('P', "Post-Dated Summary (Projected Bank Balance)", "BANKING:POST_DATED"),
                MenuNode.leaf('O', "OCR Document Staging Queue", "BANKING:OCR_STAGING"),
                MenuNode.leaf('Y', "Payroll & Employees", "BANKING:PAYROLL")
            )),
            MenuNode.branch('M', "Import & Exchange", List.of(
                MenuNode.leaf('S', "Guided Spreadsheet Import (.xlsx/.ods/.csv)", "EXCHANGE:SPREADSHEET"),
                MenuNode.leaf('L', "Migrate Legacy .1800 Snapshot", "EXCHANGE:LEGACY_1800"),
                MenuNode.leaf('X', "XML / JSONEx Import & Export", "EXCHANGE:XML_JSONEX"),
                MenuNode.leaf('T', "Mapping Templates", "EXCHANGE:TEMPLATES"),
                MenuNode.leaf('E', "Import Exceptions Queue", "EXCHANGE:EXCEPTIONS"),
                MenuNode.leaf('R', "Branch Sync Rules", "EXCHANGE:SYNC_RULES")
            )),
            MenuNode.leaf('E', "Extension & TDL Workbench", "EXTENSION:WORKBENCH"),
            MenuNode.leaf('B', "Balance Sheet", "REPORT:BALANCE_SHEET"),
            MenuNode.leaf('P', "Profit & Loss A/c", "REPORT:PROFIT_AND_LOSS"),
            MenuNode.leaf('S', "Stock Summary", "REPORT:STOCK_SUMMARY"),
            MenuNode.leaf('R', "Ratio Analysis", "REPORT:RATIO_ANALYSIS"),
            MenuNode.branch('D', "Display More Reports", displayMoreChildren),
            MenuNode.branch('O', "Statutory Reports", statutoryReportsChildren)
        );
    }

    private static List<MenuNode> buildAuditVerificationChildren(boolean includeSuperAdminVault) {
        List<MenuNode> auditNodes = new ArrayList<>();
        auditNodes.add(MenuNode.leaf('E', "MCA Edit Log Explorer (All 18 Types)", "AUDIT:EDIT_LOG"));
        auditNodes.add(MenuNode.leaf('H', "MC-AUDIT-2 Hash-Chain Verification", "AUDIT:HASH_CHAIN"));
        auditNodes.add(MenuNode.leaf('Q', "Quarantine & Forensic Audit Events", "AUDIT:QUARANTINE"));
        auditNodes.add(MenuNode.leaf('O', "Trial Balance Opening Difference Check", "AUDIT:OPENING_DIFF"));
        auditNodes.add(MenuNode.leaf('D', "Verify & Repair Company Data", "DATA:VERIFY"));
        auditNodes.add(MenuNode.leaf('L', "Fiscal Years & Period Locks", "ADMIN:PERIOD_LOCKS"));
        auditNodes.add(MenuNode.leaf('U', "Users, Roles & Security Console", "ADMIN:CONSOLE"));
        if (includeSuperAdminVault) {
            auditNodes.add(MenuNode.leaf('V', "Connected Portals & Banking Vault (SUPER_ADMIN)", "AUDIT:GOV_INTEGRATIONS"));
        }
        return List.copyOf(auditNodes);
    }

    public record MenuNode(
        char mnemonic,
        String label,
        String targetActionId,
        List<MenuNode> children
    ) {
        public MenuNode {
            Objects.requireNonNull(label, "label must not be null");
            children = children == null ? List.of() : List.copyOf(children);
        }

        public static MenuNode branch(char mnemonic, String label, List<MenuNode> children) {
            return new MenuNode(mnemonic, label, null, children);
        }

        public static MenuNode leaf(char mnemonic, String label, String targetActionId) {
            return new MenuNode(mnemonic, label, Objects.requireNonNull(targetActionId), List.of());
        }
    }

    public record DrillOutcome(
        boolean drilledIntoSubmenu,
        String leafTargetActionId,
        String breadcrumb
    ) {
    }

    private record MenuLevelFrame(
        String title,
        List<MenuNode> items,
        int parentSelectedIndex
    ) {
    }
}
