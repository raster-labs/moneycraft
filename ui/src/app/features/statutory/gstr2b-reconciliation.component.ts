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
  Gstr2bImportRequest,
  Gstr2bMatchStatus,
  Gstr2bReconciliationResponseDto,
  Gstr2bReconciliationRowDto,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

export type Gstr2bStatusTab = 'ALL' | Gstr2bMatchStatus;

@Component({
  selector: 'mc-gstr2b-reconciliation',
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
    <div class="gstr2b-page" (keydown)="onWorkbenchKeydown($event)">
      <header class="mc-card report-header">
        <div>
          <span class="return-pill">Form GSTR-2B &bull; Auto-Drafted ITC Reconciliation</span>
          <h1>GSTR-2B Reconciliation Workbench</h1>
          <p class="subtitle">
            Alt+O = Import GSTR-2B JSON &bull; Alt+S = Manual Match / Unmatch &bull; Enter = Drill to Purchase Voucher &bull; Ctrl+P = PDF
          </p>
        </div>

        <div class="header-controls">
          <label class="inline-field">
            <span>Return Period (MMYYYY)</span>
            <input
              type="text"
              class="mc-input mc-code"
              data-testid="gstr2b-period-input"
              [ngModel]="returnPeriod()"
              (ngModelChange)="returnPeriod.set($event)"
              placeholder="042026"
            />
          </label>

          <label class="inline-field">
            <span>Tolerance (&#x20B9;)</span>
            <input
              type="text"
              class="mc-input mc-amount"
              data-testid="gstr2b-tolerance-input"
              [ngModel]="toleranceAmount()"
              (ngModelChange)="toleranceAmount.set($event)"
              placeholder="1.00"
            />
          </label>

          <label class="inline-field">
            <span>GSTIN</span>
            <select
              class="mc-input"
              data-testid="gstr2b-gstin-select"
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

          <button type="button" class="mc-btn" (click)="reloadReconciliation()">Reconcile (F5)</button>
          <button
            type="button"
            class="mc-btn"
            data-testid="gstr2b-print-pdf-btn"
            (click)="reportOutputOpen.set(true)"
          >
            Print / PDF (Ctrl+P)
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="gstr2b-open-import-btn"
            (click)="openImportModal()"
          >
            Import GSTR-2B JSON (Alt+O)
          </button>
        </div>
      </header>

      @if (statusMessage(); as msg) {
        <div
          class="status-banner"
          [class.status-err]="statusIsError()"
          data-testid="gstr2b-status-banner"
          role="status"
        >
          {{ msg }}
        </div>
      }

      @if (reconciliation(); as recon) {
        <!-- Portal vs Books KPI Strip -->
        <section class="kpi-strip" aria-label="GSTR-2B Reconciliation Totals">
          <article class="mc-card kpi-card">
            <span class="kpi-label">Portal GSTR-2B Total ITC</span>
            <span class="mc-amount kpi-val" data-testid="gstr2b-portal-itc">
              {{ recon.summary.portalTotalItc | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Books Purchase Total ITC</span>
            <span class="mc-amount kpi-val kpi-teal" data-testid="gstr2b-books-itc">
              {{ recon.summary.booksTotalItc | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Net ITC Variance (Portal &minus; Books)</span>
            <span class="mc-amount kpi-val" data-testid="gstr2b-net-diff">
              {{ recon.summary.netItcDifference | mcIndianCurrency }}
            </span>
          </article>
          <article class="mc-card kpi-card">
            <span class="kpi-label">Active Tolerance Threshold</span>
            <span class="mc-amount kpi-val">{{ recon.toleranceAmount | mcIndianCurrency }}</span>
          </article>
        </section>

        <!-- 4-Status Summary Filter Tabs -->
        <section class="status-tabs" role="tablist" aria-label="GSTR-2B Status Buckets">
          <button
            type="button"
            role="tab"
            class="tab-card"
            [class.tab-active]="activeStatusTab() === 'ALL'"
            data-testid="gstr2b-tab-ALL"
            (click)="selectStatusTab('ALL')"
          >
            <span class="tab-label">All Entries</span>
            <strong class="tab-count">{{ recon.summary.totalRows }}</strong>
          </button>
          <button
            type="button"
            role="tab"
            class="tab-card tab-matched"
            [class.tab-active]="activeStatusTab() === 'MATCHED'"
            data-testid="gstr2b-tab-MATCHED"
            (click)="selectStatusTab('MATCHED')"
          >
            <span class="tab-label">Matched</span>
            <strong class="tab-count" data-testid="gstr2b-count-MATCHED">{{ recon.summary.matchedCount }}</strong>
          </button>
          <button
            type="button"
            role="tab"
            class="tab-card tab-mismatched"
            [class.tab-active]="activeStatusTab() === 'MISMATCHED'"
            data-testid="gstr2b-tab-MISMATCHED"
            (click)="selectStatusTab('MISMATCHED')"
          >
            <span class="tab-label">Mismatched</span>
            <strong class="tab-count" data-testid="gstr2b-count-MISMATCHED">{{ recon.summary.mismatchedCount }}</strong>
          </button>
          <button
            type="button"
            role="tab"
            class="tab-card tab-portal"
            [class.tab-active]="activeStatusTab() === 'AVAILABLE_ONLY_IN_2B'"
            data-testid="gstr2b-tab-AVAILABLE_ONLY_IN_2B"
            (click)="selectStatusTab('AVAILABLE_ONLY_IN_2B')"
          >
            <span class="tab-label">Available Only in 2B</span>
            <strong class="tab-count" data-testid="gstr2b-count-AVAILABLE_ONLY_IN_2B">
              {{ recon.summary.availableOnlyIn2bCount }}
            </strong>
          </button>
          <button
            type="button"
            role="tab"
            class="tab-card tab-books"
            [class.tab-active]="activeStatusTab() === 'AVAILABLE_ONLY_IN_BOOKS'"
            data-testid="gstr2b-tab-AVAILABLE_ONLY_IN_BOOKS"
            (click)="selectStatusTab('AVAILABLE_ONLY_IN_BOOKS')"
          >
            <span class="tab-label">Available Only in Books</span>
            <strong class="tab-count" data-testid="gstr2b-count-AVAILABLE_ONLY_IN_BOOKS">
              {{ recon.summary.availableOnlyInBooksCount }}
            </strong>
          </button>
        </section>
      }

      @if (loading()) {
        <div class="mc-card state-box">Reconciling GSTR-2B portal rows against purchase books...</div>
      } @else {
        <section class="mc-card table-card">
          <header class="card-subhead">
            <h2>
              Portal vs Books Comparison ({{ visibleRows().length }} rows)
            </h2>
            <div class="nav-links">
              <a routerLink="/app/statutory/ims" class="mc-btn">IMS Workbench</a>
              <a routerLink="/app/statutory/gstr3b" class="mc-btn">GSTR-3B</a>
            </div>
          </header>

          <table class="mc-table" data-testid="gstr2b-table">
            <thead>
              <tr>
                <th>Supplier GSTIN &amp; Name</th>
                <th>Invoice / Doc</th>
                <th>Status</th>
                <th class="num-col">Portal Taxable</th>
                <th class="num-col">Portal ITC</th>
                <th class="num-col">Books Taxable</th>
                <th class="num-col">Books ITC</th>
                <th class="num-col">Tax Diff</th>
                <th>Matched Voucher / Action</th>
              </tr>
            </thead>
            <tbody>
              @for (row of visibleRows(); track row.id + row.invoiceNumber; let idx = $index) {
                <tr
                  tabindex="0"
                  class="recon-row"
                  [class.row-focused]="focusedIndex() === idx"
                  [attr.data-testid]="'gstr2b-row-' + row.id"
                  (click)="focusedIndex.set(idx)"
                  (dblclick)="drillToVoucher(row)"
                  (keydown.enter)="drillToVoucher(row)"
                >
                  <td>
                    <div><mc-code-badge [code]="row.supplierGstin" /></div>
                    <div class="supplier-name">{{ row.supplierName }}</div>
                  </td>
                  <td>
                    <div class="mc-code">{{ row.invoiceNumber }}</div>
                    <div class="muted-sub">{{ row.invoiceDate }} &bull; {{ row.docType }}</div>
                  </td>
                  <td>
                    <span
                      class="status-pill"
                      [attr.data-testid]="'gstr2b-status-' + row.id"
                      [class.st-matched]="row.matchStatus === 'MATCHED'"
                      [class.st-mismatched]="row.matchStatus === 'MISMATCHED'"
                      [class.st-only2b]="row.matchStatus === 'AVAILABLE_ONLY_IN_2B'"
                      [class.st-onlybooks]="row.matchStatus === 'AVAILABLE_ONLY_IN_BOOKS'"
                    >
                      {{ row.matchStatus }}
                    </span>
                    @if (row.mismatchReason) {
                      <div class="muted-sub">{{ row.mismatchReason }}</div>
                    }
                  </td>
                  <td class="mc-amount num-col">{{ row.portalTaxableValue | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ row.portalTotalItc | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ row.booksTaxableValue | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ row.booksTotalItc | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">
                    <strong>{{ row.taxDifference | mcIndianCurrency }}</strong>
                  </td>
                  <td>
                    <div class="row-actions">
                      @if (row.matchedVoucherId) {
                        <button
                          type="button"
                          class="mc-btn"
                          [attr.data-testid]="'gstr2b-drill-btn-' + row.id"
                          (click)="drillToVoucher(row); $event.stopPropagation()"
                        >
                          Vch {{ row.matchedVoucherNumber || 'Open' }}
                        </button>
                      }
                      @if (row.matchStatus !== 'AVAILABLE_ONLY_IN_BOOKS') {
                        <button
                          type="button"
                          class="mc-btn mc-btn-primary"
                          [attr.data-testid]="'gstr2b-match-btn-' + row.id"
                          (click)="openMatchModal(row); $event.stopPropagation()"
                        >
                          Match / Link
                        </button>
                      }
                    </div>
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="9" class="empty-cell">
                    No GSTR-2B reconciliation records for period {{ returnPeriod() }}. Import a GSTN GSTR-2B JSON file using Alt+O.
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      }

      <!-- Import GSTR-2B JSON Modal (gst.gstr2bImport) -->
      @if (importModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Import GSTN GSTR-2B JSON"
          data-testid="gstr2b-import-modal"
          (keydown.escape)="closeImportModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>Import GSTN GSTR-2B JSON ({{ returnPeriod() }})</h2>
              <button type="button" class="mc-btn" (click)="closeImportModal()">Esc Close</button>
            </header>

            @if (importError(); as iErr) {
              <div class="modal-error" data-testid="gstr2b-import-error" role="alert">{{ iErr }}</div>
            }

            <div class="dialog-form">
              <div class="field-group">
                <label for="gstr2b-file-input">Upload GSTN GSTR-2B .json File</label>
                <input
                  id="gstr2b-file-input"
                  type="file"
                  accept=".json,application/json"
                  class="mc-input"
                  data-testid="gstr2b-file-input"
                  (change)="onFileSelected($event)"
                />
              </div>

              <div class="field-group">
                <label for="gstr2b-json-textarea">Or Paste GSTN GSTR-2B JSON (data.docdata / docdata / entries)</label>
                <textarea
                  id="gstr2b-json-textarea"
                  rows="7"
                  class="mc-input mc-code"
                  data-testid="gstr2b-import-textarea"
                  [ngModel]="rawImportJson()"
                  (ngModelChange)="rawImportJson.set($event)"
                  placeholder='{"data":{"docdata":{"b2b":[{"ctin":"29AABCT1332L1ZT","inv":[{"inum":"INV-001","dt":"10-04-2026","val":118000,"txval":100000,"igst":18000}]}]}}}'
                ></textarea>
              </div>

              <div class="dialog-actions">
                <button type="button" class="mc-btn" (click)="closeImportModal()">Cancel</button>
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="gstr2b-import-submit-btn"
                  (click)="submitImport()"
                >
                  Import &amp; Auto-Reconcile
                </button>
              </div>
            </div>
          </div>
        </div>
      }

      <!-- Manual Match / Unmatch Modal -->
      @if (matchModalRow(); as target) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Manual GSTR-2B Match"
          data-testid="gstr2b-match-modal"
          (keydown.escape)="closeMatchModal()"
        >
          <div class="mc-panel modal-dialog">
            <header class="dialog-head">
              <h2>
                Manual Reconciliation — <span class="mc-code">{{ target.invoiceNumber }}</span>
              </h2>
              <button type="button" class="mc-btn" (click)="closeMatchModal()">Esc Close</button>
            </header>

            @if (matchError(); as mErr) {
              <div class="modal-error" role="alert">{{ mErr }}</div>
            }

            <form class="dialog-form" (ngSubmit)="submitManualMatch(false)">
              <div class="diff-summary">
                <div><strong>Supplier:</strong> {{ target.supplierName }} (<mc-code-badge [code]="target.supplierGstin" />)</div>
                <div>
                  <strong>Portal ITC:</strong>
                  <span class="mc-amount">{{ target.portalTotalItc | mcIndianCurrency }}</span>
                  &bull; <strong>Books ITC:</strong>
                  <span class="mc-amount">{{ target.booksTotalItc | mcIndianCurrency }}</span>
                </div>
              </div>

              <div class="field-group">
                <label for="gstr2b-voucher-id">Matched Purchase Voucher UUID</label>
                <input
                  id="gstr2b-voucher-id"
                  name="matchVoucherId"
                  type="text"
                  class="mc-input mc-code"
                  data-testid="gstr2b-match-voucher-input"
                  [ngModel]="matchVoucherId()"
                  (ngModelChange)="matchVoucherId.set($event)"
                  placeholder="Enter Purchase Voucher UUID"
                />
              </div>

              <div class="two-col">
                <div class="field-group">
                  <label for="gstr2b-match-status">Override Match Status</label>
                  <select
                    id="gstr2b-match-status"
                    name="matchStatus"
                    class="mc-input"
                    data-testid="gstr2b-match-status-select"
                    [ngModel]="matchStatusOverride()"
                    (ngModelChange)="matchStatusOverride.set($event)"
                  >
                    <option value="MATCHED">MATCHED</option>
                    <option value="MISMATCHED">MISMATCHED</option>
                    <option value="AVAILABLE_ONLY_IN_2B">AVAILABLE_ONLY_IN_2B</option>
                  </select>
                </div>
                <div class="field-group">
                  <label for="gstr2b-match-reason">Audit / Mismatch Remarks</label>
                  <input
                    id="gstr2b-match-reason"
                    name="matchReason"
                    type="text"
                    class="mc-input"
                    data-testid="gstr2b-match-reason-input"
                    [ngModel]="matchReason()"
                    (ngModelChange)="matchReason.set($event)"
                    placeholder="Verified against supplier debit/invoice"
                  />
                </div>
              </div>

              <div class="dialog-actions">
                @if (target.matchedVoucherId) {
                  <button
                    type="button"
                    class="mc-btn"
                    data-testid="gstr2b-unmatch-btn"
                    (click)="submitManualMatch(true)"
                  >
                    Unmatch Voucher
                  </button>
                }
                <button type="button" class="mc-btn" (click)="closeMatchModal()">Cancel</button>
                <button
                  type="submit"
                  class="mc-btn mc-btn-primary"
                  data-testid="gstr2b-match-submit-btn"
                >
                  Save Reconciliation (Ctrl+A)
                </button>
              </div>
            </form>
          </div>
        </div>
      }

      <mc-report-output-modal
        [open]="reportOutputOpen()"
        reportTitle="GSTR-2B Reconciliation Report"
        [boundsLabel]="'Return Period ' + returnPeriod() + ' (Tolerance ' + toleranceAmount() + ')'"
        (printRequested)="printPdf()"
        (exportRequested)="exportPdf()"
        (closed)="reportOutputOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .gstr2b-page {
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

    .subtitle {
      margin: 0;
      font-size: 0.76rem;
      color: #cfe2eb;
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

    .status-err {
      background: #fdecec;
      border-color: #d64545;
      color: #8f1d1d;
    }

    .kpi-strip {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
      gap: 0.65rem;
    }

    .kpi-card {
      padding: 0.7rem 0.9rem;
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
      font-size: 1.02rem;
      font-weight: 700;
      color: #142f42;
    }

    .kpi-teal {
      color: #006d68;
    }

    .status-tabs {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(165px, 1fr));
      gap: 0.55rem;
    }

    .tab-card {
      padding: 0.55rem 0.85rem;
      border-radius: 6px;
      border: 1px solid #d4e2e0;
      background: #ffffff;
      cursor: pointer;
      display: flex;
      justify-content: space-between;
      align-items: center;
      color: #142f42;
      font-size: 0.8rem;
      font-weight: 600;
    }

    .tab-active {
      border: 2px solid #008d87;
      background: #eaf7f5;
    }

    .tab-count {
      font-size: 0.95rem;
      font-weight: 700;
    }

    .table-card {
      overflow: hidden;
    }

    .card-subhead {
      padding: 0.6rem 0.95rem;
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

    .nav-links,
    .row-actions {
      display: flex;
      gap: 0.4rem;
      flex-wrap: wrap;
    }

    .recon-row {
      cursor: pointer;
    }

    .row-focused {
      background: #f0faf8;
      box-shadow: inset 3px 0 0 #008d87;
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

    .status-pill {
      display: inline-block;
      padding: 0.1rem 0.45rem;
      border-radius: 999px;
      font-size: 0.69rem;
      font-weight: 700;
      background: #e5edec;
      color: #142f42;
    }

    .st-matched {
      background: #dff6ef;
      color: #006d68;
    }

    .st-mismatched {
      background: #fff3d6;
      color: #8a5300;
    }

    .st-only2b {
      background: #fde2e2;
      color: #9e1c1c;
    }

    .st-onlybooks {
      background: #e3ecfa;
      color: #1f4b8f;
    }

    .num-col {
      text-align: right;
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

    .diff-summary {
      padding: 0.6rem 0.75rem;
      background: #f6faf9;
      border: 1px solid #d4e2e0;
      border-radius: 6px;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      font-size: 0.8rem;
      color: #142f42;
    }

    .two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.75rem;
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

    .dialog-actions {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
    }
  `,
})
export class Gstr2bReconciliationComponent implements OnInit {
  private readonly statutoryService = inject(StatutoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);
  readonly initialAction = input<string | null>(null);

  readonly loading = signal<boolean>(false);
  readonly reconciliation = signal<Gstr2bReconciliationResponseDto | null>(null);
  readonly registrations = signal<readonly GstRegistrationMaster[]>([]);
  readonly selectedRegistrationId = signal<string>('');
  readonly returnPeriod = signal<string>('042025');
  readonly toleranceAmount = signal<string>('1.00');
  readonly activeStatusTab = signal<Gstr2bStatusTab>('ALL');
  readonly focusedIndex = signal<number>(0);

  readonly statusMessage = signal<string | null>(null);
  readonly statusIsError = signal<boolean>(false);
  readonly reportOutputOpen = signal<boolean>(false);

  readonly importModalOpen = signal<boolean>(false);
  readonly importFilename = signal<string>('gstr2b_portal.json');
  readonly rawImportJson = signal<string>('');
  readonly importError = signal<string | null>(null);

  readonly matchModalRow = signal<Gstr2bReconciliationRowDto | null>(null);
  readonly matchVoucherId = signal<string>('');
  readonly matchStatusOverride = signal<Gstr2bMatchStatus>('MATCHED');
  readonly matchReason = signal<string>('');
  readonly matchError = signal<string | null>(null);

  private importModalHandle: ActiveModalContextHandle | null = null;
  private registrationsLoaded = false;

  readonly visibleRows = computed<readonly Gstr2bReconciliationRowDto[]>(() => {
    const rows = this.reconciliation()?.rows ?? [];
    const tab = this.activeStatusTab();
    if (tab === 'ALL') {
      return rows;
    }
    return rows.filter((r) => r.matchStatus === tab);
  });

  constructor() {
    effect(() => {
      if (this.initialAction() === 'import') {
        this.openImportModal();
      }
    });

    const unbindImport = this.shortcutRegistry.bindHandler(
      'menu.import',
      'SCREEN',
      () => {
        this.openImportModal();
        return true;
      },
      () => !this.importModalOpen() && !this.matchModalRow(),
    );
    const unbindMatch = this.shortcutRegistry.bindHandler(
      'voucher.stockQuery',
      'SCREEN',
      () => {
        const row = this.visibleRows()[this.focusedIndex()];
        if (row && row.matchStatus !== 'AVAILABLE_ONLY_IN_BOOKS') {
          this.openMatchModal(row);
          return true;
        }
        return false;
      },
      () => !this.importModalOpen() && !this.matchModalRow(),
    );
    const unbindPrint = this.shortcutRegistry.bindHandler(
      'print.current',
      'SCREEN',
      () => {
        this.reportOutputOpen.set(true);
        return true;
      },
      () => !this.importModalOpen() && !this.matchModalRow(),
    );
    const unbindAccept = this.shortcutRegistry.bindHandler(
      'screen.accept',
      'MODAL',
      () => {
        if (this.matchModalRow()) {
          void this.submitManualMatch(false);
          return true;
        }
        return false;
      },
      () => this.matchModalRow() !== null,
    );

    this.destroyRef.onDestroy(() => {
      unbindImport();
      unbindMatch();
      unbindPrint();
      unbindAccept();
      this.releaseImportModalContext();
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
    void this.reloadReconciliation();
  }

  private applyQueryParams(qp: ParamMap | null | undefined): void {
    if (!qp) return;
    const action = qp.get('action');
    if (action === 'import') {
      this.openImportModal();
    }
    const status = qp.get('status')?.toUpperCase();
    if (
      status === 'MATCHED' ||
      status === 'MISMATCHED' ||
      status === 'AVAILABLE_ONLY_IN_2B' ||
      status === 'AVAILABLE_ONLY_IN_BOOKS'
    ) {
      this.activeStatusTab.set(status);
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
    void this.reloadReconciliation();
  }

  selectStatusTab(tab: Gstr2bStatusTab): void {
    this.activeStatusTab.set(tab);
    this.focusedIndex.set(0);
  }

  async reloadReconciliation(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;

    const tolDec = ExactDecimal.tryParse(this.toleranceAmount().trim() || '1.00', 2, 'HALF_UP');
    if (!tolDec || tolDec.isNegative()) {
      this.statusIsError.set(true);
      this.statusMessage.set('Tolerance must be a valid non-negative decimal amount (e.g. 1.00).');
      return;
    }

    this.loading.set(true);
    try {
      const res = await this.statutoryService.getGstr2bReconciliation(companyId, {
        gstRegistrationId: this.selectedRegistrationId() || null,
        returnPeriod: this.returnPeriod().trim(),
        tolerance: tolDec.toWireString(2),
      });
      this.reconciliation.set(res);
      this.focusedIndex.set(0);
    } catch (err: unknown) {
      this.statusIsError.set(true);
      this.statusMessage.set(
        extractApiErrorMessage(err, 'Unable to load GSTR-2B reconciliation.'),
      );
    } finally {
      this.loading.set(false);
    }
  }

  openImportModal(): void {
    this.importError.set(null);
    this.importModalOpen.set(true);
    this.releaseImportModalContext();
    this.importModalHandle = this.shortcutRegistry.openModalContext([
      {
        contextId: 'gst.gstr2bImport',
        locale: 'en-GB',
        commandId: 'gst.importJson',
        label: 'Import JSON',
        letterPair: asciiPair('I/i'),
        permissionRef: 'statutory.gst.write',
        effect: 'Import GSTN GSTR-2B JSON and auto-reconcile against purchase books.',
        normalActivation: () => this.submitImport(),
        iconSemanticId: 'mc.icon.save-document',
        stateTokenRole: 'action.primary',
        isMutation: true,
      },
      {
        contextId: 'gst.gstr2bImport',
        locale: 'en-GB',
        commandId: 'editor.close',
        label: 'Close',
        letterPair: asciiPair('C/c'),
        permissionRef: 'authenticated',
        effect: 'Close GSTR-2B JSON import dialog.',
        normalActivation: () => this.closeImportModal(),
        iconSemanticId: 'mc.icon.close',
        stateTokenRole: 'action.secondary',
      },
    ]);
  }

  closeImportModal(): void {
    this.releaseImportModalContext();
    this.importModalOpen.set(false);
    this.importError.set(null);
  }

  private releaseImportModalContext(): void {
    this.importModalHandle?.close();
    this.importModalHandle = null;
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement | null;
    const file = input?.files?.[0];
    if (!file) return;
    this.importFilename.set(file.name);
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        this.rawImportJson.set(reader.result);
      }
    };
    reader.readAsText(file);
  }

  async submitImport(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;

    const tolDec = ExactDecimal.tryParse(this.toleranceAmount().trim() || '1.00', 2, 'HALF_UP');
    if (!tolDec || tolDec.isNegative()) {
      this.importError.set('Enter a valid non-negative tolerance amount.');
      return;
    }

    let parsed: unknown;
    try {
      parsed = JSON.parse(this.rawImportJson());
    } catch {
      this.importError.set('Invalid JSON syntax. Paste or upload a valid GSTN GSTR-2B JSON file.');
      return;
    }

    const basePayload: Gstr2bImportRequest = {
      returnPeriod: this.returnPeriod().trim(),
      gstRegistrationId: this.selectedRegistrationId() || null,
      sourceFilename: this.importFilename(),
      toleranceAmount: tolDec.toWireString(2),
    };

    let wirePayload: Gstr2bImportRequest;
    if (Array.isArray(parsed)) {
      wirePayload = { ...basePayload, entries: parsed as Record<string, unknown>[] };
    } else if (parsed && typeof parsed === 'object') {
      const obj = parsed as Record<string, unknown>;
      wirePayload = {
        ...basePayload,
        gstin: typeof obj['gstin'] === 'string' ? obj['gstin'] : undefined,
        data: (obj['data'] as Record<string, unknown> | undefined) ?? null,
        docdata: (obj['docdata'] as Record<string, unknown> | undefined) ?? null,
        entries: Array.isArray(obj['entries'])
          ? (obj['entries'] as Record<string, unknown>[])
          : Array.isArray(obj['invoices'])
            ? (obj['invoices'] as Record<string, unknown>[])
            : null,
      };
    } else {
      this.importError.set('Unsupported JSON structure for GSTR-2B import.');
      return;
    }

    this.importError.set(null);
    try {
      const result = await this.statutoryService.importGstr2b(companyId, wirePayload);
      this.reconciliation.set(result);
      this.statusIsError.set(false);
      this.statusMessage.set(
        `Imported GSTR-2B for ${result.returnPeriod}: ${result.summary.matchedCount} matched, ${result.summary.mismatchedCount} mismatched, ${result.summary.availableOnlyIn2bCount} only in 2B, ${result.summary.availableOnlyInBooksCount} only in Books.`,
      );
      this.closeImportModal();
    } catch (err: unknown) {
      this.importError.set(extractApiErrorMessage(err, 'Failed to import GSTR-2B JSON.'));
    }
  }

  openMatchModal(row: Gstr2bReconciliationRowDto): void {
    this.matchModalRow.set(row);
    this.matchVoucherId.set(row.matchedVoucherId ?? '');
    this.matchStatusOverride.set(
      row.matchStatus === 'AVAILABLE_ONLY_IN_BOOKS' ? 'MATCHED' : row.matchStatus,
    );
    this.matchReason.set(row.mismatchReason ?? '');
    this.matchError.set(null);
  }

  closeMatchModal(): void {
    this.matchModalRow.set(null);
    this.matchError.set(null);
  }

  async submitManualMatch(unmatch: boolean): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const row = this.matchModalRow();
    if (!companyId || !row) return;

    this.matchError.set(null);
    try {
      const updated = await this.statutoryService.matchGstr2bEntry(companyId, row.id, {
        entryId: row.id,
        matchedVoucherId: unmatch ? null : this.matchVoucherId().trim() || null,
        matchStatus: unmatch ? 'AVAILABLE_ONLY_IN_2B' : this.matchStatusOverride(),
        mismatchReason: this.matchReason().trim() || null,
        unmatch,
      });
      this.reconciliation.update((curr) => {
        if (!curr) return curr;
        const rows = curr.rows.map((r) => (r.id === updated.id ? updated : r));
        return {
          ...curr,
          rows,
          summary: {
            ...curr.summary,
            matchedCount: rows.filter((r) => r.matchStatus === 'MATCHED').length,
            mismatchedCount: rows.filter((r) => r.matchStatus === 'MISMATCHED').length,
            availableOnlyIn2bCount: rows.filter((r) => r.matchStatus === 'AVAILABLE_ONLY_IN_2B')
              .length,
            availableOnlyInBooksCount: rows.filter(
              (r) => r.matchStatus === 'AVAILABLE_ONLY_IN_BOOKS',
            ).length,
          },
        };
      });
      this.statusIsError.set(false);
      this.statusMessage.set(
        unmatch
          ? `Unmatched GSTR-2B invoice ${row.invoiceNumber}.`
          : `Updated reconciliation status for ${row.invoiceNumber} to ${updated.matchStatus}.`,
      );
      this.closeMatchModal();
    } catch (err: unknown) {
      this.matchError.set(extractApiErrorMessage(err, 'Manual reconciliation update failed.'));
    }
  }

  onWorkbenchKeydown(event: KeyboardEvent): void {
    if (this.importModalOpen() || this.matchModalRow() || this.reportOutputOpen()) {
      return;
    }
    const tag = (event.target as HTMLElement | null)?.tagName;
    if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') {
      return;
    }
    const list = this.visibleRows();
    if (list.length === 0) return;
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.focusedIndex.set(Math.min(list.length - 1, this.focusedIndex() + 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.focusedIndex.set(Math.max(0, this.focusedIndex() - 1));
    } else if (event.key === 'Enter') {
      const target = list[this.focusedIndex()];
      if (target?.matchedVoucherId) {
        event.preventDefault();
        this.drillToVoucher(target);
      }
    }
  }

  drillToVoucher(row: Gstr2bReconciliationRowDto): void {
    if (row.matchedVoucherId) {
      void this.router.navigate(['/app/vouchers', row.matchedVoucherId]);
    }
  }

  async printPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.printReportPdf(
      companyId,
      'gstr-2b',
      {
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
        tolerance: this.toleranceAmount(),
      },
      `GSTR2B_${this.returnPeriod()}.pdf`,
    );
    this.statusIsError.set(false);
    this.statusMessage.set('Opened GSTR-2B Reconciliation PDF for printing.');
  }

  async exportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    await this.reportsService.exportReportPdf(
      companyId,
      'gstr-2b',
      {
        returnPeriod: this.returnPeriod(),
        gstRegistrationId: this.selectedRegistrationId() || null,
        tolerance: this.toleranceAmount(),
      },
      `GSTR2B_${this.returnPeriod()}.pdf`,
    );
    this.statusIsError.set(false);
    this.statusMessage.set('Downloaded GSTR-2B Reconciliation PDF.');
  }
}
