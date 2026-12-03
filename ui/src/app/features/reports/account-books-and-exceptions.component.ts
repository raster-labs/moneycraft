import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  HostListener,
  OnInit,
  computed,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { isEditableTextElement } from '../../core/keyboard/collision-guard';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { InventoryStore } from '../inventory/inventory.store';
import { ChartOfAccountsStore } from '../masters/chart-of-accounts.store';
import {
  BasisOfValuesModalComponent,
  SwitchTargetModalComponent,
} from './report-analytics-modals.component';
import {
  ReportBasisSettings,
  SwitchTargetOption,
  exactSubtractStrings,
  exactSumStrings,
  parseReportDrillRoute,
} from './report-analytics.models';
import {
  AccountBookMonthlySummaryDto,
  AccountBookReportDto,
  AccountBookRowDto,
  AccountBookType,
  ExceptionReportDto,
  ExceptionReportRowDto,
  ExceptionReportType,
  PrintableReportType,
  ReportRoundingScale,
  StatisticsMasterRowDto,
  StatisticsReportDto,
  StatisticsVoucherTypeRowDto,
  StockQueryReportDto,
  TallyLevel3WorkbenchMode,
} from './reports.models';
import { ReportsService } from './reports.service';

const BOOK_TYPE_OPTIONS: readonly { readonly value: AccountBookType; readonly label: string }[] = [
  { value: 'CASH_BANK_SUMMARY', label: 'Cash / Bank Book(s)' },
  { value: 'GROUP_SUMMARY', label: 'Group Summary' },
  { value: 'GROUP_VOUCHERS', label: 'Group Vouchers' },
  { value: 'LEDGER_VOUCHERS', label: 'Ledger Vouchers' },
  { value: 'SALES_REGISTER', label: 'Sales Register' },
  { value: 'PURCHASE_REGISTER', label: 'Purchase Register' },
  { value: 'JOURNAL_REGISTER', label: 'Journal Register' },
  { value: 'CONTRA_REGISTER', label: 'Contra Register' },
  { value: 'PAYMENT_REGISTER', label: 'Payment Register' },
  { value: 'RECEIPT_REGISTER', label: 'Receipt Register' },
  { value: 'DEBIT_NOTE_REGISTER', label: 'Debit Note Register' },
  { value: 'CREDIT_NOTE_REGISTER', label: 'Credit Note Register' },
];

const REGISTER_BOOK_TYPES = new Set<AccountBookType>([
  'SALES_REGISTER',
  'PURCHASE_REGISTER',
  'JOURNAL_REGISTER',
  'CONTRA_REGISTER',
  'PAYMENT_REGISTER',
  'RECEIPT_REGISTER',
  'DEBIT_NOTE_REGISTER',
  'CREDIT_NOTE_REGISTER',
]);

const EXCEPTION_TYPE_OPTIONS: readonly {
  readonly value: ExceptionReportType;
  readonly label: string;
}[] = [
  { value: 'NEGATIVE_STOCK', label: 'Negative Stock' },
  { value: 'NEGATIVE_LEDGERS', label: 'Negative Ledgers' },
  { value: 'OVERDUE_RECEIVABLES', label: 'Overdue Receivables' },
  { value: 'OVERDUE_PAYABLES', label: 'Overdue Payables' },
  { value: 'OPTIONAL_VOUCHERS', label: 'Optional Vouchers' },
  { value: 'CANCELLED_VOUCHERS', label: 'Cancelled Vouchers' },
  { value: 'POST_DATED_VOUCHERS', label: 'Post-Dated Vouchers' },
  { value: 'MEMORANDUM_VOUCHERS', label: 'Memorandum Vouchers' },
  { value: 'REVERSING_JOURNALS', label: 'Reversing Journals' },
  { value: 'APPROVAL_QUEUE', label: 'Maker-Checker Approval Queue' },
];

export type AccountBookViewMode = 'MONTHLY' | 'VOUCHERS';

export interface FlatAccountBookRow {
  readonly row: AccountBookRowDto;
  readonly depth: number;
  readonly hasChildren: boolean;
  readonly isExpanded: boolean;
  readonly parentId: string | null;
}

interface AccountBookDrillFrame {
  readonly label: string;
  readonly bookType: AccountBookType;
  readonly selectedGroupId: string;
  readonly selectedLedgerId: string;
  readonly selectedLedgerLabel: string | null;
  readonly fromDate: string;
  readonly toDate: string;
  readonly accountBookView: AccountBookViewMode;
  readonly selectedIndex: number;
  readonly selectedMonthIndex: number;
  readonly columnarMode: boolean;
}

interface AccountBooksSavedState {
  readonly mode: TallyLevel3WorkbenchMode;
  readonly bookType: AccountBookType;
  readonly selectedGroupId: string;
  readonly selectedLedgerId: string;
  readonly selectedLedgerLabel: string | null;
  readonly fromDate: string;
  readonly toDate: string;
  readonly accountBookView: AccountBookViewMode;
  readonly selectedIndex: number;
  readonly selectedMonthIndex: number;
  readonly columnarMode: boolean;
  readonly drillStack: readonly AccountBookDrillFrame[];
}

