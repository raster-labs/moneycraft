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
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { ChartOfAccountsStore } from '../masters/chart-of-accounts.store';
import {
  AgeingBucketsConfig,
  AgeingBucketsModalComponent,
  BasisOfValuesModalComponent,
  SwitchTargetModalComponent,
} from './report-analytics-modals.component';
import {
  ReportBasisSettings,
  SwitchTargetOption,
  exactSubtractStrings,
  exactSumStrings,
} from './report-analytics.models';
import {
  AgeingBillRowDto,
  AgeingBucketDefinitionDto,
  AgeingBucketTotalsDto,
  AgeingByMode,
  AgeingPartySummaryDto,
  BillsAgeingReportDto,
  BillsAgeingType,
  PrintableReportType,
  ReportRoundingScale,
} from './reports.models';
import { ReportsService } from './reports.service';

export type BillsOutstandingsView = 'BILLS' | 'LEDGER' | 'GROUP' | 'AGEING';

interface BillsAgeingSavedState {
  readonly ageingType: BillsAgeingType;
  readonly viewMode: BillsOutstandingsView;
  readonly ledgerId: string | null;
  readonly groupId: string | null;
  readonly asOfDate: string;
  readonly ageingBy: AgeingByMode;
  readonly bucketsSpec: string;
  readonly selectedIndex: number;
  readonly partySummaryMode: boolean;
}

