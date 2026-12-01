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
import { StockCategoryMaster, StockGroupMaster } from './inventory.models';
import { InventoryStore } from './inventory.store';

@Component({
  selector: 'mc-stock-group-workbench',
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
      <!-- Left List of Stock Groups / Categories -->
      <section class="mc-card mc-inv-list-card" aria-label="List of Stock Groups and Categories">
        <div class="mc-inv-card-head">
          <div class="mc-tab-row">
            <button
              type="button"
              class="mc-tab-pill"
              [class.mc-tab-pill-active]="activeTab() === 'GROUPS'"
              (click)="switchTab('GROUPS')"
            >
              Stock Groups ({{ inventoryStore.stockGroups().length }})
            </button>
            <button
              type="button"
              class="mc-tab-pill"
              [class.mc-tab-pill-active]="activeTab() === 'CATEGORIES'"
              (click)="switchTab('CATEGORIES')"
            >
              Categories ({{ inventoryStore.stockCategories().length }})
            </button>
          </div>
          <button type="button" class="mc-btn" (click)="resetToCreate()">+ New</button>
        </div>

        @if (activeTab() === 'GROUPS') {
          <ul class="mc-inv-list" role="listbox">
            @for (sg of inventoryStore.stockGroups(); track sg.id) {
              <li
                role="option"
                class="mc-inv-list-row"
                [class.mc-inv-list-row-active]="editingGroupId() === sg.id"
                [attr.aria-selected]="editingGroupId() === sg.id"
                (click)="selectGroup(sg)"
              >
                <div>
                  <strong>{{ sg.name }}</strong>
                  @if (sg.gstRatePct) {
                    <span class="mc-inv-sub"> &bull; GST {{ sg.gstRatePct }}%</span>
                  }
                </div>
                @if (sg.hsnSacCode) {
                  <mc-code-badge [code]="sg.hsnSacCode" />
                }
              </li>
            } @empty {
              <li class="mc-inv-empty">No Stock Groups defined yet.</li>
            }
          </ul>
        } @else {
          <ul class="mc-inv-list" role="listbox">
            @for (sc of inventoryStore.stockCategories(); track sc.id) {
              <li
                role="option"
                class="mc-inv-list-row"
                [class.mc-inv-list-row-active]="editingCategoryId() === sc.id"
                [attr.aria-selected]="editingCategoryId() === sc.id"
                (click)="selectCategory(sc)"
              >
                <strong>{{ sc.name }}</strong>
                @if (sc.aliasCode) {
                  <mc-code-badge [code]="sc.aliasCode" />
                }
              </li>
            } @empty {
              <li class="mc-inv-empty">No Stock Categories defined yet.</li>
            }
          </ul>
        }
      </section>

      <!-- Right Creation / Alteration Form -->
      <section class="mc-card mc-inv-form-card" aria-label="Stock Group or Category Form">
        <header class="mc-inv-card-head">
          <span data-testid="sg-form-heading">
            @if (activeTab() === 'GROUPS') {
              {{ editingGroupId() ? 'Stock Group Alteration' : 'Stock Group Creation' }}
            } @else {
              {{ editingCategoryId() ? 'Stock Category Alteration' : 'Stock Category Creation' }}
            }
          </span>
          <div class="mc-inv-head-btns">
            @if (hasEditingEntity()) {
              <button
                type="button"
                class="mc-btn"
                data-testid="sg-edit-log-btn"
                (click)="openActiveEditLog()"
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
          <div class="mc-inv-banner mc-inv-banner-err" data-testid="sg-error" role="alert">{{ err }}</div>
        }
        @if (savedMsg(); as ok) {
          <div class="mc-inv-banner mc-inv-banner-ok" data-testid="sg-status" role="status">{{ ok }}</div>
        }
        @if (confirmDeleteOpen()) {
          <div class="mc-inv-confirm-bar" data-testid="sg-delete-confirm" role="alertdialog">
            <span>
              Delete {{ activeTab() === 'GROUPS' ? 'Stock Group' : 'Stock Category' }}
              <strong>{{ activeTab() === 'GROUPS' ? groupName : categoryName }}</strong>?
            </span>
            <div class="mc-inv-head-btns">
              <button
                type="button"
                class="mc-btn mc-btn-danger"
                data-testid="sg-confirm-delete-yes"
                (click)="confirmDeleteActive()"
              >
                Confirm Delete
              </button>
              <button type="button" class="mc-btn" (click)="confirmDeleteOpen.set(false)">
                Cancel
              </button>
            </div>
          </div>
        }

        @if (activeTab() === 'GROUPS') {
          <form class="mc-inv-form" data-mc-nav-container (ngSubmit)="saveActiveForm()">
            <div class="mc-inv-row-2">
              <div>
                <label class="mc-field-label" for="sg-name">Stock Group Name</label>
                <input
                  #nameInput
                  id="sg-name"
                  type="text"
                  name="groupName"
                  class="mc-input"
                  mcGridCellNav
                  [(ngModel)]="groupName"
                  (ngModelChange)="markDirty()"
                  required
                />
              </div>
              <div>
                <label class="mc-field-label" for="sg-alias">Alias</label>
                <input
                  id="sg-alias"
                  type="text"
                  name="groupAlias"
                  class="mc-input mc-code"
                  mcGridCellNav
                  [(ngModel)]="groupAlias"
                  (ngModelChange)="markDirty()"
                />
              </div>
            </div>

            <div class="mc-inv-row-2">
              <div>
                <label class="mc-field-label" for="sg-under">Under</label>
                <mc-typeahead-select
                  inputId="sg-under"
                  listTitle="List of Stock Groups"
                  [options]="availableParentGroupOptions()"
                  [selectedId]="parentStockGroupId() ?? '__PRIMARY__'"
                  [allowInlineCreate]="false"
                  (optionSelected)="parentStockGroupId.set($event.id === '__PRIMARY__' ? null : $event.id); markDirty()"
                  (alterRequested)="openParentGroupAlter($event)"
                />
              </div>
              <label class="mc-inv-check-card">
                <input
                  type="checkbox"
                  name="shouldQuantitiesOfItemsBeAdded"
                  [(ngModel)]="shouldQuantitiesOfItemsBeAdded"
                  (ngModelChange)="markDirty()"
                />
                <span>Should quantities of items be added</span>
              </label>
            </div>

            <div class="mc-inv-row-3">
              <div>
                <label class="mc-field-label" for="sg-hsn">Inherited HSN / SAC Code</label>
                <input
                  id="sg-hsn"
                  type="text"
                  name="hsnSacCode"
                  class="mc-input mc-code"
                  mcGridCellNav
                  [(ngModel)]="hsnSacCode"
                  (ngModelChange)="markDirty()"
                  placeholder="9018"
                />
              </div>
              <div>
                <label class="mc-field-label" for="sg-gst">Inherited GST Rate (%)</label>
                <input
                  id="sg-gst"
                  type="text"
                  name="gstRatePct"
                  class="mc-input mc-amount"
                  mcGridCellNav
                  [(ngModel)]="gstRatePct"
                  (ngModelChange)="markDirty()"
                  placeholder="12"
                />
              </div>
              <div>
                <label class="mc-field-label" for="sg-cess">Compensation Cess (%)</label>
                <input
                  id="sg-cess"
                  type="text"
                  name="cessRatePct"
                  class="mc-input mc-amount"
                  mcGridCellNav
                  [(ngModel)]="cessRatePct"
                  (ngModelChange)="markDirty()"
                  placeholder="0"
                />
              </div>
            </div>

            <footer class="mc-inv-footer">
              <div>
                @if (editingGroupId()) {
                  <button
                    type="button"
                    class="mc-btn mc-btn-danger"
                    data-testid="delete-stock-group-btn"
                    [disabled]="saving() || companyContext.quarantined()"
                    (click)="requestDeleteActive()"
                  >
                    <span class="mc-key-alt">D</span>: Delete
                  </button>
                } @else {
                  <span class="mc-inv-hint">6-Tier GST Inheritance: Stock Group feeds child Stock Items</span>
                }
              </div>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="stock-group-save-btn"
                [disabled]="saving() || companyContext.quarantined()"
                (click)="saveActiveForm()"
              >
                Accept (<span class="mc-key-ctrl">A</span>)
              </button>
            </footer>
          </form>
        } @else {
          <form class="mc-inv-form" data-mc-nav-container (ngSubmit)="saveActiveForm()">
            <div class="mc-inv-row-2">
              <div>
                <label class="mc-field-label" for="sc-name">Stock Category Name</label>
                <input
                  #nameInput
                  id="sc-name"
                  type="text"
                  name="categoryName"
                  class="mc-input"
                  mcGridCellNav
                  [(ngModel)]="categoryName"
                  (ngModelChange)="markDirty()"
                  required
                />
              </div>
              <div>
                <label class="mc-field-label" for="sc-alias">Alias</label>
                <input
                  id="sc-alias"
                  type="text"
                  name="categoryAlias"
                  class="mc-input mc-code"
                  mcGridCellNav
                  [(ngModel)]="categoryAlias"
                  (ngModelChange)="markDirty()"
                />
              </div>
            </div>

            <div>
              <label class="mc-field-label" for="sc-under">Under</label>
              <mc-typeahead-select
                inputId="sc-under"
                listTitle="List of Stock Categories"
                [options]="availableParentCategoryOptions()"
                [selectedId]="parentStockCategoryId() ?? '__PRIMARY__'"
                [allowInlineCreate]="false"
                (optionSelected)="parentStockCategoryId.set($event.id === '__PRIMARY__' ? null : $event.id); markDirty()"
                (alterRequested)="openParentCategoryAlter($event)"
              />
            </div>

            <footer class="mc-inv-footer">
              <div>
                @if (editingCategoryId()) {
                  <button
                    type="button"
                    class="mc-btn mc-btn-danger"
                    data-testid="delete-stock-category-btn"
                    [disabled]="saving() || companyContext.quarantined()"
                    (click)="requestDeleteActive()"
                  >
                    <span class="mc-key-alt">D</span>: Delete
                  </button>
                } @else {
                  <span class="mc-inv-hint">Parallel Stock Category reporting dimension</span>
                }
              </div>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="stock-category-save-btn"
                [disabled]="saving() || companyContext.quarantined()"
                (click)="saveActiveForm()"
              >
                Accept (<span class="mc-key-ctrl">A</span>)
              </button>
            </footer>
          </form>
        }
      </section>
    </div>
  `,
  styles: `
    .mc-inv-wb-grid {
      display: grid;
      grid-template-columns: minmax(280px, 360px) minmax(0, 1fr);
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
      gap: var(--mc-space-2);
    }

    .mc-inv-head-btns {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-tab-row {
      display: flex;
      gap: 4px;
    }

    .mc-tab-pill {
      background: rgba(255, 255, 255, 0.12);
      border: 1px solid rgba(255, 255, 255, 0.24);
      color: var(--mc-color-surface);
      border-radius: var(--mc-radius-xs);
      padding: 0.14rem 0.5rem;
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      cursor: pointer;
    }

    .mc-tab-pill-active {
      background: var(--mc-color-verdigris-teal);
      border-color: var(--mc-color-mint-signal);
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
      align-items: end;
    }

    .mc-inv-row-3 {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-inv-check-card {
      padding: 0.45rem 0.65rem;
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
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
  `,
})
export class StockGroupWorkbenchComponent implements OnInit {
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

  readonly activeTab = signal<'GROUPS' | 'CATEGORIES'>('GROUPS');
  readonly editingGroupId = signal<string | null>(null);
  readonly editingCategoryId = signal<string | null>(null);
  readonly editingVersionNo = signal<number>(1);
  readonly parentStockGroupId = signal<string | null>(null);
  readonly parentStockCategoryId = signal<string | null>(null);
  readonly confirmDeleteOpen = signal<boolean>(false);
  readonly saving = signal<boolean>(false);
  readonly errorMsg = signal<string | null>(null);
  readonly savedMsg = signal<string | null>(null);

  groupName = '';
  groupAlias = '';
  shouldQuantitiesOfItemsBeAdded = true;
  hsnSacCode = '';
  gstRatePct = '';
  cessRatePct = '';

  categoryName = '';
  categoryAlias = '';

  readonly hasEditingEntity = computed(() =>
    this.activeTab() === 'GROUPS'
      ? Boolean(this.editingGroupId())
      : Boolean(this.editingCategoryId()),
  );

  readonly availableParentGroupOptions = computed<readonly TypeaheadOption[]>(() => {
    const editingId = this.editingGroupId();
    if (!editingId) return this.inventoryStore.parentStockGroupOptions();
    const all = this.inventoryStore.stockGroups();
    const excluded = new Set<string>([editingId]);
    let added = true;
    while (added) {
      added = false;
      for (const item of all) {
        if (item.parentStockGroupId && excluded.has(item.parentStockGroupId) && !excluded.has(item.id)) {
          excluded.add(item.id);
          added = true;
        }
      }
    }
    return this.inventoryStore.parentStockGroupOptions().filter((o) => !excluded.has(o.id));
  });

  readonly availableParentCategoryOptions = computed<readonly TypeaheadOption[]>(() => {
    const editingId = this.editingCategoryId();
    if (!editingId) return this.inventoryStore.parentStockCategoryOptions();
    const all = this.inventoryStore.stockCategories();
    const excluded = new Set<string>([editingId]);
    let added = true;
    while (added) {
      added = false;
      for (const item of all) {
        if (
          item.parentStockCategoryId &&
          excluded.has(item.parentStockCategoryId) &&
          !excluded.has(item.id)
        ) {
          excluded.add(item.id);
          added = true;
        }
      }
    }
    return this.inventoryStore.parentStockCategoryOptions().filter((o) => !excluded.has(o.id));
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
          void this.saveActiveForm();
        },
        isTop,
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          this.requestDeleteActive();
        },
        () => isTop() && this.hasEditingEntity(),
      ),
      this.shortcutRegistry.bindHandler(
        'audit.editLog',
        scope,
        () => {
          this.openActiveEditLog();
        },
        () => isTop() && this.hasEditingEntity(),
      ),
      this.draftCoordinator.registerAsyncDraftSaver(async () => {
        await this.saveActiveForm();
        return !this.errorMsg();
      }),
    ];

    let initialized = false;
    const qpSub = this.route.queryParamMap.subscribe((qpm) => {
      if (!initialized) return;
      this.applyRouteParams(qpm.get('mode'), qpm.get('tab'), qpm.get('id'));
    });

    this.destroyRef.onDestroy(() => {
      qpSub.unsubscribe();
      for (const d of disposers) d();
      this.companyContext.setHasUnsavedDraft(false);
    });

    await this.inventoryStore.ensureLoaded();
    initialized = true;
    const qpm = this.route.snapshot.queryParamMap;
    this.applyRouteParams(qpm.get('mode'), qpm.get('tab'), qpm.get('id'));
  }

  private applyRouteParams(mode: string | null, tab: string | null, id: string | null): void {
    if (tab === 'categories') {
      this.activeTab.set('CATEGORIES');
      const cats = this.inventoryStore.stockCategories();
      if (id) {
        const found = cats.find((c) => c.id === id);
        if (found) {
          this.selectCategory(found);
          return;
        }
      }
      if (mode === 'alter' && cats.length > 0) {
        this.selectCategory(cats[0]);
        return;
      }
      this.resetToCreate();
      return;
    }

    this.activeTab.set('GROUPS');
    const grps = this.inventoryStore.stockGroups();
    if (id) {
      const found = grps.find((g) => g.id === id);
      if (found) {
        this.selectGroup(found);
        return;
      }
    }
    if (mode === 'alter' && grps.length > 0) {
      this.selectGroup(grps[0]);
      return;
    }
    this.resetToCreate();
  }

  markDirty(): void {
    this.companyContext.setHasUnsavedDraft(true);
  }

  openParentGroupAlter(opt: TypeaheadOption): void {
    if (opt.id === '__PRIMARY__') return;
    void this.secondaryModal.openAlter('STOCK_GROUP', opt.id);
  }

  openParentCategoryAlter(opt: TypeaheadOption): void {
    if (opt.id === '__PRIMARY__') return;
    void this.secondaryModal.openAlter('STOCK_CATEGORY', opt.id);
  }

  openActiveEditLog(): void {
    if (this.activeTab() === 'GROUPS') {
      const id = this.editingGroupId();
      if (!id) return;
      this.editLogModal.open({
        entityType: 'STOCK_GROUP',
        entityId: id,
        entityLabel: this.groupName,
      });
    } else {
      const id = this.editingCategoryId();
      if (!id) return;
      this.editLogModal.open({
        entityType: 'STOCK_CATEGORY',
        entityId: id,
        entityLabel: this.categoryName,
      });
    }
  }

  switchTab(tab: 'GROUPS' | 'CATEGORIES'): void {
    this.activeTab.set(tab);
    this.resetToCreate();
  }

  resetToCreate(): void {
    this.editingGroupId.set(null);
    this.editingCategoryId.set(null);
    this.editingVersionNo.set(1);
    this.confirmDeleteOpen.set(false);
    this.groupName = '';
    this.groupAlias = '';
    this.parentStockGroupId.set(null);
    this.shouldQuantitiesOfItemsBeAdded = true;
    this.hsnSacCode = '';
    this.gstRatePct = '';
    this.cessRatePct = '';
    this.categoryName = '';
    this.categoryAlias = '';
    this.parentStockCategoryId.set(null);
    this.errorMsg.set(null);
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => this.nameInputRef()?.nativeElement.focus());
  }

  selectGroup(sg: StockGroupMaster): void {
    this.activeTab.set('GROUPS');
    this.editingGroupId.set(sg.id);
    this.editingVersionNo.set(sg.versionNo);
    this.confirmDeleteOpen.set(false);
    this.groupName = sg.name;
    this.groupAlias = sg.aliasCode ?? '';
    this.parentStockGroupId.set(sg.parentStockGroupId);
    this.shouldQuantitiesOfItemsBeAdded = sg.shouldQuantitiesOfItemsBeAdded;
    this.hsnSacCode = sg.hsnSacCode ?? '';
    this.gstRatePct = sg.gstRatePct ?? '';
    this.cessRatePct = sg.cessRatePct ?? '';
    this.errorMsg.set(null);
    this.savedMsg.set(null);
    this.companyContext.setHasUnsavedDraft(false);
  }

  selectCategory(sc: StockCategoryMaster): void {
    this.activeTab.set('CATEGORIES');
    this.editingCategoryId.set(sc.id);
    this.editingVersionNo.set(sc.versionNo);
    this.confirmDeleteOpen.set(false);
    this.categoryName = sc.name;
    this.categoryAlias = sc.aliasCode ?? '';
    this.parentStockCategoryId.set(sc.parentStockCategoryId);
    this.errorMsg.set(null);
    this.savedMsg.set(null);
    this.companyContext.setHasUnsavedDraft(false);
  }

  requestDeleteActive(): void {
    if (!this.hasEditingEntity() || this.saving()) return;
    this.confirmDeleteOpen.set(true);
  }

  async confirmDeleteActive(): Promise<void> {
    this.confirmDeleteOpen.set(false);
    if (this.saving()) return;
    this.saving.set(true);
    this.errorMsg.set(null);
    this.savedMsg.set(null);

    try {
      if (this.activeTab() === 'GROUPS') {
        const id = this.editingGroupId();
        if (!id) return;
        const label = this.groupName;
        await this.inventoryStore.deleteStockGroup(id);
        this.resetToCreate();
        this.savedMsg.set(`Deleted Stock Group "${label}".`);
      } else {
        const id = this.editingCategoryId();
        if (!id) return;
        const label = this.categoryName;
        await this.inventoryStore.deleteStockCategory(id);
        this.resetToCreate();
        this.savedMsg.set(`Deleted Stock Category "${label}".`);
      }
    } catch (err: unknown) {
      this.errorMsg.set(extractApiErrorMessage(err, 'Unable to delete master.'));
    } finally {
      this.saving.set(false);
    }
  }

  async saveActiveForm(): Promise<void> {
    if (this.saving()) return;
    this.saving.set(true);
    this.errorMsg.set(null);
    this.savedMsg.set(null);

    try {
      if (this.activeTab() === 'GROUPS') {
        const cleanName = this.groupName.trim();
        if (!cleanName) {
          this.errorMsg.set('Stock Group Name is required.');
          return;
        }
        const id = this.editingGroupId();
        if (id && this.parentStockGroupId() === id) {
          this.errorMsg.set('A Stock Group cannot be its own parent.');
          return;
        }
        const payload = {
          name: cleanName,
          aliasCode: this.groupAlias.trim() || null,
          parentStockGroupId: this.parentStockGroupId(),
          shouldQuantitiesOfItemsBeAdded: this.shouldQuantitiesOfItemsBeAdded,
          hsnSacCode: this.hsnSacCode.trim() || null,
          gstRatePct: this.gstRatePct.trim() || null,
          cessRatePct: this.cessRatePct.trim() || null,
        };
        if (id) {
          const updated = await this.inventoryStore.updateStockGroup(
            id,
            payload,
            this.editingVersionNo(),
          );
          this.editingVersionNo.set(updated.versionNo);
          this.savedMsg.set(`Updated Stock Group "${updated.name}".`);
        } else {
          const created = await this.inventoryStore.createStockGroup(payload);
          this.resetToCreate();
          this.savedMsg.set(`Created Stock Group "${created.name}".`);
        }
      } else {
        const cleanName = this.categoryName.trim();
        if (!cleanName) {
          this.errorMsg.set('Stock Category Name is required.');
          return;
        }
        const id = this.editingCategoryId();
        if (id && this.parentStockCategoryId() === id) {
          this.errorMsg.set('A Stock Category cannot be its own parent.');
          return;
        }
        const payload = {
          name: cleanName,
          aliasCode: this.categoryAlias.trim() || null,
          parentStockCategoryId: this.parentStockCategoryId(),
        };
        if (id) {
          const updated = await this.inventoryStore.updateStockCategory(
            id,
            payload,
            this.editingVersionNo(),
          );
          this.editingVersionNo.set(updated.versionNo);
          this.savedMsg.set(`Updated Stock Category "${updated.name}".`);
        } else {
          const created = await this.inventoryStore.createStockCategory(payload);
          this.resetToCreate();
          this.savedMsg.set(`Created Stock Category "${created.name}".`);
        }
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.errorMsg.set(extractApiErrorMessage(err, 'Unable to save master.'));
    } finally {
      this.saving.set(false);
    }
  }
}
