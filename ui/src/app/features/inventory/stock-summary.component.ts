import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  HostListener,
  OnInit,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { isEditableTextElement } from '../../core/keyboard/collision-guard';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { ExactDecimal } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { ReportOutputModalComponent } from '../../shared/components/report-output-modal/report-output-modal.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import { ChartOfAccountsStore } from '../masters/chart-of-accounts.store';
import { ReportsService } from '../reports/reports.service';
import {
  BatchAgeingReportDto,
  BatchAgeingRowDto,
  BatchExpiryStatus,
  BillsPendingReportDto,
  BillsPendingType,
  BomCostEstimationReportDto,
  GodownHierarchyNodeDto,
  GodownSummaryReportDto,
  InventoryRegisterReportDto,
  InventoryRegisterType,
  MovementAnalysisGroupBy,
  MovementAnalysisReportDto,
  MovementAnalysisVoucherRowDto,
  OpenOrderLineDto,
  OrderStatusFilter,
  OrderVoucherKind,
  STOCK_COSTING_METHOD_OPTIONS,
  STOCK_VALUATION_OVERRIDE_OPTIONS,
  StockCategorySummaryReportDto,
  StockItemMonthlyBucketDto,
  StockItemMonthlyReportDto,
  StockSummaryGroupNodeDto,
  StockSummaryItemDto,
  StockSummaryReportDto,
  StockValuationOverrideMethod,
} from './inventory.models';
import { InventoryService } from './inventory.service';
import { InventoryStore } from './inventory.store';

export type InventoryReportTab =
  | 'STOCK_SUMMARY'
  | 'STOCK_ITEM_MONTHLY'
  | 'MOVEMENT_ANALYSIS'
  | 'GODOWN_SUMMARY'
  | 'BATCH_AGEING'
  | 'OPEN_ORDERS'
  | 'BILLS_PENDING'
  | 'INVENTORY_REGISTERS'
  | 'STOCK_CATEGORY_SUMMARY'
  | 'BOM_COST_ESTIMATION';

export interface GroupedStockSummarySection {
  readonly group: StockSummaryGroupNodeDto | null;
  readonly groupTitle: string;
  readonly items: readonly StockSummaryItemDto[];
}

export interface StockSummaryComparativeColumn {
  readonly id: string;
  readonly label: string;
  readonly fromDate: string;
  readonly toDate: string;
  readonly valuationMethodOverride: StockValuationOverrideMethod | null;
  readonly report: StockSummaryReportDto;
}

export interface StockSummaryNavRow {
  readonly kind: 'GROUP' | 'ITEM';
  readonly key: string;
  readonly group?: StockSummaryGroupNodeDto;
  readonly item?: StockSummaryItemDto;
}

interface InventoryDrillFrame {
  readonly tab: InventoryReportTab;
  readonly stockGroupId: string | null;
  readonly stockItemId: string | null;
  readonly godownId: string | null;
  readonly fromDate: string;
  readonly toDate: string;
  readonly cursorKey: string | null;
  readonly cursorIndex: number;
}

export interface FlatGodownNode {
  readonly node: GodownHierarchyNodeDto;
  readonly depth: number;
}

export interface OrderAgeingBucketSummary {
  readonly label: string;
  readonly count: number;
  readonly pendingQty: string;
  readonly pendingValue: string;
}

function deriveBatchStatus(
  batch: BatchAgeingRowDto,
  thresholdDays: number,
): BatchExpiryStatus {
  if (batch.expiryStatus) {
    return batch.expiryStatus;
  }
  if (!batch.expiryDate) {
    return 'NO_EXPIRY';
  }
  if (batch.isExpired || (batch.daysToExpiry !== null && batch.daysToExpiry < 0)) {
    return 'EXPIRED';
  }
  if (batch.daysToExpiry !== null && batch.daysToExpiry <= thresholdDays) {
    return 'EXPIRING_SOON';
  }
  return 'FRESH';
}

