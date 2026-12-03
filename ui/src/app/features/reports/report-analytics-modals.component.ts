import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import {
  AutoColumnInterval,
  ComparativeColumnSpec,
  ReportBasisSettings,
  SwitchTargetOption,
} from './report-analytics.models';
import { AgeingByMode, BalanceSheetFormat, ReportRoundingScale } from './reports.models';

/**
 * 1. Unified `report.basisOfValues` Modal (`Ctrl+B`) — admitted context & commands.
 */
@Component({
  selector: 'mc-basis-of-values-modal',
  standalone: true,
  imports: [FormsModule, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (open()) {
      <div
        class="mc-modal-backdrop"
        role="dialog"
        aria-modal="true"
        aria-label="Basis of Values"
        data-testid="basis-of-values-modal"
        (keydown.escape)="onClose()"
      >
        <form class="mc-modal-dialog mc-rba-dialog" (ngSubmit)="onApply()">
          <div class="mc-modal-header">
            <span>Basis of Values (Ctrl+B) — {{ reportTitle() }}</span>
            <button type="button" class="mc-btn mc-btn-secondary" (click)="onClose()">
              <mc-icon name="close" [size]="16" />
              <span>Close</span>
              @if (hint('editor.close', 'C/c'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
          <div class="mc-modal-body mc-rba-fields">
            <label class="mc-rba-toggle">
              <input
                type="checkbox"
                name="includeOptional"
                data-testid="basis-include-optional-cb"
                [(ngModel)]="draftOptional"
              />
              <span>Include Optional Vouchers (Ctrl+L Proforma / Tentative)</span>
            </label>
            <label class="mc-rba-toggle">
              <input
                type="checkbox"
                name="includePostDated"
                data-testid="basis-include-postdated-cb"
                [(ngModel)]="draftPostDated"
              />
              <span>Include Post-Dated Vouchers (Alt+T)</span>
            </label>
            <label class="mc-rba-field">
              <span>Rounding / Scale Factor</span>
              <select
                name="roundingScale"
                class="mc-select"
                data-testid="basis-rounding-scale-select"
                [(ngModel)]="draftScale"
              >
                <option value="UNITS">Units (Actual INR)</option>
                <option value="HUNDREDS">Hundreds</option>
                <option value="THOUSANDS">Thousands</option>
                <option value="LAKHS">Lakhs</option>
                <option value="CRORES">Crores</option>
              </select>
            </label>
            @if (showFormatOption()) {
              <label class="mc-rba-field">
                <span>Statement Layout (Ctrl+H)</span>
                <select
                  name="format"
                  class="mc-select"
                  data-testid="basis-format-select"
                  [(ngModel)]="draftFormat"
                >
                  <option value="HORIZONTAL">Horizontal T-Format</option>
                  <option value="VERTICAL">Vertical Statement</option>
                </select>
              </label>
            }
            @if (showTbColumnOptions()) {
              <label class="mc-rba-toggle">
                <input
                  type="checkbox"
                  name="showOpening"
                  data-testid="basis-show-opening-cb"
                  [(ngModel)]="draftShowOpening"
                />
                <span>Show Opening Balances (Dr / Cr)</span>
              </label>
              <label class="mc-rba-toggle">
                <input
                  type="checkbox"
                  name="showTransactions"
                  data-testid="basis-show-transactions-cb"
                  [(ngModel)]="draftShowTransactions"
                />
                <span>Show Period Transactions (Dr / Cr)</span>
              </label>
            }
            @if (showPercentagesOption()) {
              <label class="mc-rba-toggle">
                <input
                  type="checkbox"
                  name="showPercentages"
                  data-testid="basis-show-percentages-cb"
                  [(ngModel)]="draftShowPercentages"
                />
                <span>Show Percentages (% of Net Sales) — F7</span>
              </label>
            }
          </div>
          <div class="mc-modal-footer mc-rba-footer">
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="basis-reset-btn"
              (click)="onReset()"
            >
              <mc-icon name="clear-filter" [size]="16" />
              <span>Reset Defaults</span>
              @if (hint('report.clearFilters', 'R/r'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
            <button
              type="submit"
              class="mc-btn mc-btn-primary"
              data-testid="basis-apply-btn"
            >
              <mc-icon name="filter" [size]="16" />
              <span>Apply</span>
              @if (hint('report.applyFilters', 'A/a'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
        </form>
      </div>
    }
  `,
  styles: `
    .mc-rba-dialog {
      width: min(470px, 94vw);
    }
    .mc-rba-fields {
      display: flex;
      flex-direction: column;
      gap: 0.65rem;
    }
    .mc-rba-field {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      font-size: 0.8rem;
      font-weight: 600;
    }
    .mc-rba-toggle {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      font-size: 0.82rem;
      font-weight: 500;
      cursor: pointer;
    }
    .mc-rba-footer {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
    }
  `,
})
export class BasisOfValuesModalComponent {
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly open = input<boolean>(false);
  readonly reportTitle = input<string>('Financial Statement');
  readonly settings = input.required<ReportBasisSettings>();
  readonly showFormatOption = input<boolean>(false);
  readonly showTbColumnOptions = input<boolean>(false);
  readonly showPercentagesOption = input<boolean>(false);

  readonly applied = output<ReportBasisSettings>();
  readonly closed = output<void>();

  draftOptional = false;
  draftPostDated = false;
  draftScale: ReportRoundingScale = 'UNITS';
  draftFormat: BalanceSheetFormat = 'HORIZONTAL';
  draftShowOpening = false;
  draftShowTransactions = false;
  draftShowPercentages = false;

  private modalHandle: ActiveModalContextHandle | null = null;

  constructor() {
    effect(() => {
      const isOpen = this.open();
      this.modalHandle?.close();
      this.modalHandle = null;
      if (isOpen) {
        const s = this.settings();
        this.draftOptional = s.includeOptional;
        this.draftPostDated = s.includePostDated;
        this.draftScale = s.roundingScale === 'ACTUAL' ? 'UNITS' : s.roundingScale;
        this.draftFormat = s.format ?? 'HORIZONTAL';
        this.draftShowOpening = Boolean(s.showOpening);
        this.draftShowTransactions = Boolean(s.showTransactions);
        this.draftShowPercentages = Boolean(s.showPercentages);

        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'report.basisOfValues',
              locale: 'en-GB',
              commandId: 'report.applyFilters',
              label: 'Apply',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Apply Basis of Values and refresh report.',
              normalActivation: () => this.onApply(),
              iconSemanticId: 'mc.icon.filter',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'report.basisOfValues',
              locale: 'en-GB',
              commandId: 'report.clearFilters',
              label: 'Reset Defaults',
              letterPair: asciiPair('R/r'),
              permissionRef: 'report.read',
              effect: 'Reset Basis of Values to defaults.',
              normalActivation: () => this.onReset(),
              iconSemanticId: 'mc.icon.clear-filter',
              stateTokenRole: 'action.secondary',
            },
            {
              contextId: 'report.basisOfValues',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close Basis of Values dialog.',
              normalActivation: () => this.onClose(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      }
    });

    this.destroyRef.onDestroy(() => {
      this.modalHandle?.close();
    });
  }

  hint(commandId: string, pair: 'A/a' | 'R/r' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'report.basisOfValues',
      commandId,
      asciiPair(pair),
    );
  }

  onReset(): void {
    this.draftOptional = false;
    this.draftPostDated = false;
    this.draftScale = 'UNITS';
    this.draftFormat = 'HORIZONTAL';
    this.draftShowOpening = false;
    this.draftShowTransactions = false;
    this.draftShowPercentages = false;
  }

  onApply(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.applied.emit({
      includeOptional: this.draftOptional,
      includePostDated: this.draftPostDated,
      roundingScale: this.draftScale,
      format: this.draftFormat,
      showOpening: this.draftShowOpening,
      showTransactions: this.draftShowTransactions,
      showPercentages: this.draftShowPercentages,
    });
  }

  onClose(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.closed.emit();
  }
}

/**
 * 2. Live Comparative Period Column Modal (`Alt+C` New / `Alt+A` Alter) — `report.addColumn`.
 */
@Component({
  selector: 'mc-comparative-column-modal',
  standalone: true,
  imports: [FormsModule, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (open()) {
      <div
        class="mc-modal-backdrop"
        role="dialog"
        aria-modal="true"
        aria-label="Comparative Period Column"
        data-testid="comparative-column-modal"
        (keydown.escape)="onClose()"
      >
        <form class="mc-modal-dialog mc-cc-dialog" (ngSubmit)="onApply()">
          <div class="mc-modal-header">
            <span>
              {{ mode() === 'ALTER' ? 'Alter Comparative Column (Alt+A)' : 'New Comparative Column (Alt+C)' }}
            </span>
            <button type="button" class="mc-btn mc-btn-secondary" (click)="onClose()">
              <mc-icon name="close" [size]="16" />
              <span>Close</span>
              @if (hint('editor.close', 'C/c'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
          <div class="mc-modal-body mc-cc-fields">
            <label class="mc-cc-field">
              <span>Column Label</span>
              <input
                type="text"
                name="colLabel"
                class="mc-input"
                data-testid="comp-col-label-input"
                [(ngModel)]="draftLabel"
                placeholder="e.g., Q1 FY25-26 / Prior FY"
                required
              />
            </label>
            @if (asOfOnly()) {
              <label class="mc-cc-field">
                <span>As at Date</span>
                <input
                  type="date"
                  name="colAsOf"
                  class="mc-input"
                  data-testid="comp-col-asof-input"
                  [(ngModel)]="draftAsOf"
                  required
                />
              </label>
            } @else {
              <div class="mc-cc-row">
                <label class="mc-cc-field">
                  <span>From Date</span>
                  <input
                    type="date"
                    name="colFrom"
                    class="mc-input"
                    data-testid="comp-col-from-input"
                    [(ngModel)]="draftFrom"
                    required
                  />
                </label>
                <label class="mc-cc-field">
                  <span>To Date</span>
                  <input
                    type="date"
                    name="colTo"
                    class="mc-input"
                    data-testid="comp-col-to-input"
                    [(ngModel)]="draftTo"
                    required
                  />
                </label>
              </div>
            }
            <label class="mc-cc-toggle">
              <input type="checkbox" name="colOpt" [(ngModel)]="draftOptional" />
              <span>Include Optional Vouchers in Column</span>
            </label>
            <label class="mc-cc-toggle">
              <input type="checkbox" name="colPd" [(ngModel)]="draftPostDated" />
              <span>Include Post-Dated Vouchers in Column</span>
            </label>
          </div>
          <div class="mc-modal-footer mc-cc-footer">
            <button type="button" class="mc-btn mc-btn-secondary" (click)="onClose()">
              Cancel (Esc)
            </button>
            <button
              type="submit"
              class="mc-btn mc-btn-primary"
              data-testid="comp-col-apply-btn"
            >
              <mc-icon name="calendar" [size]="16" />
              <span>{{ mode() === 'ALTER' ? 'Update Column' : 'Fetch & Add Column' }}</span>
              @if (hint('screen.accept', 'A/a'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
        </form>
      </div>
    }
  `,
  styles: `
    .mc-cc-dialog {
      width: min(440px, 94vw);
    }
    .mc-cc-fields {
      display: flex;
      flex-direction: column;
      gap: 0.65rem;
    }
    .mc-cc-row {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.5rem;
    }
    .mc-cc-field {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      font-size: 0.8rem;
      font-weight: 600;
    }
    .mc-cc-toggle {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      font-size: 0.82rem;
      font-weight: 500;
    }
    .mc-cc-footer {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
    }
  `,
})
export class ComparativeColumnModalComponent {
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly open = input<boolean>(false);
  readonly mode = input<'ADD' | 'ALTER'>('ADD');
  readonly asOfOnly = input<boolean>(false);
  readonly initialSpec = input<ComparativeColumnSpec | null>(null);

  readonly submitted = output<ComparativeColumnSpec>();
  readonly closed = output<void>();

  draftId = '';
  draftLabel = '';
  draftFrom = '';
  draftTo = '';
  draftAsOf = '';
  draftOptional = false;
  draftPostDated = false;

  private modalHandle: ActiveModalContextHandle | null = null;

  constructor() {
    effect(() => {
      const isOpen = this.open();
      this.modalHandle?.close();
      this.modalHandle = null;
      if (isOpen) {
        const spec = this.initialSpec();
        this.draftId = spec?.id ?? `cmp-${Date.now()}`;
        this.draftLabel = spec?.label ?? 'Comparative';
        this.draftFrom = spec?.fromDate ?? '2025-04-01';
        this.draftTo = spec?.toDate ?? '2025-06-30';
        this.draftAsOf = spec?.asOfDate ?? this.draftTo;
        this.draftOptional = spec?.includeOptional ?? false;
        this.draftPostDated = spec?.includePostDated ?? false;

        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'report.addColumn',
              locale: 'en-GB',
              commandId: 'screen.accept',
              label: 'Apply Column',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Fetch and add/update live comparative period column.',
              normalActivation: () => this.onApply(),
              iconSemanticId: 'mc.icon.calendar',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'report.addColumn',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close comparative column dialog.',
              normalActivation: () => this.onClose(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      }
    });

    this.destroyRef.onDestroy(() => {
      this.modalHandle?.close();
    });
  }

  hint(commandId: string, pair: 'A/a' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'report.addColumn',
      commandId,
      asciiPair(pair),
    );
  }

  onApply(): void {
    const asOf = this.asOfOnly() ? this.draftAsOf : this.draftTo;
    if (!asOf) return;
    this.modalHandle?.close();
    this.modalHandle = null;
    this.submitted.emit({
      id: this.draftId || `cmp-${Date.now()}`,
      label: this.draftLabel.trim() || `As at ${asOf}`,
      fromDate: this.asOfOnly() ? this.draftFrom : this.draftFrom || asOf,
      toDate: asOf,
      asOfDate: asOf,
      includeOptional: this.draftOptional,
      includePostDated: this.draftPostDated,
    });
  }

  onClose(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.closed.emit();
  }
}

/**
 * 3. Auto Column Periodicity Picker Modal (`Alt+N`) — `report.autoColumn`.
 */
@Component({
  selector: 'mc-auto-column-modal',
  standalone: true,
  imports: [FormsModule, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (open()) {
      <div
        class="mc-modal-backdrop"
        role="dialog"
        aria-modal="true"
        aria-label="Auto Repeat Columns"
        data-testid="auto-column-modal"
        (keydown.escape)="onClose()"
      >
        <form class="mc-modal-dialog mc-ac-dialog" (ngSubmit)="onApply()">
          <div class="mc-modal-header">
            <span>Auto Column Periodicity (Alt+N)</span>
            <button type="button" class="mc-btn mc-btn-secondary" (click)="onClose()">
              <mc-icon name="close" [size]="16" />
              <span>Close</span>
              @if (hint('editor.close', 'C/c'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
          <div class="mc-modal-body mc-ac-fields">
            <label class="mc-ac-field">
              <span>Periodicity Interval (Live Server Queries)</span>
              <select
                name="autoInterval"
                class="mc-select"
                data-testid="auto-column-interval-select"
                [(ngModel)]="selectedInterval"
              >
                <option value="QUARTERLY">Quarterly (Q1 – Q4)</option>
                <option value="HALF_YEARLY">Half-Yearly (H1 – H2)</option>
                <option value="MONTHLY">Monthly (Apr – Mar)</option>
                <option value="PREVIOUS_FY">Previous Financial Year</option>
                <option value="YEARLY">Yearly Comparison</option>
              </select>
            </label>
            <div class="mc-ac-quick">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="auto-col-quarterly-btn"
                (click)="applyInterval('QUARTERLY')"
              >
                Quarterly
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="auto-col-monthly-btn"
                (click)="applyInterval('MONTHLY')"
              >
                Monthly
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="auto-col-half-yearly-btn"
                (click)="applyInterval('HALF_YEARLY')"
              >
                Half-Yearly
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="auto-col-prev-fy-btn"
                (click)="applyInterval('PREVIOUS_FY')"
              >
                Previous FY
              </button>
            </div>
          </div>
          <div class="mc-modal-footer mc-ac-footer">
            @if (hasExistingColumns()) {
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="auto-col-clear-btn"
                (click)="onClearColumns()"
              >
                Clear Columns
              </button>
            }
            <button
              type="submit"
              class="mc-btn mc-btn-primary"
              data-testid="auto-col-apply-btn"
            >
              <mc-icon name="calendar" [size]="16" />
              <span>Generate Columns</span>
              @if (hint('report.autoColumn', 'A/a'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
        </form>
      </div>
    }
  `,
  styles: `
    .mc-ac-dialog {
      width: min(440px, 94vw);
    }
    .mc-ac-fields {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }
    .mc-ac-field {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      font-size: 0.8rem;
      font-weight: 600;
    }
    .mc-ac-quick {
      display: flex;
      flex-wrap: wrap;
      gap: 0.4rem;
    }
    .mc-ac-footer {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
    }
  `,
})
export class AutoColumnModalComponent {
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly open = input<boolean>(false);
  readonly hasExistingColumns = input<boolean>(false);

  readonly intervalSelected = output<AutoColumnInterval>();
  readonly cleared = output<void>();
  readonly closed = output<void>();

  selectedInterval: AutoColumnInterval = 'QUARTERLY';
  private modalHandle: ActiveModalContextHandle | null = null;

  constructor() {
    effect(() => {
      const isOpen = this.open();
      this.modalHandle?.close();
      this.modalHandle = null;
      if (isOpen) {
        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'report.autoColumn',
              locale: 'en-GB',
              commandId: 'report.autoColumn',
              label: 'Generate Columns',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Generate live comparative columns for chosen interval.',
              normalActivation: () => this.onApply(),
              iconSemanticId: 'mc.icon.calendar',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'report.autoColumn',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close Auto Column dialog.',
              normalActivation: () => this.onClose(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      }
    });

    this.destroyRef.onDestroy(() => {
      this.modalHandle?.close();
    });
  }

  hint(commandId: string, pair: 'A/a' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'report.autoColumn',
      commandId,
      asciiPair(pair),
    );
  }

  applyInterval(interval: AutoColumnInterval): void {
    this.selectedInterval = interval;
    this.onApply();
  }

  onApply(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.intervalSelected.emit(this.selectedInterval);
  }

  onClearColumns(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.cleared.emit();
  }

  onClose(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.closed.emit();
  }
}

/**
 * 4. Searchable Target Switcher Modal (`F4` Switch Ledger / Group / Cost Centre) — `report.switchTarget`.
 */
@Component({
  selector: 'mc-switch-target-modal',
  standalone: true,
  imports: [FormsModule, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (open()) {
      <div
        class="mc-modal-backdrop"
        role="dialog"
        aria-modal="true"
        [attr.aria-label]="title()"
        data-testid="switch-target-modal"
        (keydown)="onKeyDown($event)"
      >
        <div class="mc-modal-dialog mc-st-dialog">
          <div class="mc-modal-header">
            <span>{{ title() }} (F4)</span>
            <button type="button" class="mc-btn mc-btn-secondary" (click)="onClose()">
              <mc-icon name="close" [size]="16" />
              <span>Close</span>
              @if (hint('editor.close', 'C/c'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
          <div class="mc-modal-body mc-st-body">
            <input
              #searchInput
              type="text"
              class="mc-input"
              placeholder="Type to filter..."
              aria-label="Filter targets"
              data-testid="switch-target-search-input"
              [ngModel]="query()"
              (ngModelChange)="onQueryChange($event)"
            />
            <ul class="mc-st-list" role="listbox">
              @for (opt of filteredOptions(); track opt.id; let idx = $index) {
                <li
                  role="option"
                  class="mc-st-item"
                  [class.mc-st-item-active]="idx === activeIndex()"
                  [attr.aria-selected]="idx === activeIndex()"
                  [attr.data-testid]="'switch-target-option-' + opt.id"
                  (mouseenter)="activeIndex.set(idx)"
                  (click)="selectOption(opt)"
                >
                  <div>
                    <strong>{{ opt.label }}</strong>
                    @if (opt.subtitle) {
                      <div class="mc-st-sub">{{ opt.subtitle }}</div>
                    }
                  </div>
                  @if (opt.kind) {
                    <span class="mc-badge mc-badge-slate">{{ opt.kind }}</span>
                  }
                </li>
              } @empty {
                <li class="mc-empty-records">No matching records</li>
              }
            </ul>
          </div>
          <div class="mc-modal-footer mc-st-footer">
            <span class="mc-st-hint">Arrow Up/Down + Enter to Switch &bull; Esc to Cancel</span>
            <button
              type="button"
              class="mc-btn mc-btn-primary"
              data-testid="switch-target-confirm-btn"
              [disabled]="filteredOptions().length === 0"
              (click)="confirmActive()"
            >
              <mc-icon name="ledger" [size]="16" />
              <span>Select</span>
              @if (hint('report.switchLedgerOrGroup', 'S/s'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
        </div>
      </div>
    }
  `,
  styles: `
    .mc-st-dialog {
      width: min(500px, 94vw);
    }
    .mc-st-body {
      display: flex;
      flex-direction: column;
      gap: 0.6rem;
    }
    .mc-st-list {
      list-style: none;
      margin: 0;
      padding: 0;
      max-height: 290px;
      overflow-y: auto;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
    }
    .mc-st-item {
      padding: 0.45rem 0.75rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      border-bottom: 1px solid #f1f5f9;
      cursor: pointer;
      font-size: 0.84rem;
    }
    .mc-st-item-active {
      background: #006d68;
      color: #ffffff;
    }
    .mc-st-sub {
      font-size: 0.72rem;
      opacity: 0.8;
    }
    .mc-st-footer {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 0.5rem;
    }
    .mc-st-hint {
      font-size: 0.74rem;
      color: #475569;
    }
  `,
})
export class SwitchTargetModalComponent {
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly open = input<boolean>(false);
  readonly title = input<string>('Switch Ledger / Group');
  readonly options = input<readonly SwitchTargetOption[]>([]);

  readonly selected = output<SwitchTargetOption>();
  readonly closed = output<void>();

  private readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');

  readonly query = signal<string>('');
  readonly activeIndex = signal<number>(0);

  readonly filteredOptions = computed<readonly SwitchTargetOption[]>(() => {
    const q = this.query().trim().toLowerCase();
    const all = this.options();
    if (!q) return all;
    return all.filter(
      (o) =>
        o.label.toLowerCase().includes(q) ||
        (o.subtitle ?? '').toLowerCase().includes(q) ||
        (o.kind ?? '').toLowerCase().includes(q),
    );
  });

  private modalHandle: ActiveModalContextHandle | null = null;

  constructor() {
    effect(() => {
      const isOpen = this.open();
      this.modalHandle?.close();
      this.modalHandle = null;
      if (isOpen) {
        this.query.set('');
        this.activeIndex.set(0);
        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'report.switchTarget',
              locale: 'en-GB',
              commandId: 'report.switchLedgerOrGroup',
              label: 'Select',
              letterPair: asciiPair('S/s'),
              permissionRef: 'report.read',
              effect: 'Select highlighted target ledger/group/cost centre.',
              normalActivation: () => this.confirmActive(),
              iconSemanticId: 'mc.icon.ledger',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'report.switchTarget',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close target selector.',
              normalActivation: () => this.onClose(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
        queueMicrotask(() => {
          this.searchInput()?.nativeElement.focus();
        });
      }
    });

    this.destroyRef.onDestroy(() => {
      this.modalHandle?.close();
    });
  }

  hint(commandId: string, pair: 'S/s' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'report.switchTarget',
      commandId,
      asciiPair(pair),
    );
  }

  onQueryChange(next: string): void {
    this.query.set(next);
    this.activeIndex.set(0);
  }

  onKeyDown(event: KeyboardEvent): void {
    const list = this.filteredOptions();
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      this.onClose();
      return;
    }
    if (event.key === 'ArrowDown' && list.length > 0) {
      event.preventDefault();
      this.activeIndex.set((this.activeIndex() + 1) % list.length);
      return;
    }
    if (event.key === 'ArrowUp' && list.length > 0) {
      event.preventDefault();
      this.activeIndex.set((this.activeIndex() - 1 + list.length) % list.length);
      return;
    }
    if (event.key === 'Enter' && list.length > 0) {
      event.preventDefault();
      this.confirmActive();
    }
  }

  confirmActive(): void {
    const list = this.filteredOptions();
    const chosen = list[Math.min(Math.max(0, this.activeIndex()), list.length - 1)];
    if (chosen) {
      this.selectOption(chosen);
    }
  }

  selectOption(opt: SwitchTargetOption): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.selected.emit(opt);
  }

  onClose(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.closed.emit();
  }
}

/**
 * 5. Ageing Methods & Custom Buckets Modal (`F6`) — `ageing.buckets`.
 */
export interface AgeingBucketsConfig {
  readonly ageingBy: AgeingByMode;
  readonly buckets: string;
}

@Component({
  selector: 'mc-ageing-buckets-modal',
  standalone: true,
  imports: [FormsModule, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (open()) {
      <div
        class="mc-modal-backdrop"
        role="dialog"
        aria-modal="true"
        aria-label="Ageing Methods and Custom Buckets"
        data-testid="ageing-buckets-modal"
        (keydown.escape)="onClose()"
      >
        <form class="mc-modal-dialog mc-ab-dialog" (ngSubmit)="onApply()">
          <div class="mc-modal-header">
            <span>Ageing Methods &amp; Buckets (F6)</span>
            <button type="button" class="mc-btn mc-btn-secondary" (click)="onClose()">
              <mc-icon name="close" [size]="16" />
              <span>Close</span>
              @if (hint('editor.close', 'C/c'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
          <div class="mc-modal-body mc-ab-fields">
            <label class="mc-ab-field">
              <span>Ageing Method</span>
              <select
                name="ageingBy"
                class="mc-select"
                data-testid="ageing-by-select"
                [(ngModel)]="draftAgeingBy"
              >
                <option value="DUE_DATE">Ageing by Due Date</option>
                <option value="BILL_DATE">Ageing by Bill Date</option>
              </select>
            </label>
            <label class="mc-ab-field">
              <span>Day Bucket Intervals (comma-separated)</span>
              <input
                type="text"
                name="buckets"
                class="mc-input mc-code"
                data-testid="ageing-buckets-input"
                [(ngModel)]="draftBuckets"
                placeholder="0-30,31-60,61-90,90+"
                required
              />
            </label>
            <div class="mc-ab-presets">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="draftBuckets = '0-15,16-45,46-90,90+'"
              >
                0-15 / 16-45 / 46-90 / 90+
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="draftBuckets = '0-30,31-60,61-90,90+'"
              >
                Standard 30/60/90
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="draftBuckets = '0-30,31-60,61-90,91-180,180+'"
              >
                MSME 30/60/90/180+
              </button>
            </div>
          </div>
          <div class="mc-modal-footer mc-ab-footer">
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="ageing-buckets-reset-btn"
              (click)="onReset()"
            >
              <mc-icon name="clear-filter" [size]="16" />
              <span>Reset</span>
              @if (hint('report.clearFilters', 'R/r'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
            <button
              type="submit"
              class="mc-btn mc-btn-primary"
              data-testid="ageing-buckets-apply-btn"
            >
              <mc-icon name="filter" [size]="16" />
              <span>Apply</span>
              @if (hint('report.ageingBuckets', 'A/a'); as h) {
                <span class="mc-action-key-badge">[{{ h }}]</span>
              }
            </button>
          </div>
        </form>
      </div>
    }
  `,
  styles: `
    .mc-ab-dialog {
      width: min(460px, 94vw);
    }
    .mc-ab-fields {
      display: flex;
      flex-direction: column;
      gap: 0.7rem;
    }
    .mc-ab-field {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
      font-size: 0.8rem;
      font-weight: 600;
    }
    .mc-ab-presets {
      display: flex;
      flex-wrap: wrap;
      gap: 0.35rem;
    }
    .mc-ab-footer {
      display: flex;
      justify-content: flex-end;
      gap: 0.5rem;
    }
  `,
})
export class AgeingBucketsModalComponent {
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly open = input<boolean>(false);
  readonly currentConfig = input.required<AgeingBucketsConfig>();

  readonly applied = output<AgeingBucketsConfig>();
  readonly closed = output<void>();

  draftAgeingBy: AgeingByMode = 'DUE_DATE';
  draftBuckets = '0-30,31-60,61-90,90+';

  private modalHandle: ActiveModalContextHandle | null = null;

  constructor() {
    effect(() => {
      const isOpen = this.open();
      this.modalHandle?.close();
      this.modalHandle = null;
      if (isOpen) {
        const cfg = this.currentConfig();
        this.draftAgeingBy = cfg.ageingBy;
        this.draftBuckets = cfg.buckets || '0-30,31-60,61-90,90+';
        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'ageing.buckets',
              locale: 'en-GB',
              commandId: 'report.ageingBuckets',
              label: 'Apply',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Apply ageing basis and custom day buckets.',
              normalActivation: () => this.onApply(),
              iconSemanticId: 'mc.icon.filter',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'ageing.buckets',
              locale: 'en-GB',
              commandId: 'report.clearFilters',
              label: 'Reset',
              letterPair: asciiPair('R/r'),
              permissionRef: 'report.read',
              effect: 'Reset ageing buckets to default.',
              normalActivation: () => this.onReset(),
              iconSemanticId: 'mc.icon.clear-filter',
              stateTokenRole: 'action.secondary',
            },
            {
              contextId: 'ageing.buckets',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close Ageing Methods & Buckets dialog.',
              normalActivation: () => this.onClose(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      }
    });

    this.destroyRef.onDestroy(() => {
      this.modalHandle?.close();
    });
  }

  hint(commandId: string, pair: 'A/a' | 'R/r' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'ageing.buckets',
      commandId,
      asciiPair(pair),
    );
  }

  onReset(): void {
    this.draftAgeingBy = 'DUE_DATE';
    this.draftBuckets = '0-30,31-60,61-90,90+';
  }

  onApply(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.applied.emit({
      ageingBy: this.draftAgeingBy,
      buckets: this.draftBuckets.trim() || '0-30,31-60,61-90,90+',
    });
  }

  onClose(): void {
    this.modalHandle?.close();
    this.modalHandle = null;
    this.closed.emit();
  }
}
