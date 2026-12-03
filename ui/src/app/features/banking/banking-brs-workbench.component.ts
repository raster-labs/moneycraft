import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  ActiveModalContextHandle,
  ModalActionDefinition,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { ExactDecimal } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { validateGstin } from '../../core/validation/gstin-validator';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import {
  CompanyContextStore,
  DEFAULT_BANKING_BRS_F12_CONFIG,
} from '../../state/company-context.store';
import { AccountingMastersService } from '../masters/accounting-masters.service';
import { LedgerTypeaheadItem } from '../masters/masters.models';
import { ReportsService } from '../reports/reports.service';
import { BankingChequePrintComponent } from './banking-cheque-print.component';
import { BankingDepositSlipsComponent } from './banking-deposit-slips.component';
import { BankingPostDatedSummaryComponent } from './banking-post-dated-summary.component';
import {
  BankLedgerBrsOverviewDto,
  BankStatementFormat,
  BankStatementImportResponse,
  BankingWorkbenchTab,
  BrsAllocationRowDto,
  BrsPotentialMatchItemDto,
  BrsPotentialMatchesSummaryDto,
  BrsStatementLineDto,
  BrsSummaryDto,
  ChequeBookDto,
  ChequeLeafDto,
  ChequeRegisterBucket,
  ChequeRegisterEntryDto,
  ChequeRegisterResponseDto,
  CreateVoucherFromBankLinesResponse,
  EmployeeDto,
  OcrConversionMode,
  OcrLineItemDto,
  OcrRejectTargetStatus,
  OcrStagedDocumentDto,
  PayrollHeadDto,
} from './banking.models';
import { BankingService } from './banking.service';
import { BrsCreateVoucherModalComponent } from './brs-create-voucher-modal.component';

type ActiveBankingModalKind =
  | 'NONE'
  | 'STATEMENT_IMPORT'
  | 'BRS_CONFIGURE'
  | 'CHEQUE_STATUS'
  | 'OCR_STAGE'
  | 'OCR_REVIEW'
  | 'OCR_REJECT';

type PotentialMatchBucketTab = 'EXACT' | 'PROBABLE' | 'UNMATCHED_BANK' | 'UNMATCHED_BOOKS';

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