@Component({
  selector: 'mc-stock-summary',
  standalone: true,
  imports: [
    FormsModule,
    RouterLink,
    CodeBadgeComponent,
    IndianCurrencyPipe,
    SemanticIconComponent,
    ReportOutputModalComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div
      class="mc-stocksumm-shell"
      [class.mc-stocksumm-embedded]="embeddedOverlay()"
      data-testid="inventory-reports-workbench"
    >
      <!-- Header & Action Toolbar -->
      <header class="mc-stocksumm-header mc-card">
        <div class="mc-stocksumm-title-group">
          <div class="mc-stocksumm-heading-row">
            <h1 class="mc-stocksumm-title" data-testid="inventory-report-title">
              {{ activeHeaderTitle() }}
            </h1>
            <mc-code-badge [code]="periodBadgeText()" />
            @if (valuationMethodOverride(); as methodOverride) {
              <span class="mc-badge mc-badge-jade" data-testid="stock-summary-valuation-badge">
                Valuation: {{ formatCostingMethod(methodOverride) }}
              </span>
            } @else {
              <span class="mc-badge mc-badge-slate" data-testid="stock-summary-valuation-badge">
                Valuation: Master Default
              </span>
            }
            @if (detailedMode()) {
              <span class="mc-badge mc-badge-jade" data-testid="stock-summary-detailed-badge">
                Detailed
              </span>
            }
            @if (itemWiseMode() && activeTab() === 'STOCK_SUMMARY') {
              <span class="mc-badge mc-badge-jade" data-testid="stock-summary-itemwise-badge">
                Item-Wise (F5)
              </span>
            }
            @if (showProfit() && activeTab() === 'STOCK_SUMMARY') {
              <span class="mc-badge mc-badge-jade" data-testid="stock-summary-profit-badge">
                Gross Profit (F7)
              </span>
            }
            @if (includeOptional()) {
              <span class="mc-badge mc-badge-slate" data-testid="stock-summary-optional-badge">
                Incl. Optional
              </span>
            }
            @if (activeViewHint() === 'reorder') {
              <span class="mc-badge mc-badge-danger" data-testid="stock-summary-reorder-badge">
                Reorder / Low Stock Focus
              </span>
            }
            @if (hiddenRowIds().length > 0) {
              <span class="mc-badge mc-badge-slate" data-testid="stock-summary-hidden-badge">
                {{ hiddenRowIds().length }} Hidden (Alt+U / Ctrl+U)
              </span>
            }
            @if (comparativeColumns().length > 0 && activeTab() === 'STOCK_SUMMARY') {
              <span class="mc-badge mc-badge-jade" data-testid="stock-summary-comp-cols-badge">
                +{{ comparativeColumns().length }} Comparative Col(s)
              </span>
            }
          </div>
          <p class="mc-stocksumm-subtitle">
            @switch (activeTab()) {
              @case ('STOCK_SUMMARY') {
                4-Level Drill-Down: Group &rarr; Item &rarr; Monthly (F6) &rarr; Voucher Register &bull; F4 Group &bull; F5 Item-wise &bull; F7 Profit &bull; Ctrl+B Basis &bull; Alt+C/N/A/D Columns &bull; Alt+S Stock Query.
              }
              @case ('STOCK_ITEM_MONTHLY') {
                12-Month Indian FY Stock Item Summary &bull; Enter drills into Month Vouchers &bull; Backspace returns to Stock Summary.
              }
              @case ('MOVEMENT_ANALYSIS') {
                Multi-Pivot Movement Analysis (Group / Item / Party / Transfer) &bull; Enter opens voucher &bull; Backspace steps up.
              }
              @case ('GODOWN_SUMMARY') {
                Hierarchical Warehouse / Location Summary &bull; Alt+F1 Detailed Item Breakup &bull; F4 Switch Godown &bull; Enter drills down.
              }
              @case ('BATCH_AGEING') {
                Batch / Lot Expiry Horizon (Expired / Expiring Soon / Fresh / No Expiry) &bull; F4 Filter Stock Item.
              }
              @case ('OPEN_ORDERS') {
                Sales &amp; Purchase Order Outstandings &bull; F4 Filter &bull; F6 Ageing &bull; F8 All/Open &bull; Alt+W Pre-Close &bull; Enter opens voucher.
              }
              @case ('BILLS_PENDING') {
                Delivered/Received Goods awaiting Invoice &amp; Billed Goods awaiting Challan &bull; Enter opens voucher.
              }
              @case ('INVENTORY_REGISTERS') {
                Stock Transfers, Physical Stock, Delivery Notes &amp; Receipt Notes Registers &bull; Enter opens voucher.
              }
              @case ('STOCK_CATEGORY_SUMMARY') {
                Stock Category Summary Valuation &bull; Alt+F1 Detailed Items &bull; Enter drills into Item Monthly.
              }
              @case ('BOM_COST_ESTIMATION') {
                Live BOM Cost Estimation (Raw Materials, Additional Costs, Co-Product/Scrap Credit, Effective Unit Cost &amp; Margin %).
              }
            }
          </p>
        </div>

        <div class="mc-stocksumm-toolbar" role="toolbar" aria-label="Inventory Report Actions">
          <div class="mc-stocksumm-tabs" role="tablist" aria-label="Inventory Report Views">
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'STOCK_SUMMARY' || activeTab() === 'STOCK_ITEM_MONTHLY'"
              [attr.aria-selected]="activeTab() === 'STOCK_SUMMARY' || activeTab() === 'STOCK_ITEM_MONTHLY'"
              data-testid="tab-stock-summary"
              (click)="switchTab('STOCK_SUMMARY')"
            >
              Stock Summary
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'MOVEMENT_ANALYSIS'"
              [attr.aria-selected]="activeTab() === 'MOVEMENT_ANALYSIS'"
              data-testid="tab-movement-analysis"
              (click)="switchTab('MOVEMENT_ANALYSIS')"
            >
              Movement
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'GODOWN_SUMMARY'"
              [attr.aria-selected]="activeTab() === 'GODOWN_SUMMARY'"
              data-testid="tab-godown-summary"
              (click)="switchTab('GODOWN_SUMMARY')"
            >
              Godowns
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'STOCK_CATEGORY_SUMMARY'"
              [attr.aria-selected]="activeTab() === 'STOCK_CATEGORY_SUMMARY'"
              data-testid="tab-category-summary"
              (click)="switchTab('STOCK_CATEGORY_SUMMARY')"
            >
              Categories
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'BATCH_AGEING'"
              [attr.aria-selected]="activeTab() === 'BATCH_AGEING'"
              data-testid="tab-batch-ageing"
              (click)="switchTab('BATCH_AGEING')"
            >
              Batch Ageing
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'OPEN_ORDERS'"
              [attr.aria-selected]="activeTab() === 'OPEN_ORDERS'"
              data-testid="tab-open-orders"
              (click)="switchTab('OPEN_ORDERS')"
            >
              Open Orders
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'BILLS_PENDING'"
              [attr.aria-selected]="activeTab() === 'BILLS_PENDING'"
              data-testid="tab-bills-pending"
              (click)="switchTab('BILLS_PENDING')"
            >
              Bills Pending
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'INVENTORY_REGISTERS'"
              [attr.aria-selected]="activeTab() === 'INVENTORY_REGISTERS'"
              data-testid="tab-inventory-registers"
              (click)="switchTab('INVENTORY_REGISTERS')"
            >
              Registers
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="activeTab() === 'BOM_COST_ESTIMATION'"
              [attr.aria-selected]="activeTab() === 'BOM_COST_ESTIMATION'"
              data-testid="tab-bom-cost"
              (click)="switchTab('BOM_COST_ESTIMATION')"
            >
              BOM Cost
            </button>
          </div>

          <div class="mc-stocksumm-actions">
            @if (drillStack().length > 0 || selectedStockGroupId() !== null) {
              <button
                type="button"
                class="mc-btn"
                data-testid="step-up-btn"
                (click)="stepUpDrillDown()"
              >
                &larr; Step Up (Backspace)
              </button>
            }
            <button
              type="button"
              class="mc-btn"
              data-testid="stock-summary-switch-btn"
              (click)="openSwitchFilterModal()"
            >
              Switch (F4)
            </button>
            <button
              type="button"
              class="mc-btn"
              data-testid="stock-summary-period-btn"
              (click)="openPeriodModal()"
            >
              Period (<span class="mc-key-alt">F2</span>)
            </button>
            @if (activeTab() === 'STOCK_SUMMARY') {
              <button
                type="button"
                class="mc-btn"
                data-testid="stock-summary-itemwise-btn"
                (click)="toggleItemWiseMode()"
              >
                {{ itemWiseMode() ? 'Group-wise' : 'Item-wise' }} (F5)
              </button>
              <button
                type="button"
                class="mc-btn"
                data-testid="stock-summary-monthly-btn"
                (click)="openFocusedItemMonthly()"
              >
                Monthly (F6)
              </button>
              <button
                type="button"
                class="mc-btn"
                data-testid="stock-summary-profit-btn"
                (click)="toggleShowProfit()"
              >
                {{ showProfit() ? 'Hide Profit' : 'Show Profit' }} (F7)
              </button>
              <button
                type="button"
                class="mc-btn"
                data-testid="stock-summary-add-col-btn"
                (click)="openAddColumnModal()"
              >
                New Col (<span class="mc-key-alt">C</span>)
              </button>
              <button
                type="button"
                class="mc-btn"
                data-testid="stock-summary-auto-col-btn"
                (click)="generateAutoValuationColumns()"
              >
                Auto Col (<span class="mc-key-alt">N</span>)
              </button>
              @if (comparativeColumns().length > 0) {
                <button
                  type="button"
                  class="mc-btn"
                  data-testid="stock-summary-del-col-btn"
                  (click)="deleteLastComparativeColumn()"
                >
                  Del Col (<span class="mc-key-alt">D</span>)
                </button>
              }
            }
            @if (activeTab() === 'OPEN_ORDERS') {
              <button
                type="button"
                class="mc-btn"
                data-testid="open-orders-ageing-btn"
                (click)="toggleOrderAgeingMode()"
              >
                Ageing (F6)
              </button>
              <button
                type="button"
                class="mc-btn"
                data-testid="open-orders-toggle-all-btn"
                (click)="toggleAllOrdersStatus()"
              >
                {{ orderStatusFilter() === 'ALL' ? 'Pending Only' : 'All Orders' }} (F8)
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="open-orders-preclose-btn"
                (click)="openPrecloseForSelectedOrder()"
              >
                Pre-Close (<span class="mc-key-alt">W</span>)
              </button>
            }
            <button
              type="button"
              class="mc-btn"
              data-testid="stock-summary-basis-btn"
              (click)="openBasisModal()"
            >
              Basis (<span class="mc-key-ctrl">B</span>)
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="stock-summary-detailed-btn"
              (click)="toggleDetailedMode()"
            >
              {{ detailedMode() ? 'Condensed' : 'Detailed' }} (<span class="mc-key-alt">F1</span>)
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="stock-summary-query-btn"
              (click)="openStockQueryForFocusedItem()"
            >
              Stock Query (<span class="mc-key-alt">S</span>)
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="stock-summary-exceptions-btn"
              (click)="jumpToNegativeStockExceptions()"
            >
              Exceptions (<span class="mc-key-ctrl">J</span>)
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="stock-summary-output-btn"
              (click)="outputModalOpen.set(true)"
            >
              <mc-icon name="export" [size]="16" />
              <span>Output</span>
            </button>
            <a routerLink="/app/inventory/stock-items" class="mc-btn mc-btn-secondary">Stock Items</a>
          </div>
        </div>
      </header>

      @if (errorBanner(); as err) {
        <div class="mc-stocksumm-alert mc-stocksumm-alert-error" role="alert">{{ err }}</div>
      }
      @if (statusBanner(); as msg) {
        <div class="mc-stocksumm-alert mc-stocksumm-alert-ok" role="status" data-testid="inventory-status-banner">
          {{ msg }}
        </div>
      }

      <!-- 1. STOCK SUMMARY & STOCK GROUP SUMMARY -->
      @if (activeTab() === 'STOCK_SUMMARY') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="Stock Summary Valuation Grid">
          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Stock Summary valuation...</div>
          } @else {
            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="Stock Summary Items">
                <thead>
                  @if (detailedMode()) {
                    <tr class="mc-thead-super">
                      <th scope="col" rowspan="2" class="mc-col-sel"></th>
                      <th scope="col" rowspan="2" class="mc-col-particulars">Particulars</th>
                      <th scope="col" colspan="3" class="mc-col-group-head">Opening Balance</th>
                      <th scope="col" colspan="2" class="mc-col-group-head">Inwards</th>
                      <th scope="col" colspan="2" class="mc-col-group-head">Outwards</th>
                      <th scope="col" colspan="3" class="mc-col-group-head">Closing Balance</th>
                      @if (showProfit()) {
                        <th scope="col" colspan="3" class="mc-col-group-head">Gross Profit (F7)</th>
                      }
                      @for (col of comparativeColumns(); track col.id) {
                        <th scope="col" colspan="2" class="mc-col-group-head" [attr.data-testid]="'comp-col-head-' + col.id">
                          {{ col.label }}
                        </th>
                      }
                    </tr>
                    <tr>
                      <th scope="col" class="mc-col-qty">Quantity</th>
                      <th scope="col" class="mc-col-rate">Rate</th>
                      <th scope="col" class="mc-col-val">Value</th>
                      <th scope="col" class="mc-col-qty">Quantity</th>
                      <th scope="col" class="mc-col-val">Value</th>
                      <th scope="col" class="mc-col-qty">Quantity</th>
                      <th scope="col" class="mc-col-val">Value</th>
                      <th scope="col" class="mc-col-qty">Quantity</th>
                      <th scope="col" class="mc-col-rate">Rate</th>
                      <th scope="col" class="mc-col-val">Value</th>
                      @if (showProfit()) {
                        <th scope="col" class="mc-col-val">COGS</th>
                        <th scope="col" class="mc-col-val">Gross Profit</th>
                        <th scope="col" class="mc-col-rate">GP %</th>
                      }
                      @for (col of comparativeColumns(); track col.id) {
                        <th scope="col" class="mc-col-rate">Rate</th>
                        <th scope="col" class="mc-col-val">Value</th>
                      }
                    </tr>
                  } @else {
                    <tr>
                      <th scope="col" class="mc-col-sel"></th>
                      <th scope="col" class="mc-col-particulars">Particulars</th>
                      <th scope="col" class="mc-col-method">Costing Method</th>
                      <th scope="col" class="mc-col-qty">Closing Quantity</th>
                      <th scope="col" class="mc-col-rate">Closing Rate</th>
                      <th scope="col" class="mc-col-val">Closing Value</th>
                      @if (showProfit()) {
                        <th scope="col" class="mc-col-val">COGS</th>
                        <th scope="col" class="mc-col-val">Gross Profit</th>
                        <th scope="col" class="mc-col-rate">GP %</th>
                      }
                      @for (col of comparativeColumns(); track col.id) {
                        <th scope="col" class="mc-col-val" [attr.data-testid]="'comp-col-head-' + col.id">
                          {{ col.label }}
                        </th>
                      }
                    </tr>
                  }
                </thead>

                <tbody>
                  @for (section of groupedSections(); track section.groupTitle) {
                    @if (section.group; as grp) {
                      <tr
                        class="mc-stocksumm-group-row"
                        [class.mc-stocksumm-row-selected]="focusedSummaryRowKey() === 'GRP:' + grp.stockGroupId"
                        [attr.data-testid]="'stock-group-row-' + grp.stockGroupId"
                        (click)="focusSummaryRow('GRP:' + grp.stockGroupId)"
                        (dblclick)="drillIntoStockGroup(grp.stockGroupId)"
                      >
                        <td class="mc-col-sel"></td>
                        <td class="mc-col-particulars">
                          <button
                            type="button"
                            class="mc-item-drill-link mc-group-name"
                            [attr.data-testid]="'drill-group-btn-' + grp.stockGroupId"
                            (click)="drillIntoStockGroup(grp.stockGroupId); $event.stopPropagation()"
                          >
                            {{ grp.stockGroupName }}
                          </button>
                          <span class="mc-badge mc-badge-slate">Group</span>
                        </td>
                        @if (detailedMode()) {
                          <td class="mc-col-qty"></td>
                          <td class="mc-col-rate"></td>
                          <td class="mc-amount mc-col-val">
                            {{ grp.openingValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-col-qty"></td>
                          <td class="mc-amount mc-col-val">
                            {{ grp.inwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-col-qty"></td>
                          <td class="mc-amount mc-col-val">
                            {{ grp.outwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-col-qty">
                            @if (grp.closingQty) {
                              <span class="mc-amount">{{ grp.closingQty }}</span>
                            }
                          </td>
                          <td class="mc-col-rate"></td>
                          <td class="mc-amount mc-col-val mc-group-subtotal">
                            {{ grp.closingValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                        } @else {
                          <td class="mc-col-method"></td>
                          <td class="mc-col-qty">
                            @if (grp.closingQty) {
                              <span class="mc-amount">{{ grp.closingQty }}</span>
                            }
                          </td>
                          <td class="mc-col-rate"></td>
                          <td class="mc-amount mc-col-val mc-group-subtotal">
                            {{ grp.closingValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                        }
                        @if (showProfit()) {
                          <td class="mc-amount mc-col-val">
                            {{ (grp.consumptionValue ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-amount mc-col-val">
                            {{ (grp.grossProfit ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-amount mc-col-rate">{{ grp.grossProfitPct ?? '0.00' }}%</td>
                        }
                        @for (col of comparativeColumns(); track col.id) {
                          @if (detailedMode()) {
                            <td class="mc-col-rate"></td>
                          }
                          <td class="mc-amount mc-col-val">
                            {{ lookupComparativeGroupValue(col, grp.stockGroupId) | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                        }
                      </tr>
                    }

                    @for (item of section.items; track item.stockItemId) {
                      <tr
                        class="mc-stocksumm-item-row"
                        [class.mc-stocksumm-row-selected]="focusedSummaryRowKey() === 'ITEM:' + item.stockItemId"
                        [class.mc-stocksumm-row-checked]="selectedRowIds().has(item.stockItemId)"
                        [class.mc-stocksumm-item-indented]="section.group !== null"
                        [class.mc-batch-row-expired]="item.isNegativeStock || item.negativeStock"
                        [attr.aria-selected]="focusedSummaryRowKey() === 'ITEM:' + item.stockItemId"
                        [attr.data-testid]="'stock-item-row-' + item.stockItemId"
                        (click)="selectStockItemById(item.stockItemId)"
                        (dblclick)="drillIntoItemMonthly(item)"
                      >
                        <td class="mc-col-sel">
                          <input
                            type="checkbox"
                            [checked]="selectedRowIds().has(item.stockItemId)"
                            [attr.aria-label]="'Select ' + item.stockItemName"
                            (click)="toggleRowSelection(item.stockItemId); $event.stopPropagation()"
                          />
                        </td>
                        <td class="mc-col-particulars">
                          <div class="mc-item-primary">
                            <button
                              type="button"
                              class="mc-item-drill-link"
                              [attr.data-testid]="'drill-item-btn-' + item.stockItemId"
                              (click)="drillIntoItemMonthly(item); $event.stopPropagation()"
                            >
                              {{ item.stockItemName }}
                            </button>
                            <mc-code-badge [code]="item.uomSymbol" />
                            @if (detailedMode() && item.hsnSacCode) {
                              <mc-code-badge [code]="'HSN ' + item.hsnSacCode" />
                            }
                            @if (item.isNegativeStock || item.negativeStock) {
                              <span class="mc-badge mc-badge-danger">NEG</span>
                            }
                          </div>
                        </td>

                        @if (detailedMode()) {
                          <td class="mc-col-qty">
                            <span class="mc-amount">{{ item.openingQty }}</span>
                            <span class="mc-code mc-uom-inline">{{ item.uomSymbol }}</span>
                          </td>
                          <td class="mc-amount mc-col-rate">
                            {{ item.openingRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-amount mc-col-val">
                            {{ item.openingValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-col-qty">
                            <span class="mc-amount">{{ item.inwardQty }}</span>
                            <span class="mc-code mc-uom-inline">{{ item.uomSymbol }}</span>
                          </td>
                          <td class="mc-amount mc-col-val">
                            {{ item.inwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-col-qty">
                            <span class="mc-amount">{{ item.outwardQty }}</span>
                            <span class="mc-code mc-uom-inline">{{ item.uomSymbol }}</span>
                          </td>
                          <td class="mc-amount mc-col-val">
                            {{ item.outwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-col-qty" [attr.data-testid]="'closing-qty-' + item.stockItemId">
                            <span class="mc-amount">{{ item.closingQty }}</span>
                            <span class="mc-code mc-uom-inline">{{ item.uomSymbol }}</span>
                          </td>
                          <td class="mc-amount mc-col-rate" [attr.data-testid]="'closing-rate-' + item.stockItemId">
                            {{ item.closingRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-amount mc-col-val" [attr.data-testid]="'closing-val-' + item.stockItemId">
                            {{ item.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        } @else {
                          <td class="mc-col-method">
                            <span class="mc-badge mc-badge-slate">
                              {{ formatCostingMethod(valuationMethodOverride() ?? item.costingMethod) }}
                            </span>
                          </td>
                          <td class="mc-col-qty" [attr.data-testid]="'closing-qty-' + item.stockItemId">
                            <span class="mc-amount">{{ item.closingQty }}</span>
                            <span class="mc-code mc-uom-inline">{{ item.uomSymbol }}</span>
                          </td>
                          <td class="mc-amount mc-col-rate" [attr.data-testid]="'closing-rate-' + item.stockItemId">
                            {{ item.closingRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-amount mc-col-val" [attr.data-testid]="'closing-val-' + item.stockItemId">
                            {{ item.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        }
                        @if (showProfit()) {
                          <td class="mc-amount mc-col-val" [attr.data-testid]="'cogs-val-' + item.stockItemId">
                            {{ (item.consumptionValue ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-amount mc-col-val" [attr.data-testid]="'gp-val-' + item.stockItemId">
                            {{ (item.grossProfit ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() : true }}
                          </td>
                          <td class="mc-amount mc-col-rate" [attr.data-testid]="'gp-pct-' + item.stockItemId">
                            {{ item.grossProfitPct ?? '0.00' }}%
                          </td>
                        }
                        @for (col of comparativeColumns(); track col.id) {
                          @if (detailedMode()) {
                            <td class="mc-amount mc-col-rate">
                              {{ lookupComparativeItem(col, item.stockItemId)?.closingRate ?? '0.00' | mcIndianCurrency: companyContext.currencyScale() : true }}
                            </td>
                          }
                          <td
                            class="mc-amount mc-col-val"
                            [attr.data-testid]="'comp-val-' + col.id + '-' + item.stockItemId"
                          >
                            {{ (lookupComparativeItem(col, item.stockItemId)?.closingValue ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                          </td>
                        }
                      </tr>
                    }
                  } @empty {
                    <tr>
                      <td [attr.colspan]="stockSummaryColCount()" class="mc-empty-records">
                        No matching records
                      </td>
                    </tr>
                  }
                </tbody>

                <tfoot>
                  <tr class="mc-stocksumm-grand-total">
                    <td></td>
                    <td class="mc-col-particulars">Grand Total</td>
                    @if (detailedMode()) {
                      <td class="mc-col-qty"></td>
                      <td class="mc-col-rate"></td>
                      <td class="mc-amount mc-col-val" data-testid="grand-total-opening-val">
                        {{ computedGrandTotals().openingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-col-qty"></td>
                      <td class="mc-amount mc-col-val" data-testid="grand-total-inward-val">
                        {{ computedGrandTotals().inwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-col-qty"></td>
                      <td class="mc-amount mc-col-val" data-testid="grand-total-outward-val">
                        {{ computedGrandTotals().outwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-amount mc-col-qty" data-testid="grand-total-closing-qty">
                        {{ computedGrandTotals().closingQty }}
                      </td>
                      <td class="mc-col-rate"></td>
                      <td class="mc-amount mc-col-val" data-testid="grand-total-closing-val">
                        {{ computedGrandTotals().closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    } @else {
                      <td class="mc-col-method"></td>
                      <td class="mc-amount mc-col-qty" data-testid="grand-total-closing-qty">
                        {{ computedGrandTotals().closingQty }}
                      </td>
                      <td class="mc-col-rate"></td>
                      <td class="mc-amount mc-col-val" data-testid="grand-total-closing-val">
                        {{ computedGrandTotals().closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    }
                    @if (showProfit()) {
                      <td class="mc-amount mc-col-val" data-testid="grand-total-cogs-val">
                        {{ computedGrandTotals().consumptionValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-amount mc-col-val" data-testid="grand-total-gp-val">
                        {{ computedGrandTotals().grossProfit | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td class="mc-amount mc-col-rate" data-testid="grand-total-gp-pct">
                        {{ computedGrandTotals().grossProfitPct }}%
                      </td>
                    }
                    @for (col of comparativeColumns(); track col.id) {
                      @if (detailedMode()) {
                        <td></td>
                      }
                      <td class="mc-amount mc-col-val">
                        {{ computeComparativeGrandTotal(col) | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    }
                  </tr>
                </tfoot>
              </table>
            </div>
          }
        </section>
      }

      <!-- 2. LEVEL 3 DRILL-DOWN: 12-MONTH STOCK ITEM MONTHLY SUMMARY (F6) -->
      @if (activeTab() === 'STOCK_ITEM_MONTHLY') {
        <section
          class="mc-card mc-stocksumm-table-card"
          aria-label="Stock Item Monthly Summary"
          data-testid="stock-item-monthly-section"
        >
          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading 12-Month Stock Item Summary...</div>
          } @else if (monthlyReport(); as mr) {
            <div class="mc-movement-summary-strip">
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Stock Item</span>
                <strong>{{ mr.stockItemName }}</strong>
                <mc-code-badge [code]="mr.uomSymbol" />
                <mc-code-badge [code]="mr.costingMethod" />
              </div>
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Opening</span>
                <span class="mc-amount">{{ mr.openingQty }} {{ mr.uomSymbol }}</span>
                <span class="mc-amount">({{ mr.openingValue | mcIndianCurrency: companyContext.currencyScale() }})</span>
              </div>
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Closing</span>
                <strong class="mc-amount">{{ mr.closingQty }} {{ mr.uomSymbol }}</strong>
                <strong class="mc-amount">({{ mr.closingValue | mcIndianCurrency: companyContext.currencyScale() }})</strong>
              </div>
            </div>

            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="12-Month Stock Item Summary">
                <thead>
                  <tr>
                    <th scope="col">Month</th>
                    <th scope="col" class="mc-col-qty">Vchs</th>
                    <th scope="col" class="mc-col-qty">Inward Qty</th>
                    <th scope="col" class="mc-col-val">Inward Value</th>
                    <th scope="col" class="mc-col-qty">Outward Qty</th>
                    <th scope="col" class="mc-col-val">Outward Value</th>
                    <th scope="col" class="mc-col-qty">Closing Qty</th>
                    <th scope="col" class="mc-col-rate">Closing Rate</th>
                    <th scope="col" class="mc-col-val">Closing Value</th>
                  </tr>
                </thead>
                <tbody>
                  @for (m of mr.months; track m.yearMonth; let mIdx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="mIdx === selectedMonthlyIndex()"
                      [attr.data-testid]="'monthly-row-' + m.yearMonth"
                      (click)="selectedMonthlyIndex.set(mIdx)"
                      (dblclick)="drillIntoMonthVouchers(m)"
                    >
                      <td>
                        <button
                          type="button"
                          class="mc-item-drill-link"
                          [attr.data-testid]="'monthly-drill-btn-' + mIdx"
                          (click)="drillIntoMonthVouchers(m); $event.stopPropagation()"
                        >
                          {{ m.monthLabel }}
                        </button>
                      </td>
                      <td class="mc-amount mc-col-qty">{{ m.voucherCount }}</td>
                      <td class="mc-amount mc-col-qty">{{ m.inwardQty }}</td>
                      <td class="mc-amount mc-col-val">
                        {{ m.inwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-qty">{{ m.outwardQty }}</td>
                      <td class="mc-amount mc-col-val">
                        {{ m.outwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-qty">{{ m.closingQty }}</td>
                      <td class="mc-amount mc-col-rate">
                        {{ m.closingRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ m.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="9" class="mc-empty-records">No monthly summary records</td>
                    </tr>
                  }
                </tbody>
                <tfoot>
                  <tr class="mc-stocksumm-grand-total">
                    <td colspan="2">FY Total</td>
                    <td class="mc-amount mc-col-qty">{{ mr.totalInwardQty }}</td>
                    <td class="mc-amount mc-col-val">
                      {{ mr.totalInwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                    <td class="mc-amount mc-col-qty">{{ mr.totalOutwardQty }}</td>
                    <td class="mc-amount mc-col-val">
                      {{ mr.totalOutwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                    <td class="mc-amount mc-col-qty">{{ mr.closingQty }}</td>
                    <td class="mc-amount mc-col-rate">
                      {{ mr.closingRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                    </td>
                    <td class="mc-amount mc-col-val">
                      {{ mr.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                  </tr>
                </tfoot>
              </table>
            </div>
          }
        </section>
      }

      <!-- 3. MULTI-PIVOT MOVEMENT ANALYSIS & LEVEL 4 VOUCHER REGISTER -->
      @if (activeTab() === 'MOVEMENT_ANALYSIS') {
        <section
          class="mc-card mc-stocksumm-table-card"
          aria-label="Movement Analysis"
          data-testid="movement-analysis-section"
        >
          <div class="mc-movement-summary-strip">
            <div class="mc-movement-kpi">
              <span class="mc-movement-kpi-label">Pivot</span>
              <select
                class="mc-select"
                aria-label="Movement Analysis Pivot"
                data-testid="movement-groupby-select"
                [ngModel]="movementGroupBy()"
                (ngModelChange)="onMovementGroupByChange($event)"
              >
                <option value="STOCK_GROUP">Stock Group Movement</option>
                <option value="ITEM">Stock Item Movement</option>
                <option value="PARTY">Party / Ledger Movement</option>
                <option value="TRANSFER">Stock Transfer Analysis</option>
              </select>
            </div>
            @if (movementReport(); as mv) {
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Scope</span>
                <strong>{{ mv.stockItemName || 'All Items' }}</strong>
                @if (mv.uomSymbol) {
                  <mc-code-badge [code]="mv.uomSymbol" />
                }
              </div>
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Total Inwards</span>
                <span class="mc-amount">{{ mv.inwardQty }}</span>
                <span class="mc-amount">({{ mv.inwardValue | mcIndianCurrency: companyContext.currencyScale() }})</span>
              </div>
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Total Outwards</span>
                <span class="mc-amount">{{ mv.outwardQty }}</span>
                <span class="mc-amount">({{ mv.outwardValue | mcIndianCurrency: companyContext.currencyScale() }})</span>
              </div>
            }
          </div>

          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Movement Analysis...</div>
          } @else if (movementReport(); as mv) {
            @if (mv.groupedRows && mv.groupedRows.length > 0 && !selectedStockItemId()) {
              <div class="mc-stocksumm-table-wrap">
                <table class="mc-stocksumm-table" role="grid" aria-label="Grouped Movement Analysis">
                  <thead>
                    <tr>
                      <th scope="col" class="mc-col-particulars">Group / Item / Party</th>
                      <th scope="col" class="mc-col-qty">Vchs</th>
                      <th scope="col" class="mc-col-qty">Inward Qty</th>
                      <th scope="col" class="mc-col-rate">Inward Eff. Rate</th>
                      <th scope="col" class="mc-col-val">Inward Value</th>
                      <th scope="col" class="mc-col-qty">Outward Qty</th>
                      <th scope="col" class="mc-col-rate">Outward Eff. Rate</th>
                      <th scope="col" class="mc-col-val">Outward Value</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (gr of mv.groupedRows; track (gr.groupKeyId ?? gr.groupKeyName) + $index; let gIdx = $index) {
                      <tr
                        class="mc-stocksumm-item-row"
                        [class.mc-stocksumm-row-selected]="gIdx === selectedMovementIndex()"
                        [attr.data-testid]="'movement-group-row-' + gIdx"
                        (click)="selectedMovementIndex.set(gIdx)"
                        (dblclick)="drillIntoMovementGroup(gr)"
                      >
                        <td class="mc-col-particulars"><strong>{{ gr.groupKeyName }}</strong></td>
                        <td class="mc-amount mc-col-qty">{{ gr.voucherCount }}</td>
                        <td class="mc-amount mc-col-qty">{{ gr.inwardQty }}</td>
                        <td class="mc-amount mc-col-rate">
                          {{ gr.inwardEffectiveRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                        </td>
                        <td class="mc-amount mc-col-val">
                          {{ gr.inwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                        <td class="mc-amount mc-col-qty">{{ gr.outwardQty }}</td>
                        <td class="mc-amount mc-col-rate">
                          {{ gr.outwardEffectiveRate | mcIndianCurrency: companyContext.currencyScale() : true }}
                        </td>
                        <td class="mc-amount mc-col-val">
                          {{ gr.outwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }

            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="Stock Item Voucher Movements">
                <thead>
                  <tr>
                    <th scope="col">Date</th>
                    <th scope="col" class="mc-col-particulars">Particulars</th>
                    <th scope="col">Vch Type</th>
                    <th scope="col">Vch No.</th>
                    <th scope="col">Direction</th>
                    <th scope="col" class="mc-col-qty">Quantity</th>
                    <th scope="col" class="mc-col-rate">Eff. Rate</th>
                    <th scope="col" class="mc-col-val">Value</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of mv.movements; track row.voucherId + row.movementDirection + $index; let idx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="idx === selectedMovementIndex()"
                      [attr.data-testid]="'movement-row-' + idx"
                      (click)="selectedMovementIndex.set(idx)"
                      (dblclick)="drillIntoVoucher(row)"
                    >
                      <td class="mc-code">{{ row.voucherDate }}</td>
                      <td class="mc-col-particulars">
                        <button
                          type="button"
                          class="mc-item-drill-link"
                          [attr.data-testid]="'movement-vch-btn-' + idx"
                          (click)="drillIntoVoucher(row); $event.stopPropagation()"
                        >
                          {{ row.particulars }}
                        </button>
                      </td>
                      <td>{{ row.voucherTypeName }}</td>
                      <td class="mc-code">{{ row.voucherNumber }}</td>
                      <td>
                        @if (row.movementDirection === 'INWARD') {
                          <span class="mc-badge mc-badge-jade">INWARD</span>
                        } @else {
                          <span class="mc-badge mc-badge-slate">OUTWARD</span>
                        }
                      </td>
                      <td class="mc-col-qty">
                        <span class="mc-amount">{{ row.quantity }}</span>
                        @if (mv.uomSymbol) {
                          <span class="mc-code mc-uom-inline">{{ mv.uomSymbol }}</span>
                        }
                      </td>
                      <td class="mc-amount mc-col-rate">
                        {{ row.rate | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ row.value | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="8" class="mc-stocksumm-empty">
                        No voucher movements found in this period.
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      <!-- 4. HIERARCHICAL GODOWN / LOCATION SUMMARY -->
      @if (activeTab() === 'GODOWN_SUMMARY') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="Godown Summary" data-testid="godown-summary-section">
          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Godown / Location Summary...</div>
          } @else {
            @if (flattenedGodowns().length > 0 && !detailedMode()) {
              <div class="mc-stocksumm-table-wrap">
                <table class="mc-stocksumm-table" role="grid" aria-label="Hierarchical Godown Summary">
                  <thead>
                    <tr>
                      <th scope="col" class="mc-col-particulars">Godown / Location Hierarchy</th>
                      <th scope="col" class="mc-col-qty">Opening Qty</th>
                      <th scope="col" class="mc-col-val">Opening Value</th>
                      <th scope="col" class="mc-col-qty">Inward Qty</th>
                      <th scope="col" class="mc-col-val">Inward Value</th>
                      <th scope="col" class="mc-col-qty">Outward Qty</th>
                      <th scope="col" class="mc-col-val">Outward Value</th>
                      <th scope="col" class="mc-col-qty">Closing Qty</th>
                      <th scope="col" class="mc-col-val">Closing Value</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (fg of flattenedGodowns(); track fg.node.godownId; let gIdx = $index) {
                      <tr
                        class="mc-stocksumm-item-row"
                        [class.mc-stocksumm-row-selected]="gIdx === selectedTabRowIndex()"
                        [attr.data-testid]="'godown-tree-row-' + fg.node.godownId"
                        (click)="selectedTabRowIndex.set(gIdx)"
                        (dblclick)="drillIntoGodown(fg.node.godownId)"
                      >
                        <td
                          class="mc-col-particulars"
                          [class.mc-depth-1]="fg.depth === 1"
                          [class.mc-depth-2]="fg.depth === 2"
                          [class.mc-depth-3]="fg.depth === 3"
                          [class.mc-depth-4]="fg.depth >= 4"
                        >
                          <strong>{{ fg.node.godownName }}</strong>
                          @if (!fg.node.allowStorageOfMaterials) {
                            <span class="mc-badge mc-badge-slate">Parent (Non-Storage)</span>
                          }
                        </td>
                        <td class="mc-amount mc-col-qty">{{ fg.node.openingQty }}</td>
                        <td class="mc-amount mc-col-val">
                          {{ fg.node.openingValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                        </td>
                        <td class="mc-amount mc-col-qty">{{ fg.node.inwardQty }}</td>
                        <td class="mc-amount mc-col-val">
                          {{ fg.node.inwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                        </td>
                        <td class="mc-amount mc-col-qty">{{ fg.node.outwardQty }}</td>
                        <td class="mc-amount mc-col-val">
                          {{ fg.node.outwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                        </td>
                        <td class="mc-amount mc-col-qty">{{ fg.node.closingQty }}</td>
                        <td class="mc-amount mc-col-val">
                          {{ fg.node.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                      </tr>
                    }
                  </tbody>
                  <tfoot>
                    <tr class="mc-stocksumm-grand-total">
                      <td colspan="8">Total Godown Valuation</td>
                      <td class="mc-amount mc-col-val" data-testid="godown-total-closing-val">
                        {{ (godownReport()?.totalClosingValue ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            } @else {
              <div class="mc-stocksumm-table-wrap">
                <table class="mc-stocksumm-table" role="grid" aria-label="Godown Summary Rows">
                  <thead>
                    <tr>
                      <th scope="col" class="mc-col-particulars">Godown / Location</th>
                      <th scope="col">Stock Item</th>
                      <th scope="col" class="mc-col-qty">Closing Quantity</th>
                      <th scope="col" class="mc-col-rate">Rate</th>
                      <th scope="col" class="mc-col-val">Closing Value</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (row of godownReport()?.rows ?? []; track row.godownId + (row.stockItemId ?? '') + $index; let gIdx = $index) {
                      <tr
                        class="mc-stocksumm-item-row"
                        [class.mc-stocksumm-row-selected]="gIdx === selectedTabRowIndex()"
                        [attr.data-testid]="'godown-row-' + row.godownId"
                        (click)="selectedTabRowIndex.set(gIdx)"
                        (dblclick)="drillIntoGodownItem(row)"
                      >
                        <td class="mc-col-particulars">
                          <strong>{{ row.godownName }}</strong>
                        </td>
                        <td>{{ row.stockItemName ?? 'All Items' }}</td>
                        <td class="mc-col-qty">
                          <span class="mc-amount">{{ row.closingQty }}</span>
                          @if (row.uomSymbol; as sym) {
                            <span class="mc-code mc-uom-inline">{{ sym }}</span>
                          }
                        </td>
                        <td class="mc-amount mc-col-rate">
                          @if (row.closingRate; as r) {
                            {{ r | mcIndianCurrency: companyContext.currencyScale() : true }}
                          }
                        </td>
                        <td class="mc-amount mc-col-val">
                          {{ row.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                      </tr>
                    } @empty {
                      <tr>
                        <td colspan="5" class="mc-stocksumm-empty">
                          No warehouse stock balances recorded for this period.
                        </td>
                      </tr>
                    }
                  </tbody>
                  <tfoot>
                    <tr class="mc-stocksumm-grand-total">
                      <td colspan="4" class="mc-col-particulars">Total Godown Valuation</td>
                      <td class="mc-amount mc-col-val" data-testid="godown-total-closing-val">
                        {{ (godownReport()?.totalClosingValue ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  </tfoot>
                </table>
              </div>
            }
          }
        </section>
      }

      <!-- 5. BATCH / EXPIRY AGEING (EXPIRED / EXPIRING_SOON / FRESH / NO_EXPIRY) -->
      @if (activeTab() === 'BATCH_AGEING') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="Batch Ageing Report" data-testid="batch-ageing-section">
          <div class="mc-movement-summary-strip">
            <div class="mc-movement-kpi">
              <button
                type="button"
                class="mc-btn"
                [class.mc-btn-primary]="batchStatusFilter() === 'ALL'"
                data-testid="batch-filter-all"
                (click)="batchStatusFilter.set('ALL'); selectedTabRowIndex.set(0)"
              >
                All ({{ (batchAgeingReport()?.batches ?? []).length }})
              </button>
              <button
                type="button"
                class="mc-btn"
                [class.mc-btn-primary]="batchStatusFilter() === 'EXPIRED'"
                data-testid="batch-filter-expired"
                (click)="batchStatusFilter.set('EXPIRED'); selectedTabRowIndex.set(0)"
              >
                Expired ({{ batchBucketCounts().expired }})
              </button>
              <button
                type="button"
                class="mc-btn"
                [class.mc-btn-primary]="batchStatusFilter() === 'EXPIRING_SOON'"
                data-testid="batch-filter-expiring-soon"
                (click)="batchStatusFilter.set('EXPIRING_SOON'); selectedTabRowIndex.set(0)"
              >
                Expiring Soon ({{ batchBucketCounts().expiringSoon }})
              </button>
              <button
                type="button"
                class="mc-btn"
                [class.mc-btn-primary]="batchStatusFilter() === 'FRESH'"
                data-testid="batch-filter-fresh"
                (click)="batchStatusFilter.set('FRESH'); selectedTabRowIndex.set(0)"
              >
                Fresh ({{ batchBucketCounts().fresh }})
              </button>
            </div>
            <div class="mc-movement-kpi">
              <label class="mc-movement-kpi-label" for="mc-batch-threshold">Threshold (Days)</label>
              <input
                id="mc-batch-threshold"
                type="number"
                class="mc-input mc-amount mc-input-narrow"
                data-testid="batch-threshold-input"
                [ngModel]="batchExpiryThresholdDays()"
                (ngModelChange)="onBatchThresholdChange($event)"
                min="1"
              />
            </div>
          </div>

          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Batch / Expiry Ageing...</div>
          } @else {
            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="Batch Ageing Lots">
                <thead>
                  <tr>
                    <th scope="col" class="mc-col-particulars">Stock Item</th>
                    <th scope="col">Godown</th>
                    <th scope="col">Batch / Lot</th>
                    <th scope="col">Mfg Date</th>
                    <th scope="col">Expiry Date</th>
                    <th scope="col" class="mc-col-qty">Days to Expiry</th>
                    <th scope="col">Status</th>
                    <th scope="col" class="mc-col-qty">Closing Qty</th>
                    <th scope="col" class="mc-col-val">Closing Value</th>
                  </tr>
                </thead>
                <tbody>
                  @for (b of filteredBatches(); track b.stockItemId + b.batchName + b.godownName + $index; let bIdx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="bIdx === selectedTabRowIndex()"
                      [class.mc-batch-row-expired]="resolveBatchBucket(b) === 'EXPIRED'"
                      [class.mc-batch-row-expiring]="resolveBatchBucket(b) === 'EXPIRING_SOON'"
                      [attr.data-testid]="'batch-ageing-row-' + b.batchName"
                      (click)="selectedTabRowIndex.set(bIdx)"
                      (dblclick)="openStockQueryForItemId(b.stockItemId)"
                    >
                      <td class="mc-col-particulars">
                        <strong>{{ b.stockItemName }}</strong>
                      </td>
                      <td>{{ b.godownName }}</td>
                      <td><mc-code-badge [code]="b.batchName" /></td>
                      <td class="mc-code">{{ b.mfgDate ?? '—' }}</td>
                      <td class="mc-code">{{ b.expiryDate ?? '—' }}</td>
                      <td class="mc-amount mc-col-qty">
                        {{ b.daysToExpiry !== null ? b.daysToExpiry : '—' }}
                      </td>
                      <td>
                        @switch (resolveBatchBucket(b)) {
                          @case ('EXPIRED') {
                            <span class="mc-badge mc-badge-danger" data-testid="batch-expired-badge">
                              EXPIRED
                            </span>
                          }
                          @case ('EXPIRING_SOON') {
                            <span class="mc-badge mc-badge-warn" data-testid="batch-expiring-soon-badge">
                              EXPIRING SOON
                            </span>
                          }
                          @case ('FRESH') {
                            <span class="mc-badge mc-badge-jade" data-testid="batch-fresh-badge">
                              FRESH
                            </span>
                          }
                          @default {
                            <span class="mc-badge mc-badge-slate">NO EXPIRY</span>
                          }
                        }
                      </td>
                      <td class="mc-amount mc-col-qty">{{ b.closingQty }}</td>
                      <td class="mc-amount mc-col-val">
                        {{ b.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="9" class="mc-empty-records">No matching records</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      <!-- 6. OPEN SALES & PURCHASE ORDERS (+ Alt+W PRE-CLOSE & F6 AGEING) -->
      @if (activeTab() === 'OPEN_ORDERS') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="Open Sales and Purchase Orders" data-testid="open-orders-section">
          <div class="mc-movement-summary-strip">
            <div class="mc-movement-kpi">
              <span class="mc-movement-kpi-label">Order Kind</span>
              <select
                class="mc-select"
                aria-label="Open Order Kind Filter"
                data-testid="open-orders-kind-select"
                [ngModel]="openOrderFilterKind()"
                (ngModelChange)="onOpenOrderKindChange($event)"
              >
                <option value="ALL">All Open Orders (Sales + Purchase)</option>
                <option value="SALES_ORDER">Sales Orders (Ctrl+F8)</option>
                <option value="PURCHASE_ORDER">Purchase Orders (Ctrl+F9)</option>
                <option value="JOB_WORK_OUT_ORDER">Job Work Out Orders</option>
                <option value="JOB_WORK_IN_ORDER">Job Work In Orders</option>
              </select>
            </div>
            <div class="mc-movement-kpi">
              <span class="mc-movement-kpi-label">Status</span>
              <select
                class="mc-select"
                aria-label="Order Status Filter"
                data-testid="open-orders-status-select"
                [ngModel]="orderStatusFilter()"
                (ngModelChange)="onOrderStatusFilterChange($event)"
              >
                <option value="OPEN">Pending / Open Only</option>
                <option value="ALL">All Orders (Incl. Pre-Closed &amp; Fulfilled)</option>
                <option value="OVERDUE">Overdue Only</option>
                <option value="PRECLOSED">Pre-Closed Only</option>
                <option value="FULFILLED">Fulfilled Only</option>
              </select>
            </div>
            <div class="mc-movement-kpi">
              <span class="mc-movement-kpi-label">Order Lines</span>
              <strong class="mc-amount">{{ openOrders().length }}</strong>
            </div>
            <div class="mc-movement-kpi">
              <span class="mc-movement-kpi-label">Total Pending Value</span>
              <strong class="mc-amount" data-testid="open-orders-total-pending-val">
                {{ openOrdersPendingTotalWire() | mcIndianCurrency: companyContext.currencyScale() }}
              </strong>
            </div>
          </div>

          @if (orderAgeingMode()) {
            <div class="mc-ageing-strip" data-testid="order-ageing-strip">
              @for (b of orderAgeingBuckets(); track b.label) {
                <div class="mc-ageing-card">
                  <span class="mc-movement-kpi-label">{{ b.label }}</span>
                  <strong class="mc-amount">{{ b.count }} orders ({{ b.pendingQty }})</strong>
                  <span class="mc-amount">{{ b.pendingValue | mcIndianCurrency: companyContext.currencyScale() }}</span>
                </div>
              }
            </div>
          }

          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Open Sales &amp; Purchase Orders...</div>
          } @else {
            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="Open Order Lines">
                <thead>
                  <tr>
                    <th scope="col">Order Date</th>
                    <th scope="col">Order No.</th>
                    <th scope="col">Tracking No.</th>
                    <th scope="col">Type</th>
                    <th scope="col">Party Ledger</th>
                    <th scope="col">Stock Item</th>
                    <th scope="col">Due On</th>
                    <th scope="col" class="mc-col-qty">Overdue</th>
                    <th scope="col" class="mc-col-qty">Ordered</th>
                    <th scope="col" class="mc-col-qty">Pre-Closed</th>
                    <th scope="col" class="mc-col-qty">Pending</th>
                    <th scope="col" class="mc-col-rate">Rate</th>
                    <th scope="col" class="mc-col-val">Pending Value</th>
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  @for (ord of openOrders(); track (ord.orderAllocationId ?? ord.orderNo) + '_' + ord.stockItemId + '_' + $index; let oIdx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="oIdx === selectedTabRowIndex()"
                      [attr.data-testid]="'open-order-row-' + ord.orderNo"
                      (click)="selectedTabRowIndex.set(oIdx)"
                      (dblclick)="openVoucherById(ord.orderVoucherId)"
                    >
                      <td class="mc-code">{{ ord.orderDate }}</td>
                      <td><mc-code-badge [code]="ord.orderNo" /></td>
                      <td class="mc-code">{{ ord.trackingNo ?? '—' }}</td>
                      <td>
                        @if (ord.orderType === 'SALES_ORDER') {
                          <span class="mc-badge mc-badge-jade">Sales Order</span>
                        } @else if (ord.orderType === 'PURCHASE_ORDER') {
                          <span class="mc-badge mc-badge-slate">Purchase Order</span>
                        } @else {
                          <span class="mc-badge mc-badge-slate">{{ ord.orderType }}</span>
                        }
                      </td>
                      <td>{{ ord.partyLedgerName ?? ord.partyLedgerId }}</td>
                      <td><strong>{{ ord.stockItemName }}</strong></td>
                      <td class="mc-code">{{ ord.dueDate ?? '—' }}</td>
                      <td class="mc-amount mc-col-qty">
                        {{ (ord.overdueDays ?? 0) > 0 ? ord.overdueDays + 'd' : '—' }}
                      </td>
                      <td class="mc-amount mc-col-qty">
                        {{ ord.orderedQty }} {{ ord.uomSymbol ?? 'NOS' }}
                      </td>
                      <td class="mc-amount mc-col-qty">
                        {{ ord.preclosedQty ?? '0' }}
                      </td>
                      <td class="mc-amount mc-col-qty">
                        <strong>{{ ord.pendingQty }}</strong> {{ ord.uomSymbol ?? 'NOS' }}
                      </td>
                      <td class="mc-amount mc-col-rate">
                        {{ ord.rate | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ computeOrderPendingValue(ord) | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                      <td>
                        <span
                          class="mc-badge"
                          [class.mc-badge-jade]="ord.status === 'FULFILLED'"
                          [class.mc-badge-warn]="ord.status === 'PRECLOSED'"
                          [class.mc-badge-slate]="ord.status !== 'FULFILLED' && ord.status !== 'PRECLOSED'"
                        >
                          {{ ord.status ?? 'OPEN' }}
                        </span>
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="14" class="mc-empty-records">No matching records</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      <!-- 7. SALES / PURCHASE BILLS PENDING -->
      @if (activeTab() === 'BILLS_PENDING') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="Bills Pending Report" data-testid="bills-pending-section">
          <div class="mc-movement-summary-strip">
            <div class="mc-movement-kpi">
              <span class="mc-movement-kpi-label">Bills Pending View</span>
              <select
                class="mc-select"
                data-testid="bills-pending-type-select"
                [ngModel]="billsPendingType()"
                (ngModelChange)="onBillsPendingTypeChange($event)"
              >
                <option value="SALES_BILLS_TO_MAKE">Sales Bills Pending (Goods Delivered, Bills Not Made)</option>
                <option value="PURCHASE_BILLS_TO_RECEIVE">Purchase Bills Pending (Goods Received, Bills Not Received)</option>
              </select>
            </div>
            @if (billsPendingReport(); as bp) {
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Total Pending Qty</span>
                <strong class="mc-amount">{{ bp.totalPendingQty }}</strong>
              </div>
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Total Pending Value</span>
                <strong class="mc-amount" data-testid="bills-pending-total-val">
                  {{ bp.totalPendingValue | mcIndianCurrency: companyContext.currencyScale() }}
                </strong>
              </div>
            }
          </div>

          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Bills Pending...</div>
          } @else if (billsPendingReport(); as bp) {
            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="Bills Pending Rows">
                <thead>
                  <tr>
                    <th scope="col">Date</th>
                    <th scope="col">Vch No.</th>
                    <th scope="col">Tracking No.</th>
                    <th scope="col">Order Ref</th>
                    <th scope="col">Party</th>
                    <th scope="col">Stock Item</th>
                    <th scope="col" class="mc-col-qty">Deliv / Recd</th>
                    <th scope="col" class="mc-col-qty">Billed</th>
                    <th scope="col" class="mc-col-qty">Rejected</th>
                    <th scope="col" class="mc-col-qty">Pending Qty</th>
                    <th scope="col" class="mc-col-rate">Rate</th>
                    <th scope="col" class="mc-col-val">Pending Value</th>
                  </tr>
                </thead>
                <tbody>
                  @for (row of bp.rows; track row.voucherId + (row.trackingNo ?? '') + $index; let rIdx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="rIdx === selectedTabRowIndex()"
                      [attr.data-testid]="'bills-pending-row-' + rIdx"
                      (click)="selectedTabRowIndex.set(rIdx)"
                      (dblclick)="openVoucherById(row.voucherId)"
                    >
                      <td class="mc-code">{{ row.voucherDate }}</td>
                      <td class="mc-code">{{ row.voucherNumber }}</td>
                      <td><mc-code-badge [code]="row.trackingNo ?? '—'" /></td>
                      <td class="mc-code">{{ row.orderRefNo ?? '—' }}</td>
                      <td>{{ row.partyName }}</td>
                      <td><strong>{{ row.stockItemName }}</strong></td>
                      <td class="mc-amount mc-col-qty">{{ row.deliveredQty }} {{ row.uomSymbol }}</td>
                      <td class="mc-amount mc-col-qty">{{ row.billedQty }}</td>
                      <td class="mc-amount mc-col-qty">{{ row.rejectedQty }}</td>
                      <td class="mc-amount mc-col-qty"><strong>{{ row.pendingQty }}</strong></td>
                      <td class="mc-amount mc-col-rate">
                        {{ row.rate | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ row.pendingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="12" class="mc-empty-records">No pending bills found</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      <!-- 8. INVENTORY REGISTERS (STOCK TRANSFERS, PHYSICAL STOCK, DELIVERY/RECEIPT NOTES) -->
      @if (activeTab() === 'INVENTORY_REGISTERS') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="Inventory Registers" data-testid="inventory-registers-section">
          <div class="mc-movement-summary-strip">
            <div class="mc-movement-kpi">
              <span class="mc-movement-kpi-label">Register Type</span>
              <select
                class="mc-select"
                data-testid="inventory-register-type-select"
                [ngModel]="inventoryRegisterType()"
                (ngModelChange)="onInventoryRegisterTypeChange($event)"
              >
                <option value="STOCK_TRANSFERS">Stock Transfers &amp; Manufacturing Register</option>
                <option value="PHYSICAL_STOCK">Physical Stock Verification Register</option>
                <option value="DELIVERY_NOTES">Delivery Note Register</option>
                <option value="RECEIPT_NOTES">Receipt Note Register</option>
              </select>
            </div>
            @if (inventoryRegisterReport(); as reg) {
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Vouchers</span>
                <strong class="mc-amount">{{ reg.voucherCount }}</strong>
              </div>
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Inward Value</span>
                <strong class="mc-amount">{{ reg.totalInwardValue | mcIndianCurrency: companyContext.currencyScale() }}</strong>
              </div>
              <div class="mc-movement-kpi">
                <span class="mc-movement-kpi-label">Outward Value</span>
                <strong class="mc-amount">{{ reg.totalOutwardValue | mcIndianCurrency: companyContext.currencyScale() }}</strong>
              </div>
              @if (inventoryRegisterType() === 'PHYSICAL_STOCK') {
                <div class="mc-movement-kpi">
                  <span class="mc-movement-kpi-label">Net Variance Value</span>
                  <strong class="mc-amount" data-testid="reg-total-variance-val">
                    {{ (reg.totalVarianceValue ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                  </strong>
                </div>
              }
            }
          </div>

          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Inventory Register...</div>
          } @else if (inventoryRegisterReport(); as reg) {
            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="Inventory Register Vouchers">
                <thead>
                  <tr>
                    <th scope="col">Date</th>
                    <th scope="col">Vch No.</th>
                    <th scope="col">Type / Mode</th>
                    <th scope="col">Stock Item</th>
                    <th scope="col">Godown / Batch</th>
                    @if (inventoryRegisterType() === 'PHYSICAL_STOCK') {
                      <th scope="col" class="mc-col-qty">Book Qty</th>
                      <th scope="col" class="mc-col-qty">Physical Count</th>
                      <th scope="col" class="mc-col-qty">Variance Qty</th>
                      <th scope="col" class="mc-col-val">Variance Value</th>
                    } @else {
                      <th scope="col" class="mc-col-qty">Inward Qty</th>
                      <th scope="col" class="mc-col-val">Inward Value</th>
                      <th scope="col" class="mc-col-qty">Outward Qty</th>
                      <th scope="col" class="mc-col-val">Outward Value</th>
                    }
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  @for (v of reg.vouchers; track v.voucherId + $index; let vIdx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="vIdx === selectedTabRowIndex()"
                      [attr.data-testid]="'inv-reg-row-' + vIdx"
                      (click)="selectedTabRowIndex.set(vIdx)"
                      (dblclick)="openVoucherById(v.voucherId)"
                    >
                      <td class="mc-code">{{ v.voucherDate }}</td>
                      <td class="mc-code">{{ v.voucherNumber }}</td>
                      <td>
                        {{ v.voucherTypeName }}
                        @if (v.persistedView === 'MANUFACTURING_JOURNAL') {
                          <span class="mc-badge mc-badge-jade">BOM Mfg</span>
                        }
                      </td>
                      <td><strong>{{ v.stockItemName ?? v.partyName ?? '—' }}</strong></td>
                      <td>
                        {{ v.godownName ?? 'Main Location' }}
                        @if (v.batchName) {
                          <span class="mc-code"> / {{ v.batchName }}</span>
                        }
                      </td>
                      @if (inventoryRegisterType() === 'PHYSICAL_STOCK') {
                        <td class="mc-amount mc-col-qty">{{ v.bookQtyBefore ?? '0' }}</td>
                        <td class="mc-amount mc-col-qty"><strong>{{ v.physicalCountedQty ?? '0' }}</strong></td>
                        <td class="mc-amount mc-col-qty">{{ v.varianceQty ?? '0' }}</td>
                        <td class="mc-amount mc-col-val">
                          {{ (v.varianceValue ?? '0.00') | mcIndianCurrency: companyContext.currencyScale() }}
                        </td>
                      } @else {
                        <td class="mc-amount mc-col-qty">{{ v.inwardQty }}</td>
                        <td class="mc-amount mc-col-val">
                          {{ v.inwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                        </td>
                        <td class="mc-amount mc-col-qty">{{ v.outwardQty }}</td>
                        <td class="mc-amount mc-col-val">
                          {{ v.outwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                        </td>
                      }
                      <td><span class="mc-badge mc-badge-slate">{{ v.status }}</span></td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="10" class="mc-empty-records">No register vouchers found in this period</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      <!-- 9. STOCK CATEGORY SUMMARY -->
      @if (activeTab() === 'STOCK_CATEGORY_SUMMARY') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="Stock Category Summary" data-testid="stock-category-summary-section">
          @if (loading()) {
            <div class="mc-stocksumm-loading">Loading Stock Category Summary...</div>
          } @else if (categorySummaryReport(); as catRpt) {
            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="Stock Categories Valuation">
                <thead>
                  <tr>
                    <th scope="col" class="mc-col-particulars">Stock Category</th>
                    <th scope="col" class="mc-col-qty">Items</th>
                    <th scope="col" class="mc-col-val">Opening Value</th>
                    <th scope="col" class="mc-col-val">Inward Value</th>
                    <th scope="col" class="mc-col-val">Outward Value</th>
                    <th scope="col" class="mc-col-qty">Closing Qty</th>
                    <th scope="col" class="mc-col-val">Closing Value</th>
                  </tr>
                </thead>
                <tbody>
                  @for (cat of catRpt.categories; track (cat.stockCategoryId ?? cat.stockCategoryName) + $index; let cIdx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="cIdx === selectedTabRowIndex()"
                      [attr.data-testid]="'category-row-' + cIdx"
                      (click)="selectedTabRowIndex.set(cIdx)"
                    >
                      <td
                        class="mc-col-particulars"
                        [class.mc-depth-1]="cat.depthLevel === 1"
                        [class.mc-depth-2]="cat.depthLevel === 2"
                        [class.mc-depth-3]="cat.depthLevel === 3"
                        [class.mc-depth-4]="cat.depthLevel >= 4"
                      >
                        <strong>{{ cat.stockCategoryName }}</strong>
                      </td>
                      <td class="mc-amount mc-col-qty">{{ cat.itemCount }}</td>
                      <td class="mc-amount mc-col-val">
                        {{ cat.openingValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ cat.inwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ cat.outwardValue | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-qty">{{ cat.closingQty }}</td>
                      <td class="mc-amount mc-col-val">
                        {{ cat.closingValue | mcIndianCurrency: companyContext.currencyScale() }}
                      </td>
                    </tr>
                  } @empty {
                    <tr>
                      <td colspan="7" class="mc-empty-records">No stock category balances found</td>
                    </tr>
                  }
                </tbody>
                <tfoot>
                  <tr class="mc-stocksumm-grand-total">
                    <td colspan="2">Total</td>
                    <td class="mc-amount mc-col-val">
                      {{ catRpt.totalOpeningValue | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                    <td class="mc-amount mc-col-val">
                      {{ catRpt.totalInwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                    <td class="mc-amount mc-col-val">
                      {{ catRpt.totalOutwardValue | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                    <td class="mc-amount mc-col-qty">{{ catRpt.totalClosingQty }}</td>
                    <td class="mc-amount mc-col-val" data-testid="category-total-closing-val">
                      {{ catRpt.totalClosingValue | mcIndianCurrency: companyContext.currencyScale() }}
                    </td>
                  </tr>
                </tfoot>
              </table>
            </div>
          }
        </section>
      }

      <!-- 10. BOM COST ESTIMATION REPORT -->
      @if (activeTab() === 'BOM_COST_ESTIMATION') {
        <section class="mc-card mc-stocksumm-table-card" aria-label="BOM Cost Estimation" data-testid="bom-cost-estimation-section">
          <div class="mc-movement-summary-strip">
            <div class="mc-movement-kpi">
              <label class="mc-movement-kpi-label" for="mc-bom-est-qty">Simulation Qty</label>
              <input
                id="mc-bom-est-qty"
                type="text"
                class="mc-input mc-amount mc-input-narrow"
                data-testid="bom-estimation-qty-input"
                [ngModel]="bomEstimationQty()"
                (ngModelChange)="bomEstimationQty.set($event)"
                placeholder="Default BOM Unit"
              />
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="bom-estimation-recalc-btn"
                (click)="refreshActiveReport()"
              >
                Re-Estimate
              </button>
            </div>
          </div>

          @if (loading()) {
            <div class="mc-stocksumm-loading">Computing Live BOM Cost Estimation...</div>
          } @else if (bomEstimationReport(); as bomRpt) {
            <div class="mc-stocksumm-table-wrap">
              <table class="mc-stocksumm-table" role="grid" aria-label="BOM Cost Estimations">
                <thead>
                  <tr>
                    <th scope="col">Finished Item</th>
                    <th scope="col">BOM Name</th>
                    <th scope="col" class="mc-col-qty">Est. Qty</th>
                    <th scope="col" class="mc-col-val">Component Cost</th>
                    <th scope="col" class="mc-col-val">Addl. Cost</th>
                    <th scope="col" class="mc-col-val">Scrap Credit</th>
                    <th scope="col" class="mc-col-val">Effective Cost</th>
                    <th scope="col" class="mc-col-rate">Unit Cost</th>
                    <th scope="col" class="mc-col-rate">Std. Selling</th>
                    <th scope="col" class="mc-col-rate">Margin %</th>
                  </tr>
                </thead>
                <tbody>
                  @for (est of bomRpt.estimations; track est.bomId; let bIdx = $index) {
                    <tr
                      class="mc-stocksumm-item-row"
                      [class.mc-stocksumm-row-selected]="bIdx === selectedTabRowIndex()"
                      [attr.data-testid]="'bom-est-row-' + est.bomId"
                      (click)="selectedTabRowIndex.set(bIdx); toggleBomExpansion(est.bomId)"
                    >
                      <td><strong>{{ est.stockItemName }}</strong></td>
                      <td>{{ est.bomName }}</td>
                      <td class="mc-amount mc-col-qty">{{ est.estimatedQty }} {{ est.uomSymbol }}</td>
                      <td class="mc-amount mc-col-val">
                        {{ est.componentTotalCost | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ est.additionalCostTotal | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        {{ est.scrapDeductionTotal | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-val">
                        <strong>{{ est.effectiveTotalCost | mcIndianCurrency: companyContext.currencyScale() }}</strong>
                      </td>
                      <td class="mc-amount mc-col-rate" [attr.data-testid]="'bom-unit-cost-' + est.bomId">
                        {{ est.effectiveUnitCost | mcIndianCurrency: companyContext.currencyScale() : true }}
                      </td>
                      <td class="mc-amount mc-col-rate">
                        @if (est.standardSellingPrice) {
                          {{ est.standardSellingPrice | mcIndianCurrency: companyContext.currencyScale() : true }}
                        } @else {
                          —
                        }
                      </td>
                      <td class="mc-amount mc-col-rate" [attr.data-testid]="'bom-margin-' + est.bomId">
                        {{ est.estimatedMarginPct ? est.estimatedMarginPct + '%' : '—' }}
                      </td>
                    </tr>
                    @if (detailedMode() || expandedBomIds().has(est.bomId)) {
                      <tr class="mc-bom-breakup-row">
                        <td colspan="10">
                          <div class="mc-bom-breakup-box">
                            <strong>Raw Materials ({{ est.components.length }}):</strong>
                            @for (c of est.components; track c.stockItemId + $index) {
                              <span class="mc-bom-chip">
                                {{ c.stockItemName }}: <span class="mc-amount">{{ c.requiredQty }}</span> &times;
                                <span class="mc-amount">{{ c.unitRate }}</span> =
                                <strong class="mc-amount">{{ c.amount | mcIndianCurrency: companyContext.currencyScale() }}</strong>
                              </span>
                            }
                            @if (est.coProductsAndScrap.length > 0) {
                              <strong>Co-Products / Scrap:</strong>
                              @for (cp of est.coProductsAndScrap; track cp.stockItemId + $index) {
                                <span class="mc-bom-chip">
                                  {{ cp.stockItemName }} ({{ cp.componentType }}):
                                  <strong class="mc-amount">{{ cp.amount | mcIndianCurrency: companyContext.currencyScale() }}</strong>
                                </span>
                              }
                            }
                          </div>
                        </td>
                      </tr>
                    }
                  } @empty {
                    <tr>
                      <td colspan="10" class="mc-empty-records">No active BOMs found</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      <!-- Ctrl+B: Basis of Values Modal (report.basisOfValues: Apply [A/a], Reset [R/r], Close [C/c]) -->
      @if (basisModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          data-testid="basis-of-values-modal"
          aria-label="Basis of Values — Stock Valuation Method (Ctrl+B)"
        >
          <form class="mc-modal-dialog mc-stocksumm-modal" (ngSubmit)="applyBasisOfValues()">
            <div class="mc-modal-header">
              <span>Basis of Values (<span class="mc-key-ctrl">B</span>)</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="basisModalOpen.set(false)">
                <mc-icon name="close" [size]="16" />
                <span>Close</span>
                @if (basisDialogHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
            </div>

            <div class="mc-modal-body mc-stocksumm-modal-fields">
              <div>
                <label class="mc-field-label" for="mc-stock-valuation-override">
                  Stock Valuation Method / NRV Basis
                </label>
                <select
                  id="mc-stock-valuation-override"
                  name="valuationMethodOverride"
                  class="mc-input"
                  data-testid="basis-valuation-select"
                  [ngModel]="draftValuationOverride"
                  (ngModelChange)="draftValuationOverride = $event"
                >
                  <option value="">Default (As per Stock Item Master)</option>
                  @for (opt of valuationOverrideOptions; track opt.value) {
                    <option [value]="opt.value">{{ opt.label }} ({{ opt.value }})</option>
                  }
                </select>
              </div>
              <label class="mc-basis-check">
                <input
                  type="checkbox"
                  name="draftIncludeOptional"
                  data-testid="basis-include-optional-check"
                  [(ngModel)]="draftIncludeOptional"
                />
                <span>Include Optional Vouchers (Proforma / Tentative)</span>
              </label>
              <label class="mc-basis-check">
                <input
                  type="checkbox"
                  name="draftIncludeZero"
                  data-testid="basis-include-zero-check"
                  [(ngModel)]="draftIncludeZero"
                />
                <span>Show Stock Items with Zero Closing Balance</span>
              </label>
              <label class="mc-basis-check">
                <input
                  type="checkbox"
                  name="draftShowProfit"
                  data-testid="basis-show-profit-check"
                  [(ngModel)]="draftShowProfit"
                />
                <span>Show Gross Profit (COGS, Gross Profit, GP %)</span>
              </label>
              @if (activeTab() === 'OPEN_ORDERS') {
                <div>
                  <label class="mc-field-label" for="mc-basis-order-status">Order Status Filter</label>
                  <select
                    id="mc-basis-order-status"
                    name="draftOrderStatus"
                    class="mc-input"
                    [(ngModel)]="draftOrderStatusFilter"
                  >
                    <option value="OPEN">Open / Pending Only</option>
                    <option value="ALL">All Orders</option>
                    <option value="OVERDUE">Overdue Only</option>
                    <option value="PRECLOSED">Pre-Closed Orders Only</option>
                    <option value="FULFILLED">Fulfilled Only</option>
                  </select>
                </div>
              }
            </div>

            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="basis-reset-btn"
                (click)="resetBasisOfValues()"
              >
                <span>Reset</span>
                @if (basisDialogHint('report.clearFilters', 'R/r'); as rHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ rHint }}]</span>
                }
              </button>
              <button
                type="submit"
                class="mc-btn mc-btn-primary"
                data-testid="basis-apply-btn"
              >
                <span>Apply</span>
                @if (basisDialogHint('report.applyFilters', 'A/a'); as aHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ aHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <!-- Alt+C / Alt+A: Add / Alter Comparative Column Modal (report.addColumn) -->
      @if (addColumnModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          data-testid="comparative-column-modal"
          aria-label="New / Alter Comparative Column (Alt+C)"
        >
          <form class="mc-modal-dialog mc-stocksumm-modal" (ngSubmit)="applyComparativeColumn()">
            <div class="mc-modal-header">
              <span>{{ editingColumnId() ? 'Alter Column (Alt+A)' : 'New Comparative Column (Alt+C)' }}</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="addColumnModalOpen.set(false)">
                <mc-icon name="close" [size]="16" />
                <span>Close</span>
                @if (columnDialogHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
            </div>
            <div class="mc-modal-body mc-stocksumm-modal-fields">
              <div>
                <label class="mc-field-label" for="mc-comp-label">Column Label</label>
                <input
                  id="mc-comp-label"
                  type="text"
                  name="draftColLabel"
                  class="mc-input"
                  data-testid="comp-col-label-input"
                  [(ngModel)]="draftColumnLabel"
                  placeholder="FIFO Comparison"
                />
              </div>
              <div>
                <label class="mc-field-label" for="mc-comp-val-method">Valuation Method Override</label>
                <select
                  id="mc-comp-val-method"
                  name="draftColValMethod"
                  class="mc-input"
                  data-testid="comp-col-method-select"
                  [(ngModel)]="draftColumnValuationMethod"
                >
                  <option value="">Master Default</option>
                  @for (opt of valuationOverrideOptions; track opt.value) {
                    <option [value]="opt.value">{{ opt.label }}</option>
                  }
                </select>
              </div>
              <div class="mc-two-col-fields">
                <div>
                  <label class="mc-field-label" for="mc-comp-from">From</label>
                  <input id="mc-comp-from" type="date" name="draftColFrom" class="mc-input" [(ngModel)]="draftColumnFromDate" required />
                </div>
                <div>
                  <label class="mc-field-label" for="mc-comp-to">To</label>
                  <input id="mc-comp-to" type="date" name="draftColTo" class="mc-input" [(ngModel)]="draftColumnToDate" required />
                </div>
              </div>
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="addColumnModalOpen.set(false)">Close</button>
              <button type="submit" class="mc-btn mc-btn-primary" data-testid="comp-col-apply-btn">
                <span>Apply</span>
                @if (columnDialogHint('report.addColumn', 'A/a'); as aHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ aHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <!-- Alt+W: Order Pre-Close Modal (order.preclose: Pre-Close [P/p], Close [C/c]) -->
      @if (precloseModalOpen() && precloseTargetOrder(); as pOrd) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          data-testid="report-preclose-order-modal"
          aria-label="Pre-Close Open Order (Alt+W)"
        >
          <form class="mc-modal-dialog mc-stocksumm-modal" (ngSubmit)="submitPrecloseOrder()">
            <div class="mc-modal-header">
              <span>Pre-Close Order (<span class="mc-key-alt">W</span>) &mdash; {{ pOrd.orderNo }}</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="precloseModalOpen.set(false)">
                <mc-icon name="close" [size]="16" />
                <span>Close</span>
                @if (precloseDialogHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
            </div>
            <div class="mc-modal-body mc-stocksumm-modal-fields">
              <div class="mc-modal-hint">
                <strong>{{ pOrd.stockItemName }}</strong> &bull; Pending Qty:
                <span class="mc-amount">{{ pOrd.pendingQty }} {{ pOrd.uomSymbol ?? 'NOS' }}</span>
              </div>
              @if (precloseError(); as pErr) {
                <div class="mc-stocksumm-alert mc-stocksumm-alert-error" role="alert">{{ pErr }}</div>
              }
              <div>
                <label class="mc-field-label" for="mc-rpt-preclose-qty">Pre-Close Qty</label>
                <input
                  id="mc-rpt-preclose-qty"
                  type="text"
                  name="precloseQty"
                  class="mc-input mc-amount"
                  data-testid="report-preclose-qty-input"
                  [ngModel]="precloseQtyDraft()"
                  (ngModelChange)="precloseQtyDraft.set($event)"
                  required
                />
              </div>
              <div>
                <label class="mc-field-label" for="mc-rpt-preclose-date">Pre-Close Date</label>
                <input
                  id="mc-rpt-preclose-date"
                  type="date"
                  name="precloseDate"
                  class="mc-input mc-code"
                  [ngModel]="precloseDateDraft()"
                  (ngModelChange)="precloseDateDraft.set($event)"
                  required
                />
              </div>
              <div>
                <label class="mc-field-label" for="mc-rpt-preclose-reason">Reason (Mandatory)</label>
                <input
                  id="mc-rpt-preclose-reason"
                  type="text"
                  name="precloseReason"
                  class="mc-input"
                  data-testid="report-preclose-reason-input"
                  [ngModel]="precloseReasonDraft()"
                  (ngModelChange)="precloseReasonDraft.set($event)"
                  placeholder="Cancelled remaining balance"
                  required
                />
              </div>
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="precloseModalOpen.set(false)">Close</button>
              <button type="submit" class="mc-btn mc-btn-primary" data-testid="report-preclose-submit-btn">
                <span>Pre-Close</span>
                @if (precloseDialogHint('order.precloseConfirm', 'P/p'); as pHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ pHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <!-- F4: Contextual Switcher Modal (Group / Stock Item / Godown / Party) -->
      @if (switchFilterModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          data-testid="inventory-f4-switch-modal"
          aria-label="Switch Inventory Filter (F4)"
        >
          <form class="mc-modal-dialog mc-stocksumm-modal" (ngSubmit)="applySwitchFilter()">
            <div class="mc-modal-header">
              <span>Switch Filter (F4)</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="switchFilterModalOpen.set(false)">Close</button>
            </div>
            <div class="mc-modal-body mc-stocksumm-modal-fields">
              @if (activeTab() === 'STOCK_SUMMARY' || activeTab() === 'BOM_COST_ESTIMATION') {
                <div>
                  <label class="mc-field-label" for="mc-f4-group">Stock Group</label>
                  <select id="mc-f4-group" name="draftSwitchGroup" class="mc-input" data-testid="f4-group-select" [(ngModel)]="draftSwitchGroupId">
                    <option value="">All Stock Groups (Primary)</option>
                    @for (g of inventoryStore.stockGroups(); track g.id) {
                      <option [value]="g.id">{{ g.name }}</option>
                    }
                  </select>
                </div>
              } @else if (activeTab() === 'GODOWN_SUMMARY') {
                <div>
                  <label class="mc-field-label" for="mc-f4-godown">Godown / Location</label>
                  <select id="mc-f4-godown" name="draftSwitchGodown" class="mc-input" data-testid="f4-godown-select" [(ngModel)]="draftSwitchGodownId">
                    <option value="">All Godowns</option>
                    @for (gd of inventoryStore.godowns(); track gd.id) {
                      <option [value]="gd.id">{{ gd.name }}</option>
                    }
                  </select>
                </div>
              } @else if (activeTab() === 'OPEN_ORDERS') {
                <div>
                  <label class="mc-field-label" for="mc-f4-party">Party Ledger</label>
                  <select id="mc-f4-party" name="draftSwitchParty" class="mc-input" data-testid="f4-party-select" [(ngModel)]="draftSwitchPartyId">
                    <option value="">All Parties</option>
                    @for (l of coaStore.ledgers(); track l.id) {
                      <option [value]="l.id">{{ l.name }}</option>
                    }
                  </select>
                </div>
              } @else {
                <div>
                  <label class="mc-field-label" for="mc-f4-item">Stock Item</label>
                  <select id="mc-f4-item" name="draftSwitchItem" class="mc-input" data-testid="f4-item-select" [(ngModel)]="draftSwitchItemId">
                    <option value="">All Stock Items</option>
                    @for (it of inventoryStore.stockItems(); track it.id) {
                      <option [value]="it.id">{{ it.name }}</option>
                    }
                  </select>
                </div>
              }
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="clearSwitchFilter()">Clear</button>
              <button type="submit" class="mc-btn mc-btn-primary" data-testid="f4-apply-btn">Apply</button>
            </div>
          </form>
        </div>
      }

      <!-- Alt+F2: Period Modal (context.dateDialog: Apply [A/a], Close [C/c]) -->
      @if (periodModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Change Report Period (Alt+F2)"
        >
          <form class="mc-modal-dialog mc-stocksumm-modal" (ngSubmit)="applyPeriodChange()">
            <div class="mc-modal-header">
              <span>Report Period (<span class="mc-key-alt">F2</span>)</span>
              <button type="button" class="mc-btn" (click)="periodModalOpen.set(false)">Esc</button>
            </div>

            <div class="mc-modal-body mc-stocksumm-modal-fields">
              <div>
                <label class="mc-field-label" for="mc-stocksumm-from">From Date</label>
                <input
                  id="mc-stocksumm-from"
                  type="date"
                  name="fromDate"
                  class="mc-input"
                  [(ngModel)]="draftFromDate"
                  required
                />
              </div>
              <div>
                <label class="mc-field-label" for="mc-stocksumm-to">To Date</label>
                <input
                  id="mc-stocksumm-to"
                  type="date"
                  name="toDate"
                  class="mc-input"
                  [(ngModel)]="draftToDate"
                  required
                />
              </div>
            </div>

            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                (click)="periodModalOpen.set(false)"
              >
                <mc-icon name="close" [size]="16" />
                <span>Close</span>
                @if (dateDialogHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button type="submit" class="mc-btn mc-btn-primary">
                <mc-icon name="calendar" [size]="16" />
                <span>Apply</span>
                @if (dateDialogHint('context.applyDate', 'A/a'); as aHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ aHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }

      <mc-report-output-modal
        [open]="outputModalOpen()"
        [reportTitle]="activeHeaderTitle()"
        [boundsLabel]="periodBadgeText()"
        (printRequested)="printStockSummaryPdf()"
        (exportRequested)="printStockSummaryPdf()"
        (closed)="outputModalOpen.set(false)"
      />
    </div>
  `,
  styles: `
    .mc-stocksumm-shell {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-stocksumm-header {
      padding: var(--mc-space-3) var(--mc-space-4);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-stocksumm-heading-row {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
    }

    .mc-stocksumm-title {
      margin: 0;
      font-size: var(--mc-font-size-lg);
      font-weight: 700;
      color: var(--mc-color-slate-900);
    }

    .mc-stocksumm-subtitle {
      margin: 4px 0 0;
      font-size: var(--mc-font-size-xs);
      font-weight: 400;
      color: var(--mc-color-slate-600);
    }

    .mc-stocksumm-toolbar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
      padding-top: var(--mc-space-2);
      border-top: var(--mc-border-subtle);
    }

    .mc-stocksumm-tabs,
    .mc-stocksumm-actions {
      display: flex;
      align-items: center;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
    }

    .mc-stocksumm-alert {
      padding: var(--mc-space-2) var(--mc-space-3);
      border-radius: var(--mc-radius-sm);
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
    }

    .mc-stocksumm-alert-error {
      background: var(--mc-color-danger-50);
      color: var(--mc-color-danger-700);
      border: 1px solid #FCA5A5;
    }

    .mc-stocksumm-alert-ok {
      background: var(--mc-color-teal-50);
      color: var(--mc-color-slate-900);
      border: 1px solid var(--mc-color-verdigris-teal);
    }

    .mc-stocksumm-table-card {
      overflow: hidden;
    }

    .mc-stocksumm-loading,
    .mc-stocksumm-empty {
      padding: var(--mc-space-5);
      text-align: center;
      font-size: var(--mc-font-size-sm);
      font-weight: 500;
      color: var(--mc-color-slate-600);
    }

    .mc-stocksumm-table-wrap {
      overflow-x: auto;
    }

    .mc-stocksumm-table {
      width: 100%;
      border-collapse: collapse;
      font-size: var(--mc-font-size-sm);
    }

    .mc-stocksumm-table th {
      background: var(--mc-color-slate-900);
      color: var(--mc-color-surface);
      padding: 0.45rem 0.65rem;
      font-size: var(--mc-font-size-xs);
      font-weight: 700;
      text-align: left;
      border-bottom: 1px solid rgba(255, 255, 255, 0.16);
      white-space: nowrap;
    }

    .mc-thead-super th.mc-col-group-head {
      text-align: center;
      border-left: 1px solid rgba(255, 255, 255, 0.18);
    }

    .mc-stocksumm-table th.mc-col-qty,
    .mc-stocksumm-table th.mc-col-rate,
    .mc-stocksumm-table th.mc-col-val {
      text-align: right;
    }

    .mc-stocksumm-table td {
      padding: 0.4rem 0.65rem;
      border-bottom: 1px solid var(--mc-color-slate-100);
      vertical-align: middle;
    }

    .mc-col-sel {
      width: 28px;
      text-align: center;
    }

    .mc-col-qty,
    .mc-col-rate,
    .mc-col-val {
      text-align: right;
      white-space: nowrap;
    }

    .mc-stocksumm-group-row {
      background: var(--mc-color-canvas);
      font-weight: 700;
      cursor: pointer;
    }

    .mc-group-name {
      margin-right: var(--mc-space-2);
      font-weight: 700;
      color: var(--mc-color-slate-900);
    }

    .mc-group-subtotal {
      font-weight: 700;
      color: var(--mc-color-slate-900);
    }

    .mc-stocksumm-item-row {
      cursor: pointer;

      &:hover {
        background: var(--mc-color-row-hover);
      }
    }

    .mc-stocksumm-item-indented .mc-col-particulars {
      padding-left: 1.5rem;
    }

    .mc-stocksumm-row-selected {
      background: var(--mc-color-teal-50);
      outline: 2px solid var(--mc-color-verdigris-teal);
      outline-offset: -2px;
    }

    .mc-stocksumm-row-checked {
      background: #e6f7f5;
    }

    .mc-depth-1 {
      padding-left: 1.9rem;
    }

    .mc-depth-2 {
      padding-left: 3.15rem;
    }

    .mc-depth-3 {
      padding-left: 4.4rem;
    }

    .mc-depth-4 {
      padding-left: 5.65rem;
    }

    .mc-batch-row-expired {
      background: var(--mc-color-danger-50);
    }

    .mc-batch-row-expiring {
      background: #fffbeb;
    }

    .mc-item-primary {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-item-drill-link {
      background: transparent;
      border: none;
      padding: 0;
      font: inherit;
      font-weight: 600;
      color: var(--mc-color-slate-900);
      text-align: left;
      cursor: pointer;

      &:hover {
        color: var(--mc-color-verdigris-teal);
        text-decoration: underline;
      }
    }

    .mc-uom-inline {
      margin-left: 4px;
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-stocksumm-grand-total td {
      background: var(--mc-color-slate-900);
      color: var(--mc-color-surface);
      font-weight: 700;
      padding: 0.55rem 0.65rem;
      border-top: 2px solid var(--mc-color-verdigris-teal);
    }

    .mc-movement-summary-strip {
      display: flex;
      flex-wrap: wrap;
      gap: var(--mc-space-4);
      padding: var(--mc-space-3) var(--mc-space-4);
      background: var(--mc-color-teal-50);
      border-bottom: 1px solid var(--mc-color-teal-100);
      align-items: center;
    }

    .mc-movement-kpi {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      font-size: var(--mc-font-size-sm);
      font-weight: 500;
    }

    .mc-movement-kpi-label {
      font-size: var(--mc-font-size-xs);
      font-weight: 700;
      color: var(--mc-color-slate-600);
      text-transform: uppercase;
    }

    .mc-ageing-strip {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: var(--mc-space-2);
      padding: var(--mc-space-3) var(--mc-space-4);
      background: var(--mc-color-canvas);
      border-bottom: var(--mc-border-subtle);
    }

    .mc-ageing-card {
      display: flex;
      flex-direction: column;
      gap: 2px;
      padding: var(--mc-space-2);
      background: var(--mc-color-surface);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      font-size: var(--mc-font-size-xs);
    }

    .mc-bom-breakup-row td {
      background: var(--mc-color-canvas);
      padding: 0.5rem 0.85rem;
    }

    .mc-bom-breakup-box {
      display: flex;
      flex-wrap: wrap;
      gap: var(--mc-space-2);
      align-items: center;
      font-size: var(--mc-font-size-xs);
    }

    .mc-bom-chip {
      padding: 2px 8px;
      background: var(--mc-color-surface);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
    }

    .mc-stocksumm-modal {
      width: min(480px, 92vw);
    }

    .mc-stocksumm-modal-fields {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-two-col-fields {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-2);
    }

    .mc-basis-check {
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: var(--mc-font-size-sm);
      font-weight: 500;
      cursor: pointer;
    }

    .mc-input-narrow {
      width: 96px;
    }

    .mc-modal-hint {
      margin: 0;
      font-size: var(--mc-font-size-xs);
      font-weight: 400;
      color: var(--mc-color-slate-600);
    }

    .mc-badge-danger {
      background: var(--mc-color-danger-50);
      color: var(--mc-color-danger-700);
      border: 1px solid #FCA5A5;
    }

    .mc-badge-warn {
      background: #fef3c7;
      color: #92400e;
      border: 1px solid #fcd34d;
    }
  `,
})
export class StockSummaryComponent implements OnInit {
  readonly companyContext = inject(CompanyContextStore);
  readonly inventoryStore = inject(InventoryStore);
  readonly coaStore = inject(ChartOfAccountsStore);
  private readonly inventoryService = inject(InventoryService);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly navStack = inject(NavigationStackStore);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);
  readonly initialTab = input<InventoryReportTab, InventoryReportTab | null | undefined>(
    'STOCK_SUMMARY',
    { transform: (val) => val ?? 'STOCK_SUMMARY' },
  );
  readonly initialParams = input<
    Readonly<Record<string, string>>,
    Readonly<Record<string, string>> | null | undefined
  >({}, { transform: (val) => val ?? {} });

  readonly costingMethodOptions = STOCK_COSTING_METHOD_OPTIONS;
  readonly valuationOverrideOptions = STOCK_VALUATION_OVERRIDE_OPTIONS;

  readonly activeTab = signal<InventoryReportTab>('STOCK_SUMMARY');
  readonly activeViewHint = signal<string | null>(null);
  readonly detailedMode = signal<boolean>(false);
  readonly itemWiseMode = signal<boolean>(false);
  readonly showProfit = signal<boolean>(false);
  readonly includeOptional = signal<boolean>(false);
  readonly includeZero = signal<boolean>(true);
  readonly fromDate = signal<string>('2025-04-01');
  readonly toDate = signal<string>('2026-03-31');
  readonly valuationMethodOverride = signal<StockValuationOverrideMethod | null>(null);

  // Scoped Drill-Down Filters
  readonly selectedStockGroupId = signal<string | null>(null);
  readonly selectedStockItemId = signal<string | null>(null);
  readonly selectedGodownId = signal<string | null>(null);
  readonly selectedPartyLedgerId = signal<string | null>(null);
  readonly selectedStockCategoryId = signal<string | null>(null);
  readonly drillStack = signal<readonly InventoryDrillFrame[]>([]);

  // Row selection, ad-hoc hide/restore, & comparative columns
  readonly focusedSummaryRowKey = signal<string | null>(null);
  readonly selectedRowIds = signal<ReadonlySet<string>>(new Set());
  readonly hiddenRowBatches = signal<readonly (readonly string[])[]>([]);
  readonly hiddenRowIds = computed<readonly string[]>(() =>
    this.hiddenRowBatches().flat(),
  );
  readonly comparativeColumns = signal<readonly StockSummaryComparativeColumn[]>([]);
  private compColCounter = 1;

  readonly loading = signal<boolean>(false);
  readonly errorBanner = signal<string | null>(null);
  readonly statusBanner = signal<string | null>(null);

  // Live Report Payloads
  readonly stockSummaryReport = signal<StockSummaryReportDto | null>(null);
  readonly monthlyReport = signal<StockItemMonthlyReportDto | null>(null);
  readonly godownReport = signal<GodownSummaryReportDto | null>(null);
  readonly batchAgeingReport = signal<BatchAgeingReportDto | null>(null);
  readonly movementReport = signal<MovementAnalysisReportDto | null>(null);
  readonly openOrders = signal<readonly OpenOrderLineDto[]>([]);
  readonly billsPendingReport = signal<BillsPendingReportDto | null>(null);
  readonly inventoryRegisterReport = signal<InventoryRegisterReportDto | null>(null);
  readonly categorySummaryReport = signal<StockCategorySummaryReportDto | null>(null);
  readonly bomEstimationReport = signal<BomCostEstimationReportDto | null>(null);

  // Tab-specific controls
  readonly movementGroupBy = signal<MovementAnalysisGroupBy>('STOCK_GROUP');
  readonly batchExpiryThresholdDays = signal<number>(30);
  readonly batchStatusFilter = signal<'ALL' | BatchExpiryStatus>('ALL');
  readonly openOrderFilterKind = signal<'ALL' | OrderVoucherKind>('ALL');
  readonly orderStatusFilter = signal<OrderStatusFilter>('OPEN');
  readonly orderAgeingMode = signal<boolean>(false);
  readonly billsPendingType = signal<BillsPendingType>('SALES_BILLS_TO_MAKE');
  readonly inventoryRegisterType = signal<InventoryRegisterType>('STOCK_TRANSFERS');
  readonly bomEstimationQty = signal<string>('');
  readonly expandedBomIds = signal<ReadonlySet<string>>(new Set());

  // Tab cursor indices
  readonly selectedMonthlyIndex = signal<number>(0);
  readonly selectedMovementIndex = signal<number>(0);
  readonly selectedTabRowIndex = signal<number>(0);

  // Modals
  readonly basisModalOpen = signal<boolean>(false);
  readonly periodModalOpen = signal<boolean>(false);
  readonly outputModalOpen = signal<boolean>(false);
  readonly addColumnModalOpen = signal<boolean>(false);
  readonly editingColumnId = signal<string | null>(null);
  readonly precloseModalOpen = signal<boolean>(false);
  readonly precloseTargetOrder = signal<OpenOrderLineDto | null>(null);
  readonly precloseQtyDraft = signal<string>('');
  readonly precloseReasonDraft = signal<string>('');
  readonly precloseDateDraft = signal<string>('');
  readonly precloseError = signal<string | null>(null);
  readonly switchFilterModalOpen = signal<boolean>(false);

  draftValuationOverride: StockValuationOverrideMethod | '' = '';
  draftIncludeOptional = false;
  draftIncludeZero = true;
  draftShowProfit = false;
  draftOrderStatusFilter: OrderStatusFilter = 'OPEN';

  draftFromDate = '2025-04-01';
  draftToDate = '2026-03-31';

  draftColumnLabel = '';
  draftColumnFromDate = '2025-04-01';
  draftColumnToDate = '2026-03-31';
  draftColumnValuationMethod: StockValuationOverrideMethod | '' = 'FIFO';

  draftSwitchGroupId = '';
  draftSwitchItemId = '';
  draftSwitchGodownId = '';
  draftSwitchPartyId = '';

  private activeModalHandle: ActiveModalContextHandle | null = null;

  dateDialogHint(commandId: string, pairSpec: 'A/a' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'context.dateDialog',
      commandId,
      asciiPair(pairSpec),
    );
  }

  basisDialogHint(commandId: string, pairSpec: 'A/a' | 'R/r' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'report.basisOfValues',
      commandId,
      asciiPair(pairSpec),
    );
  }

  columnDialogHint(commandId: string, pairSpec: 'A/a' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'report.addColumn',
      commandId,
      asciiPair(pairSpec),
    );
  }

  precloseDialogHint(commandId: string, pairSpec: 'P/p' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'order.preclose',
      commandId,
      asciiPair(pairSpec),
    );
  }

  constructor() {
    effect(() => {
      const periodOpen = this.periodModalOpen();
      const basisOpen = this.basisModalOpen();
      const colOpen = this.addColumnModalOpen();
      const precloseOpen = this.precloseModalOpen();

      if (this.activeModalHandle) {
        this.activeModalHandle.close();
        this.activeModalHandle = null;
      }

      if (precloseOpen) {
        this.activeModalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'order.preclose',
              locale: 'en-GB',
              commandId: 'order.precloseConfirm',
              label: 'Pre-Close',
              letterPair: asciiPair('P/p'),
              permissionRef: 'voucher.create',
              effect: 'Pre-close highlighted open order allocation.',
              normalActivation: () => {
                void this.submitPrecloseOrder();
              },
              iconSemanticId: 'mc.icon.save-document',
              stateTokenRole: 'action.primary',
              isMutation: true,
            },
            {
              contextId: 'order.preclose',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close order pre-close dialog.',
              normalActivation: () => this.precloseModalOpen.set(false),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      } else if (basisOpen) {
        this.activeModalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'report.basisOfValues',
              locale: 'en-GB',
              commandId: 'report.applyFilters',
              label: 'Apply',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Apply selected valuation basis and options.',
              normalActivation: () => this.applyBasisOfValues(),
              iconSemanticId: 'mc.icon.filter',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'report.basisOfValues',
              locale: 'en-GB',
              commandId: 'report.clearFilters',
              label: 'Reset',
              letterPair: asciiPair('R/r'),
              permissionRef: 'report.read',
              effect: 'Reset Basis of Values to defaults.',
              normalActivation: () => this.resetBasisOfValues(),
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
              normalActivation: () => this.basisModalOpen.set(false),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      } else if (colOpen) {
        this.activeModalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'report.addColumn',
              locale: 'en-GB',
              commandId: 'report.addColumn',
              label: 'Apply',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Fetch and attach comparative valuation column.',
              normalActivation: () => {
                void this.applyComparativeColumn();
              },
              iconSemanticId: 'mc.icon.filter',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'report.addColumn',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close Comparative Column dialog.',
              normalActivation: () => this.addColumnModalOpen.set(false),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      } else if (periodOpen) {
        this.activeModalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'context.dateDialog',
              locale: 'en-GB',
              commandId: 'context.applyDate',
              label: 'Apply',
              letterPair: asciiPair('A/a'),
              permissionRef: 'report.read',
              effect: 'Apply selected Inventory report period.',
              normalActivation: () => this.applyPeriodChange(),
              iconSemanticId: 'mc.icon.calendar',
              stateTokenRole: 'action.primary',
            },
            {
              contextId: 'context.dateDialog',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close Inventory report period dialog.',
              normalActivation: () => this.periodModalOpen.set(false),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      }
    });
  }

  computeOrderPendingValue(ord: OpenOrderLineDto): string {
    const scale = this.companyContext.currencyScale();
    if (ord.pendingValue && ExactDecimal.tryParse(ord.pendingValue, scale, 'HALF_UP')) {
      return ExactDecimal.parse(ord.pendingValue, scale, 'HALF_UP').toWireString(scale);
    }
    const qty = ExactDecimal.tryParse(ord.pendingQty, 4, 'HALF_UP') ?? ExactDecimal.zero(4);
    const rate = ExactDecimal.tryParse(ord.rate, 4, 'HALF_UP') ?? ExactDecimal.zero(4);
    let gross = qty.mulScaled(rate, scale, 'HALF_UP');
    if (ord.discountPct) {
      const discPct = ExactDecimal.tryParse(ord.discountPct, 4, 'HALF_UP');
      if (discPct && discPct.isPositive()) {
        const discAmt = gross
          .mulScaled(discPct, scale + 2, 'HALF_UP')
          .divHalfUp(ExactDecimal.fromInt(100, 0), scale);
        gross = gross.sub(discAmt, scale);
      }
    }
    return gross.toWireString(scale);
  }

  readonly openOrdersPendingTotalWire = computed<string>(() => {
    const scale = this.companyContext.currencyScale();
    let total = ExactDecimal.zero(scale);
    for (const ord of this.openOrders()) {
      const val =
        ExactDecimal.tryParse(this.computeOrderPendingValue(ord), scale, 'HALF_UP') ??
        ExactDecimal.zero(scale);
      total = total.add(val);
    }
    return total.toWireString(scale);
  });

  readonly orderAgeingBuckets = computed<readonly OrderAgeingBucketSummary[]>(() => {
    const scale = this.companyContext.currencyScale();
    const defs = [
      { label: '0–30 Days', min: 0, max: 30 },
      { label: '31–60 Days', min: 31, max: 60 },
      { label: '61–90 Days', min: 61, max: 90 },
      { label: '> 90 Days', min: 91, max: Number.POSITIVE_INFINITY },
    ];
    return defs.map((d) => {
      let count = 0;
      let qty = ExactDecimal.zero(3);
      let val = ExactDecimal.zero(scale);
      for (const o of this.openOrders()) {
        const days = Math.max(0, o.overdueDays ?? 0);
        if (days >= d.min && days <= d.max) {
          count += 1;
          qty = qty.add(ExactDecimal.tryParse(o.pendingQty, 3, 'HALF_UP') ?? ExactDecimal.zero(3));
          val = val.add(
            ExactDecimal.tryParse(this.computeOrderPendingValue(o), scale, 'HALF_UP') ??
              ExactDecimal.zero(scale),
          );
        }
      }
      return {
        label: d.label,
        count,
        pendingQty: qty.toWireString(),
        pendingValue: val.toWireString(scale),
      };
    });
  });

  readonly activeHeaderTitle = computed(() => {
    switch (this.activeTab()) {
      case 'STOCK_SUMMARY':
        if (this.selectedStockGroupId()) {
          const grpName =
            this.inventoryStore.stockGroups().find((g) => g.id === this.selectedStockGroupId())
              ?.name ??
            this.stockSummaryReport()?.groups.find(
              (g) => g.stockGroupId === this.selectedStockGroupId(),
            )?.stockGroupName;
          return grpName ? `Stock Group Summary — ${grpName}` : 'Stock Group Summary';
        }
        return this.activeViewHint() === 'group-summary' ? 'Stock Group Summary' : 'Stock Summary';
      case 'STOCK_ITEM_MONTHLY': {
        const mr = this.monthlyReport();
        return mr ? `Stock Item Monthly Summary — ${mr.stockItemName}` : 'Stock Item Monthly Summary';
      }
      case 'MOVEMENT_ANALYSIS': {
        const mv = this.movementReport();
        return mv?.stockItemName
          ? `Movement Analysis — ${mv.stockItemName}`
          : 'Movement Analysis';
      }
      case 'GODOWN_SUMMARY':
        return 'Godown / Location Summary';
      case 'BATCH_AGEING':
        return 'Batch / Expiry Ageing';
      case 'OPEN_ORDERS':
        if (this.openOrderFilterKind() === 'SALES_ORDER') return 'Sales Order Outstandings';
        if (this.openOrderFilterKind() === 'PURCHASE_ORDER') return 'Purchase Order Outstandings';
        return 'Open Sales & Purchase Orders';
      case 'BILLS_PENDING':
        return this.billsPendingType() === 'PURCHASE_BILLS_TO_RECEIVE'
          ? 'Purchase Bills Pending'
          : 'Sales Bills Pending';
      case 'INVENTORY_REGISTERS':
        return this.inventoryRegisterReport()?.title ?? 'Inventory Register';
      case 'STOCK_CATEGORY_SUMMARY':
        return 'Stock Category Summary';
      case 'BOM_COST_ESTIMATION':
        return 'BOM Cost Estimation';
    }
  });

  readonly periodBadgeText = computed(() =>
    this.activeTab() === 'BATCH_AGEING' ||
    this.activeTab() === 'BILLS_PENDING' ||
    this.activeTab() === 'BOM_COST_ESTIMATION'
      ? `As of ${this.toDate()}`
      : `${this.fromDate()} to ${this.toDate()}`,
  );

  readonly visibleSummaryItems = computed<readonly StockSummaryItemDto[]>(() => {
    const hidden = new Set(this.hiddenRowIds());
    return (this.stockSummaryReport()?.items ?? []).filter((i) => !hidden.has(i.stockItemId));
  });

  readonly flatSelectableItems = computed<readonly StockSummaryItemDto[]>(
    () => this.visibleSummaryItems(),
  );

  readonly stockSummaryColCount = computed<number>(() => {
    const base = this.detailedMode() ? 12 : 6;
    const profit = this.showProfit() ? 3 : 0;
    const comp = this.comparativeColumns().length * (this.detailedMode() ? 2 : 1);
    return base + profit + comp;
  });

  readonly groupedSections = computed<readonly GroupedStockSummarySection[]>(() => {
    const rpt = this.stockSummaryReport();
    const visibleItems = this.visibleSummaryItems();
    if (!rpt || visibleItems.length === 0) {
      return [];
    }

    if (this.itemWiseMode() || !rpt.groups || rpt.groups.length === 0) {
      return [
        {
          group: null,
          groupTitle: 'Primary Stock Items',
          items: visibleItems,
        },
      ];
    }

    const scale = this.companyContext.currencyScale();
    const hasHidden = this.hiddenRowIds().length > 0;
    const byGroup = new Map<string, StockSummaryItemDto[]>();
    const ungrouped: StockSummaryItemDto[] = [];

    for (const item of visibleItems) {
      if (item.stockGroupId) {
        const list = byGroup.get(item.stockGroupId) ?? [];
        list.push(item);
        byGroup.set(item.stockGroupId, list);
      } else {
        ungrouped.push(item);
      }
    }

    const recalcGroupNode = (
      grp: StockSummaryGroupNodeDto,
      items: readonly StockSummaryItemDto[],
    ): StockSummaryGroupNodeDto => {
      if (!hasHidden) {
        return grp;
      }
      let openVal = ExactDecimal.zero(scale);
      let inVal = ExactDecimal.zero(scale);
      let outVal = ExactDecimal.zero(scale);
      let closeVal = ExactDecimal.zero(scale);
      let closeQty = ExactDecimal.zero(3);
      let cogs = ExactDecimal.zero(scale);
      let gp = ExactDecimal.zero(scale);
      for (const it of items) {
        openVal = openVal.add(ExactDecimal.tryParse(it.openingValue, scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
        inVal = inVal.add(ExactDecimal.tryParse(it.inwardValue, scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
        outVal = outVal.add(ExactDecimal.tryParse(it.outwardValue, scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
        closeVal = closeVal.add(ExactDecimal.tryParse(it.closingValue, scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
        closeQty = closeQty.add(ExactDecimal.tryParse(it.closingQty, 3, 'HALF_UP') ?? ExactDecimal.zero(3));
        cogs = cogs.add(ExactDecimal.tryParse(it.consumptionValue ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
        gp = gp.add(ExactDecimal.tryParse(it.grossProfit ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
      }
      const gpPct = outVal.isPositive()
        ? gp.mulScaled(ExactDecimal.fromInt(100, 0), scale + 2, 'HALF_UP').divHalfUp(outVal, 2).toWireString(2)
        : '0.00';
      return {
        ...grp,
        openingValue: openVal.toWireString(scale),
        inwardValue: inVal.toWireString(scale),
        outwardValue: outVal.toWireString(scale),
        closingQty: closeQty.toStrippedWireString(),
        closingValue: closeVal.toWireString(scale),
        consumptionValue: cogs.toWireString(scale),
        grossProfit: gp.toWireString(scale),
        grossProfitPct: gpPct,
      };
    };

    const sections: GroupedStockSummarySection[] = [];
    for (const grp of rpt.groups) {
      const grpItems = byGroup.get(grp.stockGroupId) ?? [];
      if (hasHidden && grpItems.length === 0) {
        continue;
      }
      sections.push({
        group: recalcGroupNode(grp, grpItems),
        groupTitle: grp.stockGroupName,
        items: grpItems,
      });
      byGroup.delete(grp.stockGroupId);
    }

    for (const [orphanGroupId, orphanItems] of byGroup.entries()) {
      sections.push({
        group: null,
        groupTitle: orphanItems[0]?.stockGroupName ?? orphanGroupId,
        items: orphanItems,
      });
    }

    if (ungrouped.length > 0) {
      sections.push({
        group: null,
        groupTitle: 'Primary (Ungrouped)',
        items: ungrouped,
      });
    }

    return sections;
  });

  readonly navigableSummaryRows = computed<readonly StockSummaryNavRow[]>(() => {
    const out: StockSummaryNavRow[] = [];
    for (const section of this.groupedSections()) {
      if (section.group) {
        out.push({
          kind: 'GROUP',
          key: `GRP:${section.group.stockGroupId}`,
          group: section.group,
        });
      }
      for (const item of section.items) {
        out.push({
          kind: 'ITEM',
          key: `ITEM:${item.stockItemId}`,
          item,
        });
      }
    }
    return out;
  });

  readonly computedGrandTotals = computed(() => {
    const scale = this.companyContext.currencyScale();
    const rpt = this.stockSummaryReport();
    const zero = ExactDecimal.zero(scale).toWireString(scale);
    if (!rpt) {
      return {
        openingValue: zero,
        inwardValue: zero,
        outwardValue: zero,
        closingQty: '0',
        closingValue: zero,
        consumptionValue: zero,
        grossProfit: zero,
        grossProfitPct: '0.00',
      };
    }

    const hasHidden = this.hiddenRowIds().length > 0;
    const items = this.visibleSummaryItems();

    let sumOpen = ExactDecimal.zero(scale);
    let sumIn = ExactDecimal.zero(scale);
    let sumOut = ExactDecimal.zero(scale);
    let sumCloseVal = ExactDecimal.zero(scale);
    let sumCloseQty = ExactDecimal.zero(3);
    let sumCogs = ExactDecimal.zero(scale);
    let sumGp = ExactDecimal.zero(scale);

    for (const item of items) {
      sumOpen = sumOpen.add(ExactDecimal.tryParse(item.openingValue ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
      sumIn = sumIn.add(ExactDecimal.tryParse(item.inwardValue ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
      sumOut = sumOut.add(ExactDecimal.tryParse(item.outwardValue ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
      sumCloseVal = sumCloseVal.add(ExactDecimal.tryParse(item.closingValue ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
      sumCloseQty = sumCloseQty.add(ExactDecimal.tryParse(item.closingQty ?? '0', 3, 'HALF_UP') ?? ExactDecimal.zero(3));
      sumCogs = sumCogs.add(ExactDecimal.tryParse(item.consumptionValue ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
      sumGp = sumGp.add(ExactDecimal.tryParse(item.grossProfit ?? '0', scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
    }

    const recalcGpPct = sumOut.isPositive()
      ? sumGp.mulScaled(ExactDecimal.fromInt(100, 0), scale + 2, 'HALF_UP').divHalfUp(sumOut, 2).toWireString(2)
      : '0.00';

    if (hasHidden) {
      return {
        openingValue: sumOpen.toWireString(scale),
        inwardValue: sumIn.toWireString(scale),
        outwardValue: sumOut.toWireString(scale),
        closingQty: sumCloseQty.toStrippedWireString(),
        closingValue: sumCloseVal.toWireString(scale),
        consumptionValue: sumCogs.toWireString(scale),
        grossProfit: sumGp.toWireString(scale),
        grossProfitPct: recalcGpPct,
      };
    }

    return {
      openingValue: rpt.totalOpeningValue ?? sumOpen.toWireString(scale),
      inwardValue: rpt.totalInwardValue ?? sumIn.toWireString(scale),
      outwardValue: rpt.totalOutwardValue ?? sumOut.toWireString(scale),
      closingQty: rpt.totalClosingQty ?? sumCloseQty.toStrippedWireString(),
      closingValue: rpt.totalClosingValue ?? sumCloseVal.toWireString(scale),
      consumptionValue: rpt.totalConsumptionValue ?? sumCogs.toWireString(scale),
      grossProfit: rpt.totalGrossProfit ?? sumGp.toWireString(scale),
      grossProfitPct: rpt.totalGrossProfitPct ?? recalcGpPct,
    };
  });

  readonly flattenedGodowns = computed<readonly FlatGodownNode[]>(() => {
    const roots = this.godownReport()?.godowns ?? [];
    const out: FlatGodownNode[] = [];
    const walk = (nodes: readonly GodownHierarchyNodeDto[], fallbackDepth: number): void => {
      for (const n of nodes) {
        out.push({ node: n, depth: n.depthLevel ?? fallbackDepth });
        if (n.children && n.children.length > 0) {
          walk(n.children, fallbackDepth + 1);
        }
      }
    };
    walk(roots, 0);
    return out;
  });

  readonly batchBucketCounts = computed(() => {
    const rpt = this.batchAgeingReport();
    const threshold = this.batchExpiryThresholdDays();
    const batches = rpt?.batches ?? [];
    if (
      rpt &&
      rpt.expiredCount !== undefined &&
      rpt.expiringSoonCount !== undefined &&
      rpt.freshCount !== undefined
    ) {
      return {
        expired: rpt.expiredCount,
        expiringSoon: rpt.expiringSoonCount,
        fresh: rpt.freshCount,
        noExpiry: rpt.noExpiryCount ?? 0,
      };
    }
    let expired = 0;
    let expiringSoon = 0;
    let fresh = 0;
    let noExpiry = 0;
    for (const b of batches) {
      const st = deriveBatchStatus(b, threshold);
      if (st === 'EXPIRED') expired += 1;
      else if (st === 'EXPIRING_SOON') expiringSoon += 1;
      else if (st === 'FRESH') fresh += 1;
      else noExpiry += 1;
    }
    return { expired, expiringSoon, fresh, noExpiry };
  });

  readonly filteredBatches = computed<readonly BatchAgeingRowDto[]>(() => {
    const batches = this.batchAgeingReport()?.batches ?? [];
    const filter = this.batchStatusFilter();
    const threshold = this.batchExpiryThresholdDays();
    if (filter === 'ALL') return batches;
    return batches.filter((b) => deriveBatchStatus(b, threshold) === filter);
  });

  resolveBatchBucket(batch: BatchAgeingRowDto): BatchExpiryStatus {
    return deriveBatchStatus(batch, this.batchExpiryThresholdDays());
  }

  private readParam(key: string): string | null {
    const overlayVal = this.initialParams()?.[key];
    if (overlayVal !== undefined && overlayVal !== null && overlayVal !== '') {
      return overlayVal;
    }
    return this.route?.snapshot.queryParamMap.get(key) ?? null;
  }

  ngOnInit(): void {
    this.fromDate.set(this.companyContext.periodFrom());
    this.toDate.set(this.companyContext.periodTo());

    const routeDataTab = this.route?.snapshot.data['reportTab'] as InventoryReportTab | undefined;
    const queryTab = this.readParam('tab');
    const queryView = this.readParam('view');
    const queryKind = this.readParam('kind');
    const queryType = this.readParam('type');
    const querySide = this.readParam('side');
    const queryGroupId = this.readParam('stockGroupId');
    const queryItemId = this.readParam('stockItemId');
    const queryGodownId = this.readParam('godownId');

    if (queryGroupId) this.selectedStockGroupId.set(queryGroupId);
    if (queryItemId) this.selectedStockItemId.set(queryItemId);
    if (queryGodownId) this.selectedGodownId.set(queryGodownId);
    if (queryView) {
      this.activeViewHint.set(queryView);
      if (queryView === 'item-wise') {
        this.itemWiseMode.set(true);
      }
    }

    if (
      queryKind === 'SALES_ORDER' ||
      queryKind === 'PURCHASE_ORDER' ||
      queryKind === 'JOB_WORK_OUT_ORDER' ||
      queryKind === 'JOB_WORK_IN_ORDER'
    ) {
      this.openOrderFilterKind.set(queryKind);
    }

    if (queryType === 'SALES_BILLS_TO_MAKE' || queryType === 'PURCHASE_BILLS_TO_RECEIVE') {
      this.billsPendingType.set(queryType);
    } else if (querySide?.toUpperCase() === 'PURCHASE') {
      this.billsPendingType.set('PURCHASE_BILLS_TO_RECEIVE');
    } else if (querySide?.toUpperCase() === 'SALES') {
      this.billsPendingType.set('SALES_BILLS_TO_MAKE');
    }

    if (
      queryType === 'STOCK_TRANSFERS' ||
      queryType === 'PHYSICAL_STOCK' ||
      queryType === 'DELIVERY_NOTES' ||
      queryType === 'RECEIPT_NOTES'
    ) {
      this.inventoryRegisterType.set(queryType);
    }

    if (queryTab === 'godown-summary') {
      this.activeTab.set('GODOWN_SUMMARY');
    } else if (queryTab === 'batch-ageing') {
      this.activeTab.set('BATCH_AGEING');
    } else if (queryTab === 'open-orders') {
      this.activeTab.set('OPEN_ORDERS');
    } else if (queryTab === 'movement-analysis') {
      this.activeTab.set('MOVEMENT_ANALYSIS');
    } else if (queryTab === 'bills-pending') {
      this.activeTab.set('BILLS_PENDING');
    } else if (queryTab === 'inventory-registers') {
      this.activeTab.set('INVENTORY_REGISTERS');
    } else if (queryTab === 'stock-category-summary') {
      this.activeTab.set('STOCK_CATEGORY_SUMMARY');
    } else if (queryTab === 'bom-cost-estimation') {
      this.activeTab.set('BOM_COST_ESTIMATION');
    } else if (queryTab === 'item-register') {
      this.activeTab.set(queryItemId ? 'STOCK_ITEM_MONTHLY' : 'STOCK_SUMMARY');
      this.activeViewHint.set('item-register');
    } else if (routeDataTab) {
      this.activeTab.set(routeDataTab);
    } else {
      this.activeTab.set(this.initialTab() ?? 'STOCK_SUMMARY');
    }

    const canHandleReport = () => !this.anyModalOpen();

    const disposers: (() => void)[] = [
      this.shortcutRegistry.bindHandler(
        'report.toggleDetailed',
        'REPORT',
        () => this.toggleDetailedMode(),
        canHandleReport,
      ),
      this.shortcutRegistry.bindHandler(
        'report.basisOfValues',
        'REPORT',
        () => this.openBasisModal(),
        canHandleReport,
      ),
      this.shortcutRegistry.bindHandler(
        'context.changePeriod',
        'REPORT',
        () => this.openPeriodModal(),
        canHandleReport,
      ),
      this.shortcutRegistry.bindHandler(
        'report.switchGroup',
        'REPORT',
        () => this.openSwitchFilterModal(),
        canHandleReport,
      ),
      this.shortcutRegistry.bindHandler(
        'report.toggleItemWise',
        'REPORT',
        () => this.toggleItemWiseMode(),
        () => canHandleReport() && this.activeTab() === 'STOCK_SUMMARY',
      ),
      this.shortcutRegistry.bindHandler(
        'report.monthlySummary',
        'REPORT',
        () => {
          if (this.activeTab() === 'OPEN_ORDERS') {
            this.toggleOrderAgeingMode();
          } else {
            this.openFocusedItemMonthly();
          }
        },
        () =>
          canHandleReport() &&
          (this.activeTab() === 'STOCK_SUMMARY' || this.activeTab() === 'OPEN_ORDERS'),
      ),
      this.shortcutRegistry.bindHandler(
        'report.toggleProfit',
        'REPORT',
        () => this.toggleShowProfit(),
        () => canHandleReport() && this.activeTab() === 'STOCK_SUMMARY',
      ),
      this.shortcutRegistry.bindHandler(
        'order.toggleAllOrders',
        'REPORT',
        () => this.toggleAllOrdersStatus(),
        () => canHandleReport() && this.activeTab() === 'OPEN_ORDERS',
      ),
      this.shortcutRegistry.bindHandler(
        'report.addColumn',
        'REPORT',
        () => this.openAddColumnModal(),
        () => canHandleReport() && this.activeTab() === 'STOCK_SUMMARY',
      ),
      this.shortcutRegistry.bindHandler(
        'report.alterColumn',
        'REPORT',
        () => this.openAlterLastColumnModal(),
        () =>
          canHandleReport() &&
          this.activeTab() === 'STOCK_SUMMARY' &&
          this.comparativeColumns().length > 0,
      ),
      this.shortcutRegistry.bindHandler(
        'report.autoColumn',
        'REPORT',
        () => {
          void this.generateAutoValuationColumns();
        },
        () => canHandleReport() && this.activeTab() === 'STOCK_SUMMARY',
      ),
      this.shortcutRegistry.bindHandler(
        'report.deleteColumn',
        'REPORT',
        () => this.deleteLastComparativeColumn(),
        () =>
          canHandleReport() &&
          this.activeTab() === 'STOCK_SUMMARY' &&
          this.comparativeColumns().length > 0,
      ),
      this.shortcutRegistry.bindHandler(
        'register.toggleSelectRow',
        'REPORT',
        () => this.toggleSelectFocusedSummaryRow(),
        () => canHandleReport() && this.activeTab() === 'STOCK_SUMMARY',
      ),
      this.shortcutRegistry.bindHandler(
        'register.selectAllRows',
        'REPORT',
        () => this.toggleSelectAllSummaryRows(),
        () => canHandleReport() && this.activeTab() === 'STOCK_SUMMARY',
      ),
      this.shortcutRegistry.bindHandler(
        'register.removeLine',
        'REPORT',
        () => this.hideSelectedOrFocusedRows(),
        () => canHandleReport() && this.activeTab() === 'STOCK_SUMMARY',
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreLine',
        'REPORT',
        () => this.restoreLastHiddenBatch(),
        () =>
          canHandleReport() &&
          this.activeTab() === 'STOCK_SUMMARY' &&
          this.hiddenRowBatches().length > 0,
      ),
      this.shortcutRegistry.bindHandler(
        'register.restoreAllLines',
        'REPORT',
        () => this.restoreAllHiddenRows(),
        () =>
          canHandleReport() &&
          this.activeTab() === 'STOCK_SUMMARY' &&
          this.hiddenRowBatches().length > 0,
      ),
      this.shortcutRegistry.bindHandler(
        'voucher.stockQuery',
        'REPORT',
        () => this.openStockQueryForFocusedItem(),
        canHandleReport,
      ),
      this.shortcutRegistry.bindHandler(
        'order.preclose',
        'REPORT',
        () => this.openPrecloseForSelectedOrder(),
        () => canHandleReport() && this.activeTab() === 'OPEN_ORDERS',
      ),
      this.shortcutRegistry.bindHandler(
        'report.exceptions',
        'REPORT',
        () => this.jumpToNegativeStockExceptions(),
        canHandleReport,
      ),
      this.shortcutRegistry.bindHandler(
        'print.current',
        'REPORT',
        () => {
          void this.printStockSummaryPdf();
        },
        canHandleReport,
      ),
      this.draftCoordinator.registerReportRefresher(() => this.refreshActiveReport()),
      this.shortcutRegistry.bindHandler(
        'nav.escape',
        'MODAL',
        () => {
          if (this.outputModalOpen()) {
            this.outputModalOpen.set(false);
            return true;
          }
          if (this.precloseModalOpen()) {
            this.precloseModalOpen.set(false);
            return true;
          }
          if (this.addColumnModalOpen()) {
            this.addColumnModalOpen.set(false);
            return true;
          }
          if (this.switchFilterModalOpen()) {
            this.switchFilterModalOpen.set(false);
            return true;
          }
          if (this.basisModalOpen()) {
            this.basisModalOpen.set(false);
            return true;
          }
          if (this.periodModalOpen()) {
            this.periodModalOpen.set(false);
            return true;
          }
          if (
            this.drillStack().length > 0 ||
            this.activeTab() === 'STOCK_ITEM_MONTHLY' ||
            this.selectedStockGroupId() !== null
          ) {
            this.stepUpDrillDown();
            return true;
          }
          return false;
        },
        () =>
          this.anyModalOpen() ||
          this.drillStack().length > 0 ||
          this.activeTab() === 'STOCK_ITEM_MONTHLY' ||
          this.selectedStockGroupId() !== null,
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const dispose of disposers) {
        dispose();
      }
      if (this.activeModalHandle) {
        this.activeModalHandle.close();
        this.activeModalHandle = null;
      }
    });

    void this.refreshActiveReport();
  }

  private anyModalOpen(): boolean {
    return (
      this.basisModalOpen() ||
      this.periodModalOpen() ||
      this.outputModalOpen() ||
      this.addColumnModalOpen() ||
      this.precloseModalOpen() ||
      this.switchFilterModalOpen()
    );
  }

  formatCostingMethod(method: StockValuationOverrideMethod | string): string {
    return (
      this.valuationOverrideOptions.find((m) => m.value === method)?.label ?? method
    );
  }

  toggleDetailedMode(): void {
    this.detailedMode.update((v) => !v);
  }

  toggleItemWiseMode(): void {
    this.itemWiseMode.update((v) => !v);
    void this.refreshActiveReport();
  }

  toggleShowProfit(): void {
    this.showProfit.update((v) => !v);
    void this.refreshActiveReport();
  }

  toggleOrderAgeingMode(): void {
    this.orderAgeingMode.update((v) => !v);
  }

  toggleAllOrdersStatus(): void {
    this.orderStatusFilter.set(this.orderStatusFilter() === 'ALL' ? 'OPEN' : 'ALL');
    void this.refreshActiveReport();
  }

  onOpenOrderKindChange(kind: 'ALL' | OrderVoucherKind): void {
    this.openOrderFilterKind.set(kind);
    void this.refreshActiveReport();
  }

  onOrderStatusFilterChange(status: OrderStatusFilter): void {
    this.orderStatusFilter.set(status);
    void this.refreshActiveReport();
  }

  onMovementGroupByChange(groupBy: MovementAnalysisGroupBy): void {
    this.movementGroupBy.set(groupBy);
    if (groupBy !== 'ITEM') {
      this.selectedStockItemId.set(null);
    }
    void this.refreshActiveReport();
  }

  onBatchThresholdChange(days: number): void {
    const parsed = Number(days);
    if (Number.isFinite(parsed) && parsed > 0) {
      this.batchExpiryThresholdDays.set(Math.floor(parsed));
      void this.refreshActiveReport();
    }
  }

  onBillsPendingTypeChange(next: BillsPendingType): void {
    this.billsPendingType.set(next);
    void this.refreshActiveReport();
  }

  onInventoryRegisterTypeChange(next: InventoryRegisterType): void {
    this.inventoryRegisterType.set(next);
    void this.refreshActiveReport();
  }

  toggleBomExpansion(bomId: string): void {
    const next = new Set(this.expandedBomIds());
    if (next.has(bomId)) next.delete(bomId);
    else next.add(bomId);
    this.expandedBomIds.set(next);
  }

  async printStockSummaryPdf(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    try {
      await this.reportsService.exportReportPdf(cid, 'stock-summary', {
        fromDate: this.fromDate(),
        toDate: this.toDate(),
      });
    } catch (err: unknown) {
      this.errorBanner.set(
        err instanceof Error ? err.message : 'Unable to export Stock Summary PDF',
      );
    }
  }

  switchTab(tab: InventoryReportTab): void {
    if (this.activeTab() === tab && tab !== 'STOCK_SUMMARY') {
      return;
    }
    this.selectedTabRowIndex.set(0);
    this.statusBanner.set(null);
    if (tab === 'STOCK_SUMMARY') {
      this.drillStack.set([]);
      this.selectedStockGroupId.set(null);
    }
    this.activeTab.set(tab);
    void this.refreshActiveReport();
  }

  private pushDrillFrame(cursorKey: string | null, cursorIndex: number): void {
    this.drillStack.set([
      ...this.drillStack(),
      {
        tab: this.activeTab(),
        stockGroupId: this.selectedStockGroupId(),
        stockItemId: this.selectedStockItemId(),
        godownId: this.selectedGodownId(),
        fromDate: this.fromDate(),
        toDate: this.toDate(),
        cursorKey,
        cursorIndex,
      },
    ]);
  }

  stepUpDrillDown(): void {
    const stack = this.drillStack();
    if (stack.length > 0) {
      const prev = stack[stack.length - 1];
      this.drillStack.set(stack.slice(0, -1));
      this.activeTab.set(prev.tab);
      this.selectedStockGroupId.set(prev.stockGroupId);
      this.selectedStockItemId.set(prev.stockItemId);
      this.selectedGodownId.set(prev.godownId);
      this.fromDate.set(prev.fromDate);
      this.toDate.set(prev.toDate);
      if (prev.cursorKey) {
        this.focusedSummaryRowKey.set(prev.cursorKey);
      }
      this.selectedMonthlyIndex.set(prev.cursorIndex);
      this.selectedTabRowIndex.set(prev.cursorIndex);
      void this.refreshActiveReport();
      return;
    }
    if (this.selectedStockGroupId() !== null) {
      this.selectedStockGroupId.set(null);
      void this.refreshActiveReport();
      return;
    }
    if (this.activeTab() === 'STOCK_ITEM_MONTHLY' || this.activeTab() === 'MOVEMENT_ANALYSIS') {
      this.activeTab.set('STOCK_SUMMARY');
      void this.refreshActiveReport();
    }
  }

  backToStockSummary(): void {
    this.stepUpDrillDown();
  }

  async refreshActiveReport(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) {
      return;
    }

    this.loading.set(true);
    this.errorBanner.set(null);

    try {
      const tab = this.activeTab();
      if (tab === 'STOCK_SUMMARY') {
        const rpt = await this.inventoryService.getStockSummary(cid, {
          fromDate: this.fromDate(),
          toDate: this.toDate(),
          stockGroupId: this.selectedStockGroupId(),
          valuationMethodOverride: this.valuationMethodOverride(),
          ...(this.includeOptional() ? { includeOptional: true } : {}),
          ...(!this.includeZero() ? { includeZero: false } : {}),
          ...(this.showProfit() ? { showProfit: true } : {}),
          ...(this.itemWiseMode() ? { groupBy: 'ITEM' } : {}),
        });
        this.stockSummaryReport.set(rpt);
        const currentSelected = this.selectedStockItemId();
        const stillPresent = rpt.items.some((i) => i.stockItemId === currentSelected);
        if (!stillPresent) {
          const firstItemId = rpt.items[0]?.stockItemId ?? null;
          this.selectedStockItemId.set(firstItemId);
          if (firstItemId) {
            this.focusedSummaryRowKey.set(`ITEM:${firstItemId}`);
          } else if (rpt.groups[0]) {
            this.focusedSummaryRowKey.set(`GRP:${rpt.groups[0].stockGroupId}`);
          } else {
            this.focusedSummaryRowKey.set(null);
          }
        } else if (!this.focusedSummaryRowKey() && currentSelected) {
          this.focusedSummaryRowKey.set(`ITEM:${currentSelected}`);
        }
      } else if (tab === 'STOCK_ITEM_MONTHLY') {
        const itemId =
          this.selectedStockItemId() ?? this.inventoryStore.stockItems()[0]?.id ?? null;
        if (!itemId) {
          this.monthlyReport.set(null);
        } else {
          this.selectedStockItemId.set(itemId);
          const mr = await this.inventoryService.getStockItemMonthly(cid, itemId, {
            fromDate: this.fromDate(),
            toDate: this.toDate(),
            godownId: this.selectedGodownId(),
            valuationMethod: this.valuationMethodOverride(),
            ...(this.includeOptional() ? { includeOptional: true } : {}),
          });
          this.monthlyReport.set(mr);
          this.selectedMonthlyIndex.set(0);
        }
      } else if (tab === 'GODOWN_SUMMARY') {
        const gd = await this.inventoryService.getGodownSummary(cid, {
          fromDate: this.fromDate(),
          asOfDate: this.toDate(),
          godownId: this.selectedGodownId(),
        });
        this.godownReport.set(gd);
        this.selectedTabRowIndex.set(0);
      } else if (tab === 'BATCH_AGEING') {
        const ba = await this.inventoryService.getBatchAgeing(cid, {
          asOfDate: this.toDate(),
          stockItemId: this.selectedStockItemId(),
          expiryThresholdDays: this.batchExpiryThresholdDays(),
        });
        this.batchAgeingReport.set(ba);
        this.selectedTabRowIndex.set(0);
      } else if (tab === 'OPEN_ORDERS') {
        const filter = this.openOrderFilterKind();
        const opts = {
          partyLedgerId: this.selectedPartyLedgerId(),
          statusFilter: this.orderStatusFilter() !== 'OPEN' ? this.orderStatusFilter() : undefined,
          stockGroupId: this.selectedStockGroupId(),
          asOfDate: this.toDate(),
        };
        if (filter === 'ALL') {
          const [salesOrders, purchaseOrders] = await Promise.all([
            this.inventoryService.listOpenOrders(cid, 'SALES_ORDER', opts),
            this.inventoryService.listOpenOrders(cid, 'PURCHASE_ORDER', opts),
          ]);
          this.openOrders.set([...salesOrders, ...purchaseOrders]);
        } else {
          const orders = await this.inventoryService.listOpenOrders(cid, filter, opts);
          this.openOrders.set(orders);
        }
        this.selectedTabRowIndex.set(0);
      } else if (tab === 'MOVEMENT_ANALYSIS') {
        const mv = await this.inventoryService.getMovementAnalysis(
          cid,
          this.selectedStockItemId(),
          {
            groupBy: this.selectedStockItemId() ? 'ITEM' : this.movementGroupBy(),
            stockGroupId: this.selectedStockGroupId(),
            partyLedgerId: this.selectedPartyLedgerId(),
            fromDate: this.fromDate(),
            toDate: this.toDate(),
          },
        );
        this.movementReport.set(mv);
        this.selectedMovementIndex.set(0);
      } else if (tab === 'BILLS_PENDING') {
        const bp = await this.inventoryService.getBillsPending(cid, {
          type: this.billsPendingType(),
          asOfDate: this.toDate(),
          partyLedgerId: this.selectedPartyLedgerId(),
        });
        this.billsPendingReport.set(bp);
        this.selectedTabRowIndex.set(0);
      } else if (tab === 'INVENTORY_REGISTERS') {
        const reg = await this.inventoryService.getInventoryRegisters(
          cid,
          this.inventoryRegisterType(),
          {
            fromDate: this.fromDate(),
            toDate: this.toDate(),
          },
        );
        this.inventoryRegisterReport.set(reg);
        this.selectedTabRowIndex.set(0);
      } else if (tab === 'STOCK_CATEGORY_SUMMARY') {
        const catRpt = await this.inventoryService.getStockCategorySummary(cid, {
          stockCategoryId: this.selectedStockCategoryId(),
          fromDate: this.fromDate(),
          toDate: this.toDate(),
          valuationMethodOverride: this.valuationMethodOverride(),
        });
        this.categorySummaryReport.set(catRpt);
        this.selectedTabRowIndex.set(0);
      } else if (tab === 'BOM_COST_ESTIMATION') {
        const bomRpt = await this.inventoryService.getBomCostEstimation(cid, {
          stockGroupId: this.selectedStockGroupId(),
          quantity: this.bomEstimationQty().trim() || null,
          asOfDate: this.toDate(),
        });
        this.bomEstimationReport.set(bomRpt);
        this.selectedTabRowIndex.set(0);
      }
    } catch (err: unknown) {
      this.errorBanner.set(
        err instanceof Error ? err.message : 'Unable to load inventory valuation report.',
      );
    } finally {
      this.loading.set(false);
    }
  }

  focusSummaryRow(key: string): void {
    this.focusedSummaryRowKey.set(key);
    if (key.startsWith('ITEM:')) {
      this.selectedStockItemId.set(key.slice(5));
    }
  }

  selectStockItemById(stockItemId: string): void {
    this.selectedStockItemId.set(stockItemId);
    this.focusedSummaryRowKey.set(`ITEM:${stockItemId}`);
  }

  // --- 4-Level Progressive Drill-Down ---

  drillIntoStockGroup(stockGroupId: string): void {
    this.pushDrillFrame(`GRP:${stockGroupId}`, 0);
    this.selectedStockGroupId.set(stockGroupId);
    this.activeTab.set('STOCK_SUMMARY');
    void this.refreshActiveReport();
  }

  async drillIntoItemMonthly(item: StockSummaryItemDto): Promise<void> {
    this.pushDrillFrame(`ITEM:${item.stockItemId}`, 0);
    this.selectedStockItemId.set(item.stockItemId);
    this.activeTab.set('STOCK_ITEM_MONTHLY');
    await this.refreshActiveReport();
  }

  openFocusedItemMonthly(): void {
    const itemId = this.selectedStockItemId();
    const item = this.visibleSummaryItems().find((i) => i.stockItemId === itemId) ??
      this.visibleSummaryItems()[0];
    if (item) {
      void this.drillIntoItemMonthly(item);
    }
  }

  async drillIntoMonthVouchers(month: StockItemMonthlyBucketDto): Promise<void> {
    this.pushDrillFrame(this.focusedSummaryRowKey(), this.selectedMonthlyIndex());
    this.fromDate.set(month.periodFrom);
    this.toDate.set(month.periodTo);
    this.movementGroupBy.set('ITEM');
    this.activeTab.set('MOVEMENT_ANALYSIS');
    await this.refreshActiveReport();
  }

  async drillIntoItemMovement(item: StockSummaryItemDto): Promise<void> {
    this.pushDrillFrame(`ITEM:${item.stockItemId}`, 0);
    this.selectedStockItemId.set(item.stockItemId);
    this.movementGroupBy.set('ITEM');
    this.activeTab.set('MOVEMENT_ANALYSIS');
    await this.refreshActiveReport();
  }

  drillIntoMovementGroup(gr: { readonly groupKeyId?: string | null; readonly groupKind: string }): void {
    if (!gr.groupKeyId) return;
    this.pushDrillFrame(null, this.selectedMovementIndex());
    if (gr.groupKind === 'STOCK_GROUP') {
      this.selectedStockGroupId.set(gr.groupKeyId);
      this.movementGroupBy.set('ITEM');
    } else if (gr.groupKind === 'PARTY') {
      this.selectedPartyLedgerId.set(gr.groupKeyId);
      this.movementGroupBy.set('ITEM');
    } else {
      this.selectedStockItemId.set(gr.groupKeyId);
      this.movementGroupBy.set('ITEM');
    }
    void this.refreshActiveReport();
  }

  drillIntoGodown(godownId: string): void {
    this.pushDrillFrame(null, this.selectedTabRowIndex());
    this.selectedGodownId.set(godownId);
    this.detailedMode.set(true);
    void this.refreshActiveReport();
  }

  drillIntoGodownItem(row: { readonly godownId: string; readonly stockItemId?: string | null }): void {
    if (!row.stockItemId) {
      this.drillIntoGodown(row.godownId);
      return;
    }
    this.pushDrillFrame(null, this.selectedTabRowIndex());
    this.selectedGodownId.set(row.godownId);
    this.selectedStockItemId.set(row.stockItemId);
    this.activeTab.set('STOCK_ITEM_MONTHLY');
    void this.refreshActiveReport();
  }

  drillIntoVoucher(row: MovementAnalysisVoucherRowDto): void {
    this.openVoucherById(row.voucherId);
  }

  openVoucherById(voucherId?: string | null): void {
    if (!voucherId) return;
    void this.router.navigate(['/app/vouchers', voucherId]);
  }

  // --- Row Selection & Hide / Restore (`Space`, `Ctrl+Space`, `Alt+R`, `Alt+U`, `Ctrl+U`) ---

  toggleRowSelection(stockItemId: string): void {
    const next = new Set(this.selectedRowIds());
    if (next.has(stockItemId)) next.delete(stockItemId);
    else next.add(stockItemId);
    this.selectedRowIds.set(next);
  }

  toggleSelectFocusedSummaryRow(): void {
    const itemId = this.selectedStockItemId();
    if (itemId) {
      this.toggleRowSelection(itemId);
    }
  }

  toggleSelectAllSummaryRows(): void {
    const allIds = this.visibleSummaryItems().map((i) => i.stockItemId);
    const cur = this.selectedRowIds();
    if (allIds.length > 0 && allIds.every((id) => cur.has(id))) {
      this.selectedRowIds.set(new Set());
    } else {
      this.selectedRowIds.set(new Set(allIds));
    }
  }

  hideSelectedOrFocusedRows(): void {
    const selected = Array.from(this.selectedRowIds());
    const toHide =
      selected.length > 0
        ? selected
        : this.selectedStockItemId()
          ? [this.selectedStockItemId()!]
          : [];
    if (toHide.length === 0) return;
    this.hiddenRowBatches.set([...this.hiddenRowBatches(), toHide]);
    this.selectedRowIds.set(new Set());
    const remaining = this.visibleSummaryItems();
    const nextId = remaining[0]?.stockItemId ?? null;
    this.selectedStockItemId.set(nextId);
    this.focusedSummaryRowKey.set(nextId ? `ITEM:${nextId}` : null);
  }

  restoreLastHiddenBatch(): void {
    const batches = this.hiddenRowBatches();
    if (batches.length === 0) return;
    this.hiddenRowBatches.set(batches.slice(0, -1));
  }

  restoreAllHiddenRows(): void {
    this.hiddenRowBatches.set([]);
  }

  // --- Comparative & Auto Columns (`Alt+C`, `Alt+A`, `Alt+N`, `Alt+D`) ---

  openAddColumnModal(): void {
    this.editingColumnId.set(null);
    this.draftColumnLabel = 'FIFO Comparison';
    this.draftColumnFromDate = this.fromDate();
    this.draftColumnToDate = this.toDate();
    this.draftColumnValuationMethod = 'FIFO';
    this.addColumnModalOpen.set(true);
  }

  openAlterLastColumnModal(): void {
    const cols = this.comparativeColumns();
    const last = cols[cols.length - 1];
    if (!last) return;
    this.editingColumnId.set(last.id);
    this.draftColumnLabel = last.label;
    this.draftColumnFromDate = last.fromDate;
    this.draftColumnToDate = last.toDate;
    this.draftColumnValuationMethod = last.valuationMethodOverride ?? '';
    this.addColumnModalOpen.set(true);
  }

  async applyComparativeColumn(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    const override = this.draftColumnValuationMethod ? this.draftColumnValuationMethod : null;
    const label =
      this.draftColumnLabel.trim() ||
      (override ? this.formatCostingMethod(override) : `${this.draftColumnFromDate}..${this.draftColumnToDate}`);
    this.addColumnModalOpen.set(false);
    try {
      const rpt = await this.inventoryService.getStockSummary(cid, {
        fromDate: this.draftColumnFromDate,
        toDate: this.draftColumnToDate,
        stockGroupId: this.selectedStockGroupId(),
        valuationMethodOverride: override,
        ...(this.includeOptional() ? { includeOptional: true } : {}),
        ...(this.showProfit() ? { showProfit: true } : {}),
      });
      const editId = this.editingColumnId();
      if (editId) {
        this.comparativeColumns.set(
          this.comparativeColumns().map((c) =>
            c.id === editId
              ? {
                  ...c,
                  label,
                  fromDate: this.draftColumnFromDate,
                  toDate: this.draftColumnToDate,
                  valuationMethodOverride: override,
                  report: rpt,
                }
              : c,
          ),
        );
      } else {
        this.comparativeColumns.set([
          ...this.comparativeColumns(),
          {
            id: `col-${this.compColCounter++}`,
            label,
            fromDate: this.draftColumnFromDate,
            toDate: this.draftColumnToDate,
            valuationMethodOverride: override,
            report: rpt,
          },
        ]);
      }
    } catch (err: unknown) {
      this.errorBanner.set(
        err instanceof Error ? err.message : 'Unable to fetch comparative valuation column.',
      );
    }
  }

  async generateAutoValuationColumns(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    const methods: readonly { readonly method: StockValuationOverrideMethod; readonly label: string }[] = [
      { method: 'FIFO', label: 'FIFO' },
      { method: 'AVG_COST', label: 'Avg. Cost' },
      { method: 'LOWER_OF_COST_OR_NRV', label: 'Lower of Cost or NRV' },
    ];
    try {
      const results = await Promise.all(
        methods.map(async (m) => ({
          id: `col-${this.compColCounter++}`,
          label: m.label,
          fromDate: this.fromDate(),
          toDate: this.toDate(),
          valuationMethodOverride: m.method,
          report: await this.inventoryService.getStockSummary(cid, {
            fromDate: this.fromDate(),
            toDate: this.toDate(),
            stockGroupId: this.selectedStockGroupId(),
            valuationMethodOverride: m.method,
          }),
        })),
      );
      this.comparativeColumns.set(results);
    } catch (err: unknown) {
      this.errorBanner.set(
        err instanceof Error ? err.message : 'Unable to generate Auto Columns.',
      );
    }
  }

  deleteLastComparativeColumn(): void {
    const cols = this.comparativeColumns();
    if (cols.length === 0) return;
    this.comparativeColumns.set(cols.slice(0, -1));
  }

  lookupComparativeItem(
    col: StockSummaryComparativeColumn,
    stockItemId: string,
  ): StockSummaryItemDto | undefined {
    return col.report.items.find((i) => i.stockItemId === stockItemId);
  }

  lookupComparativeGroupValue(
    col: StockSummaryComparativeColumn,
    stockGroupId: string,
  ): string {
    return (
      col.report.groups.find((g) => g.stockGroupId === stockGroupId)?.closingValue ?? '0.00'
    );
  }

  computeComparativeGrandTotal(col: StockSummaryComparativeColumn): string {
    const scale = this.companyContext.currencyScale();
    const hidden = new Set(this.hiddenRowIds());
    if (hidden.size === 0 && col.report.totalClosingValue) {
      return col.report.totalClosingValue;
    }
    let sum = ExactDecimal.zero(scale);
    for (const it of col.report.items) {
      if (hidden.has(it.stockItemId)) continue;
      sum = sum.add(ExactDecimal.tryParse(it.closingValue, scale, 'HALF_UP') ?? ExactDecimal.zero(scale));
    }
    return sum.toWireString(scale);
  }

  // --- Contextual `Alt+S` Stock Query & `Ctrl+J` Exceptions ---

  openStockQueryForFocusedItem(): void {
    const tab = this.activeTab();
    let itemId: string | null = this.selectedStockItemId();
    if (tab === 'BATCH_AGEING') {
      itemId = this.filteredBatches()[this.selectedTabRowIndex()]?.stockItemId ?? itemId;
    } else if (tab === 'OPEN_ORDERS') {
      itemId = this.openOrders()[this.selectedTabRowIndex()]?.stockItemId ?? itemId;
    } else if (tab === 'BILLS_PENDING') {
      itemId = this.billsPendingReport()?.rows[this.selectedTabRowIndex()]?.stockItemId ?? itemId;
    } else if (tab === 'BOM_COST_ESTIMATION') {
      itemId = this.bomEstimationReport()?.estimations[this.selectedTabRowIndex()]?.stockItemId ?? itemId;
    }
    this.openStockQueryForItemId(itemId);
  }

  openStockQueryForItemId(stockItemId: string | null): void {
    this.navStack.push({
      title: 'Stock Query',
      route: '/app/reports/stock-query',
      params: stockItemId ? { stockItemId } : {},
    });
  }

  jumpToNegativeStockExceptions(): void {
    void this.router.navigate(['/app/reports/exceptions'], {
      queryParams: { type: 'NEGATIVE_STOCK' },
    });
  }

  // --- `Alt+W` Order Pre-Close on Open Orders Tab ---

  openPrecloseForSelectedOrder(): void {
    const ord = this.openOrders()[this.selectedTabRowIndex()];
    if (!ord) {
      this.errorBanner.set('Select an open order row before pressing Alt+W to Pre-Close.');
      return;
    }
    if (!ord.orderAllocationId) {
      this.errorBanner.set('Selected row has no pre-closable order allocation ID.');
      return;
    }
    this.precloseTargetOrder.set(ord);
    this.precloseQtyDraft.set(ord.pendingQty);
    this.precloseDateDraft.set(this.toDate());
    this.precloseReasonDraft.set('');
    this.precloseError.set(null);
    this.precloseModalOpen.set(true);
  }

  async submitPrecloseOrder(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    const ord = this.precloseTargetOrder();
    if (!cid || !ord?.orderAllocationId) return;

    const qtyDec = ExactDecimal.tryParse(this.precloseQtyDraft().trim(), 6, 'HALF_UP');
    const pendingDec = ExactDecimal.tryParse(ord.pendingQty, 6, 'HALF_UP');
    if (!qtyDec || !qtyDec.isPositive() || (pendingDec && qtyDec.compare(pendingDec) > 0)) {
      this.precloseError.set(`Pre-Close Qty must be > 0 and <= ${ord.pendingQty}.`);
      return;
    }
    const reason = this.precloseReasonDraft().trim();
    if (!reason) {
      this.precloseError.set('Reason is mandatory to pre-close an order.');
      return;
    }
    this.precloseError.set(null);
    try {
      const qtyWire = qtyDec.toStrippedWireString();
      const updated = await this.inventoryService.precloseOrder(
        cid,
        ord.orderAllocationId,
        {
          precloseQty: qtyWire,
          reason,
          precloseDate: this.precloseDateDraft() || this.toDate(),
          versionNo: ord.versionNo ?? null,
        },
        ord.versionNo ?? undefined,
      );
      this.precloseModalOpen.set(false);
      this.statusBanner.set(
        `Pre-closed ${updated.orderNo} (${qtyWire} ${updated.uomSymbol ?? 'NOS'}) — Status: ${updated.status ?? 'PRECLOSED'}.`,
      );
      await this.refreshActiveReport();
    } catch (err: unknown) {
      this.precloseError.set(err instanceof Error ? err.message : 'Unable to pre-close order.');
    }
  }

  // --- `F4` Switcher, `Ctrl+B` Basis of Values & `Alt+F2` Period Modals ---

  openSwitchFilterModal(): void {
    this.draftSwitchGroupId = this.selectedStockGroupId() ?? '';
    this.draftSwitchItemId = this.selectedStockItemId() ?? '';
    this.draftSwitchGodownId = this.selectedGodownId() ?? '';
    this.draftSwitchPartyId = this.selectedPartyLedgerId() ?? '';
    const cid = this.companyContext.activeCompany()?.id;
    if (cid) {
      void this.inventoryStore.ensureLoaded(cid);
    }
    this.switchFilterModalOpen.set(true);
  }

  applySwitchFilter(): void {
    const tab = this.activeTab();
    if (tab === 'STOCK_SUMMARY' || tab === 'BOM_COST_ESTIMATION') {
      this.selectedStockGroupId.set(this.draftSwitchGroupId || null);
    } else if (tab === 'GODOWN_SUMMARY') {
      this.selectedGodownId.set(this.draftSwitchGodownId || null);
    } else if (tab === 'OPEN_ORDERS') {
      this.selectedPartyLedgerId.set(this.draftSwitchPartyId || null);
    } else {
      this.selectedStockItemId.set(this.draftSwitchItemId || null);
    }
    this.switchFilterModalOpen.set(false);
    void this.refreshActiveReport();
  }

  clearSwitchFilter(): void {
    this.draftSwitchGroupId = '';
    this.draftSwitchItemId = '';
    this.draftSwitchGodownId = '';
    this.draftSwitchPartyId = '';
    this.applySwitchFilter();
  }

  openBasisModal(): void {
    this.draftValuationOverride = this.valuationMethodOverride() ?? '';
    this.draftIncludeOptional = this.includeOptional();
    this.draftIncludeZero = this.includeZero();
    this.draftShowProfit = this.showProfit();
    this.draftOrderStatusFilter = this.orderStatusFilter();
    this.basisModalOpen.set(true);
  }

  resetBasisOfValues(): void {
    this.draftValuationOverride = '';
    this.draftIncludeOptional = false;
    this.draftIncludeZero = true;
    this.draftShowProfit = false;
    this.draftOrderStatusFilter = 'OPEN';
    this.applyBasisOfValues();
  }

  applyBasisOfValues(): void {
    this.valuationMethodOverride.set(
      this.draftValuationOverride ? this.draftValuationOverride : null,
    );
    this.includeOptional.set(this.draftIncludeOptional);
    this.includeZero.set(this.draftIncludeZero);
    this.showProfit.set(this.draftShowProfit);
    this.orderStatusFilter.set(this.draftOrderStatusFilter);
    this.basisModalOpen.set(false);
    void this.refreshActiveReport();
  }

  openPeriodModal(): void {
    this.draftFromDate = this.fromDate();
    this.draftToDate = this.toDate();
    this.periodModalOpen.set(true);
  }

  applyPeriodChange(): void {
    if (!this.draftFromDate || !this.draftToDate || this.draftFromDate > this.draftToDate) {
      this.errorBanner.set('From Date must be on or before To Date.');
      return;
    }
    this.fromDate.set(this.draftFromDate);
    this.toDate.set(this.draftToDate);
    this.periodModalOpen.set(false);
    void this.refreshActiveReport();
  }

  // --- Full Multi-Tab Keyboard Navigation (`ArrowUp`/`ArrowDown`/`Home`/`End`/`Enter`/`Backspace`) ---

  @HostListener('window:keydown', ['$event'])
  onWindowKeyDown(event: KeyboardEvent): void {
    if (this.anyModalOpen()) {
      return;
    }
    if (this.navStack.hasOverlays() && !this.embeddedOverlay()) {
      return;
    }
    if (isEditableTextElement(event.target)) {
      return;
    }

    const tab = this.activeTab();

    if (event.key === 'Backspace' && !event.ctrlKey && !event.altKey && !event.metaKey) {
      if (
        this.drillStack().length > 0 ||
        tab === 'STOCK_ITEM_MONTHLY' ||
        this.selectedStockGroupId() !== null
      ) {
        event.preventDefault();
        this.stepUpDrillDown();
        return;
      }
    }

    if (event.ctrlKey || event.altKey || event.metaKey) {
      return;
    }

    if (tab === 'STOCK_SUMMARY') {
      const rows = this.navigableSummaryRows();
      if (rows.length === 0) return;
      const curIdx = Math.max(
        0,
        rows.findIndex((r) => r.key === this.focusedSummaryRowKey()),
      );
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.focusSummaryRow(rows[Math.min(rows.length - 1, curIdx + 1)].key);
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.focusSummaryRow(rows[Math.max(0, curIdx - 1)].key);
      } else if (event.key === 'Home') {
        event.preventDefault();
        this.focusSummaryRow(rows[0].key);
      } else if (event.key === 'End') {
        event.preventDefault();
        this.focusSummaryRow(rows[rows.length - 1].key);
      } else if (event.key === 'Enter') {
        const focused = rows[curIdx];
        if (!focused) return;
        event.preventDefault();
        if (focused.kind === 'GROUP' && focused.group) {
          this.drillIntoStockGroup(focused.group.stockGroupId);
        } else if (focused.kind === 'ITEM' && focused.item) {
          void this.drillIntoItemMonthly(focused.item);
        }
      }
      return;
    }

    if (tab === 'STOCK_ITEM_MONTHLY') {
      const months = this.monthlyReport()?.months ?? [];
      if (months.length === 0) return;
      const cur = this.selectedMonthlyIndex();
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.selectedMonthlyIndex.set(Math.min(months.length - 1, cur + 1));
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.selectedMonthlyIndex.set(Math.max(0, cur - 1));
      } else if (event.key === 'Home') {
        event.preventDefault();
        this.selectedMonthlyIndex.set(0);
      } else if (event.key === 'End') {
        event.preventDefault();
        this.selectedMonthlyIndex.set(months.length - 1);
      } else if (event.key === 'Enter') {
        const target = months[cur];
        if (target) {
          event.preventDefault();
          void this.drillIntoMonthVouchers(target);
        }
      }
      return;
    }

    if (tab === 'MOVEMENT_ANALYSIS') {
      const mv = this.movementReport();
      const rows = mv?.movements ?? [];
      const groups = mv?.groupedRows ?? [];
      const len = rows.length > 0 ? rows.length : groups.length;
      if (len === 0) return;
      const cur = this.selectedMovementIndex();
      if (event.key === 'ArrowDown') {
        event.preventDefault();
        this.selectedMovementIndex.set(Math.min(len - 1, cur + 1));
      } else if (event.key === 'ArrowUp') {
        event.preventDefault();
        this.selectedMovementIndex.set(Math.max(0, cur - 1));
      } else if (event.key === 'Enter') {
        if (rows[cur]) {
          event.preventDefault();
          this.drillIntoVoucher(rows[cur]);
        } else if (groups[cur]) {
          event.preventDefault();
          this.drillIntoMovementGroup(groups[cur]);
        }
      }
      return;
    }

    // Generic full keyboard navigation for Godown, Batch Ageing, Open Orders, Bills Pending, Registers, Categories, BOM Cost
    const tabLen = this.activeTabRowCount();
    if (tabLen === 0) return;
    const cur = Math.min(Math.max(0, this.selectedTabRowIndex()), tabLen - 1);
    if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.selectedTabRowIndex.set(Math.min(tabLen - 1, cur + 1));
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.selectedTabRowIndex.set(Math.max(0, cur - 1));
    } else if (event.key === 'Home') {
      event.preventDefault();
      this.selectedTabRowIndex.set(0);
    } else if (event.key === 'End') {
      event.preventDefault();
      this.selectedTabRowIndex.set(tabLen - 1);
    } else if (event.key === 'Enter') {
      event.preventDefault();
      this.activateSelectedTabRow(cur);
    }
  }

  private activeTabRowCount(): number {
    switch (this.activeTab()) {
      case 'GODOWN_SUMMARY':
        return this.flattenedGodowns().length > 0 && !this.detailedMode()
          ? this.flattenedGodowns().length
          : (this.godownReport()?.rows ?? []).length;
      case 'BATCH_AGEING':
        return this.filteredBatches().length;
      case 'OPEN_ORDERS':
        return this.openOrders().length;
      case 'BILLS_PENDING':
        return (this.billsPendingReport()?.rows ?? []).length;
      case 'INVENTORY_REGISTERS':
        return (this.inventoryRegisterReport()?.vouchers ?? []).length;
      case 'STOCK_CATEGORY_SUMMARY':
        return (this.categorySummaryReport()?.categories ?? []).length;
      case 'BOM_COST_ESTIMATION':
        return (this.bomEstimationReport()?.estimations ?? []).length;
      default:
        return 0;
    }
  }

  private activateSelectedTabRow(idx: number): void {
    switch (this.activeTab()) {
      case 'GODOWN_SUMMARY':
        if (this.flattenedGodowns().length > 0 && !this.detailedMode()) {
          const fg = this.flattenedGodowns()[idx];
          if (fg) this.drillIntoGodown(fg.node.godownId);
        } else {
          const row = this.godownReport()?.rows[idx];
          if (row) this.drillIntoGodownItem(row);
        }
        break;
      case 'BATCH_AGEING': {
        const b = this.filteredBatches()[idx];
        if (b) this.openStockQueryForItemId(b.stockItemId);
        break;
      }
      case 'OPEN_ORDERS': {
        const ord = this.openOrders()[idx];
        if (ord) this.openVoucherById(ord.orderVoucherId);
        break;
      }
      case 'BILLS_PENDING': {
        const bp = this.billsPendingReport()?.rows[idx];
        if (bp) this.openVoucherById(bp.voucherId);
        break;
      }
      case 'INVENTORY_REGISTERS': {
        const regVch = this.inventoryRegisterReport()?.vouchers[idx];
        if (regVch) this.openVoucherById(regVch.voucherId);
        break;
      }
      case 'BOM_COST_ESTIMATION': {
        const bom = this.bomEstimationReport()?.estimations[idx];
        if (bom) this.toggleBomExpansion(bom.bomId);
        break;
      }
      default:
        break;
    }
  }
}
