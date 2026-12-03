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
import { extractApiErrorMessage } from '../../core/http/problem-details.interceptor';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { ReportsService } from '../reports/reports.service';
import { EditLogModalService } from './edit-log-modal.service';
import {
  ALL_EDIT_LOG_ENTITY_TYPES,
  EditLogEntityType,
  EditLogExplorerItemDto,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

const EDIT_LOG_OPERATIONS: readonly string[] = [
  'CREATE',
  'ALTER',
  'CANCEL',
  'DELETE',
  'APPROVE',
  'REJECT',
  'MIGRATE_IN',
];

@Component({
  selector: 'mc-edit-log-explorer',
  standalone: true,
  imports: [FormsModule, CodeBadgeComponent, ReportOutputModalComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div
      class="mc-edit-log-explorer"
      [class.mc-embedded-overlay]="embeddedOverlay()"
      data-testid="edit-log-explorer-root"
      tabindex="-1"
      (keydown)="onKeydown($event)"
    >
      <header class="mc-explorer-header">
        <div>
          <div class="mc-header-eyebrow">
            <span class="mc-mca-badge">MCA Companies (Accounts) Amendment Rules — Rule 3(1)</span>
            <span class="mc-meta-chip">18 Tracked Entity Types &bull; Append-Only</span>
          </div>
          <h1>MCA Edit Log Explorer</h1>
          <p class="mc-subtitle">
            Inspect immutable audit versions across all 18 entity types — including deleted records,
            cancelled vouchers (number retained), and company profile alterations. Press
            <strong>Enter</strong> or <strong>Alt+Q</strong> on any row for redline diff
            (defaults to <em>Show Altered Values Only</em>).
          </p>
        </div>

        <div class="mc-header-actions">
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="edit-log-explorer-print-btn"
            (click)="openPrintModal()"
          >
            Print / PDF (Ctrl+P)
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="edit-log-explorer-refresh-btn"
            [disabled]="loading()"
            (click)="loadExplorer(false)"
          >
            {{ loading() ? 'Refreshing...' : 'Refresh Log' }}
          </button>
        </div>
      </header>

      <!-- Filter Bar -->
      <section class="mc-card mc-filter-bar" aria-label="MCA Edit Log Filters">
        <div class="mc-filter-field">
          <label class="mc-field-label" for="el-entity-type">Entity Type (18)</label>
          <select
            id="el-entity-type"
            class="mc-select"
            data-testid="edit-log-explorer-entity-filter"
            [ngModel]="entityTypeFilter()"
            (ngModelChange)="onEntityTypeChange($event)"
          >
            <option value="">All 18 Entity Types</option>
            @for (et of allEntityTypes; track et) {
              <option [value]="et">{{ et }}</option>
            }
          </select>
        </div>

        <div class="mc-filter-field">
          <label class="mc-field-label" for="el-operation">Operation</label>
          <select
            id="el-operation"
            class="mc-select"
            data-testid="edit-log-explorer-operation-filter"
            [ngModel]="operationFilter()"
            (ngModelChange)="onOperationChange($event)"
          >
            <option value="">All Operations</option>
            @for (op of operations; track op) {
              <option [value]="op">{{ op }}</option>
            }
          </select>
        </div>

        <div class="mc-filter-field">
          <label class="mc-field-label" for="el-from-date">From Date</label>
          <input
            id="el-from-date"
            type="date"
            class="mc-input"
            data-testid="edit-log-explorer-from-date"
            [ngModel]="fromDate()"
            (ngModelChange)="fromDate.set($event)"
          />
        </div>

        <div class="mc-filter-field">
          <label class="mc-field-label" for="el-to-date">To Date</label>
          <input
            id="el-to-date"
            type="date"
            class="mc-input"
            data-testid="edit-log-explorer-to-date"
            [ngModel]="toDate()"
            (ngModelChange)="toDate.set($event)"
          />
        </div>

        <div class="mc-filter-field mc-filter-search">
          <label class="mc-field-label" for="el-search">Search Label / Voucher / Actor</label>
          <input
            id="el-search"
            type="text"
            class="mc-input"
            data-testid="edit-log-explorer-search"
            placeholder="e.g. SL/25-26/001, Cash, admin..."
            [ngModel]="searchText()"
            (ngModelChange)="searchText.set($event)"
            (keydown.enter)="loadExplorer(false)"
          />
        </div>

        <div class="mc-filter-actions">
          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="edit-log-explorer-apply-btn"
            (click)="loadExplorer(false)"
          >
            Apply Filters
          </button>
          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="edit-log-explorer-reset-btn"
            (click)="resetFilters()"
          >
            Reset
          </button>
        </div>
      </section>

      <!-- KPI Strip -->
      <section class="mc-kpi-strip" aria-label="MCA Edit Log Summary">
        <div class="mc-kpi-card">
          <span class="mc-kpi-label">Tracked Records Loaded</span>
          <strong class="mc-kpi-val" data-testid="edit-log-kpi-total">{{ items().length }}</strong>
        </div>
        <div class="mc-kpi-card">
          <span class="mc-kpi-label">Deleted Records Retained</span>
          <strong class="mc-kpi-val mc-kpi-danger" data-testid="edit-log-kpi-deleted">
            {{ deletedCount() }}
          </strong>
        </div>
        <div class="mc-kpi-card">
          <span class="mc-kpi-label">Cancelled (Number Retained)</span>
          <strong class="mc-kpi-val mc-kpi-warn" data-testid="edit-log-kpi-cancelled">
            {{ cancelledCount() }}
          </strong>
        </div>
        <div class="mc-kpi-card">
          <span class="mc-kpi-label">Entity Scope</span>
          <strong class="mc-kpi-val">{{ entityTypeFilter() || 'All 18 Types' }}</strong>
        </div>
      </section>

      @if (errorMessage(); as err) {
        <div class="mc-alert mc-alert-error" role="alert" data-testid="edit-log-explorer-error">
          {{ err }}
        </div>
      }

      @if (loading() && items().length === 0) {
        <div class="mc-card mc-state-box" data-testid="edit-log-explorer-loading">
          Loading immutable MCA Edit Log entries...
        </div>
      } @else if (items().length === 0) {
        <div class="mc-card mc-empty-records" data-testid="edit-log-explorer-empty">
          No matching MCA Edit Log entries found for the current filter criteria.
        </div>
      } @else {
        <section class="mc-card mc-table-card" aria-label="MCA Edit Log Records">
          <table class="mc-table" data-testid="edit-log-explorer-table">
            <thead>
              <tr>
                <th>Entity Type</th>
                <th>Record Label &amp; Lifecycle Status</th>
                <th>Versions</th>
                <th>Master / Alter ID</th>
                <th>Last Operation</th>
                <th>Actor &amp; Timestamp</th>
                <th>Redline</th>
              </tr>
            </thead>
            <tbody>
              @for (item of items(); track item.entityType + ':' + item.entityId; let idx = $index) {
                <tr
                  [class.mc-row-selected]="selectedIndex() === idx"
                  [class.mc-row-deleted]="item.deleted"
                  [attr.data-testid]="'edit-log-row-' + item.entityId"
                  tabindex="0"
                  (click)="selectedIndex.set(idx)"
                  (dblclick)="inspectItem(item)"
                  (keydown.enter)="inspectItem(item)"
                >
                  <td>
                    <mc-code-badge [code]="item.entityType" />
                  </td>
                  <td>
                    <div class="mc-label-cell">
                      <strong>{{ item.entityLabel || item.entityId }}</strong>
                      @if (item.deleted) {
                        <span
                          class="mc-status-pill mc-pill-deleted"
                          data-testid="edit-log-deleted-badge"
                        >
                          DELETED
                        </span>
                      }
                      @if (item.cancelled) {
                        <span
                          class="mc-status-pill mc-pill-cancelled"
                          data-testid="edit-log-cancelled-badge"
                        >
                          CANCELLED (Number Retained)
                        </span>
                      }
                    </div>
                    <div class="mc-entity-id-sub">
                      ID: <span class="mc-code">{{ item.entityId }}</span>
                    </div>
                  </td>
                  <td>
                    <span class="mc-version-chip">v{{ item.latestVersionNo }}</span>
                    <span class="mc-version-count">({{ item.versionCount }} total)</span>
                  </td>
                  <td class="mc-code">
                    M:{{ item.masterId }} / A:{{ item.latestAlterId }}
                  </td>
                  <td>
                    <span
                      class="mc-op-pill"
                      [class.op-create]="item.lastOperation === 'CREATE'"
                      [class.op-alter]="item.lastOperation === 'ALTER' || item.lastOperation === 'UPDATE'"
                      [class.op-danger]="item.lastOperation === 'DELETE' || item.lastOperation === 'CANCEL'"
                    >
                      {{ item.lastOperation }}
                    </span>
                  </td>
                  <td>
                    <div class="mc-actor-name">{{ item.lastActorUsername || item.lastActorPrincipalId || 'system' }}</div>
                    <div class="mc-actor-ts mc-code">{{ item.lastOccurredAt }}</div>
                  </td>
                  <td>
                    <button
                      type="button"
                      class="mc-btn mc-btn-secondary"
                      [attr.data-testid]="'edit-log-inspect-' + item.entityId"
                      (click)="inspectItem(item); $event.stopPropagation()"
                    >
                      Inspect (Alt+Q)
                    </button>
                  </td>
                </tr>
              }
            </tbody>
          </table>

          @if (hasMore()) {
            <div class="mc-load-more-bar">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="edit-log-explorer-load-more-btn"
                [disabled]="loading()"
                (click)="loadExplorer(true)"
              >
                {{ loading() ? 'Loading...' : 'Load More Edit Log Entries' }}
              </button>
            </div>
          }
        </section>
      }

      <mc-report-output-modal
        [open]="printModalOpen()"
        reportTitle="MCA Edit Log Audit Trail"
        [boundsLabel]="(fromDate() || companyContext.periodFrom()) + ' to ' + (toDate() || companyContext.periodTo())"
        (closed)="printModalOpen.set(false)"
        (printRequested)="runPrintPdf()"
        (exportRequested)="runExportPdf()"
      />
    </div>
  `,
  styles: `
    .mc-edit-log-explorer {
      display: flex;
      flex-direction: column;
      gap: 0.9rem;
      outline: none;
    }

    .mc-explorer-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: 1rem;
      flex-wrap: wrap;
      padding: 0.9rem 1.1rem;
      background: #142f42;
      color: #ffffff;
      border-radius: 8px;
    }

    .mc-header-eyebrow {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      flex-wrap: wrap;
      margin-bottom: 0.35rem;
    }

    .mc-mca-badge {
      padding: 0.14rem 0.55rem;
      border-radius: 999px;
      background: rgba(76, 225, 189, 0.16);
      border: 1px solid #4ce1bd;
      color: #4ce1bd;
      font-size: 0.72rem;
      font-weight: 700;
    }

    .mc-meta-chip {
      font-size: 0.72rem;
      color: #cfe0e8;
      font-weight: 600;
    }

    .mc-explorer-header h1 {
      margin: 0;
      font-size: 1.2rem;
      font-weight: 700;
      color: #ffffff;
    }

    .mc-subtitle {
      margin: 0.3rem 0 0;
      font-size: 0.8rem;
      color: #d4e4ec;
      max-width: 780px;
    }

    .mc-header-actions {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      flex-wrap: wrap;
    }

    .mc-filter-bar {
      display: grid;
      grid-template-columns: repeat(6, minmax(0, 1fr));
      gap: 0.65rem;
      align-items: end;
      padding: 0.8rem 1rem;
      background: #f6faf9;
    }

    .mc-filter-search {
      grid-column: span 1;
    }

    .mc-filter-actions {
      display: flex;
      gap: 0.45rem;
      justify-content: flex-end;
    }

    @media (max-width: 1120px) {
      .mc-filter-bar {
        grid-template-columns: repeat(3, minmax(0, 1fr));
      }
    }

    .mc-kpi-strip {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: 0.65rem;
    }

    .mc-kpi-card {
      background: #ffffff;
      border: 1px solid #d4e2e0;
      border-radius: 6px;
      padding: 0.65rem 0.85rem;
      display: flex;
      flex-direction: column;
      gap: 0.2rem;
    }

    .mc-kpi-label {
      font-size: 0.74rem;
      color: #4f6775;
      font-weight: 600;
    }

    .mc-kpi-val {
      font-size: 1.08rem;
      color: #142f42;
      font-weight: 700;
    }

    .mc-kpi-danger {
      color: #9b1c1c;
    }

    .mc-kpi-warn {
      color: #8a5300;
    }

    .mc-alert-error {
      padding: 0.7rem 0.9rem;
      background: #fdecec;
      border: 1px solid #f5b8b8;
      border-radius: 6px;
      color: #8f1d1d;
      font-size: 0.84rem;
      font-weight: 600;
    }

    .mc-state-box {
      padding: 1.2rem;
      font-size: 0.88rem;
      color: #142f42;
    }

    .mc-table-card {
      padding: 0;
      overflow-x: auto;
    }

    .mc-label-cell {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      flex-wrap: wrap;
    }

    .mc-entity-id-sub {
      font-size: 0.72rem;
      color: #5a707d;
      margin-top: 2px;
    }

    .mc-status-pill {
      padding: 0.08rem 0.45rem;
      border-radius: 4px;
      font-size: 0.68rem;
      font-weight: 700;
    }

    .mc-pill-deleted {
      background: #fde2e2;
      color: #9b1c1c;
      border: 1px solid #f5b8b8;
    }

    .mc-pill-cancelled {
      background: #fff3d6;
      color: #8a5300;
      border: 1px solid #f2d28b;
    }

    .mc-row-deleted {
      background: #fff9f9;
    }

    .mc-version-chip {
      display: inline-block;
      padding: 0.08rem 0.4rem;
      border-radius: 4px;
      background: #eaf7f5;
      color: #006d68;
      font-weight: 700;
      font-size: 0.76rem;
      margin-right: 4px;
    }

    .mc-version-count {
      font-size: 0.74rem;
      color: #4f6775;
    }

    .mc-op-pill {
      padding: 0.1rem 0.45rem;
      border-radius: 4px;
      font-size: 0.7rem;
      font-weight: 700;
      background: #e3eceb;
      color: #142f42;
    }

    .op-create {
      background: #dff6ef;
      color: #006d68;
    }

    .op-alter {
      background: #fff3d6;
      color: #8a5300;
    }

    .op-danger {
      background: #fde2e2;
      color: #9b1c1c;
    }

    .mc-actor-name {
      font-weight: 600;
      font-size: 0.8rem;
      color: #142f42;
    }

    .mc-actor-ts {
      font-size: 0.72rem;
      color: #4f6775;
    }

    .mc-load-more-bar {
      padding: 0.75rem 1rem;
      display: flex;
      justify-content: center;
      border-top: 1px solid #d4e2e0;
      background: #f6faf9;
    }
  `,
})
export class EditLogExplorerComponent implements OnInit {
  readonly companyContext = inject(CompanyContextStore);
  private readonly statutoryService = inject(StatutoryService);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly reportsService = inject(ReportsService);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);

  readonly allEntityTypes = ALL_EDIT_LOG_ENTITY_TYPES;
  readonly operations = EDIT_LOG_OPERATIONS;

  readonly entityTypeFilter = signal<string>('');
  readonly operationFilter = signal<string>('');
  readonly fromDate = signal<string>('');
  readonly toDate = signal<string>('');
  readonly searchText = signal<string>('');

  readonly loading = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);
  readonly items = signal<readonly EditLogExplorerItemDto[]>([]);
  readonly nextCursor = signal<string | null>(null);
  readonly hasMore = signal<boolean>(false);
  readonly selectedIndex = signal<number>(0);

  readonly printModalOpen = signal<boolean>(false);
  readonly printBusy = signal<boolean>(false);

  readonly deletedCount = computed(() => this.items().filter((i) => i.deleted).length);
  readonly cancelledCount = computed(() => this.items().filter((i) => i.cancelled).length);

  private lastLoadedCompanyId = '';

  constructor() {
    effect(() => {
      const compId = this.companyContext.activeCompany()?.id ?? '';
      if (compId && compId !== this.lastLoadedCompanyId) {
        this.lastLoadedCompanyId = compId;
        void this.loadExplorer(false);
      }
    });
  }

  ngOnInit(): void {
    const unbindEditLog = this.shortcutRegistry.bindHandler(
      'audit.editLog',
      'SCREEN',
      () => {
        const current = this.items()[this.selectedIndex()];
        if (current) {
          this.inspectItem(current);
          return true;
        }
        return false;
      },
      () => !this.editLogModal.isOpen() && !this.printModalOpen(),
    );

    const unbindPrint = this.shortcutRegistry.bindHandler(
      'screen.print',
      'SCREEN',
      () => {
        this.openPrintModal();
        return true;
      },
      () => !this.editLogModal.isOpen() && !this.printModalOpen(),
    );

    this.destroyRef.onDestroy(() => {
      unbindEditLog();
      unbindPrint();
    });

    const compId = this.companyContext.activeCompany()?.id ?? '';
    if (compId && compId !== this.lastLoadedCompanyId) {
      this.lastLoadedCompanyId = compId;
      void this.loadExplorer(false);
    }
  }

  onEntityTypeChange(value: string): void {
    this.entityTypeFilter.set(value);
    void this.loadExplorer(false);
  }

  onOperationChange(value: string): void {
    this.operationFilter.set(value);
    void this.loadExplorer(false);
  }

  resetFilters(): void {
    this.entityTypeFilter.set('');
    this.operationFilter.set('');
    this.fromDate.set('');
    this.toDate.set('');
    this.searchText.set('');
    void this.loadExplorer(false);
  }

  async loadExplorer(append: boolean): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.loading.set(true);
    this.errorMessage.set(null);
    try {
      const resp = await this.statutoryService.exploreEditLog(companyId, {
        entityType: this.entityTypeFilter() || null,
        operation: this.operationFilter() || null,
        fromDate: this.fromDate() || null,
        toDate: this.toDate() || null,
        search: this.searchText().trim() || null,
        cursor: append ? this.nextCursor() : null,
        limit: 50,
      });
      if (append) {
        this.items.set([...this.items(), ...resp.items]);
      } else {
        this.items.set(resp.items);
        this.selectedIndex.set(0);
      }
      this.nextCursor.set(resp.nextCursor ?? null);
      this.hasMore.set(resp.hasMore);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to load MCA Edit Log entries.'));
    } finally {
      this.loading.set(false);
    }
  }

  inspectItem(item: EditLogExplorerItemDto): void {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.editLogModal.open({
      companyId,
      entityType: item.entityType as EditLogEntityType,
      entityId: item.entityId,
      entityLabel: item.entityLabel || `${item.entityType} ${item.entityId}`,
    });
  }

  onKeydown(event: KeyboardEvent): void {
    const list = this.items();
    if (list.length === 0) {
      return;
    }
    const target = event.target as HTMLElement | null;
    const isInput =
      target !== null &&
      (target.tagName === 'INPUT' || target.tagName === 'SELECT' || target.tagName === 'TEXTAREA');
    if (isInput) {
      return;
    }
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedIndex.set(Math.min(list.length - 1, this.selectedIndex() + 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedIndex.set(Math.max(0, this.selectedIndex() - 1));
    } else if (event.key === 'Enter') {
      const current = list[this.selectedIndex()];
      if (current) {
        event.preventDefault();
        this.inspectItem(current);
      }
    }
  }

  openPrintModal(): void {
    this.printModalOpen.set(true);
  }

  private buildPdfPayload(): Record<string, unknown> {
    return {
      fromDate: this.fromDate() || this.companyContext.periodFrom(),
      toDate: this.toDate() || this.companyContext.periodTo(),
      ...(this.entityTypeFilter() ? { entityType: this.entityTypeFilter() } : {}),
      ...(this.operationFilter() ? { operation: this.operationFilter() } : {}),
    };
  }

  async runPrintPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.printBusy.set(true);
    try {
      await this.reportsService.printReportPdf(
        companyId,
        'edit-log',
        this.buildPdfPayload(),
        `MCA_Edit_Log_${companyId}.pdf`,
      );
      this.printModalOpen.set(false);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to generate Edit Log PDF.'));
    } finally {
      this.printBusy.set(false);
    }
  }

  async runExportPdf(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.printBusy.set(true);
    try {
      await this.reportsService.exportReportPdf(
        companyId,
        'edit-log',
        this.buildPdfPayload(),
        `MCA_Edit_Log_${companyId}.pdf`,
      );
      this.printModalOpen.set(false);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to export Edit Log PDF.'));
    } finally {
      this.printBusy.set(false);
    }
  }
}