@Component({
  selector: 'mc-banking-brs-workbench',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    CodeBadgeComponent,
    IndianCurrencyPipe,
    SemanticIconComponent,
    BrsCreateVoucherModalComponent,
    BankingChequePrintComponent,
    BankingDepositSlipsComponent,
    BankingPostDatedSummaryComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="bnk-page">
      <header class="mc-card bnk-header">
        <div>
          <span class="bnk-pill">
            Treasury, Auto-BRS, 7-Bucket Cheque Register, Deposit Slips, PDC, OCR Staging &amp; Payroll
          </span>
          <h1>Banking, Auto-BRS &amp; Document Staging Workbench</h1>
          <p class="bnk-sub">
            Exact + Probable Auto-BRS (Alt+M), Consolidated Bank Vouchers (Alt+V), CTS-2010 Cheque
            Printing, Cash Denominations, Projected PDC Balance &amp; Human-Verified OCR
          </p>
        </div>

        <div class="tab-bar" role="tablist" aria-label="Banking Workbench Tabs">
          <button
            type="button"
            role="tab"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'BRS'"
            [attr.aria-selected]="activeTab() === 'BRS'"
            data-testid="bnk-tab-brs"
            (click)="switchTab('BRS')"
          >
            Auto-BRS
          </button>
          <button
            type="button"
            role="tab"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'CHEQUE_BOOKS'"
            [attr.aria-selected]="activeTab() === 'CHEQUE_BOOKS'"
            data-testid="bnk-tab-cheques"
            (click)="switchTab('CHEQUE_BOOKS')"
          >
            Cheque Register
          </button>
          <button
            type="button"
            role="tab"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'CHEQUE_PRINTING'"
            [attr.aria-selected]="activeTab() === 'CHEQUE_PRINTING'"
            data-testid="bnk-tab-cheque-print"
            (click)="switchTab('CHEQUE_PRINTING')"
          >
            Cheque Printing
          </button>
          <button
            type="button"
            role="tab"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'DEPOSIT_SLIPS'"
            [attr.aria-selected]="activeTab() === 'DEPOSIT_SLIPS'"
            data-testid="bnk-tab-deposit-slips"
            (click)="switchTab('DEPOSIT_SLIPS')"
          >
            Deposit Slips
          </button>
          <button
            type="button"
            role="tab"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'POST_DATED'"
            [attr.aria-selected]="activeTab() === 'POST_DATED'"
            data-testid="bnk-tab-post-dated"
            (click)="switchTab('POST_DATED')"
          >
            Post-Dated
          </button>
          <button
            type="button"
            role="tab"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'OCR_QUEUE'"
            [attr.aria-selected]="activeTab() === 'OCR_QUEUE'"
            data-testid="bnk-tab-ocr"
            (click)="switchTab('OCR_QUEUE')"
          >
            OCR Staging
          </button>
          <button
            type="button"
            role="tab"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'PAYROLL'"
            [attr.aria-selected]="activeTab() === 'PAYROLL'"
            data-testid="bnk-tab-payroll"
            (click)="switchTab('PAYROLL')"
          >
            Payroll
          </button>
        </div>
      </header>

      @if (bannerMessage(); as msg) {
        <div class="bnk-banner" data-testid="bnk-status-banner" role="status">{{ msg }}</div>
      }

      @if (errorBanner(); as err) {
        <div class="mc-status-banner mc-status-error" data-testid="bnk-error-banner" role="alert">
          <mc-icon name="error" [size]="20" />
          <span>{{ err }}</span>
        </div>
      }

      <!-- ================================================================= -->
      <!-- TAB 1: AUTO-BRS BANK RECONCILIATION                               -->
      <!-- ================================================================= -->
      @if (activeTab() === 'BRS') {
        <section class="mc-card toolbar-card">
          <div class="toolbar-controls">
            <label class="ctrl-grp">
              <span>Bank Ledger</span>
              @if (bankLedgers().length > 0) {
                <select
                  class="mc-select"
                  aria-label="Select Bank Ledger"
                  data-testid="brs-bank-select"
                  [ngModel]="selectedBankLedgerId()"
                  (ngModelChange)="onBankChange($event)"
                >
                  @for (bl of bankLedgers(); track bl.id) {
                    <option [value]="bl.id">{{ bl.name }}</option>
                  }
                </select>
              } @else {
                <input
                  type="text"
                  class="mc-input mc-code"
                  aria-label="Bank Ledger ID"
                  data-testid="brs-bank-id-input"
                  [ngModel]="selectedBankLedgerId()"
                  (ngModelChange)="selectedBankLedgerId.set($event)"
                  placeholder="led-hdfc-bank"
                />
              }
            </label>

            <label class="ctrl-grp">
              <span>Reconcile As Of</span>
              <input
                type="date"
                class="mc-input"
                aria-label="BRS As Of Date"
                [ngModel]="asOfDate()"
                (ngModelChange)="asOfDate.set($event)"
              />
            </label>

            <label class="ctrl-grp">
              <span>Window (Days)</span>
              <input
                type="number"
                min="0"
                max="30"
                class="mc-input window-input"
                aria-label="Auto Match Date Window Days"
                [ngModel]="dateWindowDays()"
                (ngModelChange)="dateWindowDays.set(+$event)"
              />
            </label>

            <label class="inline-chk">
              <input
                type="checkbox"
                data-testid="brs-stage-probable-chk"
                [ngModel]="stageProbableMode()"
                (ngModelChange)="stageProbableMode.set($event)"
              />
              <span>Stage Probable for Review</span>
            </label>

            <button type="button" class="mc-btn" data-testid="brs-load-btn" (click)="loadBrs()">
              Load BRS
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="brs-all-banks-btn"
              (click)="toggleAllBanksSummary()"
            >
              {{ showAllBanksSummary() ? 'Hide All-Banks Summary' : 'All Banks Summary' }}
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="brs-potential-matches-btn"
              (click)="loadPotentialMatches()"
            >
              Potential Matches
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="brs-f12-config-btn"
              (click)="openBrsConfigureModal()"
            >
              Configure (F12)
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="brs-open-import-btn"
              (click)="openImportModal()"
            >
              Import Statement (Alt+O)
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-primary"
              data-testid="brs-auto-match-btn"
              (click)="runAutoMatch()"
            >
              Auto-BRS Match (Alt+M)
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="brs-print-pdf-btn"
              (click)="printBrsPdf()"
            >
              <mc-icon name="print" [size]="16" />
              <span>PDF (Ctrl+P)</span>
            </button>
          </div>
        </section>

        @if (lastImportResult(); as imp) {
          <div class="mc-card import-meta-strip" data-testid="brs-import-meta-strip">
            <span>Last Import: <strong>{{ imp.fileName }}</strong> ({{ imp.sourceFormat }})</span>
            <span>Lines: <strong>{{ imp.importedLinesCount }}</strong></span>
            @if (imp.fileSha256Hex) {
              <span>SHA-256: <mc-code-badge [code]="imp.fileSha256Hex.slice(0, 16)" /></span>
            }
            @if (imp.duplicateDetected) {
              <span class="mc-badge mc-badge-warning" data-testid="brs-duplicate-import-badge">
                Duplicate File Detected — Existing Import Reused (0 Duplicate Lines)
              </span>
            }
            @if ((imp.runningBalanceMismatchCount ?? 0) > 0) {
              <span class="mc-badge mc-badge-danger" data-testid="brs-running-bal-mismatch-badge">
                Running Balance Mismatches: {{ imp.runningBalanceMismatchCount }}
              </span>
            }
          </div>
        }

        <!-- All-Banks BRS Overview Panel -->
        @if (showAllBanksSummary()) {
          <section class="mc-card panel-card" data-testid="brs-all-banks-panel">
            <header class="panel-head">
              <h2>Bank Reconciliation Summary — All Bank &amp; OD Ledgers ({{ allBanksOverview().length }})</h2>
            </header>
            <table class="mc-table" data-testid="brs-all-banks-table">
              <thead>
                <tr>
                  <th>Bank Ledger / IFSC</th>
                  <th class="num-col">Books Balance</th>
                  <th class="num-col">Unrec. Books</th>
                  <th class="num-col">Unmatched Bank</th>
                  <th class="num-col">Probable</th>
                  <th class="num-col">Computed Bank</th>
                  <th class="num-col">Diff</th>
                </tr>
              </thead>
              <tbody>
                @for (ov of allBanksOverview(); track ov.bankLedgerId) {
                  <tr
                    class="clickable-row"
                    [attr.data-testid]="'brs-overview-row-' + ov.bankLedgerId"
                    (click)="drillIntoBankLedger(ov.bankLedgerId)"
                  >
                    <td>
                      <strong>{{ ov.bankLedgerName }}</strong>
                      @if (ov.bankIfscCode) {
                        <span class="muted-small"> &bull; </span>
                        <mc-code-badge [code]="ov.bankIfscCode" />
                      }
                    </td>
                    <td class="mc-amount num-col">{{ ov.balanceAsPerCompanyBooks | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ ov.unreconciledBookCount }}</td>
                    <td class="mc-amount num-col">{{ ov.unmatchedStatementLineCount }}</td>
                    <td class="mc-amount num-col">{{ ov.suggestedMatchCount }}</td>
                    <td class="mc-amount num-col">{{ ov.balanceAsPerBankComputed | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ ov.differenceAmount | mcIndianCurrency }}</td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="7" class="empty-cell">No Bank Accounts or Bank OD ledgers found.</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        }

        <!-- 4-Bucket Potential Matches Summary -->
        @if (potentialMatches(); as pm) {
          <section class="mc-card panel-card" data-testid="brs-potential-matches-panel">
            <header class="panel-head">
              <h2>Potential Matches 4-Bucket Summary — {{ pm.bankLedgerName }}</h2>
              <div class="bucket-tabs" role="tablist">
                <button
                  type="button"
                  role="tab"
                  class="mc-btn"
                  [class.mc-btn-primary]="activePotentialBucket() === 'EXACT'"
                  data-testid="pm-bucket-exact"
                  (click)="activePotentialBucket.set('EXACT')"
                >
                  Exact ({{ pm.exactCount }}) &bull;
                  <span class="mc-amount">{{ pm.exactTotalAmount | mcIndianCurrency }}</span>
                </button>
                <button
                  type="button"
                  role="tab"
                  class="mc-btn"
                  [class.mc-btn-primary]="activePotentialBucket() === 'PROBABLE'"
                  data-testid="pm-bucket-probable"
                  (click)="activePotentialBucket.set('PROBABLE')"
                >
                  Probable ({{ pm.probableCount }}) &bull;
                  <span class="mc-amount">{{ pm.probableTotalAmount | mcIndianCurrency }}</span>
                </button>
                <button
                  type="button"
                  role="tab"
                  class="mc-btn"
                  [class.mc-btn-primary]="activePotentialBucket() === 'UNMATCHED_BANK'"
                  data-testid="pm-bucket-unmatched-bank"
                  (click)="activePotentialBucket.set('UNMATCHED_BANK')"
                >
                  Unmatched Bank ({{ pm.unmatchedBankCount }})
                </button>
                <button
                  type="button"
                  role="tab"
                  class="mc-btn"
                  [class.mc-btn-primary]="activePotentialBucket() === 'UNMATCHED_BOOKS'"
                  data-testid="pm-bucket-unmatched-books"
                  (click)="activePotentialBucket.set('UNMATCHED_BOOKS')"
                >
                  Unmatched Books ({{ pm.unmatchedBooksCount }})
                </button>
              </div>
            </header>

            @if (activePotentialBucket() === 'EXACT') {
              <table class="mc-table" data-testid="pm-exact-table">
                <thead>
                  <tr>
                    <th>Voucher / Book Date</th>
                    <th>Statement Date (&Delta;d)</th>
                    <th>Instrument / UTR</th>
                    <th>Book &harr; Bank Narration</th>
                    <th class="num-col">Amount</th>
                    <th>Confidence</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  @for (m of pm.exactMatches; track m.matchId) {
                    <tr
                      [class.row-selected]="focusedMatchId() === m.matchId"
                      (click)="focusedMatchId.set(m.matchId)"
                    >
                      <td>
                        <mc-code-badge [code]="m.voucherNumber" />
                        <div class="muted-small">{{ m.voucherDate }}</div>
                      </td>
                      <td>
                        {{ m.statementTxnDate }}
                        <span class="muted-small">({{ m.dayDelta }}d)</span>
                      </td>
                      <td>
                        @if (m.bookInstrumentNo || m.utrReference) {
                          <mc-code-badge [code]="m.bookInstrumentNo || m.utrReference || ''" />
                        } @else {
                          <span>—</span>
                        }
                      </td>
                      <td>
                        <div>{{ m.partyOrNarration }}</div>
                        <div class="muted-small">{{ m.statementDescription }}</div>
                      </td>
                      <td class="mc-amount num-col">{{ m.amount | mcIndianCurrency }}</td>
                      <td class="mc-amount">{{ m.confidenceScore }}%</td>
                      <td>
                        <button
                          type="button"
                          class="mc-btn mc-btn-danger"
                          [attr.data-testid]="'pm-unmatch-btn-' + m.matchId"
                          (click)="unmatchBrsPair(m)"
                        >
                          Unmatch (Alt+U)
                        </button>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="7" class="empty-cell">No confirmed exact matches.</td>
                    </tr>
                  }
                </tbody>
              </table>
            } @else if (activePotentialBucket() === 'PROBABLE') {
              <table class="mc-table" data-testid="pm-probable-table">
                <thead>
                  <tr>
                    <th>Voucher / Date</th>
                    <th>Bank Date (&Delta;d)</th>
                    <th>Instrument / UTR</th>
                    <th>Book &harr; Bank Narration</th>
                    <th class="num-col">Amount</th>
                    <th>Confidence</th>
                    <th>Review Action</th>
                  </tr>
                </thead>
                <tbody>
                  @for (m of pm.probableMatches; track m.matchId) {
                    <tr
                      [class.row-selected]="focusedMatchId() === m.matchId"
                      (click)="focusedMatchId.set(m.matchId)"
                    >
                      <td>
                        <mc-code-badge [code]="m.voucherNumber" />
                        <div class="muted-small">{{ m.voucherDate }}</div>
                      </td>
                      <td>
                        {{ m.statementTxnDate }}
                        <span class="muted-small">(&Delta;{{ m.dayDelta }}d)</span>
                      </td>
                      <td>
                        @if (m.statementInstrumentNo || m.utrReference) {
                          <mc-code-badge [code]="m.statementInstrumentNo || m.utrReference || ''" />
                        } @else {
                          <span>—</span>
                        }
                      </td>
                      <td>
                        <div>{{ m.partyOrNarration }}</div>
                        <div class="muted-small">{{ m.statementDescription }}</div>
                      </td>
                      <td class="mc-amount num-col">{{ m.amount | mcIndianCurrency }}</td>
                      <td>
                        <span class="mc-badge mc-badge-warning mc-amount">{{ m.confidenceScore }}%</span>
                      </td>
                      <td>
                        <div class="inline-reconcile">
                          <button
                            type="button"
                            class="mc-btn mc-btn-primary"
                            [attr.data-testid]="'pm-accept-btn-' + m.matchId"
                            (click)="acceptProbableMatch(m)"
                          >
                            Accept (Alt+A)
                          </button>
                          <button
                            type="button"
                            class="mc-btn mc-btn-danger"
                            [attr.data-testid]="'pm-reject-btn-' + m.matchId"
                            (click)="rejectProbableMatch(m)"
                          >
                            Reject (Alt+R)
                          </button>
                        </div>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="7" class="empty-cell">No probable matches awaiting review.</td>
                    </tr>
                  }
                </tbody>
              </table>
            } @else if (activePotentialBucket() === 'UNMATCHED_BANK') {
              <div class="pm-action-bar">
                <span>
                  Withdrawals: <strong class="mc-amount">{{ pm.unmatchedBankWithdrawalTotal | mcIndianCurrency }}</strong>
                  &bull; Deposits: <strong class="mc-amount">{{ pm.unmatchedBankDepositTotal | mcIndianCurrency }}</strong>
                </span>
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="pm-consolidate-vch-btn"
                  [disabled]="selectedStatementLineIds().size === 0"
                  (click)="openCreateVoucherFromSelectedLines()"
                >
                  Create / Consolidate Voucher (Alt+V) ({{ selectedStatementLineIds().size }})
                </button>
              </div>
              <table class="mc-table" data-testid="pm-unmatched-bank-table">
                <thead>
                  <tr>
                    <th class="sel-col">Sel</th>
                    <th>Value Date</th>
                    <th>Inst / UTR</th>
                    <th>Description</th>
                    <th class="num-col">Withdrawal</th>
                    <th class="num-col">Deposit</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  @for (line of pm.unmatchedInBank; track line.id) {
                    <tr [class.row-selected]="selectedStatementLineIds().has(line.id)">
                      <td>
                        <input
                          type="checkbox"
                          [attr.data-testid]="'pm-stmt-chk-' + line.id"
                          [checked]="selectedStatementLineIds().has(line.id)"
                          (change)="toggleStatementLineSelection(line.id)"
                          aria-label="Select unmatched bank statement line"
                        />
                      </td>
                      <td>{{ line.valueDate }}</td>
                      <td>
                        @if (line.instrumentNo || line.utrReference) {
                          <mc-code-badge [code]="line.instrumentNo || line.utrReference || ''" />
                        } @else {
                          <span>—</span>
                        }
                      </td>
                      <td>{{ line.description }}</td>
                      <td class="mc-amount num-col">{{ line.debitAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ line.creditAmount | mcIndianCurrency }}</td>
                      <td>
                        <button
                          type="button"
                          class="mc-btn mc-btn-secondary"
                          [attr.data-testid]="'pm-create-single-vch-' + line.id"
                          (click)="openCreateVoucherForSingleLine(line)"
                        >
                          Create Voucher (Alt+C)
                        </button>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="7" class="empty-cell">Zero unmatched bank lines remaining.</td>
                    </tr>
                  }
                </tbody>
              </table>
            } @else {
              <div class="pm-action-bar">
                <span>
                  Unmatched Books Dr: <strong class="mc-amount">{{ pm.unmatchedBooksDrTotal | mcIndianCurrency }}</strong>
                  &bull; Cr: <strong class="mc-amount">{{ pm.unmatchedBooksCrTotal | mcIndianCurrency }}</strong>
                </span>
              </div>
              <table class="mc-table" data-testid="pm-unmatched-books-table">
                <thead>
                  <tr>
                    <th>Voucher / Date</th>
                    <th>Instrument</th>
                    <th>Particulars</th>
                    <th class="num-col">Dr</th>
                    <th class="num-col">Cr</th>
                    <th>Set Bank Date</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of pm.unmatchedInBooks; track row.bankAllocationId) {
                    <tr>
                      <td>
                        <mc-code-badge [code]="row.voucherNumber" />
                        <div class="muted-small">{{ row.voucherDate }}</div>
                      </td>
                      <td>
                        @if (row.instrumentNo) {
                          <mc-code-badge [code]="row.instrumentNo" />
                        } @else {
                          <span>{{ row.transactionType }}</span>
                        }
                      </td>
                      <td>{{ row.partyOrNarration }}</td>
                      <td class="mc-amount num-col">{{ row.debitAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.creditAmount | mcIndianCurrency }}</td>
                      <td>
                        <div class="inline-reconcile">
                          <input
                            type="date"
                            class="mc-input"
                            [ngModel]="bankersDateFor(row)"
                            (ngModelChange)="setBankersDate(row.bankAllocationId, $event)"
                            aria-label="Bankers Date"
                          />
                          <button type="button" class="mc-btn mc-btn-primary" (click)="manualReconcile(row)">
                            Set
                          </button>
                        </div>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="6" class="empty-cell">All book entries are reconciled.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          </section>
        }

        @if (brsSummary(); as brs) {
          <div class="brs-split">
            <!-- Book Allocations (Unreconciled + Optional Reconciled) -->
            <section class="mc-card panel-card">
              <header class="panel-head">
                <h2>
                  @if (brsIncludeReconciled()) {
                    Book Allocations ({{ visibleBookAllocations().length }} incl. reconciled)
                  } @else {
                    Unreconciled Book Allocations ({{ brs.unreconciledAllocations.length }})
                  }
                </h2>
              </header>
              <table class="mc-table" data-testid="brs-unreconciled-table">
                <thead>
                  <tr>
                    <th>Vch Date / No</th>
                    <th>Instrument</th>
                    <th>Particulars</th>
                    <th class="num-col">Dr (Receipt)</th>
                    <th class="num-col">Cr (Payment)</th>
                    <th>Bankers Date (Manual)</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of visibleBookAllocations(); track row.bankAllocationId) {
                    <tr [class.row-reconciled]="row.reconciled">
                      <td>
                        <div>{{ row.voucherDate }}</div>
                        <mc-code-badge [code]="row.voucherNumber" />
                      </td>
                      <td>
                        @if (row.instrumentNo) {
                          <mc-code-badge [code]="row.instrumentNo" />
                        } @else {
                          <span>{{ row.transactionType }}</span>
                        }
                        @if (row.transferModeRef) {
                          <div class="muted-small mc-code">{{ row.transferModeRef }}</div>
                        }
                      </td>
                      <td>
                        <div>{{ row.partyOrNarration }}</div>
                        @if (brsShowFavouringName() && (row.favouringName || row.bankName)) {
                          <div class="muted-small">
                            Favouring: {{ row.favouringName || '—' }}
                            @if (row.bankName) {
                              ({{ row.bankName }})
                            }
                          </div>
                        }
                        @if (brsShowRemarks() && row.remarks) {
                          <div class="muted-small">Remark: {{ row.remarks }}</div>
                        }
                      </td>
                      <td class="mc-amount num-col">{{ row.debitAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.creditAmount | mcIndianCurrency }}</td>
                      <td>
                        <div class="inline-reconcile">
                          <input
                            type="date"
                            class="mc-input"
                            [attr.data-testid]="'brs-bankers-date-' + row.bankAllocationId"
                            [ngModel]="bankersDateFor(row)"
                            (ngModelChange)="setBankersDate(row.bankAllocationId, $event)"
                            aria-label="Bankers Date"
                          />
                          <button
                            type="button"
                            class="mc-btn mc-btn-primary"
                            [attr.data-testid]="'brs-reconcile-btn-' + row.bankAllocationId"
                            (click)="manualReconcile(row)"
                          >
                            Set
                          </button>
                          @if (row.reconciled || row.bankersDate) {
                            <button
                              type="button"
                              class="mc-btn mc-btn-danger"
                              [attr.data-testid]="'brs-clear-date-btn-' + row.bankAllocationId"
                              (click)="clearBankersDate(row)"
                            >
                              Clear
                            </button>
                          }
                        </div>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="6" class="empty-cell">
                        All company book bank entries are reconciled!
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </section>

            <!-- Statement Lines & Auto-Matched Pairs -->
            <section class="mc-card panel-card">
              <header class="panel-head">
                <h2>
                  Unmatched Bank Statement Lines ({{ brs.unmatchedStatementLines.length }}) &amp;
                  Matched ({{ brs.matches.length }})
                </h2>
                @if (brs.unmatchedStatementLines.length > 0) {
                  <button
                    type="button"
                    class="mc-btn mc-btn-primary"
                    data-testid="brs-create-vch-from-lines-btn"
                    [disabled]="selectedStatementLineIds().size === 0"
                    (click)="openCreateVoucherFromSelectedLines()"
                  >
                    Create / Consolidate Voucher (Alt+V) ({{ selectedStatementLineIds().size }})
                  </button>
                }
              </header>
              <table class="mc-table" data-testid="brs-statement-table">
                <thead>
                  <tr>
                    <th class="sel-col">Sel</th>
                    <th>Value Date</th>
                    <th>Inst. No</th>
                    <th>Bank Narration</th>
                    <th class="num-col">Withdrawal</th>
                    <th class="num-col">Deposit</th>
                    <th>Voucher</th>
                  </tr>
                </thead>
                <tbody>
                  @for (st of brs.unmatchedStatementLines; track st.id) {
                    <tr [class.row-selected]="selectedStatementLineIds().has(st.id)">
                      <td>
                        <input
                          type="checkbox"
                          [attr.data-testid]="'brs-stmt-chk-' + st.id"
                          [checked]="selectedStatementLineIds().has(st.id)"
                          (change)="toggleStatementLineSelection(st.id)"
                          aria-label="Select bank statement line"
                        />
                      </td>
                      <td>{{ st.valueDate }}</td>
                      <td>
                        @if (st.instrumentNo || st.utrReference) {
                          <mc-code-badge [code]="st.instrumentNo || st.utrReference || ''" />
                        } @else {
                          <span>—</span>
                        }
                      </td>
                      <td>{{ st.description }}</td>
                      <td class="mc-amount num-col">{{ st.debitAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ st.creditAmount | mcIndianCurrency }}</td>
                      <td>
                        <button
                          type="button"
                          class="mc-btn mc-btn-secondary"
                          [attr.data-testid]="'brs-single-vch-btn-' + st.id"
                          (click)="openCreateVoucherForSingleLine(st)"
                        >
                          + Vch
                        </button>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="7" class="empty-cell">
                        Zero unmatched bank statement lines remaining.
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </section>
          </div>

          <!-- Authentic Tally BRS Reconciliation Footer -->
          <footer class="mc-card brs-recon-footer" data-testid="brs-recon-footer">
            <div class="recon-grid">
              <div class="recon-row">
                <span>Balance as per Company Books:</span>
                <strong class="mc-amount" data-testid="brs-company-books-bal">
                  {{ brs.balanceAsPerCompanyBooks | mcIndianCurrency }}
                </strong>
              </div>
              <div class="recon-row">
                <span>Amounts not reflected in Bank (Dr / Cr):</span>
                <span class="mc-amount" data-testid="brs-unreflected-amounts">
                  {{ brs.amountsNotReflectedInBankDr | mcIndianCurrency }} Dr /
                  {{ brs.amountsNotReflectedInBankCr | mcIndianCurrency }} Cr
                </span>
              </div>
              <div class="recon-row">
                <span>Balance as per Bank (Computed):</span>
                <strong class="mc-amount" data-testid="brs-computed-bank-bal">
                  {{ brs.balanceAsPerBankComputed | mcIndianCurrency }}
                </strong>
              </div>
              <div class="recon-row">
                <span>Statement Closing Balance:</span>
                <strong class="mc-amount" data-testid="brs-statement-closing-bal">
                  {{ brs.statementClosingBalance | mcIndianCurrency }}
                </strong>
                @if (brsDifferenceWire() === '0.00') {
                  <span class="mc-badge mc-badge-jade" data-testid="brs-reconciled-badge">
                    Reconciled (0.00 Diff)
                  </span>
                } @else {
                  <span class="mc-badge mc-badge-warning mc-amount" data-testid="brs-diff-badge">
                    Diff: {{ brsDifferenceWire() | mcIndianCurrency }}
                  </span>
                }
              </div>
            </div>
          </footer>
        }
      }

      <!-- ================================================================= -->
      <!-- TAB 2: CHEQUE BOOKS & 7-BUCKET CHEQUE REGISTER                    -->
      <!-- ================================================================= -->
      @if (activeTab() === 'CHEQUE_BOOKS') {
        <section class="mc-card toolbar-card">
          <div class="toolbar-controls">
            <div class="mode-toggle">
              <button
                type="button"
                class="mc-btn"
                [class.mc-btn-primary]="chequeSubView() === 'BOOKS'"
                data-testid="chq-subview-books-btn"
                (click)="setChequeSubView('BOOKS')"
              >
                Cheque Books &amp; Ranges
              </button>
              <button
                type="button"
                class="mc-btn"
                [class.mc-btn-primary]="chequeSubView() === 'REGISTER'"
                data-testid="chq-subview-register-btn"
                (click)="setChequeSubView('REGISTER')"
              >
                7-Bucket Cheque Register
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="chq-goto-printing-btn"
                (click)="switchTab('CHEQUE_PRINTING')"
              >
                Cheque Printing (F6)
              </button>
            </div>

            @if (chequeSubView() === 'REGISTER') {
              <label class="ctrl-grp">
                <span>Filter Bank</span>
                <select
                  class="mc-select"
                  data-testid="chq-reg-bank-filter"
                  [ngModel]="selectedBankLedgerId()"
                  (ngModelChange)="selectedBankLedgerId.set($event); loadChequeRegister()"
                >
                  <option value="">All Banks</option>
                  @for (bl of bankLedgers(); track bl.id) {
                    <option [value]="bl.id">{{ bl.name }}</option>
                  }
                </select>
              </label>

              <label class="ctrl-grp">
                <span>Search Instrument / Party</span>
                <input
                  type="search"
                  class="mc-input"
                  data-testid="chq-reg-search-input"
                  [ngModel]="chequeRegSearch()"
                  (ngModelChange)="chequeRegSearch.set($event)"
                  placeholder="Cheque No or Payee..."
                />
              </label>

              <button type="button" class="mc-btn" data-testid="chq-reg-load-btn" (click)="loadChequeRegister()">
                Filter
              </button>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="printChequeRegisterPdf()">
                <mc-icon name="print" [size]="16" />
                <span>Print Register (Ctrl+P)</span>
              </button>
            }
          </div>
        </section>

        @if (chequeSubView() === 'REGISTER') {
          @if (chequeRegister(); as reg) {
            <!-- 7 Canonical TallyPrime Cheque Register Status Buckets -->
            <section class="chq-buckets-grid" data-testid="chq-register-buckets">
              <button
                type="button"
                class="mc-card bucket-card"
                [class.bucket-active]="chequeRegBucketFilter() === 'AVAILABLE'"
                data-testid="chq-bucket-AVAILABLE"
                (click)="filterChequeBucket('AVAILABLE')"
              >
                <span class="kpi-label">Available</span>
                <strong class="mc-amount">{{ reg.buckets.availableCount }}</strong>
              </button>
              <button
                type="button"
                class="mc-card bucket-card"
                [class.bucket-active]="chequeRegBucketFilter() === 'UNRECONCILED'"
                data-testid="chq-bucket-UNRECONCILED"
                (click)="filterChequeBucket('UNRECONCILED')"
              >
                <span class="kpi-label">Unreconciled</span>
                <strong class="mc-amount">{{ reg.buckets.unreconciledCount }}</strong>
                <span class="muted-small mc-amount">{{ reg.buckets.unreconciledAmount | mcIndianCurrency }}</span>
              </button>
              <button
                type="button"
                class="mc-card bucket-card"
                [class.bucket-active]="chequeRegBucketFilter() === 'RECONCILED'"
                data-testid="chq-bucket-RECONCILED"
                (click)="filterChequeBucket('RECONCILED')"
              >
                <span class="kpi-label">Reconciled</span>
                <strong class="mc-amount">{{ reg.buckets.reconciledCount }}</strong>
                <span class="muted-small mc-amount">{{ reg.buckets.reconciledAmount | mcIndianCurrency }}</span>
              </button>
              <button
                type="button"
                class="mc-card bucket-card"
                [class.bucket-active]="chequeRegBucketFilter() === 'BLANK'"
                data-testid="chq-bucket-BLANK"
                (click)="filterChequeBucket('BLANK')"
              >
                <span class="kpi-label">Blank</span>
                <strong class="mc-amount">{{ reg.buckets.blankCount }}</strong>
              </button>
              <button
                type="button"
                class="mc-card bucket-card"
                [class.bucket-active]="chequeRegBucketFilter() === 'CANCELLED'"
                data-testid="chq-bucket-CANCELLED"
                (click)="filterChequeBucket('CANCELLED')"
              >
                <span class="kpi-label">Cancelled</span>
                <strong class="mc-amount">{{ reg.buckets.cancelledCount }}</strong>
              </button>
              <button
                type="button"
                class="mc-card bucket-card"
                [class.bucket-active]="chequeRegBucketFilter() === 'POST_DATED'"
                data-testid="chq-bucket-POST_DATED"
                (click)="filterChequeBucket('POST_DATED')"
              >
                <span class="kpi-label">Post-Dated</span>
                <strong class="mc-amount">{{ reg.buckets.postDatedCount }}</strong>
                <span class="muted-small mc-amount">{{ reg.buckets.postDatedAmount | mcIndianCurrency }}</span>
              </button>
              <button
                type="button"
                class="mc-card bucket-card"
                [class.bucket-active]="chequeRegBucketFilter() === 'OUT_OF_RANGE'"
                data-testid="chq-bucket-OUT_OF_RANGE"
                (click)="filterChequeBucket('OUT_OF_RANGE')"
              >
                <span class="kpi-label">Out of Range</span>
                <strong class="mc-amount">{{ reg.buckets.outOfRangeCount }}</strong>
                <span class="muted-small mc-amount">{{ reg.buckets.outOfRangeAmount | mcIndianCurrency }}</span>
              </button>
            </section>

            <section class="mc-card panel-card">
              <header class="panel-head">
                <h2>
                  Cheque Register Entries ({{ reg.entries.length }})
                  @if (chequeRegBucketFilter() !== 'ALL') {
                    — Filter: {{ chequeRegBucketFilter() }}
                  }
                </h2>
                @if (chequeRegBucketFilter() !== 'ALL') {
                  <button type="button" class="mc-btn" (click)="filterChequeBucket('ALL')">
                    Show All Buckets
                  </button>
                }
              </header>
              <table class="mc-table" data-testid="chq-register-entries-table">
                <thead>
                  <tr>
                    <th>Cheque No</th>
                    <th>Bank / Book</th>
                    <th>Bucket</th>
                    <th>Voucher / Date</th>
                    <th>Payee</th>
                    <th class="num-col">Amount</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  @for (entry of reg.entries; track (entry.leafId || entry.chequeNumber + '-' + entry.journalId)) {
                    <tr
                      [class.row-selected]="focusedChequeEntry()?.leafId === entry.leafId && entry.leafId !== null"
                      (click)="focusedChequeEntry.set(entry)"
                    >
                      <td><mc-code-badge [code]="entry.chequeNumber" /></td>
                      <td>
                        <div>{{ entry.bankLedgerName }}</div>
                        <div class="muted-small">{{ entry.bookName || 'Ad-hoc (Out of Range)' }}</div>
                      </td>
                      <td>
                        <span class="mc-badge mc-badge-slate">{{ entry.registerBucket }}</span>
                        @if (entry.cancelReason) {
                          <div class="muted-small">{{ entry.cancelReason }}</div>
                        }
                      </td>
                      <td>
                        @if (entry.voucherNumber) {
                          <mc-code-badge [code]="entry.voucherNumber" />
                          <div class="muted-small">{{ entry.chequeDate || entry.voucherDate }}</div>
                        } @else {
                          <span>—</span>
                        }
                      </td>
                      <td>{{ entry.payeeName || '—' }}</td>
                      <td class="mc-amount num-col">
                        @if (entry.amount) {
                          {{ entry.amount | mcIndianCurrency }}
                        } @else {
                          <span>—</span>
                        }
                      </td>
                      <td>
                        @if (entry.leafId && (entry.registerBucket === 'AVAILABLE' || entry.registerBucket === 'BLANK')) {
                          <div class="inline-reconcile">
                            @if (entry.registerBucket === 'AVAILABLE') {
                              <button
                                type="button"
                                class="mc-btn mc-btn-secondary"
                                [attr.data-testid]="'chq-mark-blank-' + entry.leafId"
                                (click)="$event.stopPropagation(); openChequeStatusModal(entry, 'BLANK')"
                              >
                                Blank (Alt+B)
                              </button>
                            }
                            <button
                              type="button"
                              class="mc-btn mc-btn-danger"
                              [attr.data-testid]="'chq-mark-cancel-' + entry.leafId"
                              (click)="$event.stopPropagation(); openChequeStatusModal(entry, 'CANCELLED')"
                            >
                              Cancel (Alt+X)
                            </button>
                          </div>
                        } @else {
                          <span class="muted-small">—</span>
                        }
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="7" class="empty-cell">No cheque entries match current filters.</td>
                    </tr>
                  }
                </tbody>
              </table>
            </section>
          }
        } @else {
          <div class="brs-split">
            <section class="mc-card panel-card">
              <header class="panel-head">
                <h2>Create Cheque Book Range</h2>
              </header>
              <form class="form-pad" (ngSubmit)="createChequeBook()">
                <label class="ctrl-grp">
                  <span>Bank Ledger</span>
                  @if (bankLedgers().length > 0) {
                    <select
                      name="cbBankId"
                      class="mc-select"
                      data-testid="cb-bank-select"
                      [(ngModel)]="cbBankLedgerId"
                      required
                    >
                      <option value="">-- Select Bank Ledger --</option>
                      @for (bl of bankLedgers(); track bl.id) {
                        <option [value]="bl.id">{{ bl.name }}</option>
                      }
                    </select>
                  } @else {
                    <input
                      type="text"
                      name="cbBankId"
                      class="mc-input mc-code"
                      data-testid="cb-bank-id-input"
                      [(ngModel)]="cbBankLedgerId"
                      required
                    />
                  }
                </label>

                <div class="two-inline">
                  <label class="ctrl-grp">
                    <span>Cheque Book Name</span>
                    <input
                      type="text"
                      name="cbName"
                      class="mc-input"
                      data-testid="cb-name-input"
                      [(ngModel)]="cbBookName"
                      placeholder="HDFC Main Series 2025"
                      required
                    />
                  </label>
                  <label class="ctrl-grp">
                    <span>Prefix (Optional)</span>
                    <input
                      type="text"
                      name="cbPrefix"
                      class="mc-input mc-code"
                      data-testid="cb-prefix-input"
                      [(ngModel)]="cbPrefix"
                      placeholder="e.g. CHQ-"
                    />
                  </label>
                </div>

                <div class="two-inline">
                  <label class="ctrl-grp">
                    <span>From Leaf No (6-digit)</span>
                    <input
                      type="text"
                      name="cbFrom"
                      class="mc-input mc-code"
                      data-testid="cb-from-input"
                      [(ngModel)]="cbFromLeaf"
                      required
                    />
                  </label>
                  <label class="ctrl-grp">
                    <span>To Leaf No (6-digit)</span>
                    <input
                      type="text"
                      name="cbTo"
                      class="mc-input mc-code"
                      data-testid="cb-to-input"
                      [(ngModel)]="cbToLeaf"
                      required
                    />
                  </label>
                </div>

                <div class="muted-small" data-testid="cb-leaf-count-preview">
                  Computed Leaf Count: <strong class="mc-amount">{{ computedChequeBookLeafCount() }}</strong>
                </div>

                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="cb-create-btn"
                >
                  Save Cheque Book
                </button>
              </form>
            </section>

            <section class="mc-card panel-card">
              <header class="panel-head">
                <h2>Cheque Books &amp; Leaf Status</h2>
              </header>
              <table class="mc-table" data-testid="cheque-books-table">
                <thead>
                  <tr>
                    <th>Book Name</th>
                    <th>Range</th>
                    <th>Available / Total</th>
                    <th>Leaves</th>
                  </tr>
                </thead>
                <tbody>
                  @for (bk of chequeBooks(); track bk.id) {
                    <tr>
                      <td>
                        <strong>{{ bk.bookName }}</strong>
                        @if (bk.bankLedgerName) {
                          <div class="muted-small">{{ bk.bankLedgerName }}</div>
                        }
                      </td>
                      <td>
                        <mc-code-badge [code]="bk.fromLeafNo + ' .. ' + bk.toLeafNo" />
                      </td>
                      <td class="mc-amount">{{ bk.availableLeaves }} / {{ bk.totalLeaves }}</td>
                      <td>
                        <button type="button" class="mc-btn" (click)="inspectLeaves(bk.id)">
                          View Leaves
                        </button>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="4" class="empty-cell">No cheque books registered yet.</td>
                    </tr>
                  }
                </tbody>
              </table>

              @if (selectedLeaves().length > 0) {
                <div class="leaves-grid" data-testid="cheque-leaves-list">
                  @for (lf of selectedLeaves(); track lf.id) {
                    <div class="leaf-chip">
                      <mc-code-badge [code]="lf.leafNumber" />
                      <span>{{ lf.status }}</span>
                    </div>
                  }
                </div>
              }
            </section>
          </div>
        }
      }

      <!-- ================================================================= -->
      <!-- TAB 3: CTS-2010 CHEQUE PRINTING                                   -->
      <!-- ================================================================= -->
      @if (activeTab() === 'CHEQUE_PRINTING') {
        <mc-banking-cheque-print
          [bankLedgers]="bankLedgers()"
          [initialBankLedgerId]="selectedBankLedgerId()"
          (statusFeedback)="bannerMessage.set($event)"
        />
      }

      <!-- ================================================================= -->
      <!-- TAB 4: CASH & CHEQUE DEPOSIT SLIPS                                -->
      <!-- ================================================================= -->
      @if (activeTab() === 'DEPOSIT_SLIPS') {
        <mc-banking-deposit-slips
          [bankLedgers]="bankLedgers()"
          [initialBankLedgerId]="selectedBankLedgerId()"
          (statusFeedback)="bannerMessage.set($event)"
        />
      }

      <!-- ================================================================= -->
      <!-- TAB 5: POST-DATED SUMMARY & REGULARIZE PDC                        -->
      <!-- ================================================================= -->
      @if (activeTab() === 'POST_DATED') {
        <mc-banking-post-dated-summary
          [bankLedgers]="bankLedgers()"
          [initialBankLedgerId]="selectedBankLedgerId()"
          (statusFeedback)="bannerMessage.set($event)"
        />
      }

      <!-- ================================================================= -->
      <!-- TAB 6: HUMAN-VERIFIED OCR DOCUMENT STAGING QUEUE                  -->
      <!-- ================================================================= -->
      @if (activeTab() === 'OCR_QUEUE') {
        <div class="mc-status-banner mc-status-pending" data-testid="ocr-airgap-banner" role="note">
          <mc-icon name="warning" [size]="20" />
          <span>
            @if (ocrExternalConnectorEnabled()) {
              <strong>OCR Mode:</strong> Outbound OCR Connector Enabled (Human verification still mandatory before voucher posting).
            } @else {
              <strong>OCR Mode:</strong> Offline Local Staging (Outbound OCR Connector Disabled — air-gapped zero-egress posture).
            }
          </span>
        </div>

        <section class="mc-card panel-card">
          <header class="panel-head">
            <h2>Human-Verified OCR Invoice Staging Queue ({{ ocrDocs().length }})</h2>
            <div class="inline-reconcile">
              <div class="ocr-mode-radios" role="radiogroup" aria-label="OCR Voucher Conversion Mode">
                <label class="inline-chk">
                  <input
                    type="radio"
                    name="ocrDefaultMode"
                    value="DRAFT"
                    data-testid="ocr-mode-draft"
                    [ngModel]="ocrConversionMode()"
                    (ngModelChange)="ocrConversionMode.set($event)"
                  />
                  <span>Convert as DRAFT</span>
                </label>
                <label class="inline-chk">
                  <input
                    type="radio"
                    name="ocrDefaultMode"
                    value="POSTED"
                    data-testid="ocr-mode-posted"
                    [ngModel]="ocrConversionMode()"
                    (ngModelChange)="ocrConversionMode.set($event)"
                  />
                  <span>Convert as POSTED</span>
                </label>
              </div>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="ocr-print-pdf-btn"
                (click)="printOcrQueuePdf()"
              >
                <mc-icon name="print" [size]="16" />
                <span>PDF (Ctrl+P)</span>
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="ocr-stage-sample-btn"
                (click)="openStageOcrModal()"
              >
                <mc-icon name="import" [size]="16" />
                <span>+ Stage Document (Alt+A)</span>
              </button>
            </div>
          </header>

          <table class="mc-table" data-testid="ocr-documents-table">
            <thead>
              <tr>
                <th>File / Provider</th>
                <th>Supplier &amp; GSTIN</th>
                <th>Invoice No &amp; Date</th>
                <th class="num-col">Taxable / GST / Total</th>
                <th class="num-col">Confidence</th>
                <th>Status / Action</th>
              </tr>
            </thead>
            <tbody>
              @for (doc of ocrDocs(); track doc.id) {
                <tr
                  [class.row-selected]="focusedOcrDoc()?.id === doc.id"
                  (click)="focusedOcrDoc.set(doc)"
                >
                  <td>
                    <strong>{{ doc.fileName }}</strong>
                    <div class="muted-small">
                      {{ doc.targetVoucherCategory || doc.documentType }} &bull;
                      {{ doc.ocrProvider || 'LOCAL_MANUAL' }}
                    </div>
                  </td>
                  <td>
                    <div>{{ doc.supplierName }}</div>
                    @if (doc.supplierGstin) {
                      <mc-code-badge [code]="doc.supplierGstin" />
                      @if (doc.gstinValid === false) {
                        <span class="mc-badge mc-badge-danger">Invalid GSTIN</span>
                      }
                    }
                  </td>
                  <td>
                    <mc-code-badge [code]="doc.invoiceNumber" />
                    <div class="muted-small">{{ doc.invoiceDate }}</div>
                    @if (doc.duplicateWarning) {
                      <span
                        class="mc-badge mc-badge-danger"
                        [attr.data-testid]="'ocr-dup-badge-' + doc.id"
                      >
                        Duplicate Invoice Warning
                      </span>
                    }
                  </td>
                  <td class="mc-amount num-col">
                    <strong>{{ doc.totalAmount | mcIndianCurrency }}</strong>
                    <div class="muted-small">
                      Taxable {{ doc.taxableAmount | mcIndianCurrency }} + Tax {{ doc.taxAmount | mcIndianCurrency }}
                    </div>
                  </td>
                  <td class="num-col">
                    <span
                      class="mc-badge mc-amount"
                      [class]="confidenceBadgeClass(doc.confidencePct)"
                      [attr.data-testid]="'ocr-conf-' + doc.id"
                    >
                      {{ doc.confidencePct }}%
                    </span>
                  </td>
                  <td>
                    @if (doc.reviewStatus === 'APPROVED_CONVERTED') {
                      <span class="mc-badge mc-badge-jade" [attr.data-testid]="'ocr-converted-badge-' + doc.id">
                        Converted ({{ doc.conversionMode || 'POSTED' }})
                        @if (doc.convertedVoucherId) {
                          <mc-code-badge [code]="doc.convertedVoucherId" />
                        }
                      </span>
                    } @else if (
                      doc.reviewStatus === 'REJECTED' ||
                      doc.reviewStatus === 'REJECTED_DUPLICATE' ||
                      doc.reviewStatus === 'ARCHIVED'
                    ) {
                      <span class="mc-badge mc-badge-danger" [attr.data-testid]="'ocr-rejected-badge-' + doc.id">
                        {{ doc.reviewStatus }}
                      </span>
                      @if (doc.rejectionReason) {
                        <div class="muted-small">{{ doc.rejectionReason }}</div>
                      }
                    } @else {
                      <div class="inline-reconcile">
                        <button
                          type="button"
                          class="mc-btn mc-btn-secondary"
                          [attr.data-testid]="'ocr-review-btn-' + doc.id"
                          (click)="$event.stopPropagation(); openOcrReviewModal(doc)"
                        >
                          Review &amp; Edit
                        </button>
                        <button
                          type="button"
                          class="mc-btn mc-btn-primary"
                          [attr.data-testid]="'ocr-approve-btn-' + doc.id"
                          (click)="$event.stopPropagation(); approveAndConvertOcr(doc)"
                        >
                          <mc-icon name="approve-shield" [size]="16" />
                          <span>
                            {{ ocrConversionMode() === 'DRAFT' ? 'Convert to Draft' : 'Approve & Post' }}
                          </span>
                        </button>
                        <button
                          type="button"
                          class="mc-btn mc-btn-danger"
                          [attr.data-testid]="'ocr-reject-btn-' + doc.id"
                          (click)="$event.stopPropagation(); openOcrRejectModal(doc)"
                        >
                          Reject
                        </button>
                      </div>
                    }
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="6" class="mc-empty-records">No matching records</td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      }

      <!-- ================================================================= -->
      <!-- TAB 7: PAYROLL HEADS & EMPLOYEE MASTERS                           -->
      <!-- ================================================================= -->
      @if (activeTab() === 'PAYROLL') {
        <div class="brs-split">
          <section class="mc-card panel-card">
            <header class="panel-head">
              <h2>Payroll Pay Heads ({{ payrollHeads().length }})</h2>
            </header>
            <form class="form-pad" (ngSubmit)="createPayHead()">
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Pay Head Name</span>
                  <input
                    type="text"
                    name="payHeadName"
                    class="mc-input"
                    [(ngModel)]="payHeadName"
                    placeholder="Basic Salary"
                    required
                  />
                </label>
                <label class="ctrl-grp">
                  <span>Pay Head Type</span>
                  <select name="payHeadType" class="mc-select" [(ngModel)]="payHeadType">
                    <option value="EARNINGS">Earnings for Employees</option>
                    <option value="DEDUCTIONS">Deductions from Employees</option>
                    <option value="EMPLOYER_CONTRIBUTION">Employer Statutory Contributions</option>
                  </select>
                </label>
              </div>
              <button type="submit" class="mc-btn mc-btn-primary">
                <mc-icon name="save-document" [size]="16" />
                <span>Save Pay Head</span>
              </button>
            </form>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>Pay Head</th>
                  <th>Category</th>
                </tr>
              </thead>
              <tbody>
                @for (ph of payrollHeads(); track ph.id) {
                  <tr>
                    <td><strong>{{ ph.name }}</strong></td>
                    <td><span class="mc-badge mc-badge-slate">{{ ph.headType }}</span></td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="2" class="mc-empty-records">No matching records</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>

          <section class="mc-card panel-card">
            <header class="panel-head">
              <h2>Employee Directory ({{ employees().length }})</h2>
            </header>
            <form class="form-pad" (ngSubmit)="createEmployeeRecord()">
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Employee Code</span>
                  <input
                    type="text"
                    name="empCode"
                    class="mc-input mc-code"
                    [(ngModel)]="empCode"
                    placeholder="EMP-001"
                    required
                  />
                </label>
                <label class="ctrl-grp">
                  <span>Employee Name</span>
                  <input
                    type="text"
                    name="empName"
                    class="mc-input"
                    [(ngModel)]="empName"
                    placeholder="Ananya Sharma"
                    required
                  />
                </label>
              </div>
              <button type="submit" class="mc-btn mc-btn-primary">
                <mc-icon name="save-document" [size]="16" />
                <span>Save Employee</span>
              </button>
            </form>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>Code</th>
                  <th>Employee Name</th>
                </tr>
              </thead>
              <tbody>
                @for (emp of employees(); track emp.id) {
                  <tr>
                    <td><mc-code-badge [code]="emp.employeeCode" /></td>
                    <td>{{ emp.displayName }}</td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="2" class="mc-empty-records">No matching records</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        </div>
      }

      <!-- ================================================================= -->
      <!-- MODALS WITH DEDICATED WAVE 7 KEYBOARD CONTEXTS                    -->
      <!-- ================================================================= -->

      <!-- 1. Statement Import Modal (banking.statementImport) -->
      @if (importModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Import Bank Statement"
          data-testid="stmt-import-modal"
          (keydown.escape)="importModalOpen.set(false)"
        >
          <form class="mc-modal-dialog import-dialog" (ngSubmit)="submitStatementImport()">
            <div class="mc-modal-header">
              <span>Import Electronic Bank Statement (CSV / MT940 / CAMT.053 / Excel)</span>
              <button type="button" class="mc-btn" (click)="importModalOpen.set(false)">Esc</button>
            </div>
            <div class="mc-modal-body form-pad">
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Format</span>
                  <select
                    name="stmtFormat"
                    class="mc-select"
                    data-testid="stmt-format-select"
                    [(ngModel)]="stmtFormat"
                  >
                    <option value="CSV">CSV Statement</option>
                    <option value="MT940">SWIFT MT940</option>
                    <option value="CAMT_053">ISO 20022 CAMT.053</option>
                    <option value="EXCEL">Excel Workbook (.xlsx / .xls)</option>
                  </select>
                </label>
                <label class="ctrl-grp">
                  <span>File Name</span>
                  <input
                    type="text"
                    name="stmtFileName"
                    class="mc-input mc-code"
                    [(ngModel)]="stmtFileName"
                    required
                  />
                </label>
              </div>

              <label class="ctrl-grp">
                <span>Upload Statement File (.csv, .mt940, .xml, .xlsx)</span>
                <input
                  type="file"
                  class="mc-input"
                  data-testid="stmt-file-input"
                  accept=".csv,.txt,.sta,.mt940,.xml,.xlsx,.xls"
                  (change)="onStatementFileSelected($event)"
                />
              </label>

              @if (stmtFormat === 'EXCEL') {
                <div class="muted-small" data-testid="stmt-excel-hint">
                  @if (stmtBase64Content) {
                    Excel binary payload loaded ({{ stmtBase64Content.length }} base64 chars) — ready for Apache POI parsing.
                  } @else {
                    Select an .xlsx / .xls bank statement file or paste base64 workbook bytes below.
                  }
                </div>
              }

              <label class="ctrl-grp">
                <span>Statement Content (CSV / MT940 / XML text)</span>
                <textarea
                  name="stmtRawContent"
                  rows="5"
                  class="mc-input mc-code"
                  data-testid="stmt-raw-textarea"
                  [(ngModel)]="stmtRawContent"
                  placeholder="2025-04-12,CHQ-400101,Supplier Settlement,25000.00,0.00"
                ></textarea>
              </label>
            </div>
            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="importModalOpen.set(false)"
              >
                <mc-icon name="close" [size]="16" />
                <span>Cancel</span>
                @if (modalActionHint('banking.statementImport', 'editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button
                type="submit"
                class="mc-btn mc-btn-primary"
                data-testid="stmt-import-submit-btn"
              >
                <mc-icon name="save-document" [size]="16" />
                <span>Import Statement</span>
                @if (modalActionHint('banking.statementImport', 'banking.importStatement', 'S/s'); as sHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <!-- 2. F12 Configure BRS Modal (banking.brsConfigure) -->
      @if (brsConfigureModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Configure Bank Reconciliation"
          data-testid="brs-configure-modal"
          (keydown.escape)="brsConfigureModalOpen.set(false)"
        >
          <form class="mc-modal-dialog import-dialog" (ngSubmit)="applyBrsConfiguration()">
            <div class="mc-modal-header">
              <span>Configure Bank Reconciliation (F12)</span>
              <button type="button" class="mc-btn" (click)="brsConfigureModalOpen.set(false)">Esc</button>
            </div>
            <div class="mc-modal-body form-pad">
              <label class="inline-chk">
                <input
                  type="checkbox"
                  name="cfgIncRec"
                  data-testid="brs-cfg-include-reconciled"
                  [(ngModel)]="cfgIncludeReconciled"
                />
                <span>Show Reconciled Vouchers (Allows Clearing / Editing Bank Date)</span>
              </label>
              <label class="inline-chk">
                <input
                  type="checkbox"
                  name="cfgRemarks"
                  data-testid="brs-cfg-show-remarks"
                  [(ngModel)]="cfgShowRemarks"
                />
                <span>Show Voucher Narration &amp; Reconciliation Remarks</span>
              </label>
              <label class="inline-chk">
                <input
                  type="checkbox"
                  name="cfgFav"
                  data-testid="brs-cfg-show-favouring"
                  [(ngModel)]="cfgShowFavouringName"
                />
                <span>Show Favouring Name &amp; Counterparty Bank</span>
              </label>
              <label class="inline-chk">
                <input
                  type="checkbox"
                  name="cfgStageProb"
                  [(ngModel)]="cfgStageProbable"
                />
                <span>Stage Probable Auto-BRS Matches for Human Review</span>
              </label>
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>From Date</span>
                  <input type="date" name="cfgFrom" class="mc-input" [(ngModel)]="cfgFromDate" />
                </label>
                <label class="ctrl-grp">
                  <span>To Date</span>
                  <input type="date" name="cfgTo" class="mc-input" [(ngModel)]="cfgToDate" />
                </label>
              </div>
              <label class="ctrl-grp">
                <span>Auto-Match Date Tolerance (0..30 Days)</span>
                <input
                  type="number"
                  min="0"
                  max="30"
                  name="cfgTol"
                  class="mc-input"
                  [(ngModel)]="cfgDateToleranceDays"
                />
              </label>
            </div>
            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="brsConfigureModalOpen.set(false)"
              >
                <span>Cancel</span>
                @if (modalActionHint('banking.brsConfigure', 'editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button type="submit" class="mc-btn mc-btn-primary" data-testid="brs-cfg-apply-btn">
                <span>Apply Configuration</span>
                @if (modalActionHint('banking.brsConfigure', 'banking.brsConfigure', 'A/a'); as aHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ aHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <!-- 3. Create / Consolidate Bank Voucher Modal (banking.brsCreateVoucher) -->
      <mc-brs-create-voucher-modal
        [isOpen]="createVoucherModalOpen()"
        [companyId]="activeCompanyId()"
        [bankLedgerId]="selectedBankLedgerId()"
        [selectedLines]="linesForVoucherCreation()"
        (voucherCreated)="onVoucherCreatedFromBankLines($event)"
        (closed)="createVoucherModalOpen.set(false)"
      />

      <!-- 4. Cheque Leaf Status Mutation Modal (banking.chequeStatus) -->
      @if (chequeStatusTarget(); as chqTarget) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Update Cheque Leaf Status"
          data-testid="chq-status-modal"
          (keydown.escape)="chequeStatusTarget.set(null)"
        >
          <form class="mc-modal-dialog import-dialog" (ngSubmit)="confirmChequeStatusUpdate()">
            <div class="mc-modal-header">
              <span>
                Mark Cheque {{ chqTarget.chequeNumber }} as {{ chequeStatusTargetKind() }}
              </span>
              <button type="button" class="mc-btn" (click)="chequeStatusTarget.set(null)">Esc</button>
            </div>
            <div class="mc-modal-body form-pad">
              <label class="ctrl-grp">
                <span>Target Status</span>
                <select name="chqStKind" class="mc-select" [(ngModel)]="chequeStatusDraftKind">
                  <option value="CANCELLED">CANCELLED (Voided / Damaged)</option>
                  <option value="BLANK">BLANK (Reserved Blank Leaf)</option>
                  <option value="SPOILED">SPOILED (Print Misalignment)</option>
                </select>
              </label>
              <label class="ctrl-grp">
                <span>Mandatory Audit Reason (min 3 characters)</span>
                <input
                  type="text"
                  name="chqStReason"
                  class="mc-input"
                  data-testid="chq-status-reason-input"
                  [(ngModel)]="chequeStatusReason"
                  placeholder="e.g. Damaged during CTS-2010 printer feed"
                  minlength="3"
                  required
                />
              </label>
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="chequeStatusTarget.set(null)">
                <span>Cancel</span>
                @if (modalActionHint('banking.chequeStatus', 'editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button
                type="submit"
                class="mc-btn mc-btn-danger"
                data-testid="chq-status-confirm-btn"
                [disabled]="chequeStatusReason.trim().length < 3"
              >
                <span>Confirm Status Change</span>
                @if (modalActionHint('banking.chequeStatus', 'banking.chequeMarkCancelled', 'S/s'); as sHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <!-- 5. Stage New OCR Document Modal (banking.ocrStaging) -->
      @if (stageNewOcrDocModal()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Stage OCR Document"
          data-testid="ocr-stage-modal"
          (keydown.escape)="stageNewOcrDocModal.set(false)"
        >
          <form class="mc-modal-dialog import-dialog" (ngSubmit)="submitNewOcrDoc()">
            <div class="mc-modal-header">
              <span>Stage Extracted Invoice for Human Review</span>
              <button type="button" class="mc-btn" (click)="stageNewOcrDocModal.set(false)">Esc</button>
            </div>
            <div class="mc-modal-body form-pad">
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Target Category</span>
                  <select name="ocrCategory" class="mc-select" [(ngModel)]="ocrCategory">
                    <option value="PURCHASE">Purchase Invoice</option>
                    <option value="EXPENSE_PAYMENT">Expense Payment</option>
                    <option value="SALES">Sales Invoice</option>
                    <option value="CREDIT_NOTE">Credit Note</option>
                    <option value="DEBIT_NOTE">Debit Note</option>
                  </select>
                </label>
                <label class="ctrl-grp">
                  <span>Supplier Name</span>
                  <input type="text" name="ocrSupplier" class="mc-input" [(ngModel)]="ocrSupplier" required />
                </label>
              </div>
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Supplier GSTIN</span>
                  <input type="text" name="ocrGstin" class="mc-input mc-code" [(ngModel)]="ocrGstin" />
                </label>
                <label class="ctrl-grp">
                  <span>Invoice No</span>
                  <input type="text" name="ocrInvNo" class="mc-input mc-code" [(ngModel)]="ocrInvNo" required />
                </label>
              </div>
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Invoice Date</span>
                  <input type="date" name="ocrInvDate" class="mc-input" [(ngModel)]="ocrInvDate" required />
                </label>
                <label class="ctrl-grp">
                  <span>Total Amount</span>
                  <input type="text" name="ocrTotal" class="mc-input mc-amount" [(ngModel)]="ocrTotal" required />
                </label>
              </div>
              <div class="four-inline">
                <label class="ctrl-grp">
                  <span>CGST</span>
                  <input type="text" name="ocrCgst" class="mc-input mc-amount" [(ngModel)]="ocrCgst" />
                </label>
                <label class="ctrl-grp">
                  <span>SGST</span>
                  <input type="text" name="ocrSgst" class="mc-input mc-amount" [(ngModel)]="ocrSgst" />
                </label>
                <label class="ctrl-grp">
                  <span>IGST</span>
                  <input type="text" name="ocrIgst" class="mc-input mc-amount" [(ngModel)]="ocrIgst" />
                </label>
                <label class="ctrl-grp">
                  <span>Cess</span>
                  <input type="text" name="ocrCess" class="mc-input mc-amount" [(ngModel)]="ocrCess" />
                </label>
              </div>
              <label class="inline-chk">
                <input
                  type="checkbox"
                  name="ocrUseExt"
                  data-testid="ocr-use-external-chk"
                  [(ngModel)]="ocrUseExternalConnector"
                />
                <span>Use External Outbound OCR Connector (Disabled by Default in Air-Gapped Mode)</span>
              </label>
            </div>
            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="stageNewOcrDocModal.set(false)"
              >
                <mc-icon name="close" [size]="16" />
                <span>Cancel</span>
                @if (modalActionHint('banking.ocrStaging', 'editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button type="submit" class="mc-btn mc-btn-primary" data-testid="ocr-stage-submit-btn">
                <mc-icon name="save-document" [size]="16" />
                <span>Stage Document</span>
                @if (modalActionHint('banking.ocrStaging', 'banking.ocrStageDocument', 'S/s'); as sHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <!-- 6. OCR Review, Override & Convert Modal (banking.ocrReview) -->
      @if (reviewingOcrDoc(); as rev) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Review and Edit OCR Document"
          data-testid="ocr-review-modal"
          (keydown.escape)="reviewingOcrDoc.set(null)"
        >
          <div class="mc-modal-dialog ocr-review-dialog">
            <div class="mc-modal-header">
              <span>Review &amp; Override OCR Extraction — {{ rev.fileName }}</span>
              <button type="button" class="mc-btn" (click)="reviewingOcrDoc.set(null)">Esc</button>
            </div>
            <div class="mc-modal-body form-pad">
              @if (rev.duplicateWarning) {
                <div class="mc-status-banner mc-status-error" data-testid="ocr-review-dup-banner" role="alert">
                  <mc-icon name="warning" [size]="20" />
                  <span>
                    Duplicate Supplier Invoice Detected!
                    @if (rev.duplicateOfJournalId) {
                      Existing Journal: <mc-code-badge [code]="rev.duplicateOfJournalId" />
                    }
                    @if (rev.duplicateOfDocId) {
                      Existing Staged Doc: <mc-code-badge [code]="rev.duplicateOfDocId" />
                    }
                  </span>
                </div>
              }

              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Supplier Name</span>
                  <input
                    type="text"
                    class="mc-input"
                    data-testid="ocr-rev-supplier-input"
                    [(ngModel)]="revSupplierName"
                  />
                </label>
                <label class="ctrl-grp">
                  <span>
                    Supplier GSTIN
                    @if (revSupplierGstin.trim()) {
                      <span
                        class="mc-badge"
                        [class]="revGstinValid() ? 'mc-badge-jade' : 'mc-badge-danger'"
                        data-testid="ocr-rev-gstin-status"
                      >
                        {{ revGstinValid() ? 'Mod-36 Valid' : 'Invalid Checksum' }}
                      </span>
                    }
                  </span>
                  <input
                    type="text"
                    class="mc-input mc-code"
                    data-testid="ocr-rev-gstin-input"
                    [(ngModel)]="revSupplierGstin"
                  />
                </label>
              </div>

              <div class="three-inline">
                <label class="ctrl-grp">
                  <span>Invoice No</span>
                  <input type="text" class="mc-input mc-code" data-testid="ocr-rev-invno-input" [(ngModel)]="revInvoiceNumber" />
                </label>
                <label class="ctrl-grp">
                  <span>Invoice Date</span>
                  <input type="date" class="mc-input" [(ngModel)]="revInvoiceDate" />
                </label>
                <label class="ctrl-grp">
                  <span>Taxable Amount</span>
                  <input type="text" class="mc-input mc-amount" data-testid="ocr-rev-taxable-input" [(ngModel)]="revTaxableAmount" />
                </label>
              </div>

              <div class="four-inline">
                <label class="ctrl-grp">
                  <span>CGST</span>
                  <input type="text" class="mc-input mc-amount" data-testid="ocr-rev-cgst-input" [(ngModel)]="revCgstAmount" />
                </label>
                <label class="ctrl-grp">
                  <span>SGST</span>
                  <input type="text" class="mc-input mc-amount" data-testid="ocr-rev-sgst-input" [(ngModel)]="revSgstAmount" />
                </label>
                <label class="ctrl-grp">
                  <span>IGST</span>
                  <input type="text" class="mc-input mc-amount" data-testid="ocr-rev-igst-input" [(ngModel)]="revIgstAmount" />
                </label>
                <label class="ctrl-grp">
                  <span>Cess</span>
                  <input type="text" class="mc-input mc-amount" data-testid="ocr-rev-cess-input" [(ngModel)]="revCessAmount" />
                </label>
              </div>

              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Total Invoice Amount (ExactDecimal)</span>
                  <input type="text" class="mc-input mc-amount" data-testid="ocr-rev-total-input" [(ngModel)]="revTotalAmount" />
                </label>
                <div class="ctrl-grp">
                  <span>Computed Sum Check (Taxable + GST)</span>
                  <div class="mc-amount" data-testid="ocr-rev-computed-sum">
                    {{ revComputedTotalWire() | mcIndianCurrency }}
                    @if (revTotalsMatch()) {
                      <span class="mc-badge mc-badge-jade">Exact Match</span>
                    } @else {
                      <span class="mc-badge mc-badge-warning">Check Total</span>
                    }
                  </div>
                </div>
              </div>

              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Conversion Mode</span>
                  <select
                    class="mc-select"
                    data-testid="ocr-rev-conversion-mode"
                    [ngModel]="ocrConversionMode()"
                    (ngModelChange)="ocrConversionMode.set($event)"
                  >
                    <option value="DRAFT">DRAFT (Maker-Checker Review Before GL Posting)</option>
                    <option value="POSTED">POSTED (Immediate Double-Entry GL Posting)</option>
                  </select>
                </label>
                @if (rev.duplicateWarning) {
                  <label class="inline-chk">
                    <input
                      type="checkbox"
                      data-testid="ocr-rev-dup-override-chk"
                      [(ngModel)]="revAllowDuplicateOverride"
                    />
                    <span>Explicitly Override Duplicate Invoice Guard</span>
                  </label>
                }
              </div>
            </div>

            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="reviewingOcrDoc.set(null)">
                <span>Close</span>
                @if (modalActionHint('banking.ocrReview', 'editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="ocr-rev-save-btn"
                (click)="saveOcrOverrides()"
              >
                <span>Save Overrides</span>
                @if (modalActionHint('banking.ocrReview', 'banking.ocrEditFields', 'S/s'); as sHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
                }
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="ocr-rev-convert-btn"
                (click)="convertReviewedOcrDoc()"
              >
                <span>
                  Convert as {{ ocrConversionMode() }}
                </span>
                @if (modalActionHint('banking.ocrReview', 'banking.ocrConvertVoucher', 'V/v'); as vHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ vHint }}]</span>
                }
              </button>
            </div>
          </div>
        </div>
      }

      <!-- 7. OCR Reject / Archive Modal (banking.ocrReject) -->
      @if (rejectingOcrDoc(); as rej) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Reject OCR Document"
          data-testid="ocr-reject-modal"
          (keydown.escape)="rejectingOcrDoc.set(null)"
        >
          <form class="mc-modal-dialog import-dialog" (ngSubmit)="confirmRejectOcrDoc()">
            <div class="mc-modal-header">
              <span>Reject / Archive OCR Document — {{ rej.invoiceNumber }}</span>
              <button type="button" class="mc-btn" (click)="rejectingOcrDoc.set(null)">Esc</button>
            </div>
            <div class="mc-modal-body form-pad">
              <label class="ctrl-grp">
                <span>Disposition</span>
                <select name="ocrRejStatus" class="mc-select" data-testid="ocr-rej-status-select" [(ngModel)]="ocrRejectStatus">
                  <option value="REJECTED">REJECTED (Invalid / Unmatched Document)</option>
                  <option value="REJECTED_DUPLICATE">REJECTED_DUPLICATE (Already Entered)</option>
                  <option value="ARCHIVED">ARCHIVED (Reference Only)</option>
                </select>
              </label>
              <label class="ctrl-grp">
                <span>Mandatory Reason (min 5 characters)</span>
                <input
                  type="text"
                  name="ocrRejReason"
                  class="mc-input"
                  data-testid="ocr-rej-reason-input"
                  [(ngModel)]="ocrRejectReason"
                  placeholder="e.g. Duplicate supplier invoice already booked in PUR-0014"
                  minlength="5"
                  required
                />
              </label>
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="rejectingOcrDoc.set(null)">
                <span>Cancel</span>
                @if (modalActionHint('banking.ocrReject', 'editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button
                type="submit"
                class="mc-btn mc-btn-danger"
                data-testid="ocr-rej-confirm-btn"
                [disabled]="ocrRejectReason.trim().length < 5"
              >
                <span>Confirm Reject</span>
                @if (modalActionHint('banking.ocrReject', 'banking.ocrRejectDocument', 'R/r'); as rHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ rHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <footer class="mc-card nav-footer">
        <a routerLink="/app/reports/cash-flow" class="mc-btn">Cash Flow Statement</a>
        <a routerLink="/app/reports/balance-sheet" class="mc-btn">Balance Sheet</a>
      </footer>
    </div>
  `,
  styles: `
    .bnk-page {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .bnk-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .bnk-header h1 {
      margin: 0.15rem 0 0.1rem;
      font-size: 1.12rem;
      font-weight: 700;
    }

    .bnk-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }

    .bnk-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }

    .tab-bar,
    .toolbar-controls,
    .bucket-tabs,
    .mode-toggle {
      display: flex;
      align-items: flex-end;
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .toolbar-card {
      padding: 0.75rem 1rem;
    }

    .ctrl-grp {
      display: flex;
      flex-direction: column;
      gap: 3px;
      font-size: 0.74rem;
      font-weight: 600;
      color: #334155;
    }

    .inline-chk {
      display: inline-flex;
      align-items: center;
      gap: 0.35rem;
      font-size: 0.76rem;
      font-weight: 600;
      color: #142f42;
      padding-bottom: 0.25rem;
    }

    .window-input {
      width: 78px;
    }

    .bnk-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .import-meta-strip {
      padding: 0.55rem 0.85rem;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.75rem;
      font-size: 0.78rem;
      background: #f6faf9;
    }

    .brs-split {
      display: grid;
      grid-template-columns: 1.25fr 1fr;
      gap: 0.75rem;
    }

    @media (max-width: 980px) {
      .brs-split {
        grid-template-columns: 1fr;
      }
    }

    .panel-card {
      overflow: hidden;
    }

    .panel-head {
      padding: 0.6rem 0.95rem;
      background: #f6faf9;
      border-bottom: 1px solid #cbd5e1;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .panel-head h2 {
      margin: 0;
      font-size: 0.9rem;
      font-weight: 700;
      color: #142f42;
    }

    .pm-action-bar {
      padding: 0.5rem 0.95rem;
      background: #f8fafc;
      border-bottom: 1px solid #e2e8f0;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
      font-size: 0.8rem;
    }

    .num-col {
      text-align: right;
    }

    .inline-reconcile,
    .ocr-mode-radios {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.35rem;
    }

    .clickable-row {
      cursor: pointer;
    }

    .row-selected {
      background: #ecfdf5;
    }

    .row-reconciled {
      background: #f8fafc;
    }

    .brs-recon-footer {
      padding: 0.8rem 1rem;
      background: #f6faf9;
      border: 2px solid #142f42;
    }

    .recon-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
      gap: 0.65rem;
    }

    .recon-row {
      display: flex;
      flex-direction: column;
      gap: 0.2rem;
      font-size: 0.8rem;
      font-weight: 500;
      color: #334155;
    }

    .chq-buckets-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(140px, 1fr));
      gap: 0.55rem;
    }

    .bucket-card {
      padding: 0.65rem 0.75rem;
      text-align: left;
      cursor: pointer;
      display: flex;
      flex-direction: column;
      gap: 0.15rem;
      border: 1px solid #cbd5e1;
      background: #ffffff;
    }

    .bucket-active {
      border: 2px solid #006d68;
      background: #f6faf9;
    }

    .kpi-label {
      font-size: 0.7rem;
      font-weight: 700;
      text-transform: uppercase;
      color: #475569;
    }

    .form-pad {
      padding: 0.85rem 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.65rem;
    }

    .two-inline {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.55rem;
    }

    .three-inline {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 0.5rem;
    }

    .four-inline {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 0.45rem;
    }

    .leaves-grid {
      padding: 0.75rem 1rem;
      border-top: 1px solid #e2e8f0;
      display: flex;
      flex-wrap: wrap;
      gap: 0.45rem;
    }

    .leaf-chip {
      padding: 0.25rem 0.5rem;
      border: 1px solid #cbd5e1;
      border-radius: 4px;
      display: flex;
      align-items: center;
      gap: 0.35rem;
      font-size: 0.74rem;
      font-weight: 600;
    }

    .muted-small {
      font-size: 0.72rem;
      color: #64748b;
    }

    .empty-cell {
      padding: 1.4rem;
      text-align: center;
      color: #64748b;
      font-weight: 500;
    }

    .import-dialog {
      width: min(560px, 94vw);
    }

    .ocr-review-dialog {
      width: min(760px, 96vw);
    }

    .nav-footer {
      padding: 0.6rem 1rem;
      display: flex;
      gap: 0.45rem;
    }
  `,
})
export class BankingBrsWorkbenchComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly initialTab = input<BankingWorkbenchTab | null>(null);
  readonly initialBankLedgerId = input<string | null>(null);
  readonly initialView = input<string | null>(null);
  readonly initialAction = input<string | null>(null);

  private readonly companyContext = inject(CompanyContextStore);
  private readonly bankingService = inject(BankingService);
  private readonly mastersService = inject(AccountingMastersService);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly destroyRef = inject(DestroyRef);

  readonly activeTab = signal<BankingWorkbenchTab>('BRS');
  readonly bankLedgers = signal<readonly LedgerTypeaheadItem[]>([]);
  readonly selectedBankLedgerId = signal<string>('');
  readonly asOfDate = signal<string>(this.companyContext.periodTo());
  readonly dateWindowDays = signal<number>(3);
  readonly lastStatementImportId = signal<string | null>(null);
  readonly lastImportResult = signal<BankStatementImportResponse | null>(null);
  readonly stageProbableMode = signal<boolean>(false);

  // BRS F12 filter signals
  readonly brsIncludeReconciled = signal<boolean>(false);
  readonly brsShowRemarks = signal<boolean>(true);
  readonly brsShowFavouringName = signal<boolean>(true);
  readonly brsFromDate = signal<string>('');
  readonly brsToDate = signal<string>('');
  readonly brsF12Customized = signal<boolean>(false);

  // BRS Data Signals
  readonly brsSummary = signal<BrsSummaryDto | null>(null);
  readonly showAllBanksSummary = signal<boolean>(false);
  readonly allBanksOverview = signal<readonly BankLedgerBrsOverviewDto[]>([]);
  readonly potentialMatches = signal<BrsPotentialMatchesSummaryDto | null>(null);
  readonly activePotentialBucket = signal<PotentialMatchBucketTab>('PROBABLE');
  readonly focusedMatchId = signal<string | null>(null);
  readonly selectedStatementLineIds = signal<ReadonlySet<string>>(new Set());
  readonly draftBankersDates = signal<Readonly<Record<string, string>>>({});

  // Create Voucher from Bank Lines Modal
  readonly createVoucherModalOpen = signal<boolean>(false);
  readonly voucherCreationLines = signal<readonly BrsStatementLineDto[]>([]);

  // Cheque Books & 7-Bucket Register Signals
  readonly chequeSubView = signal<'BOOKS' | 'REGISTER'>('BOOKS');
  readonly chequeBooks = signal<readonly ChequeBookDto[]>([]);
  readonly selectedLeaves = signal<readonly ChequeLeafDto[]>([]);
  readonly chequeRegister = signal<ChequeRegisterResponseDto | null>(null);
  readonly chequeRegBucketFilter = signal<ChequeRegisterBucket | 'ALL'>('ALL');
  readonly chequeRegSearch = signal<string>('');
  readonly focusedChequeEntry = signal<ChequeRegisterEntryDto | null>(null);
  readonly chequeStatusTarget = signal<ChequeRegisterEntryDto | null>(null);
  readonly chequeStatusTargetKind = signal<'CANCELLED' | 'BLANK' | 'SPOILED'>('CANCELLED');
  chequeStatusDraftKind: 'CANCELLED' | 'BLANK' | 'SPOILED' = 'CANCELLED';
  chequeStatusReason = '';

  // OCR Signals
  readonly ocrDocs = signal<readonly OcrStagedDocumentDto[]>([]);
  readonly ocrConversionMode = signal<OcrConversionMode>('DRAFT');
  readonly focusedOcrDoc = signal<OcrStagedDocumentDto | null>(null);
  readonly reviewingOcrDoc = signal<OcrStagedDocumentDto | null>(null);
  readonly rejectingOcrDoc = signal<OcrStagedDocumentDto | null>(null);

  // Payroll Signals
  readonly payrollHeads = signal<readonly PayrollHeadDto[]>([]);
  readonly employees = signal<readonly EmployeeDto[]>([]);

  // Feedback & Modal Signals
  readonly bannerMessage = signal<string | null>(null);
  readonly errorBanner = signal<string | null>(null);
  readonly importModalOpen = signal<boolean>(false);
  readonly brsConfigureModalOpen = signal<boolean>(false);
  readonly stageNewOcrDocModal = signal<boolean>(false);

  // Form drafts
  stmtFormat: BankStatementFormat = 'CSV';
  stmtFileName = 'hdfc_april_2025.csv';
  stmtRawContent = '';
  stmtBase64Content: string | null = null;

  cfgIncludeReconciled = false;
  cfgShowRemarks = true;
  cfgShowFavouringName = true;
  cfgStageProbable = true;
  cfgFromDate = '';
  cfgToDate = '';
  cfgDateToleranceDays = 5;

  cbBankLedgerId = '';
  cbBookName = '';
  cbPrefix = '';
  cbFromLeaf = '400101';
  cbToLeaf = '400150';

  ocrCategory = 'PURCHASE';
  ocrSupplier = 'Kaveri Industrial Supplies';
  ocrGstin = '33AABCK1111F1Z9';
  ocrInvNo = 'KIS/25-26/088';
  ocrInvDate = '2025-04-20';
  ocrTotal = '11800.00';
  ocrCgst = '0.00';
  ocrSgst = '0.00';
  ocrIgst = '0.00';
  ocrCess = '0.00';
  ocrUseExternalConnector = false;

  revSupplierName = '';
  revSupplierGstin = '';
  revInvoiceNumber = '';
  revInvoiceDate = '';
  revTaxableAmount = '0.00';
  revCgstAmount = '0.00';
  revSgstAmount = '0.00';
  revIgstAmount = '0.00';
  revCessAmount = '0.00';
  revTotalAmount = '0.00';
  revAllowDuplicateOverride = false;
  revLineItems: OcrLineItemDto[] = [];

  ocrRejectStatus: OcrRejectTargetStatus = 'REJECTED';
  ocrRejectReason = '';

  payHeadName = '';
  payHeadType = 'EARNINGS';
  empCode = '';
  empName = '';

  private bnkModalHandle: ActiveModalContextHandle | null = null;
  private initialized = false;

  readonly activeCompanyId = computed(() => this.companyContext.activeCompany()?.id ?? '');

  readonly activeModalKind = computed<ActiveBankingModalKind>(() => {
    if (this.importModalOpen()) return 'STATEMENT_IMPORT';
    if (this.brsConfigureModalOpen()) return 'BRS_CONFIGURE';
    if (this.chequeStatusTarget()) return 'CHEQUE_STATUS';
    if (this.stageNewOcrDocModal()) return 'OCR_STAGE';
    if (this.reviewingOcrDoc()) return 'OCR_REVIEW';
    if (this.rejectingOcrDoc()) return 'OCR_REJECT';
    return 'NONE';
  });

  readonly brsDifferenceWire = computed(() => {
    const s = this.brsSummary();
    if (!s) return '0.00';
    const comp = ExactDecimal.tryParse(s.balanceAsPerBankComputed, 2) ?? ExactDecimal.zero(2);
    const stmt = ExactDecimal.tryParse(s.statementClosingBalance, 2) ?? ExactDecimal.zero(2);
    return comp.sub(stmt, 2).abs().toWireString(2);
  });

  readonly visibleBookAllocations = computed<readonly BrsAllocationRowDto[]>(() => {
    const s = this.brsSummary();
    if (!s) return [];
    if (this.brsIncludeReconciled() && s.allocations && s.allocations.length > 0) {
      return s.allocations;
    }
    return s.unreconciledAllocations;
  });

  readonly linesForVoucherCreation = computed<readonly BrsStatementLineDto[]>(() => {
    if (this.voucherCreationLines().length > 0) {
      return this.voucherCreationLines();
    }
    const sel = this.selectedStatementLineIds();
    const pool = [
      ...(this.potentialMatches()?.unmatchedInBank ?? []),
      ...(this.brsSummary()?.unmatchedStatementLines ?? []),
    ];
    const seen = new Set<string>();
    const chosen: BrsStatementLineDto[] = [];
    for (const line of pool) {
      if (sel.has(line.id) && !seen.has(line.id)) {
        seen.add(line.id);
        chosen.push(line);
      }
    }
    return chosen;
  });

  readonly ocrExternalConnectorEnabled = computed(() =>
    this.ocrDocs().some((d) => d.externalOcrConnectorEnabled === true),
  );

  constructor() {
    effect(() => {
      const modalKind = this.activeModalKind();
      this.releaseModalContext();
      const actions = this.buildModalActionsFor(modalKind);
      if (actions.length > 0) {
        this.bnkModalHandle = this.shortcutRegistry.openModalContext(actions, 'en-GB');
      }
    });
  }

  modalActionHint(
    contextId: string,
    commandId: string,
    pairSpec: 'S/s' | 'C/c' | 'A/a' | 'R/r' | 'V/v',
  ): string | null {
    return this.shortcutRegistry.effectiveActionHint(contextId, commandId, asciiPair(pairSpec));
  }

  computedChequeBookLeafCount(): number {
    const fromN = Number.parseInt(this.cbFromLeaf.replace(/\D/g, ''), 10);
    const toN = Number.parseInt(this.cbToLeaf.replace(/\D/g, ''), 10);
    if (!Number.isFinite(fromN) || !Number.isFinite(toN) || toN < fromN) {
      return 0;
    }
    return toN - fromN + 1;
  }

  confidenceBadgeClass(confPct: string): string {
    const val = ExactDecimal.tryParse(confPct, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    if (val.unscaled >= 9000n) return 'mc-badge-jade';
    if (val.unscaled >= 7500n) return 'mc-badge-warning';
    return 'mc-badge-danger';
  }

  revGstinValid(): boolean {
    return validateGstin(this.revSupplierGstin).valid;
  }

  revComputedTotalWire(): string {
    const taxable = ExactDecimal.tryParse(this.revTaxableAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const cgst = ExactDecimal.tryParse(this.revCgstAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const sgst = ExactDecimal.tryParse(this.revSgstAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const igst = ExactDecimal.tryParse(this.revIgstAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const cess = ExactDecimal.tryParse(this.revCessAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    return taxable.add(cgst, 2).add(sgst, 2).add(igst, 2).add(cess, 2).toWireString(2);
  }

  revTotalsMatch(): boolean {
    const total = ExactDecimal.tryParse(this.revTotalAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const computedSum = ExactDecimal.tryParse(this.revComputedTotalWire(), 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    return total.unscaled === computedSum.unscaled;
  }

  ngOnInit(): void {
    const tabInput = this.initialTab();
    const tabRoute = this.route?.snapshot.data['bankingTab'] as BankingWorkbenchTab | undefined;
    if (tabInput) {
      this.activeTab.set(tabInput);
    } else if (tabRoute) {
      this.activeTab.set(tabRoute);
    }

    const bankInit = this.initialBankLedgerId();
    if (bankInit) {
      this.selectedBankLedgerId.set(bankInit);
      this.cbBankLedgerId = bankInit;
    }

    const initialViewParam = this.initialView() ?? this.route?.snapshot.queryParamMap.get('view') ?? null;
    const initialActionParam =
      this.initialAction() ?? this.route?.snapshot.queryParamMap.get('action') ?? null;
    this.applyViewAndActionParams(initialViewParam, initialActionParam, false);

    if (this.route?.queryParamMap) {
      this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((qp) => {
        if (!this.initialized) return;
        const viewParam = qp.get('view');
        const actionParam = qp.get('action');
        if (viewParam || actionParam) {
          this.applyViewAndActionParams(viewParam, actionParam, true);
        }
      });
    }

    const disposers = [
      this.shortcutRegistry.bindHandler(
        'banking.autoMatch',
        'SCREEN',
        () => {
          void this.runAutoMatch();
          return true;
        },
        () => this.activeTab() === 'BRS',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.importStatement',
        'BANKING',
        () => {
          this.openImportModal();
          return true;
        },
        () => this.activeTab() === 'BRS',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.brsConfigure',
        'BANKING',
        () => {
          this.openBrsConfigureModal();
          return true;
        },
        () => this.activeTab() === 'BRS',
      ),
      this.shortcutRegistry.bindHandler(
        'screen.configure',
        'BANKING',
        () => {
          this.openBrsConfigureModal();
          return true;
        },
        () => this.activeTab() === 'BRS',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.brsAcceptMatch',
        'BANKING',
        () => {
          const m = this.resolveFocusedProbableMatch();
          if (m) {
            void this.acceptProbableMatch(m);
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'BRS' && this.activePotentialBucket() === 'PROBABLE',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.brsRejectMatch',
        'BANKING',
        () => {
          const m = this.resolveFocusedProbableMatch();
          if (m) {
            void this.rejectProbableMatch(m);
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'BRS' && this.activePotentialBucket() === 'PROBABLE',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.brsUnmatch',
        'BANKING',
        () => {
          const m = this.resolveFocusedExactMatch();
          if (m) {
            void this.unmatchBrsPair(m);
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'BRS' && this.activePotentialBucket() === 'EXACT',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.brsCreateVoucher',
        'BANKING',
        () => {
          const first =
            this.potentialMatches()?.unmatchedInBank[0] ??
            this.brsSummary()?.unmatchedStatementLines[0] ??
            null;
          if (first) {
            this.openCreateVoucherForSingleLine(first);
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'BRS',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.brsConsolidateVoucher',
        'BANKING',
        () => {
          if (this.selectedStatementLineIds().size > 0) {
            this.openCreateVoucherFromSelectedLines();
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'BRS',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.chequePrint',
        'CHEQUE',
        () => {
          this.switchTab('CHEQUE_PRINTING');
          return true;
        },
        () => this.activeTab() === 'CHEQUE_BOOKS',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.chequeMarkCancelled',
        'CHEQUE',
        () => {
          const target = this.focusedChequeEntry();
          if (target?.leafId) {
            this.openChequeStatusModal(target, 'CANCELLED');
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'CHEQUE_BOOKS' && this.chequeSubView() === 'REGISTER',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.chequeMarkBlank',
        'CHEQUE',
        () => {
          const target = this.focusedChequeEntry();
          if (target?.leafId) {
            this.openChequeStatusModal(target, 'BLANK');
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'CHEQUE_BOOKS' && this.chequeSubView() === 'REGISTER',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.ocrStageDocument',
        'OCR',
        () => {
          this.openStageOcrModal();
          return true;
        },
        () => this.activeTab() === 'OCR_QUEUE',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.ocrEditFields',
        'OCR',
        () => {
          const doc = this.focusedOcrDoc() ?? this.ocrDocs()[0] ?? null;
          if (doc) {
            this.openOcrReviewModal(doc);
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'OCR_QUEUE',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.ocrConvertVoucher',
        'OCR',
        () => {
          const doc = this.focusedOcrDoc() ?? this.ocrDocs()[0] ?? null;
          if (doc && doc.reviewStatus !== 'APPROVED_CONVERTED') {
            void this.approveAndConvertOcr(doc);
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'OCR_QUEUE',
      ),
      this.shortcutRegistry.bindHandler(
        'banking.ocrRejectDocument',
        'OCR',
        () => {
          const doc = this.focusedOcrDoc() ?? this.ocrDocs()[0] ?? null;
          if (doc) {
            this.openOcrRejectModal(doc);
            return true;
          }
          return false;
        },
        () => this.activeTab() === 'OCR_QUEUE',
      ),
      this.shortcutRegistry.bindHandler(
        'print.current',
        'SCREEN',
        () => {
          if (this.activeTab() === 'BRS') {
            void this.printBrsPdf();
            return true;
          }
          if (this.activeTab() === 'CHEQUE_BOOKS') {
            void this.printChequeRegisterPdf();
            return true;
          }
          if (this.activeTab() === 'OCR_QUEUE') {
            void this.printOcrQueuePdf();
            return true;
          }
          return false;
        },
        () =>
          this.activeTab() === 'BRS' ||
          this.activeTab() === 'CHEQUE_BOOKS' ||
          this.activeTab() === 'OCR_QUEUE',
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      this.releaseModalContext();
    });

    this.initialized = true;
    void this.initializeTab();
  }

  private applyViewAndActionParams(
    viewParam: string | null,
    actionParam: string | null,
    triggerLoad: boolean,
  ): void {
    const v = viewParam?.trim().toLowerCase() ?? '';
    if (v === 'brs') {
      this.activeTab.set('BRS');
      this.showAllBanksSummary.set(false);
    } else if (v === 'summary') {
      this.activeTab.set('BRS');
      this.showAllBanksSummary.set(true);
    } else if (v === 'register' || v === 'cheque-register') {
      this.activeTab.set('CHEQUE_BOOKS');
      this.chequeSubView.set('REGISTER');
    } else if (v === 'printing' || v === 'cheque-printing') {
      this.activeTab.set('CHEQUE_PRINTING');
    } else if (v === 'deposit-slips') {
      this.activeTab.set('DEPOSIT_SLIPS');
    } else if (v === 'post-dated') {
      this.activeTab.set('POST_DATED');
    } else if (v === 'ocr-staging') {
      this.activeTab.set('OCR_QUEUE');
    } else if (v === 'payroll') {
      this.activeTab.set('PAYROLL');
    }

    const act = actionParam?.trim().toLowerCase() ?? '';
    if (act === 'import') {
      this.activeTab.set('BRS');
      this.importModalOpen.set(true);
    } else if (act === 'stage') {
      this.activeTab.set('OCR_QUEUE');
      this.stageNewOcrDocModal.set(true);
    }

    if (triggerLoad) {
      void this.initializeTab();
    }
  }

  private async ensureBankLedgersLoaded(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId || this.bankLedgers().length > 0) return;
    try {
      const ledgers = await this.mastersService.searchLedgerTypeahead(companyId, '', 'CASH_BANK');
      this.bankLedgers.set(ledgers);
      if (ledgers.length > 0 && !this.selectedBankLedgerId()) {
        this.selectedBankLedgerId.set(ledgers[0].id);
        this.cbBankLedgerId = ledgers[0].id;
      }
    } catch {
      this.bankLedgers.set([]);
    }
  }

  private async initializeTab(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;

    if (this.activeTab() === 'BRS') {
      if (!this.selectedBankLedgerId()) {
        await this.ensureBankLedgersLoaded();
      }
      if (this.showAllBanksSummary()) {
        await this.loadAllBanksSummary();
      } else if (this.selectedBankLedgerId()) {
        await this.loadBrs();
      }
    } else if (this.activeTab() === 'CHEQUE_BOOKS') {
      if (!this.selectedBankLedgerId() && this.bankLedgers().length === 0) {
        await this.ensureBankLedgersLoaded();
      }
      if (this.chequeSubView() === 'REGISTER') {
        await this.loadChequeRegister();
      } else {
        await this.loadChequeBooks();
      }
    } else if (
      this.activeTab() === 'CHEQUE_PRINTING' ||
      this.activeTab() === 'DEPOSIT_SLIPS' ||
      this.activeTab() === 'POST_DATED'
    ) {
      await this.ensureBankLedgersLoaded();
    } else if (this.activeTab() === 'OCR_QUEUE') {
      await this.loadOcrDocs();
    } else if (this.activeTab() === 'PAYROLL') {
      await this.loadPayrollMasters();
    }
  }

  switchTab(next: BankingWorkbenchTab): void {
    this.activeTab.set(next);
    this.errorBanner.set(null);
    void this.initializeTab();
  }

  onBankChange(bankId: string): void {
    this.selectedBankLedgerId.set(bankId);
    this.cbBankLedgerId = bankId;
    this.selectedStatementLineIds.set(new Set());
    this.potentialMatches.set(null);
    void this.loadBrs();
  }

  // -------------------------------------------------------------------------
  // BRS Operations
  // -------------------------------------------------------------------------

  async loadBrs(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const bankId = this.selectedBankLedgerId().trim();
    if (!companyId || !bankId) return;
    try {
      const opts = this.brsF12Customized()
        ? {
            fromDate: this.brsFromDate() || null,
            toDate: this.brsToDate() || null,
            includeReconciled: this.brsIncludeReconciled(),
            showRemarks: this.brsShowRemarks(),
            showFavouringName: this.brsShowFavouringName(),
          }
        : undefined;
      const summary = await this.bankingService.getBrsSummary(
        companyId,
        bankId,
        this.asOfDate(),
        opts,
      );
      this.brsSummary.set(summary);
    } catch {
      this.brsSummary.set(null);
    }
  }

  async toggleAllBanksSummary(): Promise<void> {
    const next = !this.showAllBanksSummary();
    this.showAllBanksSummary.set(next);
    if (next) {
      await this.loadAllBanksSummary();
    }
  }

  async loadAllBanksSummary(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      const overview = await this.bankingService.listAllBanksBrsSummary(companyId, this.asOfDate());
      this.allBanksOverview.set(overview);
    } catch {
      this.allBanksOverview.set([]);
    }
  }

  drillIntoBankLedger(bankLedgerId: string): void {
    this.selectedBankLedgerId.set(bankLedgerId);
    this.cbBankLedgerId = bankLedgerId;
    this.showAllBanksSummary.set(false);
    void this.loadBrs();
  }

  openBrsConfigureModal(): void {
    const f12Brs = this.companyContext.f12Config().bankingBrs ?? DEFAULT_BANKING_BRS_F12_CONFIG;
    this.cfgIncludeReconciled = this.brsF12Customized()
      ? this.brsIncludeReconciled()
      : f12Brs.includeReconciled;
    this.cfgShowRemarks = this.brsF12Customized() ? this.brsShowRemarks() : f12Brs.showRemarks;
    this.cfgShowFavouringName = this.brsF12Customized()
      ? this.brsShowFavouringName()
      : f12Brs.showFavouringName;
    this.cfgStageProbable = this.stageProbableMode();
    this.cfgFromDate = this.brsFromDate();
    this.cfgToDate = this.brsToDate();
    this.cfgDateToleranceDays = this.dateWindowDays();
    this.brsConfigureModalOpen.set(true);
  }

  async applyBrsConfiguration(): Promise<void> {
    this.brsIncludeReconciled.set(this.cfgIncludeReconciled);
    this.brsShowRemarks.set(this.cfgShowRemarks);
    this.brsShowFavouringName.set(this.cfgShowFavouringName);
    this.stageProbableMode.set(this.cfgStageProbable);
    this.brsFromDate.set(this.cfgFromDate);
    this.brsToDate.set(this.cfgToDate);
    this.dateWindowDays.set(
      Math.max(0, Math.min(30, Math.trunc(Number(this.cfgDateToleranceDays) || 0))),
    );
    this.brsF12Customized.set(true);
    this.brsConfigureModalOpen.set(false);

    try {
      await this.companyContext.updateF12Config({
        bankingBrs: {
          includeReconciled: this.cfgIncludeReconciled,
          showRemarks: this.cfgShowRemarks,
          showFavouringName: this.cfgShowFavouringName,
          defaultDateToleranceDays: this.dateWindowDays(),
          autoStageProbableMatches: this.cfgStageProbable,
        },
      });
    } catch {
      // Non-fatal if offline or mock environment
    }

    await this.loadBrs();
    this.bannerMessage.set('Applied F12 Bank Reconciliation configuration.');
  }

  bankersDateFor(row: BrsAllocationRowDto): string {
    return this.draftBankersDates()[row.bankAllocationId] ?? row.bankersDate ?? row.voucherDate;
  }

  setBankersDate(bankAllocationId: string, dateVal: string): void {
    this.draftBankersDates.set({
      ...this.draftBankersDates(),
      [bankAllocationId]: dateVal,
    });
  }

  async manualReconcile(row: BrsAllocationRowDto): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const bankersDate = this.bankersDateFor(row);
    if (!bankersDate) return;

    const result = await this.bankingService.reconcileAllocation(
      companyId,
      {
        bankAllocationId: row.bankAllocationId,
        bankersDate,
        statementLineId: null,
      },
      this.selectedBankLedgerId(),
    );

    if (result.summary) {
      this.brsSummary.set(result.summary);
    } else {
      this.applyOptimisticManualReconcileFooter(row);
    }
    this.bannerMessage.set(`Reconciled voucher #${row.voucherNumber} with Bankers Date ${bankersDate}.`);
  }

  async clearBankersDate(row: BrsAllocationRowDto): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;

    const result = await this.bankingService.reconcileAllocation(
      companyId,
      {
        bankAllocationId: row.bankAllocationId,
        bankersDate: null,
        statementLineId: null,
        clearBankDate: true,
        asOfDate: this.asOfDate(),
        includeReconciled: this.brsIncludeReconciled(),
      },
      this.selectedBankLedgerId(),
    );
    if (result.summary) {
      this.brsSummary.set(result.summary);
    } else {
      await this.loadBrs();
    }
    this.bannerMessage.set(`Cleared Bankers Date on voucher #${row.voucherNumber} (reverted to UNRECONCILED).`);
  }

  private applyOptimisticManualReconcileFooter(row: BrsAllocationRowDto): void {
    const cur = this.brsSummary();
    if (!cur) return;
    const drAmt = ExactDecimal.tryParse(row.debitAmount, 2) ?? ExactDecimal.zero(2);
    const crAmt = ExactDecimal.tryParse(row.creditAmount, 2) ?? ExactDecimal.zero(2);
    const prevDr = ExactDecimal.tryParse(cur.amountsNotReflectedInBankDr, 2) ?? ExactDecimal.zero(2);
    const prevCr = ExactDecimal.tryParse(cur.amountsNotReflectedInBankCr, 2) ?? ExactDecimal.zero(2);
    const books = ExactDecimal.tryParse(cur.balanceAsPerCompanyBooks, 2) ?? ExactDecimal.zero(2);
    const stmt = ExactDecimal.tryParse(cur.statementClosingBalance, 2) ?? ExactDecimal.zero(2);

    const nextDrRaw = prevDr.sub(drAmt, 2);
    const nextCrRaw = prevCr.sub(crAmt, 2);
    const nextDr = nextDrRaw.unscaled < 0n ? ExactDecimal.zero(2) : nextDrRaw;
    const nextCr = nextCrRaw.unscaled < 0n ? ExactDecimal.zero(2) : nextCrRaw;
    const nextComputed = books.sub(nextDr, 2).add(nextCr, 2);
    const nextDiff = nextComputed.sub(stmt, 2).abs();

    this.brsSummary.set({
      ...cur,
      amountsNotReflectedInBankDr: nextDr.toWireString(2),
      amountsNotReflectedInBankCr: nextCr.toWireString(2),
      balanceAsPerBankComputed: nextComputed.toWireString(2),
      differenceAmount: nextDiff.toWireString(2),
      unreconciledAllocations: cur.unreconciledAllocations.filter(
        (u) => u.bankAllocationId !== row.bankAllocationId,
      ),
    });
  }

  openImportModal(): void {
    this.stmtBase64Content = null;
    this.importModalOpen.set(true);
  }

  onStatementFileSelected(event: Event): void {
    const inputEl = event.target as HTMLInputElement | null;
    const file = inputEl?.files?.[0];
    if (!file) return;
    this.stmtFileName = file.name;
    const lower = file.name.toLowerCase();
    if (lower.endsWith('.xlsx') || lower.endsWith('.xls')) {
      this.stmtFormat = 'EXCEL';
      const reader = new FileReader();
      reader.onload = () => {
        if (typeof reader.result === 'string') {
          const commaIdx = reader.result.indexOf(',');
          this.stmtBase64Content = commaIdx >= 0 ? reader.result.slice(commaIdx + 1) : reader.result;
        }
      };
      reader.readAsDataURL(file);
    } else {
      if (lower.endsWith('.xml')) this.stmtFormat = 'CAMT_053';
      else if (lower.endsWith('.sta') || lower.endsWith('.mt940')) this.stmtFormat = 'MT940';
      else this.stmtFormat = 'CSV';
      const reader = new FileReader();
      reader.onload = () => {
        if (typeof reader.result === 'string') {
          this.stmtRawContent = reader.result;
        }
      };
      reader.readAsText(file);
    }
  }

  async submitStatementImport(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const bankId = this.selectedBankLedgerId().trim();
    const hasContent =
      this.stmtFormat === 'EXCEL'
        ? Boolean(this.stmtBase64Content || this.stmtRawContent.trim())
        : Boolean(this.stmtRawContent.trim());
    if (!companyId || !bankId || !hasContent) return;

    const payload =
      this.stmtFormat === 'EXCEL'
        ? {
            bankLedgerId: bankId,
            fileName: this.stmtFileName,
            sourceFormat: this.stmtFormat,
            base64Content: this.stmtBase64Content ?? this.stmtRawContent.trim(),
            rawContent: null,
          }
        : {
            bankLedgerId: bankId,
            fileName: this.stmtFileName,
            sourceFormat: this.stmtFormat,
            rawContent: this.stmtRawContent,
          };

    const res = await this.bankingService.importBankStatement(companyId, payload);
    this.lastStatementImportId.set(res.statementImportId);
    this.lastImportResult.set(res);
    this.importModalOpen.set(false);
    this.bannerMessage.set(
      res.duplicateDetected
        ? `Duplicate statement detected (existing import ${res.existingImportId ?? res.statementImportId}) — 0 duplicate lines inserted.`
        : `Imported ${res.importedLinesCount} statement lines (${res.sourceFormat}). Press Alt+M for Auto-BRS.`,
    );
    await this.loadBrs();
  }

  async runAutoMatch(forceStageProbable?: boolean): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const bankId = this.selectedBankLedgerId().trim();
    if (!companyId || !bankId) return;

    const useStageProbable = forceStageProbable ?? this.stageProbableMode();
    const payload = useStageProbable
      ? {
          bankLedgerId: bankId,
          statementImportId: this.lastStatementImportId(),
          dateWindowDays: this.dateWindowDays(),
          dateToleranceDays: this.dateWindowDays(),
          stageProbableAsSuggested: true,
        }
      : {
          bankLedgerId: bankId,
          statementImportId: this.lastStatementImportId(),
          dateWindowDays: this.dateWindowDays(),
        };

    const res = await this.bankingService.autoMatchBrs(companyId, payload);
    if (res.summary) {
      this.brsSummary.set(res.summary);
    } else {
      await this.loadBrs();
    }
    if (useStageProbable) {
      await this.loadPotentialMatches();
    }
    this.bannerMessage.set(
      useStageProbable
        ? `Auto-BRS confirmed ${res.exactMatchedCount ?? res.matchedCount} Exact and staged ${res.probableSuggestedCount ?? 0} Probable matches for review.`
        : `Auto-BRS matched ${res.matchedCount} entries (${res.remainingUnreconciledCount} remaining).`,
    );
  }

  async loadPotentialMatches(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const bankId = this.selectedBankLedgerId().trim();
    if (!companyId || !bankId) return;
    try {
      const pm = await this.bankingService.getPotentialMatches(companyId, bankId, this.asOfDate());
      this.potentialMatches.set(pm);
      if (pm.probableCount > 0) {
        this.activePotentialBucket.set('PROBABLE');
      } else if (pm.unmatchedBankCount > 0) {
        this.activePotentialBucket.set('UNMATCHED_BANK');
      } else {
        this.activePotentialBucket.set('EXACT');
      }
    } catch {
      this.potentialMatches.set(null);
    }
  }

  async acceptProbableMatch(item: BrsPotentialMatchItemDto): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const updated = await this.bankingService.acceptBrsMatch(
      companyId,
      item.matchId,
      this.selectedBankLedgerId(),
    );
    this.brsSummary.set(updated);
    await this.loadPotentialMatches();
    this.bannerMessage.set(`Accepted probable BRS match for voucher #${item.voucherNumber}.`);
  }

  async rejectProbableMatch(item: BrsPotentialMatchItemDto): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const updated = await this.bankingService.rejectBrsMatch(
      companyId,
      item.matchId,
      'Rejected during BRS Potential Matches review',
      this.selectedBankLedgerId(),
    );
    this.brsSummary.set(updated);
    await this.loadPotentialMatches();
    this.bannerMessage.set(`Rejected probable BRS match for voucher #${item.voucherNumber}.`);
  }

  async unmatchBrsPair(item: BrsPotentialMatchItemDto): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const updated = await this.bankingService.unmatchBrsMatch(
      companyId,
      item.matchId,
      this.selectedBankLedgerId(),
    );
    this.brsSummary.set(updated);
    await this.loadPotentialMatches();
    this.bannerMessage.set(
      `Unmatched BRS pair for voucher #${item.voucherNumber}; Bankers Date cleared.`,
    );
  }

  toggleStatementLineSelection(lineId: string): void {
    const next = new Set(this.selectedStatementLineIds());
    if (next.has(lineId)) {
      next.delete(lineId);
    } else {
      next.add(lineId);
    }
    this.selectedStatementLineIds.set(next);
  }

  openCreateVoucherForSingleLine(line: BrsStatementLineDto): void {
    this.voucherCreationLines.set([line]);
    this.createVoucherModalOpen.set(true);
  }

  openCreateVoucherFromSelectedLines(): void {
    this.voucherCreationLines.set([]);
    if (this.linesForVoucherCreation().length === 0) return;
    this.createVoucherModalOpen.set(true);
  }

  onVoucherCreatedFromBankLines(res: CreateVoucherFromBankLinesResponse): void {
    this.selectedStatementLineIds.set(new Set());
    this.voucherCreationLines.set([]);
    if (res.brsSummary) {
      this.brsSummary.set(res.brsSummary);
    } else {
      void this.loadBrs();
    }
    if (this.potentialMatches()) {
      void this.loadPotentialMatches();
    }
    this.bannerMessage.set(
      `Created ${res.voucherTypeName} #${res.voucherNumber} (₹ ${res.consolidatedAmount}) from ${res.reconciledLineCount} bank line(s) — Bankers Date stamped ${res.stampedBankersDate}.`,
    );
  }

  async printBrsPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const rawBank = this.selectedBankLedgerId().trim();
    const validBankUuid = UUID_REGEX.test(rawBank) ? rawBank : null;
    await this.reportsService.printReportPdf(
      companyId,
      'brs',
      {
        bankLedgerId: validBankUuid,
        asOfDate: this.asOfDate(),
        includeReconciled: this.brsIncludeReconciled(),
      },
      `BRS_${this.asOfDate()}.pdf`,
    );
    this.bannerMessage.set('Generated Bank Reconciliation Statement PDF.');
  }

  // -------------------------------------------------------------------------
  // Cheque Books & 7-Bucket Cheque Register
  // -------------------------------------------------------------------------

  setChequeSubView(view: 'BOOKS' | 'REGISTER'): void {
    this.chequeSubView.set(view);
    if (view === 'REGISTER') {
      void this.loadChequeRegister();
    } else {
      void this.loadChequeBooks();
    }
  }

  async loadChequeBooks(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      this.chequeBooks.set(await this.bankingService.listChequeBooks(companyId));
    } catch {
      this.chequeBooks.set([]);
    }
  }

  async createChequeBook(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId || !this.cbBankLedgerId.trim() || !this.cbBookName.trim()) return;
    const fromNum = Number.parseInt(this.cbFromLeaf.replace(/\D/g, ''), 10);
    const toNum = Number.parseInt(this.cbToLeaf.replace(/\D/g, ''), 10);
    const created = await this.bankingService.createChequeBook(companyId, {
      bankLedgerId: this.cbBankLedgerId.trim(),
      bookName: this.cbBookName.trim(),
      prefix: this.cbPrefix.trim() || null,
      fromNumber: Number.isFinite(fromNum) ? fromNum : null,
      toNumber: Number.isFinite(toNum) ? toNum : null,
      fromLeafNo: this.cbFromLeaf.trim(),
      toLeafNo: this.cbToLeaf.trim(),
    });
    this.chequeBooks.set([...this.chequeBooks(), created]);
    this.bannerMessage.set(`Created Cheque Book "${created.bookName}".`);
  }

  async inspectLeaves(bookId: string): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.selectedLeaves.set(await this.bankingService.listChequeLeaves(companyId, bookId));
  }

  async loadChequeRegister(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      const reg = await this.bankingService.getChequeRegister(companyId, {
        bankLedgerId: this.selectedBankLedgerId() || null,
        statusBucket: this.chequeRegBucketFilter(),
        search: this.chequeRegSearch() || null,
      });
      this.chequeRegister.set(reg);
    } catch {
      this.chequeRegister.set(null);
    }
  }

  filterChequeBucket(bucket: ChequeRegisterBucket | 'ALL'): void {
    this.chequeRegBucketFilter.set(bucket);
    void this.loadChequeRegister();
  }

  openChequeStatusModal(
    entry: ChequeRegisterEntryDto,
    targetStatus: 'CANCELLED' | 'BLANK' | 'SPOILED',
  ): void {
    this.chequeStatusTarget.set(entry);
    this.chequeStatusTargetKind.set(targetStatus);
    this.chequeStatusDraftKind = targetStatus;
    this.chequeStatusReason = '';
  }

  async confirmChequeStatusUpdate(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const target = this.chequeStatusTarget();
    if (!companyId || !target?.leafId || this.chequeStatusReason.trim().length < 3) return;
    await this.bankingService.updateChequeLeafStatus(companyId, target.leafId, {
      status: this.chequeStatusDraftKind,
      reason: this.chequeStatusReason.trim(),
    });
    this.chequeStatusTarget.set(null);
    this.bannerMessage.set(
      `Updated cheque ${target.chequeNumber} status to ${this.chequeStatusDraftKind}.`,
    );
    await this.loadChequeRegister();
  }

  async printChequeRegisterPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const rawBank = this.selectedBankLedgerId().trim();
    const validBankUuid = UUID_REGEX.test(rawBank) ? rawBank : null;
    await this.reportsService.printReportPdf(
      companyId,
      'cheque-register',
      {
        bankLedgerId: validBankUuid,
        view: this.chequeRegBucketFilter() === 'ALL' ? null : this.chequeRegBucketFilter(),
      },
      `ChequeRegister_${this.asOfDate()}.pdf`,
    );
    this.bannerMessage.set('Generated Cheque Register PDF.');
  }

  // -------------------------------------------------------------------------
  // OCR Document Staging Operations
  // -------------------------------------------------------------------------

  async loadOcrDocs(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      this.ocrDocs.set(await this.bankingService.listOcrDocuments(companyId));
    } catch {
      this.ocrDocs.set([]);
    }
  }

  openStageOcrModal(): void {
    this.ocrUseExternalConnector = false;
    this.stageNewOcrDocModal.set(true);
  }

  async submitNewOcrDoc(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const cgst = ExactDecimal.tryParse(this.ocrCgst, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const sgst = ExactDecimal.tryParse(this.ocrSgst, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const igst = ExactDecimal.tryParse(this.ocrIgst, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const cess = ExactDecimal.tryParse(this.ocrCess, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const taxSum = cgst.add(sgst, 2).add(igst, 2).add(cess, 2);
    const total = ExactDecimal.tryParse(this.ocrTotal, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const taxable = total.sub(taxSum, 2);

    const doc = await this.bankingService.createOcrDocument(companyId, {
      fileName: `${this.ocrInvNo.replace(/[^a-zA-Z0-9]/g, '_')}.pdf`,
      documentType:
        this.ocrCategory === 'SALES'
          ? 'SALES_INVOICE'
          : this.ocrCategory === 'EXPENSE_PAYMENT'
            ? 'EXPENSE_RECEIPT'
            : 'PURCHASE_INVOICE',
      targetVoucherCategory: this.ocrCategory,
      supplierName: this.ocrSupplier,
      supplierGstin: this.ocrGstin || null,
      invoiceNumber: this.ocrInvNo,
      invoiceDate: this.ocrInvDate,
      taxableAmount: (taxable.unscaled >= 0n ? taxable : total).toWireString(2),
      taxAmount: taxSum.toWireString(2),
      cgstAmount: cgst.toWireString(2),
      sgstAmount: sgst.toWireString(2),
      igstAmount: igst.toWireString(2),
      cessAmount: cess.toWireString(2),
      totalAmount: total.toWireString(2),
      useExternalOcrConnector: this.ocrUseExternalConnector,
    });
    this.ocrDocs.set([doc, ...this.ocrDocs()]);
    this.stageNewOcrDocModal.set(false);
    this.bannerMessage.set(
      doc.duplicateWarning
        ? `Staged OCR invoice ${doc.invoiceNumber} — WARNING: Duplicate supplier invoice detected!`
        : `Staged OCR invoice ${doc.invoiceNumber} (${doc.confidencePct}% confidence) for human verification.`,
    );
  }

  openOcrReviewModal(doc: OcrStagedDocumentDto): void {
    this.focusedOcrDoc.set(doc);
    this.reviewingOcrDoc.set(doc);
    this.revSupplierName = doc.supplierName;
    this.revSupplierGstin = doc.supplierGstin ?? '';
    this.revInvoiceNumber = doc.invoiceNumber;
    this.revInvoiceDate = doc.invoiceDate;
    this.revTaxableAmount = doc.taxableAmount;
    this.revCgstAmount = doc.cgstAmount ?? '0.00';
    this.revSgstAmount = doc.sgstAmount ?? '0.00';
    this.revIgstAmount = doc.igstAmount ?? '0.00';
    this.revCessAmount = doc.cessAmount ?? '0.00';
    this.revTotalAmount = doc.totalAmount;
    this.revAllowDuplicateOverride = false;
    this.revLineItems = [...(doc.lineItems ?? [])];
  }

  async saveOcrOverrides(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const doc = this.reviewingOcrDoc();
    if (!companyId || !doc) return;
    const cgst = ExactDecimal.tryParse(this.revCgstAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const sgst = ExactDecimal.tryParse(this.revSgstAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const igst = ExactDecimal.tryParse(this.revIgstAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const cess = ExactDecimal.tryParse(this.revCessAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const taxTotal = cgst.add(sgst, 2).add(igst, 2).add(cess, 2);

    const updated = await this.bankingService.updateOcrDocument(companyId, doc.id, {
      targetVoucherCategory: doc.targetVoucherCategory ?? 'PURCHASE',
      supplierName: this.revSupplierName.trim(),
      supplierGstin: this.revSupplierGstin.trim() || null,
      invoiceNumber: this.revInvoiceNumber.trim(),
      invoiceDate: this.revInvoiceDate,
      taxableAmount: (ExactDecimal.tryParse(this.revTaxableAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2)).toWireString(2),
      taxAmount: taxTotal.toWireString(2),
      cgstAmount: cgst.toWireString(2),
      sgstAmount: sgst.toWireString(2),
      igstAmount: igst.toWireString(2),
      cessAmount: cess.toWireString(2),
      totalAmount: (ExactDecimal.tryParse(this.revTotalAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2)).toWireString(2),
      mappedPartyLedgerId: doc.mappedPartyLedgerId ?? null,
      lineItems: this.revLineItems,
      versionNo: doc.versionNo ?? 1,
    });

    this.ocrDocs.set(this.ocrDocs().map((d) => (d.id === updated.id ? updated : d)));
    this.reviewingOcrDoc.set(updated);
    this.bannerMessage.set(`Saved OCR field overrides for invoice ${updated.invoiceNumber}.`);
  }

  async convertReviewedOcrDoc(): Promise<void> {
    const doc = this.reviewingOcrDoc();
    if (!doc) return;
    await this.approveAndConvertOcr(doc, this.revAllowDuplicateOverride);
    this.reviewingOcrDoc.set(null);
  }

  async approveAndConvertOcr(
    doc: OcrStagedDocumentDto,
    allowDuplicateOverride = false,
  ): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const mode = this.ocrConversionMode();
    const category = (doc.targetVoucherCategory ?? '').toUpperCase();
    const voucherTypeName =
      category === 'SALES'
        ? 'Sales'
        : category === 'EXPENSE_PAYMENT'
          ? 'Payment'
          : category === 'CREDIT_NOTE'
            ? 'Credit Note'
            : category === 'DEBIT_NOTE'
              ? 'Debit Note'
              : 'Purchase';
    const res = await this.bankingService.approveConvertOcrDocument(companyId, doc.id, {
      voucherTypeName,
      verifiedTotalAmount: doc.totalAmount,
      narration: `Human-verified OCR import of ${doc.invoiceNumber}`,
      conversionMode: mode,
      allowDuplicateOverride,
    });
    this.ocrDocs.set(
      this.ocrDocs().map((d) =>
        d.id === doc.id
          ? {
              ...d,
              reviewStatus: 'APPROVED_CONVERTED',
              convertedVoucherId: res.convertedVoucherId,
              conversionMode: res.conversionMode ?? mode,
            }
          : d,
      ),
    );
    this.bannerMessage.set(
      `Approved OCR document ${doc.invoiceNumber} -> ${res.conversionMode ?? mode} Voucher ${res.convertedVoucherId} (provenance ocrDocumentId: ${res.ocrDocumentId ?? doc.id}).`,
    );
  }

  openOcrRejectModal(doc: OcrStagedDocumentDto): void {
    this.rejectingOcrDoc.set(doc);
    this.ocrRejectStatus = doc.duplicateWarning ? 'REJECTED_DUPLICATE' : 'REJECTED';
    this.ocrRejectReason = '';
  }

  async confirmRejectOcrDoc(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const doc = this.rejectingOcrDoc();
    if (!companyId || !doc || this.ocrRejectReason.trim().length < 5) return;
    const updated = await this.bankingService.rejectOcrDocument(companyId, doc.id, {
      targetStatus: this.ocrRejectStatus,
      reason: this.ocrRejectReason.trim(),
    });
    this.ocrDocs.set(this.ocrDocs().map((d) => (d.id === updated.id ? updated : d)));
    this.rejectingOcrDoc.set(null);
    this.bannerMessage.set(`Marked OCR document ${doc.invoiceNumber} as ${updated.reviewStatus}.`);
  }

  async printOcrQueuePdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'ocr-staging',
      { asOfDate: this.asOfDate() },
      `OcrStaging_${this.asOfDate()}.pdf`,
    );
    this.bannerMessage.set('Generated OCR Staging Register PDF.');
  }

  // -------------------------------------------------------------------------
  // Payroll Operations (Preserved Non-Regression)
  // -------------------------------------------------------------------------

  async loadPayrollMasters(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      const [heads, emps] = await Promise.all([
        this.bankingService.listPayrollHeads(companyId),
        this.bankingService.listEmployees(companyId),
      ]);
      this.payrollHeads.set(heads);
      this.employees.set(emps);
    } catch {
      this.payrollHeads.set([]);
      this.employees.set([]);
    }
  }

  async createPayHead(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId || !this.payHeadName.trim()) return;
    const created = await this.bankingService.createPayrollHead(companyId, {
      name: this.payHeadName.trim(),
      headType: this.payHeadType,
    });
    this.payrollHeads.set([...this.payrollHeads(), created]);
    this.payHeadName = '';
    this.bannerMessage.set(`Created Pay Head "${created.name}".`);
  }

  async createEmployeeRecord(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId || !this.empCode.trim() || !this.empName.trim()) return;
    const created = await this.bankingService.createEmployee(companyId, {
      employeeCode: this.empCode.trim(),
      displayName: this.empName.trim(),
    });
    this.employees.set([...this.employees(), created]);
    this.empCode = '';
    this.empName = '';
    this.bannerMessage.set(`Created Employee "${created.displayName}" (${created.employeeCode}).`);
  }

  // -------------------------------------------------------------------------
  // Dedicated Wave 7 Keyboard Modal Contexts (ZERO `ledger.create` borrowing!)
  // -------------------------------------------------------------------------

  private buildModalActionsFor(kind: ActiveBankingModalKind): readonly ModalActionDefinition[] {
    switch (kind) {
      case 'STATEMENT_IMPORT':
        return [
          {
            contextId: 'banking.statementImport',
            locale: 'en-GB',
            commandId: 'banking.importStatement',
            label: 'Import',
            letterPair: asciiPair('S/s'),
            permissionRef: 'voucher.create',
            effect: 'Import electronic bank statement (CSV/MT940/CAMT.053/Excel).',
            normalActivation: () => this.submitStatementImport(),
            iconSemanticId: 'mc.icon.save-document',
            stateTokenRole: 'action.primary',
            isMutation: true,
          },
          {
            contextId: 'banking.statementImport',
            locale: 'en-GB',
            commandId: 'editor.close',
            label: 'Cancel',
            letterPair: asciiPair('C/c'),
            permissionRef: 'authenticated',
            effect: 'Close bank statement import dialog.',
            normalActivation: () => this.importModalOpen.set(false),
            iconSemanticId: 'mc.icon.close',
            stateTokenRole: 'action.secondary',
          },
        ];
      case 'BRS_CONFIGURE':
        return [
          {
            contextId: 'banking.brsConfigure',
            locale: 'en-GB',
            commandId: 'banking.brsConfigure',
            label: 'Apply',
            letterPair: asciiPair('A/a'),
            permissionRef: 'authenticated',
            effect: 'Apply F12 Bank Reconciliation configuration.',
            normalActivation: () => this.applyBrsConfiguration(),
            iconSemanticId: 'mc.icon.save-document',
            stateTokenRole: 'action.primary',
          },
          {
            contextId: 'banking.brsConfigure',
            locale: 'en-GB',
            commandId: 'editor.close',
            label: 'Cancel',
            letterPair: asciiPair('C/c'),
            permissionRef: 'authenticated',
            effect: 'Close BRS configuration modal.',
            normalActivation: () => this.brsConfigureModalOpen.set(false),
            iconSemanticId: 'mc.icon.close',
            stateTokenRole: 'action.secondary',
          },
        ];
      case 'CHEQUE_STATUS':
        return [
          {
            contextId: 'banking.chequeStatus',
            locale: 'en-GB',
            commandId: 'banking.chequeMarkCancelled',
            label: 'Confirm',
            letterPair: asciiPair('S/s'),
            permissionRef: 'voucher.create',
            effect: 'Update cheque leaf status with mandatory reason.',
            normalActivation: () => this.confirmChequeStatusUpdate(),
            iconSemanticId: null,
            stateTokenRole: 'action.danger',
            isMutation: true,
          },
          {
            contextId: 'banking.chequeStatus',
            locale: 'en-GB',
            commandId: 'editor.close',
            label: 'Cancel',
            letterPair: asciiPair('C/c'),
            permissionRef: 'authenticated',
            effect: 'Cancel cheque status mutation.',
            normalActivation: () => this.chequeStatusTarget.set(null),
            iconSemanticId: 'mc.icon.close',
            stateTokenRole: 'action.secondary',
          },
        ];
      case 'OCR_STAGE':
        return [
          {
            contextId: 'banking.ocrStaging',
            locale: 'en-GB',
            commandId: 'banking.ocrStageDocument',
            label: 'Stage',
            letterPair: asciiPair('S/s'),
            permissionRef: 'voucher.create',
            effect: 'Stage OCR document for human verification.',
            normalActivation: () => this.submitNewOcrDoc(),
            iconSemanticId: 'mc.icon.save-document',
            stateTokenRole: 'action.primary',
            isMutation: true,
          },
          {
            contextId: 'banking.ocrStaging',
            locale: 'en-GB',
            commandId: 'editor.close',
            label: 'Cancel',
            letterPair: asciiPair('C/c'),
            permissionRef: 'authenticated',
            effect: 'Close OCR staging modal.',
            normalActivation: () => this.stageNewOcrDocModal.set(false),
            iconSemanticId: 'mc.icon.close',
            stateTokenRole: 'action.secondary',
          },
        ];
      case 'OCR_REVIEW':
        return [
          {
            contextId: 'banking.ocrReview',
            locale: 'en-GB',
            commandId: 'banking.ocrEditFields',
            label: 'Save Overrides',
            letterPair: asciiPair('S/s'),
            permissionRef: 'voucher.create',
            effect: 'Save edited OCR document fields.',
            normalActivation: () => this.saveOcrOverrides(),
            iconSemanticId: 'mc.icon.save-document',
            stateTokenRole: 'action.secondary',
            isMutation: true,
          },
          {
            contextId: 'banking.ocrReview',
            locale: 'en-GB',
            commandId: 'banking.ocrConvertVoucher',
            label: 'Convert',
            letterPair: asciiPair('V/v'),
            permissionRef: 'voucher.create',
            effect: 'Convert OCR document into Draft or Posted voucher.',
            normalActivation: () => this.convertReviewedOcrDoc(),
            iconSemanticId: 'mc.icon.approve-shield',
            stateTokenRole: 'action.primary',
            isMutation: true,
          },
          {
            contextId: 'banking.ocrReview',
            locale: 'en-GB',
            commandId: 'editor.close',
            label: 'Close',
            letterPair: asciiPair('C/c'),
            permissionRef: 'authenticated',
            effect: 'Close OCR review drawer.',
            normalActivation: () => this.reviewingOcrDoc.set(null),
            iconSemanticId: 'mc.icon.close',
            stateTokenRole: 'action.secondary',
          },
        ];
      case 'OCR_REJECT':
        return [
          {
            contextId: 'banking.ocrReject',
            locale: 'en-GB',
            commandId: 'banking.ocrRejectDocument',
            label: 'Reject',
            letterPair: asciiPair('R/r'),
            permissionRef: 'voucher.create',
            effect: 'Reject or archive OCR document with audit reason.',
            normalActivation: () => this.confirmRejectOcrDoc(),
            iconSemanticId: null,
            stateTokenRole: 'action.danger',
            isMutation: true,
          },
          {
            contextId: 'banking.ocrReject',
            locale: 'en-GB',
            commandId: 'editor.close',
            label: 'Cancel',
            letterPair: asciiPair('C/c'),
            permissionRef: 'authenticated',
            effect: 'Close OCR rejection modal.',
            normalActivation: () => this.rejectingOcrDoc.set(null),
            iconSemanticId: 'mc.icon.close',
            stateTokenRole: 'action.secondary',
          },
        ];
      default:
        return [];
    }
  }

  private resolveFocusedProbableMatch(): BrsPotentialMatchItemDto | null {
    const list = this.potentialMatches()?.probableMatches ?? [];
    const fid = this.focusedMatchId();
    return list.find((m) => m.matchId === fid) ?? list[0] ?? null;
  }

  private resolveFocusedExactMatch(): BrsPotentialMatchItemDto | null {
    const list = this.potentialMatches()?.exactMatches ?? [];
    const fid = this.focusedMatchId();
    return list.find((m) => m.matchId === fid) ?? list[0] ?? null;
  }

  private releaseModalContext(): void {
    if (this.bnkModalHandle) {
      this.bnkModalHandle.close();
      this.bnkModalHandle = null;
    }
  }
}
