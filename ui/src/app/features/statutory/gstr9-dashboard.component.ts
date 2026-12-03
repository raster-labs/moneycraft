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
import { CompanyContextStore, FiscalYearSummary } from '../../state/company-context.store';
import { ReportsService } from '../reports/reports.service';
import {
  GstRegistrationMaster,
  Gstr9ExportFormat,
  Gstr9ReportDto,
  Gstr9SectionsScope,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function isValidUuid(value: string | null | undefined): value is string {
  return typeof value === 'string' && UUID_PATTERN.test(value.trim());
}

@Component({
  selector: 'mc-gstr9-dashboard',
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
    <div class="gstr9-page">
      <header class="mc-card report-header">
        <div>
          <span class="return-pill">TallyPrime Rel 7.2 Parity &bull; One-Click Form GSTR-9</span>
          <h1>GSTR-9 Annual Return Dashboard (Tables 4–18 + Variance)</h1>
          <p class="period-caption">
            Fiscal Year: <strong>{{ activeFyLabel() }}</strong>
            @if (report()?.gstin; as gstin) {
              &bull; GSTIN: <mc-code-badge [code]="gstin" />
            }
            @if (lastExportBanner(); as msg) {
              &bull; <span class="export-status" data-testid="gstr9-export-status">{{ msg }}</span>
            }
          </p>
        </div>

        <div class="header-controls">
          <label class="inline-field">
            <span>Fiscal Year</span>
            <select
              class="mc-input mc-code"
              data-testid="gstr9-fy-select"
              [ngModel]="fiscalYearId()"
              (focus)="ensureFiscalYearsLoaded()"
              (ngModelChange)="onFiscalYearChange($event)"
            >
              @if (fiscalYears().length === 0) {
                <option [value]="fiscalYearId()">{{ fiscalYearId() || 'Active Fiscal Year' }}</option>
              }
              @for (fy of fiscalYears(); track fy.id) {
                <option [value]="fy.id">{{ fy.displayLabel || fy.code }} ({{ fy.startDate }} .. {{ fy.endDate }})</option>
              }
            </select>
          </label>

          <label class="inline-field">
            <span>GSTIN</span>
            <select
              class="mc-input"
              data-testid="gstr9-gstin-select"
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

          <label class="inline-field">
            <span>Export Scope</span>
            <select
              class="mc-input"
              data-testid="gstr9-sections-select"
              [ngModel]="sectionsScope()"
              (ngModelChange)="onSectionsScopeChange($event)"
            >
              <option value="ALL_SECTIONS">All Sections (Tables 4–18)</option>
              <option value="HSN_ONLY">HSN Only (Tables 17 &amp; 18)</option>
            </select>
          </label>

          <button type="button" class="mc-btn" (click)="reloadReport()">Refresh</button>
          <button
            type="button"
            class="mc-btn"
            data-testid="gstr9-print-pdf-btn"
            (click)="reportOutputOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>

          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="gstr9-export-xlsx-btn"
            (click)="exportReturn('XLSX')"
          >
            One-Click Export .xlsx (Offline Tool)
          </button>

          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="gstr9-export-json-btn"
            (click)="exportReturn('JSON')"
          >
            One-Click Export .json (Portal)
          </button>
        </div>
      </header>

      @if (loading()) {
        <div class="mc-card state-box">Compiling Annual GSTR-9 Tables 4 through 18 &amp; Variance...</div>
      } @else if (report(); as r) {
        <section class="kpi-grid" aria-label="GSTR-9 Annual Summary">
          <article class="mc-card kpi-card">
            <span class="kpi-label">Part II Table 4 — Outward Taxable</span>
            <span class="mc-amount kpi-val" data-testid="gstr9-outward-taxable">
              {{ r.totalOutwardTaxable | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Table 4 — Total Outward Tax</span>
            <span class="mc-amount kpi-val">{{ r.totalOutwardTax | mcIndianCurrency }}</span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Part III Table 6 — ITC Availed</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="gstr9-itc-availed">
              {{ r.totalItcAvailed | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Table 7 — ITC Reversed</span>
            <span class="mc-amount kpi-val">{{ r.totalItcReversed | mcIndianCurrency }}</span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Table 9 — Net Tax Payable</span>
            <span class="mc-amount kpi-val">{{ r.netTaxPayable | mcIndianCurrency }}</span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Table 8 — Books vs Portal Diff</span>
            <span class="mc-amount kpi-val">{{ r.reconciliationDifference | mcIndianCurrency }}</span>
          </article>
        </section>

        <!-- Books vs GSTR-1 vs GSTR-3B Annual Reconciliation Variance -->
        <section class="mc-card section-card" data-testid="gstr9-variance-panel">
          <header class="card-subhead">
            <h2>Annual Reconciliation Variance — Books vs GSTR-1 vs GSTR-3B</h2>
            <div class="footer-links">
              <button type="button" class="mc-btn" (click)="jumpToUncertainTransactions()">
                Uncertain (Ctrl+J)
              </button>
              <a routerLink="/app/statutory/gstr1" class="mc-btn">GSTR-1</a>
              <a routerLink="/app/statutory/gstr3b" class="mc-btn">GSTR-3B</a>
            </div>
          </header>
          <table class="mc-table" data-testid="gstr9-variance-table">
            <thead>
              <tr>
                <th>Metric</th>
                <th class="num-col">Books of Accounts</th>
                <th class="num-col">Form GSTR-1</th>
                <th class="num-col">Form GSTR-3B</th>
                <th class="num-col">Books &minus; GSTR-1</th>
                <th class="num-col">GSTR-1 &minus; GSTR-3B</th>
              </tr>
            </thead>
            <tbody>
              @for (v of r.reconciliationVariance ?? []; track v.metric) {
                <tr>
                  <td><strong>{{ v.metric }}</strong></td>
                  <td class="mc-amount num-col">{{ v.booksAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ v.gstr1Amount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ v.gstr3bAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ v.booksVsGstr1Diff | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ v.gstr1VsGstr3bDiff | mcIndianCurrency }}</td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="6" class="empty-cell">Zero variance rows reported for selected FY.</td>
                </tr>
              }
            </tbody>
          </table>
        </section>

        @if (sectionsScope() === 'ALL_SECTIONS') {
          <!-- Part II: Tables 4 & 5 -->
          <div class="two-col">
            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part II — Table 4: Outward &amp; RCM Supplies (Tax Payable)</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table4">
                <thead>
                  <tr>
                    <th>Sub-Table</th>
                    <th>Nature of Supplies</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.table4Outward; track row.tableCode) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Table 4 outward entries in FY.</td></tr>
                  }
                </tbody>
              </table>
            </section>

            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part II — Table 5: Outward Supplies (Tax NOT Payable — Exempt / Nil / Non-GST)</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table5">
                <thead>
                  <tr>
                    <th>Sub-Table</th>
                    <th>Description</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.table5Exempt ?? []; track row.tableCode) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Table 5 non-taxable supplies in FY.</td></tr>
                  }
                </tbody>
              </table>
            </section>
          </div>

          <!-- Part III: Tables 6 & 7 -->
          <div class="two-col">
            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part III — Table 6: Details of ITC Availed During FY</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table6">
                <thead>
                  <tr>
                    <th>Sub-Table</th>
                    <th>ITC Description</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                    <th class="num-col">Cess</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.table6ItcAvailed; track row.tableCode) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cessAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Table 6 ITC rows in FY.</td></tr>
                  }
                </tbody>
              </table>
            </section>

            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part III — Table 7: Details of ITC Reversed &amp; Ineligible ITC</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table7">
                <thead>
                  <tr>
                    <th>Sub-Table</th>
                    <th>Reversal Rule</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                    <th class="num-col">Cess</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.table7ItcReversed ?? []; track row.tableCode) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cessAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Table 7 ITC reversals in FY.</td></tr>
                  }
                </tbody>
              </table>
            </section>
          </div>

          <!-- Part III Table 8 & Part IV Table 9 -->
          <div class="two-col">
            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part III — Table 8: Other ITC-Related Info (8A GSTR-2B/IMS vs 8B vs 8D)</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table8">
                <thead>
                  <tr>
                    <th>Sub-Table</th>
                    <th>Description</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                    <th class="num-col">Cess</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.table8Reconciliation ?? []; track row.tableCode) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cessAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Table 8 ITC reconciliation entries.</td></tr>
                  }
                </tbody>
              </table>
            </section>

            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part IV — Table 9: Tax Paid as Declared in GSTR-3B</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table9">
                <thead>
                  <tr>
                    <th>Sub-Table</th>
                    <th>Description</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                    <th class="num-col">Cess</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.table9TaxPaid ?? []; track row.tableCode) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cessAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Table 9 tax paid entries.</td></tr>
                  }
                </tbody>
              </table>
            </section>
          </div>

          <!-- Part V: Tables 10–14 -->
          <div class="two-col">
            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part V — Tables 10–13: Previous FY Amendments Declared in Next FY</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table10-13">
                <thead>
                  <tr>
                    <th>Table</th>
                    <th>Description</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.table10To13PriorFyAmendments ?? []; track row.tableCode) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Tables 10–13 prior FY amendment rows.</td></tr>
                  }
                </tbody>
              </table>
            </section>

            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>Part V &amp; VI — Tables 14 (Diff. Tax), 15 (Demands/Refunds) &amp; 16 (Composition)</h2>
              </header>
              <table class="mc-table" data-testid="gstr9-table14-16">
                <thead>
                  <tr>
                    <th>Table</th>
                    <th>Description</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (
                    row of [
                      ...(r.table14DifferentialTax ?? []),
                      ...(r.table15DemandsRefunds ?? []),
                      ...(r.table16CompositionDeemedSupply ?? [])
                    ];
                    track row.tableCode + $index
                  ) {
                    <tr>
                      <td><mc-code-badge [code]="row.tableCode" /></td>
                      <td>{{ row.description }}</td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="empty-cell">No Tables 14–16 entries.</td></tr>
                  }
                </tbody>
              </table>
            </section>
          </div>
        }

        <!-- Part VI: Table 17 (HSN Outward) & Table 18 (HSN Inward) -->
        <div class="two-col">
          <section class="mc-card section-card">
            <header class="card-subhead">
              <h2>Part VI — Table 17: HSN Wise Summary of Outward Supplies</h2>
            </header>
            <table class="mc-table" data-testid="gstr9-table17-hsn">
              <thead>
                <tr>
                  <th>HSN / SAC</th>
                  <th>UQC</th>
                  <th class="num-col">Total Qty</th>
                  <th class="num-col">Taxable Value</th>
                  <th class="num-col">IGST</th>
                  <th class="num-col">CGST</th>
                  <th class="num-col">SGST</th>
                </tr>
              </thead>
              <tbody>
                @for (h of r.table17HsnOutward; track h.hsnSacCode + h.uqcCode + $index) {
                  <tr>
                    <td><mc-code-badge [code]="h.hsnSacCode" /></td>
                    <td class="mc-code">{{ h.uqcCode || h.uqc }}</td>
                    <td class="mc-amount num-col">{{ h.totalQuantity || h.totalQty }}</td>
                    <td class="mc-amount num-col">{{ h.taxableValue | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ h.igstAmount | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ h.cgstAmount | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ h.sgstAmount | mcIndianCurrency }}</td>
                  </tr>
                } @empty {
                  <tr><td colspan="7" class="empty-cell">No annual HSN outward rows.</td></tr>
                }
              </tbody>
            </table>
          </section>

          <section class="mc-card section-card">
            <header class="card-subhead">
              <h2>Part VI — Table 18: HSN Wise Summary of Inward Supplies</h2>
            </header>
            <table class="mc-table" data-testid="gstr9-table18-hsn">
              <thead>
                <tr>
                  <th>HSN / SAC</th>
                  <th>UQC</th>
                  <th class="num-col">Total Qty</th>
                  <th class="num-col">Taxable Value</th>
                  <th class="num-col">IGST</th>
                  <th class="num-col">CGST</th>
                  <th class="num-col">SGST</th>
                </tr>
              </thead>
              <tbody>
                @for (h of r.table18HsnInward ?? []; track h.hsnSacCode + h.uqcCode + $index) {
                  <tr>
                    <td><mc-code-badge [code]="h.hsnSacCode" /></td>
                    <td class="mc-code">{{ h.uqcCode || h.uqc }}</td>
                    <td class="mc-amount num-col">{{ h.totalQuantity || h.totalQty }}</td>
                    <td class="mc-amount num-col">{{ h.taxableValue | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ h.igstAmount | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ h.cgstAmount | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ h.sgstAmount | mcIndianCurrency }}</td>
                  </tr>
                } @empty {
                  <tr><td colspan="7" class="empty-cell">No annual HSN inward rows.</td></tr>
                }
              </tbody>
            </table>
          </section>
        </div>
      }

      <mc-report-output-modal
        [open]="reportOutputOpen()"
        reportTitle="Form GSTR-9 Annual Return"
        [boundsLabel]="'FY ' + activeFyLabel() + ' (' + sectionsScope() + ')'"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="reportOutputOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .gstr9-page {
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
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .export-status {
      color: #4ce1bd;
      font-weight: 600;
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

    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
      gap: 0.65rem;
    }

    .kpi-card {
      padding: 0.7rem 0.9rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .kpi-label {
      font-size: 0.74rem;
      font-weight: 600;
      color: #4f6775;
    }

    .kpi-val {
      font-size: 1.02rem;
      font-weight: 700;
      color: #142f42;
    }

    .kpi-teal {
      color: #006d68;
    }

    .two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.85rem;
    }

    @media (max-width: 1080px) {
      .two-col {
        grid-template-columns: 1fr;
      }
    }

    .section-card {
      overflow: hidden;
    }

    .card-subhead {
      padding: 0.65rem 0.95rem;
      background: #f6faf9;
      border-bottom: 1px solid #d4e2e0;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .card-subhead h2 {
      margin: 0;
      font-size: 0.85rem;
      font-weight: 700;
      color: #142f42;
    }

    .footer-links {
      display: flex;
      gap: 0.45rem;
    }

    .num-col {
      text-align: right;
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
export class Gstr9DashboardComponent implements OnInit {
  private readonly statutoryService = inject(StatutoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly loading = signal<boolean>(false);
  readonly report = signal<Gstr9ReportDto | null>(null);
  readonly fiscalYears = signal<readonly FiscalYearSummary[]>([]);
  readonly registrations = signal<readonly GstRegistrationMaster[]>([]);
  readonly fiscalYearId = signal<string>('FY2025-26');
  readonly selectedRegistrationId = signal<string>('');
  readonly sectionsScope = signal<Gstr9SectionsScope>('ALL_SECTIONS');
  readonly lastExportBanner = signal<string | null>(null);
  readonly reportOutputOpen = signal<boolean>(false);

  private fiscalYearsLoaded = false;
  private registrationsLoaded = false;

  readonly activeFyLabel = computed(() => {
    const id = this.fiscalYearId();
    const match = this.fiscalYears().find((fy) => fy.id === id);
    if (match) {
      return match.displayLabel || match.code;
    }
    return this.report()?.financialYearLabel || id;
  });

  constructor() {
    const unbindExport = this.shortcutRegistry.bindHandler('menu.export', 'SCREEN', () => {
      void this.exportReturn('JSON');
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
    const periods = this.companyContext.periods();
    if (periods.length > 0 && periods[0].fiscalYearId) {
      this.fiscalYearId.set(periods[0].fiscalYearId);
    }
    void this.ensureFiscalYearsLoaded();
    void this.reloadReport();
  }

  async ensureFiscalYearsLoaded(): Promise<void> {
    if (this.fiscalYearsLoaded) return;
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.fiscalYearsLoaded = true;
    try {
      const list = await this.companyContext.loadFiscalYears(companyId);
      this.fiscalYears.set(list);
      if (list.length > 0 && !list.some((f) => f.id === this.fiscalYearId())) {
        this.fiscalYearId.set(list[0].id);
      }
    } catch {
      this.fiscalYears.set([]);
    }
  }

  async ensureRegistrationsLoaded(): Promise<void> {
    if (this.registrationsLoaded) return;
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.registrationsLoaded = true;
    try {
      this.registrations.set(await this.statutoryService.listGstRegistrations(companyId));
    } catch {
      this.registrations.set([]);
    }
  }

  onFiscalYearChange(fyId: string): void {
    this.fiscalYearId.set(fyId);
    void this.reloadReport();
  }

  onRegistrationChange(regId: string): void {
    this.selectedRegistrationId.set(regId);
    void this.reloadReport();
  }

  onSectionsScopeChange(scope: Gstr9SectionsScope): void {
    this.sectionsScope.set(scope);
    void this.reloadReport();
  }

  async reloadReport(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.loading.set(true);
    try {
      const data = await this.statutoryService.getGstr9(companyId, this.fiscalYearId(), {
        gstRegistrationId: this.selectedRegistrationId() || null,
        sections: this.sectionsScope(),
      });
      this.report.set(data);
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  async exportReturn(format: Gstr9ExportFormat): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    await this.statutoryService.exportGstr9(companyId, this.fiscalYearId(), format, true, {
      gstRegistrationId: this.selectedRegistrationId() || null,
      sections: this.sectionsScope(),
    });
    this.lastExportBanner.set(
      format === 'XLSX'
        ? `Downloaded One-Click GSTR-9 Offline Tool (.xlsx — ${this.sectionsScope()})`
        : `Downloaded One-Click GSTR-9 Portal Payload (.json — ${this.sectionsScope()})`,
    );
  }

  jumpToUncertainTransactions(): void {
    void this.router.navigate(['/app/statutory/gstr1'], { queryParams: { view: 'uncertain' } });
  }

  private buildPdfPayload(): Record<string, unknown> {
    const fyId = this.fiscalYearId().trim();
    const regId = this.selectedRegistrationId().trim();
    return {
      ...(isValidUuid(fyId) ? { fiscalYearId: fyId } : {}),
      ...(isValidUuid(regId) ? { gstRegistrationId: regId } : {}),
      sections: this.sectionsScope(),
    };
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'gstr-9',
      this.buildPdfPayload(),
      `GSTR9_${this.activeFyLabel()}.pdf`,
    );
    this.lastExportBanner.set('Opened Form GSTR-9 deterministic PDF for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'gstr-9',
      this.buildPdfPayload(),
      `GSTR9_${this.activeFyLabel()}.pdf`,
    );
    this.lastExportBanner.set('Downloaded Form GSTR-9 deterministic PDF.');
  }
}
