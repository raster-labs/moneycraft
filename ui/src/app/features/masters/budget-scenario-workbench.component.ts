import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ExactDecimal } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import {
  ExceptionReportRowDto,
  TrialBalanceRowDto,
} from '../reports/reports.models';
import { ReportsService } from '../reports/reports.service';
import { ChartOfAccountsStore } from './chart-of-accounts.store';

export type BudgetScenarioWorkbenchKind = 'BUDGET' | 'SCENARIO';

export interface BudgetAllocationLine {
  readonly id: string;
  readonly targetType: 'GROUP' | 'LEDGER';
  readonly targetId: string;
  readonly targetName: string;
  readonly budgetType: 'ON_NET_TRANSACTIONS' | 'ON_CLOSING_BALANCE';
  readonly budgetedAmount: string;
}

export interface BudgetDefinition {
  readonly id: string;
  readonly name: string;
  readonly parentName: string;
  readonly periodFrom: string;
  readonly periodTo: string;
  readonly lines: readonly BudgetAllocationLine[];
}

export interface ScenarioDefinition {
  readonly id: string;
  readonly name: string;
  readonly includeActuals: boolean;
  readonly includeOptional: boolean;
  readonly includeReversingJournals: boolean;
  readonly includeMemorandum: boolean;
}

@Component({
  selector: 'mc-budget-scenario-workbench',
  standalone: true,
  imports: [FormsModule, RouterLink, CodeBadgeComponent, IndianCurrencyPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mc-bsw-page" data-testid="budget-scenario-workbench">
      <header class="mc-card mc-bsw-header">
        <div>
          <span class="mc-bsw-kicker">
            {{ kind() === 'BUDGET' ? 'Accounting Master — Budget' : 'Accounting Master — Scenario' }}
          </span>
          <h1 data-testid="budget-scenario-title">
            {{
              kind() === 'BUDGET'
                ? 'Budgets &amp; Variance Controls'
                : 'Provisional Scenarios (Actuals + Optional / Reversing / Memo)'
            }}
          </h1>
          <p class="mc-bsw-sub">
            @if (kind() === 'BUDGET') {
              Define periodic Group or Ledger budgets and compare live Trial Balance actuals using
              exact fixed-point variance arithmetic.
            } @else {
              Configure provisional reporting scenarios combining live Trial Balance actuals with
              Optional, Reversing Journal, and Memorandum vouchers.
            }
          </p>
        </div>

        <div class="mc-bsw-header-actions">
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="kind() === 'BUDGET'"
            [class.mc-btn-secondary]="kind() !== 'BUDGET'"
            data-testid="bsw-tab-budget"
            (click)="switchKind('BUDGET')"
          >
            Budgets
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="kind() === 'SCENARIO'"
            [class.mc-btn-secondary]="kind() !== 'SCENARIO'"
            data-testid="bsw-tab-scenario"
            (click)="switchKind('SCENARIO')"
          >
            Scenarios
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="bsw-refresh-btn"
            (click)="reloadLiveActuals()"
          >
            Refresh Actuals
          </button>
          <a routerLink="/app/masters" class="mc-btn mc-btn-secondary">Masters</a>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="mc-alert mc-alert-success" role="status" data-testid="bsw-status">
          {{ msg }}
        </div>
      }
      @if (errorMessage(); as err) {
        <div class="mc-alert mc-alert-error" role="alert" data-testid="bsw-error">
          {{ err }}
        </div>
      }

      @if (kind() === 'BUDGET') {
        <div class="mc-bsw-grid">
          <section class="mc-card mc-bsw-panel" aria-label="Budget Definition Form">
            <div class="mc-bsw-panel-head">
              <h2>{{ editingBudgetId() ? 'Alter Budget' : 'Create Budget' }}</h2>
              <mc-code-badge [code]="mode().toUpperCase()" />
            </div>

            <div class="mc-bsw-form">
              <div class="mc-field">
                <label for="bsw-budget-name">Budget Name *</label>
                <input
                  id="bsw-budget-name"
                  class="mc-input"
                  [(ngModel)]="budgetName"
                  placeholder="e.g. FY 2025-26 Operating Expenses"
                  data-testid="budget-name-input"
                />
              </div>

              <div class="mc-bsw-row-2">
                <div class="mc-field">
                  <label for="bsw-budget-from">Period From</label>
                  <input
                    id="bsw-budget-from"
                    type="date"
                    class="mc-input mc-code"
                    [(ngModel)]="budgetFrom"
                  />
                </div>
                <div class="mc-field">
                  <label for="bsw-budget-to">Period To</label>
                  <input
                    id="bsw-budget-to"
                    type="date"
                    class="mc-input mc-code"
                    [(ngModel)]="budgetTo"
                  />
                </div>
              </div>

              <div class="mc-bsw-line-adder">
                <div class="mc-field">
                  <label for="bsw-target-type">Set Budget On</label>
                  <select
                    id="bsw-target-type"
                    class="mc-input"
                    [(ngModel)]="draftTargetType"
                  >
                    <option value="GROUP">Group</option>
                    <option value="LEDGER">Ledger</option>
                  </select>
                </div>

                <div class="mc-field">
                  <label for="bsw-target-id">Account / Group</label>
                  <select
                    id="bsw-target-id"
                    class="mc-input"
                    [(ngModel)]="draftTargetId"
                    data-testid="budget-target-select"
                  >
                    <option value="">-- Select --</option>
                    @if (draftTargetType === 'GROUP') {
                      @for (grp of coaStore.groups(); track grp.id) {
                        <option [value]="grp.id">{{ grp.name }}</option>
                      }
                    } @else {
                      @for (led of coaStore.ledgers(); track led.id) {
                        <option [value]="led.id">{{ led.name }}</option>
                      }
                    }
                  </select>
                </div>

                <div class="mc-field">
                  <label for="bsw-budget-type">Type of Budget</label>
                  <select id="bsw-budget-type" class="mc-input" [(ngModel)]="draftBudgetType">
                    <option value="ON_NET_TRANSACTIONS">On Net Transactions</option>
                    <option value="ON_CLOSING_BALANCE">On Closing Balance</option>
                  </select>
                </div>

                <div class="mc-field">
                  <label for="bsw-budget-amount">Budgeted Amount (&#8377;)</label>
                  <input
                    id="bsw-budget-amount"
                    class="mc-input mc-amount"
                    [(ngModel)]="draftBudgetAmount"
                    placeholder="0.00"
                    data-testid="budget-amount-input"
                  />
                </div>
              </div>

              <div class="mc-bsw-actions">
                <button
                  type="button"
                  class="mc-btn mc-btn-secondary"
                  data-testid="budget-add-line-btn"
                  (click)="addDraftBudgetLine()"
                >
                  + Add Budget Line
                </button>
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="budget-save-btn"
                  (click)="saveBudget()"
                >
                  Accept Budget
                </button>
              </div>

              @if (draftBudgetLines().length > 0) {
                <table class="mc-table">
                  <thead>
                    <tr>
                      <th>Target</th>
                      <th>Basis</th>
                      <th class="mc-num-col">Budget (&#8377;)</th>
                      <th>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (line of draftBudgetLines(); track line.id) {
                      <tr>
                        <td>{{ line.targetName }} ({{ line.targetType }})</td>
                        <td>{{ line.budgetType === 'ON_NET_TRANSACTIONS' ? 'Net Txns' : 'Closing' }}</td>
                        <td class="mc-num-col mc-amount">
                          {{ line.budgetedAmount | mcIndianCurrency }}
                        </td>
                        <td>
                          <button
                            type="button"
                            class="mc-btn mc-btn-ghost mc-btn-sm"
                            (click)="removeDraftBudgetLine(line.id)"
                          >
                            Remove
                          </button>
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              }
            </div>
          </section>

          <section class="mc-card mc-bsw-panel" aria-label="Budget vs Actual Variance">
            <div class="mc-bsw-panel-head">
              <h2>Saved Budgets &amp; Live Variance</h2>
              <span class="mc-bsw-count">{{ budgets().length }} budget(s)</span>
            </div>

            @if (budgets().length === 0) {
              <p class="mc-bsw-empty">
                No budgets defined for this company yet. Create a Group or Ledger budget on the left
                to compare live Trial Balance actuals.
              </p>
            } @else {
              <div class="mc-bsw-saved-list">
                @for (b of budgets(); track b.id) {
                  <button
                    type="button"
                    class="mc-bsw-saved-chip"
                    [class.mc-bsw-saved-chip-active]="selectedBudgetId() === b.id"
                    (click)="selectBudget(b)"
                  >
                    <strong>{{ b.name }}</strong>
                    <span class="mc-code">{{ b.periodFrom }} → {{ b.periodTo }}</span>
                  </button>
                }
              </div>

              @if (activeBudgetVarianceRows().length > 0) {
                <table class="mc-table" data-testid="budget-variance-table">
                  <thead>
                    <tr>
                      <th>Particulars</th>
                      <th class="mc-num-col">Budget</th>
                      <th class="mc-num-col">Actual (Live TB)</th>
                      <th class="mc-num-col">Variance</th>
                      <th class="mc-num-col">Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (row of activeBudgetVarianceRows(); track row.id) {
                      <tr>
                        <td>{{ row.targetName }}</td>
                        <td class="mc-num-col mc-amount">{{ row.budgeted | mcIndianCurrency }}</td>
                        <td class="mc-num-col mc-amount">{{ row.actual | mcIndianCurrency }}</td>
                        <td class="mc-num-col mc-amount">{{ row.variance | mcIndianCurrency }}</td>
                        <td class="mc-num-col">
                          <span
                            class="mc-bsw-pill"
                            [class.mc-bsw-pill-over]="row.isOverBudget"
                          >
                            {{ row.isOverBudget ? 'Over Budget' : 'Within Budget' }}
                          </span>
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              }
            }
          </section>
        </div>
      } @else {
        <div class="mc-bsw-grid">
          <section class="mc-card mc-bsw-panel" aria-label="Scenario Definition Form">
            <div class="mc-bsw-panel-head">
              <h2>{{ editingScenarioId() ? 'Alter Scenario' : 'Create Provisional Scenario' }}</h2>
              <mc-code-badge [code]="mode().toUpperCase()" />
            </div>

            <div class="mc-bsw-form">
              <div class="mc-field">
                <label for="bsw-scenario-name">Scenario Name *</label>
                <input
                  id="bsw-scenario-name"
                  class="mc-input"
                  [(ngModel)]="scenarioName"
                  placeholder="e.g. Provisional Q4 Cash Forecast"
                  data-testid="scenario-name-input"
                />
              </div>

              <label class="mc-bsw-toggle">
                <input type="checkbox" [(ngModel)]="scenarioIncludeActuals" />
                <span>Include Actuals (Live Trial Balance closing figures)</span>
              </label>
              <label class="mc-bsw-toggle">
                <input type="checkbox" [(ngModel)]="scenarioIncludeOptional" />
                <span>Include Optional Vouchers</span>
              </label>
              <label class="mc-bsw-toggle">
                <input type="checkbox" [(ngModel)]="scenarioIncludeReversing" />
                <span>Include Reversing Journals</span>
              </label>
              <label class="mc-bsw-toggle">
                <input type="checkbox" [(ngModel)]="scenarioIncludeMemo" />
                <span>Include Memorandum Vouchers</span>
              </label>

              <div class="mc-bsw-actions">
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="scenario-save-btn"
                  (click)="saveScenario()"
                >
                  Accept Scenario
                </button>
              </div>
            </div>
          </section>

          <section class="mc-card mc-bsw-panel" aria-label="Scenario Provisional Summary">
            <div class="mc-bsw-panel-head">
              <h2>Provisional Impact Summary</h2>
              <span class="mc-bsw-count">{{ scenarios().length }} scenario(s)</span>
            </div>

            @if (scenarios().length > 0) {
              <div class="mc-bsw-saved-list">
                @for (s of scenarios(); track s.id) {
                  <button
                    type="button"
                    class="mc-bsw-saved-chip"
                    [class.mc-bsw-saved-chip-active]="selectedScenarioId() === s.id"
                    (click)="selectScenario(s)"
                  >
                    <strong>{{ s.name }}</strong>
                    <span>
                      {{ s.includeOptional ? 'Opt ' : '' }}
                      {{ s.includeReversingJournals ? 'Rev ' : '' }}
                      {{ s.includeMemorandum ? 'Memo' : '' }}
                    </span>
                  </button>
                }
              </div>
            }

            <div class="mc-bsw-kpis">
              <div class="mc-bsw-kpi">
                <span>Live Actual Closing Dr</span>
                <strong class="mc-amount">{{ liveActualTotalDr() | mcIndianCurrency }}</strong>
              </div>
              <div class="mc-bsw-kpi">
                <span>Optional Vouchers ({{ optionalRows().length }})</span>
                <strong class="mc-amount">{{ optionalVoucherTotal() | mcIndianCurrency }}</strong>
              </div>
              <div class="mc-bsw-kpi">
                <span>Reversing Journals ({{ reversingRows().length }})</span>
                <strong class="mc-amount">{{ reversingVoucherTotal() | mcIndianCurrency }}</strong>
              </div>
              <div class="mc-bsw-kpi">
                <span>Memorandum Vouchers ({{ memoRows().length }})</span>
                <strong class="mc-amount">{{ memoVoucherTotal() | mcIndianCurrency }}</strong>
              </div>
            </div>
          </section>
        </div>
      }
    </div>
  `,
  styles: `
    .mc-bsw-page {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-4);
    }

    .mc-bsw-header {
      padding: var(--mc-space-4) var(--mc-space-5);
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: var(--mc-space-4);
      flex-wrap: wrap;
    }

    .mc-bsw-kicker {
      display: inline-block;
      font-size: 0.72rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.06em;
      color: var(--mc-color-teal-dark);
      margin-bottom: var(--mc-space-1);
    }

    .mc-bsw-header h1 {
      margin: 0;
      font-size: 1.25rem;
      color: var(--mc-color-ink);
    }

    .mc-bsw-sub {
      margin: var(--mc-space-1) 0 0;
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-bsw-header-actions {
      display: flex;
      gap: var(--mc-space-2);
      flex-wrap: wrap;
    }

    .mc-bsw-grid {
      display: grid;
      grid-template-columns: minmax(340px, 1.05fr) minmax(360px, 1.15fr);
      gap: var(--mc-space-4);
    }

    .mc-bsw-panel {
      padding: var(--mc-space-4);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-bsw-panel-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-bsw-panel-head h2 {
      margin: 0;
      font-size: 0.95rem;
      color: var(--mc-color-ink);
    }

    .mc-bsw-count,
    .mc-bsw-empty {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-bsw-form {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-bsw-row-2 {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-bsw-line-adder {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-2);
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-sm);
    }

    .mc-bsw-actions {
      display: flex;
      gap: var(--mc-space-2);
      flex-wrap: wrap;
    }

    .mc-bsw-saved-list {
      display: flex;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
    }

    .mc-bsw-saved-chip {
      border: var(--mc-border-subtle);
      background: var(--mc-color-surface);
      border-radius: var(--mc-radius-xs);
      padding: var(--mc-space-2) var(--mc-space-3);
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      gap: 2px;
      cursor: pointer;
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-ink);
    }

    .mc-bsw-saved-chip-active {
      border-color: var(--mc-color-teal);
      background: rgba(0, 141, 135, 0.08);
    }

    .mc-bsw-toggle {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      font-size: var(--mc-font-size-sm);
      color: var(--mc-color-ink);
      cursor: pointer;
    }

    .mc-bsw-kpis {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-bsw-kpi {
      padding: var(--mc-space-3);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-sm);
      background: var(--mc-color-canvas);
      display: flex;
      flex-direction: column;
      gap: 4px;
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-bsw-kpi strong {
      font-size: 1rem;
      color: var(--mc-color-ink);
    }

    .mc-bsw-pill {
      display: inline-block;
      padding: 2px 8px;
      border-radius: var(--mc-radius-xs);
      font-size: 0.72rem;
      font-weight: 700;
      background: rgba(0, 141, 135, 0.12);
      color: var(--mc-color-teal-dark);
    }

    .mc-bsw-pill-over {
      background: rgba(185, 28, 28, 0.12);
      color: #b91c1c;
    }

    .mc-num-col {
      text-align: right;
    }

    @media (max-width: 960px) {
      .mc-bsw-grid {
        grid-template-columns: 1fr;
      }
    }
  `,
})
export class BudgetScenarioWorkbenchComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly initialKind = input<BudgetScenarioWorkbenchKind | null>(null);

  readonly companyContext = inject(CompanyContextStore);
  readonly coaStore = inject(ChartOfAccountsStore);
  private readonly reportsService = inject(ReportsService);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly destroyRef = inject(DestroyRef);

  readonly kind = signal<BudgetScenarioWorkbenchKind>('BUDGET');
  readonly mode = signal<'create' | 'alter'>('create');
  readonly statusMessage = signal<string | null>(null);
  readonly errorMessage = signal<string | null>(null);

  readonly budgets = signal<readonly BudgetDefinition[]>([]);
  readonly selectedBudgetId = signal<string | null>(null);
  readonly editingBudgetId = signal<string | null>(null);
  readonly draftBudgetLines = signal<readonly BudgetAllocationLine[]>([]);

  readonly scenarios = signal<readonly ScenarioDefinition[]>([]);
  readonly selectedScenarioId = signal<string | null>(null);
  readonly editingScenarioId = signal<string | null>(null);

  readonly trialBalanceRows = signal<readonly TrialBalanceRowDto[]>([]);
  readonly optionalRows = signal<readonly ExceptionReportRowDto[]>([]);
  readonly reversingRows = signal<readonly ExceptionReportRowDto[]>([]);
  readonly memoRows = signal<readonly ExceptionReportRowDto[]>([]);

  budgetName = '';
  budgetFrom = this.companyContext.periodFrom();
  budgetTo = this.companyContext.periodTo();
  draftTargetType: 'GROUP' | 'LEDGER' = 'GROUP';
  draftTargetId = '';
  draftBudgetType: 'ON_NET_TRANSACTIONS' | 'ON_CLOSING_BALANCE' = 'ON_NET_TRANSACTIONS';
  draftBudgetAmount = '0.00';

  scenarioName = '';
  scenarioIncludeActuals = true;
  scenarioIncludeOptional = true;
  scenarioIncludeReversing = true;
  scenarioIncludeMemo = false;

  readonly liveActualTotalDr = computed<string>(() => {
    const scale = this.companyContext.currencyScale();
    let total = ExactDecimal.zero(scale);
    for (const row of this.trialBalanceRows()) {
      const val = ExactDecimal.tryParse(row.closingDebit, scale, 'HALF_UP');
      if (val) total = total.add(val);
    }
    return total.toWireString(scale);
  });

  readonly optionalVoucherTotal = computed<string>(() => this.sumExceptionRows(this.optionalRows()));
  readonly reversingVoucherTotal = computed<string>(() => this.sumExceptionRows(this.reversingRows()));
  readonly memoVoucherTotal = computed<string>(() => this.sumExceptionRows(this.memoRows()));

  readonly activeBudgetVarianceRows = computed(() => {
    const active = this.budgets().find((b) => b.id === this.selectedBudgetId()) ?? this.budgets()[0];
    if (!active) return [];
    const scale = this.companyContext.currencyScale();
    const flatRows = this.flattenTbRows(this.trialBalanceRows());

    return active.lines.map((line) => {
      const budgetDec = ExactDecimal.tryParse(line.budgetedAmount, scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
      const matched = flatRows.find(
        (r) =>
          r.id === line.targetId ||
          r.name.toLowerCase() === line.targetName.toLowerCase(),
      );
      const actualRaw =
        line.budgetType === 'ON_NET_TRANSACTIONS'
          ? matched?.periodDebit && matched.periodDebit !== '0.00'
            ? matched.periodDebit
            : matched?.periodCredit ?? '0.00'
          : matched?.closingDebit && matched.closingDebit !== '0.00'
            ? matched.closingDebit
            : matched?.closingCredit ?? '0.00';
      const actualDec = ExactDecimal.tryParse(actualRaw, scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
      const varianceDec = budgetDec.sub(actualDec);
      return {
        id: line.id,
        targetName: line.targetName,
        budgeted: budgetDec.toWireString(scale),
        actual: actualDec.toWireString(scale),
        variance: varianceDec.toWireString(scale),
        isOverBudget: varianceDec.isNegative(),
      };
    });
  });

  ngOnInit(): void {
    const fromInput = this.initialKind();
    const fromRouteData = this.route?.snapshot.data['workbenchKind'] as
      | BudgetScenarioWorkbenchKind
      | undefined;
    if (fromInput) {
      this.kind.set(fromInput);
    } else if (fromRouteData === 'BUDGET' || fromRouteData === 'SCENARIO') {
      this.kind.set(fromRouteData);
    }

    const qSub = this.route?.queryParamMap.subscribe((params) => {
      const m = (params.get('mode') ?? 'create').toLowerCase();
      this.mode.set(m === 'alter' ? 'alter' : 'create');
    });

    const unregisterRefresh = this.draftCoordinator.registerReportRefresher(() =>
      this.reloadLiveActuals(),
    );

    this.destroyRef.onDestroy(() => {
      qSub?.unsubscribe();
      unregisterRefresh();
    });

    this.restoreFromCompanyStorage();
    void this.coaStore.ensureAccountingMastersLoaded().catch(() => undefined);
    void this.reloadLiveActuals();
  }

  switchKind(next: BudgetScenarioWorkbenchKind): void {
    this.kind.set(next);
    this.statusMessage.set(null);
    this.errorMessage.set(null);
  }

  addDraftBudgetLine(): void {
    this.errorMessage.set(null);
    if (!this.draftTargetId) {
      this.errorMessage.set('Select a Group or Ledger target before adding a budget line.');
      return;
    }
    const scale = this.companyContext.currencyScale();
    const parsed = ExactDecimal.tryParse(this.draftBudgetAmount.trim(), scale, 'HALF_UP');
    if (!parsed || parsed.isNegative()) {
      this.errorMessage.set('Enter a valid non-negative decimal budget amount.');
      return;
    }
    const targetName =
      this.draftTargetType === 'GROUP'
        ? this.coaStore.groups().find((g) => g.id === this.draftTargetId)?.name ?? this.draftTargetId
        : this.coaStore.ledgers().find((l) => l.id === this.draftTargetId)?.name ?? this.draftTargetId;

    const line: BudgetAllocationLine = {
      id: `bl-${Date.now()}-${this.draftBudgetLines().length + 1}`,
      targetType: this.draftTargetType,
      targetId: this.draftTargetId,
      targetName,
      budgetType: this.draftBudgetType,
      budgetedAmount: parsed.toWireString(scale),
    };
    this.draftBudgetLines.update((prev) => [...prev, line]);
    this.draftBudgetAmount = '0.00';
  }

  removeDraftBudgetLine(id: string): void {
    this.draftBudgetLines.update((prev) => prev.filter((l) => l.id !== id));
  }

  saveBudget(): void {
    this.errorMessage.set(null);
    const name = this.budgetName.trim();
    if (!name) {
      this.errorMessage.set('Budget Name is required.');
      return;
    }
    const lines = this.draftBudgetLines();
    if (lines.length === 0) {
      this.errorMessage.set('Add at least one Group or Ledger budget allocation line.');
      return;
    }
    const existingId = this.editingBudgetId();
    const nextDef: BudgetDefinition = {
      id: existingId ?? `budget-${Date.now()}`,
      name,
      parentName: 'Primary',
      periodFrom: this.budgetFrom,
      periodTo: this.budgetTo,
      lines,
    };
    this.budgets.update((prev) =>
      existingId ? prev.map((b) => (b.id === existingId ? nextDef : b)) : [...prev, nextDef],
    );
    this.selectedBudgetId.set(nextDef.id);
    this.editingBudgetId.set(null);
    this.budgetName = '';
    this.draftBudgetLines.set([]);
    this.persistToCompanyStorage();
    this.statusMessage.set(`Saved Budget "${nextDef.name}" (${nextDef.lines.length} line(s)).`);
  }

  selectBudget(budget: BudgetDefinition): void {
    this.selectedBudgetId.set(budget.id);
    if (this.mode() === 'alter') {
      this.editingBudgetId.set(budget.id);
      this.budgetName = budget.name;
      this.budgetFrom = budget.periodFrom;
      this.budgetTo = budget.periodTo;
      this.draftBudgetLines.set([...budget.lines]);
    }
  }

  saveScenario(): void {
    this.errorMessage.set(null);
    const name = this.scenarioName.trim();
    if (!name) {
      this.errorMessage.set('Scenario Name is required.');
      return;
    }
    const existingId = this.editingScenarioId();
    const nextDef: ScenarioDefinition = {
      id: existingId ?? `scenario-${Date.now()}`,
      name,
      includeActuals: this.scenarioIncludeActuals,
      includeOptional: this.scenarioIncludeOptional,
      includeReversingJournals: this.scenarioIncludeReversing,
      includeMemorandum: this.scenarioIncludeMemo,
    };
    this.scenarios.update((prev) =>
      existingId ? prev.map((s) => (s.id === existingId ? nextDef : s)) : [...prev, nextDef],
    );
    this.selectedScenarioId.set(nextDef.id);
    this.editingScenarioId.set(null);
    this.scenarioName = '';
    this.persistToCompanyStorage();
    this.statusMessage.set(`Saved Scenario "${nextDef.name}".`);
  }

  selectScenario(scenario: ScenarioDefinition): void {
    this.selectedScenarioId.set(scenario.id);
    if (this.mode() === 'alter') {
      this.editingScenarioId.set(scenario.id);
      this.scenarioName = scenario.name;
      this.scenarioIncludeActuals = scenario.includeActuals;
      this.scenarioIncludeOptional = scenario.includeOptional;
      this.scenarioIncludeReversing = scenario.includeReversingJournals;
      this.scenarioIncludeMemo = scenario.includeMemorandum;
    }
  }

  async reloadLiveActuals(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    const fromDate = this.companyContext.periodFrom();
    const toDate = this.companyContext.periodTo();
    try {
      const tb = await this.reportsService.getTrialBalance(cid, {
        fromDate,
        toDate,
        includeOptional: this.kind() === 'SCENARIO' && this.scenarioIncludeOptional,
      });
      this.trialBalanceRows.set([...tb.groupRows, ...tb.ledgerRows]);
    } catch {
      // Non-blocking when company has not yet seeded books
    }

    if (this.kind() === 'SCENARIO') {
      const [opt, rev, memo] = await Promise.all([
        this.reportsService
          .getExceptionReport(cid, { type: 'OPTIONAL_VOUCHERS', fromDate, toDate })
          .catch(() => null),
        this.reportsService
          .getExceptionReport(cid, { type: 'REVERSING_JOURNALS', fromDate, toDate })
          .catch(() => null),
        this.reportsService
          .getExceptionReport(cid, { type: 'MEMORANDUM_VOUCHERS', fromDate, toDate })
          .catch(() => null),
      ]);
      this.optionalRows.set(opt?.rows ?? []);
      this.reversingRows.set(rev?.rows ?? []);
      this.memoRows.set(memo?.rows ?? []);
    }
  }

  private flattenTbRows(rows: readonly TrialBalanceRowDto[]): readonly TrialBalanceRowDto[] {
    const out: TrialBalanceRowDto[] = [];
    for (const row of rows) {
      out.push(row);
      if (row.children.length > 0) {
        out.push(...this.flattenTbRows(row.children));
      }
    }
    return out;
  }

  private sumExceptionRows(rows: readonly ExceptionReportRowDto[]): string {
    const scale = this.companyContext.currencyScale();
    let total = ExactDecimal.zero(scale);
    for (const row of rows) {
      const val = ExactDecimal.tryParse(row.amount, scale, 'HALF_UP');
      if (val) total = total.add(val);
    }
    return total.toWireString(scale);
  }

  private storageKey(suffix: 'budgets' | 'scenarios'): string | null {
    const cid = this.companyContext.activeCompany()?.id;
    return cid ? `mc.${suffix}.${cid}` : null;
  }

  private restoreFromCompanyStorage(): void {
    if (typeof window === 'undefined' || typeof sessionStorage === 'undefined') return;
    try {
      const bKey = this.storageKey('budgets');
      if (bKey) {
        const raw = sessionStorage.getItem(bKey);
        if (raw) {
          const parsed = JSON.parse(raw) as BudgetDefinition[];
          if (Array.isArray(parsed)) {
            this.budgets.set(parsed);
            if (parsed.length > 0) this.selectedBudgetId.set(parsed[0].id);
          }
        }
      }
      const sKey = this.storageKey('scenarios');
      if (sKey) {
        const raw = sessionStorage.getItem(sKey);
        if (raw) {
          const parsed = JSON.parse(raw) as ScenarioDefinition[];
          if (Array.isArray(parsed)) {
            this.scenarios.set(parsed);
            if (parsed.length > 0) this.selectedScenarioId.set(parsed[0].id);
          }
        }
      }
    } catch {
      // Ignore storage failures in restricted modes
    }
  }

  private persistToCompanyStorage(): void {
    if (typeof window === 'undefined' || typeof sessionStorage === 'undefined') return;
    try {
      const bKey = this.storageKey('budgets');
      if (bKey) sessionStorage.setItem(bKey, JSON.stringify(this.budgets()));
      const sKey = this.storageKey('scenarios');
      if (sKey) sessionStorage.setItem(sKey, JSON.stringify(this.scenarios()));
    } catch {
      // Ignore storage failures
    }
  }
}
