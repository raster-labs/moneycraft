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
import { ExactDecimal } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { GridCellNavDirective } from '../../shared/directives/grid-cell-nav.directive';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { EditLogModalService } from './edit-log-modal.service';
import { TdsNatureDto, UpsertTdsNatureRequest } from './statutory.models';
import { StatutoryService } from './statutory.service';

type NatureKindFilter = 'ALL' | 'TDS' | 'TCS';

@Component({
  selector: 'mc-tds-nature-workbench',
  standalone: true,
  imports: [FormsModule, RouterLink, CodeBadgeComponent, GridCellNavDirective, IndianCurrencyPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="tds-nat-layout">
      <!-- Left Directory of TDS / TCS Natures -->
      <section class="mc-card nat-list-card" aria-label="TDS and TCS Nature of Payment List">
        <header class="card-header">
          <div>
            <h1>TDS / TCS Nature of Payment Masters</h1>
            <p class="subtitle">
              Income Tax Sections (194C / 194J / 194H / 194I / 194Q / 206C) &bull; PAN &amp; Sec
              206AA rates, thresholds &amp; MCA Edit Log
            </p>
          </div>
          <div class="header-btns">
            <button
              type="button"
              class="mc-btn mc-btn-primary"
              data-testid="new-tds-nature-btn"
              (click)="resetForCreate()"
            >
              + New Nature
            </button>
          </div>
        </header>

        <div class="filter-bar">
          <div class="tab-pills" role="tablist" aria-label="Filter TDS or TCS Natures">
            <button
              type="button"
              class="tab-pill"
              [class.tab-active]="kindFilter() === 'ALL'"
              data-testid="tds-nature-filter-all"
              (click)="kindFilter.set('ALL')"
            >
              All ({{ natures().length }})
            </button>
            <button
              type="button"
              class="tab-pill"
              [class.tab-active]="kindFilter() === 'TDS'"
              data-testid="tds-nature-filter-tds"
              (click)="kindFilter.set('TDS')"
            >
              TDS (26Q)
            </button>
            <button
              type="button"
              class="tab-pill"
              [class.tab-active]="kindFilter() === 'TCS'"
              data-testid="tds-nature-filter-tcs"
              (click)="kindFilter.set('TCS')"
            >
              TCS (27EQ)
            </button>
          </div>

          <input
            type="search"
            class="mc-input search-input"
            data-testid="tds-nature-search"
            placeholder="Filter section, payment code, or name..."
            [ngModel]="searchQuery()"
            (ngModelChange)="searchQuery.set($event)"
          />
        </div>

        @if (loading()) {
          <div class="empty-msg">Loading TDS / TCS Nature of Payment masters...</div>
        } @else if (filteredNatures().length === 0) {
          <div class="empty-msg">
            No matching TDS / TCS Nature of Payment entries found. Create one on the right.
          </div>
        } @else {
          <div class="table-wrap">
            <table class="mc-table" data-testid="tds-natures-table">
              <thead>
                <tr>
                  <th>Section</th>
                  <th>Name / Description</th>
                  <th class="num-col">Ind/HUF %</th>
                  <th class="num-col">Other %</th>
                  <th class="num-col">No-PAN %</th>
                  <th class="num-col">Single / Annual Limit</th>
                </tr>
              </thead>
              <tbody>
                @for (item of filteredNatures(); track item.id ?? item.sectionCode) {
                  <tr
                    class="clickable-row"
                    [class.row-selected]="editingId() === item.id"
                    [attr.data-testid]="'tds-nature-row-' + item.sectionCode"
                    (click)="selectForAlter(item)"
                  >
                    <td>
                      <mc-code-badge [code]="item.sectionCode" />
                      @if (item.isTcs) {
                        <span class="tcs-pill">TCS</span>
                      }
                    </td>
                    <td>
                      <div class="nat-title">{{ item.name || item.description }}</div>
                      @if (item.paymentCode) {
                        <div class="nat-sub">Payment Code: <span class="mc-code">{{ item.paymentCode }}</span></div>
                      }
                    </td>
                    <td class="mc-amount num-col">{{ item.rateIndividualHufPct }}%</td>
                    <td class="mc-amount num-col">{{ item.rateOtherDeducteePct }}%</td>
                    <td class="mc-amount num-col">{{ item.noPanHigherRatePct }}%</td>
                    <td class="mc-amount num-col">
                      {{ item.singleBillThreshold | mcIndianCurrency }} /
                      {{ item.annualAggregateThreshold | mcIndianCurrency }}
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }

        <footer class="card-footer">
          <a routerLink="/app/statutory/tds-26q" class="mc-btn">Form 26Q &amp; Challans</a>
          <a routerLink="/app/masters/ledgers" class="mc-btn">Ledger Masters</a>
          <a routerLink="/app/masters" class="mc-btn">Back to Masters</a>
        </footer>
      </section>

      <!-- Right Create / Alter Form -->
      <section class="mc-card nat-form-card" aria-label="TDS Nature Editor" mcGridCellNav>
        <header class="card-header">
          <div>
            <h2 data-testid="tds-nature-form-heading">
              {{ editingId() ? 'TDS Nature of Payment Alteration' : 'TDS Nature of Payment Creation' }}
            </h2>
          </div>
          <div class="header-btns">
            @if (editingId()) {
              <button
                type="button"
                class="mc-btn"
                data-testid="tds-nature-edit-log-btn"
                (click)="openEditLog()"
              >
                Edit Log (<span class="mc-key-alt">Q</span>)
              </button>
            }
            <span class="save-hint">Ctrl+A = Accept</span>
          </div>
        </header>

        @if (feedbackMessage(); as msg) {
          <div
            class="feedback-banner"
            [class.feedback-err]="feedbackIsError()"
            data-testid="tds-nature-feedback"
            role="status"
          >
            {{ msg }}
          </div>
        }

        @if (confirmDeleteOpen()) {
          <div class="confirm-bar" data-testid="tds-nature-delete-confirm" role="alertdialog">
            <span>Delete section <strong>{{ sectionCode() }}</strong>?</span>
            <div class="confirm-btns">
              <button
                type="button"
                class="mc-btn mc-btn-danger"
                data-testid="tds-nature-confirm-delete-yes"
                (click)="confirmDelete()"
              >
                Confirm Delete (Y)
              </button>
              <button
                type="button"
                class="mc-btn"
                data-testid="tds-nature-confirm-delete-no"
                (click)="confirmDeleteOpen.set(false)"
              >
                Cancel (N)
              </button>
            </div>
          </div>
        }

        <form class="nat-form" (ngSubmit)="save()">
          <div class="two-col">
            <div class="form-row">
              <label for="tds-sec-code">Section Code</label>
              <input
                #sectionInput
                id="tds-sec-code"
                name="sectionCode"
                type="text"
                class="mc-input mc-code"
                data-mc-grid-cell="true"
                data-testid="tds-section-code-input"
                [ngModel]="sectionCode()"
                (ngModelChange)="sectionCode.set($event.toUpperCase()); markDirty()"
                placeholder="194A"
                required
              />
            </div>

            <div class="form-row">
              <label for="tds-pay-code">Payment Code (TRACES)</label>
              <input
                id="tds-pay-code"
                name="paymentCode"
                type="text"
                class="mc-input mc-code"
                data-mc-grid-cell="true"
                data-testid="tds-payment-code-input"
                [ngModel]="paymentCode()"
                (ngModelChange)="paymentCode.set($event.toUpperCase()); markDirty()"
                placeholder="94A"
              />
            </div>
          </div>

          <div class="form-row">
            <label for="tds-nat-name">Nature of Payment Name</label>
            <input
              id="tds-nat-name"
              name="name"
              type="text"
              class="mc-input"
              data-mc-grid-cell="true"
              data-testid="tds-name-input"
              [ngModel]="name()"
              (ngModelChange)="name.set($event); markDirty()"
              placeholder="Interest Other Than Interest on Securities"
              required
            />
          </div>

          <div class="form-row">
            <label for="tds-nat-desc">Statutory Description / Notes</label>
            <input
              id="tds-nat-desc"
              name="description"
              type="text"
              class="mc-input"
              data-mc-grid-cell="true"
              [ngModel]="description()"
              (ngModelChange)="description.set($event); markDirty()"
              placeholder="Section 194A interest threshold & deduction rate"
            />
          </div>

          <div class="three-col">
            <div class="form-row">
              <label for="tds-rate-ind">Rate — Ind / HUF (%)</label>
              <input
                id="tds-rate-ind"
                name="rateIndividualHufPct"
                type="text"
                class="mc-input mc-amount"
                data-mc-grid-cell="true"
                data-testid="tds-rate-ind-input"
                [ngModel]="rateIndividualHufPct()"
                (ngModelChange)="rateIndividualHufPct.set($event); markDirty()"
              />
            </div>

            <div class="form-row">
              <label for="tds-rate-oth">Rate — Company / Firm (%)</label>
              <input
                id="tds-rate-oth"
                name="rateOtherDeducteePct"
                type="text"
                class="mc-input mc-amount"
                data-mc-grid-cell="true"
                data-testid="tds-rate-other-input"
                [ngModel]="rateOtherDeducteePct()"
                (ngModelChange)="rateOtherDeducteePct.set($event); markDirty()"
              />
            </div>

            <div class="form-row">
              <label for="tds-rate-nopan">No-PAN Rate (206AA) (%)</label>
              <input
                id="tds-rate-nopan"
                name="noPanHigherRatePct"
                type="text"
                class="mc-input mc-amount"
                data-mc-grid-cell="true"
                data-testid="tds-rate-nopan-input"
                [ngModel]="noPanHigherRatePct()"
                (ngModelChange)="noPanHigherRatePct.set($event); markDirty()"
              />
            </div>
          </div>

          <div class="two-col">
            <div class="form-row">
              <label for="tds-single-limit">Single Bill Threshold (&#x20B9;)</label>
              <input
                id="tds-single-limit"
                name="singleBillThreshold"
                type="text"
                class="mc-input mc-amount"
                data-mc-grid-cell="true"
                data-testid="tds-single-threshold-input"
                [ngModel]="singleBillThreshold()"
                (ngModelChange)="singleBillThreshold.set($event); markDirty()"
              />
            </div>

            <div class="form-row">
              <label for="tds-annual-limit">Annual Aggregate Threshold (&#x20B9;)</label>
              <input
                id="tds-annual-limit"
                name="annualAggregateThreshold"
                type="text"
                class="mc-input mc-amount"
                data-mc-grid-cell="true"
                data-testid="tds-annual-threshold-input"
                [ngModel]="annualAggregateThreshold()"
                (ngModelChange)="annualAggregateThreshold.set($event); markDirty()"
              />
            </div>
          </div>

          <div class="two-col">
            <div class="form-row">
              <label for="tds-eff-from">Effective From</label>
              <input
                id="tds-eff-from"
                name="effectiveFrom"
                type="date"
                class="mc-input"
                data-mc-grid-cell="true"
                [ngModel]="effectiveFrom()"
                (ngModelChange)="effectiveFrom.set($event); markDirty()"
              />
            </div>

            <div class="toggle-stack">
              <label class="checkbox-row">
                <input
                  type="checkbox"
                  name="isTcs"
                  data-testid="tds-is-tcs-checkbox"
                  [ngModel]="isTcs()"
                  (ngModelChange)="isTcs.set($event); markDirty()"
                />
                <span>TCS Nature of Goods (Sec 206C / 27EQ)</span>
              </label>

              <label class="checkbox-row">
                <input
                  type="checkbox"
                  name="active"
                  [ngModel]="active()"
                  (ngModelChange)="active.set($event); markDirty()"
                />
                <span>Active</span>
              </label>
            </div>
          </div>

          <div class="form-actions">
            <div>
              @if (editingId()) {
                <button
                  type="button"
                  class="mc-btn mc-btn-danger"
                  data-testid="delete-tds-nature-btn"
                  [disabled]="saving() || companyContext.quarantined()"
                  (click)="requestDelete()"
                >
                  <span class="mc-key-alt">D</span>: Delete
                </button>
              }
            </div>

            <button
              type="submit"
              class="mc-btn mc-btn-primary"
              data-testid="save-tds-nature-btn"
              [disabled]="saving() || companyContext.quarantined()"
            >
              Accept (Ctrl+A)
            </button>
          </div>
        </form>
      </section>
    </div>
  `,
  styles: `
    .tds-nat-layout {
      display: grid;
      grid-template-columns: minmax(0, 1.25fr) minmax(360px, 0.95fr);
      gap: 1rem;
      align-items: start;
    }

    @media (max-width: 980px) {
      .tds-nat-layout {
        grid-template-columns: 1fr;
      }
    }

    .nat-list-card,
    .nat-form-card {
      overflow: hidden;
    }

    .card-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      padding: 0.75rem 1rem;
      background: #142f42;
      color: #ffffff;
    }

    .card-header h1,
    .card-header h2 {
      margin: 0;
      font-size: 0.98rem;
      font-weight: 700;
      color: #ffffff;
    }

    .subtitle {
      margin: 0.15rem 0 0;
      font-size: 0.76rem;
      color: #cfe2eb;
      font-weight: 400;
    }

    .header-btns {
      display: flex;
      align-items: center;
      gap: 0.45rem;
    }

    .save-hint {
      font-size: 0.75rem;
      color: #4ce1bd;
      font-weight: 600;
    }

    .filter-bar {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.5rem;
      padding: 0.55rem 1rem;
      background: #f6faf9;
      border-bottom: 1px solid #d4e2e0;
    }

    .tab-pills {
      display: flex;
      gap: 0.35rem;
    }

    .tab-pill {
      padding: 0.25rem 0.6rem;
      border-radius: 4px;
      border: 1px solid #b9cfcb;
      background: #ffffff;
      color: #142f42;
      font-size: 0.76rem;
      font-weight: 600;
      cursor: pointer;
    }

    .tab-active {
      background: #008d87;
      border-color: #006d68;
      color: #ffffff;
    }

    .search-input {
      min-width: 210px;
      flex: 1;
      max-width: 280px;
    }

    .table-wrap {
      overflow-x: auto;
    }

    .empty-msg {
      padding: 1.4rem 1rem;
      font-size: 0.85rem;
      color: #4a6270;
      font-weight: 500;
    }

    .clickable-row {
      cursor: pointer;
    }

    .row-selected {
      background: #eaf7f5;
    }

    .tcs-pill {
      margin-left: 0.3rem;
      padding: 0.06rem 0.35rem;
      border-radius: 999px;
      background: #dff6ef;
      color: #006d68;
      font-size: 0.66rem;
      font-weight: 700;
    }

    .nat-title {
      font-weight: 600;
      color: #142f42;
    }

    .nat-sub {
      font-size: 0.72rem;
      color: #4a6270;
    }

    .num-col {
      text-align: right;
      white-space: nowrap;
    }

    .card-footer {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      padding: 0.65rem 1rem;
      background: #f6faf9;
      border-top: 1px solid #d4e2e0;
    }

    .feedback-banner {
      margin: 0.75rem 1rem 0;
      padding: 0.5rem 0.75rem;
      border-radius: 6px;
      background: #ebfbf5;
      border: 1px solid #22b69c;
      color: #006d68;
      font-size: 0.82rem;
      font-weight: 600;
    }

    .feedback-err {
      background: #fdecec;
      border-color: #d64545;
      color: #8f1d1d;
    }

    .confirm-bar {
      margin: 0.75rem 1rem 0;
      padding: 0.55rem 0.75rem;
      border-radius: 6px;
      background: #fff5f5;
      border: 1px solid #d64545;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 0.5rem;
      font-size: 0.82rem;
      font-weight: 600;
      color: #8f1d1d;
    }

    .confirm-btns {
      display: flex;
      gap: 0.4rem;
    }

    .nat-form {
      padding: 0.9rem 1rem 1.1rem;
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .form-row {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .form-row label {
      font-size: 0.76rem;
      font-weight: 600;
      color: #142f42;
    }

    .two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.75rem;
    }

    .three-col {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 0.6rem;
    }

    .toggle-stack {
      display: flex;
      flex-direction: column;
      justify-content: center;
      gap: 0.35rem;
    }

    .checkbox-row {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      font-size: 0.8rem;
      font-weight: 600;
      color: #142f42;
      cursor: pointer;
    }

    .form-actions {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-top: 0.35rem;
    }
  `,
})
export class TdsNatureWorkbenchComponent implements OnInit {
  readonly companyContext = inject(CompanyContextStore);
  private readonly statutoryService = inject(StatutoryService);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);
  private readonly sectionInputRef = viewChild<ElementRef<HTMLInputElement>>('sectionInput');

  readonly loading = signal<boolean>(false);
  readonly saving = signal<boolean>(false);
  readonly natures = signal<readonly TdsNatureDto[]>([]);
  readonly kindFilter = signal<NatureKindFilter>('ALL');
  readonly searchQuery = signal<string>('');

  readonly editingId = signal<string | null>(null);
  readonly editingVersionNo = signal<number | undefined>(undefined);
  readonly confirmDeleteOpen = signal<boolean>(false);

  readonly sectionCode = signal<string>('');
  readonly paymentCode = signal<string>('');
  readonly name = signal<string>('');
  readonly description = signal<string>('');
  readonly rateIndividualHufPct = signal<string>('10.00');
  readonly rateOtherDeducteePct = signal<string>('10.00');
  readonly noPanHigherRatePct = signal<string>('20.00');
  readonly singleBillThreshold = signal<string>('0.00');
  readonly annualAggregateThreshold = signal<string>('0.00');
  readonly isTcs = signal<boolean>(false);
  readonly effectiveFrom = signal<string>('2025-04-01');
  readonly active = signal<boolean>(true);

  readonly feedbackMessage = signal<string | null>(null);
  readonly feedbackIsError = signal<boolean>(false);

  readonly filteredNatures = computed(() => {
    const filter = this.kindFilter();
    const q = this.searchQuery().trim().toLowerCase();
    return this.natures().filter((n) => {
      if (filter === 'TDS' && n.isTcs) return false;
      if (filter === 'TCS' && !n.isTcs) return false;
      if (!q) return true;
      return (
        n.sectionCode.toLowerCase().includes(q) ||
        (n.paymentCode?.toLowerCase().includes(q) ?? false) ||
        (n.name?.toLowerCase().includes(q) ?? false) ||
        (n.description?.toLowerCase().includes(q) ?? false)
      );
    });
  });

  async ngOnInit(): Promise<void> {
    const scope = this.embeddedOverlay() ? 'MODAL' : 'SCREEN';
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'screen.accept',
        scope,
        () => {
          void this.save();
        },
        () => !this.editLogModal.isOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          this.requestDelete();
        },
        () => Boolean(this.editingId()) && !this.editLogModal.isOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'audit.editLog',
        scope,
        () => {
          this.openEditLog();
        },
        () => Boolean(this.editingId()) && !this.editLogModal.isOpen(),
      ),
      this.draftCoordinator.registerAsyncDraftSaver(async () => {
        await this.save();
        return !this.feedbackIsError();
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

    const activeCo = this.companyContext.activeCompany();
    if (activeCo?.financialYearFrom) {
      this.effectiveFrom.set(activeCo.financialYearFrom);
    }

    await this.reloadNatures();
    initialized = true;
    const qpm = this.route.snapshot.queryParamMap;
    this.applyRouteParams(qpm.get('mode'), qpm.get('tab'), qpm.get('id'));
  }

  private applyRouteParams(mode: string | null, tab: string | null, id: string | null): void {
    const isTcsTab = tab?.toLowerCase() === 'tcs';
    if (isTcsTab) {
      this.kindFilter.set('TCS');
    }

    if (id) {
      const found = this.natures().find((n) => n.id === id);
      if (found) {
        this.selectForAlter(found);
        return;
      }
    }

    if (mode === 'alter') {
      const candidates = this.filteredNatures();
      if (candidates.length > 0) {
        this.selectForAlter(candidates[0]);
        return;
      }
    }

    this.resetForCreate(isTcsTab);
  }

  markDirty(): void {
    this.companyContext.setHasUnsavedDraft(true);
  }

  async reloadNatures(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) return;
    this.loading.set(true);
    try {
      const list = await this.statutoryService.listTdsNatures(companyId);
      this.natures.set(list);
    } catch (err: unknown) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(extractApiErrorMessage(err, 'Unable to load TDS / TCS natures.'));
    } finally {
      this.loading.set(false);
    }
  }

  resetForCreate(defaultTcs = this.kindFilter() === 'TCS'): void {
    this.editingId.set(null);
    this.editingVersionNo.set(undefined);
    this.confirmDeleteOpen.set(false);
    this.sectionCode.set('');
    this.paymentCode.set('');
    this.name.set('');
    this.description.set('');
    this.rateIndividualHufPct.set(defaultTcs ? '1.00' : '10.00');
    this.rateOtherDeducteePct.set(defaultTcs ? '1.00' : '10.00');
    this.noPanHigherRatePct.set(defaultTcs ? '5.00' : '20.00');
    this.singleBillThreshold.set('0.00');
    this.annualAggregateThreshold.set('0.00');
    this.isTcs.set(defaultTcs);
    this.effectiveFrom.set(this.companyContext.activeCompany()?.financialYearFrom ?? '2025-04-01');
    this.active.set(true);
    this.feedbackMessage.set(null);
    this.feedbackIsError.set(false);
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => {
      this.sectionInputRef()?.nativeElement.focus();
    });
  }

  selectForAlter(item: TdsNatureDto): void {
    this.editingId.set(item.id ?? null);
    this.editingVersionNo.set(item.versionNo);
    this.confirmDeleteOpen.set(false);
    this.sectionCode.set(item.sectionCode);
    this.paymentCode.set(item.paymentCode ?? '');
    this.name.set(item.name || item.description || item.sectionCode);
    this.description.set(item.description ?? '');
    this.rateIndividualHufPct.set(item.rateIndividualHufPct ?? '0.00');
    this.rateOtherDeducteePct.set(item.rateOtherDeducteePct ?? '0.00');
    this.noPanHigherRatePct.set(item.noPanHigherRatePct ?? '20.00');
    this.singleBillThreshold.set(item.singleBillThreshold ?? '0.00');
    this.annualAggregateThreshold.set(item.annualAggregateThreshold ?? '0.00');
    this.isTcs.set(Boolean(item.isTcs));
    this.effectiveFrom.set(
      item.effectiveFrom ?? this.companyContext.activeCompany()?.financialYearFrom ?? '2025-04-01',
    );
    this.active.set(item.active !== false);
    this.feedbackMessage.set(null);
    this.feedbackIsError.set(false);
    this.companyContext.setHasUnsavedDraft(false);
  }

  openEditLog(): void {
    const id = this.editingId();
    if (!id) return;
    this.editLogModal.open({
      entityType: 'TDS_NATURE',
      entityId: id,
      entityLabel: `${this.sectionCode()} — ${this.name()}`,
    });
  }

  requestDelete(): void {
    if (!this.editingId() || this.saving()) return;
    this.confirmDeleteOpen.set(true);
  }

  async confirmDelete(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const id = this.editingId();
    if (!companyId || !id || this.saving()) return;
    this.saving.set(true);
    this.confirmDeleteOpen.set(false);
    try {
      await this.statutoryService.deleteTdsNature(companyId, id, this.editingVersionNo());
      this.natures.update((list) => list.filter((n) => n.id !== id));
      this.resetForCreate();
      this.feedbackIsError.set(false);
      this.feedbackMessage.set('Deleted TDS / TCS Nature of Payment.');
    } catch (err: unknown) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(
        extractApiErrorMessage(err, 'Unable to delete TDS / TCS Nature of Payment.'),
      );
    } finally {
      this.saving.set(false);
    }
  }

  private validateRate(label: string, raw: string): string | null {
    const parsed = ExactDecimal.tryParse(raw.trim(), 4, 'HALF_UP');
    const zero = ExactDecimal.zero(4);
    const hundred = ExactDecimal.parse('100', 4, 'HALF_UP');
    if (!parsed || parsed.compare(zero) < 0 || parsed.compare(hundred) > 0) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(`${label} must be an exact percentage between 0 and 100.`);
      return null;
    }
    return parsed.toWireString(2);
  }

  private validateThreshold(label: string, raw: string): string | null {
    const parsed = ExactDecimal.tryParse(raw.trim() || '0', 2, 'HALF_UP');
    if (!parsed || parsed.compare(ExactDecimal.zero(2)) < 0) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(`${label} must be a non-negative exact amount.`);
      return null;
    }
    return parsed.toWireString(2);
  }

  async save(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId || this.saving()) return;

    this.feedbackMessage.set(null);
    this.feedbackIsError.set(false);

    const sec = this.sectionCode().trim().toUpperCase();
    const nm = this.name().trim();
    if (!sec || !nm) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set('Section Code and Nature of Payment Name are required.');
      return;
    }

    const rInd = this.validateRate('Individual / HUF Rate', this.rateIndividualHufPct());
    if (rInd === null) return;
    const rOth = this.validateRate('Company / Firm Rate', this.rateOtherDeducteePct());
    if (rOth === null) return;
    const rNoPan = this.validateRate('No-PAN Rate', this.noPanHigherRatePct());
    if (rNoPan === null) return;
    const sLimit = this.validateThreshold('Single Bill Threshold', this.singleBillThreshold());
    if (sLimit === null) return;
    const aLimit = this.validateThreshold(
      'Annual Aggregate Threshold',
      this.annualAggregateThreshold(),
    );
    if (aLimit === null) return;

    const payload: UpsertTdsNatureRequest = {
      sectionCode: sec,
      paymentCode: this.paymentCode().trim().toUpperCase() || null,
      name: nm,
      description: this.description().trim() || nm,
      rateIndividualHufPct: rInd,
      rateOtherDeducteePct: rOth,
      noPanHigherRatePct: rNoPan,
      singleBillThreshold: sLimit,
      annualAggregateThreshold: aLimit,
      isTcs: this.isTcs(),
      effectiveFrom:
        this.effectiveFrom().trim() ||
        this.companyContext.activeCompany()?.financialYearFrom ||
        '2025-04-01',
      active: this.active(),
      versionNo: this.editingVersionNo(),
    };

    this.saving.set(true);
    try {
      const id = this.editingId();
      if (id) {
        const updated = await this.statutoryService.updateTdsNature(
          companyId,
          id,
          payload,
          this.editingVersionNo(),
        );
        this.natures.update((list) => list.map((n) => (n.id === id ? updated : n)));
        this.selectForAlter(updated);
        this.feedbackIsError.set(false);
        this.feedbackMessage.set(`Updated section ${updated.sectionCode}.`);
      } else {
        const created = await this.statutoryService.createTdsNature(companyId, payload);
        this.natures.update((list) => [...list, created]);
        this.selectForAlter(created);
        this.feedbackIsError.set(false);
        this.feedbackMessage.set(`Created section ${created.sectionCode}.`);
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(
        extractApiErrorMessage(err, 'Failed to save TDS / TCS Nature of Payment.'),
      );
    } finally {
      this.saving.set(false);
    }
  }
}
