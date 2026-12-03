import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, ParamMap, Router, RouterLink } from '@angular/router';
import { extractApiErrorMessage } from '../../core/http/problem-details.interceptor';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { ExactDecimal } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { ReportsService } from '../reports/reports.service';
import {
  GstRegistrationMaster,
  Gstr1ReportDto,
  ResolveUncertainTransactionRequest,
  UncertainTransactionDto,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

export type Gstr1InvoiceTab =
  | 'B2B'
  | 'B2CL'
  | 'B2CS'
  | 'CDNR'
  | 'CDNUR'
  | 'EXP'
  | 'AT'
  | 'ATADJ'
  | 'EXEMPT'
  | 'HSN';

@Component({
  selector: 'mc-gstr1-dashboard',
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
    <div class="gstr1-page" (keydown)="onPageKeydown($event)">
      <header class="mc-card report-header">
        <div class="header-left">
          <span class="return-pill">Form GSTR-1 &bull; Outward Supplies (All 12 Sections)</span>
          <h1>GSTR-1 Return Dashboard</h1>
          <p class="period-caption">
            Period: <strong>{{ fromDate() }}</strong> to <strong>{{ toDate() }}</strong>
            @if (activeGstinLabel(); as gstinText) {
              &bull; GSTIN: <mc-code-badge [code]="gstinText" />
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
              aria-label="GSTR-1 From Date"
            />
          </label>
          <label class="inline-field">
            <span>To</span>
            <input
              type="date"
              class="mc-input"
              [ngModel]="toDate()"
              (ngModelChange)="toDate.set($event)"
              aria-label="GSTR-1 To Date"
            />
          </label>

          @if (registrations().length > 0 || multiGstinEnabled()) {
            <label class="inline-field">
              <span>GSTIN</span>
              <select
                class="mc-input"
                aria-label="Select GSTIN Registration"
                data-testid="gstr1-gstin-select"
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
            data-testid="gstr1-print-pdf-btn"
            (click)="reportOutputOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="gstr1-export-json-btn"
            (click)="exportJson()"
          >
            Export JSON (Alt+E)
          </button>
        </div>
      </header>

      @if (statusMessage(); as sMsg) {
        <div class="status-banner" data-testid="gstr1-status-banner" role="status">{{ sMsg }}</div>
      }

      <!-- Uncertain Transactions (Ctrl+J) Exception Banner -->
      <section
        class="uncertain-banner"
        [class.uncertain-alert]="(report()?.uncertainCount ?? 0) > 0"
        data-testid="gstr1-uncertain-banner"
      >
        <div class="uncertain-info">
          <strong>Uncertain Transactions (Corrections Needed):</strong>
          <span class="uncertain-count" data-testid="gstr1-uncertain-count">
            {{ report()?.uncertainCount ?? 0 }}
          </span>
          <span class="uncertain-desc">
            Vouchers with invalid party GSTIN, missing HSN/SAC, unclassified duty ledgers, or manual tax override conflicts.
          </span>
        </div>
        <button
          type="button"
          class="mc-btn"
          data-testid="open-uncertain-btn"
          (click)="openUncertainModal()"
        >
          Exceptions (Ctrl+J)
        </button>
      </section>

      @if (loading()) {
        <div class="mc-card state-box">Computing GSTR-1 return tables...</div>
      } @else if (report(); as r) {
        <!-- Top KPI Totals -->
        <section class="kpi-strip" aria-label="GSTR-1 Return Totals">
          <article class="mc-card kpi-tile">
            <span class="kpi-label">Total Taxable Value</span>
            <span class="mc-amount kpi-val" data-testid="gstr1-total-taxable">
              {{ r.totalTaxableValue | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-label">Total Output Tax</span>
            <span class="mc-amount kpi-val kpi-accent" data-testid="gstr1-total-tax">
              {{ r.totalTax | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-label">IGST</span>
            <span class="mc-amount kpi-val">{{ r.totalIgst | mcIndianCurrency }}</span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-label">CGST</span>
            <span class="mc-amount kpi-val">{{ r.totalCgst | mcIndianCurrency }}</span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-label">SGST / UTGST</span>
            <span class="mc-amount kpi-val">{{ r.totalSgst | mcIndianCurrency }}</span>
          </article>
          <article class="mc-card kpi-tile">
            <span class="kpi-label">Cess</span>
            <span class="mc-amount kpi-val">{{ r.totalCess | mcIndianCurrency }}</span>
          </article>
        </section>

        <!-- Complete Summary Cards (B2B, B2CL, B2CS, CDNR, CDNUR, EXP, AT, ATADJ, EXEMPT, HSN) -->
        <section class="bucket-cards" aria-label="GSTR-1 Return Sections">
          @for (card of sectionSummaryCards(); track card.tab) {
            <button
              type="button"
              class="mc-card bucket-card"
              [class.bucket-active]="activeTab() === card.tab"
              [attr.data-testid]="'gstr1-card-' + card.tab"
              (click)="selectTab(card.tab)"
            >
              <div class="bucket-head">
                <span class="bucket-title">{{ card.title }}</span>
                <span class="bucket-count">{{ card.count }} rows</span>
              </div>
              <div class="bucket-metric">
                <span>{{ card.primaryLabel }}</span>
                <span class="mc-amount">{{ card.taxable | mcIndianCurrency }}</span>
              </div>
              <div class="bucket-metric">
                <span>{{ card.secondaryLabel }}</span>
                <span class="mc-amount">{{ card.tax | mcIndianCurrency }}</span>
              </div>
            </button>
          }
        </section>

        <!-- Active Voucher / Rate Table -->
        <section class="mc-card section-panel">
          <header class="panel-head">
            <h2>
              Section Drill-Down — {{ activeTab() }}
              <span class="drill-hint">(Up/Down = Navigate &bull; Enter = Drill to Voucher)</span>
            </h2>
            <div class="nav-links">
              <a routerLink="/app/statutory/gstr2b" class="mc-btn">GSTR-2B Recon</a>
              <a routerLink="/app/statutory/gstr3b" class="mc-btn">Open GSTR-3B</a>
              <a routerLink="/app/statutory/gstr9" class="mc-btn">One-Click GSTR-9</a>
              <a routerLink="/app/statutory/einvoice" class="mc-btn">e-Invoice / EWB</a>
            </div>
          </header>

          @switch (activeTab()) {
            @case ('B2B') {
              <table class="mc-table" data-testid="gstr1-b2b-table">
                <thead>
                  <tr>
                    <th>Recipient GSTIN</th>
                    <th>Party Name</th>
                    <th>Invoice No</th>
                    <th>Date</th>
                    <th>POS</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.b2b; track row.invoiceNumber + row.partyGstin + $index; let idx = $index) {
                    <tr
                      tabindex="0"
                      class="drill-row"
                      [class.row-focused]="focusedRowIndex() === idx"
                      [attr.data-testid]="'gstr1-b2b-row-' + idx"
                      (click)="onRowClick(idx, row.voucherId)"
                      (keydown.enter)="drillToVoucherIfPresent(row.voucherId)"
                    >
                      <td><mc-code-badge [code]="row.partyGstin" /></td>
                      <td>{{ row.partyName }}</td>
                      <td class="mc-code">{{ row.invoiceNumber }}</td>
                      <td>{{ row.invoiceDate }}</td>
                      <td>{{ row.placeOfSupply }}</td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="9" class="empty-cell">No B2B invoices in selected period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('B2CL') {
              <table class="mc-table" data-testid="gstr1-b2cl-table">
                <thead>
                  <tr>
                    <th>Invoice No</th>
                    <th>Date</th>
                    <th>Place of Supply</th>
                    <th class="num-col">Rate %</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.b2cl; track row.invoiceNumber + $index; let idx = $index) {
                    <tr
                      tabindex="0"
                      class="drill-row"
                      [class.row-focused]="focusedRowIndex() === idx"
                      (click)="onRowClick(idx, row.voucherId)"
                      (keydown.enter)="drillToVoucherIfPresent(row.voucherId)"
                    >
                      <td class="mc-code">{{ row.invoiceNumber }}</td>
                      <td>{{ row.invoiceDate }}</td>
                      <td>{{ row.placeOfSupply }}</td>
                      <td class="mc-amount num-col">{{ row.gstRatePct }}%</td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="6" class="empty-cell">
                        No B2C Large inter-state invoices (&gt; &#x20B9; 2,50,000) in period.
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('B2CS') {
              <table class="mc-table" data-testid="gstr1-b2cs-table">
                <thead>
                  <tr>
                    <th>Supply Type</th>
                    <th>Place of Supply</th>
                    <th class="num-col">Rate %</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.b2cs; track row.placeOfSupply + row.gstRatePct + $index) {
                    <tr>
                      <td>{{ row.supplyType }}</td>
                      <td>{{ row.placeOfSupply }}</td>
                      <td class="mc-amount num-col">{{ row.gstRatePct }}%</td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="7" class="empty-cell">No B2C Small supplies in period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('CDNR') {
              <table class="mc-table" data-testid="gstr1-cdnr-table">
                <thead>
                  <tr>
                    <th>Recipient GSTIN</th>
                    <th>Note No</th>
                    <th>Date</th>
                    <th>Type</th>
                    <th>Orig. Invoice / Reason</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.cdnr; track row.noteNumber + $index; let idx = $index) {
                    <tr
                      tabindex="0"
                      class="drill-row"
                      [class.row-focused]="focusedRowIndex() === idx"
                      (click)="onRowClick(idx, row.voucherId)"
                      (keydown.enter)="drillToVoucherIfPresent(row.voucherId)"
                    >
                      <td><mc-code-badge [code]="row.partyGstin" /></td>
                      <td class="mc-code">{{ row.noteNumber }}</td>
                      <td>{{ row.noteDate }}</td>
                      <td>{{ row.noteType }}</td>
                      <td>
                        <span class="mc-code">{{ row.originalInvoiceNumber || '—' }}</span>
                        @if (row.reasonCode) {
                          <span class="muted-date"> ({{ row.reasonCode }})</span>
                        }
                      </td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="9" class="empty-cell">No Credit/Debit Notes (Registered) in period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('CDNUR') {
              <table class="mc-table" data-testid="gstr1-cdnur-table">
                <thead>
                  <tr>
                    <th>Note No</th>
                    <th>Date</th>
                    <th>Type</th>
                    <th>POS</th>
                    <th>Orig. Invoice / Reason</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">Cess</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.cdnur; track row.noteNumber + $index; let idx = $index) {
                    <tr
                      tabindex="0"
                      class="drill-row"
                      [class.row-focused]="focusedRowIndex() === idx"
                      (click)="onRowClick(idx, row.voucherId)"
                      (keydown.enter)="drillToVoucherIfPresent(row.voucherId)"
                    >
                      <td class="mc-code">{{ row.noteNumber }}</td>
                      <td>{{ row.noteDate }}</td>
                      <td>{{ row.noteType }}</td>
                      <td>{{ row.placeOfSupply || '—' }}</td>
                      <td>
                        <span class="mc-code">{{ row.originalInvoiceNumber || '—' }}</span>
                        @if (row.reasonCode) {
                          <span class="muted-date"> ({{ row.reasonCode }})</span>
                        }
                      </td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cessAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="8" class="empty-cell">No Unregistered B2CL/Export Credit/Debit Notes in period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('EXP') {
              <table class="mc-table" data-testid="gstr1-exp-table">
                <thead>
                  <tr>
                    <th>Export Type</th>
                    <th>Invoice No</th>
                    <th>Date</th>
                    <th>Port / Shipping Bill</th>
                    <th class="num-col">Taxable Value</th>
                    <th class="num-col">IGST</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.exp; track row.invoiceNumber + $index; let idx = $index) {
                    <tr
                      tabindex="0"
                      class="drill-row"
                      [class.row-focused]="focusedRowIndex() === idx"
                      (click)="onRowClick(idx, row.voucherId)"
                      (keydown.enter)="drillToVoucherIfPresent(row.voucherId)"
                    >
                      <td>{{ row.exportType }}</td>
                      <td class="mc-code">{{ row.invoiceNumber }}</td>
                      <td>{{ row.invoiceDate }}</td>
                      <td>
                        <span class="mc-code">{{ row.portCode || '—' }}</span> /
                        <span class="mc-code">{{ row.shippingBillNo || '—' }}</span>
                        @if (row.shippingBillDate) {
                          <span class="muted-date"> ({{ row.shippingBillDate }})</span>
                        }
                      </td>
                      <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="6" class="empty-cell">No Export invoices in period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('AT') {
              <table class="mc-table" data-testid="gstr1-at-table">
                <thead>
                  <tr>
                    <th>Place of Supply</th>
                    <th>Supply Type</th>
                    <th class="num-col">Rate %</th>
                    <th class="num-col">Gross Advance Received</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                    <th class="num-col">Cess</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.at; track row.placeOfSupply + row.gstRatePct + $index) {
                    <tr>
                      <td>{{ row.placeOfSupply }}</td>
                      <td>{{ row.supplyType }}</td>
                      <td class="mc-amount num-col">{{ row.gstRatePct }}%</td>
                      <td class="mc-amount num-col">{{ row.advanceAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cessAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="8" class="empty-cell">No Table 11A Advances Received in period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('ATADJ') {
              <table class="mc-table" data-testid="gstr1-atadj-table">
                <thead>
                  <tr>
                    <th>Place of Supply</th>
                    <th>Supply Type</th>
                    <th class="num-col">Rate %</th>
                    <th class="num-col">Advance Adjusted</th>
                    <th class="num-col">IGST</th>
                    <th class="num-col">CGST</th>
                    <th class="num-col">SGST</th>
                    <th class="num-col">Cess</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.atadj; track row.placeOfSupply + row.gstRatePct + $index) {
                    <tr>
                      <td>{{ row.placeOfSupply }}</td>
                      <td>{{ row.supplyType }}</td>
                      <td class="mc-amount num-col">{{ row.gstRatePct }}%</td>
                      <td class="mc-amount num-col">{{ row.advanceAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.igstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.sgstAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.cessAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="8" class="empty-cell">No Table 11B Advance Adjustments in period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('EXEMPT') {
              <table class="mc-table" data-testid="gstr1-exempt-table">
                <thead>
                  <tr>
                    <th>Table 8 Supply Category</th>
                    <th class="num-col">Nil Rated Supplies</th>
                    <th class="num-col">Exempted Supplies</th>
                    <th class="num-col">Non-GST Supplies</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of r.exempt; track row.supplyCategory) {
                    <tr>
                      <td><strong>{{ row.supplyCategory }}</strong></td>
                      <td class="mc-amount num-col">{{ row.nilRatedAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.exemptedAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col">{{ row.nonGstAmount | mcIndianCurrency }}</td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="4" class="empty-cell">No Nil-Rated, Exempted, or Non-GST outward supplies in period.</td>
                    </tr>
                  }
                </tbody>
              </table>
            }
            @case ('HSN') {
              <div class="hsn-focus-note" data-testid="gstr1-hsn-active-note">
                Viewing Phase III Bifurcated HSN / SAC Summary below (Table 12A B2B &amp; Table 12B B2C).
              </div>
            }
          }
        </section>

        <!-- Phase III Bifurcated Table 12: HSN B2B & HSN B2C -->
        <div
          class="two-col-panels"
          [class.hsn-highlighted]="activeTab() === 'HSN'"
          data-testid="gstr1-hsn-section"
        >
          <section class="mc-card section-panel" data-testid="gstr1-hsn-b2b-panel">
            <header class="panel-head">
              <h2>Table 12A — HSN Summary (B2B Supplies)</h2>
              <span class="phase-pill">Phase III Bifurcated</span>
            </header>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>HSN / SAC</th>
                  <th>UQC</th>
                  <th class="num-col">Qty</th>
                  <th class="num-col">Taxable Value</th>
                  <th class="num-col">IGST</th>
                  <th class="num-col">CGST</th>
                  <th class="num-col">SGST</th>
                </tr>
              </thead>
              <tbody>
                @for (h of r.hsnB2b; track h.hsnSacCode + h.uqcCode + (h.gstRatePct ?? '')) {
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
                  <tr>
                    <td colspan="7" class="empty-cell">No B2B HSN rows.</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>

          <section class="mc-card section-panel" data-testid="gstr1-hsn-b2c-panel">
            <header class="panel-head">
              <h2>Table 12B — HSN Summary (B2C Supplies)</h2>
              <span class="phase-pill">Phase III Bifurcated</span>
            </header>
            <table class="mc-table">
              <thead>
                <tr>
                  <th>HSN / SAC</th>
                  <th>UQC</th>
                  <th class="num-col">Qty</th>
                  <th class="num-col">Taxable Value</th>
                  <th class="num-col">IGST</th>
                  <th class="num-col">CGST</th>
                  <th class="num-col">SGST</th>
                </tr>
              </thead>
              <tbody>
                @for (h of r.hsnB2c; track h.hsnSacCode + h.uqcCode + (h.gstRatePct ?? '')) {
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
                  <tr>
                    <td colspan="7" class="empty-cell">No B2C HSN rows.</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        </div>

        <!-- Table 13 Document Summary -->
        <section class="mc-card section-panel" data-testid="gstr1-doc-summary-panel">
          <header class="panel-head">
            <h2>Table 13 — Document Summary (Serial Continuity &amp; Cancelled Count)</h2>
          </header>
          <table class="mc-table">
            <thead>
              <tr>
                <th>Nature of Document</th>
                <th>Sr. No. From</th>
                <th>Sr. No. To</th>
                <th class="num-col">Total Issued</th>
                <th class="num-col">Cancelled</th>
                <th class="num-col">Unused</th>
                <th class="num-col">Net Issued</th>
              </tr>
            </thead>
            <tbody>
              @for (doc of r.documentSummary; track doc.documentNature + doc.serialFrom + $index) {
                <tr>
                  <td>{{ doc.documentNature }}</td>
                  <td class="mc-code">{{ doc.serialFrom }}</td>
                  <td class="mc-code">{{ doc.serialTo }}</td>
                  <td class="mc-amount num-col">{{ doc.totalCount }}</td>
                  <td class="mc-amount num-col">{{ doc.cancelledCount }}</td>
                  <td class="mc-amount num-col">{{ doc.unusedCount ?? 0 }}</td>
                  <td class="mc-amount num-col">{{ doc.netIssuedCount }}</td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="7" class="empty-cell">No serial document summary rows in period.</td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      }

      <!-- Uncertain Transactions (Ctrl+J) Modal with Inline Resolve Drawer -->
      @if (uncertainModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Uncertain Transactions Resolution"
          data-testid="uncertain-modal"
          (keydown.escape)="onUncertainEsc()"
        >
          <div class="mc-panel uncertain-dialog">
            <header class="dialog-head">
              <h2>Uncertain Transactions (Ctrl+J) — Statutory Exception Fixer</h2>
              <button type="button" class="mc-btn" (click)="closeUncertainModal()">Esc Close</button>
            </header>

            @if (conflictError(); as cErr) {
              <div class="conflict-error" data-testid="uncertain-error" role="alert">{{ cErr }}</div>
            }

            <div class="dialog-body">
              @if (resolvingItem(); as target) {
                <section class="resolve-drawer" data-testid="uncertain-resolve-drawer">
                  <header class="resolve-drawer-head">
                    <div>
                      <strong>Inline Resolve — {{ target.voucherTypeName }} #{{ target.voucherNumber }}</strong>
                      <span class="muted-date"> ({{ target.partyName }} &bull; {{ target.exceptionCode }})</span>
                    </div>
                    <button type="button" class="mc-btn" (click)="closeResolveDrawer()">Back to List</button>
                  </header>

                  <form class="resolve-form" (ngSubmit)="submitResolve()">
                    <div class="resolve-grid-3">
                      <label class="resolve-field">
                        <span>Party GSTIN</span>
                        <input
                          type="text"
                          maxlength="15"
                          class="mc-input mc-code"
                          name="resPartyGstin"
                          data-testid="resolve-party-gstin-input"
                          [ngModel]="resolvePartyGstin()"
                          (ngModelChange)="resolvePartyGstin.set($event.toUpperCase())"
                          placeholder="33AABCM1234F1Z4"
                        />
                      </label>
                      <label class="resolve-field">
                        <span>Place of Supply State (2-digit)</span>
                        <input
                          type="text"
                          maxlength="2"
                          class="mc-input mc-code"
                          name="resPos"
                          data-testid="resolve-pos-input"
                          [ngModel]="resolvePos()"
                          (ngModelChange)="resolvePos.set($event)"
                          placeholder="33"
                        />
                      </label>
                      <label class="resolve-field">
                        <span>HSN / SAC Code (4/6/8 digits)</span>
                        <input
                          type="text"
                          maxlength="8"
                          class="mc-input mc-code"
                          name="resHsn"
                          data-testid="resolve-hsn-input"
                          [ngModel]="resolveHsn()"
                          (ngModelChange)="resolveHsn.set($event)"
                          placeholder="90189099"
                        />
                      </label>
                    </div>

                    <div class="resolve-grid-3">
                      <label class="resolve-field">
                        <span>GST Rate %</span>
                        <input
                          type="text"
                          class="mc-input mc-amount"
                          name="resGstRate"
                          data-testid="resolve-gst-rate-input"
                          [ngModel]="resolveGstRate()"
                          (ngModelChange)="resolveGstRate.set($event)"
                          placeholder="18.00"
                        />
                      </label>
                      <label class="resolve-field">
                        <span>Cess Rate %</span>
                        <input
                          type="text"
                          class="mc-input mc-amount"
                          name="resCessRate"
                          [ngModel]="resolveCessRate()"
                          (ngModelChange)="resolveCessRate.set($event)"
                          placeholder="0.00"
                        />
                      </label>
                      <label class="resolve-field">
                        <span>Cess Per Unit (&#x20B9;)</span>
                        <input
                          type="text"
                          class="mc-input mc-amount"
                          name="resCessPerUnit"
                          [ngModel]="resolveCessPerUnit()"
                          (ngModelChange)="resolveCessPerUnit.set($event)"
                          placeholder="0.00"
                        />
                      </label>
                    </div>

                    <div class="resolve-grid-3">
                      <label class="resolve-field">
                        <span>Export Type (WPAY/WOPAY)</span>
                        <select
                          class="mc-input"
                          name="resExportType"
                          [ngModel]="resolveExportType()"
                          (ngModelChange)="resolveExportType.set($event)"
                        >
                          <option value="">— Not Export —</option>
                          <option value="WPAY">WPAY (With Payment)</option>
                          <option value="WOPAY">WOPAY (LUT / Bond)</option>
                        </select>
                      </label>
                      <label class="resolve-field">
                        <span>Shipping Bill No &amp; Port Code</span>
                        <div class="inline-pair">
                          <input
                            type="text"
                            class="mc-input mc-code"
                            name="resShipBill"
                            [ngModel]="resolveShippingBillNo()"
                            (ngModelChange)="resolveShippingBillNo.set($event)"
                            placeholder="SB No"
                          />
                          <input
                            type="text"
                            class="mc-input mc-code"
                            name="resPort"
                            [ngModel]="resolveShippingPortCode()"
                            (ngModelChange)="resolveShippingPortCode.set($event.toUpperCase())"
                            placeholder="INMAA1"
                          />
                        </div>
                      </label>
                      <label class="resolve-field">
                        <span>Shipping Bill Date</span>
                        <input
                          type="date"
                          class="mc-input"
                          name="resShipDate"
                          [ngModel]="resolveShippingBillDate()"
                          (ngModelChange)="resolveShippingBillDate.set($event)"
                        />
                      </label>
                    </div>

                    <div class="resolve-grid-3">
                      <label class="resolve-field">
                        <span>CDN Original Invoice No</span>
                        <input
                          type="text"
                          class="mc-input mc-code"
                          name="resOrigInvNo"
                          [ngModel]="resolveOriginalInvoiceNo()"
                          (ngModelChange)="resolveOriginalInvoiceNo.set($event)"
                          placeholder="S/25-26/001"
                        />
                      </label>
                      <label class="resolve-field">
                        <span>CDN Original Invoice Date</span>
                        <input
                          type="date"
                          class="mc-input"
                          name="resOrigInvDate"
                          [ngModel]="resolveOriginalInvoiceDate()"
                          (ngModelChange)="resolveOriginalInvoiceDate.set($event)"
                        />
                      </label>
                      <label class="resolve-field">
                        <span>CDN Reason Code</span>
                        <input
                          type="text"
                          class="mc-input mc-code"
                          name="resCdnReason"
                          [ngModel]="resolveCdnReasonCode()"
                          (ngModelChange)="resolveCdnReasonCode.set($event)"
                          placeholder="01-Sales Return"
                        />
                      </label>
                    </div>

                    <div class="resolve-grid-2">
                      <label class="resolve-field">
                        <span>Duty Ledger Tax Head Mapping (Optional JSON: ledgerId -&gt; CGST/SGST/IGST/CESS)</span>
                        <input
                          type="text"
                          class="mc-input mc-code"
                          name="resDutyMap"
                          data-testid="resolve-duty-map-input"
                          [ngModel]="resolveDutyHeadsJson()"
                          (ngModelChange)="resolveDutyHeadsJson.set($event)"
                          placeholder='{"ledger-uuid":"CGST"}'
                        />
                      </label>
                      <label class="resolve-field">
                        <span>Resolution Audit Remarks</span>
                        <input
                          type="text"
                          class="mc-input"
                          name="resRemarks"
                          data-testid="resolve-remarks-input"
                          [ngModel]="resolveRemarks()"
                          (ngModelChange)="resolveRemarks.set($event)"
                          placeholder="Corrected statutory metadata per invoice"
                        />
                      </label>
                    </div>

                    <label class="resolve-check">
                      <input
                        type="checkbox"
                        name="resUpdateMaster"
                        [ngModel]="resolveUpdatePartyMaster()"
                        (ngModelChange)="resolveUpdatePartyMaster.set($event)"
                      />
                      <span>Persist corrected Party GSTIN / POS back to Ledger Master</span>
                    </label>

                    <div class="resolve-footer">
                      <button type="button" class="mc-btn" (click)="closeResolveDrawer()">Cancel</button>
                      <button
                        type="submit"
                        class="mc-btn mc-btn-primary"
                        data-testid="resolve-submit-btn"
                      >
                        Save &amp; Recompute (Ctrl+A)
                      </button>
                    </div>
                  </form>
                </section>
              } @else {
                <table class="mc-table" data-testid="uncertain-transactions-table">
                  <thead>
                    <tr>
                      <th>Voucher</th>
                      <th>Party</th>
                      <th>Exception</th>
                      <th class="num-col">Computed Tax</th>
                      <th class="num-col">Booked Tax</th>
                      <th>Resolution / Audit Reason</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (u of uncertainItems(); track u.voucherId) {
                      <tr [attr.data-testid]="'uncertain-row-' + u.voucherId">
                        <td>
                          <strong>{{ u.voucherTypeName }}</strong>
                          <span class="mc-code">{{ u.voucherNumber }}</span>
                          <div class="muted-date">{{ u.voucherDate }}</div>
                        </td>
                        <td>
                          {{ u.partyName }}
                          @if (u.partyGstin) {
                            <div><mc-code-badge [code]="u.partyGstin" /></div>
                          }
                        </td>
                        <td>
                          <mc-code-badge [code]="u.exceptionCode" />
                          <div class="muted-date">{{ u.exceptionReason }}</div>
                        </td>
                        <td class="mc-amount num-col">{{ u.computedTaxAmount | mcIndianCurrency }}</td>
                        <td class="mc-amount num-col">{{ u.bookedTaxAmount | mcIndianCurrency }}</td>
                        <td>
                          <div class="resolve-controls">
                            <input
                              type="text"
                              class="mc-input"
                              [attr.data-testid]="'conflict-reason-' + u.voucherId"
                              [ngModel]="reasonFor(u.voucherId)"
                              (ngModelChange)="setReason(u.voucherId, $event)"
                              placeholder="Mandatory audit reason to accept..."
                            />
                            <div class="resolve-btns">
                              <button
                                type="button"
                                class="mc-btn mc-btn-primary"
                                [attr.data-testid]="'resolve-uncertain-btn-' + u.voucherId"
                                (click)="openResolveDrawer(u)"
                              >
                                Resolve (Alt+S)
                              </button>
                              <button
                                type="button"
                                class="mc-btn"
                                [attr.data-testid]="'accept-conflict-btn-' + u.voucherId"
                                (click)="acceptConflict(u)"
                              >
                                Accept Conflict
                              </button>
                              <button
                                type="button"
                                class="mc-btn"
                                (click)="drillToVoucher(u.voucherId)"
                              >
                                Alter Voucher
                              </button>
                            </div>
                          </div>
                        </td>
                      </tr>
                    } @empty {
                      <tr>
                        <td colspan="6" class="empty-cell">
                          Zero uncertain transactions pending in this period.
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              }
            </div>
          </div>
        </div>
      }

      <mc-report-output-modal
        [open]="reportOutputOpen()"
        reportTitle="Form GSTR-1 Outward Supplies"
        [boundsLabel]="fromDate() + ' to ' + toDate()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="reportOutputOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .gstr1-page {
      display: flex;
      flex-direction: column;
      gap: 0.85rem;
    }

    .report-header {
      padding: 0.85rem 1rem;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
      background: #142f42;
      color: #ffffff;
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

    .uncertain-banner {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      padding: 0.6rem 1rem;
      border-radius: 6px;
      background: #f6faf9;
      border: 1px solid #cbe4e0;
      font-size: 0.82rem;
      color: #142f42;
    }

    .uncertain-alert {
      background: #fff6e5;
      border-color: #e09f2d;
      color: #6b4000;
    }

    .uncertain-info {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .uncertain-count {
      padding: 0.1rem 0.5rem;
      border-radius: 999px;
      background: #142f42;
      color: #ffffff;
      font-weight: 700;
      font-size: 0.78rem;
    }

    .uncertain-desc {
      font-weight: 400;
    }

    .kpi-strip {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(165px, 1fr));
      gap: 0.65rem;
    }

    .kpi-tile {
      padding: 0.65rem 0.85rem;
      display: flex;
      flex-direction: column;
      gap: 0.2rem;
    }

    .kpi-label {
      font-size: 0.74rem;
      font-weight: 600;
      color: #4f6775;
    }

    .kpi-val {
      font-size: 1rem;
      font-weight: 700;
      color: #142f42;
    }

    .kpi-accent {
      color: #006d68;
    }

    .bucket-cards {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(175px, 1fr));
      gap: 0.6rem;
    }

    .bucket-card {
      padding: 0.6rem 0.8rem;
      text-align: left;
      cursor: pointer;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      background: #ffffff;
      border: 1px solid #d4e2e0;
    }

    .bucket-active {
      border: 2px solid #008d87;
      background: #f0faf8;
    }

    .bucket-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: 0.78rem;
      font-weight: 700;
      color: #142f42;
    }

    .bucket-count {
      font-size: 0.7rem;
      color: #006d68;
      font-weight: 600;
    }

    .bucket-metric {
      display: flex;
      justify-content: space-between;
      font-size: 0.74rem;
      color: #4f6775;
    }

    .section-panel {
      overflow: hidden;
    }

    .panel-head {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.65rem;
      padding: 0.6rem 0.9rem;
      background: #f6faf9;
      border-bottom: 1px solid #d4e2e0;
    }

    .panel-head h2 {
      margin: 0;
      font-size: 0.88rem;
      font-weight: 700;
      color: #142f42;
    }

    .drill-hint {
      font-weight: 400;
      font-size: 0.74rem;
      color: #4f6775;
    }

    .drill-row {
      cursor: pointer;
    }

    .row-focused {
      background: #f0faf8;
      box-shadow: inset 3px 0 0 #008d87;
    }

    .hsn-focus-note {
      padding: 0.75rem 1rem;
      background: #eaf7f5;
      color: #006d68;
      font-size: 0.82rem;
      font-weight: 600;
    }

    .hsn-highlighted .section-panel {
      border: 2px solid #008d87;
    }

    .phase-pill {
      padding: 0.1rem 0.45rem;
      border-radius: 999px;
      background: #dff6ef;
      color: #006d68;
      font-size: 0.7rem;
      font-weight: 700;
    }

    .nav-links {
      display: flex;
      flex-wrap: wrap;
      gap: 0.45rem;
    }

    .two-col-panels {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.85rem;
    }

    @media (max-width: 980px) {
      .two-col-panels {
        grid-template-columns: 1fr;
      }
    }

    .num-col {
      text-align: right;
    }

    .empty-cell {
      text-align: center;
      padding: 1rem;
      color: #5b7280;
      font-weight: 500;
    }

    .state-box {
      padding: 1.5rem;
      font-weight: 600;
      color: #142f42;
    }

    .uncertain-dialog {
      width: min(1040px, 96vw);
      max-height: 88vh;
      display: flex;
      flex-direction: column;
      background: #ffffff;
      overflow: hidden;
    }

    .dialog-head {
      padding: 0.75rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .dialog-head h2 {
      margin: 0;
      font-size: 0.95rem;
      font-weight: 700;
      color: #ffffff;
    }

    .dialog-body {
      padding: 0.85rem 1rem;
      overflow-y: auto;
    }

    .conflict-error {
      margin: 0.65rem 1rem 0;
      padding: 0.5rem 0.75rem;
      border-radius: 6px;
      background: #fdecec;
      color: #8f1d1d;
      font-size: 0.82rem;
      font-weight: 600;
    }

    .muted-date {
      font-size: 0.74rem;
      color: #566e7c;
    }

    .resolve-controls {
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
    }

    .resolve-btns {
      display: flex;
      flex-wrap: wrap;
      gap: 0.4rem;
    }

    .resolve-drawer {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .resolve-drawer-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-bottom: 0.5rem;
      border-bottom: 1px solid #d4e2e0;
    }

    .resolve-form {
      display: flex;
      flex-direction: column;
      gap: 0.7rem;
    }

    .resolve-grid-3 {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 0.65rem;
    }

    .resolve-grid-2 {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: 0.65rem;
    }

    .resolve-field {
      display: flex;
      flex-direction: column;
      gap: 0.2rem;
      font-size: 0.74rem;
      font-weight: 600;
      color: #142f42;
    }

    .inline-pair {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.35rem;
    }

    .resolve-check {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      font-size: 0.8rem;
      font-weight: 500;
      color: #142f42;
    }

    .resolve-footer {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
      padding-top: 0.4rem;
      border-top: 1px solid #d4e2e0;
    }
  `,
})
export class Gstr1DashboardComponent implements OnInit {
  private readonly statutoryService = inject(StatutoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly initialView = input<string | null>(null);

  readonly loading = signal<boolean>(false);
  readonly report = signal<Gstr1ReportDto | null>(null);
  readonly registrations = signal<readonly GstRegistrationMaster[]>([]);
  readonly selectedRegistrationId = signal<string>('');
  readonly fromDate = signal<string>('2025-04-01');
  readonly toDate = signal<string>('2025-04-30');
  readonly activeTab = signal<Gstr1InvoiceTab>('B2B');
  readonly focusedRowIndex = signal<number>(0);
  readonly statusMessage = signal<string | null>(null);
  readonly reportOutputOpen = signal<boolean>(false);

  readonly uncertainModalOpen = signal<boolean>(false);
  readonly uncertainItems = signal<readonly UncertainTransactionDto[]>([]);
  readonly conflictReasons = signal<Readonly<Record<string, string>>>({});
  readonly conflictError = signal<string | null>(null);

  // Inline Resolve Drawer Signals (`POST /gst/uncertain-transactions/{voucherId}/resolve`)
  readonly resolvingItem = signal<UncertainTransactionDto | null>(null);
  readonly resolvePartyGstin = signal<string>('');
  readonly resolvePos = signal<string>('');
  readonly resolveHsn = signal<string>('');
  readonly resolveGstRate = signal<string>('');
  readonly resolveCessRate = signal<string>('');
  readonly resolveCessPerUnit = signal<string>('');
  readonly resolveExportType = signal<string>('');
  readonly resolveShippingBillNo = signal<string>('');
  readonly resolveShippingBillDate = signal<string>('');
  readonly resolveShippingPortCode = signal<string>('');
  readonly resolveOriginalInvoiceNo = signal<string>('');
  readonly resolveOriginalInvoiceDate = signal<string>('');
  readonly resolveCdnReasonCode = signal<string>('');
  readonly resolveDutyHeadsJson = signal<string>('');
  readonly resolveUpdatePartyMaster = signal<boolean>(true);
  readonly resolveRemarks = signal<string>('');

  private resolveModalHandle: ActiveModalContextHandle | null = null;

  readonly multiGstinEnabled = computed(
    () => this.companyContext.activeCompany()?.features.multiGstinEnabled ?? false,
  );

  readonly activeGstinLabel = computed(() => {
    const regId = this.selectedRegistrationId();
    if (regId) {
      const found = this.registrations().find((r) => r.id === regId);
      if (found) {
        return found.gstin;
      }
    }
    return this.report()?.gstin ?? this.companyContext.activeCompany()?.features.gstin ?? '';
  });

  readonly sectionSummaryCards = computed(() => {
    const r = this.report();
    if (!r) {
      return [];
    }
    const sumTax = (
      rows: readonly {
        readonly igstAmount?: string;
        readonly cgstAmount?: string;
        readonly sgstAmount?: string;
        readonly cessAmount?: string;
      }[],
    ): string => {
      let acc = ExactDecimal.zero(2);
      for (const row of rows) {
        acc = acc
          .add(ExactDecimal.tryParse(row.igstAmount ?? '0', 2, 'HALF_UP') ?? ExactDecimal.zero(2))
          .add(ExactDecimal.tryParse(row.cgstAmount ?? '0', 2, 'HALF_UP') ?? ExactDecimal.zero(2))
          .add(ExactDecimal.tryParse(row.sgstAmount ?? '0', 2, 'HALF_UP') ?? ExactDecimal.zero(2))
          .add(ExactDecimal.tryParse(row.cessAmount ?? '0', 2, 'HALF_UP') ?? ExactDecimal.zero(2));
      }
      return acc.toWireString(2);
    };
    const sumField = (values: readonly string[]): string => ExactDecimal.sum(values, 2).toWireString(2);

    const exemptTotal = ExactDecimal.sum(
      r.exempt.flatMap((e) => [e.nilRatedAmount, e.exemptedAmount, e.nonGstAmount]),
      2,
    ).toWireString(2);
    const nonGstTotal = ExactDecimal.sum(
      r.exempt.map((e) => e.nonGstAmount),
      2,
    ).toWireString(2);

    return [
      {
        tab: 'B2B' as Gstr1InvoiceTab,
        title: '4A — B2B Invoices',
        count: r.b2b.length,
        primaryLabel: 'Taxable',
        secondaryLabel: 'Tax',
        taxable: sumField(r.b2b.map((x) => x.taxableValue)),
        tax: sumTax(r.b2b),
      },
      {
        tab: 'B2CL' as Gstr1InvoiceTab,
        title: '5A — B2C Large',
        count: r.b2cl.length,
        primaryLabel: 'Taxable',
        secondaryLabel: 'Tax',
        taxable: sumField(r.b2cl.map((x) => x.taxableValue)),
        tax: sumTax(r.b2cl),
      },
      {
        tab: 'B2CS' as Gstr1InvoiceTab,
        title: '7 — B2C Small',
        count: r.b2cs.length,
        primaryLabel: 'Taxable',
        secondaryLabel: 'Tax',
        taxable: sumField(r.b2cs.map((x) => x.taxableValue)),
        tax: sumTax(r.b2cs),
      },
      {
        tab: 'CDNR' as Gstr1InvoiceTab,
        title: '9B — CDNR (Reg.)',
        count: r.cdnr.length,
        primaryLabel: 'Taxable',
        secondaryLabel: 'Tax',
        taxable: sumField(r.cdnr.map((x) => x.taxableValue)),
        tax: sumTax(r.cdnr),
      },
      {
        tab: 'CDNUR' as Gstr1InvoiceTab,
        title: '9B — CDNUR (Unreg.)',
        count: r.cdnur.length,
        primaryLabel: 'Taxable',
        secondaryLabel: 'Tax',
        taxable: sumField(r.cdnur.map((x) => x.taxableValue)),
        tax: sumTax(r.cdnur),
      },
      {
        tab: 'EXP' as Gstr1InvoiceTab,
        title: '6A — Exports',
        count: r.exp.length,
        primaryLabel: 'Taxable',
        secondaryLabel: 'Tax',
        taxable: sumField(r.exp.map((x) => x.taxableValue)),
        tax: sumTax(r.exp),
      },
      {
        tab: 'AT' as Gstr1InvoiceTab,
        title: '11A — Advances (AT)',
        count: r.at.length,
        primaryLabel: 'Advances',
        secondaryLabel: 'Tax',
        taxable: sumField(r.at.map((x) => x.advanceAmount)),
        tax: sumTax(r.at),
      },
      {
        tab: 'ATADJ' as Gstr1InvoiceTab,
        title: '11B — Adv. Adj.',
        count: r.atadj.length,
        primaryLabel: 'Adjusted',
        secondaryLabel: 'Tax',
        taxable: sumField(r.atadj.map((x) => x.advanceAmount)),
        tax: sumTax(r.atadj),
      },
      {
        tab: 'EXEMPT' as Gstr1InvoiceTab,
        title: '8 — Nil / Exempt',
        count: r.exempt.length,
        primaryLabel: 'Total Nil/Ex',
        secondaryLabel: 'Non-GST',
        taxable: exemptTotal,
        tax: nonGstTotal,
      },
      {
        tab: 'HSN' as Gstr1InvoiceTab,
        title: '12 — HSN B2B/B2C',
        count: r.hsnB2b.length + r.hsnB2c.length,
        primaryLabel: 'Taxable',
        secondaryLabel: 'Tax',
        taxable: sumField([...r.hsnB2b, ...r.hsnB2c].map((x) => x.taxableValue)),
        tax: sumTax([...r.hsnB2b, ...r.hsnB2c]),
      },
    ];
  });

  constructor() {
    effect(() => {
      const iv = this.initialView();
      if (iv) {
        this.applyViewParam(iv);
      }
    });

    const unbindExceptions = this.shortcutRegistry.bindHandler(
      'report.exceptions',
      'SCREEN',
      () => {
        void this.openUncertainModal();
      },
    );
    const unbindExport = this.shortcutRegistry.bindHandler('menu.export', 'SCREEN', () => {
      void this.exportJson();
    });
    const unbindPrint = this.shortcutRegistry.bindHandler(
      'print.current',
      'SCREEN',
      () => {
        this.reportOutputOpen.set(true);
        return true;
      },
      () => !this.uncertainModalOpen(),
    );
    const unbindResolveAccept = this.shortcutRegistry.bindHandler(
      'screen.accept',
      'MODAL',
      () => {
        void this.submitResolve();
        return true;
      },
      () => this.resolvingItem() !== null,
    );
    this.destroyRef.onDestroy(() => {
      unbindExceptions();
      unbindExport();
      unbindPrint();
      unbindResolveAccept();
      this.releaseResolveModalContext();
    });
  }

  ngOnInit(): void {
    this.fromDate.set(this.companyContext.periodFrom());
    this.toDate.set(this.companyContext.periodTo());
    if (this.multiGstinEnabled()) {
      void this.ensureRegistrationsLoaded();
    }
    this.applyQueryParams(this.route.snapshot.queryParamMap);
    const qpSub = this.route.queryParamMap?.subscribe((qp) => {
      this.applyQueryParams(qp);
    });
    this.destroyRef.onDestroy(() => qpSub?.unsubscribe());
    void this.reloadReport();
  }

  private applyQueryParams(qp: ParamMap | null | undefined): void {
    if (!qp) {
      return;
    }
    const view = qp.get('view') ?? qp.get('tab');
    if (view) {
      this.applyViewParam(view);
    }
  }

  private applyViewParam(rawView: string): void {
    const v = rawView.trim().toLowerCase();
    if (v === 'uncertain') {
      void this.openUncertainModal();
    } else if (v === 'hsn') {
      this.activeTab.set('HSN');
    } else if (v === 'b2b' || v === 'b2cl' || v === 'b2cs' || v === 'cdnr' || v === 'cdnur' || v === 'exp' || v === 'at' || v === 'atadj' || v === 'exempt') {
      this.activeTab.set(v.toUpperCase() as Gstr1InvoiceTab);
    }
  }

  selectTab(tab: Gstr1InvoiceTab): void {
    this.activeTab.set(tab);
    this.focusedRowIndex.set(0);
  }

  async ensureRegistrationsLoaded(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId || this.registrations().length > 0) {
      return;
    }
    try {
      const list = await this.statutoryService.listGstRegistrations(companyId);
      this.registrations.set(list);
    } catch {
      this.registrations.set([]);
    }
  }

  onRegistrationChange(regId: string): void {
    this.selectedRegistrationId.set(regId);
    void this.reloadReport();
  }

  async reloadReport(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.loading.set(true);
    try {
      const data = await this.statutoryService.getGstr1(companyId, {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      });
      this.report.set(data);
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  async exportJson(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    await this.statutoryService.exportGstr1(companyId, {
      fromDate: this.fromDate(),
      toDate: this.toDate(),
      gstRegistrationId: this.selectedRegistrationId() || null,
    });
    this.statusMessage.set('Exported canonical GSTN Offline Tool GSTR-1 JSON.');
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'gstr-1',
      {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `GSTR1_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set('Opened Form GSTR-1 deterministic PDF for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'gstr-1',
      {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `GSTR1_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusMessage.set('Downloaded Form GSTR-1 deterministic PDF.');
  }

  private activeDrillableVoucherIds(): readonly (string | undefined)[] {
    const r = this.report();
    if (!r) return [];
    switch (this.activeTab()) {
      case 'B2B':
        return r.b2b.map((x) => x.voucherId);
      case 'B2CL':
        return r.b2cl.map((x) => x.voucherId);
      case 'CDNR':
        return r.cdnr.map((x) => x.voucherId);
      case 'CDNUR':
        return r.cdnur.map((x) => x.voucherId);
      case 'EXP':
        return r.exp.map((x) => x.voucherId);
      default:
        return [];
    }
  }

  onPageKeydown(event: KeyboardEvent): void {
    if (this.uncertainModalOpen() || this.reportOutputOpen()) {
      return;
    }
    const tag = (event.target as HTMLElement | null)?.tagName;
    if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') {
      return;
    }
    const ids = this.activeDrillableVoucherIds();
    if (ids.length === 0) return;
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.focusedRowIndex.set(Math.min(ids.length - 1, this.focusedRowIndex() + 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.focusedRowIndex.set(Math.max(0, this.focusedRowIndex() - 1));
    } else if (event.key === 'Enter') {
      const targetId = ids[this.focusedRowIndex()];
      if (targetId) {
        event.preventDefault();
        this.drillToVoucher(targetId);
      }
    }
  }

  onRowClick(idx: number, voucherId?: string): void {
    this.focusedRowIndex.set(idx);
    if (voucherId) {
      this.drillToVoucher(voucherId);
    }
  }

  drillToVoucherIfPresent(voucherId?: string): void {
    if (voucherId) {
      this.drillToVoucher(voucherId);
    }
  }

  async openUncertainModal(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.conflictError.set(null);
    this.resolvingItem.set(null);
    this.releaseResolveModalContext();
    this.uncertainModalOpen.set(true);
    try {
      const list = await this.statutoryService.listUncertainTransactions(
        companyId,
        this.fromDate(),
        this.toDate(),
        this.selectedRegistrationId() || null,
      );
      this.uncertainItems.set(list);
    } catch {
      this.uncertainItems.set([]);
    }
  }

  onUncertainEsc(): void {
    if (this.resolvingItem()) {
      this.closeResolveDrawer();
    } else {
      this.closeUncertainModal();
    }
  }

  closeUncertainModal(): void {
    this.releaseResolveModalContext();
    this.resolvingItem.set(null);
    this.uncertainModalOpen.set(false);
    this.conflictError.set(null);
  }

  openResolveDrawer(item: UncertainTransactionDto): void {
    this.conflictError.set(null);
    this.resolvingItem.set(item);
    this.resolvePartyGstin.set(item.partyGstin ?? '');
    this.resolvePos.set(item.partyGstin ? item.partyGstin.slice(0, 2) : '');
    this.resolveHsn.set('');
    this.resolveGstRate.set('');
    this.resolveCessRate.set('');
    this.resolveCessPerUnit.set('');
    this.resolveExportType.set('');
    this.resolveShippingBillNo.set('');
    this.resolveShippingBillDate.set('');
    this.resolveShippingPortCode.set('');
    this.resolveOriginalInvoiceNo.set('');
    this.resolveOriginalInvoiceDate.set('');
    this.resolveCdnReasonCode.set('');
    this.resolveDutyHeadsJson.set('');
    this.resolveUpdatePartyMaster.set(true);
    this.resolveRemarks.set('');

    this.releaseResolveModalContext();
    this.resolveModalHandle = this.shortcutRegistry.openModalContext([
      {
        contextId: 'gst.uncertainResolve',
        locale: 'en-GB',
        commandId: 'gst.resolveUncertain',
        label: 'Save & Recompute',
        letterPair: asciiPair('S/s'),
        permissionRef: 'statutory.gst.write',
        effect: 'Submit statutory resolution and recompute GST allocations.',
        normalActivation: () => this.submitResolve(),
        iconSemanticId: 'mc.icon.save-document',
        stateTokenRole: 'action.primary',
        isMutation: true,
      },
      {
        contextId: 'gst.uncertainResolve',
        locale: 'en-GB',
        commandId: 'editor.close',
        label: 'Close',
        letterPair: asciiPair('C/c'),
        permissionRef: 'authenticated',
        effect: 'Return to uncertain transactions list.',
        normalActivation: () => this.closeResolveDrawer(),
        iconSemanticId: 'mc.icon.close',
        stateTokenRole: 'action.secondary',
      },
    ]);
  }

  closeResolveDrawer(): void {
    this.releaseResolveModalContext();
    this.resolvingItem.set(null);
    this.conflictError.set(null);
  }

  private releaseResolveModalContext(): void {
    this.resolveModalHandle?.close();
    this.resolveModalHandle = null;
  }

  async submitResolve(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const item = this.resolvingItem();
    if (!companyId || !item) {
      return;
    }
    this.conflictError.set(null);

    let dutyMap: Record<string, string> | null = null;
    const rawDutyMap = this.resolveDutyHeadsJson().trim();
    if (rawDutyMap) {
      try {
        const parsed: unknown = JSON.parse(rawDutyMap);
        if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
          dutyMap = parsed as Record<string, string>;
        } else {
          this.conflictError.set('Duty ledger tax head mapping must be a JSON object.');
          return;
        }
      } catch {
        this.conflictError.set('Invalid JSON in Duty Ledger Tax Head mapping.');
        return;
      }
    }

    const payload: ResolveUncertainTransactionRequest = {
      partyGstin: this.resolvePartyGstin().trim() || null,
      placeOfSupplyState: this.resolvePos().trim() || null,
      hsnSacCode: this.resolveHsn().trim() || null,
      gstRatePct: this.resolveGstRate().trim() || null,
      cessRatePct: this.resolveCessRate().trim() || null,
      cessPerUnit: this.resolveCessPerUnit().trim() || null,
      exportType: this.resolveExportType().trim() || null,
      shippingBillNo: this.resolveShippingBillNo().trim() || null,
      shippingBillDate: this.resolveShippingBillDate().trim() || null,
      shippingPortCode: this.resolveShippingPortCode().trim() || null,
      originalInvoiceNo: this.resolveOriginalInvoiceNo().trim() || null,
      originalInvoiceDate: this.resolveOriginalInvoiceDate().trim() || null,
      cdnReasonCode: this.resolveCdnReasonCode().trim() || null,
      dutyLedgerTaxHeads: dutyMap,
      updatePartyMaster: this.resolveUpdatePartyMaster(),
      resolutionRemarks: this.resolveRemarks().trim() || null,
    };

    try {
      await this.statutoryService.resolveUncertainTransaction(companyId, item.voucherId, payload);
      this.uncertainItems.update((list) => list.filter((x) => x.voucherId !== item.voucherId));
      this.report.update((curr) =>
        curr ? { ...curr, uncertainCount: Math.max(0, curr.uncertainCount - 1) } : curr,
      );
      this.closeResolveDrawer();
      this.statusMessage.set(
        `Resolved uncertain voucher ${item.voucherTypeName} #${item.voucherNumber} and recomputed GST allocations.`,
      );
      void this.reloadReport();
    } catch (err: unknown) {
      this.conflictError.set(
        extractApiErrorMessage(err, 'Unable to resolve uncertain transaction.'),
      );
    }
  }

  reasonFor(voucherId: string): string {
    return this.conflictReasons()[voucherId] ?? '';
  }

  setReason(voucherId: string, reason: string): void {
    this.conflictReasons.update((prev) => ({ ...prev, [voucherId]: reason }));
  }

  async acceptConflict(item: UncertainTransactionDto): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    const reason = this.reasonFor(item.voucherId).trim();
    if (!reason) {
      this.conflictError.set('Mandatory audit reason is required before accepting a tax conflict.');
      return;
    }
    this.conflictError.set(null);
    try {
      await this.statutoryService.acceptUncertainConflict(companyId, item.voucherId, reason);
      this.uncertainItems.update((list) => list.filter((x) => x.voucherId !== item.voucherId));
      this.report.update((curr) =>
        curr ? { ...curr, uncertainCount: Math.max(0, curr.uncertainCount - 1) } : curr,
      );
    } catch (err: unknown) {
      this.conflictError.set(
        extractApiErrorMessage(err, 'Unable to accept uncertain conflict.'),
      );
    }
  }

  drillToVoucher(voucherId: string): void {
    this.closeUncertainModal();
    void this.router.navigate(['/app/vouchers', voucherId]);
  }
}
