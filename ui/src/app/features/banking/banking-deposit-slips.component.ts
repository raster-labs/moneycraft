import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { LedgerTypeaheadItem } from '../masters/masters.models';
import { ReportsService } from '../reports/reports.service';
import {
  CASH_DENOMINATION_SPECS,
  CashDenominationCounts,
  CashDepositSlipDto,
  DepositSlipListResponseDto,
  DepositSlipType,
  computeCashDenominationSubtotal,
  computeCashDenominationVariance,
} from './banking.models';
import { BankingService } from './banking.service';

@Component({
  selector: 'mc-banking-deposit-slips',
  standalone: true,
  imports: [FormsModule, IndianCurrencyPipe, CodeBadgeComponent, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="dep-wrap" data-testid="deposit-slips-panel">
      <section class="mc-card toolbar-card">
        <div class="toolbar-controls">
          <div class="mode-toggle" role="tablist" aria-label="Deposit Slip Mode">
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="slipType() === 'CHEQUE'"
              [attr.aria-selected]="slipType() === 'CHEQUE'"
              data-testid="dep-mode-cheque-btn"
              (click)="switchSlipType('CHEQUE')"
            >
              Cheque Deposit Slip (F6)
            </button>
            <button
              type="button"
              role="tab"
              class="mc-btn"
              [class.mc-btn-primary]="slipType() === 'CASH'"
              [attr.aria-selected]="slipType() === 'CASH'"
              data-testid="dep-mode-cash-btn"
              (click)="switchSlipType('CASH')"
            >
              Cash Deposit Slip (F7)
            </button>
          </div>

          <label class="ctrl-grp">
            <span>Bank Ledger</span>
            <select
              class="mc-select"
              data-testid="dep-bank-select"
              [ngModel]="selectedBankLedgerId()"
              (ngModelChange)="onBankChange($event)"
            >
              <option value="">All Bank Ledgers</option>
              @for (bl of bankLedgers(); track bl.id) {
                <option [value]="bl.id">{{ bl.name }}</option>
              }
            </select>
          </label>

          <label class="ctrl-grp">
            <span>From Date</span>
            <input
              type="date"
              class="mc-input"
              [ngModel]="fromDate()"
              (ngModelChange)="fromDate.set($event)"
            />
          </label>

          <label class="ctrl-grp">
            <span>To Date</span>
            <input
              type="date"
              class="mc-input"
              [ngModel]="toDate()"
              (ngModelChange)="toDate.set($event)"
            />
          </label>

          <button type="button" class="mc-btn" data-testid="dep-load-btn" (click)="loadSlips()">
            Load Slips
          </button>

          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="dep-print-pdf-btn"
            (click)="printDepositSlipPdf()"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print {{ slipType() === 'CASH' ? 'Cash' : 'Cheque' }} Slip PDF (Ctrl+P)</span>
          </button>
        </div>
      </section>

      @if (errorMessage(); as err) {
        <div class="mc-status-banner mc-status-error" role="alert" data-testid="dep-error-banner">
          <mc-icon name="error" [size]="20" />
          <span>{{ err }}</span>
        </div>
      }

      @if (slipType() === 'CHEQUE') {
        <section class="mc-card panel-card">
          <header class="panel-head">
            <h2>
              Cheque Deposit Slip Register ({{ response()?.chequeItems?.length ?? 0 }} instruments)
            </h2>
            <strong class="mc-amount" data-testid="dep-cheque-grand-total">
              Total: {{ (response()?.totalAmount ?? '0.00') | mcIndianCurrency }}
            </strong>
          </header>

          <table class="mc-table" data-testid="dep-cheque-table">
            <thead>
              <tr>
                <th class="sel-col">Sel</th>
                <th>Vch Date / No</th>
                <th>Received From (Party)</th>
                <th>Drawn On Bank</th>
                <th>Instrument No &amp; Date</th>
                <th class="num-col">Amount</th>
                <th>BRS Status</th>
              </tr>
            </thead>
            <tbody>
              @for (item of response()?.chequeItems ?? []; track item.bankAllocationId) {
                <tr [class.row-selected]="selectedChequeJournalIds().has(item.journalId)">
                  <td>
                    <input
                      type="checkbox"
                      [attr.data-testid]="'dep-chq-sel-' + item.journalId"
                      [checked]="selectedChequeJournalIds().has(item.journalId)"
                      (change)="toggleChequeSelection(item.journalId)"
                      aria-label="Select cheque for deposit slip"
                    />
                  </td>
                  <td>
                    <div>{{ item.voucherDate }}</div>
                    <mc-code-badge [code]="item.voucherNumber" />
                  </td>
                  <td>{{ item.partyName }}</td>
                  <td>{{ item.counterpartyBankName || '—' }}</td>
                  <td>
                    @if (item.instrumentNo) {
                      <mc-code-badge [code]="item.instrumentNo" />
                    } @else {
                      <span>{{ item.transactionType }}</span>
                    }
                    @if (item.instrumentDate) {
                      <div class="muted-small">{{ item.instrumentDate }}</div>
                    }
                  </td>
                  <td class="mc-amount num-col">{{ item.amount | mcIndianCurrency }}</td>
                  <td>
                    <span class="mc-badge mc-badge-slate">{{ item.reconciliationStatus }}</span>
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="7" class="empty-cell">
                    No inward cheque / DD deposit instruments found in this period.
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      } @else {
        <div class="dep-cash-split">
          <!-- Cash Deposit Vouchers List -->
          <section class="mc-card panel-card">
            <header class="panel-head">
              <h2>Cash Deposit Vouchers ({{ response()?.cashItems?.length ?? 0 }})</h2>
              <strong class="mc-amount">
                Total: {{ (response()?.totalAmount ?? '0.00') | mcIndianCurrency }}
              </strong>
            </header>

            <table class="mc-table" data-testid="dep-cash-table">
              <thead>
                <tr>
                  <th>Vch Date / No</th>
                  <th>Bank Ledger</th>
                  <th class="num-col">Voucher Cash</th>
                  <th class="num-col">Denom Total</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                @for (cash of response()?.cashItems ?? []; track cash.journalId) {
                  <tr
                    class="clickable-row"
                    [class.row-selected]="activeCashSlip()?.journalId === cash.journalId"
                    [attr.data-testid]="'dep-cash-row-' + cash.journalId"
                    (click)="selectCashSlip(cash)"
                  >
                    <td>
                      <div>{{ cash.voucherDate }}</div>
                      <mc-code-badge [code]="cash.voucherNumber" />
                    </td>
                    <td>{{ cash.bankLedgerName }}</td>
                    <td class="mc-amount num-col">{{ cash.voucherCashAmount | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ cash.totalAmount | mcIndianCurrency }}</td>
                    <td>
                      @if (cash.denominationsReconciled) {
                        <span class="mc-badge mc-badge-jade">Reconciled</span>
                      } @else {
                        <span class="mc-badge mc-badge-warning">Pending Denom</span>
                      }
                    </td>
                  </tr>
                } @empty {
                  <tr>
                    <td colspan="5" class="empty-cell">
                      No cash deposit Contra / Receipt vouchers found in this period.
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </section>

          <!-- ExactDecimal Cash Denomination Breakdown Editor -->
          <section class="mc-card panel-card" data-testid="dep-denom-editor">
            <header class="panel-head">
              <h2>
                Cash Denomination Breakdown
                @if (activeCashSlip(); as active) {
                  — <mc-code-badge [code]="active.voucherNumber" />
                }
              </h2>
              @if (activeCashSlip(); as active) {
                <strong class="mc-amount" data-testid="dep-denom-voucher-amt">
                  Target: {{ active.voucherCashAmount | mcIndianCurrency }}
                </strong>
              }
            </header>

            @if (activeCashSlip(); as active) {
              <form
                class="denom-form"
                data-mc-accept-ctrl-a="true"
                (ngSubmit)="saveCashDenominations()"
              >
                <div class="two-inline">
                  <label class="ctrl-grp">
                    <span>Deposit Date</span>
                    <input
                      type="date"
                      name="depDate"
                      class="mc-input"
                      [(ngModel)]="depositDate"
                    />
                  </label>
                  <label class="ctrl-grp">
                    <span>Bank Branch</span>
                    <input
                      type="text"
                      name="depBranch"
                      class="mc-input"
                      data-testid="dep-branch-input"
                      [(ngModel)]="bankBranch"
                      placeholder="Anna Salai Branch"
                    />
                  </label>
                </div>

                <table class="mc-table denom-table" data-testid="dep-denom-table">
                  <thead>
                    <tr>
                      <th>Denomination</th>
                      <th>Note / Coin Count</th>
                      <th class="num-col">Subtotal (ExactDecimal)</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (spec of denomSpecs; track spec.key) {
                      <tr>
                        <td class="mc-amount">{{ spec.label }}</td>
                        <td>
                          <input
                            type="number"
                            min="0"
                            step="1"
                            class="mc-input denom-count-input"
                            [name]="spec.key"
                            [attr.data-testid]="'denom-input-' + spec.key"
                            [ngModel]="denomCounts()[spec.key]"
                            (ngModelChange)="updateDenomCount(spec.key, $event)"
                            [attr.aria-label]="'Count of ' + spec.label + ' notes'"
                          />
                        </td>
                        <td
                          class="mc-amount num-col"
                          [attr.data-testid]="'denom-sub-' + spec.key"
                        >
                          {{ denomSubtotal(spec.faceValue, denomCounts()[spec.key]) | mcIndianCurrency }}
                        </td>
                      </tr>
                    }
                    <tr>
                      <td><strong>Loose Coins (₹)</strong></td>
                      <td>
                        <input
                          type="text"
                          name="coinsAmount"
                          class="mc-input mc-amount"
                          data-testid="denom-input-coinsAmount"
                          [ngModel]="denomCounts().coinsAmount"
                          (ngModelChange)="updateCoinsAmount($event)"
                          placeholder="0.00"
                        />
                      </td>
                      <td class="mc-amount num-col">
                        {{ denomCounts().coinsAmount | mcIndianCurrency }}
                      </td>
                    </tr>
                  </tbody>
                </table>

                <label class="ctrl-grp">
                  <span>Remarks</span>
                  <input
                    type="text"
                    name="depRemarks"
                    class="mc-input"
                    [(ngModel)]="remarks"
                    placeholder="Cash deposited by treasury clerk"
                  />
                </label>

                <div class="denom-summary-bar" data-testid="dep-denom-summary">
                  <div>
                    <span>Denomination Total: </span>
                    <strong class="mc-amount" data-testid="dep-denom-total">
                      {{ liveDenomEvaluation().totalAmount | mcIndianCurrency }}
                    </strong>
                  </div>
                  <div>
                    <span>Variance: </span>
                    <strong
                      class="mc-amount"
                      data-testid="dep-denom-variance"
                      [class.variance-err]="!liveDenomEvaluation().isReconciled"
                    >
                      {{ liveDenomEvaluation().varianceAmount | mcIndianCurrency }}
                    </strong>
                  </div>
                  @if (liveDenomEvaluation().isReconciled) {
                    <span class="mc-badge mc-badge-jade" data-testid="dep-denom-reconciled-badge">
                      Exact Match (0.00 Variance)
                    </span>
                  } @else {
                    <span class="mc-badge mc-badge-warning">Variance Must Be 0.00 to Save</span>
                  }
                </div>

                <div class="denom-actions">
                  <button
                    type="submit"
                    class="mc-btn mc-btn-primary"
                    data-testid="dep-save-denom-btn"
                    [disabled]="saving() || !liveDenomEvaluation().isReconciled"
                  >
                    <mc-icon name="save-document" [size]="16" />
                    <span>Save Denomination Breakdown (Ctrl+A)</span>
                  </button>
                </div>
              </form>
            } @else {
              <div class="empty-cell">
                Select a Cash Deposit voucher on the left to enter note/coin denominations.
              </div>
            }
          </section>
        </div>
      }
    </div>
  `,
  styles: `
    .dep-wrap {
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
    }

    .toolbar-card {
      padding: 0.75rem 1rem;
    }

    .toolbar-controls {
      display: flex;
      align-items: flex-end;
      flex-wrap: wrap;
      gap: 0.55rem;
    }

    .mode-toggle {
      display: inline-flex;
      gap: 0.3rem;
    }

    .ctrl-grp {
      display: flex;
      flex-direction: column;
      gap: 3px;
      font-size: 0.74rem;
      font-weight: 600;
      color: #334155;
    }

    .dep-cash-split {
      display: grid;
      grid-template-columns: 1fr 1.15fr;
      gap: 0.75rem;
    }

    @media (max-width: 1020px) {
      .dep-cash-split {
        grid-template-columns: 1fr;
      }
    }

    .panel-card {
      overflow: hidden;
    }

    .panel-head {
      padding: 0.6rem 0.95rem;
      background: #f6faf9;
      border-bottom: 1px solid #cbd5e1;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
    }

    .panel-head h2 {
      margin: 0;
      font-size: 0.9rem;
      font-weight: 700;
      color: #142f42;
    }

    .num-col {
      text-align: right;
    }

    .muted-small {
      font-size: 0.72rem;
      color: #64748b;
    }

    .clickable-row {
      cursor: pointer;
    }

    .row-selected {
      background: #ecfdf5;
    }

    .denom-form {
      padding: 0.75rem 0.95rem;
      display: flex;
      flex-direction: column;
      gap: 0.6rem;
    }

    .two-inline {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.55rem;
    }

    .denom-count-input {
      width: 100px;
      text-align: right;
    }

    .denom-summary-bar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 0.5rem;
      padding: 0.55rem 0.75rem;
      background: #f6faf9;
      border: 1.5px solid #142f42;
      border-radius: 6px;
      font-size: 0.82rem;
    }

    .variance-err {
      color: #b91c1c;
    }

    .denom-actions {
      display: flex;
      justify-content: flex-end;
    }

    .empty-cell {
      padding: 1.4rem;
      text-align: center;
      color: #64748b;
    }
  `,
})
export class BankingDepositSlipsComponent implements OnInit {
  readonly bankLedgers = input<readonly LedgerTypeaheadItem[]>([]);
  readonly initialBankLedgerId = input<string>('');
  readonly statusFeedback = output<string>();

  private readonly companyContext = inject(CompanyContextStore);
  private readonly bankingService = inject(BankingService);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly denomSpecs = CASH_DENOMINATION_SPECS;
  readonly slipType = signal<DepositSlipType>('CHEQUE');
  readonly selectedBankLedgerId = signal<string>('');
  readonly fromDate = signal<string>(this.companyContext.periodFrom());
  readonly toDate = signal<string>(this.companyContext.periodTo());

  readonly response = signal<DepositSlipListResponseDto | null>(null);
  readonly selectedChequeJournalIds = signal<ReadonlySet<string>>(new Set());
  readonly activeCashSlip = signal<CashDepositSlipDto | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly saving = signal<boolean>(false);

  readonly denomCounts = signal<CashDenominationCounts>({
    denom2000: 0,
    denom500: 0,
    denom200: 0,
    denom100: 0,
    denom50: 0,
    denom20: 0,
    denom10: 0,
    denom5: 0,
    denom2: 0,
    denom1: 0,
    coinsAmount: '0.00',
  });

  depositDate = '';
  bankBranch = '';
  remarks = '';

  readonly liveDenomEvaluation = computed(() => {
    const active = this.activeCashSlip();
    return computeCashDenominationVariance(active?.voucherCashAmount ?? '0.00', this.denomCounts());
  });

  ngOnInit(): void {
    this.selectedBankLedgerId.set(this.initialBankLedgerId() || '');

    const disposers = [
      this.shortcutRegistry.bindHandler('banking.depositSlipCheque', 'DEPOSIT_SLIP', () => {
        this.switchSlipType('CHEQUE');
        return true;
      }),
      this.shortcutRegistry.bindHandler('banking.depositSlipCash', 'DEPOSIT_SLIP', () => {
        this.switchSlipType('CASH');
        return true;
      }),
      this.shortcutRegistry.bindHandler('banking.depositSlipSaveDenom', 'DEPOSIT_SLIP', () => {
        if (this.slipType() === 'CASH' && this.activeCashSlip()) {
          void this.saveCashDenominations();
          return true;
        }
        return false;
      }),
      this.shortcutRegistry.bindHandler('print.current', 'DEPOSIT_SLIP', () => {
        void this.printDepositSlipPdf();
        return true;
      }),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
    });

    void this.loadSlips();
  }

  denomSubtotal(faceValue: bigint, count: number): string {
    return computeCashDenominationSubtotal(faceValue, count);
  }

  switchSlipType(type: DepositSlipType): void {
    this.slipType.set(type);
    this.errorMessage.set(null);
    void this.loadSlips();
  }

  onBankChange(bankId: string): void {
    this.selectedBankLedgerId.set(bankId);
    void this.loadSlips();
  }

  async loadSlips(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    this.errorMessage.set(null);
    try {
      const res = await this.bankingService.listDepositSlips(cid, {
        type: this.slipType(),
        bankLedgerId: this.selectedBankLedgerId() || null,
        fromDate: this.fromDate() || null,
        toDate: this.toDate() || null,
      });
      this.response.set(res);
      if (this.slipType() === 'CHEQUE') {
        this.selectedChequeJournalIds.set(new Set(res.chequeItems.map((i) => i.journalId)));
      } else if (res.cashItems.length > 0) {
        this.selectCashSlip(res.cashItems[0]);
      } else {
        this.activeCashSlip.set(null);
      }
    } catch {
      this.response.set(null);
    }
  }

  toggleChequeSelection(journalId: string): void {
    const next = new Set(this.selectedChequeJournalIds());
    if (next.has(journalId)) {
      next.delete(journalId);
    } else {
      next.add(journalId);
    }
    this.selectedChequeJournalIds.set(next);
  }

  selectCashSlip(slip: CashDepositSlipDto): void {
    this.activeCashSlip.set(slip);
    this.depositDate = slip.depositDate || slip.voucherDate;
    this.bankBranch = slip.bankBranch || '';
    this.remarks = slip.remarks || '';
    this.denomCounts.set({
      denom2000: slip.denom2000,
      denom500: slip.denom500,
      denom200: slip.denom200,
      denom100: slip.denom100,
      denom50: slip.denom50,
      denom20: slip.denom20,
      denom10: slip.denom10,
      denom5: slip.denom5,
      denom2: slip.denom2,
      denom1: slip.denom1,
      coinsAmount: slip.coinsAmount || '0.00',
    });
  }

  updateDenomCount(
    key: Exclude<keyof CashDenominationCounts, 'coinsAmount'>,
    rawVal: number | string,
  ): void {
    const parsed = typeof rawVal === 'number' ? rawVal : Number.parseInt(String(rawVal || 0), 10);
    const intVal = Number.isFinite(parsed) ? Math.trunc(parsed) : 0;
    this.denomCounts.set({
      ...this.denomCounts(),
      [key]: intVal,
    });
  }

  updateCoinsAmount(rawVal: string): void {
    this.denomCounts.set({
      ...this.denomCounts(),
      coinsAmount: rawVal,
    });
  }

  async saveCashDenominations(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    const active = this.activeCashSlip();
    if (!cid || !active) return;

    const evaluation = this.liveDenomEvaluation();
    if (evaluation.hasNegativeCount) {
      this.errorMessage.set('Denomination counts and coins cannot be negative.');
      return;
    }
    if (!evaluation.isReconciled) {
      this.errorMessage.set(
        `Denomination total (${evaluation.totalAmount}) does not match voucher cash amount (${active.voucherCashAmount}); variance: ${evaluation.varianceAmount}.`,
      );
      return;
    }

    this.saving.set(true);
    this.errorMessage.set(null);
    try {
      const saved = await this.bankingService.upsertCashDepositSlip(cid, active.journalId, {
        ...this.denomCounts(),
        bankLedgerId: active.bankLedgerId || this.selectedBankLedgerId() || null,
        depositDate: this.depositDate || null,
        bankBranch: this.bankBranch.trim() || null,
        remarks: this.remarks.trim() || null,
      });
      this.selectCashSlip(saved);
      const cur = this.response();
      if (cur) {
        this.response.set({
          ...cur,
          cashItems: cur.cashItems.map((c) => (c.journalId === saved.journalId ? saved : c)),
        });
      }
      this.statusFeedback.emit(
        `Saved Cash Deposit Slip denominations for voucher #${saved.voucherNumber} (₹ ${saved.totalAmount}, 0.00 variance).`,
      );
    } catch (err: unknown) {
      this.errorMessage.set(
        err instanceof Error ? err.message : 'Unable to save cash deposit slip denominations.',
      );
    } finally {
      this.saving.set(false);
    }
  }

  async printDepositSlipPdf(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    const slug = this.slipType() === 'CASH' ? 'cash-deposit-slip' : 'cheque-deposit-slip';
    const bankId = this.selectedBankLedgerId() || null;
    const journalIds =
      this.slipType() === 'CASH'
        ? this.activeCashSlip()
          ? [this.activeCashSlip()!.journalId]
          : undefined
        : this.selectedChequeJournalIds().size > 0
          ? Array.from(this.selectedChequeJournalIds())
          : undefined;

    await this.reportsService.printReportPdf(
      cid,
      slug,
      {
        slipType: this.slipType(),
        bankLedgerId: bankId,
        fromDate: this.fromDate() || null,
        toDate: this.toDate() || null,
        journalIds,
      },
      `${slug}_${this.toDate()}.pdf`,
    );
    this.statusFeedback.emit(
      `Generated ${this.slipType() === 'CASH' ? 'Cash' : 'Cheque'} Deposit Slip PDF.`,
    );
  }
}
