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
import { CompanyContextStore, FiscalYearSummary } from '../../state/company-context.store';
import { ReportsService } from '../reports/reports.service';
import {
  TdsChallanDto,
  TdsDeductionRowDto,
  TdsForm26qReportDto,
  TdsFormType,
  TdsFvuFileFormat,
  TdsFvuValidationResponseDto,
  TdsNatureDto,
  TdsQuarter,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

export type TdsWorkbenchTab = 'FORM_26Q' | 'CHALLAN' | 'OUTSTANDINGS' | 'FORM_27EQ';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function isValidUuid(value: string | null | undefined): value is string {
  return typeof value === 'string' && UUID_PATTERN.test(value.trim());
}

@Component({
  selector: 'mc-tds-26q-workbench',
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
    <div class="tds-page">
      <header class="mc-card tds-header">
        <div>
          <span class="return-pill">Income Tax TDS &amp; TCS &bull; Form 26Q / 27EQ &amp; Protean FVU 1.2</span>
          <h1>TDS Form 26Q, TCS Form 27EQ &amp; ITNS 281 Challan Workbench</h1>
          <p class="subtitle">
            Sec 194C/194J/194H/194I/194Q/206C &bull; Sec 197 Certs &bull; Sec 206AA 20% No-PAN &bull;
            Alt+V = Validate FVU 1.2 &bull; Alt+E = Export FVU/TXT &bull; Ctrl+P = PDF
          </p>
        </div>

        <div class="header-controls">
          <label class="inline-field">
            <span>Fiscal Year</span>
            <select
              class="mc-input mc-code"
              data-testid="tds-fy-select"
              [ngModel]="fiscalYearId()"
              (focus)="ensureFiscalYearsLoaded()"
              (ngModelChange)="onFiscalYearChange($event)"
            >
              @if (fiscalYears().length === 0) {
                <option [value]="fiscalYearId()">{{ fiscalYearId() || 'Active Fiscal Year' }}</option>
              }
              @for (fy of fiscalYears(); track fy.id) {
                <option [value]="fy.id">{{ fy.displayLabel || fy.code }}</option>
              }
            </select>
          </label>

          <div class="quarter-pills" role="group" aria-label="Select TDS Quarter">
            @for (q of quarters; track q) {
              <button
                type="button"
                class="q-pill"
                [class.q-active]="quarter() === q"
                [attr.data-testid]="'tds-quarter-' + q"
                (click)="selectQuarter(q)"
              >
                {{ q }}
              </button>
            }
          </div>

          <label class="inline-field">
            <span>Format</span>
            <select
              class="mc-input"
              data-testid="tds-fvu-format-select"
              [ngModel]="fvuFileFormat()"
              (ngModelChange)="fvuFileFormat.set($event)"
            >
              <option value="FVU">.fvu</option>
              <option value="TXT">.txt (Protean Input)</option>
            </select>
          </label>

          <button type="button" class="mc-btn" (click)="toggleNaturesPanel()">
            Section Rates
          </button>

          <a
            routerLink="/app/statutory/tds-natures"
            class="mc-btn"
            data-testid="tds-manage-natures-link"
          >
            Manage Natures
          </a>

          <button
            type="button"
            class="mc-btn"
            data-testid="tds-open-challan-modal-btn"
            (click)="openChallanModal()"
          >
            + Record ITNS 281
          </button>

          <button
            type="button"
            class="mc-btn"
            data-testid="tds-validate-fvu-btn"
            (click)="validateFvu()"
          >
            Validate FVU 1.2 (Alt+V)
          </button>

          <button
            type="button"
            class="mc-btn"
            data-testid="tds-print-pdf-btn"
            (click)="reportOutputOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>

          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="tds-export-fvu-btn"
            (click)="exportFvu()"
          >
            Export FVU 1.2 ({{ activeFormType() }})
          </button>
        </div>
      </header>

      <!-- Workbench View Tabs -->
      <nav class="tab-strip" role="tablist" aria-label="TDS and TCS Views">
        <button
          type="button"
          role="tab"
          class="tab-btn"
          [class.tab-active]="activeTab() === 'FORM_26Q'"
          data-testid="tds-tab-FORM_26Q"
          (click)="switchTab('FORM_26Q')"
        >
          Form 26Q (TDS)
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          [class.tab-active]="activeTab() === 'CHALLAN'"
          data-testid="tds-tab-CHALLAN"
          (click)="switchTab('CHALLAN')"
        >
          ITNS 281 Challan Mapping
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          [class.tab-active]="activeTab() === 'OUTSTANDINGS'"
          data-testid="tds-tab-OUTSTANDINGS"
          (click)="switchTab('OUTSTANDINGS')"
        >
          TDS Outstandings / Deductions
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          [class.tab-active]="activeTab() === 'FORM_27EQ'"
          data-testid="tds-tab-FORM_27EQ"
          (click)="switchTab('FORM_27EQ')"
        >
          Form 27EQ (TCS)
        </button>
      </nav>

      @if (bannerMessage(); as msg) {
        <div
          class="status-banner"
          [class.status-err]="bannerIsError()"
          data-testid="tds-status-banner"
          role="status"
        >
          {{ msg }}
        </div>
      }

      <!-- Protean FVU 1.2 Pre-Export Validation Diagnostics Panel -->
      @if (fvuValidation(); as val) {
        <section
          class="mc-card fvu-panel"
          [class.fvu-valid]="val.valid"
          [class.fvu-invalid]="!val.valid"
          data-testid="tds-fvu-validation-panel"
        >
          <header class="fvu-head">
            <div>
              <strong>
                Protean FVU {{ val.fvuVersion }} Pre-Validation (Form {{ val.formType }} &bull; {{ val.quarter }}):
              </strong>
              @if (val.valid) {
                <span class="fvu-pill fvu-pill-ok">READY FOR EXPORT</span>
              } @else {
                <span class="fvu-pill fvu-pill-err">{{ val.errorCount }} ERROR(S) BLOCKING EXPORT</span>
              }
            </div>
            <div class="fvu-meta">
              TAN: <mc-code-badge [code]="val.companyTan || 'MISSING'" /> &bull;
              Mapped: <strong>{{ val.mappedDeductionCount }}/{{ val.deductionCount }}</strong>
              (Unmapped: <strong>{{ val.unmappedDeductionCount }}</strong>)
            </div>
          </header>

          @if (val.errors.length > 0) {
            <ul class="fvu-error-list" data-testid="tds-fvu-errors-list">
              @for (e of val.errors; track e.code + (e.voucherId ?? '') + $index) {
                <li>
                  <mc-code-badge [code]="e.code" />
                  <span>{{ e.message }}</span>
                  @if (e.voucherId) {
                    <button
                      type="button"
                      class="link-btn"
                      [attr.data-testid]="'fvu-jump-voucher-' + e.voucherId"
                      (click)="drillToVoucher(e.voucherId)"
                    >
                      Open Voucher #{{ e.voucherNumber || 'Edit' }}
                    </button>
                  } @else if (e.code.includes('TAN')) {
                    <button
                      type="button"
                      class="link-btn"
                      data-testid="fvu-jump-company-tan"
                      (click)="jumpToCompanyTan()"
                    >
                      Configure Company TAN &#x2192;
                    </button>
                  }
                </li>
              }
            </ul>
          }
          @if (val.warnings.length > 0) {
            <ul class="fvu-warn-list">
              @for (w of val.warnings; track w) {
                <li>Warning: {{ w }}</li>
              }
            </ul>
          }
        </section>
      }

      @if (naturesOpen() && natures().length > 0) {
        <section class="mc-card section-card" data-testid="tds-natures-panel">
          <header class="card-subhead">
            <h2>Active TDS / TCS Nature of Payment Thresholds &amp; Rates</h2>
          </header>
          <table class="mc-table">
            <thead>
              <tr>
                <th>Section</th>
                <th>Description</th>
                <th class="num-col">Single Bill Limit</th>
                <th class="num-col">Annual Limit</th>
                <th class="num-col">Ind / HUF %</th>
                <th class="num-col">Company / Firm %</th>
                <th class="num-col">No-PAN (206AA) %</th>
              </tr>
            </thead>
            <tbody>
              @for (n of natures(); track n.sectionCode) {
                <tr>
                  <td><mc-code-badge [code]="n.sectionCode" /></td>
                  <td>{{ n.description }}</td>
                  <td class="mc-amount num-col">{{ n.singleBillThreshold | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ n.annualAggregateThreshold | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ n.rateIndividualHufPct }}%</td>
                  <td class="mc-amount num-col">{{ n.rateOtherDeducteePct }}%</td>
                  <td class="mc-amount num-col">{{ n.noPanHigherRatePct }}%</td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      }

      @if (loading()) {
        <div class="mc-card state-box">Loading Form {{ activeFormType() }} deductions and ITNS 281 challans...</div>
      } @else {
        @if (report(); as r) {
          <section class="kpi-grid" aria-label="TDS Return Totals">
            <article class="mc-card kpi-card">
              <span class="kpi-label">Total Gross Paid / Credited ({{ r.quarter }})</span>
              <span class="mc-amount kpi-val" data-testid="tds-total-gross">
                {{ r.totalGrossAmount | mcIndianCurrency }}
              </span>
            </article>
            <article class="mc-card kpi-card">
              <span class="kpi-label">Total {{ activeFormType() === '27EQ' ? 'TCS Collected' : 'TDS Deducted' }}</span>
              <span class="mc-amount kpi-val kpi-teal" data-testid="tds-total-deducted">
                {{ r.totalTdsDeducted | mcIndianCurrency }}
              </span>
            </article>
            <article class="mc-card kpi-card">
              <span class="kpi-label">Total Deposited (ITNS 281)</span>
              <span class="mc-amount kpi-val" data-testid="tds-total-deposited">
                {{ r.totalTdsDeposited | mcIndianCurrency }}
              </span>
            </article>
            <article class="mc-card kpi-card">
              <span class="kpi-label">Unpaid / Balance {{ activeFormType() === '27EQ' ? 'TCS' : 'TDS' }}</span>
              <span class="mc-amount kpi-val" data-testid="tds-unpaid-balance">
                {{ r.unpaidTdsAmount | mcIndianCurrency }}
              </span>
            </article>
          </section>
        }

        @if (activeTab() === 'OUTSTANDINGS') {
          <!-- Live Deductions Register (GET /tds/deductions) -->
          <section class="mc-card section-card" data-testid="tds-outstandings-panel">
            <header class="card-subhead">
              <h2>TDS / TCS Deductions Register ({{ liveDeductions().length }})</h2>
              <div class="sub-controls">
                <select
                  class="mc-input"
                  data-testid="tds-deductions-status-filter"
                  [ngModel]="deductionStatusFilter()"
                  (ngModelChange)="deductionStatusFilter.set($event); loadLiveDeductions()"
                >
                  <option value="UNMAPPED">Unmapped / Unpaid Only</option>
                  <option value="ALL">All Deductions</option>
                  <option value="MAPPED">Mapped to Challan</option>
                </select>
              </div>
            </header>
            <table class="mc-table" data-testid="tds-live-deductions-table">
              <thead>
                <tr>
                  <th>Date &amp; Voucher</th>
                  <th>Section</th>
                  <th>Deductee &amp; PAN</th>
                  <th>Sec 197 Cert / 206AA</th>
                  <th class="num-col">Gross</th>
                  <th class="num-col">Rate %</th>
                  <th class="num-col">Tax</th>
                  <th>Challan</th>
                </tr>
              </thead>
              <tbody>
                @for (d of liveDeductions(); track (d.id ?? d.voucherId ?? '') + $index) {
                  <tr
                    tabindex="0"
                    class="drill-row"
                    (click)="drillToVoucherIfPresent(d.voucherId)"
                    (keydown.enter)="drillToVoucherIfPresent(d.voucherId)"
                  >
                    <td>
                      <div>{{ d.deductionDate }}</div>
                      @if (d.voucherNumber) {
                        <div class="mc-code">#{{ d.voucherNumber }}</div>
                      }
                    </td>
                    <td><mc-code-badge [code]="d.sectionCode" /></td>
                    <td>
                      <div><strong>{{ d.deducteeName }}</strong></div>
                      @if (d.deducteePan || d.deducteePanMasked) {
                        <mc-code-badge [code]="(d.deducteePan || d.deducteePanMasked)!" />
                      }
                    </td>
                    <td>
                      @if (d.lowerCertNumber) {
                        <span class="cert-badge" data-testid="tds-sec197-badge">
                          Sec 197: {{ d.lowerCertNumber }}
                        </span>
                      } @else if (d.higherRate206aaApplied || !d.hasValidPan) {
                        <span class="nopan-badge">20% Sec 206AA</span>
                      } @else {
                        <span class="muted-sub">Standard</span>
                      }
                    </td>
                    <td class="mc-amount num-col">{{ d.grossAmount | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ d.tdsRatePct }}%</td>
                    <td class="mc-amount num-col"><strong>{{ d.tdsAmount | mcIndianCurrency }}</strong></td>
                    <td>
                      @if (d.challanSerialNo) {
                        <mc-code-badge [code]="d.challanSerialNo" />
                      } @else {
                        <span class="unmapped-badge">UNMAPPED</span>
                      }
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="8" class="empty-cell">No matching TDS deductions for current filter.</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        } @else {
          <!-- Annexure I Deductions Table (Form 26Q / Form 27EQ) -->
          @if (report(); as r) {
            @if (activeTab() !== 'CHALLAN') {
              <section class="mc-card section-card">
                <header class="card-subhead">
                  <h2>
                    Annexure I — {{ activeFormType() === '27EQ' ? 'Collectee Wise TCS Schedule (Form 27EQ)' : 'Deductee Wise TDS Schedule (Form 26Q)' }} ({{ r.quarter }})
                  </h2>
                  <a routerLink="/app/statutory/gstr3b" class="mc-btn">GSTR-3B</a>
                </header>
                <table class="mc-table" data-testid="tds-deductions-table">
                  <thead>
                    <tr>
                      <th>Date &amp; Voucher</th>
                      <th>Section</th>
                      <th>Deductee / Collectee</th>
                      <th>PAN / Sec 197 / Sec 206AA</th>
                      <th class="num-col">Gross Amount</th>
                      <th class="num-col">Rate %</th>
                      <th class="num-col">{{ activeFormType() === '27EQ' ? 'TCS Collected' : 'TDS Deducted' }}</th>
                      <th>Challan</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (d of r.deductions; track (d.id ?? d.voucherId ?? '') + d.deducteeName + d.deductionDate + $index) {
                      <tr
                        tabindex="0"
                        class="drill-row"
                        (click)="drillToVoucherIfPresent(d.voucherId)"
                        (keydown.enter)="drillToVoucherIfPresent(d.voucherId)"
                      >
                        <td>
                          <div>{{ d.deductionDate }}</div>
                          @if (d.voucherNumber) {
                            <div class="mc-code">#{{ d.voucherNumber }}</div>
                          }
                        </td>
                        <td><mc-code-badge [code]="d.sectionCode" /></td>
                        <td><strong>{{ d.deducteeName }}</strong></td>
                        <td>
                          @if (d.lowerCertNumber) {
                            <span class="cert-badge" data-testid="tds-sec197-badge">
                              Sec 197: {{ d.lowerCertNumber }}
                            </span>
                          } @else if (d.deducteePan && d.hasValidPan && !d.higherRate206aaApplied) {
                            <mc-code-badge [code]="d.deducteePan" />
                          } @else {
                            <span class="nopan-badge" data-testid="tds-206aa-badge">
                              20% No-PAN (Sec 206AA)
                            </span>
                          }
                        </td>
                        <td class="mc-amount num-col">{{ d.grossAmount | mcIndianCurrency }}</td>
                        <td class="mc-amount num-col">{{ d.tdsRatePct }}%</td>
                        <td class="mc-amount num-col"><strong>{{ d.tdsAmount | mcIndianCurrency }}</strong></td>
                        <td>
                          @if (d.challanSerialNo || d.challanId) {
                            <mc-code-badge [code]="d.challanSerialNo || 'MAPPED'" />
                          } @else {
                            <span class="unmapped-badge">UNMAPPED</span>
                          }
                        </td>
                      </tr>
                    } @empty {
                      <tr>
                        <td colspan="8" class="empty-cell">
                          No {{ activeFormType() === '27EQ' ? 'TCS collections' : 'TDS deductions' }} recorded in {{ r.quarter }}.
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </section>
            }

            <!-- ITNS 281 Bank Challans + Deduction Mapping Action -->
            <section class="mc-card section-card">
              <header class="card-subhead">
                <h2>ITNS 281 Bank Challans Mapped to {{ r.quarter }}</h2>
                <button type="button" class="mc-btn" (click)="openChallanModal()">
                  + Record Challan
                </button>
              </header>
              <table class="mc-table" data-testid="tds-challans-table">
                <thead>
                  <tr>
                    <th>Deposit Date</th>
                    <th>Section / Head</th>
                    <th>BSR Code (7-Digit)</th>
                    <th>Challan Serial (5-Digit)</th>
                    <th class="num-col">TDS Amount</th>
                    <th class="num-col">Total Deposited</th>
                    <th class="num-col">Unallocated</th>
                    <th>Mapping</th>
                  </tr>
                </thead>
                <tbody>
                  @for (c of displayedChallans(); track c.id) {
                    <tr>
                      <td>{{ c.depositDate }}</td>
                      <td>
                        <mc-code-badge [code]="c.sectionCode" />
                        @if (c.minorHeadCode) {
                          <span class="muted-sub"> ({{ c.minorHeadCode }})</span>
                        }
                      </td>
                      <td class="mc-code">{{ c.bsrCode }}</td>
                      <td class="mc-code">{{ c.challanSerialNo }}</td>
                      <td class="mc-amount num-col">{{ c.tdsAmount | mcIndianCurrency }}</td>
                      <td class="mc-amount num-col"><strong>{{ c.totalAmount | mcIndianCurrency }}</strong></td>
                      <td class="mc-amount num-col">{{ (c.unallocatedBalance ?? '0.00') | mcIndianCurrency }}</td>
                      <td>
                        <button
                          type="button"
                          class="mc-btn mc-btn-primary"
                          [attr.data-testid]="'tds-map-challan-btn-' + c.id"
                          (click)="openChallanMapModal(c)"
                        >
                          Map Deductions ({{ c.linkedDeductionCount ?? 0 }})
                        </button>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="8" class="empty-cell">No ITNS 281 challans recorded for {{ r.quarter }}.</td>
                    </tr>
                  }
                </tbody>
              </table>
            </section>
          }
        }
      }

      <!-- Record ITNS 281 Challan Modal -->
      @if (challanModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Record ITNS 281 TDS Challan"
          data-testid="tds-challan-modal"
          (keydown.escape)="challanModalOpen.set(false)"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>Record ITNS 281 Deposit Challan ({{ quarter() }})</h2>
              <button type="button" class="mc-btn" (click)="challanModalOpen.set(false)">
                Esc Close
              </button>
            </header>

            @if (challanError(); as err) {
              <div class="modal-error" data-testid="tds-challan-error" role="alert">{{ err }}</div>
            }

            <form class="dialog-form" (ngSubmit)="submitChallan()">
              <div class="two-col">
                <div class="field-group">
                  <label for="ch-section">Section Code</label>
                  <select
                    id="ch-section"
                    name="sectionCode"
                    class="mc-input"
                    data-testid="challan-section-select"
                    [ngModel]="challanSection()"
                    (ngModelChange)="challanSection.set($event)"
                  >
                    @for (opt of challanSectionOptions(); track opt.sectionCode) {
                      <option [value]="opt.sectionCode">
                        {{ opt.sectionCode }} — {{ opt.label }}
                      </option>
                    }
                  </select>
                </div>

                <div class="field-group">
                  <label for="ch-minor-head">Minor Head Code</label>
                  <select
                    id="ch-minor-head"
                    name="minorHeadCode"
                    class="mc-input"
                    [ngModel]="challanMinorHead()"
                    (ngModelChange)="challanMinorHead.set($event)"
                  >
                    <option value="200">200 — TDS/TCS Payable by Taxpayer</option>
                    <option value="400">400 — Regular Assessment</option>
                  </select>
                </div>
              </div>

              <div class="three-col">
                <div class="field-group">
                  <label for="ch-date">Bank Deposit Date</label>
                  <input
                    id="ch-date"
                    name="depositDate"
                    type="date"
                    class="mc-input"
                    data-testid="challan-date-input"
                    [ngModel]="challanDate()"
                    (ngModelChange)="challanDate.set($event)"
                  />
                </div>
                <div class="field-group">
                  <label for="ch-bsr">7-Digit Bank BSR Code</label>
                  <input
                    id="ch-bsr"
                    name="bsrCode"
                    type="text"
                    maxlength="7"
                    class="mc-input mc-code"
                    data-testid="challan-bsr-input"
                    [ngModel]="challanBsrCode()"
                    (ngModelChange)="challanBsrCode.set($event)"
                    placeholder="0510308"
                  />
                </div>
                <div class="field-group">
                  <label for="ch-serial">5-Digit Challan Serial No</label>
                  <input
                    id="ch-serial"
                    name="challanSerialNo"
                    type="text"
                    maxlength="5"
                    class="mc-input mc-code"
                    data-testid="challan-serial-input"
                    [ngModel]="challanSerialNo()"
                    (ngModelChange)="challanSerialNo.set($event)"
                    placeholder="00412"
                  />
                </div>
              </div>

              <div class="three-col">
                <div class="field-group">
                  <label for="ch-amount">TDS/TCS Tax (&#x20B9;)</label>
                  <input
                    id="ch-amount"
                    name="tdsAmount"
                    type="text"
                    class="mc-input mc-amount"
                    data-testid="challan-amount-input"
                    [ngModel]="challanTdsAmount()"
                    (ngModelChange)="challanTdsAmount.set($event)"
                    placeholder="4500.00"
                  />
                </div>
                <div class="field-group">
                  <label for="ch-surcharge">Surcharge (&#x20B9;)</label>
                  <input
                    id="ch-surcharge"
                    name="surchargeAmount"
                    type="text"
                    class="mc-input mc-amount"
                    [ngModel]="challanSurcharge()"
                    (ngModelChange)="challanSurcharge.set($event)"
                  />
                </div>
                <div class="field-group">
                  <label for="ch-cess">Education Cess (&#x20B9;)</label>
                  <input
                    id="ch-cess"
                    name="cessAmount"
                    type="text"
                    class="mc-input mc-amount"
                    [ngModel]="challanCess()"
                    (ngModelChange)="challanCess.set($event)"
                  />
                </div>
              </div>

              <div class="three-col">
                <div class="field-group">
                  <label for="ch-interest">Interest (&#x20B9;)</label>
                  <input
                    id="ch-interest"
                    name="interestAmount"
                    type="text"
                    class="mc-input mc-amount"
                    [ngModel]="challanInterest()"
                    (ngModelChange)="challanInterest.set($event)"
                  />
                </div>
                <div class="field-group">
                  <label for="ch-fee">Sec 234E Late Fee (&#x20B9;)</label>
                  <input
                    id="ch-fee"
                    name="fee234e"
                    type="text"
                    class="mc-input mc-amount"
                    [ngModel]="challanFee234e()"
                    (ngModelChange)="challanFee234e.set($event)"
                  />
                </div>
                <div class="field-group">
                  <label>Auto-Computed Total (&#x20B9;)</label>
                  <div class="readonly-total mc-amount" data-testid="challan-computed-total">
                    {{ challanComputedTotal() | mcIndianCurrency }}
                  </div>
                </div>
              </div>

              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="challanModalOpen.set(false)">
                  Cancel
                </button>
                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="challan-submit-btn"
                >
                  Save ITNS 281 Challan (Ctrl+A)
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- Map Deductions to Challan Modal (tds.challanMap) -->
      @if (mappingChallan(); as targetChallan) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Map Deductions to Challan"
          data-testid="tds-challan-map-modal"
          (keydown.escape)="closeChallanMapModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>
                Map Deductions to Challan #{{ targetChallan.challanSerialNo }} (BSR {{ targetChallan.bsrCode }})
              </h2>
              <button type="button" class="mc-btn" (click)="closeChallanMapModal()">Esc Close</button>
            </header>

            @if (mapError(); as mErr) {
              <div class="modal-error" data-testid="tds-map-error" role="alert">{{ mErr }}</div>
            }

            <div class="dialog-form">
              <div class="map-summary">
                <span>Challan Amount: <strong class="mc-amount">{{ targetChallan.tdsAmount | mcIndianCurrency }}</strong></span>
                <span>Selected Deductions Sum: <strong class="mc-amount">{{ selectedMapDeductionsTotal() | mcIndianCurrency }}</strong></span>
              </div>

              <div class="map-list">
                @for (d of mappableDeductions(); track d.id ?? d.voucherId ?? $index) {
                  @if (d.id) {
                    <label class="map-item">
                      <input
                        type="checkbox"
                        [checked]="selectedMapDeductionIds().has(d.id)"
                        [attr.data-testid]="'map-deduction-cb-' + d.id"
                        (change)="toggleMapDeduction(d.id)"
                      />
                      <span>
                        <strong>{{ d.deducteeName }}</strong>
                        (<span class="mc-code">{{ d.sectionCode }}</span> &bull; {{ d.deductionDate }})
                      </span>
                      <span class="mc-amount">{{ d.tdsAmount | mcIndianCurrency }}</span>
                    </label>
                  }
                } @empty {
                  <div class="empty-cell">No mappable deductions found in this quarter.</div>
                }
              </div>

              <label class="checkbox-line">
                <input
                  type="checkbox"
                  [ngModel]="mapReplaceExisting()"
                  (ngModelChange)="mapReplaceExisting.set($event)"
                />
                <span>Replace existing mapped deductions on this challan</span>
              </label>

              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="closeChallanMapModal()">Cancel</button>
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="tds-map-submit-btn"
                  (click)="submitChallanMapping()"
                >
                  Save Challan Mapping
                </button>
              </div>
            </div>
          </div>
        </div>
      }

      <mc-report-output-modal
        [open]="reportOutputOpen()"
        [reportTitle]="activeFormType() === '27EQ' ? 'TCS Form 27EQ Quarterly Return' : 'TDS Form 26Q Quarterly Return'"
        [boundsLabel]="'Quarter ' + quarter() + ' (' + fiscalYearId() + ')'"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="reportOutputOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .tds-page {
      display: flex;
      flex-direction: column;
      gap: 0.85rem;
    }

    .tds-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .tds-header h1 {
      margin: 0.2rem 0;
      font-size: 1.03rem;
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

    .subtitle {
      margin: 0;
      font-size: 0.74rem;
      color: #cfe2eb;
    }

    .header-controls {
      display: flex;
      align-items: end;
      flex-wrap: wrap;
      gap: 0.45rem;
    }

    .inline-field {
      display: flex;
      flex-direction: column;
      gap: 0.18rem;
      font-size: 0.72rem;
      font-weight: 600;
      color: #d3e5ee;
    }

    .quarter-pills {
      display: flex;
      gap: 0.25rem;
      background: rgba(255, 255, 255, 0.1);
      padding: 0.2rem;
      border-radius: 6px;
    }

    .q-pill {
      border: none;
      background: transparent;
      color: #d3e5ee;
      padding: 0.28rem 0.65rem;
      border-radius: 4px;
      font-weight: 700;
      font-size: 0.78rem;
      cursor: pointer;
    }

    .q-active {
      background: #008d87;
      color: #ffffff;
    }

    .tab-strip {
      display: flex;
      flex-wrap: wrap;
      gap: 0.45rem;
    }

    .tab-btn {
      padding: 0.45rem 0.85rem;
      border-radius: 6px;
      border: 1px solid #c5d8d5;
      background: #ffffff;
      color: #142f42;
      font-weight: 700;
      font-size: 0.8rem;
      cursor: pointer;
    }

    .tab-active {
      background: #008d87;
      border-color: #006d68;
      color: #ffffff;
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

    .status-err {
      background: #fdecec;
      border-color: #d64545;
      color: #8f1d1d;
    }

    .fvu-panel {
      padding: 0.75rem 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.5rem;
    }

    .fvu-valid {
      border: 1px solid #22b69c;
      background: #f0faf8;
    }

    .fvu-invalid {
      border: 1px solid #d64545;
      background: #fff6f6;
    }

    .fvu-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
      font-size: 0.84rem;
    }

    .fvu-pill {
      margin-left: 0.45rem;
      padding: 0.1rem 0.45rem;
      border-radius: 999px;
      font-size: 0.7rem;
      font-weight: 700;
    }

    .fvu-pill-ok {
      background: #dff6ef;
      color: #006d68;
    }

    .fvu-pill-err {
      background: #fde2e2;
      color: #9e1c1c;
    }

    .fvu-meta {
      font-size: 0.78rem;
      color: #3f5866;
    }

    .fvu-error-list,
    .fvu-warn-list {
      margin: 0;
      padding-left: 1.2rem;
      display: flex;
      flex-direction: column;
      gap: 0.3rem;
      font-size: 0.8rem;
    }

    .fvu-error-list li {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.45rem;
      color: #8f1d1d;
    }

    .link-btn {
      border: none;
      background: transparent;
      color: #006d68;
      font-weight: 700;
      font-size: 0.78rem;
      cursor: pointer;
      text-decoration: underline;
      padding: 0;
    }

    .kpi-grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(205px, 1fr));
      gap: 0.65rem;
    }

    .kpi-card {
      padding: 0.7rem 0.9rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .kpi-label {
      font-size: 0.75rem;
      font-weight: 600;
      color: #4f6775;
    }

    .kpi-val {
      font-size: 1.04rem;
      font-weight: 700;
      color: #142f42;
    }

    .kpi-teal {
      color: #006d68;
    }

    .section-card {
      overflow: hidden;
    }

    .card-subhead {
      padding: 0.65rem 1rem;
      background: #f6faf9;
      border-bottom: 1px solid #d4e2e0;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 0.5rem;
    }

    .card-subhead h2 {
      margin: 0;
      font-size: 0.88rem;
      font-weight: 700;
      color: #142f42;
    }

    .drill-row {
      cursor: pointer;
    }

    .nopan-badge,
    .unmapped-badge,
    .cert-badge {
      display: inline-block;
      padding: 0.1rem 0.45rem;
      border-radius: 999px;
      font-size: 0.7rem;
      font-weight: 700;
    }

    .nopan-badge {
      background: #fde2e2;
      color: #9e1c1c;
    }

    .unmapped-badge {
      background: #fff3d6;
      color: #8a5300;
    }

    .cert-badge {
      background: #dff6ef;
      color: #006d68;
    }

    .muted-sub {
      font-size: 0.74rem;
      color: #5b7280;
    }

    .num-col {
      text-align: right;
    }

    .empty-cell {
      text-align: center;
      padding: 1.1rem;
      color: #5b7280;
    }

    .state-box {
      padding: 1.5rem;
      font-weight: 600;
      color: #142f42;
    }

    .modal-dialog {
      width: min(640px, 95vw);
      background: #ffffff;
      overflow: hidden;
    }

    .dialog-head {
      padding: 0.75rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      align-items: center;
      justify-content: space-between;
    }

    .dialog-head h2 {
      margin: 0;
      font-size: 0.92rem;
      font-weight: 700;
      color: #ffffff;
    }

    .modal-error {
      margin: 0.75rem 1rem 0;
      padding: 0.5rem 0.75rem;
      border-radius: 6px;
      background: #fdecec;
      color: #8f1d1d;
      font-size: 0.82rem;
      font-weight: 600;
    }

    .dialog-form {
      padding: 0.9rem 1rem 1.1rem;
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.75rem;
    }

    .three-col {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: 0.65rem;
    }

    .field-group {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .field-group label {
      font-size: 0.75rem;
      font-weight: 600;
      color: #142f42;
    }

    .readonly-total {
      padding: 0.45rem 0.65rem;
      background: #eaf7f5;
      border: 1px solid #9bd8ce;
      border-radius: 4px;
      font-weight: 700;
      color: #006d68;
    }

    .map-summary {
      display: flex;
      justify-content: space-between;
      padding: 0.55rem 0.75rem;
      background: #f6faf9;
      border: 1px solid #d4e2e0;
      border-radius: 6px;
      font-size: 0.8rem;
    }

    .map-list {
      max-height: 220px;
      overflow-y: auto;
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
      border: 1px solid #d4e2e0;
      border-radius: 6px;
      padding: 0.5rem;
    }

    .map-item {
      display: grid;
      grid-template-columns: auto 1fr auto;
      align-items: center;
      gap: 0.55rem;
      font-size: 0.8rem;
      padding: 0.3rem 0.4rem;
      border-radius: 4px;
      background: #fafdfd;
    }

    .checkbox-line {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      font-size: 0.8rem;
    }

    .dialog-actions {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
      padding-top: 0.3rem;
    }
  `,
})
export class Tds26qWorkbenchComponent implements OnInit {
  private readonly statutoryService = inject(StatutoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly initialView = input<string | null>(null);

  readonly quarters: readonly TdsQuarter[] = ['Q1', 'Q2', 'Q3', 'Q4'];

  readonly activeTab = signal<TdsWorkbenchTab>('FORM_26Q');
  readonly loading = signal<boolean>(false);
  readonly quarter = signal<TdsQuarter>('Q1');
  readonly fiscalYears = signal<readonly FiscalYearSummary[]>([]);
  readonly fiscalYearId = signal<string>('FY2025-26');
  readonly fvuFileFormat = signal<TdsFvuFileFormat>('FVU');
  readonly report = signal<TdsForm26qReportDto | null>(null);
  readonly liveDeductions = signal<readonly TdsDeductionRowDto[]>([]);
  readonly liveChallans = signal<readonly TdsChallanDto[]>([]);
  readonly deductionStatusFilter = signal<'ALL' | 'MAPPED' | 'UNMAPPED'>('UNMAPPED');
  readonly fvuValidation = signal<TdsFvuValidationResponseDto | null>(null);
  readonly bannerMessage = signal<string | null>(null);
  readonly bannerIsError = signal<boolean>(false);
  readonly reportOutputOpen = signal<boolean>(false);

  readonly naturesOpen = signal<boolean>(false);
  readonly natures = signal<readonly TdsNatureDto[]>([]);

  readonly challanModalOpen = signal<boolean>(false);
  readonly challanSection = signal<string>('194J');
  readonly challanMinorHead = signal<string>('200');
  readonly challanBsrCode = signal<string>('0510308');
  readonly challanSerialNo = signal<string>('00412');
  readonly challanDate = signal<string>('2025-05-07');
  readonly challanTdsAmount = signal<string>('');
  readonly challanSurcharge = signal<string>('0.00');
  readonly challanCess = signal<string>('0.00');
  readonly challanInterest = signal<string>('0.00');
  readonly challanFee234e = signal<string>('0.00');
  readonly challanError = signal<string | null>(null);

  // Challan Mapping Modal
  readonly mappingChallan = signal<TdsChallanDto | null>(null);
  readonly selectedMapDeductionIds = signal<ReadonlySet<string>>(new Set());
  readonly mapReplaceExisting = signal<boolean>(false);
  readonly mapError = signal<string | null>(null);

  private mapModalHandle: ActiveModalContextHandle | null = null;
  private fiscalYearsLoaded = false;

  readonly activeFormType = computed<TdsFormType>(() =>
    this.activeTab() === 'FORM_27EQ' ? '27EQ' : '26Q',
  );

  readonly displayedChallans = computed<readonly TdsChallanDto[]>(() => {
    const live = this.liveChallans();
    if (live.length > 0) return live;
    return this.report()?.challans ?? [];
  });

  readonly mappableDeductions = computed<readonly TdsDeductionRowDto[]>(() => {
    const live = this.liveDeductions();
    if (live.length > 0) return live;
    return this.report()?.deductions ?? [];
  });

  readonly selectedMapDeductionsTotal = computed<string>(() => {
    const sel = this.selectedMapDeductionIds();
    const amounts = this.mappableDeductions()
      .filter((d) => d.id && sel.has(d.id))
      .map((d) => d.tdsAmount);
    return ExactDecimal.sum(amounts, 2).toWireString(2);
  });

  readonly challanComputedTotal = computed<string>(() =>
    ExactDecimal.sum(
      [
        this.challanTdsAmount() || '0.00',
        this.challanSurcharge() || '0.00',
        this.challanCess() || '0.00',
        this.challanInterest() || '0.00',
        this.challanFee234e() || '0.00',
      ],
      2,
    ).toWireString(2),
  );

  readonly challanSectionOptions = computed<
    readonly { readonly sectionCode: string; readonly label: string }[]
  >(() => {
    const cid = this.companyContext.activeCompany()?.id;
    const live =
      this.natures().length > 0
        ? this.natures()
        : this.statutoryService.cachedTdsNaturesFor(cid);
    if (live.length > 0) {
      return live
        .filter((n) => n.active !== false)
        .map((n) => ({
          sectionCode: n.sectionCode,
          label: n.name || n.description || n.sectionCode,
        }));
    }
    return [
      { sectionCode: '194J', label: 'Professional / Technical Fees' },
      { sectionCode: '194C', label: 'Contractor Payments' },
      { sectionCode: '194H', label: 'Commission / Brokerage' },
      { sectionCode: '194I', label: 'Rent' },
      { sectionCode: '194Q', label: 'Purchase of Goods' },
      { sectionCode: '206C', label: 'TCS — Sale of Goods / Scrap' },
    ];
  });

  constructor() {
    effect(() => {
      const iv = this.initialView();
      if (iv) {
        this.applyViewParam(iv);
      }
    });

    const unbindAccept = this.shortcutRegistry.bindHandler(
      'screen.accept',
      'MODAL',
      () => {
        if (this.challanModalOpen()) {
          void this.submitChallan();
          return true;
        }
        if (this.mappingChallan()) {
          void this.submitChallanMapping();
          return true;
        }
        return false;
      },
      () => this.challanModalOpen() || this.mappingChallan() !== null,
    );
    const unbindExport = this.shortcutRegistry.bindHandler('menu.export', 'SCREEN', () => {
      void this.exportFvu();
      return true;
    });
    const unbindValidate = this.shortcutRegistry.bindHandler('tds.validateFvu', 'SCREEN', () => {
      void this.validateFvu();
      return true;
    });
    const unbindPrint = this.shortcutRegistry.bindHandler('print.current', 'SCREEN', () => {
      this.reportOutputOpen.set(true);
      return true;
    });
    this.destroyRef.onDestroy(() => {
      unbindAccept();
      unbindExport();
      unbindValidate();
      unbindPrint();
      this.releaseMapModalContext();
    });
  }

  ngOnInit(): void {
    const periods = this.companyContext.periods();
    if (periods.length > 0 && periods[0].fiscalYearId) {
      this.fiscalYearId.set(periods[0].fiscalYearId);
    }
    this.applyQueryParams(this.route.snapshot.queryParamMap);
    const qpSub = this.route.queryParamMap?.subscribe((qp) => this.applyQueryParams(qp));
    this.destroyRef.onDestroy(() => qpSub?.unsubscribe());
    void this.ensureFiscalYearsLoaded();
    void this.reloadReport();
  }

  private applyQueryParams(qp: ParamMap | null | undefined): void {
    if (!qp) return;
    const view = qp.get('view') ?? qp.get('tab');
    if (view) {
      this.applyViewParam(view);
    }
  }

  private applyViewParam(rawView: string): void {
    const v = rawView.trim().toLowerCase();
    if (v === 'challan') {
      this.switchTab('CHALLAN');
    } else if (v === 'outstandings' || v === 'deductions') {
      this.switchTab('OUTSTANDINGS');
    } else if (v === 'tcs' || v === '27eq' || v === 'form-27eq') {
      this.switchTab('FORM_27EQ');
    } else if (v === '26q' || v === 'form-26q') {
      this.switchTab('FORM_26Q');
    }
  }

  switchTab(tab: TdsWorkbenchTab): void {
    this.activeTab.set(tab);
    this.fvuValidation.set(null);
    if (tab === 'OUTSTANDINGS') {
      void this.loadLiveDeductions();
    } else if (tab === 'CHALLAN') {
      void this.loadLiveChallans();
      void this.reloadReport();
    } else {
      void this.reloadReport();
    }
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

  onFiscalYearChange(fyId: string): void {
    this.fiscalYearId.set(fyId);
    void this.reloadReport();
    if (this.activeTab() === 'OUTSTANDINGS') {
      void this.loadLiveDeductions();
    } else if (this.activeTab() === 'CHALLAN') {
      void this.loadLiveChallans();
    }
  }

  selectQuarter(q: TdsQuarter): void {
    this.quarter.set(q);
    void this.reloadReport();
    if (this.activeTab() === 'OUTSTANDINGS') {
      void this.loadLiveDeductions();
    } else if (this.activeTab() === 'CHALLAN') {
      void this.loadLiveChallans();
    }
  }

  async reloadReport(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.loading.set(true);
    try {
      const res =
        this.activeTab() === 'FORM_27EQ'
          ? await this.statutoryService.getTdsForm27eq(
              companyId,
              this.quarter(),
              this.fiscalYearId(),
            )
          : await this.statutoryService.getTdsForm26q(
              companyId,
              this.quarter(),
              this.fiscalYearId(),
            );
      this.report.set(res);
    } catch {
      this.report.set(null);
    } finally {
      this.loading.set(false);
    }
  }

  async loadLiveDeductions(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const rows = await this.statutoryService.listTdsDeductions(companyId, {
        fiscalYearId: this.fiscalYearId(),
        quarter: this.quarter(),
        status: this.deductionStatusFilter(),
        isTcs: this.activeTab() === 'FORM_27EQ' ? true : undefined,
      });
      this.liveDeductions.set(rows);
    } catch {
      this.liveDeductions.set([]);
    } finally {
      this.loading.set(false);
    }
  }

  async loadLiveChallans(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      const list = await this.statutoryService.listTdsChallans(companyId, {
        fiscalYearId: this.fiscalYearId(),
        quarter: this.quarter(),
      });
      this.liveChallans.set(list);
    } catch {
      this.liveChallans.set([]);
    }
  }

  async toggleNaturesPanel(): Promise<void> {
    const next = !this.naturesOpen();
    this.naturesOpen.set(next);
    const companyId = this.companyContext.activeCompany()?.id;
    if (next && companyId && this.natures().length === 0) {
      try {
        const list = await this.statutoryService.listTdsNatures(companyId);
        this.natures.set(list);
      } catch {
        this.natures.set([]);
      }
    }
  }

  openChallanModal(): void {
    const unpaid = this.report()?.unpaidTdsAmount;
    this.challanTdsAmount.set(unpaid && unpaid !== '0.00' ? unpaid : '4500.00');
    this.challanSurcharge.set('0.00');
    this.challanCess.set('0.00');
    this.challanInterest.set('0.00');
    this.challanFee234e.set('0.00');
    this.challanMinorHead.set('200');
    this.challanError.set(null);
    this.challanModalOpen.set(true);
  }

  async submitChallan(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    const bsr = this.challanBsrCode().trim();
    const serial = this.challanSerialNo().trim();
    if (!/^\d{7}$/.test(bsr)) {
      this.challanError.set('BSR Code must be exactly 7 digits (Protean FVU 1.2 rule).');
      return;
    }
    if (!/^\d{5}$/.test(serial)) {
      this.challanError.set('Challan Serial Number must be exactly 5 digits.');
      return;
    }
    const amt = ExactDecimal.tryParse(this.challanTdsAmount(), 2, 'UNNECESSARY');
    if (!amt || !amt.isPositive()) {
      this.challanError.set('Enter a positive exact TDS deposit amount.');
      return;
    }

    this.challanError.set(null);
    try {
      const created = await this.statutoryService.createTdsChallan(companyId, {
        quarter: this.quarter(),
        fiscalYearId: this.fiscalYearId(),
        sectionCode: this.challanSection(),
        bsrCode: bsr,
        challanSerialNo: serial,
        depositDate: this.challanDate(),
        tdsAmount: amt.toWireString(2),
        surchargeAmount: this.challanSurcharge().trim() || '0.00',
        cessAmount: this.challanCess().trim() || '0.00',
        interestAmount: this.challanInterest().trim() || '0.00',
        feeSec234eAmount: this.challanFee234e().trim() || '0.00',
        minorHeadCode: this.challanMinorHead(),
      });

      this.report.update((curr) => {
        if (!curr) {
          return curr;
        }
        const prevDep =
          ExactDecimal.tryParse(curr.totalTdsDeposited, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
        const prevUnpaid =
          ExactDecimal.tryParse(curr.unpaidTdsAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
        const added =
          ExactDecimal.tryParse(created.totalAmount || created.tdsAmount, 2, 'HALF_UP') ?? amt;
        const nextDep = prevDep.add(added, 2);
        const rawUnpaid = prevUnpaid.sub(added, 2);
        return {
          ...curr,
          challans: [...curr.challans, created],
          totalTdsDeposited: nextDep.toWireString(2),
          unpaidTdsAmount: (rawUnpaid.isNegative() ? ExactDecimal.zero(2) : rawUnpaid).toWireString(
            2,
          ),
        };
      });
      this.challanModalOpen.set(false);
      this.bannerIsError.set(false);
      this.bannerMessage.set(
        `Recorded ITNS 281 Challan #${created.challanSerialNo} (BSR ${created.bsrCode}).`,
      );
    } catch (err: unknown) {
      this.challanError.set(extractApiErrorMessage(err, 'Failed to save ITNS 281 challan.'));
    }
  }

  openChallanMapModal(challan: TdsChallanDto): void {
    this.mappingChallan.set(challan);
    const alreadyMapped = new Set<string>(
      this.mappableDeductions()
        .filter((d) => d.id && d.challanId === challan.id)
        .map((d) => d.id!),
    );
    this.selectedMapDeductionIds.set(alreadyMapped);
    this.mapReplaceExisting.set(false);
    this.mapError.set(null);

    this.releaseMapModalContext();
    this.mapModalHandle = this.shortcutRegistry.openModalContext([
      {
        contextId: 'tds.challanMap',
        locale: 'en-GB',
        commandId: 'tds.mapChallan',
        label: 'Save Mapping',
        letterPair: asciiPair('S/s'),
        permissionRef: 'statutory.tds.write',
        effect: 'Map selected deductions to ITNS 281 challan.',
        normalActivation: () => this.submitChallanMapping(),
        iconSemanticId: 'mc.icon.save-document',
        stateTokenRole: 'action.primary',
        isMutation: true,
      },
      {
        contextId: 'tds.challanMap',
        locale: 'en-GB',
        commandId: 'editor.close',
        label: 'Close',
        letterPair: asciiPair('C/c'),
        permissionRef: 'authenticated',
        effect: 'Close challan mapping modal.',
        normalActivation: () => this.closeChallanMapModal(),
        iconSemanticId: 'mc.icon.close',
        stateTokenRole: 'action.secondary',
      },
    ]);
  }

  closeChallanMapModal(): void {
    this.releaseMapModalContext();
    this.mappingChallan.set(null);
    this.mapError.set(null);
  }

  private releaseMapModalContext(): void {
    this.mapModalHandle?.close();
    this.mapModalHandle = null;
  }

  toggleMapDeduction(id: string): void {
    const next = new Set(this.selectedMapDeductionIds());
    if (next.has(id)) {
      next.delete(id);
    } else {
      next.add(id);
    }
    this.selectedMapDeductionIds.set(next);
  }

  async submitChallanMapping(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const challan = this.mappingChallan();
    if (!companyId || !challan) return;
    const ids = Array.from(this.selectedMapDeductionIds());
    if (ids.length === 0) {
      this.mapError.set('Select at least one deduction to map to this challan.');
      return;
    }
    this.mapError.set(null);
    try {
      const updated = await this.statutoryService.mapChallanDeductions(companyId, challan.id, {
        deductionIds: ids,
        replaceExisting: this.mapReplaceExisting(),
      });
      this.liveChallans.update((list) => list.map((c) => (c.id === updated.id ? updated : c)));
      this.report.update((curr) =>
        curr
          ? {
              ...curr,
              challans: curr.challans.map((c) => (c.id === updated.id ? updated : c)),
            }
          : curr,
      );
      this.bannerIsError.set(false);
      this.bannerMessage.set(
        `Mapped ${ids.length} deduction(s) to Challan #${updated.challanSerialNo} (Unallocated: ${updated.unallocatedBalance ?? '0.00'}).`,
      );
      this.closeChallanMapModal();
    } catch (err: unknown) {
      this.mapError.set(extractApiErrorMessage(err, 'Challan mapping failed.'));
    }
  }

  async validateFvu(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    try {
      const res = await this.statutoryService.validateTdsFvu(companyId, {
        quarter: this.quarter(),
        fiscalYearId: this.fiscalYearId(),
        formType: this.activeFormType(),
      });
      this.fvuValidation.set(res);
      this.bannerIsError.set(!res.valid);
      this.bannerMessage.set(
        res.valid
          ? `Protean FVU ${res.fvuVersion} validation PASSED for Form ${res.formType} (${res.quarter}). Ready for export.`
          : `Protean FVU ${res.fvuVersion} validation found ${res.errorCount} blocking error(s).`,
      );
    } catch (err: unknown) {
      this.bannerIsError.set(true);
      this.bannerMessage.set(extractApiErrorMessage(err, 'FVU validation request failed.'));
    }
  }

  async exportFvu(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    try {
      await this.statutoryService.exportTdsFvu(
        companyId,
        this.quarter(),
        this.fiscalYearId(),
        true,
        {
          formType: this.activeFormType(),
          fileFormat: this.fvuFileFormat(),
        },
      );
      this.bannerIsError.set(false);
      this.bannerMessage.set(
        `Exported Protean FVU 1.2 Form ${this.activeFormType()} (${this.fvuFileFormat()}) file for ${this.quarter()} (${this.fiscalYearId()}).`,
      );
    } catch (err: unknown) {
      this.bannerIsError.set(true);
      this.bannerMessage.set(
        extractApiErrorMessage(err, 'Protean FVU 1.2 export blocked by validation errors.'),
      );
    }
  }

  drillToVoucherIfPresent(voucherId?: string | null): void {
    if (voucherId) {
      this.drillToVoucher(voucherId);
    }
  }

  drillToVoucher(voucherId: string): void {
    void this.router.navigate(['/app/vouchers', voucherId]);
  }

  jumpToCompanyTan(): void {
    void this.router.navigate(['/app/companies'], { queryParams: { mode: 'alter' } });
  }

  private buildPdfPayload(): Record<string, unknown> {
    const fyId = this.fiscalYearId().trim();
    return {
      quarter: this.quarter(),
      ...(isValidUuid(fyId) ? { fiscalYearId: fyId } : {}),
    };
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.activeFormType() === '27EQ' ? 'tcs-27eq' : 'tds-26q';
    await this.reportsService.printReportPdf(
      companyId,
      slug,
      this.buildPdfPayload(),
      `${slug}_${this.quarter()}.pdf`,
    );
    this.bannerIsError.set(false);
    this.bannerMessage.set(`Opened Form ${this.activeFormType()} deterministic PDF for printing.`);
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.activeFormType() === '27EQ' ? 'tcs-27eq' : 'tds-26q';
    await this.reportsService.exportReportPdf(
      companyId,
      slug,
      this.buildPdfPayload(),
      `${slug}_${this.quarter()}.pdf`,
    );
    this.bannerIsError.set(false);
    this.bannerMessage.set(`Downloaded Form ${this.activeFormType()} deterministic PDF.`);
  }
}
