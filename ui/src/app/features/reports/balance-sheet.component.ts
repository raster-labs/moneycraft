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
  exactParseOrZero,
  exactSumStrings,
  filterStatementLinesExact,
  generateAutoColumnPeriods,
  lookupComparativeStatementAmount,
  scaleDisplayWire,
} from './report-analytics.models';
import {
  BalanceSheetFormat,
  BalanceSheetReportDto,
  FinancialStatementLineDto,
  ReportRoundingScale,
} from './reports.models';
import { ReportsService } from './reports.service';

export interface BsComparativeColumn {
  readonly spec: ComparativeColumnSpec;
  readonly report: BalanceSheetReportDto;
}

@Component({
  selector: 'mc-balance-sheet',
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
    <div class="bs-page">
      <header class="mc-card bs-header">
        <div>
          <div class="bs-pill-row">
            <span class="bs-pill">Financial Statements &bull; Balance Sheet</span>
            @if (includeOptional()) {
              <span class="bs-chip">Incl. Optional</span>
            }
            @if (includePostDated()) {
              <span class="bs-chip">Incl. Post-Dated</span>
            }
            @if (roundingScale() !== 'UNITS') {
              <span class="bs-chip">Scale: {{ roundingScale() }}</span>
            }
          </div>
          <h1>Balance Sheet</h1>
          <p class="bs-sub">
            As at <span class="mc-code">{{ asOfDate() }}</span> &bull;
            {{
              format() === 'HORIZONTAL'
                ? 'Horizontal Two-Column (Ctrl+H = Vertical)'
                : 'Vertical Statement (Ctrl+H = Horizontal)'
            }}
            &bull; {{ detailedMode() ? 'Detailed (Alt+F1)' : 'Condensed (Alt+F1)' }}
          </p>
        </div>

        <div class="bs-actions">
          <button
            type="button"
            class="mc-btn"
            data-testid="bs-toggle-format-btn"
            (click)="toggleFormat()"
          >
            Ctrl+H: {{ format() === 'HORIZONTAL' ? 'Vertical' : 'Horizontal' }}
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="bs-toggle-detailed-btn"
            (click)="detailedMode.set(!detailedMode())"
          >
            Alt+F1: {{ detailedMode() ? 'Condensed' : 'Detailed' }}
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="bs-add-column-btn"
            (click)="openAddColumnModal()"
          >
            Alt+C: New Col
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="bs-auto-column-btn"
            [class.mc-btn-primary]="autoColumnar()"
            (click)="openAutoColumnModal()"
          >
            Alt+N: Auto-Col{{ comparativeColumns().length > 0 ? ' (' + comparativeColumns().length + ')' : '' }}
          </button>
          @if (comparativeColumns().length > 0) {
            <button
              type="button"
              class="mc-btn"
              data-testid="bs-delete-column-btn"
              (click)="deleteLastComparativeColumn()"
            >
              Alt+D: Del Col
            </button>
          }
          <button
            type="button"
            class="mc-btn"
            data-testid="bs-basis-btn"
            (click)="basisModalOpen.set(true)"
          >
            Ctrl+B: Basis
          </button>
          <select
            class="mc-input"
            aria-label="Scale Factor"
            data-testid="bs-scale-factor-select"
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
          <button type="button" class="mc-btn mc-btn-secondary" (click)="openDateModal()">
            <mc-icon name="calendar" [size]="16" />
            <span>F2: As-of Date</span>
          </button>
          @if (removedKeys().length > 0) {
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="bs-restore-line-btn"
              (click)="restoreLastRemovedLine()"
            >
              Restore Hidden ({{ removedKeys().length }}) &bull; Alt+U
            </button>
          }
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="bs-output-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="export" [size]="16" />
            <span>Output</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="bs-print-pdf-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print / PDF (Ctrl+P)</span>
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="bs-banner" data-testid="bs-status-banner" role="status">{{ msg }}</div>
      }

      @if (selectedRowKeys().size > 0) {
        <div class="bs-selection-bar" data-testid="bs-selection-summary" role="status">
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
        <div class="mc-card state-box">Computing Balance Sheet assets &amp; liabilities...</div>
      } @else if (report(); as r) {
        @if (format() === 'HORIZONTAL') {
          <section class="mc-card bs-card" data-testid="bs-horizontal-view">
            <div class="bs-two-col">
              <!-- Left Column: Liabilities -->
              <div class="bs-col bs-col-left">
                <div class="bs-col-head">
                  <span>Liabilities</span>
                  <div class="amt-heads">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <span [attr.data-testid]="'bs-comp-liab-head-' + col.spec.id">
                        {{ col.spec.label }}
                      </span>
                    }
                    <span>As at {{ r.asOfDate }}</span>
                  </div>
                </div>
                <ul class="bs-list">
                  @for (line of visibleLiabilityLines(); track line.id + '-' + line.name) {
                    <li
                      class="bs-row"
                      [class.bs-row-active]="selectedKey() === 'L:' + line.id"
                      [class.bs-row-checked]="selectedRowKeys().has('L:' + line.id)"
                      [attr.data-testid]="'bs-liab-row-' + line.id"
                      (click)="selectedKey.set('L:' + line.id)"
                      (dblclick)="drillLine(line)"
                    >
                      <div class="bs-row-main">
                        <strong>
                          @if (line.children.length > 0) {
                            <span class="expand-marker">
                              {{ isLineExpanded('L:' + line.id) ? '▾' : '▸' }}
                            </span>
                          }
                          {{ line.name }}
                        </strong>
                        <div class="amt-pair">
                          @for (col of comparativeColumns(); track col.spec.id) {
                            <span
                              class="mc-amount muted-amt"
                              [attr.data-testid]="'bs-comp-liab-' + col.spec.id + '-' + line.id"
                            >
                              {{
                                scaleAmount(
                                  lookupCompAmount(col.report.liabilityLines, line),
                                  col.report.roundingScale
                                )
                                  | mcIndianCurrency
                              }}
                            </span>
                          }
                          <span class="mc-amount" [attr.data-testid]="'bs-liab-amt-' + line.id">
                            {{ scaleAmount(line.amount) | mcIndianCurrency }}
                          </span>
                        </div>
                      </div>
                      @if (isLineExpanded('L:' + line.id) && line.children.length > 0) {
                        <ul class="bs-sublist" [attr.data-testid]="'bs-sublist-L-' + line.id">
                          @for (sub of line.children; track sub.id + '-' + sub.name) {
                            <li
                              class="bs-subrow"
                              [class.bs-subrow-active]="selectedKey() === 'L:' + line.id + ':' + sub.id"
                              [class.bs-row-checked]="selectedRowKeys().has('L:' + line.id + ':' + sub.id)"
                              (click)="selectedKey.set('L:' + line.id + ':' + sub.id); $event.stopPropagation()"
                              (dblclick)="drillLine(sub); $event.stopPropagation()"
                            >
                              <span>{{ sub.name }}</span>
                              <div class="amt-pair">
                                @for (col of comparativeColumns(); track col.spec.id) {
                                  <span class="mc-amount muted-amt">
                                    {{
                                      scaleAmount(
                                        lookupCompAmount(col.report.liabilityLines, sub),
                                        col.report.roundingScale
                                      )
                                        | mcIndianCurrency
                                    }}
                                  </span>
                                }
                                <span class="mc-amount">{{ scaleAmount(sub.amount) | mcIndianCurrency }}</span>
                              </div>
                            </li>
                          }
                        </ul>
                      }
                    </li>
                  }
                </ul>
                <div class="bs-col-total">
                  <strong>Total Liabilities</strong>
                  <div class="amt-pair">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <strong class="mc-amount muted-amt">
                        {{ scaleAmount(col.report.totalLiabilities) | mcIndianCurrency }}
                      </strong>
                    }
                    <strong class="mc-amount" data-testid="bs-total-liabilities">
                      {{ scaleAmount(effectiveTotals().totalLiabilities) | mcIndianCurrency }}
                    </strong>
                  </div>
                </div>
              </div>

              <!-- Right Column: Assets -->
              <div class="bs-col">
                <div class="bs-col-head">
                  <span>Assets</span>
                  <div class="amt-heads">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <span [attr.data-testid]="'bs-comp-asset-head-' + col.spec.id">
                        {{ col.spec.label }}
                      </span>
                    }
                    <span>As at {{ r.asOfDate }}</span>
                  </div>
                </div>
                <ul class="bs-list">
                  @for (line of visibleAssetLines(); track line.id + '-' + line.name) {
                    <li
                      class="bs-row"
                      [class.bs-row-active]="selectedKey() === 'A:' + line.id"
                      [class.bs-row-checked]="selectedRowKeys().has('A:' + line.id)"
                      [attr.data-testid]="'bs-asset-row-' + line.id"
                      (click)="selectedKey.set('A:' + line.id)"
                      (dblclick)="drillLine(line)"
                    >
                      <div class="bs-row-main">
                        <strong>
                          @if (line.children.length > 0) {
                            <span class="expand-marker">
                              {{ isLineExpanded('A:' + line.id) ? '▾' : '▸' }}
                            </span>
                          }
                          {{ line.name }}
                        </strong>
                        <div class="amt-pair">
                          @for (col of comparativeColumns(); track col.spec.id) {
                            <span
                              class="mc-amount muted-amt"
                              [attr.data-testid]="'bs-comp-asset-' + col.spec.id + '-' + line.id"
                            >
                              {{
                                scaleAmount(
                                  lookupCompAmount(col.report.assetLines, line),
                                  col.report.roundingScale
                                )
                                  | mcIndianCurrency
                              }}
                            </span>
                          }
                          <span class="mc-amount" [attr.data-testid]="'bs-asset-amt-' + line.id">
                            {{ scaleAmount(line.amount) | mcIndianCurrency }}
                          </span>
                        </div>
                      </div>
                      @if (isLineExpanded('A:' + line.id) && line.children.length > 0) {
                        <ul class="bs-sublist" [attr.data-testid]="'bs-sublist-A-' + line.id">
                          @for (sub of line.children; track sub.id + '-' + sub.name) {
                            <li
                              class="bs-subrow"
                              [class.bs-subrow-active]="selectedKey() === 'A:' + line.id + ':' + sub.id"
                              [class.bs-row-checked]="selectedRowKeys().has('A:' + line.id + ':' + sub.id)"
                              (click)="selectedKey.set('A:' + line.id + ':' + sub.id); $event.stopPropagation()"
                              (dblclick)="drillLine(sub); $event.stopPropagation()"
                            >
                              <span>{{ sub.name }}</span>
                              <div class="amt-pair">
                                @for (col of comparativeColumns(); track col.spec.id) {
                                  <span class="mc-amount muted-amt">
                                    {{
                                      scaleAmount(
                                        lookupCompAmount(col.report.assetLines, sub),
                                        col.report.roundingScale
                                      )
                                        | mcIndianCurrency
                                    }}
                                  </span>
                                }
                                <span class="mc-amount">{{ scaleAmount(sub.amount) | mcIndianCurrency }}</span>
                              </div>
                            </li>
                          }
                        </ul>
                      }
                    </li>
                  }
                </ul>
                <div class="bs-col-total">
                  <strong>Total Assets</strong>
                  <div class="amt-pair">
                    @for (col of comparativeColumns(); track col.spec.id) {
                      <strong class="mc-amount muted-amt">
                        {{ scaleAmount(col.report.totalAssets) | mcIndianCurrency }}
                      </strong>
                    }
                    <strong class="mc-amount" data-testid="bs-total-assets">
                      {{ scaleAmount(effectiveTotals().totalAssets) | mcIndianCurrency }}
                    </strong>
                  </div>
                </div>
              </div>
            </div>
          </section>
        } @else {
          <!-- Vertical Statement Format (Ctrl+H) -->
          <section class="mc-card bs-card" data-testid="bs-vertical-view">
            <div class="vertical-section-title">I. Sources of Funds (Equity &amp; Liabilities)</div>
            <ul class="bs-list">
              @for (line of visibleLiabilityLines(); track line.id + '-' + line.name) {
                <li
                  class="bs-row"
                  [class.bs-row-active]="selectedKey() === 'L:' + line.id"
                  [class.bs-row-checked]="selectedRowKeys().has('L:' + line.id)"
                  (click)="selectedKey.set('L:' + line.id)"
                  (dblclick)="drillLine(line)"
                >
                  <div class="bs-row-main">
                    <strong>{{ line.name }}</strong>
                    <div class="amt-pair">
                      @for (col of comparativeColumns(); track col.spec.id) {
                        <span class="mc-amount muted-amt">
                          {{
                            scaleAmount(
                              lookupCompAmount(col.report.liabilityLines, line),
                              col.report.roundingScale
                            )
                              | mcIndianCurrency
                          }}
                        </span>
                      }
                      <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                    </div>
                  </div>
                  @if (isLineExpanded('L:' + line.id) && line.children.length > 0) {
                    <ul class="bs-sublist">
                      @for (sub of line.children; track sub.id + '-' + sub.name) {
                        <li
                          class="bs-subrow"
                          [class.bs-subrow-active]="selectedKey() === 'L:' + line.id + ':' + sub.id"
                          (click)="selectedKey.set('L:' + line.id + ':' + sub.id); $event.stopPropagation()"
                          (dblclick)="drillLine(sub); $event.stopPropagation()"
                        >
                          <span>{{ sub.name }}</span>
                          <span class="mc-amount">{{ scaleAmount(sub.amount) | mcIndianCurrency }}</span>
                        </li>
                      }
                    </ul>
                  }
                </li>
              }
            </ul>
            <div class="bs-col-total">
              <strong>Total Sources of Funds</strong>
              <strong class="mc-amount" data-testid="bs-total-liabilities">
                {{ scaleAmount(effectiveTotals().totalLiabilities) | mcIndianCurrency }}
              </strong>
            </div>

            <div class="vertical-section-title">II. Application of Funds (Assets)</div>
            <ul class="bs-list">
              @for (line of visibleAssetLines(); track line.id + '-' + line.name) {
                <li
                  class="bs-row"
                  [class.bs-row-active]="selectedKey() === 'A:' + line.id"
                  [class.bs-row-checked]="selectedRowKeys().has('A:' + line.id)"
                  (click)="selectedKey.set('A:' + line.id)"
                  (dblclick)="drillLine(line)"
                >
                  <div class="bs-row-main">
                    <strong>{{ line.name }}</strong>
                    <div class="amt-pair">
                      @for (col of comparativeColumns(); track col.spec.id) {
                        <span class="mc-amount muted-amt">
                          {{
                            scaleAmount(
                              lookupCompAmount(col.report.assetLines, line),
                              col.report.roundingScale
                            )
                              | mcIndianCurrency
                          }}
                        </span>
                      }
                      <span class="mc-amount">{{ scaleAmount(line.amount) | mcIndianCurrency }}</span>
                    </div>
                  </div>
                  @if (isLineExpanded('A:' + line.id) && line.children.length > 0) {
                    <ul class="bs-sublist">
                      @for (sub of line.children; track sub.id + '-' + sub.name) {
                        <li
                          class="bs-subrow"
                          [class.bs-subrow-active]="selectedKey() === 'A:' + line.id + ':' + sub.id"
                          (click)="selectedKey.set('A:' + line.id + ':' + sub.id); $event.stopPropagation()"
                          (dblclick)="drillLine(sub); $event.stopPropagation()"
                        >
                          <span>{{ sub.name }}</span>
                          <span class="mc-amount">{{ scaleAmount(sub.amount) | mcIndianCurrency }}</span>
                        </li>
                      }
                    </ul>
                  }
                </li>
              }
            </ul>
            <div class="bs-col-total">
              <strong>Total Application of Funds</strong>
              <strong class="mc-amount" data-testid="bs-total-assets">
                {{ scaleAmount(effectiveTotals().totalAssets) | mcIndianCurrency }}
              </strong>
            </div>
          </section>
        }

        <footer class="mc-card bs-footer">
          <div class="nav-links">
            @if (effectiveTotals().isBalanced) {
              <span class="mc-badge mc-badge-jade" data-testid="bs-balanced-badge">
                Assets = Liabilities ({{ scaleAmount(effectiveTotals().totalAssets) | mcIndianCurrency }})
              </span>
            } @else {
              <span class="diff-warn" data-testid="bs-diff-badge">
                Difference: {{ scaleAmount(effectiveTotals().differenceAmount) | mcIndianCurrency }}
              </span>
            }
            @if (isNonZero(r.openingBalanceDifference)) {
              <span class="mc-badge mc-badge-slate">
                Opening Diff: {{ scaleAmount(r.openingBalanceDifference) | mcIndianCurrency }}
              </span>
            }
            <a routerLink="/app/reports/pnl" class="mc-btn">Profit &amp; Loss A/c</a>
            <a routerLink="/app/reports/schedule-iii" class="mc-btn">MCA Schedule III</a>
            <a routerLink="/app/reports/ratios" class="mc-btn">Ratio Analysis</a>
          </div>
          <span class="hint-text">
            Enter = Drill Down &bull; Shift+Enter = Explode Row &bull; Space = Select &bull; Ctrl+H = Layout &bull; Ctrl+P = Print/PDF
          </span>
        </footer>
      }

      @if (dateModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Balance Sheet As-Of Date"
          (keydown.escape)="dateModalOpen.set(false)"
        >
          <form class="mc-modal-dialog date-dialog" (ngSubmit)="applyDate()">
            <div class="mc-modal-header">
              <span>Balance Sheet As-Of Date (F2)</span>
              <button type="button" class="mc-btn" (click)="dateModalOpen.set(false)">Esc</button>
            </div>
            <div class="mc-modal-body">
              <label class="field-col">
                <span>As at Date</span>
                <input type="date" name="draftAsOf" class="mc-input" [(ngModel)]="draftAsOf" required />
              </label>
            </div>
            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="dateModalOpen.set(false)"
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
        reportTitle="Balance Sheet"
        [settings]="currentBasisSettings()"
        [showFormatOption]="true"
        (applied)="applyBasisSettings($event)"
        (closed)="basisModalOpen.set(false)"
      />

      <mc-comparative-column-modal
        [open]="columnModalOpen()"
        [mode]="columnModalMode()"
        [asOfOnly]="true"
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
        reportTitle="Balance Sheet"
        [boundsLabel]="'As at ' + asOfDate()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .bs-page {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .bs-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .bs-header h1 {
      margin: 0.15rem 0 0.1rem;
      font-size: 1.15rem;
      font-weight: 700;
    }

    .bs-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }

    .bs-pill-row {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      flex-wrap: wrap;
    }

    .bs-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }

    .bs-chip {
      background: rgba(76, 225, 189, 0.16);
      border: 1px solid #4ce1bd;
      color: #4ce1bd;
      border-radius: 4px;
      padding: 0.08rem 0.45rem;
      font-size: 0.7rem;
      font-weight: 600;
    }

    .bs-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .bs-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .bs-selection-bar {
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

    .bs-card {
      overflow: hidden;
    }

    .bs-two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
    }

    @media (max-width: 860px) {
      .bs-two-col {
        grid-template-columns: 1fr;
      }
    }

    .bs-col {
      display: flex;
      flex-direction: column;
      min-height: 240px;
    }

    .bs-col-left {
      border-right: 1px solid #cbd5e1;
    }

    .bs-col-head {
      padding: 0.55rem 0.95rem;
      background: #f1f5f9;
      border-bottom: 1px solid #cbd5e1;
      display: flex;
      justify-content: space-between;
      font-size: 0.74rem;
      font-weight: 700;
      color: #1e293b;
      text-transform: uppercase;
    }

    .amt-heads,
    .amt-pair {
      display: flex;
      align-items: center;
      gap: 1.15rem;
    }

    .muted-amt {
      color: #64748b;
      font-weight: 500;
    }

    .bs-list {
      list-style: none;
      margin: 0;
      padding: 0;
      flex: 1;
    }

    .bs-row {
      padding: 0.5rem 0.95rem;
      border-bottom: 1px solid #f1f5f9;
      cursor: pointer;
    }

    .bs-row-active {
      background: #e6f7f5;
      border-left: 3px solid #008d87;
    }

    .bs-row-checked {
      background: #fef9c3;
    }

    .bs-row-main {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: 0.86rem;
    }

    .expand-marker {
      display: inline-block;
      width: 0.95rem;
      color: #008d87;
      font-weight: 700;
    }

    .bs-sublist {
      list-style: none;
      margin: 0.35rem 0 0;
      padding-left: 1rem;
      border-left: 2px solid #cbd5e1;
    }

    .bs-subrow {
      padding: 0.22rem 0.35rem;
      display: flex;
      justify-content: space-between;
      font-size: 0.78rem;
      color: #475569;
      font-weight: 500;
      border-radius: 3px;
    }

    .bs-subrow-active {
      background: #006d68;
      color: #ffffff;
      font-weight: 600;
    }

    .bs-col-total {
      padding: 0.6rem 0.95rem;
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

    .bs-footer {
      padding: 0.65rem 1rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .nav-links {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      flex-wrap: wrap;
    }

    .diff-warn {
      color: #b91c1c;
      font-weight: 700;
      font-size: 0.8rem;
    }

    .hint-text {
      font-size: 0.75rem;
      color: #475569;
      font-weight: 500;
    }

    .date-dialog {
      width: min(380px, 92vw);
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
export class BalanceSheetComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly overlayFrameId = input<string | null>(null);
  readonly initialAsOfDate = input<string | null>(null);

  private readonly companyContext = inject(CompanyContextStore);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly destroyRef = inject(DestroyRef);

  readonly asOfDate = signal<string>(this.companyContext.periodTo());
  readonly format = signal<BalanceSheetFormat>('HORIZONTAL');
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);
  readonly roundingScale = signal<ReportRoundingScale>('UNITS');
  readonly detailedMode = signal<boolean>(false);
  readonly explodedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly comparativeColumns = signal<readonly BsComparativeColumn[]>([]);
  readonly autoColumnar = computed<boolean>(
    () => this.comparativeColumns().length > 0 || this.autoColumnModalOpen(),
  );
  readonly scaleFactor = signal<
    'DEFAULT' | 'HUNDREDS' | 'THOUSANDS' | 'LAKHS' | 'MILLIONS' | 'CRORES'
  >('DEFAULT');

  readonly loading = signal<boolean>(false);
  readonly report = signal<BalanceSheetReportDto | null>(null);
  readonly selectedKey = signal<string>('');
  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly hiddenBatches = signal<readonly (readonly string[])[]>([]);
  readonly removedKeys = computed<readonly string[]>(() => this.hiddenBatches().flat());

  readonly statusMessage = signal<string | null>(null);
  readonly dateModalOpen = signal<boolean>(false);
  readonly basisModalOpen = signal<boolean>(false);
  readonly columnModalOpen = signal<boolean>(false);
  readonly columnModalMode = signal<'ADD' | 'ALTER'>('ADD');
  readonly editingColumnSpec = signal<ComparativeColumnSpec | null>(null);
  readonly autoColumnModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);

  draftAsOf = '';
  private dateModalHandle: ActiveModalContextHandle | null = null;

  dateDialogHint(commandId: string, pairSpec: 'A/a' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'context.dateDialog',
      commandId,
      asciiPair(pairSpec),
    );
  }

  constructor() {
    effect(() => {
      const open = this.dateModalOpen();
      if (this.dateModalHandle) {
        this.dateModalHandle.close();
        this.dateModalHandle = null;
      }
      if (open) {
        this.dateModalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'context.dateDialog',
              locale: 'en-GB',
              commandId: 'context.applyDate',
              label: 'Apply',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Apply Balance Sheet As-of Date.',
              normalActivation: () => this.applyDate(),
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
              effect: 'Close Balance Sheet As-of Date dialog.',
              normalActivation: () => this.dateModalOpen.set(false),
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
  }));

  readonly visibleLiabilityLines = computed<readonly FinancialStatementLineDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedKeys());
    return filterStatementLinesExact(r.liabilityLines, 'L', hidden, this.companyContext.currencyScale());
  });

  readonly visibleAssetLines = computed<readonly FinancialStatementLineDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedKeys());
    return filterStatementLinesExact(r.assetLines, 'A', hidden, this.companyContext.currencyScale());
  });

  readonly effectiveTotals = computed(() => {
    const r = this.report();
    const scale = this.companyContext.currencyScale();
    if (!r) {
      const z = ExactDecimal.zero(scale).toWireString(scale);
      return { totalLiabilities: z, totalAssets: z, differenceAmount: z, isBalanced: true };
    }
    if (this.removedKeys().length === 0) {
      return {
        totalLiabilities: r.totalLiabilities,
        totalAssets: r.totalAssets,
        differenceAmount: r.differenceAmount,
        isBalanced: r.isBalanced,
      };
    }
    const liab = exactSumStrings(this.visibleLiabilityLines().map((l) => l.amount), scale);
    const ast = exactSumStrings(this.visibleAssetLines().map((l) => l.amount), scale);
    const liabDec = exactParseOrZero(liab, scale);
    const astDec = exactParseOrZero(ast, scale);
    const diff = liabDec.sub(astDec, scale).abs();
    return {
      totalLiabilities: liab,
      totalAssets: ast,
      differenceAmount: diff.toWireString(scale),
      isBalanced: liabDec.equals(astDec),
    };
  });

  readonly navigableLines = computed<
    readonly { readonly key: string; readonly side: 'L' | 'A'; readonly line: FinancialStatementLineDto }[]
  >(() => {
    const detailed = this.detailedMode();
    const exploded = this.explodedRowKeys();
    const out: { readonly key: string; readonly side: 'L' | 'A'; readonly line: FinancialStatementLineDto }[] = [];
    for (const line of this.visibleLiabilityLines()) {
      const key = 'L:' + line.id;
      out.push({ key, side: 'L', line });
      if ((detailed || exploded.has(key)) && line.children?.length) {
        for (const sub of line.children) {
          out.push({ key: key + ':' + sub.id, side: 'L', line: sub });
        }
      }
    }
    for (const line of this.visibleAssetLines()) {
      const key = 'A:' + line.id;
      out.push({ key, side: 'A', line });
      if ((detailed || exploded.has(key)) && line.children?.length) {
        for (const sub of line.children) {
          out.push({ key: key + ':' + sub.id, side: 'A', line: sub });
        }
      }
    }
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
      this.dateModalOpen() ||
      this.basisModalOpen() ||
      this.columnModalOpen() ||
      this.autoColumnModalOpen() ||
      this.outputModalOpen()
    );
  }

  ngOnInit(): void {
    const qp = this.route?.snapshot.queryParamMap;
    const asOfParam = this.initialAsOfDate() ?? qp?.get('asOfDate') ?? qp?.get('toDate');
    if (asOfParam) {
      this.asOfDate.set(asOfParam);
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
      this.shortcutRegistry.bindHandler('context.changeDate', 'REPORT', () => this.openDateModal(), enabled),
      this.shortcutRegistry.bindHandler('context.changePeriod', 'REPORT', () => this.openDateModal(), enabled),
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
          if (this.dateModalOpen()) {
            this.dateModalOpen.set(false);
            return true;
          }
          return false;
        },
        () => this.isActiveTopView() && this.anyModalOpen(),
      ),
    ];
    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      if (this.dateModalHandle) {
        this.dateModalHandle.close();
        this.dateModalHandle = null;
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
    // Only top-level parent keys (`L:<id>` / `A:<id>`) explode children
    const parts = cur.key.split(':');
    const parentKey = parts.length >= 2 ? `${parts[0]}:${parts[1]}` : cur.key;
    const next = new Set(this.explodedRowKeys());
    if (next.has(parentKey)) next.delete(parentKey);
    else next.add(parentKey);
    this.explodedRowKeys.set(next);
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
      id: `bs-cmp-${Date.now()}`,
      label: 'Comparative',
      fromDate: this.companyContext.periodFrom(),
      toDate: this.asOfDate(),
      asOfDate: this.asOfDate(),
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
      const fetched = await this.reportsService.getBalanceSheet(companyId, {
        asOfDate: spec.asOfDate,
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
      this.statusMessage.set(`Loaded live comparative Balance Sheet column: ${spec.label}.`);
    } catch {
      this.statusMessage.set(`Unable to load comparative period ${spec.label}.`);
    }
  }

  async onAutoColumnIntervalSelected(interval: AutoColumnInterval): Promise<void> {
    this.autoColumnModalOpen.set(false);
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const specs = generateAutoColumnPeriods(
      interval,
      this.companyContext.periodFrom(),
      this.asOfDate(),
      this.includeOptional(),
      this.includePostDated(),
    );
    try {
      const fetched = await Promise.all(
        specs.map(async (spec) => ({
          spec,
          report: await this.reportsService.getBalanceSheet(companyId, {
            asOfDate: spec.asOfDate,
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
    this.scaleFactor.set(next.roundingScale === 'UNITS' || next.roundingScale === 'ACTUAL' ? 'DEFAULT' : next.roundingScale);
    void this.reload();
  }

  async reload(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const data = await this.reportsService.getBalanceSheet(companyId, {
        asOfDate: this.asOfDate(),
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

  toggleFormat(): void {
    const next: BalanceSheetFormat = this.format() === 'HORIZONTAL' ? 'VERTICAL' : 'HORIZONTAL';
    this.format.set(next);
    void this.reload();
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

  openDateModal(): void {
    this.draftAsOf = this.asOfDate();
    this.dateModalOpen.set(true);
  }

  applyDate(): void {
    if (this.draftAsOf) {
      this.asOfDate.set(this.draftAsOf);
      this.dateModalOpen.set(false);
      void this.reload();
    }
  }

  drillLine(line: FinancialStatementLineDto): void {
    this.navStack.saveFrameState(this.overlayFrameId(), { selectedKey: this.selectedKey() });
    const lower = line.name.toLowerCase();
    if (line.lineType === 'PROFIT_LOSS' || lower.includes('profit & loss')) {
      this.navStack.push({
        title: 'Profit & Loss A/c',
        route: '/app/reports/pnl',
        params: { fromDate: this.companyContext.periodFrom(), toDate: this.asOfDate() },
      });
      return;
    }
    if (line.lineType === 'STOCK' || lower.includes('closing stock') || lower.includes('stock-in-hand')) {
      this.navStack.push({
        title: 'Stock Summary',
        route: '/app/reports/stock-summary',
        params: { toDate: this.asOfDate() },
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
          fromDate: this.companyContext.periodFrom(),
          toDate: this.asOfDate(),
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
        fromDate: this.companyContext.periodFrom(),
        toDate: this.asOfDate(),
      },
    });
  }

  private buildPdfPayload(): Record<string, unknown> {
    return {
      asOfDate: this.asOfDate(),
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
      'balance-sheet',
      this.buildPdfPayload(),
      `BalanceSheet_${this.asOfDate()}.pdf`,
    );
    this.statusMessage.set('Balance Sheet PDF opened for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'balance-sheet',
      this.buildPdfPayload(),
      `BalanceSheet_${this.asOfDate()}.pdf`,
    );
    this.statusMessage.set('Balance Sheet PDF generated cleanly.');
  }

  isNonZero(wire: string): boolean {
    const dec = ExactDecimal.tryParse(wire, 6, 'HALF_UP');
    return dec !== null && !dec.isZero();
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
    } else if (event.key === 'ArrowRight' && this.format() === 'HORIZONTAL') {
      const firstAsset = items.find((i) => i.side === 'A');
      if (firstAsset) {
        event.preventDefault();
        this.selectedKey.set(firstAsset.key);
      }
    } else if (event.key === 'ArrowLeft' && this.format() === 'HORIZONTAL') {
      const firstLiab = items.find((i) => i.side === 'L');
      if (firstLiab) {
        event.preventDefault();
        this.selectedKey.set(firstLiab.key);
      }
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
