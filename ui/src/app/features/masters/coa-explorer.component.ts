import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  HostListener,
  OnInit,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { extractApiErrorMessage } from '../../core/http/problem-details.interceptor';
import { isEditableTextElement } from '../../core/keyboard/collision-guard';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { InventoryStore } from '../inventory/inventory.store';
import { EditLogModalService } from '../statutory/edit-log-modal.service';
import { EditLogEntityType } from '../statutory/statutory.models';
import { ChartOfAccountsStore } from './chart-of-accounts.store';
import { AccountNature, CoaTreeNode, Ledger } from './masters.models';
import {
  SecondaryMasterKind,
  SecondaryMasterModalService,
} from './secondary-master-modal.service';

export type CoaMasterViewType =
  | 'GROUPS_LEDGERS'
  | 'VOUCHER_TYPES'
  | 'CURRENCIES'
  | 'COST_CATEGORIES'
  | 'COST_CENTRES'
  | 'STOCK_GROUPS'
  | 'STOCK_CATEGORIES'
  | 'STOCK_ITEMS'
  | 'UOMS'
  | 'GODOWNS';

export interface CoaMasterViewOption {
  readonly id: CoaMasterViewType;
  readonly group: 'Accounting Masters' | 'Inventory Masters';
  readonly label: string;
  readonly entityType: EditLogEntityType;
  readonly secondaryKind: SecondaryMasterKind;
  readonly route: string;
  readonly extraParams?: Readonly<Record<string, string>>;
}

export const COA_MASTER_VIEW_OPTIONS: readonly CoaMasterViewOption[] = [
  {
    id: 'GROUPS_LEDGERS',
    group: 'Accounting Masters',
    label: 'Groups & Ledgers (Tree)',
    entityType: 'ACCOUNT_GROUP',
    secondaryKind: 'LEDGER',
    route: '/app/masters/ledgers',
  },
  {
    id: 'VOUCHER_TYPES',
    group: 'Accounting Masters',
    label: 'Voucher Types',
    entityType: 'VOUCHER_TYPE',
    secondaryKind: 'VOUCHER_TYPE',
    route: '/app/masters/voucher-types',
  },
  {
    id: 'CURRENCIES',
    group: 'Accounting Masters',
    label: 'Currencies',
    entityType: 'CURRENCY',
    secondaryKind: 'CURRENCY',
    route: '/app/masters/currencies',
  },
  {
    id: 'COST_CATEGORIES',
    group: 'Accounting Masters',
    label: 'Cost Categories',
    entityType: 'COST_CATEGORY',
    secondaryKind: 'COST_CATEGORY',
    route: '/app/masters/cost-centres',
    extraParams: { tab: 'categories' },
  },
  {
    id: 'COST_CENTRES',
    group: 'Accounting Masters',
    label: 'Cost Centres',
    entityType: 'COST_CENTRE',
    secondaryKind: 'COST_CENTRE',
    route: '/app/masters/cost-centres',
  },
  {
    id: 'STOCK_GROUPS',
    group: 'Inventory Masters',
    label: 'Stock Groups',
    entityType: 'STOCK_GROUP',
    secondaryKind: 'STOCK_GROUP',
    route: '/app/inventory/stock-groups',
  },
  {
    id: 'STOCK_CATEGORIES',
    group: 'Inventory Masters',
    label: 'Stock Categories',
    entityType: 'STOCK_CATEGORY',
    secondaryKind: 'STOCK_CATEGORY',
    route: '/app/inventory/stock-groups',
    extraParams: { tab: 'categories' },
  },
  {
    id: 'STOCK_ITEMS',
    group: 'Inventory Masters',
    label: 'Stock Items',
    entityType: 'STOCK_ITEM',
    secondaryKind: 'STOCK_ITEM',
    route: '/app/inventory/stock-items',
  },
  {
    id: 'UOMS',
    group: 'Inventory Masters',
    label: 'Units (UOM)',
    entityType: 'UOM',
    secondaryKind: 'UOM',
    route: '/app/inventory/uoms',
  },
  {
    id: 'GODOWNS',
    group: 'Inventory Masters',
    label: 'Godowns / Locations',
    entityType: 'GODOWN',
    secondaryKind: 'GODOWN',
    route: '/app/inventory/godowns',
  },
];

export interface FlattenedCoaRow {
  readonly rowKey: string;
  readonly rowType: 'GROUP' | 'LEDGER';
  readonly id: string;
  readonly parentGroupId: string | null;
  readonly name: string;
  readonly aliasCode: string | null;
  readonly gstin: string | null;
  readonly nature: AccountNature;
  readonly depth: number;
  readonly hasChildren: boolean;
  readonly expanded: boolean;
  readonly isSystem: boolean;
  readonly openingDebit: string;
  readonly openingCredit: string;
  readonly versionNo?: number;
}

export interface CoaGenericMasterRow {
  readonly rowKey: string;
  readonly id: string;
  readonly name: string;
  readonly parentOrGroup: string;
  readonly typeBadge: string;
  readonly codeBadge: string | null;
  readonly summaryText: string;
  readonly isSystem: boolean;
  readonly entityType: EditLogEntityType;
  readonly secondaryKind: SecondaryMasterKind;
  readonly alterRoute: string;
  readonly alterParams: Readonly<Record<string, string>>;
  readonly versionNo?: number;
}

