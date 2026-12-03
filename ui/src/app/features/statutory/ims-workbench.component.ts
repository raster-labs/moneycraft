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
import { ExactDecimal } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { ReportsService } from '../reports/reports.service';
import {
  GstRegistrationMaster,
  GstinLookupResponse,
  ImsActionType,
  ImsBooksViewRowDto,
  ImsInvoiceDto,
  ImsMatchStatus,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

export type ImsViewMode = 'DEFAULT' | 'RECON' | 'ACTION' | 'BOOKS';

const IMS_SECTIONS: readonly string[] = [
  'ALL',
  'B2B',
  'B2BA',
  'B2BCN',
  'B2BDN',
  'CDNR',
  'CDNRA',
  'B2BDNA',
  'IMPG',
  'IMPGA',
  'IMPGSEZ',
  'IMPGSEZA',
];

@Component({
  selector: 'mc-ims-workbench',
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
    <div class="ims-page" (keydown)="onWorkbenchKeydown($event)">
      <header class="mc-card ims-header">
        <div>
          <span class="return-pill">TallyPrime Release 7.2 Parity &bull; GSTN IMS</span>
          <h1>IMS (Invoice Management System) Reconciliation Workbench</h1>
          <p class="subtitle">
            F6–F9 = Views &bull; Space/Ctrl+Space = Select &bull; F10 = Set Action/Batch &bull;
            Alt+A = Accept &bull; Alt+R = Reject &bull; Alt+Shift+P = Pending &bull; Alt+W = Remarks &bull;
            Shift+F9 = GSTIN Lookup &bull; Alt+E = Export JSON
          </p>
        </div>

        <div class="header-controls">
          <label class="inline-field">
            <span>Return Period</span>
            <input
              type="text"
              class="mc-input mc-code"
              data-testid="ims-period-input"
              [ngModel]="returnPeriod()"
              (ngModelChange)="returnPeriod.set($event)"
              placeholder="042025"
            />
          </label>
          <label class="inline-field">
            <span>GSTIN</span>
            <select
              class="mc-input"
              data-testid="ims-gstin-select"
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
          <button type="button" class="mc-btn" (click)="reloadActiveView()">Refresh</button>
          <button
            type="button"
            class="mc-btn"
            data-testid="ims-gstin-lookup-btn"
            (click)="openGstinLookupModal()"
          >
            GSTIN Lookup (Shift+F9)
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="ims-export-json-btn"
            (click)="exportImsJson()"
          >
            Export IMS JSON (Alt+E)
          </button>
          <button
            type="button"
            class="mc-btn"
            data-testid="ims-print-pdf-btn"
            (click)="reportOutputOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="ims-open-import-btn"
            (click)="importModalOpen.set(true)"
          >
            Import IMS JSON (Alt+O)
          </button>
        </div>
      </header>

      @if (statusMessage(); as sMsg) {
        <div
          class="status-banner"
          [class.status-err]="statusIsError()"
          data-testid="ims-status-banner"
          role="status"
        >
          {{ sMsg }}
        </div>
      }

      <!-- Live GSTR-3B Table 4(A)(5) Eligible ITC Impact Banner -->
      <section class="itc-impact-strip" data-testid="ims-gstr3b-impact-banner">
        <div class="impact-metrics">
          <div class="impact-item">
            <span class="impact-label">GSTR-3B Table 4(A)(5) Net Eligible ITC</span>
            <span class="mc-amount impact-val teal-val" data-testid="ims-net-eligible-itc">
              {{ liveItcSummary().netAcceptedItc | mcIndianCurrency }}
            </span>
          </div>
          <div class="impact-item">
            <span class="impact-label">Partial ITC Reductions</span>
            <span class="mc-amount impact-val" data-testid="ims-total-reductions">
              {{ liveItcSummary().totalReductions | mcIndianCurrency }}
            </span>
          </div>
          <div class="impact-item">
            <span class="impact-label">Deferred (Pending) ITC</span>
            <span class="mc-amount impact-val" data-testid="ims-pending-itc">
              {{ liveItcSummary().pendingItc | mcIndianCurrency }}
            </span>
          </div>
          <div class="impact-item">
            <span class="impact-label">Rejected ITC</span>
            <span class="mc-amount impact-val danger-val" data-testid="ims-rejected-itc">
              {{ liveItcSummary().rejectedItc | mcIndianCurrency }}
            </span>
          </div>
        </div>
        <div class="banner-links">
          <a routerLink="/app/statutory/gstr2b" class="mc-btn">GSTR-2B Recon</a>
          <a routerLink="/app/statutory/gstr3b" class="mc-btn">View GSTR-3B Impact</a>
        </div>
      </section>

      <!-- Rel 7.2 F6-F9 View Switcher Tabs -->
      <section class="view-tabs" role="tablist" aria-label="IMS Views">
        <button
          type="button"
          role="tab"
          class="view-tab"
          [class.view-tab-active]="activeView() === 'DEFAULT'"
          data-testid="ims-view-DEFAULT"
          (click)="switchView('DEFAULT')"
        >
          F6: Default View (Sections)
        </button>
        <button
          type="button"
          role="tab"
          class="view-tab"
          [class.view-tab-active]="activeView() === 'RECON'"
          data-testid="ims-view-RECON"
          (click)="switchView('RECON')"
        >
          F7: Reconciliation View (Portal vs Books)
        </button>
        <button
          type="button"
          role="tab"
          class="view-tab"
          [class.view-tab-active]="activeView() === 'ACTION'"
          data-testid="ims-view-ACTION"
          (click)="switchView('ACTION')"
        >
          F8: Action View (By Decision)
        </button>
        <button
          type="button"
          role="tab"
          class="view-tab"
          [class.view-tab-active]="activeView() === 'BOOKS'"
          data-testid="ims-view-BOOKS"
          (click)="switchView('BOOKS')"
        >
          F9: Books View (Only in Books)
        </button>
      </section>

      @if (activeView() === 'BOOKS') {
        <!-- F9: Books View (Purchases missing from IMS Portal) -->
        <section class="mc-card grid-card" data-testid="ims-books-view-panel">
          <header class="card-subhead">
            <h2>Books View — Posted Purchase Vouchers Absent from IMS Portal ({{ booksViewRows().length }})</h2>
          </header>
          <table class="mc-table" data-testid="ims-books-view-table">
            <thead>
              <tr>
                <th>Voucher</th>
                <th>Date</th>
                <th>Supplier GSTIN &amp; Name</th>
                <th>Supplier Invoice</th>
                <th class="num-col">Taxable Value</th>
                <th class="num-col">Total Tax</th>
                <th class="num-col">Invoice Value</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              @for (row of booksViewRows(); track row.voucherId) {
                <tr
                  tabindex="0"
                  class="ims-row"
                  [attr.data-testid]="'ims-books-row-' + row.voucherId"
                  (click)="drillToVoucher(row.voucherId)"
                  (keydown.enter)="drillToVoucher(row.voucherId)"
                >
                  <td>
                    <strong>{{ row.voucherTypeName }}</strong>
                    <span class="mc-code"> {{ row.voucherNumber }}</span>
                  </td>
                  <td>{{ row.voucherDate }}</td>
                  <td>
                    <div><mc-code-badge [code]="row.supplierGstin" /></div>
                    <div class="supplier-name">{{ row.supplierName }}</div>
                  </td>
                  <td class="mc-code">{{ row.supplierInvoiceNo || '—' }}</td>
                  <td class="mc-amount num-col">{{ row.taxableValue | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ row.totalTaxAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ row.invoiceValue | mcIndianCurrency }}</td>
                  <td><span class="status-pill">{{ row.status }}</span></td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="8" class="empty-cell">
                    All book purchase invoices are matched in IMS for return period {{ returnPeriod() }}.
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      } @else {
        <!-- Filter & Keyboard Action Bar -->
        <section class="mc-card toolbar-bar">
          <div class="filters">
            <label class="filter-ctl">
              <span>IMS Section / Doc Type</span>
              <select
                class="mc-input"
                data-testid="ims-section-filter"
                [ngModel]="sectionFilter()"
                (ngModelChange)="sectionFilter.set($event)"
              >
                @for (sec of imsSections; track sec) {
                  <option [value]="sec">{{ sec === 'ALL' ? 'All Sections (B2B..IMPGSEZA)' : sec }}</option>
                }
              </select>
            </label>

            <label class="filter-ctl">
              <span>Match Status</span>
              <select
                class="mc-input"
                data-testid="ims-match-filter"
                [ngModel]="matchFilter()"
                (ngModelChange)="matchFilter.set($event)"
              >
                <option value="ALL">All Match States</option>
                <option value="EXACT_MATCH">Exact Match</option>
                <option value="PARTIAL_MISMATCH">Partial Mismatch</option>
                <option value="MISSING_IN_BOOKS">Missing in Books</option>
              </select>
            </label>

            <label class="filter-ctl">
              <span>IMS Status</span>
              <select
                class="mc-input"
                data-testid="ims-status-filter"
                [ngModel]="statusFilter()"
                (ngModelChange)="statusFilter.set($event)"
              >
                <option value="ALL">All IMS Actions</option>
                <option value="NO_ACTION">No Action</option>
                <option value="ACCEPT">Accepted</option>
                <option value="REJECT">Rejected</option>
                <option value="PENDING">Pending</option>
              </select>
            </label>
          </div>

          <div class="triage-buttons">
            <button
              type="button"
              class="mc-btn"
              data-testid="ims-select-all-btn"
              (click)="toggleSelectAll()"
            >
              {{ allVisibleSelected() ? 'Deselect All' : 'Select All' }} (Ctrl+Space)
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-primary"
              data-testid="ims-accept-btn"
              [disabled]="!activeTargetInvoice() && selectedIds().size === 0"
              (click)="quickAccept()"
            >
              Accept (Alt+A)
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="ims-partial-reduce-btn"
              [disabled]="!activeTargetInvoice() && selectedIds().size === 0"
              (click)="openActionModal('ACCEPT', true)"
            >
              Accept w/ ITC Reduction
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="ims-pending-btn"
              [disabled]="!activeTargetInvoice() && selectedIds().size === 0"
              (click)="quickPending()"
            >
              Pending (Alt+Shift+P)
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="ims-reject-btn"
              [disabled]="!activeTargetInvoice() && selectedIds().size === 0"
              (click)="openActionModal('REJECT', false)"
            >
              Reject (Alt+R)
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="ims-set-action-modal-btn"
              [disabled]="!activeTargetInvoice() && selectedIds().size === 0"
              (click)="openActionModal('ACCEPT', false, selectedIds().size > 1)"
            >
              Set Action / Batch (F10)
              @if (selectedIds().size > 1) {
                <span> [{{ selectedIds().size }}]</span>
              }
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="ims-remarks-btn"
              [disabled]="!activeTargetInvoice()"
              (click)="openRemarksModal()"
            >
              Remarks (Alt+W)
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="ims-reset-btn"
              [disabled]="!activeTargetInvoice() && selectedIds().size === 0"
              (click)="quickReset()"
            >
              Reset (NO_ACTION)
            </button>
          </div>
        </section>

        @if (loading()) {
          <div class="mc-card state-box">Loading supplier GSTR-2B / IMS inward invoices...</div>
        } @else {
          <section class="mc-card grid-card">
            <table class="mc-table" data-testid="ims-invoices-table">
              <thead>
                <tr>
                  <th>Sel</th>
                  <th>Section</th>
                  <th>Supplier GSTIN &amp; Name</th>
                  <th>Invoice No &amp; Date</th>
                  <th>Match Status</th>
                  <th class="num-col">Portal ITC</th>
                  @if (activeView() === 'RECON') {
                    <th class="num-col">Books Tax</th>
                  }
                  <th class="num-col">ITC Reduction</th>
                  <th>IMS Action &amp; Eff. Periods</th>
                  <th>Remarks</th>
                </tr>
              </thead>
              <tbody>
                @for (inv of displayedInvoices(); track inv.id; let idx = $index) {
                  <tr
                    tabindex="0"
                    class="ims-row"
                    [class.row-focused]="focusedIndex() === idx"
                    [class.row-checked]="isSelected(inv.id)"
                    [attr.data-testid]="'ims-row-' + inv.id"
                    (click)="focusRow(idx)"
                    (dblclick)="drillToInvoiceVoucher(inv)"
                    (keydown.enter)="drillToInvoiceVoucher(inv)"
                  >
                    <td>
                      <input
                        type="checkbox"
                        [checked]="isSelected(inv.id)"
                        [attr.aria-label]="'Select invoice ' + inv.invoiceNumber"
                        (change)="toggleSelection(inv.id)"
                        (click)="$event.stopPropagation()"
                      />
                    </td>
                    <td>
                      <mc-code-badge [code]="inv.imsSection || inv.docType || 'B2B'" />
                    </td>
                    <td>
                      <div><mc-code-badge [code]="inv.supplierGstin" /></div>
                      <div class="supplier-name">{{ inv.supplierName }}</div>
                    </td>
                    <td>
                      <div class="mc-code">{{ inv.invoiceNumber }}</div>
                      <div class="muted-sub">{{ inv.invoiceDate }}</div>
                      @if (inv.booksVoucherId) {
                        <button
                          type="button"
                          class="link-btn"
                          [attr.data-testid]="'ims-drill-btn-' + inv.id"
                          (click)="drillToInvoiceVoucher(inv); $event.stopPropagation()"
                        >
                          Open Book Voucher &#x2192;
                        </button>
                      }
                    </td>
                    <td>
                      <span
                        class="match-pill"
                        [class.match-exact]="inv.matchStatus === 'EXACT_MATCH'"
                        [class.match-partial]="inv.matchStatus === 'PARTIAL_MISMATCH'"
                        [class.match-missing]="inv.matchStatus === 'MISSING_IN_BOOKS'"
                      >
                        {{ inv.matchStatus }}
                      </span>
                    </td>
                    <td class="mc-amount num-col">{{ inv.portalItcAmount | mcIndianCurrency }}</td>
                    @if (activeView() === 'RECON') {
                      <td class="mc-amount num-col">
                        {{ (inv.booksTaxAmount ?? '0.00') | mcIndianCurrency }}
                      </td>
                    }
                    <td class="mc-amount num-col">{{ inv.itcReductionAmount | mcIndianCurrency }}</td>
                    <td>
                      <span
                        class="status-pill"
                        [attr.data-testid]="'ims-status-badge-' + inv.id"
                        [class.st-accept]="inv.imsStatus === 'ACCEPT'"
                        [class.st-reject]="inv.imsStatus === 'REJECT'"
                        [class.st-pending]="inv.imsStatus === 'PENDING'"
                      >
                        {{ inv.imsStatus }}
                      </span>
                      @if (inv.excludeFromGstr3b) {
                        <div class="muted-sub">Excl. 3B</div>
                      }
                      @if (inv.effectiveFilingPeriod || inv.effectiveGstr3bPeriod) {
                        <div class="muted-sub mc-code">
                          2B:{{ inv.effectiveGstr2bPeriod || inv.effectiveFilingPeriod }} /
                          3B:{{ inv.effectiveGstr3bPeriod || inv.effectiveFilingPeriod }}
                        </div>
                      }
                    </td>
                    <td class="remarks-col">{{ inv.remarks || '—' }}</td>
                  </tr>
                } @empty {
                  <tr>
                    <td [attr.colspan]="activeView() === 'RECON' ? 10 : 9" class="empty-cell">
                      No IMS supplier invoices match the active filters.
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        }
      }

      <!-- Rel 7.2 Single/Batch Action Modal (ims.setAction / gst.imsBatchAction) -->
      @if (actionModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="IMS Action and Mandatory Remarks"
          data-testid="ims-action-modal"
          (keydown.escape)="closeActionModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>
                @if (modalBatchIds().length > 1) {
                  IMS Batch Action — {{ modalBatchIds().length }} Selected Invoices
                } @else if (modalInvoice(); as target) {
                  IMS Decision — {{ target.supplierName }} (<span class="mc-code">{{ target.invoiceNumber }}</span>)
                }
              </h2>
              <button type="button" class="mc-btn" (click)="closeActionModal()">Esc Cancel</button>
            </header>

            @if (actionModalError(); as err) {
              <div class="modal-error" data-testid="ims-modal-error" role="alert">{{ err }}</div>
            }

            <form class="dialog-form" (ngSubmit)="submitModalAction()">
              <div class="two-col">
                <div class="field-group">
                  <label for="ims-modal-action">IMS Action (A=Accept, R=Reject, P=Pending, N=No Action)</label>
                  <select
                    id="ims-modal-action"
                    name="modalAction"
                    class="mc-input"
                    data-testid="ims-modal-action-select"
                    [ngModel]="modalAction()"
                    (ngModelChange)="modalAction.set($event)"
                  >
                    <option value="ACCEPT">ACCEPT</option>
                    <option value="REJECT">REJECT</option>
                    <option value="PENDING">PENDING</option>
                    <option value="NO_ACTION">NO_ACTION (Reset)</option>
                  </select>
                </div>

                <div class="field-group">
                  <label>Portal Eligible ITC</label>
                  <div class="readonly-amount mc-amount">
                    {{ (modalInvoice()?.portalItcAmount ?? '0.00') | mcIndianCurrency }}
                  </div>
                </div>
              </div>

              @if (modalAction() === 'ACCEPT') {
                <div class="field-group">
                  <label for="ims-reduction-input">
                    ITC Reduction Amount (&#x20B9;) — Partial Credit Reversal
                  </label>
                  <input
                    id="ims-reduction-input"
                    name="modalItcReduction"
                    type="text"
                    class="mc-input mc-amount"
                    data-testid="ims-modal-reduction-input"
                    [ngModel]="modalItcReduction()"
                    (ngModelChange)="modalItcReduction.set($event)"
                    placeholder="0.00"
                  />
                </div>
              }

              <!-- Always show Effective Filing Periods (required on PENDING period shift AND ACCEPT!) -->
              <div class="three-col">
                <div class="field-group">
                  <label for="ims-eff-period">Effective Filing Period (MMYYYY)</label>
                  <input
                    id="ims-eff-period"
                    name="modalEffectivePeriod"
                    type="text"
                    class="mc-input mc-code"
                    data-testid="ims-modal-effective-period-input"
                    [ngModel]="modalEffectivePeriod()"
                    (ngModelChange)="onEffectivePeriodChange($event)"
                    placeholder="052025"
                  />
                </div>
                <div class="field-group">
                  <label for="ims-eff-2b">Effective GSTR-2B Period</label>
                  <input
                    id="ims-eff-2b"
                    name="modalEffective2bPeriod"
                    type="text"
                    class="mc-input mc-code"
                    data-testid="ims-modal-effective-2b-input"
                    [ngModel]="modalEffective2bPeriod()"
                    (ngModelChange)="modalEffective2bPeriod.set($event)"
                    placeholder="052025"
                  />
                </div>
                <div class="field-group">
                  <label for="ims-eff-3b">Effective GSTR-3B Period</label>
                  <input
                    id="ims-eff-3b"
                    name="modalEffective3bPeriod"
                    type="text"
                    class="mc-input mc-code"
                    data-testid="ims-modal-effective-3b-input"
                    [ngModel]="modalEffective3bPeriod()"
                    (ngModelChange)="modalEffective3bPeriod.set($event)"
                    placeholder="052025"
                  />
                </div>
              </div>

              <label class="checkbox-line">
                <input
                  type="checkbox"
                  name="modalExcludeFrom3b"
                  data-testid="ims-modal-exclude-3b-checkbox"
                  [ngModel]="modalExcludeFromGstr3b()"
                  (ngModelChange)="modalExcludeFromGstr3b.set($event)"
                />
                <span>Exclude from GSTR-3B Table 4 ITC calculation (excludeFromGstr3b)</span>
              </label>

              <div class="field-group">
                <label for="ims-remarks-input">
                  Statutory Remarks
                  @if (remarksRequired()) {
                    <span class="req-tag">(Mandatory for Reject / Partial ITC Reduction)</span>
                  }
                </label>
                <textarea
                  id="ims-remarks-input"
                  name="modalRemarks"
                  rows="3"
                  class="mc-input"
                  data-testid="ims-modal-remarks-input"
                  [ngModel]="modalRemarks()"
                  (ngModelChange)="modalRemarks.set($event)"
                  placeholder="State reason for rejection, deferral, or partial Rule 42/Sec 17(5) ITC reduction..."
                ></textarea>
              </div>

              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="closeActionModal()">Cancel</button>
                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="ims-modal-submit-btn"
                >
                  Confirm IMS Action (Ctrl+A)
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- Remarks-Only Modal (Alt+W -> ims.remarks) -->
      @if (remarksModalOpen() && modalInvoice(); as remTarget) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Edit IMS Remarks"
          data-testid="ims-remarks-modal"
          (keydown.escape)="closeRemarksModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>Edit IMS Remarks — <span class="mc-code">{{ remTarget.invoiceNumber }}</span></h2>
              <button type="button" class="mc-btn" (click)="closeRemarksModal()">Esc Close</button>
            </header>
            <div class="dialog-form">
              <div class="field-group">
                <label for="ims-quick-remarks">Statutory Remarks (B2BA / CDNRA / B2BDNA / Audit Note)</label>
                <textarea
                  id="ims-quick-remarks"
                  rows="3"
                  class="mc-input"
                  data-testid="ims-quick-remarks-input"
                  [ngModel]="modalRemarks()"
                  (ngModelChange)="modalRemarks.set($event)"
                ></textarea>
              </div>
              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="closeRemarksModal()">Cancel</button>
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="ims-quick-remarks-save-btn"
                  (click)="saveRemarksOnly()"
                >
                  Save Remarks (Ctrl+A)
                </button>
              </div>
            </div>
          </div>
        </div>
      }

      <!-- Shift+F9 GSTIN Lookup Modal (POST /gst/gstin-lookup) -->
      @if (gstinLookupOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="GSTIN Party Lookup"
          data-testid="ims-gstin-lookup-modal"
          (keydown.escape)="gstinLookupOpen.set(false)"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>Fetch Party Name by GSTIN / UIN (Shift+F9 &bull; Air-Gapped Safe SPI)</h2>
              <button type="button" class="mc-btn" (click)="gstinLookupOpen.set(false)">Esc Close</button>
            </header>

            @if (gstinLookupError(); as gErr) {
              <div class="modal-error" data-testid="ims-gstin-lookup-error" role="alert">{{ gErr }}</div>
            }

            <form class="dialog-form" (ngSubmit)="submitGstinLookup()">
              <div class="field-group">
                <label for="ims-lookup-gstin">15-Character GSTIN / UIN</label>
                <input
                  id="ims-lookup-gstin"
                  name="lookupGstin"
                  type="text"
                  maxlength="15"
                  class="mc-input mc-code"
                  data-testid="ims-gstin-lookup-input"
                  [ngModel]="gstinLookupQuery()"
                  (ngModelChange)="gstinLookupQuery.set($event.toUpperCase())"
                  placeholder="29AABCT1332L1ZT"
                />
              </div>

              <label class="checkbox-line">
                <input
                  type="checkbox"
                  name="preferLocalCache"
                  [ngModel]="gstinPreferLocalCache()"
                  (ngModelChange)="gstinPreferLocalCache.set($event)"
                />
                <span>Prefer Local Master Cache before Outbound Connector SPI</span>
              </label>

              @if (gstinLookupResult(); as res) {
                <div class="lookup-result" data-testid="ims-gstin-lookup-result">
                  <div><strong>Legal Name:</strong> {{ res.legalName }}</div>
                  @if (res.tradeName) {
                    <div><strong>Trade Name:</strong> {{ res.tradeName }}</div>
                  }
                  <div>
                    <strong>State:</strong> {{ res.stateCode }} {{ res.stateName || '' }} &bull;
                    <strong>Status:</strong> {{ res.status }} &bull;
                    <strong>Source:</strong> <mc-code-badge [code]="res.source" />
                  </div>
                </div>
              }

              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="gstinLookupOpen.set(false)">Close</button>
                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="ims-gstin-lookup-submit-btn"
                >
                  Lookup GSTIN
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <!-- Import GSTR-2B / IMS JSON Modal -->
      @if (importModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Import Supplier IMS JSON"
          data-testid="ims-import-modal"
          (keydown.escape)="importModalOpen.set(false)"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>Import GSTN GSTR-2B / IMS Supplier Payload (JSON)</h2>
              <button type="button" class="mc-btn" (click)="importModalOpen.set(false)">
                Esc Close
              </button>
            </header>
            @if (importError(); as iErr) {
              <div class="modal-error" role="alert">{{ iErr }}</div>
            }
            <div class="dialog-form">
              <div class="field-group">
                <label for="ims-json-file">Upload JSON File (Nested GSTN IMS or Flat Array)</label>
                <input
                  id="ims-json-file"
                  type="file"
                  accept=".json,application/json"
                  class="mc-input"
                  (change)="onImportFileSelected($event)"
                />
              </div>
              <div class="field-group">
                <label for="ims-json-paste">Paste IMS / GSTR-2B JSON Payload</label>
                <textarea
                  id="ims-json-paste"
                  rows="6"
                  class="mc-input mc-code"
                  data-testid="ims-import-json-textarea"
                  [ngModel]="rawImportJson()"
                  (ngModelChange)="rawImportJson.set($event)"
                  placeholder='{"invoices":[{"supplierGstin":"29AABCT1332L1ZT","invoiceNumber":"INV-901","invoiceDate":"2025-04-12","taxableValue":"100000.00","igstAmount":"18000.00"}]}'
                ></textarea>
              </div>
              <div class="dialog-actions">
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="ims-import-submit-btn"
                  (click)="submitImportJson()"
                >
                  Import &amp; Match Invoices
                </button>
              </div>
            </div>
          </div>
        </div>
      }

      <mc-report-output-modal
        [open]="reportOutputOpen()"
        reportTitle="IMS Inward Supplies Register"
        [boundsLabel]="'Return Period ' + returnPeriod()"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="reportOutputOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .ims-page {
      display: flex;
      flex-direction: column;
      gap: 0.8rem;
    }

    .ims-header {
      padding: 0.85rem 1rem;
      background: #142f42;
      color: #ffffff;
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .ims-header h1 {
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

    .itc-impact-strip {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
      padding: 0.7rem 1rem;
      background: #eaf7f5;
      border: 1px solid #9bd8ce;
      border-radius: 6px;
    }

    .impact-metrics {
      display: flex;
      flex-wrap: wrap;
      gap: 1.4rem;
    }

    .impact-item {
      display: flex;
      flex-direction: column;
      gap: 0.15rem;
    }

    .impact-label {
      font-size: 0.72rem;
      font-weight: 600;
      color: #3f5866;
    }

    .impact-val {
      font-size: 0.98rem;
      font-weight: 700;
      color: #142f42;
    }

    .teal-val {
      color: #006d68;
    }

    .danger-val {
      color: #9e1c1c;
    }

    .banner-links {
      display: flex;
      gap: 0.45rem;
    }

    .view-tabs {
      display: flex;
      flex-wrap: wrap;
      gap: 0.45rem;
    }

    .view-tab {
      padding: 0.45rem 0.85rem;
      border-radius: 6px;
      border: 1px solid #c5d8d5;
      background: #ffffff;
      color: #142f42;
      font-size: 0.8rem;
      font-weight: 600;
      cursor: pointer;
    }

    .view-tab-active {
      background: #008d87;
      border-color: #006d68;
      color: #ffffff;
    }

    .toolbar-bar {
      padding: 0.65rem 0.95rem;
      display: flex;
      align-items: end;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.75rem;
    }

    .filters,
    .triage-buttons {
      display: flex;
      flex-wrap: wrap;
      gap: 0.45rem;
      align-items: end;
    }

    .filter-ctl {
      display: flex;
      flex-direction: column;
      gap: 0.2rem;
      font-size: 0.74rem;
      font-weight: 600;
      color: #142f42;
    }

    .grid-card {
      overflow: hidden;
    }

    .card-subhead {
      padding: 0.6rem 0.95rem;
      background: #f6faf9;
      border-bottom: 1px solid #d4e2e0;
    }

    .card-subhead h2 {
      margin: 0;
      font-size: 0.88rem;
      font-weight: 700;
      color: #142f42;
    }

    .ims-row {
      cursor: pointer;
    }

    .row-focused {
      background: #f0faf8;
      box-shadow: inset 3px 0 0 #008d87;
    }

    .row-checked {
      background: #e3f5f1;
    }

    .supplier-name {
      font-size: 0.8rem;
      font-weight: 600;
      color: #142f42;
    }

    .muted-sub {
      font-size: 0.72rem;
      color: #5b7280;
    }

    .link-btn {
      margin-top: 2px;
      padding: 0;
      border: none;
      background: transparent;
      color: #006d68;
      font-size: 0.72rem;
      font-weight: 700;
      cursor: pointer;
      text-decoration: underline;
    }

    .match-pill,
    .status-pill {
      display: inline-block;
      padding: 0.1rem 0.45rem;
      border-radius: 999px;
      font-size: 0.7rem;
      font-weight: 700;
      background: #e5edec;
      color: #142f42;
    }

    .match-exact,
    .st-accept {
      background: #dff6ef;
      color: #006d68;
    }

    .match-partial,
    .st-pending {
      background: #fff3d6;
      color: #8a5300;
    }

    .match-missing,
    .st-reject {
      background: #fde2e2;
      color: #9e1c1c;
    }

    .num-col {
      text-align: right;
    }

    .remarks-col {
      max-width: 210px;
      font-size: 0.78rem;
      color: #3f5866;
    }

    .empty-cell {
      text-align: center;
      padding: 1.25rem;
      color: #5b7280;
    }

    .state-box {
      padding: 1.5rem;
      font-weight: 600;
      color: #142f42;
    }

    .modal-dialog {
      width: min(680px, 95vw);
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
      gap: 0.5rem;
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

    .checkbox-line {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      font-size: 0.8rem;
      font-weight: 500;
      color: #142f42;
    }

    .req-tag {
      color: #9e1c1c;
      font-weight: 700;
    }

    .readonly-amount {
      padding: 0.45rem 0.65rem;
      background: #f6faf9;
      border: 1px solid #d4e2e0;
      border-radius: 4px;
      font-weight: 700;
      color: #006d68;
    }

    .lookup-result {
      padding: 0.65rem 0.8rem;
      background: #eaf7f5;
      border: 1px solid #9bd8ce;
      border-radius: 6px;
      font-size: 0.82rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      color: #142f42;
    }

    .dialog-actions {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
      padding-top: 0.3rem;
    }
  `,
})
export class ImsWorkbenchComponent implements OnInit {
  private readonly statutoryService = inject(StatutoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly initialView = input<string | null>(null);
  readonly initialAction = input<string | null>(null);

  readonly imsSections = IMS_SECTIONS;

  readonly loading = signal<boolean>(false);
  readonly invoices = signal<readonly ImsInvoiceDto[]>([]);
  readonly booksViewRows = signal<readonly ImsBooksViewRowDto[]>([]);
  readonly registrations = signal<readonly GstRegistrationMaster[]>([]);
  readonly selectedRegistrationId = signal<string>('');
  readonly returnPeriod = signal<string>('042025');
  readonly activeView = signal<ImsViewMode>('DEFAULT');

  readonly sectionFilter = signal<string>('ALL');
  readonly matchFilter = signal<'ALL' | ImsMatchStatus>('ALL');
  readonly statusFilter = signal<'ALL' | ImsActionType>('ALL');
  readonly focusedIndex = signal<number>(0);
  readonly selectedIds = signal<ReadonlySet<string>>(new Set());

  readonly statusMessage = signal<string | null>(null);
  readonly statusIsError = signal<boolean>(false);
  readonly reportOutputOpen = signal<boolean>(false);

  readonly actionModalOpen = signal<boolean>(false);
  readonly modalInvoice = signal<ImsInvoiceDto | null>(null);
  readonly modalBatchIds = signal<readonly string[]>([]);
  readonly modalAction = signal<ImsActionType>('REJECT');
  readonly modalItcReduction = signal<string>('0.00');
  readonly modalRemarks = signal<string>('');
  readonly modalEffectivePeriod = signal<string>('042025');
  readonly modalEffective2bPeriod = signal<string>('042025');
  readonly modalEffective3bPeriod = signal<string>('042025');
  readonly modalExcludeFromGstr3b = signal<boolean>(false);
  readonly actionModalError = signal<string | null>(null);

  readonly remarksModalOpen = signal<boolean>(false);

  readonly gstinLookupOpen = signal<boolean>(false);
  readonly gstinLookupQuery = signal<string>('');
  readonly gstinPreferLocalCache = signal<boolean>(true);
  readonly gstinLookupResult = signal<GstinLookupResponse | null>(null);
  readonly gstinLookupError = signal<string | null>(null);

  readonly importModalOpen = signal<boolean>(false);
  readonly rawImportJson = signal<string>('');
  readonly importError = signal<string | null>(null);

  private actionModalHandle: ActiveModalContextHandle | null = null;
  private remarksModalHandle: ActiveModalContextHandle | null = null;
  private registrationsLoaded = false;

  readonly filteredInvoices = computed(() => {
    const secFilter = this.sectionFilter();
    const mFilter = this.matchFilter();
    const sFilter = this.statusFilter();
    return this.invoices().filter((inv) => {
      const invSec = (inv.imsSection || inv.docType || 'B2B').toUpperCase();
      if (secFilter !== 'ALL' && invSec !== secFilter) {
        return false;
      }
      if (mFilter !== 'ALL' && inv.matchStatus !== mFilter) {
        return false;
      }
      if (sFilter !== 'ALL' && inv.imsStatus !== sFilter) {
        return false;
      }
      return true;
    });
  });

  readonly displayedInvoices = computed(() => {
    const list = [...this.filteredInvoices()];
    const view = this.activeView();
    if (view === 'ACTION') {
      const order: Record<string, number> = { NO_ACTION: 0, PENDING: 1, ACCEPT: 2, REJECT: 3 };
      return list.sort((a, b) => (order[a.imsStatus] ?? 9) - (order[b.imsStatus] ?? 9));
    }
    if (view === 'RECON') {
      const order: Record<string, number> = {
        PARTIAL_MISMATCH: 0,
        MISSING_IN_BOOKS: 1,
        EXACT_MATCH: 2,
      };
      return list.sort((a, b) => (order[a.matchStatus] ?? 9) - (order[b.matchStatus] ?? 9));
    }
    return list;
  });

  readonly allVisibleSelected = computed(() => {
    const visible = this.displayedInvoices();
    if (visible.length === 0) return false;
    const sel = this.selectedIds();
    return visible.every((i) => sel.has(i.id));
  });

  readonly activeTargetInvoice = computed<ImsInvoiceDto | null>(() => {
    const list = this.displayedInvoices();
    if (list.length === 0) {
      return null;
    }
    const idx = Math.min(Math.max(0, this.focusedIndex()), list.length - 1);
    return list[idx] ?? null;
  });

  readonly remarksRequired = computed<boolean>(() => {
    if (this.modalAction() === 'REJECT') {
      return true;
    }
    const red = ExactDecimal.tryParse(this.modalItcReduction() || '0', 2, 'HALF_UP');
    return red !== null && red.isPositive();
  });

  readonly liveItcSummary = computed(() => {
    let netAccepted = ExactDecimal.zero(2);
    let totalReductions = ExactDecimal.zero(2);
    let pendingItc = ExactDecimal.zero(2);
    let rejectedItc = ExactDecimal.zero(2);

    for (const inv of this.invoices()) {
      const portal =
        ExactDecimal.tryParse(inv.portalItcAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
      const reduction =
        ExactDecimal.tryParse(inv.itcReductionAmount || '0', 2, 'HALF_UP') ?? ExactDecimal.zero(2);

      if (inv.imsStatus === 'ACCEPT') {
        const net = portal.sub(reduction, 2);
        netAccepted = netAccepted.add(net.isNegative() ? ExactDecimal.zero(2) : net, 2);
        totalReductions = totalReductions.add(reduction, 2);
      } else if (inv.imsStatus === 'PENDING') {
        pendingItc = pendingItc.add(portal, 2);
      } else if (inv.imsStatus === 'REJECT') {
        rejectedItc = rejectedItc.add(portal, 2);
      }
    }

    return {
      netAcceptedItc: netAccepted.toWireString(2),
      totalReductions: totalReductions.toWireString(2),
      pendingItc: pendingItc.toWireString(2),
      rejectedItc: rejectedItc.toWireString(2),
    };
  });

  private anyModalOpen(): boolean {
    return (
      this.actionModalOpen() ||
      this.importModalOpen() ||
      this.remarksModalOpen() ||
      this.gstinLookupOpen() ||
      this.reportOutputOpen()
    );
  }

  constructor() {
    effect(() => {
      const iv = this.initialView();
      if (iv) {
        this.applyViewParam(iv);
      }
    });
    effect(() => {
      const ia = this.initialAction();
      if (ia) {
        this.applyActionParam(ia);
      }
    });

    // IMPORTANT (GAP-W6-WEB-004): NEVER hijack `menu.print` (`Alt+P`)!
    // Pending binds cleanly to `ims.pending` (`Alt+Shift+P`) + F10 Set Action modal `[P]`.
    const unbindAltA = this.shortcutRegistry.bindHandler(
      'register.addVoucher',
      'SCREEN',
      () => {
        void this.quickAccept();
      },
      () => !this.anyModalOpen() && this.activeView() !== 'BOOKS',
    );
    const unbindAltR = this.shortcutRegistry.bindHandler(
      'register.removeLine',
      'SCREEN',
      () => {
        this.openActionModal('REJECT', false, this.selectedIds().size > 1);
      },
      () => !this.anyModalOpen() && this.activeView() !== 'BOOKS',
    );
    const unbindPending = this.shortcutRegistry.bindHandler(
      'ims.pending',
      'SCREEN',
      () => {
        void this.quickPending();
      },
      () => !this.anyModalOpen() && this.activeView() !== 'BOOKS',
    );
    const unbindSelectAll = this.shortcutRegistry.bindHandler(
      'register.selectAllRows',
      'SCREEN',
      () => {
        this.toggleSelectAll();
        return true;
      },
      () => !this.anyModalOpen() && this.activeView() !== 'BOOKS',
    );
    const unbindF6 = this.shortcutRegistry.bindHandler(
      'report.monthlySummary',
      'REPORT',
      () => {
        this.switchView('DEFAULT');
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindF7 = this.shortcutRegistry.bindHandler(
      'report.toggleProfit',
      'REPORT',
      () => {
        this.switchView('RECON');
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindF8 = this.shortcutRegistry.bindHandler(
      'order.toggleAllOrders',
      'REPORT',
      () => {
        this.switchView('ACTION');
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindF9 = this.shortcutRegistry.bindHandler(
      'voucher.purchase',
      'REPORT',
      () => {
        this.switchView('BOOKS');
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindF10 = this.shortcutRegistry.bindHandler(
      'voucher.otherVouchers',
      'REPORT',
      () => {
        this.openActionModal('ACCEPT', false, this.selectedIds().size > 1);
        return true;
      },
      () => !this.anyModalOpen() && this.activeView() !== 'BOOKS',
    );
    const unbindRemarks = this.shortcutRegistry.bindHandler(
      'order.preclose',
      'REPORT',
      () => {
        this.openRemarksModal();
        return true;
      },
      () => !this.anyModalOpen() && this.activeView() !== 'BOOKS',
    );
    const unbindGstinLookup = this.shortcutRegistry.bindHandler(
      'ims.gstinLookup',
      'SCREEN',
      () => {
        this.openGstinLookupModal();
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindExport = this.shortcutRegistry.bindHandler(
      'menu.export',
      'SCREEN',
      () => {
        void this.exportImsJson();
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindImport = this.shortcutRegistry.bindHandler(
      'menu.import',
      'SCREEN',
      () => {
        this.importModalOpen.set(true);
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindPrint = this.shortcutRegistry.bindHandler(
      'print.current',
      'SCREEN',
      () => {
        this.reportOutputOpen.set(true);
        return true;
      },
      () => !this.anyModalOpen(),
    );
    const unbindModalAccept = this.shortcutRegistry.bindHandler(
      'screen.accept',
      'MODAL',
      () => {
        if (this.actionModalOpen()) {
          void this.submitModalAction();
          return true;
        }
        if (this.remarksModalOpen()) {
          void this.saveRemarksOnly();
          return true;
        }
        return false;
      },
      () => this.actionModalOpen() || this.remarksModalOpen(),
    );

    this.destroyRef.onDestroy(() => {
      unbindAltA();
      unbindAltR();
      unbindPending();
      unbindSelectAll();
      unbindF6();
      unbindF7();
      unbindF8();
      unbindF9();
      unbindF10();
      unbindRemarks();
      unbindGstinLookup();
      unbindExport();
      unbindImport();
      unbindPrint();
      unbindModalAccept();
      this.releaseActionModalContext();
      this.releaseRemarksModalContext();
    });
  }

  ngOnInit(): void {
    const pFrom = this.companyContext.periodFrom();
    if (/^\d{4}-\d{2}/.test(pFrom)) {
      this.returnPeriod.set(`${pFrom.slice(5, 7)}${pFrom.slice(0, 4)}`);
    }
    this.applyQueryParams(this.route.snapshot.queryParamMap);
    const qpSub = this.route.queryParamMap?.subscribe((qp) => this.applyQueryParams(qp));
    this.destroyRef.onDestroy(() => qpSub?.unsubscribe());
    void this.reloadInvoices();
  }

  private applyQueryParams(qp: ParamMap | null | undefined): void {
    if (!qp) return;
    const view = qp.get('view') ?? qp.get('tab');
    if (view) {
      this.applyViewParam(view);
    }
    const action = qp.get('action');
    if (action) {
      this.applyActionParam(action);
    }
  }

  private applyViewParam(rawView: string): void {
    const v = rawView.trim().toLowerCase();
    if (v === 'gstr2b') {
      void this.router.navigateByUrl('/app/statutory/gstr2b');
    } else if (v === 'recon') {
      this.switchView('RECON');
    } else if (v === 'action') {
      this.switchView('ACTION');
    } else if (v === 'books') {
      this.switchView('BOOKS');
    } else if (v === 'default') {
      this.switchView('DEFAULT');
    }
  }

  private applyActionParam(rawAction: string): void {
    const a = rawAction.trim().toLowerCase();
    if (a === 'import') {
      this.importModalOpen.set(true);
    } else if (a === 'gstin-lookup') {
      this.openGstinLookupModal();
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

  onRegistrationChange(regId: string): void {
    this.selectedRegistrationId.set(regId);
    void this.reloadActiveView();
  }

  switchView(view: ImsViewMode): void {
    this.activeView.set(view);
    this.focusedIndex.set(0);
    if (view === 'BOOKS') {
      void this.loadBooksView();
    }
  }

  async reloadActiveView(): Promise<void> {
    if (this.activeView() === 'BOOKS') {
      await this.loadBooksView();
    } else {
      await this.reloadInvoices();
    }
  }

  async reloadInvoices(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.loading.set(true);
    try {
      const list = await this.statutoryService.listImsInvoices(companyId, {
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      });
      this.invoices.set(list);
      this.focusedIndex.set(0);
    } catch {
      this.invoices.set([]);
    } finally {
      this.loading.set(false);
    }
  }

  async loadBooksView(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const rows = await this.statutoryService.listImsBooksView(companyId, {
        gstRegistrationId: this.selectedRegistrationId() || null,
        returnPeriod: this.returnPeriod(),
      });
      this.booksViewRows.set(rows);
    } catch {
      this.booksViewRows.set([]);
    } finally {
      this.loading.set(false);
    }
  }

  focusRow(index: number): void {
    this.focusedIndex.set(index);
  }

  isSelected(id: string): boolean {
    return this.selectedIds().has(id);
  }

  toggleSelection(id: string): void {
    const next = new Set(this.selectedIds());
    if (next.has(id)) {
      next.delete(id);
    } else {
      next.add(id);
    }
    this.selectedIds.set(next);
  }

  toggleSelectAll(): void {
    const visible = this.displayedInvoices();
    if (this.allVisibleSelected()) {
      this.selectedIds.set(new Set());
    } else {
      this.selectedIds.set(new Set(visible.map((i) => i.id)));
    }
  }

  onWorkbenchKeydown(event: KeyboardEvent): void {
    if (this.anyModalOpen()) {
      return;
    }
    const targetTag = (event.target as HTMLElement | null)?.tagName;
    const inInput = targetTag === 'INPUT' || targetTag === 'TEXTAREA' || targetTag === 'SELECT';
    if (inInput) {
      return;
    }

    const list = this.displayedInvoices();
    if (event.key === 'ArrowDown' && list.length > 0) {
      event.preventDefault();
      this.focusedIndex.set(Math.min(list.length - 1, this.focusedIndex() + 1));
    } else if (event.key === 'ArrowUp' && list.length > 0) {
      event.preventDefault();
      this.focusedIndex.set(Math.max(0, this.focusedIndex() - 1));
    } else if (event.key === ' ') {
      const curr = this.activeTargetInvoice();
      if (curr) {
        event.preventDefault();
        this.toggleSelection(curr.id);
      }
    } else if (event.key === 'Enter') {
      const curr = this.activeTargetInvoice();
      if (curr?.booksVoucherId) {
        event.preventDefault();
        this.drillToInvoiceVoucher(curr);
      }
    }
  }

  private targetBatchForQuickAction(): readonly ImsInvoiceDto[] {
    const selected = this.selectedIds();
    if (selected.size > 0) {
      return this.displayedInvoices().filter((i) => selected.has(i.id));
    }
    const active = this.activeTargetInvoice();
    return active ? [active] : [];
  }

  async quickAccept(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const targets = this.targetBatchForQuickAction();
    if (!companyId || targets.length === 0) {
      return;
    }
    if (targets.length > 1) {
      const batchRes = await this.statutoryService.applyImsBatchAction(companyId, {
        imsInvoiceIds: targets.map((t) => t.id),
        action: 'ACCEPT',
        itcReductionAmount: '0.00',
        effectiveFilingPeriod: this.returnPeriod(),
        effectiveGstr2bPeriod: this.returnPeriod(),
        effectiveGstr3bPeriod: this.returnPeriod(),
      });
      this.mergeBatchInvoices(batchRes.updatedInvoices);
      this.statusIsError.set(false);
      this.statusMessage.set(
        `Batch ACCEPT applied to ${batchRes.processedCount} invoices (ITC delta: ${batchRes.effectiveItcDelta}).`,
      );
      return;
    }
    const inv = targets[0];
    const updated = await this.statutoryService.applyImsAction(companyId, {
      imsInvoiceId: inv.id,
      action: 'ACCEPT',
      itcReductionAmount: '0.00',
      effectiveFilingPeriod: this.returnPeriod(),
    });
    this.replaceInvoice(updated);
  }

  async quickPending(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const targets = this.targetBatchForQuickAction();
    if (!companyId || targets.length === 0) {
      return;
    }
    if (targets.length > 1) {
      const batchRes = await this.statutoryService.applyImsBatchAction(companyId, {
        imsInvoiceIds: targets.map((t) => t.id),
        action: 'PENDING',
        itcReductionAmount: '0.00',
        remarks: 'Deferred to subsequent tax period',
      });
      this.mergeBatchInvoices(batchRes.updatedInvoices);
      this.statusIsError.set(false);
      this.statusMessage.set(`Batch PENDING applied to ${batchRes.processedCount} invoices.`);
      return;
    }
    const inv = targets[0];
    const updated = await this.statutoryService.applyImsAction(companyId, {
      imsInvoiceId: inv.id,
      action: 'PENDING',
      itcReductionAmount: '0.00',
      remarks: inv.remarks ?? 'Deferred to subsequent tax period',
    });
    this.replaceInvoice(updated);
  }

  async quickReset(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const targets = this.targetBatchForQuickAction();
    if (!companyId || targets.length === 0) {
      return;
    }
    if (targets.length > 1) {
      const batchRes = await this.statutoryService.applyImsBatchAction(companyId, {
        imsInvoiceIds: targets.map((t) => t.id),
        action: 'NO_ACTION',
        itcReductionAmount: '0.00',
        remarks: null,
        effectiveFilingPeriod: this.returnPeriod(),
      });
      this.mergeBatchInvoices(batchRes.updatedInvoices);
      return;
    }
    const inv = targets[0];
    const updated = await this.statutoryService.applyImsAction(companyId, {
      imsInvoiceId: inv.id,
      action: 'NO_ACTION',
      itcReductionAmount: '0.00',
      remarks: null,
      effectiveFilingPeriod: this.returnPeriod(),
    });
    this.replaceInvoice(updated);
  }

  onEffectivePeriodChange(period: string): void {
    this.modalEffectivePeriod.set(period);
    this.modalEffective2bPeriod.set(period);
    this.modalEffective3bPeriod.set(period);
  }

  openActionModal(action: ImsActionType, focusReduction: boolean, isBatch = false): void {
    const selected = this.targetBatchForQuickAction();
    const target = this.activeTargetInvoice() ?? selected[0] ?? null;
    if (!target) {
      return;
    }
    this.modalInvoice.set(target);
    this.modalBatchIds.set(isBatch && selected.length > 1 ? selected.map((s) => s.id) : [target.id]);
    this.modalAction.set(action);
    this.modalItcReduction.set(
      focusReduction && target.itcReductionAmount === '0.00' ? '' : target.itcReductionAmount,
    );
    this.modalRemarks.set(target.remarks ?? '');
    const effPeriod = target.effectiveFilingPeriod ?? this.returnPeriod();
    this.modalEffectivePeriod.set(effPeriod);
    this.modalEffective2bPeriod.set(target.effectiveGstr2bPeriod ?? effPeriod);
    this.modalEffective3bPeriod.set(target.effectiveGstr3bPeriod ?? effPeriod);
    this.modalExcludeFromGstr3b.set(
      action === 'REJECT' ? true : Boolean(target.excludeFromGstr3b),
    );
    this.actionModalError.set(null);
    this.actionModalOpen.set(true);

    const ctxId = isBatch && selected.length > 1 ? 'gst.imsBatchAction' : 'ims.setAction';
    this.releaseActionModalContext();
    this.actionModalHandle = this.shortcutRegistry.openModalContext([
      {
        contextId: ctxId,
        locale: 'en-GB',
        commandId: 'ims.accept',
        label: 'Accept',
        letterPair: asciiPair('A/a'),
        permissionRef: 'statutory.gst.write',
        effect: 'Select ACCEPT action in IMS modal.',
        normalActivation: () => {
          this.modalAction.set('ACCEPT');
          this.modalExcludeFromGstr3b.set(false);
        },
        iconSemanticId: 'mc.icon.confirmed',
        stateTokenRole: 'action.primary',
      },
      {
        contextId: ctxId,
        locale: 'en-GB',
        commandId: 'ims.reject',
        label: 'Reject',
        letterPair: asciiPair('R/r'),
        permissionRef: 'statutory.gst.write',
        effect: 'Select REJECT action in IMS modal.',
        normalActivation: () => {
          this.modalAction.set('REJECT');
          this.modalExcludeFromGstr3b.set(true);
        },
        iconSemanticId: 'mc.icon.warning',
        stateTokenRole: 'action.danger',
      },
      {
        contextId: ctxId,
        locale: 'en-GB',
        commandId: 'ims.pending',
        label: 'Pending',
        letterPair: asciiPair('P/p'),
        permissionRef: 'statutory.gst.write',
        effect: 'Select PENDING action in IMS modal.',
        normalActivation: () => {
          this.modalAction.set('PENDING');
          this.modalExcludeFromGstr3b.set(false);
        },
        iconSemanticId: 'mc.icon.details',
        stateTokenRole: 'action.secondary',
      },
      {
        contextId: ctxId,
        locale: 'en-GB',
        commandId: 'ims.noAction',
        label: 'No Action',
        letterPair: asciiPair('N/n'),
        permissionRef: 'statutory.gst.write',
        effect: 'Reset to NO_ACTION in IMS modal.',
        normalActivation: () => {
          this.modalAction.set('NO_ACTION');
          this.modalExcludeFromGstr3b.set(false);
        },
        iconSemanticId: 'mc.icon.refresh',
        stateTokenRole: 'action.secondary',
      },
      {
        contextId: ctxId,
        locale: 'en-GB',
        commandId: 'editor.close',
        label: 'Close',
        letterPair: asciiPair('C/c'),
        permissionRef: 'authenticated',
        effect: 'Close IMS decision modal.',
        normalActivation: () => this.closeActionModal(),
        iconSemanticId: 'mc.icon.close',
        stateTokenRole: 'action.secondary',
      },
    ]);
  }

  closeActionModal(): void {
    this.releaseActionModalContext();
    this.actionModalOpen.set(false);
    this.actionModalError.set(null);
  }

  private releaseActionModalContext(): void {
    this.actionModalHandle?.close();
    this.actionModalHandle = null;
  }

  async submitModalAction(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const target = this.modalInvoice();
    const batchIds = this.modalBatchIds();
    if (!companyId || (!target && batchIds.length === 0)) {
      return;
    }

    const action = this.modalAction();
    const rawReduction = (this.modalItcReduction() || '0.00').trim() || '0.00';
    const reductionDec = ExactDecimal.tryParse(rawReduction, 2, 'UNNECESSARY');
    if (!reductionDec || reductionDec.isNegative()) {
      this.actionModalError.set('Enter a valid non-negative ITC reduction amount (up to 2 decimals).');
      return;
    }

    if (target && batchIds.length <= 1) {
      const portalDec =
        ExactDecimal.tryParse(target.portalItcAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
      if (reductionDec.compare(portalDec) > 0) {
        this.actionModalError.set('ITC reduction amount cannot exceed Portal Eligible ITC.');
        return;
      }
    }

    const remarks = this.modalRemarks().trim();
    if ((action === 'REJECT' || reductionDec.isPositive()) && remarks.length === 0) {
      this.actionModalError.set(
        'Remarks are mandatory under TallyPrime Rel 7.2 IMS rules when rejecting an invoice or reducing eligible ITC.',
      );
      return;
    }

    const effPeriod = this.modalEffectivePeriod().trim() || this.returnPeriod();
    const eff2b = this.modalEffective2bPeriod().trim() || effPeriod;
    const eff3b = this.modalEffective3bPeriod().trim() || effPeriod;
    const exclude3b = this.modalExcludeFromGstr3b();

    this.actionModalError.set(null);
    try {
      if (batchIds.length > 1) {
        const res = await this.statutoryService.applyImsBatchAction(companyId, {
          imsInvoiceIds: batchIds,
          action,
          itcReductionAmount: action === 'ACCEPT' ? reductionDec.toWireString(2) : '0.00',
          remarks: remarks || null,
          effectiveFilingPeriod: effPeriod,
          excludeFromGstr3b: exclude3b,
          effectiveGstr2bPeriod: eff2b,
          effectiveGstr3bPeriod: eff3b,
        });
        this.mergeBatchInvoices(res.updatedInvoices);
        this.statusIsError.set(false);
        this.statusMessage.set(
          `Batch ${action} applied to ${res.processedCount} invoices (ITC delta: ${res.effectiveItcDelta}).`,
        );
      } else if (target) {
        const updated = await this.statutoryService.applyImsAction(companyId, {
          imsInvoiceId: target.id,
          action,
          itcReductionAmount: action === 'ACCEPT' ? reductionDec.toWireString(2) : '0.00',
          remarks: remarks || null,
          effectiveFilingPeriod: effPeriod,
          excludeFromGstr3b: exclude3b,
          effectiveGstr2bPeriod: eff2b,
          effectiveGstr3bPeriod: eff3b,
        });
        this.replaceInvoice(updated);
      }
      this.closeActionModal();
    } catch (err: unknown) {
      this.actionModalError.set(
        extractApiErrorMessage(err, 'Unable to apply IMS decision.'),
      );
    }
  }

  openRemarksModal(): void {
    const target = this.activeTargetInvoice();
    if (!target) return;
    this.modalInvoice.set(target);
    this.modalRemarks.set(target.remarks ?? '');
    this.remarksModalOpen.set(true);
    this.releaseRemarksModalContext();
    this.remarksModalHandle = this.shortcutRegistry.openModalContext([
      {
        contextId: 'ims.remarks',
        locale: 'en-GB',
        commandId: 'ims.remarks',
        label: 'Save Remarks',
        letterPair: asciiPair('S/s'),
        permissionRef: 'statutory.gst.write',
        effect: 'Save IMS invoice remarks.',
        normalActivation: () => this.saveRemarksOnly(),
        iconSemanticId: 'mc.icon.save-document',
        stateTokenRole: 'action.primary',
        isMutation: true,
      },
      {
        contextId: 'ims.remarks',
        locale: 'en-GB',
        commandId: 'editor.close',
        label: 'Close',
        letterPair: asciiPair('C/c'),
        permissionRef: 'authenticated',
        effect: 'Close IMS remarks modal.',
        normalActivation: () => this.closeRemarksModal(),
        iconSemanticId: 'mc.icon.close',
        stateTokenRole: 'action.secondary',
      },
    ]);
  }

  closeRemarksModal(): void {
    this.releaseRemarksModalContext();
    this.remarksModalOpen.set(false);
  }

  private releaseRemarksModalContext(): void {
    this.remarksModalHandle?.close();
    this.remarksModalHandle = null;
  }

  async saveRemarksOnly(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const target = this.modalInvoice();
    if (!companyId || !target) return;
    const updated = await this.statutoryService.applyImsAction(companyId, {
      imsInvoiceId: target.id,
      action: target.imsStatus,
      itcReductionAmount: target.itcReductionAmount,
      remarks: this.modalRemarks().trim() || null,
      effectiveFilingPeriod: target.effectiveFilingPeriod ?? this.returnPeriod(),
      excludeFromGstr3b: target.excludeFromGstr3b ?? false,
      effectiveGstr2bPeriod: target.effectiveGstr2bPeriod ?? target.effectiveFilingPeriod ?? this.returnPeriod(),
      effectiveGstr3bPeriod: target.effectiveGstr3bPeriod ?? target.effectiveFilingPeriod ?? this.returnPeriod(),
    });
    this.replaceInvoice(updated);
    this.closeRemarksModal();
  }

  openGstinLookupModal(): void {
    const active = this.activeTargetInvoice();
    this.gstinLookupQuery.set(active?.supplierGstin ?? '');
    this.gstinLookupResult.set(null);
    this.gstinLookupError.set(null);
    this.gstinLookupOpen.set(true);
  }

  async submitGstinLookup(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const gstin = this.gstinLookupQuery().trim().toUpperCase();
    if (!companyId || gstin.length !== 15) {
      this.gstinLookupError.set('Enter a valid 15-character GSTIN / UIN.');
      return;
    }
    this.gstinLookupError.set(null);
    this.gstinLookupResult.set(null);
    try {
      const res = await this.statutoryService.lookupGstin(companyId, {
        gstin,
        preferLocalCache: this.gstinPreferLocalCache(),
      });
      this.gstinLookupResult.set(res);
    } catch (err: unknown) {
      if (
        err instanceof McProblemError &&
        err.problem.status === 503 &&
        err.problem.code === 'MC-CONNECTOR-DISABLED'
      ) {
        this.gstinLookupError.set(
          `503 MC-CONNECTOR-DISABLED: ${err.problem.detail || 'GSTIN Lookup Outbound Connector SPI is disabled in air-gapped mode.'}`,
        );
      } else {
        this.gstinLookupError.set(
          extractApiErrorMessage(err, 'Unable to lookup GSTIN / UIN.'),
        );
      }
    }
  }

  async exportImsJson(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.statutoryService.exportImsOfflineJson(companyId, {
      returnPeriod: this.returnPeriod(),
      gstRegistrationId: this.selectedRegistrationId() || null,
    });
    this.statusIsError.set(false);
    this.statusMessage.set(
      `Exported GSTN IMS Offline Actions JSON for period ${this.returnPeriod()}.`,
    );
  }

  onImportFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement | null;
    const file = input?.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        this.rawImportJson.set(reader.result);
      }
    };
    reader.readAsText(file);
  }

  async submitImportJson(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    try {
      const parsed: unknown = JSON.parse(this.rawImportJson());
      const payload =
        parsed && typeof parsed === 'object' && !Array.isArray(parsed)
          ? {
              returnPeriod: this.returnPeriod(),
              gstRegistrationId: this.selectedRegistrationId() || null,
              ...(parsed as Record<string, unknown>),
            }
          : {
              returnPeriod: this.returnPeriod(),
              gstRegistrationId: this.selectedRegistrationId() || null,
              invoices: Array.isArray(parsed) ? parsed : [],
            };
      const imported = await this.statutoryService.importImsJson(companyId, payload);
      this.invoices.set(imported);
      this.importError.set(null);
      this.importModalOpen.set(false);
    } catch {
      this.importError.set('Invalid JSON payload. Paste a valid GSTN GSTR-2B / IMS JSON document.');
    }
  }

  drillToInvoiceVoucher(inv: ImsInvoiceDto): void {
    if (inv.booksVoucherId) {
      this.drillToVoucher(inv.booksVoucherId);
    }
  }

  drillToVoucher(voucherId: string): void {
    void this.router.navigate(['/app/vouchers', voucherId]);
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'ims',
      {
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `IMS_${this.returnPeriod()}.pdf`,
    );
    this.statusIsError.set(false);
    this.statusMessage.set('Opened IMS Register PDF for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'ims',
      {
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
      },
      `IMS_${this.returnPeriod()}.pdf`,
    );
    this.statusIsError.set(false);
    this.statusMessage.set('Downloaded IMS Register PDF.');
  }

  private replaceInvoice(updated: ImsInvoiceDto): void {
    this.invoices.update((list) => list.map((item) => (item.id === updated.id ? updated : item)));
  }

  private mergeBatchInvoices(updatedList: readonly ImsInvoiceDto[]): void {
    const byId = new Map(updatedList.map((u) => [u.id, u]));
    this.invoices.update((list) => list.map((item) => byId.get(item.id) ?? item));
  }
}
