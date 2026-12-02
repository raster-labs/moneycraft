import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { extractApiErrorMessage } from '../../core/http/problem-details.interceptor';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { INDIAN_GST_STATES, validateGstin } from '../../core/validation/gstin-validator';
import { AmountCellComponent } from '../../shared/components/amount-cell/amount-cell.component';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import {
  TypeaheadOption,
  TypeaheadSelectComponent,
} from '../../shared/components/typeahead-select/typeahead-select.component';
import { GridCellNavDirective } from '../../shared/directives/grid-cell-nav.directive';
import { CompanyContextStore } from '../../state/company-context.store';
import { NavigationStackStore } from '../../state/navigation-stack.store';
import {
  GST_UQC_OPTIONS,
  GodownMaster,
  STOCK_COSTING_METHOD_OPTIONS,
  StockCategoryMaster,
  StockCostingMethod,
  StockGroupMaster,
  StockItemMaster,
  UomMaster,
  UomType,
  normalizeStockItemGstApplicability,
} from '../inventory/inventory.models';
import { InventoryService } from '../inventory/inventory.service';
import { InventoryStore } from '../inventory/inventory.store';
import { StatutoryService } from '../statutory/statutory.service';
import { AccountingMastersService } from './accounting-masters.service';
import { ChartOfAccountsStore } from './chart-of-accounts.store';
import {
  AccountGroup,
  AccountNature,
  BalanceSide,
  CostCategory,
  CostCentre,
  CurrencyMaster,
  Ledger,
  LedgerDutyHead,
  LedgerTaxType,
  PartyRegistrationType,
  TDS_DEDUCTEE_TYPES,
  TDS_NATURE_SECTIONS,
  VOUCHER_BASE_CATEGORIES,
  VoucherBaseCategory,
  VoucherEntryMode,
  VoucherNumberingMethod,
  VoucherTypeMaster,
  resolveGroupLineageFlags,
} from './masters.models';
import {
  SecondaryMasterKind,
  SecondaryMasterModalService,
  SecondaryMasterSession,
} from './secondary-master-modal.service';

