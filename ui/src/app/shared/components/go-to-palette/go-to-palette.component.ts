import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import { AuthStore } from '../../../core/auth/auth.store';
import {
  ActiveModalContextHandle,
  ShortcutCommandRegistry,
  asciiPair,
} from '../../../core/keyboard/shortcut-command.registry';
import { EditorDraftCoordinatorService } from '../../../state/editor-draft-coordinator.service';
import {
  MAX_NAVIGATION_STACK_DEPTH,
  NavigationStackStore,
} from '../../../state/navigation-stack.store';
import { SemanticIconComponent } from '../semantic-icon/semantic-icon.component';

export interface GoToDestination {
  readonly id: string;
  readonly group:
    | 'Quick Actions'
    | 'Financial Reports'
    | 'Registers & Books'
    | 'Statutory & Admin'
    | 'Data Exchange'
    | 'Extensions'
    | 'Admin & Security'
    | 'Data Operations';
  readonly title: string;
  readonly route: string;
  readonly params?: Readonly<Record<string, string>>;
  readonly keywords?: string;
  readonly superAdminOnly?: boolean;
}

export const GOTO_DESTINATIONS: readonly GoToDestination[] = [
  { id: 'act-gateway', group: 'Quick Actions', title: 'Gateway of MoneyCraft', route: '/app/gateway' },
  { id: 'act-companies', group: 'Quick Actions', title: 'Company Hub & Features (F3 / F11)', route: '/app/companies' },
  { id: 'act-create-master', group: 'Quick Actions', title: 'Create Master', route: '/app/masters', params: { mode: 'create' } },
  { id: 'act-alter-master', group: 'Quick Actions', title: 'Alter Master', route: '/app/masters', params: { mode: 'alter' } },
  { id: 'act-create-ledger', group: 'Quick Actions', title: 'Create / Alter Ledger', route: '/app/masters/ledgers', params: { mode: 'create' } },
  { id: 'act-create-group', group: 'Quick Actions', title: 'Create / Alter Account Group', route: '/app/masters/groups', params: { mode: 'create' } },
  { id: 'act-currencies', group: 'Quick Actions', title: 'Currencies & Forex Rates', route: '/app/masters/currencies' },
  { id: 'act-cost-centres', group: 'Quick Actions', title: 'Cost Categories & Cost Centres', route: '/app/masters/cost-centres' },
  { id: 'act-voucher-types', group: 'Quick Actions', title: 'Voucher Types (24 Categories)', route: '/app/masters/voucher-types' },
  { id: 'act-inv-items', group: 'Quick Actions', title: 'Stock Items & BOM', route: '/app/inventory/stock-items' },
  { id: 'act-inv-groups', group: 'Quick Actions', title: 'Stock Groups & Categories', route: '/app/inventory/stock-groups' },
  { id: 'act-inv-uoms', group: 'Quick Actions', title: 'Units of Measure (UOM)', route: '/app/inventory/uoms' },
  { id: 'act-inv-godowns', group: 'Quick Actions', title: 'Godowns / Warehouse Locations', route: '/app/inventory/godowns' },
  { id: 'act-inv-pricelists', group: 'Quick Actions', title: 'Price Lists & Quantity Tiers', route: '/app/inventory/price-lists' },
  { id: 'act-create-vch', group: 'Quick Actions', title: 'Create Voucher', route: '/app/vouchers/new' },
  { id: 'act-approvals', group: 'Quick Actions', title: 'Approval Queue (Four-Eyes)', route: '/app/approvals' },
  { id: 'reg-coa', group: 'Registers & Books', title: 'Chart of Accounts (28 Groups)', route: '/app/coa' },
  { id: 'reg-daybook', group: 'Registers & Books', title: 'Day Book', route: '/app/daybook' },
  { id: 'reg-vouchers', group: 'Registers & Books', title: 'Voucher Register', route: '/app/daybook' },
  { id: 'reg-banking-brs', group: 'Registers & Books', title: 'Banking / Auto-BRS Reconciliation', route: '/app/banking/brs' },
  { id: 'reg-banking-brs-summary', group: 'Registers & Books', title: 'Bank Reconciliation Summary (All Banks)', route: '/app/banking/brs', params: { view: 'summary' } },
  { id: 'reg-cheque-books', group: 'Registers & Books', title: 'Cheque Books & Leaf Register', route: '/app/banking/cheque-books' },
  { id: 'reg-cheque-register', group: 'Registers & Books', title: 'Cheque Register (7 Status Buckets)', route: '/app/banking/cheque-books', params: { view: 'register' } },
  { id: 'reg-cheque-printing', group: 'Registers & Books', title: 'Cheque Printing (A/c Payee PDF)', route: '/app/banking/cheque-printing' },
  { id: 'reg-deposit-slips', group: 'Registers & Books', title: 'Deposit Slips (Cash & Cheque)', route: '/app/banking/deposit-slips' },
  { id: 'reg-post-dated-summary', group: 'Registers & Books', title: 'Post-Dated Summary (Projected Balance)', route: '/app/banking/post-dated-summary' },
  { id: 'reg-ocr-queue', group: 'Registers & Books', title: 'OCR Document Staging Queue', route: '/app/banking/ocr-queue' },
  { id: 'rpt-bs', group: 'Financial Reports', title: 'Balance Sheet', route: '/app/reports/balance-sheet' },
  { id: 'rpt-pnl', group: 'Financial Reports', title: 'Profit & Loss A/c', route: '/app/reports/pnl' },
  { id: 'rpt-tb', group: 'Financial Reports', title: 'Trial Balance', route: '/app/reports/trial-balance' },
  { id: 'rpt-sch3', group: 'Financial Reports', title: 'Schedule III (MCA Division I / NCE)', route: '/app/reports/schedule-iii' },
  { id: 'rpt-ratios', group: 'Financial Reports', title: 'Ratio Analysis', route: '/app/reports/ratios' },
  { id: 'rpt-cashflow', group: 'Financial Reports', title: 'Cash Flow Statement', route: '/app/reports/cash-flow' },
  { id: 'rpt-fundsflow', group: 'Financial Reports', title: 'Funds Flow Statement', route: '/app/reports/funds-flow' },
  { id: 'rpt-cost-centres', group: 'Financial Reports', title: 'Cost Centres Report (Category / Break-up)', route: '/app/reports/cost-centres' },
  { id: 'rpt-bills-rec', group: 'Financial Reports', title: 'Bills Receivable (Ageing)', route: '/app/reports/bills-receivable' },
  { id: 'rpt-bills-pay', group: 'Financial Reports', title: 'Bills Payable (Ageing)', route: '/app/reports/bills-payable' },
  { id: 'rpt-ledger-outst', group: 'Financial Reports', title: 'Ledger Outstandings', route: '/app/reports/bills-receivable', params: { view: 'LEDGER' } },
  { id: 'rpt-group-outst', group: 'Financial Reports', title: 'Group Outstandings', route: '/app/reports/bills-receivable', params: { view: 'GROUP' } },
  { id: 'rpt-ledger-vouchers', group: 'Financial Reports', title: 'Ledger Vouchers (Monthly / Register)', route: '/app/reports/account-books', params: { bookType: 'LEDGER_VOUCHERS' } },
  { id: 'rpt-stock', group: 'Financial Reports', title: 'Stock Summary', route: '/app/reports/stock-summary' },
  { id: 'rpt-godown', group: 'Financial Reports', title: 'Godown / Location Summary', route: '/app/reports/godown-summary' },
  { id: 'rpt-stock-cat', group: 'Financial Reports', title: 'Stock Category Summary', route: '/app/reports/stock-category-summary' },
  { id: 'rpt-movement', group: 'Financial Reports', title: 'Movement Analysis (Group / Item / Party / Transfer)', route: '/app/reports/movement-analysis' },
  { id: 'rpt-batch-ageing', group: 'Financial Reports', title: 'Batch / Expiry Ageing', route: '/app/reports/batch-ageing' },
  { id: 'rpt-open-orders', group: 'Financial Reports', title: 'Open Sales & Purchase Orders', route: '/app/reports/open-orders' },
  { id: 'rpt-bills-pending-sales', group: 'Financial Reports', title: 'Sales Bills Pending', route: '/app/reports/bills-pending', params: { type: 'SALES_BILLS_TO_MAKE' } },
  { id: 'rpt-bills-pending-purchase', group: 'Financial Reports', title: 'Purchase Bills Pending', route: '/app/reports/bills-pending', params: { type: 'PURCHASE_BILLS_TO_RECEIVE' } },
  { id: 'rpt-stock-transfers-reg', group: 'Financial Reports', title: 'Stock Transfers Register', route: '/app/reports/inventory-registers', params: { type: 'STOCK_TRANSFERS' } },
  { id: 'rpt-physical-stock-reg', group: 'Financial Reports', title: 'Physical Stock Register', route: '/app/reports/inventory-registers', params: { type: 'PHYSICAL_STOCK' } },
  { id: 'rpt-bom-cost', group: 'Financial Reports', title: 'BOM Cost Estimation', route: '/app/reports/bom-cost-estimation' },
  { id: 'rpt-cash-bank-books', group: 'Financial Reports', title: 'Cash / Bank Books', route: '/app/reports/account-books', params: { bookType: 'CASH_BANK_SUMMARY' } },
  { id: 'rpt-group-summary', group: 'Financial Reports', title: 'Group Summary', route: '/app/reports/account-books', params: { bookType: 'GROUP_SUMMARY' } },
  { id: 'rpt-sales-register', group: 'Financial Reports', title: 'Sales Register', route: '/app/reports/account-books', params: { bookType: 'SALES_REGISTER' } },
  { id: 'rpt-purchase-register', group: 'Financial Reports', title: 'Purchase Register', route: '/app/reports/account-books', params: { bookType: 'PURCHASE_REGISTER' } },
  { id: 'rpt-journal-register', group: 'Financial Reports', title: 'Journal Register', route: '/app/reports/account-books', params: { bookType: 'JOURNAL_REGISTER' } },
  { id: 'rpt-statistics', group: 'Financial Reports', title: 'Statistics (Types of Vouchers & Masters)', route: '/app/reports/statistics' },
  { id: 'rpt-stock-query', group: 'Financial Reports', title: 'Stock Query (360° Item View)', route: '/app/reports/stock-query' },
  { id: 'rpt-exceptions', group: 'Financial Reports', title: 'Exception Reports (Negative Stock / Ledgers / Optional / Cancelled)', route: '/app/reports/exceptions' },
  { id: 'stat-gstr1', group: 'Statutory & Admin', title: 'GSTR-1 Outward Supplies', route: '/app/statutory/gstr1' },
  { id: 'stat-gstr1-uncertain', group: 'Statutory & Admin', title: 'GST Uncertain Transactions', route: '/app/statutory/gstr1', params: { view: 'uncertain' } },
  { id: 'stat-gstr1-hsn', group: 'Statutory & Admin', title: 'HSN / SAC Phase III Summary', route: '/app/statutory/gstr1', params: { view: 'hsn' } },
  { id: 'stat-gstr2b', group: 'Statutory & Admin', title: 'GSTR-2B Reconciliation', route: '/app/statutory/gstr2b' },
  { id: 'stat-gstr3b', group: 'Statutory & Admin', title: 'GSTR-3B Monthly Return', route: '/app/statutory/gstr3b' },
  { id: 'stat-gstr9', group: 'Statutory & Admin', title: 'GSTR-9 Annual Return (One-Click)', route: '/app/statutory/gstr9' },
  { id: 'stat-ims', group: 'Statutory & Admin', title: 'IMS Reconciliation Workbench', route: '/app/statutory/ims' },
  { id: 'stat-einvoice', group: 'Statutory & Admin', title: 'e-Invoice & e-Way Bill Exchange', route: '/app/statutory/einvoice' },
  { id: 'stat-tds-26q', group: 'Statutory & Admin', title: 'TDS Form 26Q & ITNS 281 Challans', route: '/app/statutory/tds-26q' },
  { id: 'stat-tcs-27eq', group: 'Statutory & Admin', title: 'TCS Form 27EQ Summary', route: '/app/statutory/tds-26q', params: { view: 'tcs' } },
  { id: 'stat-tds-natures', group: 'Statutory & Admin', title: 'TDS / TCS Nature of Payment Masters', route: '/app/statutory/tds-natures' },
  { id: 'stat-gst-reg', group: 'Statutory & Admin', title: 'GST Registrations (Multi-GSTIN)', route: '/app/statutory/gst-registrations' },
  { id: 'stat-edit-log', group: 'Statutory & Admin', title: 'MCA Edit Log Explorer (18 Entities)', route: '/app/statutory/edit-log' },
  // Wave 8 Canonical 12 Alt+G Go To Destinations (SHORTCUT_SPEC §4)
  {
    id: 'goto.migration.1800',
    group: 'Data Exchange',
    title: 'Native .1800 Company Migration',
    keywords: '1800 migrate legacy proof zip stage commit reconciliation',
    route: '/app/exchange/migrate-1800',
  },
  {
    id: 'goto.exchange.spreadsheet',
    group: 'Data Exchange',
    title: '7-Step Guided Spreadsheet Importer',
    keywords: 'excel xlsx csv ods template map columnar spreadsheet',
    route: '/app/exchange/spreadsheet-import',
  },
  {
    id: 'goto.exchange.xmlJson',
    group: 'Data Exchange',
    title: 'XML <ENVELOPE> & JSONEx Exchange',
    keywords: 'xml jsonex envelope export import excel ascii html',
    route: '/app/exchange/import-export',
  },
  {
    id: 'goto.exchange.exceptions',
    group: 'Data Exchange',
    title: 'Import Exceptions & Sync Rules',
    keywords: 'exception sync retry resolve watermark alterid',
    route: '/app/exchange/audit',
  },
  {
    id: 'goto.extension.workbench',
    group: 'Extensions',
    title: 'Extensions & FEEL / DMN Workbench',
    keywords: 'custom field dmn feel package odbc extension',
    route: '/app/extensions',
  },
  {
    id: 'goto.extension.tdl',
    group: 'Extensions',
    title: 'Static .tdl Importer & Parity Matrix',
    keywords: 'tdl parity matrix static analyze dispositions',
    route: '/app/extensions',
    params: { tab: 'TDL_IMPORTER' },
  },
  {
    id: 'goto.admin.users',
    group: 'Admin & Security',
    title: 'Users, Roles & Security Console',
    keywords: 'principal rbac grant user password suspend unlock admin',
    route: '/app/admin',
    params: { tab: 'users' },
  },
  {
    id: 'goto.admin.serviceKeys',
    group: 'Admin & Security',
    title: 'Service API Keys, Passkeys & OIDC',
    keywords: 'api key passkey webauthn oidc totp mfa token secret',
    route: '/app/admin',
    params: { tab: 'security' },
  },
  {
    id: 'goto.admin.periodLocks',
    group: 'Admin & Security',
    title: 'Fiscal Years & Period Locks',
    keywords: 'lock period soft closed fy reopen etag reason',
    route: '/app/companies',
    params: { mode: 'periods' },
  },
  {
    id: 'goto.data.backup',
    group: 'Data Operations',
    title: 'Company Backup & Restore',
    keywords: 'backup restore mcbak sha256 encrypt zip',
    route: '/app/admin',
    params: { tab: 'backup' },
  },
  {
    id: 'goto.data.split',
    group: 'Data Operations',
    title: 'Split Financial Year',
    keywords: 'split fy carry forward opening closing',
    route: '/app/admin',
    params: { tab: 'split' },
  },
  {
    id: 'goto.data.verify',
    group: 'Data Operations',
    title: 'Verify & Repair Company Data',
    keywords: 'verify repair rewrite integrity audit certificate',
    route: '/app/admin',
    params: { tab: 'verify' },
  },
  { id: 'adm-quarantine-forensics', group: 'Statutory & Admin', title: 'Quarantine & Forensic Audit Events', route: '/app/admin', params: { tab: 'quarantine' } },
  {
    id: 'adm-gov-vault',
    group: 'Statutory & Admin',
    title: 'Connected Portals & Banking Vault (SUPER_ADMIN)',
    route: '/app/admin/government-integrations',
    superAdminOnly: true,
  },
];

