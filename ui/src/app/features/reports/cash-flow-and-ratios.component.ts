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
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { BasisOfValuesModalComponent } from './report-analytics-modals.component';
import {
  ReportBasisSettings,
  exactSumStrings,
  parseReportDrillRoute,
  scaleDisplayWire,
} from './report-analytics.models';
import {
  CashFlowActivityRowDto,
  CashFlowMonthRowDto,
  CashFlowReportDto,
  FundsFlowLineDto,
  FundsFlowMonthRowDto,
  FundsFlowReportDto,
  FundsFlowWorkingCapitalRowDto,
  PrintableReportType,
  RatioAnalysisReportDto,
  ReportRoundingScale,
} from './reports.models';
import { ReportsService } from './reports.service';

export type CashFlowRatioTab = 'CASH_FLOW' | 'FUNDS_FLOW' | 'RATIOS';

interface CfrNavRow {
  readonly key: string;
  readonly label: string;
  readonly amount: string;
  readonly groupId?: string | null;
  readonly route?: string | null;
  readonly params?: Readonly<Record<string, string>>;
}

@Component({
  selector: 'mc-cash-flow-and-ratios',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    IndianCurrencyPipe,
    SemanticIconComponent,
    ReportOutputModalComponent,
    BasisOfValuesModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="cfr-page">
      <header class="mc-card cfr-header">
        <div>
          <div class="cfr-pill-row">
            <span class="cfr-pill">Liquidity, Working Capital &amp; Profitability Analytics</span>
            @if (includeOptional()) {
              <span class="cfr-chip">Incl. Optional</span>
            }
            @if (includePostDated()) {
              <span class="cfr-chip">Incl. Post-Dated</span>
            }
            @if (roundingScale() !== 'UNITS') {
              <span class="cfr-chip">Scale: {{ roundingScale() }}</span>
            }
          </div>
          <h1>
            @switch (activeTab()) {
              @case ('CASH_FLOW') {
                Cash Flow Statement (Operating, Investing &amp; Financing)
              }
              @case ('FUNDS_FLOW') {
                Funds Flow Statement (Working Capital &amp; Sources / Applications)
              }
              @default {
                Ratio Analysis (Principal Groups &amp; Principal Ratios)
              }
            }
          </h1>
          <p class="cfr-sub">
            Period <span class="mc-code">{{ fromDate() }}</span> to
            <span class="mc-code">{{ toDate() }}</span> &bull; Arrow Up/Down + Enter = Drill Down &bull;
            Ctrl+B = Basis &bull; Ctrl+P = Print/PDF
          </p>
        </div>

        <div class="cfr-actions">
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'CASH_FLOW'"
            data-testid="tab-cash-flow"
            (click)="switchTab('CASH_FLOW')"
          >
            Cash Flow
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'FUNDS_FLOW'"
            data-testid="tab-funds-flow"
            (click)="switchTab('FUNDS_FLOW')"
          >
            Funds Flow
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'RATIOS'"
            data-testid="tab-ratios"
            (click)="switchTab('RATIOS')"
          >
            Ratio Analysis
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="cfr-detailed-btn"
            (click)="detailedMode.set(!detailedMode())"
          >
            Alt+F1: {{ detailedMode() ? 'Condensed' : 'Detailed' }}
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="cfr-basis-btn"
            (click)="basisModalOpen.set(true)"
          >
            Ctrl+B: Basis
          </button>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="openPeriodModal()">
            <mc-icon name="calendar" [size]="16" />
            <span>F2: Period</span>
          </button>
          @if (hiddenBatches().length > 0) {
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="cfr-restore-btn"
              (click)="restoreLastHiddenBatch()"
            >
              Restore ({{ hiddenKeySet().size }}) &bull; Alt+U
            </button>
          }
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="cfr-output-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print / PDF (Ctrl+P)</span>
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="cfr-banner" data-testid="cfr-status-banner" role="status">{{ msg }}</div>
      }

      @if (selectedRowKeys().size > 0) {
        <div class="cfr-selection-bar" data-testid="cfr-selection-summary" role="status">
          <span>
            Selected <strong>{{ selectedRowKeys().size }}</strong> row(s) &bull; Sum:
            <strong class="mc-amount">{{ scaleAmount(selectedSumAmount()) | mcIndianCurrency }}</strong>
          </span>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="hideSelectedOrFocused()">
            Hide Selected (Alt+R)
          </button>
        </div>
      }

      @if (loading()) {
        <div class="mc-card state-box">Computing Cash Flow, Funds Flow &amp; Financial Ratios...</div>
      } @else if (activeTab() === 'CASH_FLOW' && cashFlow(); as cf) {
        <section class="kpi-grid" data-testid="cash-flow-kpis">
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Opening Cash &amp; Bank</span>
            <span class="mc-amount kpi-val">{{ scaleAmount(cf.openingCashAndBank) | mcIndianCurrency }}</span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Net Operating Flow</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="cf-net-operating">
              {{ scaleAmount(cf.netOperatingCashFlow) | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Investing / Financing</span>
            <span class="mc-amount kpi-val">
              {{ scaleAmount(cf.investingCashFlow) | mcIndianCurrency }} /
              {{ scaleAmount(cf.financingCashFlow) | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Closing Cash &amp; Bank</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="cf-closing-cash">
              {{ scaleAmount(cf.closingCashAndBank) | mcIndianCurrency }}
            </span>
          </article>
        </section>

        <div class="two-pane">
          <section class="mc-card pane-card">
            <header class="pane-head">
              <h2>Activity Classification (Operating / Investing / Financing)</h2>
            </header>
            <table class="mc-table" data-testid="cf-activities-table">
              <thead>
                <tr>
                  <th>Activity</th>
                  <th>Particulars</th>
                  <th class="num-col">Inflow</th>
                  <th class="num-col">Outflow</th>
                  <th class="num-col">Net Flow</th>
                </tr>
              </thead>
              <tbody>
                @for (act of visibleCashActivities(); track 'CF-ACT:' + act.category + ':' + act.particulars) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === 'CF-ACT:' + act.category + ':' + act.particulars"
                    [class.cfr-row-checked]="selectedRowKeys().has('CF-ACT:' + act.category + ':' + act.particulars)"
                    (click)="selectedKey.set('CF-ACT:' + act.category + ':' + act.particulars)"
                    (dblclick)="drillCashActivity(act)"
                  >
                    <td><span class="mc-badge mc-badge-slate">{{ act.category }}</span></td>
                    <td>{{ act.particulars }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(act.inflow) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(act.outflow) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col"><strong>{{ scaleAmount(act.netFlow) | mcIndianCurrency }}</strong></td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="5" class="empty-cell">
                      Net Movement: {{ scaleAmount(cf.netCashMovement) | mcIndianCurrency }}
                    </td>
                  </tr>
                }
              </tbody>
              <tfoot>
                <tr class="grand-row">
                  <td colspan="2"><strong>Visible Activity Total</strong></td>
                  <td class="mc-amount num-col">
                    <strong>{{ scaleAmount(cashActivityTotals().inflow) | mcIndianCurrency }}</strong>
                  </td>
                  <td class="mc-amount num-col">
                    <strong>{{ scaleAmount(cashActivityTotals().outflow) | mcIndianCurrency }}</strong>
                  </td>
                  <td class="mc-amount num-col" data-testid="cf-visible-net-total">
                    <strong>{{ scaleAmount(cashActivityTotals().net) | mcIndianCurrency }}</strong>
                  </td>
                </tr>
              </tfoot>
            </table>
          </section>

          <section class="mc-card pane-card">
            <header class="pane-head">
              <h2>Monthly Cash Inflow / Outflow Summary</h2>
            </header>
            <table class="mc-table" data-testid="cf-monthly-table">
              <thead>
                <tr>
                  <th>Month</th>
                  <th class="num-col">Inflow</th>
                  <th class="num-col">Outflow</th>
                  <th class="num-col">Net Flow</th>
                  <th class="num-col">Closing</th>
                </tr>
              </thead>
              <tbody>
                @for (m of visibleCashMonths(); track 'CF-MON:' + m.monthLabel + ':' + m.fromDate) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === 'CF-MON:' + m.monthLabel + ':' + m.fromDate"
                    [class.cfr-row-checked]="selectedRowKeys().has('CF-MON:' + m.monthLabel + ':' + m.fromDate)"
                    (click)="selectedKey.set('CF-MON:' + m.monthLabel + ':' + m.fromDate)"
                    (dblclick)="drillCashMonth(m)"
                  >
                    <td><strong>{{ m.monthLabel }}</strong></td>
                    <td class="mc-amount num-col">{{ scaleAmount(m.inflow) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(m.outflow) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(m.netFlow) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(m.closingBalance) | mcIndianCurrency }}</td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="5" class="empty-cell">No monthly cash movements in period.</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        </div>
      } @else if (activeTab() === 'FUNDS_FLOW' && fundsFlow(); as ff) {
        <section class="kpi-grid" data-testid="funds-flow-kpis">
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Opening Working Capital</span>
            <span class="mc-amount kpi-val" data-testid="ff-opening-wc">
              {{ scaleAmount(ff.openingWorkingCapital) | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Closing Working Capital</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="ff-closing-wc">
              {{ scaleAmount(ff.closingWorkingCapital) | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Working Capital Change</span>
            <span class="mc-amount kpi-val" data-testid="ff-wc-change">
              {{ scaleAmount(ff.workingCapitalChange) | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-lbl">Funds from Operations</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="ff-funds-from-ops">
              {{ scaleAmount(ff.fundsFromOperations) | mcIndianCurrency }}
            </span>
            @if (ff.isBalanced) {
              <span class="mc-badge mc-badge-jade" data-testid="ff-balanced-badge">
                Sources = Applications
              </span>
            }
          </article>
        </section>

        <!-- Sources vs. Applications of Funds -->
        <div class="two-pane" data-testid="funds-flow-two-pane">
          <section class="mc-card pane-card">
            <header class="pane-head">
              <h2>Sources of Funds</h2>
            </header>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>Particulars</th>
                  <th class="num-col">Amount</th>
                </tr>
              </thead>
              <tbody>
                @for (src of visibleFundsSources(); track 'FF-SRC:' + src.id) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === 'FF-SRC:' + src.id"
                    [class.cfr-row-checked]="selectedRowKeys().has('FF-SRC:' + src.id)"
                    (click)="selectedKey.set('FF-SRC:' + src.id)"
                    (dblclick)="drillFundsLine(src)"
                  >
                    <td>{{ src.particulars }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(src.amount) | mcIndianCurrency }}</td>
                  </tr>
                } @empty {
                  <tr><td colspan="2" class="empty-cell">No sources of funds in period.</td></tr>
                }
              </tbody>
              <tfoot>
                <tr class="grand-row">
                  <td><strong>Total Sources</strong></td>
                  <td class="mc-amount num-col" data-testid="ff-total-sources">
                    <strong>{{ scaleAmount(fundsFlowTotals().sources) | mcIndianCurrency }}</strong>
                  </td>
                </tr>
              </tfoot>
            </table>
          </section>

          <section class="mc-card pane-card">
            <header class="pane-head">
              <h2>Application of Funds</h2>
            </header>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>Particulars</th>
                  <th class="num-col">Amount</th>
                </tr>
              </thead>
              <tbody>
                @for (app of visibleFundsApplications(); track 'FF-APP:' + app.id) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === 'FF-APP:' + app.id"
                    [class.cfr-row-checked]="selectedRowKeys().has('FF-APP:' + app.id)"
                    (click)="selectedKey.set('FF-APP:' + app.id)"
                    (dblclick)="drillFundsLine(app)"
                  >
                    <td>{{ app.particulars }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(app.amount) | mcIndianCurrency }}</td>
                  </tr>
                } @empty {
                  <tr><td colspan="2" class="empty-cell">No application of funds in period.</td></tr>
                }
              </tbody>
              <tfoot>
                <tr class="grand-row">
                  <td><strong>Total Applications</strong></td>
                  <td class="mc-amount num-col" data-testid="ff-total-applications">
                    <strong>{{ scaleAmount(fundsFlowTotals().applications) | mcIndianCurrency }}</strong>
                  </td>
                </tr>
              </tfoot>
            </table>
          </section>
        </div>

        <!-- Working Capital Break-up & Monthly Summary -->
        <div class="two-pane">
          <section class="mc-card pane-card" data-testid="ff-wc-table">
            <header class="pane-head">
              <h2>Working Capital Break-up (Current Assets &#x2212; Current Liabilities)</h2>
            </header>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>Particulars</th>
                  <th class="num-col">Opening</th>
                  <th class="num-col">Closing</th>
                  <th class="num-col">WC Impact</th>
                </tr>
              </thead>
              <tbody>
                @for (wc of visibleWorkingCapitalLines(); track 'FF-WC:' + wc.particulars) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === 'FF-WC:' + wc.particulars"
                    [class.cfr-row-checked]="selectedRowKeys().has('FF-WC:' + wc.particulars)"
                    (click)="selectedKey.set('FF-WC:' + wc.particulars)"
                    (dblclick)="drillWorkingCapitalLine(wc)"
                  >
                    <td><strong>{{ wc.particulars }}</strong></td>
                    <td class="mc-amount num-col">{{ scaleAmount(wc.openingAmount) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(wc.closingAmount) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col"><strong>{{ scaleAmount(wc.workingCapitalImpact) | mcIndianCurrency }}</strong></td>
                  </tr>
                } @empty {
                  <tr><td colspan="4" class="empty-cell">No working capital lines.</td></tr>
                }
              </tbody>
            </table>
          </section>

          <section class="mc-card pane-card" data-testid="ff-monthly-table">
            <header class="pane-head">
              <h2>Monthly Working Capital &amp; Funds Flow Summary</h2>
            </header>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>Month</th>
                  <th class="num-col">Opening WC</th>
                  <th class="num-col">Closing WC</th>
                  <th class="num-col">WC Change</th>
                  <th class="num-col">Net Flow</th>
                </tr>
              </thead>
              <tbody>
                @for (m of visibleFundsMonths(); track 'FF-MON:' + m.monthLabel + ':' + m.fromDate) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === 'FF-MON:' + m.monthLabel + ':' + m.fromDate"
                    (click)="selectedKey.set('FF-MON:' + m.monthLabel + ':' + m.fromDate)"
                    (dblclick)="drillFundsMonth(m)"
                  >
                    <td><strong>{{ m.monthLabel }}</strong></td>
                    <td class="mc-amount num-col">{{ scaleAmount(m.openingWorkingCapital) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(m.closingWorkingCapital) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ scaleAmount(m.workingCapitalChange) | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col"><strong>{{ scaleAmount(m.netFlow) | mcIndianCurrency }}</strong></td>
                  </tr>
                } @empty {
                  <tr><td colspan="5" class="empty-cell">No monthly funds flow records.</td></tr>
                }
              </tbody>
            </table>
          </section>
        </div>
      } @else if (activeTab() === 'RATIOS' && ratios(); as ra) {
        <!-- Authentic Tally Two-Pane Ratio Analysis with ALL 6 Wave 5 Metrics & Keyboard Drill-Down -->
        <div class="two-pane" data-testid="ratios-two-pane">
          <section class="mc-card pane-card">
            <header class="pane-head">
              <h2>Principal Groups</h2>
            </header>
            <table class="mc-table">
              <tbody>
                @for (row of visibleRatioLeftRows(); track row.key) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === row.key"
                    [class.cfr-row-checked]="selectedRowKeys().has(row.key)"
                    [attr.data-testid]="'ratio-row-' + row.code"
                    (click)="selectedKey.set(row.key)"
                    (dblclick)="drillNavRow(row)"
                  >
                    <td>
                      <strong>{{ row.label }}</strong>
                      @if (row.subtitle) {
                        <div class="ratio-sub">{{ row.subtitle }}</div>
                      }
                    </td>
                    <td class="mc-amount num-col" [attr.data-testid]="row.testId ?? null">
                      @if (row.isCurrency) {
                        <strong>{{ scaleAmount(row.amount) | mcIndianCurrency }}</strong>
                      } @else {
                        <strong>{{ row.amount }}{{ row.unitSuffix }}</strong>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </section>

          <section class="mc-card pane-card">
            <header class="pane-head">
              <h2>Principal Ratios</h2>
            </header>
            <table class="mc-table">
              <tbody>
                @for (row of visibleRatioRightRows(); track row.key) {
                  <tr
                    class="cfr-row"
                    [class.cfr-row-active]="selectedKey() === row.key"
                    [class.cfr-row-checked]="selectedRowKeys().has(row.key)"
                    [attr.data-testid]="'ratio-row-' + row.code"
                    (click)="selectedKey.set(row.key)"
                    (dblclick)="drillNavRow(row)"
                  >
                    <td>
                      <strong>{{ row.label }}</strong>
                      @if (row.subtitle) {
                        <div class="ratio-sub">{{ row.subtitle }}</div>
                      }
                    </td>
                    <td class="mc-amount num-col" [attr.data-testid]="row.testId ?? null">
                      <strong>{{ row.amount }}{{ row.unitSuffix }}</strong>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        </div>
      }

      <footer class="mc-card cfr-footer">
        <a routerLink="/app/reports/balance-sheet" class="mc-btn">Balance Sheet</a>
        <a routerLink="/app/reports/pnl" class="mc-btn">Profit &amp; Loss A/c</a>
        <a routerLink="/app/reports/bills-receivable" class="mc-btn">Bills Receivable</a>
        <a routerLink="/app/reports/funds-flow" class="mc-btn">Funds Flow</a>
      </footer>

      @if (periodModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Analytics Period"
          (keydown.escape)="periodModalOpen.set(false)"
        >
          <form class="mc-modal-dialog period-dialog" (ngSubmit)="applyPeriod()">
            <div class="mc-modal-header">
              <span>Report Period (F2)</span>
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
              <button type="button" class="mc-btn mc-btn-secondary" (click)="periodModalOpen.set(false)">
                Close
              </button>
              <button type="submit" class="mc-btn mc-btn-primary">Apply</button>
            </div>
          </form>
        </div>
      }

      <mc-basis-of-values-modal
        [open]="basisModalOpen()"
        [reportTitle]="activeTabTitle()"
        [settings]="currentBasisSettings()"
        (applied)="applyBasisSettings($event)"
        (closed)="basisModalOpen.set(false)"
      />

      <mc-report-output-modal
        [open]="outputModalOpen()"
        [reportTitle]="activeTabTitle()"
        [boundsLabel]="fromDate() + ' to ' + toDate()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .cfr-page {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .cfr-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .cfr-header h1 {
      margin: 0.15rem 0 0.1rem;
      font-size: 1.12rem;
      font-weight: 700;
    }

    .cfr-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }

    .cfr-pill-row {
      display: flex;
      gap: 0.4rem;
      flex-wrap: wrap;
      align-items: center;
    }

    .cfr-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }

    .cfr-chip {
      background: rgba(76, 225, 189, 0.16);
      border: 1px solid #4ce1bd;
      color: #4ce1bd;
      border-radius: 4px;
      padding: 0.08rem 0.45rem;
      font-size: 0.7rem;
      font-weight: 600;
    }

    .cfr-actions {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .cfr-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .cfr-selection-bar {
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
      color: #475569;
      font-weight: 500;
    }

    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
      gap: 0.65rem;
    }

    .kpi-tile {
      padding: 0.75rem 0.95rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .kpi-lbl {
      font-size: 0.7rem;
      font-weight: 700;
      color: #64748b;
      text-transform: uppercase;
    }

    .kpi-val {
      font-size: 1.02rem;
      font-weight: 700;
      color: #0f172a;
    }

    .kpi-teal {
      color: #006d68;
    }

    .two-pane {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.75rem;
    }

    @media (max-width: 900px) {
      .two-pane {
        grid-template-columns: 1fr;
      }
    }

    .pane-card {
      overflow: hidden;
    }

    .pane-head {
      padding: 0.6rem 0.95rem;
      background: #f6faf9;
      border-bottom: 1px solid #cbd5e1;
    }

    .pane-head h2 {
      margin: 0;
      font-size: 0.9rem;
      font-weight: 700;
      color: #142f42;
    }

    .num-col {
      text-align: right;
    }

    .cfr-row {
      cursor: pointer;
    }

    .cfr-row-active td {
      background: #e6f7f5;
      font-weight: 600;
    }

    .cfr-row-checked td {
      background: #fef9c3;
    }

    .ratio-sub {
      font-size: 0.72rem;
      color: #64748b;
      font-weight: 400;
    }

    .grand-row td {
      background: #f6faf9;
      border-top: 2px solid #142f42;
    }

    .empty-cell {
      padding: 1.2rem;
      text-align: center;
      color: #64748b;
      font-weight: 500;
    }

    .cfr-footer {
      padding: 0.6rem 1rem;
      display: flex;
      gap: 0.45rem;
      flex-wrap: wrap;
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
export class CashFlowAndRatiosComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly overlayFrameId = input<string | null>(null);
  readonly initialTab = input<CashFlowRatioTab | null>(null);
  readonly initialFromDate = input<string | null>(null);
  readonly initialToDate = input<string | null>(null);

  private readonly companyContext = inject(CompanyContextStore);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly destroyRef = inject(DestroyRef);

  readonly activeTab = signal<CashFlowRatioTab>('RATIOS');
  readonly fromDate = signal<string>(this.companyContext.periodFrom());
  readonly toDate = signal<string>(this.companyContext.periodTo());
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);
  readonly roundingScale = signal<ReportRoundingScale>('UNITS');
  readonly detailedMode = signal<boolean>(false);

  readonly loading = signal<boolean>(false);
  readonly cashFlow = signal<CashFlowReportDto | null>(null);
  readonly fundsFlow = signal<FundsFlowReportDto | null>(null);
  readonly ratios = signal<RatioAnalysisReportDto | null>(null);

  readonly selectedKey = signal<string>('');
  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly hiddenBatches = signal<readonly (readonly string[])[]>([]);
  readonly statusMessage = signal<string | null>(null);

  readonly periodModalOpen = signal<boolean>(false);
  readonly basisModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);

  draftFrom = '';
  draftTo = '';
  private periodModalHandle: ActiveModalContextHandle | null = null;

  readonly hiddenKeySet = computed<ReadonlySet<string>>(() => {
    const out = new Set<string>();
    for (const batch of this.hiddenBatches()) {
      for (const k of batch) out.add(k);
    }
    return out;
  });

  readonly currentBasisSettings = computed<ReportBasisSettings>(() => ({
    includeOptional: this.includeOptional(),
    includePostDated: this.includePostDated(),
    roundingScale: this.roundingScale(),
  }));

  readonly activeTabTitle = computed<string>(() => {
    switch (this.activeTab()) {
      case 'CASH_FLOW':
        return 'Cash Flow Statement';
      case 'FUNDS_FLOW':
        return 'Funds Flow Statement';
      default:
        return 'Ratio Analysis';
    }
  });

  // Cash Flow visible slices & ExactDecimal totals
  readonly visibleCashActivities = computed<readonly CashFlowActivityRowDto[]>(() => {
    const hidden = this.hiddenKeySet();
    return (this.cashFlow()?.activities ?? []).filter(
      (a) => !hidden.has(`CF-ACT:${a.category}:${a.particulars}`),
    );
  });

  readonly visibleCashMonths = computed<readonly CashFlowMonthRowDto[]>(() => {
    const hidden = this.hiddenKeySet();
    return (this.cashFlow()?.monthlySummary ?? []).filter(
      (m) => !hidden.has(`CF-MON:${m.monthLabel}:${m.fromDate}`),
    );
  });

  readonly cashActivityTotals = computed(() => {
    const scale = this.companyContext.currencyScale();
    const list = this.visibleCashActivities();
    return {
      inflow: exactSumStrings(list.map((a) => a.inflow), scale),
      outflow: exactSumStrings(list.map((a) => a.outflow), scale),
      net: exactSumStrings(list.map((a) => a.netFlow), scale),
    };
  });

  // Funds Flow visible slices & ExactDecimal totals
  readonly visibleFundsSources = computed<readonly FundsFlowLineDto[]>(() => {
    const hidden = this.hiddenKeySet();
    return (this.fundsFlow()?.sourcesOfFunds ?? []).filter((s) => !hidden.has(`FF-SRC:${s.id}`));
  });

  readonly visibleFundsApplications = computed<readonly FundsFlowLineDto[]>(() => {
    const hidden = this.hiddenKeySet();
    return (this.fundsFlow()?.applicationOfFunds ?? []).filter(
      (a) => !hidden.has(`FF-APP:${a.id}`),
    );
  });

  readonly visibleWorkingCapitalLines = computed<readonly FundsFlowWorkingCapitalRowDto[]>(() => {
    const hidden = this.hiddenKeySet();
    return (this.fundsFlow()?.workingCapitalLines ?? []).filter(
      (w) => !hidden.has(`FF-WC:${w.particulars}`),
    );
  });

  readonly visibleFundsMonths = computed<readonly FundsFlowMonthRowDto[]>(() => {
    const hidden = this.hiddenKeySet();
    return (this.fundsFlow()?.monthlySummary ?? []).filter(
      (m) => !hidden.has(`FF-MON:${m.monthLabel}:${m.fromDate}`),
    );
  });

  readonly fundsFlowTotals = computed(() => {
    const ff = this.fundsFlow();
    const scale = this.companyContext.currencyScale();
    if (!ff) return { sources: '0.00', applications: '0.00' };
    if (this.hiddenKeySet().size === 0) {
      return { sources: ff.totalSources, applications: ff.totalApplications };
    }
    return {
      sources: exactSumStrings(this.visibleFundsSources().map((s) => s.amount), scale),
      applications: exactSumStrings(this.visibleFundsApplications().map((a) => a.amount), scale),
    };
  });

  // Ratios rows (including ALL 6 new Wave 5 TallyPrime 7.2 metrics + constituent groupId/route metadata!)
  readonly visibleRatioLeftRows = computed<
    readonly (CfrNavRow & {
      readonly code: string;
      readonly subtitle?: string;
      readonly isCurrency: boolean;
      readonly unitSuffix: string;
      readonly testId?: string;
    })[]
  >(() => {
    const ra = this.ratios();
    if (!ra) return [];
    const hidden = this.hiddenKeySet();
    const itemByCode = new Map((ra.items ?? []).map((it) => [it.code.toUpperCase(), it]));
    const gid = (code: string): string | null => itemByCode.get(code)?.groupId ?? null;
    const rt = (code: string, fallback: string): string => {
      const raw = itemByCode.get(code)?.route;
      if (!raw) return fallback;
      const parsed = parseReportDrillRoute(raw, fallback);
      const qs = new URLSearchParams(parsed.queryParams).toString();
      return qs ? `${parsed.path}?${qs}` : parsed.path;
    };

    const rows = [
      {
        key: 'RA-L:WORKING_CAPITAL',
        code: 'working-capital',
        label: 'Working Capital',
        subtitle: 'Current Assets − Current Liabilities',
        amount: ra.workingCapital,
        isCurrency: true,
        unitSuffix: '',
        testId: 'ratio-working-capital',
        groupId: gid('WORKING_CAPITAL'),
        route: rt('WORKING_CAPITAL', '/app/reports/balance-sheet'),
      },
      {
        key: 'RA-L:CASH_IN_HAND',
        code: 'cash-in-hand',
        label: 'Cash-in-Hand',
        amount: ra.cashInHand,
        isCurrency: true,
        unitSuffix: '',
        groupId: gid('CASH_IN_HAND'),
        route: rt('CASH_IN_HAND', '/app/reports/trial-balance'),
      },
      {
        key: 'RA-L:BANK_ACCOUNTS',
        code: 'bank-accounts',
        label: 'Bank Accounts',
        amount: ra.bankAccounts,
        isCurrency: true,
        unitSuffix: '',
        groupId: gid('BANK_ACCOUNTS'),
        route: rt('BANK_ACCOUNTS', '/app/reports/trial-balance'),
      },
      {
        key: 'RA-L:BANK_OD_AC',
        code: 'bank-od',
        label: 'Bank OD A/c',
        amount: ra.bankOdAc ?? '0.00',
        isCurrency: true,
        unitSuffix: '',
        testId: 'ratio-bank-od',
        groupId: gid('BANK_OD_AC'),
        route: rt('BANK_OD_AC', '/app/reports/trial-balance'),
      },
      {
        key: 'RA-L:SUNDRY_DEBTORS',
        code: 'sundry-debtors',
        label: 'Sundry Debtors (Bills Receivable)',
        subtitle: `Due till today: ${this.formatIndianWire(this.scaleAmount(ra.debtorsDueTillToday ?? '0.00'))}`,
        amount: ra.sundryDebtors,
        isCurrency: true,
        unitSuffix: '',
        testId: 'ratio-debtors-due',
        groupId: gid('SUNDRY_DEBTORS'),
        route: rt('SUNDRY_DEBTORS', '/app/reports/bills-receivable'),
      },
      {
        key: 'RA-L:SUNDRY_CREDITORS',
        code: 'sundry-creditors',
        label: 'Sundry Creditors (Bills Payable)',
        subtitle: `Due till today: ${this.formatIndianWire(this.scaleAmount(ra.creditorsDueTillToday ?? '0.00'))}`,
        amount: ra.sundryCreditors,
        isCurrency: true,
        unitSuffix: '',
        testId: 'ratio-creditors-due',
        groupId: gid('SUNDRY_CREDITORS'),
        route: rt('SUNDRY_CREDITORS', '/app/reports/bills-payable'),
      },
      {
        key: 'RA-L:SALES_ACCOUNTS',
        code: 'sales-accounts',
        label: 'Sales Accounts',
        amount: ra.salesAccounts,
        isCurrency: true,
        unitSuffix: '',
        groupId: gid('SALES_ACCOUNTS'),
        route: rt('SALES_ACCOUNTS', '/app/reports/account-books'),
        params: { bookType: 'SALES_REGISTER' },
      },
      {
        key: 'RA-L:PURCHASE_ACCOUNTS',
        code: 'purchase-accounts',
        label: 'Purchase Accounts',
        amount: ra.purchaseAccounts,
        isCurrency: true,
        unitSuffix: '',
        groupId: gid('PURCHASE_ACCOUNTS'),
        route: rt('PURCHASE_ACCOUNTS', '/app/reports/account-books'),
        params: { bookType: 'PURCHASE_REGISTER' },
      },
      {
        key: 'RA-L:STOCK_IN_HAND',
        code: 'stock-in-hand',
        label: 'Stock-in-Hand',
        amount: ra.stockInHand,
        isCurrency: true,
        unitSuffix: '',
        groupId: gid('STOCK_IN_HAND'),
        route: rt('STOCK_IN_HAND', '/app/reports/stock-summary'),
      },
      {
        key: 'RA-L:NET_PROFIT',
        code: 'net-profit',
        label: 'Nett Profit',
        amount: ra.netProfit,
        isCurrency: true,
        unitSuffix: '',
        groupId: gid('NET_PROFIT'),
        route: rt('NET_PROFIT', '/app/reports/pnl'),
      },
      {
        key: 'RA-L:WORKING_CAPITAL_TURNOVER',
        code: 'wc-turnover',
        label: 'Wkg. Capital Turnover',
        amount: ra.workingCapitalTurnover ?? '0.00',
        isCurrency: false,
        unitSuffix: '',
        testId: 'ratio-wc-turnover',
        groupId: gid('WORKING_CAPITAL_TURNOVER'),
        route: rt('WORKING_CAPITAL_TURNOVER', '/app/reports/funds-flow'),
      },
      {
        key: 'RA-L:INVENTORY_TURNOVER',
        code: 'inventory-turnover',
        label: 'Inventory Turnover',
        amount: ra.inventoryTurnover,
        isCurrency: false,
        unitSuffix: ' times',
        groupId: gid('INVENTORY_TURNOVER'),
        route: rt('INVENTORY_TURNOVER', '/app/reports/stock-summary'),
      },
    ];
    return rows.filter((r) => !hidden.has(r.key));
  });

  readonly visibleRatioRightRows = computed<
    readonly (CfrNavRow & {
      readonly code: string;
      readonly subtitle?: string;
      readonly unitSuffix: string;
      readonly testId?: string;
    })[]
  >(() => {
    const ra = this.ratios();
    if (!ra) return [];
    const hidden = this.hiddenKeySet();
    const rows = [
      {
        key: 'RA-R:CURRENT_RATIO',
        code: 'current-ratio',
        label: 'Current Ratio',
        subtitle: 'Current Assets : Current Liabilities',
        amount: ra.currentRatio,
        unitSuffix: ' : 1',
        testId: 'ratio-current',
        route: '/app/reports/balance-sheet',
      },
      {
        key: 'RA-R:QUICK_RATIO',
        code: 'quick-ratio',
        label: 'Quick Ratio',
        subtitle: '(Current Assets − Stock) : Current Liabilities',
        amount: ra.quickRatio,
        unitSuffix: ' : 1',
        testId: 'ratio-quick',
        route: '/app/reports/balance-sheet',
      },
      {
        key: 'RA-R:DEBT_EQUITY',
        code: 'debt-equity',
        label: 'Debt / Equity Ratio',
        amount: ra.debtEquityRatio,
        unitSuffix: ' : 1',
        route: '/app/reports/balance-sheet',
      },
      {
        key: 'RA-R:GROSS_PROFIT_PCT',
        code: 'gp-pct',
        label: 'Gross Profit %',
        amount: ra.grossProfitPct,
        unitSuffix: ' %',
        testId: 'ratio-gp-pct',
        route: '/app/reports/pnl',
      },
      {
        key: 'RA-R:NET_PROFIT_PCT',
        code: 'np-pct',
        label: 'Nett Profit %',
        amount: ra.netProfitPct,
        unitSuffix: ' %',
        testId: 'ratio-np-pct',
        route: '/app/reports/pnl',
      },
      {
        key: 'RA-R:OPERATING_COST_PCT',
        code: 'operating-cost-pct',
        label: 'Operating Cost %',
        amount: ra.operatingCostPct ?? '0.00',
        unitSuffix: ' %',
        testId: 'ratio-operating-cost-pct',
        route: '/app/reports/pnl',
      },
      {
        key: 'RA-R:RECV_TURNOVER_DAYS',
        code: 'recv-turnover-days',
        label: 'Recv. Turnover in Days',
        subtitle: 'Payment Performance of Debtors',
        amount: ra.receivableTurnoverDays,
        unitSuffix: ' days',
        route: '/app/reports/bills-receivable',
      },
      {
        key: 'RA-R:ROI_PCT',
        code: 'roi-pct',
        label: 'Return on Investment %',
        amount: ra.returnOnInvestmentPct ?? '0.00',
        unitSuffix: ' %',
        testId: 'ratio-roi-pct',
        route: '/app/reports/balance-sheet',
      },
      {
        key: 'RA-R:ROWC_PCT',
        code: 'rowc-pct',
        label: 'Return on Wkg. Capital %',
        amount: ra.returnOnWorkingCapitalPct,
        unitSuffix: ' %',
        route: '/app/reports/funds-flow',
      },
    ];
    return rows.filter((r) => !hidden.has(r.key));
  });

  readonly navigableRows = computed<readonly CfrNavRow[]>(() => {
    const tab = this.activeTab();
    if (tab === 'CASH_FLOW') {
      const rows: CfrNavRow[] = [
        ...this.visibleCashActivities().map(
          (a): CfrNavRow => ({
            key: `CF-ACT:${a.category}:${a.particulars}`,
            label: a.particulars,
            amount: a.netFlow,
            groupId: a.groupId ?? null,
            route: a.groupId ? '/app/reports/trial-balance' : '/app/reports/account-books',
            params: a.groupId
              ? {
                  groupId: a.groupId,
                  groupName: a.particulars,
                  fromDate: this.fromDate(),
                  toDate: this.toDate(),
                }
              : {
                  bookType: 'CASH_BANK_SUMMARY',
                  fromDate: this.fromDate(),
                  toDate: this.toDate(),
                },
          }),
        ),
        ...this.visibleCashMonths().map(
          (m): CfrNavRow => ({
            key: `CF-MON:${m.monthLabel}:${m.fromDate}`,
            label: m.monthLabel,
            amount: m.netFlow,
            route: '/app/reports/account-books',
            params: {
              bookType: 'CASH_BANK_SUMMARY',
              fromDate: m.fromDate || this.fromDate(),
              toDate: m.toDate || this.toDate(),
            },
          }),
        ),
      ];
      return rows;
    }
    if (tab === 'FUNDS_FLOW') {
      const rows: CfrNavRow[] = [
        ...this.visibleFundsSources().map(
          (s): CfrNavRow => ({
            key: `FF-SRC:${s.id}`,
            label: s.particulars,
            amount: s.amount,
            groupId: s.groupId ?? null,
            route: s.groupId ? '/app/reports/trial-balance' : '/app/reports/balance-sheet',
            params: s.groupId
              ? {
                  groupId: s.groupId,
                  groupName: s.particulars,
                  fromDate: this.fromDate(),
                  toDate: this.toDate(),
                }
              : {},
          }),
        ),
        ...this.visibleFundsApplications().map(
          (a): CfrNavRow => ({
            key: `FF-APP:${a.id}`,
            label: a.particulars,
            amount: a.amount,
            groupId: a.groupId ?? null,
            route: a.groupId ? '/app/reports/trial-balance' : '/app/reports/balance-sheet',
            params: a.groupId
              ? {
                  groupId: a.groupId,
                  groupName: a.particulars,
                  fromDate: this.fromDate(),
                  toDate: this.toDate(),
                }
              : {},
          }),
        ),
        ...this.visibleWorkingCapitalLines().map(
          (w): CfrNavRow => ({
            key: `FF-WC:${w.particulars}`,
            label: w.particulars,
            amount: w.workingCapitalImpact,
            groupId: w.groupId ?? null,
            route: '/app/reports/trial-balance',
            params: w.groupId
              ? {
                  groupId: w.groupId,
                  groupName: w.particulars,
                  fromDate: this.fromDate(),
                  toDate: this.toDate(),
                }
              : { groupName: w.particulars, fromDate: this.fromDate(), toDate: this.toDate() },
          }),
        ),
        ...this.visibleFundsMonths().map(
          (m): CfrNavRow => ({
            key: `FF-MON:${m.monthLabel}:${m.fromDate}`,
            label: m.monthLabel,
            amount: m.netFlow,
            route: '/app/reports/balance-sheet',
            params: { asOfDate: m.toDate || this.toDate() },
          }),
        ),
      ];
      return rows;
    }
    return [...this.visibleRatioLeftRows(), ...this.visibleRatioRightRows()];
  });

  readonly selectedSumAmount = computed<string>(() => {
    const sel = this.selectedRowKeys();
    const scale = this.companyContext.currencyScale();
    const rows = this.navigableRows().filter((r) => sel.has(r.key));
    return exactSumStrings(rows.map((r) => r.amount), scale);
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

  private isActiveTopView(): boolean {
    return this.embeddedOverlay() || !this.navStack.hasOverlays();
  }

  private anyModalOpen(): boolean {
    return this.periodModalOpen() || this.basisModalOpen() || this.outputModalOpen();
  }

  ngOnInit(): void {
    const tabFromInput = this.initialTab();
    const tabFromRoute = this.route?.snapshot.data['viewMode'] as CashFlowRatioTab | undefined;
    const qp = this.route?.snapshot.queryParamMap;
    if (tabFromInput) {
      this.activeTab.set(tabFromInput);
    } else if (
      tabFromRoute === 'CASH_FLOW' ||
      tabFromRoute === 'FUNDS_FLOW' ||
      tabFromRoute === 'RATIOS'
    ) {
      this.activeTab.set(tabFromRoute);
    }
    if (this.initialFromDate() ?? qp?.get('fromDate')) {
      this.fromDate.set((this.initialFromDate() ?? qp?.get('fromDate'))!);
    }
    if (this.initialToDate() ?? qp?.get('toDate')) {
      this.toDate.set((this.initialToDate() ?? qp?.get('toDate'))!);
    }

    const enabled = (): boolean => this.isActiveTopView() && !this.anyModalOpen();
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        'REPORT',
        () => this.detailedMode.update((v) => !v),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.basisOfValues',
        'REPORT',
        () => this.basisModalOpen.set(true),
        enabled,
      ),
      this.shortcutRegistry.bindHandler('context.changeDate', 'REPORT', () => this.openPeriodModal(), enabled),
      this.shortcutRegistry.bindHandler('context.changePeriod', 'REPORT', () => this.openPeriodModal(), enabled),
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
        () => this.hideSelectedOrFocused(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreLine',
        'REPORT',
        () => this.restoreLastHiddenBatch(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreAllLines',
        'REPORT',
        () => this.hiddenBatches.set([]),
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
          if (this.periodModalOpen()) {
            this.periodModalOpen.set(false);
            return true;
          }
          return false;
        },
        () => this.isActiveTopView() && this.anyModalOpen(),
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      this.periodModalHandle?.close();
    });

    void this.reload();
  }

  switchTab(next: CashFlowRatioTab): void {
    this.activeTab.set(next);
    this.hiddenBatches.set([]);
    this.selectedRowKeys.set(new Set());
    this.selectedKey.set('');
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

  applyBasisSettings(next: ReportBasisSettings): void {
    this.basisModalOpen.set(false);
    this.includeOptional.set(next.includeOptional);
    this.includePostDated.set(next.includePostDated);
    this.roundingScale.set(next.roundingScale);
    void this.reload();
  }

  scaleAmount(wire: string): string {
    const serverScale =
      this.activeTab() === 'CASH_FLOW'
        ? this.cashFlow()?.roundingScale
        : this.activeTab() === 'FUNDS_FLOW'
          ? this.fundsFlow()?.roundingScale
          : this.ratios()?.roundingScale;
    return scaleDisplayWire(
      wire,
      this.roundingScale(),
      serverScale,
      this.companyContext.currencyScale(),
    );
  }

  toggleSelectFocusedRow(): void {
    const rows = this.navigableRows();
    if (rows.length === 0) return;
    const idx = Math.max(0, rows.findIndex((r) => r.key === this.selectedKey()));
    const key = rows[idx].key;
    const next = new Set(this.selectedRowKeys());
    if (next.has(key)) next.delete(key);
    else next.add(key);
    this.selectedRowKeys.set(next);
    if (idx < rows.length - 1) this.selectedKey.set(rows[idx + 1].key);
  }

  toggleSelectAllRows(): void {
    const rows = this.navigableRows();
    if (this.selectedRowKeys().size === rows.length && rows.length > 0) {
      this.selectedRowKeys.set(new Set());
    } else {
      this.selectedRowKeys.set(new Set(rows.map((r) => r.key)));
    }
  }

  hideSelectedOrFocused(): void {
    const rows = this.navigableRows();
    if (rows.length === 0) return;
    const selected = Array.from(this.selectedRowKeys());
    const batch = selected.length > 0 ? selected : [this.selectedKey() || rows[0].key];
    this.hiddenBatches.set([...this.hiddenBatches(), batch]);
    this.selectedRowKeys.set(new Set());
    const next = this.navigableRows()[0];
    this.selectedKey.set(next ? next.key : '');
  }

  restoreLastHiddenBatch(): void {
    const stack = this.hiddenBatches();
    if (stack.length === 0) return;
    this.hiddenBatches.set(stack.slice(0, -1));
  }

  drillCashActivity(act: CashFlowActivityRowDto): void {
    this.navStack.push({
      title: `Cash Flow: ${act.particulars}`,
      route: act.groupId ? '/app/reports/trial-balance' : '/app/reports/account-books',
      params: act.groupId
        ? { groupId: act.groupId, groupName: act.particulars, fromDate: this.fromDate(), toDate: this.toDate() }
        : { bookType: 'CASH_BANK_SUMMARY', fromDate: this.fromDate(), toDate: this.toDate() },
    });
  }

  drillCashMonth(m: CashFlowMonthRowDto): void {
    this.navStack.push({
      title: `Cash/Bank Book: ${m.monthLabel}`,
      route: '/app/reports/account-books',
      params: {
        bookType: 'CASH_BANK_SUMMARY',
        fromDate: m.fromDate || this.fromDate(),
        toDate: m.toDate || this.toDate(),
      },
    });
  }

  drillFundsLine(line: FundsFlowLineDto): void {
    this.navStack.push({
      title: `Funds Flow: ${line.particulars}`,
      route: line.groupId ? '/app/reports/trial-balance' : '/app/reports/balance-sheet',
      params: line.groupId
        ? { groupId: line.groupId, groupName: line.particulars, fromDate: this.fromDate(), toDate: this.toDate() }
        : { asOfDate: this.toDate() },
    });
  }

  drillWorkingCapitalLine(wc: FundsFlowWorkingCapitalRowDto): void {
    this.navStack.push({
      title: `Working Capital: ${wc.particulars}`,
      route: '/app/reports/trial-balance',
      params: wc.groupId
        ? { groupId: wc.groupId, groupName: wc.particulars, fromDate: this.fromDate(), toDate: this.toDate() }
        : { groupName: wc.particulars, fromDate: this.fromDate(), toDate: this.toDate() },
    });
  }

  drillFundsMonth(m: FundsFlowMonthRowDto): void {
    this.navStack.push({
      title: `Balance Sheet as at ${m.toDate || this.toDate()}`,
      route: '/app/reports/balance-sheet',
      params: { asOfDate: m.toDate || this.toDate() },
    });
  }

  drillNavRow(row: CfrNavRow): void {
    if (row.groupId) {
      this.navStack.push({
        title: `Group Summary: ${row.label}`,
        route: '/app/reports/trial-balance',
        params: {
          groupId: row.groupId,
          groupName: row.label,
          fromDate: this.fromDate(),
          toDate: this.toDate(),
        },
      });
      return;
    }
    const parsed = parseReportDrillRoute(
      row.route ?? '/app/reports/balance-sheet',
      '/app/reports/balance-sheet',
    );
    this.navStack.push({
      title: row.label,
      route: parsed.path,
      params: {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        ...(row.params ?? {}),
        ...parsed.queryParams,
      },
    });
  }

  private resolvePdfSlug(): PrintableReportType {
    switch (this.activeTab()) {
      case 'CASH_FLOW':
        return 'cash-flow';
      case 'FUNDS_FLOW':
        return 'funds-flow';
      default:
        return 'ratios';
    }
  }

  private buildPdfPayload(): Record<string, unknown> {
    return {
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      includeOptional: this.includeOptional(),
      includePostDated: this.includePostDated(),
      roundingScale: this.roundingScale(),
    };
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.resolvePdfSlug();
    await this.reportsService.printReportPdf(
      companyId,
      slug,
      this.buildPdfPayload(),
      `${slug}_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set(`${this.activeTabTitle()} PDF opened for printing.`);
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.resolvePdfSlug();
    await this.reportsService.exportReportPdf(
      companyId,
      slug,
      this.buildPdfPayload(),
      `${slug}_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set(`${this.activeTabTitle()} PDF generated cleanly.`);
  }

  async reload(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const common = {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        includeOptional: this.includeOptional(),
        includePostDated: this.includePostDated(),
        roundingScale: this.roundingScale(),
      };
      if (this.activeTab() === 'CASH_FLOW') {
        const cf = await this.reportsService.getCashFlow(companyId, common);
        this.cashFlow.set(cf);
      } else if (this.activeTab() === 'FUNDS_FLOW') {
        const ff = await this.reportsService.getFundsFlow(companyId, common);
        this.fundsFlow.set(ff);
      } else {
        const ra = await this.reportsService.getRatios(companyId, common);
        this.ratios.set(ra);
      }
      const first = this.navigableRows()[0];
      if (first) this.selectedKey.set(first.key);
    } catch {
      this.cashFlow.set(null);
      this.fundsFlow.set(null);
      this.ratios.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  private formatIndianWire(wire: string): string {
    const scale = this.companyContext.currencyScale();
    const parsed = ExactDecimal.tryParse(wire, scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
    return parsed.formatIndian({ scale, currencySymbol: '₹' });
  }

  @HostListener('document:keydown', ['$event'])
  onKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen() || isEditableTextElement(event.target) || !this.isActiveTopView()) {
      return;
    }
    if (event.altKey || event.ctrlKey || event.metaKey) return;

    const rows = this.navigableRows();
    if (rows.length === 0) return;

    const idx = Math.max(0, rows.findIndex((r) => r.key === this.selectedKey()));
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedKey.set(rows[(idx + 1) % rows.length].key);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedKey.set(rows[(idx - 1 + rows.length) % rows.length].key);
    } else if (event.key === 'Home') {
      event.preventDefault();
      this.selectedKey.set(rows[0].key);
    } else if (event.key === 'End') {
      event.preventDefault();
      this.selectedKey.set(rows[rows.length - 1].key);
    } else if (event.key === 'Enter') {
      const target = rows[idx];
      if (target) {
        event.preventDefault();
        this.drillNavRow(target);
      }
    }
  }
}
