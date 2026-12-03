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
import {
  McProblemError,
  extractApiErrorMessage,
} from '../../core/http/problem-details.interceptor';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { ReportsService } from '../reports/reports.service';
import {
  EinvoiceGenerateResponse,
  EinvoiceOfflineImportItem,
  EinvoiceRegisterRowDto,
  EwayBillGenerateResponse,
  EwayBillOfflineImportItem,
  EwayBillRegisterRowDto,
  GstRegistrationMaster,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

export type EinvoiceWorkbenchTab = 'EINVOICE' | 'EWAY_BILL';

@Component({
  selector: 'mc-einvoice-workbench',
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
    <div class="einv-page" (keydown)="onWorkbenchKeydown($event)">
      <header class="mc-card einv-header">
        <div>
          <span class="return-pill">NIC IRP v1.1 &amp; e-Way Bill &bull; 30-Day Window &amp; Air-Gapped Safe SPI</span>
          <h1>e-Invoice (IRN) &amp; e-Way Bill Exchange Workbench</h1>
          <p class="subtitle">
            Alt+O = Import Offline NIC JSON &bull; Alt+E = Export Offline JSON &bull;
            Alt+X = 24h Cancel &bull; Alt+B = EWB Part-B Update &bull; Alt+Shift+V = Extend EWB &bull; Ctrl+P = Register PDF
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
            <span>GSTIN</span>
            <select
              class="mc-input"
              data-testid="einvoice-gstin-select"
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
          <button type="button" class="mc-btn" (click)="reloadActiveRegister()">Refresh</button>
          <button
            type="button"
            class="mc-btn"
            data-testid="einvoice-open-import-btn"
            (click)="openOfflineImportModal()"
          >
            Import Offline JSON (Alt+O)
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="einvoice-print-pdf-btn"
            (click)="reportOutputOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="einvoice-offline-export-btn"
            (click)="exportOfflineEinvoice()"
          >
            Export Offline e-Invoice JSON
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="ewaybill-offline-export-btn"
            (click)="exportOfflineEwayBill()"
          >
            Export Offline e-Way Bill JSON
          </button>
          <a routerLink="/app/statutory/gstr1" class="mc-btn">GSTR-1</a>
        </div>
      </header>

      <!-- Register Tabs -->
      <div class="tab-strip" role="tablist" aria-label="e-Invoice and e-Way Bill Tabs">
        <button
          type="button"
          role="tab"
          class="tab-btn"
          [class.tab-active]="activeTab() === 'EINVOICE'"
          data-testid="einvoice-tab-btn"
          (click)="switchTab('EINVOICE')"
        >
          e-Invoice / IRN Register ({{ einvoiceRows().length }})
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          [class.tab-active]="activeTab() === 'EWAY_BILL'"
          data-testid="ewaybill-tab-btn"
          (click)="switchTab('EWAY_BILL')"
        >
          e-Way Bill Register ({{ ewayBillRows().length }})
        </button>
      </div>

      @if (statusMessage(); as msg) {
        <div
          class="status-banner"
          [class.status-err]="statusIsError()"
          data-testid="einvoice-status-banner"
          role="status"
        >
          {{ msg }}
        </div>
      }

      @if (activeTab() === 'EINVOICE') {
        <!-- e-Invoice Register Table -->
        <section class="mc-card panel-card" data-testid="einvoice-register-panel">
          <header class="card-subhead">
            <h2>e-Invoice Register &amp; 30-Day Reporting Window Compliance</h2>
            <div class="sub-controls">
              <select
                class="mc-input"
                aria-label="Filter IRN Status"
                [ngModel]="statusFilter()"
                (ngModelChange)="statusFilter.set($event); reloadEinvoiceRegister()"
              >
                <option value="ALL">All IRN Statuses</option>
                <option value="PENDING_GENERATION">Pending Generation</option>
                <option value="GENERATED">Generated</option>
                <option value="CANCELLED">Cancelled</option>
                <option value="EXPIRED_30_DAY">Expired (&gt;30 Days)</option>
              </select>
            </div>
          </header>

          @if (loading()) {
            <div class="state-box">Loading eligible outward B2B/SEZ/Export invoices...</div>
          } @else {
            <table class="mc-table" data-testid="einvoice-register-table">
              <thead>
                <tr>
                  <th>Voucher &amp; Date</th>
                  <th>Party &amp; GSTIN</th>
                  <th class="num-col">Invoice Value</th>
                  <th>30-Day Window</th>
                  <th>IRN Status &amp; Channel</th>
                  <th>IRN / Ack No</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                @for (row of einvoiceRows(); track row.voucherId; let idx = $index) {
                  <tr
                    tabindex="0"
                    class="reg-row"
                    [class.row-focused]="focusedIndex() === idx"
                    [attr.data-testid]="'einvoice-row-' + row.voucherId"
                    (click)="selectEinvoiceRow(idx, row)"
                    (dblclick)="drillToVoucher(row.voucherId)"
                    (keydown.enter)="drillToVoucher(row.voucherId)"
                  >
                    <td>
                      <div class="mc-code"><strong>{{ row.voucherNumber }}</strong> ({{ row.docType }})</div>
                      <div class="muted-sub">{{ row.voucherDate }}</div>
                    </td>
                    <td>
                      <div>{{ row.partyName }}</div>
                      <div><mc-code-badge [code]="row.partyGstin" /></div>
                    </td>
                    <td class="mc-amount num-col">{{ row.invoiceValue | mcIndianCurrency }}</td>
                    <td>
                      @if (row.within30DayWindow) {
                        <span
                          class="window-badge window-ok"
                          [attr.data-testid]="'einvoice-window-badge-' + row.voucherId"
                        >
                          {{ row.daysRemainingIn30DayWindow }}d left (age {{ row.ageDays }}d)
                        </span>
                      } @else {
                        <span
                          class="window-badge window-expired"
                          [attr.data-testid]="'einvoice-window-badge-' + row.voucherId"
                        >
                          EXPIRED ({{ row.ageDays }}d &gt; 30d)
                        </span>
                      }
                    </td>
                    <td>
                      <span
                        class="status-pill"
                        [class.st-ok]="row.irnStatus === 'GENERATED'"
                        [class.st-warn]="row.irnStatus === 'PENDING_GENERATION'"
                        [class.st-err]="row.irnStatus === 'CANCELLED' || row.irnStatus === 'EXPIRED_30_DAY'"
                      >
                        {{ row.irnStatus }}
                      </span>
                      @if (row.sourceChannel) {
                        <div class="muted-sub">{{ row.sourceChannel }}</div>
                      }
                    </td>
                    <td>
                      @if (row.irn) {
                        <div class="mc-code irn-compact">{{ row.irn }}</div>
                        @if (row.ackNo) {
                          <div class="muted-sub">Ack: {{ row.ackNo }}</div>
                        }
                      } @else {
                        <span class="muted-sub">Not generated</span>
                      }
                    </td>
                    <td>
                      <div class="row-actions">
                        @if (row.irnStatus !== 'GENERATED') {
                          <button
                            type="button"
                            class="mc-btn mc-btn-primary"
                            [attr.data-testid]="'einvoice-row-generate-' + row.voucherId"
                            (click)="selectAndGenerateIrn(row); $event.stopPropagation()"
                          >
                            Generate IRN
                          </button>
                        }
                        @if (row.irnStatus === 'GENERATED') {
                          <button
                            type="button"
                            class="mc-btn"
                            [attr.data-testid]="'einvoice-row-qr-' + row.voucherId"
                            (click)="openQrPreview(row); $event.stopPropagation()"
                          >
                            QR Preview
                          </button>
                          <button
                            type="button"
                            class="mc-btn"
                            [attr.data-testid]="'einvoice-row-cancel-' + row.voucherId"
                            (click)="openEinvoiceCancelModal(row.voucherId); $event.stopPropagation()"
                          >
                            Cancel (24h)
                          </button>
                        }
                      </div>
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="7" class="empty-cell">
                      No e-Invoice eligible outward vouchers in the selected period.
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </section>

        <!-- Quick Action & Latest IRN Result Card -->
        <section class="mc-card panel-card">
          <header class="card-subhead">
            <h2>Selected Invoice IRN Generation &amp; 24-Hour Cancellation</h2>
          </header>

          <div class="form-stack">
            <div class="two-col-inner">
              <div class="field-group">
                <label for="einv-voucher-id">Selected Outward Voucher ID</label>
                <input
                  id="einv-voucher-id"
                  type="text"
                  class="mc-input mc-code"
                  data-testid="einvoice-voucher-id-input"
                  [ngModel]="voucherId()"
                  (ngModelChange)="voucherId.set($event)"
                  placeholder="Select row from register above or enter Voucher UUID"
                />
              </div>
              <div class="btn-row align-end">
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="generate-irn-btn"
                  (click)="generateIrn()"
                >
                  Generate IRN (NIC/GSP)
                </button>
                <button
                  type="button"
                  class="mc-btn"
                  data-testid="open-cancel-irn-btn"
                  (click)="openEinvoiceCancelModal(voucherId())"
                >
                  Cancel IRN (Alt+X)
                </button>
              </div>
            </div>

            @if (latestIrnResult(); as irnRes) {
              <div class="result-card" data-testid="einvoice-irn-result">
                <div class="res-row">
                  <span>Status:</span>
                  <strong>{{ irnRes.status }}</strong>
                </div>
                <div class="res-row">
                  <span>Ack No &amp; Date:</span>
                  <span>
                    <mc-code-badge [code]="irnRes.ackNo" /> &bull; {{ irnRes.ackDate }}
                  </span>
                </div>
                <div class="res-col">
                  <span>64-Character SHA-256 IRN:</span>
                  <div class="mc-code irn-hash" data-testid="einvoice-irn-code">
                    {{ irnRes.irn }}
                  </div>
                </div>
                @if (irnRes.signedQrCode) {
                  <div class="res-col" data-testid="einvoice-qr-preview">
                    <span>Local Signed QR Payload (Offline Verifiable):</span>
                    <div class="mc-code qr-box">{{ irnRes.signedQrCode }}</div>
                  </div>
                }
              </div>
            }
          </div>
        </section>
      } @else {
        <!-- Tab 2: e-Way Bill Register & Full Part-A / Part-B Lifecycle -->
        <section class="mc-card panel-card" data-testid="ewaybill-register-panel">
          <header class="card-subhead">
            <h2>e-Way Bill Register &amp; Consignment Lifecycle</h2>
          </header>

          @if (loading()) {
            <div class="state-box">Loading eligible consignment e-Way Bills...</div>
          } @else {
            <table class="mc-table" data-testid="ewaybill-register-table">
              <thead>
                <tr>
                  <th>Voucher &amp; Date</th>
                  <th>Party &amp; GSTIN</th>
                  <th class="num-col">Consignment Value</th>
                  <th>Mode / Vehicle / Dist</th>
                  <th>EWB No &amp; Valid Upto</th>
                  <th>Status</th>
                  <th>Lifecycle Actions</th>
                </tr>
              </thead>
              <tbody>
                @for (row of ewayBillRows(); track row.voucherId; let idx = $index) {
                  <tr
                    tabindex="0"
                    class="reg-row"
                    [class.row-focused]="focusedIndex() === idx"
                    [attr.data-testid]="'ewaybill-row-' + row.voucherId"
                    (click)="selectEwbRow(idx, row)"
                    (dblclick)="drillToVoucher(row.voucherId)"
                    (keydown.enter)="drillToVoucher(row.voucherId)"
                  >
                    <td>
                      <div class="mc-code"><strong>{{ row.voucherNumber }}</strong></div>
                      <div class="muted-sub">{{ row.voucherDate }}</div>
                    </td>
                    <td>
                      <div>{{ row.partyName }}</div>
                      <div><mc-code-badge [code]="row.partyGstin" /></div>
                    </td>
                    <td class="mc-amount num-col">{{ row.consignmentValue | mcIndianCurrency }}</td>
                    <td>
                      <div class="mc-code">{{ row.transportMode || 'ROAD' }} &bull; {{ row.vehicleNo || 'Part-A only' }}</div>
                      <div class="muted-sub">{{ row.distanceKm ?? 0 }} km {{ row.transporterName ? ('• ' + row.transporterName) : '' }}</div>
                    </td>
                    <td>
                      @if (row.ewbNo) {
                        <mc-code-badge [code]="row.ewbNo" />
                        <div class="muted-sub">Valid: {{ row.validUpto || '—' }}</div>
                      } @else {
                        <span class="muted-sub">Not generated</span>
                      }
                    </td>
                    <td>
                      <span
                        class="status-pill"
                        [class.st-ok]="row.status === 'GENERATED' || row.status === 'PART_B_UPDATED' || row.status === 'EXTENDED'"
                        [class.st-warn]="row.status === 'PENDING'"
                        [class.st-err]="row.status === 'CANCELLED'"
                      >
                        {{ row.status }}
                      </span>
                      @if ((row.extendedCount ?? 0) > 0) {
                        <div class="muted-sub">Extended x{{ row.extendedCount }}</div>
                      }
                    </td>
                    <td>
                      <div class="row-actions">
                        <button
                          type="button"
                          class="mc-btn"
                          [attr.data-testid]="'ewb-partb-btn-' + row.voucherId"
                          (click)="openPartBModal(row); $event.stopPropagation()"
                        >
                          Part-B (Alt+B)
                        </button>
                        <button
                          type="button"
                          class="mc-btn"
                          [attr.data-testid]="'ewb-extend-btn-' + row.voucherId"
                          (click)="openExtendModal(row); $event.stopPropagation()"
                        >
                          Extend
                        </button>
                        <button
                          type="button"
                          class="mc-btn"
                          [attr.data-testid]="'ewb-cancel-btn-' + row.voucherId"
                          (click)="openEwbCancelModal(row.voucherId); $event.stopPropagation()"
                        >
                          Cancel
                        </button>
                      </div>
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="7" class="empty-cell">
                      No e-Way Bill consignments found for the selected period.
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </section>

        <!-- Part A + Part B Generation Form -->
        <section class="mc-card panel-card">
          <header class="card-subhead">
            <h2>Generate e-Way Bill — Part A &amp; Part B Transport Details</h2>
          </header>

          <div class="form-stack">
            <div class="three-col-inner">
              <div class="field-group">
                <label for="ewb-voucher-id">Selected Voucher ID</label>
                <input
                  id="ewb-voucher-id"
                  type="text"
                  class="mc-input mc-code"
                  [ngModel]="voucherId()"
                  (ngModelChange)="voucherId.set($event)"
                />
              </div>
              <div class="field-group">
                <label for="ewb-mode">Transport Mode</label>
                <select
                  id="ewb-mode"
                  class="mc-input"
                  [ngModel]="transportMode()"
                  (ngModelChange)="transportMode.set($event)"
                >
                  <option value="ROAD">Road</option>
                  <option value="RAIL">Rail</option>
                  <option value="AIR">Air</option>
                  <option value="SHIP">Ship</option>
                </select>
              </div>
              <div class="field-group">
                <label for="ewb-veh-type">Vehicle Type</label>
                <select
                  id="ewb-veh-type"
                  class="mc-input"
                  [ngModel]="vehicleType()"
                  (ngModelChange)="vehicleType.set($event)"
                >
                  <option value="R">Regular (R)</option>
                  <option value="O">Over-Dimensional Cargo (O)</option>
                </select>
              </div>
            </div>

            <div class="three-col-inner">
              <div class="field-group">
                <label for="ewb-vehicle">Vehicle No (Part B)</label>
                <input
                  id="ewb-vehicle"
                  type="text"
                  class="mc-input mc-code"
                  [ngModel]="vehicleNo()"
                  (ngModelChange)="vehicleNo.set($event.toUpperCase())"
                  placeholder="TN01AB1234"
                />
              </div>
              <div class="field-group">
                <label for="ewb-dist">Distance (KM)</label>
                <input
                  id="ewb-dist"
                  type="number"
                  class="mc-input mc-amount"
                  [ngModel]="distanceKm()"
                  (ngModelChange)="distanceKm.set(+$event)"
                />
              </div>
              <div class="field-group">
                <label for="ewb-transporter">Transporter ID (GSTIN/TRANSIN)</label>
                <input
                  id="ewb-transporter"
                  type="text"
                  class="mc-input mc-code"
                  [ngModel]="transporterId()"
                  (ngModelChange)="transporterId.set($event.toUpperCase())"
                  placeholder="33AABCT9999K1Z5"
                />
              </div>
            </div>

            <div class="three-col-inner">
              <div class="field-group">
                <label for="ewb-transporter-name">Transporter Name</label>
                <input
                  id="ewb-transporter-name"
                  type="text"
                  class="mc-input"
                  [ngModel]="transporterName()"
                  (ngModelChange)="transporterName.set($event)"
                  placeholder="Southern Logistics Pvt Ltd"
                />
              </div>
              <div class="field-group">
                <label for="ewb-doc-no">Transport Doc / LR / RR / Airway Bill No</label>
                <input
                  id="ewb-doc-no"
                  type="text"
                  class="mc-input mc-code"
                  [ngModel]="transportDocNo()"
                  (ngModelChange)="transportDocNo.set($event)"
                />
              </div>
              <div class="field-group">
                <label for="ewb-doc-date">Transport Doc Date</label>
                <input
                  id="ewb-doc-date"
                  type="date"
                  class="mc-input"
                  [ngModel]="transportDocDate()"
                  (ngModelChange)="transportDocDate.set($event)"
                />
              </div>
            </div>

            <div class="btn-row">
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="generate-ewb-btn"
                (click)="generateEwb()"
              >
                Generate e-Way Bill
              </button>
            </div>

            @if (latestEwbResult(); as ewb) {
              <div class="result-card" data-testid="ewaybill-result">
                <div class="res-row">
                  <span>e-Way Bill No:</span>
                  <mc-code-badge [code]="ewb.ewbNo" />
                </div>
                <div class="res-row">
                  <span>Status &amp; Validity:</span>
                  <span><strong>{{ ewb.status }}</strong> &bull; {{ ewb.ewbDate }} &#x2192; {{ ewb.ewbValidUpto }}</span>
                </div>
              </div>
            }
          </div>
        </section>
      }

      <!-- 24-Hour Cancel Modal (e-Invoice or e-Way Bill — gst.einvoiceCancel) -->
      @if (cancelModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Cancel IRN or e-Way Bill"
          data-testid="einvoice-cancel-modal"
          (keydown.escape)="closeCancelModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>
                Cancel {{ cancelTargetKind() === 'EINVOICE' ? 'e-Invoice IRN' : 'e-Way Bill' }} (24-Hour Window)
              </h2>
              <button type="button" class="mc-btn" (click)="closeCancelModal()">Esc Close</button>
            </header>

            @if (modalError(); as mErr) {
              <div class="modal-error" data-testid="einvoice-modal-error" role="alert">{{ mErr }}</div>
            }

            <form class="dialog-form" (ngSubmit)="submitCancelModal()">
              <div class="field-group">
                <label for="cancel-reason-sel">NIC Cancellation Reason Code</label>
                <select
                  id="cancel-reason-sel"
                  name="cancelReason"
                  class="mc-input"
                  [ngModel]="cancelReasonCode()"
                  (ngModelChange)="cancelReasonCode.set($event)"
                >
                  <option value="1">1 — Duplicate</option>
                  <option value="2">2 — Data Entry Mistake</option>
                  <option value="3">3 — Order Cancelled</option>
                  <option value="4">4 — Others</option>
                </select>
              </div>
              <div class="field-group">
                <label for="cancel-remarks-in">Mandatory Cancellation Remarks</label>
                <input
                  id="cancel-remarks-in"
                  name="cancelRemarks"
                  type="text"
                  class="mc-input"
                  data-testid="cancel-remarks-input"
                  [ngModel]="cancelRemarks()"
                  (ngModelChange)="cancelRemarks.set($event)"
                  placeholder="Provide NIC audit remarks..."
                />
              </div>
              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="closeCancelModal()">Cancel</button>
                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="confirm-cancel-irn-btn"
                >
                  Submit Cancellation
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- e-Way Bill Part-B Vehicle Update Modal (gst.ewbPartB) -->
      @if (partBModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Update e-Way Bill Part-B"
          data-testid="ewb-partb-modal"
          (keydown.escape)="closePartBModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>Update e-Way Bill Part-B Vehicle / Transport Details</h2>
              <button type="button" class="mc-btn" (click)="closePartBModal()">Esc Close</button>
            </header>

            @if (modalError(); as mErr) {
              <div class="modal-error" role="alert">{{ mErr }}</div>
            }

            <form class="dialog-form" (ngSubmit)="submitPartBUpdate()">
              <div class="two-col-inner">
                <div class="field-group">
                  <label for="pb-mode">Transport Mode</label>
                  <select
                    id="pb-mode"
                    name="pbMode"
                    class="mc-input"
                    [ngModel]="partBMode()"
                    (ngModelChange)="partBMode.set($event)"
                  >
                    <option value="ROAD">Road</option>
                    <option value="RAIL">Rail</option>
                    <option value="AIR">Air</option>
                    <option value="SHIP">Ship</option>
                  </select>
                </div>
                <div class="field-group">
                  <label for="pb-veh">New Vehicle No</label>
                  <input
                    id="pb-veh"
                    name="pbVeh"
                    type="text"
                    class="mc-input mc-code"
                    data-testid="ewb-partb-vehicle-input"
                    [ngModel]="partBVehicleNo()"
                    (ngModelChange)="partBVehicleNo.set($event.toUpperCase())"
                    placeholder="KA01MG9988"
                  />
                </div>
              </div>

              <div class="two-col-inner">
                <div class="field-group">
                  <label for="pb-place">Place of Change</label>
                  <input
                    id="pb-place"
                    name="pbPlace"
                    type="text"
                    class="mc-input"
                    data-testid="ewb-partb-place-input"
                    [ngModel]="partBFromPlace()"
                    (ngModelChange)="partBFromPlace.set($event)"
                    placeholder="Hosur Checkpost"
                  />
                </div>
                <div class="field-group">
                  <label for="pb-state">State Code (2-digit)</label>
                  <input
                    id="pb-state"
                    name="pbState"
                    type="text"
                    maxlength="2"
                    class="mc-input mc-code"
                    [ngModel]="partBFromState()"
                    (ngModelChange)="partBFromState.set($event)"
                    placeholder="33"
                  />
                </div>
              </div>

              <div class="two-col-inner">
                <div class="field-group">
                  <label for="pb-reason">Reason Code</label>
                  <select
                    id="pb-reason"
                    name="pbReason"
                    class="mc-input"
                    [ngModel]="partBReasonCode()"
                    (ngModelChange)="partBReasonCode.set($event)"
                  >
                    <option value="1">1 — Due to Break Down</option>
                    <option value="2">2 — Due to Transshipment</option>
                    <option value="3">3 — Others</option>
                    <option value="4">4 — First Time</option>
                  </select>
                </div>
                <div class="field-group">
                  <label for="pb-rem">Remarks</label>
                  <input
                    id="pb-rem"
                    name="pbRemarks"
                    type="text"
                    class="mc-input"
                    [ngModel]="partBRemarks()"
                    (ngModelChange)="partBRemarks.set($event)"
                    placeholder="Vehicle breakdown transshipment"
                  />
                </div>
              </div>

              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="closePartBModal()">Cancel</button>
                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="ewb-partb-submit-btn"
                >
                  Save Part-B Update
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- e-Way Bill Extend Validity Modal (gst.ewbExtend) -->
      @if (extendModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Extend e-Way Bill Validity"
          data-testid="ewb-extend-modal"
          (keydown.escape)="closeExtendModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>Extend e-Way Bill Validity (8-Hour Expiry Window)</h2>
              <button type="button" class="mc-btn" (click)="closeExtendModal()">Esc Close</button>
            </header>

            @if (modalError(); as mErr) {
              <div class="modal-error" role="alert">{{ mErr }}</div>
            }

            <form class="dialog-form" (ngSubmit)="submitExtendValidity()">
              <div class="two-col-inner">
                <div class="field-group">
                  <label for="ext-dist">Remaining Distance (KM)</label>
                  <input
                    id="ext-dist"
                    name="extDist"
                    type="number"
                    class="mc-input mc-amount"
                    data-testid="ewb-extend-dist-input"
                    [ngModel]="extendRemainingKm()"
                    (ngModelChange)="extendRemainingKm.set(+$event)"
                  />
                </div>
                <div class="field-group">
                  <label for="ext-reason">Extension Reason</label>
                  <select
                    id="ext-reason"
                    name="extReason"
                    class="mc-input"
                    [ngModel]="extendReasonCode()"
                    (ngModelChange)="extendReasonCode.set($event)"
                  >
                    <option value="1">1 — Natural Calamity</option>
                    <option value="2">2 — Law &amp; Order Situation</option>
                    <option value="3">3 — Transshipment</option>
                    <option value="4">4 — Accident</option>
                    <option value="99">99 — Others</option>
                  </select>
                </div>
              </div>

              <div class="two-col-inner">
                <div class="field-group">
                  <label for="ext-place">Current Place</label>
                  <input
                    id="ext-place"
                    name="extPlace"
                    type="text"
                    class="mc-input"
                    [ngModel]="extendFromPlace()"
                    (ngModelChange)="extendFromPlace.set($event)"
                    placeholder="Krishnagiri"
                  />
                </div>
                <div class="field-group">
                  <label for="ext-rem">Remarks</label>
                  <input
                    id="ext-rem"
                    name="extRem"
                    type="text"
                    class="mc-input"
                    data-testid="ewb-extend-remarks-input"
                    [ngModel]="extendRemarks()"
                    (ngModelChange)="extendRemarks.set($event)"
                    placeholder="Highway diversion delay"
                  />
                </div>
              </div>

              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="closeExtendModal()">Cancel</button>
                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="ewb-extend-submit-btn"
                >
                  Extend Validity
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- Offline NIC JSON Import Modal (e-Invoice & e-Way Bill) -->
      @if (importModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Import Offline NIC Response JSON"
          data-testid="einvoice-import-modal"
          (keydown.escape)="importModalOpen.set(false)"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>
                Import Offline NIC {{ activeTab() === 'EINVOICE' ? 'IRP Signed e-Invoice' : 'e-Way Bill' }} JSON
              </h2>
              <button type="button" class="mc-btn" (click)="importModalOpen.set(false)">Esc Close</button>
            </header>

            @if (modalError(); as mErr) {
              <div class="modal-error" role="alert">{{ mErr }}</div>
            }

            <div class="dialog-form">
              <div class="field-group">
                <label for="nic-import-file">Upload NIC Response .json</label>
                <input
                  id="nic-import-file"
                  type="file"
                  accept=".json,application/json"
                  class="mc-input"
                  (change)="onOfflineImportFileSelected($event)"
                />
              </div>
              <div class="field-group">
                <label for="nic-import-text">Or Paste NIC Signed JSON</label>
                <textarea
                  id="nic-import-text"
                  rows="7"
                  class="mc-input mc-code"
                  data-testid="einvoice-import-textarea"
                  [ngModel]="rawOfflineImportJson()"
                  (ngModelChange)="rawOfflineImportJson.set($event)"
                  placeholder='{"records":[{"voucherNumber":"S/25-26/001","irn":"...64char...","ackNo":"112510009876543","ackDate":"2025-04-10T11:20:00Z","signedQrCode":"eyJ..."}]}'
                ></textarea>
              </div>
              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="importModalOpen.set(false)">Cancel</button>
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="einvoice-import-submit-btn"
                  (click)="submitOfflineImport()"
                >
                  Import NIC JSON
                </button>
              </div>
            </div>
          </div>
        </div>
      }

      <mc-report-output-modal
        [open]="reportOutputOpen()"
        [reportTitle]="activeTab() === 'EINVOICE' ? 'e-Invoice & IRN Register' : 'e-Way Bill Consignment Register'"
        [boundsLabel]="fromDate() + ' to ' + toDate()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="reportOutputOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .einv-page {
      display: flex;
      flex-direction: column;
      gap: 0.85rem;
    }

    .einv-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .einv-header h1 {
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

    .tab-strip {
      display: flex;
      gap: 0.5rem;
    }

    .tab-btn {
      padding: 0.45rem 0.9rem;
      border-radius: 6px;
      border: 1px solid #c5d8d5;
      background: #ffffff;
      color: #142f42;
      font-weight: 700;
      font-size: 0.82rem;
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

    .panel-card {
      overflow: hidden;
    }

    .card-subhead {
      padding: 0.65rem 1rem;
      background: #f6faf9;
      border-bottom: 1px solid #d4e2e0;
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
    }

    .card-subhead h2 {
      margin: 0;
      font-size: 0.88rem;
      font-weight: 700;
      color: #142f42;
    }

    .reg-row {
      cursor: pointer;
    }

    .row-focused {
      background: #f0faf8;
      box-shadow: inset 3px 0 0 #008d87;
    }

    .muted-sub {
      font-size: 0.72rem;
      color: #5b7280;
    }

    .window-badge,
    .status-pill {
      display: inline-block;
      padding: 0.1rem 0.45rem;
      border-radius: 999px;
      font-size: 0.69rem;
      font-weight: 700;
    }

    .window-ok,
    .st-ok {
      background: #dff6ef;
      color: #006d68;
    }

    .st-warn {
      background: #fff3d6;
      color: #8a5300;
    }

    .window-expired,
    .st-err {
      background: #fde2e2;
      color: #9e1c1c;
    }

    .irn-compact {
      max-width: 210px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      font-size: 0.72rem;
    }

    .row-actions {
      display: flex;
      gap: 0.35rem;
      flex-wrap: wrap;
    }

    .form-stack {
      padding: 0.9rem 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .two-col-inner {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.65rem;
    }

    .three-col-inner {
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

    .btn-row {
      display: flex;
      gap: 0.5rem;
      flex-wrap: wrap;
    }

    .align-end {
      align-items: end;
    }

    .result-card {
      padding: 0.75rem;
      background: #f6faf9;
      border: 1px solid #b9cfcc;
      border-radius: 6px;
      display: flex;
      flex-direction: column;
      gap: 0.4rem;
      font-size: 0.8rem;
    }

    .res-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
    }

    .res-col {
      display: flex;
      flex-direction: column;
      gap: 0.2rem;
    }

    .irn-hash,
    .qr-box {
      padding: 0.4rem 0.55rem;
      background: #ffffff;
      border: 1px solid #d4e2e0;
      border-radius: 4px;
      word-break: break-all;
      font-size: 0.75rem;
      color: #142f42;
    }

    .num-col {
      text-align: right;
    }

    .empty-cell,
    .state-box {
      text-align: center;
      padding: 1.25rem;
      color: #5b7280;
    }

    .modal-dialog {
      width: min(640px, 94vw);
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
      font-size: 0.92rem;
      font-weight: 700;
      color: #ffffff;
    }

    .modal-error {
      margin: 0.75rem 1rem 0;
      padding: 0.55rem 0.75rem;
      border-radius: 6px;
      background: #fdecec;
      border: 1px solid #d64545;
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

    .dialog-actions {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
    }
  `,
})
export class EinvoiceWorkbenchComponent implements OnInit {
  private readonly statutoryService = inject(StatutoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly initialView = input<string | null>(null);
  readonly initialAction = input<string | null>(null);

  readonly activeTab = signal<EinvoiceWorkbenchTab>('EINVOICE');
  readonly loading = signal<boolean>(false);
  readonly fromDate = signal<string>('2025-04-01');
  readonly toDate = signal<string>('2026-03-31');
  readonly statusFilter = signal<string>('ALL');
  readonly registrations = signal<readonly GstRegistrationMaster[]>([]);
  readonly selectedRegistrationId = signal<string>('');
  readonly focusedIndex = signal<number>(0);

  readonly einvoiceRows = signal<readonly EinvoiceRegisterRowDto[]>([]);
  readonly ewayBillRows = signal<readonly EwayBillRegisterRowDto[]>([]);

  readonly voucherId = signal<string>('');
  readonly transportMode = signal<'ROAD' | 'RAIL' | 'AIR' | 'SHIP'>('ROAD');
  readonly vehicleType = signal<string>('R');
  readonly distanceKm = signal<number>(45);
  readonly vehicleNo = signal<string>('');
  readonly transporterId = signal<string>('');
  readonly transporterName = signal<string>('');
  readonly transportDocNo = signal<string>('');
  readonly transportDocDate = signal<string>('');

  readonly latestIrnResult = signal<EinvoiceGenerateResponse | null>(null);
  readonly latestEwbResult = signal<EwayBillGenerateResponse | null>(null);
  readonly statusMessage = signal<string | null>(null);
  readonly statusIsError = signal<boolean>(false);
  readonly reportOutputOpen = signal<boolean>(false);

  // Modals
  readonly cancelModalOpen = signal<boolean>(false);
  readonly cancelTargetKind = signal<'EINVOICE' | 'EWAY_BILL'>('EINVOICE');
  readonly cancelReasonCode = signal<string>('2');
  readonly cancelRemarks = signal<string>('');

  readonly partBModalOpen = signal<boolean>(false);
  readonly partBMode = signal<'ROAD' | 'RAIL' | 'AIR' | 'SHIP'>('ROAD');
  readonly partBVehicleNo = signal<string>('');
  readonly partBFromPlace = signal<string>('');
  readonly partBFromState = signal<string>('');
  readonly partBReasonCode = signal<string>('1');
  readonly partBRemarks = signal<string>('');

  readonly extendModalOpen = signal<boolean>(false);
  readonly extendRemainingKm = signal<number>(120);
  readonly extendFromPlace = signal<string>('');
  readonly extendReasonCode = signal<string>('1');
  readonly extendRemarks = signal<string>('');

  readonly importModalOpen = signal<boolean>(false);
  readonly importFilename = signal<string>('nic_offline_response.json');
  readonly rawOfflineImportJson = signal<string>('');
  readonly modalError = signal<string | null>(null);

  private modalHandle: ActiveModalContextHandle | null = null;
  private registrationsLoaded = false;

  readonly activeModalOpen = computed(
    () =>
      this.cancelModalOpen() ||
      this.partBModalOpen() ||
      this.extendModalOpen() ||
      this.importModalOpen() ||
      this.reportOutputOpen(),
  );

  constructor() {
    effect(() => {
      const iv = this.initialView();
      if (iv) {
        this.applyViewParam(iv);
      }
    });
    effect(() => {
      const ia = this.initialAction();
      if (ia === 'import-offline') {
        this.openOfflineImportModal();
      }
    });

    const unbindImport = this.shortcutRegistry.bindHandler(
      'menu.import',
      'SCREEN',
      () => {
        this.openOfflineImportModal();
        return true;
      },
      () => !this.activeModalOpen(),
    );
    const unbindExport = this.shortcutRegistry.bindHandler(
      'menu.export',
      'SCREEN',
      () => {
        if (this.activeTab() === 'EWAY_BILL') {
          void this.exportOfflineEwayBill();
        } else {
          void this.exportOfflineEinvoice();
        }
        return true;
      },
      () => !this.activeModalOpen(),
    );
    const unbindCancel = this.shortcutRegistry.bindHandler(
      'register.cancelVoucher',
      'SCREEN',
      () => {
        if (this.activeTab() === 'EWAY_BILL') {
          this.openEwbCancelModal(this.voucherId());
        } else {
          this.openEinvoiceCancelModal(this.voucherId());
        }
        return true;
      },
      () => !this.activeModalOpen(),
    );
    const unbindPartB = this.shortcutRegistry.bindHandler(
      'gst.ewbPartB',
      'SCREEN',
      () => {
        const row = this.ewayBillRows()[this.focusedIndex()];
        if (row) {
          this.openPartBModal(row);
          return true;
        }
        return false;
      },
      () => !this.activeModalOpen() && this.activeTab() === 'EWAY_BILL',
    );
    const unbindExtend = this.shortcutRegistry.bindHandler(
      'gst.ewbExtend',
      'SCREEN',
      () => {
        const row = this.ewayBillRows()[this.focusedIndex()];
        if (row) {
          this.openExtendModal(row);
          return true;
        }
        return false;
      },
      () => !this.activeModalOpen() && this.activeTab() === 'EWAY_BILL',
    );
    const unbindPrint = this.shortcutRegistry.bindHandler(
      'print.current',
      'SCREEN',
      () => {
        this.reportOutputOpen.set(true);
        return true;
      },
      () => !this.activeModalOpen(),
    );

    this.destroyRef.onDestroy(() => {
      unbindImport();
      unbindExport();
      unbindCancel();
      unbindPartB();
      unbindExtend();
      unbindPrint();
      this.releaseModalContext();
    });
  }

  ngOnInit(): void {
    this.fromDate.set(this.companyContext.periodFrom());
    this.toDate.set(this.companyContext.periodTo());
    this.applyQueryParams(this.route.snapshot.queryParamMap);
    const qpSub = this.route.queryParamMap?.subscribe((qp) => this.applyQueryParams(qp));
    this.destroyRef.onDestroy(() => qpSub?.unsubscribe());
    void this.reloadActiveRegister();
  }

  private applyQueryParams(qp: ParamMap | null | undefined): void {
    if (!qp) return;
    const view = qp.get('view') ?? qp.get('tab');
    if (view) {
      this.applyViewParam(view);
    }
    const action = qp.get('action');
    if (action === 'import-offline') {
      this.openOfflineImportModal();
    }
  }

  private applyViewParam(rawView: string): void {
    const v = rawView.trim().toLowerCase();
    if (v === 'eway-bill' || v === 'ewaybill' || v === 'ewb') {
      this.switchTab('EWAY_BILL');
    } else if (v === 'einvoice' || v === 'irn') {
      this.switchTab('EINVOICE');
    }
  }

  switchTab(tab: EinvoiceWorkbenchTab): void {
    this.activeTab.set(tab);
    this.focusedIndex.set(0);
    void this.reloadActiveRegister();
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

  onRegistrationChange(regId: string): void {
    this.selectedRegistrationId.set(regId);
    void this.reloadActiveRegister();
  }

  async reloadActiveRegister(): Promise<void> {
    if (this.activeTab() === 'EWAY_BILL') {
      await this.reloadEwayBillRegister();
    } else {
      await this.reloadEinvoiceRegister();
    }
  }

  async reloadEinvoiceRegister(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const list = await this.statutoryService.listEinvoiceRegister(companyId, {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        status: this.statusFilter(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      });
      this.einvoiceRows.set(list);
      if (list.length > 0 && !this.voucherId()) {
        this.voucherId.set(list[0].voucherId);
      }
    } catch {
      this.einvoiceRows.set([]);
    } finally {
      this.loading.set(false);
    }
  }

  async reloadEwayBillRegister(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const list = await this.statutoryService.listEwayBillRegister(companyId, {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      });
      this.ewayBillRows.set(list);
      if (list.length > 0 && !this.voucherId()) {
        this.voucherId.set(list[0].voucherId);
      }
    } catch {
      this.ewayBillRows.set([]);
    } finally {
      this.loading.set(false);
    }
  }

  selectEinvoiceRow(idx: number, row: EinvoiceRegisterRowDto): void {
    this.focusedIndex.set(idx);
    this.voucherId.set(row.voucherId);
    if (row.irn) {
      this.latestIrnResult.set({
        id: row.einvoiceId ?? undefined,
        voucherId: row.voucherId,
        voucherNumber: row.voucherNumber,
        status: row.irnStatus,
        irn: row.irn,
        ackNo: row.ackNo ?? '',
        ackDate: row.ackDate ?? '',
        signedQrCode: row.signedQrCode ?? null,
        ewbNo: row.ewbNo ?? null,
      });
    }
  }

  openQrPreview(row: EinvoiceRegisterRowDto): void {
    this.selectEinvoiceRow(this.focusedIndex(), row);
  }

  selectAndGenerateIrn(row: EinvoiceRegisterRowDto): void {
    this.voucherId.set(row.voucherId);
    void this.generateIrn();
  }

  selectEwbRow(idx: number, row: EwayBillRegisterRowDto): void {
    this.focusedIndex.set(idx);
    this.voucherId.set(row.voucherId);
    if (row.transportMode === 'ROAD' || row.transportMode === 'RAIL' || row.transportMode === 'AIR' || row.transportMode === 'SHIP') {
      this.transportMode.set(row.transportMode);
    }
    if (row.distanceKm) this.distanceKm.set(row.distanceKm);
    if (row.vehicleNo) this.vehicleNo.set(row.vehicleNo);
    if (row.vehicleType) this.vehicleType.set(row.vehicleType);
    if (row.transporterId) this.transporterId.set(row.transporterId);
    if (row.transporterName) this.transporterName.set(row.transporterName);
    if (row.transportDocNo) this.transportDocNo.set(row.transportDocNo);
    if (row.transportDocDate) this.transportDocDate.set(row.transportDocDate);
  }

  private formatStatutoryError(err: unknown, connectorFallback: string, genericFallback: string): string {
    if (
      err instanceof McProblemError &&
      err.problem.status === 503 &&
      err.problem.code === 'MC-CONNECTOR-DISABLED'
    ) {
      return `${connectorFallback} (${err.problem.code}: ${err.problem.detail})`;
    }
    return extractApiErrorMessage(err, genericFallback);
  }

  async generateIrn(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const vId = this.voucherId().trim();
    if (!companyId || !vId) {
      this.statusIsError.set(true);
      this.statusMessage.set('Select an outward invoice or enter a Voucher ID to generate an IRN.');
      return;
    }
    try {
      const res = await this.statutoryService.generateEinvoice(companyId, vId, true);
      this.latestIrnResult.set(res);
      this.statusIsError.set(false);
      this.statusMessage.set(`Generated 64-character IRN (Ack No: ${res.ackNo}).`);
    } catch (err: unknown) {
      this.statusIsError.set(true);
      this.statusMessage.set(
        this.formatStatutoryError(
          err,
          'NIC/GSP Outbound Connector is disabled in air-gapped mode. Use Export Offline e-Invoice JSON.',
          'Unable to generate e-Invoice IRN.',
        ),
      );
    }
  }

  openEinvoiceCancelModal(targetVoucherId: string): void {
    if (targetVoucherId) {
      this.voucherId.set(targetVoucherId);
    }
    this.cancelTargetKind.set('EINVOICE');
    this.cancelRemarks.set('');
    this.modalError.set(null);
    this.cancelModalOpen.set(true);
    this.bindModalContext('gst.einvoiceCancel', 'gst.einvoiceCancel', 'Cancel IRN', () =>
      this.submitCancelModal(),
    );
  }

  openEwbCancelModal(targetVoucherId: string): void {
    if (targetVoucherId) {
      this.voucherId.set(targetVoucherId);
    }
    this.cancelTargetKind.set('EWAY_BILL');
    this.cancelRemarks.set('');
    this.modalError.set(null);
    this.cancelModalOpen.set(true);
    this.bindModalContext('gst.einvoiceCancel', 'gst.ewbCancel', 'Cancel EWB', () =>
      this.submitCancelModal(),
    );
  }

  closeCancelModal(): void {
    this.releaseModalContext();
    this.cancelModalOpen.set(false);
    this.modalError.set(null);
  }

  async submitCancelModal(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const vId = this.voucherId().trim();
    const remarks = this.cancelRemarks().trim();
    if (!companyId || !vId || !remarks) {
      this.modalError.set('Voucher ID and NIC cancellation remarks are mandatory.');
      return;
    }
    this.modalError.set(null);
    try {
      if (this.cancelTargetKind() === 'EINVOICE') {
        const res = await this.statutoryService.cancelEinvoice(companyId, vId, {
          cancelReasonCode: this.cancelReasonCode(),
          cancelRemarks: remarks,
        });
        this.latestIrnResult.set(res);
        this.statusIsError.set(false);
        this.statusMessage.set(`Cancelled IRN for voucher ${vId}.`);
      } else {
        const res = await this.statutoryService.cancelEwayBill(companyId, vId, {
          cancelReasonCode: this.cancelReasonCode(),
          cancelRemarks: remarks,
        });
        this.latestEwbResult.set(res);
        this.statusIsError.set(false);
        this.statusMessage.set(`Cancelled e-Way Bill ${res.ewbNo}.`);
      }
      this.closeCancelModal();
      void this.reloadActiveRegister();
    } catch (err: unknown) {
      this.modalError.set(
        extractApiErrorMessage(err, 'Unable to cancel within 24-hour statutory window.'),
      );
    }
  }

  async generateEwb(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const vId = this.voucherId().trim();
    if (!companyId || !vId) {
      this.statusIsError.set(true);
      this.statusMessage.set('Select a consignment or enter a Voucher ID before generating an e-Way Bill.');
      return;
    }
    try {
      const res = await this.statutoryService.generateEwayBill(companyId, vId, {
        transportMode: this.transportMode(),
        distanceKm: this.distanceKm(),
        vehicleNo: this.vehicleNo().trim() || null,
        vehicleType: this.vehicleType() || 'R',
        transporterId: this.transporterId().trim() || null,
        transporterName: this.transporterName().trim() || null,
        transportDocNo: this.transportDocNo().trim() || null,
        transportDocDate: this.transportDocDate().trim() || null,
      });
      this.latestEwbResult.set(res);
      this.statusIsError.set(false);
      this.statusMessage.set(`Generated e-Way Bill ${res.ewbNo}.`);
      void this.reloadEwayBillRegister();
    } catch (err: unknown) {
      this.statusIsError.set(true);
      this.statusMessage.set(
        this.formatStatutoryError(
          err,
          'e-Way Bill connector is offline in air-gapped mode. Use Export Offline e-Way Bill JSON.',
          'Unable to generate e-Way Bill.',
        ),
      );
    }
  }

  openPartBModal(row: EwayBillRegisterRowDto): void {
    this.voucherId.set(row.voucherId);
    this.partBMode.set(
      row.transportMode === 'RAIL' || row.transportMode === 'AIR' || row.transportMode === 'SHIP'
        ? row.transportMode
        : 'ROAD',
    );
    this.partBVehicleNo.set(row.vehicleNo ?? '');
    this.partBFromPlace.set(row.partBFromPlace ?? '');
    this.partBFromState.set(row.partBFromState ?? this.companyContext.activeCompany()?.stateCode ?? '33');
    this.partBReasonCode.set('1');
    this.partBRemarks.set('');
    this.modalError.set(null);
    this.partBModalOpen.set(true);
    this.bindModalContext('gst.ewbPartB', 'gst.ewbPartB', 'Save Part-B', () =>
      this.submitPartBUpdate(),
    );
  }

  closePartBModal(): void {
    this.releaseModalContext();
    this.partBModalOpen.set(false);
    this.modalError.set(null);
  }

  async submitPartBUpdate(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const vId = this.voucherId().trim();
    if (!companyId || !vId) return;
    this.modalError.set(null);
    try {
      const res = await this.statutoryService.updateEwayBillPartB(companyId, vId, {
        transportMode: this.partBMode(),
        vehicleNo: this.partBVehicleNo().trim() || null,
        fromPlace: this.partBFromPlace().trim() || null,
        fromState: this.partBFromState().trim() || null,
        reasonCode: this.partBReasonCode(),
        remarks: this.partBRemarks().trim() || null,
      });
      this.latestEwbResult.set(res);
      this.statusIsError.set(false);
      this.statusMessage.set(`Updated Part-B vehicle details for EWB ${res.ewbNo}.`);
      this.closePartBModal();
      void this.reloadEwayBillRegister();
    } catch (err: unknown) {
      this.modalError.set(extractApiErrorMessage(err, 'Failed to update Part-B vehicle details.'));
    }
  }

  openExtendModal(row: EwayBillRegisterRowDto): void {
    this.voucherId.set(row.voucherId);
    this.extendRemainingKm.set(row.distanceKm || 100);
    this.extendFromPlace.set(row.partBFromPlace ?? '');
    this.extendReasonCode.set('1');
    this.extendRemarks.set('');
    this.modalError.set(null);
    this.extendModalOpen.set(true);
    this.bindModalContext('gst.ewbExtend', 'gst.ewbExtend', 'Extend Validity', () =>
      this.submitExtendValidity(),
    );
  }

  closeExtendModal(): void {
    this.releaseModalContext();
    this.extendModalOpen.set(false);
    this.modalError.set(null);
  }

  async submitExtendValidity(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const vId = this.voucherId().trim();
    if (!companyId || !vId) return;
    this.modalError.set(null);
    try {
      const res = await this.statutoryService.extendEwayBillValidity(companyId, vId, {
        remainingDistanceKm: this.extendRemainingKm(),
        fromPlace: this.extendFromPlace().trim() || null,
        reasonCode: this.extendReasonCode(),
        remarks: this.extendRemarks().trim() || null,
      });
      this.latestEwbResult.set(res);
      this.statusIsError.set(false);
      this.statusMessage.set(`Extended e-Way Bill ${res.ewbNo} validity to ${res.ewbValidUpto}.`);
      this.closeExtendModal();
      void this.reloadEwayBillRegister();
    } catch (err: unknown) {
      this.modalError.set(extractApiErrorMessage(err, 'Failed to extend e-Way Bill validity.'));
    }
  }

  openOfflineImportModal(): void {
    this.modalError.set(null);
    this.importModalOpen.set(true);
  }

  onOfflineImportFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement | null;
    const file = input?.files?.[0];
    if (!file) return;
    this.importFilename.set(file.name);
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        this.rawOfflineImportJson.set(reader.result);
      }
    };
    reader.readAsText(file);
  }

  async submitOfflineImport(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;

    let parsed: unknown;
    try {
      parsed = JSON.parse(this.rawOfflineImportJson());
    } catch {
      this.modalError.set('Invalid JSON payload. Paste a valid NIC signed JSON response.');
      return;
    }

    this.modalError.set(null);
    try {
      if (this.activeTab() === 'EINVOICE') {
        const records: readonly EinvoiceOfflineImportItem[] = Array.isArray(parsed)
          ? (parsed as EinvoiceOfflineImportItem[])
          : parsed && typeof parsed === 'object' && Array.isArray((parsed as Record<string, unknown>)['records'])
            ? ((parsed as Record<string, unknown>)['records'] as EinvoiceOfflineImportItem[])
            : [parsed as EinvoiceOfflineImportItem];
        const imported = await this.statutoryService.importEinvoiceOffline(companyId, {
          sourceFilename: this.importFilename(),
          records,
        });
        if (imported.length > 0) {
          this.latestIrnResult.set(imported[0]);
        }
        this.statusIsError.set(false);
        this.statusMessage.set(`Imported ${imported.length} offline NIC e-Invoice IRN response(s).`);
      } else {
        const records: readonly EwayBillOfflineImportItem[] = Array.isArray(parsed)
          ? (parsed as EwayBillOfflineImportItem[])
          : parsed && typeof parsed === 'object' && Array.isArray((parsed as Record<string, unknown>)['records'])
            ? ((parsed as Record<string, unknown>)['records'] as EwayBillOfflineImportItem[])
            : [parsed as EwayBillOfflineImportItem];
        const imported = await this.statutoryService.importEwayBillOffline(companyId, {
          sourceFilename: this.importFilename(),
          records,
        });
        if (imported.length > 0) {
          this.latestEwbResult.set(imported[0]);
        }
        this.statusIsError.set(false);
        this.statusMessage.set(`Imported ${imported.length} offline NIC e-Way Bill record(s).`);
      }
      this.importModalOpen.set(false);
      void this.reloadActiveRegister();
    } catch (err: unknown) {
      this.modalError.set(extractApiErrorMessage(err, 'Offline NIC JSON import failed.'));
    }
  }

  async exportOfflineEinvoice(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const ids = this.voucherId().trim() ? [this.voucherId().trim()] : [];
    await this.statutoryService.exportEinvoiceOfflineJson(companyId, ids);
    this.statusIsError.set(false);
    this.statusMessage.set('Exported NIC Schema 1.1 Offline Bulk e-Invoice JSON.');
  }

  async exportOfflineEwayBill(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const ids = this.voucherId().trim() ? [this.voucherId().trim()] : [];
    await this.statutoryService.exportEwayBillOfflineJson(companyId, ids);
    this.statusIsError.set(false);
    this.statusMessage.set('Exported NIC Offline Bulk e-Way Bill JSON.');
  }

  onWorkbenchKeydown(event: KeyboardEvent): void {
    if (this.activeModalOpen()) return;
    const tag = (event.target as HTMLElement | null)?.tagName;
    if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return;
    const len =
      this.activeTab() === 'EINVOICE' ? this.einvoiceRows().length : this.ewayBillRows().length;
    if (len === 0) return;
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      const next = Math.min(len - 1, this.focusedIndex() + 1);
      this.focusedIndex.set(next);
      if (this.activeTab() === 'EINVOICE') {
        this.selectEinvoiceRow(next, this.einvoiceRows()[next]);
      } else {
        this.selectEwbRow(next, this.ewayBillRows()[next]);
      }
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      const prev = Math.max(0, this.focusedIndex() - 1);
      this.focusedIndex.set(prev);
      if (this.activeTab() === 'EINVOICE') {
        this.selectEinvoiceRow(prev, this.einvoiceRows()[prev]);
      } else {
        this.selectEwbRow(prev, this.ewayBillRows()[prev]);
      }
    }
  }

  drillToVoucher(voucherId: string): void {
    void this.router.navigate(['/app/vouchers', voucherId]);
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.activeTab() === 'EINVOICE' ? 'einvoice-register' : 'eway-bill-register';
    await this.reportsService.printReportPdf(
      companyId,
      slug,
      {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `${slug}_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusIsError.set(false);
    this.statusMessage.set(`Opened ${slug} PDF for printing.`);
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    const slug = this.activeTab() === 'EINVOICE' ? 'einvoice-register' : 'eway-bill-register';
    await this.reportsService.exportReportPdf(
      companyId,
      slug,
      {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `${slug}_${this.fromDate()}_${this.toDate()}.pdf`,
    );
    this.statusIsError.set(false);
    this.statusMessage.set(`Downloaded ${slug} deterministic PDF.`);
  }

  private bindModalContext(
    contextId: string,
    commandId: string,
    label: string,
    onPrimary: () => void | Promise<void>,
  ): void {
    this.releaseModalContext();
    this.modalHandle = this.shortcutRegistry.openModalContext([
      {
        contextId,
        locale: 'en-GB',
        commandId,
        label,
        letterPair: asciiPair('S/s'),
        permissionRef: 'statutory.gst.write',
        effect: label,
        normalActivation: onPrimary,
        iconSemanticId: 'mc.icon.save-document',
        stateTokenRole: 'action.primary',
        isMutation: true,
      },
      {
        contextId,
        locale: 'en-GB',
        commandId: 'editor.close',
        label: 'Close',
        letterPair: asciiPair('C/c'),
        permissionRef: 'authenticated',
        effect: 'Close modal.',
        normalActivation: () => {
          this.closeCancelModal();
          this.closePartBModal();
          this.closeExtendModal();
        },
        iconSemanticId: 'mc.icon.close',
        stateTokenRole: 'action.secondary',
      },
    ]);
  }

  private releaseModalContext(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
  }
}
