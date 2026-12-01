import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { extractApiErrorMessage } from '../../core/http/problem-details.interceptor';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import {
  TypeaheadOption,
  TypeaheadSelectComponent,
} from '../../shared/components/typeahead-select/typeahead-select.component';
import { GridCellNavDirective } from '../../shared/directives/grid-cell-nav.directive';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { EditLogModalService } from '../statutory/edit-log-modal.service';
import { AccountingMastersService } from './accounting-masters.service';
import { ChartOfAccountsStore } from './chart-of-accounts.store';
import {
  NumberSeriesMaster,
  NumberSeriesRestartPeriodicity,
  VOUCHER_BASE_CATEGORIES,
  VoucherApprovalPolicy,
  VoucherBaseCategory,
  VoucherEntryMode,
  VoucherNumberingMethod,
  VoucherTypeMaster,
} from './masters.models';

@Component({
  selector: 'mc-voucher-type-workbench',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    CodeBadgeComponent,
    TypeaheadSelectComponent,
    GridCellNavDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mc-vt-split">
      <!-- Left Form: Voucher Type Creation / Alteration -->
      <form
        class="mc-card mc-vt-form-card"
        data-mc-nav-container
        (ngSubmit)="saveVoucherType()"
      >
        <div class="mc-vt-header">
          <div class="mc-vt-title-wrap">
            <h1 data-testid="vt-form-heading">
              {{ editingVoucherType() ? 'Voucher Type Alteration' : 'Voucher Type Creation' }}
            </h1>
            @if (editingVoucherType()?.isSystemVoucherType) {
              <span class="mc-badge mc-badge-slate">Predefined 24 System Voucher Type</span>
            }
          </div>
          <div class="mc-vt-header-btns">
            @if (editingVoucherType(); as edVt) {
              <button
                type="button"
                class="mc-btn"
                data-testid="vt-edit-log-btn"
                (click)="openEditLog(edVt)"
              >
                Edit Log (<span class="mc-key-alt">Q</span>)
              </button>
            }
            <button type="button" class="mc-btn" (click)="startCreateVoucherType()">
              + New Sub-Type
            </button>
            <a routerLink="/app/masters" class="mc-btn">Masters Hub</a>
          </div>
        </div>

        @if (statusMessage(); as msg) {
          <div class="mc-vt-status" data-testid="vt-status" role="status">{{ msg }}</div>
        }
        @if (formError(); as err) {
          <div class="mc-field-error mc-vt-err" data-testid="vt-error" role="alert">{{ err }}</div>
        }

        @if (confirmDeleteOpen() && editingVoucherType(); as delVt) {
          <div class="mc-vt-confirm-bar" data-testid="vt-delete-confirm" role="alertdialog">
            <span>Delete custom Voucher Type <strong>{{ delVt.name }}</strong>?</span>
            <div class="mc-vt-header-btns">
              <button
                type="button"
                class="mc-btn mc-btn-danger"
                data-testid="vt-confirm-delete-yes"
                (click)="confirmDeleteVoucherType()"
              >
                Confirm Delete
              </button>
              <button type="button" class="mc-btn" (click)="confirmDeleteOpen.set(false)">
                Cancel
              </button>
            </div>
          </div>
        }

        <div class="mc-vt-grid-3">
          <div>
            <label class="mc-field-label" for="vt-name">Name</label>
            <input
              #nameInput
              id="vt-name"
              type="text"
              name="vtName"
              class="mc-input"
              mcGridCellNav
              [readOnly]="Boolean(editingVoucherType()?.isSystemVoucherType)"
              [(ngModel)]="formName"
              (ngModelChange)="markDirty()"
              placeholder="e.g. GST B2B Sales"
              required
            />
          </div>

          <div>
            <label class="mc-field-label" for="vt-abbr">Abbreviation</label>
            <input
              id="vt-abbr"
              type="text"
              maxlength="12"
              name="vtAbbreviation"
              class="mc-input mc-code"
              mcGridCellNav
              [(ngModel)]="formAbbreviation"
              (ngModelChange)="markDirty()"
              placeholder="Sale"
              required
            />
          </div>

          <div>
            <label class="mc-field-label" for="vt-category">Select Type of Voucher</label>
            <mc-typeahead-select
              inputId="vt-category"
              listTitle="List of Voucher Categories"
              [options]="baseCategoryOptions"
              [selectedId]="formBaseCategory()"
              [disabled]="Boolean(editingVoucherType()?.isSystemVoucherType)"
              [allowInlineCreate]="false"
              (optionSelected)="onBaseCategorySelected($event)"
            />
          </div>
        </div>

        <div class="mc-vt-grid-3">
          <div>
            <label class="mc-field-label" for="vt-numbering">Method of Voucher Numbering</label>
            <select
              id="vt-numbering"
              name="numberingMethod"
              class="mc-select"
              data-testid="vt-numbering-select"
              mcGridCellNav
              [(ngModel)]="formNumberingMethod"
              (ngModelChange)="markDirty()"
            >
              <option value="AUTOMATIC_RETAIN_NUMBERS">Automatic (Retain Numbers — GST Safe)</option>
              <option value="AUTOMATIC_MANUAL_OVERRIDE">Automatic (Manual Override)</option>
              <option value="AUTOMATIC_RENUMBER">Automatic (Renumber on Insert/Delete)</option>
              <option value="MULTI_USER_AUTO">Multi-User Auto</option>
              <option value="MANUAL">Manual</option>
              <option value="NONE">None</option>
            </select>
          </div>

          <div>
            <label class="mc-field-label" for="vt-entrymode">Default Entry Mode (Ctrl+H)</label>
            <select
              id="vt-entrymode"
              name="defaultEntryMode"
              class="mc-select"
              mcGridCellNav
              [(ngModel)]="formDefaultEntryMode"
              (ngModelChange)="markDirty()"
            >
              <option value="SINGLE_ENTRY">Single Entry</option>
              <option value="DOUBLE_ENTRY">Double Entry</option>
              <option value="ITEM_INVOICE">Item Invoice</option>
              <option value="ACCOUNTING_INVOICE">Accounting Invoice</option>
              <option value="AS_VOUCHER">As Voucher</option>
            </select>
          </div>

          <div>
            <label class="mc-field-label" for="vt-approval">Maker-Checker Approval Policy</label>
            <select
              id="vt-approval"
              name="approvalPolicy"
              class="mc-select"
              mcGridCellNav
              [(ngModel)]="formApprovalPolicy"
              (ngModelChange)="markDirty()"
            >
              <option value="SINGLE_STEP">Single Step (Immediate Post)</option>
              <option value="FOUR_EYES">Four Eyes (Pending Approval Queue)</option>
            </select>
          </div>
        </div>

        <div class="mc-vt-subpanel">
          <div class="mc-vt-subpanel-title">General, Printing &amp; Manufacturing Controls</div>
          <div class="mc-vt-toggles-grid">
            <label class="mc-vt-toggle">
              <input
                type="checkbox"
                name="preventDup"
                [(ngModel)]="formPreventDuplicates"
                (ngModelChange)="markDirty()"
              />
              <span>Prevent duplicate voucher numbers (Mandatory for GSTR-1)</span>
            </label>
            <label class="mc-vt-toggle">
              <input
                type="checkbox"
                name="effectiveDates"
                [(ngModel)]="formUseEffectiveDates"
                (ngModelChange)="markDirty()"
              />
              <span>Use effective dates for vouchers</span>
            </label>
            <label class="mc-vt-toggle">
              <input
                type="checkbox"
                name="zeroValued"
                [(ngModel)]="formAllowZeroValued"
                (ngModelChange)="markDirty()"
              />
              <span>Allow zero-valued transactions</span>
            </label>
            <label class="mc-vt-toggle">
              <input
                type="checkbox"
                name="optionalDefault"
                [(ngModel)]="formMakeOptionalByDefault"
                (ngModelChange)="markDirty()"
              />
              <span>Make this voucher type as 'Optional' by default</span>
            </label>
            <label class="mc-vt-toggle">
              <input
                type="checkbox"
                name="narrationPerLed"
                [(ngModel)]="formAllowNarrationPerLedger"
                (ngModelChange)="markDirty()"
              />
              <span>Provide narrations for each ledger in voucher</span>
            </label>
            <label class="mc-vt-toggle">
              <input
                type="checkbox"
                name="printAfterSave"
                [(ngModel)]="formPrintAfterSave"
                (ngModelChange)="markDirty()"
              />
              <span>Print voucher after saving</span>
            </label>
            @if (formBaseCategory() === 'STOCK_JOURNAL') {
              <label class="mc-vt-toggle">
                <input
                  type="checkbox"
                  name="mfgJournal"
                  [(ngModel)]="formIsManufacturingJournal"
                  (ngModelChange)="markDirty()"
                />
                <span>Use as a Manufacturing Journal (BoM Consumption &amp; Co-Products)</span>
              </label>
            }
          </div>
        </div>

        <!-- Number Series Configuration (Prefix, Suffix, Zero-Pad, Starting Number, Restart Periodicity) -->
        <div class="mc-vt-subpanel" data-testid="vt-number-series-panel">
          <div class="mc-vt-series-head">
            <span class="mc-vt-subpanel-title">Numbering Series Details (Prefix / Suffix / Zero-Pad)</span>
            <span class="mc-vt-preview-pill" data-testid="vt-series-preview">
              Preview: <mc-code-badge [code]="computedSeriesPreview()" />
            </span>
          </div>

          <div class="mc-vt-grid-3">
            <div>
              <label class="mc-field-label" for="vt-series-name">Series Name</label>
              <input
                id="vt-series-name"
                type="text"
                name="seriesName"
                class="mc-input"
                mcGridCellNav
                [ngModel]="seriesName()"
                (ngModelChange)="seriesName.set($event); markSeriesDirty()"
                placeholder="Default Series"
              />
            </div>
            <div>
              <label class="mc-field-label" for="vt-series-prefix">Prefix</label>
              <input
                id="vt-series-prefix"
                type="text"
                name="seriesPrefix"
                class="mc-input mc-code"
                data-testid="vt-series-prefix"
                mcGridCellNav
                [ngModel]="seriesPrefix()"
                (ngModelChange)="seriesPrefix.set($event); markSeriesDirty()"
                placeholder="INV/25-26/"
              />
            </div>
            <div>
              <label class="mc-field-label" for="vt-series-suffix">Suffix</label>
              <input
                id="vt-series-suffix"
                type="text"
                name="seriesSuffix"
                class="mc-input mc-code"
                data-testid="vt-series-suffix"
                mcGridCellNav
                [ngModel]="seriesSuffix()"
                (ngModelChange)="seriesSuffix.set($event); markSeriesDirty()"
                placeholder="/TN"
              />
            </div>
          </div>

          <div class="mc-vt-grid-4">
            <div>
              <label class="mc-field-label" for="vt-series-start">Starting Number</label>
              <input
                id="vt-series-start"
                type="number"
                min="1"
                name="seriesStart"
                class="mc-input mc-amount"
                data-testid="vt-series-start"
                mcGridCellNav
                [ngModel]="seriesStartingNumber()"
                (ngModelChange)="seriesStartingNumber.set(+$event || 1); markSeriesDirty()"
              />
            </div>
            <div>
              <label class="mc-field-label" for="vt-series-width">Numerical Width</label>
              <input
                id="vt-series-width"
                type="number"
                min="1"
                max="12"
                name="seriesMinWidth"
                class="mc-input mc-amount"
                data-testid="vt-series-width"
                mcGridCellNav
                [ngModel]="seriesMinWidth()"
                (ngModelChange)="seriesMinWidth.set(+$event || 1); markSeriesDirty()"
              />
            </div>
            <div>
              <label class="mc-field-label" for="vt-series-restart">Restart Numbering</label>
              <select
                id="vt-series-restart"
                name="seriesRestart"
                class="mc-select"
                data-testid="vt-series-restart"
                mcGridCellNav
                [ngModel]="seriesRestartPeriodicity()"
                (ngModelChange)="seriesRestartPeriodicity.set($event); markSeriesDirty()"
              >
                <option value="YEARLY">Yearly (Fiscal Year)</option>
                <option value="MONTHLY">Monthly</option>
                <option value="DAILY">Daily</option>
                <option value="NEVER">Never</option>
              </select>
            </div>
            <label class="mc-vt-toggle mc-vt-toggle-bottom">
              <input
                type="checkbox"
                name="seriesZeroPad"
                data-testid="vt-series-zero-pad"
                [ngModel]="seriesPrefillWithZero()"
                (ngModelChange)="seriesPrefillWithZero.set($event); markSeriesDirty()"
              />
              <span>Prefill with Zero</span>
            </label>
          </div>

          @if (editingVoucherType()) {
            <div class="mc-vt-series-actions">
              <button
                type="button"
                class="mc-btn"
                data-testid="vt-save-series-btn"
                [disabled]="savingSeries() || companyContext.quarantined()"
                (click)="saveNumberSeries()"
              >
                Save Number Series
              </button>
            </div>
          }
        </div>

        <div class="mc-vt-footer">
          <div>
            @if (editingVoucherType(); as edVt) {
              <button
                type="button"
                class="mc-btn mc-btn-danger"
                data-testid="delete-vt-btn"
                [disabled]="edVt.isSystemVoucherType || saving() || companyContext.quarantined()"
                (click)="requestDeleteVoucherType()"
              >
                <span class="mc-key-alt">D</span>: Delete
              </button>
            } @else {
              <span class="mc-vt-hint">Enter = Next Field &bull; 24 TallyPrime 7.2 Voucher Categories</span>
            }
          </div>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="accept-vt-btn"
            [disabled]="saving() || companyContext.quarantined()"
            (click)="saveVoucherType()"
          >
            Accept (<span class="mc-key-ctrl">A</span>)
          </button>
        </div>
      </form>

      <!-- Right Directory of 24 Predefined + Custom Voucher Types -->
      <aside class="mc-card mc-vt-list-card" aria-label="Voucher Types Directory">
        <div class="mc-vt-list-head">
          <strong>Voucher Types ({{ filteredVoucherTypes().length }})</strong>
          <input
            type="text"
            class="mc-input"
            [ngModel]="directoryQuery()"
            (ngModelChange)="directoryQuery.set($event)"
            placeholder="Filter voucher types..."
            aria-label="Filter Voucher Types"
          />
        </div>

        <ul class="mc-vt-list">
          @for (vt of filteredVoucherTypes(); track vt.id) {
            <li
              class="mc-vt-row"
              [class.mc-vt-row-active]="editingVoucherType()?.id === vt.id"
              (click)="selectVoucherTypeForAlter(vt)"
            >
              <div class="mc-vt-row-main">
                <span class="mc-vt-row-name">{{ vt.name }}</span>
                <span class="mc-vt-row-sub">
                  {{ vt.baseCategory }} &bull; {{ vt.defaultEntryMode }}
                </span>
              </div>
              <div class="mc-vt-row-badges">
                @if (vt.shortcutKey) {
                  <mc-code-badge [code]="vt.shortcutKey" />
                }
                <mc-code-badge [code]="vt.abbreviation" />
              </div>
            </li>
          } @empty {
            <li class="mc-vt-empty">No voucher types match filter.</li>
          }
        </ul>
      </aside>
    </div>
  `,
  styles: `
    .mc-vt-split {
      display: grid;
      grid-template-columns: minmax(0, 1.55fr) minmax(280px, 0.85fr);
      gap: var(--mc-space-4);
      align-items: start;
    }

    @media (max-width: 1024px) {
      .mc-vt-split {
        grid-template-columns: 1fr;
      }
    }

    .mc-vt-form-card {
      padding: var(--mc-space-4);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-vt-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
      padding-bottom: var(--mc-space-2);
      border-bottom: var(--mc-border-subtle);
      flex-wrap: wrap;
    }

    .mc-vt-title-wrap {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);

      h1 {
        margin: 0;
        font-size: var(--mc-font-size-lg);
      }
    }

    .mc-vt-header-btns {
      display: flex;
      gap: var(--mc-space-2);
    }

    .mc-vt-status {
      padding: var(--mc-space-2) var(--mc-space-3);
      background: var(--mc-color-teal-50);
      border-left: 3px solid var(--mc-color-verdigris-teal);
      color: var(--mc-color-teal-700);
      font-weight: 600;
      font-size: var(--mc-font-size-xs);
    }

    .mc-vt-err {
      padding: var(--mc-space-2);
      background: var(--mc-color-danger-50);
      border-left: 3px solid var(--mc-color-danger-600);
    }

    .mc-vt-confirm-bar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
      padding: var(--mc-space-2) var(--mc-space-3);
      background: #fff5f5;
      border: 1px solid var(--mc-color-danger-600);
      border-radius: var(--mc-radius-xs);
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      color: #8f1d1d;
    }

    .mc-vt-grid-3 {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-vt-grid-4 {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: var(--mc-space-2);
    }

    @media (max-width: 860px) {
      .mc-vt-grid-3,
      .mc-vt-grid-4 {
        grid-template-columns: 1fr;
      }
    }

    .mc-vt-subpanel {
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-sm);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-2);
    }

    .mc-vt-series-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
    }

    .mc-vt-preview-pill {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      color: var(--mc-color-slate-700);
    }

    .mc-vt-subpanel-title {
      font-size: var(--mc-font-size-xs);
      font-weight: 700;
      text-transform: uppercase;
      color: var(--mc-color-slate-700);
    }

    .mc-vt-toggles-grid {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-2);
    }

    .mc-vt-toggle {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      font-weight: 500;
      cursor: pointer;
    }

    .mc-vt-toggle-bottom {
      align-self: end;
      padding-bottom: 0.35rem;
    }

    .mc-vt-series-actions {
      display: flex;
      justify-content: flex-end;
    }

    .mc-vt-footer {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-top: var(--mc-space-2);
      border-top: var(--mc-border-subtle);
    }

    .mc-vt-hint {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-500);
    }

    .mc-vt-list-card {
      overflow: hidden;
      display: flex;
      flex-direction: column;
      max-height: calc(100vh - 160px);
    }

    .mc-vt-list-head {
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border-bottom: var(--mc-border-subtle);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-2);
    }

    .mc-vt-list {
      list-style: none;
      margin: 0;
      padding: 0;
      overflow-y: auto;
    }

    .mc-vt-row {
      padding: 0.45rem 0.75rem;
      border-bottom: 1px solid var(--mc-color-slate-100);
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
      cursor: pointer;
    }

    .mc-vt-row-active {
      background: var(--mc-color-teal-50);
      border-left: 3px solid var(--mc-color-verdigris-teal);
    }

    .mc-vt-row-main {
      display: flex;
      flex-direction: column;
      gap: 2px;
    }

    .mc-vt-row-name {
      font-weight: 600;
    }

    .mc-vt-row-sub {
      font-size: 11px;
      color: var(--mc-color-slate-600);
    }

    .mc-vt-row-badges {
      display: flex;
      gap: 4px;
    }

    .mc-vt-empty {
      padding: var(--mc-space-4);
      text-align: center;
      color: var(--mc-color-slate-500);
    }
  `,
})
export class VoucherTypeWorkbenchComponent implements OnInit {
  protected readonly Boolean = Boolean;

  readonly coaStore = inject(ChartOfAccountsStore);
  readonly companyContext = inject(CompanyContextStore);

  private readonly accountingApi = inject(AccountingMastersService);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);
  private readonly nameInputRef = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  readonly baseCategoryOptions: readonly TypeaheadOption[] = VOUCHER_BASE_CATEGORIES.map((c) => ({
    id: c.code,
    label: c.label,
    secondaryLabel: c.defaultMode,
    codeBadge: c.code,
  }));

  readonly editingVoucherType = signal<VoucherTypeMaster | null>(null);
  readonly saving = signal<boolean>(false);
  readonly savingSeries = signal<boolean>(false);
  readonly confirmDeleteOpen = signal<boolean>(false);
  readonly statusMessage = signal<string | null>(null);
  readonly formError = signal<string | null>(null);
  readonly directoryQuery = signal<string>('');

  formName = '';
  formAbbreviation = 'Sale';
  readonly formBaseCategory = signal<VoucherBaseCategory>('SALES');
  formNumberingMethod: VoucherNumberingMethod = 'AUTOMATIC_RETAIN_NUMBERS';
  formDefaultEntryMode: VoucherEntryMode = 'ITEM_INVOICE';
  formApprovalPolicy: VoucherApprovalPolicy = 'SINGLE_STEP';
  formPreventDuplicates = true;
  formUseEffectiveDates = false;
  formAllowZeroValued = false;
  formMakeOptionalByDefault = false;
  formAllowNarrationPerLedger = false;
  formPrintAfterSave = false;
  formIsManufacturingJournal = false;

  // Number Series State
  readonly activeSeries = signal<NumberSeriesMaster | null>(null);
  readonly seriesDirty = signal<boolean>(false);
  readonly seriesName = signal<string>('Default');
  readonly seriesPrefix = signal<string>('');
  readonly seriesSuffix = signal<string>('');
  readonly seriesStartingNumber = signal<number>(1);
  readonly seriesMinWidth = signal<number>(1);
  readonly seriesPrefillWithZero = signal<boolean>(false);
  readonly seriesRestartPeriodicity = signal<NumberSeriesRestartPeriodicity>('YEARLY');
  readonly serverSeriesPreview = signal<string | null>(null);

  readonly computedSeriesPreview = computed<string>(() => {
    if (!this.seriesDirty() && this.serverSeriesPreview()) {
      return this.serverSeriesPreview()!;
    }
    const start = Math.max(1, Math.trunc(this.seriesStartingNumber() || 1));
    const width = Math.min(12, Math.max(1, Math.trunc(this.seriesMinWidth() || 1)));
    const numPart = this.seriesPrefillWithZero()
      ? String(start).padStart(width, '0')
      : String(start);
    return `${this.seriesPrefix()}${numPart}${this.seriesSuffix()}`;
  });

  readonly filteredVoucherTypes = computed(() => {
    const q = this.directoryQuery().trim().toLowerCase();
    const list = this.coaStore.voucherTypes();
    if (!q) return list;
    return list.filter(
      (v) =>
        v.name.toLowerCase().includes(q) ||
        v.abbreviation.toLowerCase().includes(q) ||
        v.baseCategory.toLowerCase().includes(q),
    );
  });

  async ngOnInit(): Promise<void> {
    const scope = this.embeddedOverlay() ? 'MODAL' : 'SCREEN';
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'screen.accept',
        scope,
        () => {
          void this.saveVoucherType();
        },
        () => !this.editLogModal.isOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          this.requestDeleteVoucherType();
        },
        () =>
          Boolean(this.editingVoucherType() && !this.editingVoucherType()!.isSystemVoucherType) &&
          !this.editLogModal.isOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'audit.editLog',
        scope,
        () => {
          const vt = this.editingVoucherType();
          if (vt) this.openEditLog(vt);
        },
        () => Boolean(this.editingVoucherType()) && !this.editLogModal.isOpen(),
      ),
      this.draftCoordinator.registerAsyncDraftSaver(async () => {
        await this.saveVoucherType();
        return !this.formError();
      }),
    ];

    let initialized = false;
    const qpSub = this.route.queryParamMap.subscribe((qpm) => {
      if (!initialized) return;
      this.applyRouteParams(qpm.get('mode'), qpm.get('id'));
    });

    this.destroyRef.onDestroy(() => {
      qpSub.unsubscribe();
      for (const d of disposers) d();
      this.companyContext.setHasUnsavedDraft(false);
    });

    await this.coaStore.loadVoucherTypes().catch(() => []);
    initialized = true;
    const qpm = this.route.snapshot.queryParamMap;
    this.applyRouteParams(qpm.get('mode'), qpm.get('id'));
  }

  private applyRouteParams(mode: string | null, id: string | null): void {
    const list = this.coaStore.voucherTypes();
    if (id) {
      const found = list.find((v) => v.id === id);
      if (found) {
        this.selectVoucherTypeForAlter(found);
        return;
      }
    }
    if (mode === 'alter' && list.length > 0) {
      this.selectVoucherTypeForAlter(list[0]);
      return;
    }
    this.startCreateVoucherType();
  }

  markDirty(): void {
    this.companyContext.setHasUnsavedDraft(true);
  }

  markSeriesDirty(): void {
    this.seriesDirty.set(true);
    this.markDirty();
  }

  openEditLog(vt: VoucherTypeMaster): void {
    this.editLogModal.open({
      entityType: 'VOUCHER_TYPE',
      entityId: vt.id,
      entityLabel: vt.name,
    });
  }

  onBaseCategorySelected(opt: TypeaheadOption): void {
    const cat = opt.id as VoucherBaseCategory;
    this.formBaseCategory.set(cat);
    const meta = VOUCHER_BASE_CATEGORIES.find((m) => m.code === cat);
    if (meta) {
      this.formDefaultEntryMode = meta.defaultMode;
    }
    this.markDirty();
  }

  private resetNumberSeriesFields(): void {
    this.activeSeries.set(null);
    this.seriesDirty.set(false);
    this.seriesName.set('Default');
    this.seriesPrefix.set('');
    this.seriesSuffix.set('');
    this.seriesStartingNumber.set(1);
    this.seriesMinWidth.set(1);
    this.seriesPrefillWithZero.set(false);
    this.seriesRestartPeriodicity.set('YEARLY');
    this.serverSeriesPreview.set(null);
  }

  startCreateVoucherType(): void {
    this.editingVoucherType.set(null);
    this.confirmDeleteOpen.set(false);
    this.formError.set(null);
    this.formName = '';
    this.formAbbreviation = 'Sale';
    this.formBaseCategory.set('SALES');
    this.formNumberingMethod = 'AUTOMATIC_RETAIN_NUMBERS';
    this.formDefaultEntryMode = 'ITEM_INVOICE';
    this.formApprovalPolicy = 'SINGLE_STEP';
    this.formPreventDuplicates = true;
    this.formUseEffectiveDates = false;
    this.formAllowZeroValued = false;
    this.formMakeOptionalByDefault = false;
    this.formAllowNarrationPerLedger = false;
    this.formPrintAfterSave = false;
    this.formIsManufacturingJournal = false;
    this.resetNumberSeriesFields();
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => {
      this.nameInputRef()?.nativeElement.focus();
    });
  }

  selectVoucherTypeForAlter(vt: VoucherTypeMaster, fetchNumberSeries = true): void {
    this.editingVoucherType.set(vt);
    this.confirmDeleteOpen.set(false);
    this.formError.set(null);
    this.formName = vt.name;
    this.formAbbreviation = vt.abbreviation;
    this.formBaseCategory.set(vt.baseCategory);
    this.formNumberingMethod = vt.numberingMethod;
    this.formDefaultEntryMode = vt.defaultEntryMode;
    this.formApprovalPolicy = vt.approvalPolicy;
    this.formPreventDuplicates = vt.preventDuplicateNumbers;
    this.formUseEffectiveDates = vt.useEffectiveDates;
    this.formAllowZeroValued = vt.allowZeroValuedTransactions;
    this.formMakeOptionalByDefault = vt.makeOptionalByDefault;
    this.formAllowNarrationPerLedger = vt.allowNarrationPerLedger;
    this.formPrintAfterSave = vt.printAfterSave;
    this.formIsManufacturingJournal = vt.isManufacturingJournal;
    this.resetNumberSeriesFields();
    this.companyContext.setHasUnsavedDraft(false);
    if (fetchNumberSeries) {
      void this.loadNumberSeries(vt.id);
    }
  }

  async loadNumberSeries(voucherTypeId: string): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    try {
      const list = await this.accountingApi.listVoucherTypeNumberSeries(cid, voucherTypeId);
      const primary = list[0] ?? null;
      if (primary) {
        this.applyNumberSeries(primary);
      }
    } catch {
      // Optional series not yet configured
    }
  }

  private applyNumberSeries(series: NumberSeriesMaster): void {
    this.activeSeries.set(series);
    this.seriesDirty.set(false);
    this.seriesName.set(series.seriesName || 'Default');
    this.seriesPrefix.set(series.prefix ?? '');
    this.seriesSuffix.set(series.suffix ?? '');
    this.seriesStartingNumber.set(series.startingNumber || 1);
    this.seriesMinWidth.set(series.minWidth || 1);
    this.seriesPrefillWithZero.set(Boolean(series.prefillWithZero));
    this.seriesRestartPeriodicity.set(series.restartPeriodicity ?? 'YEARLY');
    this.serverSeriesPreview.set(series.previewExample ?? null);
  }

  async saveNumberSeries(explicitVoucherTypeId?: string): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    const vtId = explicitVoucherTypeId ?? this.editingVoucherType()?.id;
    if (!cid || !vtId || this.savingSeries()) return;

    this.savingSeries.set(true);
    this.formError.set(null);
    try {
      const existing = this.activeSeries();
      const saved = await this.accountingApi.upsertVoucherTypeNumberSeries(
        cid,
        vtId,
        {
          seriesName: this.seriesName().trim() || 'Default',
          prefix: this.seriesPrefix().trim() || null,
          suffix: this.seriesSuffix().trim() || null,
          startingNumber: Math.max(1, Math.trunc(this.seriesStartingNumber() || 1)),
          minWidth: Math.min(12, Math.max(1, Math.trunc(this.seriesMinWidth() || 1))),
          prefillWithZero: this.seriesPrefillWithZero(),
          restartPeriodicity: this.seriesRestartPeriodicity(),
          versionNo: existing?.versionNo,
        },
        existing?.versionNo,
      );
      this.applyNumberSeries(saved);
      this.statusMessage.set(
        `Saved Number Series (${saved.previewExample || this.computedSeriesPreview()}).`,
      );
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.formError.set(extractApiErrorMessage(err, 'Failed to save Number Series.'));
    } finally {
      this.savingSeries.set(false);
    }
  }

  async saveVoucherType(): Promise<void> {
    if (this.saving()) return;
    this.formError.set(null);
    if (!this.formName.trim() || !this.formAbbreviation.trim()) {
      this.formError.set('Voucher Type Name and Abbreviation are required.');
      return;
    }

    this.saving.set(true);
    const shouldSaveSeries = this.seriesDirty();
    try {
      const parentSys = this.coaStore
        .voucherTypes()
        .find((v) => v.isSystemVoucherType && v.baseCategory === this.formBaseCategory());

      const payload = {
        name: this.formName.trim(),
        abbreviation: this.formAbbreviation.trim(),
        baseCategory: this.formBaseCategory(),
        parentVoucherTypeId: this.editingVoucherType()?.isSystemVoucherType
          ? null
          : (parentSys?.id ?? null),
        defaultEntryMode: this.formDefaultEntryMode,
        numberingMethod: this.formNumberingMethod,
        preventDuplicateNumbers: this.formPreventDuplicates,
        useEffectiveDates: this.formUseEffectiveDates,
        allowZeroValuedTransactions: this.formAllowZeroValued,
        makeOptionalByDefault: this.formMakeOptionalByDefault,
        allowNarrationPerLedger: this.formAllowNarrationPerLedger,
        printAfterSave: this.formPrintAfterSave,
        isManufacturingJournal:
          this.formBaseCategory() === 'STOCK_JOURNAL' ? this.formIsManufacturingJournal : false,
        approvalPolicy: this.formApprovalPolicy,
        active: true,
      };

      const editing = this.editingVoucherType();
      let savedVt: VoucherTypeMaster;
      if (editing) {
        savedVt = await this.coaStore.updateVoucherType(editing.id, payload, editing.versionNo);
        this.selectVoucherTypeForAlter(savedVt, false);
        this.statusMessage.set(`Updated Voucher Type "${savedVt.name}".`);
      } else {
        savedVt = await this.coaStore.createVoucherType(payload);
        this.selectVoucherTypeForAlter(savedVt, false);
        this.statusMessage.set(`Created custom Voucher Type "${savedVt.name}".`);
      }

      if (shouldSaveSeries) {
        await this.saveNumberSeries(savedVt.id);
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.formError.set(extractApiErrorMessage(err, 'Failed to save Voucher Type.'));
    } finally {
      this.saving.set(false);
    }
  }

  requestDeleteVoucherType(): void {
    const ed = this.editingVoucherType();
    if (!ed || ed.isSystemVoucherType || this.saving()) return;
    this.confirmDeleteOpen.set(true);
  }

  async confirmDeleteVoucherType(): Promise<void> {
    const ed = this.editingVoucherType();
    if (!ed || ed.isSystemVoucherType || this.saving()) return;
    this.confirmDeleteOpen.set(false);
    this.saving.set(true);
    this.formError.set(null);
    try {
      await this.coaStore.deleteVoucherType(ed.id, ed.versionNo);
      this.startCreateVoucherType();
      this.statusMessage.set(`Deleted Voucher Type "${ed.name}".`);
    } catch (err: unknown) {
      this.formError.set(extractApiErrorMessage(err, 'Unable to delete Voucher Type.'));
    } finally {
      this.saving.set(false);
    }
  }
}
