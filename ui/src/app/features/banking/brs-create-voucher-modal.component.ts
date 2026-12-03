import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { ExactDecimal, RUPEE_SYMBOL } from '../../core/money/exact-decimal';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { AccountingMastersService } from '../masters/accounting-masters.service';
import { BalanceSide, LedgerTypeaheadItem } from '../masters/masters.models';
import { BillWisePopoverComponent } from '../vouchers/bill-wise-popover.component';
import { BillAllocationDto } from '../vouchers/vouchers.models';
import {
  BrsCounterpartyAllocationInput,
  BrsStatementLineDto,
  CreateVoucherFromBankLinesResponse,
} from './banking.models';
import { BankingService } from './banking.service';

export interface EditableBankVoucherAllocRow {
  readonly rowId: string;
  ledgerId: string;
  ledgerName: string;
  amount: string;
  lineNarration: string;
  billAllocations: readonly BillAllocationDto[];
}

@Component({
  selector: 'mc-brs-create-voucher-modal',
  standalone: true,
  imports: [
    FormsModule,
    IndianCurrencyPipe,
    CodeBadgeComponent,
    SemanticIconComponent,
    BillWisePopoverComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (isOpen()) {
      <div
        class="mc-modal-backdrop"
        role="dialog"
        aria-modal="true"
        aria-label="Create Voucher from Bank Statement Line(s)"
        data-testid="brs-create-voucher-modal"
        (keydown)="onDialogKeyDown($event)"
      >
        <form
          class="mc-modal-dialog brs-vch-dialog"
          data-mc-accept-ctrl-a="true"
          (ngSubmit)="submitVoucher()"
        >
          <div class="mc-modal-header">
            <span>
              Create {{ selectedLines().length > 1 ? 'Consolidated Multi-Entry' : 'Single' }}
              Bank Voucher ({{ selectedLines().length }} line{{ selectedLines().length === 1 ? '' : 's' }})
            </span>
            <button type="button" class="mc-btn" (click)="closeModal()">Esc</button>
          </div>

          <div class="mc-modal-body brs-vch-body">
            @if (errorMessage(); as err) {
              <div class="mc-status-banner mc-status-error" role="alert" data-testid="brs-vch-error">
                <mc-icon name="error" [size]="20" />
                <span>{{ err }}</span>
              </div>
            }

            <!-- Selected Bank Statement Lines Summary -->
            <div class="selected-lines-box">
              <div class="selected-lines-head">
                <strong>Selected Unmatched Bank Statement Line(s)</strong>
                <span class="mc-badge mc-badge-jade">
                  Consolidated Total:
                  <span class="mc-amount" data-testid="brs-vch-consolidated-total">
                    {{ consolidatedBankSummary().totalWire | mcIndianCurrency }}
                  </span>
                  ({{ consolidatedBankSummary().directionLabel }})
                </span>
              </div>
              <div class="selected-lines-chips">
                @for (line of selectedLines(); track line.id) {
                  <div class="stmt-chip">
                    <span>{{ line.valueDate }}</span>
                    @if (line.instrumentNo || line.utrReference) {
                      <mc-code-badge [code]="line.instrumentNo || line.utrReference || ''" />
                    }
                    <span class="stmt-chip-desc">{{ line.description }}</span>
                    <strong class="mc-amount">
                      {{ lineAmountWire(line) | mcIndianCurrency }}
                    </strong>
                  </div>
                }
              </div>
            </div>

            <!-- Voucher Header Fields -->
            <div class="three-inline">
              <label class="ctrl-grp">
                <span>Voucher Type</span>
                <select
                  name="vchType"
                  class="mc-select"
                  data-testid="brs-vch-type-select"
                  [(ngModel)]="voucherTypeName"
                >
                  <option value="Payment">Payment (Bank Cr / Party Dr)</option>
                  <option value="Receipt">Receipt (Bank Dr / Party Cr)</option>
                  <option value="Contra">Contra (Cash / Bank Transfer)</option>
                </select>
              </label>

              <label class="ctrl-grp">
                <span>Voucher Date</span>
                <input
                  type="date"
                  name="vchDate"
                  class="mc-input"
                  data-testid="brs-vch-date-input"
                  [(ngModel)]="voucherDate"
                  required
                />
              </label>

              <label class="ctrl-grp">
                <span>Bankers Date (Auto-Stamped)</span>
                <input
                  type="text"
                  class="mc-input mc-code"
                  [value]="latestStatementValueDate()"
                  readonly
                />
              </label>
            </div>

            <label class="ctrl-grp">
              <span>Narration</span>
              <input
                type="text"
                name="vchNarration"
                class="mc-input"
                data-testid="brs-vch-narration-input"
                [(ngModel)]="narration"
                placeholder="Auto-filled from bank statement descriptions & UTRs"
              />
            </label>

            <!-- Counterparty / Expense Allocations Grid -->
            <div class="alloc-head">
              <strong>Counterparty / Expense Allocations ({{ rows().length }})</strong>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="brs-vch-add-row-btn"
                (click)="addAllocationRow()"
              >
                + Add Allocation Line
              </button>
            </div>

            <table class="mc-table" data-testid="brs-vch-alloc-table">
              <thead>
                <tr>
                  <th>Ledger (Party / Expense / Cash)</th>
                  <th class="num-col">Amount</th>
                  <th>Bill-Wise Allocations</th>
                  <th>Line Narration</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                @for (row of rows(); track row.rowId; let idx = $index) {
                  <tr>
                    <td>
                      @if (availableLedgers().length > 0) {
                        <select
                          class="mc-select"
                          [name]="'allocLedger_' + row.rowId"
                          [attr.data-testid]="'brs-vch-ledger-' + idx"
                          [ngModel]="row.ledgerId"
                          (ngModelChange)="onRowLedgerChange(idx, $event)"
                        >
                          <option value="">-- Select Ledger --</option>
                          @for (ldg of availableLedgers(); track ldg.id) {
                            <option [value]="ldg.id">{{ ldg.name }} ({{ ldg.groupName }})</option>
                          }
                        </select>
                      } @else {
                        <input
                          type="text"
                          class="mc-input mc-code"
                          [name]="'allocLedgerId_' + row.rowId"
                          [attr.data-testid]="'brs-vch-ledger-input-' + idx"
                          [ngModel]="row.ledgerId"
                          (ngModelChange)="onRowLedgerChange(idx, $event)"
                          placeholder="Ledger UUID"
                        />
                      }
                    </td>
                    <td>
                      <input
                        type="text"
                        class="mc-input mc-amount"
                        [name]="'allocAmt_' + row.rowId"
                        [attr.data-testid]="'brs-vch-amount-' + idx"
                        [ngModel]="row.amount"
                        (ngModelChange)="onRowAmountChange(idx, $event)"
                        placeholder="0.00"
                      />
                    </td>
                    <td>
                      <button
                        type="button"
                        class="mc-btn mc-btn-secondary"
                        [attr.data-testid]="'brs-vch-billwise-btn-' + idx"
                        [disabled]="!row.ledgerId"
                        (click)="openBillWiseForRow(idx)"
                      >
                        @if (row.billAllocations.length > 0) {
                          <span>Bills ({{ row.billAllocations.length }})</span>
                        } @else {
                          <span>Bill-Wise Refs</span>
                        }
                      </button>
                    </td>
                    <td>
                      <input
                        type="text"
                        class="mc-input"
                        [name]="'allocNarr_' + row.rowId"
                        [ngModel]="row.lineNarration"
                        (ngModelChange)="onRowNarrationChange(idx, $event)"
                        placeholder="Optional remark"
                      />
                    </td>
                    <td>
                      @if (rows().length > 1) {
                        <button
                          type="button"
                          class="mc-btn"
                          (click)="removeAllocationRow(idx)"
                          aria-label="Remove allocation row"
                        >
                          &times;
                        </button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>

            <!-- ExactDecimal Balance Proof Footer -->
            <div class="balance-proof-strip" data-testid="brs-vch-balance-strip">
              <span>
                Allocated Sum:
                <strong class="mc-amount" data-testid="brs-vch-alloc-sum">
                  {{ allocationSummary().allocatedWire | mcIndianCurrency }}
                </strong>
              </span>
              <span>
                Remaining Diff:
                <strong
                  class="mc-amount"
                  data-testid="brs-vch-diff"
                  [class.diff-unbalanced]="!allocationSummary().isBalanced"
                >
                  {{ allocationSummary().diffAbsWire | mcIndianCurrency }}
                </strong>
              </span>
              @if (allocationSummary().isBalanced) {
                <span class="mc-badge mc-badge-jade">Balanced (0.00 Diff)</span>
              } @else {
                <span class="mc-badge mc-badge-warning">Allocation Must Match Bank Total</span>
              }
            </div>
          </div>

          <div class="mc-modal-footer">
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="brs-vch-cancel-btn"
              (click)="closeModal()"
            >
              <mc-icon name="close" [size]="16" />
              <span>Cancel</span>
              @if (modalActionHint('editor.close', 'C/c'); as cHint) {
                <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
              }
            </button>
            <button
              type="submit"
              class="mc-btn mc-btn-primary"
              data-testid="brs-vch-submit-btn"
              [disabled]="submitting() || !allocationSummary().isBalanced"
            >
              <mc-icon name="save-document" [size]="16" />
              <span>Post Voucher &amp; Stamp Bank Date (Ctrl+A)</span>
              @if (modalActionHint('banking.brsCreateVoucher', 'S/s'); as sHint) {
                <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
              }
            </button>
          </div>
        </form>
      </div>

      @if (billWiseRowIndex() !== null) {
        @let bwIdx = billWiseRowIndex()!;
        @if (rows()[bwIdx]; as targetRow) {
          <mc-bill-wise-popover
            [isOpen]="true"
            [companyId]="companyId()"
            [ledgerId]="targetRow.ledgerId"
            [ledgerName]="targetRow.ledgerName || targetRow.ledgerId"
            [targetAmount]="targetRow.amount || '0.00'"
            [targetSide]="counterpartySide()"
            [defaultMethod]="'AGST_REF'"
            [voucherDate]="voucherDate"
            [currencyScale]="2"
            [currencySymbol]="rupeeSymbol"
            [initialAllocations]="targetRow.billAllocations"
            (allocationsCommitted)="onBillWiseCommitted(bwIdx, $event)"
            (cancelled)="billWiseRowIndex.set(null)"
          />
        }
      }
    }
  `,
  styles: `
    .brs-vch-dialog {
      width: min(860px, 96vw);
    }

    .brs-vch-body {
      padding: 0.85rem 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.7rem;
      max-height: 76vh;
      overflow-y: auto;
    }

    .selected-lines-box {
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      background: #f6faf9;
      padding: 0.6rem 0.75rem;
      display: flex;
      flex-direction: column;
      gap: 0.45rem;
    }

    .selected-lines-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
      font-size: 0.8rem;
      color: #142f42;
    }

    .selected-lines-chips {
      display: flex;
      flex-direction: column;
      gap: 0.3rem;
    }

    .stmt-chip {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      font-size: 0.76rem;
      padding: 0.25rem 0.45rem;
      background: #ffffff;
      border: 1px solid #e2e8f0;
      border-radius: 4px;
    }

    .stmt-chip-desc {
      flex: 1;
      color: #334155;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    .three-inline {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
      gap: 0.55rem;
    }

    .ctrl-grp {
      display: flex;
      flex-direction: column;
      gap: 3px;
      font-size: 0.75rem;
      font-weight: 600;
      color: #334155;
    }

    .alloc-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      font-size: 0.82rem;
      color: #142f42;
    }

    .num-col {
      text-align: right;
    }

    .balance-proof-strip {
      display: flex;
      align-items: center;
      justify-content: space-between;
      flex-wrap: wrap;
      gap: 0.65rem;
      padding: 0.55rem 0.75rem;
      border-radius: 6px;
      background: #f6faf9;
      border: 1px solid #cbd5e1;
      font-size: 0.82rem;
    }

    .diff-unbalanced {
      color: #b91c1c;
    }
  `,
})
export class BrsCreateVoucherModalComponent {
  readonly isOpen = input.required<boolean>();
  readonly companyId = input.required<string>();
  readonly bankLedgerId = input.required<string>();
  readonly selectedLines = input.required<readonly BrsStatementLineDto[]>();

  readonly voucherCreated = output<CreateVoucherFromBankLinesResponse>();
  readonly closed = output<void>();

  private readonly bankingService = inject(BankingService);
  private readonly mastersService = inject(AccountingMastersService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly rupeeSymbol = RUPEE_SYMBOL;
  readonly availableLedgers = signal<readonly LedgerTypeaheadItem[]>([]);
  readonly rows = signal<readonly EditableBankVoucherAllocRow[]>([]);
  readonly billWiseRowIndex = signal<number | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly submitting = signal<boolean>(false);

  voucherTypeName: 'Payment' | 'Receipt' | 'Contra' = 'Payment';
  voucherDate = '';
  narration = '';

  private rowSeq = 1;
  private modalHandle: ActiveModalContextHandle | null = null;

  readonly consolidatedBankSummary = computed(() => {
    const lines = this.selectedLines();
    let withdrawals = ExactDecimal.zero(2);
    let deposits = ExactDecimal.zero(2);
    for (const line of lines) {
      const w = ExactDecimal.tryParse(line.withdrawalAmount ?? line.debitAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
      const d = ExactDecimal.tryParse(line.depositAmount ?? line.creditAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
      withdrawals = withdrawals.add(w, 2);
      deposits = deposits.add(d, 2);
    }
    const isWithdrawal = withdrawals.unscaled >= deposits.unscaled;
    const total = isWithdrawal ? withdrawals : deposits;
    const hasMixed = withdrawals.unscaled > 0n && deposits.unscaled > 0n;
    return {
      total,
      totalWire: total.toWireString(2),
      isWithdrawal,
      hasMixed,
      directionLabel: hasMixed ? 'Mixed' : isWithdrawal ? 'Withdrawal / Payment' : 'Deposit / Receipt',
    };
  });

  readonly latestStatementValueDate = computed(() => {
    const dates = this.selectedLines()
      .map((l) => l.valueDate || l.txnDate || '')
      .filter((d) => d.length > 0)
      .sort();
    return dates.length > 0 ? dates[dates.length - 1] : '';
  });

  readonly counterpartySide = computed<BalanceSide>(() =>
    this.voucherTypeName === 'Receipt' ? 'CR' : 'DR',
  );

  readonly allocationSummary = computed(() => {
    const target = this.consolidatedBankSummary().total;
    let allocated = ExactDecimal.zero(2);
    for (const r of this.rows()) {
      const parsed = ExactDecimal.tryParse(r.amount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
      allocated = allocated.add(parsed, 2);
    }
    const diff = target.sub(allocated, 2);
    return {
      allocatedWire: allocated.toWireString(2),
      diffAbsWire: diff.abs().toWireString(2),
      isBalanced: target.unscaled > 0n && diff.unscaled === 0n && this.rows().every((r) => r.ledgerId.trim().length > 0),
    };
  });

  constructor() {
    effect(() => {
      if (this.isOpen()) {
        this.errorMessage.set(null);
        this.billWiseRowIndex.set(null);
        const summary = this.consolidatedBankSummary();
        this.voucherTypeName = summary.isWithdrawal ? 'Payment' : 'Receipt';
        this.voucherDate = this.latestStatementValueDate() || new Date().toISOString().slice(0, 10);
        const descriptions = this.selectedLines()
          .map((l) => [l.description, l.utrReference || l.instrumentNo].filter(Boolean).join(' '))
          .filter(Boolean);
        this.narration = descriptions.join(' | ').slice(0, 240);
        this.rows.set([
          {
            rowId: `brs-alloc-${this.rowSeq++}`,
            ledgerId: '',
            ledgerName: '',
            amount: summary.totalWire,
            lineNarration: '',
            billAllocations: [],
          },
        ]);
        void this.loadCandidateLedgers();
        this.bindModalContext();
      } else {
        this.releaseModalContext();
      }
    });

    this.destroyRef.onDestroy(() => {
      this.releaseModalContext();
    });
  }

  modalActionHint(commandId: string, pairSpec: 'S/s' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'banking.brsCreateVoucher',
      commandId,
      asciiPair(pairSpec),
    );
  }

  lineAmountWire(line: BrsStatementLineDto): string {
    const w = ExactDecimal.tryParse(line.withdrawalAmount ?? line.debitAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    const d = ExactDecimal.tryParse(line.depositAmount ?? line.creditAmount, 2, 'HALF_UP') ?? ExactDecimal.zero(2);
    return (w.unscaled > 0n ? w : d).toWireString(2);
  }

  addAllocationRow(): void {
    const target = this.consolidatedBankSummary().total;
    let allocated = ExactDecimal.zero(2);
    for (const r of this.rows()) {
      allocated = allocated.add(ExactDecimal.tryParse(r.amount, 2, 'HALF_UP') ?? ExactDecimal.zero(2), 2);
    }
    const rem = target.sub(allocated, 2);
    const defaultAmt = rem.unscaled > 0n ? rem.toWireString(2) : '0.00';
    this.rows.set([
      ...this.rows(),
      {
        rowId: `brs-alloc-${this.rowSeq++}`,
        ledgerId: '',
        ledgerName: '',
        amount: defaultAmt,
        lineNarration: '',
        billAllocations: [],
      },
    ]);
  }

  removeAllocationRow(index: number): void {
    this.rows.set(this.rows().filter((_, i) => i !== index));
  }

  onRowLedgerChange(index: number, ledgerId: string): void {
    const matched = this.availableLedgers().find((l) => l.id === ledgerId);
    this.rows.set(
      this.rows().map((r, i) =>
        i === index
          ? { ...r, ledgerId, ledgerName: matched?.name ?? ledgerId, billAllocations: [] }
          : r,
      ),
    );
  }

  onRowAmountChange(index: number, amount: string): void {
    this.rows.set(this.rows().map((r, i) => (i === index ? { ...r, amount } : r)));
  }

  onRowNarrationChange(index: number, lineNarration: string): void {
    this.rows.set(this.rows().map((r, i) => (i === index ? { ...r, lineNarration } : r)));
  }

  openBillWiseForRow(index: number): void {
    if (!this.rows()[index]?.ledgerId) return;
    this.billWiseRowIndex.set(index);
  }

  onBillWiseCommitted(index: number, allocations: readonly BillAllocationDto[]): void {
    this.rows.set(
      this.rows().map((r, i) => (i === index ? { ...r, billAllocations: allocations } : r)),
    );
    this.billWiseRowIndex.set(null);
  }

  onDialogKeyDown(event: KeyboardEvent): void {
    if (this.billWiseRowIndex() !== null) {
      return;
    }
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      this.closeModal();
      return;
    }
    if (event.ctrlKey && !event.altKey && (event.key === 'a' || event.key === 'A')) {
      event.preventDefault();
      event.stopPropagation();
      void this.submitVoucher();
    }
  }

  async submitVoucher(): Promise<void> {
    if (this.submitting()) return;
    if (this.selectedLines().length === 0) {
      this.errorMessage.set('Select at least one unmatched bank statement line.');
      return;
    }
    if (this.consolidatedBankSummary().hasMixed && this.voucherTypeName !== 'Contra') {
      this.errorMessage.set(
        'Selected statement lines contain both withdrawals and deposits. Select same-direction lines or use Contra.',
      );
      return;
    }
    if (!this.allocationSummary().isBalanced) {
      this.errorMessage.set(
        `Counterparty allocations must equal the consolidated bank total (${this.consolidatedBankSummary().totalWire}) and every row must have a ledger selected.`,
      );
      return;
    }

    const allocations: BrsCounterpartyAllocationInput[] = this.rows().map((r) => ({
      ledgerId: r.ledgerId.trim(),
      amount: (ExactDecimal.tryParse(r.amount, 2, 'HALF_UP') ?? ExactDecimal.zero(2)).toWireString(2),
      lineNarration: r.lineNarration.trim() || null,
      billAllocations: r.billAllocations,
      costAllocations: [],
    }));

    this.submitting.set(true);
    this.errorMessage.set(null);
    try {
      const response = await this.bankingService.createVoucherFromBankLines(this.companyId(), {
        bankLedgerId: this.bankLedgerId(),
        statementLineIds: this.selectedLines().map((l) => l.id),
        voucherTypeName: this.voucherTypeName,
        voucherDate: this.voucherDate || null,
        narration: this.narration.trim() || null,
        allocations,
      });
      this.voucherCreated.emit(response);
      this.closeModal();
    } catch (err: unknown) {
      this.errorMessage.set(
        err instanceof Error ? err.message : 'Unable to create voucher from bank statement line(s).',
      );
    } finally {
      this.submitting.set(false);
    }
  }

  closeModal(): void {
    this.billWiseRowIndex.set(null);
    this.releaseModalContext();
    this.closed.emit();
  }

  private async loadCandidateLedgers(): Promise<void> {
    const cid = this.companyId();
    if (!cid) return;
    try {
      const list = await this.mastersService.searchLedgerTypeahead(cid, '', 'ALL');
      this.availableLedgers.set(list);
    } catch {
      this.availableLedgers.set([]);
    }
  }

  private bindModalContext(): void {
    this.releaseModalContext();
    this.modalHandle = this.shortcutRegistry.openModalContext(
      [
        {
          contextId: 'banking.brsCreateVoucher',
          locale: 'en-GB',
          commandId: 'banking.brsCreateVoucher',
          label: 'Post Voucher',
          letterPair: asciiPair('S/s'),
          permissionRef: 'voucher.create',
          effect: 'Post balanced double-entry voucher from selected bank statement lines and stamp bank date.',
          normalActivation: () => this.submitVoucher(),
          iconSemanticId: 'mc.icon.save-document',
          stateTokenRole: 'action.primary',
          isMutation: true,
        },
        {
          contextId: 'banking.brsCreateVoucher',
          locale: 'en-GB',
          commandId: 'editor.close',
          label: 'Cancel',
          letterPair: asciiPair('C/c'),
          permissionRef: 'authenticated',
          effect: 'Close create bank voucher modal.',
          normalActivation: () => this.closeModal(),
          iconSemanticId: 'mc.icon.close',
          stateTokenRole: 'action.secondary',
        },
      ],
      'en-GB',
    );
  }

  private releaseModalContext(): void {
    if (this.modalHandle) {
      this.modalHandle.close();
      this.modalHandle = null;
    }
  }
}
