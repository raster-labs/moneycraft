import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  computed,
  effect,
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
import { GridCellNavDirective } from '../../shared/directives/grid-cell-nav.directive';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { EditLogModalService } from '../statutory/edit-log-modal.service';
import { GST_UQC_OPTIONS, UomMaster, UomType } from './inventory.models';
import { InventoryStore } from './inventory.store';

@Component({
  selector: 'mc-uom-workbench',
  standalone: true,
  imports: [FormsModule, RouterLink, CodeBadgeComponent, GridCellNavDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mc-inv-wb-grid">
      <!-- Left List of Units -->
      <section class="mc-card mc-inv-list-card" aria-label="List of Units">
        <div class="mc-inv-card-head">
          <span>Units of Measure ({{ inventoryStore.uoms().length }})</span>
          <button type="button" class="mc-btn" (click)="resetToCreate()">+ New Unit</button>
        </div>

        <ul class="mc-inv-list" role="listbox">
          @for (u of inventoryStore.uoms(); track u.id) {
            <li
              role="option"
              class="mc-inv-list-row"
              [class.mc-inv-list-row-active]="editingId() === u.id"
              [attr.aria-selected]="editingId() === u.id"
              (click)="selectForAlter(u)"
            >
              <div>
                <strong class="mc-code">{{ u.symbol }}</strong>
                @if (u.formalName) {
                  <span class="mc-inv-sub"> — {{ u.formalName }}</span>
                }
                @if (u.uomType === 'COMPOUND') {
                  <span class="mc-inv-sub">
                    ({{ u.firstUomSymbol ?? 'Unit' }} of {{ u.conversionFactor }} {{ u.secondUomSymbol ?? 'Base' }})
                  </span>
                }
              </div>
              <mc-code-badge [code]="u.gstUqcCode ?? u.uomType" />
            </li>
          } @empty {
            <li class="mc-inv-empty">No Units created yet. Add Simple (NOS, KGS) or Compound (BOX of 10 NOS) units.</li>
          }
        </ul>
      </section>

      <!-- Right Creation / Alteration Form -->
      <section class="mc-card mc-inv-form-card" aria-label="Unit Creation / Alteration">
        <header class="mc-inv-card-head">
          <span data-testid="uom-form-heading">{{ editingId() ? 'Unit Alteration' : 'Unit Creation' }}</span>
          <div class="mc-inv-btns">
            @if (editingId()) {
              <button
                type="button"
                class="mc-btn"
                data-testid="uom-edit-log-btn"
                (click)="openEditLog()"
              >
                Edit Log (<span class="mc-key-alt">Q</span>)
              </button>
            }
            @if (!embeddedOverlay()) {
              <a routerLink="/app/masters" class="mc-btn">Masters Hub</a>
            }
          </div>
        </header>

        @if (errorMsg(); as err) {
          <div class="mc-inv-banner mc-inv-banner-err" data-testid="uom-error" role="alert">{{ err }}</div>
        }
        @if (savedMsg(); as ok) {
          <div class="mc-inv-banner mc-inv-banner-ok" data-testid="uom-status" role="status">{{ ok }}</div>
        }
        @if (confirmDeleteOpen() && editingId()) {
          <div class="mc-inv-confirm-bar" data-testid="uom-delete-confirm" role="alertdialog">
            <span>Delete Unit <strong>{{ symbol }}</strong>?</span>
            <div class="mc-inv-btns">
              <button
                type="button"
                class="mc-btn mc-btn-danger"
                data-testid="uom-confirm-delete-yes"
                (click)="confirmDelete()"
              >
                Confirm Delete
              </button>
              <button type="button" class="mc-btn" (click)="confirmDeleteOpen.set(false)">
                Cancel
              </button>
            </div>
          </div>
        }

        <form class="mc-inv-form" data-mc-nav-container (ngSubmit)="saveUom()">
          <div class="mc-inv-row-3">
            <div>
              <label class="mc-field-label" for="uom-type">Type</label>
              <select
                id="uom-type"
                name="uomType"
                class="mc-select"
                mcGridCellNav
                [ngModel]="uomType()"
                (ngModelChange)="onUomTypeChange($event)"
              >
                <option value="SIMPLE">Simple</option>
                <option value="COMPOUND">Compound</option>
              </select>
            </div>

            <div>
              <label class="mc-field-label" for="uom-symbol">Symbol</label>
              <input
                #symbolInput
                id="uom-symbol"
                type="text"
                name="symbol"
                class="mc-input mc-code"
                mcGridCellNav
                [(ngModel)]="symbol"
                (ngModelChange)="markDirty()"
                placeholder="NOS / BOX-10"
                required
              />
            </div>

            <div>
              <label class="mc-field-label" for="uom-decimals">Number of Decimal Places (0–6)</label>
              <input
                id="uom-decimals"
                type="number"
                min="0"
                max="6"
                name="decimalPlaces"
                class="mc-input"
                mcGridCellNav
                [(ngModel)]="decimalPlaces"
                (ngModelChange)="markDirty()"
              />
            </div>
          </div>

          @if (uomType() === 'SIMPLE') {
            <div class="mc-inv-row-2">
              <div>
                <label class="mc-field-label" for="uom-formal">Formal Name</label>
                <input
                  id="uom-formal"
                  type="text"
                  name="formalName"
                  class="mc-input"
                  mcGridCellNav
                  [(ngModel)]="formalName"
                  (ngModelChange)="markDirty()"
                  placeholder="Numbers / Kilograms"
                />
              </div>

              <div>
                <label class="mc-field-label" for="uom-uqc">Unit Quantity Code (UQC — GST)</label>
                <select
                  id="uom-uqc"
                  name="gstUqcCode"
                  class="mc-select mc-code"
                  mcGridCellNav
                  [(ngModel)]="gstUqcCode"
                  (ngModelChange)="markDirty()"
                >
                  @for (uqc of uqcOptions; track uqc.code) {
                    <option [value]="uqc.code">{{ uqc.description }}</option>
                  }
                </select>
              </div>
            </div>
          } @else {
            <div class="mc-inv-row-3">
              <div>
                <label class="mc-field-label" for="uom-first">First Unit</label>
                <select
                  id="uom-first"
                  name="firstUomId"
                  class="mc-select"
                  mcGridCellNav
                  [(ngModel)]="firstUomId"
                  (ngModelChange)="markDirty()"
                >
                  @for (su of simpleUoms(); track su.id) {
                    <option [value]="su.id">{{ su.symbol }}</option>
                  }
                </select>
              </div>
              <div>
                <label class="mc-field-label" for="uom-conv">Conversion (of)</label>
                <input
                  id="uom-conv"
                  type="text"
                  name="conversionFactor"
                  class="mc-input mc-amount"
                  mcGridCellNav
                  [(ngModel)]="conversionFactor"
                  (ngModelChange)="markDirty()"
                  placeholder="10"
                />
              </div>
              <div>
                <label class="mc-field-label" for="uom-second">Second Unit</label>
                <select
                  id="uom-second"
                  name="secondUomId"
                  class="mc-select"
                  mcGridCellNav
                  [(ngModel)]="secondUomId"
                  (ngModelChange)="markDirty()"
                >
                  @for (su of simpleUoms(); track su.id) {
                    <option [value]="su.id" [disabled]="su.id === firstUomId">{{ su.symbol }}</option>
                  }
                </select>
              </div>
            </div>
          }

          <footer class="mc-inv-footer">
            <span class="mc-inv-hint">Enter = Next Field &bull; Ctrl+A = Accept</span>
            <div class="mc-inv-btns">
              @if (editingId()) {
                <button
                  type="button"
                  class="mc-btn mc-btn-danger"
                  data-testid="delete-uom-btn"
                  [disabled]="saving() || companyContext.quarantined()"
                  (click)="requestDelete()"
                >
                  <span class="mc-key-alt">D</span>: Delete
                </button>
              }
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="uom-save-btn"
                [disabled]="saving() || companyContext.quarantined()"
                (click)="saveUom()"
              >
                Accept (<span class="mc-key-ctrl">A</span>)
              </button>
            </div>
          </footer>
        </form>
      </section>
    </div>
  `,
  styles: `
    .mc-inv-wb-grid {
      display: grid;
      grid-template-columns: minmax(260px, 340px) minmax(0, 1fr);
      gap: var(--mc-space-4);
      align-items: start;
    }

    @media (max-width: 920px) {
      .mc-inv-wb-grid {
        grid-template-columns: 1fr;
      }
    }

    .mc-inv-card-head {
      background: var(--mc-color-slate-900);
      color: var(--mc-color-surface);
      padding: 0.5rem 0.875rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-weight: 700;
    }

    .mc-inv-list-card,
    .mc-inv-form-card {
      overflow: hidden;
    }

    .mc-inv-list {
      list-style: none;
      margin: 0;
      padding: 0;
      max-height: 62vh;
      overflow-y: auto;
    }

    .mc-inv-list-row {
      padding: 0.45rem 0.85rem;
      border-bottom: 1px solid var(--mc-color-slate-100);
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
      cursor: pointer;
      font-weight: 500;
    }

    .mc-inv-list-row-active {
      background: var(--mc-color-teal-50);
    }

    .mc-inv-sub {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-inv-empty {
      padding: var(--mc-space-4);
      color: var(--mc-color-slate-600);
      font-size: var(--mc-font-size-xs);
      text-align: center;
    }

    .mc-inv-banner {
      margin: var(--mc-space-3) var(--mc-space-4) 0;
      padding: var(--mc-space-2) var(--mc-space-3);
      border-radius: var(--mc-radius-xs);
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
    }

    .mc-inv-banner-err {
      background: #fef2f2;
      color: #991b1b;
      border: 1px solid #fecaca;
    }

    .mc-inv-banner-ok {
      background: var(--mc-color-teal-50);
      color: var(--mc-color-pressed-teal);
      border: 1px solid var(--mc-color-teal-100);
    }

    .mc-inv-confirm-bar {
      margin: var(--mc-space-3) var(--mc-space-4) 0;
      padding: var(--mc-space-2) var(--mc-space-3);
      background: #fff5f5;
      border: 1px solid var(--mc-color-danger-600);
      border-radius: var(--mc-radius-xs);
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      color: #8f1d1d;
    }

    .mc-inv-form {
      padding: var(--mc-space-4);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-inv-row-2 {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-inv-row-3 {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-inv-footer {
      border-top: var(--mc-border-subtle);
      padding-top: var(--mc-space-3);
      display: flex;
      justify-content: space-between;
      align-items: center;
    }

    .mc-inv-hint {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      font-weight: 500;
    }

    .mc-inv-btns {
      display: flex;
      gap: var(--mc-space-2);
    }
  `,
})
export class UomWorkbenchComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);

  readonly inventoryStore = inject(InventoryStore);
  readonly companyContext = inject(CompanyContextStore);
  private readonly route = inject(ActivatedRoute);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly destroyRef = inject(DestroyRef);

  private readonly symbolInputRef = viewChild<ElementRef<HTMLInputElement>>('symbolInput');

  readonly uqcOptions = GST_UQC_OPTIONS;
  readonly editingId = signal<string | null>(null);
  readonly editingVersionNo = signal<number>(1);
  readonly confirmDeleteOpen = signal<boolean>(false);
  readonly uomType = signal<UomType>('SIMPLE');
  readonly saving = signal<boolean>(false);
  readonly errorMsg = signal<string | null>(null);
  readonly savedMsg = signal<string | null>(null);

  symbol = '';
  formalName = '';
  gstUqcCode = 'NOS';
  decimalPlaces = 0;
  firstUomId = '';
  conversionFactor = '10';
  secondUomId = '';

  readonly simpleUoms = computed(() =>
    this.inventoryStore.uoms().filter((u) => u.uomType === 'SIMPLE'),
  );

  constructor() {
    effect(() => {
      const cid = this.companyContext.activeCompany()?.id;
      if (cid) {
        void this.inventoryStore.ensureLoaded(cid);
      }
    });
  }

  async ngOnInit(): Promise<void> {
    const scope = this.embeddedOverlay() ? 'MODAL' : 'SCREEN';
    const isTop = (): boolean =>
      !this.editLogModal.isOpen() && (!this.navStack.hasOverlays() || this.embeddedOverlay());
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'screen.accept',
        scope,
        () => {
          void this.saveUom();
        },
        isTop,
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          this.requestDelete();
        },
        () => isTop() && Boolean(this.editingId()),
      ),
      this.shortcutRegistry.bindHandler(
        'audit.editLog',
        scope,
        () => {
          this.openEditLog();
        },
        () => isTop() && Boolean(this.editingId()),
      ),
      this.draftCoordinator.registerAsyncDraftSaver(async () => {
        await this.saveUom();
        return !this.errorMsg();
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

    await this.inventoryStore.ensureLoaded();
    initialized = true;
    const qpm = this.route.snapshot.queryParamMap;
    this.applyRouteParams(qpm.get('mode'), qpm.get('id'));
  }

  private applyRouteParams(mode: string | null, id: string | null): void {
    const uoms = this.inventoryStore.uoms();
    if (id) {
      const found = uoms.find((u) => u.id === id);
      if (found) {
        this.selectForAlter(found);
        return;
      }
    }
    if (mode === 'alter' && uoms.length > 0) {
      this.selectForAlter(uoms[0]);
      return;
    }
    this.resetToCreate();
  }

  markDirty(): void {
    this.companyContext.setHasUnsavedDraft(true);
  }

  onUomTypeChange(nextType: UomType): void {
    this.uomType.set(nextType);
    if (nextType === 'COMPOUND') {
      const simples = this.simpleUoms();
      if (!this.firstUomId && simples[0]) {
        this.firstUomId = simples[0].id;
      }
      if (!this.secondUomId || this.secondUomId === this.firstUomId) {
        this.secondUomId = simples.find((u) => u.id !== this.firstUomId)?.id ?? '';
      }
    }
    this.markDirty();
  }

  openEditLog(): void {
    const id = this.editingId();
    if (!id) return;
    this.editLogModal.open({
      entityType: 'UOM',
      entityId: id,
      entityLabel: this.symbol,
    });
  }

  resetToCreate(): void {
    const simples = this.simpleUoms();
    this.editingId.set(null);
    this.editingVersionNo.set(1);
    this.confirmDeleteOpen.set(false);
    this.uomType.set('SIMPLE');
    this.symbol = '';
    this.formalName = '';
    this.gstUqcCode = 'NOS';
    this.decimalPlaces = 0;
    this.firstUomId = simples[0]?.id ?? '';
    this.conversionFactor = '10';
    this.secondUomId = simples[1]?.id ?? '';
    this.errorMsg.set(null);
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => this.symbolInputRef()?.nativeElement.focus());
  }

  selectForAlter(u: UomMaster): void {
    this.editingId.set(u.id);
    this.editingVersionNo.set(u.versionNo);
    this.confirmDeleteOpen.set(false);
    this.uomType.set(u.uomType);
    this.symbol = u.symbol;
    this.formalName = u.formalName ?? '';
    this.gstUqcCode = u.gstUqcCode ?? 'NOS';
    this.decimalPlaces = u.decimalPlaces;
    this.firstUomId = u.firstUomId ?? '';
    this.conversionFactor = u.conversionFactor ?? '10';
    this.secondUomId = u.secondUomId ?? '';
    this.errorMsg.set(null);
    this.savedMsg.set(null);
    this.companyContext.setHasUnsavedDraft(false);
  }

  async saveUom(): Promise<void> {
    if (this.saving()) return;
    const cleanSymbol = this.symbol.trim();
    if (!cleanSymbol) {
      this.errorMsg.set('Unit Symbol is required.');
      return;
    }
    if (this.uomType() === 'COMPOUND') {
      if (!this.firstUomId || !this.secondUomId) {
        this.errorMsg.set('Compound Unit requires both First Unit and Second Unit.');
        return;
      }
      if (this.firstUomId === this.secondUomId) {
        this.errorMsg.set('First Unit and Second Unit must be different.');
        return;
      }
    }

    this.saving.set(true);
    this.errorMsg.set(null);
    this.savedMsg.set(null);
    try {
      const payload = {
        uomType: this.uomType(),
        symbol: cleanSymbol,
        formalName: this.uomType() === 'SIMPLE' ? this.formalName.trim() || cleanSymbol : null,
        gstUqcCode: this.uomType() === 'SIMPLE' ? this.gstUqcCode : null,
        decimalPlaces: Math.min(6, Math.max(0, Math.trunc(this.decimalPlaces))),
        firstUomId: this.uomType() === 'COMPOUND' ? this.firstUomId : null,
        conversionFactor:
          this.uomType() === 'COMPOUND' ? this.conversionFactor.trim() || '1' : null,
        secondUomId: this.uomType() === 'COMPOUND' ? this.secondUomId : null,
      };
      const id = this.editingId();
      if (id) {
        const updated = await this.inventoryStore.updateUom(id, payload, this.editingVersionNo());
        this.editingVersionNo.set(updated.versionNo);
        this.savedMsg.set(`Updated Unit "${updated.symbol}".`);
      } else {
        const created = await this.inventoryStore.createUom(payload);
        this.resetToCreate();
        this.savedMsg.set(`Created Unit "${created.symbol}".`);
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.errorMsg.set(extractApiErrorMessage(err, 'Unable to save Unit.'));
    } finally {
      this.saving.set(false);
    }
  }

  requestDelete(): void {
    if (!this.editingId() || this.saving()) return;
    this.confirmDeleteOpen.set(true);
  }

  async confirmDelete(): Promise<void> {
    this.confirmDeleteOpen.set(false);
    await this.deleteCurrent();
  }

  async deleteCurrent(): Promise<void> {
    const id = this.editingId();
    if (!id || this.saving()) return;
    this.saving.set(true);
    try {
      await this.inventoryStore.deleteUom(id);
      this.resetToCreate();
      this.savedMsg.set('Deleted Unit.');
    } catch (err: unknown) {
      this.errorMsg.set(extractApiErrorMessage(err, 'Unable to delete Unit.'));
    } finally {
      this.saving.set(false);
    }
  }
}
