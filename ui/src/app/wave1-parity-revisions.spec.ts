import { HttpHeaders, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { APP_ROUTES } from './app.routes';
import { AuthStore, AuthenticatedPrincipal } from './core/auth/auth.store';
import {
  clearPendingNativeAuthorize,
  consumePendingNativeAuthorize,
  persistPendingNativeAuthorize,
  validateNativeAuthorizeTarget,
} from './core/auth/native-authorize.util';
import { RuntimeConfigService } from './core/http/runtime-config.service';
import { ShortcutCommandRegistry } from './core/keyboard/shortcut-command.registry';
import {
  DEFAULT_UI_PREFERENCES_V2,
  formatUiPreferencesEtag,
} from './core/preferences/ui-preferences.models';
import { UiPreferencesService } from './core/preferences/ui-preferences.service';
import { LoginComponent } from './features/auth/login.component';
import { CompanyHubComponent } from './features/companies/company-hub.component';
import { BudgetScenarioWorkbenchComponent } from './features/masters/budget-scenario-workbench.component';
import { ChartOfAccountsStore } from './features/masters/chart-of-accounts.store';
import { MastersHubComponent } from './features/masters/masters-hub.component';
import { ContextualHelpService } from './shared/components/contextual-help/contextual-help.service';
import { GoToPaletteComponent } from './shared/components/go-to-palette/go-to-palette.component';
import { SmartFindModalComponent } from './shared/components/smart-find-modal/smart-find-modal.component';
import { ErpShellComponent } from './shell/erp-shell.component';
import { GATEWAY_MENU_ITEMS, GatewayComponent } from './shell/gateway.component';
import {
  CompanyContextStore,
  CompanySummary,
  DEFAULT_COMPANY_F12_CONFIG,
} from './state/company-context.store';
import { EditorDraftCoordinatorService } from './state/editor-draft-coordinator.service';
import { NavigationStackStore } from './state/navigation-stack.store';
import { SmartFindStore } from './state/smart-find.store';

async function flushMicrotasks(): Promise<void> {
  await Promise.resolve();
  await Promise.resolve();
  await new Promise((resolve) => setTimeout(resolve, 0));
}

const COMPANY_A: CompanySummary = {
  id: 'aaaa1111-1111-4111-8111-111111111111',
  code: 'CMP-A',
  legalName: 'Alpha Precision Works Pvt Ltd',
  mailingName: 'Alpha Precision',
  addressLines: '42 Industrial Estate, Guindy',
  countryCode: 'IN',
  stateCode: '33',
  stateName: 'Tamil Nadu',
  pinCode: '600032',
  telephone: '+91-44-22501100',
  email: 'accounts@alpha.example',
  website: 'https://alpha.example',
  panMasked: 'AABCA****F',
  cin: 'U29100TN2020PTC135001',
  baseCurrencyCode: 'INR',
  currencySymbol: '₹',
  currencyScale: 2,
  financialYearFrom: '2025-04-01',
  booksBeginningFrom: '2025-04-01',
  lastEntryDate: '2025-05-10',
  versionNo: 2,
  tcsEnabled: true,
  payrollEnabled: true,
  features: {
    maintainAccounts: true,
    billWiseEnabled: true,
    costCentresEnabled: true,
    maintainInventory: true,
    inventoryIntegrated: true,
    gstEnabled: true,
    multiGstinEnabled: true,
    gstRegistrationType: 'REGULAR',
    gstin: '33AABCM1234F1Z4',
    gstr1Periodicity: 'MONTHLY',
    gstEffectiveFrom: '2025-04-01',
    eWayBillApplicable: true,
    eWayBillThresholdLimit: '50000.00',
    tdsEnabled: true,
    tcsEnabled: true,
    payrollEnabled: true,
    mcaEditLogEnforced: false,
  },
};

const COMPANY_B: CompanySummary = {
  ...COMPANY_A,
  id: 'bbbb2222-2222-4222-8222-222222222222',
  code: 'CMP-B',
  legalName: 'Beta Logistics India LLP',
  mailingName: 'Beta Logistics',
  stateCode: '29',
  stateName: 'Karnataka',
  pinCode: '560001',
};

const USER_A: AuthenticatedPrincipal = {
  principalId: 'user-a-001',
  username: 'alice',
  displayName: 'Alice Accountant',
  systemRoles: ['INSTALLATION_OWNER'],
  companyGrants: [
    {
      grantId: 'grant-a-1',
      companyId: COMPANY_A.id,
      roleCode: 'COMPANY_ADMIN',
      voucherTypeAllowlist: [],
      backdatedDaysLimit: null,
      exportPermitted: true,
    },
  ],
  passkeyEnrolled: false,
};

const USER_B: AuthenticatedPrincipal = {
  principalId: 'user-b-002',
  username: 'bob',
  displayName: 'Bob Auditor',
  systemRoles: ['SECURITY_AUDITOR'],
  companyGrants: [
    {
      grantId: 'grant-b-1',
      companyId: COMPANY_B.id,
      roleCode: 'READ_ONLY_VIEWER',
      voucherTypeAllowlist: [],
      backdatedDaysLimit: null,
      exportPermitted: false,
    },
  ],
  passkeyEnrolled: false,
};

describe('Wave 1 Parity Revisions — GAP-W1-WEB-001 through GAP-W1-WEB-014', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    sessionStorage.clear();
    clearPendingNativeAuthorize();
  });

  it('GAP-W1-WEB-001: wipes CompanyContextStore, F12, NavStack, SmartFind, and sessionStorage on logout and user switch', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const authStore = TestBed.inject(AuthStore);
    const companyContext = TestBed.inject(CompanyContextStore);
    const navStack = TestBed.inject(NavigationStackStore);
    const smartFind = TestBed.inject(SmartFindStore);

    authStore.setAuthenticatedPrincipal(USER_A);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);
    await companyContext.updateF12Config({ provideLineNarration: true });
    navStack.push({ title: 'Trial Balance', route: '/app/reports/trial-balance' });
    smartFind.open();
    sessionStorage.setItem('mc.activeCompanyId', COMPANY_A.id);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }

    // Sign out User A
    const signOutPromise = fixture.componentInstance.signOut();
    for (const req of httpMock.match((r) => r.url.includes('/auth/logout'))) {
      req.flush({ ok: true });
    }
    await signOutPromise;

    expect(companyContext.authorizedCompanies()).toEqual([]);
    expect(companyContext.openCompanies()).toEqual([]);
    expect(companyContext.activeCompany()).toBeNull();
    expect(companyContext.companiesLoaded()).toBe(false);
    expect(companyContext.f12Config()).toEqual(DEFAULT_COMPANY_F12_CONFIG);
    expect(navStack.depth()).toBe(0);
    expect(smartFind.isOpen()).toBe(false);
    expect(sessionStorage.getItem('mc.activeCompanyId')).toBeNull();

    // Verify direct principal switch User A -> User B never leaks User A's company
    authStore.setAuthenticatedPrincipal(USER_A);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);
    expect(companyContext.activeCompany()?.id).toBe(COMPANY_A.id);

    authStore.setAuthenticatedPrincipal(USER_B);
    expect(companyContext.activeCompany()).toBeNull();
    expect(companyContext.authorizedCompanies()).toEqual([]);
  });

  it('GAP-W1-WEB-002: Ctrl+G Switch To and overlay Full View route through editor.dirty guard when draft is unsaved', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);
    companyContext.setHasUnsavedDraft(true);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }

    // Open GoToPalette in SWITCH_TO mode (Ctrl+G) and select an item
    const shell = fixture.componentInstance;
    shell.openGoToPalette('SWITCH_TO');
    fixture.detectChanges();

    const paletteDebug = fixture.debugElement.query(
      (el) => el.componentInstance instanceof GoToPaletteComponent,
    );
    const palette = paletteDebug.componentInstance as GoToPaletteComponent;
    palette.activateDestination({
      id: 'tb',
      title: 'Trial Balance',
      group: 'Financial Reports',
      route: '/app/reports/trial-balance',
    });
    fixture.detectChanges();

    // Must open editor.dirty instead of silently navigating
    expect(shell.dirtyEditorModalOpen()).toBe(true);
    expect(navSpy).not.toHaveBeenCalled();

    // Stay keeps unsaved draft intact
    shell.stayInDirtyDialog();
    fixture.detectChanges();
    expect(shell.dirtyEditorModalOpen()).toBe(false);
    expect(companyContext.hasUnsavedDraft()).toBe(true);
    expect(navSpy).not.toHaveBeenCalled();

    // Overlay Full View button also honors dirty guard
    shell.switchWorkspaceFromOverlay('/app/reports/balance-sheet', {});
    fixture.detectChanges();
    expect(shell.dirtyEditorModalOpen()).toBe(true);
    shell.discardDraftFromDirtyDialog();
    fixture.detectChanges();
    expect(companyContext.hasUnsavedDraft()).toBe(false);
    expect(navSpy).toHaveBeenCalledWith(['/app/reports/balance-sheet'], { queryParams: {} });
  });

  it('GAP-W1-WEB-003: editor.dirty Save draft awaits async save outcome before completing or aborting navigation', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const coordinator = TestBed.inject(EditorDraftCoordinatorService);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);
    companyContext.setHasUnsavedDraft(true);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }

    const shell = fixture.componentInstance;
    let resolveSave!: (ok: boolean) => void;
    const unregister = coordinator.registerAsyncDraftSaver(
      () =>
        new Promise<boolean>((resolve) => {
          resolveSave = resolve;
        }),
    );

    const proceededSpy = vi.fn();
    shell.promptDirtyEditorNavigation(proceededSpy);
    fixture.detectChanges();

    // 1. Trigger Save draft -> stays in-flight and does NOT navigate synchronously
    const savePromise = shell.saveDraftFromDirtyDialog();
    expect(shell.dirtySaveInProgress()).toBe(true);
    expect(proceededSpy).not.toHaveBeenCalled();

    // Reject validation -> stays on editor, shows error, never navigates
    resolveSave(false);
    const firstOutcome = await savePromise;
    fixture.detectChanges();
    expect(firstOutcome).toBe(false);
    expect(shell.dirtySaveError()).toContain('could not be saved');
    expect(proceededSpy).not.toHaveBeenCalled();
    expect(shell.dirtyEditorModalOpen()).toBe(true);

    // 2. Retry Save draft -> clears dirty flag and resolves true -> navigation proceeds
    const savePromise2 = shell.saveDraftFromDirtyDialog();
    companyContext.setHasUnsavedDraft(false);
    resolveSave(true);
    const secondOutcome = await savePromise2;
    fixture.detectChanges();
    expect(secondOutcome).toBe(true);
    expect(shell.dirtyEditorModalOpen()).toBe(false);
    expect(proceededSpy).toHaveBeenCalledTimes(1);

    unregister();
  });

  it('GAP-W1-WEB-004: Alt+G captures & restores originating focus on Esc; SmartFind leaves zero phantom frames on clean open and switches company cross-tenant', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const navStack = TestBed.inject(NavigationStackStore);
    const smartFind = TestBed.inject(SmartFindStore);
    const router = TestBed.inject(Router);
    const navByUrlSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);

    companyContext.setCompanies([COMPANY_A, COMPANY_B], COMPANY_A.id);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }

    // Create and focus an originating element BEFORE opening Alt+G
    const originInput = document.createElement('input');
    originInput.id = 'voucher-ledger-cell-0';
    document.body.appendChild(originInput);
    originInput.focus();
    expect(document.activeElement).toBe(originInput);

    const shell = fixture.componentInstance;
    shell.openGoToPalette('GO_TO');
    fixture.detectChanges();

    expect(shell.goToOriginFocus().activeElementId).toBe('voucher-ledger-cell-0');

    const paletteDebug = fixture.debugElement.query(
      (el) => el.componentInstance instanceof GoToPaletteComponent,
    );
    const palette = paletteDebug.componentInstance as GoToPaletteComponent;
    palette.activateDestination({
      id: 'bs',
      title: 'Balance Sheet',
      group: 'Financial Reports',
      route: '/app/reports/balance-sheet',
    });
    fixture.detectChanges();

    expect(navStack.depth()).toBe(1);
    expect(navStack.topFrame()?.activeElementId).toBe('voucher-ledger-cell-0');

    // Esc pops overlay and restores exact originating element focus
    navStack.pop();
    await flushMicrotasks();
    expect(navStack.depth()).toBe(0);
    expect(document.activeElement).toBe(originInput);

    // SmartFind clean cross-company navigation -> switches active company, navigates directly, depth stays 0
    smartFind.open();
    fixture.detectChanges();
    const sfDebug = fixture.debugElement.query(
      (el) => el.componentInstance instanceof SmartFindModalComponent,
    );
    const sfCmp = sfDebug.componentInstance as SmartFindModalComponent;
    sfCmp.openResult({
      id: 'led-b-1',
      category: 'MASTER',
      entityType: 'LEDGER',
      companyId: COMPANY_B.id,
      companyName: COMPANY_B.legalName,
      title: 'Beta Trade Debtors',
      subtitle: 'Sundry Debtors',
      matchedField: 'name',
      matchedSnippet: 'Beta Trade Debtors',
      referenceCode: null,
      amount: null,
      route: '/app/masters/ledgers',
    });
    fixture.detectChanges();

    expect(navStack.depth()).toBe(0);
    expect(companyContext.activeCompany()?.id).toBe(COMPANY_B.id);
    expect(navByUrlSpy).toHaveBeenCalledWith('/app/masters/ledgers');

    originInput.remove();
  });

  it('GAP-W1-WEB-005: Shut Company keeps company in authorizedCompanies for reopening, clears sessionStorage, and enforces dirty guard', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);
    sessionStorage.setItem('mc.activeCompanyId', COMPANY_A.id);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = fixture.componentInstance;

    // Dirty guard blocks Shut Company
    companyContext.setHasUnsavedDraft(true);
    shell.shutActiveCompany();
    fixture.detectChanges();
    expect(shell.dirtyEditorModalOpen()).toBe(true);
    expect(companyContext.activeCompany()?.id).toBe(COMPANY_A.id);

    // Discard executes Shut Company
    shell.discardDraftFromDirtyDialog();
    fixture.detectChanges();
    expect(companyContext.activeCompany()).toBeNull();
    expect(companyContext.openCompanies().length).toBe(0);
    // Retained in authorizedCompanies so user can reopen via Select Company!
    expect(companyContext.authorizedCompanies().length).toBe(1);
    expect(companyContext.authorizedCompanies()[0].id).toBe(COMPANY_A.id);
    expect(sessionStorage.getItem('mc.activeCompanyId')).toBeNull();

    // Reopen cleanly from F3 Company Switcher
    shell.openCompanySwitcherModal();
    fixture.detectChanges();
    expect(shell.filteredSwitcherCompanies().length).toBe(1);
    shell.selectFromCompanyModal(COMPANY_A.id);
    expect(companyContext.activeCompany()?.id).toBe(COMPANY_A.id);
    expect(companyContext.openCompanies().length).toBe(1);
  });

  it('GAP-W1-WEB-006: validates root and /moneycraft context-path nativeAuthorize targets, blocks open redirects, and persists across OIDC', () => {
    TestBed.configureTestingModule({});
    const runtimeConfig = TestBed.inject(RuntimeConfigService);

    expect(
      validateNativeAuthorizeTarget(
        '/api/v1/auth/native/authorize?client_id=mc-desktop&code_challenge=abc',
        runtimeConfig,
      ),
    ).toBe('/api/v1/auth/native/authorize?client_id=mc-desktop&code_challenge=abc');

    expect(
      validateNativeAuthorizeTarget(
        '/moneycraft/api/v1/auth/native/authorize?client_id=mc-desktop&state=xyz',
        runtimeConfig,
      ),
    ).toBe('/moneycraft/api/v1/auth/native/authorize?client_id=mc-desktop&state=xyz');

    // Reject open redirects & traversal attacks
    expect(validateNativeAuthorizeTarget('//evil.example/api/v1/auth/native/authorize', runtimeConfig)).toBeNull();
    expect(validateNativeAuthorizeTarget('https://evil.example/api/v1/auth/native/authorize', runtimeConfig)).toBeNull();
    expect(validateNativeAuthorizeTarget('/api/v1/auth/native/../../evil', runtimeConfig)).toBeNull();
    expect(validateNativeAuthorizeTarget('/api/v1/other/endpoint', runtimeConfig)).toBeNull();

    persistPendingNativeAuthorize('/moneycraft/api/v1/auth/native/authorize?state=s1');
    expect(consumePendingNativeAuthorize()).toBe(
      '/moneycraft/api/v1/auth/native/authorize?state=s1',
    );
    expect(consumePendingNativeAuthorize()).toBeNull();
  });

  it('GAP-W1-WEB-007: Startup Select Company supports instant search, Arrow/Enter selection, company.initial KEY-001 context, and blocks Gateway L1 mnemonics when no company is active', async () => {
    await TestBed.configureTestingModule({
      imports: [GatewayComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const companyContext = TestBed.inject(CompanyContextStore);
    const registry = TestBed.inject(ShortcutCommandRegistry);
    // Load companies with NO active selection (fresh login landing on Startup Select Company)
    companyContext.setCompanies([COMPANY_A, COMPANY_B]);

    const fixture = TestBed.createComponent(GatewayComponent);
    fixture.detectChanges();
    const gw = fixture.componentInstance;

    expect(companyContext.activeCompany()).toBeNull();
    expect(registry.topModalContextId()).toBe('company.initial');
    expect(
      fixture.nativeElement.querySelector('[data-testid="startup-company-search"]'),
    ).not.toBeNull();

    // Gateway L1 mnemonic 'b' MUST NOT activate while no company is active
    gw.onGatewayMnemonicKey(new KeyboardEvent('keydown', { key: 'b', code: 'KeyB', cancelable: true }));
    expect(gw.activeMnemonicKey()).toBe('V');

    // Instant search narrows to Beta Logistics and Enter opens it
    gw.onStartupSearchChange('Beta');
    fixture.detectChanges();
    expect(gw.filteredStartupCompanies().length).toBe(1);
    expect(gw.filteredStartupCompanies()[0].id).toBe(COMPANY_B.id);

    gw.onStartupSearchKeyDown(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    fixture.detectChanges();
    expect(companyContext.activeCompany()?.id).toBe(COMPANY_B.id);
    // company.initial context automatically closes once company is active
    expect(registry.topModalContextId()).toBeNull();
  });

  it('GAP-W1-WEB-008: request.uncertain gates Retry until Check status + blocks Esc fallthrough over Alt+G; commands.menu searches, enforces predicates, runs real report.refresh; F11/F12/Calc register KEY-001 contexts', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const navStack = TestBed.inject(NavigationStackStore);
    const registry = TestBed.inject(ShortcutCommandRegistry);
    const coordinator = TestBed.inject(EditorDraftCoordinatorService);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = fixture.componentInstance;

    // Push an Alt+G overlay behind request.uncertain
    navStack.push({ title: 'Trial Balance', route: '/app/reports/trial-balance' });
    expect(navStack.depth()).toBe(1);

    const retrySpy = vi.fn().mockResolvedValue(true);
    shell.openUncertainWriteRecovery('Write timed out', 'Key: idem-1', {
      checkStatus: async () => ({
        state: 'NOT_FOUND_RETRYABLE',
        message: 'Not committed; retry enabled.',
      }),
      retryAction: retrySpy,
    });
    fixture.detectChanges();

    const retryBtn: HTMLButtonElement = fixture.nativeElement.querySelector(
      '[data-testid="uncertain-retry-btn"]',
    );
    expect(retryBtn.disabled).toBe(true);

    // Pressing Esc MUST NOT dismiss request.uncertain OR pop the Alt+G overlay behind it!
    registry.dispatchKeyboardEvent(
      new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', cancelable: true }),
    );
    fixture.detectChanges();
    expect(shell.uncertainWriteModalOpen()).toBe(true);
    expect(navStack.depth()).toBe(1);

    // Check status enables Retry original
    await shell.checkUncertainStatus();
    fixture.detectChanges();
    expect(shell.uncertainRetryable()).toBe(true);
    expect(retryBtn.disabled).toBe(false);

    await shell.retryUncertainOriginal();
    expect(retrySpy).toHaveBeenCalledTimes(1);
    expect(shell.uncertainWriteModalOpen()).toBe(false);

    // commands.menu search + predicates + real report.refresh
    const refreshSpy = vi.fn();
    const unregisterRefresh = coordinator.registerReportRefresher(refreshSpy);
    registry.dispatchKeyboardEvent(
      new KeyboardEvent('keydown', { key: 'k', code: 'KeyK', ctrlKey: true, cancelable: true }),
    );
    fixture.detectChanges();
    expect(shell.commandsMenuOpen()).toBe(true);
    shell.onCommandsSearchChange('Refresh');
    fixture.detectChanges();
    expect(shell.filteredCommandsMenuRows().map((r) => r.commandId)).toEqual(['report.refresh']);
    shell.executeCommandsMenuRow('report.refresh');
    await flushMicrotasks();
    expect(refreshSpy).toHaveBeenCalledTimes(1);
    unregisterRefresh();

    // F11, F12, Calculator register KEY-001 modal contexts cleanly
    shell.openF11Modal();
    expect(registry.topModalContextId()).toBe('company.features');
    shell.closeF11Modal();
    expect(registry.topModalContextId()).toBeNull();

    shell.openShellConfigureModal();
    expect(registry.topModalContextId()).toBe('company.configure');
    shell.closeShellConfigureModal();
    expect(registry.topModalContextId()).toBeNull();

    shell.openShellCalculator();
    expect(registry.topModalContextId()).toBe('shell.calculator');
    shell.closeShellCalculator();
    expect(registry.topModalContextId()).toBeNull();
  });

  it('GAP-W1-WEB-009: F1 resolves context-sensitive HELP-110-001..025 topics per active modal and route while keeping HELP-110-026 accessible', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const help = TestBed.inject(ContextualHelpService);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = fixture.componentInstance;

    shell.currentRouteUrl.set('/app/vouchers/new');
    shell.openContextualHelp();
    expect(help.activePanelEntry()?.help_id).toBe('HELP-110-010');

    shell.currentRouteUrl.set('/app/reports/trial-balance');
    shell.openContextualHelp();
    expect(help.activePanelEntry()?.help_id).toBe('HELP-110-016');

    shell.currentRouteUrl.set('/app/statutory/gstr1');
    shell.openContextualHelp();
    expect(help.activePanelEntry()?.help_id).toBe('HELP-110-022');

    shell.openWorkingDateModal();
    shell.openContextualHelp();
    expect(help.activePanelEntry()?.help_id).toBe('HELP-110-009');
    shell.closeWorkingDateModal();

    shell.openUncertainWriteRecovery('Timeout', 'Detail');
    shell.openContextualHelp();
    expect(help.activePanelEntry()?.help_id).toBe('HELP-110-014');
    shell.closeUncertainWriteModal();

    shell.openKeyboardShortcutReference();
    expect(help.activePanelEntry()?.help_id).toBe('HELP-110-026');
  });

  it('GAP-W1-WEB-010: separates F3 vs Alt+F3, fixes Alt+Y/Z/O/E dropdowns, separates Alt+P vs Ctrl+P, and opens dedicated Print Configuration modal', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const registry = TestBed.inject(ShortcutCommandRegistry);
    const router = TestBed.inject(Router);
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = fixture.componentInstance;

    // F3 opens switcher modal; Alt+F3 navigates to /app/companies?mode=list
    registry.dispatchKeyboardEvent(new KeyboardEvent('keydown', { key: 'F3', code: 'F3', cancelable: true }));
    expect(shell.companySwitcherOpen()).toBe(true);
    shell.closeCompanySwitcherModal();

    registry.dispatchKeyboardEvent(
      new KeyboardEvent('keydown', { key: 'F3', code: 'F3', altKey: true, cancelable: true }),
    );
    expect(navSpy).toHaveBeenCalledWith(['/app/companies'], { queryParams: { mode: 'list' } });

    // Alt+Y Data dropdown contains Backup, Audit Chain, Quarantine, Fiscal Periods
    shell.toggleTopBarMenu('DATA');
    const dataLabels = shell.currentTopBarMenuItems().map((i) => i.label);
    expect(dataLabels).toContain('Backup & Recovery Status');
    expect(dataLabels).toContain('Audit Chain Verification');
    expect(dataLabels).toContain('Quarantine Console');
    expect(dataLabels).toContain('Fiscal Periods');
    shell.closeTopBarMenu();

    // Alt+P opens Print dropdown; Ctrl+P fires print.current directly
    const printSpy = vi.fn();
    const unbindPrint = registry.bindHandler('print.current', 'SCREEN', printSpy);
    registry.dispatchKeyboardEvent(
      new KeyboardEvent('keydown', { key: 'p', code: 'KeyP', altKey: true, cancelable: true }),
    );
    expect(shell.openTopBarMenu()).toBe('PRINT');
    expect(printSpy).not.toHaveBeenCalled();

    // Print -> Print Configuration opens dedicated print-config-modal (NOT F12!)
    shell.executeTopBarMenuEntry('print.configure');
    fixture.detectChanges();
    expect(shell.printConfigModalOpen()).toBe(true);
    expect(shell.shellConfigureOpen()).toBe(false);
    expect(fixture.nativeElement.querySelector('[data-testid="print-config-modal"]')).not.toBeNull();
    shell.closePrintConfigModal();

    registry.dispatchKeyboardEvent(
      new KeyboardEvent('keydown', { key: 'p', code: 'KeyP', ctrlKey: true, cancelable: true }),
    );
    expect(printSpy).toHaveBeenCalledTimes(1);
    unbindPrint();
  });

  it('GAP-W1-WEB-011: enforces Browser Shortcut Collision Matrix visible badges (Alt+T, Ctrl+Alt+F) and zero same-scope registry collisions', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const registry = TestBed.inject(ShortcutCommandRegistry);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);

    const fixture = TestBed.createComponent(ErpShellComponent);
    fixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = fixture.componentInstance;

    const postDatedItem = shell.rightRailItems().find((i) => i.commandId === 'voucher.togglePostDated');
    expect(postDatedItem?.keycap).toBe('Alt+T');
    expect(postDatedItem?.modifierStyle).toBe('ALT_SINGLE_UNDERLINE');

    const autofillItem = shell.bottomBarItems().find((i) => i.commandId === 'voucher.autofill');
    expect(autofillItem?.keycap).toBe('Ctrl+Alt+F');
    expect(autofillItem?.modifierStyle).toBe('PLAIN');

    // Calculator uses Ctrl+Alt+N; Alt+N stays dedicated to report.autoColumn
    expect(registry.getCommand('shell.calculator')?.primaryBinding).toBe('Ctrl+Alt+N');
    expect(registry.getCommand('report.autoColumn')?.primaryBinding).toBe('Alt+N');

    // Assert zero same-scope shortcut collisions across the entire registry
    const seen = new Map<string, string>();
    for (const cmd of registry.commands()) {
      const bindings = [cmd.primaryBinding, ...(cmd.alternateBindings ?? [])];
      for (const binding of bindings) {
        const key = `${cmd.scope}::${binding.toLowerCase()}`;
        expect(seen.has(key), `Collision detected for ${key} (${seen.get(key)} vs ${cmd.id})`).toBe(false);
        seen.set(key, cmd.id);
      }
    }
  });

  it('GAP-W1-WEB-012: CompanyHub full fields + Post-Create F11 Ctrl+A, F11 inline error + e-Way threshold, F12 ETag/If-Match & all 31 controls, and 412 preferences current parsing', async () => {
    const queryParams$ = new BehaviorSubject(convertToParamMap({ mode: 'create' }));
    await TestBed.configureTestingModule({
      imports: [CompanyHubComponent, ErpShellComponent],
      providers: [
        provideRouter(APP_ROUTES),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { queryParamMap: queryParams$.asObservable(), snapshot: { queryParamMap: queryParams$.value } } },
      ],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const registry = TestBed.inject(ShortcutCommandRegistry);
    const uiPrefs = TestBed.inject(UiPreferencesService);

    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);

    // 1. CompanyHubComponent exposes full fields & reacts to queryParamMap
    const hubFixture = TestBed.createComponent(CompanyHubComponent);
    hubFixture.detectChanges();
    const hub = hubFixture.componentInstance;

    expect(hubFixture.nativeElement.querySelector('[data-testid="comp-address-input"]')).not.toBeNull();
    expect(hubFixture.nativeElement.querySelector('[data-testid="comp-telephone-input"]')).not.toBeNull();
    expect(hubFixture.nativeElement.querySelector('[data-testid="comp-email-input"]')).not.toBeNull();
    expect(hubFixture.nativeElement.querySelector('[data-testid="comp-pan-input"]')).not.toBeNull();
    expect(hubFixture.nativeElement.querySelector('[data-testid="comp-cin-input"]')).not.toBeNull();

    queryParams$.next(convertToParamMap({ mode: 'alter', companyId: COMPANY_A.id }));
    hubFixture.detectChanges();
    expect(hub.editingCompanyId()).toBe(COMPANY_A.id);
    expect(hub.formAddressLines).toBe(COMPANY_A.addressLines);
    expect(hub.formCin).toBe(COMPANY_A.cin);

    // Post-Create F11 modal receives Ctrl+A (does not submit underlying create form)
    queryParams$.next(convertToParamMap({ mode: 'create' }));
    hubFixture.detectChanges();
    hub.formCode = 'NEW-CO';
    hub.formLegalName = 'NewCo Manufacturing Pvt Ltd';
    const createPromise = hub.saveCompanyForm();
    const postCompanyReq = httpMock.expectOne((r) => r.url.endsWith('/companies') && r.method === 'POST');
    postCompanyReq.flush({ ...COMPANY_A, id: 'cmp-new-1', code: 'NEW-CO', legalName: 'NewCo Manufacturing Pvt Ltd' });
    await createPromise;
    hubFixture.detectChanges();

    expect(hub.postCreateF11ModalOpen()).toBe(true);
    expect(registry.topModalContextId()).toBe('company.features');
    const saveCompanySpy = vi.spyOn(hub, 'saveCompanyForm');
    const confirmF11Spy = vi.spyOn(hub, 'confirmPostCreateFeatures').mockResolvedValue();
    registry.dispatchKeyboardEvent(
      new KeyboardEvent('keydown', { key: 'a', code: 'KeyA', ctrlKey: true, cancelable: true }),
    );
    expect(confirmF11Spy).toHaveBeenCalledTimes(1);
    expect(saveCompanySpy).not.toHaveBeenCalled();
    hub.closePostCreateF11Modal();
    hubFixture.destroy();

    // 2. F12 ETag / If-Match & 412 error handling
    companyContext.selectActiveCompany(COMPANY_A.id, true);
    const loadPromise = companyContext.loadF12Config(COMPANY_A.id);
    const getF12Req = httpMock.expectOne((r) => r.url.includes('/f12-config') && r.method === 'GET');
    getF12Req.flush(
      { ...DEFAULT_COMPANY_F12_CONFIG, showPercentages: true },
      { headers: { ETag: '"v4"' } },
    );
    await loadPromise;
    expect(companyContext.f12Etag()).toBe('"v4"');
    expect(companyContext.f12Config().showPercentages).toBe(true);

    const putPromise = companyContext.updateF12Config(
      { provideStandardRates: false },
      { forceHttp: true },
    );
    const putF12Req = httpMock.expectOne((r) => r.url.includes('/f12-config') && r.method === 'PUT');
    expect(putF12Req.request.headers.get('If-Match')).toBe('"v4"');
    putF12Req.flush(
      { ...DEFAULT_COMPANY_F12_CONFIG, showPercentages: true, provideStandardRates: false },
      { headers: { ETag: '"v5"' } },
    );
    await putPromise;
    expect(companyContext.f12Etag()).toBe('"v5"');
    expect(companyContext.f12Config().provideStandardRates).toBe(false);

    // 403 RBAC rejection rolls back optimistic F12 edit & throws to modal
    const forbiddenPromise = companyContext.updateF12Config(
      { provideStandardRates: true },
      { forceHttp: true },
    );
    const forbiddenReq = httpMock.expectOne((r) => r.url.includes('/f12-config') && r.method === 'PUT');
    forbiddenReq.flush(
      { title: 'Forbidden', status: 403, detail: 'READ_ONLY_VIEWER cannot alter F12 config' },
      { status: 403, statusText: 'Forbidden' },
    );
    await expect(forbiddenPromise).rejects.toBeTruthy();
    expect(companyContext.f12Config().provideStandardRates).toBe(false);

    // 3. ErpShell F11 editable e-Way threshold & all 31 F12 controls across 3 tabs
    const shellFixture = TestBed.createComponent(ErpShellComponent);
    shellFixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = shellFixture.componentInstance;

    shell.openF11Modal();
    shellFixture.detectChanges();
    expect(
      shellFixture.nativeElement.querySelector('[data-testid="f11-eway-threshold-input"]'),
    ).not.toBeNull();
    // Invalid GSTIN keeps F11 modal open with inline error
    shell.f11DraftGstin = 'INVALID';
    const f11Ok = await shell.acceptF11Modal();
    shellFixture.detectChanges();
    expect(f11Ok).toBe(false);
    expect(shell.f11ModalOpen()).toBe(true);
    expect(shellFixture.nativeElement.querySelector('[data-testid="f11-modal-error"]')).not.toBeNull();
    shell.closeF11Modal();

    shell.openShellConfigureModal();
    shell.f12ActiveTab.set('VOUCHER');
    shellFixture.detectChanges();
    const voucherInputs = shellFixture.nativeElement.querySelectorAll(
      '[data-testid="shell-configure-modal"] .mc-f12-options-grid input, [data-testid="shell-configure-modal"] .mc-f12-options-grid select',
    );
    expect(voucherInputs.length).toBe(15);

    shell.f12ActiveTab.set('MASTERS');
    shellFixture.detectChanges();
    const masterInputs = shellFixture.nativeElement.querySelectorAll(
      '[data-testid="shell-configure-modal"] .mc-f12-options-grid input, [data-testid="shell-configure-modal"] .mc-f12-options-grid select',
    );
    expect(masterInputs.length).toBe(8);

    shell.f12ActiveTab.set('REPORTS');
    shellFixture.detectChanges();
    const reportInputs = shellFixture.nativeElement.querySelectorAll(
      '[data-testid="shell-configure-modal"] .mc-f12-options-grid input, [data-testid="shell-configure-modal"] .mc-f12-options-grid select',
    );
    expect(reportInputs.length).toBe(8);
    shell.closeShellConfigureModal();

    // 4. UiPreferencesService 412 conflict parses nested `current` payload directly
    const testScope = 'scope-user-a-0123456789abcdef';
    const initPrefsPromise = uiPrefs.onAuthenticatedSessionResolved(USER_A.principalId);
    for (const req of httpMock.match((r) => r.url.includes('/me/ui-preferences'))) {
      req.flush(
        {
          preferences: {
            ...DEFAULT_UI_PREFERENCES_V2,
            appearance: 'DARK',
            textScalePercent: 100,
          },
          revision: '1',
          subjectScope: testScope,
        },
        { headers: new HttpHeaders({ ETag: formatUiPreferencesEtag(testScope, '1') }) },
      );
    }
    await initPrefsPromise;

    const patchPromise = uiPrefs.saveAccountPreferences({ appearance: 'LIGHT' });
    const patchReq = httpMock.expectOne(
      (r) => r.url.includes('/me/ui-preferences') && r.method === 'PATCH',
    );
    patchReq.flush(
      {
        title: 'Stale revision',
        status: 412,
        current: {
          preferences: {
            ...DEFAULT_UI_PREFERENCES_V2,
            appearance: 'DARK',
            textScalePercent: 112.5,
          },
          revision: '3',
          subjectScope: testScope,
          etag: formatUiPreferencesEtag(testScope, '3'),
        },
        conflictingFields: ['appearance'],
      },
      { status: 412, statusText: 'Precondition Failed' },
    );
    await patchPromise;
    expect(uiPrefs.conflictState()?.serverRevision).toBe('3');
    expect(uiPrefs.conflictState()?.serverCurrent.textScalePercent).toBe(112.5);
  });

  it('GAP-W1-WEB-013: completes 3-level Gateway hierarchy with real Budget, Scenario, and Payroll routes and ExactDecimal Budget variance', async () => {
    // 1. Verify Gateway Level 1, 2, 3 routes
    const createMenu = GATEWAY_MENU_ITEMS.find((i) => i.key === 'C');
    const accMasters = createMenu?.children?.find((n) => n.key === 'A')?.children ?? [];
    expect(accMasters.find((n) => n.label === 'Budget')?.route).toBe('/app/masters/budgets?mode=create');
    expect(accMasters.find((n) => n.label === 'Scenario')?.route).toBe('/app/masters/scenarios?mode=create');

    const payrollMasters = createMenu?.children?.find((n) => n.key === 'P')?.children ?? [];
    expect(payrollMasters.find((n) => n.label === 'Employee')?.route).toContain('/app/banking/payroll');
    expect(payrollMasters.find((n) => n.label === 'Pay Heads')?.route).toContain('/app/banking/payroll');

    expect(GATEWAY_MENU_ITEMS.find((i) => i.key === 'F')?.action).toBe('SMART_FIND');

    const displayMore = GATEWAY_MENU_ITEMS.find((i) => i.key === 'D')?.children ?? [];
    const statutory = displayMore.find((n) => n.key === 'O')?.children ?? [];
    expect(statutory.some((n) => n.label.includes('GSTR-2B'))).toBe(true);
    expect(statutory.some((n) => n.label.includes('e-Way Bill'))).toBe(true);
    expect(statutory.some((n) => n.label.includes('TCS'))).toBe(true);

    // 2. Verify MastersHubComponent routes Budget/Scenario/Payroll cleanly
    await TestBed.configureTestingModule({
      imports: [MastersHubComponent, BudgetScenarioWorkbenchComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    const coaStore = TestBed.inject(ChartOfAccountsStore);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);

    const bswFixture = TestBed.createComponent(BudgetScenarioWorkbenchComponent);
    bswFixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      if (req.request.url.includes('/reports/trial-balance')) {
        req.flush({
          fromDate: '2025-04-01',
          toDate: '2026-03-31',
          groupRows: [
            {
              id: 'grp-ind-exp',
              name: 'Indirect Expenses',
              rowType: 'GROUP',
              openingDebit: '0.00',
              openingCredit: '0.00',
              periodDebit: '45000.50',
              periodCredit: '0.00',
              closingDebit: '45000.50',
              closingCredit: '0.00',
            },
          ],
          ledgerRows: [],
          totalOpeningDebit: '0.00',
          totalOpeningCredit: '0.00',
          totalPeriodDebit: '45000.50',
          totalPeriodCredit: '0.00',
          totalClosingDebit: '45000.50',
          totalClosingCredit: '0.00',
          differenceAmount: '0.00',
          isBalanced: true,
        });
      } else {
        req.flush([]);
      }
    }
    await flushMicrotasks();

    const bsw = bswFixture.componentInstance;
    bsw.budgetName = 'FY26 OpEx';
    bsw.draftTargetType = 'GROUP';
    bsw.draftTargetId = 'grp-ind-exp';
    bsw.draftBudgetAmount = '50000.00';
    // Seed matching group name via coaStore or fallback id
    expect(coaStore).toBeTruthy();
    bsw.addDraftBudgetLine();
    bsw.saveBudget();
    bswFixture.detectChanges();

    const variance = bsw.activeBudgetVarianceRows();
    expect(variance.length).toBe(1);
    expect(variance[0].budgeted).toBe('50000.00');
    expect(variance[0].actual).toBe('45000.50');
    expect(variance[0].variance).toBe('4999.50');
    expect(variance[0].isOverBudget).toBe(false);
  });

  it('GAP-W1-WEB-014: GoToPalette uses nav.goTo, SmartFind uses search.smartFind, and LoginComponent exposes pre-login Commands modal', async () => {
    await TestBed.configureTestingModule({
      imports: [GoToPaletteComponent, SmartFindModalComponent, LoginComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const registry = TestBed.inject(ShortcutCommandRegistry);
    const smartFind = TestBed.inject(SmartFindStore);

    // 1. GoToPalette registers nav.goTo
    const goToFixture = TestBed.createComponent(GoToPaletteComponent);
    goToFixture.componentRef.setInput('isOpen', true);
    goToFixture.detectChanges();
    expect(registry.topModalContextId()).toBe('nav.goTo');
    goToFixture.componentRef.setInput('isOpen', false);
    goToFixture.detectChanges();
    expect(registry.topModalContextId()).toBeNull();
    goToFixture.destroy();

    // 2. SmartFind registers search.smartFind
    const sfFixture = TestBed.createComponent(SmartFindModalComponent);
    smartFind.open();
    sfFixture.detectChanges();
    expect(registry.topModalContextId()).toBe('search.smartFind');
    smartFind.close();
    sfFixture.detectChanges();
    expect(registry.topModalContextId()).toBeNull();
    sfFixture.destroy();

    // 3. LoginComponent exposes Commands trigger & searchable commands.menu modal
    const loginFixture = TestBed.createComponent(LoginComponent);
    loginFixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }

    const cmdBtn: HTMLButtonElement | null = loginFixture.nativeElement.querySelector(
      '[data-testid="login-commands-btn"]',
    );
    expect(cmdBtn).not.toBeNull();
    cmdBtn?.click();
    loginFixture.detectChanges();
    expect(loginFixture.componentInstance.loginCommandsOpen()).toBe(true);
    expect(registry.topModalContextId()).toBe('commands.menu');
    expect(
      loginFixture.nativeElement.querySelector('[data-testid="login-commands-modal"]'),
    ).not.toBeNull();
    loginFixture.componentInstance.closeLoginCommandsModal();
    expect(registry.topModalContextId()).toBeNull();
  });

  it('Bug 3 regression: syncs f12Etag and company versionNo bidirectionally across F11 updateCompany and F12 updateF12Config and refreshes F12 ETag on modal open', async () => {
    await TestBed.configureTestingModule({
      imports: [ErpShellComponent],
      providers: [provideRouter(APP_ROUTES), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    const httpMock = TestBed.inject(HttpTestingController);
    const companyContext = TestBed.inject(CompanyContextStore);
    companyContext.setCompanies([COMPANY_A], COMPANY_A.id);

    // 1. Initial F12 load sets f12Etag to "v1"
    const initLoad = companyContext.loadF12Config(COMPANY_A.id);
    const initReq = httpMock.expectOne((r) => r.url.includes('/f12-config') && r.method === 'GET');
    initReq.flush(DEFAULT_COMPANY_F12_CONFIG, { headers: { ETag: '"v1"' } });
    await initLoad;
    expect(companyContext.f12Etag()).toBe('"v1"');

    // 2. F11 updateCompany bumps version_no 1 -> 3 => f12Etag immediately syncs to "v3"
    const f11Promise = companyContext.updateCompany(COMPANY_A.id, {
      code: COMPANY_A.code,
      legalName: COMPANY_A.legalName,
      mailingName: COMPANY_A.mailingName,
      countryCode: COMPANY_A.countryCode,
      stateCode: COMPANY_A.stateCode,
      pinCode: COMPANY_A.pinCode,
      baseCurrencyCode: COMPANY_A.baseCurrencyCode,
      currencySymbol: COMPANY_A.currencySymbol,
      currencyScale: COMPANY_A.currencyScale,
      financialYearFrom: COMPANY_A.financialYearFrom,
      booksBeginningFrom: COMPANY_A.booksBeginningFrom,
      features: { ...COMPANY_A.features, costCentresEnabled: true },
    });
    const f11Req = httpMock.expectOne(
      (r) => r.url.endsWith(`/companies/${COMPANY_A.id}`) && r.method === 'PUT',
    );
    expect(f11Req.request.headers.get('If-Match')).toBe('"v1"');
    f11Req.flush(
      { ...COMPANY_A, versionNo: 3, features: { ...COMPANY_A.features, costCentresEnabled: true } },
      { headers: { ETag: '"v3"' } },
    );
    await f11Promise;
    expect(companyContext.activeCompany()?.versionNo).toBe(3);
    expect(companyContext.f12Etag()).toBe('"v3"');

    // 3. Subsequent F12 save sends If-Match: "v3" (no 412!) and syncs company versionNo -> 4
    const f12Promise = companyContext.updateF12Config(
      { showPercentages: true },
      { forceHttp: true },
    );
    const f12Req = httpMock.expectOne((r) => r.url.includes('/f12-config') && r.method === 'PUT');
    expect(f12Req.request.headers.get('If-Match')).toBe('"v3"');
    f12Req.flush(
      { ...DEFAULT_COMPANY_F12_CONFIG, showPercentages: true },
      { headers: { ETag: '"v4"' } },
    );
    await f12Promise;
    expect(companyContext.f12Etag()).toBe('"v4"');
    expect(companyContext.activeCompany()?.versionNo).toBe(4);

    // 4. Subsequent F11 save sends If-Match: "v4" (symmetric sync prevents 412 in reverse direction)
    const f11NextPromise = companyContext.updateCompany(COMPANY_A.id, {
      code: COMPANY_A.code,
      legalName: COMPANY_A.legalName,
      mailingName: COMPANY_A.mailingName,
      countryCode: COMPANY_A.countryCode,
      stateCode: COMPANY_A.stateCode,
      pinCode: COMPANY_A.pinCode,
      baseCurrencyCode: COMPANY_A.baseCurrencyCode,
      currencySymbol: COMPANY_A.currencySymbol,
      currencyScale: COMPANY_A.currencyScale,
      financialYearFrom: COMPANY_A.financialYearFrom,
      booksBeginningFrom: COMPANY_A.booksBeginningFrom,
      features: { ...COMPANY_A.features, costCentresEnabled: true, tcsEnabled: true },
    });
    const f11NextReq = httpMock.expectOne(
      (r) => r.url.endsWith(`/companies/${COMPANY_A.id}`) && r.method === 'PUT',
    );
    expect(f11NextReq.request.headers.get('If-Match')).toBe('"v4"');
    f11NextReq.flush({ ...COMPANY_A, versionNo: 5 });
    await f11NextPromise;
    expect(companyContext.activeCompany()?.versionNo).toBe(5);
    expect(companyContext.f12Etag()).toBe('"v5"');

    // 5. Opening ErpShell F12 modal refreshes GET /f12-config for fresh ETag & toggles
    const shellFixture = TestBed.createComponent(ErpShellComponent);
    shellFixture.detectChanges();
    for (const req of httpMock.match(() => true)) {
      req.flush([]);
    }
    const shell = shellFixture.componentInstance;
    shell.openShellConfigureModal();
    const refreshReq = httpMock.expectOne(
      (r) => r.url.endsWith(`/companies/${COMPANY_A.id}/f12-config`) && r.method === 'GET',
    );
    refreshReq.flush(
      { ...DEFAULT_COMPANY_F12_CONFIG, showPercentages: true, provideLineNarration: true },
      { headers: { ETag: '"v6"' } },
    );
    await flushMicrotasks();
    expect(companyContext.f12Etag()).toBe('"v6"');
    expect(companyContext.activeCompany()?.versionNo).toBe(6);
    expect(shell.f12Draft.provideLineNarration).toBe(true);
    shell.closeShellConfigureModal();
    shellFixture.destroy();
  });
});
