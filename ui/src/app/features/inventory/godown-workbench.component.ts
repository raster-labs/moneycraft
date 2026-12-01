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
import {
  TypeaheadOption,
  TypeaheadSelectComponent,
} from '../../shared/components/typeahead-select/typeahead-select.component';
import { GridCellNavDirective } from '../../shared/directives/grid-cell-nav.directive';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { SecondaryMasterModalService } from '../masters/secondary-master-modal.service';
import { EditLogModalService } from '../statutory/edit-log-modal.service';
import { GodownMaster } from './inventory.models';
import { InventoryStore } from './inventory.store';

@Component({
  selector: 'mc-godown-workbench',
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
    <div class="mc-inv-wb-grid">
      <!-- Left Hierarchical Godowns List -->
      <section class="mc-card mc-inv-list-card" aria-label="List of Godowns / Locations">
        <div class="mc-inv-card-head">
          <span>Godowns / Locations ({{ inventoryStore.godowns().length }})</span>
          <button type="button" class="mc-btn" (click)="resetToCreate()">+ New Godown</button>
        </div>

        <ul class="mc-inv-list" role="listbox">
          @for (g of inventoryStore.godowns(); track g.id) {
            <li
              role="option"
              class="mc-inv-list-row"
              [class.mc-inv-list-row-active]="editingId() === g.id"
              [attr.aria-selected]="editingId() === g.id"
              (click)="selectForAlter(g)"
            >
              <div>
                <strong>{{ g.name }}</strong>
                @if (g.parentGodownName) {
                  <span class="mc-inv-sub"> &bull; Under {{ g.parentGodownName }}</span>
                }
              </div>
              @if (g.isSystemGodown) {
                <span class="mc-badge mc-badge-jade">System Main</span>
              } @else if (g.aliasCode) {
                <mc-code-badge [code]="g.aliasCode" />
              }
            </li>
          } @empty {
            <li class="mc-inv-empty">Main Location + custom warehouses/bins appear here.</li>
          }
        </ul>
      </section>

      <!-- Right Creation / Alteration Form -->
      <section class="mc-card mc-inv-form-card" aria-label="Godown Creation / Alteration">
        <header class="mc-inv-card-head">
          <span data-testid="godown-form-heading">
            {{ editingId() ? 'Godown Alteration' : 'Godown Creation' }}
          </span>
          <div class="mc-inv-btns">
            @if (editingId()) {
              <button
                type="button"
                class="mc-btn"
                data-testid="godown-edit-log-btn"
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
          <div class="mc-inv-banner mc-inv-banner-err" data-testid="godown-error" role="alert">{{ err }}</div>
        }
        @if (savedMsg(); as ok) {
          <div class="mc-inv-banner mc-inv-banner-ok" data-testid="godown-status" role="status">{{ ok }}</div>
        }
        @if (confirmDeleteOpen() && editingId() && !editingIsSystem()) {
          <div class="mc-inv-confirm-bar" data-testid="godown-delete-confirm" role="alertdialog">
            <span>Delete Godown <strong>{{ name }}</strong>?</span>
            <div class="mc-inv-btns">
              <button
                type="button"
                class="mc-btn mc-btn-danger"
                data-testid="godown-confirm-delete-yes"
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

        <form class="mc-inv-form" data-mc-nav-container (ngSubmit)="saveGodown()">
          <div class="mc-inv-row-2">
            <div>
              <label class="mc-field-label" for="gd-name">Godown / Location Name</label>
              <input
                #nameInput
                id="gd-name"
                type="text"
                name="name"
                class="mc-input"
                data-testid="godown-name-input"
                mcGridCellNav
                [readOnly]="editingIsSystem()"
                [(ngModel)]="name"
                (ngModelChange)="markDirty()"
                required
              />
            </div>

            <div>
              <label class="mc-field-label" for="gd-alias">Alias</label>
              <input
                id="gd-alias"
                type="text"
                name="aliasCode"
                class="mc-input mc-code"
                mcGridCellNav
                [(ngModel)]="aliasCode"
                (ngModelChange)="markDirty()"
              />
            </div>
          </div>

          <div class="mc-inv-row-2">
            <div>
              <label class="mc-field-label" for="gd-under">Under</label>
              <mc-typeahead-select
                inputId="gd-under"
                listTitle="List of Godowns"
                [options]="availableParentGodownOptions()"
                [selectedId]="parentGodownId() ?? '__PRIMARY__'"
                [allowInlineCreate]="false"
                (optionSelected)="parentGodownId.set($event.id === '__PRIMARY__' ? null : $event.id); markDirty()"
                (alterRequested)="openParentGodownAlter($event)"
              />
            </div>

            <div>
              <label class="mc-field-label" for="gd-addr">Address (Optional)</label>
              <input
                id="gd-addr"
                type="text"
                name="address"
                class="mc-input"
                mcGridCellNav
                [(ngModel)]="address"
                (ngModelChange)="markDirty()"
                placeholder="Warehouse / Bin physical address"
              />
            </div>
          </div>

          <div class="mc-inv-checks">
            <label class="mc-inv-check">
              <input
                type="checkbox"
                name="allowStorageOfMaterials"
                [(ngModel)]="allowStorageOfMaterials"
                (ngModelChange)="markDirty()"
              />
              <span>Allow storage of materials</span>
            </label>
            <label class="mc-inv-check">
              <input
                type="checkbox"
                name="ourStockWithThirdParty"
                [(ngModel)]="ourStockWithThirdParty"
                (ngModelChange)="markDirty()"
              />
              <span>Our stock with third party (Job Work Out)</span>
            </label>
            <label class="mc-inv-check">
              <input
                type="checkbox"
                name="thirdPartyStockWithUs"
                [(ngModel)]="thirdPartyStockWithUs"
                (ngModelChange)="markDirty()"
              />
              <span>Third party stock with us (Job Work In)</span>
            </label>
          </div>

          <footer class="mc-inv-footer">
            <span class="mc-inv-hint">
              Protected <strong>Main Location</strong> name &amp; active status cannot be modified or deleted.
            </span>
            <div class="mc-inv-btns">
              @if (editingId()) {
                <button
                  type="button"
                  class="mc-btn mc-btn-danger"
                  data-testid="delete-godown-btn"
                  [disabled]="editingIsSystem() || saving() || companyContext.quarantined()"
                  (click)="requestDelete()"
                >
                  <span class="mc-key-alt">D</span>: Delete
                </button>
              }
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="godown-save-btn"
                [disabled]="saving() || companyContext.quarantined()"
                (click)="saveGodown()"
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

    .mc-inv-checks {
      display: flex;
      flex-wrap: wrap;
      gap: var(--mc-space-4);
      padding: var(--mc-space-2) var(--mc-space-3);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
    }

    .mc-inv-check {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      font-weight: 500;
      cursor: pointer;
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
export class GodownWorkbenchComponent implements OnInit {
  readonly embeddedOverlay = input<boolean>(false);

  readonly inventoryStore = inject(InventoryStore);
  readonly companyContext = inject(CompanyContextStore);
  private readonly route = inject(ActivatedRoute);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly secondaryModal = inject(SecondaryMasterModalService);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly destroyRef = inject(DestroyRef);

  private readonly nameInputRef = viewChild<ElementRef<HTMLInputElement>>('nameInput');

  readonly editingId = signal<string | null>(null);
  readonly editingVersionNo = signal<number>(1);
  readonly editingIsSystem = signal<boolean>(false);
  readonly confirmDeleteOpen = signal<boolean>(false);
  readonly parentGodownId = signal<string | null>(null);
  readonly saving = signal<boolean>(false);
  readonly errorMsg = signal<string | null>(null);
  readonly savedMsg = signal<string | null>(null);

  name = '';
  aliasCode = '';
  address = '';
  allowStorageOfMaterials = true;
  ourStockWithThirdParty = false;
  thirdPartyStockWithUs = false;

  readonly availableParentGodownOptions = computed<readonly TypeaheadOption[]>(() => {
    const editingId = this.editingId();
    if (!editingId) return this.inventoryStore.parentGodownOptions();
    const all = this.inventoryStore.godowns();
    const excluded = new Set<string>([editingId]);
    let added = true;
    while (added) {
      added = false;
      for (const g of all) {
        if (g.parentGodownId && excluded.has(g.parentGodownId) && !excluded.has(g.id)) {
          excluded.add(g.id);
          added = true;
        }
      }
    }
    return this.inventoryStore.parentGodownOptions().filter((o) => !excluded.has(o.id));
  });

  constructor() {
    effect(() => {
      const cid = this.companyContext.activeCompany()?.id;
      if (cid) void this.inventoryStore.ensureLoaded(cid);
    });
  }

  async ngOnInit(): Promise<void> {
    const scope = this.embeddedOverlay() ? 'MODAL' : 'SCREEN';
    const isTop = (): boolean =>
      !this.secondaryModal.isOpen() &&
      !this.editLogModal.isOpen() &&
      (!this.navStack.hasOverlays() || this.embeddedOverlay());
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'screen.accept',
        scope,
        () => {
          void this.saveGodown();
        },
        isTop,
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          this.requestDelete();
        },
        () => isTop() && Boolean(this.editingId()) && !this.editingIsSystem(),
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
        await this.saveGodown();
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
    const list = this.inventoryStore.godowns();
    if (id) {
      const found = list.find((g) => g.id === id);
      if (found) {
        this.selectForAlter(found);
        return;
      }
    }
    if (mode === 'alter' && list.length > 0) {
      this.selectForAlter(list[0]);
      return;
    }
    this.resetToCreate();
  }

  markDirty(): void {
    this.companyContext.setHasUnsavedDraft(true);
  }

  openParentGodownAlter(opt: TypeaheadOption): void {
    if (opt.id === '__PRIMARY__') return;
    void this.secondaryModal.openAlter('GODOWN', opt.id);
  }

  openEditLog(): void {
    const id = this.editingId();
    if (!id) return;
    this.editLogModal.open({
      entityType: 'GODOWN',
      entityId: id,
      entityLabel: this.name,
    });
  }

  resetToCreate(): void {
    this.editingId.set(null);
    this.editingVersionNo.set(1);
    this.editingIsSystem.set(false);
    this.confirmDeleteOpen.set(false);
    this.name = '';
    this.aliasCode = '';
    this.parentGodownId.set(null);
    this.address = '';
    this.allowStorageOfMaterials = true;
    this.ourStockWithThirdParty = false;
    this.thirdPartyStockWithUs = false;
    this.errorMsg.set(null);
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => this.nameInputRef()?.nativeElement.focus());
  }

  selectForAlter(g: GodownMaster): void {
    this.editingId.set(g.id);
    this.editingVersionNo.set(g.versionNo);
    this.editingIsSystem.set(g.isSystemGodown);
    this.confirmDeleteOpen.set(false);
    this.name = g.name;
    this.aliasCode = g.aliasCode ?? '';
    this.parentGodownId.set(g.parentGodownId);
    this.address = g.address ?? '';
    this.allowStorageOfMaterials = g.allowStorageOfMaterials;
    this.ourStockWithThirdParty = g.ourStockWithThirdParty;
    this.thirdPartyStockWithUs = g.thirdPartyStockWithUs;
    this.errorMsg.set(null);
    this.savedMsg.set(null);
    this.companyContext.setHasUnsavedDraft(false);
  }

  async saveGodown(): Promise<void> {
    if (this.saving()) return;
    const cleanName = this.name.trim();
    if (!cleanName) {
      this.errorMsg.set('Godown Name is required.');
      return;
    }
    const id = this.editingId();
    if (id && this.parentGodownId() === id) {
      this.errorMsg.set('A Godown cannot be its own parent.');
      return;
    }

    this.saving.set(true);
    this.errorMsg.set(null);
    this.savedMsg.set(null);
    try {
      const payload = {
        name: cleanName,
        aliasCode: this.aliasCode.trim() || null,
        parentGodownId: this.parentGodownId(),
        address: this.address.trim() || null,
        allowStorageOfMaterials: this.allowStorageOfMaterials,
        ourStockWithThirdParty: this.ourStockWithThirdParty,
        thirdPartyStockWithUs: this.thirdPartyStockWithUs,
        active: true,
      };
      if (id) {
        const updated = await this.inventoryStore.updateGodown(
          id,
          payload,
          this.editingVersionNo(),
        );
        this.editingVersionNo.set(updated.versionNo);
        this.savedMsg.set(`Updated Godown "${updated.name}".`);
      } else {
        const created = await this.inventoryStore.createGodown(payload);
        this.resetToCreate();
        this.savedMsg.set(`Created Godown "${created.name}".`);
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.errorMsg.set(extractApiErrorMessage(err, 'Unable to save Godown.'));
    } finally {
      this.saving.set(false);
    }
  }

  requestDelete(): void {
    if (!this.editingId() || this.editingIsSystem() || this.saving()) return;
    this.confirmDeleteOpen.set(true);
  }

  async confirmDelete(): Promise<void> {
    this.confirmDeleteOpen.set(false);
    await this.deleteCurrent();
  }

  async deleteCurrent(): Promise<void> {
    const id = this.editingId();
    if (!id || this.editingIsSystem() || this.saving()) return;
    this.saving.set(true);
    try {
      await this.inventoryStore.deleteGodown(id);
      this.resetToCreate();
      this.savedMsg.set('Deleted Godown.');
    } catch (err: unknown) {
      this.errorMsg.set(extractApiErrorMessage(err, 'Unable to delete Godown.'));
    } finally {
      this.saving.set(false);
    }
  }
}
