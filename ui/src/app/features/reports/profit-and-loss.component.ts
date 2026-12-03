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
import {
  AutoColumnModalComponent,
  BasisOfValuesModalComponent,
  ComparativeColumnModalComponent,
} from './report-analytics-modals.component';
import {
  AutoColumnInterval,
  ComparativeColumnSpec,
  ReportBasisSettings,
  exactPercentOfBase,
  exactSumStrings,
  filterStatementLinesExact,
  generateAutoColumnPeriods,
  lookupComparativeStatementAmount,
  scaleDisplayWire,
} from './report-analytics.models';
import {
  BalanceSheetFormat,
  FinancialStatementLineDto,
  ProfitAndLossReportDto,
  ReportRoundingScale,
} from './reports.models';
import { ReportsService } from './reports.service';

export interface PnlComparativeColumn {
  readonly spec: ComparativeColumnSpec;
  readonly report: ProfitAndLossReportDto;
}

@Component({
  selector: 'mc-profit-and-loss',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    IndianCurrencyPipe,
    SemanticIconComponent,
    ReportOutputModalComponent,
    BasisOfValuesModalComponent,
    ComparativeColumnModalComponent,
    AutoColumnModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="pnl-page">
      <header class="mc-card pnl-header">
        <div>
          <div class="pnl-pill-row">
            <span class="pnl-pill">Financial Statements &bull; Trading &amp; Profit &amp; Loss A/c</span>
            @if (includeOptional()) {
              <span class="pnl-chip">Incl. Optional</span>
            }
            @if (includePostDated()) {
              <span class="pnl-chip">Incl. Post-Dated</span>
            }
            @if (showPercentages()) {
              <span class="pnl-chip" data-testid="pnl-pct-badge">% of Sales Active (F7)</span>
            }
            @if (roundingScale() !== 'UNITS') {
              <span class="pnl-chip">Scale: {{ roundingScale() }}</span>
            }
          </div>
          <h1>Profit &amp; Loss A/c</h1>
          <p class="pnl-sub">
            For the period <span class="mc-code">{{ fromDate() }}</span> to
            <span class="mc-code">{{ toDate() }}</span> &bull;
            {{ format() === 'HORIZONTAL' ? 'Horizontal T-Format (Ctrl+H = Vertical)' : 'Vertical Statement (Ctrl+H = Horizontal)' }}
            &bull; {{ detailedMode() ? 'Detailed (Alt+F1)' : 'Condensed (Alt+F1)' }}
          </p>
        </div>

        <div class="pnl-actions">
          <button
            type="button"
            class="mc-btn"
            data-testid="pnl-toggle-format-btn"
            (click)="toggleFormat()"
          >
            Ctrl+H: {{ format() === 'HORIZONTAL' ? 'Vertical' : 'Horizontal' }}
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="pnl-toggle-detailed-btn"
            (click)="detailedMode.set(!detailedMode())"
          >
            Alt+F1: {{ detailedMode() ? 'Condensed' : 'Detailed' }}
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="showPercentages()"
            data-testid="pnl-toggle-pct-btn"
            (click)="togglePercentages()"
          >
            F7: % of Sales
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="pnl-add-column-btn"
            (click)="openAddColumnModal()"
          >
            Alt+C: New Col
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="autoColumnar()"
            data-testid="pnl-auto-column-btn"
            (click)="openAutoColumnModal()"
          >
            Alt+N: Auto-Col{{ comparativeColumns().length > 0 ? ' (' + comparativeColumns().length + ')' : '' }}
          </button>
          @if (comparativeColumns().length > 0) {
            <button
              type="button"
              class="mc-btn"
              data-testid="pnl-delete-column-btn"
              (click)="deleteLastComparativeColumn()"
            >
              Alt+D: Del Col
            </button>
          }
          <button
            type="button"
            class="mc-btn"
            data-testid="pnl-basis-btn"
            (click)="basisModalOpen.set(true)"
          >
            Ctrl+B: Basis
          </button>
          <select
            class="mc-input"
            aria-label="Scale Factor"
            data-testid="pnl-scale-factor-select"
            [ngModel]="scaleFactor()"
            (ngModelChange)="setScaleFactor($event)"
          >
            <option value="DEFAULT">Scale: Default</option>
            <option value="HUNDREDS">In Hundreds</option>
            <option value="THOUSANDS">In Thousands</option>
            <option value="LAKHS">In Lakhs</option>
            <option value="MILLIONS">In Millions</option>
            <option value="CRORES">In Crores</option>
          </select>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="openPeriodModal()">
            <mc-icon name="calendar" [size]="16" />
            <span>F2: Period</span>
          </button>
          @if (removedKeys().length > 0) {
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="pnl-restore-line-btn"
              (click)="restoreLastRemovedLine()"
            >
              Restore Hidden ({{ removedKeys().length }}) &bull; Alt+U
            </button>
          }
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="pnl-output-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="export" [size]="16" />
            <span>Output</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="pnl-print-pdf-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print / PDF (Ctrl+P)</span>
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="pnl-banner" data-testid="pnl-status-banner" role="status">{{ msg }}</div>
      }

      @if (selectedRowKeys().size > 0) {
        <div class="pnl-selection-bar" data-testid="pnl-selection-summary" role="status">
          <span>
            Selected <strong>{{ selectedRowKeys().size }}</strong> line(s) &bull; Total:
            <strong class="mc-amount">{{ scaleAmount(selectedSumAmount()) | mcIndianCurrency }}</strong>
          </span>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="removeSelectedLine()">
            Hide Selected (Alt+R)
          </button>
        </div>
      }

      @if (loading()) {
        <div class="mc-card state-box">Synthesizing Trading &amp; Profit &amp; Loss A/c...</div>
      } @else if (report(); as r) {
        <!-- KPI Summary Strip -->
        <section class="kpi-strip" aria-label="Profit and Loss Highlights">
          <article class="mc-card kpi-card">
            <span class="kpi-label">Gross Profit / (Loss)</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="pnl-gross-profit">
              @if (isPositive(r.grossLoss)) {
                &#x2212;{{ scaleAmount(r.grossLoss) | mcIndianCurrency }}
              } @else {
                {{ scaleAmount(r.grossProfit) | mcIndianCurrency }}
              }
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Net Profit / (Loss)</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="pnl-net-profit">
              @if (isPositive(r.netLoss)) {
                &#x2212;{{ scaleAmount(r.netLoss) | mcIndianCurrency }}
              } @else {
                {{ scaleAmount(r.netProfit) | mcIndianCurrency }}
              }
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Sales Accounts</span>
            <span class="mc-amount kpi-val" data-testid="pnl-sales-total">
              {{ scaleAmount(r.salesTotal) | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Closing Stock</span>
            <span class="mc-amount kpi-val" data-testid="pnl-closing-stock">
              {{ scaleAmount(r.closingStockValue) | mcIndianCurrency }}
            </span>
          </article>
        </section>

        @if (format() === 'HORIZONTAL') {
          <!-- Tier 1: Trading Account (Horizontal) -->
          <section class="mc-card tier-card" data-testid="pnl-trading-account">
            <header class="tier-head">
              <h2>Trading Account</h2>
              <span>Gross Trading Margin</span>
            </header>
            <div class="two-pane-grid">
              <div class="pane pane-left">
                <div class="pane-col-head">
                  <span>Particulars (Dr)</span>
                  <div class="amt-pair">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <span [attr.data-testid]="'pnl-comp-head-' + col.spec.id">{{ col.spec.label }}</span>
                    }
                    <span>Amount</span>
                    @if (showPercentages()) {
                      <span>% Sales</span>
                    }
                  </div>
                </div>
                <ul class="stmt-list">
                  @for (line of tradingDrRows(); track line.id + '-' + line.name) {
                    <li
                      class="stmt-row"
                      [class.stmt-row-active]="selectedKey() === 'TDR:' + line.id"
                      [class.stmt-row-checked]="selectedRowKeys().has('TDR:' + line.id)"
                      [class.stmt-row-profit]="line.lineType === 'PROFIT_LOSS'"
                      [attr.data-testid]="'pnl-tdr-row-' + line.id"
                      (click)="selectLine('TDR:' + line.id)"
                      (dblclick)="drillLine(line)"
                    >
                      <div class="stmt-main">
                        <span>
                          @if (line.children.length > 0) {
                            <span class="expand-marker">
                              {{ isLineExpanded('TDR:' + line.id) ? '▾' : '▸' }}
                            </span>
                          }
                          {{ line.name }}
                        </span>
                        <div class="amt-pair">
                          @for (col of comparativeColumns(); track col.spec.id) {
                            <span class="mc-amount muted-amt">
                              {{
                                scaleAmount(
                                  lookupCompAmount(col.report.tradingDebitLines, line),
                                  col.report.roundingScale
                                )
                                  | mcIndianCurrency
                              }}
                            </span>
                          }
                          <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                          @if (showPercentages()) {
                            <span class="mc-amount pct-col" [attr.data-testid]="'pnl-pct-' + line.id">
                              {{ linePctOfSales(line) }}%
                            </span>
                          }
                        </div>
                      </div>
                      @if (isLineExpanded('TDR:' + line.id) && line.children.length > 0) {
                        <ul class="child-list" [attr.data-testid]="'pnl-sublist-TDR-' + line.id">
                          @for (ch of line.children; track ch.id + '-' + ch.name) {
                            <li
                              class="child-row"
                              [class.child-row-active]="selectedKey() === 'TDR:' + line.id + ':' + ch.id"
                              [class.stmt-row-checked]="selectedRowKeys().has('TDR:' + line.id + ':' + ch.id)"
                              (click)="selectLine('TDR:' + line.id + ':' + ch.id); $event.stopPropagation()"
                              (dblclick)="drillLine(ch); $event.stopPropagation()"
                            >
                              <span>{{ ch.name }}</span>
                              <span class="mc-amount">{{ scaleAmount(ch.amount) | mcIndianCurrency }}</span>
                            </li>
                          }
                        </ul>
                      }
                    </li>
                  }
                </ul>
                <div class="pane-total">
                  <strong>Total</strong>
                  <strong class="mc-amount" data-testid="pnl-trading-total-dr">
                    {{ scaleAmount(effectiveTotals().tradingDr) | mcIndianCurrency }}
                  </strong>
                </div>
              </div>

              <div class="pane">
                <div class="pane-col-head">
                  <span>Particulars (Cr)</span>
                  <div class="amt-pair">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <span>{{ col.spec.label }}</span>
                    }
                    <span>Amount</span>
                    @if (showPercentages()) {
                      <span>% Sales</span>
                    }
                  </div>
                </div>
                <ul class="stmt-list">
                  @for (line of tradingCrRows(); track line.id + '-' + line.name) {
                    <li
                      class="stmt-row"
                      [class.stmt-row-active]="selectedKey() === 'TCR:' + line.id"
                      [class.stmt-row-checked]="selectedRowKeys().has('TCR:' + line.id)"
                      [class.stmt-row-profit]="line.lineType === 'PROFIT_LOSS'"
                      [attr.data-testid]="'pnl-tcr-row-' + line.id"
                      (click)="selectLine('TCR:' + line.id)"
                      (dblclick)="drillLine(line)"
                    >
                      <div class="stmt-main">
                        <span>
                          @if (line.children.length > 0) {
                            <span class="expand-marker">
                              {{ isLineExpanded('TCR:' + line.id) ? '▾' : '▸' }}
                            </span>
                          }
                          {{ line.name }}
                        </span>
                        <div class="amt-pair">
                          @for (col of comparativeColumns(); track col.spec.id) {
                            <span class="mc-amount muted-amt">
                              {{
                                scaleAmount(
                                  lookupCompAmount(col.report.tradingCreditLines, line),
                                  col.report.roundingScale
                                )
                                  | mcIndianCurrency
                              }}
                            </span>
                          }
                          <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                          @if (showPercentages()) {
                            <span class="mc-amount pct-col">{{ linePctOfSales(line) }}%</span>
                          }
                        </div>
                      </div>
                      @if (isLineExpanded('TCR:' + line.id) && line.children.length > 0) {
                        <ul class="child-list" [attr.data-testid]="'pnl-sublist-TCR-' + line.id">
                          @for (ch of line.children; track ch.id + '-' + ch.name) {
                            <li
                              class="child-row"
                              [class.child-row-active]="selectedKey() === 'TCR:' + line.id + ':' + ch.id"
                              [class.stmt-row-checked]="selectedRowKeys().has('TCR:' + line.id + ':' + ch.id)"
                              (click)="selectLine('TCR:' + line.id + ':' + ch.id); $event.stopPropagation()"
                              (dblclick)="drillLine(ch); $event.stopPropagation()"
                            >
                              <span>{{ ch.name }}</span>
                              <span class="mc-amount">{{ scaleAmount(ch.amount) | mcIndianCurrency }}</span>
                            </li>
                          }
                        </ul>
                      }
                    </li>
                  }
                </ul>
                <div class="pane-total">
                  <strong>Total</strong>
                  <strong class="mc-amount" data-testid="pnl-trading-total-cr">
                    {{ scaleAmount(effectiveTotals().tradingCr) | mcIndianCurrency }}
                  </strong>
                </div>
              </div>
            </div>
          </section>

          <!-- Tier 2: Profit & Loss Account (Horizontal) -->
          <section class="mc-card tier-card" data-testid="pnl-account-section">
            <header class="tier-head">
              <h2>Profit &amp; Loss Account</h2>
              <span>Indirect Incomes, Indirect Expenses &amp; Net Profit</span>
            </header>
            <div class="two-pane-grid">
              <div class="pane pane-left">
                <div class="pane-col-head">
                  <span>Particulars (Dr)</span>
                  <div class="amt-pair">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <span>{{ col.spec.label }}</span>
                    }
                    <span>Amount</span>
                    @if (showPercentages()) {
                      <span>% Sales</span>
                    }
                  </div>
                </div>
                <ul class="stmt-list">
                  @for (line of pnlDrRows(); track line.id + '-' + line.name) {
                    <li
                      class="stmt-row"
                      [class.stmt-row-active]="selectedKey() === 'PDR:' + line.id"
                      [class.stmt-row-checked]="selectedRowKeys().has('PDR:' + line.id)"
                      [class.stmt-row-profit]="line.lineType === 'PROFIT_LOSS'"
                      (click)="selectLine('PDR:' + line.id)"
                      (dblclick)="drillLine(line)"
                    >
                      <div class="stmt-main">
                        <span>
                          @if (line.children.length > 0) {
                            <span class="expand-marker">
                              {{ isLineExpanded('PDR:' + line.id) ? '▾' : '▸' }}
                            </span>
                          }
                          {{ line.name }}
                        </span>
                        <div class="amt-pair">
                          @for (col of comparativeColumns(); track col.spec.id) {
                            <span class="mc-amount muted-amt">
                              {{
                                scaleAmount(
                                  lookupCompAmount(col.report.pnlDebitLines, line),
                                  col.report.roundingScale
                                )
                                  | mcIndianCurrency
                              }}
                            </span>
                          }
                          <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                          @if (showPercentages()) {
                            <span class="mc-amount pct-col">{{ linePctOfSales(line) }}%</span>
                          }
                        </div>
                      </div>
                      @if (isLineExpanded('PDR:' + line.id) && line.children.length > 0) {
                        <ul class="child-list">
                          @for (ch of line.children; track ch.id + '-' + ch.name) {
                            <li
                              class="child-row"
                              [class.child-row-active]="selectedKey() === 'PDR:' + line.id + ':' + ch.id"
                              (click)="selectLine('PDR:' + line.id + ':' + ch.id); $event.stopPropagation()"
                              (dblclick)="drillLine(ch); $event.stopPropagation()"
                            >
                              <span>{{ ch.name }}</span>
                              <span class="mc-amount">{{ scaleAmount(ch.amount) | mcIndianCurrency }}</span>
                            </li>
                          }
                        </ul>
                      }
                    </li>
                  }
                </ul>
                <div class="pane-total">
                  <strong>Total</strong>
                  <strong class="mc-amount" data-testid="pnl-total-dr">
                    {{ scaleAmount(effectiveTotals().pnlDr) | mcIndianCurrency }}
                  </strong>
                </div>
              </div>

              <div class="pane">
                <div class="pane-col-head">
                  <span>Particulars (Cr)</span>
                  <div class="amt-pair">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <span>{{ col.spec.label }}</span>
                    }
                    <span>Amount</span>
                    @if (showPercentages()) {
                      <span>% Sales</span>
                    }
                  </div>
                </div>
                <ul class="stmt-list">
                  @for (line of pnlCrRows(); track line.id + '-' + line.name) {
                    <li
                      class="stmt-row"
                      [class.stmt-row-active]="selectedKey() === 'PCR:' + line.id"
                      [class.stmt-row-checked]="selectedRowKeys().has('PCR:' + line.id)"
                      [class.stmt-row-profit]="line.lineType === 'PROFIT_LOSS'"
                      (click)="selectLine('PCR:' + line.id)"
                      (dblclick)="drillLine(line)"
                    >
                      <div class="stmt-main">
                        <span>
                          @if (line.children.length > 0) {
                            <span class="expand-marker">
                              {{ isLineExpanded('PCR:' + line.id) ? '▾' : '▸' }}
                            </span>
                          }
                          {{ line.name }}
                        </span>
                        <div class="amt-pair">
                          @for (col of comparativeColumns(); track col.spec.id) {
                            <span class="mc-amount muted-amt">
                              {{
                                scaleAmount(
                                  lookupCompAmount(col.report.pnlCreditLines, line),
                                  col.report.roundingScale
                                )
                                  | mcIndianCurrency
                              }}
                            </span>
                          }
                          <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                          @if (showPercentages()) {
                            <span class="mc-amount pct-col">{{ linePctOfSales(line) }}%</span>
                          }
                        </div>
                      </div>
                      @if (isLineExpanded('PCR:' + line.id) && line.children.length > 0) {
                        <ul class="child-list">
                          @for (ch of line.children; track ch.id + '-' + ch.name) {
                            <li
                              class="child-row"
                              [class.child-row-active]="selectedKey() === 'PCR:' + line.id + ':' + ch.id"
                              (click)="selectLine('PCR:' + line.id + ':' + ch.id); $event.stopPropagation()"
                              (dblclick)="drillLine(ch); $event.stopPropagation()"
                            >
                              <span>{{ ch.name }}</span>
                              <span class="mc-amount">{{ scaleAmount(ch.amount) | mcIndianCurrency }}</span>
                            </li>
                          }
                        </ul>
                      }
                    </li>
                  }
                </ul>
                <div class="pane-total">
                  <strong>Total</strong>
                  <strong class="mc-amount" data-testid="pnl-total-cr">
                    {{ scaleAmount(effectiveTotals().pnlCr) | mcIndianCurrency }}
                  </strong>
                </div>
              </div>
            </div>

            <footer class="pnl-footer">
              <div class="nav-links">
                <a routerLink="/app/reports/balance-sheet" class="mc-btn">Balance Sheet</a>
                <a routerLink="/app/reports/trial-balance" class="mc-btn">Trial Balance</a>
                <a routerLink="/app/reports/stock-summary" class="mc-btn">Stock Summary</a>
              </div>
              <span class="hint-text">
                Enter = Drill Down &bull; Shift+Enter = Explode Row &bull; F7 = % Sales &bull; Ctrl+H = Vertical
              </span>
            </footer>
          </section>
        } @else {
          <!-- Vertical Statement Format (Ctrl+H) -->
          <section class="mc-card tier-card" data-testid="pnl-vertical-view">
            <div class="vertical-section-title">I. Trading Account — Revenue &amp; Cost of Goods Sold</div>
            <ul class="stmt-list">
              @for (line of tradingCrRows(); track 'V-TCR-' + line.id) {
                <li
                  class="stmt-row"
                  [class.stmt-row-active]="selectedKey() === 'TCR:' + line.id"
                  (click)="selectLine('TCR:' + line.id)"
                  (dblclick)="drillLine(line)"
                >
                  <div class="stmt-main">
                    <span>{{ line.name }} (Cr)</span>
                    <div class="amt-pair">
                      <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                      @if (showPercentages()) {
                        <span class="mc-amount pct-col">{{ linePctOfSales(line) }}%</span>
                      }
                    </div>
                  </div>
                </li>
              }
              @for (line of tradingDrRows(); track 'V-TDR-' + line.id) {
                <li
                  class="stmt-row"
                  [class.stmt-row-active]="selectedKey() === 'TDR:' + line.id"
                  [class.stmt-row-profit]="line.lineType === 'PROFIT_LOSS'"
                  (click)="selectLine('TDR:' + line.id)"
                  (dblclick)="drillLine(line)"
                >
                  <div class="stmt-main">
                    <span>{{ line.name }} (Dr)</span>
                    <div class="amt-pair">
                      <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                      @if (showPercentages()) {
                        <span class="mc-amount pct-col">{{ linePctOfSales(line) }}%</span>
                      }
                    </div>
                  </div>
                </li>
              }
            </ul>

            <div class="vertical-section-title">II. Profit &amp; Loss Account — Operating Income &amp; Indirect Expenses</div>
            <ul class="stmt-list">
              @for (line of pnlCrRows(); track 'V-PCR-' + line.id) {
                <li
                  class="stmt-row"
                  [class.stmt-row-active]="selectedKey() === 'PCR:' + line.id"
                  [class.stmt-row-profit]="line.lineType === 'PROFIT_LOSS'"
                  (click)="selectLine('PCR:' + line.id)"
                  (dblclick)="drillLine(line)"
                >
                  <div class="stmt-main">
                    <span>{{ line.name }} (Cr)</span>
                    <div class="amt-pair">
                      <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                      @if (showPercentages()) {
                        <span class="mc-amount pct-col">{{ linePctOfSales(line) }}%</span>
                      }
                    </div>
                  </div>
                </li>
              }
              @for (line of pnlDrRows(); track 'V-PDR-' + line.id) {
                <li
                  class="stmt-row"
                  [class.stmt-row-active]="selectedKey() === 'PDR:' + line.id"
                  [class.stmt-row-profit]="line.lineType === 'PROFIT_LOSS'"
                  (click)="selectLine('PDR:' + line.id)"
                  (dblclick)="drillLine(line)"
                >
                  <div class="stmt-main">
                    <span>{{ line.name }} (Dr)</span>
                    <div class="amt-pair">
                      <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                      @if (showPercentages()) {
                        <span class="mc-amount pct-col">{{ linePctOfSales(line) }}%</span>
                      }
                    </div>
                  </div>
                </li>
              }
            </ul>
            <footer class="pnl-footer">
              <div class="nav-links">
                <a routerLink="/app/reports/balance-sheet" class="mc-btn">Balance Sheet</a>
                <a routerLink="/app/reports/trial-balance" class="mc-btn">Trial Balance</a>
                <a routerLink="/app/reports/stock-summary" class="mc-btn">Stock Summary</a>
              </div>
              <span class="hint-text">Vertical Layout &bull; Ctrl+H = Horizontal T-Format</span>
            </footer>
          </section>
        }
      }

      @if (periodModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Profit and Loss Period"
          (keydown.escape)="periodModalOpen.set(false)"
        >
          <form class="mc-modal-dialog period-dialog" (ngSubmit)="applyPeriod()">
            <div class="mc-modal-header">
              <span>Profit &amp; Loss Period (F2)</span>
              <button type="button" class="mc-btn" (click)="periodModalOpen.set(false)">Esc</button>
            </div>
            <div class="mc-modal-body period-fields">
              <label class="field-col">
                <span>From</span>
                <input type="date" name="draftFrom" class="mc-input" [(ngModel)]="draftFrom" required />
              </label>
              <label class="field-col">
                <span>To</span>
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
        reportTitle="Profit & Loss A/c"
        [settings]="currentBasisSettings()"
        [showFormatOption]="true"
        [showPercentagesOption]="true"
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
        reportTitle="Profit & Loss A/c"
        [boundsLabel]="fromDate() + ' to ' + toDate()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .pnl-page {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .pnl-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .pnl-header h1 {
      margin: 0.15rem 0 0.1rem;
      font-size: 1.15rem;
      font-weight: 700;
    }

    .pnl-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }

    .pnl-pill-row {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      flex-wrap: wrap;
    }

    .pnl-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }

    .pnl-chip {
      background: rgba(76, 225, 189, 0.16);
      border: 1px solid #4ce1bd;
      color: #4ce1bd;
      border-radius: 4px;
      padding: 0.08rem 0.45rem;
      font-size: 0.7rem;
      font-weight: 600;
    }

    .pnl-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .pnl-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .pnl-selection-bar {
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

    .kpi-strip {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(185px, 1fr));
      gap: 0.65rem;
    }

    .kpi-card {
      padding: 0.75rem 0.95rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .kpi-label {
      font-size: 0.72rem;
      font-weight: 700;
      color: #64748b;
      text-transform: uppercase;
    }

    .kpi-val {
      font-size: 1.05rem;
      font-weight: 700;
      color: #0f172a;
    }

    .kpi-teal {
      color: #006d68;
    }

    .tier-card {
      overflow: hidden;
    }

    .tier-head {
      padding: 0.6rem 1rem;
      background: #f6faf9;
      border-bottom: 1px solid #cbd5e1;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .tier-head h2 {
      margin: 0;
      font-size: 0.92rem;
      font-weight: 700;
      color: #142f42;
    }

    .tier-head span {
      font-size: 0.74rem;
      color: #64748b;
      font-weight: 500;
    }

    .two-pane-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
    }

    @media (max-width: 860px) {
      .two-pane-grid {
        grid-template-columns: 1fr;
      }
    }

    .pane {
      display: flex;
      flex-direction: column;
      min-height: 150px;
    }

    .pane-left {
      border-right: 1px solid #cbd5e1;
    }

    .pane-col-head {
      padding: 0.45rem 0.9rem;
      background: #f1f5f9;
      border-bottom: 1px solid #e2e8f0;
      display: flex;
      justify-content: space-between;
      font-size: 0.73rem;
      font-weight: 700;
      color: #334155;
      text-transform: uppercase;
    }

    .amt-pair {
      display: flex;
      align-items: center;
      gap: 1rem;
    }

    .muted-amt {
      color: #64748b;
      font-weight: 500;
    }

    .pct-col {
      min-width: 58px;
      color: #006d68;
      font-size: 0.78rem;
      font-weight: 700;
    }

    .stmt-list {
      list-style: none;
      margin: 0;
      padding: 0;
      flex: 1;
    }

    .stmt-row {
      padding: 0.45rem 0.9rem;
      border-bottom: 1px solid #f1f5f9;
      cursor: pointer;
    }

    .stmt-row-active {
      background: #e6f7f5;
      border-left: 3px solid #008d87;
    }

    .stmt-row-checked {
      background: #fef9c3;
    }

    .stmt-row-profit {
      background: #f0fdf4;
      font-weight: 700;
      color: #065f46;
    }

    .stmt-main {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-weight: 600;
      font-size: 0.85rem;
    }

    .expand-marker {
      display: inline-block;
      width: 0.95rem;
      color: #008d87;
      font-weight: 700;
    }

    .child-list {
      list-style: none;
      margin: 0.3rem 0 0;
      padding-left: 1rem;
      border-left: 2px solid #cbd5e1;
    }

    .child-row {
      padding: 0.2rem 0.35rem;
      display: flex;
      justify-content: space-between;
      font-size: 0.78rem;
      color: #475569;
      font-weight: 500;
      border-radius: 3px;
    }

    .child-row-active {
      background: #006d68;
      color: #ffffff;
      font-weight: 600;
    }

    .pane-total {
      padding: 0.55rem 0.9rem;
      background: #f6faf9;
      border-top: 2px solid #142f42;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .vertical-section-title {
      padding: 0.55rem 0.95rem;
      background: #142f42;
      color: #ffffff;
      font-size: 0.8rem;
      font-weight: 700;
      letter-spacing: 0.03em;
    }

    .pnl-footer {
      padding: 0.65rem 1rem;
      border-top: 1px solid #e2e8f0;
      background: #f8fafc;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .nav-links {
      display: flex;
      gap: 0.4rem;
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
export class ProfitAndLossComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly overlayFrameId = input<string | null>(null);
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
  readonly format = signal<BalanceSheetFormat>('HORIZONTAL');
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);
  readonly roundingScale = signal<ReportRoundingScale>('UNITS');
  readonly detailedMode = signal<boolean>(false);
  readonly showPercentages = signal<boolean>(false);
  readonly explodedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly comparativeColumns = signal<readonly PnlComparativeColumn[]>([]);
  readonly autoColumnar = computed<boolean>(
    () => this.comparativeColumns().length > 0 || this.autoColumnModalOpen(),
  );
  readonly scaleFactor = signal<
    'DEFAULT' | 'HUNDREDS' | 'THOUSANDS' | 'LAKHS' | 'MILLIONS' | 'CRORES'
  >('DEFAULT');

  readonly loading = signal<boolean>(false);
  readonly report = signal<ProfitAndLossReportDto | null>(null);
  readonly selectedKey = signal<string>('');
  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly hiddenBatches = signal<readonly (readonly string[])[]>([]);
  readonly removedKeys = computed<readonly string[]>(() => this.hiddenBatches().flat());

  readonly statusMessage = signal<string | null>(null);
  readonly periodModalOpen = signal<boolean>(false);
  readonly basisModalOpen = signal<boolean>(false);
  readonly columnModalOpen = signal<boolean>(false);
  readonly columnModalMode = signal<'ADD' | 'ALTER'>('ADD');
  readonly editingColumnSpec = signal<ComparativeColumnSpec | null>(null);
  readonly autoColumnModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);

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
              effect: 'Apply selected Profit & Loss period.',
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
              effect: 'Close Profit & Loss period dialog.',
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

  readonly currentBasisSettings = computed<ReportBasisSettings>(() => ({
    includeOptional: this.includeOptional(),
    includePostDated: this.includePostDated(),
    roundingScale: this.roundingScale(),
    format: this.format(),
    showPercentages: this.showPercentages(),
  }));

  readonly tradingDrRows = computed<readonly FinancialStatementLineDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedKeys());
    const scale = this.companyContext.currencyScale();
    if (r.tradingDebitLines.length > 0) {
      return filterStatementLinesExact(r.tradingDebitLines, 'TDR', hidden, scale);
    }
    const synthesized: FinancialStatementLineDto[] = [
      { id: 'opening-stock', lineType: 'STOCK', name: 'Opening Stock', amount: r.openingStockValue, children: [] },
      { id: 'purchase-accounts', lineType: 'GROUP', name: 'Purchase Accounts', amount: r.purchaseTotal, children: [] },
    ];
    if (this.isPositive(r.directExpensesTotal)) {
      synthesized.push({
        id: 'direct-expenses',
        lineType: 'GROUP',
        name: 'Direct Expenses',
        amount: r.directExpensesTotal,
        children: [],
      });
    }
    if (this.isPositive(r.grossProfit)) {
      synthesized.push({
        id: 'gross-profit-co',
        lineType: 'PROFIT_LOSS',
        name: 'Gross Profit c/o',
        amount: r.grossProfit,
        children: [],
      });
    }
    return filterStatementLinesExact(synthesized, 'TDR', hidden, scale);
  });

  readonly tradingCrRows = computed<readonly FinancialStatementLineDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedKeys());
    const scale = this.companyContext.currencyScale();
    if (r.tradingCreditLines.length > 0) {
      return filterStatementLinesExact(r.tradingCreditLines, 'TCR', hidden, scale);
    }
    const synthesized: FinancialStatementLineDto[] = [
      { id: 'sales-accounts', lineType: 'GROUP', name: 'Sales Accounts', amount: r.salesTotal, children: [] },
    ];
    if (this.isPositive(r.directIncomesTotal)) {
      synthesized.push({
        id: 'direct-incomes',
        lineType: 'GROUP',
        name: 'Direct Incomes',
        amount: r.directIncomesTotal,
        children: [],
      });
    }
    synthesized.push({
      id: 'closing-stock',
      lineType: 'STOCK',
      name: 'Closing Stock',
      amount: r.closingStockValue,
      children: [],
    });
    if (this.isPositive(r.grossLoss)) {
      synthesized.push({
        id: 'gross-loss-co',
        lineType: 'PROFIT_LOSS',
        name: 'Gross Loss c/o',
        amount: r.grossLoss,
        children: [],
      });
    }
    return filterStatementLinesExact(synthesized, 'TCR', hidden, scale);
  });

  readonly pnlDrRows = computed<readonly FinancialStatementLineDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedKeys());
    const scale = this.companyContext.currencyScale();
    if (r.pnlDebitLines.length > 0) {
      return filterStatementLinesExact(r.pnlDebitLines, 'PDR', hidden, scale);
    }
    const synthesized: FinancialStatementLineDto[] = [];
    if (this.isPositive(r.grossLoss)) {
      synthesized.push({
        id: 'gross-loss-bf',
        lineType: 'PROFIT_LOSS',
        name: 'Gross Loss b/f',
        amount: r.grossLoss,
        children: [],
      });
    }
    synthesized.push({
      id: 'indirect-expenses',
      lineType: 'GROUP',
      name: 'Indirect Expenses',
      amount: r.indirectExpensesTotal,
      children: [],
    });
    if (this.isPositive(r.netProfit)) {
      synthesized.push({
        id: 'net-profit',
        lineType: 'PROFIT_LOSS',
        name: 'Net Profit',
        amount: r.netProfit,
        children: [],
      });
    }
    return filterStatementLinesExact(synthesized, 'PDR', hidden, scale);
  });

  readonly pnlCrRows = computed<readonly FinancialStatementLineDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedKeys());
    const scale = this.companyContext.currencyScale();
    if (r.pnlCreditLines.length > 0) {
      return filterStatementLinesExact(r.pnlCreditLines, 'PCR', hidden, scale);
    }
    const synthesized: FinancialStatementLineDto[] = [];
    if (this.isPositive(r.grossProfit)) {
      synthesized.push({
        id: 'gross-profit-bf',
        lineType: 'PROFIT_LOSS',
        name: 'Gross Profit b/f',
        amount: r.grossProfit,
        children: [],
      });
    }
    if (this.isPositive(r.indirectIncomesTotal)) {
      synthesized.push({
        id: 'indirect-incomes',
        lineType: 'GROUP',
        name: 'Indirect Incomes',
        amount: r.indirectIncomesTotal,
        children: [],
      });
    }
    if (this.isPositive(r.netLoss)) {
      synthesized.push({
        id: 'net-loss',
        lineType: 'PROFIT_LOSS',
        name: 'Net Loss',
        amount: r.netLoss,
        children: [],
      });
    }
    return filterStatementLinesExact(synthesized, 'PCR', hidden, scale);
  });

  readonly effectiveTotals = computed(() => {
    const r = this.report();
    const scale = this.companyContext.currencyScale();
    if (!r) {
      const z = ExactDecimal.zero(scale).toWireString(scale);
      return { tradingDr: z, tradingCr: z, pnlDr: z, pnlCr: z };
    }
    if (this.removedKeys().length === 0) {
      return {
        tradingDr: r.tradingTotal,
        tradingCr: r.tradingTotal,
        pnlDr: r.pnlTotal,
        pnlCr: r.pnlTotal,
      };
    }
    return {
      tradingDr: exactSumStrings(this.tradingDrRows().map((l) => l.amount), scale),
      tradingCr: exactSumStrings(this.tradingCrRows().map((l) => l.amount), scale),
      pnlDr: exactSumStrings(this.pnlDrRows().map((l) => l.amount), scale),
      pnlCr: exactSumStrings(this.pnlCrRows().map((l) => l.amount), scale),
    };
  });

  readonly navigableLines = computed<
    readonly { readonly key: string; readonly line: FinancialStatementLineDto }[]
  >(() => {
    const detailed = this.detailedMode();
    const exploded = this.explodedRowKeys();
    const out: { readonly key: string; readonly line: FinancialStatementLineDto }[] = [];
    const appendRows = (prefix: string, rows: readonly FinancialStatementLineDto[]): void => {
      for (const line of rows) {
        const key = `${prefix}:${line.id}`;
        out.push({ key, line });
        if ((detailed || exploded.has(key)) && line.children?.length) {
          for (const ch of line.children) {
            out.push({ key: `${key}:${ch.id}`, line: ch });
          }
        }
      }
    };
    appendRows('TDR', this.tradingDrRows());
    appendRows('TCR', this.tradingCrRows());
    appendRows('PDR', this.pnlDrRows());
    appendRows('PCR', this.pnlCrRows());
    return out;
  });

  readonly selectedSumAmount = computed<string>(() => {
    const sel = this.selectedRowKeys();
    const scale = this.companyContext.currencyScale();
    const lines = this.navigableLines().filter((it) => sel.has(it.key));
    return exactSumStrings(lines.map((it) => it.line.amount), scale);
  });

  private isActiveTopView(): boolean {
    return this.embeddedOverlay() || !this.navStack.hasOverlays();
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
    if (this.initialFromDate() ?? qp?.get('fromDate')) {
      this.fromDate.set((this.initialFromDate() ?? qp?.get('fromDate'))!);
    }
    if (this.initialToDate() ?? qp?.get('toDate')) {
      this.toDate.set((this.initialToDate() ?? qp?.get('toDate'))!);
    }

    const saved = this.navStack.getFrameState<{ selectedKey?: string }>(this.overlayFrameId());
    if (saved?.selectedKey) {
      this.selectedKey.set(saved.selectedKey);
    }

    const enabled = (): boolean => this.isActiveTopView() && !this.anyModalOpen();
    const disposers = [
      this.shortcutRegistry.bindHandler('report.changeView', 'REPORT', () => this.toggleFormat(), enabled),
      this.shortcutRegistry.bindHandler('voucher.changeMode', 'SCREEN', () => this.toggleFormat(), enabled),
      this.shortcutRegistry.bindHandler(
        'report.toggleProfit',
        'REPORT',
        () => this.togglePercentages(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        'REPORT',
        () => this.detailedMode.set(!this.detailedMode()),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.explodeRow',
        'REPORT',
        () => this.explodeFocusedRow(),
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
        'report.basisOfValues',
        'REPORT',
        () => this.basisModalOpen.set(true),
        enabled,
      ),
      this.shortcutRegistry.bindHandler('context.changeDate', 'REPORT', () => this.openPeriodModal(), enabled),
      this.shortcutRegistry.bindHandler('context.changePeriod', 'REPORT', () => this.openPeriodModal(), enabled),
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
        () => this.removeSelectedLine(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreLine',
        'REPORT',
        () => this.restoreLastRemovedLine(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreAllLines',
        'REPORT',
        () => this.restoreAllRemovedLines(),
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
          return false;
        },
        () => this.isActiveTopView() && this.anyModalOpen(),
      ),
    ];
    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      if (this.periodModalHandle) {
        this.periodModalHandle.close();
        this.periodModalHandle = null;
      }
    });
    void this.reload();
  }

  isLineExpanded(key: string): boolean {
    return this.detailedMode() || this.explodedRowKeys().has(key);
  }

  explodeFocusedRow(): void {
    const items = this.navigableLines();
    const cur = items.find((i) => i.key === this.selectedKey()) ?? items[0];
    if (!cur) return;
    const parts = cur.key.split(':');
    const parentKey = parts.length >= 2 ? `${parts[0]}:${parts[1]}` : cur.key;
    const next = new Set(this.explodedRowKeys());
    if (next.has(parentKey)) next.delete(parentKey);
    else next.add(parentKey);
    this.explodedRowKeys.set(next);
  }

  toggleFormat(): void {
    this.format.set(this.format() === 'HORIZONTAL' ? 'VERTICAL' : 'HORIZONTAL');
    void this.reload();
  }

  togglePercentages(): void {
    this.showPercentages.set(!this.showPercentages());
  }

  linePctOfSales(line: FinancialStatementLineDto): string {
    if (line.pctOfSales !== undefined && line.pctOfSales !== null) {
      return line.pctOfSales;
    }
    return exactPercentOfBase(line.amount, this.report()?.salesTotal ?? '0.00');
  }

  toggleSelectFocusedRow(): void {
    const items = this.navigableLines();
    if (items.length === 0) return;
    const idx = Math.max(0, items.findIndex((i) => i.key === this.selectedKey()));
    const key = items[idx].key;
    const next = new Set(this.selectedRowKeys());
    if (next.has(key)) next.delete(key);
    else next.add(key);
    this.selectedRowKeys.set(next);
    if (idx < items.length - 1) {
      this.selectedKey.set(items[idx + 1].key);
    }
  }

  toggleSelectAllRows(): void {
    const items = this.navigableLines();
    if (this.selectedRowKeys().size === items.length && items.length > 0) {
      this.selectedRowKeys.set(new Set());
    } else {
      this.selectedRowKeys.set(new Set(items.map((i) => i.key)));
    }
  }

  removeSelectedLine(): void {
    const items = this.navigableLines();
    if (items.length === 0) return;
    const selected = Array.from(this.selectedRowKeys());
    const batch = selected.length > 0 ? selected : [this.selectedKey() || items[0].key];
    this.hiddenBatches.set([...this.hiddenBatches(), batch]);
    this.selectedRowKeys.set(new Set());
    const next = this.navigableLines()[0];
    this.selectedKey.set(next ? next.key : '');
  }

  restoreLastRemovedLine(): void {
    const stack = this.hiddenBatches();
    if (stack.length === 0) return;
    this.hiddenBatches.set(stack.slice(0, -1));
  }

  restoreAllRemovedLines(): void {
    this.hiddenBatches.set([]);
  }

  openAddColumnModal(): void {
    this.columnModalMode.set('ADD');
    this.editingColumnSpec.set({
      id: `pnl-cmp-${Date.now()}`,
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
      const fetched = await this.reportsService.getProfitAndLoss(companyId, {
        fromDate: spec.fromDate,
        toDate: spec.toDate,
        format: this.format(),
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
      this.statusMessage.set(`Loaded live comparative P&L column: ${spec.label}.`);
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
          report: await this.reportsService.getProfitAndLoss(companyId, {
            fromDate: spec.fromDate,
            toDate: spec.toDate,
            format: this.format(),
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

  lookupCompAmount(
    lines: readonly FinancialStatementLineDto[],
    target: FinancialStatementLineDto,
  ): string {
    return lookupComparativeStatementAmount(lines, target);
  }

  applyBasisSettings(next: ReportBasisSettings): void {
    this.basisModalOpen.set(false);
    this.includeOptional.set(next.includeOptional);
    this.includePostDated.set(next.includePostDated);
    this.roundingScale.set(next.roundingScale);
    if (next.format) this.format.set(next.format);
    if (next.showPercentages !== undefined) this.showPercentages.set(next.showPercentages);
    this.scaleFactor.set(next.roundingScale === 'UNITS' || next.roundingScale === 'ACTUAL' ? 'DEFAULT' : next.roundingScale);
    void this.reload();
  }

  async reload(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const data = await this.reportsService.getProfitAndLoss(companyId, {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        format: this.format(),
        includeOptional: this.includeOptional(),
        includePostDated: this.includePostDated(),
        roundingScale: this.roundingScale(),
      });
      this.report.set(data);
      this.hiddenBatches.set([]);
      this.selectedRowKeys.set(new Set());
      if (!this.selectedKey()) {
        const first = this.navigableLines()[0];
        if (first) this.selectedKey.set(first.key);
      }
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  toggleOptional(): void {
    this.includeOptional.set(!this.includeOptional());
    void this.reload();
  }

  setScaleFactor(
    factor: 'DEFAULT' | 'HUNDREDS' | 'THOUSANDS' | 'LAKHS' | 'MILLIONS' | 'CRORES',
  ): void {
    this.scaleFactor.set(factor);
  }

  scaleAmount(wire: string, serverScale?: ReportRoundingScale | null): string {
    return scaleDisplayWire(
      wire,
      this.scaleFactor(),
      serverScale !== undefined ? serverScale : this.report()?.roundingScale,
      this.companyContext.currencyScale(),
    );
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

  selectLine(key: string): void {
    this.selectedKey.set(key);
  }

  drillLine(line: FinancialStatementLineDto): void {
    this.navStack.saveFrameState(this.overlayFrameId(), { selectedKey: this.selectedKey() });
    if (line.lineType === 'STOCK' || line.name.toLowerCase().includes('stock')) {
      this.navStack.push({
        title: `Stock Summary: ${line.name}`,
        route: '/app/reports/stock-summary',
        params: { fromDate: this.fromDate(), toDate: this.toDate() },
      });
      return;
    }
    if (line.lineType === 'LEDGER' || line.ledgerId) {
      this.navStack.push({
        title: `Ledger Monthly Summary: ${line.name}`,
        route: '/app/reports/account-books',
        params: {
          bookType: 'LEDGER_VOUCHERS',
          ledgerId: line.ledgerId ?? line.id,
          ledgerName: line.name,
          view: 'MONTHLY',
          fromDate: this.fromDate(),
          toDate: this.toDate(),
        },
      });
      return;
    }
    this.navStack.push({
      title: `Group Summary: ${line.name}`,
      route: '/app/reports/trial-balance',
      params: {
        groupId: line.groupId ?? line.id,
        groupName: line.name,
        fromDate: this.fromDate(),
        toDate: this.toDate(),
      },
    });
  }

  private buildPdfPayload(): Record<string, unknown> {
    return {
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      format: this.format(),
      includeOptional: this.includeOptional(),
      includePostDated: this.includePostDated(),
      roundingScale: this.roundingScale(),
      detailed: this.detailedMode(),
    };
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'profit-and-loss',
      this.buildPdfPayload(),
      `ProfitAndLoss_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set('Profit & Loss A/c PDF opened for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'profit-and-loss',
      this.buildPdfPayload(),
      `ProfitAndLoss_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set('Profit & Loss A/c PDF generated cleanly.');
  }

  isPositive(wire: string): boolean {
    const dec = ExactDecimal.tryParse(wire, 6, 'HALF_UP');
    return dec !== null && dec.isPositive();
  }

  @HostListener('document:keydown', ['$event'])
  onKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen() || isEditableTextElement(event.target) || !this.isActiveTopView()) {
      return;
    }
    if (event.altKey || event.ctrlKey || event.metaKey) return;

    const items = this.navigableLines();
    if (items.length === 0) return;

    const idx = Math.max(0, items.findIndex((i) => i.key === this.selectedKey()));
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedKey.set(items[(idx + 1) % items.length].key);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedKey.set(items[(idx - 1 + items.length) % items.length].key);
    } else if (event.key === 'Home') {
      event.preventDefault();
      this.selectedKey.set(items[0].key);
    } else if (event.key === 'End') {
      event.preventDefault();
      this.selectedKey.set(items[items.length - 1].key);
    } else if (event.key === 'Enter') {
      const current = items[idx];
      if (current) {
        event.preventDefault();
        this.drillLine(current.line);
      }
    }
  }
}