@Component({
  selector: 'mc-account-books-and-exceptions',
  standalone: true,
  imports: [
    FormsModule,
    CodeBadgeComponent,
    IndianCurrencyPipe,
    ReportOutputModalComponent,
    SemanticIconComponent,
    BasisOfValuesModalComponent,
    SwitchTargetModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mc-l3-shell" data-testid="level3-reports-workbench">
      <header class="mc-card mc-l3-header">
        <div>
          <div class="mc-l3-title-row">
            <h1 class="mc-l3-title" data-testid="level3-report-title">{{ headingTitle() }}</h1>
            <mc-code-badge [code]="fromDate() + ' .. ' + toDate()" />
            @if (mode() === 'ACCOUNT_BOOKS' && accountBookView() === 'MONTHLY') {
              <span class="mc-badge mc-badge-teal" data-testid="l3-monthly-badge">
                Monthly Summary (F6)
              </span>
            }
            @if (mode() === 'ACCOUNT_BOOKS' && columnarMode()) {
              <span class="mc-badge mc-badge-teal" data-testid="l3-columnar-badge">
                Columnar (F8)
              </span>
            }
            @if (roundingScale() !== 'UNITS' && roundingScale() !== 'ACTUAL') {
              <span class="mc-badge mc-badge-slate">{{ roundingScale() }}</span>
            }
            @if (selectedRowKeys().size > 0) {
              <span class="mc-badge mc-badge-teal" data-testid="l3-selected-count">
                {{ selectedRowKeys().size }} Selected (Space)
              </span>
            }
            @if (removedRowIds().length > 0) {
              <span class="mc-badge mc-badge-slate" data-testid="l3-hidden-count">
                {{ removedRowIds().length }} Hidden (Alt+U / Ctrl+U)
              </span>
            }
          </div>
          <p class="mc-l3-subtitle">
            Display More Reports &bull; F4 = Switch Target &bull; F6 = Monthly Summary &bull;
            F8 = Columnar &bull; Shift+Enter = Explode Row &bull; Space = Select &bull;
            Alt+R/U/Ctrl+U &bull; Ctrl+B = Basis &bull; Ctrl+P = Print/PDF
          </p>
        </div>

        <div class="mc-l3-toolbar">
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="mode() === 'ACCOUNT_BOOKS'"
            data-testid="l3-tab-account-books"
            (click)="switchMode('ACCOUNT_BOOKS')"
          >
            Account Books
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="mode() === 'EXCEPTIONS'"
            data-testid="l3-tab-exceptions"
            (click)="switchMode('EXCEPTIONS')"
          >
            Exception Reports
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="mode() === 'STATISTICS'"
            data-testid="l3-tab-statistics"
            (click)="switchMode('STATISTICS')"
          >
            Statistics
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="mode() === 'STOCK_QUERY'"
            data-testid="l3-tab-stock-query"
            (click)="switchMode('STOCK_QUERY')"
          >
            Stock Query
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="l3-period-btn"
            (click)="openPeriodDialog()"
          >
            <mc-icon name="calendar" [size]="16" />
            <span>Period (F2)</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="l3-basis-btn"
            (click)="basisModalOpen.set(true)"
          >
            <span>Basis (Ctrl+B)</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="l3-output-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="print" [size]="16" />
            <span>Output (Ctrl+P)</span>
          </button>
        </div>
      </header>

      <!-- Drill Breadcrumb Bar -->
      @if (mode() === 'ACCOUNT_BOOKS' && accountBookDrillStack().length > 0) {
        <div class="mc-card mc-l3-breadcrumb" data-testid="l3-drill-breadcrumb">
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="l3-drill-back-btn"
            (click)="popDrillStack()"
          >
            &larr; Back (Esc)
          </button>
          <span class="mc-l3-crumb-trail">
            @for (crumb of accountBookDrillStack(); track $index) {
              <span>{{ crumb.label }}</span>
              <span class="mc-l3-crumb-sep">&rsaquo;</span>
            }
            <strong>{{ headingTitle() }}</strong>
          </span>
        </div>
      }

      <!-- Sub-Selector Bar -->
      <section class="mc-card mc-l3-filter-bar">
        @if (mode() === 'ACCOUNT_BOOKS') {
          <div class="mc-l3-filter-group">
            <label class="mc-field-label" for="mc-l3-book-select">Book / Register</label>
            <select
              id="mc-l3-book-select"
              class="mc-select"
              data-testid="l3-book-type-select"
              [ngModel]="bookType()"
              (ngModelChange)="onBookTypeChange($event)"
            >
              @for (opt of bookOptions; track opt.value) {
                <option [value]="opt.value">{{ opt.label }}</option>
              }
            </select>
          </div>
          @if (bookType() === 'GROUP_SUMMARY' || bookType() === 'GROUP_VOUCHERS') {
            <div class="mc-l3-filter-group">
              <label class="mc-field-label" for="mc-l3-grp-select">Account Group</label>
              <select
                id="mc-l3-grp-select"
                class="mc-select"
                [ngModel]="selectedGroupId()"
                (ngModelChange)="onGroupChange($event)"
              >
                <option value="">All Primary Groups</option>
                @for (grp of coaStore.groups(); track grp.id) {
                  <option [value]="grp.id">{{ grp.name }}</option>
                }
              </select>
            </div>
          }
          @if (bookType() === 'LEDGER_VOUCHERS') {
            <div class="mc-l3-filter-group">
              <label class="mc-field-label" for="mc-l3-ldg-select">Ledger Account</label>
              <select
                id="mc-l3-ldg-select"
                class="mc-select"
                [ngModel]="selectedLedgerId()"
                (ngModelChange)="onLedgerChange($event)"
              >
                <option value="">Default Ledger</option>
                @for (ldg of coaStore.ledgers(); track ldg.id) {
                  <option [value]="ldg.id">{{ ldg.name }}</option>
                }
              </select>
            </div>
          }
          <div class="mc-l3-filter-actions">
            <button
              type="button"
              class="mc-btn"
              data-testid="l3-switch-target-btn"
              (click)="openSwitchTargetModal()"
            >
              Switch Target (F4)
            </button>
            <button
              type="button"
              class="mc-btn"
              [class.mc-btn-primary]="accountBookView() === 'MONTHLY'"
              data-testid="l3-monthly-toggle-btn"
              (click)="toggleMonthlySummaryView()"
            >
              {{ accountBookView() === 'MONTHLY' ? 'Voucher List (F6)' : 'Monthly Summary (F6)' }}
            </button>
            @if (isRegisterBookType()) {
              <button
                type="button"
                class="mc-btn"
                [class.mc-btn-primary]="columnarMode()"
                data-testid="l3-columnar-toggle-btn"
                (click)="toggleColumnarMode()"
              >
                {{ columnarMode() ? 'Standard Register (F8)' : 'Columnar (F8)' }}
              </button>
            }
          </div>
        } @else if (mode() === 'EXCEPTIONS') {
          <div class="mc-l3-filter-group">
            <label class="mc-field-label" for="mc-l3-exc-select">Exception View</label>
            <select
              id="mc-l3-exc-select"
              class="mc-select"
              data-testid="l3-exception-type-select"
              [ngModel]="exceptionType()"
              (ngModelChange)="onExceptionTypeChange($event)"
            >
              @for (opt of exceptionOptions; track opt.value) {
                <option [value]="opt.value">{{ opt.label }}</option>
              }
            </select>
          </div>
        } @else if (mode() === 'STOCK_QUERY') {
          <div class="mc-l3-filter-group">
            <label class="mc-field-label" for="mc-l3-item-select">
              Stock Item (360° Query &bull; F4 to Switch)
            </label>
            <select
              #stockItemSelect
              id="mc-l3-item-select"
              class="mc-select"
              data-testid="l3-stock-item-select"
              [ngModel]="selectedStockItemId()"
              (ngModelChange)="onStockItemChange($event)"
            >
              @for (it of inventoryStore.stockItems(); track it.id) {
                <option [value]="it.id">{{ it.name }} ({{ it.baseUomSymbol }})</option>
              }
            </select>
          </div>
        }

        <div class="mc-l3-filter-actions">
          <button type="button" class="mc-btn" (click)="reload()">
            <mc-icon name="refresh" [size]="16" />
            <span>Refresh</span>
          </button>
        </div>
      </section>

      @if (errorBanner(); as err) {
        <div class="mc-status-banner mc-status-error" role="alert">
          <mc-icon name="error" [size]="20" />
          <span>{{ err }}</span>
        </div>
      }

      @if (statusBanner(); as msg) {
        <div class="mc-status-banner mc-status-ok" role="status">{{ msg }}</div>
      }

      <!-- 1. ACCOUNT BOOKS VIEW -->
      @if (mode() === 'ACCOUNT_BOOKS') {
        <section class="mc-card mc-l3-card" aria-label="Account Books and Registers">
          @if (accountBookReport(); as ab) {
            <!-- Dedicated Monthly Summary View (F6 or Ledger Drill-Down) -->
            @if (accountBookView() === 'MONTHLY') {
              <div class="mc-l3-subhead">
                <span>
                  Monthly Summary — {{ ab.ledgerName || ab.groupName || headingTitle() }}
                  (Arrow Up/Down + Enter to Drill Into Month Vouchers)
                </span>
                <span>{{ ab.monthlySummary.length }} Months</span>
              </div>
              <div class="mc-l3-table-wrap">
                <table class="mc-l3-table" data-testid="l3-monthly-summary-table">
                  <thead>
                    <tr>
                      <th scope="col">Month</th>
                      <th scope="col" class="mc-col-amt">Vouchers</th>
                      <th scope="col" class="mc-col-amt">Debit</th>
                      <th scope="col" class="mc-col-amt">Credit</th>
                      <th scope="col" class="mc-col-amt">Closing Balance</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (m of ab.monthlySummary; track m.monthLabel + m.fromDate; let mIdx = $index) {
                      <tr
                        class="mc-l3-clickable"
                        [class.mc-l3-row-selected]="mIdx === selectedMonthIndex()"
                        [attr.data-testid]="'l3-month-row-' + mIdx"
                        (click)="selectedMonthIndex.set(mIdx)"
                        (dblclick)="drillIntoMonth(m)"
                      >
                        <td><strong>{{ m.monthLabel }}</strong></td>
                        <td class="mc-amount mc-col-amt">{{ m.voucherCount }}</td>
                        <td class="mc-amount mc-col-amt">
                          {{ m.debitAmount | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                        <td class="mc-amount mc-col-amt">
                          {{ m.creditAmount | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                        <td class="mc-amount mc-col-amt">
                          {{ m.closingBalance | mcIndianCurrency: companyContext.currencyScale() }}
                          @if (m.closingSide) {
                            <span class="mc-side-tag">{{ m.closingSide }}</span>
                          }
                        </td>
                      </tr>
                    } @empty {
                      <tr>
                        <td colspan="5" class="mc-empty-records">No monthly periods available</td>
                      </tr>
                    }
                  </tbody>
                  <tfoot>
                    <tr class="mc-l3-total-row">
                      <td><strong>Total</strong></td>
                      <td class="mc-amount mc-col-amt">{{ ab.voucherCount ?? ab.rows.length }}</td>
                      <td class="mc-amount mc-col-amt">
                        {{ ab.totalDebit | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-amount mc-col-amt">
                        {{ ab.totalCredit | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-amount mc-col-amt">
                        {{ ab.closingBalance | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            } @else {
              <!-- Inline Monthly Strip (when detailedMode is active & monthlySummary exists) -->
              @if (ab.monthlySummary.length > 0 && detailedMode()) {
                <div class="mc-l3-subhead">
                  <span>Monthly Turnover Summary (Click Month to Scope Vouchers, F6 for Full Monthly View)</span>
                  <span>{{ ab.monthlySummary.length }} Months</span>
                </div>
                <div class="mc-l3-table-wrap">
                  <table class="mc-l3-table">
                    <thead>
                      <tr>
                        <th scope="col">Month</th>
                        <th scope="col" class="mc-col-amt">Vouchers</th>
                        <th scope="col" class="mc-col-amt">Debit</th>
                        <th scope="col" class="mc-col-amt">Credit</th>
                        <th scope="col" class="mc-col-amt">Closing</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (m of ab.monthlySummary; track m.monthLabel + m.fromDate) {
                        <tr class="mc-l3-clickable" (click)="drillIntoMonth(m)">
                          <td>{{ m.monthLabel }}</td>
                          <td class="mc-amount mc-col-amt">{{ m.voucherCount }}</td>
                          <td class="mc-amount mc-col-amt">
                            {{ m.debitAmount | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                          <td class="mc-amount mc-col-amt">
                            {{ m.creditAmount | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                          <td class="mc-amount mc-col-amt">
                            {{ m.closingBalance | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }

              <!-- Main Account Book / Register / Columnar Table -->
              <div class="mc-l3-table-wrap">
                <table class="mc-l3-table" data-testid="l3-account-books-table">
                  <thead>
                    <tr>
                      <th scope="col">Date</th>
                      <th scope="col">Particulars</th>
                      <th scope="col">Voucher Type</th>
                      <th scope="col">Vch No.</th>
                      @if (columnarMode() && (ab.columnHeaders?.length ?? 0) > 0) {
                        <th scope="col">GSTIN / Ref</th>
                        @for (colHdr of ab.columnHeaders ?? []; track colHdr) {
                          <th
                            scope="col"
                            class="mc-col-amt"
                            [attr.data-testid]="'l3-col-hdr-' + colHdr"
                          >
                            {{ colHdr }}
                          </th>
                        }
                      }
                      <th scope="col" class="mc-col-amt">Debit</th>
                      <th scope="col" class="mc-col-amt">Credit</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (flat of visibleFlatAccountBookRows(); track flat.row.id + '-' + flat.depth; let idx = $index) {
                      <tr
                        class="mc-l3-clickable"
                        [class.mc-l3-row-selected]="idx === selectedIndex()"
                        [class.mc-l3-row-marked]="selectedRowKeys().has(flat.row.id)"
                        [class.mc-l3-row-child]="flat.depth > 0"
                        [attr.data-testid]="'l3-ab-row-' + idx"
                        (click)="selectedIndex.set(idx)"
                        (dblclick)="drillAccountBookRow(flat.row)"
                      >
                        <td class="mc-code">{{ flat.row.rowDate || '—' }}</td>
                        <td
                          [class.mc-l3-depth-1]="flat.depth === 1"
                          [class.mc-l3-depth-2]="flat.depth === 2"
                          [class.mc-l3-depth-3]="flat.depth >= 3"
                        >
                          @if (flat.hasChildren) {
                            <button
                              type="button"
                              class="mc-l3-tree-toggle"
                              [attr.aria-expanded]="flat.isExpanded"
                              (click)="toggleExplodeRow(flat.row.id); $event.stopPropagation()"
                            >
                              {{ flat.isExpanded ? '▾' : '▸' }}
                            </button>
                          }
                          <span [class.mc-l3-parent-name]="flat.hasChildren">{{ flat.row.particulars }}</span>
                        </td>
                        <td>{{ flat.row.voucherTypeName }}</td>
                        <td class="mc-code">{{ flat.row.voucherNumber || '—' }}</td>
                        @if (columnarMode() && (ab.columnHeaders?.length ?? 0) > 0) {
                          <td class="mc-code">
                            {{ flat.row.partyGstin || flat.row.supplierInvoiceNo || '—' }}
                          </td>
                          @for (colHdr of ab.columnHeaders ?? []; track colHdr) {
                            <td class="mc-amount mc-col-amt">
                              {{ (flat.row.columnAmounts?.[colHdr] ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                            </td>
                          }
                        }
                        <td class="mc-amount mc-col-amt">
                          {{ flat.row.debitAmount | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                        <td class="mc-amount mc-col-amt">
                          {{ flat.row.creditAmount | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                      </tr>
                    } @empty {
                      <tr>
                        <td
                          [attr.colspan]="columnarMode() ? 7 + (ab.columnHeaders?.length ?? 0) : 6"
                          class="mc-empty-records"
                        >
                          No matching records
                        </td>
                      </tr>
                    }
                  </tbody>
                  <tfoot>
                    <tr class="mc-l3-total-row">
                      <td [attr.colspan]="columnarMode() && (ab.columnHeaders?.length ?? 0) > 0 ? 5 : 4">
                        <strong>Total</strong>
                      </td>
                      @if (columnarMode() && (ab.columnHeaders?.length ?? 0) > 0) {
                        @for (colHdr of ab.columnHeaders ?? []; track colHdr) {
                          <td
                            class="mc-amount mc-col-amt"
                            [attr.data-testid]="'l3-col-tot-' + colHdr"
                          >
                            {{ (effectiveColumnTotals()[colHdr] ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        }
                      }
                      <td class="mc-amount mc-col-amt" data-testid="l3-ab-total-debit">
                        {{ effectiveAccountBookTotals().totalDebit | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-amount mc-col-amt" data-testid="l3-ab-total-credit">
                        {{ effectiveAccountBookTotals().totalCredit | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            }
          } @else {
            <div class="mc-empty-records">No matching records</div>
          }
        </section>
      }

      <!-- 2. EXCEPTION REPORTS VIEW -->
      @if (mode() === 'EXCEPTIONS') {
        <section class="mc-card mc-l3-card" aria-label="Exception Reports">
          <div class="mc-l3-table-wrap">
            <table class="mc-l3-table" data-testid="l3-exceptions-table">
              <thead>
                <tr>
                  <th scope="col">Date</th>
                  <th scope="col">Code / Vch No.</th>
                  <th scope="col">Particulars / Item / Ledger</th>
                  <th scope="col">Category</th>
                  <th scope="col" class="mc-col-amt">Qty</th>
                  <th scope="col" class="mc-col-amt">Amount</th>
                  <th scope="col">State</th>
                </tr>
              </thead>
              <tbody>
                @for (row of visibleExceptionRows(); track row.id; let idx = $index) {
                  <tr
                    class="mc-l3-clickable"
                    [class.mc-l3-row-selected]="idx === selectedIndex()"
                    [class.mc-l3-row-marked]="selectedRowKeys().has(row.id)"
                    [attr.data-testid]="'l3-exc-row-' + idx"
                    (click)="selectedIndex.set(idx)"
                    (dblclick)="drillExceptionRow(row)"
                  >
                    <td class="mc-code">{{ row.rowDate || '—' }}</td>
                    <td class="mc-code">{{ row.code || '—' }}</td>
                    <td>{{ row.name }}</td>
                    <td>{{ row.secondaryLabel }}</td>
                    <td class="mc-amount mc-col-amt">{{ row.quantity }}</td>
                    <td class="mc-amount mc-col-amt">
                      {{ row.amount | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                    <td><span class="mc-badge mc-badge-slate">{{ row.status }}</span></td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="7" class="mc-empty-records">No matching records</td>
                  </tr>
                }
              </tbody>
              @if (visibleExceptionRows().length > 0) {
                <tfoot>
                  <tr class="mc-l3-total-row">
                    <td colspan="5"><strong>Total ({{ visibleExceptionRows().length }} Exceptions)</strong></td>
                    <td class="mc-amount mc-col-amt" data-testid="l3-exc-total-amount">
                      {{ effectiveExceptionTotal() | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                    <td></td>
                  </tr>
                </tfoot>
              }
            </table>
          </div>
        </section>
      }

      <!-- 3. STATISTICS TWO-PANE VIEW -->
      @if (mode() === 'STATISTICS') {
        <div class="mc-l3-two-pane" data-testid="l3-statistics-panes">
          <section class="mc-card mc-l3-card" aria-label="Types of Vouchers Statistics">
            <div class="mc-l3-subhead">
              <span>Types of Vouchers (Enter to Open Register)</span>
              <span>
                Total: {{ statisticsReport()?.totalVouchers ?? 0 }}
                &bull; Post-Dated: <strong data-testid="stats-total-postdated">{{ statisticsReport()?.totalPostDatedVouchers ?? 0 }}</strong>
              </span>
            </div>
            <div class="mc-l3-table-wrap">
              <table class="mc-l3-table" data-testid="l3-statistics-vouchers-table">
                <thead>
                  <tr>
                    <th scope="col">Type of Voucher</th>
                    <th scope="col" class="mc-col-amt">Posted</th>
                    <th scope="col" class="mc-col-amt">Optional</th>
                    <th scope="col" class="mc-col-amt">Post-Dated</th>
                    <th scope="col" class="mc-col-amt">Cancelled</th>
                    <th scope="col" class="mc-col-amt">Total</th>
                  </tr>
                </thead>
                <tbody>
                  @for (v of statisticsReport()?.voucherTypeCounts ?? []; track v.voucherTypeName; let vIdx = $index) {
                    <tr
                      class="mc-l3-clickable"
                      [class.mc-l3-row-selected]="statsActivePane() === 'VOUCHERS' && vIdx === statsVoucherIndex()"
                      [attr.data-testid]="'stats-vch-row-' + vIdx"
                      (click)="selectStatsVoucher(vIdx)"
                      (dblclick)="drillStatisticsVoucherType(v)"
                    >
                      <td>{{ v.voucherTypeName }}</td>
                      <td class="mc-amount mc-col-amt">{{ v.postedCount }}</td>
                      <td class="mc-amount mc-col-amt">{{ v.optionalCount }}</td>
                      <td class="mc-amount mc-col-amt">{{ v.postDatedCount ?? 0 }}</td>
                      <td class="mc-amount mc-col-amt">{{ v.cancelledCount }}</td>
                      <td class="mc-amount mc-col-amt"><strong>{{ v.totalCount }}</strong></td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="6" class="mc-empty-records">No matching records</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>

          <section class="mc-card mc-l3-card" aria-label="Types of Accounts Statistics">
            <div class="mc-l3-subhead">
              <span>Types of Accounts &amp; Inventory Masters (Enter to Open Master List)</span>
              <span>Total: {{ statisticsReport()?.totalMasters ?? 0 }}</span>
            </div>
            <div class="mc-l3-table-wrap">
              <table class="mc-l3-table" data-testid="l3-statistics-masters-table">
                <thead>
                  <tr>
                    <th scope="col">Type of Master</th>
                    <th scope="col" class="mc-col-amt">Count</th>
                  </tr>
                </thead>
                <tbody>
                  @for (m of statisticsReport()?.masterCounts ?? []; track m.masterType; let mIdx = $index) {
                    <tr
                      class="mc-l3-clickable"
                      [class.mc-l3-row-selected]="statsActivePane() === 'MASTERS' && mIdx === statsMasterIndex()"
                      [attr.data-testid]="'stats-master-row-' + mIdx"
                      (click)="selectStatsMaster(mIdx)"
                      (dblclick)="drillStatisticsMaster(m)"
                    >
                      <td>{{ m.masterType }}</td>
                      <td class="mc-amount mc-col-amt"><strong>{{ m.count }}</strong></td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="2" class="mc-empty-records">No matching records</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        </div>
      }

      <!-- 4. STOCK QUERY 360° VIEW -->
      @if (mode() === 'STOCK_QUERY') {
        <section class="mc-card mc-l3-card" aria-label="Stock Query 360 View" data-testid="stock-query-360-section">
          @if (stockQueryReport(); as sq) {
            <div class="mc-l3-subhead">
              <span>
                {{ sq.stockItemName }} ({{ sq.uomSymbol }})
                @if (sq.partNo) {
                  &bull; Part: <span class="mc-code">{{ sq.partNo }}</span>
                }
                @if (sq.aliasCode) {
                  &bull; Alias: <span class="mc-code">{{ sq.aliasCode }}</span>
                }
              </span>
              <span class="mc-code">
                Costing: {{ sq.costingMethod }}
                @if (sq.marketValuationMethod) {
                  | Market: {{ sq.marketValuationMethod }}
                }
              </span>
            </div>

            <div class="mc-l3-meta-strip" data-testid="stock-query-master-meta">
              <div class="mc-l3-meta-pill">
                <span class="mc-field-label">Stock Group</span>
                <strong>{{ sq.stockGroupName ?? 'Primary' }}</strong>
              </div>
              <div class="mc-l3-meta-pill">
                <span class="mc-field-label">Stock Category</span>
                <strong>{{ sq.stockCategoryName ?? 'Not Applicable' }}</strong>
              </div>
              <div class="mc-l3-meta-pill">
                <span class="mc-field-label">HSN / SAC</span>
                <strong class="mc-code" data-testid="sq-hsn-code">{{ sq.hsnSacCode ?? '—' }}</strong>
              </div>
              <div class="mc-l3-meta-pill">
                <span class="mc-field-label">GST Rate</span>
                <strong class="mc-amount" data-testid="sq-gst-rate">
                  {{ sq.gstRatePct ? sq.gstRatePct + '%' : '—' }}
                </strong>
              </div>
              <div class="mc-l3-meta-pill">
                <span class="mc-field-label">Standard Cost</span>
                <strong class="mc-amount" data-testid="sq-std-cost">
                  @if (sq.standardCost) {
                    {{ sq.standardCost | mcIndianCurrency: companyContext.currencyScale() }}
                  } @else {
                    —
                  }
                </strong>
              </div>
              <div class="mc-l3-meta-pill">
                <span class="mc-field-label">Standard Selling Price</span>
                <strong class="mc-amount" data-testid="sq-std-price">
                  @if (sq.standardSellingPrice) {
                    {{ sq.standardSellingPrice | mcIndianCurrency: companyContext.currencyScale() }}
                  } @else {
                    —
                  }
                </strong>
              </div>
              <div class="mc-l3-meta-pill">
                <span class="mc-field-label">NRV Unit Price</span>
                <strong class="mc-amount" data-testid="sq-nrv-price">
                  @if (sq.nrvUnitPrice) {
                    {{ sq.nrvUnitPrice | mcIndianCurrency: companyContext.currencyScale() }}
                  } @else {
                    —
                  }
                </strong>
              </div>
            </div>

            <div class="mc-l3-kpi-grid">
              <div class="mc-l3-kpi">
                <span class="mc-field-label">Opening Balance</span>
                <strong class="mc-amount">
                  {{ sq.openingQty }} {{ sq.uomSymbol }} ({{ sq.openingValue | mcIndianCurrency: companyContext.currencyScale() }})
                </strong>
              </div>
              <div class="mc-l3-kpi">
                <span class="mc-field-label">Total Inwards</span>
                <strong class="mc-amount">
                  {{ sq.inwardQty }} {{ sq.uomSymbol }} ({{ sq.inwardValue | mcIndianCurrency: companyContext.currencyScale() }})
                </strong>
              </div>
              <div class="mc-l3-kpi">
                <span class="mc-field-label">Total Outwards</span>
                <strong class="mc-amount">
                  {{ sq.outwardQty }} {{ sq.uomSymbol }} ({{ sq.outwardValue | mcIndianCurrency: companyContext.currencyScale() }})
                </strong>
              </div>
              <div class="mc-l3-kpi">
                <span class="mc-field-label">Closing Balance</span>
                <strong class="mc-amount" data-testid="sq-closing-balance">
                  {{ sq.closingQty }} {{ sq.uomSymbol }} ({{ sq.closingValue | mcIndianCurrency: companyContext.currencyScale() }})
                </strong>
                @if (sq.closingRate) {
                  <span class="mc-l3-kpi-sub">
                    Rate: <span class="mc-amount">{{ sq.closingRate | mcIndianCurrency: companyContext.currencyScale() }}</span>
                  </span>
                }
              </div>
              <div class="mc-l3-kpi" data-testid="sq-atp-card">
                <span class="mc-field-label">Available-to-Promise (ATP)</span>
                <strong class="mc-amount" data-testid="sq-atp-qty">
                  {{ sq.availableToPromiseQty ?? sq.closingQty }} {{ sq.uomSymbol }}
                </strong>
                <span class="mc-l3-kpi-sub">
                  Pending PO: <strong class="mc-amount">{{ sq.pendingPurchaseOrderQty ?? '0' }}</strong>
                  &bull; Pending SO: <strong class="mc-amount">{{ sq.pendingSalesOrderQty ?? '0' }}</strong>
                </span>
              </div>
              <div class="mc-l3-kpi" data-testid="sq-last-purchase-card">
                <span class="mc-field-label">Last Purchase</span>
                <span>
                  <strong>{{ sq.lastPurchase?.partyName ?? sq.lastPurchaseParty }}</strong>
                  @if (sq.lastPurchase?.voucherDate ?? sq.lastPurchaseDate; as pDate) {
                    <span class="mc-code"> ({{ pDate }})</span>
                  }
                </span>
                <span class="mc-l3-kpi-sub">
                  @if (sq.lastPurchase?.quantity ?? sq.lastPurchaseQty; as pQty) {
                    Qty: <span class="mc-amount">{{ pQty }} {{ sq.uomSymbol }}</span> &bull;
                  }
                  Rate: <span class="mc-amount">{{ (sq.lastPurchase?.rate ?? sq.lastPurchaseRate) | mcIndianCurrency: companyContext.currencyScale() }}</span>
                  @if (sq.lastPurchase?.voucherId; as pVchId) {
                    <button
                      type="button"
                      class="mc-l3-inline-link"
                      data-testid="sq-last-purchase-drill"
                      (click)="openVoucherIfPresent(pVchId)"
                    >
                      Open Vch
                    </button>
                  }
                </span>
              </div>
              <div class="mc-l3-kpi" data-testid="sq-last-sale-card">
                <span class="mc-field-label">Last Sale</span>
                <span>
                  <strong>{{ sq.lastSale?.partyName ?? sq.lastSaleParty ?? sq.lastSalesParty }}</strong>
                  @if (sq.lastSale?.voucherDate ?? sq.lastSaleDate ?? sq.lastSalesDate; as sDate) {
                    <span class="mc-code"> ({{ sDate }})</span>
                  }
                </span>
                <span class="mc-l3-kpi-sub">
                  @if (sq.lastSale?.quantity ?? sq.lastSaleQty ?? sq.lastSalesQty; as sQty) {
                    Qty: <span class="mc-amount">{{ sQty }} {{ sq.uomSymbol }}</span> &bull;
                  }
                  Rate: <span class="mc-amount">{{ (sq.lastSale?.rate ?? sq.lastSaleRate ?? sq.lastSalesRate) | mcIndianCurrency: companyContext.currencyScale() }}</span>
                  @if (sq.lastSale?.voucherId; as sVchId) {
                    <button
                      type="button"
                      class="mc-l3-inline-link"
                      data-testid="sq-last-sale-drill"
                      (click)="openVoucherIfPresent(sVchId)"
                    >
                      Open Vch
                    </button>
                  }
                </span>
              </div>
            </div>

            <div class="mc-l3-section-label">Godown &amp; Batch Breakup</div>
            <div class="mc-l3-table-wrap">
              <table class="mc-l3-table" data-testid="sq-godown-batch-table">
                <thead>
                  <tr>
                    <th scope="col">Godown / Location</th>
                    <th scope="col">Batch / Lot</th>
                    <th scope="col">Mfg Date</th>
                    <th scope="col">Expiry Date</th>
                    <th scope="col">Status</th>
                    <th scope="col" class="mc-col-amt">Closing Qty</th>
                    <th scope="col" class="mc-col-amt">Rate</th>
                    <th scope="col" class="mc-col-amt">Closing Value</th>
                  </tr>
                </thead>
                <tbody>
                  @for (gd of (sq.batchBreakup && sq.batchBreakup.length > 0 ? sq.batchBreakup : sq.godownBreakup); track gd.godownName + gd.batchName + $index) {
                    <tr>
                      <td>{{ gd.godownName }}</td>
                      <td class="mc-code">{{ gd.batchName }}</td>
                      <td class="mc-code">{{ gd.mfgDate ?? '—' }}</td>
                      <td class="mc-code">{{ gd.expiryDate ?? '—' }}</td>
                      <td>
                        @if (gd.expired) {
                          <span class="mc-badge mc-badge-danger">EXPIRED</span>
                        } @else {
                          <span class="mc-badge mc-badge-jade">Active</span>
                        }
                      </td>
                      <td class="mc-amount mc-col-amt">{{ gd.closingQty }}</td>
                      <td class="mc-amount mc-col-amt">
                        {{ (gd.closingRate ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-amt">
                        {{ gd.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="8" class="mc-empty-records">No matching records</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>

            <div class="mc-l3-two-pane mc-l3-sq-split">
              <div data-testid="sq-pending-sales-orders">
                <div class="mc-l3-section-label">
                  Pending Sales Orders ({{ sq.pendingSalesOrders?.length ?? 0 }})
                </div>
                <div class="mc-l3-table-wrap">
                  <table class="mc-l3-table">
                    <thead>
                      <tr>
                        <th scope="col">Order No.</th>
                        <th scope="col">Party</th>
                        <th scope="col">Due On</th>
                        <th scope="col" class="mc-col-amt">Pending Qty</th>
                        <th scope="col" class="mc-col-amt">Pending Value</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (so of sq.pendingSalesOrders ?? []; track so.orderNo + $index) {
                        <tr (click)="openVoucherIfPresent(so.orderVoucherId)" class="mc-l3-clickable">
                          <td class="mc-code">{{ so.orderNo }}</td>
                          <td>{{ so.partyName }}</td>
                          <td class="mc-code">{{ so.dueDate ?? so.orderDate }}</td>
                          <td class="mc-amount mc-col-amt">{{ so.pendingQty }}</td>
                          <td class="mc-amount mc-col-amt">
                            {{ so.pendingValue | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        </tr>
                      } @empty {
                        <tr>
                          <td colspan="5" class="mc-empty-records">No pending sales orders</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              </div>

              <div data-testid="sq-pending-purchase-orders">
                <div class="mc-l3-section-label">
                  Pending Purchase Orders ({{ sq.pendingPurchaseOrders?.length ?? 0 }})
                </div>
                <div class="mc-l3-table-wrap">
                  <table class="mc-l3-table">
                    <thead>
                      <tr>
                        <th scope="col">Order No.</th>
                        <th scope="col">Party</th>
                        <th scope="col">Due On</th>
                        <th scope="col" class="mc-col-amt">Pending Qty</th>
                        <th scope="col" class="mc-col-amt">Pending Value</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (po of sq.pendingPurchaseOrders ?? []; track po.orderNo + $index) {
                        <tr (click)="openVoucherIfPresent(po.orderVoucherId)" class="mc-l3-clickable">
                          <td class="mc-code">{{ po.orderNo }}</td>
                          <td>{{ po.partyName }}</td>
                          <td class="mc-code">{{ po.dueDate ?? po.orderDate }}</td>
                          <td class="mc-amount mc-col-amt">{{ po.pendingQty }}</td>
                          <td class="mc-amount mc-col-amt">
                            {{ po.pendingValue | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        </tr>
                      } @empty {
                        <tr>
                          <td colspan="5" class="mc-empty-records">No pending purchase orders</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              </div>
            </div>

            <div class="mc-l3-section-label">
              Items of Same Stock Category ({{ sq.sameCategoryAlternatives?.length ?? 0 }} — Click to Pivot)
            </div>
            <div class="mc-l3-table-wrap" data-testid="sq-alternatives-table">
              <table class="mc-l3-table">
                <thead>
                  <tr>
                    <th scope="col">Alternative Stock Item</th>
                    <th scope="col">Part / Alias</th>
                    <th scope="col" class="mc-col-amt">Closing Qty</th>
                    <th scope="col" class="mc-col-amt">Closing Rate</th>
                    <th scope="col" class="mc-col-amt">Std. Selling Price</th>
                  </tr>
                </thead>
                <tbody>
                  @for (alt of sq.sameCategoryAlternatives ?? []; track alt.stockItemId) {
                    <tr
                      class="mc-l3-clickable"
                      [attr.data-testid]="'sq-alt-row-' + alt.stockItemId"
                      (click)="onStockItemChange(alt.stockItemId)"
                    >
                      <td><strong>{{ alt.stockItemName }}</strong></td>
                      <td class="mc-code">{{ alt.partNo ?? alt.aliasCode ?? '—' }}</td>
                      <td class="mc-amount mc-col-amt">{{ alt.closingQty }} {{ alt.uomSymbol }}</td>
                      <td class="mc-amount mc-col-amt">
                        {{ alt.closingRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-amt">
                        @if (alt.standardSellingPrice) {
                          {{ alt.standardSellingPrice | mcIndianCurrency: companyContext.currencyScale() : true }}
                        } @else {
                          —
                        }
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="5" class="mc-empty-records">No alternative items in same category</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>

            <div class="mc-l3-section-label">
              Recent Stock Movements ({{ sq.movements?.length ?? 0 }} &bull; ArrowUp/Down + Enter to Open Voucher)
            </div>
            <div class="mc-l3-table-wrap" data-testid="sq-movements-table">
              <table class="mc-l3-table">
                <thead>
                  <tr>
                    <th scope="col">Date</th>
                    <th scope="col">Particulars</th>
                    <th scope="col">Vch Type</th>
                    <th scope="col">Vch No.</th>
                    <th scope="col">Direction</th>
                    <th scope="col" class="mc-col-amt">Quantity</th>
                    <th scope="col" class="mc-col-amt">Rate</th>
                    <th scope="col" class="mc-col-amt">Value</th>
                  </tr>
                </thead>
                <tbody>
                  @for (mv of sq.movements ?? []; track mv.voucherId + mv.movementDirection + $index; let mIdx = $index) {
                    <tr
                      class="mc-l3-clickable"
                      [class.mc-l3-row-selected]="mIdx === selectedIndex()"
                      [attr.data-testid]="'sq-movement-row-' + mIdx"
                      (click)="selectedIndex.set(mIdx)"
                      (dblclick)="openVoucherIfPresent(mv.voucherId)"
                    >
                      <td class="mc-code">{{ mv.voucherDate }}</td>
                      <td>{{ mv.particulars }}</td>
                      <td>{{ mv.voucherTypeName }}</td>
                      <td class="mc-code">{{ mv.voucherNumber }}</td>
                      <td>
                        <span
                          class="mc-badge"
                          [class.mc-badge-jade]="mv.movementDirection === 'INWARD'"
                          [class.mc-badge-slate]="mv.movementDirection !== 'INWARD'"
                        >
                          {{ mv.movementDirection }}
                        </span>
                      </td>
                      <td class="mc-amount mc-col-amt">{{ mv.quantity }} {{ sq.uomSymbol }}</td>
                      <td class="mc-amount mc-col-amt">
                        {{ mv.rate | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-amt">
                        {{ mv.value | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="8" class="mc-empty-records">No stock movements in this period</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          } @else {
            <div class="mc-empty-records">No matching records</div>
          }
        </section>
      }

      @if (periodModalOpen()) {
        <div class="mc-modal-backdrop" role="dialog" aria-modal="true" aria-label="Change Report Period">
          <form class="mc-modal-dialog mc-l3-period-modal" (ngSubmit)="applyPeriod()">
            <div class="mc-modal-header">
              <span>Change Report Period</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="periodModalOpen.set(false)">
                <mc-icon name="close" [size]="16" />
                <span>Close</span>
              </button>
            </div>
            <div class="mc-modal-body mc-l3-period-fields">
              <div>
                <label class="mc-field-label" for="mc-l3-from">From</label>
                <input id="mc-l3-from" type="date" name="draftFrom" class="mc-input" [(ngModel)]="draftFrom" required />
              </div>
              <div>
                <label class="mc-field-label" for="mc-l3-to">To</label>
                <input id="mc-l3-to" type="date" name="draftTo" class="mc-input" [(ngModel)]="draftTo" required />
              </div>
            </div>
            <div class="mc-modal-footer">
              <button type="submit" class="mc-btn mc-btn-primary">
                <mc-icon name="calendar" [size]="16" />
                <span>Apply</span>
              </button>
            </div>
          </form>
        </div>
      }

      <mc-basis-of-values-modal
        [open]="basisModalOpen()"
        [reportTitle]="headingTitle()"
        [settings]="basisSettings()"
        (applied)="applyBasisSettings($event)"
        (closed)="basisModalOpen.set(false)"
      />

      <mc-switch-target-modal
        [open]="switchTargetModalOpen()"
        [title]="switchTargetTitle()"
        [options]="switchTargetOptions()"
        (selected)="onSwitchTargetSelected($event)"
        (closed)="switchTargetModalOpen.set(false)"
      />

      <mc-report-output-modal
        [open]="outputModalOpen()"
        [reportTitle]="headingTitle()"
        [boundsLabel]="fromDate() + ' .. ' + toDate()"
        [configureEnabled]="true"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .mc-l3-shell {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-l3-header,
    .mc-l3-filter-bar {
      padding: var(--mc-space-3) var(--mc-space-4);
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--mc-space-3);
    }

    .mc-l3-breadcrumb {
      padding: 0.45rem 0.85rem;
      display: flex;
      align-items: center;
      gap: 0.75rem;
      font-size: 0.8rem;
      background: #f6faf9;
    }

    .mc-l3-crumb-trail {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.35rem;
      color: #334155;
    }

    .mc-l3-crumb-sep {
      color: #94a3b8;
    }

    .mc-l3-title-row,
    .mc-l3-toolbar,
    .mc-l3-filter-actions {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
    }

    .mc-l3-title {
      margin: 0;
      font-size: var(--mc-font-size-lg);
      font-weight: 700;
      color: var(--mc-color-slate-900);
    }

    .mc-l3-subtitle {
      margin: 2px 0 0;
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-l3-filter-group {
      min-width: 220px;
    }

    .mc-l3-card {
      overflow: hidden;
    }

    .mc-l3-subhead {
      padding: 0.5rem 0.85rem;
      background: var(--mc-color-slate-900);
      color: var(--mc-color-surface);
      font-size: var(--mc-font-size-xs);
      font-weight: 700;
      text-transform: uppercase;
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-l3-two-pane {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-l3-kpi-grid {
      padding: var(--mc-space-3) var(--mc-space-4);
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: var(--mc-space-3);
      border-bottom: var(--mc-border-subtle);
    }

    @media (max-width: 960px) {
      .mc-l3-two-pane,
      .mc-l3-kpi-grid {
        grid-template-columns: 1fr;
      }
    }

    .mc-l3-kpi {
      padding: var(--mc-space-2) var(--mc-space-3);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      display: flex;
      flex-direction: column;
      gap: 4px;
    }

    .mc-l3-kpi-sub {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      font-weight: 500;
    }

    .mc-l3-meta-strip {
      display: flex;
      flex-wrap: wrap;
      gap: var(--mc-space-3);
      padding: var(--mc-space-2) var(--mc-space-4);
      background: var(--mc-color-teal-50);
      border-bottom: 1px solid var(--mc-color-teal-100);
    }

    .mc-l3-meta-pill {
      display: flex;
      flex-direction: column;
      gap: 2px;
      font-size: var(--mc-font-size-xs);
      min-width: 110px;
    }

    .mc-l3-section-label {
      padding: 0.45rem 0.85rem;
      background: var(--mc-color-canvas);
      border-top: var(--mc-border-subtle);
      border-bottom: var(--mc-border-subtle);
      font-size: var(--mc-font-size-xs);
      font-weight: 700;
      text-transform: uppercase;
      color: var(--mc-color-slate-800);
    }

    .mc-l3-sq-split {
      gap: 0;
      border-top: var(--mc-border-subtle);
    }

    .mc-l3-clickable {
      cursor: pointer;
    }

    .mc-l3-tree-toggle {
      margin-right: 0.35rem;
      border: none;
      background: transparent;
      color: #006d68;
      font-weight: 700;
      cursor: pointer;
      padding: 0 2px;
    }

    .mc-l3-parent-name {
      font-weight: 700;
      color: #142f42;
    }

    .mc-l3-row-child td {
      background: #f9fbfb;
      font-size: 0.82rem;
    }

    .mc-l3-depth-1 {
      padding-left: 1.85rem !important;
    }

    .mc-l3-depth-2 {
      padding-left: 2.95rem !important;
    }

    .mc-l3-depth-3 {
      padding-left: 4.05rem !important;
    }

    .mc-l3-inline-link {
      margin-left: 6px;
      border: none;
      background: transparent;
      color: var(--mc-color-verdigris-teal);
      font-weight: 700;
      font-size: var(--mc-font-size-xs);
      cursor: pointer;
      text-decoration: underline;
      padding: 0;
    }

    .mc-badge-danger {
      background: var(--mc-color-danger-50);
      color: var(--mc-color-danger-700);
      border: 1px solid #FCA5A5;
    }

    .mc-l3-table-wrap {
      overflow-x: auto;
    }

    .mc-l3-table {
      width: 100%;
      border-collapse: collapse;
      font-size: var(--mc-font-size-sm);

      th {
        padding: 0.45rem 0.75rem;
        background: var(--mc-color-slate-100);
        color: var(--mc-color-slate-700);
        font-size: var(--mc-font-size-xs);
        font-weight: 700;
        text-transform: uppercase;
        text-align: left;
        border-bottom: var(--mc-border-subtle);
      }

      td {
        padding: 0.45rem 0.75rem;
        border-bottom: 1px solid var(--mc-color-slate-100);
        font-weight: 500;
      }
    }

    .mc-l3-row-selected td {
      background: var(--mc-color-teal-50);
      font-weight: 700;
    }

    .mc-l3-row-marked td {
      background: #fef3c7;
    }

    .mc-l3-total-row td {
      background: var(--mc-color-canvas);
      border-top: var(--mc-border-strong);
      font-weight: 700;
    }

    .mc-col-amt {
      text-align: right;
      width: 150px;
    }

    .mc-side-tag {
      font-size: 0.7rem;
      color: #475569;
      margin-left: 4px;
    }

    .mc-l3-period-modal {
      width: min(400px, 92vw);
    }

    .mc-l3-period-fields {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }
  `,
})
export class AccountBooksAndExceptionsComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly overlayFrameId = input<string | null>(null);
  readonly initialMode = input<TallyLevel3WorkbenchMode | null>(null);
  readonly initialBookType = input<AccountBookType | null>(null);
  readonly initialExceptionType = input<ExceptionReportType | null>(null);
  readonly initialStockItemId = input<string | null>(null);
  readonly initialGroupId = input<string | null>(null);
  readonly initialLedgerId = input<string | null>(null);
  readonly initialLedgerName = input<string | null>(null);
  readonly initialView = input<AccountBookViewMode | null>(null);
  readonly initialFromDate = input<string | null>(null);
  readonly initialToDate = input<string | null>(null);

  private readonly stockItemSelectRef = viewChild<ElementRef<HTMLSelectElement>>('stockItemSelect');

  readonly companyContext = inject(CompanyContextStore);
  readonly coaStore = inject(ChartOfAccountsStore);
  readonly inventoryStore = inject(InventoryStore);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly bookOptions = BOOK_TYPE_OPTIONS;
  readonly exceptionOptions = EXCEPTION_TYPE_OPTIONS;

  readonly mode = signal<TallyLevel3WorkbenchMode>('ACCOUNT_BOOKS');
  readonly bookType = signal<AccountBookType>('CASH_BANK_SUMMARY');
  readonly exceptionType = signal<ExceptionReportType>('NEGATIVE_STOCK');
  readonly selectedGroupId = signal<string>('');
  readonly selectedLedgerId = signal<string>('');
  readonly selectedLedgerLabel = signal<string | null>(null);
  readonly selectedStockItemId = signal<string>('');
  readonly accountBookView = signal<AccountBookViewMode>('VOUCHERS');
  readonly columnarMode = signal<boolean>(false);

  readonly fromDate = signal<string>(this.companyContext.periodFrom());
  readonly toDate = signal<string>(this.companyContext.periodTo());
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);
  readonly roundingScale = signal<ReportRoundingScale>('UNITS');

  readonly detailedMode = signal<boolean>(false);
  readonly explodedRowIds = signal<ReadonlySet<string>>(new Set());
  readonly selectedIndex = signal<number>(0);
  readonly selectedMonthIndex = signal<number>(0);
  readonly statsActivePane = signal<'VOUCHERS' | 'MASTERS'>('VOUCHERS');
  readonly statsVoucherIndex = signal<number>(0);
  readonly statsMasterIndex = signal<number>(0);

  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly removedRowBatches = signal<readonly (readonly string[])[]>([]);
  readonly removedRowIds = computed<readonly string[]>(() => {
    const out: string[] = [];
    for (const b of this.removedRowBatches()) {
      for (const id of b) out.push(id);
    }
    return out;
  });

  readonly accountBookDrillStack = signal<readonly AccountBookDrillFrame[]>([]);
  readonly errorBanner = signal<string | null>(null);
  readonly statusBanner = signal<string | null>(null);

  readonly accountBookReport = signal<AccountBookReportDto | null>(null);
  readonly exceptionReport = signal<ExceptionReportDto | null>(null);
  readonly statisticsReport = signal<StatisticsReportDto | null>(null);
  readonly stockQueryReport = signal<StockQueryReportDto | null>(null);

  readonly periodModalOpen = signal<boolean>(false);
  readonly basisModalOpen = signal<boolean>(false);
  readonly switchTargetModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);
  draftFrom = '';
  draftTo = '';
  private periodModalHandle: ActiveModalContextHandle | null = null;

  readonly anyModalOpen = computed(
    () =>
      this.periodModalOpen() ||
      this.basisModalOpen() ||
      this.switchTargetModalOpen() ||
      this.outputModalOpen(),
  );

  readonly isRegisterBookType = computed(() => REGISTER_BOOK_TYPES.has(this.bookType()));

  readonly basisSettings = computed<ReportBasisSettings>(() => ({
    includeOptional: this.includeOptional(),
    includePostDated: this.includePostDated(),
    roundingScale: this.roundingScale(),
  }));

  readonly headingTitle = computed(() => {
    switch (this.mode()) {
      case 'ACCOUNT_BOOKS': {
        const base =
          BOOK_TYPE_OPTIONS.find((b) => b.value === this.bookType())?.label ?? 'Account Books';
        const suffix =
          this.bookType() === 'LEDGER_VOUCHERS'
            ? (this.accountBookReport()?.ledgerName ?? this.selectedLedgerLabel())
            : this.bookType() === 'GROUP_SUMMARY' || this.bookType() === 'GROUP_VOUCHERS'
              ? this.accountBookReport()?.groupName
              : null;
        return suffix ? `${base} — ${suffix}` : base;
      }
      case 'EXCEPTIONS':
        return (
          EXCEPTION_TYPE_OPTIONS.find((e) => e.value === this.exceptionType())?.label ??
          'Exception Reports'
        );
      case 'STATISTICS':
        return 'Statistics — Types of Vouchers & Masters';
      case 'STOCK_QUERY':
        return 'Stock Query — 360° Item Summary';
    }
  });

  readonly visibleFlatAccountBookRows = computed<readonly FlatAccountBookRow[]>(() => {
    const ab = this.accountBookReport();
    if (!ab) return [];
    const hidden = new Set(this.removedRowIds());
    const exploded = this.explodedRowIds();
    const globalDetailed = this.detailedMode();
    const out: FlatAccountBookRow[] = [];

    const visit = (
      nodes: readonly AccountBookRowDto[],
      depth: number,
      parentId: string | null,
    ): void => {
      for (const node of nodes) {
        if (hidden.has(node.id)) continue;
        const children = node.children ?? [];
        const hasChildren = children.length > 0;
        const isExpanded = hasChildren && (globalDetailed || exploded.has(node.id));
        out.push({ row: node, depth, hasChildren, isExpanded, parentId });
        if (isExpanded) {
          visit(children, depth + 1, node.id);
        }
      }
    };
    visit(ab.rows, 0, null);
    return out;
  });

  readonly visibleAccountBookRows = computed<readonly AccountBookRowDto[]>(() =>
    this.visibleFlatAccountBookRows().map((f) => f.row),
  );

  readonly effectiveAccountBookTotals = computed<{ totalDebit: string; totalCredit: string }>(() => {
    const ab = this.accountBookReport();
    if (!ab) return { totalDebit: '0.00', totalCredit: '0.00' };
    const hidden = new Set(this.removedRowIds());
    if (hidden.size === 0) {
      return { totalDebit: ab.totalDebit, totalCredit: ab.totalCredit };
    }
    const scale = this.companyContext.currencyScale();
    const topVisible = ab.rows.filter((r) => !hidden.has(r.id));
    let totalDebit = exactSumStrings(
      topVisible.map((r) => r.debitAmount),
      scale,
    );
    let totalCredit = exactSumStrings(
      topVisible.map((r) => r.creditAmount),
      scale,
    );
    // Deduct individually hidden descendants of still-visible parents (avoid double deduction)
    const deductHiddenChildren = (children: readonly AccountBookRowDto[]): void => {
      for (const ch of children) {
        if (hidden.has(ch.id)) {
          totalDebit = exactSubtractStrings(totalDebit, ch.debitAmount, scale);
          totalCredit = exactSubtractStrings(totalCredit, ch.creditAmount, scale);
        } else if (ch.children && ch.children.length > 0) {
          deductHiddenChildren(ch.children);
        }
      }
    };
    for (const parent of topVisible) {
      if (parent.children && parent.children.length > 0) {
        deductHiddenChildren(parent.children);
      }
    }
    return { totalDebit, totalCredit };
  });

  readonly effectiveColumnTotals = computed<Readonly<Record<string, string>>>(() => {
    const ab = this.accountBookReport();
    if (!ab || !ab.columnHeaders || ab.columnHeaders.length === 0) return {};
    const hidden = new Set(this.removedRowIds());
    if (hidden.size === 0 && ab.columnTotals) {
      return ab.columnTotals;
    }
    const scale = this.companyContext.currencyScale();
    const topVisible = ab.rows.filter((r) => !hidden.has(r.id));
    const totals: Record<string, string> = {};
    for (const hdr of ab.columnHeaders) {
      totals[hdr] = exactSumStrings(
        topVisible.map((r) => r.columnAmounts?.[hdr] ?? '0.00'),
        scale,
      );
    }
    return totals;
  });

  readonly visibleExceptionRows = computed<readonly ExceptionReportRowDto[]>(() => {
    const hidden = new Set(this.removedRowIds());
    return (this.exceptionReport()?.rows ?? []).filter((r) => !hidden.has(r.id));
  });

  readonly effectiveExceptionTotal = computed<string>(() => {
    const er = this.exceptionReport();
    if (!er) return '0.00';
    if (this.removedRowIds().length === 0) {
      return er.totalAmount;
    }
    return exactSumStrings(
      this.visibleExceptionRows().map((r) => r.amount),
      this.companyContext.currencyScale(),
    );
  });

  readonly switchTargetTitle = computed(() => {
    const bt = this.bookType();
    if (bt === 'LEDGER_VOUCHERS') return 'Switch Ledger (F4)';
    if (bt === 'GROUP_SUMMARY' || bt === 'GROUP_VOUCHERS') return 'Switch Account Group (F4)';
    return 'Switch Account Book / Register (F4)';
  });

  readonly switchTargetOptions = computed<readonly SwitchTargetOption[]>(() => {
    const bt = this.bookType();
    if (bt === 'LEDGER_VOUCHERS') {
      return this.coaStore.ledgers().map((l) => ({
        id: l.id,
        label: l.name,
        subtitle: l.groupName ?? undefined,
        kind: 'LEDGER',
      }));
    }
    if (bt === 'GROUP_SUMMARY' || bt === 'GROUP_VOUCHERS') {
      return [
        { id: '', label: 'All Primary Groups', subtitle: 'Reset group filter', kind: 'GROUP' },
        ...this.coaStore.groups().map((g) => ({
          id: g.id,
          label: g.name,
          subtitle: g.nature,
          kind: 'GROUP',
        })),
      ];
    }
    return BOOK_TYPE_OPTIONS.map((opt) => ({
      id: opt.value,
      label: opt.label,
      kind: 'BOOK',
    }));
  });

  constructor() {
    effect(() => {
      const open = this.periodModalOpen();
      this.periodModalHandle?.close();
      this.periodModalHandle = null;
      if (open) {
        this.periodModalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'context.dateDialog',
              locale: 'en-GB',
              commandId: 'context.applyDate',
              label: 'Apply',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Apply selected period bounds.',
              normalActivation: () => this.applyPeriod(),
              iconSemanticId: 'mc.icon.calendar',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'context.dateDialog',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close period dialog.',
              normalActivation: () => this.periodModalOpen.set(false),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      }
    });
  }

  ngOnInit(): void {
    const dataMode = this.route?.snapshot.data['workbenchMode'] as
      | TallyLevel3WorkbenchMode
      | undefined;
    const qp = this.route?.snapshot.queryParamMap;
    const qpMode = qp?.get('mode') as TallyLevel3WorkbenchMode | null;
    const qpBook = qp?.get('bookType') as AccountBookType | null;
    const qpExc = qp?.get('type') as ExceptionReportType | null;
    const qpGroup = this.initialGroupId() ?? qp?.get('groupId');
    const qpLedger = this.initialLedgerId() ?? qp?.get('ledgerId');
    const qpLedgerName = this.initialLedgerName() ?? qp?.get('ledgerName');
    const qpView = (this.initialView() ?? qp?.get('view')?.toUpperCase() ?? null) as
      | AccountBookViewMode
      | null;
    const qpFrom = this.initialFromDate() ?? qp?.get('fromDate');
    const qpTo = this.initialToDate() ?? qp?.get('toDate');
    const qpItem = this.initialStockItemId() ?? qp?.get('stockItemId');

    this.mode.set(this.initialMode() ?? qpMode ?? dataMode ?? 'ACCOUNT_BOOKS');
    if (this.initialBookType() ?? qpBook) {
      this.bookType.set((this.initialBookType() ?? qpBook)!);
    }
    if (this.initialExceptionType() ?? qpExc) {
      this.exceptionType.set((this.initialExceptionType() ?? qpExc)!);
    }
    if (qpGroup) {
      this.selectedGroupId.set(qpGroup);
    }
    if (qpLedger) {
      this.selectedLedgerId.set(qpLedger);
      if (!this.initialBookType() && !qpBook) {
        this.bookType.set('LEDGER_VOUCHERS');
      }
    }
    if (qpLedgerName) {
      this.selectedLedgerLabel.set(qpLedgerName);
    }
    if (qpView === 'MONTHLY' || qpView === 'VOUCHERS') {
      this.accountBookView.set(qpView);
    }
    if (qpFrom) {
      this.fromDate.set(qpFrom);
    }
    if (qpTo) {
      this.toDate.set(qpTo);
    }
    if (qpItem) {
      this.selectedStockItemId.set(qpItem);
    }

    const frameId = this.overlayFrameId();
    const saved = frameId ? this.navStack.getFrameState<AccountBooksSavedState>(frameId) : null;
    if (saved) {
      this.mode.set(saved.mode);
      this.bookType.set(saved.bookType);
      this.selectedGroupId.set(saved.selectedGroupId);
      this.selectedLedgerId.set(saved.selectedLedgerId);
      this.selectedLedgerLabel.set(saved.selectedLedgerLabel);
      this.fromDate.set(saved.fromDate);
      this.toDate.set(saved.toDate);
      this.accountBookView.set(saved.accountBookView);
      this.selectedIndex.set(saved.selectedIndex);
      this.selectedMonthIndex.set(saved.selectedMonthIndex);
      this.columnarMode.set(saved.columnarMode);
      this.accountBookDrillStack.set(saved.drillStack);
    }

    const isReportActive = (): boolean =>
      !this.anyModalOpen() && (!this.navStack.hasOverlays() || this.embeddedOverlay());

    const disposers = [
      this.shortcutRegistry.bindHandler(
        'report.switchGroup',
        'REPORT',
        () => {
          if (this.mode() === 'STOCK_QUERY') {
            const el = this.stockItemSelectRef()?.nativeElement;
            if (el) {
              el.focus();
              return true;
            }
            return false;
          }
          if (this.mode() === 'ACCOUNT_BOOKS') {
            void this.openSwitchTargetModal();
            return true;
          }
          return false;
        },
        () =>
          (this.mode() === 'STOCK_QUERY' || this.mode() === 'ACCOUNT_BOOKS') && isReportActive(),
      ),
      this.shortcutRegistry.bindHandler(
        'report.monthlySummary',
        'REPORT',
        () => {
          if (this.mode() === 'ACCOUNT_BOOKS') {
            this.toggleMonthlySummaryView();
            return true;
          }
          return false;
        },
        () => this.mode() === 'ACCOUNT_BOOKS' && isReportActive(),
      ),
      this.shortcutRegistry.bindHandler(
        'order.toggleAllOrders',
        'REPORT',
        () => {
          if (this.mode() === 'ACCOUNT_BOOKS' && this.isRegisterBookType()) {
            this.toggleColumnarMode();
            return true;
          }
          return false;
        },
        () => this.mode() === 'ACCOUNT_BOOKS' && this.isRegisterBookType() && isReportActive(),
      ),
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        'REPORT',
        () => {
          this.detailedMode.update((v) => !v);
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'report.explodeRow',
        'REPORT',
        () => {
          if (this.mode() === 'ACCOUNT_BOOKS' && this.accountBookView() === 'VOUCHERS') {
            const flat = this.visibleFlatAccountBookRows()[this.selectedIndex()];
            if (flat && flat.hasChildren) {
              this.toggleExplodeRow(flat.row.id);
              return true;
            }
          }
          return false;
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'context.changeDate',
        'REPORT',
        () => {
          this.openPeriodDialog();
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'context.changePeriod',
        'REPORT',
        () => {
          this.openPeriodDialog();
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'report.basisOfValues',
        'REPORT',
        () => {
          this.basisModalOpen.set(true);
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'register.removeLine',
        'REPORT',
        () => {
          this.removeCurrentRow();
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreLine',
        'REPORT',
        () => {
          const stack = this.removedRowBatches();
          if (stack.length > 0) {
            this.removedRowBatches.set(stack.slice(0, -1));
          }
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreAllLines',
        'REPORT',
        () => {
          this.removedRowBatches.set([]);
          this.selectedRowKeys.set(new Set());
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'print.current',
        'REPORT',
        () => {
          this.outputModalOpen.set(true);
        },
        isReportActive,
      ),
      this.draftCoordinator.registerReportRefresher(() => this.reload()),
      this.shortcutRegistry.bindHandler(
        'nav.escape',
        'MODAL',
        () => {
          if (this.outputModalOpen()) {
            this.outputModalOpen.set(false);
            return true;
          }
          if (this.switchTargetModalOpen()) {
            this.switchTargetModalOpen.set(false);
            return true;
          }
          if (this.basisModalOpen()) {
            this.basisModalOpen.set(false);
            return true;
          }
          if (this.periodModalOpen()) {
            this.periodModalOpen.set(false);
            return true;
          }
          return false;
        },
        () => this.anyModalOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'nav.escape',
        'REPORT',
        () => {
          if (this.mode() === 'ACCOUNT_BOOKS' && this.accountBookDrillStack().length > 0) {
            this.popDrillStack();
            return true;
          }
          return false;
        },
        () =>
          !this.anyModalOpen() &&
          this.mode() === 'ACCOUNT_BOOKS' &&
          this.accountBookDrillStack().length > 0 &&
          (!this.navStack.hasOverlays() || this.embeddedOverlay()),
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      this.periodModalHandle?.close();
    });

    void this.reload();
  }

  private isOverlayBlocked(): boolean {
    if (this.embeddedOverlay()) {
      const fid = this.overlayFrameId();
      return Boolean(fid && this.navStack.topFrame()?.id !== fid);
    }
    const top = this.navStack.topFrame();
    if (!top) return false;
    if (this.mode() === 'STOCK_QUERY' && top.route.includes('/stock-query')) {
      return false;
    }
    return true;
  }

  @HostListener('document:keydown', ['$event'])
  onDocumentKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen() || isEditableTextElement(event.target)) {
      return;
    }
    if (this.isOverlayBlocked()) {
      return;
    }

    const m = this.mode();

    if (m === 'STOCK_QUERY') {
      const movements = this.stockQueryReport()?.movements ?? [];
      if (movements.length === 0 || event.altKey || event.ctrlKey || event.metaKey) {
        return;
      }
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.selectedIndex.set(Math.min(movements.length - 1, this.selectedIndex() + 1));
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.selectedIndex.set(Math.max(0, this.selectedIndex() - 1));
      } else if (event.key === 'Home') {
        event.preventDefault();
        this.selectedIndex.set(0);
      } else if (event.key === 'End') {
        event.preventDefault();
        this.selectedIndex.set(movements.length - 1);
      } else if (event.key === 'Enter') {
        const target = movements[Math.min(Math.max(0, this.selectedIndex()), movements.length - 1)];
        if (target?.voucherId) {
          event.preventDefault();
          this.openVoucherIfPresent(target.voucherId);
        }
      }
      return;
    }

    if (m === 'STATISTICS') {
      if (event.altKey || event.ctrlKey || event.metaKey) return;
      const vList = this.statisticsReport()?.voucherTypeCounts ?? [];
      const mList = this.statisticsReport()?.masterCounts ?? [];
      if (event.key === 'ArrowLeft') {
        event.preventDefault();
        this.statsActivePane.set('VOUCHERS');
        return;
      }
      if (event.key === 'ArrowRight') {
        event.preventDefault();
        this.statsActivePane.set('MASTERS');
        return;
      }
      if (this.statsActivePane() === 'VOUCHERS' && vList.length > 0) {
        if (event.key === 'ArrowDown') {
          event.preventDefault();
          this.statsVoucherIndex.set(Math.min(vList.length - 1, this.statsVoucherIndex() + 1));
        } else if (event.key === 'ArrowUp') {
          event.preventDefault();
          this.statsVoucherIndex.set(Math.max(0, this.statsVoucherIndex() - 1));
        } else if (event.key === 'Home') {
          event.preventDefault();
          this.statsVoucherIndex.set(0);
        } else if (event.key === 'End') {
          event.preventDefault();
          this.statsVoucherIndex.set(vList.length - 1);
        } else if (event.key === 'Enter') {
          const chosen = vList[Math.min(Math.max(0, this.statsVoucherIndex()), vList.length - 1)];
          if (chosen) {
            event.preventDefault();
            this.drillStatisticsVoucherType(chosen);
          }
        }
      } else if (this.statsActivePane() === 'MASTERS' && mList.length > 0) {
        if (event.key === 'ArrowDown') {
          event.preventDefault();
          this.statsMasterIndex.set(Math.min(mList.length - 1, this.statsMasterIndex() + 1));
        } else if (event.key === 'ArrowUp') {
          event.preventDefault();
          this.statsMasterIndex.set(Math.max(0, this.statsMasterIndex() - 1));
        } else if (event.key === 'Home') {
          event.preventDefault();
          this.statsMasterIndex.set(0);
        } else if (event.key === 'End') {
          event.preventDefault();
          this.statsMasterIndex.set(mList.length - 1);
        } else if (event.key === 'Enter') {
          const chosen = mList[Math.min(Math.max(0, this.statsMasterIndex()), mList.length - 1)];
          if (chosen) {
            event.preventDefault();
            this.drillStatisticsMaster(chosen);
          }
        }
      }
      return;
    }

    if (m === 'ACCOUNT_BOOKS' && this.accountBookView() === 'MONTHLY') {
      const months = this.accountBookReport()?.monthlySummary ?? [];
      if (months.length === 0 || event.altKey || event.ctrlKey || event.metaKey) return;
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.selectedMonthIndex.set(Math.min(months.length - 1, this.selectedMonthIndex() + 1));
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.selectedMonthIndex.set(Math.max(0, this.selectedMonthIndex() - 1));
      } else if (event.key === 'Home') {
        event.preventDefault();
        this.selectedMonthIndex.set(0);
      } else if (event.key === 'End') {
        event.preventDefault();
        this.selectedMonthIndex.set(months.length - 1);
      } else if (event.key === 'Enter') {
        const chosen = months[Math.min(Math.max(0, this.selectedMonthIndex()), months.length - 1)];
        if (chosen) {
          event.preventDefault();
          this.drillIntoMonth(chosen);
        }
      }
      return;
    }

    const rows =
      m === 'ACCOUNT_BOOKS' ? this.visibleAccountBookRows() : this.visibleExceptionRows();
    if (rows.length === 0) {
      return;
    }

    if ((event.ctrlKey || event.metaKey) && !event.altKey) {
      if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.selectedIndex.set(0);
        return;
      }
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.selectedIndex.set(rows.length - 1);
        return;
      }
      if (event.code === 'Space' || event.key === ' ') {
        event.preventDefault();
        const allIds = rows.map((r) => r.id);
        if (this.selectedRowKeys().size === allIds.length) {
          this.selectedRowKeys.set(new Set());
        } else {
          this.selectedRowKeys.set(new Set(allIds));
        }
        return;
      }
    }

    if (event.altKey || event.ctrlKey || event.metaKey) {
      return;
    }

    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedIndex.set(Math.min(rows.length - 1, this.selectedIndex() + 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedIndex.set(Math.max(0, this.selectedIndex() - 1));
    } else if (event.key === 'Home') {
      event.preventDefault();
      this.selectedIndex.set(0);
    } else if (event.key === 'End') {
      event.preventDefault();
      this.selectedIndex.set(rows.length - 1);
    } else if (event.code === 'Space' || event.key === ' ') {
      event.preventDefault();
      const target = rows[Math.min(Math.max(0, this.selectedIndex()), rows.length - 1)];
      if (target) {
        const next = new Set(this.selectedRowKeys());
        if (next.has(target.id)) {
          next.delete(target.id);
        } else {
          next.add(target.id);
        }
        this.selectedRowKeys.set(next);
        this.selectedIndex.set(Math.min(rows.length - 1, this.selectedIndex() + 1));
      }
    } else if (event.key === 'Enter') {
      const target = rows[Math.min(Math.max(0, this.selectedIndex()), rows.length - 1)];
      if (target) {
        event.preventDefault();
        if (m === 'ACCOUNT_BOOKS') {
          this.drillAccountBookRow(target as AccountBookRowDto);
        } else {
          this.drillExceptionRow(target as ExceptionReportRowDto);
        }
      }
    }
  }

  switchMode(next: TallyLevel3WorkbenchMode): void {
    this.mode.set(next);
    this.removedRowBatches.set([]);
    this.selectedRowKeys.set(new Set());
    this.selectedIndex.set(0);
    this.statusBanner.set(null);
    void this.reload();
  }

  onBookTypeChange(next: AccountBookType): void {
    this.bookType.set(next);
    this.removedRowBatches.set([]);
    this.selectedRowKeys.set(new Set());
    this.explodedRowIds.set(new Set());
    if (!REGISTER_BOOK_TYPES.has(next)) {
      this.columnarMode.set(false);
    }
    this.accountBookView.set('VOUCHERS');
    this.selectedIndex.set(0);
    void this.reload();
  }

  onGroupChange(groupId: string): void {
    this.selectedGroupId.set(groupId);
    void this.reload();
  }

  onLedgerChange(ledgerId: string): void {
    this.selectedLedgerId.set(ledgerId);
    const ldg = this.coaStore.ledgers().find((l) => l.id === ledgerId);
    this.selectedLedgerLabel.set(ldg?.name ?? null);
    void this.reload();
  }

  onExceptionTypeChange(next: ExceptionReportType): void {
    this.exceptionType.set(next);
    this.removedRowBatches.set([]);
    this.selectedRowKeys.set(new Set());
    this.selectedIndex.set(0);
    void this.reload();
  }

  onStockItemChange(itemId: string): void {
    this.selectedStockItemId.set(itemId);
    void this.reload();
  }

  toggleMonthlySummaryView(): void {
    this.accountBookView.update((v) => (v === 'MONTHLY' ? 'VOUCHERS' : 'MONTHLY'));
    this.selectedMonthIndex.set(0);
    this.selectedIndex.set(0);
  }

  toggleColumnarMode(): void {
    if (!this.isRegisterBookType()) return;
    this.columnarMode.update((v) => !v);
    this.accountBookView.set('VOUCHERS');
    void this.reload();
  }

  toggleExplodeRow(rowId: string): void {
    const next = new Set(this.explodedRowIds());
    if (next.has(rowId)) {
      next.delete(rowId);
    } else {
      next.add(rowId);
    }
    this.explodedRowIds.set(next);
  }

  openSwitchTargetModal(): void {
    this.switchTargetModalOpen.set(true);
    const cid = this.companyContext.activeCompany()?.id;
    const bt = this.bookType();
    if (
      cid &&
      (bt === 'LEDGER_VOUCHERS' || bt === 'GROUP_SUMMARY' || bt === 'GROUP_VOUCHERS') &&
      (this.coaStore.ledgers().length === 0 || this.coaStore.groups().length === 0)
    ) {
      void this.coaStore.ensureAccountingMastersLoaded(cid).catch(() => undefined);
    }
  }

  onSwitchTargetSelected(opt: SwitchTargetOption): void {
    this.switchTargetModalOpen.set(false);
    if (opt.kind === 'LEDGER') {
      this.selectedLedgerId.set(opt.id);
      this.selectedLedgerLabel.set(opt.label);
      void this.reload();
    } else if (opt.kind === 'GROUP') {
      this.selectedGroupId.set(opt.id);
      void this.reload();
    } else if (opt.kind === 'BOOK') {
      this.onBookTypeChange(opt.id as AccountBookType);
    }
  }

  openPeriodDialog(): void {
    this.draftFrom = this.fromDate();
    this.draftTo = this.toDate();
    this.periodModalOpen.set(true);
  }

  applyPeriod(): void {
    if (this.draftFrom && this.draftTo && this.draftFrom <= this.draftTo) {
      this.fromDate.set(this.draftFrom);
      this.toDate.set(this.draftTo);
      this.periodModalOpen.set(false);
      void this.reload();
    }
  }

  applyBasisSettings(next: ReportBasisSettings): void {
    this.includeOptional.set(next.includeOptional);
    this.includePostDated.set(next.includePostDated);
    this.roundingScale.set(next.roundingScale);
    this.basisModalOpen.set(false);
    void this.reload();
  }

  removeCurrentRow(): void {
    const marked = this.selectedRowKeys();
    if (marked.size > 0) {
      this.removedRowBatches.update((prev) => [...prev, Array.from(marked)]);
      this.selectedRowKeys.set(new Set());
      return;
    }
    const rows =
      this.mode() === 'ACCOUNT_BOOKS' ? this.visibleAccountBookRows() : this.visibleExceptionRows();
    const row = rows[this.selectedIndex()];
    if (row) {
      this.removedRowBatches.update((prev) => [...prev, [row.id]]);
    }
  }

  private pushDrillSnapshot(): void {
    this.accountBookDrillStack.update((prev) => [
      ...prev,
      {
        label: this.headingTitle(),
        bookType: this.bookType(),
        selectedGroupId: this.selectedGroupId(),
        selectedLedgerId: this.selectedLedgerId(),
        selectedLedgerLabel: this.selectedLedgerLabel(),
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        accountBookView: this.accountBookView(),
        selectedIndex: this.selectedIndex(),
        selectedMonthIndex: this.selectedMonthIndex(),
        columnarMode: this.columnarMode(),
      },
    ]);
  }

  popDrillStack(): void {
    const stack = this.accountBookDrillStack();
    if (stack.length === 0) return;
    const prev = stack[stack.length - 1];
    this.accountBookDrillStack.set(stack.slice(0, -1));
    this.bookType.set(prev.bookType);
    this.selectedGroupId.set(prev.selectedGroupId);
    this.selectedLedgerId.set(prev.selectedLedgerId);
    this.selectedLedgerLabel.set(prev.selectedLedgerLabel);
    this.fromDate.set(prev.fromDate);
    this.toDate.set(prev.toDate);
    this.accountBookView.set(prev.accountBookView);
    this.selectedIndex.set(prev.selectedIndex);
    this.selectedMonthIndex.set(prev.selectedMonthIndex);
    this.columnarMode.set(prev.columnarMode);
    void this.reload();
  }

  private saveOverlayFrameState(): void {
    const frameId = this.overlayFrameId();
    if (!frameId) return;
    this.navStack.saveFrameState<AccountBooksSavedState>(frameId, {
      mode: this.mode(),
      bookType: this.bookType(),
      selectedGroupId: this.selectedGroupId(),
      selectedLedgerId: this.selectedLedgerId(),
      selectedLedgerLabel: this.selectedLedgerLabel(),
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      accountBookView: this.accountBookView(),
      selectedIndex: this.selectedIndex(),
      selectedMonthIndex: this.selectedMonthIndex(),
      columnarMode: this.columnarMode(),
      drillStack: this.accountBookDrillStack(),
    });
  }

  drillIntoMonth(m: AccountBookMonthlySummaryDto): void {
    this.pushDrillSnapshot();
    if (m.fromDate) this.fromDate.set(m.fromDate);
    if (m.toDate) this.toDate.set(m.toDate);
    this.accountBookView.set('VOUCHERS');
    this.selectedIndex.set(0);
    void this.reload();
  }

  drillAccountBookRow(row: AccountBookRowDto): void {
    if (row.voucherId) {
      this.openVoucherIfPresent(row.voucherId);
      return;
    }
    const rowType = (row.rowType ?? '').toUpperCase();
    const targetId = row.entityId ?? row.id;
    if (rowType === 'GROUP' && targetId) {
      this.pushDrillSnapshot();
      this.bookType.set('GROUP_SUMMARY');
      this.selectedGroupId.set(targetId);
      this.selectedLedgerId.set('');
      this.accountBookView.set('VOUCHERS');
      this.selectedIndex.set(0);
      void this.reload();
      return;
    }
    if (rowType === 'LEDGER' && targetId) {
      this.pushDrillSnapshot();
      this.bookType.set('LEDGER_VOUCHERS');
      this.selectedLedgerId.set(targetId);
      this.selectedLedgerLabel.set(row.particulars);
      this.accountBookView.set('MONTHLY');
      this.selectedMonthIndex.set(0);
      void this.reload();
    }
  }

  drillExceptionRow(row: ExceptionReportRowDto): void {
    if (row.voucherId) {
      this.openVoucherIfPresent(row.voucherId);
      return;
    }
    this.saveOverlayFrameState();
    const et = (row.entityType ?? '').toUpperCase();
    const exc = this.exceptionType();

    if (et === 'BILL' || exc === 'OVERDUE_RECEIVABLES' || exc === 'OVERDUE_PAYABLES') {
      const route =
        exc === 'OVERDUE_PAYABLES' ? '/app/reports/bills-payable' : '/app/reports/bills-receivable';
      if (this.embeddedOverlay() || this.companyContext.hasUnsavedDraft()) {
        this.navStack.push({
          title: exc === 'OVERDUE_PAYABLES' ? 'Bills Payable' : 'Bills Receivable',
          route,
          params: {},
        });
      } else {
        void this.router.navigateByUrl(route);
      }
      return;
    }

    if (et === 'LEDGER' || exc === 'NEGATIVE_LEDGERS') {
      if (this.embeddedOverlay() || this.companyContext.hasUnsavedDraft()) {
        this.navStack.push({
          title: `Ledger Monthly Summary: ${row.name}`,
          route: '/app/reports/account-books',
          params: {
            bookType: 'LEDGER_VOUCHERS',
            ledgerId: row.entityId,
            ledgerName: row.name,
            view: 'MONTHLY',
          },
        });
      } else {
        this.mode.set('ACCOUNT_BOOKS');
        this.bookType.set('LEDGER_VOUCHERS');
        this.selectedLedgerId.set(row.entityId);
        this.selectedLedgerLabel.set(row.name);
        this.accountBookView.set('MONTHLY');
        void this.reload();
      }
      return;
    }

    if (et === 'STOCK_ITEM' || exc === 'NEGATIVE_STOCK') {
      if (this.embeddedOverlay() || this.companyContext.hasUnsavedDraft()) {
        this.navStack.push({
          title: `Stock Query: ${row.name}`,
          route: '/app/reports/stock-query',
          params: { stockItemId: row.entityId },
        });
      } else {
        this.mode.set('STOCK_QUERY');
        this.selectedStockItemId.set(row.entityId);
        void this.reload();
      }
    }
  }

  selectStatsVoucher(idx: number): void {
    this.statsActivePane.set('VOUCHERS');
    this.statsVoucherIndex.set(idx);
  }

  selectStatsMaster(idx: number): void {
    this.statsActivePane.set('MASTERS');
    this.statsMasterIndex.set(idx);
  }

  drillStatisticsVoucherType(v: StatisticsVoucherTypeRowDto): void {
    this.saveOverlayFrameState();
    const cat = (v.category || v.voucherTypeName || '').toUpperCase();
    const registerMap: Record<string, AccountBookType> = {
      SALES: 'SALES_REGISTER',
      PURCHASE: 'PURCHASE_REGISTER',
      PAYMENT: 'PAYMENT_REGISTER',
      RECEIPT: 'RECEIPT_REGISTER',
      CONTRA: 'CONTRA_REGISTER',
      JOURNAL: 'JOURNAL_REGISTER',
      DEBIT_NOTE: 'DEBIT_NOTE_REGISTER',
      CREDIT_NOTE: 'CREDIT_NOTE_REGISTER',
    };
    const matchedBook = registerMap[cat];
    if (matchedBook) {
      if (this.embeddedOverlay()) {
        this.navStack.push({
          title: `${v.voucherTypeName} Register`,
          route: '/app/reports/account-books',
          params: {
            bookType: matchedBook,
            fromDate: this.fromDate(),
            toDate: this.toDate(),
          },
        });
      } else {
        this.mode.set('ACCOUNT_BOOKS');
        this.bookType.set(matchedBook);
        this.accountBookView.set('VOUCHERS');
        void this.reload();
      }
      return;
    }

    const inventoryCategories = new Set([
      'SALES_ORDER',
      'PURCHASE_ORDER',
      'DELIVERY_NOTE',
      'RECEIPT_NOTE',
      'REJECTIONS_IN',
      'REJECTIONS_OUT',
      'STOCK_JOURNAL',
      'PHYSICAL_STOCK',
      'MATERIAL_IN',
      'MATERIAL_OUT',
    ]);
    const targetRoute = inventoryCategories.has(cat)
      ? '/app/reports/inventory-registers'
      : '/app/daybook';
    if (this.embeddedOverlay() || this.companyContext.hasUnsavedDraft()) {
      this.navStack.push({
        title: `${v.voucherTypeName} Register`,
        route: targetRoute,
        params: { voucherType: v.voucherTypeName },
      });
    } else {
      void this.router.navigateByUrl(targetRoute);
    }
  }

  drillStatisticsMaster(m: StatisticsMasterRowDto): void {
    this.saveOverlayFrameState();
    const parsed = parseReportDrillRoute(m.route, '/app/coa');
    if (this.embeddedOverlay() || this.companyContext.hasUnsavedDraft()) {
      this.navStack.push({
        title: `Master List: ${m.masterType}`,
        route: parsed.path,
        params: parsed.queryParams,
      });
    } else {
      void this.router.navigate([parsed.path], {
        queryParams: Object.keys(parsed.queryParams).length > 0 ? parsed.queryParams : undefined,
      });
    }
  }

  openVoucherIfPresent(voucherId?: string | null): void {
    if (!voucherId) return;
    this.saveOverlayFrameState();
    if (this.embeddedOverlay() || this.companyContext.hasUnsavedDraft()) {
      this.navStack.push({
        title: 'Voucher Alteration',
        route: `/app/vouchers/${voucherId}`,
        params: { voucherId },
      });
      return;
    }
    void this.router.navigate(['/app/vouchers', voucherId]);
  }

  resolveReportSlug(): PrintableReportType {
    switch (this.mode()) {
      case 'ACCOUNT_BOOKS': {
        const bt = this.bookType();
        if (bt === 'LEDGER_VOUCHERS') return 'ledger';
        if (bt === 'GROUP_SUMMARY') return 'group-summary';
        return 'account-books';
      }
      case 'EXCEPTIONS':
        return 'exceptions';
      case 'STATISTICS':
        return 'statistics';
      case 'STOCK_QUERY':
        return 'stock-query';
    }
  }

  private buildPdfPayload(): Record<string, unknown> {
    const base: Record<string, unknown> = {
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      includeOptional: this.includeOptional(),
      includePostDated: this.includePostDated(),
      roundingScale: this.roundingScale(),
    };
    if (this.mode() === 'ACCOUNT_BOOKS') {
      base['bookType'] = this.bookType();
      if (this.selectedGroupId()) base['groupId'] = this.selectedGroupId();
      if (this.selectedLedgerId()) base['ledgerId'] = this.selectedLedgerId();
      if (this.columnarMode()) base['columnar'] = true;
    } else if (this.mode() === 'EXCEPTIONS') {
      base['type'] = this.exceptionType();
      base['asOfDate'] = this.toDate();
    } else if (this.mode() === 'STOCK_QUERY') {
      if (this.selectedStockItemId()) base['stockItemId'] = this.selectedStockItemId();
    }
    return base;
  }

  async printPdf(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    const slug = this.resolveReportSlug();
    try {
      await this.reportsService.printReportPdf(
        cid,
        slug,
        this.buildPdfPayload(),
        `${slug}_${this.fromDate()}_${this.toDate()}.pdf`,
      );
      this.statusBanner.set(`Print preview ready for ${this.headingTitle()}.`);
    } catch {
      // Non-fatal print trigger
    }
  }

  async exportPdf(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    const slug = this.resolveReportSlug();
    try {
      await this.reportsService.exportReportPdf(
        cid,
        slug,
        this.buildPdfPayload(),
        `${slug}_${this.fromDate()}_${this.toDate()}.pdf`,
      );
      this.statusBanner.set(`Exported PDF for ${this.headingTitle()}.`);
    } catch {
      // Non-fatal PDF trigger
    }
  }

  async reload(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    this.errorBanner.set(null);

    try {
      const m = this.mode();
      if (m === 'ACCOUNT_BOOKS') {
        const res = await this.reportsService.getAccountBook(cid, {
          bookType: this.bookType(),
          fromDate: this.fromDate(),
          toDate: this.toDate(),
          groupId: this.selectedGroupId() || null,
          ledgerId: this.selectedLedgerId() || null,
          columnar: this.columnarMode() || undefined,
          includeOptional: this.includeOptional() || undefined,
          includePostDated: this.includePostDated() || undefined,
          roundingScale:
            this.roundingScale() !== 'UNITS' && this.roundingScale() !== 'ACTUAL'
              ? this.roundingScale()
              : undefined,
        });
        this.accountBookReport.set(res);
      } else if (m === 'EXCEPTIONS') {
        const res = await this.reportsService.getExceptionReport(cid, {
          type: this.exceptionType(),
          fromDate: this.fromDate(),
          toDate: this.toDate(),
          asOfDate: this.toDate(),
        });
        this.exceptionReport.set(res);
      } else if (m === 'STATISTICS') {
        const res = await this.reportsService.getStatistics(cid, {
          fromDate: this.fromDate(),
          toDate: this.toDate(),
        });
        this.statisticsReport.set(res);
      } else {
        await this.inventoryStore.ensureLoaded(cid);
        const chosenId =
          this.selectedStockItemId() || this.inventoryStore.stockItems()[0]?.id || null;
        const res = await this.reportsService.getStockQuery(cid, {
          stockItemId: chosenId,
          fromDate: this.fromDate(),
          toDate: this.toDate(),
        });
        if (res.stockItemId && !this.selectedStockItemId()) {
          this.selectedStockItemId.set(res.stockItemId);
        }
        this.stockQueryReport.set(res);
      }
    } catch (err: unknown) {
      this.errorBanner.set(err instanceof Error ? err.message : 'Unable to load report projection.');
    }
  }
}
