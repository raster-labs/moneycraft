import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  HostListener,
  OnInit,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { isEditableTextElement } from '../../core/keyboard/collision-guard';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { ExactDecimal } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import {
  AutoColumnModalComponent,
  BasisOfValuesModalComponent,
  ComparativeColumnModalComponent,
} from './report-analytics-modals.component';
import {
  AutoColumnInterval,
  ComparativeColumnSpec,
  ReportBasisSettings,
  exactParseOrZero,
  findTrialBalanceGroupRecursive,
  flattenTrialBalanceRows,
  generateAutoColumnPeriods,
  lookupComparativeTrialBalanceRow,
  scaleDisplayWire,
} from './report-analytics.models';
import {
  ReportRoundingScale,
  TrialBalanceReportDto,
  TrialBalanceRowDto,
} from './reports.models';
import { ReportsService } from './reports.service';

export const TB_GROUP_DRILL_ROUTE_TOKEN = '__tb_group_drill__';

interface TbGroupDrillStep {
  readonly groupId: string;
  readonly groupName: string;
  readonly priorSelectedIndex: number;
  readonly pushedNavToken?: boolean;
}

export interface TbComparativeColumn {
  readonly spec: ComparativeColumnSpec;
  readonly report: TrialBalanceReportDto;
}

