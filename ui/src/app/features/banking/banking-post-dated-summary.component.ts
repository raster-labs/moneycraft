import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../core/keyboard/shortcut-command.registry';
import { IndianCurrencyPipe } from '../../core/money/indian-currency.pipe';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { LedgerTypeaheadItem } from '../masters/masters.models';
import { ReportsService } from '../reports/reports.service';
import {
  PostDatedStatusFilter,
  PostDatedSummaryDto,
  PostDatedVoucherRowDto,
} from './banking.models';
import { BankingService } from './banking.service';

@Component({
  selector: 'mc-banking-post-dated-summary',
  standalone: true,
  imports: [FormsModule, RouterLink, IndianCurrencyPipe, CodeBadgeComponent, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="pdc-wrap" data-testid="post-dated-summary-panel">
      <section class="mc-card toolbar-card">
        <div class="toolbar-controls">
          <label class="ctrl-grp">
            <span>Bank / Cash Ledger</span>
            <select
              class="mc-select"
              data-testid="pdc-ledger-select"
              [ngModel]="selectedLedgerId()"
              (ngModelChange)="onFilterChange($event, statusFilter())"
            >
              <option value="">All Bank &amp; Cash Ledgers</option>
              @for (bl of bankLedgers(); track bl.id) {
                <option [value]="bl.id">{{ bl.name }}</option>
              }
            </select>
          </label>

          <label class="ctrl-grp">
            <span>Maturity Status</span>
            <select
              class="mc-select"
              data-testid="pdc-status-select"
              [ngModel]="statusFilter()"
              (ngModelChange)="onFilterChange(selectedLedgerId(), $event)"
            >
              <option value="ALL">All Pending PDCs</option>
              <option value="DUE">Due &amp; Overdue</option>
              <option value="OVERDUE">Overdue for Regularization</option>
              <option value="DUE_TODAY">Due Today</option>
              <option value="FUTURE">Future Dated</option>
            </select>
          </label>

          <label class="ctrl-grp">
            <span>As Of Date</span>
            <input
              type="date"
              class="mc-input"
              [ngModel]="asOfDate()"
              (ngModelChange)="asOfDate.set($event)"
            />
          </label>

          <button type="button" class="mc-btn" data-testid="pdc-load-btn" (click)="loadSummary()">
            Refresh Summary
          </button>

          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="pdc-print-pdf-btn"
            (click)="printPdcPdf()"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print PDC Summary PDF (Ctrl+P)</span>
          </button>
        </div>
      </section>

      @if (summary(); as s) {
        <!-- Projected Bank Balance KPI Strip -->
        <section class="kpi-strip" data-testid="pdc-kpi-strip">
          <div class="mc-card kpi-card">
            <span class="kpi-label">Current Book Balance (Excl. PDC)</span>
            <strong class="mc-amount kpi-val" data-testid="pdc-current-book-bal">
              {{ s.currentBookBalance | mcIndianCurrency }}
            </strong>
          </div>
          <div class="mc-card kpi-card">
            <span class="kpi-label">Pending PDC Receipts (Dr)</span>
            <strong class="mc-amount kpi-val kpi-jade" data-testid="pdc-pending-dr">
              {{ s.pendingPdcDr | mcIndianCurrency }}
            </strong>
          </div>
          <div class="mc-card kpi-card">
            <span class="kpi-label">Pending PDC Payments (Cr)</span>
            <strong class="mc-amount kpi-val kpi-amber" data-testid="pdc-pending-cr">
              {{ s.pendingPdcCr | mcIndianCurrency }}
            </strong>
          </div>
          <div class="mc-card kpi-card kpi-projected">
            <span class="kpi-label">Projected Bank Balance (Incl. PDC)</span>
            <strong class="mc-amount kpi-val" data-testid="pdc-projected-bal">
              {{ s.projectedBalance | mcIndianCurrency }}
            </strong>
          </div>
        </section>

        @if (s.perLedgerSummaries.length > 0) {
          <section class="mc-card panel-card">
            <header class="panel-head">
              <h2>Per-Ledger Current vs Projected Balance ({{ s.perLedgerSummaries.length }})</h2>
            </header>
            <table class="mc-table" data-testid="pdc-per-ledger-table">
              <thead>
                <tr>
                  <th>Ledger</th>
                  <th>Group</th>
                  <th class="num-col">Current Books</th>
                  <th class="num-col">PDC Dr</th>
                  <th class="num-col">PDC Cr</th>
                  <th class="num-col">Projected Balance</th>
                  <th class="num-col">PDCs</th>
                </tr>
              </thead>
              <tbody>
                @for (pl of s.perLedgerSummaries; track pl.ledgerId) {
                  <tr>
                    <td><strong>{{ pl.ledgerName }}</strong></td>
                    <td>{{ pl.groupName }}</td>
                    <td class="mc-amount num-col">{{ pl.currentBookBalance | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ pl.pendingPdcDr | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col">{{ pl.pendingPdcCr | mcIndianCurrency }}</td>
                    <td class="mc-amount num-col"><strong>{{ pl.projectedBalance | mcIndianCurrency }}</strong></td>
                    <td class="mc-amount num-col">{{ pl.pdcCount }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </section>
        }

        <!-- Itemized PDC Register -->
        <section class="mc-card panel-card">
          <header class="panel-head">
            <h2>Post-Dated Vouchers Register ({{ s.vouchers.length }})</h2>
          </header>

          <table class="mc-table" data-testid="pdc-vouchers-table">
            <thead>
              <tr>
                <th>PDC Date / Maturity</th>
                <th>Voucher Type &amp; No</th>
                <th>Bank / Cash</th>
                <th>Party &amp; Instrument</th>
                <th class="num-col">Dr (Receipt)</th>
                <th class="num-col">Cr (Payment)</th>
                <th class="num-col">Running Projected</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              @for (vch of s.vouchers; track vch.voucherId) {
                <tr
                  [class.row-selected]="focusedVoucher()?.voucherId === vch.voucherId"
                  [attr.data-testid]="'pdc-row-' + vch.voucherId"
                  (click)="focusedVoucher.set(vch)"
                >
                  <td>
                    <div><strong>{{ vch.voucherDate }}</strong></div>
                    <span class="mc-badge" [class]="maturityBadgeClass(vch.maturityStatus)">
                      {{ vch.maturityStatus }}
                    </span>
                  </td>
                  <td>
                    <div>{{ vch.voucherTypeName }}</div>
                    <mc-code-badge [code]="vch.voucherNumber" />
                  </td>
                  <td>{{ vch.bankOrCashLedgerName }}</td>
                  <td>
                    <div>{{ vch.partyLedgerName }}</div>
                    @if (vch.instrumentNo) {
                      <mc-code-badge [code]="vch.instrumentNo" />
                    }
                  </td>
                  <td class="mc-amount num-col">{{ vch.debitAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">{{ vch.creditAmount | mcIndianCurrency }}</td>
                  <td class="mc-amount num-col">
                    <strong>{{ vch.runningProjectedBalance | mcIndianCurrency }}</strong>
                  </td>
                  <td>
                    <div class="action-btns">
                      <button
                        type="button"
                        class="mc-btn mc-btn-primary"
                        [attr.data-testid]="'pdc-regularize-btn-' + vch.voucherId"
                        (click)="$event.stopPropagation(); openRegularizeModal(vch)"
                      >
                        Regularize (Alt+R)
                      </button>
                      <a
                        class="mc-btn mc-btn-secondary"
                        [routerLink]="['/app/vouchers', vch.voucherId]"
                        (click)="$event.stopPropagation()"
                      >
                        Alter
                      </a>
                      <button
                        type="button"
                        class="mc-btn mc-btn-danger"
                        [attr.data-testid]="'pdc-cancel-btn-' + vch.voucherId"
                        (click)="$event.stopPropagation(); cancelPdc(vch)"
                      >
                        Cancel
                      </button>
                    </div>
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="8" class="empty-cell">
                    No post-dated vouchers pending regularization.
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </section>
      }

      <!-- Regularize PDC Confirmation Modal (banking.pdcRegularize) -->
      @if (regularizeTarget(); as target) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Regularize Post-Dated Voucher"
          data-testid="pdc-regularize-modal"
          (keydown.escape)="closeRegularizeModal()"
        >
          <form class="mc-modal-dialog reg-dialog" (ngSubmit)="confirmRegularize()">
            <div class="mc-modal-header">
              <span>Regularize Post-Dated Voucher &rarr; Normal Posted GL Entry</span>
              <button type="button" class="mc-btn" (click)="closeRegularizeModal()">Esc</button>
            </div>

            <div class="mc-modal-body form-pad">
              <div class="impact-box" data-testid="pdc-regularize-impact">
                <div>
                  <strong>{{ target.voucherTypeName }} #{{ target.voucherNumber }}</strong>
                  ({{ target.partyLedgerName }} &harr; {{ target.bankOrCashLedgerName }})
                </div>
                <div class="impact-amounts">
                  <span>GL Posting Impact:</span>
                  @if (target.debitAmount !== '0.00') {
                    <strong class="mc-amount">
                      Dr {{ target.bankOrCashLedgerName }} {{ target.debitAmount | mcIndianCurrency }} /
                      Cr {{ target.partyLedgerName }} {{ target.debitAmount | mcIndianCurrency }}
                    </strong>
                  } @else {
                    <strong class="mc-amount">
                      Dr {{ target.partyLedgerName }} {{ target.creditAmount | mcIndianCurrency }} /
                      Cr {{ target.bankOrCashLedgerName }} {{ target.creditAmount | mcIndianCurrency }}
                    </strong>
                  }
                </div>
                <div class="muted-small">
                  Clears <code>is_post_dated</code>, posts balanced GL entries into OPEN period,
                  promotes linked cheque leaf from POST_DATED to ISSUED, and makes entry available in BRS.
                </div>
              </div>

              <label class="ctrl-grp">
                <span>Effective Posting Date</span>
                <input
                  type="date"
                  name="regEffDate"
                  class="mc-input"
                  data-testid="pdc-reg-date-input"
                  [(ngModel)]="regularizeDate"
                  required
                />
              </label>

              <label class="ctrl-grp">
                <span>Narration Override (Optional)</span>
                <input
                  type="text"
                  name="regNarr"
                  class="mc-input"
                  data-testid="pdc-reg-narration-input"
                  [(ngModel)]="regularizeNarration"
                  placeholder="Optional regularization remark"
                />
              </label>
            </div>

            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="closeRegularizeModal()">
                <mc-icon name="close" [size]="16" />
                <span>Cancel</span>
                @if (regHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button
                type="submit"
                class="mc-btn mc-btn-primary"
                data-testid="pdc-reg-confirm-btn"
                [disabled]="regularizing()"
              >
                <mc-icon name="approve-shield" [size]="16" />
                <span>Regularize &amp; Post</span>
                @if (regHint('banking.pdcRegularize', 'R/r'); as rHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ rHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }
    </div>
  `,
  styles: `
    .pdc-wrap {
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

    .ctrl-grp {
      display: flex;
      flex-direction: column;
      gap: 3px;
      font-size: 0.74rem;
      font-weight: 600;
      color: #334155;
    }

    .kpi-strip {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 0.65rem;
    }

    .kpi-card {
      padding: 0.75rem 0.95rem;
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .kpi-projected {
      border: 2px solid #006d68;
      background: #f6faf9;
    }

    .kpi-label {
      font-size: 0.72rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.03em;
      color: #475569;
    }

    .kpi-val {
      font-size: 1.08rem;
      font-weight: 700;
      color: #142f42;
    }

    .kpi-jade {
      color: #006d68;
    }

    .kpi-amber {
      color: #b45309;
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

    .row-selected {
      background: #ecfdf5;
    }

    .action-btns {
      display: flex;
      flex-wrap: wrap;
      gap: 0.3rem;
    }

    .reg-dialog {
      width: min(560px, 94vw);
    }

    .form-pad {
      padding: 0.85rem 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.65rem;
    }

    .impact-box {
      padding: 0.65rem 0.8rem;
      background: #f6faf9;
      border: 1px solid #cbd5e1;
      border-radius: 6px;
      display: flex;
      flex-direction: column;
      gap: 0.35rem;
      font-size: 0.8rem;
    }

    .impact-amounts {
      display: flex;
      flex-direction: column;
      gap: 2px;
      color: #142f42;
    }

    .muted-small {
      font-size: 0.72rem;
      color: #64748b;
    }

    .empty-cell {
      padding: 1.4rem;
      text-align: center;
      color: #64748b;
    }
  `,
})
export class BankingPostDatedSummaryComponent implements OnInit {
  readonly bankLedgers = input<readonly LedgerTypeaheadItem[]>([]);
  readonly initialBankLedgerId = input<string>('');
  readonly statusFeedback = output<string>();

  private readonly companyContext = inject(CompanyContextStore);
  private readonly bankingService = inject(BankingService);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly selectedLedgerId = signal<string>('');
  readonly statusFilter = signal<PostDatedStatusFilter>('ALL');
  readonly asOfDate = signal<string>(this.companyContext.periodTo());
  readonly summary = signal<PostDatedSummaryDto | null>(null);
  readonly focusedVoucher = signal<PostDatedVoucherRowDto | null>(null);
  readonly regularizeTarget = signal<PostDatedVoucherRowDto | null>(null);
  readonly regularizing = signal<boolean>(false);

  regularizeDate = '';
  regularizeNarration = '';
  private modalHandle: ActiveModalContextHandle | null = null;

  ngOnInit(): void {
    this.selectedLedgerId.set(this.initialBankLedgerId() || '');

    const disposers = [
      this.shortcutRegistry.bindHandler('banking.pdcRegularize', 'PDC', () => {
        const target = this.focusedVoucher() ?? this.summary()?.vouchers[0] ?? null;
        if (target) {
          this.openRegularizeModal(target);
          return true;
        }
        return false;
      }),
      this.shortcutRegistry.bindHandler('banking.pdcCancel', 'PDC', () => {
        const target = this.focusedVoucher() ?? this.summary()?.vouchers[0] ?? null;
        if (target) {
          void this.cancelPdc(target);
          return true;
        }
        return false;
      }),
      this.shortcutRegistry.bindHandler('print.current', 'PDC', () => {
        void this.printPdcPdf();
        return true;
      }),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      this.releaseModalContext();
    });

    void this.loadSummary();
  }

  regHint(commandId: string, pairSpec: 'R/r' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'banking.pdcRegularize',
      commandId,
      asciiPair(pairSpec),
    );
  }

  maturityBadgeClass(status: string): string {
    if (status === 'OVERDUE' || status === 'OVERDUE_FOR_REGULARIZATION') {
      return 'mc-badge mc-badge-danger';
    }
    if (status === 'DUE_TODAY' || status === 'DUE') {
      return 'mc-badge mc-badge-warning';
    }
    return 'mc-badge mc-badge-slate';
  }

  onFilterChange(ledgerId: string, status: PostDatedStatusFilter): void {
    this.selectedLedgerId.set(ledgerId);
    this.statusFilter.set(status);
    void this.loadSummary();
  }

  async loadSummary(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    try {
      const data = await this.bankingService.getPostDatedSummary(cid, {
        ledgerId: this.selectedLedgerId() || null,
        asOfDate: this.asOfDate() || null,
        status: this.statusFilter(),
      });
      this.summary.set(data);
      this.focusedVoucher.set(data.vouchers[0] ?? null);
    } catch {
      this.summary.set(null);
    }
  }

  openRegularizeModal(row: PostDatedVoucherRowDto): void {
    this.focusedVoucher.set(row);
    this.regularizeTarget.set(row);
    this.regularizeDate = row.voucherDate || this.companyContext.workingDate();
    this.regularizeNarration = row.narration || '';
    this.releaseModalContext();
    this.modalHandle = this.shortcutRegistry.openModalContext(
      [
        {
          contextId: 'banking.pdcRegularize',
          locale: 'en-GB',
          commandId: 'banking.pdcRegularize',
          label: 'Regularize',
          letterPair: asciiPair('R/r'),
          permissionRef: 'voucher.post',
          effect: 'Convert post-dated voucher to normal posted GL voucher.',
          normalActivation: () => this.confirmRegularize(),
          iconSemanticId: 'mc.icon.approve-shield',
          stateTokenRole: 'action.primary',
          isMutation: true,
        },
        {
          contextId: 'banking.pdcRegularize',
          locale: 'en-GB',
          commandId: 'editor.close',
          label: 'Cancel',
          letterPair: asciiPair('C/c'),
          permissionRef: 'authenticated',
          effect: 'Cancel post-dated voucher regularization.',
          normalActivation: () => this.closeRegularizeModal(),
          iconSemanticId: 'mc.icon.close',
          stateTokenRole: 'action.secondary',
        },
      ],
      'en-GB',
    );
  }

  closeRegularizeModal(): void {
    this.regularizeTarget.set(null);
    this.releaseModalContext();
  }

  async confirmRegularize(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    const target = this.regularizeTarget();
    if (!cid || !target || this.regularizing()) return;
    this.regularizing.set(true);
    try {
      const res = await this.bankingService.regularizePostDatedVoucher(cid, target.voucherId, {
        effectivePostingDate: this.regularizeDate || null,
        narration: this.regularizeNarration.trim() || null,
      });
      this.closeRegularizeModal();
      this.statusFeedback.emit(
        `Regularized PDC #${res.voucherNumber} to normal POSTED voucher (Dr/Cr ₹ ${res.totalDebit}, ${res.updatedChequeLeafCount} cheque leaf updated).`,
      );
      await this.loadSummary();
    } finally {
      this.regularizing.set(false);
    }
  }

  async cancelPdc(row: PostDatedVoucherRowDto): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    await this.bankingService.cancelVoucher(cid, row.voucherId);
    this.statusFeedback.emit(`Cancelled Post-Dated Voucher #${row.voucherNumber}.`);
    await this.loadSummary();
  }

  alterPdc(row: PostDatedVoucherRowDto): void {
    void this.router.navigate(['/app/vouchers', row.voucherId]);
  }

  async printPdcPdf(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    await this.reportsService.printReportPdf(
      cid,
      'post-dated-summary',
      {
        ledgerId: this.selectedLedgerId() || null,
        asOfDate: this.asOfDate() || null,
        view: this.statusFilter(),
      },
      `PostDatedSummary_${this.asOfDate()}.pdf`,
    );
    this.statusFeedback.emit('Generated Post-Dated Summary PDF.');
  }

  private releaseModalContext(): void {
    if (this.modalHandle) {
      this.modalHandle.close();
      this.modalHandle = null;
    }
  }
}
