import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  effect,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { moveGridCellFocusFrom } from '../../directives/grid-cell-nav.directive';

export interface TypeaheadOption {
  readonly id: string;
  readonly label: string;
  readonly secondaryLabel?: string;
  readonly codeBadge?: string;
}

@Component({
  selector: 'mc-typeahead-select',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div #hostContainer class="mc-typeahead-host">
      <input
        #comboInput
        type="text"
        role="combobox"
        class="mc-input"
        [class.mc-input-spelling-invalid]="spellingErrorInvalid()"
        data-mc-grid-cell="true"
        [id]="inputId()"
        [value]="queryText()"
        [placeholder]="placeholder()"
        [disabled]="disabled()"
        [attr.aria-label]="listTitle()"
        [attr.aria-expanded]="dropdownOpen()"
        [attr.aria-invalid]="spellingErrorOpen() || spellingErrorInvalid()"
        autocomplete="off"
        (focus)="onFocus()"
        (input)="onInput($event)"
        (keydown)="onKeyDown($event)"
        (blur)="onBlur($event)"
      />

      @if (dropdownOpen()) {
        <div class="mc-typeahead-panel" role="listbox" [attr.aria-label]="listTitle()">
          <div class="mc-typeahead-panel-header">
            <span>{{ listTitle() }}</span>
            @if (allowInlineCreate()) {
              <button
                type="button"
                class="mc-inline-create-btn"
                (mousedown)="triggerInlineCreate($event)"
              >
                <span class="mc-key-alt">C</span>reate
              </button>
            }
          </div>

          <ul class="mc-typeahead-list">
            @for (opt of filteredOptions(); track opt.id; let idx = $index) {
              <li
                role="option"
                class="mc-typeahead-item"
                [class.mc-typeahead-item-active]="idx === highlightedIndex()"
                [attr.aria-selected]="idx === highlightedIndex()"
                (mousedown)="selectOptionByMouse($event, opt)"
              >
                <span class="mc-typeahead-item-label">{{ opt.label }}</span>
                @if (opt.secondaryLabel) {
                  <span class="mc-typeahead-item-sub">{{ opt.secondaryLabel }}</span>
                }
              </li>
            } @empty {
              <li class="mc-typeahead-empty">
                No matching entry in {{ listTitle() }}. Press Alt+C to Create.
              </li>
            }
          </ul>
        </div>
      }

      @if (spellingErrorOpen()) {
        <div
          class="mc-modal-backdrop mc-spelling-error-backdrop"
          role="alertdialog"
          aria-modal="true"
          aria-labelledby="mc-spelling-err-title"
          aria-describedby="mc-spelling-err-desc"
          (keydown)="onSpellingErrorKeyDown($event)"
        >
          <div class="mc-spelling-error-box">
            <div class="mc-spelling-error-header" id="mc-spelling-err-title">Error</div>
            <div class="mc-spelling-error-body" id="mc-spelling-err-desc">
              <div class="mc-spelling-oops">Spelling Error!</div>
              <p>
                <strong>"{{ queryText() }}"</strong> does not match any entry in
                <strong>{{ listTitle() }}</strong>.
              </p>
              <p class="mc-spelling-hint">
                Select a valid item from the list or press <span class="mc-key-alt">C</span> (Alt+C)
                to create a new master.
              </p>
            </div>
            <div class="mc-spelling-error-footer">
              @if (allowInlineCreate()) {
                <button
                  type="button"
                  class="mc-btn"
                  (click)="createFromSpellingError()"
                >
                  <span class="mc-key-alt">C</span>reate Master
                </button>
              }
              <button
                #errorAckBtn
                type="button"
                class="mc-btn mc-btn-primary"
                (click)="dismissSpellingError()"
              >
                OK (Enter / Esc)
              </button>
            </div>
          </div>
        </div>
      }
    </div>
  `,
  styles: `
    .mc-typeahead-host {
      position: relative;
      width: 100%;
    }

    .mc-input-spelling-invalid {
      border-color: var(--mc-color-danger-600);
      background: var(--mc-color-danger-50, #fdecec);
    }

    .mc-typeahead-panel {
      position: absolute;
      left: 0;
      top: calc(100% + 2px);
      width: min(360px, 92vw);
      max-height: 280px;
      background: var(--mc-color-surface);
      border: 2px solid var(--mc-color-slate-900);
      border-radius: var(--mc-radius-xs);
      box-shadow: var(--mc-shadow-modal);
      z-index: var(--mc-z-dropdown);
      display: flex;
      flex-direction: column;
      overflow: hidden;
    }

    .mc-typeahead-panel-header {
      background: var(--mc-color-slate-900);
      color: var(--mc-color-surface);
      padding: 0.3rem 0.6rem;
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .mc-inline-create-btn {
      background: transparent;
      border: 1px solid var(--mc-color-mint-signal);
      color: var(--mc-color-mint-signal);
      border-radius: var(--mc-radius-xs);
      padding: 0.05rem 0.4rem;
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      cursor: pointer;
    }

    .mc-typeahead-list {
      list-style: none;
      margin: 0;
      padding: 0;
      overflow-y: auto;
    }

    .mc-typeahead-item {
      padding: 0.3rem 0.6rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
      cursor: pointer;
      font-weight: 500;
      border-bottom: 1px solid var(--mc-color-slate-100);
    }

    .mc-typeahead-item-active {
      background: var(--mc-color-verdigris-teal);
      color: var(--mc-color-surface);
    }

    .mc-typeahead-item-sub {
      font-size: var(--mc-font-size-xs);
      opacity: 0.85;
    }

    .mc-typeahead-empty {
      padding: var(--mc-space-3);
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      font-weight: 500;
    }

    .mc-spelling-error-backdrop {
      z-index: var(--mc-z-error-modal);
      align-items: center;
      padding-top: 0;
    }

    .mc-spelling-error-box {
      width: min(400px, 90vw);
      background: var(--mc-color-surface);
      border: 2px solid var(--mc-color-danger-600);
      border-radius: var(--mc-radius-sm);
      box-shadow: var(--mc-shadow-modal);
      overflow: hidden;
    }

    .mc-spelling-error-header {
      background: var(--mc-color-danger-600);
      color: var(--mc-color-surface);
      padding: 0.4rem 0.75rem;
      font-weight: 700;
      text-align: center;
    }

    .mc-spelling-error-body {
      padding: var(--mc-space-4);
      text-align: center;
      font-weight: 500;
    }

    .mc-spelling-oops {
      font-size: var(--mc-font-size-lg);
      font-weight: 700;
      color: var(--mc-color-danger-700);
      margin-bottom: var(--mc-space-2);
    }

    .mc-spelling-hint {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      margin-bottom: 0;
    }

    .mc-spelling-error-footer {
      padding: 0.5rem 0.75rem;
      background: var(--mc-color-canvas);
      border-top: var(--mc-border-subtle);
      display: flex;
      justify-content: flex-end;
      gap: var(--mc-space-2);
    }
  `,
})
export class TypeaheadSelectComponent {
  readonly inputId = input<string>('mc-typeahead');
  readonly listTitle = input<string>('List of Ledger Accounts');
  readonly placeholder = input<string>('Type to filter...');
  readonly options = input.required<readonly TypeaheadOption[]>();
  readonly selectedId = input<string | null>(null);
  readonly allowEmptyOnEnter = input<boolean>(false);
  readonly allowInlineCreate = input<boolean>(true);
  readonly advanceFocusOnEnter = input<boolean>(true);
  readonly disabled = input<boolean>(false);

  readonly optionSelected = output<TypeaheadOption>();
  readonly emptyConfirmed = output<void>();
  readonly createRequested = output<string>();
  readonly alterRequested = output<TypeaheadOption>();

  private readonly hostContainerRef = viewChild<ElementRef<HTMLElement>>('hostContainer');
  private readonly comboInputRef = viewChild<ElementRef<HTMLInputElement>>('comboInput');
  private readonly errorAckBtnRef = viewChild<ElementRef<HTMLButtonElement>>('errorAckBtn');

  readonly queryText = signal<string>('');
  readonly dropdownOpen = signal<boolean>(false);
  readonly highlightedIndex = signal<number>(0);
  readonly spellingErrorOpen = signal<boolean>(false);
  readonly spellingErrorInvalid = signal<boolean>(false);

  private lastSyncedSelectedId: string | null = null;
  private lastSyncedSelectedLabel: string | null = null;
  private pendingInlineAction = false;

  constructor() {
    effect(() => {
      const selId = this.selectedId();
      const opts = this.options();
      if (selId === null) {
        if (this.lastSyncedSelectedId !== null) {
          this.lastSyncedSelectedId = null;
          this.lastSyncedSelectedLabel = null;
          this.queryText.set('');
          this.spellingErrorInvalid.set(false);
        }
        return;
      }
      const matched = opts.find((o) => o.id === selId);
      if (
        matched &&
        (this.lastSyncedSelectedId !== selId ||
          this.lastSyncedSelectedLabel !== matched.label ||
          this.queryText().trim().length === 0)
      ) {
        this.lastSyncedSelectedId = selId;
        this.lastSyncedSelectedLabel = matched.label;
        this.queryText.set(matched.label);
        this.spellingErrorInvalid.set(false);
        this.pendingInlineAction = false;
      }
    });
  }

  focusInput(): void {
    const inputEl = this.comboInputRef()?.nativeElement;
    if (inputEl) {
      inputEl.focus();
      inputEl.select();
    }
  }

  readonly filteredOptions = computed(() => {
    const q = this.queryText().trim().toLowerCase();
    const all = this.options();
    if (q.length === 0) {
      return all;
    }
    return all.filter(
      (opt) =>
        opt.label.toLowerCase().includes(q) ||
        (opt.secondaryLabel?.toLowerCase().includes(q) ?? false) ||
        (opt.codeBadge?.toLowerCase().includes(q) ?? false),
    );
  });

  onFocus(): void {
    if (this.disabled()) {
      return;
    }
    this.pendingInlineAction = false;
    const selId = this.selectedId();
    if (selId && this.queryText().length === 0) {
      const existing = this.options().find((o) => o.id === selId);
      if (existing) {
        this.lastSyncedSelectedId = selId;
        this.lastSyncedSelectedLabel = existing.label;
        this.queryText.set(existing.label);
      }
    }
    this.dropdownOpen.set(true);
    this.highlightedIndex.set(0);
  }

  onInput(event: Event): void {
    const val = (event.target as HTMLInputElement).value;
    this.pendingInlineAction = false;
    this.spellingErrorInvalid.set(false);
    this.queryText.set(val);
    this.dropdownOpen.set(true);
    this.highlightedIndex.set(0);
  }

  onBlur(event?: FocusEvent): void {
    if (this.disabled() || this.spellingErrorOpen()) {
      return;
    }
    if (this.pendingInlineAction) {
      this.dropdownOpen.set(false);
      return;
    }
    const related = event?.relatedTarget;
    const hostEl = this.hostContainerRef()?.nativeElement;
    if (related instanceof Node && hostEl?.contains(related)) {
      return;
    }
    this.flushPendingSelection(false);
  }

  /**
   * Resolves pending typed text on Tab, blur, or pre-submit Ctrl+A flush.
   * Returns `'SPELLING_ERROR'` and raises the blocking Spelling Error dialog
   * whenever non-empty text does not match a valid master (never silently wiping text).
   */
  flushPendingSelection(fromTab = false): 'COMMITTED' | 'EMPTY' | 'SPELLING_ERROR' {
    if (this.disabled() || this.spellingErrorOpen()) {
      return 'EMPTY';
    }
    const opts = this.options();
    const selId = this.selectedId();
    const trimmed = this.queryText().trim();
    if (trimmed.length === 0) {
      this.spellingErrorInvalid.set(false);
      this.dropdownOpen.set(false);
      return 'EMPTY';
    }

    const currentSelected = selId ? opts.find((o) => o.id === selId) : undefined;
    if (
      currentSelected &&
      currentSelected.label.trim().toLowerCase() === trimmed.toLowerCase()
    ) {
      this.spellingErrorInvalid.set(false);
      this.dropdownOpen.set(false);
      return 'COMMITTED';
    }

    const lower = trimmed.toLowerCase();
    const exactMatch = opts.find(
      (o) =>
        o.label.trim().toLowerCase() === lower ||
        o.codeBadge?.trim().toLowerCase() === lower,
    );
    if (exactMatch) {
      this.commitSelection(exactMatch);
      return 'COMMITTED';
    }

    const matches = this.filteredOptions();
    if ((fromTab && this.dropdownOpen() && matches.length > 0) || matches.length === 1) {
      const chosen = matches[this.highlightedIndex()] ?? matches[0];
      this.commitSelection(chosen);
      return 'COMMITTED';
    }

    // TallyPrime strict combobox rule: block with Spelling Error rather than silently wiping text
    this.openSpellingError();
    return 'SPELLING_ERROR';
  }

  onKeyDown(event: KeyboardEvent): void {
    if (this.spellingErrorOpen()) {
      this.onSpellingErrorKeyDown(event);
      return;
    }

    if (event.key === 'Tab') {
      const outcome = this.flushPendingSelection(true);
      if (outcome === 'SPELLING_ERROR') {
        event.preventDefault();
        event.stopPropagation();
      }
      return;
    }

    const isAltC =
      event.altKey &&
      !event.ctrlKey &&
      !event.metaKey &&
      (event.code === 'KeyC' || event.key.toLowerCase() === 'c');

    if (isAltC && this.allowInlineCreate()) {
      event.preventDefault();
      event.stopPropagation();
      this.pendingInlineAction = true;
      this.dropdownOpen.set(false);
      this.createRequested.emit(this.queryText().trim());
      return;
    }

    const matches = this.filteredOptions();

    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.dropdownOpen.set(true);
      if (matches.length > 0) {
        this.highlightedIndex.set((this.highlightedIndex() + 1) % matches.length);
      }
      return;
    }

    if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.dropdownOpen.set(true);
      if (matches.length > 0) {
        this.highlightedIndex.set(
          (this.highlightedIndex() - 1 + matches.length) % matches.length,
        );
      }
      return;
    }

    if (event.key === 'Escape' && this.dropdownOpen()) {
      event.preventDefault();
      event.stopPropagation();
      this.dropdownOpen.set(false);
      return;
    }

    if (event.key === 'Enter' && (event.ctrlKey || event.metaKey) && !event.altKey) {
      const selId = this.selectedId();
      const targetOpt =
        (selId ? this.options().find((o) => o.id === selId) : undefined) ??
        matches[this.highlightedIndex()] ??
        matches[0];
      if (targetOpt) {
        event.preventDefault();
        event.stopPropagation();
        this.pendingInlineAction = true;
        this.dropdownOpen.set(false);
        this.alterRequested.emit(targetOpt);
        return;
      }
    }

    if (event.key === 'Enter' && !event.ctrlKey && !event.metaKey && !event.altKey) {
      if (event.shiftKey) {
        event.preventDefault();
        event.stopPropagation();
        this.dropdownOpen.set(false);
        const inputEl = this.comboInputRef()?.nativeElement;
        if (inputEl && this.advanceFocusOnEnter()) {
          moveGridCellFocusFrom(inputEl, -1);
        }
        return;
      }

      const trimmed = this.queryText().trim();
      if (trimmed.length === 0 && this.allowEmptyOnEnter()) {
        event.preventDefault();
        event.stopPropagation();
        this.dropdownOpen.set(false);
        this.spellingErrorInvalid.set(false);
        this.lastSyncedSelectedId = null;
        this.lastSyncedSelectedLabel = null;
        this.emptyConfirmed.emit();
        const inputEl = this.comboInputRef()?.nativeElement;
        if (inputEl && this.advanceFocusOnEnter()) {
          queueMicrotask(() => moveGridCellFocusFrom(inputEl, 1));
        }
        return;
      }

      if (matches.length === 0) {
        // TallyPrime 7.2 empirical rule: raise blocking Spelling Error alert
        event.preventDefault();
        event.stopPropagation();
        this.openSpellingError();
        return;
      }

      event.preventDefault();
      event.stopPropagation();
      const chosen = matches[this.highlightedIndex()] ?? matches[0];
      this.commitSelection(chosen);
      const inputEl = this.comboInputRef()?.nativeElement;
      if (inputEl && this.advanceFocusOnEnter()) {
        queueMicrotask(() => moveGridCellFocusFrom(inputEl, 1));
      }
    }
  }

  onSpellingErrorKeyDown(event: KeyboardEvent): void {
    const isAltC =
      event.altKey &&
      !event.ctrlKey &&
      (event.code === 'KeyC' || event.key.toLowerCase() === 'c');

    if (isAltC && this.allowInlineCreate()) {
      event.preventDefault();
      event.stopPropagation();
      this.createFromSpellingError();
      return;
    }

    if (event.key === 'Enter' || event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      this.dismissSpellingError();
    }
  }

  dismissSpellingError(): void {
    this.spellingErrorOpen.set(false);
    this.dropdownOpen.set(true);
    queueMicrotask(() => {
      const inputEl = this.comboInputRef()?.nativeElement;
      if (inputEl) {
        inputEl.focus();
        inputEl.select();
      }
    });
  }

  createFromSpellingError(): void {
    const seed = this.queryText().trim();
    this.pendingInlineAction = true;
    this.spellingErrorOpen.set(false);
    this.spellingErrorInvalid.set(false);
    this.dropdownOpen.set(false);
    this.createRequested.emit(seed);
  }

  selectOptionByMouse(event: MouseEvent, option: TypeaheadOption): void {
    event.preventDefault();
    this.commitSelection(option);
  }

  triggerInlineCreate(event: MouseEvent): void {
    event.preventDefault();
    this.pendingInlineAction = true;
    this.dropdownOpen.set(false);
    this.createRequested.emit(this.queryText().trim());
  }

  private openSpellingError(): void {
    this.dropdownOpen.set(false);
    this.spellingErrorInvalid.set(true);
    this.spellingErrorOpen.set(true);
    queueMicrotask(() => {
      this.errorAckBtnRef()?.nativeElement.focus();
    });
  }

  private commitSelection(option: TypeaheadOption): void {
    this.pendingInlineAction = false;
    this.lastSyncedSelectedId = option.id;
    this.lastSyncedSelectedLabel = option.label;
    this.queryText.set(option.label);
    this.dropdownOpen.set(false);
    this.spellingErrorOpen.set(false);
    this.spellingErrorInvalid.set(false);
    this.optionSelected.emit(option);
  }
}
