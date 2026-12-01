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
import { ChartOfAccountsStore } from './chart-of-accounts.store';
import { CostCategory, CostCentre } from './masters.models';
import { SecondaryMasterModalService } from './secondary-master-modal.service';

@Component({
  selector: 'mc-cost-centre-workbench',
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
    <div class="mc-cc-layout">
      <div class="mc-cc-header">
        <div>
          <h1>Cost Categories &amp; Cost Centres</h1>
          <p class="mc-cc-sub">
            Parallel Revenue &amp; Non-Revenue allocation categories and hierarchical Cost Centres.
          </p>
        </div>
        <div class="mc-cc-tabs">
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'centres'"
            (click)="activeTab.set('centres')"
          >
            Cost Centres
          </button>
          <button
            type="button"
            class="mc-btn"
            [class.mc-btn-primary]="activeTab() === 'categories'"
            (click)="activeTab.set('categories')"
          >
            Cost Categories
          </button>
          <a routerLink="/app/masters" class="mc-btn">Masters Hub</a>
        </div>
      </div>

      @if (statusMessage(); as msg) {
        <div class="mc-cc-status" data-testid="cc-status" role="status">{{ msg }}</div>
      }
      @if (formError(); as err) {
        <div class="mc-field-error mc-cc-err" data-testid="cc-error" role="alert">{{ err }}</div>
      }

      @if (activeTab() === 'centres') {
        <div class="mc-cc-split">
          <form
            class="mc-card mc-cc-form-card"
            data-mc-nav-container
            (ngSubmit)="saveCostCentre()"
          >
            <div class="mc-cc-card-head">
              <strong data-testid="cc-form-heading">
                {{ editingCentre() ? 'Cost Centre Alteration' : 'Cost Centre Creation' }}
              </strong>
              <div class="mc-cc-head-btns">
                @if (editingCentre(); as edCc) {
                  <button
                    type="button"
                    class="mc-btn"
                    data-testid="cc-edit-log-btn"
                    (click)="openCentreEditLog(edCc)"
                  >
                    Edit Log (<span class="mc-key-alt">Q</span>)
                  </button>
                }
                <button type="button" class="mc-btn" (click)="startCreateCentre()">+ New Centre</button>
              </div>
            </div>

            @if (confirmDeleteOpen() && editingCentre(); as delCc) {
              <div class="mc-cc-confirm-bar" data-testid="cc-delete-confirm" role="alertdialog">
                <span>Delete Cost Centre <strong>{{ delCc.name }}</strong>?</span>
                <div class="mc-cc-head-btns">
                  <button
                    type="button"
                    class="mc-btn mc-btn-danger"
                    data-testid="cc-confirm-delete-yes"
                    (click)="confirmDeleteCentre()"
                  >
                    Confirm Delete
                  </button>
                  <button type="button" class="mc-btn" (click)="confirmDeleteOpen.set(false)">
                    Cancel
                  </button>
                </div>
              </div>
            }

            <div class="mc-cc-grid-2">
              <div>
                <label class="mc-field-label" for="cc-category">
                  Category (<span class="mc-key-alt">C</span> = Create, Ctrl+Enter = Alter)
                </label>
                <mc-typeahead-select
                  inputId="cc-category"
                  listTitle="List of Cost Categories"
                  [options]="coaStore.costCategoryTypeaheadOptions()"
                  [selectedId]="centreCategoryId()"
                  [allowInlineCreate]="true"
                  (optionSelected)="onCategorySelected($event)"
                  (createRequested)="openInlineCategoryCreate($event)"
                  (alterRequested)="openInlineCategoryAlter($event)"
                />
              </div>

              <div>
                <label class="mc-field-label" for="cc-under">
                  Under (<span class="mc-key-alt">C</span> to create Parent Cost Centre)
                </label>
                <mc-typeahead-select
                  inputId="cc-under"
                  listTitle="List of Cost Centres"
                  [options]="availableParentCentreOptions()"
                  [selectedId]="centreParentId() ?? '__PRIMARY__'"
                  [allowInlineCreate]="true"
                  (optionSelected)="centreParentId.set($event.id === '__PRIMARY__' ? null : $event.id); markDirty()"
                  (createRequested)="openInlineParentCentre($event)"
                  (alterRequested)="openInlineParentCentreAlter($event)"
                />
              </div>
            </div>

            <div class="mc-cc-grid-2">
              <div>
                <label class="mc-field-label" for="cc-name">Name</label>
                <input
                  #centreNameInput
                  id="cc-name"
                  type="text"
                  name="centreName"
                  class="mc-input"
                  mcGridCellNav
                  [(ngModel)]="centreName"
                  (ngModelChange)="markDirty()"
                  required
                />
              </div>
              <div>
                <label class="mc-field-label" for="cc-alias">(Alias)</label>
                <input
                  id="cc-alias"
                  type="text"
                  name="centreAlias"
                  class="mc-input mc-code"
                  mcGridCellNav
                  [(ngModel)]="centreAlias"
                  (ngModelChange)="markDirty()"
                />
              </div>
            </div>

            <div class="mc-cc-footer">
              <div>
                @if (editingCentre()) {
                  <button
                    type="button"
                    class="mc-btn mc-btn-danger"
                    data-testid="delete-cc-btn"
                    [disabled]="saving() || companyContext.quarantined()"
                    (click)="requestDeleteCentre()"
                  >
                    <span class="mc-key-alt">D</span>: Delete
                  </button>
                }
              </div>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="accept-cc-btn"
                [disabled]="saving() || companyContext.quarantined()"
                (click)="saveCostCentre()"
              >
                Accept (<span class="mc-key-ctrl">A</span>)
              </button>
            </div>
          </form>

          <aside class="mc-card mc-cc-list-card" aria-label="Cost Centres Directory">
            <div class="mc-cc-list-head">Cost Centres ({{ coaStore.costCentres().length }})</div>
            <ul class="mc-cc-list">
              @for (cc of coaStore.costCentres(); track cc.id) {
                <li
                  class="mc-cc-row"
                  [class.mc-cc-row-active]="editingCentre()?.id === cc.id"
                  (click)="selectCentreForAlter(cc)"
                >
                  <div>
                    <strong>{{ cc.name }}</strong>
                    @if (cc.aliasCode) {
                      <mc-code-badge [code]="cc.aliasCode" />
                    }
                  </div>
                  <span class="mc-badge mc-badge-slate">Depth {{ cc.depthLevel }}</span>
                </li>
              } @empty {
                <li class="mc-cc-empty">No Cost Centres created yet.</li>
              }
            </ul>
          </aside>
        </div>
      }

      @if (activeTab() === 'categories') {
        <div class="mc-cc-split">
          <form
            class="mc-card mc-cc-form-card"
            data-mc-nav-container
            (ngSubmit)="saveCostCategory()"
          >
            <div class="mc-cc-card-head">
              <strong data-testid="ccat-form-heading">
                {{ editingCategory() ? 'Cost Category Alteration' : 'Cost Category Creation' }}
              </strong>
              <div class="mc-cc-head-btns">
                @if (editingCategory()?.isPrimaryCategory) {
                  <span class="mc-badge mc-badge-slate">Primary Category</span>
                }
                @if (editingCategory(); as edCat) {
                  <button
                    type="button"
                    class="mc-btn"
                    data-testid="ccat-edit-log-btn"
                    (click)="openCategoryEditLog(edCat)"
                  >
                    Edit Log (<span class="mc-key-alt">Q</span>)
                  </button>
                }
                <button type="button" class="mc-btn" (click)="startCreateCategory()">+ New Category</button>
              </div>
            </div>

            @if (confirmDeleteCategoryOpen() && editingCategory(); as delCat) {
              <div class="mc-cc-confirm-bar" data-testid="ccat-delete-confirm" role="alertdialog">
                <span>Delete Cost Category <strong>{{ delCat.name }}</strong>?</span>
                <div class="mc-cc-head-btns">
                  <button
                    type="button"
                    class="mc-btn mc-btn-danger"
                    data-testid="ccat-confirm-delete-yes"
                    (click)="confirmDeleteCategory()"
                  >
                    Confirm Delete
                  </button>
                  <button
                    type="button"
                    class="mc-btn"
                    (click)="confirmDeleteCategoryOpen.set(false)"
                  >
                    Cancel
                  </button>
                </div>
              </div>
            }

            <div>
              <label class="mc-field-label" for="cat-name">Category Name</label>
              <input
                #categoryNameInput
                id="cat-name"
                type="text"
                name="categoryName"
                class="mc-input"
                mcGridCellNav
                [readOnly]="Boolean(editingCategory()?.isPrimaryCategory)"
                [(ngModel)]="categoryName"
                (ngModelChange)="markDirty()"
                required
              />
            </div>

            <div class="mc-cc-toggles">
              <label class="mc-cc-toggle">
                <input
                  type="checkbox"
                  name="allocRev"
                  [(ngModel)]="categoryAllocRevenue"
                  (ngModelChange)="markDirty()"
                />
                <span>Allocate Revenue Items (P&amp;L Incomes &amp; Expenses)</span>
              </label>
              <label class="mc-cc-toggle">
                <input
                  type="checkbox"
                  name="allocNonRev"
                  [(ngModel)]="categoryAllocNonRevenue"
                  (ngModelChange)="markDirty()"
                />
                <span>Allocate Non-Revenue Items (Balance Sheet Capital / Asset Accounts)</span>
              </label>
            </div>

            <div class="mc-cc-footer">
              <div>
                @if (editingCategory(); as edCat) {
                  <button
                    type="button"
                    class="mc-btn mc-btn-danger"
                    data-testid="delete-ccat-btn"
                    [disabled]="edCat.isPrimaryCategory || saving() || companyContext.quarantined()"
                    (click)="requestDeleteCategory()"
                  >
                    <span class="mc-key-alt">D</span>: Delete
                  </button>
                } @else {
                  <span>At least one allocation scope must be enabled</span>
                }
              </div>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="accept-ccat-btn"
                [disabled]="saving() || companyContext.quarantined()"
                (click)="saveCostCategory()"
              >
                Accept (<span class="mc-key-ctrl">A</span>)
              </button>
            </div>
          </form>

          <aside class="mc-card mc-cc-list-card" aria-label="Cost Categories Directory">
            <div class="mc-cc-list-head">Cost Categories ({{ coaStore.costCategories().length }})</div>
            <ul class="mc-cc-list">
              @for (cat of coaStore.costCategories(); track cat.id) {
                <li
                  class="mc-cc-row"
                  [class.mc-cc-row-active]="editingCategory()?.id === cat.id"
                  (click)="selectCategoryForAlter(cat)"
                >
                  <strong>{{ cat.name }}</strong>
                  <span class="mc-badge mc-badge-jade">
                    {{ cat.allocateRevenueItems ? 'Rev' : '' }}{{ cat.allocateNonRevenueItems ? ' + Non-Rev' : '' }}
                  </span>
                </li>
              } @empty {
                <li class="mc-cc-empty">No Cost Categories loaded.</li>
              }
            </ul>
          </aside>
        </div>
      }
    </div>
  `,
  styles: `
    .mc-cc-layout {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-cc-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: var(--mc-space-3);
      flex-wrap: wrap;

      h1 {
        margin: 0;
        font-size: var(--mc-font-size-lg);
      }
    }

    .mc-cc-sub {
      margin: 4px 0 0;
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-cc-tabs,
    .mc-cc-head-btns {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-cc-status {
      padding: var(--mc-space-2) var(--mc-space-3);
      background: var(--mc-color-teal-50);
      border-left: 3px solid var(--mc-color-verdigris-teal);
      color: var(--mc-color-teal-700);
      font-weight: 600;
      font-size: var(--mc-font-size-xs);
    }

    .mc-cc-err {
      padding: var(--mc-space-2);
      background: var(--mc-color-danger-50);
      border-left: 3px solid var(--mc-color-danger-600);
    }

    .mc-cc-confirm-bar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: var(--mc-space-2) var(--mc-space-3);
      background: #fff5f5;
      border: 1px solid var(--mc-color-danger-600);
      border-radius: var(--mc-radius-xs);
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      color: #8f1d1d;
    }

    .mc-cc-split {
      display: grid;
      grid-template-columns: minmax(0, 1.4fr) minmax(280px, 0.9fr);
      gap: var(--mc-space-4);
      align-items: start;
    }

    @media (max-width: 960px) {
      .mc-cc-split {
        grid-template-columns: 1fr;
      }
    }

    .mc-cc-form-card {
      padding: var(--mc-space-4);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-cc-card-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-bottom: var(--mc-space-2);
      border-bottom: var(--mc-border-subtle);
      flex-wrap: wrap;
      gap: var(--mc-space-2);
    }

    .mc-cc-grid-2 {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-cc-toggles {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-2);
    }

    .mc-cc-toggle {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      font-weight: 500;
      cursor: pointer;
    }

    .mc-cc-footer {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-top: var(--mc-space-2);
      border-top: var(--mc-border-subtle);
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-500);
    }

    .mc-cc-list-card {
      overflow: hidden;
    }

    .mc-cc-list-head {
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border-bottom: var(--mc-border-subtle);
      font-weight: 700;
    }

    .mc-cc-list {
      list-style: none;
      margin: 0;
      padding: 0;
    }

    .mc-cc-row {
      padding: 0.5rem 0.75rem;
      border-bottom: 1px solid var(--mc-color-slate-100);
      display: flex;
      justify-content: space-between;
      align-items: center;
      cursor: pointer;
    }

    .mc-cc-row-active {
      background: var(--mc-color-teal-50);
    }

    .mc-cc-empty {
      padding: var(--mc-space-4);
      text-align: center;
      color: var(--mc-color-slate-500);
    }
  `,
})
export class CostCentreWorkbenchComponent implements OnInit {
  protected readonly Boolean = Boolean;

  readonly coaStore = inject(ChartOfAccountsStore);
  readonly companyContext = inject(CompanyContextStore);

  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly secondaryMasterModal = inject(SecondaryMasterModalService);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);
  private readonly centreNameInputRef = viewChild<ElementRef<HTMLInputElement>>('centreNameInput');
  private readonly categoryNameInputRef =
    viewChild<ElementRef<HTMLInputElement>>('categoryNameInput');

  readonly activeTab = signal<'centres' | 'categories'>('centres');
  readonly editingCentre = signal<CostCentre | null>(null);
  readonly editingCategory = signal<CostCategory | null>(null);
  readonly confirmDeleteOpen = signal<boolean>(false);
  readonly confirmDeleteCategoryOpen = signal<boolean>(false);
  readonly saving = signal<boolean>(false);
  readonly statusMessage = signal<string | null>(null);
  readonly formError = signal<string | null>(null);

  readonly centreCategoryId = signal<string | null>(null);
  readonly centreParentId = signal<string | null>(null);
  centreName = '';
  centreAlias = '';

  categoryName = '';
  categoryAllocRevenue = true;
  categoryAllocNonRevenue = false;

  /**
   * Filters parent Cost Centre options strictly to the currently selected Cost Category
   * and excludes the edited Cost Centre and its descendants to prevent hierarchy cycles.
   */
  readonly availableParentCentreOptions = computed<readonly TypeaheadOption[]>(() => {
    const catId = this.centreCategoryId();
    const editingId = this.editingCentre()?.id ?? null;
    const all = this.coaStore.costCentres();

    const excludedIds = new Set<string>();
    if (editingId) {
      excludedIds.add(editingId);
      let added = true;
      while (added) {
        added = false;
        for (const item of all) {
          if (
            item.parentCostCentreId &&
            excludedIds.has(item.parentCostCentreId) &&
            !excludedIds.has(item.id)
          ) {
            excludedIds.add(item.id);
            added = true;
          }
        }
      }
    }

    const filtered = all
      .filter((cc) => (!catId || cc.costCategoryId === catId) && !excludedIds.has(cc.id))
      .map<TypeaheadOption>((cc) => ({
        id: cc.id,
        label: cc.name,
        secondaryLabel: cc.costCategoryName ?? 'Cost Centre',
        codeBadge: cc.aliasCode ?? undefined,
      }));

    return [{ id: '__PRIMARY__', label: 'Primary', secondaryLabel: 'Root Cost Centre' }, ...filtered];
  });

  async ngOnInit(): Promise<void> {
    const scope = this.embeddedOverlay() ? 'MODAL' : 'SCREEN';
    const isTop = (): boolean => !this.secondaryMasterModal.isOpen() && !this.editLogModal.isOpen();
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'screen.accept',
        scope,
        () => {
          if (this.activeTab() === 'categories') {
            void this.saveCostCategory();
          } else {
            void this.saveCostCentre();
          }
        },
        isTop,
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          if (this.activeTab() === 'categories') {
            this.requestDeleteCategory();
          } else {
            this.requestDeleteCentre();
          }
        },
        () =>
          isTop() &&
          (this.activeTab() === 'centres'
            ? this.editingCentre() !== null
            : Boolean(this.editingCategory() && !this.editingCategory()!.isPrimaryCategory)),
      ),
      this.shortcutRegistry.bindHandler(
        'audit.editLog',
        scope,
        () => {
          if (this.activeTab() === 'categories') {
            const cat = this.editingCategory();
            if (cat) this.openCategoryEditLog(cat);
          } else {
            const cc = this.editingCentre();
            if (cc) this.openCentreEditLog(cc);
          }
        },
        () =>
          isTop() &&
          (this.activeTab() === 'categories'
            ? this.editingCategory() !== null
            : this.editingCentre() !== null),
      ),
      this.draftCoordinator.registerAsyncDraftSaver(async () => {
        if (this.activeTab() === 'categories') {
          await this.saveCostCategory();
        } else {
          await this.saveCostCentre();
        }
        return !this.formError();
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

    await this.coaStore.loadCostCentresAndCategories().catch(() => undefined);
    const primaryCat =
      this.coaStore.costCategories().find((c) => c.isPrimaryCategory) ??
      this.coaStore.costCategories()[0];
    if (primaryCat) {
      this.centreCategoryId.set(primaryCat.id);
    }

    initialized = true;
    const qpm = this.route.snapshot.queryParamMap;
    this.applyRouteParams(qpm.get('mode'), qpm.get('tab'), qpm.get('id'));
  }

  private applyRouteParams(mode: string | null, tab: string | null, id: string | null): void {
    if (tab === 'categories') {
      this.activeTab.set('categories');
      const cats = this.coaStore.costCategories();
      if (id) {
        const found = cats.find((c) => c.id === id);
        if (found) {
          this.selectCategoryForAlter(found);
          return;
        }
      }
      if (mode === 'alter' && cats.length > 0) {
        this.selectCategoryForAlter(cats[0]);
        return;
      }
      this.startCreateCategory();
      return;
    }

    this.activeTab.set('centres');
    const centres = this.coaStore.costCentres();
    if (id) {
      const found = centres.find((c) => c.id === id);
      if (found) {
        this.selectCentreForAlter(found);
        return;
      }
    }
    if (mode === 'alter' && centres.length > 0) {
      this.selectCentreForAlter(centres[0]);
      return;
    }
    this.startCreateCentre();
  }

  markDirty(): void {
    this.companyContext.setHasUnsavedDraft(true);
  }

  onCategorySelected(opt: TypeaheadOption): void {
    this.centreCategoryId.set(opt.id);
    const parentId = this.centreParentId();
    if (parentId) {
      const parent = this.coaStore.costCentres().find((c) => c.id === parentId);
      if (parent && parent.costCategoryId !== opt.id) {
        this.centreParentId.set(null);
      }
    }
    this.markDirty();
  }

  openCentreEditLog(cc: CostCentre): void {
    this.editLogModal.open({
      entityType: 'COST_CENTRE',
      entityId: cc.id,
      entityLabel: cc.name,
    });
  }

  openCategoryEditLog(cat: CostCategory): void {
    this.editLogModal.open({
      entityType: 'COST_CATEGORY',
      entityId: cat.id,
      entityLabel: cat.name,
    });
  }

  openInlineCategoryCreate(seedText: string): void {
    void this.secondaryMasterModal.open({
      kind: 'COST_CATEGORY',
      initialName: seedText,
      onCreated: (created) => {
        this.onCategorySelected({ id: created.id, label: created.name });
      },
    });
  }

  openInlineCategoryAlter(opt: TypeaheadOption): void {
    void this.secondaryMasterModal.openAlter('COST_CATEGORY', opt.id);
  }

  openInlineParentCentre(seedText: string): void {
    void this.secondaryMasterModal.open({
      kind: 'COST_CENTRE',
      initialName: seedText,
      defaultCostCategoryId: this.centreCategoryId(),
      onCreated: (created) => {
        this.centreParentId.set(created.id);
        this.markDirty();
      },
    });
  }

  openInlineParentCentreAlter(opt: TypeaheadOption): void {
    if (opt.id === '__PRIMARY__') return;
    void this.secondaryMasterModal.openAlter('COST_CENTRE', opt.id);
  }

  startCreateCentre(): void {
    this.editingCentre.set(null);
    this.confirmDeleteOpen.set(false);
    this.formError.set(null);
    this.centreName = '';
    this.centreAlias = '';
    this.centreParentId.set(null);
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => this.centreNameInputRef()?.nativeElement.focus());
  }

  selectCentreForAlter(cc: CostCentre): void {
    this.editingCentre.set(cc);
    this.confirmDeleteOpen.set(false);
    this.formError.set(null);
    this.centreCategoryId.set(cc.costCategoryId);
    this.centreParentId.set(cc.parentCostCentreId);
    this.centreName = cc.name;
    this.centreAlias = cc.aliasCode ?? '';
    this.companyContext.setHasUnsavedDraft(false);
  }

  startCreateCategory(): void {
    this.editingCategory.set(null);
    this.confirmDeleteCategoryOpen.set(false);
    this.formError.set(null);
    this.categoryName = '';
    this.categoryAllocRevenue = true;
    this.categoryAllocNonRevenue = false;
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => this.categoryNameInputRef()?.nativeElement.focus());
  }

  selectCategoryForAlter(cat: CostCategory): void {
    this.editingCategory.set(cat);
    this.confirmDeleteCategoryOpen.set(false);
    this.formError.set(null);
    this.categoryName = cat.name;
    this.categoryAllocRevenue = cat.allocateRevenueItems;
    this.categoryAllocNonRevenue = cat.allocateNonRevenueItems;
    this.companyContext.setHasUnsavedDraft(false);
  }

  async saveCostCentre(): Promise<void> {
    if (this.saving()) return;
    this.formError.set(null);
    const catId = this.centreCategoryId();
    if (!catId || !this.centreName.trim()) {
      this.formError.set('Cost Category and Cost Centre Name are required.');
      return;
    }

    const editing = this.editingCentre();
    if (editing && this.centreParentId() === editing.id) {
      this.formError.set('A Cost Centre cannot be its own parent.');
      return;
    }

    this.saving.set(true);
    try {
      const payload = {
        costCategoryId: catId,
        parentCostCentreId: this.centreParentId(),
        name: this.centreName.trim(),
        aliasCode: this.centreAlias.trim() || null,
        active: true,
      };
      if (editing) {
        const updated = await this.coaStore.updateCostCentre(editing.id, payload, editing.versionNo);
        this.selectCentreForAlter(updated);
        this.statusMessage.set(`Updated Cost Centre "${updated.name}".`);
      } else {
        const created = await this.coaStore.createCostCentre(payload);
        this.startCreateCentre();
        this.statusMessage.set(`Created Cost Centre "${created.name}".`);
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.formError.set(extractApiErrorMessage(err, 'Failed to save Cost Centre.'));
    } finally {
      this.saving.set(false);
    }
  }

  requestDeleteCentre(): void {
    if (!this.editingCentre() || this.saving()) return;
    this.confirmDeleteOpen.set(true);
  }

  async confirmDeleteCentre(): Promise<void> {
    this.confirmDeleteOpen.set(false);
    await this.deleteCurrentCentre();
  }

  async deleteCurrentCentre(): Promise<void> {
    const current = this.editingCentre();
    if (!current) return;
    this.formError.set(null);
    try {
      await this.coaStore.deleteCostCentre(current.id, current.versionNo);
      this.statusMessage.set(`Deleted Cost Centre "${current.name}".`);
      this.startCreateCentre();
    } catch (err: unknown) {
      this.formError.set(extractApiErrorMessage(err, 'Unable to delete Cost Centre.'));
    }
  }

  requestDeleteCategory(): void {
    const cat = this.editingCategory();
    if (!cat || cat.isPrimaryCategory || this.saving()) return;
    this.confirmDeleteCategoryOpen.set(true);
  }

  async confirmDeleteCategory(): Promise<void> {
    const cat = this.editingCategory();
    if (!cat || cat.isPrimaryCategory || this.saving()) return;
    this.confirmDeleteCategoryOpen.set(false);
    this.saving.set(true);
    this.formError.set(null);
    try {
      await this.coaStore.deleteCostCategory(cat.id, cat.versionNo);
      this.statusMessage.set(`Deleted Cost Category "${cat.name}".`);
      this.startCreateCategory();
    } catch (err: unknown) {
      this.formError.set(extractApiErrorMessage(err, 'Unable to delete Cost Category.'));
    } finally {
      this.saving.set(false);
    }
  }

  async saveCostCategory(): Promise<void> {
    if (this.saving()) return;
    this.formError.set(null);
    if (!this.categoryName.trim()) {
      this.formError.set('Category Name is required.');
      return;
    }
    if (!this.categoryAllocRevenue && !this.categoryAllocNonRevenue) {
      this.formError.set('Enable at least Revenue or Non-Revenue allocation.');
      return;
    }

    this.saving.set(true);
    try {
      const payload = {
        name: this.categoryName.trim(),
        allocateRevenueItems: this.categoryAllocRevenue,
        allocateNonRevenueItems: this.categoryAllocNonRevenue,
      };
      const editing = this.editingCategory();
      if (editing) {
        const updated = await this.coaStore.updateCostCategory(
          editing.id,
          payload,
          editing.versionNo,
        );
        this.selectCategoryForAlter(updated);
        this.statusMessage.set(`Updated Cost Category "${updated.name}".`);
      } else {
        const created = await this.coaStore.createCostCategory(payload);
        this.centreCategoryId.set(created.id);
        this.startCreateCategory();
        this.statusMessage.set(`Created Cost Category "${created.name}".`);
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.formError.set(extractApiErrorMessage(err, 'Failed to save Cost Category.'));
    } finally {
      this.saving.set(false);
    }
  }
}