@Component({
  selector: 'mc-trial-balance',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    CodeBadgeComponent,
    IndianCurrencyPipe,
    SemanticIconComponent,
    ReportOutputModalComponent,
    BasisOfValuesModalComponent,
    ComparativeColumnModalComponent,
    AutoColumnModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="tb-page">
      <header class="mc-card tb-header">
        <div class="tb-title-block">
          <div class="tb-pill-row">
            <span class="tb-pill">Financial Statements &bull; Trial Balance</span>
            @if (activeGroupDrill(); as grp) {
              <span class="tb-drill-chip" data-testid="tb-active-group-drill">
                Group: {{ grp.groupName }} (Esc = Up)
              </span>
            }
            @if (includeOptional()) {
              <span class="tb-opt-chip">Includes Optional Vouchers</span>
            }
            @if (includePostDated()) {
              <span class="tb-opt-chip">Includes Post-Dated</span>
            }
            @if (roundingScale() !== 'UNITS') {
              <span class="tb-opt-chip">Scale: {{ roundingScale() }}</span>
            }
          </div>
          <h1>{{ activeGroupDrill() ? 'Group Summary — ' + activeGroupDrill()!.groupName : 'Trial Balance' }}</h1>
          <p class="tb-sub">
            Period <span class="mc-code">{{ fromDate() }}</span> to
            <span class="mc-code">{{ toDate() }}</span> &bull;
            {{ viewMode() === 'GROUP' ? 'Grouped (F5 = Ledger-wise)' : 'Ledger-wise (F5 = Grouped)' }}
            &bull; {{ detailedMode() ? 'Detailed (Alt+F1)' : 'Condensed (Alt+F1)' }}
          </p>
        </div>

        <div class="tb-actions">
          <button
            type="button"
            class="mc-btn"
            data-testid="tb-toggle-view-btn"
            (click)="toggleViewMode()"
          >
            {{ viewMode() === 'GROUP' ? 'F5: Ledger-wise' : 'F5: Grouped' }}
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="tb-toggle-detailed-btn"
            (click)="toggleDetailed()"
          >
            Alt+F1: {{ detailedMode() ? 'Condensed' : 'Detailed' }}
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="tb-add-column-btn"
            (click)="openAddColumnModal()"
          >
            Alt+C: New Col
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="tb-auto-column-btn"
            [class.mc-btn-primary]="autoColumnar()"
            (click)="openAutoColumnModal()"
          >
            Alt+N: Auto-Col{{ comparativeColumns().length > 0 ? ' (' + comparativeColumns().length + ')' : '' }}
          </button>
          @if (comparativeColumns().length > 0) {
            <button
              type="button"
              class="mc-btn"
              data-testid="tb-delete-column-btn"
              (click)="deleteLastComparativeColumn()"
            >
              Alt+D: Del Col
            </button>
          }
          <button
            type="button"
            class="mc-btn"
            data-testid="tb-basis-btn"
            (click)="basisModalOpen.set(true)"
          >
            Ctrl+B: Basis
          </button>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="openPeriodModal()">
            <mc-icon name="calendar" [size]="16" />
            <span>F2: Period</span>
          </button>
          @if (removedRowKeys().length > 0) {
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="tb-restore-line-btn"
              (click)="restoreLastRemovedRow()"
            >
              Restore Hidden ({{ removedRowKeys().length }}) &bull; Alt+U
            </button>
          }
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="tb-output-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="export" [size]="16" />
            <span>Output</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="tb-print-pdf-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print / PDF (Ctrl+P)</span>
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="tb-banner" data-testid="tb-status-banner" role="status">{{ msg }}</div>
      }

      @if (selectedRowKeys().size > 0) {
        <div class="tb-selection-bar" data-testid="tb-selection-summary" role="status">
          <span>
            Selected <strong>{{ selectedRowKeys().size }}</strong> row(s) &bull; Closing Dr:
            <strong class="mc-amount">{{ selectedTotals().debit | mcIndianCurrency }}</strong>
            &bull; Closing Cr:
            <strong class="mc-amount">{{ selectedTotals().credit | mcIndianCurrency }}</strong>
          </span>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="removeSelectedRow()">
            Hide Selected (Alt+R)
          </button>
        </div>
      }

      @if (loading()) {
        <div class="mc-card state-box">Computing double-entry Trial Balance...</div>
      } @else if (report(); as r) {
        <section class="mc-card tb-grid-card">
          <div class="table-scroll">
            <table class="mc-table tb-table" data-testid="tb-table">
              <thead>
                <tr>
                  <th>Particulars</th>
                  <th>Type</th>
                  @if (showOpeningColumns()) {
                    <th class="num-col" data-testid="tb-th-opening-dr">Opening Dr</th>
                    <th class="num-col" data-testid="tb-th-opening-cr">Opening Cr</th>
                  }
                  @if (showTransactionColumns()) {
                    <th class="num-col" data-testid="tb-th-transactions-dr">Transactions Dr</th>
                    <th class="num-col" data-testid="tb-th-transactions-cr">Transactions Cr</th>
                  }
                  <th class="num-col">Closing Debit</th>
                  <th class="num-col">Closing Credit</th>
                  @for (col of comparativeColumns(); track col.spec.id) {
                    <th class="num-col comp-col-head" [attr.data-testid]="'tb-comp-head-' + col.spec.id">
                      {{ col.spec.label }} (Dr / Cr)
                    </th>
                  }
                  @if (showPercentageColumn()) {
                    <th class="num-col" data-testid="tb-th-percentage">% of Total</th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (row of displayRows(); track row.id + '-' + row.rowType; let idx = $index) {
                  <tr
                    class="tb-row"
                    [class.tb-row-selected]="selectedIndex() === idx"
                    [class.tb-row-checked]="selectedRowKeys().has(row.rowType + ':' + row.id)"
                    [class.tb-row-group]="row.rowType === 'GROUP'"
                    [class.tb-row-child]="row.depthLevel > 0"
                    [attr.data-testid]="'tb-row-' + row.id"
                    (click)="selectRow(idx)"
                    (dblclick)="drillDownRow(row)"
                  >
                    <td>
                      <span
                        [class.indent-1]="row.depthLevel === 1"
                        [class.indent-2]="row.depthLevel >= 2"
                      >
                        @if (row.rowType === 'GROUP' && row.children.length > 0) {
                          <span class="expand-marker">
                            {{ isRowExploded(row) ? '▾' : '▸' }}
                          </span>
                        }
                        @if (row.rowType === 'GROUP') {
                          <strong>{{ row.name }}</strong>
                        } @else {
                          {{ row.name }}
                        }
                      </span>
                      @if (row.code) {
                        <mc-code-badge [code]="row.code" />
                      }
                    </td>
                    <td>
                      <span class="type-tag">{{ row.rowType }}</span>
                    </td>
                    @if (showOpeningColumns()) {
                      <td class="mc-amount num-col">
                        {{ isNonZero(row.openingDebit) ? (scaleAmount(row.openingDebit) | mcIndianCurrency) : '' }}
                      </td>
                      <td class="mc-amount num-col">
                        {{ isNonZero(row.openingCredit) ? (scaleAmount(row.openingCredit) | mcIndianCurrency) : '' }}
                      </td>
                    }
                    @if (showTransactionColumns()) {
                      <td class="mc-amount num-col">
                        {{ isNonZero(row.periodDebit) ? (scaleAmount(row.periodDebit) | mcIndianCurrency) : '' }}
                      </td>
                      <td class="mc-amount num-col">
                        {{ isNonZero(row.periodCredit) ? (scaleAmount(row.periodCredit) | mcIndianCurrency) : '' }}
                      </td>
                    }
                    <td class="mc-amount num-col" [attr.data-testid]="'tb-closing-dr-' + row.id">
                      {{ isNonZero(row.closingDebit) ? (scaleAmount(row.closingDebit) | mcIndianCurrency) : '' }}
                    </td>
                    <td class="mc-amount num-col" [attr.data-testid]="'tb-closing-cr-' + row.id">
                      {{ isNonZero(row.closingCredit) ? (scaleAmount(row.closingCredit) | mcIndianCurrency) : '' }}
                    </td>
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <td
                        class="mc-amount num-col muted-amt"
                        [attr.data-testid]="'tb-comp-cell-' + col.spec.id + '-' + row.id"
                      >
                        {{ formatComparativeCell(col, row) }}
                      </td>
                    }
                    @if (showPercentageColumn()) {
                      <td class="mc-amount num-col" [attr.data-testid]="'tb-pct-' + row.id">
                        {{ rowPercentage(row) }}
                      </td>
                    }
                  </tr>
                } @empty {
                  <tr>
                    <td [attr.colspan]="totalColumnCount()" class="mc-empty-records">
                      No matching records
                    </td>
                  </tr>
                }

                @if (
                  !activeGroupDrill() &&
                  (isNonZero(r.unadjustedForexDebit) || isNonZero(r.unadjustedForexCredit))
                ) {
                  <tr class="forex-row" data-testid="tb-unadjusted-forex-row">
                    <td><em>Unadjusted Forex Gain / Loss</em></td>
                    <td><span class="type-tag">FOREX</span></td>
                    @if (showOpeningColumns()) {
                      <td class="num-col"></td>
                      <td class="num-col"></td>
                    }
                    @if (showTransactionColumns()) {
                      <td class="num-col"></td>
                      <td class="num-col"></td>
                    }
                    <td class="mc-amount num-col">
                      {{
                        isNonZero(r.unadjustedForexDebit)
                          ? (scaleAmount(r.unadjustedForexDebit) | mcIndianCurrency)
                          : ''
                      }}
                    </td>
                    <td class="mc-amount num-col">
                      {{
                        isNonZero(r.unadjustedForexCredit)
                          ? (scaleAmount(r.unadjustedForexCredit) | mcIndianCurrency)
                          : ''
                      }}
                    </td>
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <td class="mc-amount num-col muted-amt">—</td>
                    }
                    @if (showPercentageColumn()) {
                      <td class="num-col"></td>
                    }
                  </tr>
                }
              </tbody>
              <tfoot>
                <tr class="grand-total-row">
                  <td colspan="2">
                    <strong>Grand Total</strong>
                    @if (effectiveTotals().isBalanced) {
                      <span class="mc-badge mc-badge-jade" data-testid="tb-balanced-badge">
                        Balanced (0.00 Diff)
                      </span>
                    } @else {
                      <span class="diff-warn" data-testid="tb-diff-badge">
                        Diff: {{ scaleAmount(effectiveTotals().differenceAmount) | mcIndianCurrency }}
                      </span>
                    }
                  </td>
                  @if (showOpeningColumns()) {
                    <td class="mc-amount num-col">
                      <strong>{{ scaleAmount(effectiveTotals().totalOpeningDebit) | mcIndianCurrency }}</strong>
                    </td>
                    <td class="mc-amount num-col">
                      <strong>{{ scaleAmount(effectiveTotals().totalOpeningCredit) | mcIndianCurrency }}</strong>
                    </td>
                  }
                  @if (showTransactionColumns()) {
                    <td class="mc-amount num-col">
                      <strong>{{ scaleAmount(effectiveTotals().totalPeriodDebit) | mcIndianCurrency }}</strong>
                    </td>
                    <td class="mc-amount num-col">
                      <strong>{{ scaleAmount(effectiveTotals().totalPeriodCredit) | mcIndianCurrency }}</strong>
                    </td>
                  }
                  <td class="mc-amount num-col" data-testid="tb-total-closing-debit">
                    <strong>{{ scaleAmount(effectiveTotals().totalClosingDebit) | mcIndianCurrency }}</strong>
                  </td>
                  <td class="mc-amount num-col" data-testid="tb-total-closing-credit">
                    <strong>{{ scaleAmount(effectiveTotals().totalClosingCredit) | mcIndianCurrency }}</strong>
                  </td>
                  @for (col of comparativeColumns(); track col.spec.id) {
                    <td class="mc-amount num-col muted-amt">
                      <strong>{{ scaleAmount(col.report.totalClosingDebit) | mcIndianCurrency }}</strong>
                    </td>
                  }
                  @if (showPercentageColumn()) {
                    <td class="mc-amount num-col">
                      <strong>100.00%</strong>
                    </td>
                  }
                </tr>
              </tfoot>
            </table>
          </div>

          <footer class="tb-footer">
            <div class="nav-links">
              @if (activeGroupDrill()) {
                <button type="button" class="mc-btn" (click)="popGroupDrill()">
                  &#x2190; Back to Parent Trial Balance (Esc)
                </button>
              }
              <a routerLink="/app/reports/pnl" class="mc-btn">Profit &amp; Loss A/c</a>
              <a routerLink="/app/reports/balance-sheet" class="mc-btn">Balance Sheet</a>
              <a routerLink="/app/reports/schedule-iii" class="mc-btn">Schedule III</a>
            </div>
            <span class="hint-text">
              Enter = Drill (Group &rarr; Sub-Group &rarr; Ledger Monthly &rarr; Register) &bull; Shift+Enter = Explode Row &bull; Space = Select
            </span>
          </footer>
        </section>
      }

      @if (periodModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Trial Balance Period"
          (keydown.escape)="periodModalOpen.set(false)"
        >
          <form class="mc-modal-dialog period-dialog" (ngSubmit)="applyPeriod()">
            <div class="mc-modal-header">
              <span>Trial Balance Period (F2)</span>
              <button type="button" class="mc-btn" (click)="periodModalOpen.set(false)">Esc</button>
            </div>
            <div class="mc-modal-body period-fields">
              <label class="field-col">
                <span>From Date</span>
                <input type="date" name="draftFrom" class="mc-input" [(ngModel)]="draftFrom" required />
              </label>
              <label class="field-col">
                <span>To Date</span>
                <input type="date" name="draftTo" class="mc-input" [(ngModel)]="draftTo" required />
              </label>
            </div>
            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="periodModalOpen.set(false)"
              >
                <mc-icon name="close" [size]="16" />
                <span>Close</span>
                @if (dateDialogHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button type="submit" class="mc-btn mc-btn-primary">
                <mc-icon name="calendar" [size]="16" />
                <span>Apply</span>
                @if (dateDialogHint('context.applyDate', 'A/a'); as aHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ aHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <mc-basis-of-values-modal
        [open]="basisModalOpen()"
        reportTitle="Trial Balance"
        [settings]="currentBasisSettings()"
        [showTbColumnOptions]="true"
        (applied)="applyBasisSettings($event)"
        (closed)="basisModalOpen.set(false)"
      />

      <mc-comparative-column-modal
        [open]="columnModalOpen()"
        [mode]="columnModalMode()"
        [initialSpec]="editingColumnSpec()"
        (submitted)="onComparativeColumnSubmitted($event)"
        (closed)="columnModalOpen.set(false)"
      />

      <mc-auto-column-modal
        [open]="autoColumnModalOpen()"
        [hasExistingColumns]="comparativeColumns().length > 0"
        (intervalSelected)="onAutoColumnIntervalSelected($event)"
        (cleared)="clearComparativeColumns()"
        (closed)="autoColumnModalOpen.set(false)"
      />

      <mc-report-output-modal
        [open]="outputModalOpen()"
        [reportTitle]="activeGroupDrill() ? 'Group Summary — ' + activeGroupDrill()!.groupName : 'Trial Balance'"
        [boundsLabel]="fromDate() + ' to ' + toDate()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .tb-page {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .tb-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .tb-title-block h1 {
      margin: 0.2rem 0 0.1rem;
      font-size: 1.15rem;
      font-weight: 700;
    }

    .tb-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }

    .tb-pill-row {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      flex-wrap: wrap;
    }

    .tb-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }

    .tb-drill-chip,
    .tb-opt-chip {
      background: rgba(76, 225, 189, 0.16);
      border: 1px solid #4ce1bd;
      color: #4ce1bd;
      border-radius: 4px;
      padding: 0.08rem 0.45rem;
      font-size: 0.7rem;
      font-weight: 600;
    }

    .tb-actions {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .tb-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .tb-selection-bar {
      padding: 0.45rem 0.85rem;
      background: #e6f7f5;
      border: 1px solid #008d87;
      color: #142f42;
      border-radius: 6px;
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: 0.8rem;
    }

    .state-box {
      padding: 2rem;
      text-align: center;
      font-weight: 500;
      color: #475569;
    }

    .tb-grid-card {
      overflow: hidden;
    }

    .table-scroll {
      overflow-x: auto;
    }

    .num-col {
      text-align: right;
    }

    .comp-col-head {
      background: #e2e8f0;
      color: #142f42;
    }

    .muted-amt {
      color: #475569;
    }

    .tb-row {
      cursor: pointer;
    }

    .tb-row-group {
      background: #f8fafc;
    }

    .tb-row-selected {
      background: #e6f7f5;
      outline: 2px solid #008d87;
      outline-offset: -2px;
    }

    .tb-row-checked td {
      background: #fef9c3;
    }

    .indent-1 {
      padding-left: 1.2rem;
    }

    .indent-2 {
      padding-left: 2.2rem;
    }

    .expand-marker {
      display: inline-block;
      width: 1rem;
      color: #008d87;
      font-weight: 700;
    }

    .type-tag {
      font-size: 0.68rem;
      font-weight: 700;
      padding: 0.1rem 0.38rem;
      border-radius: 4px;
      background: #f1f5f9;
      color: #334155;
    }

    .forex-row {
      background: #fffbeb;
    }

    .grand-total-row td {
      background: #f6faf9;
      border-top: 2px solid #142f42;
      padding-top: 0.6rem;
      padding-bottom: 0.6rem;
    }

    .diff-warn {
      margin-left: 0.5rem;
      color: #b91c1c;
      font-size: 0.75rem;
      font-weight: 700;
    }

    .tb-footer {
      padding: 0.65rem 1rem;
      border-top: 1px solid #e2e8f0;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
      background: #f8fafc;
    }

    .nav-links {
      display: flex;
      gap: 0.4rem;
      flex-wrap: wrap;
    }

    .hint-text {
      font-size: 0.75rem;
      color: #475569;
      font-weight: 500;
    }

    .period-dialog {
      width: min(400px, 92vw);
    }

    .period-fields {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .field-col {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      font-size: 0.8rem;
      font-weight: 600;
    }
  `,
})
export class TrialBalanceComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly overlayFrameId = input<string | null>(null);
  readonly initialGroupId = input<string | null>(null);
  readonly initialGroupName = input<string | null>(null);
  readonly initialFromDate = input<string | null>(null);
  readonly initialToDate = input<string | null>(null);

  private readonly companyContext = inject(CompanyContextStore);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly destroyRef = inject(DestroyRef);

  readonly fromDate = signal<string>(this.companyContext.periodFrom());
  readonly toDate = signal<string>(this.companyContext.periodTo());
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);
  readonly roundingScale = signal<ReportRoundingScale>('UNITS');
  readonly showOpeningOverride = signal<boolean | null>(null);
  readonly showTransactionsOverride = signal<boolean | null>(null);
  readonly viewMode = signal<'GROUP' | 'LEDGER'>('GROUP');
  readonly detailedMode = signal<boolean>(false);
  readonly explodedRowKeys = signal<ReadonlySet<string>>(new Set());

  readonly comparativeColumns = signal<readonly TbComparativeColumn[]>([]);
  readonly autoColumnar = computed<boolean>(
    () => this.comparativeColumns().length > 0 || this.autoColumnModalOpen(),
  );

  readonly loading = signal<boolean>(false);
  readonly report = signal<TrialBalanceReportDto | null>(null);
  readonly selectedIndex = signal<number>(0);
  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly hiddenBatches = signal<readonly (readonly string[])[]>([]);
  readonly removedRowKeys = computed<readonly string[]>(() => this.hiddenBatches().flat());

  readonly statusMessage = signal<string | null>(null);
  readonly periodModalOpen = signal<boolean>(false);
  readonly basisModalOpen = signal<boolean>(false);
  readonly columnModalOpen = signal<boolean>(false);
  readonly columnModalMode = signal<'ADD' | 'ALTER'>('ADD');
  readonly editingColumnSpec = signal<ComparativeColumnSpec | null>(null);
  readonly autoColumnModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);

  readonly groupDrillStack = signal<readonly TbGroupDrillStep[]>([]);
  private initialRootScopeGroupId: string | null = null;

  draftFrom = '';
  draftTo = '';
  private periodModalHandle: ActiveModalContextHandle | null = null;

  dateDialogHint(commandId: string, pairSpec: 'A/a' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'context.dateDialog',
      commandId,
      asciiPair(pairSpec),
    );
  }

  constructor() {
    effect(() => {
      const open = this.periodModalOpen();
      if (this.periodModalHandle) {
        this.periodModalHandle.close();
        this.periodModalHandle = null;
      }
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
              effect: 'Apply selected Trial Balance period.',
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
              effect: 'Close Trial Balance period dialog.',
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

  readonly activeGroupDrill = computed<TbGroupDrillStep | null>(() => {
    const stack = this.groupDrillStack();
    return stack.length > 0 ? stack[stack.length - 1] : null;
  });

  readonly showOpeningColumns = computed<boolean>(
    () => this.showOpeningOverride() ?? this.companyContext.f12Config().showOpeningBalances,
  );

  readonly showTransactionColumns = computed<boolean>(
    () => this.showTransactionsOverride() ?? this.companyContext.f12Config().showTransactions,
  );

  readonly showPercentageColumn = computed<boolean>(
    () => this.companyContext.f12Config().showPercentages,
  );

  readonly currentBasisSettings = computed<ReportBasisSettings>(() => ({
    includeOptional: this.includeOptional(),
    includePostDated: this.includePostDated(),
    roundingScale: this.roundingScale(),
    showOpening: this.showOpeningColumns(),
    showTransactions: this.showTransactionColumns(),
  }));

  readonly totalColumnCount = computed<number>(() => {
    let cols = 3 + this.comparativeColumns().length;
    if (this.showOpeningColumns()) cols += 2;
    if (this.showTransactionColumns()) cols += 2;
    if (this.showPercentageColumn()) cols += 1;
    return cols;
  });

  readonly displayRows = computed<readonly TrialBalanceRowDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedRowKeys());
    const drill = this.activeGroupDrill();

    if (drill) {
      const matchedGroup = findTrialBalanceGroupRecursive(
        r.groupRows,
        drill.groupId,
        drill.groupName,
      );
      if (matchedGroup && matchedGroup.children.length > 0) {
        return flattenTrialBalanceRows(
          matchedGroup.children,
          this.detailedMode(),
          this.explodedRowKeys(),
          hidden,
          0,
        );
      }
      const byParent = r.ledgerRows.filter(
        (l) => l.parentGroupId === drill.groupId || l.groupName === drill.groupName,
      );
      const fallback = byParent.length > 0 ? byParent : matchedGroup ? [matchedGroup] : r.ledgerRows;
      return fallback
        .filter((row) => !hidden.has(`${row.rowType}:${row.id}`))
        .map((row) => ({ ...row, depthLevel: 0 }));
    }

    if (this.viewMode() === 'LEDGER') {
      const base = r.ledgerRows.length > 0 ? r.ledgerRows : r.groupRows;
      return base
        .filter((row) => !hidden.has(`${row.rowType}:${row.id}`))
        .map((row) => ({ ...row, depthLevel: 0 }));
    }

    const baseGroups = r.groupRows.length > 0 ? r.groupRows : r.ledgerRows;
    return flattenTrialBalanceRows(
      baseGroups,
      this.detailedMode(),
      this.explodedRowKeys(),
      hidden,
      0,
    );
  });

  readonly effectiveTotals = computed(() => {
    const r = this.report();
    const scale = this.companyContext.currencyScale();
    if (!r) {
      const zero = ExactDecimal.zero(scale).toWireString(scale);
      return {
        totalOpeningDebit: zero,
        totalOpeningCredit: zero,
        totalPeriodDebit: zero,
        totalPeriodCredit: zero,
        totalClosingDebit: zero,
        totalClosingCredit: zero,
        differenceAmount: zero,
        isBalanced: true,
      };
    }

    // When drilled into a specific group OR when rows are hidden, sum top-level visible rows
    // (note: flattenTrialBalanceRows ALREADY deducted any hidden child ledgers from their visible parent group!)
    if (!this.activeGroupDrill() && this.removedRowKeys().length === 0) {
      return {
        totalOpeningDebit: r.totalOpeningDebit,
        totalOpeningCredit: r.totalOpeningCredit,
        totalPeriodDebit: r.totalPeriodDebit,
        totalPeriodCredit: r.totalPeriodCredit,
        totalClosingDebit: r.totalClosingDebit,
        totalClosingCredit: r.totalClosingCredit,
        differenceAmount: r.differenceAmount,
        isBalanced: r.isBalanced,
      };
    }

    const topRows = this.displayRows().filter((row) => row.depthLevel === 0);
    let opDr = ExactDecimal.zero(scale);
    let opCr = ExactDecimal.zero(scale);
    let perDr = ExactDecimal.zero(scale);
    let perCr = ExactDecimal.zero(scale);
    let clDr = ExactDecimal.zero(scale);
    let clCr = ExactDecimal.zero(scale);

    for (const row of topRows) {
      opDr = opDr.add(exactParseOrZero(row.openingDebit, scale), scale);
      opCr = opCr.add(exactParseOrZero(row.openingCredit, scale), scale);
      perDr = perDr.add(exactParseOrZero(row.periodDebit, scale), scale);
      perCr = perCr.add(exactParseOrZero(row.periodCredit, scale), scale);
      clDr = clDr.add(exactParseOrZero(row.closingDebit, scale), scale);
      clCr = clCr.add(exactParseOrZero(row.closingCredit, scale), scale);
    }

    if (!this.activeGroupDrill()) {
      clDr = clDr.add(exactParseOrZero(r.unadjustedForexDebit, scale), scale);
      clCr = clCr.add(exactParseOrZero(r.unadjustedForexCredit, scale), scale);
    }

    const diff = clDr.sub(clCr, scale).abs();
    return {
      totalOpeningDebit: opDr.toWireString(scale),
      totalOpeningCredit: opCr.toWireString(scale),
      totalPeriodDebit: perDr.toWireString(scale),
      totalPeriodCredit: perCr.toWireString(scale),
      totalClosingDebit: clDr.toWireString(scale),
      totalClosingCredit: clCr.toWireString(scale),
      differenceAmount: diff.toWireString(scale),
      isBalanced: clDr.equals(clCr),
    };
  });

  readonly selectedTotals = computed(() => {
    const scale = this.companyContext.currencyScale();
    const sel = this.selectedRowKeys();
    const rows = this.displayRows().filter((r) => sel.has(`${r.rowType}:${r.id}`));
    let dr = ExactDecimal.zero(scale);
    let cr = ExactDecimal.zero(scale);
    for (const row of rows) {
      dr = dr.add(exactParseOrZero(row.closingDebit, scale), scale);
      cr = cr.add(exactParseOrZero(row.closingCredit, scale), scale);
    }
    return {
      debit: dr.toWireString(scale),
      credit: cr.toWireString(scale),
    };
  });

  private isActiveTopView(): boolean {
    if (this.embeddedOverlay()) {
      return true;
    }
    return (
      !this.navStack.hasOverlays() ||
      this.navStack.topFrame()?.route === TB_GROUP_DRILL_ROUTE_TOKEN
    );
  }

  private anyModalOpen(): boolean {
    return (
      this.periodModalOpen() ||
      this.basisModalOpen() ||
      this.columnModalOpen() ||
      this.autoColumnModalOpen() ||
      this.outputModalOpen()
    );
  }

  ngOnInit(): void {
    const qp = this.route?.snapshot.queryParamMap;
    const grpId = this.initialGroupId() ?? qp?.get('groupId') ?? null;
    const grpName = this.initialGroupName() ?? qp?.get('groupName') ?? null;
    const fromP = this.initialFromDate() ?? qp?.get('fromDate') ?? null;
    const toP = this.initialToDate() ?? qp?.get('toDate') ?? null;
    if (fromP) this.fromDate.set(fromP);
    if (toP) this.toDate.set(toP);

    if (grpId || grpName) {
      this.initialRootScopeGroupId = grpId ?? grpName;
      this.groupDrillStack.set([
        {
          groupId: grpId ?? '',
          groupName: grpName ?? grpId ?? 'Group',
          priorSelectedIndex: 0,
          pushedNavToken: false,
        },
      ]);
    }

    const saved = this.navStack.getFrameState<{
      selectedIndex?: number;
      groupDrillStack?: readonly TbGroupDrillStep[];
      viewMode?: 'GROUP' | 'LEDGER';
      detailedMode?: boolean;
    }>(this.overlayFrameId());
    if (saved) {
      if (saved.groupDrillStack && saved.groupDrillStack.length > 0) {
        this.groupDrillStack.set(saved.groupDrillStack);
      }
      if (saved.viewMode) this.viewMode.set(saved.viewMode);
      if (saved.detailedMode !== undefined) this.detailedMode.set(saved.detailedMode);
      if (typeof saved.selectedIndex === 'number') this.selectedIndex.set(saved.selectedIndex);
    }

    const enabled = (): boolean => this.isActiveTopView() && !this.anyModalOpen();
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'report.toggleItemWise',
        'REPORT',
        () => this.toggleViewMode(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'voucher.payment',
        'SCREEN',
        () => this.toggleViewMode(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        'REPORT',
        () => this.toggleDetailed(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.explodeRow',
        'REPORT',
        () => this.explodeFocusedRow(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.basisOfValues',
        'REPORT',
        () => this.basisModalOpen.set(true),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.addColumn',
        'REPORT',
        () => this.openAddColumnModal(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.alterColumn',
        'REPORT',
        () => this.openAlterColumnModal(),
        () => enabled() && this.comparativeColumns().length > 0,
      ),
      this.shortcutRegistry.bindHandler(
        'report.autoColumn',
        'REPORT',
        () => this.openAutoColumnModal(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.deleteColumn',
        'REPORT',
        () => this.deleteLastComparativeColumn(),
        () => enabled() && this.comparativeColumns().length > 0,
      ),
      this.shortcutRegistry.bindHandler(
        'context.changeDate',
        'REPORT',
        () => this.openPeriodModal(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'context.changePeriod',
        'REPORT',
        () => this.openPeriodModal(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'print.current',
        'REPORT',
        () => this.outputModalOpen.set(true),
        enabled,
      ),
      this.draftCoordinator.registerReportRefresher(() => this.reload()),
      this.shortcutRegistry.bindHandler(
        'register.toggleSelectRow',
        'REPORT',
        () => this.toggleSelectFocusedRow(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.selectAllRows',
        'REPORT',
        () => this.toggleSelectAllRows(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.removeLine',
        'REPORT',
        () => this.removeSelectedRow(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreLine',
        'REPORT',
        () => this.restoreLastRemovedRow(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreAllLines',
        'REPORT',
        () => this.restoreAllRemovedRows(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'nav.escape',
        'MODAL',
        () => {
          if (this.outputModalOpen()) {
            this.outputModalOpen.set(false);
            return true;
          }
          if (this.basisModalOpen()) {
            this.basisModalOpen.set(false);
            return true;
          }
          if (this.columnModalOpen()) {
            this.columnModalOpen.set(false);
            return true;
          }
          if (this.autoColumnModalOpen()) {
            this.autoColumnModalOpen.set(false);
            return true;
          }
          if (this.periodModalOpen()) {
            this.periodModalOpen.set(false);
            return true;
          }
          if (this.canPopInternalGroupDrill()) {
            this.popGroupDrill();
            return true;
          }
          return false;
        },
        () =>
          this.isActiveTopView() &&
          (this.anyModalOpen() || this.canPopInternalGroupDrill()),
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      if (this.periodModalHandle) {
        this.periodModalHandle.close();
        this.periodModalHandle = null;
      }
    });

    void this.reload(saved?.selectedIndex);
  }

  private canPopInternalGroupDrill(): boolean {
    const depth = this.groupDrillStack().length;
    if (this.embeddedOverlay() && this.initialRootScopeGroupId) {
      return depth > 1;
    }
    return depth > 0;
  }

  isRowExploded(row: TrialBalanceRowDto): boolean {
    return this.detailedMode() || this.explodedRowKeys().has(`${row.rowType}:${row.id}`);
  }

  explodeFocusedRow(): void {
    const rows = this.displayRows();
    const target = rows[Math.min(Math.max(0, this.selectedIndex()), rows.length - 1)];
    if (!target || target.rowType !== 'GROUP' || target.children.length === 0) {
      return;
    }
    const key = `${target.rowType}:${target.id}`;
    const next = new Set(this.explodedRowKeys());
    if (next.has(key)) next.delete(key);
    else next.add(key);
    this.explodedRowKeys.set(next);
  }

  toggleSelectFocusedRow(): void {
    const rows = this.displayRows();
    if (rows.length === 0) return;
    const idx = Math.min(Math.max(0, this.selectedIndex()), rows.length - 1);
    const key = `${rows[idx].rowType}:${rows[idx].id}`;
    const next = new Set(this.selectedRowKeys());
    if (next.has(key)) next.delete(key);
    else next.add(key);
    this.selectedRowKeys.set(next);
    if (idx < rows.length - 1) this.selectedIndex.set(idx + 1);
  }

  toggleSelectAllRows(): void {
    const rows = this.displayRows();
    if (this.selectedRowKeys().size === rows.length && rows.length > 0) {
      this.selectedRowKeys.set(new Set());
    } else {
      this.selectedRowKeys.set(new Set(rows.map((r) => `${r.rowType}:${r.id}`)));
    }
  }

  removeSelectedRow(): void {
    const rows = this.displayRows();
    if (rows.length === 0) return;
    const selected = Array.from(this.selectedRowKeys());
    const batch =
      selected.length > 0
        ? selected
        : (() => {
            const target = rows[Math.min(Math.max(0, this.selectedIndex()), rows.length - 1)];
            return target ? [`${target.rowType}:${target.id}`] : [];
          })();
    if (batch.length === 0) return;
    this.hiddenBatches.set([...this.hiddenBatches(), batch]);
    this.selectedRowKeys.set(new Set());
    const nextLen = this.displayRows().length;
    if (this.selectedIndex() >= nextLen && nextLen > 0) {
      this.selectedIndex.set(nextLen - 1);
    }
  }

  restoreLastRemovedRow(): void {
    const stack = this.hiddenBatches();
    if (stack.length === 0) return;
    this.hiddenBatches.set(stack.slice(0, -1));
  }

  restoreAllRemovedRows(): void {
    this.hiddenBatches.set([]);
  }

  openAddColumnModal(): void {
    this.columnModalMode.set('ADD');
    this.editingColumnSpec.set({
      id: `tb-cmp-${Date.now()}`,
      label: 'Comparative',
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      asOfDate: this.toDate(),
      includeOptional: this.includeOptional(),
      includePostDated: this.includePostDated(),
    });
    this.columnModalOpen.set(true);
  }

  openAlterColumnModal(): void {
    const cols = this.comparativeColumns();
    if (cols.length === 0) return;
    this.columnModalMode.set('ALTER');
    this.editingColumnSpec.set(cols[cols.length - 1].spec);
    this.columnModalOpen.set(true);
  }

  openAutoColumnModal(): void {
    this.autoColumnModalOpen.set(true);
  }

  async onComparativeColumnSubmitted(spec: ComparativeColumnSpec): Promise<void> {
    this.columnModalOpen.set(false);
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      const fetched = await this.reportsService.getTrialBalance(companyId, {
        fromDate: spec.fromDate,
        toDate: spec.toDate,
        includeOptional: spec.includeOptional,
        includePostDated: spec.includePostDated,
        roundingScale: this.roundingScale(),
      });
      if (this.columnModalMode() === 'ALTER' && this.comparativeColumns().length > 0) {
        const next = [...this.comparativeColumns()];
        next[next.length - 1] = { spec, report: fetched };
        this.comparativeColumns.set(next);
      } else {
        this.comparativeColumns.set([...this.comparativeColumns(), { spec, report: fetched }]);
      }
      this.statusMessage.set(`Loaded live comparative column: ${spec.label}.`);
    } catch {
      this.statusMessage.set(`Unable to fetch comparative period ${spec.label}.`);
    }
  }

  async onAutoColumnIntervalSelected(interval: AutoColumnInterval): Promise<void> {
    this.autoColumnModalOpen.set(false);
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const specs = generateAutoColumnPeriods(
      interval,
      this.fromDate(),
      this.toDate(),
      this.includeOptional(),
      this.includePostDated(),
    );
    try {
      const fetched = await Promise.all(
        specs.map(async (spec) => ({
          spec,
          report: await this.reportsService.getTrialBalance(companyId, {
            fromDate: spec.fromDate,
            toDate: spec.toDate,
            includeOptional: spec.includeOptional,
            includePostDated: spec.includePostDated,
            roundingScale: this.roundingScale(),
          }),
        })),
      );
      this.comparativeColumns.set(fetched);
      this.statusMessage.set(`Generated ${fetched.length} live ${interval.toLowerCase()} column(s).`);
    } catch {
      this.statusMessage.set('Unable to generate auto columns.');
    }
  }

  deleteLastComparativeColumn(): void {
    const cols = this.comparativeColumns();
    if (cols.length === 0) return;
    this.comparativeColumns.set(cols.slice(0, -1));
  }

  clearComparativeColumns(): void {
    this.autoColumnModalOpen.set(false);
    this.comparativeColumns.set([]);
  }

  formatComparativeCell(col: TbComparativeColumn, row: TrialBalanceRowDto): string {
    const source = row.rowType === 'LEDGER' ? col.report.ledgerRows : col.report.groupRows;
    const found =
      lookupComparativeTrialBalanceRow(source, row) ??
      lookupComparativeTrialBalanceRow(col.report.groupRows, row);
    if (!found) return '0.00';
    const scale = this.companyContext.currencyScale();
    const dr = exactParseOrZero(found.closingDebit, scale);
    const cr = exactParseOrZero(found.closingCredit, scale);
    const colServerScale = col.report.roundingScale;
    if (!dr.isZero() && cr.isZero()) {
      return `${scaleDisplayWire(found.closingDebit, this.roundingScale(), colServerScale, scale)} Dr`;
    }
    if (!cr.isZero() && dr.isZero()) {
      return `${scaleDisplayWire(found.closingCredit, this.roundingScale(), colServerScale, scale)} Cr`;
    }
    if (dr.isZero() && cr.isZero()) {
      return '0.00';
    }
    return `${scaleDisplayWire(found.closingDebit, this.roundingScale(), colServerScale, scale)} Dr / ${scaleDisplayWire(found.closingCredit, this.roundingScale(), colServerScale, scale)} Cr`;
  }

  applyBasisSettings(next: ReportBasisSettings): void {
    this.basisModalOpen.set(false);
    this.includeOptional.set(next.includeOptional);
    this.includePostDated.set(next.includePostDated);
    this.roundingScale.set(next.roundingScale);
    this.showOpeningOverride.set(Boolean(next.showOpening));
    this.showTransactionsOverride.set(Boolean(next.showTransactions));
    void this.reload();
  }

  scaleAmount(wire: string): string {
    return scaleDisplayWire(
      wire,
      this.roundingScale(),
      this.report()?.roundingScale,
      this.companyContext.currencyScale(),
    );
  }

  async reload(preserveSelectedIndex?: number): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;

    this.loading.set(true);
    try {
      const data = await this.reportsService.getTrialBalance(companyId, {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        includeOptional: this.includeOptional(),
        includePostDated: this.includePostDated(),
        roundingScale: this.roundingScale(),
      });
      this.report.set(data);
      this.hiddenBatches.set([]);
      this.selectedRowKeys.set(new Set());
      if (preserveSelectedIndex !== undefined) {
        this.selectedIndex.set(
          Math.min(Math.max(0, preserveSelectedIndex), Math.max(0, this.displayRows().length - 1)),
        );
      } else {
        this.selectedIndex.set(0);
      }
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  toggleViewMode(): void {
    this.viewMode.set(this.viewMode() === 'GROUP' ? 'LEDGER' : 'GROUP');
    this.selectedIndex.set(0);
  }

  toggleDetailed(): void {
    this.detailedMode.set(!this.detailedMode());
    this.selectedIndex.set(0);
  }

  toggleIncludeOptional(): void {
    this.includeOptional.set(!this.includeOptional());
    void this.reload();
  }

  openPeriodModal(): void {
    this.draftFrom = this.fromDate();
    this.draftTo = this.toDate();
    this.periodModalOpen.set(true);
  }

  applyPeriod(): void {
    if (this.draftFrom && this.draftTo) {
      this.fromDate.set(this.draftFrom);
      this.toDate.set(this.draftTo);
      this.periodModalOpen.set(false);
      void this.reload();
    }
  }

  selectRow(idx: number): void {
    this.selectedIndex.set(idx);
  }

  drillDownRow(row: TrialBalanceRowDto): void {
    if (row.rowType === 'GROUP') {
      const priorIdx = this.selectedIndex();
      let pushedNavToken = false;
      if (!this.embeddedOverlay()) {
        this.navStack.push({
          title: `Trial Balance Group: ${row.name}`,
          route: TB_GROUP_DRILL_ROUTE_TOKEN,
          params: { groupId: row.groupId ?? row.id, groupName: row.name },
        });
        pushedNavToken = true;
      }
      this.groupDrillStack.set([
        ...this.groupDrillStack(),
        {
          groupId: row.groupId ?? row.id,
          groupName: row.name,
          priorSelectedIndex: priorIdx,
          pushedNavToken,
        },
      ]);
      this.selectedIndex.set(0);
      return;
    }

    // Level 3: Ledger -> Ledger Monthly Summary (with frame state saved for Esc cursor restore!)
    this.navStack.saveFrameState(this.overlayFrameId(), {
      selectedIndex: this.selectedIndex(),
      groupDrillStack: this.groupDrillStack(),
      viewMode: this.viewMode(),
      detailedMode: this.detailedMode(),
    });
    this.navStack.push({
      title: `Ledger Monthly Summary: ${row.name}`,
      route: '/app/reports/account-books',
      params: {
        bookType: 'LEDGER_VOUCHERS',
        ledgerId: row.ledgerId ?? row.id,
        ledgerName: row.name,
        view: 'MONTHLY',
        fromDate: this.fromDate(),
        toDate: this.toDate(),
      },
    });
  }

  popGroupDrill(): void {
    const stack = this.groupDrillStack();
    if (stack.length === 0) return;
    const popped = stack[stack.length - 1];
    this.groupDrillStack.set(stack.slice(0, -1));
    if (popped.pushedNavToken && this.navStack.topFrame()?.route === TB_GROUP_DRILL_ROUTE_TOKEN) {
      this.navStack.pop();
    }
    this.selectedIndex.set(popped.priorSelectedIndex);
  }

  private pdfSlugAndPayload(): {
    readonly slug: 'trial-balance' | 'group-summary';
    readonly payload: Record<string, unknown>;
    readonly filename: string;
  } {
    const grp = this.activeGroupDrill();
    if (grp) {
      return {
        slug: 'group-summary',
        payload: {
          groupId: grp.groupId || null,
          fromDate: this.fromDate(),
          toDate: this.toDate(),
          includeOptional: this.includeOptional(),
          includePostDated: this.includePostDated(),
          roundingScale: this.roundingScale(),
        },
        filename: `GroupSummary_${grp.groupName}_${this.fromDate()}_${this.toDate()}.pdf`,
      };
    }
    return {
      slug: 'trial-balance',
      payload: {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        includeOptional: this.includeOptional(),
        includePostDated: this.includePostDated(),
        roundingScale: this.roundingScale(),
        detailed: this.detailedMode(),
      },
      filename: `TrialBalance_${this.fromDate()}_${this.toDate()}.pdf`,
    };
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const { slug, payload, filename } = this.pdfSlugAndPayload();
    await this.reportsService.printReportPdf(companyId, slug, payload, filename);
    this.statusMessage.set('Trial Balance PDF opened for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const { slug, payload, filename } = this.pdfSlugAndPayload();
    await this.reportsService.exportReportPdf(companyId, slug, payload, filename);
    this.statusMessage.set('Trial Balance PDF generated cleanly.');
  }

  isNonZero(wire: string): boolean {
    const dec = ExactDecimal.tryParse(wire, 6, 'HALF_UP');
    return dec !== null && !dec.isZero();
  }

  rowPercentage(row: TrialBalanceRowDto): string {
    const totals = this.effectiveTotals();
    const rowDr = ExactDecimal.tryParse(row.closingDebit, 6, 'HALF_UP') ?? ExactDecimal.zero(6);
    const rowCr = ExactDecimal.tryParse(row.closingCredit, 6, 'HALF_UP') ?? ExactDecimal.zero(6);
    const isDr = !rowDr.isZero();
    const num = isDr ? rowDr : rowCr;
    const denWire = isDr ? totals.totalClosingDebit : totals.totalClosingCredit;
    const den = ExactDecimal.tryParse(denWire, 6, 'HALF_UP') ?? ExactDecimal.zero(6);
    if (num.isZero() || den.isZero()) {
      return '—';
    }
    const pct = num.mulScaled(ExactDecimal.fromInt(100, 2), 6, 'HALF_UP').divHalfUp(den, 2);
    return `${pct.toWireString(2)}%`;
  }

  stepPeriod(delta: 1 | -1): void {
    const addDays = (iso: string, days: number): string => {
      const d = new Date(`${iso}T00:00:00Z`);
      if (Number.isNaN(d.getTime())) return iso;
      d.setUTCDate(d.getUTCDate() + days);
      return d.toISOString().slice(0, 10);
    };
    const nextFrom = addDays(this.fromDate(), delta);
    const nextTo = addDays(this.toDate(), delta);
    this.fromDate.set(nextFrom);
    this.toDate.set(nextTo);
    this.statusMessage.set(`Period stepped to ${nextFrom} – ${nextTo}.`);
    void this.reload();
  }

  @HostListener('document:keydown', ['$event'])
  onKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen() || isEditableTextElement(event.target) || !this.isActiveTopView()) {
      return;
    }

    if (event.key === 'Escape' && this.canPopInternalGroupDrill()) {
      event.preventDefault();
      this.popGroupDrill();
      return;
    }

    if (
      !event.altKey &&
      !event.ctrlKey &&
      !event.metaKey &&
      (event.key === '+' || event.key === '=')
    ) {
      event.preventDefault();
      this.stepPeriod(1);
      return;
    }
    if (
      !event.altKey &&
      !event.ctrlKey &&
      !event.metaKey &&
      (event.key === '-' || event.key === '_')
    ) {
      event.preventDefault();
      this.stepPeriod(-1);
      return;
    }

    const rows = this.displayRows();
    if (rows.length === 0) return;

    if (event.ctrlKey && !event.altKey && !event.metaKey && event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedIndex.set(0);
      return;
    }
    if (event.ctrlKey && !event.altKey && !event.metaKey && event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedIndex.set(rows.length - 1);
      return;
    }

    if (event.altKey || event.ctrlKey || event.metaKey) return;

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
    } else if (event.key === 'Enter') {
      const target = rows[this.selectedIndex()];
      if (target) {
        event.preventDefault();
        this.drillDownRow(target);
      }
    }
  }
}