@Component({
  selector: 'mc-secondary-master-modal',
  standalone: true,
  imports: [
    FormsModule,
    AmountCellComponent,
    CodeBadgeComponent,
    SemanticIconComponent,
    TypeaheadSelectComponent,
    GridCellNavDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (modalService.activeSession(); as session) {
      <div
        class="mc-modal-backdrop mc-secondary-modal-backdrop"
        role="dialog"
        aria-modal="true"
        data-testid="secondary-master-modal"
        [attr.data-mode]="session.mode"
        [attr.data-kind]="session.kind"
        [attr.aria-label]="session.title"
      >
        <form
          class="mc-modal-dialog mc-secondary-modal-dialog"
          data-mc-nav-container
          (ngSubmit)="saveActiveSecondaryMaster()"
        >
          <div class="mc-modal-header">
            <div class="mc-secondary-header-title">
              <span data-testid="sec-master-title">{{ session.title }}</span>
              <span class="mc-badge mc-badge-jade">Stack {{ navStack.depth() }}/8</span>
            </div>
            <button
              type="button"
              class="mc-secondary-esc-btn"
              (click)="modalService.cancelActiveSession()"
            >
              Esc
            </button>
          </div>

          <div class="mc-modal-body mc-secondary-body">
            @if (loadingAlter()) {
              <div class="mc-sec-loading-hint">Loading latest master version...</div>
            }

            @if (formError(); as err) {
              <div class="mc-field-error mc-secondary-error-banner" role="alert">{{ err }}</div>
            }

            @switch (session.kind) {
              @case ('GROUP') {
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-grp-name">Group Name</label>
                    <input
                      #primaryInput
                      id="sec-grp-name"
                      type="text"
                      name="secGroupName"
                      class="mc-input"
                      mcGridCellNav
                      [readOnly]="alterIsSystem()"
                      [(ngModel)]="groupName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-grp-alias">Alias</label>
                    <input
                      id="sec-grp-alias"
                      type="text"
                      name="secGroupAlias"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="groupAlias"
                    />
                  </div>
                </div>

                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-grp-under">Under</label>
                    <mc-typeahead-select
                      inputId="sec-grp-under"
                      listTitle="List of Groups"
                      [options]="availableSecParentGroupOptions()"
                      [selectedId]="groupParentId() ?? '__PRIMARY__'"
                      [allowInlineCreate]="false"
                      [disabled]="alterIsSystem()"
                      (optionSelected)="onSecGroupParentSelected($event)"
                    />
                  </div>

                  @if (groupParentId() === null) {
                    <div>
                      <label class="mc-field-label" for="sec-grp-nature">Nature of Group</label>
                      <select
                        id="sec-grp-nature"
                        name="secGroupNature"
                        class="mc-select"
                        mcGridCellNav
                        [disabled]="alterIsSystem()"
                        [(ngModel)]="groupNature"
                      >
                        <option value="ASSETS">Assets</option>
                        <option value="LIABILITIES">Liabilities</option>
                        <option value="INCOME">Incomes</option>
                        <option value="EXPENSES">Expenses</option>
                      </select>
                    </div>
                  }
                </div>

                <div class="mc-sec-toggles">
                  <label class="mc-sec-toggle">
                    <input
                      type="checkbox"
                      name="secSubledger"
                      [(ngModel)]="groupBehavesLikeSubledger"
                    />
                    <span>Group behaves like a sub-ledger</span>
                  </label>
                  <label class="mc-sec-toggle">
                    <input
                      type="checkbox"
                      name="secNetBalances"
                      [(ngModel)]="groupNetBalances"
                    />
                    <span>Nett Debit/Credit Balances for Reporting</span>
                  </label>
                </div>
              }

              @case ('LEDGER') {
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-led-name">Name</label>
                    <input
                      #primaryInput
                      id="sec-led-name"
                      type="text"
                      name="secLedgerName"
                      class="mc-input"
                      mcGridCellNav
                      [readOnly]="alterIsSystem()"
                      [(ngModel)]="ledgerName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-led-alias">Alias</label>
                    <input
                      id="sec-led-alias"
                      type="text"
                      name="secLedgerAlias"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="ledgerAlias"
                    />
                  </div>
                </div>

                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-led-under">
                      Under (<span class="mc-key-alt">C</span> to create Group)
                    </label>
                    <mc-typeahead-select
                      inputId="sec-led-under"
                      listTitle="List of Groups"
                      [options]="coaStore.groupTypeaheadOptions()"
                      [selectedId]="ledgerGroupId()"
                      [allowInlineCreate]="true"
                      [disabled]="alterIsSystem()"
                      (optionSelected)="onSecLedgerGroupSelected($event)"
                      (createRequested)="openNestedGroupCreation($event)"
                      (alterRequested)="openNestedGroupAlteration($event)"
                    />
                  </div>

                  <div>
                    <label class="mc-field-label" for="sec-led-opbal">Opening Balance</label>
                    <div class="mc-sec-opbal-row">
                      <mc-amount-cell
                        inputId="sec-led-opbal"
                        name="secLedgerOpBal"
                        [scale]="companyContext.currencyScale()"
                        [currencySymbol]="companyContext.currencySymbol()"
                        [(ngModel)]="ledgerOpeningBalance"
                      />
                      <select
                        name="secLedgerOpSide"
                        class="mc-select mc-side-select"
                        mcGridCellNav
                        [(ngModel)]="ledgerOpeningSide"
                        aria-label="Opening Balance Side"
                      >
                        <option value="DR">Dr</option>
                        <option value="CR">Cr</option>
                      </select>
                    </div>
                  </div>
                </div>

                @if (ledgerLineage().isPartyGroup) {
                  <div class="mc-sec-subcard">
                    <div class="mc-sec-subtitle">Party Bill-Wise &amp; GST Registration</div>
                    <label class="mc-sec-toggle">
                      <input
                        type="checkbox"
                        name="secBillWise"
                        [(ngModel)]="ledgerBillWise"
                      />
                      <span>Maintain balances bill-by-bill</span>
                    </label>
                    <div class="mc-sec-grid-3">
                      <div>
                        <label class="mc-field-label" for="sec-led-state">State</label>
                        <select
                          id="sec-led-state"
                          name="secLedgerState"
                          class="mc-select"
                          mcGridCellNav
                          [ngModel]="ledgerStateCode()"
                          (ngModelChange)="ledgerStateCode.set($event)"
                        >
                          @for (st of states; track st.code) {
                            <option [value]="st.code">{{ st.code }} - {{ st.name }}</option>
                          }
                        </select>
                      </div>
                      <div>
                        <label class="mc-field-label" for="sec-led-regtype">Registration Type</label>
                        <select
                          id="sec-led-regtype"
                          name="secLedgerRegType"
                          class="mc-select"
                          mcGridCellNav
                          [(ngModel)]="ledgerRegType"
                        >
                          <option value="REGULAR">Regular</option>
                          <option value="COMPOSITION">Composition</option>
                          <option value="UNREGISTERED">Unregistered</option>
                          <option value="CONSUMER">Consumer</option>
                          <option value="SEZ">SEZ</option>
                          <option value="OVERSEAS">Overseas</option>
                        </select>
                      </div>
                      <div>
                        <label class="mc-field-label" for="sec-led-gstin">GSTIN / UIN</label>
                        <input
                          id="sec-led-gstin"
                          type="text"
                          maxlength="15"
                          name="secLedgerGstin"
                          class="mc-input mc-code"
                          mcGridCellNav
                          [ngModel]="ledgerGstin()"
                          (ngModelChange)="onSecLedgerGstinChange($event)"
                          [attr.aria-invalid]="ledgerGstin().trim().length > 0 && !secGstinCheck().valid"
                          placeholder="33AABCS9012H1ZM"
                        />
                      </div>
                    </div>
                    @if (ledgerGstin().trim().length > 0 && !secGstinCheck().valid) {
                      <div class="mc-field-error" role="alert">{{ secGstinCheck().error }}</div>
                    }
                    <div class="mc-sec-grid-2">
                      <div>
                        <label class="mc-field-label" for="sec-led-pan">PAN / IT No.</label>
                        <input
                          id="sec-led-pan"
                          type="text"
                          maxlength="10"
                          name="secLedgerPan"
                          class="mc-input mc-code"
                          mcGridCellNav
                          [(ngModel)]="ledgerPan"
                          placeholder="AABFA4321K"
                        />
                      </div>
                      <div>
                        <label class="mc-field-label" for="sec-led-deductee">TDS Deductee Type</label>
                        <select
                          id="sec-led-deductee"
                          name="secLedgerDeductee"
                          class="mc-select"
                          mcGridCellNav
                          [(ngModel)]="ledgerDeducteeType"
                        >
                          <option value="">Not Specified</option>
                          @for (dt of deducteeTypes; track dt.code) {
                            <option [value]="dt.code">{{ dt.label }}</option>
                          }
                        </select>
                      </div>
                    </div>
                  </div>
                }

                @if (ledgerLineage().isDutiesAndTaxes) {
                  <div class="mc-sec-subcard">
                    <div class="mc-sec-subtitle">Statutory Tax / Duty Configuration</div>
                    <div class="mc-sec-grid-2">
                      <div>
                        <label class="mc-field-label" for="sec-led-taxtype">Type of Duty/Tax</label>
                        <select
                          id="sec-led-taxtype"
                          name="secLedgerTaxType"
                          class="mc-select"
                          mcGridCellNav
                          [ngModel]="ledgerTaxType()"
                          (ngModelChange)="onSecTaxTypeChange($event)"
                        >
                          <option value="GST">GST</option>
                          <option value="TDS">TDS</option>
                          <option value="TCS">TCS</option>
                          <option value="OTHERS">Others</option>
                        </select>
                      </div>
                      @if (ledgerTaxType() === 'GST') {
                        <div>
                          <label class="mc-field-label" for="sec-led-dutyhead">Tax Type (Duty Head)</label>
                          <select
                            id="sec-led-dutyhead"
                            name="secLedgerDutyHead"
                            class="mc-select"
                            mcGridCellNav
                            [(ngModel)]="ledgerDutyHead"
                          >
                            <option value="CGST">CGST</option>
                            <option value="SGST_UTGST">SGST / UTGST</option>
                            <option value="IGST">IGST</option>
                            <option value="CESS">Cess</option>
                          </select>
                        </div>
                      }
                      @if (ledgerTaxType() === 'TDS' || ledgerTaxType() === 'TCS') {
                        <div>
                          <label class="mc-field-label" for="sec-led-tdssec">Nature of Payment</label>
                          <select
                            id="sec-led-tdssec"
                            name="secLedgerTdsNature"
                            class="mc-select"
                            mcGridCellNav
                            [(ngModel)]="ledgerTdsNatureCode"
                          >
                            @for (sec of tdsSectionOptions(); track sec.section) {
                              <option [value]="sec.section">{{ sec.name }}</option>
                            }
                          </select>
                        </div>
                      }
                    </div>
                  </div>
                }
              }

              @case ('COST_CATEGORY') {
                <div>
                  <label class="mc-field-label" for="sec-ccat-name">Cost Category Name</label>
                  <input
                    #primaryInput
                    id="sec-ccat-name"
                    type="text"
                    name="secCostCategoryName"
                    class="mc-input"
                    mcGridCellNav
                    [readOnly]="alterIsSystem()"
                    [(ngModel)]="costCategoryName"
                    required
                  />
                </div>
                <div class="mc-sec-toggles">
                  <label class="mc-sec-toggle">
                    <input
                      type="checkbox"
                      name="secCostCatRev"
                      [(ngModel)]="costCategoryAllocateRevenue"
                    />
                    <span>Allocate revenue items</span>
                  </label>
                  <label class="mc-sec-toggle">
                    <input
                      type="checkbox"
                      name="secCostCatNonRev"
                      [(ngModel)]="costCategoryAllocateNonRevenue"
                    />
                    <span>Allocate non-revenue items</span>
                  </label>
                </div>
              }

              @case ('COST_CENTRE') {
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-cc-name">Cost Centre Name</label>
                    <input
                      #primaryInput
                      id="sec-cc-name"
                      type="text"
                      name="secCcName"
                      class="mc-input"
                      mcGridCellNav
                      [(ngModel)]="costCentreName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-cc-alias">Alias</label>
                    <input
                      id="sec-cc-alias"
                      type="text"
                      name="secCcAlias"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="costCentreAlias"
                    />
                  </div>
                </div>
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-cc-cat">Category</label>
                    <mc-typeahead-select
                      inputId="sec-cc-cat"
                      listTitle="List of Cost Categories"
                      [options]="coaStore.costCategoryTypeaheadOptions()"
                      [selectedId]="costCentreCategoryId()"
                      [allowInlineCreate]="true"
                      (optionSelected)="onSecCostCategorySelected($event)"
                      (createRequested)="openNestedCostCategoryCreation($event)"
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-cc-under">Under</label>
                    <mc-typeahead-select
                      inputId="sec-cc-under"
                      listTitle="List of Cost Centres"
                      [options]="availableSecParentCostCentreOptions()"
                      [selectedId]="costCentreParentId() ?? '__PRIMARY__'"
                      [allowInlineCreate]="false"
                      (optionSelected)="costCentreParentId.set($event.id === '__PRIMARY__' ? null : $event.id)"
                    />
                  </div>
                </div>
              }

              @case ('CURRENCY') {
                <div class="mc-sec-grid-3">
                  <div>
                    <label class="mc-field-label" for="sec-cur-iso">ISO Code (3 chars)</label>
                    <input
                      #primaryInput
                      id="sec-cur-iso"
                      type="text"
                      maxlength="3"
                      name="secCurIso"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [readOnly]="alterIsSystem()"
                      [(ngModel)]="currencyIsoCode"
                      placeholder="USD"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-cur-sym">Symbol</label>
                    <input
                      id="sec-cur-sym"
                      type="text"
                      name="secCurSym"
                      class="mc-input"
                      mcGridCellNav
                      [(ngModel)]="currencySymbol"
                      placeholder="$"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-cur-dec">Decimal Places</label>
                    <input
                      id="sec-cur-dec"
                      type="number"
                      min="0"
                      max="6"
                      name="secCurDec"
                      class="mc-input"
                      mcGridCellNav
                      [(ngModel)]="currencyDecimalPlaces"
                    />
                  </div>
                </div>
                <div>
                  <label class="mc-field-label" for="sec-cur-formal">Formal Name</label>
                  <input
                    id="sec-cur-formal"
                    type="text"
                    name="secCurFormal"
                    class="mc-input"
                    mcGridCellNav
                    [(ngModel)]="currencyFormalName"
                    placeholder="US Dollar"
                    required
                  />
                </div>
              }

              @case ('VOUCHER_TYPE') {
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-vt-name">Voucher Type Name</label>
                    <input
                      #primaryInput
                      id="sec-vt-name"
                      type="text"
                      name="secVtName"
                      class="mc-input"
                      mcGridCellNav
                      [readOnly]="alterIsSystem()"
                      [(ngModel)]="voucherTypeName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-vt-abbr">Abbreviation</label>
                    <input
                      id="sec-vt-abbr"
                      type="text"
                      name="secVtAbbr"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="voucherTypeAbbreviation"
                      placeholder="Sls"
                    />
                  </div>
                </div>
                <div class="mc-sec-grid-3">
                  <div>
                    <label class="mc-field-label" for="sec-vt-cat">Base Category</label>
                    <select
                      id="sec-vt-cat"
                      name="secVtCat"
                      class="mc-select"
                      mcGridCellNav
                      [disabled]="alterIsSystem()"
                      [(ngModel)]="voucherTypeCategory"
                    >
                      @for (cat of voucherBaseCategories; track cat.code) {
                        <option [value]="cat.code">{{ cat.label }}</option>
                      }
                    </select>
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-vt-mode">Default Mode</label>
                    <select
                      id="sec-vt-mode"
                      name="secVtMode"
                      class="mc-select"
                      mcGridCellNav
                      [(ngModel)]="voucherTypeDefaultMode"
                    >
                      <option value="SINGLE_ENTRY">Single Entry</option>
                      <option value="DOUBLE_ENTRY">Double Entry</option>
                      <option value="ITEM_INVOICE">Item Invoice</option>
                      <option value="ACCOUNTING_INVOICE">Accounting Invoice</option>
                      <option value="AS_VOUCHER">As Voucher</option>
                    </select>
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-vt-num">Numbering Method</label>
                    <select
                      id="sec-vt-num"
                      name="secVtNum"
                      class="mc-select"
                      mcGridCellNav
                      [(ngModel)]="voucherTypeNumbering"
                    >
                      <option value="AUTOMATIC_RETAIN_NUMBERS">Automatic (Retain Numbers)</option>
                      <option value="AUTOMATIC_MANUAL_OVERRIDE">Automatic (Manual Override)</option>
                      <option value="AUTOMATIC_RENUMBER">Automatic (Renumber)</option>
                      <option value="MULTI_USER_AUTO">Multi-User Auto</option>
                      <option value="MANUAL">Manual</option>
                      <option value="NONE">None</option>
                    </select>
                  </div>
                </div>
                <div class="mc-sec-toggles">
                  <label class="mc-sec-toggle">
                    <input type="checkbox" name="secVtDup" [(ngModel)]="voucherTypePreventDuplicates" />
                    <span>Prevent duplicates</span>
                  </label>
                  <label class="mc-sec-toggle">
                    <input type="checkbox" name="secVtEff" [(ngModel)]="voucherTypeUseEffectiveDates" />
                    <span>Use effective dates</span>
                  </label>
                  <label class="mc-sec-toggle">
                    <input type="checkbox" name="secVtNarr" [(ngModel)]="voucherTypeAllowNarrationPerLedger" />
                    <span>Narration for each ledger</span>
                  </label>
                  <label class="mc-sec-toggle">
                    <input type="checkbox" name="secVtMfg" [(ngModel)]="voucherTypeIsManufacturingJournal" />
                    <span>Use as Manufacturing Journal</span>
                  </label>
                </div>
              }

              @case ('UOM') {
                <div class="mc-sec-grid-3">
                  <div>
                    <label class="mc-field-label" for="sec-uom-type">Type</label>
                    <select
                      id="sec-uom-type"
                      name="secUomType"
                      class="mc-select"
                      mcGridCellNav
                      [(ngModel)]="uomType"
                    >
                      <option value="SIMPLE">Simple</option>
                      <option value="COMPOUND">Compound</option>
                    </select>
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-uom-sym">Symbol</label>
                    <input
                      #primaryInput
                      id="sec-uom-sym"
                      type="text"
                      name="secUomSymbol"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="uomSymbol"
                      placeholder="NOS"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-uom-dec">Number of Decimal Places</label>
                    <input
                      id="sec-uom-dec"
                      type="number"
                      min="0"
                      max="6"
                      name="secUomDecimals"
                      class="mc-input"
                      mcGridCellNav
                      [(ngModel)]="uomDecimalPlaces"
                    />
                  </div>
                </div>

                @if (uomType === 'SIMPLE') {
                  <div class="mc-sec-grid-2">
                    <div>
                      <label class="mc-field-label" for="sec-uom-formal">Formal Name</label>
                      <input
                        id="sec-uom-formal"
                        type="text"
                        name="secUomFormal"
                        class="mc-input"
                        mcGridCellNav
                        [(ngModel)]="uomFormalName"
                        placeholder="Numbers"
                      />
                    </div>
                    <div>
                      <label class="mc-field-label" for="sec-uom-uqc">Unit Quantity Code (UQC)</label>
                      <select
                        id="sec-uom-uqc"
                        name="secUomUqc"
                        class="mc-select mc-code"
                        mcGridCellNav
                        [(ngModel)]="uomGstUqcCode"
                      >
                        @for (uqc of uqcOptions; track uqc.code) {
                          <option [value]="uqc.code">{{ uqc.description }}</option>
                        }
                      </select>
                    </div>
                  </div>
                } @else {
                  <div class="mc-sec-grid-3">
                    <div>
                      <label class="mc-field-label" for="sec-uom-first">First Unit</label>
                      <select
                        id="sec-uom-first"
                        name="secUomFirst"
                        class="mc-select"
                        mcGridCellNav
                        [(ngModel)]="uomFirstId"
                      >
                        @for (u of simpleUomsList(); track u.id) {
                          <option [value]="u.id">{{ u.symbol }}</option>
                        }
                      </select>
                    </div>
                    <div>
                      <label class="mc-field-label" for="sec-uom-conv">Conversion (of)</label>
                      <input
                        id="sec-uom-conv"
                        type="text"
                        name="secUomConv"
                        class="mc-input mc-amount"
                        mcGridCellNav
                        [(ngModel)]="uomConversionFactor"
                        placeholder="10"
                      />
                    </div>
                    <div>
                      <label class="mc-field-label" for="sec-uom-second">Second Unit</label>
                      <select
                        id="sec-uom-second"
                        name="secUomSecond"
                        class="mc-select"
                        mcGridCellNav
                        [(ngModel)]="uomSecondId"
                      >
                        @for (u of simpleUomsList(); track u.id) {
                          <option [value]="u.id" [disabled]="u.id === uomFirstId">{{ u.symbol }}</option>
                        }
                      </select>
                    </div>
                  </div>
                }
              }

              @case ('GODOWN') {
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-gd-name">Godown / Location Name</label>
                    <input
                      #primaryInput
                      id="sec-gd-name"
                      type="text"
                      name="secGodownName"
                      class="mc-input"
                      mcGridCellNav
                      [readOnly]="alterIsSystem()"
                      [(ngModel)]="godownName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-gd-alias">Alias</label>
                    <input
                      id="sec-gd-alias"
                      type="text"
                      name="secGodownAlias"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="godownAlias"
                    />
                  </div>
                </div>
                <div>
                  <label class="mc-field-label" for="sec-gd-under">Under</label>
                  <mc-typeahead-select
                    inputId="sec-gd-under"
                    listTitle="List of Godowns"
                    [options]="availableSecParentGodownOptions()"
                    [selectedId]="godownParentId() ?? '__PRIMARY__'"
                    [allowInlineCreate]="false"
                    (optionSelected)="godownParentId.set($event.id === '__PRIMARY__' ? null : $event.id)"
                  />
                </div>
              }

              @case ('STOCK_GROUP') {
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-sg-name">Stock Group Name</label>
                    <input
                      #primaryInput
                      id="sec-sg-name"
                      type="text"
                      name="secSgName"
                      class="mc-input"
                      mcGridCellNav
                      [(ngModel)]="stockGroupName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-sg-under">Under</label>
                    <mc-typeahead-select
                      inputId="sec-sg-under"
                      listTitle="List of Stock Groups"
                      [options]="availableSecParentStockGroupOptions()"
                      [selectedId]="stockGroupParentId() ?? '__PRIMARY__'"
                      [allowInlineCreate]="false"
                      (optionSelected)="stockGroupParentId.set($event.id === '__PRIMARY__' ? null : $event.id)"
                    />
                  </div>
                </div>
                <div class="mc-sec-grid-3">
                  <label class="mc-sec-toggle">
                    <input
                      type="checkbox"
                      name="secSgAddQty"
                      [(ngModel)]="stockGroupAddQuantities"
                    />
                    <span>Should quantities of items be added</span>
                  </label>
                  <div>
                    <label class="mc-field-label" for="sec-sg-hsn">HSN / SAC Code</label>
                    <input
                      id="sec-sg-hsn"
                      type="text"
                      name="secSgHsn"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="stockGroupHsn"
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-sg-gst">GST Rate (%)</label>
                    <input
                      id="sec-sg-gst"
                      type="text"
                      name="secSgGst"
                      class="mc-input mc-amount"
                      mcGridCellNav
                      [(ngModel)]="stockGroupGstRate"
                    />
                  </div>
                </div>
              }

              @case ('STOCK_CATEGORY') {
                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-sc-name">Stock Category Name</label>
                    <input
                      #primaryInput
                      id="sec-sc-name"
                      type="text"
                      name="secScName"
                      class="mc-input"
                      mcGridCellNav
                      [(ngModel)]="stockCategoryName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-sc-alias">Alias</label>
                    <input
                      id="sec-sc-alias"
                      type="text"
                      name="secScAlias"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="stockCategoryAlias"
                    />
                  </div>
                </div>
                <div>
                  <label class="mc-field-label" for="sec-sc-under">Under</label>
                  <mc-typeahead-select
                    inputId="sec-sc-under"
                    listTitle="List of Stock Categories"
                    [options]="availableSecParentStockCategoryOptions()"
                    [selectedId]="stockCategoryParentId() ?? '__PRIMARY__'"
                    [allowInlineCreate]="false"
                    (optionSelected)="stockCategoryParentId.set($event.id === '__PRIMARY__' ? null : $event.id)"
                  />
                </div>
              }

              @case ('STOCK_ITEM') {
                <div class="mc-sec-grid-3">
                  <div>
                    <label class="mc-field-label" for="sec-si-name">Name</label>
                    <input
                      #primaryInput
                      id="sec-si-name"
                      type="text"
                      name="secSiName"
                      class="mc-input"
                      mcGridCellNav
                      [(ngModel)]="stockItemName"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-si-part">Part No.</label>
                    <input
                      id="sec-si-part"
                      type="text"
                      name="secSiPart"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="stockItemPartNo"
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-si-cost">Costing Method</label>
                    <select
                      id="sec-si-cost"
                      name="secSiCosting"
                      class="mc-select"
                      mcGridCellNav
                      [(ngModel)]="stockItemCostingMethod"
                    >
                      @for (cm of costingMethods; track cm.value) {
                        <option [value]="cm.value">{{ cm.label }}</option>
                      }
                    </select>
                  </div>
                </div>

                <div class="mc-sec-grid-2">
                  <div>
                    <label class="mc-field-label" for="sec-si-under">
                      Under (<span class="mc-key-alt">C</span> = Create Stock Group)
                    </label>
                    <mc-typeahead-select
                      inputId="sec-si-under"
                      listTitle="List of Stock Groups"
                      [options]="inventoryStore.parentStockGroupOptions()"
                      [selectedId]="stockItemGroupId() ?? '__PRIMARY__'"
                      [allowInlineCreate]="true"
                      (optionSelected)="stockItemGroupId.set($event.id === '__PRIMARY__' ? null : $event.id)"
                      (createRequested)="openNestedStockGroupCreation($event)"
                      (alterRequested)="openNestedStockGroupAlteration($event)"
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-si-uom">
                      Units (<span class="mc-key-alt">C</span> = Create Unit)
                    </label>
                    <mc-typeahead-select
                      inputId="sec-si-uom"
                      listTitle="List of Units"
                      [options]="inventoryStore.uomOptions()"
                      [selectedId]="stockItemBaseUomId()"
                      [allowInlineCreate]="true"
                      (optionSelected)="stockItemBaseUomId.set($event.id)"
                      (createRequested)="openNestedUomCreation($event)"
                      (alterRequested)="openNestedUomAlteration($event)"
                    />
                  </div>
                </div>

                <div class="mc-sec-grid-3">
                  <div>
                    <label class="mc-field-label" for="sec-si-hsn">HSN / SAC</label>
                    <input
                      id="sec-si-hsn"
                      type="text"
                      name="secSiHsn"
                      class="mc-input mc-code"
                      mcGridCellNav
                      [(ngModel)]="stockItemHsn"
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="sec-si-gst">GST Rate (%)</label>
                    <input
                      id="sec-si-gst"
                      type="text"
                      name="secSiGst"
                      class="mc-input mc-amount"
                      mcGridCellNav
                      [(ngModel)]="stockItemGstRate"
                    />
                  </div>
                  <label class="mc-sec-toggle">
                    <input
                      type="checkbox"
                      name="secSiBatches"
                      [(ngModel)]="stockItemBatches"
                    />
                    <span>Maintain in batches</span>
                  </label>
                </div>
              }
            }
          </div>

          <div class="mc-modal-footer">
            <span class="mc-sec-footer-hint">
              Enter = Next Field &bull; <mc-code-badge code="Ctrl+A" /> = Accept &amp; Return to Calling Field
            </span>
            <div class="mc-sec-footer-btns">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="sec-master-cancel-btn"
                (click)="modalService.cancelActiveSession()"
              >
                <mc-icon name="close" [size]="16" />
                <span>Cancel</span>
                @if (actionHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button
                id="sec-master-accept"
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="sec-master-accept-btn"
                [disabled]="saving() || loadingAlter() || companyContext.quarantined()"
                (click)="saveActiveSecondaryMaster()"
              >
                <mc-icon name="save-document" [size]="16" />
                <span>Save (<span class="mc-key-ctrl">A</span>)</span>
                @if (actionHint('ledger.save', 'S/s'); as sHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
                }
              </button>
            </div>
          </div>
        </form>
      </div>
    }
  `,
  styles: `
    .mc-secondary-modal-backdrop {
      z-index: var(--mc-z-palette);
      padding-top: 7vh;
    }

    .mc-secondary-modal-dialog {
      width: min(640px, 94vw);
    }

    .mc-secondary-header-title {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-secondary-esc-btn {
      background: rgba(255, 255, 255, 0.14);
      border: 1px solid rgba(255, 255, 255, 0.3);
      color: var(--mc-color-surface);
      border-radius: var(--mc-radius-xs);
      padding: 0.1rem 0.45rem;
      font-size: var(--mc-font-size-xs);
      cursor: pointer;
    }

    .mc-secondary-body {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-sec-loading-hint {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      font-weight: 600;
    }

    .mc-secondary-error-banner {
      padding: var(--mc-space-2);
      background: var(--mc-color-danger-50);
      border-left: 3px solid var(--mc-color-danger-600);
    }

    .mc-sec-grid-2 {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-3);
    }

    .mc-sec-grid-3 {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: var(--mc-space-2);
    }

    @media (max-width: 720px) {
      .mc-sec-grid-2,
      .mc-sec-grid-3 {
        grid-template-columns: 1fr;
      }
    }

    .mc-sec-opbal-row {
      display: grid;
      grid-template-columns: 1fr 72px;
      gap: 6px;
    }

    .mc-side-select {
      font-weight: 700;
    }

    .mc-sec-subcard {
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-2);
    }

    .mc-sec-subtitle {
      font-size: var(--mc-font-size-xs);
      font-weight: 700;
      color: var(--mc-color-slate-700);
      text-transform: uppercase;
      letter-spacing: 0.03em;
    }

    .mc-sec-toggles {
      display: flex;
      flex-wrap: wrap;
      gap: var(--mc-space-4);
    }

    .mc-sec-toggle {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      font-weight: 500;
      cursor: pointer;
    }

    .mc-sec-footer-hint {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      display: inline-flex;
      align-items: center;
      gap: 4px;
    }

    .mc-sec-footer-btns {
      display: flex;
      gap: var(--mc-space-2);
    }
  `,
})
export class SecondaryMasterModalComponent {
  readonly modalService = inject(SecondaryMasterModalService);
  readonly coaStore = inject(ChartOfAccountsStore);
  readonly inventoryStore = inject(InventoryStore);
  readonly companyContext = inject(CompanyContextStore);
  readonly navStack = inject(NavigationStackStore);

  private readonly accountingApi = inject(AccountingMastersService);
  private readonly inventoryApi = inject(InventoryService);
  private readonly statutoryService = inject(StatutoryService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  private readonly primaryInputRef = viewChild<ElementRef<HTMLInputElement>>('primaryInput');

  readonly states = INDIAN_GST_STATES;
  readonly deducteeTypes = TDS_DEDUCTEE_TYPES;
  readonly uqcOptions = GST_UQC_OPTIONS;
  readonly costingMethods = STOCK_COSTING_METHOD_OPTIONS;
  readonly voucherBaseCategories = VOUCHER_BASE_CATEGORIES;

  readonly saving = signal<boolean>(false);
  readonly loadingAlter = signal<boolean>(false);
  readonly formError = signal<string | null>(null);
  readonly alterIsSystem = signal<boolean>(false);

  private alterVersionNo: number | undefined;
  private alterOriginalGroup: AccountGroup | null = null;
  private alterOriginalLedger: Ledger | null = null;
  private alterOriginalCostCategory: CostCategory | null = null;
  private alterOriginalCostCentre: CostCentre | null = null;
  private alterOriginalCurrency: CurrencyMaster | null = null;
  private alterOriginalVoucherType: VoucherTypeMaster | null = null;
  private alterOriginalUom: UomMaster | null = null;
  private alterOriginalGodown: GodownMaster | null = null;
  private alterOriginalStockGroup: StockGroupMaster | null = null;
  private alterOriginalStockCategory: StockCategoryMaster | null = null;
  private alterOriginalStockItem: StockItemMaster | null = null;

  // Group fields
  groupName = '';
  groupAlias = '';
  readonly groupParentId = signal<string | null>(null);
  groupNature: AccountNature = 'ASSETS';
  groupBehavesLikeSubledger = false;
  groupNetBalances = false;

  // Ledger fields
  ledgerName = '';
  ledgerAlias = '';
  readonly ledgerGroupId = signal<string | null>(null);
  ledgerOpeningBalance = '0.00';
  ledgerOpeningSide: BalanceSide = 'DR';
  ledgerBillWise = false;
  readonly ledgerStateCode = signal<string>('33');
  ledgerRegType: PartyRegistrationType = 'REGULAR';
  readonly ledgerGstin = signal<string>('');
  ledgerPan = '';
  ledgerDeducteeType = '';
  readonly ledgerTaxType = signal<LedgerTaxType>('GST');
  ledgerDutyHead: LedgerDutyHead = 'CGST';
  ledgerTdsNatureCode = '194J';

  // Cost Category fields
  costCategoryName = '';
  costCategoryAllocateRevenue = true;
  costCategoryAllocateNonRevenue = false;

  // Cost Centre fields
  costCentreName = '';
  costCentreAlias = '';
  readonly costCentreCategoryId = signal<string | null>(null);
  readonly costCentreParentId = signal<string | null>(null);

  // Currency fields
  currencyIsoCode = '';
  currencySymbol = '$';
  currencyFormalName = '';
  currencyDecimalPlaces = 2;

  // Voucher Type fields
  voucherTypeName = '';
  voucherTypeAbbreviation = '';
  voucherTypeCategory: VoucherBaseCategory = 'SALES';
  voucherTypeDefaultMode: VoucherEntryMode = 'ITEM_INVOICE';
  voucherTypeNumbering: VoucherNumberingMethod = 'AUTOMATIC_RETAIN_NUMBERS';
  voucherTypePreventDuplicates = true;
  voucherTypeUseEffectiveDates = false;
  voucherTypeAllowNarrationPerLedger = false;
  voucherTypeIsManufacturingJournal = false;

  // UOM fields
  uomType: UomType = 'SIMPLE';
  uomSymbol = '';
  uomFormalName = '';
  uomGstUqcCode = 'NOS';
  uomDecimalPlaces = 0;
  uomFirstId = '';
  uomConversionFactor = '10';
  uomSecondId = '';

  // Godown fields
  godownName = '';
  godownAlias = '';
  readonly godownParentId = signal<string | null>(null);

  // Stock Group fields
  stockGroupName = '';
  readonly stockGroupParentId = signal<string | null>(null);
  stockGroupAddQuantities = true;
  stockGroupHsn = '';
  stockGroupGstRate = '';

  // Stock Category fields
  stockCategoryName = '';
  stockCategoryAlias = '';
  readonly stockCategoryParentId = signal<string | null>(null);

  // Stock Item fields
  stockItemName = '';
  stockItemPartNo = '';
  stockItemCostingMethod: StockCostingMethod = 'AVG_COST';
  readonly stockItemGroupId = signal<string | null>(null);
  readonly stockItemBaseUomId = signal<string | null>(null);
  stockItemHsn = '';
  stockItemGstRate = '';
  stockItemBatches = false;

  private readonly hydratedSessionIds = new Set<string>();
  private modalHandle: ActiveModalContextHandle | null = null;
  private activeModalSessionId: string | null = null;

  readonly ledgerLineage = computed(() =>
    resolveGroupLineageFlags(this.ledgerGroupId(), this.coaStore.groups()),
  );

  readonly secGstinCheck = computed(() =>
    validateGstin(this.ledgerGstin(), this.ledgerStateCode()),
  );

  readonly tdsSectionOptions = computed(() => {
    const cid = this.companyContext.activeCompany()?.id;
    const live = this.statutoryService.cachedTdsNaturesFor(cid);
    if (live.length > 0) {
      return live
        .filter((n) => n.active !== false)
        .map((n) => ({
          section: n.sectionCode,
          name: `${n.name || n.description} (${n.sectionCode})`,
        }));
    }
    return TDS_NATURE_SECTIONS.map((s) => ({ section: s.section, name: s.name }));
  });

  readonly simpleUomsList = computed(() =>
    this.inventoryStore.uoms().filter((u) => u.uomType === 'SIMPLE'),
  );

  readonly availableSecParentGroupOptions = computed<readonly TypeaheadOption[]>(() => {
    const session = this.modalService.activeSession();
    const excludeId = session?.mode === 'ALTER' && session.kind === 'GROUP' ? session.entityId : null;
    if (!excludeId) {
      return this.coaStore.parentGroupTypeaheadOptions();
    }
    return this.coaStore.parentGroupTypeaheadOptions().filter((o) => o.id !== excludeId);
  });

  readonly availableSecParentCostCentreOptions = computed<readonly TypeaheadOption[]>(() => {
    const catId = this.costCentreCategoryId();
    const session = this.modalService.activeSession();
    const excludeId =
      session?.mode === 'ALTER' && session.kind === 'COST_CENTRE' ? session.entityId : null;
    const filtered = this.coaStore
      .costCentres()
      .filter((cc) => (!catId || cc.costCategoryId === catId) && cc.id !== excludeId)
      .map<TypeaheadOption>((cc) => ({
        id: cc.id,
        label: cc.name,
        secondaryLabel: cc.costCategoryName ?? 'Cost Centre',
        codeBadge: cc.aliasCode ?? undefined,
      }));
    return [{ id: '__PRIMARY__', label: 'Primary', secondaryLabel: 'Root Cost Centre' }, ...filtered];
  });

  readonly availableSecParentGodownOptions = computed<readonly TypeaheadOption[]>(() => {
    const session = this.modalService.activeSession();
    const excludeId = session?.mode === 'ALTER' && session.kind === 'GODOWN' ? session.entityId : null;
    if (!excludeId) {
      return this.inventoryStore.parentGodownOptions();
    }
    return this.inventoryStore.parentGodownOptions().filter((o) => o.id !== excludeId);
  });

  readonly availableSecParentStockGroupOptions = computed<readonly TypeaheadOption[]>(() => {
    const session = this.modalService.activeSession();
    const excludeId =
      session?.mode === 'ALTER' && session.kind === 'STOCK_GROUP' ? session.entityId : null;
    if (!excludeId) {
      return this.inventoryStore.parentStockGroupOptions();
    }
    return this.inventoryStore.parentStockGroupOptions().filter((o) => o.id !== excludeId);
  });

  readonly availableSecParentStockCategoryOptions = computed<readonly TypeaheadOption[]>(() => {
    const session = this.modalService.activeSession();
    const excludeId =
      session?.mode === 'ALTER' && session.kind === 'STOCK_CATEGORY' ? session.entityId : null;
    if (!excludeId) {
      return this.inventoryStore.parentStockCategoryOptions();
    }
    return this.inventoryStore.parentStockCategoryOptions().filter((o) => o.id !== excludeId);
  });

  actionHint(commandId: string, pairSpec: 'S/s' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'ledger.create',
      commandId,
      asciiPair(pairSpec),
    );
  }

  constructor() {
    const disposeAccept = this.shortcutRegistry.bindHandler(
      'screen.accept',
      'MODAL',
      () => {
        void this.saveActiveSecondaryMaster();
      },
      () => this.modalService.isOpen(),
    );
    this.destroyRef.onDestroy(() => {
      disposeAccept();
      this.releaseModalContext();
    });

    effect(() => {
      const session = this.modalService.activeSession();
      if (!session) {
        this.hydratedSessionIds.clear();
        this.releaseModalContext();
        return;
      }
      if (this.activeModalSessionId !== session.sessionId) {
        this.releaseModalContext();
        this.activeModalSessionId = session.sessionId;
        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'ledger.create',
              locale: 'en-GB',
              commandId: 'ledger.save',
              label: 'Save',
              letterPair: asciiPair('S/s'),
              enabledWhen: () =>
                !this.saving() && !this.loadingAlter() && !this.companyContext.quarantined(),
              permissionRef: 'master.create',
              effect:
                'Persist valid secondary master and return permitted selection to originating cell.',
              normalActivation: () => this.saveActiveSecondaryMaster(),
              iconSemanticId: 'mc.icon.save-document',
              stateTokenRole: 'action.primary',
              isMutation: true,
            },
            {
              contextId: 'ledger.create',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Cancel',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Discard unsaved secondary master form and return to originating cell.',
              normalActivation: () => this.modalService.cancelActiveSession(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
      }
      if (!this.hydratedSessionIds.has(session.sessionId)) {
        this.hydratedSessionIds.add(session.sessionId);
        this.formError.set(null);
        this.resetAlterState();
        if (session.mode === 'ALTER' && session.entityId) {
          void this.hydrateAlterSession(session);
        } else {
          this.hydrateCreateDefaults(session);
        }
      }

      queueMicrotask(() => {
        const el = this.primaryInputRef()?.nativeElement;
        if (el) {
          el.focus();
          el.select();
        }
      });
    });
  }

  private resetAlterState(): void {
    this.alterIsSystem.set(false);
    this.alterVersionNo = undefined;
    this.alterOriginalGroup = null;
    this.alterOriginalLedger = null;
    this.alterOriginalCostCategory = null;
    this.alterOriginalCostCentre = null;
    this.alterOriginalCurrency = null;
    this.alterOriginalVoucherType = null;
    this.alterOriginalUom = null;
    this.alterOriginalGodown = null;
    this.alterOriginalStockGroup = null;
    this.alterOriginalStockCategory = null;
    this.alterOriginalStockItem = null;
  }

  private releaseModalContext(): void {
    if (this.modalHandle) {
      this.modalHandle.close();
      this.modalHandle = null;
    }
    this.activeModalSessionId = null;
  }

  onSecGroupParentSelected(opt: TypeaheadOption): void {
    if (opt.id === '__PRIMARY__') {
      this.groupParentId.set(null);
      return;
    }
    this.groupParentId.set(opt.id);
    const parent = this.coaStore.groups().find((g) => g.id === opt.id);
    if (parent) {
      this.groupNature = parent.nature;
    }
  }

  onSecLedgerGroupSelected(opt: TypeaheadOption): void {
    this.ledgerGroupId.set(opt.id);
    const flags = resolveGroupLineageFlags(opt.id, this.coaStore.groups());
    this.ledgerOpeningSide = flags.defaultOpeningSide;
    this.ledgerBillWise = flags.isPartyGroup;
    if (flags.isDutiesAndTaxes) {
      this.ledgerTaxType.set('GST');
      this.ledgerDutyHead = 'CGST';
    }
  }

  onSecLedgerGstinChange(val: string): void {
    const clean = (val ?? '').toUpperCase();
    this.ledgerGstin.set(clean);
    if (clean.length >= 2) {
      const prefix = clean.slice(0, 2);
      if (INDIAN_GST_STATES.some((s) => s.code === prefix)) {
        this.ledgerStateCode.set(prefix);
      }
    }
  }

  onSecTaxTypeChange(nextType: LedgerTaxType): void {
    this.ledgerTaxType.set(nextType);
    if (nextType === 'GST') {
      this.ledgerDutyHead = 'CGST';
    } else if (nextType === 'TDS') {
      this.ledgerDutyHead = 'TDS_SEC';
      this.ensureLiveTdsNatures();
    } else if (nextType === 'TCS') {
      this.ledgerDutyHead = 'TCS_SEC';
      this.ensureLiveTdsNatures();
    } else {
      this.ledgerDutyHead = 'OTHERS';
    }
  }

  onSecCostCategorySelected(opt: TypeaheadOption): void {
    this.costCentreCategoryId.set(opt.id);
    const parentId = this.costCentreParentId();
    if (parentId) {
      const parent = this.coaStore.costCentres().find((c) => c.id === parentId);
      if (parent && parent.costCategoryId !== opt.id) {
        this.costCentreParentId.set(null);
      }
    }
  }

  openNestedGroupCreation(seedText: string): void {
    void this.modalService.open({
      kind: 'GROUP',
      initialName: seedText,
      defaultParentGroupId: this.ledgerGroupId(),
      onCreated: (created) => {
        this.onSecLedgerGroupSelected({ id: created.id, label: created.name });
      },
    });
  }

  openNestedGroupAlteration(opt: TypeaheadOption): void {
    if (opt.id === '__PRIMARY__') return;
    void this.modalService.openAlter('GROUP', opt.id, (saved) => {
      this.onSecLedgerGroupSelected({ id: saved.id, label: saved.name });
    });
  }

  openNestedCostCategoryCreation(seedText: string): void {
    void this.modalService.open({
      kind: 'COST_CATEGORY',
      initialName: seedText,
      onCreated: (created) => {
        this.costCentreCategoryId.set(created.id);
      },
    });
  }

  openNestedStockGroupCreation(seedText: string): void {
    void this.modalService.open({
      kind: 'STOCK_GROUP',
      initialName: seedText,
      onCreated: (created) => {
        this.stockItemGroupId.set(created.id);
      },
    });
  }

  openNestedStockGroupAlteration(opt: TypeaheadOption): void {
    if (opt.id === '__PRIMARY__') return;
    void this.modalService.openAlter('STOCK_GROUP', opt.id, (saved) => {
      this.stockItemGroupId.set(saved.id);
    });
  }

  openNestedUomCreation(seedText: string): void {
    void this.modalService.open({
      kind: 'UOM',
      initialName: seedText,
      onCreated: (created) => {
        this.stockItemBaseUomId.set(created.id);
      },
    });
  }

  openNestedUomAlteration(opt: TypeaheadOption): void {
    void this.modalService.openAlter('UOM', opt.id, (saved) => {
      this.stockItemBaseUomId.set(saved.id);
    });
  }

  private ensureLiveTdsNatures(): void {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid || this.statutoryService.cachedTdsNaturesFor(cid).length > 0) {
      return;
    }
    void this.statutoryService.listTdsNatures(cid).catch(() => undefined);
  }

  async saveActiveSecondaryMaster(): Promise<void> {
    const session = this.modalService.activeSession();
    if (!session || this.saving() || this.loadingAlter()) {
      return;
    }

    const isAlter = session.mode === 'ALTER' && Boolean(session.entityId);
    const entityId = session.entityId;

    this.formError.set(null);
    this.saving.set(true);

    try {
      switch (session.kind) {
        case 'GROUP': {
          const name = this.groupName.trim();
          if (!name) {
            this.formError.set('Group Name is required.');
            return;
          }
          const parent = this.groupParentId()
            ? this.coaStore.groups().find((g) => g.id === this.groupParentId())
            : undefined;
          const orig = this.alterOriginalGroup;
          const payload = {
            name,
            aliasCode: this.groupAlias.trim() || null,
            parentGroupId: this.groupParentId(),
            nature: parent ? parent.nature : this.groupNature,
            affectsGrossProfit: orig
              ? orig.affectsGrossProfit
              : parent
                ? parent.affectsGrossProfit
                : false,
            behavesLikeSubledger: this.groupBehavesLikeSubledger,
            netDebitCreditForReporting: this.groupNetBalances,
            usedForCalculation: orig?.usedForCalculation ?? false,
            methodToAllocatePurchase: orig?.methodToAllocatePurchase ?? ('NOT_APPLICABLE' as const),
            scheduleIiiLineCode: orig?.scheduleIiiLineCode ?? null,
            defaultGstRatePct: orig?.defaultGstRatePct ?? null,
            defaultHsnSacCode: orig?.defaultHsnSacCode ?? null,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.coaStore.updateGroup(entityId, payload, this.alterVersionNo)
              : await this.coaStore.createGroup(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'GROUP',
          });
          return;
        }

        case 'LEDGER': {
          const name = this.ledgerName.trim();
          const groupId = this.ledgerGroupId();
          if (!name) {
            this.formError.set('Ledger Name is required.');
            return;
          }
          if (!groupId) {
            this.formError.set('Select a valid Parent Group ("Under").');
            return;
          }
          const flags = this.ledgerLineage();
          const gstinClean = this.ledgerGstin().trim().toUpperCase();
          if (flags.isPartyGroup && gstinClean.length > 0) {
            const check = this.secGstinCheck();
            if (!check.valid) {
              this.formError.set(check.error ?? 'Invalid GSTIN');
              return;
            }
          }
          const stateInfo = INDIAN_GST_STATES.find((s) => s.code === this.ledgerStateCode());
          const orig = this.alterOriginalLedger;
          const panInput = this.ledgerPan.trim().toUpperCase();
          const panValue =
            panInput && !panInput.includes('*')
              ? panInput
              : gstinClean.length === 15
                ? gstinClean.slice(2, 12)
                : null;
          const payload = {
            name,
            aliasCode: this.ledgerAlias.trim() || null,
            groupId,
            openingBalance: this.ledgerOpeningBalance || '0.00',
            openingSide: this.ledgerOpeningSide,
            currencyCode:
              orig?.currencyCode ?? this.companyContext.activeCompany()?.baseCurrencyCode ?? 'INR',
            maintainBalancesBillByBill: flags.isPartyGroup
              ? this.ledgerBillWise
              : orig?.maintainBalancesBillByBill ?? false,
            defaultCreditPeriodDays: orig?.defaultCreditPeriodDays ?? null,
            checkCreditDaysDuringVoucher: orig?.checkCreditDaysDuringVoucher ?? false,
            creditLimit: orig?.creditLimit ?? null,
            inventoryValuesAffected: orig?.inventoryValuesAffected ?? flags.isSalesOrPurchase,
            costCentresApplicable: orig?.costCentresApplicable ?? false,
            taxType: flags.isDutiesAndTaxes ? this.ledgerTaxType() : orig?.taxType ?? 'NONE',
            dutyHead: flags.isDutiesAndTaxes ? this.ledgerDutyHead : orig?.dutyHead ?? null,
            gstApplicability:
              orig?.gstApplicability ?? (flags.isSalesOrPurchase ? 'APPLICABLE' : 'UNDEFINED'),
            gstSupplyType: orig?.gstSupplyType ?? (flags.isSalesOrPurchase ? 'GOODS' : null),
            hsnSacCode: orig?.hsnSacCode ?? null,
            gstRatePct: orig?.gstRatePct ?? null,
            cessRatePct: orig?.cessRatePct ?? null,
            appropriateFor: orig?.appropriateFor ?? 'NONE',
            appropriationBasis: orig?.appropriationBasis ?? null,
            roundingMethod: orig?.roundingMethod ?? 'NONE',
            roundingLimit: orig?.roundingLimit ?? null,
            partyRegistrationType: flags.isPartyGroup
              ? this.ledgerRegType
              : orig?.partyRegistrationType ?? 'UNKNOWN',
            gstin: flags.isPartyGroup ? gstinClean || null : orig?.gstin ?? null,
            countryCode:
              orig?.countryCode ?? this.companyContext.activeCompany()?.countryCode ?? 'IN',
            stateCode: flags.isPartyGroup ? this.ledgerStateCode() : orig?.stateCode ?? null,
            stateName: flags.isPartyGroup ? (stateInfo?.name ?? null) : orig?.stateName ?? null,
            pincode: orig?.pincode ?? null,
            mailingName: orig?.mailingName ?? name,
            mailingAddress: orig?.mailingAddress ?? null,
            pan: flags.isPartyGroup ? panValue : null,
            msmeRegistrationType: orig?.msmeRegistrationType ?? null,
            msmeUdyamNo: orig?.msmeUdyamNo ?? null,
            tdsApplicable:
              orig?.tdsApplicable ?? (flags.isDutiesAndTaxes && this.ledgerTaxType() === 'TDS'),
            tdsNatureCode:
              flags.isDutiesAndTaxes &&
              (this.ledgerTaxType() === 'TDS' || this.ledgerTaxType() === 'TCS')
                ? this.ledgerTdsNatureCode
                : orig?.tdsNatureCode ?? null,
            tdsDeducteeType: flags.isPartyGroup
              ? this.ledgerDeducteeType || null
              : orig?.tdsDeducteeType ?? null,
            lowerTdsApplicable: orig?.lowerTdsApplicable ?? false,
            lowerTdsCertificateNo: orig?.lowerTdsCertificateNo ?? null,
            lowerTdsRatePct: orig?.lowerTdsRatePct ?? null,
            lowerTdsValidFrom: orig?.lowerTdsValidFrom ?? null,
            lowerTdsValidTo: orig?.lowerTdsValidTo ?? null,
            // Preserve stored encrypted bank details by omitting bank fields on secondary alter
            bankAccountHolder: null,
            bankAccountNumber: null,
            bankIfscCode: null,
            bankName: null,
            bankBranch: null,
            upiId: null,
            active: orig?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.coaStore.updateLedger(entityId, payload, this.alterVersionNo)
              : await this.coaStore.createLedger(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'LEDGER',
          });
          return;
        }

        case 'COST_CATEGORY': {
          const name = this.costCategoryName.trim();
          if (!name) {
            this.formError.set('Cost Category Name is required.');
            return;
          }
          const payload = {
            name,
            allocateRevenueItems: this.costCategoryAllocateRevenue,
            allocateNonRevenueItems: this.costCategoryAllocateNonRevenue,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.coaStore.updateCostCategory(entityId, payload, this.alterVersionNo)
              : await this.coaStore.createCostCategory(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'COST_CATEGORY',
          });
          return;
        }

        case 'COST_CENTRE': {
          const name = this.costCentreName.trim();
          const categoryId = this.costCentreCategoryId();
          if (!name || !categoryId) {
            this.formError.set('Cost Centre Name and Cost Category are required.');
            return;
          }
          if (isAlter && entityId && this.costCentreParentId() === entityId) {
            this.formError.set('A Cost Centre cannot be its own parent.');
            return;
          }
          const payload = {
            costCategoryId: categoryId,
            parentCostCentreId: this.costCentreParentId(),
            name,
            aliasCode: this.costCentreAlias.trim() || null,
            active: this.alterOriginalCostCentre?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.coaStore.updateCostCentre(entityId, payload, this.alterVersionNo)
              : await this.coaStore.createCostCentre(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'COST_CENTRE',
          });
          return;
        }

        case 'CURRENCY': {
          const iso = this.currencyIsoCode.trim().toUpperCase();
          const formal = this.currencyFormalName.trim();
          if (iso.length !== 3 || !formal) {
            this.formError.set('3-letter ISO Code and Formal Name are required.');
            return;
          }
          const orig = this.alterOriginalCurrency;
          const payload = {
            isoCode: iso,
            symbol: this.currencySymbol.trim() || iso,
            formalName: formal,
            decimalPlaces: Math.min(6, Math.max(0, Math.trunc(this.currencyDecimalPlaces))),
            decimalSymbol: orig?.decimalSymbol ?? 'cents',
            showAmountInMillions: orig?.showAmountInMillions ?? false,
            suffixSymbolToAmount: orig?.suffixSymbolToAmount ?? false,
            addSpaceBetweenAmountAndSymbol: orig?.addSpaceBetweenAmountAndSymbol ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.coaStore.updateCurrency(entityId, payload, this.alterVersionNo)
              : await this.coaStore.createCurrency(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: `${saved.isoCode} — ${saved.formalName}`,
            kind: 'CURRENCY',
          });
          return;
        }

        case 'VOUCHER_TYPE': {
          const name = this.voucherTypeName.trim();
          if (!name) {
            this.formError.set('Voucher Type Name is required.');
            return;
          }
          const orig = this.alterOriginalVoucherType;
          const catMeta = VOUCHER_BASE_CATEGORIES.find((c) => c.code === this.voucherTypeCategory);
          const payload = {
            name,
            abbreviation: this.voucherTypeAbbreviation.trim() || name.slice(0, 6),
            baseCategory: this.voucherTypeCategory,
            parentVoucherTypeId: orig?.parentVoucherTypeId ?? null,
            postsAccountingEntries: orig?.postsAccountingEntries ?? catMeta?.postsAccounting ?? true,
            movesInventory: orig?.movesInventory ?? catMeta?.movesInventory ?? false,
            defaultEntryMode: this.voucherTypeDefaultMode,
            numberingMethod: this.voucherTypeNumbering,
            preventDuplicateNumbers: this.voucherTypePreventDuplicates,
            useEffectiveDates: this.voucherTypeUseEffectiveDates,
            allowZeroValuedTransactions: orig?.allowZeroValuedTransactions ?? false,
            makeOptionalByDefault: orig?.makeOptionalByDefault ?? false,
            allowNarrationPerLedger: this.voucherTypeAllowNarrationPerLedger,
            printAfterSave: orig?.printAfterSave ?? false,
            isManufacturingJournal: this.voucherTypeIsManufacturingJournal,
            approvalPolicy: orig?.approvalPolicy ?? ('SINGLE_STEP' as const),
            shortcutKey: orig?.shortcutKey ?? null,
            active: orig?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.coaStore.updateVoucherType(entityId, payload, this.alterVersionNo)
              : await this.coaStore.createVoucherType(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'VOUCHER_TYPE',
          });
          return;
        }

        case 'UOM': {
          const symbol = this.uomSymbol.trim();
          if (!symbol) {
            this.formError.set('Unit Symbol is required.');
            return;
          }
          if (this.uomType === 'COMPOUND') {
            if (!this.uomFirstId || !this.uomSecondId) {
              this.formError.set('Compound UOM requires First Unit and Second Unit.');
              return;
            }
            if (this.uomFirstId === this.uomSecondId) {
              this.formError.set('First Unit and Second Unit must be different.');
              return;
            }
          }
          const payload = {
            uomType: this.uomType,
            symbol,
            formalName: this.uomType === 'SIMPLE' ? this.uomFormalName.trim() || symbol : null,
            gstUqcCode: this.uomType === 'SIMPLE' ? this.uomGstUqcCode : null,
            decimalPlaces: Math.min(6, Math.max(0, Math.trunc(this.uomDecimalPlaces))),
            firstUomId: this.uomType === 'COMPOUND' ? this.uomFirstId : null,
            conversionFactor:
              this.uomType === 'COMPOUND' ? this.uomConversionFactor.trim() || '1' : null,
            secondUomId: this.uomType === 'COMPOUND' ? this.uomSecondId : null,
            active: this.alterOriginalUom?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.inventoryStore.updateUom(entityId, payload, this.alterVersionNo)
              : await this.inventoryStore.createUom(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.symbol,
            kind: 'UOM',
          });
          return;
        }

        case 'GODOWN': {
          const name = this.godownName.trim();
          if (!name) {
            this.formError.set('Godown Name is required.');
            return;
          }
          if (isAlter && entityId && this.godownParentId() === entityId) {
            this.formError.set('A Godown cannot be its own parent.');
            return;
          }
          const orig = this.alterOriginalGodown;
          const payload = {
            name,
            aliasCode: this.godownAlias.trim() || null,
            parentGodownId: this.godownParentId(),
            address: orig?.address ?? null,
            allowStorageOfMaterials: orig?.allowStorageOfMaterials ?? true,
            ourStockWithThirdParty: orig?.ourStockWithThirdParty ?? false,
            thirdPartyStockWithUs: orig?.thirdPartyStockWithUs ?? false,
            active: orig?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.inventoryStore.updateGodown(entityId, payload, this.alterVersionNo)
              : await this.inventoryStore.createGodown(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'GODOWN',
          });
          return;
        }

        case 'STOCK_GROUP': {
          const name = this.stockGroupName.trim();
          if (!name) {
            this.formError.set('Stock Group Name is required.');
            return;
          }
          if (isAlter && entityId && this.stockGroupParentId() === entityId) {
            this.formError.set('A Stock Group cannot be its own parent.');
            return;
          }
          const orig = this.alterOriginalStockGroup;
          const payload = {
            name,
            aliasCode: orig?.aliasCode ?? null,
            parentStockGroupId: this.stockGroupParentId(),
            shouldQuantitiesOfItemsBeAdded: this.stockGroupAddQuantities,
            hsnSacCode: this.stockGroupHsn.trim() || null,
            gstRatePct: this.stockGroupGstRate.trim() || null,
            active: orig?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.inventoryStore.updateStockGroup(entityId, payload, this.alterVersionNo)
              : await this.inventoryStore.createStockGroup(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'STOCK_GROUP',
          });
          return;
        }

        case 'STOCK_CATEGORY': {
          const name = this.stockCategoryName.trim();
          if (!name) {
            this.formError.set('Stock Category Name is required.');
            return;
          }
          if (isAlter && entityId && this.stockCategoryParentId() === entityId) {
            this.formError.set('A Stock Category cannot be its own parent.');
            return;
          }
          const orig = this.alterOriginalStockCategory;
          const payload = {
            name,
            aliasCode: this.stockCategoryAlias.trim() || null,
            parentStockCategoryId: this.stockCategoryParentId(),
            active: orig?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.inventoryStore.updateStockCategory(entityId, payload, this.alterVersionNo)
              : await this.inventoryStore.createStockCategory(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'STOCK_CATEGORY',
          });
          return;
        }

        case 'STOCK_ITEM': {
          const name = this.stockItemName.trim();
          const baseUomId = this.stockItemBaseUomId();
          if (!name) {
            this.formError.set('Stock Item Name is required.');
            return;
          }
          if (!baseUomId) {
            this.formError.set('Select or create (Alt+C) a Base Unit of Measure.');
            return;
          }
          const orig = this.alterOriginalStockItem;
          const payload = {
            name,
            aliasCode: orig?.aliasCode ?? null,
            partNo: this.stockItemPartNo.trim() || null,
            description: orig?.description ?? null,
            stockGroupId: this.stockItemGroupId(),
            stockCategoryId: orig?.stockCategoryId ?? null,
            baseUomId,
            alternateUomId: orig?.alternateUomId ?? null,
            conversionNumerator: orig?.conversionNumerator ?? null,
            conversionDenominator: orig?.conversionDenominator ?? null,
            maintainInBatches: this.stockItemBatches,
            trackDateOfMfg: orig?.trackDateOfMfg ?? false,
            useExpiryDates: orig?.useExpiryDates ?? false,
            costingMethod: this.stockItemCostingMethod,
            marketValuationMethod: orig?.marketValuationMethod ?? ('AVG_PRICE' as const),
            standardCost: orig?.standardCost ?? null,
            standardSellingPrice: orig?.standardSellingPrice ?? null,
            nrvUnitPrice: orig?.nrvUnitPrice ?? null,
            gstApplicability:
              this.stockItemGstRate.trim()
                ? ('APPLICABLE' as const)
                : normalizeStockItemGstApplicability(orig?.gstApplicability),
            gstSupplyType: orig?.gstSupplyType ?? ('GOODS' as const),
            hsnSacCode: this.stockItemHsn.trim() || null,
            gstRatePct: this.stockItemGstRate.trim() || null,
            cessRatePct: orig?.cessRatePct ?? null,
            cessPerUnit: orig?.cessPerUnit ?? null,
            isTobaccoMrpItem: orig?.isTobaccoMrpItem ?? false,
            mrpPerUnit: orig?.mrpPerUnit ?? null,
            defaultSalesLedgerId: orig?.defaultSalesLedgerId ?? null,
            defaultPurchaseLedgerId: orig?.defaultPurchaseLedgerId ?? null,
            openingQty: orig?.openingQty ?? undefined,
            openingRate: orig?.openingRate ?? undefined,
            openingValue: orig?.openingValue ?? undefined,
            openingGodownId: orig?.openingGodownId ?? null,
            openingBatchName: orig?.openingBatchName ?? null,
            openingMfgDate: orig?.openingMfgDate ?? null,
            openingExpiryDate: orig?.openingExpiryDate ?? null,
            active: orig?.active ?? true,
            versionNo: this.alterVersionNo,
          };
          const saved =
            isAlter && entityId
              ? await this.inventoryStore.updateStockItem(entityId, payload, this.alterVersionNo)
              : await this.inventoryStore.createStockItem(payload);
          this.modalService.completeActiveSession({
            id: saved.id,
            name: saved.name,
            kind: 'STOCK_ITEM',
          });
          return;
        }
      }
    } catch (err: unknown) {
      this.formError.set(
        extractApiErrorMessage(
          err,
          isAlter ? 'Failed to update secondary master.' : 'Failed to create secondary master.',
        ),
      );
    } finally {
      this.saving.set(false);
    }
  }

  private async hydrateAlterSession(session: SecondaryMasterSession): Promise<void> {
    const entityId = session.entityId;
    const cid = this.companyContext.activeCompany()?.id;
    if (!entityId) {
      this.hydrateCreateDefaults(session);
      return;
    }

    this.ensureStoreForKind(session.kind);
    // Hydrate immediately from store cache while fetching latest server version
    this.hydrateFromCacheForAlter(session.kind, entityId);

    if (!cid) {
      return;
    }

    this.loadingAlter.set(true);
    try {
      switch (session.kind) {
        case 'GROUP': {
          const fresh = await this.accountingApi.getAccountGroup(cid, entityId);
          this.applyGroupForAlter(fresh);
          break;
        }
        case 'LEDGER': {
          const fresh = await this.accountingApi.getLedger(cid, entityId);
          this.applyLedgerForAlter(fresh);
          break;
        }
        case 'COST_CATEGORY': {
          const fresh = await this.accountingApi.getCostCategory(cid, entityId);
          this.applyCostCategoryForAlter(fresh);
          break;
        }
        case 'COST_CENTRE': {
          const fresh = await this.accountingApi.getCostCentre(cid, entityId);
          this.applyCostCentreForAlter(fresh);
          break;
        }
        case 'CURRENCY': {
          const fresh = await this.accountingApi.getCurrency(cid, entityId);
          this.applyCurrencyForAlter(fresh);
          break;
        }
        case 'VOUCHER_TYPE': {
          const fresh = await this.accountingApi.getVoucherType(cid, entityId);
          this.applyVoucherTypeForAlter(fresh);
          break;
        }
        case 'UOM': {
          const fresh = await this.inventoryApi.getUom(cid, entityId);
          this.applyUomForAlter(fresh);
          break;
        }
        case 'GODOWN': {
          const fresh = await this.inventoryApi.getGodown(cid, entityId);
          this.applyGodownForAlter(fresh);
          break;
        }
        case 'STOCK_GROUP': {
          const fresh = await this.inventoryApi.getStockGroup(cid, entityId);
          this.applyStockGroupForAlter(fresh);
          break;
        }
        case 'STOCK_CATEGORY': {
          const fresh = await this.inventoryApi.getStockCategory(cid, entityId);
          this.applyStockCategoryForAlter(fresh);
          break;
        }
        case 'STOCK_ITEM': {
          const fresh = await this.inventoryApi.getStockItem(cid, entityId);
          this.applyStockItemForAlter(fresh);
          break;
        }
      }
    } catch {
      // Fallback to already-hydrated store cache if offline or cache-only unit test
    } finally {
      this.loadingAlter.set(false);
    }
  }

  private hydrateFromCacheForAlter(kind: SecondaryMasterKind, entityId: string): void {
    switch (kind) {
      case 'GROUP': {
        const g = this.coaStore.groups().find((item) => item.id === entityId);
        if (g) this.applyGroupForAlter(g);
        return;
      }
      case 'LEDGER': {
        const l = this.coaStore.ledgers().find((item) => item.id === entityId);
        if (l) this.applyLedgerForAlter(l);
        return;
      }
      case 'COST_CATEGORY': {
        const cc = this.coaStore.costCategories().find((item) => item.id === entityId);
        if (cc) this.applyCostCategoryForAlter(cc);
        return;
      }
      case 'COST_CENTRE': {
        const cc = this.coaStore.costCentres().find((item) => item.id === entityId);
        if (cc) this.applyCostCentreForAlter(cc);
        return;
      }
      case 'CURRENCY': {
        const cur = this.coaStore.currencies().find((item) => item.id === entityId);
        if (cur) this.applyCurrencyForAlter(cur);
        return;
      }
      case 'VOUCHER_TYPE': {
        const vt = this.coaStore.voucherTypes().find((item) => item.id === entityId);
        if (vt) this.applyVoucherTypeForAlter(vt);
        return;
      }
      case 'UOM': {
        const u = this.inventoryStore.uoms().find((item) => item.id === entityId);
        if (u) this.applyUomForAlter(u);
        return;
      }
      case 'GODOWN': {
        const gd = this.inventoryStore.godowns().find((item) => item.id === entityId);
        if (gd) this.applyGodownForAlter(gd);
        return;
      }
      case 'STOCK_GROUP': {
        const sg = this.inventoryStore.stockGroups().find((item) => item.id === entityId);
        if (sg) this.applyStockGroupForAlter(sg);
        return;
      }
      case 'STOCK_CATEGORY': {
        const sc = this.inventoryStore.stockCategories().find((item) => item.id === entityId);
        if (sc) this.applyStockCategoryForAlter(sc);
        return;
      }
      case 'STOCK_ITEM': {
        const si = this.inventoryStore.stockItems().find((item) => item.id === entityId);
        if (si) this.applyStockItemForAlter(si);
        return;
      }
    }
  }

  private applyGroupForAlter(g: AccountGroup): void {
    this.alterOriginalGroup = g;
    this.alterVersionNo = g.versionNo;
    this.alterIsSystem.set(Boolean(g.isSystemGroup));
    this.groupName = g.name;
    this.groupAlias = g.aliasCode ?? '';
    this.groupParentId.set(g.parentGroupId ?? null);
    this.groupNature = g.nature;
    this.groupBehavesLikeSubledger = Boolean(g.behavesLikeSubledger);
    this.groupNetBalances = Boolean(g.netDebitCreditForReporting);
  }

  private applyLedgerForAlter(l: Ledger): void {
    this.alterOriginalLedger = l;
    this.alterVersionNo = l.versionNo;
    this.alterIsSystem.set(Boolean(l.isSystemLedger));
    this.ledgerName = l.name;
    this.ledgerAlias = l.aliasCode ?? '';
    this.ledgerGroupId.set(l.groupId);
    this.ledgerOpeningBalance = l.openingBalance || '0.00';
    this.ledgerOpeningSide = l.openingSide;
    this.ledgerBillWise = Boolean(l.maintainBalancesBillByBill);
    this.ledgerStateCode.set(l.stateCode ?? this.companyContext.activeCompany()?.stateCode ?? '33');
    this.ledgerRegType = l.partyRegistrationType ?? 'REGULAR';
    this.ledgerGstin.set(l.gstin ?? '');
    this.ledgerPan = l.panPlainMasked ?? l.panMasked ?? '';
    this.ledgerDeducteeType = l.tdsDeducteeType ?? '';
    this.ledgerTaxType.set(l.taxType === 'NONE' ? 'GST' : l.taxType);
    this.ledgerDutyHead = l.dutyHead ?? 'CGST';
    this.ledgerTdsNatureCode = l.tdsNatureCode ?? '194J';
    if (l.taxType === 'TDS' || l.taxType === 'TCS') {
      this.ensureLiveTdsNatures();
    }
  }

  private applyCostCategoryForAlter(cc: CostCategory): void {
    this.alterOriginalCostCategory = cc;
    this.alterVersionNo = cc.versionNo;
    this.alterIsSystem.set(Boolean(cc.isPrimaryCategory));
    this.costCategoryName = cc.name;
    this.costCategoryAllocateRevenue = Boolean(cc.allocateRevenueItems);
    this.costCategoryAllocateNonRevenue = Boolean(cc.allocateNonRevenueItems);
  }

  private applyCostCentreForAlter(cc: CostCentre): void {
    this.alterOriginalCostCentre = cc;
    this.alterVersionNo = cc.versionNo;
    this.alterIsSystem.set(false);
    this.costCentreName = cc.name;
    this.costCentreAlias = cc.aliasCode ?? '';
    this.costCentreCategoryId.set(cc.costCategoryId);
    this.costCentreParentId.set(cc.parentCostCentreId ?? null);
  }

  private applyCurrencyForAlter(cur: CurrencyMaster): void {
    this.alterOriginalCurrency = cur;
    this.alterVersionNo = cur.versionNo;
    this.alterIsSystem.set(Boolean(cur.isBaseCurrency));
    this.currencyIsoCode = cur.isoCode;
    this.currencySymbol = cur.symbol;
    this.currencyFormalName = cur.formalName;
    this.currencyDecimalPlaces = cur.decimalPlaces;
  }

  private applyVoucherTypeForAlter(vt: VoucherTypeMaster): void {
    this.alterOriginalVoucherType = vt;
    this.alterVersionNo = vt.versionNo;
    this.alterIsSystem.set(Boolean(vt.isSystemVoucherType));
    this.voucherTypeName = vt.name;
    this.voucherTypeAbbreviation = vt.abbreviation;
    this.voucherTypeCategory = vt.baseCategory;
    this.voucherTypeDefaultMode = vt.defaultEntryMode;
    this.voucherTypeNumbering = vt.numberingMethod;
    this.voucherTypePreventDuplicates = Boolean(vt.preventDuplicateNumbers);
    this.voucherTypeUseEffectiveDates = Boolean(vt.useEffectiveDates);
    this.voucherTypeAllowNarrationPerLedger = Boolean(vt.allowNarrationPerLedger);
    this.voucherTypeIsManufacturingJournal = Boolean(vt.isManufacturingJournal);
  }

  private applyUomForAlter(u: UomMaster): void {
    this.alterOriginalUom = u;
    this.alterVersionNo = u.versionNo;
    this.alterIsSystem.set(false);
    this.uomType = u.uomType;
    this.uomSymbol = u.symbol;
    this.uomFormalName = u.formalName ?? '';
    this.uomGstUqcCode = u.gstUqcCode ?? 'NOS';
    this.uomDecimalPlaces = u.decimalPlaces;
    this.uomFirstId = u.firstUomId ?? '';
    this.uomConversionFactor = u.conversionFactor ?? '10';
    this.uomSecondId = u.secondUomId ?? '';
  }

  private applyGodownForAlter(gd: GodownMaster): void {
    this.alterOriginalGodown = gd;
    this.alterVersionNo = gd.versionNo;
    this.alterIsSystem.set(Boolean(gd.isSystemGodown));
    this.godownName = gd.name;
    this.godownAlias = gd.aliasCode ?? '';
    this.godownParentId.set(gd.parentGodownId ?? null);
  }

  private applyStockGroupForAlter(sg: StockGroupMaster): void {
    this.alterOriginalStockGroup = sg;
    this.alterVersionNo = sg.versionNo;
    this.alterIsSystem.set(false);
    this.stockGroupName = sg.name;
    this.stockGroupParentId.set(sg.parentStockGroupId ?? null);
    this.stockGroupAddQuantities = Boolean(sg.shouldQuantitiesOfItemsBeAdded);
    this.stockGroupHsn = sg.hsnSacCode ?? '';
    this.stockGroupGstRate = sg.gstRatePct ?? '';
  }

  private applyStockCategoryForAlter(sc: StockCategoryMaster): void {
    this.alterOriginalStockCategory = sc;
    this.alterVersionNo = sc.versionNo;
    this.alterIsSystem.set(false);
    this.stockCategoryName = sc.name;
    this.stockCategoryAlias = sc.aliasCode ?? '';
    this.stockCategoryParentId.set(sc.parentStockCategoryId ?? null);
  }

  private applyStockItemForAlter(si: StockItemMaster): void {
    this.alterOriginalStockItem = si;
    this.alterVersionNo = si.versionNo;
    this.alterIsSystem.set(false);
    this.stockItemName = si.name;
    this.stockItemPartNo = si.partNo ?? '';
    this.stockItemCostingMethod = si.costingMethod;
    this.stockItemGroupId.set(si.stockGroupId ?? null);
    this.stockItemBaseUomId.set(si.baseUomId);
    this.stockItemHsn = si.hsnSacCode ?? '';
    this.stockItemGstRate = si.gstRatePct ?? '';
    this.stockItemBatches = Boolean(si.maintainInBatches);
  }

  private ensureStoreForKind(kind: SecondaryMasterKind): void {
    if (
      kind === 'UOM' ||
      kind === 'GODOWN' ||
      kind === 'STOCK_GROUP' ||
      kind === 'STOCK_CATEGORY' ||
      kind === 'STOCK_ITEM'
    ) {
      void this.inventoryStore.ensureLoaded();
    } else {
      void this.coaStore.ensureAccountingMastersLoaded();
    }
  }

  private hydrateCreateDefaults(session: SecondaryMasterSession): void {
    const { kind, initialName } = session;
    this.ensureStoreForKind(kind);

    if (kind === 'GROUP') {
      this.groupName = initialName;
      this.groupAlias = '';
      this.groupParentId.set(session.defaultParentGroupId ?? null);
      this.groupNature = 'ASSETS';
      this.groupBehavesLikeSubledger = false;
      this.groupNetBalances = false;
      return;
    }

    if (kind === 'LEDGER') {
      this.ledgerName = initialName;
      this.ledgerAlias = '';
      const defaultGrp =
        session.defaultGroupId ??
        this.coaStore.groups().find((g) => g.name === 'Sundry Debtors')?.id ??
        this.coaStore.groups()[0]?.id ??
        null;
      this.ledgerGroupId.set(defaultGrp);
      const flags = resolveGroupLineageFlags(defaultGrp, this.coaStore.groups());
      this.ledgerOpeningBalance = '0.00';
      this.ledgerOpeningSide = flags.defaultOpeningSide;
      this.ledgerBillWise = flags.isPartyGroup;
      this.ledgerStateCode.set(this.companyContext.activeCompany()?.stateCode ?? '33');
      this.ledgerRegType = 'REGULAR';
      this.ledgerGstin.set('');
      this.ledgerPan = '';
      this.ledgerDeducteeType = '';
      this.ledgerTaxType.set('GST');
      this.ledgerDutyHead = 'CGST';
      return;
    }

    if (kind === 'COST_CATEGORY') {
      this.costCategoryName = initialName;
      this.costCategoryAllocateRevenue = true;
      this.costCategoryAllocateNonRevenue = false;
      return;
    }

    if (kind === 'COST_CENTRE') {
      if (this.coaStore.costCategories().length === 0) {
        void this.coaStore.loadCostCentresAndCategories();
      }
      this.costCentreName = initialName;
      this.costCentreAlias = '';
      this.costCentreCategoryId.set(
        session.defaultCostCategoryId ?? this.coaStore.costCategories()[0]?.id ?? null,
      );
      this.costCentreParentId.set(null);
      return;
    }

    if (kind === 'VOUCHER_TYPE') {
      this.voucherTypeName = initialName;
      this.voucherTypeAbbreviation = initialName.trim().slice(0, 6);
      this.voucherTypeCategory = 'SALES';
      this.voucherTypeDefaultMode = 'ITEM_INVOICE';
      this.voucherTypeNumbering = 'AUTOMATIC_RETAIN_NUMBERS';
      this.voucherTypePreventDuplicates = true;
      this.voucherTypeUseEffectiveDates = false;
      this.voucherTypeAllowNarrationPerLedger = false;
      this.voucherTypeIsManufacturingJournal = false;
      return;
    }

    if (kind === 'UOM') {
      const simples = this.simpleUomsList();
      this.uomType = 'SIMPLE';
      this.uomSymbol = initialName.trim() || 'NOS';
      this.uomFormalName = '';
      this.uomGstUqcCode = 'NOS';
      this.uomDecimalPlaces = 0;
      this.uomFirstId = simples[0]?.id ?? '';
      this.uomConversionFactor = '10';
      this.uomSecondId = simples[1]?.id ?? simples[0]?.id ?? '';
      return;
    }

    if (kind === 'GODOWN') {
      this.godownName = initialName;
      this.godownAlias = '';
      this.godownParentId.set(null);
      return;
    }

    if (kind === 'STOCK_GROUP') {
      this.stockGroupName = initialName;
      this.stockGroupParentId.set(null);
      this.stockGroupAddQuantities = true;
      this.stockGroupHsn = '';
      this.stockGroupGstRate = '';
      return;
    }

    if (kind === 'STOCK_CATEGORY') {
      this.stockCategoryName = initialName;
      this.stockCategoryAlias = '';
      this.stockCategoryParentId.set(null);
      return;
    }

    if (kind === 'STOCK_ITEM') {
      this.stockItemName = initialName;
      this.stockItemPartNo = '';
      this.stockItemCostingMethod = 'AVG_COST';
      this.stockItemGroupId.set(session.defaultStockGroupId ?? null);
      this.stockItemBaseUomId.set(
        session.defaultBaseUomId ?? this.inventoryStore.uoms()[0]?.id ?? null,
      );
      this.stockItemHsn = '';
      this.stockItemGstRate = '';
      this.stockItemBatches = false;
      return;
    }

    this.currencyIsoCode = initialName.trim().slice(0, 3).toUpperCase();
    this.currencySymbol = '$';
    this.currencyFormalName = '';
    this.currencyDecimalPlaces = 2;
  }
}