@Component({
  selector: 'mc-go-to-palette',
  standalone: true,
  imports: [SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (isOpen()) {
      <div
        class="mc-modal-backdrop"
        role="dialog"
        aria-modal="true"
        [attr.aria-label]="mode() === 'GO_TO' ? 'Go To Overlay Launcher' : 'Switch To Launcher'"
        (click)="onBackdropClick($event)"
      >
        <div class="mc-modal-dialog mc-goto-dialog" (keydown)="onKeyDown($event)">
          <div class="mc-modal-header">
            <span>
              @if (mode() === 'GO_TO') {
                Go To (<span class="mc-key-alt">G</span>) — Non-Destructive Overlay Stack ({{ navStack.depth() }}/{{ maxDepth }})
              } @else {
                Switch To (<span class="mc-key-ctrl">G</span>) — Replace Workspace View
              }
            </span>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              (click)="closed.emit()"
              aria-label="Close"
            >
              <mc-icon name="close" [size]="16" />
              <span>Close</span>
              @if (closeHint(); as hint) {
                <span class="mc-action-key-badge" aria-hidden="true">[{{ hint }}]</span>
              }
            </button>
          </div>

          <div class="mc-goto-search-box">
            <div class="mc-goto-search-input-wrap">
              <mc-icon name="search" [size]="16" />
              <input
                #searchInput
                type="text"
                class="mc-input"
                [value]="filterQuery()"
                (input)="onQueryInput($event)"
                placeholder="Type report, master, voucher, extension, or administration screen..."
                aria-label="Filter Go To destinations"
              />
            </div>
          </div>

          @if (navStack.isAtMaxDepth() && mode() === 'GO_TO') {
            <div class="mc-status-banner mc-status-warning" role="alert">
              <mc-icon name="warning" [size]="20" />
              <span>
                Maximum Go To overlay depth ({{ maxDepth }}) reached. Press Esc to close an existing overlay first, or use Ctrl+G (Switch To).
              </span>
            </div>
          }

          <div class="mc-goto-list-header">List of Reports &amp; Actions</div>
          <ul class="mc-goto-list" role="listbox">
            @for (dest of filteredDestinations(); track dest.id; let idx = $index) {
              <li
                role="option"
                class="mc-goto-item"
                [class.mc-goto-item-active]="idx === selectedIndex()"
                [attr.aria-selected]="idx === selectedIndex()"
                (mouseenter)="selectedIndex.set(idx)"
                (click)="activateDestination(dest)"
              >
                <span class="mc-goto-item-title">{{ dest.title }}</span>
                <span class="mc-badge mc-badge-slate">{{ dest.group }}</span>
              </li>
            } @empty {
              <li class="mc-empty-records">No matching records</li>
            }
          </ul>

          <div class="mc-modal-footer">
            <span class="mc-goto-footer-hint">
              Enter = Open &bull; Up/Down = Navigate &bull; Esc = Return without losing draft
            </span>
          </div>
        </div>
      </div>
    }
  `,
  styles: `
    .mc-goto-dialog {
      width: min(580px, 94vw);
    }

    .mc-goto-search-box {
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border-bottom: var(--mc-border-subtle);
    }

    .mc-goto-search-input-wrap {
      display: grid;
      grid-template-columns: auto 1fr;
      align-items: center;
      gap: var(--mc-space-2);
    }

    .mc-goto-list-header {
      padding: 0.3rem 0.875rem;
      background: var(--mc-color-slate-100);
      color: var(--mc-color-slate-700);
      font-size: var(--mc-font-size-xs);
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.03em;
    }

    .mc-goto-list {
      list-style: none;
      margin: 0;
      padding: 0;
      max-height: 320px;
      overflow-y: auto;
    }

    .mc-goto-item {
      padding: 0.45rem 0.875rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      border-bottom: 1px solid var(--mc-color-slate-100);
      cursor: pointer;
      font-weight: 500;
    }

    .mc-goto-item-active {
      background: var(--mc-color-pressed-teal);
      color: var(--mc-color-surface);
    }

    .mc-goto-footer-hint {
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
      font-weight: 500;
    }
  `,
})
export class GoToPaletteComponent {
  readonly navStack = inject(NavigationStackStore);
  private readonly authStore = inject(AuthStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly isOpen = input.required<boolean>();
  readonly mode = input<'GO_TO' | 'SWITCH_TO'>('GO_TO');
  readonly originActiveElementId = input<string | null>(null);
  readonly originScrollTop = input<number | null>(null);
  readonly closed = output<void>();

  private readonly searchInputRef = viewChild<ElementRef<HTMLInputElement>>('searchInput');
  private modalHandle: ActiveModalContextHandle | null = null;
  private capturedOriginFocus: {
    readonly activeElementId: string | null;
    readonly scrollTop: number;
  } | null = null;

  readonly maxDepth = MAX_NAVIGATION_STACK_DEPTH;
  readonly filterQuery = signal<string>('');
  readonly selectedIndex = signal<number>(0);

  readonly closeHint = computed(() =>
    this.shortcutRegistry.effectiveActionHint('nav.goTo', 'editor.close', asciiPair('C/c')),
  );

  readonly filteredDestinations = computed(() => {
    const isSuperAdmin = this.authStore.isSuperAdmin();
    const visible = GOTO_DESTINATIONS.filter((d) => !d.superAdminOnly || isSuperAdmin);
    const q = this.filterQuery().trim().toLowerCase();
    if (!q) {
      return visible;
    }
    return visible.filter(
      (d) =>
        d.title.toLowerCase().includes(q) ||
        d.group.toLowerCase().includes(q) ||
        d.id.toLowerCase().includes(q) ||
        (d.keywords?.toLowerCase().includes(q) ?? false),
    );
  });

  constructor() {
    effect(() => {
      if (this.isOpen()) {
        // GAP-W1-WEB-004: Capture originating element BEFORE moving focus into #searchInput
        this.capturedOriginFocus = this.navStack.captureOriginFocusContext();
        this.filterQuery.set('');
        this.selectedIndex.set(0);
        this.releaseModal();
        this.modalHandle = this.shortcutRegistry.openModalContext(
          [
            {
              contextId: 'nav.goTo',
              locale: 'en-GB',
              commandId: 'editor.close',
              label: 'Close',
              letterPair: asciiPair('C/c'),
              permissionRef: 'authenticated',
              effect: 'Close Go To palette without abandoning draft.',
              normalActivation: () => this.dismissPalette(),
              iconSemanticId: 'mc.icon.close',
              stateTokenRole: 'action.secondary',
            },
          ],
          'en-GB',
        );
        queueMicrotask(() => {
          this.searchInputRef()?.nativeElement.focus();
        });
      } else {
        this.releaseModal();
      }
    });

    this.destroyRef.onDestroy(() => {
      this.releaseModal();
    });
  }

  onQueryInput(event: Event): void {
    this.filterQuery.set((event.target as HTMLInputElement).value);
    this.selectedIndex.set(0);
  }

  onKeyDown(event: KeyboardEvent): void {
    const items = this.filteredDestinations();
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      this.dismissPalette();
      return;
    }

    if (event.key === 'ArrowDown') {
      event.preventDefault();
      if (items.length > 0) {
        this.selectedIndex.set((this.selectedIndex() + 1) % items.length);
      }
      return;
    }

    if (event.key === 'ArrowUp') {
      event.preventDefault();
      if (items.length > 0) {
        this.selectedIndex.set((this.selectedIndex() - 1 + items.length) % items.length);
      }
      return;
    }

    if (event.key === 'Enter') {
      event.preventDefault();
      const target = items[this.selectedIndex()];
      if (target) {
        this.activateDestination(target);
      }
    }
  }

  activateDestination(dest: GoToDestination): void {
    if (this.mode() === 'GO_TO') {
      const originId =
        this.originActiveElementId() ?? this.capturedOriginFocus?.activeElementId ?? null;
      const originScroll =
        this.originScrollTop() ?? this.capturedOriginFocus?.scrollTop ?? 0;
      const pushed = this.navStack.push({
        title: dest.title,
        route: dest.route,
        params: dest.params ?? {},
        activeElementId: originId,
        scrollTop: originScroll,
      });
      if (pushed) {
        this.capturedOriginFocus = null;
        this.closed.emit();
      }
      return;
    }

    // GAP-W1-WEB-002: Ctrl+G Switch To MUST pass through editor.dirty guard when a draft is dirty.
    this.capturedOriginFocus = null;
    this.closed.emit();
    this.draftCoordinator.requestGuardedNavigation(() => {
      this.navStack.clear();
      void this.router.navigate([dest.route], { queryParams: dest.params });
    });
  }

  onBackdropClick(event: MouseEvent): void {
    if (event.target === event.currentTarget) {
      this.dismissPalette();
    }
  }

  private dismissPalette(): void {
    const originId =
      this.originActiveElementId() ?? this.capturedOriginFocus?.activeElementId ?? null;
    this.capturedOriginFocus = null;
    this.closed.emit();
    if (originId) {
      this.navStack.restoreFocusById(originId);
    }
  }

  private releaseModal(): void {
    if (this.modalHandle) {
      this.modalHandle.close();
      this.modalHandle = null;
    }
  }
}
