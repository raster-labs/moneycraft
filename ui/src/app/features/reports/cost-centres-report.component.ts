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
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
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
import { ChartOfAccountsStore } from '../masters/chart-of-accounts.store';
import {
  BasisOfValuesModalComponent,
  SwitchTargetModalComponent,
} from './report-analytics-modals.component';
import {
  ReportBasisSettings,
  SwitchTargetOption,
  exactParseOrZero,
  exactSumStrings,
  scaleDisplayWire,
} from './report-analytics.models';
import {
  CostCentreReportDto,
  CostCentreReportRowDto,
  CostCentreViewMode,
  CostCentreVoucherRowDto,
  ReportRoundingScale,
} from './reports.models';
import { ReportsService } from './reports.service';

interface CostCentreDrillStep {
  readonly view: CostCentreViewMode;
  readonly categoryId: string | null;
  readonly costCentreId: string | null;
  readonly ledgerId: string | null;
  readonly groupId: string | null;
  readonly label: string;
  readonly priorSelectedIndex: number;
}

const VIEW_TABS: readonly { readonly id: CostCentreViewMode; readonly label: string }[] = [
  { id: 'CATEGORY_SUMMARY', label: 'Category Summary' },
  { id: 'COST_CENTRE_BREAKUP', label: 'Cost Centre Break-up' },
  { id: 'LEDGER_BREAKUP', label: 'Ledger Break-up' },
  { id: 'GROUP_BREAKUP', label: 'Group Break-up' },
];

