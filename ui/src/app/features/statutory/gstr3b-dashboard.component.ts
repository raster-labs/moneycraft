import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { ReportsService } from '../reports/reports.service';
import {
  GstRegistrationMaster,
  Gstr3bReportDto,
  Gstr3bTaxBucketDto,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

@Component({
  selector: 'mc-gstr3b-dashboard',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    IndianCurrencyPipe,
    CodeBadgeComponent,
    ReportOutputModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="gstr3b-page">
      <header class="mc-card report-header">
        <div>
          <span class="return-pill">Form GSTR-3B &bull; Tables 3.1 / 3.2 / 4 / 5 / 6.1 (Rule 88A)</span>
          <h1>GSTR-3B Liability, Eligible ITC &amp; Net Tax Payable</h1>
          <p class="period-caption">
            Period: <strong>{{ fromDate() }}</strong> to <strong>{{ toDate() }}</strong>
            @if (activeGstin(); as gstin) {
              &bull; GSTIN: <mc-code-badge [code]="gstin" />
            }
          </p>
        </div>

        <div class="header-controls">
          <label class="inline-field">
            <span>From</span>
            <input
              type="date"
              class="mc-input"
              [ngModel]="fromDate()"
              (ngModelChange)="fromDate.set($event)"
            />
          </label>
          <label class="inline-field">
            <span>To</span>
            <input
              type="date"
              class="mc-input"
              [ngModel]="toDate()"
              (ngModelChange)="toDate.set($event)"
            />
          </label>
          <label class="inline-field">
            <span>Return Period (MMYYYY)</span>
            <input
              type="text"
              class="mc-input mc-code"
              [ngModel]="returnPeriod()"
              (ngModelChange)="returnPeriod.set($event)"
              placeholder="042025"
            />
          </label>
          @if (registrations().length > 0 || multiGstinEnabled()) {
            <label class="inline-field">
              <span>GSTIN</span>
              <select
                class="mc-input"
                aria-label="Select GSTIN Registration"
                data-testid="gstr3b-gstin-select"
                [ngModel]="selectedRegistrationId()"
                (focus)="ensureRegistrationsLoaded()"
                (ngModelChange)="onRegistrationChange($event)"
              >
                <option value="">All / Primary GSTIN</option>
                @for (reg of registrations(); track reg.id) {
                  <option [value]="reg.id">{{ reg.stateCode }} — {{ reg.gstin }}</option>
                }
              </select>
            </label>
          }
          <button type="button" class="mc-btn" (click)="reloadReport()">Refresh</button>
          <button
            type="button"
            class="mc-btn"
            data-testid="gstr3b-print-pdf-btn"
            (click)="reportOutputOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="gstr3b-export-json-btn"
            (click)="exportJson()"
          >
            Export JSON (Alt+E)
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div class="status-banner" data-testid="gstr3b-status-banner" role="status">{{ msg }}</div>
      }

      <!-- Live Rel 7.2 IMS Impact & Uncertain Transactions (Ctrl+J) Banner -->
      <section class="ims-impact-banner" data-testid="gstr3b-ims-banner">
        <div>
          <strong>TallyPrime Rel 7.2 Live IMS Feed:</strong>
          Table 4(A)(5) Eligible ITC reflects accepted supplier invoices net of partial ITC
          reductions; <em>Pending</em> invoices remain deferred.
          @if (report()?.imsItcReductionTotal; as red) {
            <span>
              &bull; IMS Partial Reduction:
              <strong class="mc-amount">{{ red | mcIndianCurrency }}</strong>
            </span>
          }
          @if ((report()?.uncertainCount ?? 0) > 0) {
            <span class="uncertain-chip" data-testid="gstr3b-uncertain-count">
              Uncertain: {{ report()?.uncertainCount }}
            </span>
          }
        </div>
        <div class="banner-links">
          <button
            type="button"
            class="mc-btn"
            data-testid="gstr3b-uncertain-jump-btn"
            (click)="jumpToUncertainTransactions()"
          >
            Uncertain Transactions (Ctrl+J)
          </button>
          <a routerLink="/app/statutory/ims" class="mc-btn mc-btn-primary">
            Open IMS Reconciliation
          </a>
          <a routerLink="/app/statutory/gstr1" class="mc-btn">GSTR-1</a>
          <a routerLink="/app/statutory/gstr9" class="mc-btn">GSTR-9 Annual</a>
        </div>
      </section>

      @if (loading()) {
        <div class="mc-card state-box">Computing GSTR-3B Tables 3.1, 3.2, 4, 5 &amp; 6.1...</div>
      } @else if (report(); as r) {
        <!-- Summary KPI Cards -->
        <section class="kpi-grid" aria-label="GSTR-3B Summary Totals">
          <article class="mc-card kpi-card">
            <span class="kpi-title">3.1(a) Outward Taxable Liability</span>
            <span class="mc-amount kpi-big" data-testid="gstr3b-outward-tax">
              {{ r.outwardTaxable.totalTax | mcIndianCurrency }}
            </span>
          </article>

          <article class="mc-card kpi-card">
            <span class="kpi-title">3.1(d) Inward Reverse Charge (RCM — Cash Only)</span>
            <span class="mc-amount kpi-big" data-testid="gstr3b-rcm-tax">
              {{ r.inwardRcm.totalTax | mcIndianCurrency }}
            </span>
          </article>

          <article class="mc-card kpi-card">
            <span class="kpi-title">4(A) Eligible Input Tax Credit (ITC)</span>
            <span class="mc-amount kpi-big kpi-teal" data-testid="gstr3b-eligible-itc">
              {{ r.eligibleItc.totalTax | mcIndianCurrency }}
            </span>
          </article>

          <article class="mc-card kpi-card">
            <span class="kpi-title">6.1 Net Tax Payable</span>
            <span class="mc-amount kpi-big kpi-navy" data-testid="gstr3b-net-payable">
              {{ r.netTaxPayable.totalTax | mcIndianCurrency }}
            </span>
          </article>
        </section>

        <!-- Table 3.1 & Table 4 Head-Wise Tax Schedule -->
        <section class="mc-card table-card">
          <header class="card-subhead">
            <h2>Table 3.1 (a–e) &amp; Table 4 (A–C) — Outward Liability, RCM &amp; Eligible ITC</h2>
          </header>
          <table class="mc-table" data-testid="gstr3b-schedule-table">
            <thead>
              <tr>
                <th>GSTR-3B Section</th>
                <th class="num-col">Taxable Value</th>
                <th class="num-col">Integrated Tax (IGST)</th>
                <th class="num-col">Central Tax (CGST)</th>
                <th class="num-col">State / UT Tax (SGST)</th>
                <th class="num-col">Cess</th>
                <th class="num-col">Total Tax</th>
              </tr>
            </thead>
            <tbody>
              <tr data-testid="gstr3b-row-outward">
                <td><strong>3.1(a) Outward taxable supplies (other than zero rated, nil, exempt)</strong></td>
                <td class="mc-amount num-col">{{ (r.outwardTaxable.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.outwardTaxable.igstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.outwardTaxable.cgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.outwardTaxable.sgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.outwardTaxable.cessAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col"><strong>{{ r.outwardTaxable.totalTax | mcIndianCurrency }}</strong></td>
              </tr>

              @if (r.outwardZeroRated; as zr) {
                <tr data-testid="gstr3b-row-zero-rated">
                  <td><strong>3.1(b) Outward taxable supplies (zero rated — Exports / SEZ)</strong></td>
                  <td class="mc-amount num-col">{{ (zr.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ zr.igstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ zr.cgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ zr.sgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ zr.cessAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col"><strong>{{ zr.totalTax | mcIndianCurrency }}</strong></td>
                </tr>
              }

              @if (r.outwardNilExempt; as ne) {
                <tr data-testid="gstr3b-row-nil-exempt">
                  <td><strong>3.1(c) Other outward supplies (Nil rated, exempted)</strong></td>
                  <td class="mc-amount num-col">{{ (ne.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ne.igstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ne.cgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ne.sgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ne.cessAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col"><strong>{{ ne.totalTax | mcIndianCurrency }}</strong></td>
                </tr>
              }

              <tr data-testid="gstr3b-row-rcm">
                <td><strong>3.1(d) Inward supplies (liable to reverse charge)</strong></td>
                <td class="mc-amount num-col">{{ (r.inwardRcm.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.inwardRcm.igstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.inwardRcm.cgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.inwardRcm.sgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.inwardRcm.cessAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col"><strong>{{ r.inwardRcm.totalTax | mcIndianCurrency }}</strong></td>
              </tr>

              @if (r.outwardNonGst; as ng) {
                <tr data-testid="gstr3b-row-non-gst">
                  <td><strong>3.1(e) Non-GST outward supplies</strong></td>
                  <td class="mc-amount num-col">{{ (ng.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ng.igstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ng.cgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ng.sgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ ng.cessAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col"><strong>{{ ng.totalTax | mcIndianCurrency }}</strong></td>
                </tr>
              }

              <tr data-testid="gstr3b-row-itc">
                <td><strong>4(A) Eligible ITC Total (IMS Accepted + RCM Eligible)</strong></td>
                <td class="mc-amount num-col">{{ (r.eligibleItc.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.eligibleItc.igstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.eligibleItc.cgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.eligibleItc.sgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.eligibleItc.cessAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col"><strong>{{ r.eligibleItc.totalTax | mcIndianCurrency }}</strong></td>
              </tr>

              @for (item of table4aBreakdownRows(); track item.key) {
                <tr class="sub-row" [attr.data-testid]="'gstr3b-row-4a-' + item.key">
                  <td class="indent-cell">{{ item.label }}</td>
                  <td class="mc-amount num-col">{{ (item.bucket.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ item.bucket.igstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ item.bucket.cgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ item.bucket.sgstAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ item.bucket.cessAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ item.bucket.totalTax | mcIndianCurrency }}</td>
                </tr>
              }

              <tr data-testid="gstr3b-row-itc-reversed">
                <td><strong>4(B) ITC Reversed (Rule 42/43 &amp; Section 17(5) Ineligible)</strong></td>
                <td class="mc-amount num-col">{{ (r.itcReversed.taxableValue ?? '0.00') | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.itcReversed.igstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.itcReversed.cgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.itcReversed.sgstAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col">{{ r.itcReversed.cessAmount | mcIndianCurrency }}</td>
                <td class="mc-amount num-col"><strong>{{ r.itcReversed.totalTax | mcIndianCurrency }}</strong></td>
              </tr>

              <tr class="net-row" data-testid="gstr3b-row-net-payable">
                <td><strong>6.1 Net Tax Payable (Outward + RCM &minus; Net Eligible ITC)</strong></td>
                <td class="num-col">—</td>
                <td class="mc-amount num-col"><strong>{{ r.netTaxPayable.igstAmount | mcIndianCurrency }}</strong></td>
                <td class="mc-amount num-col"><strong>{{ r.netTaxPayable.cgstAmount | mcIndianCurrency }}</strong></td>
                <td class="mc-amount num-col"><strong>{{ r.netTaxPayable.sgstAmount | mcIndianCurrency }}</strong></td>
                <td class="mc-amount num-col"><strong>{{ r.netTaxPayable.cessAmount | mcIndianCurrency }}</strong></td>
                <td class="mc-amount num-col"><strong>{{ r.netTaxPayable.totalTax | mcIndianCurrency }}</strong></td>
              </tr>
            </tbody>
          </table>
        </section>

        <div class="two-col">
          <!-- Table 3.2 Inter-State Unregistered / Composition / UIN -->
          <section class="mc-card table-card" data-testid="gstr3b-table32-panel">
            <header class="card-subhead">
              <h2>Table 3.2 — Inter-State Supplies to Unregistered, Composition &amp; UIN Holders</h2>
            </header>
            <table class="mc-table" data-testid="gstr3b-table32">
              <thead>
                <tr>
                  <th>Recipient Category</th>
                  <th>Place of Supply</th>
                  <th class="num-col">Taxable Value</th>
                  <th class="num-col">IGST</th>
                </tr>
              </thead>
              <tbody>
                @for (row of r.table32InterStateUnregistered ?? []; track row.recipientCategory + row.placeOfSupply + $index) {
                  <tr>
                    <td>{{ row.recipientCategory }}</td>
                    <td><mc-code-badge [code]="row.placeOfSupply" /></td>
                    <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="4" class="empty-cell">No Table 3.2 inter-state unregistered/composition/UIN supplies.</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>

          <!-- Table 5 Exempt, Nil-Rated & Non-GST Inward Supplies -->
          <section class="mc-card table-card" data-testid="gstr3b-table5-panel">
            <header class="card-subhead">
              <h2>Table 5 — Values of Exempt, Nil-Rated &amp; Non-GST Inward Supplies</h2>
            </header>
            @if (r.table5ExemptNilNonGst; as t5) {
              <table class="mc-table" data-testid="gstr3b-table5">
                <thead>
                  <tr>
                    <th>Nature of Inward Supplies</th>
                    <th class="num-col">Inter-State Supplies</th>
                    <th class="num-col">Intra-State Supplies</th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <td>From Composition Supplier, Exempt &amp; Nil-Rated</td>
                    <td class="mc-amount num-col">{{ t5.compositionExemptNilInterState | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ t5.compositionExemptNilIntraState | mcIndianCurrency }}</td>
                  </tr>
                  <tr>
                    <td>Non-GST Inward Supplies</td>
                    <td class="mc-amount num-col">{{ t5.nonGstInterState | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ t5.nonGstIntraState | mcIndianCurrency }}</td>
                  </tr>
                </tbody>
              </table>
            }
          </section>
        </div>

        <!-- Table 6.1 Payment of Tax (CGST Rule 88A Cross-Utilization & RCM Cash-Only) -->
        <section class="mc-card table-card" data-testid="gstr3b-table61-panel">
          <header class="card-subhead">
            <h2>Table 6.1 — Payment of Tax (CGST Rule 88A ITC Cross-Utilization &amp; RCM Cash-Only)</h2>
          </header>
          <table class="mc-table" data-testid="gstr3b-table61">
            <thead>
              <tr>
                <th>Tax Head</th>
                <th>Supply Category</th>
                <th class="num-col">Tax Payable</th>
                <th class="num-col">ITC: IGST</th>
                <th class="num-col">ITC: CGST</th>
                <th class="num-col">ITC: SGST</th>
                <th class="num-col">ITC: Cess</th>
                <th class="num-col">Paid in Cash</th>
                <th class="num-col">Interest / Late Fee</th>
              </tr>
            </thead>
            <tbody>
              @for (p of r.table61PaymentOfTax ?? []; track p.taxHead + p.supplyCategory + $index) {
                <tr [class.rcm-cash-row]="p.supplyCategory.toUpperCase().includes('RCM')">
                  <td><mc-code-badge [code]="p.taxHead" /></td>
                  <td>{{ p.supplyCategory }}</td>
                  <td class="mc-amount num-col">{{ p.taxPayable | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ p.paidThroughIgstItc | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ p.paidThroughCgstItc | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ p.paidThroughSgstItc | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ p.paidThroughCessItc | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col"><strong>{{ p.paidInCash | mcIndianCurrency }}</strong></td>
                  <td class="mc-amount num-col">
                    {{ p.interestAmount | mcIndianCurrency }} / {{ p.lateFeeAmount | mcIndianCurrency }}
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="9" class="empty-cell">No Table 6.1 tax payment breakup computed.</td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      }

      <mc-report-output-modal
        [open]="reportOutputOpen()"
        reportTitle="Form GSTR-3B Monthly Summary"
        [boundsLabel]="fromDate() + ' to ' + toDate() + ' (Period ' + returnPeriod() + ')'"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="reportOutputOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .gstr3b-page {
      display: flex;
      flex-direction: column;
      gap: 0.85rem;
    }

    .report-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .report-header h1 {
      margin: 0.2rem 0;
      font-size: 1.05rem;
      font-weight: 700;
      color: #ffffff;
    }

    .return-pill {
      font-size: 0.72rem;
      font-weight: 700;
      color: #4ce1bd;
      text-transform: uppercase;
      letter-spacing: 0.04em;
    }

    .period-caption {
      margin: 0;
      font-size: 0.78rem;
      color: #d3e5ee;
      display: flex;
      align-items: center;
      gap: 0.4rem;
    }

    .header-controls {
      display: flex;
      align-items: end;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .inline-field {
      display: flex;
      flex-direction: column;
      gap: 0.18rem;
      font-size: 0.72rem;
      font-weight: 600;
      color: #d3e5ee;
    }

    .status-banner {
      padding: 0.55rem 0.9rem;
      border-radius: 6px;
      background: #ebfbf5;
      border: 1px solid #22b69c;
      color: #006d68;
      font-size: 0.82rem;
      font-weight: 600;
    }

    .ims-impact-banner {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
      padding: 0.65rem 1rem;
      border-radius: 6px;
      background: #eaf7f5;
      border: 1px solid #9bd8ce;
      font-size: 0.82rem;
      color: #142f42;
    }

    .uncertain-chip {
      margin-left: 0.5rem;
      padding: 0.1rem 0.5rem;
      border-radius: 999px;
      background: #fff3d6;
      color: #8a5300;
      font-weight: 700;
      font-size: 0.74rem;
    }

    .banner-links {
      display: flex;
      flex-wrap: wrap;
      gap: 0.45rem;
    }

    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(215px, 1fr));
      gap: 0.75rem;
    }

    .kpi-card {
      padding: 0.75rem 0.95rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .kpi-title {
      font-size: 0.76rem;
      font-weight: 600;
      color: #4f6775;
    }

    .kpi-big {
      font-size: 1.08rem;
      font-weight: 700;
      color: #142f42;
    }

    .kpi-teal {
      color: #006d68;
    }

    .kpi-navy {
      color: #142f42;
    }

    .two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.85rem;
    }

    @media (max-width: 980px) {
      .two-col {
        grid-template-columns: 1fr;
      }
    }

    .table-card {
      overflow: hidden;
    }

    .card-subhead {
      padding: 0.65rem 1rem;
      background: #f6faf9;
      border-bottom: 1px solid #d4e2e0;
    }

    .card-subhead h2 {
      margin: 0;
      font-size: 0.86rem;
      font-weight: 700;
      color: #142f42;
    }

    .num-col {
      text-align: right;
    }

    .sub-row {
      background: #fafdfd;
    }

    .indent-cell {
      padding-left: 1.75rem;
      color: #3f5866;
      font-size: 0.82rem;
    }

    .net-row {
      background: #f0faf8;
    }

    .rcm-cash-row {
      background: #fff9eb;
    }

    .empty-cell {
      text-align: center;
      padding: 1rem;
      color: #5b7280;
    }

    .state-box {
      padding: 1.5rem;
      font-weight: 600;
      color: #142f42;
    }
  `,
})
export class Gstr3bDashboardComponent implements OnInit {
  private readonly statutoryService = inject(StatutoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly loading = signal<boolean>(false);
  readonly report = signal<Gstr3bReportDto | null>(null);
  readonly registrations = signal<readonly GstRegistrationMaster[]>([]);
  readonly selectedRegistrationId = signal<string>('');
  readonly fromDate = signal<string>('2025-04-01');
  readonly toDate = signal<string>('2025-04-30');
  readonly returnPeriod = signal<string>('042025');
  readonly statusMessage = signal<string | null>(null);
  readonly reportOutputOpen = signal<boolean>(false);

  readonly activeGstin = computed(
    () => this.report()?.gstin ?? this.companyContext.activeCompany()?.features.gstin ?? '',
  );
  readonly multiGstinEnabled = computed(() =>
    Boolean(this.companyContext.activeCompany()?.features.multiGstinEnabled),
  );

  readonly table4aBreakdownRows = computed<
    readonly { readonly key: string; readonly label: string; readonly bucket: Gstr3bTaxBucketDto }[]
  >(() => {
    const map = this.report()?.itcTable4aBreakdown;
    if (!map) return [];
    const labels: Readonly<Record<string, string>> = {
      '4A(1)': '4(A)(1) Import of goods',
      '4A(2)': '4(A)(2) Import of services',
      '4A(3)': '4(A)(3) Inward supplies liable to reverse charge (RCM)',
      '4A(4)': '4(A)(4) Inward supplies from ISD',
      '4A(5)': '4(A)(5) All other ITC (Net of IMS decisions)',
    };
    return Object.entries(map).map(([key, bucket]) => ({
      key,
      label: labels[key] ?? key,
      bucket,
    }));
  });

  private registrationsLoaded = false;

  constructor() {
    const unbindExport = this.shortcutRegistry.bindHandler('menu.export', 'SCREEN', () => {
      void this.exportJson();
      return true;
    });
    const unbindExceptions = this.shortcutRegistry.bindHandler('report.exceptions', 'SCREEN', () => {
      this.jumpToUncertainTransactions();
      return true;
    });
    const unbindPrint = this.shortcutRegistry.bindHandler('print.current', 'SCREEN', () => {
      this.reportOutputOpen.set(true);
      return true;
    });
    this.destroyRef.onDestroy(() => {
      unbindExport();
      unbindExceptions();
      unbindPrint();
    });
  }

  ngOnInit(): void {
    const pFrom = this.companyContext.periodFrom();
    this.fromDate.set(pFrom);
    this.toDate.set(this.companyContext.periodTo());
    if (/^\d{4}-\d{2}/.test(pFrom)) {
      this.returnPeriod.set(`${pFrom.slice(5, 7)}${pFrom.slice(0, 4)}`);
    }
    void this.reloadReport();
  }

  async ensureRegistrationsLoaded(): Promise<void> {
    if (this.registrationsLoaded) {
      return;
    }
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.registrationsLoaded = true;
    try {
      const list = await this.statutoryService.listGstRegistrations(companyId);
      this.registrations.set(list);
    } catch {
      this.registrations.set([]);
    }
  }

  onRegistrationChange(registrationId: string): void {
    this.selectedRegistrationId.set(registrationId);
    void this.reloadReport();
  }

  async reloadReport(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.loading.set(true);
    try {
      const res = await this.statutoryService.getGstr3b(companyId, {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      });
      this.report.set(res);
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  async exportJson(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.statutoryService.exportGstr3b(companyId, {
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      returnPeriod: this.returnPeriod(),
      gstRegistrationId: this.selectedRegistrationId() || null,
    });
    this.statusMessage.set(`Exported GSTN GSTR-3B Offline JSON (${this.returnPeriod()}).`);
  }

  jumpToUncertainTransactions(): void {
    void this.router.navigate(['/app/statutory/gstr1'], { queryParams: { view: 'uncertain' } });
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'gstr-3b',
      {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `GSTR3B_${this.returnPeriod()}.pdf`,
    );
    this.statusMessage.set('Opened Form GSTR-3B deterministic PDF for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'gstr-3b',
      {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `GSTR3B_${this.returnPeriod()}.pdf`,
    );
    this.statusMessage.set('Downloaded Form GSTR-3B deterministic PDF.');
  }
}