@Component({
  selector: 'mc-coa-explorer',
  standalone: true,
  imports: [FormsModule, RouterLink, CodeBadgeComponent, IndianCurrencyPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mc-coa-layout">
      <!-- Top Header & Controls -->
      <div class="mc-coa-header">
        <div>
          <h1>Chart of Accounts — {{ activeViewDescriptor().label }}</h1>
          <p class="mc-coa-sub">
            <strong>F10</strong> = Other Master (10 Views)
            @if (activeMasterView() === 'GROUPS_LEDGERS') {
              &bull; <strong><span class="mc-key-alt">F1</span></strong> = {{ detailedMode() ? 'Condensed' : 'Detailed' }}
            }
            &bull; <strong>Ctrl+Enter</strong> = Quick Alter &bull; <strong><span class="mc-key-alt">D</span></strong> = Delete
            &bull; <strong><span class="mc-key-alt">Q</span></strong> = Edit Log
          </p>
        </div>

        <div class="mc-coa-toolbar">
          <input
            type="text"
            class="mc-input mc-coa-filter-input"
            data-testid="coa-search-input"
            [ngModel]="searchFilter()"
            (ngModelChange)="onFilterChange($event)"
            placeholder="Filter masters, aliases, codes, GSTINs..."
            aria-label="Filter Chart of Accounts"
          />

          <button
            type="button"
            class="mc-btn"
            data-testid="coa-other-master-btn"
            (click)="openMasterSwitcher()"
          >
            F10: Other Master
          </button>

          @if (activeMasterView() === 'GROUPS_LEDGERS') {
            <button
              type="button"
              class="mc-btn"
              data-testid="coa-toggle-detailed-btn"
              [class.mc-btn-primary]="detailedMode()"
              (click)="toggleDetailedMode()"
            >
              <span class="mc-key-alt">F1</span>: {{ detailedMode() ? 'Detailed (Groups + Ledgers)' : 'Condensed (Groups Only)' }}
            </button>

            <button type="button" class="mc-btn" (click)="expandAll()">Expand All</button>
            <button type="button" class="mc-btn" (click)="collapseToPrimary()">Primary Only</button>
            <button type="button" class="mc-btn" (click)="createChildGroupInline()">
              + Sub-Group
            </button>
            <button type="button" class="mc-btn mc-btn-primary" (click)="createChildLedgerInline()">
              <span class="mc-key-alt">C</span>: + Ledger
            </button>
          } @else {
            <button
              type="button"
              class="mc-btn mc-btn-primary"
              data-testid="coa-create-active-master-btn"
              (click)="createInActiveViewInline()"
            >
              <span class="mc-key-alt">C</span>: + Create {{ activeViewDescriptor().label }}
            </button>
          }

          <button
            type="button"
            class="mc-btn"
            data-testid="coa-alter-selected-btn"
            [disabled]="!hasSelectedRow()"
            (click)="alterHighlightedInline()"
          >
            Ctrl+Enter: Alter
          </button>

          <button
            type="button"
            class="mc-btn"
            data-testid="coa-edit-log-btn"
            [disabled]="!hasSelectedRow()"
            (click)="openHighlightedEditLog()"
          >
            <span class="mc-key-alt">Q</span>: Edit Log
          </button>

          <button
            type="button"
            class="mc-btn mc-btn-danger"
            data-testid="coa-delete-btn"
            [disabled]="!canDeleteHighlighted()"
            (click)="requestDeleteHighlighted()"
          >
            <span class="mc-key-alt">D</span>: Delete
          </button>
        </div>
      </div>

      @if (actionError(); as err) {
        <div class="mc-coa-banner mc-coa-banner-err" data-testid="coa-action-error" role="alert">
          {{ err }}
        </div>
      }
      @if (actionStatus(); as msg) {
        <div class="mc-coa-banner mc-coa-banner-ok" data-testid="coa-action-status" role="status">
          {{ msg }}
        </div>
      }
      @if (confirmDeleteTarget(); as target) {
        <div class="mc-coa-confirm-bar" data-testid="coa-delete-confirm" role="alertdialog">
          <span>
            Confirm Delete <strong>{{ target.name }}</strong> ({{ target.entityType }})?
          </span>
          <div class="mc-coa-confirm-btns">
            <button
              type="button"
              class="mc-btn mc-btn-danger"
              data-testid="coa-confirm-delete-yes"
              (click)="confirmDeleteSelected()"
            >
              Yes, Delete (Y)
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="coa-confirm-delete-no"
              (click)="confirmDeleteTarget.set(null)"
            >
              Cancel (N)
            </button>
          </div>
        </div>
      }

      <!-- Master View Table Card -->
      <section class="mc-card mc-coa-table-card" aria-label="Chart of Accounts Hierarchy">
        <div class="mc-coa-table-scroll">
          @if (activeMasterView() === 'GROUPS_LEDGERS') {
            <table class="mc-table mc-coa-table" data-testid="coa-groups-ledgers-table">
              <thead>
                <tr>
                  <th>Particulars (Account Group / Ledger)</th>
                  <th>Type &amp; Nature</th>
                  <th>Alias / GSTIN</th>
                  <th class="mc-col-right">Opening Debit</th>
                  <th class="mc-col-right">Opening Credit</th>
                </tr>
              </thead>
              <tbody>
                @for (row of visibleRows(); track row.rowKey; let idx = $index) {
                  <tr
                    class="mc-coa-row"
                    [class.mc-coa-group-row]="row.rowType === 'GROUP'"
                    [class.mc-coa-ledger-row]="row.rowType === 'LEDGER'"
                    [class.mc-row-selected]="idx === selectedRowIndex()"
                    [attr.data-testid]="'coa-row-' + row.rowKey"
                    (click)="selectedRowIndex.set(idx)"
                    (dblclick)="drillIntoRow(row)"
                  >
                    <td [class]="indentClass(row.depth)">
                      <div class="mc-coa-cell-title">
                        @if (row.rowType === 'GROUP' && row.hasChildren) {
                          <button
                            type="button"
                            class="mc-tree-caret"
                            [attr.aria-label]="row.expanded ? 'Collapse ' + row.name : 'Expand ' + row.name"
                            (click)="toggleGroupExpand($event, row.id)"
                          >
                            {{ row.expanded ? '▾' : '▸' }}
                          </button>
                        } @else {
                          <span class="mc-tree-caret-spacer" aria-hidden="true">
                            {{ row.rowType === 'LEDGER' ? '•' : '' }}
                          </span>
                        }

                        <span [class.mc-coa-group-name]="row.rowType === 'GROUP'">
                          {{ row.name }}
                        </span>

                        @if (row.isSystem) {
                          <span class="mc-badge mc-badge-slate">System</span>
                        }
                      </div>
                    </td>

                    <td>
                      @if (row.rowType === 'GROUP') {
                        <span class="mc-badge mc-badge-slate">Group &bull; {{ row.nature }}</span>
                      } @else {
                        <span class="mc-badge mc-badge-jade">Ledger</span>
                      }
                    </td>

                    <td>
                      <div class="mc-coa-codes">
                        @if (row.aliasCode) {
                          <mc-code-badge [code]="row.aliasCode" />
                        }
                        @if (row.gstin) {
                          <mc-code-badge [code]="row.gstin" />
                        }
                        @if (!row.aliasCode && !row.gstin) {
                          <span class="mc-muted-dash">—</span>
                        }
                      </div>
                    </td>

                    <td class="mc-amount">
                      @if (isPositiveWire(row.openingDebit)) {
                        {{ row.openingDebit | mcIndianCurrency: companyContext.currencyScale() : true }}
                      } @else {
                        <span class="mc-muted-dash">—</span>
                      }
                    </td>

                    <td class="mc-amount">
                      @if (isPositiveWire(row.openingCredit)) {
                        {{ row.openingCredit | mcIndianCurrency: companyContext.currencyScale() : true }}
                      } @else {
                        <span class="mc-muted-dash">—</span>
                      }
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="5" class="mc-coa-empty">
                      @if (coaStore.loading()) {
                        Loading Chart of Accounts...
                      } @else {
                        No matching Account Groups or Ledgers found. Select an active company (<mc-code-badge code="F3" />) or clear filter.
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          } @else {
            <table class="mc-table mc-coa-table" data-testid="coa-other-master-table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Parent / Classification</th>
                  <th>Type</th>
                  <th>Code / Symbol</th>
                  <th>Details</th>
                </tr>
              </thead>
              <tbody>
                @for (row of genericMasterRows(); track row.rowKey; let idx = $index) {
                  <tr
                    class="mc-coa-row"
                    [class.mc-row-selected]="idx === selectedRowIndex()"
                    [attr.data-testid]="'coa-master-row-' + row.id"
                    (click)="selectedRowIndex.set(idx)"
                    (dblclick)="drillIntoGenericRow(row)"
                  >
                    <td>
                      <span class="mc-coa-group-name">{{ row.name }}</span>
                      @if (row.isSystem) {
                        <span class="mc-badge mc-badge-slate">System</span>
                      }
                    </td>
                    <td>{{ row.parentOrGroup }}</td>
                    <td><span class="mc-badge mc-badge-jade">{{ row.typeBadge }}</span></td>
                    <td>
                      @if (row.codeBadge) {
                        <mc-code-badge [code]="row.codeBadge" />
                      } @else {
                        <span class="mc-muted-dash">—</span>
                      }
                    </td>
                    <td>{{ row.summaryText }}</td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="5" class="mc-coa-empty">
                      No {{ activeViewDescriptor().label }} found. Press Alt+C to create one.
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </div>

        <!-- Sticky ExactDecimal Opening Balance Summary Footer -->
        <footer class="mc-coa-summary-bar" aria-label="Opening Balance Totals">
          <div class="mc-coa-summary-left">
            <span class="mc-coa-stat-pill">
              View: <strong>{{ activeViewDescriptor().label }}</strong>
            </span>
            <span class="mc-coa-stat-pill">
              Rows: <strong>{{ activeRowCount() }}</strong>
            </span>
            @if (activeMasterView() === 'GROUPS_LEDGERS') {
              <span class="mc-coa-stat-pill">
                Groups: <strong>{{ coaStore.groups().length }}</strong>
              </span>
              <span class="mc-coa-stat-pill">
                Ledgers: <strong>{{ coaStore.ledgers().length + coaStore.systemRootLedgers().length }}</strong>
              </span>
            }
            <a routerLink="/app/masters" class="mc-coa-hub-link">Masters Workbench</a>
          </div>

          <div class="mc-coa-totals-grid">
            <div class="mc-coa-total-box">
              <span class="mc-coa-total-label">Total Opening Dr</span>
              <span class="mc-amount mc-coa-total-val" data-testid="coa-total-dr">
                {{ coaStore.totalOpeningDebit() | mcIndianCurrency: companyContext.currencyScale() : true }}
              </span>
            </div>

            <div class="mc-coa-total-box">
              <span class="mc-coa-total-label">Total Opening Cr</span>
              <span class="mc-amount mc-coa-total-val" data-testid="coa-total-cr">
                {{ coaStore.totalOpeningCredit() | mcIndianCurrency: companyContext.currencyScale() : true }}
              </span>
            </div>

            <div
              class="mc-coa-total-box"
              [class.mc-coa-diff-warn]="coaStore.openingDifferenceSide() !== 'BALANCED'"
            >
              <span class="mc-coa-total-label">
                Opening Difference
                @if (coaStore.openingDifferenceSide() !== 'BALANCED') {
                  ({{ coaStore.openingDifferenceSide() }})
                }
              </span>
              <span class="mc-amount mc-coa-total-val" data-testid="coa-opening-diff">
                {{ coaStore.openingDifference() | mcIndianCurrency: companyContext.currencyScale() : true }}
              </span>
            </div>
          </div>
        </footer>
      </section>

      <!-- F10 Other Master Picker Modal -->
      @if (masterSwitcherOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="List of Masters (F10)"
          data-testid="coa-f10-modal"
          (click)="masterSwitcherOpen.set(false)"
        >
          <div class="mc-modal-dialog mc-coa-f10-dialog" (click)="$event.stopPropagation()">
            <div class="mc-modal-header">
              <span>List of Masters (F10 — Chart of Accounts)</span>
              <button type="button" class="mc-btn" (click)="masterSwitcherOpen.set(false)">
                Esc
              </button>
            </div>
            <div class="mc-modal-body mc-coa-f10-body">
              <ul class="mc-coa-f10-list" role="listbox">
                @for (opt of masterViewOptions; track opt.id; let i = $index) {
                  <li
                    role="option"
                    class="mc-coa-f10-item"
                    [class.mc-coa-f10-active]="i === switcherIndex()"
                    [attr.aria-selected]="i === switcherIndex()"
                    [attr.data-testid]="'coa-f10-option-' + opt.id"
                    (click)="selectMasterView(opt.id)"
                  >
                    <span>{{ opt.label }}</span>
                    <span class="mc-coa-f10-grp">{{ opt.group }}</span>
                  </li>
                }
              </ul>
            </div>
          </div>
        </div>
      }
    </div>
  `,
  styles: `
    .mc-coa-layout {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-coa-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: var(--mc-space-3);
      flex-wrap: wrap;
    }

    .mc-coa-sub {
      margin: 4px 0 0;
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      font-weight: 500;
    }

    .mc-coa-toolbar {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      flex-wrap: wrap;
    }

    .mc-coa-filter-input {
      width: 220px;
    }

    .mc-coa-banner {
      padding: 0.45rem 0.75rem;
      border-radius: var(--mc-radius-xs);
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
    }

    .mc-coa-banner-err {
      background: #fdecec;
      border: 1px solid #d64545;
      color: #8f1d1d;
    }

    .mc-coa-banner-ok {
      background: #ebfbf5;
      border: 1px solid #22b69c;
      color: #006d68;
    }

    .mc-coa-confirm-bar {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: var(--mc-space-3);
      padding: 0.5rem 0.8rem;
      background: #fff5f5;
      border: 1px solid #d64545;
      border-radius: var(--mc-radius-xs);
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      color: #8f1d1d;
    }

    .mc-coa-confirm-btns {
      display: flex;
      gap: var(--mc-space-2);
    }

    .mc-coa-table-card {
      display: flex;
      flex-direction: column;
      overflow: hidden;
    }

    .mc-coa-table-scroll {
      max-height: calc(100vh - 265px);
      overflow-y: auto;
    }

    .mc-coa-group-row {
      background: rgba(246, 250, 249, 0.55);
    }

    .mc-coa-group-name {
      font-weight: 700;
      color: var(--mc-color-slate-900);
    }

    .mc-coa-ledger-row {
      font-weight: 500;
      color: var(--mc-color-slate-800);
    }

    .mc-coa-cell-title {
      display: flex;
      align-items: center;
      gap: 6px;
    }

    .mc-tree-caret {
      width: 20px;
      height: 20px;
      padding: 0;
      border: 1px solid var(--mc-color-slate-200);
      border-radius: var(--mc-radius-xs);
      background: var(--mc-color-surface);
      color: var(--mc-color-teal-700);
      font-size: 12px;
      font-weight: 700;
      cursor: pointer;
    }

    .mc-tree-caret-spacer {
      display: inline-flex;
      justify-content: center;
      width: 20px;
      color: var(--mc-color-slate-500);
    }

    .mc-indent-0 {
      padding-left: 0.625rem !important;
    }

    .mc-indent-1 {
      padding-left: 1.75rem !important;
    }

    .mc-indent-2 {
      padding-left: 2.875rem !important;
    }

    .mc-indent-3 {
      padding-left: 4rem !important;
    }

    .mc-indent-4 {
      padding-left: 5.125rem !important;
    }

    .mc-indent-5 {
      padding-left: 6.25rem !important;
    }

    .mc-indent-6 {
      padding-left: 7.375rem !important;
    }

    .mc-coa-codes {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-wrap: wrap;
    }

    .mc-muted-dash {
      color: var(--mc-color-slate-400);
    }

    .mc-coa-empty {
      padding: var(--mc-space-5) !important;
      text-align: center;
      color: var(--mc-color-slate-600);
      font-weight: 500;
    }

    .mc-coa-summary-bar {
      padding: 0.6rem 1rem;
      background: var(--mc-color-slate-900);
      color: var(--mc-color-surface);
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-4);
      flex-wrap: wrap;
      border-top: 2px solid var(--mc-color-verdigris-teal);
    }

    .mc-coa-summary-left {
      display: flex;
      align-items: center;
      gap: var(--mc-space-3);
      font-size: var(--mc-font-size-xs);
    }

    .mc-coa-stat-pill {
      padding: 0.15rem 0.5rem;
      background: rgba(255, 255, 255, 0.1);
      border-radius: var(--mc-radius-xs);
    }

    .mc-coa-hub-link {
      color: var(--mc-color-mint-signal);
      font-weight: 600;
      text-decoration: none;
    }

    .mc-coa-totals-grid {
      display: flex;
      align-items: center;
      gap: var(--mc-space-4);
      flex-wrap: wrap;
    }

    .mc-coa-total-box {
      display: flex;
      flex-direction: column;
      align-items: flex-end;
      gap: 2px;
    }

    .mc-coa-total-label {
      font-size: 11px;
      font-weight: 600;
      color: var(--mc-color-slate-300);
      text-transform: uppercase;
      letter-spacing: 0.03em;
    }

    .mc-coa-total-val {
      font-size: var(--mc-font-size-md);
      color: var(--mc-color-mint-signal);
    }

    .mc-coa-diff-warn .mc-coa-total-val {
      color: #fcd34d;
    }

    .mc-coa-f10-dialog {
      width: min(460px, 92vw);
    }

    .mc-coa-f10-body {
      padding: 0;
    }

    .mc-coa-f10-list {
      list-style: none;
      margin: 0;
      padding: 0;
      max-height: 60vh;
      overflow-y: auto;
    }

    .mc-coa-f10-item {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 0.5rem 0.85rem;
      border-bottom: 1px solid var(--mc-color-slate-100);
      cursor: pointer;
      font-weight: 600;
      font-size: var(--mc-font-size-sm);
    }

    .mc-coa-f10-active {
      background: var(--mc-color-verdigris-teal);
      color: var(--mc-color-surface);
    }

    .mc-coa-f10-grp {
      font-size: 11px;
      opacity: 0.8;
    }
  `,
})
export class CoaExplorerComponent implements OnInit {
  readonly coaStore = inject(ChartOfAccountsStore);
  readonly inventoryStore = inject(InventoryStore);
  readonly companyContext = inject(CompanyContextStore);

  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly secondaryMasterModal = inject(SecondaryMasterModalService);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);

  readonly masterViewOptions = COA_MASTER_VIEW_OPTIONS;
  readonly activeMasterView = signal<CoaMasterViewType>('GROUPS_LEDGERS');
  readonly masterSwitcherOpen = signal<boolean>(false);
  readonly switcherIndex = signal<number>(0);

  /**
   * `false` = Condensed (Groups Only when search is empty),
   * `true` = Detailed (Groups + Ledgers).
   * Toggled via `Alt+F1` (`report.toggleDetailed`).
   */
  readonly detailedMode = signal<boolean>(false);
  readonly searchFilter = signal<string>('');
  readonly collapsedGroupIds = signal<ReadonlySet<string>>(new Set());
  readonly selectedRowIndex = signal<number>(0);

  readonly actionError = signal<string | null>(null);
  readonly actionStatus = signal<string | null>(null);
  readonly confirmDeleteTarget = signal<{
    readonly id: string;
    readonly name: string;
    readonly entityType: EditLogEntityType;
    readonly versionNo?: number;
  } | null>(null);

  readonly activeViewDescriptor = computed<CoaMasterViewOption>(
    () =>
      COA_MASTER_VIEW_OPTIONS.find((v) => v.id === this.activeMasterView()) ??
      COA_MASTER_VIEW_OPTIONS[0],
  );

  readonly visibleRows = computed<readonly FlattenedCoaRow[]>(() => {
    const roots = this.coaStore.coaTree();
    const showLedgers = this.detailedMode();
    const collapsed = this.collapsedGroupIds();
    const q = this.searchFilter().trim().toLowerCase();
    const includeLedgers = showLedgers || q.length > 0;
    const rows: FlattenedCoaRow[] = [];

    const matchesQuery = (text: string | null | undefined): boolean =>
      Boolean(text && text.toLowerCase().includes(q));

    const nodeHasMatch = (node: CoaTreeNode): boolean => {
      if (!q) return true;
      if (matchesQuery(node.name) || matchesQuery(node.aliasCode)) return true;
      if (
        node.ledgers.some(
          (l) => matchesQuery(l.name) || matchesQuery(l.aliasCode) || matchesQuery(l.gstin),
        )
      ) {
        return true;
      }
      return node.children.some((c) => nodeHasMatch(c));
    };

    const visit = (nodes: readonly CoaTreeNode[], depth: number): void => {
      for (const node of nodes) {
        if (!nodeHasMatch(node)) {
          continue;
        }
        const hasVisibleChildren =
          node.children.length > 0 || (includeLedgers && node.ledgers.length > 0);
        const isExpanded = q.length > 0 ? true : !collapsed.has(node.id);

        rows.push({
          rowKey: `GRP:${node.id}`,
          rowType: 'GROUP',
          id: node.id,
          parentGroupId: node.parentGroupId,
          name: node.name,
          aliasCode: node.aliasCode,
          gstin: null,
          nature: node.nature,
          depth,
          hasChildren: hasVisibleChildren,
          expanded: isExpanded,
          isSystem: node.isSystemGroup,
          openingDebit: node.openingDebit,
          openingCredit: node.openingCredit,
          versionNo: node.versionNo,
        });

        if (isExpanded) {
          if (node.children.length > 0) {
            visit(node.children, depth + 1);
          }
          if (includeLedgers) {
            for (const led of node.ledgers) {
              if (
                q &&
                !matchesQuery(node.name) &&
                !matchesQuery(led.name) &&
                !matchesQuery(led.aliasCode) &&
                !matchesQuery(led.gstin)
              ) {
                continue;
              }
              rows.push(this.toLedgerRow(led, node.nature, depth + 1));
            }
          }
        }
      }
    };

    visit(roots, 0);

    if (includeLedgers) {
      for (const rootLed of this.coaStore.systemRootLedgers()) {
        if (q && !matchesQuery(rootLed.name) && !matchesQuery(rootLed.aliasCode)) {
          continue;
        }
        rows.push(this.toLedgerRow(rootLed, 'LIABILITIES', 0));
      }
    }

    return rows;
  });

  readonly genericMasterRows = computed<readonly CoaGenericMasterRow[]>(() => {
    const view = this.activeMasterView();
    const q = this.searchFilter().trim().toLowerCase();
    const matches = (parts: readonly (string | null | undefined)[]): boolean =>
      !q || parts.some((p) => Boolean(p && p.toLowerCase().includes(q)));

    switch (view) {
      case 'VOUCHER_TYPES':
        return this.coaStore
          .voucherTypes()
          .filter((vt) => matches([vt.name, vt.abbreviation, vt.baseCategory, vt.numberingMethod]))
          .map((vt) => ({
            rowKey: `VT:${vt.id}`,
            id: vt.id,
            name: vt.name,
            parentOrGroup: vt.parentVoucherType ?? vt.baseCategory,
            typeBadge: vt.baseCategory,
            codeBadge: vt.abbreviation || null,
            summaryText: `${vt.numberingMethod} · ${vt.defaultEntryMode}`,
            isSystem: Boolean(vt.isSystemVoucherType),
            entityType: 'VOUCHER_TYPE' as const,
            secondaryKind: 'VOUCHER_TYPE' as const,
            alterRoute: '/app/masters/voucher-types',
            alterParams: { mode: 'alter', id: vt.id },
            versionNo: vt.versionNo,
          }));

      case 'CURRENCIES':
        return this.coaStore
          .currencies()
          .filter((c) => matches([c.isoCode, c.formalName, c.symbol]))
          .map((c) => ({
            rowKey: `CUR:${c.id}`,
            id: c.id,
            name: `${c.isoCode} — ${c.formalName}`,
            parentOrGroup: c.isBaseCurrency ? 'Base Currency' : 'Foreign Currency',
            typeBadge: c.symbol,
            codeBadge: c.isoCode,
            summaryText: `${c.decimalPlaces} decimal places`,
            isSystem: Boolean(c.isBaseCurrency),
            entityType: 'CURRENCY' as const,
            secondaryKind: 'CURRENCY' as const,
            alterRoute: '/app/masters/currencies',
            alterParams: { mode: 'alter', id: c.id },
            versionNo: c.versionNo,
          }));

      case 'COST_CATEGORIES':
        return this.coaStore
          .costCategories()
          .filter((cat) => matches([cat.name]))
          .map((cat) => ({
            rowKey: `CCAT:${cat.id}`,
            id: cat.id,
            name: cat.name,
            parentOrGroup: cat.isPrimaryCategory ? 'Primary Dimension' : 'Parallel Dimension',
            typeBadge: 'Cost Category',
            codeBadge: null,
            summaryText: [
              cat.allocateRevenueItems ? 'Revenue' : null,
              cat.allocateNonRevenueItems ? 'Non-Revenue' : null,
            ]
              .filter(Boolean)
              .join(' + ') || 'No allocation flags',
            isSystem: Boolean(cat.isPrimaryCategory),
            entityType: 'COST_CATEGORY' as const,
            secondaryKind: 'COST_CATEGORY' as const,
            alterRoute: '/app/masters/cost-centres',
            alterParams: { mode: 'alter', tab: 'categories', id: cat.id },
            versionNo: cat.versionNo,
          }));

      case 'COST_CENTRES':
        return this.coaStore
          .costCentres()
          .filter((cc) => matches([cc.name, cc.aliasCode, cc.costCategoryName, cc.parentCostCentreName]))
          .map((cc) => ({
            rowKey: `CC:${cc.id}`,
            id: cc.id,
            name: cc.name,
            parentOrGroup: cc.parentCostCentreName ?? 'Primary',
            typeBadge: cc.costCategoryName ?? 'Primary Cost Category',
            codeBadge: cc.aliasCode,
            summaryText: `Depth ${cc.depthLevel}`,
            isSystem: false,
            entityType: 'COST_CENTRE' as const,
            secondaryKind: 'COST_CENTRE' as const,
            alterRoute: '/app/masters/cost-centres',
            alterParams: { mode: 'alter', id: cc.id },
            versionNo: cc.versionNo,
          }));

      case 'STOCK_GROUPS':
        return this.inventoryStore
          .stockGroups()
          .filter((sg) => matches([sg.name, sg.aliasCode, sg.hsnSacCode, sg.parentStockGroupName]))
          .map((sg) => ({
            rowKey: `SG:${sg.id}`,
            id: sg.id,
            name: sg.name,
            parentOrGroup: sg.parentStockGroupName ?? 'Primary',
            typeBadge: 'Stock Group',
            codeBadge: sg.hsnSacCode ?? sg.aliasCode ?? null,
            summaryText: sg.gstRatePct ? `GST ${sg.gstRatePct}%` : 'Inherits parent GST',
            isSystem: false,
            entityType: 'STOCK_GROUP' as const,
            secondaryKind: 'STOCK_GROUP' as const,
            alterRoute: '/app/inventory/stock-groups',
            alterParams: { mode: 'alter', id: sg.id },
            versionNo: sg.versionNo,
          }));

      case 'STOCK_CATEGORIES':
        return this.inventoryStore
          .stockCategories()
          .filter((sc) => matches([sc.name, sc.aliasCode, sc.parentStockCategoryName]))
          .map((sc) => ({
            rowKey: `SC:${sc.id}`,
            id: sc.id,
            name: sc.name,
            parentOrGroup: sc.parentStockCategoryName ?? 'Primary',
            typeBadge: 'Stock Category',
            codeBadge: sc.aliasCode ?? null,
            summaryText: 'Parallel inventory dimension',
            isSystem: false,
            entityType: 'STOCK_CATEGORY' as const,
            secondaryKind: 'STOCK_CATEGORY' as const,
            alterRoute: '/app/inventory/stock-groups',
            alterParams: { mode: 'alter', tab: 'categories', id: sc.id },
            versionNo: sc.versionNo,
          }));

      case 'STOCK_ITEMS':
        return this.inventoryStore
          .stockItems()
          .filter((si) =>
            matches([si.name, si.partNo, si.aliasCode, si.hsnSacCode, si.stockGroupName]),
          )
          .map((si) => ({
            rowKey: `SI:${si.id}`,
            id: si.id,
            name: si.name,
            parentOrGroup: si.stockGroupName ?? 'Primary',
            typeBadge: si.baseUomSymbol,
            codeBadge: si.hsnSacCode ?? si.partNo ?? null,
            summaryText: `${si.costingMethod}${si.gstRatePct ? ' · GST ' + si.gstRatePct + '%' : ''}`,
            isSystem: false,
            entityType: 'STOCK_ITEM' as const,
            secondaryKind: 'STOCK_ITEM' as const,
            alterRoute: '/app/inventory/stock-items',
            alterParams: { mode: 'alter', id: si.id },
            versionNo: si.versionNo,
          }));

      case 'UOMS':
        return this.inventoryStore
          .uoms()
          .filter((u) => matches([u.symbol, u.formalName, u.gstUqcCode, u.uomType]))
          .map((u) => ({
            rowKey: `UOM:${u.id}`,
            id: u.id,
            name: u.formalName ? `${u.symbol} — ${u.formalName}` : u.symbol,
            parentOrGroup: u.uomType === 'COMPOUND' ? 'Compound Unit' : 'Simple Unit',
            typeBadge: u.uomType,
            codeBadge: u.gstUqcCode ?? u.symbol,
            summaryText: `${u.decimalPlaces} decimal places`,
            isSystem: false,
            entityType: 'UOM' as const,
            secondaryKind: 'UOM' as const,
            alterRoute: '/app/inventory/uoms',
            alterParams: { mode: 'alter', id: u.id },
            versionNo: u.versionNo,
          }));

      case 'GODOWNS':
        return this.inventoryStore
          .godowns()
          .filter((g) => matches([g.name, g.aliasCode, g.parentGodownName]))
          .map((g) => ({
            rowKey: `GD:${g.id}`,
            id: g.id,
            name: g.name,
            parentOrGroup: g.parentGodownName ?? 'Primary',
            typeBadge: g.isSystemGodown ? 'Main Location' : 'Godown',
            codeBadge: g.aliasCode ?? null,
            summaryText: g.allowStorageOfMaterials ? 'Storage Enabled' : 'Storage Disabled',
            isSystem: Boolean(g.isSystemGodown),
            entityType: 'GODOWN' as const,
            secondaryKind: 'GODOWN' as const,
            alterRoute: '/app/inventory/godowns',
            alterParams: { mode: 'alter', id: g.id },
            versionNo: g.versionNo,
          }));

      default:
        return [];
    }
  });

  readonly activeRowCount = computed(() =>
    this.activeMasterView() === 'GROUPS_LEDGERS'
      ? this.visibleRows().length
      : this.genericMasterRows().length,
  );

  readonly hasSelectedRow = computed(() => this.activeRowCount() > 0);

  readonly canDeleteHighlighted = computed(() => {
    if (this.companyContext.quarantined()) return false;
    if (this.activeMasterView() === 'GROUPS_LEDGERS') {
      const row = this.visibleRows()[this.selectedRowIndex()];
      return Boolean(row && !row.isSystem);
    }
    const row = this.genericMasterRows()[this.selectedRowIndex()];
    return Boolean(row && !row.isSystem);
  });

  ngOnInit(): void {
    void this.coaStore.ensureAccountingMastersLoaded();

    const scope = this.embeddedOverlay() ? 'MODAL' : 'SCREEN';
    const isTopActive = (): boolean =>
      !this.secondaryMasterModal.isOpen() &&
      !this.editLogModal.isOpen() &&
      !this.masterSwitcherOpen();

    const disposers = [
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        scope,
        () => {
          if (this.activeMasterView() === 'GROUPS_LEDGERS') {
            this.toggleDetailedMode();
          }
        },
        isTopActive,
      ),
      this.shortcutRegistry.bindHandler(
        'voucher.otherVouchers',
        scope,
        () => {
          this.openMasterSwitcher();
        },
        () => !this.secondaryMasterModal.isOpen() && !this.editLogModal.isOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'inline.createOrCalc',
        scope,
        () => {
          if (this.activeMasterView() === 'GROUPS_LEDGERS') {
            this.createChildLedgerInline();
          } else {
            this.createInActiveViewInline();
          }
        },
        isTopActive,
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          this.requestDeleteHighlighted();
        },
        () => isTopActive() && this.canDeleteHighlighted(),
      ),
      this.shortcutRegistry.bindHandler(
        'audit.editLog',
        scope,
        () => {
          this.openHighlightedEditLog();
        },
        () => isTopActive() && this.hasSelectedRow(),
      ),
      this.shortcutRegistry.bindHandler(
        'report.explodeRow',
        scope,
        () => {
          if (this.activeMasterView() === 'GROUPS_LEDGERS') {
            const row = this.visibleRows()[this.selectedRowIndex()];
            if (row?.rowType === 'GROUP') {
              this.toggleGroupExpand(null, row.id);
            }
          }
        },
        isTopActive,
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) {
        d();
      }
    });
  }

  openMasterSwitcher(): void {
    const curIdx = Math.max(
      0,
      COA_MASTER_VIEW_OPTIONS.findIndex((o) => o.id === this.activeMasterView()),
    );
    this.switcherIndex.set(curIdx);
    this.masterSwitcherOpen.set(true);
  }

  selectMasterView(view: CoaMasterViewType): void {
    this.activeMasterView.set(view);
    this.masterSwitcherOpen.set(false);
    this.searchFilter.set('');
    this.selectedRowIndex.set(0);
    this.actionError.set(null);
    this.actionStatus.set(null);
    this.confirmDeleteTarget.set(null);

    if (view === 'VOUCHER_TYPES' && this.coaStore.voucherTypes().length === 0) {
      void this.coaStore.loadVoucherTypes();
    } else if (view === 'CURRENCIES' && this.coaStore.currencies().length === 0) {
      void this.coaStore.loadCurrencies();
    } else if (
      (view === 'COST_CATEGORIES' || view === 'COST_CENTRES') &&
      this.coaStore.costCategories().length === 0 &&
      this.coaStore.costCentres().length === 0
    ) {
      void this.coaStore.loadCostCentresAndCategories();
    } else if (
      view === 'STOCK_GROUPS' ||
      view === 'STOCK_CATEGORIES' ||
      view === 'STOCK_ITEMS' ||
      view === 'UOMS' ||
      view === 'GODOWNS'
    ) {
      void this.inventoryStore.ensureLoaded();
    }
  }

  indentClass(depth: number): string {
    const clamped = Math.min(6, Math.max(0, depth));
    return `mc-indent-${clamped}`;
  }

  isPositiveWire(wire: string): boolean {
    const cleaned = wire.trim();
    return cleaned.length > 0 && !/^0+(\.0+)?$/.test(cleaned);
  }

  toggleDetailedMode(): void {
    this.detailedMode.set(!this.detailedMode());
    this.clampSelection();
  }

  onFilterChange(val: string): void {
    this.searchFilter.set(val);
    this.selectedRowIndex.set(0);
  }

  expandAll(): void {
    this.collapsedGroupIds.set(new Set());
  }

  collapseToPrimary(): void {
    const ids = new Set<string>();
    const collect = (nodes: readonly CoaTreeNode[]): void => {
      for (const n of nodes) {
        ids.add(n.id);
        collect(n.children);
      }
    };
    collect(this.coaStore.coaTree());
    this.collapsedGroupIds.set(ids);
    this.clampSelection();
  }

  toggleGroupExpand(event: MouseEvent | null, groupId: string): void {
    event?.stopPropagation();
    const next = new Set(this.collapsedGroupIds());
    if (next.has(groupId)) {
      next.delete(groupId);
    } else {
      next.add(groupId);
    }
    this.collapsedGroupIds.set(next);
    this.clampSelection();
  }

  @HostListener('window:keydown', ['$event'])
  onArrowNavigation(event: KeyboardEvent): void {
    if (this.secondaryMasterModal.isOpen() || this.editLogModal.isOpen()) {
      return;
    }

    if (this.masterSwitcherOpen()) {
      if (event.key === 'Escape') {
        event.preventDefault();
        event.stopPropagation();
        this.masterSwitcherOpen.set(false);
        return;
      }
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.switcherIndex.set((this.switcherIndex() + 1) % COA_MASTER_VIEW_OPTIONS.length);
        return;
      }
      if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.switcherIndex.set(
          (this.switcherIndex() - 1 + COA_MASTER_VIEW_OPTIONS.length) %
            COA_MASTER_VIEW_OPTIONS.length,
        );
        return;
      }
      if (event.key === 'Enter') {
        event.preventDefault();
        const chosen = COA_MASTER_VIEW_OPTIONS[this.switcherIndex()];
        if (chosen) {
          this.selectMasterView(chosen.id);
        }
        return;
      }
      return;
    }

    if (this.confirmDeleteTarget()) {
      if (event.key === 'Escape' || event.key.toLowerCase() === 'n') {
        event.preventDefault();
        event.stopPropagation();
        this.confirmDeleteTarget.set(null);
        return;
      }
      if (event.key === 'Enter' || event.key.toLowerCase() === 'y') {
        event.preventDefault();
        event.stopPropagation();
        void this.confirmDeleteSelected();
        return;
      }
      return;
    }

    if (isEditableTextElement(event.target)) {
      return;
    }

    if (event.key === 'Enter' && (event.ctrlKey || event.metaKey) && !event.altKey) {
      if (this.hasSelectedRow()) {
        event.preventDefault();
        event.stopPropagation();
        this.alterHighlightedInline();
      }
      return;
    }

    if (event.ctrlKey || event.altKey || event.metaKey) {
      return;
    }

    const totalRows = this.activeRowCount();
    if (totalRows === 0) {
      return;
    }

    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedRowIndex.set(Math.min(totalRows - 1, this.selectedRowIndex() + 1));
      return;
    }

    if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedRowIndex.set(Math.max(0, this.selectedRowIndex() - 1));
      return;
    }

    if (this.activeMasterView() === 'GROUPS_LEDGERS') {
      const activeRow = this.visibleRows()[this.selectedRowIndex()];
      if (!activeRow) return;

      if (event.key === 'ArrowLeft' && activeRow.rowType === 'GROUP' && activeRow.expanded) {
        event.preventDefault();
        this.toggleGroupExpand(null, activeRow.id);
        return;
      }

      if (event.key === 'ArrowRight' && activeRow.rowType === 'GROUP' && !activeRow.expanded) {
        event.preventDefault();
        this.toggleGroupExpand(null, activeRow.id);
        return;
      }

      if (event.key === 'Enter') {
        event.preventDefault();
        this.drillIntoRow(activeRow);
      }
      return;
    }

    const genericRow = this.genericMasterRows()[this.selectedRowIndex()];
    if (genericRow && event.key === 'Enter') {
      event.preventDefault();
      this.drillIntoGenericRow(genericRow);
    }
  }

  alterHighlightedInline(): void {
    this.actionError.set(null);
    if (this.activeMasterView() === 'GROUPS_LEDGERS') {
      const row = this.visibleRows()[this.selectedRowIndex()];
      if (!row) return;
      const kind: SecondaryMasterKind = row.rowType === 'GROUP' ? 'GROUP' : 'LEDGER';
      void this.secondaryMasterModal.openAlter(kind, row.id);
      return;
    }

    const row = this.genericMasterRows()[this.selectedRowIndex()];
    if (!row) return;
    void this.secondaryMasterModal.openAlter(row.secondaryKind, row.id);
  }

  openHighlightedEditLog(): void {
    if (this.activeMasterView() === 'GROUPS_LEDGERS') {
      const row = this.visibleRows()[this.selectedRowIndex()];
      if (!row) return;
      this.editLogModal.open({
        entityType: row.rowType === 'GROUP' ? 'ACCOUNT_GROUP' : 'LEDGER',
        entityId: row.id,
        entityLabel: row.name,
      });
      return;
    }

    const row = this.genericMasterRows()[this.selectedRowIndex()];
    if (!row) return;
    this.editLogModal.open({
      entityType: row.entityType,
      entityId: row.id,
      entityLabel: row.name,
    });
  }

  requestDeleteHighlighted(): void {
    this.actionError.set(null);
    this.actionStatus.set(null);
    if (this.activeMasterView() === 'GROUPS_LEDGERS') {
      const row = this.visibleRows()[this.selectedRowIndex()];
      if (!row) return;
      if (row.isSystem) {
        this.actionError.set(`System ${row.rowType === 'GROUP' ? 'group' : 'ledger'} "${row.name}" cannot be deleted.`);
        return;
      }
      this.confirmDeleteTarget.set({
        id: row.id,
        name: row.name,
        entityType: row.rowType === 'GROUP' ? 'ACCOUNT_GROUP' : 'LEDGER',
        versionNo: row.versionNo,
      });
      return;
    }

    const row = this.genericMasterRows()[this.selectedRowIndex()];
    if (!row) return;
    if (row.isSystem) {
      this.actionError.set(`System master "${row.name}" cannot be deleted.`);
      return;
    }
    this.confirmDeleteTarget.set({
      id: row.id,
      name: row.name,
      entityType: row.entityType,
      versionNo: row.versionNo,
    });
  }

  async confirmDeleteSelected(): Promise<void> {
    const target = this.confirmDeleteTarget();
    if (!target) return;
    this.confirmDeleteTarget.set(null);
    this.actionError.set(null);
    this.actionStatus.set(null);

    try {
      switch (target.entityType) {
        case 'ACCOUNT_GROUP':
          await this.coaStore.deleteGroup(target.id, target.versionNo);
          break;
        case 'LEDGER':
          await this.coaStore.deleteLedger(target.id, target.versionNo);
          break;
        case 'VOUCHER_TYPE':
          await this.coaStore.deleteVoucherType(target.id, target.versionNo);
          break;
        case 'CURRENCY':
          await this.coaStore.deleteCurrency(target.id, target.versionNo);
          break;
        case 'COST_CATEGORY':
          await this.coaStore.deleteCostCategory(target.id, target.versionNo);
          break;
        case 'COST_CENTRE':
          await this.coaStore.deleteCostCentre(target.id, target.versionNo);
          break;
        case 'STOCK_GROUP':
          await this.inventoryStore.deleteStockGroup(target.id);
          break;
        case 'STOCK_CATEGORY':
          await this.inventoryStore.deleteStockCategory(target.id);
          break;
        case 'STOCK_ITEM':
          await this.inventoryStore.deleteStockItem(target.id);
          break;
        case 'UOM':
          await this.inventoryStore.deleteUom(target.id);
          break;
        case 'GODOWN':
          await this.inventoryStore.deleteGodown(target.id);
          break;
        default:
          return;
      }
      this.actionStatus.set(`Deleted "${target.name}".`);
      this.clampSelection();
    } catch (err: unknown) {
      this.actionError.set(extractApiErrorMessage(err, `Unable to delete "${target.name}".`));
    }
  }

  drillIntoRow(row: FlattenedCoaRow): void {
    const route = row.rowType === 'GROUP' ? '/app/masters/groups' : '/app/masters/ledgers';
    const params = { mode: 'alter', id: row.id };

    if (this.embeddedOverlay()) {
      this.navStack.push({
        title: `${row.rowType === 'GROUP' ? 'Group' : 'Ledger'} Alteration — ${row.name}`,
        route,
        params,
      });
      return;
    }

    void this.router.navigate([route], { queryParams: params });
  }

  drillIntoGenericRow(row: CoaGenericMasterRow): void {
    if (this.embeddedOverlay()) {
      this.navStack.push({
        title: `${row.typeBadge} Alteration — ${row.name}`,
        route: row.alterRoute,
        params: row.alterParams,
      });
      return;
    }
    void this.router.navigate([row.alterRoute], { queryParams: row.alterParams });
  }

  createChildLedgerInline(): void {
    const highlighted = this.visibleRows()[this.selectedRowIndex()];
    const targetGroupId =
      highlighted?.rowType === 'GROUP' ? highlighted.id : (highlighted?.parentGroupId ?? null);
    this.detailedMode.set(true);
    void this.secondaryMasterModal.open({
      kind: 'LEDGER',
      defaultGroupId: targetGroupId,
    });
  }

  createChildGroupInline(): void {
    const highlighted = this.visibleRows()[this.selectedRowIndex()];
    const targetParentId =
      highlighted?.rowType === 'GROUP' ? highlighted.id : (highlighted?.parentGroupId ?? null);
    void this.secondaryMasterModal.open({
      kind: 'GROUP',
      defaultParentGroupId: targetParentId,
    });
  }

  createInActiveViewInline(): void {
    const desc = this.activeViewDescriptor();
    void this.secondaryMasterModal.open({
      kind: desc.secondaryKind,
    });
  }

  private toLedgerRow(led: Ledger, nature: AccountNature, depth: number): FlattenedCoaRow {
    const scale = this.companyContext.currencyScale();
    const zero = '0.' + '0'.repeat(scale);
    return {
      rowKey: `LED:${led.id}`,
      rowType: 'LEDGER',
      id: led.id,
      parentGroupId: led.groupId,
      name: led.name,
      aliasCode: led.aliasCode,
      gstin: led.gstin,
      nature,
      depth,
      hasChildren: false,
      expanded: false,
      isSystem: Boolean(led.isSystemLedger),
      openingDebit: led.openingSide === 'DR' ? led.openingBalance : zero,
      openingCredit: led.openingSide === 'CR' ? led.openingBalance : zero,
      versionNo: led.versionNo,
    };
  }

  private clampSelection(): void {
    const maxIdx = Math.max(0, this.activeRowCount() - 1);
    if (this.selectedRowIndex() > maxIdx) {
      this.selectedRowIndex.set(maxIdx);
    }
  }
}
