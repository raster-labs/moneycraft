import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  HostListener,
  OnInit,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { isEditableTextElement } from '../../core/keyboard/collision-guard';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { BasisOfValuesModalComponent } from './report-analytics-modals.component';
import { ReportBasisSettings, exactSumStrings } from './report-analytics.models';
import {
  ScheduleIiiEntityFormat,
  ScheduleIiiLineDto,
  ScheduleIiiNoteDto,
  ScheduleIiiNoteItemDto,
  ScheduleIiiReportDto,
  ScheduleIiiRoundingScale,
  ScheduleIiiUnmappedLedgerDto,
} from './reports.models';
import { ReportsService } from './reports.service';

interface ScheduleIiiNavRow {
  readonly key: string;
  readonly kind: 'BS' | 'PNL' | 'NOTE_ITEM';
  readonly amount: string;
  readonly line?: ScheduleIiiLineDto;
  readonly note?: ScheduleIiiNoteDto;
  readonly noteItem?: ScheduleIiiNoteItemDto;
}

@Component({
  selector: 'mc-schedule-iii',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    CodeBadgeComponent,
    IndianCurrencyPipe,
    SemanticIconComponent,
    ReportOutputModalComponent,
    BasisOfValuesModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="s3-page">
      <header class="mc-card s3-header">
        <div>
          <div class="s3-pill-row">
            <span class="s3-pill">Statutory Financial Statements &bull; Companies Act 2013 / ICAI</span>
            @if (includeOptional()) {
              <span class="s3-chip">Incl. Optional</span>
            }
            @if (includePostDated()) {
              <span class="s3-chip">Incl. Post-Dated</span>
            }
          </div>
          <h1>
            MCA Schedule III —
            {{
              entityFormat() === 'DIVISION_I'
                ? 'Division I (Companies)'
                : 'Non-Corporate Entities (NCE)'
            }}
          </h1>
          <p class="s3-sub">
            As at <span class="mc-code">{{ asOfDate() }}</span>
            @if (comparativeAsOfDate()) {
              &bull; Comparative <span class="mc-code">{{ comparativeAsOfDate() }}</span>
            }
            &bull; Unit: <strong>{{ roundingScale() }}</strong> &bull; Enter = Note / Ledger Drill-Down &bull; Alt+E = Excel
          </p>
        </div>

        <div class="s3-controls">
          <label class="ctrl-field">
            <span>Format</span>
            <select
              class="mc-input"
              aria-label="Schedule III Entity Format"
              data-testid="s3-entity-format-select"
              [ngModel]="entityFormat()"
              (ngModelChange)="onFormatChange($event)"
            >
              <option value="DIVISION_I">Division I — Companies</option>
              <option value="NCE">ICAI — Non-Corporate Entities (NCE)</option>
            </select>
          </label>

          <label class="ctrl-field">
            <span>Rounding</span>
            <select
              class="mc-input"
              aria-label="Schedule III Rounding Scale"
              data-testid="s3-rounding-select"
              [ngModel]="roundingScale()"
              (ngModelChange)="onRoundingChange($event)"
            >
              <option value="ACTUAL">Actual (INR)</option>
              <option value="HUNDREDS">Hundreds</option>
              <option value="THOUSANDS">Thousands</option>
              <option value="LAKHS">Lakhs</option>
              <option value="CRORES">Crores</option>
            </select>
          </label>

          <label class="ctrl-field">
            <span>As at</span>
            <input
              type="date"
              class="mc-input"
              aria-label="Schedule III As Of Date"
              [ngModel]="asOfDate()"
              (ngModelChange)="asOfDate.set($event)"
            />
          </label>

          <label class="ctrl-field">
            <span>Prior Period</span>
            <input
              type="date"
              class="mc-input"
              aria-label="Schedule III Comparative Date"
              [ngModel]="comparativeAsOfDate()"
              (ngModelChange)="comparativeAsOfDate.set($event)"
            />
          </label>

          <button type="button" class="mc-btn mc-btn-secondary" (click)="reload()">
            <mc-icon name="refresh" [size]="16" />
            <span>Refresh</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="s3-basis-btn"
            (click)="basisModalOpen.set(true)"
          >
            Ctrl+B: Basis
          </button>
          @if (removedLineCodes().length > 0) {
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="s3-restore-line-btn"
              (click)="restoreLastRemovedLine()"
            >
              Restore Hidden ({{ removedLineCodes().length }}) &bull; Alt+U
            </button>
          }
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="s3-export-excel-btn"
            (click)="exportExcel()"
          >
            <mc-icon name="export" [size]="16" />
            <span>Excel (Alt+E)</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="s3-output-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="export" [size]="16" />
            <span>Output</span>
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="s3-print-pdf-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="print" [size]="16" />
            <span>Schedule III PDF (Ctrl+P)</span>
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="s3-banner" data-testid="s3-status-banner" role="status">{{ msg }}</div>
      }

      @if (selectedRowKeys().size > 0) {
        <div class="s3-selection-bar" data-testid="s3-selection-summary" role="status">
          <span>
            Selected <strong>{{ selectedRowKeys().size }}</strong> line(s) &bull; Current Sum:
            <strong class="mc-amount">{{ selectedSumAmount() | mcIndianCurrency }}</strong>
          </span>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="removeSelectedLine()">
            Hide Selected (Alt+R)
          </button>
        </div>
      }

      @if (report(); as r) {
        @if ((r.unmappedLedgers?.length ?? 0) > 0) {
          <section
            class="mc-card s3-unmapped-banner"
            role="alert"
            data-testid="s3-unmapped-banner"
          >
            <div class="unmapped-head">
              <div class="unmapped-title">
                <mc-icon name="warning" [size]="20" />
                <strong>
                  {{ r.unmappedLedgers!.length }} Unmapped Ledger(s) Detected — Fallback Schedule III
                  Classification Applied
                </strong>
              </div>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="s3-toggle-unmapped-btn"
                (click)="unmappedExpanded.set(!unmappedExpanded())"
              >
                {{ unmappedExpanded() ? 'Hide Details' : 'Inspect Unmapped Ledgers' }}
              </button>
            </div>
            @if (unmappedExpanded()) {
              <table class="mc-table s3-unmapped-table" data-testid="s3-unmapped-table">
                <thead>
                  <tr>
                    <th>Ledger Name</th>
                    <th>Account Group</th>
                    <th>Fallback Line</th>
                    <th class="num-col">Closing Balance</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  @for (u of r.unmappedLedgers!; track u.ledgerId) {
                    <tr>
                      <td><strong>{{ u.ledgerName }}</strong></td>
                      <td>{{ u.groupName }}</td>
                      <td><mc-code-badge [code]="u.fallbackLineCode" /></td>
                      <td class="mc-amount num-col">
                        {{ u.closingAmount | mcIndianCurrency }} {{ u.closingSide }}
                      </td>
                      <td>
                        <button
                          type="button"
                          class="mc-btn mc-btn-secondary"
                          [attr.data-testid]="'s3-unmapped-drill-' + u.ledgerId"
                          (click)="drillUnmappedLedger(u)"
                        >
                          Inspect Ledger
                        </button>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            }
          </section>
        }
      }

      @if (loading()) {
        <div class="mc-card state-box">Compiling MCA Schedule III Balance Sheet, P&amp;L &amp; Notes...</div>
      } @else if (report(); as r) {
        <!-- Part I: Balance Sheet -->
        <section class="mc-card part-card" data-testid="s3-part-i-bs">
          <header class="part-head">
            <h2>Part I — Balance Sheet ({{ roundingUnitLabel() }})</h2>
            @if (r.isBalanced) {
              <span class="mc-badge mc-badge-jade" data-testid="s3-balanced-badge">
                Equity &amp; Liabilities = Assets
              </span>
            }
          </header>
          <table class="mc-table">
            <thead>
              <tr>
                <th>Code</th>
                <th>Particulars</th>
                <th>Note No.</th>
                <th class="num-col">Current Reporting Period ({{ r.asOfDate }})</th>
                <th class="num-col">Previous Reporting Period ({{ r.comparativeAsOfDate ?? 'Prior' }})</th>
              </tr>
            </thead>
            <tbody>
              @for (line of visibleBsLines(); track line.lineCode + '-' + line.particulars) {
                <tr
                  class="s3-row"
                  [class.subtotal-row]="line.isSubtotal"
                  [class.s3-selected-row]="selectedLineCode() === 'BS:' + line.lineCode"
                  [class.s3-checked-row]="selectedRowKeys().has('BS:' + line.lineCode)"
                  [attr.data-testid]="'s3-bs-row-' + line.lineCode"
                  (click)="selectedLineCode.set('BS:' + line.lineCode)"
                  (dblclick)="drillScheduleLine(line)"
                >
                  <td><mc-code-badge [code]="line.lineCode" /></td>
                  <td>
                    <span [class.indent-1]="line.indentLevel === 1" [class.indent-2]="line.indentLevel >= 2">
                      @if (line.isSubtotal) {
                        <strong>{{ line.particulars }}</strong>
                      } @else {
                        {{ line.particulars }}
                      }
                    </span>
                  </td>
                  <td>
                    @if (line.noteNo) {
                      <button
                        type="button"
                        class="note-pill"
                        [attr.data-testid]="'s3-jump-note-' + line.noteNo"
                        (click)="toggleNote(line.noteNo); $event.stopPropagation()"
                      >
                        Note {{ line.noteNo }}
                      </button>
                    }
                  </td>
                  <td class="mc-amount num-col">{{ line.currentAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col muted-amt">
                    {{ line.comparativeAmount | mcIndianCurrency }}
                  </td>
                </tr>
              }
            </tbody>
            <tfoot>
              <tr class="grand-row">
                <td colspan="3"><strong>Total Equity &amp; Liabilities / Assets</strong></td>
                <td class="mc-amount num-col" data-testid="s3-total-equity-liab">
                  <strong>{{ effectiveTotals().totalEquityAndLiabilities | mcIndianCurrency }}</strong>
                </td>
                <td class="mc-amount num-col" data-testid="s3-total-assets">
                  <strong>{{ effectiveTotals().totalAssets | mcIndianCurrency }}</strong>
                </td>
              </tr>
            </tfoot>
          </table>
        </section>

        <!-- Part II: Statement of Profit and Loss -->
        <section class="mc-card part-card" data-testid="s3-part-ii-pnl">
          <header class="part-head">
            <h2>Part II — Statement of Profit and Loss ({{ roundingUnitLabel() }})</h2>
            <span class="mc-amount profit-pill" data-testid="s3-net-profit">
              Profit for Period: {{ effectiveTotals().netProfitForPeriod | mcIndianCurrency }}
            </span>
          </header>
          <table class="mc-table">
            <thead>
              <tr>
                <th>Code</th>
                <th>Particulars</th>
                <th>Note No.</th>
                <th class="num-col">Current Period</th>
                <th class="num-col">Previous Period</th>
              </tr>
            </thead>
            <tbody>
              @for (line of visiblePnlLines(); track line.lineCode + '-' + line.particulars) {
                <tr
                  class="s3-row"
                  [class.subtotal-row]="line.isSubtotal"
                  [class.s3-selected-row]="selectedLineCode() === 'PNL:' + line.lineCode"
                  [class.s3-checked-row]="selectedRowKeys().has('PNL:' + line.lineCode)"
                  [attr.data-testid]="'s3-pnl-row-' + line.lineCode"
                  (click)="selectedLineCode.set('PNL:' + line.lineCode)"
                  (dblclick)="drillScheduleLine(line)"
                >
                  <td><mc-code-badge [code]="line.lineCode" /></td>
                  <td>
                    @if (line.isSubtotal) {
                      <strong>{{ line.particulars }}</strong>
                    } @else {
                      {{ line.particulars }}
                    }
                  </td>
                  <td>
                    @if (line.noteNo) {
                      <button
                        type="button"
                        class="note-pill"
                        (click)="toggleNote(line.noteNo); $event.stopPropagation()"
                      >
                        Note {{ line.noteNo }}
                      </button>
                    }
                  </td>
                  <td class="mc-amount num-col">{{ line.currentAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col muted-amt">
                    {{ line.comparativeAmount | mcIndianCurrency }}
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </section>

        <!-- Expandable Notes to Accounts (Note 1..N) with Ledger/Group Drill-Down -->
        <section class="mc-card part-card" data-testid="s3-notes-section">
          <header class="part-head">
            <h2>Notes to Accounts (Note 1 .. {{ r.notes.length }})</h2>
            <button type="button" class="mc-btn" (click)="expandAllNotes()">
              Alt+F1: Expand / Collapse All Notes
            </button>
          </header>

          <div class="notes-stack">
            @for (note of r.notes; track note.noteNo) {
              <article class="note-card" [attr.data-testid]="'s3-note-card-' + note.noteNo">
                <button
                  type="button"
                  class="note-header-btn"
                  [attr.data-testid]="'s3-note-toggle-' + note.noteNo"
                  (click)="toggleNote(note.noteNo)"
                >
                  <div class="note-title-grp">
                    <span class="note-badge">Note {{ note.noteNo }}</span>
                    <strong>{{ note.title }}</strong>
                    @if (note.lineCode) {
                      <mc-code-badge [code]="note.lineCode" />
                    }
                  </div>
                  <div class="note-totals-grp">
                    <span class="mc-amount">{{ note.currentTotal | mcIndianCurrency }}</span>
                    <span class="chevron">{{ isNoteExpanded(note.noteNo) ? '▾' : '▸' }}</span>
                  </div>
                </button>

                @if (isNoteExpanded(note.noteNo)) {
                  <div class="note-body" [attr.data-testid]="'s3-note-body-' + note.noteNo">
                    <table class="mc-table">
                      <thead>
                        <tr>
                          <th>Ledger / Sub-Group Particulars</th>
                          <th class="num-col">Current Period</th>
                          <th class="num-col">Previous Period</th>
                        </tr>
                      </thead>
                      <tbody>
                        @for (it of note.items; track it.id + '-' + it.name) {
                          <tr
                            class="s3-row"
                            [class.s3-selected-row]="selectedLineCode() === 'NOTE:' + note.noteNo + ':' + it.id"
                            [attr.data-testid]="'s3-note-item-' + note.noteNo + '-' + it.id"
                            (click)="selectedLineCode.set('NOTE:' + note.noteNo + ':' + it.id)"
                            (dblclick)="drillNoteItem(note, it)"
                          >
                            <td>{{ it.name }}</td>
                            <td class="mc-amount num-col">{{ it.currentAmount | mcIndianCurrency }}</td>
                            <td class="mc-amount num-col muted-amt">
                              {{ it.comparativeAmount | mcIndianCurrency }}
                            </td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  </div>
                }
              </article>
            } @empty {
              <div class="mc-empty-records">No matching records</div>
            }
          </div>

          <footer class="s3-footer">
            <a routerLink="/app/reports/balance-sheet" class="mc-btn mc-btn-secondary">Balance Sheet</a>
            <a routerLink="/app/reports/pnl" class="mc-btn mc-btn-secondary">Profit &amp; Loss A/c</a>
            <a routerLink="/app/reports/trial-balance" class="mc-btn mc-btn-secondary">Trial Balance</a>
          </footer>
        </section>
      }

      <mc-basis-of-values-modal
        [open]="basisModalOpen()"
        reportTitle="MCA Schedule III"
        [settings]="currentBasisSettings()"
        (applied)="applyBasisSettings($event)"
        (closed)="basisModalOpen.set(false)"
      />

      <mc-report-output-modal
        [open]="outputModalOpen()"
        reportTitle="MCA Schedule III"
        [boundsLabel]="'As at ' + asOfDate()"
        [excelExportEnabled]="true"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (excelExportRequested)="exportExcel()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .s3-page {
      display: flex;
      flex-direction: column;
      gap: 0.8rem;
    }

    .s3-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .s3-header h1 {
      margin: 0.15rem 0 0.1rem;
      font-size: 1.12rem;
      font-weight: 700;
    }

    .s3-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }

    .s3-pill-row {
      display: flex;
      gap: 0.4rem;
      flex-wrap: wrap;
      align-items: center;
    }

    .s3-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }

    .s3-chip {
      background: rgba(76, 225, 189, 0.16);
      border: 1px solid #4ce1bd;
      color: #4ce1bd;
      border-radius: 4px;
      padding: 0.08rem 0.45rem;
      font-size: 0.7rem;
      font-weight: 600;
    }

    .s3-controls {
      display: flex;
      align-items: flex-end;
      flex-wrap: wrap;
      gap: 0.45rem;
    }

    .ctrl-field {
      display: flex;
      flex-direction: column;
      gap: 2px;
      font-size: 0.68rem;
      font-weight: 600;
      color: #cbd5e1;
    }

    .s3-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .s3-selection-bar {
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

    .s3-unmapped-banner {
      padding: 0.7rem 0.95rem;
      background: #fffbeb;
      border: 1px solid #f59e0b;
      color: #78350f;
      display: flex;
      flex-direction: column;
      gap: 0.6rem;
    }

    .unmapped-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .unmapped-title {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      font-size: 0.84rem;
    }

    .s3-unmapped-table {
      background: #ffffff;
      border-radius: 4px;
    }

    .state-box {
      padding: 2rem;
      text-align: center;
      color: #475569;
      font-weight: 500;
    }

    .part-card {
      overflow: hidden;
    }

    .part-head {
      padding: 0.65rem 1rem;
      background: #f6faf9;
      border-bottom: 1px solid #cbd5e1;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .part-head h2 {
      margin: 0;
      font-size: 0.92rem;
      font-weight: 700;
      color: #142f42;
    }

    .profit-pill {
      font-size: 0.84rem;
      font-weight: 700;
      color: #006d68;
    }

    .num-col {
      text-align: right;
    }

    .muted-amt {
      color: #64748b;
    }

    .s3-row {
      cursor: pointer;
    }

    .subtotal-row td {
      background: #f8fafc;
      font-weight: 700;
    }

    .grand-row td {
      background: #f6faf9;
      border-top: 2px solid #142f42;
    }

    .indent-1 {
      padding-left: 1rem;
    }

    .indent-2 {
      padding-left: 2rem;
    }

    .note-pill {
      background: #e6f7f5;
      border: 1px solid #008d87;
      color: #006d68;
      border-radius: 4px;
      padding: 0.1rem 0.45rem;
      font-size: 0.72rem;
      font-weight: 700;
      cursor: pointer;
    }

    .notes-stack {
      padding: 0.75rem 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
    }

    .note-card {
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      overflow: hidden;
    }

    .note-header-btn {
      width: 100%;
      padding: 0.55rem 0.85rem;
      background: #f8fafc;
      border: none;
      display: flex;
      justify-content: space-between;
      align-items: center;
      cursor: pointer;
      text-align: left;
    }

    .note-title-grp,
    .note-totals-grp {
      display: flex;
      align-items: center;
      gap: 0.55rem;
    }

    .note-badge {
      background: #142f42;
      color: #4ce1bd;
      border-radius: 4px;
      padding: 0.1rem 0.45rem;
      font-size: 0.72rem;
      font-weight: 700;
    }

    .chevron {
      font-weight: 700;
      color: #008d87;
    }

    .note-body {
      border-top: 1px solid #e2e8f0;
    }

    .s3-footer {
      padding: 0.65rem 1rem;
      border-top: 1px solid #e2e8f0;
      background: #f8fafc;
      display: flex;
      gap: 0.45rem;
    }

    .s3-selected-row td {
      background: #e6f7f5;
    }

    .s3-checked-row td {
      background: #fef9c3;
    }
  `,
})
export class ScheduleIiiComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly initialAsOfDate = input<string | null>(null);

  private readonly companyContext = inject(CompanyContextStore);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly destroyRef = inject(DestroyRef);

  readonly asOfDate = signal<string>(this.companyContext.periodTo());
  readonly comparativeAsOfDate = signal<string>('');
  readonly entityFormat = signal<ScheduleIiiEntityFormat>('DIVISION_I');
  readonly roundingScale = signal<ScheduleIiiRoundingScale>('ACTUAL');
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);

  readonly loading = signal<boolean>(false);
  readonly report = signal<ScheduleIiiReportDto | null>(null);
  readonly expandedNotes = signal<ReadonlySet<string>>(new Set());
  readonly unmappedExpanded = signal<boolean>(false);
  readonly statusMessage = signal<string | null>(null);
  readonly basisModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);
  readonly selectedLineCode = signal<string>('');
  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly hiddenBatches = signal<readonly (readonly string[])[]>([]);
  readonly removedLineCodes = computed<readonly string[]>(() => this.hiddenBatches().flat());

  readonly currentBasisSettings = computed<ReportBasisSettings>(() => ({
    includeOptional: this.includeOptional(),
    includePostDated: this.includePostDated(),
    roundingScale: this.roundingScale(),
  }));

  readonly visibleBsLines = computed(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedLineCodes());
    return r.balanceSheetLines.filter((l) => !hidden.has('BS:' + l.lineCode));
  });

  readonly visiblePnlLines = computed(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = new Set(this.removedLineCodes());
    return r.statementOfPnlLines.filter((l) => !hidden.has('PNL:' + l.lineCode));
  });

  readonly effectiveTotals = computed(() => {
    const r = this.report();
    const scale = this.companyContext.currencyScale();
    if (!r) {
      return {
        totalEquityAndLiabilities: '0.00',
        totalAssets: '0.00',
        netProfitForPeriod: '0.00',
      };
    }
    if (this.removedLineCodes().length === 0) {
      return {
        totalEquityAndLiabilities: r.totalEquityAndLiabilities,
        totalAssets: r.totalAssets,
        netProfitForPeriod: r.netProfitForPeriod,
      };
    }
    const nonSubBs = this.visibleBsLines().filter((l) => !l.isSubtotal);
    const liabLines = nonSubBs.filter(
      (l) =>
        (l.section ?? '').toUpperCase().includes('EQUITY') ||
        (l.section ?? '').toUpperCase().includes('LIAB') ||
        l.lineCode.startsWith('BS.I'),
    );
    const assetLines = nonSubBs.filter((l) => !liabLines.includes(l));
    const pnlLines = this.visiblePnlLines().filter((l) => !l.isSubtotal);
    return {
      totalEquityAndLiabilities: exactSumStrings(liabLines.map((l) => l.currentAmount), scale),
      totalAssets: exactSumStrings(assetLines.map((l) => l.currentAmount), scale),
      netProfitForPeriod:
        pnlLines.length > 0
          ? exactSumStrings(pnlLines.map((l) => l.currentAmount), scale)
          : r.netProfitForPeriod,
    };
  });

  readonly navigableRows = computed<readonly ScheduleIiiNavRow[]>(() => {
    const out: ScheduleIiiNavRow[] = [];
    for (const line of this.visibleBsLines()) {
      out.push({ key: 'BS:' + line.lineCode, kind: 'BS', amount: line.currentAmount, line });
    }
    for (const line of this.visiblePnlLines()) {
      out.push({ key: 'PNL:' + line.lineCode, kind: 'PNL', amount: line.currentAmount, line });
    }
    const expanded = this.expandedNotes();
    for (const note of this.report()?.notes ?? []) {
      if (expanded.has(note.noteNo)) {
        for (const it of note.items) {
          out.push({
            key: `NOTE:${note.noteNo}:${it.id}`,
            kind: 'NOTE_ITEM',
            amount: it.currentAmount,
            note,
            noteItem: it,
          });
        }
      }
    }
    return out;
  });

  readonly selectedSumAmount = computed<string>(() => {
    const sel = this.selectedRowKeys();
    const scale = this.companyContext.currencyScale();
    const rows = this.navigableRows().filter((r) => sel.has(r.key));
    return exactSumStrings(rows.map((r) => r.amount), scale);
  });

  private isActiveTopView(): boolean {
    return this.embeddedOverlay() || !this.navStack.hasOverlays();
  }

  private anyModalOpen(): boolean {
    return this.basisModalOpen() || this.outputModalOpen();
  }

  ngOnInit(): void {
    const qp = this.route?.snapshot.queryParamMap;
    const asOfParam = this.initialAsOfDate() ?? qp?.get('asOfDate');
    if (asOfParam) this.asOfDate.set(asOfParam);

    const fyStart = this.companyContext.activeCompany()?.financialYearFrom ?? '2025-04-01';
    const yr = Number(fyStart.slice(0, 4));
    if (Number.isFinite(yr) && yr > 1970) {
      this.comparativeAsOfDate.set(`${yr}-03-31`);
    }

    const enabled = (): boolean => this.isActiveTopView() && !this.anyModalOpen();
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        'REPORT',
        () => this.expandAllNotes(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.basisOfValues',
        'REPORT',
        () => this.basisModalOpen.set(true),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.export',
        'REPORT',
        () => void this.exportExcel(),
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
          return false;
        },
        () => this.isActiveTopView() && this.anyModalOpen(),
      ),
    ];
    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
    });

    void this.reload();
  }

  toggleSelectFocusedRow(): void {
    const rows = this.navigableRows().filter((r) => r.kind !== 'NOTE_ITEM');
    if (rows.length === 0) return;
    const idx = Math.max(0, rows.findIndex((r) => r.key === this.selectedLineCode()));
    const key = rows[idx].key;
    const next = new Set(this.selectedRowKeys());
    if (next.has(key)) next.delete(key);
    else next.add(key);
    this.selectedRowKeys.set(next);
    if (idx < rows.length - 1) this.selectedLineCode.set(rows[idx + 1].key);
  }

  toggleSelectAllRows(): void {
    const rows = this.navigableRows().filter((r) => r.kind !== 'NOTE_ITEM');
    if (this.selectedRowKeys().size === rows.length && rows.length > 0) {
      this.selectedRowKeys.set(new Set());
    } else {
      this.selectedRowKeys.set(new Set(rows.map((r) => r.key)));
    }
  }

  removeSelectedLine(): void {
    const allCodes = [
      ...this.visibleBsLines().map((l) => 'BS:' + l.lineCode),
      ...this.visiblePnlLines().map((l) => 'PNL:' + l.lineCode),
    ];
    if (allCodes.length === 0) return;
    const selected = Array.from(this.selectedRowKeys()).filter((k) => allCodes.includes(k));
    const batch =
      selected.length > 0
        ? selected
        : [
            this.selectedLineCode() && allCodes.includes(this.selectedLineCode())
              ? this.selectedLineCode()
              : allCodes[0],
          ];
    this.hiddenBatches.set([...this.hiddenBatches(), batch]);
    this.selectedRowKeys.set(new Set());
    const next = [
      ...this.visibleBsLines().map((l) => 'BS:' + l.lineCode),
      ...this.visiblePnlLines().map((l) => 'PNL:' + l.lineCode),
    ][0];
    this.selectedLineCode.set(next ?? '');
  }

  restoreLastRemovedLine(): void {
    const stack = this.hiddenBatches();
    if (stack.length === 0) return;
    this.hiddenBatches.set(stack.slice(0, -1));
  }

  restoreAllRemovedLines(): void {
    this.hiddenBatches.set([]);
  }

  applyBasisSettings(next: ReportBasisSettings): void {
    this.basisModalOpen.set(false);
    this.includeOptional.set(next.includeOptional);
    this.includePostDated.set(next.includePostDated);
    this.roundingScale.set(
      next.roundingScale === 'UNITS' ? 'ACTUAL' : (next.roundingScale as ScheduleIiiRoundingScale),
    );
    void this.reload();
  }

  roundingUnitLabel(): string {
    switch (this.roundingScale()) {
      case 'HUNDREDS':
        return 'INR in Hundreds';
      case 'THOUSANDS':
        return 'INR in Thousands';
      case 'LAKHS':
        return 'INR in Lakhs';
      case 'CRORES':
        return 'INR in Crores';
      default:
        return 'INR Actual';
    }
  }

  onFormatChange(next: ScheduleIiiEntityFormat): void {
    this.entityFormat.set(next);
    void this.reload();
  }

  onRoundingChange(next: ScheduleIiiRoundingScale): void {
    this.roundingScale.set(next);
    void this.reload();
  }

  async reload(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const data = await this.reportsService.getScheduleIii(companyId, {
        asOfDate: this.asOfDate(),
        comparativeAsOfDate: this.comparativeAsOfDate() || null,
        entityFormat: this.entityFormat(),
        roundingScale: this.roundingScale(),
        includeOptional: this.includeOptional(),
        includePostDated: this.includePostDated(),
      });
      this.report.set(data);
      this.hiddenBatches.set([]);
      this.selectedRowKeys.set(new Set());
      if (data.notes.length > 0 && this.expandedNotes().size === 0) {
        this.expandedNotes.set(new Set([data.notes[0].noteNo]));
      }
      if (!this.selectedLineCode() && data.balanceSheetLines.length > 0) {
        this.selectedLineCode.set('BS:' + data.balanceSheetLines[0].lineCode);
      }
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  isNoteExpanded(noteNo: string): boolean {
    return this.expandedNotes().has(noteNo);
  }

  toggleNote(noteNo: string): void {
    const next = new Set(this.expandedNotes());
    if (next.has(noteNo)) {
      next.delete(noteNo);
    } else {
      next.add(noteNo);
    }
    this.expandedNotes.set(next);
  }

  expandAllNotes(): void {
    const r = this.report();
    if (!r) return;
    if (this.expandedNotes().size === r.notes.length) {
      this.expandedNotes.set(new Set());
    } else {
      this.expandedNotes.set(new Set(r.notes.map((n) => n.noteNo)));
    }
  }

  drillScheduleLine(line: ScheduleIiiLineDto): void {
    const r = this.report();
    if (!r) return;
    const matchedNote = r.notes.find(
      (n) => (line.noteNo && n.noteNo === line.noteNo) || n.lineCode === line.lineCode,
    );
    if (matchedNote) {
      if (!this.isNoteExpanded(matchedNote.noteNo)) {
        this.toggleNote(matchedNote.noteNo);
      }
      if (matchedNote.items.length > 0) {
        this.selectedLineCode.set(`NOTE:${matchedNote.noteNo}:${matchedNote.items[0].id}`);
        return;
      }
      if (matchedNote.ledgerIds && matchedNote.ledgerIds.length > 0) {
        this.navStack.push({
          title: `Note ${matchedNote.noteNo}: ${matchedNote.title}`,
          route: '/app/reports/account-books',
          params: {
            bookType: 'LEDGER_VOUCHERS',
            ledgerId: matchedNote.ledgerIds[0],
            ledgerName: matchedNote.title,
            view: 'MONTHLY',
            fromDate: this.companyContext.periodFrom(),
            toDate: this.asOfDate(),
          },
        });
      }
    }
  }

  drillNoteItem(note: ScheduleIiiNoteDto, item: ScheduleIiiNoteItemDto): void {
    const entityType = (item.entityType ?? '').toUpperCase();
    if (item.groupId && entityType === 'GROUP') {
      this.navStack.push({
        title: `Group Summary: ${item.name}`,
        route: '/app/reports/trial-balance',
        params: {
          groupId: item.groupId,
          groupName: item.name,
          fromDate: this.companyContext.periodFrom(),
          toDate: this.asOfDate(),
        },
      });
      return;
    }
    const resolvedLedgerId = item.ledgerId ?? note.ledgerIds?.[0] ?? item.id;
    if (resolvedLedgerId) {
      this.navStack.push({
        title: `Ledger Monthly Summary: ${item.name}`,
        route: '/app/reports/account-books',
        params: {
          bookType: 'LEDGER_VOUCHERS',
          ledgerId: resolvedLedgerId,
          ledgerName: item.name,
          view: 'MONTHLY',
          fromDate: this.companyContext.periodFrom(),
          toDate: this.asOfDate(),
        },
      });
      return;
    }
    if (item.groupId) {
      this.navStack.push({
        title: `Group Summary: ${item.name}`,
        route: '/app/reports/trial-balance',
        params: {
          groupId: item.groupId,
          groupName: item.name,
          fromDate: this.companyContext.periodFrom(),
          toDate: this.asOfDate(),
        },
      });
    }
  }

  drillUnmappedLedger(u: ScheduleIiiUnmappedLedgerDto): void {
    this.navStack.push({
      title: `Ledger Vouchers: ${u.ledgerName}`,
      route: '/app/reports/account-books',
      params: {
        bookType: 'LEDGER_VOUCHERS',
        ledgerId: u.ledgerId,
        ledgerName: u.ledgerName,
        view: 'MONTHLY',
        fromDate: this.companyContext.periodFrom(),
        toDate: this.asOfDate(),
      },
    });
  }

  private buildPdfPayload(): Record<string, unknown> {
    return {
      asOfDate: this.asOfDate(),
      comparativeAsOfDate: this.comparativeAsOfDate() || null,
      entityFormat: this.entityFormat(),
      roundingScale: this.roundingScale(),
      includeOptional: this.includeOptional(),
      includePostDated: this.includePostDated(),
    };
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'schedule-iii',
      this.buildPdfPayload(),
      `ScheduleIII_${this.entityFormat()}_${this.asOfDate()}.pdf`,
    );
    this.statusMessage.set('MCA Schedule III PDF opened for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'schedule-iii',
      this.buildPdfPayload(),
      `ScheduleIII_${this.entityFormat()}_${this.asOfDate()}.pdf`,
    );
    this.statusMessage.set('MCA Schedule III PDF generated cleanly.');
  }

  async exportExcel(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportScheduleIiiExcel(
      companyId,
      {
        fromDate: this.companyContext.periodFrom(),
        toDate: this.asOfDate(),
        asOfDate: this.asOfDate(),
        comparativeAsOfDate: this.comparativeAsOfDate() || null,
        entityFormat: this.entityFormat(),
        roundingScale: this.roundingScale(),
        includeOptional: this.includeOptional(),
        includePostDated: this.includePostDated(),
      },
      `schedule-iii-${this.asOfDate()}.xlsx`,
    );
    this.statusMessage.set('MCA Schedule III Excel (.xlsx) workbook exported cleanly.');
  }

  @HostListener('document:keydown', ['$event'])
  onKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen() || isEditableTextElement(event.target) || !this.isActiveTopView()) {
      return;
    }
    if (event.altKey || event.ctrlKey || event.metaKey) return;

    const rows = this.navigableRows();
    if (rows.length === 0) return;

    const idx = Math.max(0, rows.findIndex((r) => r.key === this.selectedLineCode()));
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedLineCode.set(rows[(idx + 1) % rows.length].key);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedLineCode.set(rows[(idx - 1 + rows.length) % rows.length].key);
    } else if (event.key === 'Home') {
      event.preventDefault();
      this.selectedLineCode.set(rows[0].key);
    } else if (event.key === 'End') {
      event.preventDefault();
      this.selectedLineCode.set(rows[rows.length - 1].key);
    } else if (event.key === 'Enter') {
      const current = rows[idx];
      if (!current) return;
      event.preventDefault();
      if (current.kind === 'NOTE_ITEM' && current.note && current.noteItem) {
        this.drillNoteItem(current.note, current.noteItem);
      } else if (current.line) {
        this.drillScheduleLine(current.line);
      }
    }
  }
}
