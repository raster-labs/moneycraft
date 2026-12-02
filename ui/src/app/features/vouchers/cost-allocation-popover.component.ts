import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChildren,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { ExactDecimal, RUPEE_SYMBOL } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { AmountCellComponent } from '../../shared/components/amount-cell/amount-cell.component';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import {
  TypeaheadOption,
  TypeaheadSelectComponent,
} from '../../shared/components/typeahead-select/typeahead-select.component';
import { ChartOfAccountsStore } from '../masters/chart-of-accounts.store';
import { BalanceSide } from '../masters/masters.models';
import { SecondaryMasterModalService } from '../masters/secondary-master-modal.service';
import { CostAllocationDto } from './vouchers.models';

export interface EditableCostAllocationRow {
  readonly rowId: string;
  costCategoryId: string | null;
  costCategoryName: string;
  costCentreId: string | null;
  costCentreName: string;
  amount: string;
}

export interface CostCategorySummaryRow {
  readonly categoryKey: string;
  readonly categoryId: string | null;
  readonly categoryName: string;
  readonly allocatedWire: string;
  readonly residual: ExactDecimal;
  readonly residualAbsWire: string;
  readonly isBalanced: boolean;
}

@Component({
  selector: 'mc-cost-allocation-popover',
  standalone: true,
  imports: [
    FormsModule,
    IndianCurrencyPipe,
    AmountCellComponent,
    CodeBadgeComponent,
    SemanticIconComponent,
    TypeaheadSelectComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (isOpen()) {
      <div
        class="mc-modal-backdrop mc-submodal-backdrop"
        role="dialog"
        aria-modal="true"
        data-testid="cost-allocation-modal"
        [attr.aria-label]="'Cost Allocations for ' + ledgerName()"
        (keydown)="onDialogKeyDown($event)"
      >
        <div class="mc-modal-dialog mc-cost-dialog" data-mc-nav-container>
          <div class="mc-modal-header">
            <div class="mc-cost-head-left">
              <span>Cost Allocations for: <strong>{{ ledgerName() }}</strong></span>
              <span class="mc-badge mc-badge-jade">
                Up to: {{ targetAmount() | mcIndianCurrency: currencyScale() : true }} {{ targetSide() }}
              </span>
            </div>
            <button type="button" class="mc-submodal-esc-btn" (click)="cancelled.emit()">
              Esc
            </button>
          </div>

          <div class="mc-modal-body mc-cost-body">
            @if (validationError(); as err) {
              <div class="mc-field-error mc-cost-err" role="alert" data-testid="cost-alloc-error">
                {{ err }}
              </div>
            }

            <div class="mc-cost-table-wrap">
              <table class="mc-dense-table" aria-label="Cost Centre Allocation Rows">
                <thead>
                  <tr>
                    <th class="mc-cost-col-cat">Cost Category</th>
                    <th>Name of Cost Centre (<span class="mc-key-alt">C</span> to Create)</th>
                    <th class="mc-cost-col-amt mc-amount">Amount</th>
                    <th class="mc-cost-col-act"></th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of rows(); track row.rowId; let idx = $index) {
                    <tr (focusin)="activeRowIndex.set(idx)" (click)="activeRowIndex.set(idx)">
                      <td>
                        <select
                          class="mc-select"
                          [attr.data-testid]="'cost-category-sel-' + idx"
                          [ngModel]="row.costCategoryId ?? ''"
                          (ngModelChange)="onCategoryChange(idx, $event)"
                          aria-label="Cost Category"
                        >
                          @for (cat of costCategoryOptions(); track cat.id) {
                            <option [value]="cat.id">{{ cat.name }}</option>
                          }
                        </select>
                      </td>
                      <td>
                        <mc-typeahead-select
                          #centreSelect
                          [inputId]="'cost-centre-sel-' + idx"
                          listTitle="List of Cost Centres"
                          [options]="costCentreOptionsForCategory(row.costCategoryId)"
                          [selectedId]="row.costCentreId"
                          [allowInlineCreate]="true"
                          [allowEmptyOnEnter]="summary().isBalanced && !row.costCentreId"
                          (optionSelected)="onCentreSelected(idx, $event)"
                          (emptyConfirmed)="commitAllocations()"
                          (createRequested)="openInlineCostCentreCreate(idx, $event)"
                          (alterRequested)="openInlineCostCentreAlter(idx, $event)"
                        />
                      </td>
                      <td>
                        <mc-amount-cell
                          [inputId]="'cost-amt-' + idx"
                          [scale]="currencyScale()"
                          [currencySymbol]="currencySymbol()"
                          [advanceFocusOnEnter]="false"
                          [ngModel]="row.amount"
                          (ngModelChange)="onRowAmountChange(idx, $event)"
                          (enterPressed)="onRowAmountEnter(idx, $event)"
                        />
                      </td>
                      <td>
                        @if (rows().length > 1) {
                          <button
                            type="button"
                            class="mc-btn mc-cost-del-btn"
                            [attr.data-testid]="'cost-del-row-' + idx"
                            (click)="removeRow(idx)"
                          >
                            &times;
                          </button>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>

            @if (summary().categoryBreakdowns.length > 1) {
              <div class="mc-cost-cat-pills" data-testid="cost-category-breakdowns">
                @for (cb of summary().categoryBreakdowns; track cb.categoryKey) {
                  <span
                    class="mc-badge"
                    [class.mc-badge-jade]="cb.isBalanced"
                    [class.mc-cost-unbalanced-pill]="!cb.isBalanced"
                  >
                    {{ cb.categoryName }}:
                    <span class="mc-amount">
                      {{ cb.allocatedWire | mcIndianCurrency: currencyScale() : true }}
                    </span>
                    @if (!cb.isBalanced) {
                      (Diff: {{ cb.residualAbsWire }})
                    }
                  </span>
                }
              </div>
            }
          </div>

          <div class="mc-modal-footer mc-cost-footer">
            <div class="mc-cost-totals">
              <span>
                Allocated:
                <strong class="mc-amount" data-testid="cost-allocated-total">
                  {{ summary().allocatedWire | mcIndianCurrency: currencyScale() : true }}
                </strong>
              </span>
              <span>
                Remaining:
                <strong
                  class="mc-amount"
                  [class.mc-cost-unbalanced]="!summary().isBalanced"
                >
                  {{ summary().residualAbsWire | mcIndianCurrency: currencyScale() : true }}
                </strong>
              </span>
              <button type="button" class="mc-btn" (click)="addRow()">+ Add Row</button>
            </div>

            <div class="mc-cost-actions">
              <span class="mc-cost-hint"><mc-code-badge code="Ctrl+A" /> = Accept</span>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="cancelled.emit()"
              >
                <mc-icon name="close" [size]="16" />
                <span>Cancel</span>
                @if (actionHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="cost-accept-btn"
                (click)="commitAllocations()"
              >
                <mc-icon name="save-document" [size]="16" />
                <span>Save (<span class="mc-key-ctrl">A</span>)</span>
                @if (actionHint('ledger.save', 'S/s'); as sHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
                }
              </button>
            </div>
          </div>
        </div>
      </div>
    }
  `,
  styles: `
    .mc-submodal-backdrop {
      z-index: var(--mc-z-modal);
    }

    .mc-cost-dialog {
      width: min(760px, 95vw);
    }

    .mc-cost-col-cat {
      width: 210px;
    }

    .mc-cost-cat-pills {
      display: flex;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
    }

    .mc-cost-unbalanced-pill {
      background: #fee2e2;
      color: #991b1b;
      border: 1px solid #fecaca;
    }

    .mc-cost-head-left {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      flex-wrap: wrap;
    }

    .mc-submodal-esc-btn {
      background: rgba(255, 255, 255, 0.14);
      border: 1px solid rgba(255, 255, 255, 0.3);
      color: var(--mc-color-surface);
      border-radius: var(--mc-radius-xs);
      padding: 0.1rem 0.5rem;
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      cursor: pointer;
    }

    .mc-cost-body {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
      max-height: 64vh;
      overflow-y: auto;
    }

    .mc-cost-err {
      padding: var(--mc-space-2);
      background: #fef2f2;
      border: 1px solid var(--mc-color-danger-600);
      border-radius: var(--mc-radius-xs);
    }

    .mc-cost-table-wrap {
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      overflow: visible;
    }

    .mc-cost-col-amt {
      width: 180px;
    }

    .mc-cost-col-act {
      width: 36px;
    }

    .mc-cost-del-btn {
      padding: 0 0.4rem;
      font-weight: 700;
      color: var(--mc-color-danger-600);
    }

    .mc-cost-footer {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-3);
      flex-wrap: wrap;
    }

    .mc-cost-totals {
      display: flex;
      align-items: center;
      gap: var(--mc-space-3);
      font-size: var(--mc-font-size-xs);
      font-weight: 500;
    }

    .mc-cost-unbalanced {
      color: var(--mc-color-danger-600);
    }

    .mc-cost-actions {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-cost-hint {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      font-weight: 500;
    }
  `,
})
export class CostAllocationPopoverComponent {
  private readonly coaStore = inject(ChartOfAccountsStore);
  private readonly secondaryModal = inject(SecondaryMasterModalService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly isOpen = input.required<boolean>();
  readonly ledgerName = input.required<string>();
  readonly targetAmount = input.required<string>();
  readonly targetSide = input.required<BalanceSide>();
  readonly currencyScale = input<number>(2);
  readonly currencySymbol = input<string>(RUPEE_SYMBOL);
  readonly initialAllocations = input<readonly CostAllocationDto[]>([]);

  readonly allocationsCommitted = output<readonly CostAllocationDto[]>();
  readonly cancelled = output<void>();

  private readonly centreSelectRefs = viewChildren<TypeaheadSelectComponent>('centreSelect');

  readonly rows = signal<readonly EditableCostAllocationRow[]>([]);
  readonly activeRowIndex = signal<number>(0);
  readonly validationError = signal<string | null>(null);

  private rowCounter = 1;
  private wasOpen = false;
  private modalHandle: ActiveModalContextHandle | null = null;

  actionHint(commandId: string, pairSpec: 'S/s' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'ledger.create',
      commandId,
      asciiPair(pairSpec),
    );
  }

  readonly costCategoryOptions = computed<readonly { readonly id: string; readonly name: string }[]>(
    () => {
      const fromStore = this.coaStore.costCategories();
      if (fromStore.length > 0) {
        return fromStore.map((c) => ({ id: c.id, name: c.name }));
      }
      const map = new Map<string, string>();
      for (const cc of this.coaStore.costCentres()) {
        const cid = cc.costCategoryId ?? '__PRIMARY__';
        if (!map.has(cid)) {
          map.set(cid, cc.costCategoryName ?? cc.categoryName ?? 'Primary Cost Category');
        }
      }
      if (map.size === 0) {
        map.set('__PRIMARY__', 'Primary Cost Category');
      }
      return Array.from(map.entries()).map(([id, name]) => ({ id, name }));
    },
  );

  readonly costCentreOptions = computed<readonly TypeaheadOption[]>(() =>
    this.coaStore.costCentres().map((cc) => ({
      id: cc.id,
      label: cc.name,
      secondaryLabel: cc.costCategoryName ?? cc.categoryName ?? 'Primary Cost Category',
      codeBadge: cc.aliasCode ?? undefined,
    })),
  );

  costCentreOptionsForCategory(categoryId: string | null): readonly TypeaheadOption[] {
    const all = this.coaStore.costCentres();
    if (!categoryId || categoryId === '__PRIMARY__') {
      const primary = all.filter(
        (cc) => !cc.costCategoryId || cc.costCategoryId === '__PRIMARY__',
      );
      const list = primary.length > 0 ? primary : all;
      return list.map((cc) => ({
        id: cc.id,
        label: cc.name,
        secondaryLabel: cc.costCategoryName ?? cc.categoryName ?? 'Primary Cost Category',
        codeBadge: cc.aliasCode ?? undefined,
      }));
    }
    const filtered = all.filter((cc) => cc.costCategoryId === categoryId);
    return filtered.map((cc) => ({
      id: cc.id,
      label: cc.name,
      secondaryLabel: cc.costCategoryName ?? cc.categoryName ?? 'Cost Category',
      codeBadge: cc.aliasCode ?? undefined,
    }));
  }

  private resolveCategoryName(categoryId: string | null): string {
    if (!categoryId) return 'Primary Cost Category';
    const opt = this.costCategoryOptions().find((c) => c.id === categoryId);
    return opt?.name ?? 'Primary Cost Category';
  }

  readonly summary = computed(() => {
    const scale = this.currencyScale();
    const target =
      ExactDecimal.tryParse(this.targetAmount(), scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
    const byCat = new Map<
      string,
      { categoryId: string | null; categoryName: string; allocated: ExactDecimal }
    >();

    for (const r of this.rows()) {
      if (!r.costCentreId) continue;
      const key = r.costCategoryId ?? '__PRIMARY__';
      const amt = ExactDecimal.tryParse(r.amount, scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
      const existing = byCat.get(key) ?? {
        categoryId: r.costCategoryId,
        categoryName: r.costCategoryName || this.resolveCategoryName(r.costCategoryId),
        allocated: ExactDecimal.zero(scale),
      };
      byCat.set(key, {
        ...existing,
        allocated: existing.allocated.add(amt),
      });
    }

    const categoryBreakdowns: CostCategorySummaryRow[] = Array.from(byCat.entries()).map(
      ([categoryKey, entry]) => {
        const residual = target.sub(entry.allocated);
        return {
          categoryKey,
          categoryId: entry.categoryId,
          categoryName: entry.categoryName,
          allocatedWire: entry.allocated.toWireString(scale),
          residual,
          residualAbsWire: residual.abs().toWireString(scale),
          isBalanced: residual.isZero() && target.isPositive(),
        };
      },
    );

    const activeRow = this.rows()[this.activeRowIndex()] ?? this.rows()[this.rows().length - 1];
    const activeCatKey = activeRow?.costCategoryId ?? '__PRIMARY__';
    const activeBreakdown =
      categoryBreakdowns.find((b) => b.categoryKey === activeCatKey) ??
      categoryBreakdowns.find((b) => !b.isBalanced) ??
      categoryBreakdowns[0];

    const allocated = activeBreakdown
      ? (ExactDecimal.tryParse(activeBreakdown.allocatedWire, scale, 'HALF_UP') ??
          ExactDecimal.zero(scale))
      : ExactDecimal.zero(scale);
    const residual = activeBreakdown ? activeBreakdown.residual : target;
    const isBalanced =
      categoryBreakdowns.length > 0 &&
      target.isPositive() &&
      categoryBreakdowns.every((b) => b.isBalanced);

    return {
      target,
      allocated,
      residual,
      allocatedWire: allocated.toWireString(scale),
      residualAbsWire: residual.abs().toWireString(scale),
      isBalanced,
      categoryBreakdowns,
    };
  });

  private residualForCategory(categoryId: string | null): ExactDecimal {
    const scale = this.currencyScale();
    const target =
      ExactDecimal.tryParse(this.targetAmount(), scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
    const key = categoryId ?? '__PRIMARY__';
    let allocated = ExactDecimal.zero(scale);
    for (const r of this.rows()) {
      if (!r.costCentreId) continue;
      if ((r.costCategoryId ?? '__PRIMARY__') !== key) continue;
      const amt = ExactDecimal.tryParse(r.amount, scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
      allocated = allocated.add(amt);
    }
    return target.sub(allocated);
  }

  constructor() {
    const disposeAccept = this.shortcutRegistry.bindHandler(
      'screen.accept',
      'MODAL',
      () => {
        this.commitAllocations();
      },
      () => this.isOpen() && !this.secondaryModal.isOpen(),
    );
    const disposeEsc = this.shortcutRegistry.bindHandler(
      'nav.escape',
      'MODAL',
      () => {
        this.cancelled.emit();
      },
      () => this.isOpen() && !this.secondaryModal.isOpen(),
    );
    const disposeDelRow = this.shortcutRegistry.bindHandler(
      'voucher.deleteRow',
      'MODAL',
      () => {
        if (this.rows().length <= 1) return false;
        const idx = Math.min(Math.max(0, this.activeRowIndex()), this.rows().length - 1);
        this.removeRow(idx);
        return true;
      },
      () => this.isOpen() && !this.secondaryModal.isOpen(),
    );
    this.destroyRef.onDestroy(() => {
      disposeAccept();
      disposeEsc();
      disposeDelRow();
      this.releaseModal();
    });

    effect(() => {
      const open = this.isOpen();
      if (open && !this.wasOpen) {
        this.wasOpen = true;
        this.validationError.set(null);
        this.releaseModal();
        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'ledger.create',
              locale: 'en-GB',
              commandId: 'ledger.save',
              label: 'Save',
              letterPair: asciiPair('S/s'),
              permissionRef: 'voucher.create',
              effect: 'Commit cost centre allocations.',
              normalActivation: () => this.commitAllocations(),
              iconSemanticId: 'mc.icon.save-document',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'ledger.create',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Cancel',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close cost allocation popover.',
              normalActivation: () => this.cancelled.emit(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
        void this.initializeModal();
      } else if (!open && this.wasOpen) {
        this.wasOpen = false;
        this.releaseModal();
      }
    });
  }

  private releaseModal(): void {
    if (this.modalHandle) {
      this.modalHandle.close();
      this.modalHandle = null;
    }
  }

  private async initializeModal(): Promise<void> {
    if (this.coaStore.costCentres().length === 0) {
      await this.coaStore.loadCostCentresAndCategories().catch(() => undefined);
    }

    const scale = this.currencyScale();
    const targetWire = (
      ExactDecimal.tryParse(this.targetAmount(), scale, 'HALF_UP') ?? ExactDecimal.zero(scale)
    ).toWireString(scale);
    const existing = this.initialAllocations();

    if (existing.length > 0) {
      this.rows.set(
        existing.map((a, idx) => {
          const matched = this.coaStore.costCentres().find((c) => c.id === a.costCentreId);
          const catId = a.costCategoryId ?? matched?.costCategoryId ?? this.costCategoryOptions()[0]?.id ?? null;
          return {
            rowId: `cost-row-${this.rowCounter++}`,
            costCategoryId: catId,
            costCategoryName:
              a.costCategoryName ?? matched?.costCategoryName ?? this.resolveCategoryName(catId),
            costCentreId: a.costCentreId,
            costCentreName: a.costCentreName ?? matched?.name ?? '',
            amount: existing.length === 1 && idx === 0 ? targetWire : a.amount,
          };
        }),
      );
    } else {
      const firstCc = this.coaStore.costCentres()[0] ?? null;
      const defaultCatId =
        firstCc?.costCategoryId ?? this.costCategoryOptions()[0]?.id ?? null;
      this.rows.set([
        {
          rowId: `cost-row-${this.rowCounter++}`,
          costCategoryId: defaultCatId,
          costCategoryName: this.resolveCategoryName(defaultCatId),
          costCentreId: firstCc?.id ?? null,
          costCentreName: firstCc?.name ?? '',
          amount: targetWire,
        },
      ]);
    }
    this.activeRowIndex.set(0);

    queueMicrotask(() => {
      this.centreSelectRefs()[0]?.focusInput();
    });
  }

  onDialogKeyDown(event: KeyboardEvent): void {
    if (event.key === 'Escape' && !this.secondaryModal.isOpen()) {
      event.preventDefault();
      event.stopPropagation();
      this.cancelled.emit();
    }
  }

  onCategoryChange(idx: number, nextCatIdRaw: string): void {
    this.validationError.set(null);
    const nextCatId = nextCatIdRaw || null;
    const nextCatName = this.resolveCategoryName(nextCatId);
    const scale = this.currencyScale();
    const row = this.rows()[idx];
    if (!row) return;

    const currentCc = row.costCentreId
      ? this.coaStore.costCentres().find((c) => c.id === row.costCentreId)
      : null;
    const centreValidInCategory =
      currentCc && (!nextCatId || nextCatId === '__PRIMARY__' || currentCc.costCategoryId === nextCatId);

    // Compute remaining residual for the newly chosen category excluding this row
    const target =
      ExactDecimal.tryParse(this.targetAmount(), scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
    let allocatedInNext = ExactDecimal.zero(scale);
    this.rows().forEach((r, i) => {
      if (i === idx || !r.costCentreId) return;
      if ((r.costCategoryId ?? '__PRIMARY__') === (nextCatId ?? '__PRIMARY__')) {
        const amt = ExactDecimal.tryParse(r.amount, scale, 'HALF_UP') ?? ExactDecimal.zero(scale);
        allocatedInNext = allocatedInNext.add(amt);
      }
    });
    const nextRem = target.sub(allocatedInNext);
    const suggestedAmt = nextRem.isPositive()
      ? nextRem.toWireString(scale)
      : row.amount;

    this.rows.set(
      this.rows().map((r, i) =>
        i === idx
          ? {
              ...r,
              costCategoryId: nextCatId,
              costCategoryName: nextCatName,
              costCentreId: centreValidInCategory ? r.costCentreId : null,
              costCentreName: centreValidInCategory ? r.costCentreName : '',
              amount: centreValidInCategory ? r.amount : suggestedAmt,
            }
          : r,
      ),
    );
  }

  onCentreSelected(idx: number, opt: TypeaheadOption): void {
    this.validationError.set(null);
    const cc = this.coaStore.costCentres().find((c) => c.id === opt.id);
    this.rows.set(
      this.rows().map((r, i) => {
        if (i !== idx) return r;
        const catId = cc?.costCategoryId ?? r.costCategoryId ?? this.costCategoryOptions()[0]?.id ?? null;
        return {
          ...r,
          costCategoryId: catId,
          costCategoryName: cc?.costCategoryName ?? this.resolveCategoryName(catId),
          costCentreId: opt.id,
          costCentreName: opt.label,
        };
      }),
    );
  }

  openInlineCostCentreCreate(idx: number, seedName: string): void {
    const rowCatId = this.rows()[idx]?.costCategoryId ?? this.coaStore.costCategories()[0]?.id ?? null;
    void this.secondaryModal.open({
      kind: 'COST_CENTRE',
      initialName: seedName,
      defaultCostCategoryId: rowCatId === '__PRIMARY__' ? null : rowCatId,
      onCreated: (created) => {
        this.onCentreSelected(idx, { id: created.id, label: created.name });
      },
    });
  }

  openInlineCostCentreAlter(idx: number, opt: TypeaheadOption): void {
    void this.secondaryModal.openAlter('COST_CENTRE', opt.id, (saved) => {
      this.onCentreSelected(idx, { id: saved.id, label: saved.name });
    });
  }

  onRowAmountChange(idx: number, amountWire: string): void {
    this.validationError.set(null);
    this.rows.set(this.rows().map((r, i) => (i === idx ? { ...r, amount: amountWire } : r)));
  }

  onRowAmountEnter(idx: number, amountWire: string): void {
    this.onRowAmountChange(idx, amountWire);
    const row = this.rows()[idx];
    const rowCatId = row?.costCategoryId ?? this.costCategoryOptions()[0]?.id ?? null;
    const catResidual = this.residualForCategory(rowCatId);
    const sum = this.summary();

    if (sum.isBalanced) {
      this.commitAllocations();
      return;
    }

    if (catResidual.isPositive() && idx === this.rows().length - 1) {
      const nextIdx = this.rows().length;
      this.rows.set([
        ...this.rows(),
        {
          rowId: `cost-row-${this.rowCounter++}`,
          costCategoryId: rowCatId,
          costCategoryName: this.resolveCategoryName(rowCatId),
          costCentreId: null,
          costCentreName: '',
          amount: catResidual.toWireString(this.currencyScale()),
        },
      ]);
      this.activeRowIndex.set(nextIdx);
      queueMicrotask(() => {
        this.centreSelectRefs()[nextIdx]?.focusInput();
      });
    }
  }

  addRow(categoryId?: string | null): void {
    const scale = this.currencyScale();
    const lastRow = this.rows()[this.rows().length - 1];
    const chosenCatId =
      categoryId !== undefined
        ? categoryId
        : (lastRow?.costCategoryId ?? this.costCategoryOptions()[0]?.id ?? null);
    const catRem = this.residualForCategory(chosenCatId);
    const targetWire = (
      ExactDecimal.tryParse(this.targetAmount(), scale, 'HALF_UP') ?? ExactDecimal.zero(scale)
    ).toWireString(scale);
    const nextIdx = this.rows().length;
    this.rows.set([
      ...this.rows(),
      {
        rowId: `cost-row-${this.rowCounter++}`,
        costCategoryId: chosenCatId,
        costCategoryName: this.resolveCategoryName(chosenCatId),
        costCentreId: null,
        costCentreName: '',
        amount: catRem.isPositive()
          ? catRem.toWireString(scale)
          : categoryId !== undefined
            ? targetWire
            : ExactDecimal.zero(scale).toWireString(scale),
      },
    ]);
    this.activeRowIndex.set(nextIdx);
  }

  removeRow(idx: number): void {
    if (this.rows().length <= 1) return;
    this.rows.set(this.rows().filter((_, i) => i !== idx));
    if (this.activeRowIndex() >= this.rows().length) {
      this.activeRowIndex.set(Math.max(0, this.rows().length - 1));
    }
  }

  commitAllocations(): void {
    this.validationError.set(null);
    const scale = this.currencyScale();
    const activeRows = this.rows().filter((r) => {
      const dec = ExactDecimal.tryParse(r.amount, scale, 'HALF_UP');
      return Boolean(r.costCentreId && dec && dec.isPositive());
    });

    if (activeRows.length === 0) {
      this.validationError.set('Select at least one Cost Centre with a positive allocation amount.');
      return;
    }

    const seenCentresByCategory = new Set<string>();
    for (const r of activeRows) {
      const catKey = (r.costCategoryId ?? '__PRIMARY__').trim().toLowerCase();
      const centreKey = (r.costCentreId ?? r.costCentreName).trim().toLowerCase();
      const key = `${catKey}::${centreKey}`;
      if (seenCentresByCategory.has(key)) {
        this.validationError.set('Name of Cost Centre is duplicate in Cost Allocation.');
        return;
      }
      seenCentresByCategory.add(key);
    }

    const sum = this.summary();
    const unbalancedCat = sum.categoryBreakdowns.find((b) => !b.isBalanced);
    if (!sum.isBalanced || unbalancedCat) {
      const catLabel = unbalancedCat ? ` in category "${unbalancedCat.categoryName}"` : '';
      const diffWire = unbalancedCat ? unbalancedCat.residualAbsWire : sum.residualAbsWire;
      this.validationError.set(
        `Cost allocations${catLabel} must equal 100% of line amount (${sum.target.toWireString(scale)}). Remaining difference: ${diffWire}.`,
      );
      return;
    }

    const committed: CostAllocationDto[] = activeRows.map((r) => ({
      costCategoryId: r.costCategoryId === '__PRIMARY__' ? null : r.costCategoryId,
      costCategoryName: r.costCategoryName || this.resolveCategoryName(r.costCategoryId),
      costCentreId: r.costCentreId!,
      costCentreName: r.costCentreName,
      side: this.targetSide(),
      amount: ExactDecimal.parse(r.amount, scale, 'HALF_UP').toWireString(scale),
    }));

    this.allocationsCommitted.emit(committed);
  }
}