@Component({
  selector: 'mc-bills-ageing',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    CodeBadgeComponent,
    IndianCurrencyPipe,
    ReportOutputModalComponent,
    SemanticIconComponent,
    BasisOfValuesModalComponent,
    SwitchTargetModalComponent,
    AgeingBucketsModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="age-page" data-testid="bills-ageing-workbench">
      <header class="mc-card age-header">
        <div>
          <span class="age-pill">
            Outstandings &amp; Sub-Ledger Bill Ageing &bull;
            {{ ageingBy() === 'BILL_DATE' ? 'By Bill Date' : 'By Due Date' }}
          </span>
          <h1 data-testid="ageing-report-heading">{{ headingTitle() }}</h1>
          <p class="age-sub">
            As at <span class="mc-code">{{ asOfDate() }}</span>
            @if (activeTargetLabel(); as targetLabel) {
              &bull; Scope: <strong>{{ targetLabel }}</strong>
            }
            @if (roundingScale() !== 'UNITS' && roundingScale() !== 'ACTUAL') {
              &bull; Scale: <span class="mc-code">{{ roundingScale() }}</span>
            }
            @if (includeOptional()) {
              &bull; +Optional
            }
            @if (includePostDated()) {
              &bull; +Post-Dated
            }
            &bull; F4 = {{ viewMode() === 'LEDGER' || viewMode() === 'GROUP' ? 'Switch Ledger/Group' : 'Receivables/Payables' }}
            &bull; F6 = Ageing Buckets &bull; Alt+F1 = Party Summary &bull; Space = Select &bull; Alt+R/U/Ctrl+U &bull; Ctrl+B = Basis &bull; Ctrl+P = Print
          </p>
        </div>

        <div class="age-actions">
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="ageingType() === 'RECEIVABLES'"
            data-testid="ageing-tab-receivables"
            (click)="setAgeingType('RECEIVABLES')"
          >
            Receivables (F4)
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="ageingType() === 'PAYABLES'"
            data-testid="ageing-tab-payables"
            (click)="setAgeingType('PAYABLES')"
          >
            Payables (F4)
          </button>

          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="viewMode() === 'BILLS'"
            data-testid="ageing-view-bills"
            (click)="setViewMode('BILLS')"
          >
            Bills
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="viewMode() === 'LEDGER'"
            data-testid="ageing-view-ledger"
            (click)="setViewMode('LEDGER')"
          >
            Ledger Outst.
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="viewMode() === 'GROUP'"
            data-testid="ageing-view-group"
            (click)="setViewMode('GROUP')"
          >
            Group Outst.
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="viewMode() === 'AGEING'"
            data-testid="ageing-view-ageing"
            (click)="setViewMode('AGEING')"
          >
            Ageing
          </button>

          <button
            type="button"
            class="mc-btn"
            data-testid="ageing-switch-target-btn"
            (click)="openSwitchTargetModal()"
          >
            Filter Ledger/Group
          </button>

          <button
            type="button"
            class="mc-btn"
            data-testid="ageing-buckets-btn"
            (click)="bucketsModalOpen.set(true)"
          >
            Buckets (F6)
          </button>

          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="partySummaryMode()"
            data-testid="ageing-party-summary-btn"
            (click)="togglePartySummary()"
          >
            {{ partySummaryMode() ? 'Bill Detail' : 'Party Summary' }} (Alt+F1)
          </button>

          <button
            type="button"
            class="mc-btn"
            data-testid="ageing-basis-btn"
            (click)="basisModalOpen.set(true)"
          >
            Basis (Ctrl+B)
          </button>

          <input
            type="date"
            class="mc-input"
            aria-label="Ageing As Of Date"
            data-testid="ageing-asof-input"
            [ngModel]="asOfDate()"
            (ngModelChange)="onDateChange($event)"
          />

          <input
            type="text"
            class="mc-input"
            placeholder="Filter party or bill ref..."
            aria-label="Filter Party or Bill"
            data-testid="ageing-party-filter"
            [ngModel]="partyFilter()"
            (ngModelChange)="partyFilter.set($event)"
          />

          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="ageing-print-pdf-btn"
            (click)="outputModalOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>
        </div>
      </header>

      @if (removedRowCount() > 0 || selectedRowKeys().size > 0 || selectedLedgerId() || selectedGroupId()) {
        <div class="age-meta-strip" data-testid="ageing-meta-strip">
          @if (selectedLedgerId() || selectedGroupId()) {
            <span class="mc-badge mc-badge-teal">
              Active Filter: {{ activeTargetLabel() }}
              <button
                type="button"
                class="age-chip-clear"
                data-testid="ageing-clear-scope-btn"
                (click)="clearScopeFilter()"
              >
                Clear
              </button>
            </span>
          }
          @if (selectedRowKeys().size > 0) {
            <span class="mc-badge mc-badge-teal" data-testid="ageing-selected-count">
              {{ selectedRowKeys().size }} Selected (Space / Alt+R to Hide)
            </span>
          }
          @if (removedRowCount() > 0) {
            <span class="mc-badge mc-badge-slate" data-testid="ageing-hidden-count">
              {{ removedRowCount() }} Hidden (Alt+U Restore / Ctrl+U Restore All)
            </span>
          }
        </div>
      }

      @if (statusMessage(); as msg) {
        <div class="age-banner" role="status" data-testid="ageing-status-banner">{{ msg }}</div>
      }

      @if (loading()) {
        <div class="mc-card state-box">Computing bill-by-bill ageing buckets...</div>
      } @else if (report(); as r) {
        <!-- Bucket KPI Strip -->
        <section class="bucket-strip" aria-label="Ageing Bucket Totals" data-testid="ageing-bucket-strip">
          @if (hasCustomBuckets()) {
            @for (def of activeBucketDefinitions(); track def.code) {
              <article class="mc-card bkt-card" [class.bkt-overdue]="def.maxDaysInclusive === null">
                <span class="bkt-label">{{ def.label }}</span>
                <span
                  class="mc-amount bkt-val"
                  [attr.data-testid]="'ageing-dyn-bkt-' + def.code"
                >
                  {{ (effectiveDynamicBucketTotals()[def.code] ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                </span>
              </article>
            }
          } @else {
            <article class="mc-card bkt-card">
              <span class="bkt-label">0 – 30 Days</span>
              <span class="mc-amount bkt-val" data-testid="ageing-bkt-0-30">
                {{ effectiveBucketTotals().bucket0To30 | mcIndianCurrency: companyContext.currencyScale() }}
              </span>
            </article>
            <article class="mc-card bkt-card">
              <span class="bkt-label">31 – 60 Days</span>
              <span class="mc-amount bkt-val" data-testid="ageing-bkt-31-60">
                {{ effectiveBucketTotals().bucket31To60 | mcIndianCurrency: companyContext.currencyScale() }}
              </span>
            </article>
            <article class="mc-card bkt-card">
              <span class="bkt-label">61 – 90 Days</span>
              <span class="mc-amount bkt-val" data-testid="ageing-bkt-61-90">
                {{ effectiveBucketTotals().bucket61To90 | mcIndianCurrency: companyContext.currencyScale() }}
              </span>
            </article>
            <article class="mc-card bkt-card bkt-overdue">
              <span class="bkt-label">&gt; 90 Days</span>
              <span class="mc-amount bkt-val" data-testid="ageing-bkt-gt-90">
                {{ effectiveBucketTotals().bucketOver90 | mcIndianCurrency: companyContext.currencyScale() }}
              </span>
            </article>
          }

          <article class="mc-card bkt-card bkt-total">
            <span class="bkt-label">Total Pending</span>
            <span class="mc-amount bkt-val" data-testid="ageing-total-pending">
              {{ effectiveTotalPending() | mcIndianCurrency: companyContext.currencyScale() }}
            </span>
          </article>

          <article class="mc-card bkt-card">
            <span class="bkt-label">On-Account Adj.</span>
            <span class="mc-amount bkt-val" data-testid="ageing-total-on-account">
              {{ (r.totalOnAccountAmount ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
            </span>
          </article>

          <article class="mc-card bkt-card bkt-net">
            <span class="bkt-label">Net Pending</span>
            <span class="mc-amount bkt-val" data-testid="ageing-net-pending">
              {{ effectiveNetPending() | mcIndianCurrency: companyContext.currencyScale() }}
            </span>
          </article>
        </section>

        <!-- Main Table: Party Summary or Bill-by-Bill -->
        @if (partySummaryMode()) {
          <section class="mc-card table-card" data-testid="ageing-party-summary-section">
            <div class="table-scroll">
              <table class="mc-table" data-testid="ageing-party-summary-table">
                <thead>
                  <tr>
                    <th>Party Name</th>
                    <th class="num-col">Bills</th>
                    @if (hasCustomBuckets()) {
                      @for (def of activeBucketDefinitions(); track def.code) {
                        <th class="num-col">{{ def.label }}</th>
                      }
                    } @else {
                      <th class="num-col">0–30 Days</th>
                      <th class="num-col">31–60 Days</th>
                      <th class="num-col">61–90 Days</th>
                      <th class="num-col">&gt;90 Days</th>
                    }
                    <th class="num-col">On-Account</th>
                    <th class="num-col">Pending Balance</th>
                  </tr>
                </thead>
                <tbody>
                  @for (p of visiblePartySummaries(); track p.ledgerId; let idx = $index) {
                    <tr
                      class="bill-row"
                      [class.bill-row-active]="selectedIndex() === idx"
                      [class.bill-row-marked]="selectedRowKeys().has(p.ledgerId)"
                      (click)="selectedIndex.set(idx)"
                      (dblclick)="drillParty(p)"
                    >
                      <td>
                        <strong>{{ p.partyName }}</strong>
                        @if (p.partyGstin) {
                          <div><mc-code-badge [code]="p.partyGstin" /></div>
                        }
                      </td>
                      <td class="mc-amount num-col">{{ p.billCount }}</td>
                      @if (hasCustomBuckets()) {
                        @for (def of activeBucketDefinitions(); track def.code) {
                          <td class="mc-amount num-col">
                            {{ (p.dynamicBucketAmounts[def.code] ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        }
                      } @else {
                        <td class="mc-amount num-col">{{ p.bucket0To30 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                        <td class="mc-amount num-col">{{ p.bucket31To60 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                        <td class="mc-amount num-col">{{ p.bucket61To90 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                        <td class="mc-amount num-col">{{ p.bucketOver90 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                      }
                      <td class="mc-amount num-col">{{ p.onAccountAmount | mcIndianCurrency: companyContext.currencyScale() }}</td>
                      <td class="mc-amount num-col">
                        <strong>{{ p.totalPending | mcIndianCurrency: companyContext.currencyScale() }}</strong>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td [attr.colspan]="hasCustomBuckets() ? activeBucketDefinitions().length + 4 : 8" class="empty-cell">
                        No outstanding parties as at {{ r.asOfDate }}.
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        } @else {
          <section class="mc-card table-card">
            <div class="table-scroll">
              <table class="mc-table" data-testid="ageing-bills-table">
                <thead>
                  <tr>
                    <th>Bill Date</th>
                    <th>Ref. Name</th>
                    <th>Party Name</th>
                    <th>Due Date</th>
                    <th class="num-col">{{ ageingBy() === 'BILL_DATE' ? 'Age Days' : 'Overdue Days' }}</th>
                    @if (hasCustomBuckets()) {
                      @for (def of activeBucketDefinitions(); track def.code) {
                        <th class="num-col" [attr.data-testid]="'ageing-col-hdr-' + def.code">{{ def.label }}</th>
                      }
                    } @else {
                      <th class="num-col">0–30 Days</th>
                      <th class="num-col">31–60 Days</th>
                      <th class="num-col">61–90 Days</th>
                      <th class="num-col">&gt;90 Days</th>
                    }
                    <th class="num-col">Pending Balance</th>
                  </tr>
                </thead>
                <tbody>
                  @for (b of filteredBills(); track b.id; let idx = $index) {
                    <tr
                      class="bill-row"
                      [class.bill-row-active]="selectedIndex() === idx"
                      [class.bill-row-marked]="selectedRowKeys().has(b.id)"
                      [attr.data-testid]="'ageing-bill-row-' + idx"
                      (click)="selectedIndex.set(idx)"
                      (dblclick)="drillBill(b)"
                    >
                      <td class="mc-code">{{ b.billDate }}</td>
                      <td><mc-code-badge [code]="b.billName" /></td>
                      <td>
                        <strong>{{ b.partyName }}</strong>
                        @if (b.partyGstin) {
                          <div><mc-code-badge [code]="b.partyGstin" /></div>
                        }
                      </td>
                      <td class="mc-code">{{ b.dueDate }}</td>
                      <td class="mc-amount num-col">
                        {{ ageingBy() === 'BILL_DATE' ? b.ageDays : b.overdueDays }}
                      </td>
                      @if (hasCustomBuckets()) {
                        @for (def of activeBucketDefinitions(); track def.code) {
                          <td class="mc-amount num-col">
                            {{ (b.dynamicBucketAmounts?.[def.code] ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        }
                      } @else {
                        <td class="mc-amount num-col">{{ b.bucket0To30 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                        <td class="mc-amount num-col">{{ b.bucket31To60 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                        <td class="mc-amount num-col">{{ b.bucket61To90 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                        <td class="mc-amount num-col">{{ b.bucketOver90 | mcIndianCurrency: companyContext.currencyScale() }}</td>
                      }
                      <td class="mc-amount num-col">
                        <strong>{{ b.pendingAmount | mcIndianCurrency: companyContext.currencyScale() }}</strong>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td
                        [attr.colspan]="hasCustomBuckets() ? activeBucketDefinitions().length + 6 : 10"
                        class="empty-cell"
                      >
                        No open bills pending as at {{ r.asOfDate }}.
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            <footer class="age-footer">
              <a routerLink="/app/reports/balance-sheet" class="mc-btn">Balance Sheet</a>
              <a routerLink="/app/reports/ratios" class="mc-btn">Ratio Analysis</a>
              <a routerLink="/app/reports/cost-centres" class="mc-btn">Cost Centres</a>
            </footer>
          </section>
        }

        <!-- On-Account Unallocated Advances / Payments Disclosure -->
        @if ((r.onAccountRows?.length ?? 0) > 0) {
          <section class="mc-card table-card" data-testid="ageing-on-account-section">
            <div class="age-section-head">
              <span>On-Account Advances / Unallocated Settlements ({{ r.onAccountRows!.length }})</span>
              <span class="mc-amount">
                Total On-Account:
                {{ (r.totalOnAccountAmount ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
              </span>
            </div>
            <div class="table-scroll">
              <table class="mc-table">
                <thead>
                  <tr>
                    <th>Party Ledger</th>
                    <th>GSTIN</th>
                    <th>Side</th>
                    <th class="num-col">On-Account Amount</th>
                  </tr>
                </thead>
                <tbody>
                  @for (oa of r.onAccountRows ?? []; track oa.ledgerId) {
                    <tr class="bill-row" (click)="drillOnAccount(oa.ledgerId, oa.partyName)">
                      <td><strong>{{ oa.partyName }}</strong></td>
                      <td>
                        @if (oa.partyGstin) {
                          <mc-code-badge [code]="oa.partyGstin" />
                        } @else {
                          —
                        }
                      </td>
                      <td><span class="mc-badge mc-badge-slate">{{ oa.side }}</span></td>
                      <td class="mc-amount num-col">
                        {{ oa.onAccountAmount | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        }
      }

      <!-- As-Of Date Modal (F2 / Alt+F2) -->
      @if (dateModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Change As-Of Date"
          data-testid="ageing-date-modal"
          (keydown.escape)="dateModalOpen.set(false)"
        >
          <form class="mc-modal-dialog age-date-modal" (ngSubmit)="applyDateModal()">
            <div class="mc-modal-header">
              <span>As-Of Date (F2)</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="dateModalOpen.set(false)">
                <mc-icon name="close" [size]="16" />
                <span>Close</span>
              </button>
            </div>
            <div class="mc-modal-body">
              <label class="mc-field-label" for="mc-age-asof-modal-input">As at Date</label>
              <input
                id="mc-age-asof-modal-input"
                type="date"
                name="draftAsOfDate"
                class="mc-input"
                [(ngModel)]="draftAsOfDate"
                required
              />
            </div>
            <div class="mc-modal-footer">
              <button type="submit" class="mc-btn mc-btn-primary">Apply Date</button>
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
        [title]="viewMode() === 'GROUP' ? 'Select Account Group (Group Outstandings)' : 'Select Party Ledger (Ledger Outstandings)'"
        [options]="switchTargetOptions()"
        (selected)="onSwitchTargetSelected($event)"
        (closed)="switchTargetModalOpen.set(false)"
      />

      <mc-ageing-buckets-modal
        [open]="bucketsModalOpen()"
        [currentConfig]="currentBucketsConfig()"
        (applied)="applyBucketsConfig($event)"
        (closed)="bucketsModalOpen.set(false)"
      />

      <mc-report-output-modal
        [open]="outputModalOpen()"
        [reportTitle]="headingTitle()"
        [boundsLabel]="'As at ' + asOfDate()"
        [configureEnabled]="true"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .age-page {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .age-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .age-header h1 {
      margin: 0.15rem 0 0.1rem;
      font-size: 1.12rem;
      font-weight: 700;
    }

    .age-sub {
      margin: 0;
      font-size: 0.78rem;
      color: #cbd5e1;
      font-weight: 400;
    }

    .age-pill {
      font-size: 0.68rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: #4ce1bd;
    }

    .age-actions {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .age-meta-strip {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      align-items: center;
    }

    .age-chip-clear {
      margin-left: 0.35rem;
      border: none;
      background: transparent;
      color: inherit;
      text-decoration: underline;
      font-weight: 700;
      cursor: pointer;
      padding: 0;
    }

    .age-banner {
      padding: 0.5rem 0.85rem;
      background: #ecfdf5;
      border: 1px solid #6ee7b7;
      color: #065f46;
      border-radius: 6px;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .state-box {
      padding: 2rem;
      text-align: center;
      color: #475569;
      font-weight: 500;
    }

    .bucket-strip {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
      gap: 0.6rem;
    }

    .bkt-card {
      padding: 0.7rem 0.9rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .bkt-overdue {
      border-left: 3px solid #dc2626;
    }

    .bkt-total {
      border-left: 3px solid #008d87;
    }

    .bkt-net {
      border-left: 3px solid #142f42;
      background: #f6faf9;
    }

    .bkt-label {
      font-size: 0.7rem;
      font-weight: 700;
      color: #64748b;
      text-transform: uppercase;
    }

    .bkt-val {
      font-size: 1rem;
      font-weight: 700;
      color: #0f172a;
    }

    .table-card {
      overflow: hidden;
    }

    .age-section-head {
      padding: 0.5rem 0.85rem;
      background: #142f42;
      color: #ffffff;
      font-size: 0.78rem;
      font-weight: 700;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .table-scroll {
      overflow-x: auto;
    }

    .num-col {
      text-align: right;
    }

    .bill-row {
      cursor: pointer;
    }

    .bill-row-active {
      background: #e6f7f5;
      outline: 2px solid #008d87;
      outline-offset: -2px;
    }

    .bill-row-marked td {
      background: #fef3c7;
    }

    .empty-cell {
      padding: 1.5rem;
      text-align: center;
      color: #64748b;
      font-weight: 500;
    }

    .age-footer {
      padding: 0.65rem 1rem;
      border-top: 1px solid #e2e8f0;
      background: #f8fafc;
      display: flex;
      gap: 0.4rem;
    }

    .age-date-modal {
      width: min(360px, 92vw);
    }
  `,
})
export class BillsAgeingComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);
  readonly overlayFrameId = input<string | null>(null);
  readonly initialType = input<BillsAgeingType | null>(null);
  readonly initialView = input<BillsOutstandingsView | null>(null);
  readonly initialLedgerId = input<string | null>(null);
  readonly initialGroupId = input<string | null>(null);
  readonly initialAsOfDate = input<string | null>(null);

  readonly companyContext = inject(CompanyContextStore);
  private readonly coaStore = inject(ChartOfAccountsStore);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly ageingType = signal<BillsAgeingType>('RECEIVABLES');
  readonly viewMode = signal<BillsOutstandingsView>('BILLS');
  readonly selectedLedgerId = signal<string | null>(null);
  readonly selectedGroupId = signal<string | null>(null);
  readonly asOfDate = signal<string>(this.companyContext.periodTo());
  readonly ageingBy = signal<AgeingByMode>('DUE_DATE');
  readonly bucketsSpec = signal<string>('0-30,31-60,61-90,90+');
  readonly includeOptional = signal<boolean>(false);
  readonly includePostDated = signal<boolean>(false);
  readonly roundingScale = signal<ReportRoundingScale>('UNITS');

  readonly partyFilter = signal<string>('');
  readonly partySummaryMode = signal<boolean>(false);
  readonly loading = signal<boolean>(false);
  readonly report = signal<BillsAgeingReportDto | null>(null);
  readonly selectedIndex = signal<number>(0);
  readonly selectedRowKeys = signal<ReadonlySet<string>>(new Set());
  readonly removedRowBatches = signal<readonly (readonly string[])[]>([]);
  readonly statusMessage = signal<string | null>(null);

  readonly dateModalOpen = signal<boolean>(false);
  readonly basisModalOpen = signal<boolean>(false);
  readonly switchTargetModalOpen = signal<boolean>(false);
  readonly bucketsModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);
  draftAsOfDate = '';
  private dateModalHandle: ActiveModalContextHandle | null = null;

  readonly removedRowIds = computed<ReadonlySet<string>>(() => {
    const out = new Set<string>();
    for (const batch of this.removedRowBatches()) {
      for (const id of batch) out.add(id);
    }
    return out;
  });

  readonly removedRowCount = computed(() => this.removedRowIds().size);

  readonly anyModalOpen = computed(
    () =>
      this.dateModalOpen() ||
      this.basisModalOpen() ||
      this.switchTargetModalOpen() ||
      this.bucketsModalOpen() ||
      this.outputModalOpen(),
  );

  readonly basisSettings = computed<ReportBasisSettings>(() => ({
    includeOptional: this.includeOptional(),
    includePostDated: this.includePostDated(),
    roundingScale: this.roundingScale(),
  }));

  readonly currentBucketsConfig = computed<AgeingBucketsConfig>(() => ({
    ageingBy: this.ageingBy(),
    buckets: this.bucketsSpec(),
  }));

  readonly headingTitle = computed(() => {
    const base =
      this.ageingType() === 'RECEIVABLES'
        ? 'Bills Receivable — Customer Ageing'
        : 'Bills Payable — Supplier Ageing';
    switch (this.viewMode()) {
      case 'LEDGER':
        return `Ledger Outstandings — ${this.ageingType() === 'RECEIVABLES' ? 'Receivables' : 'Payables'}`;
      case 'GROUP':
        return `Group Outstandings — ${this.ageingType() === 'RECEIVABLES' ? 'Receivables' : 'Payables'}`;
      case 'AGEING':
        return `Ageing Analysis — ${this.ageingType() === 'RECEIVABLES' ? 'Receivables' : 'Payables'}`;
      default:
        return base;
    }
  });

  readonly activeTargetLabel = computed<string | null>(() => {
    const lid = this.selectedLedgerId();
    if (lid) {
      const fromCoa = this.coaStore.ledgers().find((l) => l.id === lid)?.name;
      const fromBills = this.report()?.bills.find((b) => b.ledgerId === lid)?.partyName;
      return fromCoa ?? fromBills ?? lid;
    }
    const gid = this.selectedGroupId();
    if (gid) {
      return this.coaStore.groups().find((g) => g.id === gid)?.name ?? gid;
    }
    return null;
  });

  readonly activeBucketDefinitions = computed<readonly AgeingBucketDefinitionDto[]>(() => {
    return this.report()?.bucketDefinitions ?? [];
  });

  readonly hasCustomBuckets = computed<boolean>(() => {
    const defs = this.activeBucketDefinitions();
    if (defs.length === 0) return false;
    return (
      defs.length !== 4 ||
      defs[0]?.code !== '0_30' ||
      defs[1]?.code !== '31_60' ||
      defs[2]?.code !== '61_90' ||
      defs[3]?.code !== 'GT_90'
    );
  });

  readonly nonHiddenBills = computed<readonly AgeingBillRowDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = this.removedRowIds();
    return hidden.size === 0 ? r.bills : r.bills.filter((b) => !hidden.has(b.id));
  });

  readonly filteredBills = computed<readonly AgeingBillRowDto[]>(() => {
    const bills = this.nonHiddenBills();
    const q = this.partyFilter().trim().toLowerCase();
    if (!q) return bills;
    return bills.filter(
      (b) =>
        b.partyName.toLowerCase().includes(q) ||
        b.billName.toLowerCase().includes(q) ||
        (b.partyGstin ?? '').toLowerCase().includes(q),
    );
  });

  readonly visiblePartySummaries = computed<readonly AgeingPartySummaryDto[]>(() => {
    const r = this.report();
    if (!r) return [];
    const hidden = this.removedRowIds();
    const q = this.partyFilter().trim().toLowerCase();
    const source: readonly AgeingPartySummaryDto[] =
      r.partySummaries && r.partySummaries.length > 0
        ? r.partySummaries
        : this.buildPartySummariesFromBills(r.bills);

    return source.filter((p) => {
      if (hidden.has(p.ledgerId)) return false;
      if (!q) return true;
      return (
        p.partyName.toLowerCase().includes(q) ||
        (p.partyGstin ?? '').toLowerCase().includes(q)
      );
    });
  });

  readonly effectiveBucketTotals = computed<AgeingBucketTotalsDto>(() => {
    const r = this.report();
    if (!r) {
      return {
        bucket0To30: '0.00',
        bucket31To60: '0.00',
        bucket61To90: '0.00',
        bucketOver90: '0.00',
        totalPending: '0.00',
      };
    }
    if (this.removedRowCount() === 0) {
      return r.bucketTotals;
    }
    const visible = this.nonHiddenBills();
    const scale = this.companyContext.currencyScale();
    const b0 = exactSumStrings(
      visible.map((b) => b.bucket0To30),
      scale,
    );
    const b31 = exactSumStrings(
      visible.map((b) => b.bucket31To60),
      scale,
    );
    const b61 = exactSumStrings(
      visible.map((b) => b.bucket61To90),
      scale,
    );
    const b90 = exactSumStrings(
      visible.map((b) => b.bucketOver90),
      scale,
    );
    const totalPending = exactSumStrings(
      visible.map((b) => b.pendingAmount),
      scale,
    );
    return {
      bucket0To30: b0,
      bucket31To60: b31,
      bucket61To90: b61,
      bucketOver90: b90,
      totalPending,
    };
  });

  readonly effectiveDynamicBucketTotals = computed<Readonly<Record<string, string>>>(() => {
    const r = this.report();
    if (!r) return {};
    if (this.removedRowCount() === 0 && r.dynamicBucketTotals) {
      return r.dynamicBucketTotals;
    }
    const defs = this.activeBucketDefinitions();
    const visible = this.nonHiddenBills();
    const scale = this.companyContext.currencyScale();
    const result: Record<string, string> = {};
    for (const def of defs) {
      result[def.code] = exactSumStrings(
        visible.map((b) => b.dynamicBucketAmounts?.[def.code] ?? '0.00'),
        scale,
      );
    }
    return result;
  });

  readonly effectiveTotalPending = computed<string>(() => {
    const r = this.report();
    if (!r) return '0.00';
    if (this.removedRowCount() === 0) {
      return r.totalPendingAmount;
    }
    return exactSumStrings(
      this.nonHiddenBills().map((b) => b.pendingAmount),
      this.companyContext.currencyScale(),
    );
  });

  readonly effectiveNetPending = computed<string>(() => {
    const r = this.report();
    if (!r) return '0.00';
    if (this.removedRowCount() === 0 && r.netPendingAfterOnAccount !== undefined) {
      return r.netPendingAfterOnAccount;
    }
    return exactSubtractStrings(
      this.effectiveTotalPending(),
      r.totalOnAccountAmount ?? '0.00',
      this.companyContext.currencyScale(),
    );
  });

  readonly switchTargetOptions = computed<readonly SwitchTargetOption[]>(() => {
    const options: SwitchTargetOption[] = [];
    if (this.viewMode() === 'GROUP') {
      options.push({
        id: '__ALL_GROUPS__',
        label: 'All Groups (Clear Filter)',
        subtitle: 'Show all receivable / payable groups',
        kind: 'GROUP',
      });
      for (const grp of this.coaStore.groups()) {
        options.push({
          id: grp.id,
          label: grp.name,
          subtitle: grp.nature,
          kind: 'GROUP',
        });
      }
      return options;
    }

    options.push({
      id: '__ALL_LEDGERS__',
      label: 'All Parties (Clear Filter)',
      subtitle: 'Show all pending party bills',
      kind: 'LEDGER',
    });
    const seen = new Set<string>();
    for (const ldg of this.coaStore.ledgers()) {
      seen.add(ldg.id);
      options.push({
        id: ldg.id,
        label: ldg.name,
        subtitle: ldg.gstin ?? ldg.groupName ?? undefined,
        kind: 'LEDGER',
      });
    }
    for (const bill of this.report()?.bills ?? []) {
      if (bill.ledgerId && !seen.has(bill.ledgerId)) {
        seen.add(bill.ledgerId);
        options.push({
          id: bill.ledgerId,
          label: bill.partyName,
          subtitle: bill.partyGstin ?? undefined,
          kind: 'LEDGER',
        });
      }
    }
    return options;
  });

  constructor() {
    effect(() => {
      const open = this.dateModalOpen();
      this.dateModalHandle?.close();
      this.dateModalHandle = null;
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
              effect: 'Apply selected As-Of Date.',
              normalActivation: () => this.applyDateModal(),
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
              effect: 'Close date dialog.',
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

  ngOnInit(): void {
    const qp = this.route?.snapshot.queryParamMap;
    const fromInputType = this.initialType();
    const fromRouteType = this.route?.snapshot.data['ageingType'] as BillsAgeingType | undefined;
    const qpType = qp?.get('type')?.toUpperCase();
    if (fromInputType) {
      this.ageingType.set(fromInputType);
    } else if (qpType === 'PAYABLES' || qpType === 'RECEIVABLES') {
      this.ageingType.set(qpType);
    } else if (fromRouteType === 'PAYABLES' || fromRouteType === 'RECEIVABLES') {
      this.ageingType.set(fromRouteType);
    }

    const rawView = (this.initialView() ?? qp?.get('view')?.toUpperCase() ?? null) as
      | BillsOutstandingsView
      | null;
    if (rawView === 'BILLS' || rawView === 'LEDGER' || rawView === 'GROUP' || rawView === 'AGEING') {
      this.viewMode.set(rawView);
    }

    const lid = this.initialLedgerId() ?? qp?.get('ledgerId');
    if (lid) {
      this.selectedLedgerId.set(lid);
      if (!rawView) this.viewMode.set('LEDGER');
    }
    const gid = this.initialGroupId() ?? qp?.get('groupId');
    if (gid) {
      this.selectedGroupId.set(gid);
      if (!rawView) this.viewMode.set('GROUP');
    }
    const dt = this.initialAsOfDate() ?? qp?.get('asOfDate');
    if (dt) {
      this.asOfDate.set(dt);
    }

    const frameId = this.overlayFrameId();
    const saved = frameId ? this.navStack.getFrameState<BillsAgeingSavedState>(frameId) : null;
    if (saved) {
      this.ageingType.set(saved.ageingType);
      this.viewMode.set(saved.viewMode);
      this.selectedLedgerId.set(saved.ledgerId);
      this.selectedGroupId.set(saved.groupId);
      this.asOfDate.set(saved.asOfDate);
      this.ageingBy.set(saved.ageingBy);
      this.bucketsSpec.set(saved.bucketsSpec);
      this.selectedIndex.set(saved.selectedIndex);
      this.partySummaryMode.set(saved.partySummaryMode);
    }

    const isReportActive = (): boolean =>
      !this.anyModalOpen() && (!this.navStack.hasOverlays() || this.embeddedOverlay());

    const handleF4 = (): void => {
      if (this.viewMode() === 'LEDGER' || this.viewMode() === 'GROUP') {
        void this.openSwitchTargetModal();
      } else {
        this.setAgeingType(this.ageingType() === 'RECEIVABLES' ? 'PAYABLES' : 'RECEIVABLES');
      }
    };

    const disposers = [
      this.shortcutRegistry.bindHandler('report.switchGroup', 'REPORT', handleF4, isReportActive),
      this.shortcutRegistry.bindHandler('voucher.contra', 'SCREEN', handleF4, isReportActive),
      this.shortcutRegistry.bindHandler(
        'report.monthlySummary',
        'REPORT',
        () => {
          this.bucketsModalOpen.set(true);
        },
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        'REPORT',
        () => this.togglePartySummary(),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'context.changeDate',
        'REPORT',
        () => this.openDateModal(),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'context.changePeriod',
        'REPORT',
        () => this.openDateModal(),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'report.basisOfValues',
        'REPORT',
        () => this.basisModalOpen.set(true),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'register.removeLine',
        'REPORT',
        () => this.removeSelectedRows(),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreLine',
        'REPORT',
        () => this.restoreLastRemovedBatch(),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreAllLines',
        'REPORT',
        () => this.restoreAllRemovedRows(),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'print.current',
        'REPORT',
        () => this.outputModalOpen.set(true),
        isReportActive,
      ),
      this.shortcutRegistry.bindHandler(
        'nav.escape',
        'MODAL',
        () => {
          if (this.outputModalOpen()) {
            this.outputModalOpen.set(false);
            return true;
          }
          if (this.bucketsModalOpen()) {
            this.bucketsModalOpen.set(false);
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
          if (this.dateModalOpen()) {
            this.dateModalOpen.set(false);
            return true;
          }
          return false;
        },
        () => this.anyModalOpen(),
      ),
      this.draftCoordinator.registerReportRefresher(() => this.reload()),
    ];
    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      this.dateModalHandle?.close();
    });

    void this.reload();
  }

  setAgeingType(next: BillsAgeingType): void {
    if (this.ageingType() === next) return;
    this.ageingType.set(next);
    this.removedRowBatches.set([]);
    this.selectedRowKeys.set(new Set());
    void this.reload();
  }

  setViewMode(next: BillsOutstandingsView): void {
    this.viewMode.set(next);
    if (next === 'BILLS' || next === 'AGEING') {
      this.selectedLedgerId.set(null);
      this.selectedGroupId.set(null);
      void this.reload();
    } else if (next === 'LEDGER') {
      this.selectedGroupId.set(null);
      if (!this.selectedLedgerId()) {
        void this.openSwitchTargetModal();
      } else {
        void this.reload();
      }
    } else if (next === 'GROUP') {
      this.selectedLedgerId.set(null);
      if (!this.selectedGroupId()) {
        void this.openSwitchTargetModal();
      } else {
        void this.reload();
      }
    }
  }

  clearScopeFilter(): void {
    this.selectedLedgerId.set(null);
    this.selectedGroupId.set(null);
    if (this.viewMode() === 'LEDGER' || this.viewMode() === 'GROUP') {
      this.viewMode.set('BILLS');
    }
    void this.reload();
  }

  togglePartySummary(): void {
    this.partySummaryMode.update((v) => !v);
    this.selectedIndex.set(0);
    this.selectedRowKeys.set(new Set());
  }

  onDateChange(nextDate: string): void {
    if (!nextDate) return;
    this.asOfDate.set(nextDate);
    void this.reload();
  }

  openDateModal(): void {
    this.draftAsOfDate = this.asOfDate();
    this.dateModalOpen.set(true);
  }

  applyDateModal(): void {
    if (this.draftAsOfDate) {
      this.asOfDate.set(this.draftAsOfDate);
      this.dateModalOpen.set(false);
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

  applyBucketsConfig(cfg: AgeingBucketsConfig): void {
    this.ageingBy.set(cfg.ageingBy);
    this.bucketsSpec.set(cfg.buckets);
    this.bucketsModalOpen.set(false);
    void this.reload();
  }

  openSwitchTargetModal(): void {
    this.switchTargetModalOpen.set(true);
    const cid = this.companyContext.activeCompany()?.id;
    if (cid && (this.coaStore.ledgers().length === 0 || this.coaStore.groups().length === 0)) {
      void this.coaStore.ensureAccountingMastersLoaded(cid).catch(() => undefined);
    }
  }

  onSwitchTargetSelected(opt: SwitchTargetOption): void {
    this.switchTargetModalOpen.set(false);
    if (opt.id === '__ALL_LEDGERS__' || opt.id === '__ALL_GROUPS__') {
      this.clearScopeFilter();
      return;
    }
    if (opt.kind === 'GROUP') {
      this.viewMode.set('GROUP');
      this.selectedGroupId.set(opt.id);
      this.selectedLedgerId.set(null);
    } else {
      this.viewMode.set('LEDGER');
      this.selectedLedgerId.set(opt.id);
      this.selectedGroupId.set(null);
    }
    void this.reload();
  }

  removeSelectedRows(): void {
    const marked = this.selectedRowKeys();
    const batch: string[] = [];
    if (marked.size > 0) {
      for (const id of marked) batch.push(id);
      this.selectedRowKeys.set(new Set());
    } else if (this.partySummaryMode()) {
      const party = this.visiblePartySummaries()[this.selectedIndex()];
      if (party) batch.push(party.ledgerId);
    } else {
      const bill = this.filteredBills()[this.selectedIndex()];
      if (bill) batch.push(bill.id);
    }
    if (batch.length > 0) {
      this.removedRowBatches.update((prev) => [...prev, batch]);
      this.clampSelection();
    }
  }

  restoreLastRemovedBatch(): void {
    const batches = this.removedRowBatches();
    if (batches.length > 0) {
      this.removedRowBatches.set(batches.slice(0, -1));
    }
  }

  restoreAllRemovedRows(): void {
    this.removedRowBatches.set([]);
    this.selectedRowKeys.set(new Set());
  }

  async reload(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const isDefaultBuckets =
        this.bucketsSpec().trim() === '' || this.bucketsSpec().trim() === '0-30,31-60,61-90,90+';
      const data = await this.reportsService.getBillsAgeing(companyId, {
        type: this.ageingType(),
        asOfDate: this.asOfDate(),
        ageingBy: this.ageingBy() !== 'DUE_DATE' ? this.ageingBy() : undefined,
        buckets: !isDefaultBuckets ? this.bucketsSpec() : undefined,
        ledgerId: this.selectedLedgerId(),
        groupId: this.selectedGroupId(),
        includeOptional: this.includeOptional() || undefined,
        includePostDated: this.includePostDated() || undefined,
        roundingScale:
          this.roundingScale() !== 'UNITS' && this.roundingScale() !== 'ACTUAL'
            ? this.roundingScale()
            : undefined,
      });
      this.report.set(data);
      this.clampSelection();
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  private saveCurrentFrameState(): void {
    const frameId = this.overlayFrameId();
    if (!frameId) return;
    this.navStack.saveFrameState<BillsAgeingSavedState>(frameId, {
      ageingType: this.ageingType(),
      viewMode: this.viewMode(),
      ledgerId: this.selectedLedgerId(),
      groupId: this.selectedGroupId(),
      asOfDate: this.asOfDate(),
      ageingBy: this.ageingBy(),
      bucketsSpec: this.bucketsSpec(),
      selectedIndex: this.selectedIndex(),
      partySummaryMode: this.partySummaryMode(),
    });
  }

  drillBill(bill: AgeingBillRowDto): void {
    this.saveCurrentFrameState();
    if (bill.voucherId) {
      if (this.embeddedOverlay() || this.companyContext.hasUnsavedDraft()) {
        this.navStack.push({
          title: `Voucher Alteration: ${bill.billName}`,
          route: `/app/vouchers/${bill.voucherId}`,
          params: { voucherId: bill.voucherId },
        });
        return;
      }
      void this.router.navigate(['/app/vouchers', bill.voucherId]);
      return;
    }
    this.navStack.push({
      title: `Ledger Monthly Summary: ${bill.partyName}`,
      route: '/app/reports/account-books',
      params: {
        bookType: 'LEDGER_VOUCHERS',
        ledgerId: bill.ledgerId,
        ledgerName: bill.partyName,
        view: 'MONTHLY',
      },
    });
  }

  drillParty(party: AgeingPartySummaryDto): void {
    this.saveCurrentFrameState();
    this.selectedLedgerId.set(party.ledgerId);
    this.viewMode.set('LEDGER');
    this.partySummaryMode.set(false);
    void this.reload();
  }

  drillOnAccount(ledgerId: string, partyName: string): void {
    this.saveCurrentFrameState();
    this.navStack.push({
      title: `Ledger Monthly Summary: ${partyName}`,
      route: '/app/reports/account-books',
      params: {
        bookType: 'LEDGER_VOUCHERS',
        ledgerId,
        ledgerName: partyName,
        view: 'MONTHLY',
      },
    });
  }

  resolveReportSlug(): PrintableReportType {
    if (this.viewMode() === 'AGEING') {
      return 'ageing';
    }
    return this.ageingType() === 'RECEIVABLES' ? 'bills-receivable' : 'bills-payable';
  }

  private buildPdfPayload(): Record<string, unknown> {
    return {
      type: this.ageingType(),
      asOfDate: this.asOfDate(),
      ageingBy: this.ageingBy(),
      buckets: this.bucketsSpec(),
      ledgerId: this.selectedLedgerId(),
      groupId: this.selectedGroupId(),
      includeOptional: this.includeOptional(),
      includePostDated: this.includePostDated(),
      roundingScale: this.roundingScale(),
    };
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.resolveReportSlug();
    await this.reportsService.printReportPdf(
      companyId,
      slug,
      this.buildPdfPayload(),
      `${slug}_${this.asOfDate()}.pdf`,
    );
    this.statusMessage.set('Print preview prepared for Outstandings / Ageing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.resolveReportSlug();
    await this.reportsService.exportReportPdf(
      companyId,
      slug,
      this.buildPdfPayload(),
      `${slug}_${this.asOfDate()}.pdf`,
    );
    this.statusMessage.set('Bills Outstandings / Ageing PDF exported cleanly.');
  }

  @HostListener('document:keydown', ['$event'])
  onKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen() || isEditableTextElement(event.target)) return;
    if (this.navStack.hasOverlays() && !this.embeddedOverlay()) return;

    const totalRows = this.partySummaryMode()
      ? this.visiblePartySummaries().length
      : this.filteredBills().length;
    if (totalRows === 0) return;

    if ((event.ctrlKey || event.metaKey) && !event.altKey) {
      if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.selectedIndex.set(0);
        return;
      }
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.selectedIndex.set(totalRows - 1);
        return;
      }
      if (event.code === 'Space' || event.key === ' ') {
        event.preventDefault();
        const allIds = this.partySummaryMode()
          ? this.visiblePartySummaries().map((p) => p.ledgerId)
          : this.filteredBills().map((b) => b.id);
        const current = this.selectedRowKeys();
        if (current.size === allIds.length) {
          this.selectedRowKeys.set(new Set());
        } else {
          this.selectedRowKeys.set(new Set(allIds));
        }
        return;
      }
    }

    if (event.altKey || event.ctrlKey || event.metaKey) return;

    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedIndex.set(Math.min(totalRows - 1, this.selectedIndex() + 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedIndex.set(Math.max(0, this.selectedIndex() - 1));
    } else if (event.key === 'Home') {
      event.preventDefault();
      this.selectedIndex.set(0);
    } else if (event.key === 'End') {
      event.preventDefault();
      this.selectedIndex.set(totalRows - 1);
    } else if (event.code === 'Space' || event.key === ' ') {
      event.preventDefault();
      const rowId = this.partySummaryMode()
        ? this.visiblePartySummaries()[this.selectedIndex()]?.ledgerId
        : this.filteredBills()[this.selectedIndex()]?.id;
      if (rowId) {
        const next = new Set(this.selectedRowKeys());
        if (next.has(rowId)) {
          next.delete(rowId);
        } else {
          next.add(rowId);
        }
        this.selectedRowKeys.set(next);
        this.selectedIndex.set(Math.min(totalRows - 1, this.selectedIndex() + 1));
      }
    } else if (event.key === 'Enter') {
      event.preventDefault();
      if (this.partySummaryMode()) {
        const party = this.visiblePartySummaries()[this.selectedIndex()];
        if (party) this.drillParty(party);
      } else {
        const bill = this.filteredBills()[this.selectedIndex()];
        if (bill) this.drillBill(bill);
      }
    }
  }

  private clampSelection(): void {
    const max = this.partySummaryMode()
      ? this.visiblePartySummaries().length
      : this.filteredBills().length;
    if (max === 0) {
      this.selectedIndex.set(0);
    } else if (this.selectedIndex() >= max) {
      this.selectedIndex.set(max - 1);
    }
  }

  private buildPartySummariesFromBills(
    bills: readonly AgeingBillRowDto[],
  ): readonly AgeingPartySummaryDto[] {
    const scale = this.companyContext.currencyScale();
    const map = new Map<string, AgeingBillRowDto[]>();
    for (const b of bills) {
      const list = map.get(b.ledgerId) ?? [];
      list.push(b);
      map.set(b.ledgerId, list);
    }
    const defs = this.activeBucketDefinitions();
    const out: AgeingPartySummaryDto[] = [];
    for (const [ledgerId, list] of map.entries()) {
      const first = list[0];
      const dynamicBucketAmounts: Record<string, string> = {};
      for (const def of defs) {
        dynamicBucketAmounts[def.code] = exactSumStrings(
          list.map((b) => b.dynamicBucketAmounts?.[def.code] ?? '0.00'),
          scale,
        );
      }
      out.push({
        ledgerId,
        partyName: first.partyName,
        partyGstin: first.partyGstin,
        billCount: list.length,
        bucket0To30: exactSumStrings(
          list.map((b) => b.bucket0To30),
          scale,
        ),
        bucket31To60: exactSumStrings(
          list.map((b) => b.bucket31To60),
          scale,
        ),
        bucket61To90: exactSumStrings(
          list.map((b) => b.bucket61To90),
          scale,
        ),
        bucketOver90: exactSumStrings(
          list.map((b) => b.bucketOver90),
          scale,
        ),
        totalPending: exactSumStrings(
          list.map((b) => b.pendingAmount),
          scale,
        ),
        onAccountAmount: '0.00',
        dynamicBucketAmounts,
      });
    }
    return out;
  }
}
