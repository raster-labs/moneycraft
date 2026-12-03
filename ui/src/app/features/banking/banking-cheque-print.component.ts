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
  ChequePendingPrintDto,
  ChequePrintConfigDto,
  UpsertChequePrintConfigRequest,
} from './banking.models';
import { BankingService } from './banking.service';

const DEFAULT_CTS2010_CONFIG: UpsertChequePrintConfigRequest = {
  templateCode: 'CTS_2010_STANDARD',
  widthMm: '203.00',
  heightMm: '93.00',
  crossAccountPayee: true,
  crossText: 'A/C PAYEE ONLY',
  printCompanyName: true,
  signatoryLabel: 'Authorised Signatory',
  payeeXMm: '24.00',
  payeeYMm: '26.00',
  dateXMm: '154.00',
  dateYMm: '11.00',
  dateBoxSpacingMm: '5.50',
  amountWordsXMm: '30.00',
  amountWordsYMm: '36.00',
  amountWordsLine2YMm: '44.00',
  amountFiguresXMm: '156.00',
  amountFiguresYMm: '40.00',
  fontSizePt: '10.00',
};

@Component({
  selector: 'mc-banking-cheque-print',
  standalone: true,
  imports: [FormsModule, IndianCurrencyPipe, CodeBadgeComponent, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="chq-print-wrap" data-testid="cheque-printing-panel">
      <section class="mc-card toolbar-card">
        <div class="toolbar-controls">
          <label class="ctrl-grp">
            <span>Bank Ledger</span>
            <select
              class="mc-select"
              data-testid="chq-print-bank-select"
              [ngModel]="selectedBankLedgerId()"
              (ngModelChange)="onBankChange($event)"
            >
              @for (bl of bankLedgers(); track bl.id) {
                <option [value]="bl.id">{{ bl.name }}</option>
              }
            </select>
          </label>

          <label class="ctrl-grp">
            <span>Print Queue Filter</span>
            <select
              class="mc-select"
              data-testid="chq-print-status-filter"
              [ngModel]="printStatusFilter()"
              (ngModelChange)="onStatusFilterChange($event)"
            >
              <option value="PENDING">Pending Print</option>
              <option value="PRINTED">Already Printed</option>
              <option value="ALL">All Cheque Vouchers</option>
            </select>
          </label>

          <label class="inline-chk">
            <input type="checkbox" [(ngModel)]="omitDate" data-testid="chq-omit-date-chk" />
            <span>Omit Cheque Date</span>
          </label>

          <label class="inline-chk">
            <input type="checkbox" [(ngModel)]="stampPrinted" data-testid="chq-stamp-printed-chk" />
            <span>Stamp Printed</span>
          </label>

          <button
            type="button"
            class="mc-btn mc-btn-secondary"
            data-testid="chq-open-config-btn"
            (click)="openConfigModal()"
          >
            Configure Dimensions (F12)
          </button>

          <button
            type="button"
            class="mc-btn mc-btn-primary"
            data-testid="chq-print-pdf-btn"
            [disabled]="selectedJournalIds().size === 0"
            (click)="printSelectedCheques()"
          >
            <mc-icon name="print" [size]="16" />
            <span>Print Cheque PDF (Ctrl+P) ({{ selectedJournalIds().size }})</span>
          </button>
        </div>
      </section>

      <div class="chq-split">
        <!-- Pending Cheque Print Queue -->
        <section class="mc-card panel-card">
          <header class="panel-head">
            <h2>Cheques for Printing ({{ cheques().length }})</h2>
            <button type="button" class="mc-btn" (click)="toggleSelectAll()">
              {{ allSelected() ? 'Clear Selection' : 'Select All (Ctrl+Space)' }}
            </button>
          </header>

          <table class="mc-table" data-testid="chq-pending-print-table">
            <thead>
              <tr>
                <th class="sel-col">Sel</th>
                <th>Cheque No</th>
                <th>Voucher / Date</th>
                <th>Payee / Favouring</th>
                <th class="num-col">Amount</th>
                <th>Print Status</th>
              </tr>
            </thead>
            <tbody>
              @for (chq of cheques(); track chq.journalId) {
                <tr
                  [class.row-selected]="selectedJournalIds().has(chq.journalId)"
                  (click)="previewCheque.set(chq)"
                >
                  <td>
                    <input
                      type="checkbox"
                      [attr.data-testid]="'chq-select-' + chq.journalId"
                      [checked]="selectedJournalIds().has(chq.journalId)"
                      (click)="$event.stopPropagation()"
                      (change)="toggleRowSelection(chq.journalId)"
                      aria-label="Select cheque for printing"
                    />
                  </td>
                  <td><mc-code-badge [code]="chq.chequeNumber" /></td>
                  <td>
                    <mc-code-badge [code]="chq.voucherNumber" />
                    <div class="muted-small">{{ chq.chequeDate || chq.voucherDate }}</div>
                  </td>
                  <td>
                    <strong>{{ chq.payeeName }}</strong>
                    <div class="muted-small">{{ chq.amountInWords }}</div>
                  </td>
                  <td class="mc-amount num-col">{{ chq.amount | mcIndianCurrency }}</td>
                  <td>
                    @if (chq.printed) {
                      <span class="mc-badge mc-badge-jade">Printed</span>
                    } @else {
                      <span class="mc-badge mc-badge-warning">Pending</span>
                    }
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="6" class="empty-cell">
                    No cheque vouchers matching the selected print status and bank ledger.
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </section>

        <!-- Live Scaled CTS-2010 A/c Payee Visual Preview -->
        <section class="mc-card panel-card">
          <header class="panel-head">
            <h2>CTS-2010 Cheque Layout Preview ({{ configDraft.templateCode }})</h2>
            <span class="mc-code">{{ configDraft.widthMm }}mm &times; {{ configDraft.heightMm }}mm</span>
          </header>

          <div class="preview-stage">
            <div class="cheque-leaf-canvas" data-testid="chq-visual-preview">
              @if (configDraft.crossAccountPayee) {
                <div class="ac-payee-crossing" data-testid="chq-ac-payee-crossing">
                  {{ configDraft.crossText || 'A/C PAYEE ONLY' }}
                </div>
              }
              <div class="chq-date-row">
                <span class="chq-date-label">DATE:</span>
                <span class="mc-code chq-date-digits">
                  {{ omitDate ? 'D D M M Y Y Y Y' : formattedChequeDateDigits() }}
                </span>
              </div>
              <div class="chq-payee-line">
                <span class="chq-caption">PAY</span>
                <strong>{{ activePreviewCheque().payeeName || 'Kaveri Industrial Supplies' }}</strong>
              </div>
              <div class="chq-words-line">
                <span class="chq-caption">RUPEES</span>
                <span>{{ activePreviewCheque().amountInWords || 'Rupees Twenty Five Thousand Only' }}</span>
              </div>
              <div class="chq-amount-box mc-amount">
                {{ (activePreviewCheque().amount || '25000.00') | mcIndianCurrency }}/-
              </div>
              <div class="chq-sign-block">
                @if (configDraft.printCompanyName) {
                  <div class="chq-co-name">For {{ companyName() }}</div>
                }
                <div class="chq-sig-label">{{ configDraft.signatoryLabel }}</div>
              </div>
            </div>
          </div>
        </section>
      </div>

      <!-- F12 Cheque Print Dimensions Config Modal (banking.chequePrintConfig) -->
      @if (configModalOpen()) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Configure CTS-2010 Cheque Dimensions"
          data-testid="chq-config-modal"
          (keydown.escape)="closeConfigModal()"
        >
          <form class="mc-modal-dialog chq-cfg-dialog" (ngSubmit)="savePrintConfig()">
            <div class="mc-modal-header">
              <span>Configure CTS-2010 Cheque Printing Dimensions (mm)</span>
              <button type="button" class="mc-btn" (click)="closeConfigModal()">Esc</button>
            </div>
            <div class="mc-modal-body form-pad">
              <div class="two-inline">
                <label class="ctrl-grp">
                  <span>Bank Template Preset</span>
                  <select
                    name="chqTemplate"
                    class="mc-select"
                    data-testid="chq-cfg-template-select"
                    [ngModel]="configDraft.templateCode"
                    (ngModelChange)="applyPreset($event)"
                  >
                    <option value="CTS_2010_STANDARD">CTS-2010 Standard (203 &times; 93 mm)</option>
                    <option value="HDFC_CTS_2010">HDFC Bank CTS-2010</option>
                    <option value="ICICI_CTS_2010">ICICI Bank CTS-2010</option>
                    <option value="SBI_CTS_2010">State Bank of India CTS-2010</option>
                    <option value="AXIS_CTS_2010">Axis Bank CTS-2010</option>
                    <option value="CUSTOM">Custom Geometry</option>
                  </select>
                </label>

                <label class="ctrl-grp">
                  <span>Crossing Text</span>
                  <input
                    type="text"
                    name="crossText"
                    class="mc-input"
                    data-testid="chq-cfg-cross-text"
                    [(ngModel)]="configDraft.crossText"
                  />
                </label>
              </div>

              <div class="three-inline">
                <label class="ctrl-grp">
                  <span>Width (mm)</span>
                  <input type="text" name="widthMm" class="mc-input mc-code" data-testid="chq-cfg-width" [(ngModel)]="configDraft.widthMm" required />
                </label>
                <label class="ctrl-grp">
                  <span>Height (mm)</span>
                  <input type="text" name="heightMm" class="mc-input mc-code" data-testid="chq-cfg-height" [(ngModel)]="configDraft.heightMm" required />
                </label>
                <label class="ctrl-grp">
                  <span>Font Size (pt)</span>
                  <input type="text" name="fontSizePt" class="mc-input mc-code" [(ngModel)]="configDraft.fontSizePt" required />
                </label>
              </div>

              <div class="three-inline">
                <label class="ctrl-grp">
                  <span>Payee X / Y (mm)</span>
                  <div class="pair-in">
                    <input type="text" name="payeeXMm" class="mc-input mc-code" [(ngModel)]="configDraft.payeeXMm" />
                    <input type="text" name="payeeYMm" class="mc-input mc-code" [(ngModel)]="configDraft.payeeYMm" />
                  </div>
                </label>
                <label class="ctrl-grp">
                  <span>Date X / Y / Box (mm)</span>
                  <div class="pair-in">
                    <input type="text" name="dateXMm" class="mc-input mc-code" [(ngModel)]="configDraft.dateXMm" />
                    <input type="text" name="dateYMm" class="mc-input mc-code" [(ngModel)]="configDraft.dateYMm" />
                  </div>
                </label>
                <label class="ctrl-grp">
                  <span>Amount Figures X / Y</span>
                  <div class="pair-in">
                    <input type="text" name="amtFigX" class="mc-input mc-code" [(ngModel)]="configDraft.amountFiguresXMm" />
                    <input type="text" name="amtFigY" class="mc-input mc-code" [(ngModel)]="configDraft.amountFiguresYMm" />
                  </div>
                </label>
              </div>

              <div class="two-inline">
                <label class="inline-chk">
                  <input type="checkbox" name="crossAp" [(ngModel)]="configDraft.crossAccountPayee" data-testid="chq-cfg-cross-chk" />
                  <span>Print Diagonal Parallel "A/C PAYEE ONLY" Crossing</span>
                </label>
                <label class="inline-chk">
                  <input type="checkbox" name="printCo" [(ngModel)]="configDraft.printCompanyName" />
                  <span>Print Company Name Above Signatory</span>
                </label>
              </div>

              <label class="ctrl-grp">
                <span>Signatory Label</span>
                <input type="text" name="sigLabel" class="mc-input" [(ngModel)]="configDraft.signatoryLabel" />
              </label>
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn mc-btn-secondary" (click)="closeConfigModal()">
                <span>Cancel</span>
                @if (configHint('editor.close', 'C/c'); as cHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ cHint }}]</span>
                }
              </button>
              <button type="submit" class="mc-btn mc-btn-primary" data-testid="chq-cfg-save-btn">
                <span>Save Dimensions</span>
                @if (configHint('banking.chequePrintConfig', 'S/s'); as sHint) {
                  <span class="mc-action-key-badge" aria-hidden="true">[{{ sHint }}]</span>
                }
              </button>
            </div>
          </form>
        </div>
      }
    </div>
  `,
  styles: `
    .chq-print-wrap {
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
      gap: 0.6rem;
    }

    .ctrl-grp {
      display: flex;
      flex-direction: column;
      gap: 3px;
      font-size: 0.74rem;
      font-weight: 600;
      color: #334155;
    }

    .inline-chk {
      display: inline-flex;
      align-items: center;
      gap: 0.35rem;
      font-size: 0.78rem;
      font-weight: 600;
      color: #142f42;
      padding-bottom: 0.35rem;
    }

    .chq-split {
      display: grid;
      grid-template-columns: 1.25fr 1fr;
      gap: 0.75rem;
    }

    @media (max-width: 1020px) {
      .chq-split {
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

    .row-selected {
      background: #ecfdf5;
    }

    .preview-stage {
      padding: 1rem;
      background: #f1f5f9;
      display: flex;
      justify-content: center;
    }

    .cheque-leaf-canvas {
      position: relative;
      width: 100%;
      max-width: 510px;
      min-height: 225px;
      background: #ffffff;
      border: 2px solid #142f42;
      border-radius: 6px;
      padding: 1rem 1.15rem;
      display: flex;
      flex-direction: column;
      gap: 0.75rem;
      overflow: hidden;
    }

    .ac-payee-crossing {
      position: absolute;
      top: 12px;
      left: -22px;
      transform: rotate(-28deg);
      border-top: 2px solid #142f42;
      border-bottom: 2px solid #142f42;
      padding: 2px 28px;
      font-size: 0.68rem;
      font-weight: 700;
      letter-spacing: 0.06em;
      color: #142f42;
      background: rgba(255, 255, 255, 0.92);
    }

    .chq-date-row {
      display: flex;
      justify-content: flex-end;
      align-items: center;
      gap: 0.4rem;
      font-size: 0.76rem;
    }

    .chq-date-digits {
      border: 1px solid #94a3b8;
      padding: 0.15rem 0.45rem;
      letter-spacing: 0.18em;
      font-weight: 600;
    }

    .chq-payee-line,
    .chq-words-line {
      display: flex;
      gap: 0.5rem;
      border-bottom: 1px dashed #cbd5e1;
      padding-bottom: 0.25rem;
      font-size: 0.82rem;
    }

    .chq-caption {
      font-size: 0.68rem;
      font-weight: 700;
      color: #64748b;
      min-width: 52px;
    }

    .chq-amount-box {
      align-self: flex-end;
      border: 1.5px solid #142f42;
      padding: 0.3rem 0.75rem;
      font-weight: 700;
      font-size: 0.95rem;
      background: #f6faf9;
    }

    .chq-sign-block {
      margin-top: auto;
      align-self: flex-end;
      text-align: right;
      font-size: 0.74rem;
    }

    .chq-co-name {
      font-weight: 700;
      color: #142f42;
    }

    .chq-sig-label {
      margin-top: 0.8rem;
      color: #475569;
    }

    .chq-cfg-dialog {
      width: min(640px, 95vw);
    }

    .form-pad {
      padding: 0.85rem 1rem;
      display: flex;
      flex-direction: column;
      gap: 0.65rem;
    }

    .two-inline {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.55rem;
    }

    .three-inline {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 0.5rem;
    }

    .pair-in {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.3rem;
    }

    .empty-cell {
      padding: 1.4rem;
      text-align: center;
      color: #64748b;
    }
  `,
})
export class BankingChequePrintComponent implements OnInit {
  readonly bankLedgers = input<readonly LedgerTypeaheadItem[]>([]);
  readonly initialBankLedgerId = input<string>('');
  readonly statusFeedback = output<string>();

  private readonly companyContext = inject(CompanyContextStore);
  private readonly bankingService = inject(BankingService);
  private readonly reportsService = inject(ReportsService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly destroyRef = inject(DestroyRef);

  readonly selectedBankLedgerId = signal<string>('');
  readonly printStatusFilter = signal<'PENDING' | 'PRINTED' | 'ALL'>('PENDING');
  readonly cheques = signal<readonly ChequePendingPrintDto[]>([]);
  readonly presets = signal<readonly ChequePrintConfigDto[]>([]);
  readonly selectedJournalIds = signal<ReadonlySet<string>>(new Set());
  readonly previewCheque = signal<ChequePendingPrintDto | null>(null);
  readonly configModalOpen = signal<boolean>(false);

  omitDate = false;
  stampPrinted = true;
  configDraft: {
    templateCode: string;
    widthMm: string;
    heightMm: string;
    crossAccountPayee: boolean;
    crossText: string;
    printCompanyName: boolean;
    signatoryLabel: string;
    payeeXMm: string;
    payeeYMm: string;
    dateXMm: string;
    dateYMm: string;
    dateBoxSpacingMm: string;
    amountWordsXMm: string;
    amountWordsYMm: string;
    amountWordsLine2YMm: string;
    amountFiguresXMm: string;
    amountFiguresYMm: string;
    fontSizePt: string;
  } = { ...DEFAULT_CTS2010_CONFIG };

  private modalHandle: ActiveModalContextHandle | null = null;

  readonly companyName = computed(
    () => this.companyContext.activeCompany()?.legalName ?? 'MoneyCraft Company',
  );

  readonly activePreviewCheque = computed<ChequePendingPrintDto>(() => {
    const selected = this.previewCheque();
    if (selected) return selected;
    const list = this.cheques();
    if (list.length > 0) return list[0];
    return {
      journalId: '',
      leafId: null,
      bankLedgerId: this.selectedBankLedgerId(),
      bankLedgerName: 'Bank Account',
      voucherNumber: 'PREVIEW',
      voucherDate: '2025-04-15',
      chequeNumber: '000001',
      chequeDate: '2025-04-15',
      payeeName: 'Kaveri Industrial Supplies',
      amount: '25000.00',
      amountInWords: 'Rupees Twenty Five Thousand Only',
      printed: false,
      printedAt: null,
      postDated: false,
      reconciliationStatus: 'UNRECONCILED',
    };
  });

  readonly allSelected = computed(() => {
    const list = this.cheques();
    return list.length > 0 && list.every((c) => this.selectedJournalIds().has(c.journalId));
  });

  readonly formattedChequeDateDigits = computed(() => {
    const raw = this.activePreviewCheque().chequeDate ?? this.activePreviewCheque().voucherDate ?? '2025-04-15';
    const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(raw);
    if (!m) return raw;
    return `${m[3]}${m[2]}${m[1]}`.split('').join(' ');
  });

  ngOnInit(): void {
    const initial = this.initialBankLedgerId() || this.bankLedgers()[0]?.id || '';
    this.selectedBankLedgerId.set(initial);

    const disposers = [
      this.shortcutRegistry.bindHandler('banking.chequePrintConfig', 'CHEQUE', () => {
        this.openConfigModal();
        return true;
      }),
      this.shortcutRegistry.bindHandler('screen.configure', 'CHEQUE', () => {
        this.openConfigModal();
        return true;
      }),
      this.shortcutRegistry.bindHandler('print.current', 'CHEQUE', () => {
        void this.printSelectedCheques();
        return true;
      }),
      this.shortcutRegistry.bindHandler('register.selectAllRows', 'CHEQUE', () => {
        this.toggleSelectAll();
        return true;
      }),
    ];

    this.destroyRef.onDestroy(() => {
      for (const d of disposers) d();
      this.releaseModalContext();
    });

    void this.loadAll();
  }

  configHint(commandId: string, pairSpec: 'S/s' | 'C/c'): string | null {
    return this.shortcutRegistry.effectiveActionHint(
      'banking.chequePrintConfig',
      commandId,
      asciiPair(pairSpec),
    );
  }

  onBankChange(bankId: string): void {
    this.selectedBankLedgerId.set(bankId);
    void this.loadAll();
  }

  onStatusFilterChange(next: 'PENDING' | 'PRINTED' | 'ALL'): void {
    this.printStatusFilter.set(next);
    void this.loadPendingQueue();
  }

  async loadAll(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    const bankId = this.selectedBankLedgerId();
    if (!cid) return;
    try {
      const [presets, pending] = await Promise.all([
        this.bankingService.listChequePrintPresets(cid).catch(() => []),
        this.bankingService.listPendingPrintCheques(cid, {
          bankLedgerId: bankId || null,
          printStatus: this.printStatusFilter(),
        }),
      ]);
      this.presets.set(presets);
      this.cheques.set(pending);
      if (pending.length > 0) {
        this.selectedJournalIds.set(new Set([pending[0].journalId]));
        this.previewCheque.set(pending[0]);
      } else {
        this.selectedJournalIds.set(new Set());
      }
      if (bankId) {
        const cfg = await this.bankingService.getChequePrintConfig(cid, bankId).catch(() => null);
        if (cfg) {
          this.hydrateConfigDraft(cfg);
        }
      }
    } catch {
      this.cheques.set([]);
    }
  }

  async loadPendingQueue(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    if (!cid) return;
    try {
      const pending = await this.bankingService.listPendingPrintCheques(cid, {
        bankLedgerId: this.selectedBankLedgerId() || null,
        printStatus: this.printStatusFilter(),
      });
      this.cheques.set(pending);
    } catch {
      this.cheques.set([]);
    }
  }

  toggleRowSelection(journalId: string): void {
    const next = new Set(this.selectedJournalIds());
    if (next.has(journalId)) {
      next.delete(journalId);
    } else {
      next.add(journalId);
    }
    this.selectedJournalIds.set(next);
  }

  toggleSelectAll(): void {
    if (this.allSelected()) {
      this.selectedJournalIds.set(new Set());
    } else {
      this.selectedJournalIds.set(new Set(this.cheques().map((c) => c.journalId)));
    }
  }

  openConfigModal(): void {
    this.configModalOpen.set(true);
    this.releaseModalContext();
    this.modalHandle = this.shortcutRegistry.openModalContext(
      [
        {
          contextId: 'banking.chequePrintConfig',
          locale: 'en-GB',
          commandId: 'banking.chequePrintConfig',
          label: 'Save Dimensions',
          letterPair: asciiPair('S/s'),
          permissionRef: 'voucher.create',
          effect: 'Save CTS-2010 cheque dimensions for selected bank ledger.',
          normalActivation: () => this.savePrintConfig(),
          iconSemanticId: 'mc.icon.save-document',
          stateTokenRole: 'action.primary',
          isMutation: true,
        },
        {
          contextId: 'banking.chequePrintConfig',
          locale: 'en-GB',
          commandId: 'editor.close',
          label: 'Cancel',
          letterPair: asciiPair('C/c'),
          permissionRef: 'authenticated',
          effect: 'Close cheque dimension configuration modal.',
          normalActivation: () => this.closeConfigModal(),
          iconSemanticId: 'mc.icon.close',
          stateTokenRole: 'action.secondary',
        },
      ],
      'en-GB',
    );
  }

  closeConfigModal(): void {
    this.configModalOpen.set(false);
    this.releaseModalContext();
  }

  applyPreset(templateCode: string): void {
    this.configDraft.templateCode = templateCode;
    const preset = this.presets().find((p) => p.templateCode === templateCode);
    if (preset) {
      this.hydrateConfigDraft(preset);
    }
  }

  async savePrintConfig(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    const bankId = this.selectedBankLedgerId();
    if (!cid || !bankId) return;
    const saved = await this.bankingService.upsertChequePrintConfig(cid, bankId, {
      ...this.configDraft,
    });
    this.hydrateConfigDraft(saved);
    this.closeConfigModal();
    this.statusFeedback.emit(
      `Saved CTS-2010 Cheque Print Configuration (${saved.templateCode}: ${saved.widthMm} x ${saved.heightMm} mm).`,
    );
  }

  async printSelectedCheques(): Promise<void> {
    const cid = this.companyContext.activeCompany()?.id;
    const bankId = this.selectedBankLedgerId();
    const journalIds = Array.from(this.selectedJournalIds());
    if (!cid || !bankId || journalIds.length === 0) return;

    const blob = await this.bankingService.printChequePdf(cid, {
      bankLedgerId: bankId,
      journalIds,
      omitDate: this.omitDate,
      stampPrinted: this.stampPrinted,
    });
    this.reportsService.triggerPdfPrintPreview(blob, `ChequePrint_${bankId}.pdf`);
    this.statusFeedback.emit(
      `Generated CTS-2010 A/c Payee Cheque PDF for ${journalIds.length} cheque(s).`,
    );
    await this.loadPendingQueue();
  }

  private hydrateConfigDraft(cfg: ChequePrintConfigDto): void {
    this.configDraft = {
      templateCode: cfg.templateCode || 'CTS_2010_STANDARD',
      widthMm: cfg.widthMm || '203.00',
      heightMm: cfg.heightMm || '93.00',
      crossAccountPayee: cfg.crossAccountPayee,
      crossText: cfg.crossText || 'A/C PAYEE ONLY',
      printCompanyName: cfg.printCompanyName,
      signatoryLabel: cfg.signatoryLabel || 'Authorised Signatory',
      payeeXMm: cfg.payeeXMm || '24.00',
      payeeYMm: cfg.payeeYMm || '26.00',
      dateXMm: cfg.dateXMm || '154.00',
      dateYMm: cfg.dateYMm || '11.00',
      dateBoxSpacingMm: cfg.dateBoxSpacingMm || '5.50',
      amountWordsXMm: cfg.amountWordsXMm || '30.00',
      amountWordsYMm: cfg.amountWordsYMm || '36.00',
      amountWordsLine2YMm: cfg.amountWordsLine2YMm || '44.00',
      amountFiguresXMm: cfg.amountFiguresXMm || '156.00',
      amountFiguresYMm: cfg.amountFiguresYMm || '40.00',
      fontSizePt: cfg.fontSizePt || '10.00',
    };
  }

  private releaseModalContext(): void {
    if (this.modalHandle) {
      this.modalHandle.close();
      this.modalHandle = null;
    }
  }
}