@Component({
  selector: 'mc-cost-centres-report',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    CodeBadgeComponent,
    IndianCurrencyPipe,
    SemanticIconComponent,
    ReportOutputModalComponent,
    BasisOfValuesModalComponent,
    SwitchTargetModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="cc-page" data-testid="cost-centres-report-page">
      <header class="mc-card cc-header">
        <div>
          <div class="cc-pill-row">
            <span class="cc-pill">Statements of Accounts &bull; Cost Centres Analytics</span>
            @if (drillStack().length > 0) {
              <span class="cc-chip" data-testid="cc-drill-chip">
                {{ drillStack()[drillStack().length - 1].label }} (Esc = Up)
              </span>
            }
            @if (includeOptional()) {
              <span class="cc-chip">Incl. Optional</span>
            }
            @if (includePostDated()) {
              <span class="cc-chip">Incl. Post-Dated</span>
            }
            @if (roundingScale() !== 'UNITS') {
              <span class="cc-chip">Scale: {{ roundingScale() }}</span>
            }
          </div>
          <h1>{{ report()?.title || 'Cost Centres Summary' }}</h1>
          <p class="cc-sub">
            Period <span class="mc-code">{{ fromDate() }}</span> to
            <span class="mc-code">{{ toDate() }}</span> &bull; Enter = Drill Down &bull; F4 = Switch
            Target &bull; Ctrl+B = Basis &bull; Ctrl+P = Print/PDF
          </p>
        </div>

        <div class="cc-actions">
          @for (tab of viewTabs; track tab.id) {
            <button
              type="button"
              class="mc-btn"
              [class.mc-btn-primary]="activeView() === tab.id"
              [attr.data-testid]="'cc-view-' + tab.id"
              (click)="switchView(tab.id)"
            >
              {{ tab.label }}
            </button>
          }
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="cc-detailed-btn"
            (click)="detailedMode.set(!detailedMode())"
          >
            Alt+F1: {{ detailedMode() ? 'Condensed' : 'Detailed' }}
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="cc-switch-target-btn"
            (click)="openSwitchTargetModal()"
          >
            F4: Switch
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="cc-basis-btn"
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
              data-testid="cc-restore-line-btn"
              (click)="restoreLastHiddenBatch()"
            >
              Restore ({{ totalHiddenCount() }}) &bull; Alt+U
            </button>
          }
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="cc-output-btn"
            (click)="outputModalOpen.set(true)"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print / PDF (Ctrl+P)</span>
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="cc-banner" data-testid="cc-status-banner" role="status">{{ msg }}</div>
      }

      @if (selectedRowKeys().size > 0) {
        <div class="cc-selection-bar" data-testid="cc-selection-summary" role="status">
          <span>
            Selected <strong>{{ selectedRowKeys().size }}</strong> row(s) &bull; Debit:
            <strong class="mc-amount">{{ selectedSummary().debit | mcIndianCurrency }}</strong>
            &bull; Credit:
            <strong class="mc-amount">{{ selectedSummary().credit | mcIndianCurrency }}</strong>
          </span>
          <button type="button" class="mc-btn mc-btn-secondary" (click)="hideSelectedOrFocused()">
            Hide Selected (Alt+R)
          </button>
        </div>
      }

      @if (loading()) {
        <div class="mc-card state-box">Aggregating Cost Centre allocations...</div>
      } @else if (report(); as r) {
        <section class="mc-card cc-card">
          <div class="table-scroll">
            <table class="mc-table" data-testid="cost-centres-table">
              <thead>
                <tr>
                  <th>Particulars</th>
                  <th>Type</th>
                  <th class="num-col">Vouchers</th>
                  <th class="num-col">Debit</th>
                  <th class="num-col">Credit</th>
                  <th class="num-col">Closing Balance</th>
                </tr>
              </thead>
              <tbody>
                @for (row of displayRows(); track rowKey(row); let idx = $index) {
                  <tr
                    class="cc-row"
                    [class.cc-row-active]="selectedIndex() === idx"
                    [class.cc-row-checked]="selectedRowKeys().has(rowKey(row))"
                    [attr.data-testid]="'cc-row-' + row.entityId"
                    (click)="selectedIndex.set(idx)"
                    (dblclick)="drillIntoRow(row)"
                  >
                    <td>
                      <span
                        [class.indent-1]="row.depthLevel === 1"
                        [class.indent-2]="row.depthLevel >= 2"
                      >
                        @if (row.children.length > 0) {
                          <span class="expand-marker">
                            {{ isRowExpanded(rowKey(row)) ? '▾' : '▸' }}
                          </span>
                        }
                        <strong>{{ row.name }}</strong>
                      </span>
                    </td>
                    <td><span class="type-tag">{{ row.rowType }}</span></td>
                    <td class="mc-amount num-col">{{ row.voucherCount }}</td>
                    <td class="mc-amount num-col">
                      {{ scaleAmount(row.debitTotal) | mcIndianCurrency }}
                    </td>
                    <td class="mc-amount num-col">
                      {{ scaleAmount(row.creditTotal) | mcIndianCurrency }}
                    </td>
                    <td class="mc-amount num-col">
                      <strong>{{ scaleAmount(row.closingBalance) | mcIndianCurrency }}</strong>
                      <span class="side-pill">{{ row.closingSide }}</span>
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="6" class="mc-empty-records">No cost centre allocations in period</td>
                  </tr>
                }
              </tbody>
              <tfoot>
                <tr class="grand-row">
                  <td colspan="3"><strong>Grand Total</strong></td>
                  <td class="mc-amount num-col" data-testid="cc-total-debit">
                    <strong>{{ scaleAmount(effectiveTotals().debit) | mcIndianCurrency }}</strong>
                  </td>
                  <td class="mc-amount num-col" data-testid="cc-total-credit">
                    <strong>{{ scaleAmount(effectiveTotals().credit) | mcIndianCurrency }}</strong>
                  </td>
                  <td class="mc-amount num-col" data-testid="cc-net-balance">
                    <strong>{{ scaleAmount(effectiveTotals().net) | mcIndianCurrency }}</strong>
                    <span class="side-pill">{{ effectiveTotals().netSide }}</span>
                  </td>
                </tr>
              </tfoot>
            </table>
          </div>
        </section>

        @if (r.voucherRows.length > 0) {
          <section class="mc-card cc-card" data-testid="cc-vouchers-section">
            <header class="sub-head">
              <h2>Cost Centre Allocation Vouchers ({{ r.voucherRows.length }})</h2>
            </header>
            <div class="table-scroll">
              <table class="mc-table">
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Vch Type</th>
                    <th>Vch No.</th>
                    <th>Ledger</th>
                    <th>Cost Centre</th>
                    <th class="num-col">Amount</th>
                  </tr>
                </thead>
                <tbody>
                  @for (v of r.voucherRows; track v.voucherId + '-' + v.costCentreId) {
                    <tr
                      class="cc-row"
                      [attr.data-testid]="'cc-vch-' + v.voucherId"
                      (dblclick)="openVoucher(v)"
                    >
                      <td class="mc-code">{{ v.voucherDate }}</td>
                      <td>{{ v.voucherTypeName }}</td>
                      <td><mc-code-badge [code]="v.voucherNumber" /></td>
                      <td>{{ v.ledgerName }}</td>
                      <td>{{ v.costCentreName ?? '—' }}</td>
                      <td class="mc-amount num-col">
                        <strong>{{ scaleAmount(v.amount) | mcIndianCurrency }}</strong>
                        <span class="side-pill">{{ v.side }}</span>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        }

        <footer class="mc-card cc-footer">
          <div class="nav-links">
            @if (drillStack().length > 0) {
              <button type="button" class="mc-btn" (click)="popDrillStep()">
                &#x2190; Up One Level (Esc)
              </button>
            }
            <a routerLink="/app/reports/trial-balance" class="mc-btn">Trial Balance</a>
            <a routerLink="/app/reports/pnl" class="mc-btn">Profit &amp; Loss A/c</a>
            <a routerLink="/app/masters/cost-centres" class="mc-btn">Cost Centre Masters</a>
          </div>
          <span class="hint-text">
            Shift+Enter = Explode Focused &bull; Space = Select &bull; Alt+R / Alt+U / Ctrl+U = Hide/Restore
          </span>
        </footer>
      }

      @if (periodModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Cost Centres Period"
          (keydown.escape)="periodModalOpen.set(false)"
        >
          <form class="mc-modal-dialog period-dialog" (ngSubmit)="applyPeriod()">
            <div class="mc-modal-header">
              <span>Cost Centres Period (F2)</span>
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
        reportTitle="Cost Centres Report"
        [settings]="currentBasisSettings()"
        (applied)="applyBasisSettings($event)"
        (closed)="basisModalOpen.set(false)"
      />

      <mc-switch-target-modal
        [open]="switchTargetModalOpen()"
        title="Switch Cost Centre / Ledger / Group"
        [options]="switchTargetOptions()"
        (selected)="onSwitchTargetSelected($event)"
        (closed)="switchTargetModalOpen.set(false)"
      />

      <mc-report-output-modal
        [open]="outputModalOpen()"
        [reportTitle]="report()?.title || 'Cost Centres Summary'"
        [boundsLabel]="fromDate() + ' to ' + toDate()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .cc-page {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }
    .cc-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.75rem;
    }
    .cc-header h1 {
      margin: 0.15rem 0 0.1rem;
      font-size: 1.12rem;
      font-weight: 700;
    }
    .cc-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }
    .cc-pill-row {
      display: flex;
      gap: 0.4rem;
      flex-wrap: wrap;
      align-items: center;
    }
    .cc-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }
    .cc-chip {
      background: rgba(76, 225, 189, 0.16);
      border: 1px solid #4ce1bd;
      color: #4ce1bd;
      border-radius: 4px;
      padding: 0.08rem 0.45rem;
      font-size: 0.7rem;
      font-weight: 600;
    }
    .cc-actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.38rem;
    }
    .cc-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }
    .cc-selection-bar {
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
    }
    .cc-card {
      overflow: hidden;
    }
    .sub-head {
      padding: 0.55rem 0.95rem;
      background: #f6faf9;
      border-bottom: 1px solid #cbd5e1;
    }
    .sub-head h2 {
      margin: 0;
      font-size: 0.88rem;
      font-weight: 700;
      color: #142f42;
    }
    .table-scroll {
      overflow-x: auto;
    }
    .num-col {
      text-align: right;
    }
    .cc-row {
      cursor: pointer;
    }
    .cc-row-active {
      background: #e6f7f5;
      outline: 2px solid #008d87;
      outline-offset: -2px;
    }
    .cc-row-checked td {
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
    .side-pill {
      margin-left: 0.3rem;
      font-size: 0.7rem;
      font-weight: 700;
      color: #006d68;
    }
    .grand-row td {
      background: #f6faf9;
      border-top: 2px solid #142f42;
    }
    .cc-footer {
      padding: 0.65rem 1rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
    }
    .nav-links {
      display: flex;
      gap: 0.4rem;
      flex-wrap: wrap;
    }
    .hint-text {
      font-size: 0.75rem;
      color: #475569;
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
export class CostCentresReportComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly overlayFrameId = input<string | null>(null);
  readonly initialView = input<CostCentreViewMode | null>(null);
  readonly initialCategoryId = input<string | null>(null);
  readonly initialCostCentreId = input<string | null>(null);
  readonly initialLedgerId = input<string | null>(null);
  readonly initialGroupId = input<string | null>(null);
  readonly initialFromDate = input<string | null>(null);
  readonly initialToDate = input<string | null>(null);

  private readonly companyContext = inject(CompanyContextStore);
  private readonly coaStore = inject(ChartOfAccountsStore);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly viewTabs = VIEW_TABS;

  readonly activeView = signal<CostCentreViewMode>('CATEGORY_SUMMARY');
  readonly categoryId = signal<string | null>(null);
  readonly costCentreId = signal<string | null>(null);
  readonly ledgerId = signal<string | null>(null);
  readonly groupId = signal<string | null>(null);
  readonly fromDate = signal<string>(this.companyContext.periodFrom());
  readonly toDate = signal<string>(this.companyContext.periodTo());
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);
  readonly roundingScale = signal<ReportRoundingScale>('UNITS');
  readonly detailedMode = signal<boolean>(false);
  readonly explodedRowKeys = signal<ReadonlySet<string>>(new Set());

  readonly loading = signal<boolean>(false);
  readonly report = signal<CostCentreReportDto | null>(null);
  readonly selectedIndex = signal<number>(0);
  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly hiddenBatches = signal<readonly (readonly string[])[]>([]);
  readonly drillStack = signal<readonly CostCentreDrillStep[]>([]);
  readonly statusMessage = signal<string | null>(null);

  readonly periodModalOpen = signal<boolean>(false);
  readonly basisModalOpen = signal<boolean>(false);
  readonly switchTargetModalOpen = signal<boolean>(false);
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

  readonly totalHiddenCount = computed<number>(() => this.hiddenKeySet().size);

  readonly currentBasisSettings = computed<ReportBasisSettings>(() => ({
    includeOptional: this.includeOptional(),
    includePostDated: this.includePostDated(),
    roundingScale: this.roundingScale(),
  }));

  readonly displayRows = computed<readonly CostCentreReportRowDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = this.hiddenKeySet();
    const detailed = this.detailedMode();
    const exploded = this.explodedRowKeys();
    const out: CostCentreReportRowDto[] = [];
    const walk = (nodes: readonly CostCentreReportRowDto[], depth: number): void => {
      for (const node of nodes) {
        const key = this.rowKey(node);
        if (hidden.has(key)) continue;
        out.push({ ...node, depthLevel: depth });
        if (node.children.length > 0 && (detailed || exploded.has(key))) {
          walk(node.children, depth + 1);
        }
      }
    };
    walk(r.rows, 0);
    return out;
  });

  readonly effectiveTotals = computed(() => {
    const r = this.report();
    const scale = this.companyContext.currencyScale();
    if (!r) {
      const zero = ExactDecimal.zero(scale).toWireString(scale);
      return { debit: zero, credit: zero, net: zero, netSide: 'DR' };
    }
    if (this.hiddenKeySet().size === 0) {
      return {
        debit: r.totalDebit,
        credit: r.totalCredit,
        net: r.netBalance,
        netSide: r.netSide,
      };
    }
    const topVisible = this.displayRows().filter((row) => row.depthLevel === 0);
    const dr = exactSumStrings(topVisible.map((row) => row.debitTotal), scale);
    const cr = exactSumStrings(topVisible.map((row) => row.creditTotal), scale);
    const drDec = exactParseOrZero(dr, scale);
    const crDec = exactParseOrZero(cr, scale);
    const diff = drDec.sub(crDec, scale);
    return {
      debit: dr,
      credit: cr,
      net: diff.abs().toWireString(scale),
      netSide: diff.isNegative() ? 'CR' : 'DR',
    };
  });

  readonly selectedSummary = computed(() => {
    const scale = this.companyContext.currencyScale();
    const sel = this.selectedRowKeys();
    const rows = this.displayRows().filter((r) => sel.has(this.rowKey(r)));
    return {
      debit: exactSumStrings(rows.map((r) => r.debitTotal), scale),
      credit: exactSumStrings(rows.map((r) => r.creditTotal), scale),
    };
  });

  readonly switchTargetOptions = computed<readonly SwitchTargetOption[]>(() => {
    const opts: SwitchTargetOption[] = [];
    for (const r of this.report()?.rows ?? []) {
      opts.push({
        id: `${r.rowType}:${r.entityId}`,
        label: r.name,
        subtitle: `${r.rowType} • ${r.voucherCount} vouchers`,
        kind: r.rowType,
      });
    }
    for (const l of this.coaStore.ledgers()) {
      opts.push({
        id: `LEDGER:${l.id}`,
        label: l.name,
        subtitle: l.groupName ?? 'Ledger',
        kind: 'LEDGER',
      });
    }
    for (const g of this.coaStore.groups()) {
      opts.push({
        id: `GROUP:${g.id}`,
        label: g.name,
        subtitle: g.nature,
        kind: 'GROUP',
      });
    }
    return opts;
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
              effect: 'Apply Cost Centres period.',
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
              effect: 'Close Cost Centres period dialog.',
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
    return (
      this.periodModalOpen() ||
      this.basisModalOpen() ||
      this.switchTargetModalOpen() ||
      this.outputModalOpen()
    );
  }

  ngOnInit(): void {
    const qp = this.route?.snapshot.queryParamMap;
    const viewParam = (this.initialView() ?? qp?.get('view')) as CostCentreViewMode | null;
    if (
      viewParam === 'CATEGORY_SUMMARY' ||
      viewParam === 'COST_CENTRE_BREAKUP' ||
      viewParam === 'LEDGER_BREAKUP' ||
      viewParam === 'GROUP_BREAKUP'
    ) {
      this.activeView.set(viewParam);
    }
    this.categoryId.set(this.initialCategoryId() ?? qp?.get('categoryId') ?? null);
    this.costCentreId.set(this.initialCostCentreId() ?? qp?.get('costCentreId') ?? null);
    this.ledgerId.set(this.initialLedgerId() ?? qp?.get('ledgerId') ?? null);
    this.groupId.set(this.initialGroupId() ?? qp?.get('groupId') ?? null);
    if (this.initialFromDate() ?? qp?.get('fromDate')) {
      this.fromDate.set((this.initialFromDate() ?? qp?.get('fromDate'))!);
    }
    if (this.initialToDate() ?? qp?.get('toDate')) {
      this.toDate.set((this.initialToDate() ?? qp?.get('toDate'))!);
    }

    const saved = this.navStack.getFrameState<{
      selectedIndex?: number;
      activeView?: CostCentreViewMode;
      drillStack?: readonly CostCentreDrillStep[];
    }>(this.overlayFrameId());
    if (saved) {
      if (saved.activeView) this.activeView.set(saved.activeView);
      if (saved.drillStack) this.drillStack.set(saved.drillStack);
      if (typeof saved.selectedIndex === 'number') this.selectedIndex.set(saved.selectedIndex);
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
        'report.explodeRow',
        'REPORT',
        () => this.toggleExplodeFocusedRow(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.switchGroup',
        'REPORT',
        () => this.openSwitchTargetModal(),
        enabled,
      ),
      this.shortcutRegistry.bindHandler(
        'report.basisOfValues',
        'REPORT',
        () => this.basisModalOpen.set(true),
        enabled,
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
        () => this.restoreAllHidden(),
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
          if (this.switchTargetModalOpen()) {
            this.switchTargetModalOpen.set(false);
            return true;
          }
          if (this.periodModalOpen()) {
            this.periodModalOpen.set(false);
            return true;
          }
          if (this.drillStack().length > 0) {
            this.popDrillStep();
            return true;
          }
          return false;
        },
        () => this.isActiveTopView() && (this.anyModalOpen() || this.drillStack().length > 0),
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      this.periodModalHandle?.close();
    });

    void this.reload();
  }

  rowKey(row: CostCentreReportRowDto): string {
    return `${row.rowType}:${row.entityId}`;
  }

  isRowExpanded(key: string): boolean {
    return this.detailedMode() || this.explodedRowKeys().has(key);
  }

  toggleExplodeFocusedRow(): void {
    const rows = this.displayRows();
    const row = rows[Math.min(Math.max(0, this.selectedIndex()), rows.length - 1)];
    if (!row || row.children.length === 0) return;
    const key = this.rowKey(row);
    const next = new Set(this.explodedRowKeys());
    if (next.has(key)) next.delete(key);
    else next.add(key);
    this.explodedRowKeys.set(next);
  }

  toggleSelectFocusedRow(): void {
    const rows = this.displayRows();
    if (rows.length === 0) return;
    const idx = Math.min(Math.max(0, this.selectedIndex()), rows.length - 1);
    const key = this.rowKey(rows[idx]);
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
      this.selectedRowKeys.set(new Set(rows.map((r) => this.rowKey(r))));
    }
  }

  hideSelectedOrFocused(): void {
    const rows = this.displayRows();
    if (rows.length === 0) return;
    const selected = Array.from(this.selectedRowKeys());
    const batch =
      selected.length > 0
        ? selected
        : [this.rowKey(rows[Math.min(Math.max(0, this.selectedIndex()), rows.length - 1)])];
    this.hiddenBatches.set([...this.hiddenBatches(), batch]);
    this.selectedRowKeys.set(new Set());
    const nextLen = this.displayRows().length;
    if (this.selectedIndex() >= nextLen && nextLen > 0) {
      this.selectedIndex.set(nextLen - 1);
    }
  }

  restoreLastHiddenBatch(): void {
    const stack = this.hiddenBatches();
    if (stack.length === 0) return;
    this.hiddenBatches.set(stack.slice(0, -1));
  }

  restoreAllHidden(): void {
    this.hiddenBatches.set([]);
  }

  switchView(next: CostCentreViewMode): void {
    this.activeView.set(next);
    this.drillStack.set([]);
    this.hiddenBatches.set([]);
    this.selectedRowKeys.set(new Set());
    void this.reload();
  }

  openSwitchTargetModal(): void {
    const cid = this.companyContext.activeCompany()?.id;
    if (cid) {
      void this.coaStore.ensureAccountingMastersLoaded(cid);
    }
    this.switchTargetModalOpen.set(true);
  }

  onSwitchTargetSelected(opt: SwitchTargetOption): void {
    this.switchTargetModalOpen.set(false);
    const [kind, id] = opt.id.split(':');
    if (kind === 'LEDGER') {
      this.activeView.set('LEDGER_BREAKUP');
      this.ledgerId.set(id);
      this.costCentreId.set(null);
      this.groupId.set(null);
    } else if (kind === 'GROUP') {
      this.activeView.set('GROUP_BREAKUP');
      this.groupId.set(id);
      this.ledgerId.set(null);
      this.costCentreId.set(null);
    } else if (kind === 'COST_CATEGORY' || kind === 'CATEGORY') {
      this.activeView.set('CATEGORY_SUMMARY');
      this.categoryId.set(id);
      this.costCentreId.set(null);
    } else {
      this.activeView.set('COST_CENTRE_BREAKUP');
      this.costCentreId.set(id);
    }
    void this.reload();
  }

  drillIntoRow(row: CostCentreReportRowDto): void {
    const priorIdx = this.selectedIndex();
    const upperType = row.rowType.toUpperCase();
    if (upperType === 'LEDGER' && (row.ledgerId || row.entityId)) {
      this.navStack.saveFrameState(this.overlayFrameId(), {
        selectedIndex: priorIdx,
        activeView: this.activeView(),
        drillStack: this.drillStack(),
      });
      this.navStack.push({
        title: `Ledger Monthly Summary: ${row.name}`,
        route: '/app/reports/account-books',
        params: {
          bookType: 'LEDGER_VOUCHERS',
          ledgerId: row.ledgerId ?? row.entityId,
          ledgerName: row.name,
          view: 'MONTHLY',
          fromDate: this.fromDate(),
          toDate: this.toDate(),
        },
      });
      return;
    }

    this.drillStack.set([
      ...this.drillStack(),
      {
        view: this.activeView(),
        categoryId: this.categoryId(),
        costCentreId: this.costCentreId(),
        ledgerId: this.ledgerId(),
        groupId: this.groupId(),
        label: row.name,
        priorSelectedIndex: priorIdx,
      },
    ]);

    if (upperType === 'COST_CATEGORY' || upperType === 'CATEGORY') {
      this.activeView.set('COST_CENTRE_BREAKUP');
      this.categoryId.set(row.categoryId ?? row.entityId);
      this.costCentreId.set(null);
    } else if (upperType === 'GROUP') {
      this.activeView.set('GROUP_BREAKUP');
      this.groupId.set(row.groupId ?? row.entityId);
    } else {
      this.activeView.set('COST_CENTRE_BREAKUP');
      this.costCentreId.set(row.costCentreId ?? row.entityId);
    }
    this.selectedIndex.set(0);
    void this.reload();
  }

  popDrillStep(): void {
    const stack = this.drillStack();
    if (stack.length === 0) return;
    const prev = stack[stack.length - 1];
    this.drillStack.set(stack.slice(0, -1));
    this.activeView.set(prev.view);
    this.categoryId.set(prev.categoryId);
    this.costCentreId.set(prev.costCentreId);
    this.ledgerId.set(prev.ledgerId);
    this.groupId.set(prev.groupId);
    this.selectedIndex.set(prev.priorSelectedIndex);
    void this.reload(prev.priorSelectedIndex);
  }

  openVoucher(v: CostCentreVoucherRowDto): void {
    if (!v.voucherId) return;
    if (this.embeddedOverlay()) {
      this.navStack.saveFrameState(this.overlayFrameId(), {
        selectedIndex: this.selectedIndex(),
        activeView: this.activeView(),
        drillStack: this.drillStack(),
      });
      this.navStack.push({
        title: `Voucher ${v.voucherNumber}`,
        route: `/app/vouchers/${v.voucherId}`,
      });
      return;
    }
    void this.router.navigate(['/app/vouchers', v.voucherId]);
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
    return scaleDisplayWire(
      wire,
      this.roundingScale(),
      this.report()?.roundingScale,
      this.companyContext.currencyScale(),
    );
  }

  private buildPdfPayload(): Record<string, unknown> {
    return {
      view: this.activeView(),
      costCategoryId: this.categoryId(),
      costCentreId: this.costCentreId(),
      ledgerId: this.ledgerId(),
      groupId: this.groupId(),
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      includeOptional: this.includeOptional(),
      includePostDated: this.includePostDated(),
      roundingScale: this.roundingScale(),
    };
  }

  async printPdf(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    await this.reportsService.printReportPdf(
      cid,
      'cost-centres',
      this.buildPdfPayload(),
      `CostCentres_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set('Cost Centres PDF opened for printing.');
  }

  async exportPdf(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    await this.reportsService.exportReportPdf(
      cid,
      'cost-centres',
      this.buildPdfPayload(),
      `CostCentres_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set('Cost Centres PDF exported cleanly.');
  }

  async reload(preserveSelectedIndex?: number): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    this.loading.set(true);
    try {
      const data = await this.reportsService.getCostCentres(cid, {
        view: this.activeView(),
        categoryId: this.categoryId(),
        costCentreId: this.costCentreId(),
        ledgerId: this.ledgerId(),
        groupId: this.groupId(),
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

  @HostListener('document:keydown', ['$event'])
  onKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen() || isEditableTextElement(event.target) || !this.isActiveTopView()) {
      return;
    }
    if (event.key === 'Escape' && this.drillStack().length > 0) {
      event.preventDefault();
      this.popDrillStep();
      return;
    }
    const rows = this.displayRows();
    if (rows.length === 0) return;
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
      const target = rows[Math.min(Math.max(0, this.selectedIndex()), rows.length - 1)];
      if (target) {
        event.preventDefault();
        this.drillIntoRow(target);
      }
    }
  }
}
