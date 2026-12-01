# MoneyCraft 1.0.0 / 1.1.0 — Wave 1 Clean-Room Parity Gap Matrix (`PARITY_GAP_MATRIX.md`)

> **Wave**: Wave 1 — Startup, Auth/PKCE/TLS, Company Lifecycle (`Alt+F3`/`Create`/`F11`/`Alter`/`F3`/`Ctrl+F3`/`F2`/`Alt+F2`/`F12`), 3-Level Gateway, All 10 Top Omni-Bar Menus, Global Shortcuts (`Alt+G`/`Ctrl+G`/`Alt+F`/`Ctrl+F`), 6-Layer `Escape`, `KEY-001`/`KEY-002`, `schemaVersion: 2` Preferences & `F1` Contextual Help
> **Audit Methodology**: Direct inspection of live implementation handlers, controllers, services, DTOs, Angular templates/stores/registries, and Swing frames/panels/registries/vaults/clients (NOT comments, docstrings, or mocked unit tests).
> **Status Taxonomy**: `PASS` | `PARTIAL` | `MISSING` | `BEHAVIOR_DRIFT` (`N/A` used strictly where a layer has no ownership of a client-only UI surface).

---

## 1. Executive Summary & Prioritized Gap Totals

| Owning Layer | Owner Sub-Agent | P0 (Blocker / Data Loss / Security / Dead UX) | P1 (Contract / Parity Drift / Incomplete Feature) | P2 (Consistency / Polish / Secondary Hardening) | Total Gaps |
|---|---|---|---|---|---|
| **Server (`server/`)** | `mc-spring-backend-engineer` | **1** | **3** | **2** | **6** |
| **Web (`ui/`)** | `mc-angular-ux-engineer` | **5** | **8** | **1** | **14** |
| **Swing Desktop (`desktop/`)** | `mc-swing-desktop-engineer` | **11** | **5** | **1** | **17** |
| **Wave 1 Total** | — | **17** | **16** | **4** | **37** |

> **Critical Systemic Finding**: Swing (`desktop/`) contains numerous JUnit-callable programmatic methods (`dispatchKeyToActiveModal`, `triggerGatewayMnemonic`, `handleEscapeKey`, `openF11CompanyFeaturesModal`, `openContextDateDialogModal`, `openReportFiltersModal`, `openCommandsMenuModal`, `triggerGoToOverlay`) that satisfy headless unit assertions while being **non-functional or hardcoded stubs in a live Swing window** (zero `KeyEventDispatcher`/`KeyListener` wiring, `Escape` blocked whenever `!modalStack.isEmpty()`, zero form fields in F11/F2/Alt+F2/SmartFind/Keyboard Settings, and `Alt+K..P` setting strings without opening dropdowns). Web (`ui/`) has substantially richer UI coverage, but exhibits 5 critical `P0` defects: multi-user company context leakage on logout (`AuthStore.logout`), unguarded `Ctrl+G` Switch To data loss, broken synchronous save-draft flow in `editor.dirty`, broken `Alt+G` originating-cell focus restoration + SmartFind phantom stack pollution, and destructive `Shut Company` that erases the company from the selectable catalog.

---

## 2. Master Wave 1 Parity Audit Table

| ID | Category | Reference Behavior | Server (`server/`) | Web (`ui/`) | Swing (`desktop/`) | Overall Status | Severity | Owner Agent | Concrete Verification Criteria |
|---|---|---|---|---|---|---|---|---|---|
| `WF-SHL-001` | Bootstrap | System probe `/system/status`, Owner setup ceremony, Argon2id 12+ char, one-time `MCRK-` receipt, optional Passkey | `PASS` | `PASS` | `PARTIAL` (probes status only; setup browser-based) | `PASS` (Web/Server) | — | `mc-parity-workflow-verifier` | E2E: `UNINITIALISED -> /setup -> ACTIVE`; second `/initialise` returns `409 MC-SYSTEM-ALREADY-INITIALISED`. |
| `WF-SHL-002` | Web Auth | Password (Argon2id + 10-try lockout), FIDO2 Passkey, Enterprise OIDC PKCE, `nativeAuthorize` bridge across all 3 auth paths + non-root context path + Login `Commands` | `PARTIAL` (`GAP-W1-SRV-006`) | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-006`, `GAP-W1-WEB-014`) | `N/A` | `BEHAVIOR_DRIFT` | **P1** | `mc-angular-ux-engineer`, `mc-spring-backend-engineer` | Playwright: Swing OIDC external-browser sign-in preserves `nativeAuthorize` through `/auth/oidc/callback` under `/moneycraft` context path; Login shows `Commands` control. |
| `WF-SHL-003` | Swing Auth/TLS | External browser OAuth2/PKCE S256, strict JWS verification, OS Keychain/DPAPI/SecretService without CLI leak, refresh on relaunch, Private-CA TLS, context-path preservation | `PARTIAL` (`GAP-W1-SRV-006`) | `N/A` | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-010`, `GAP-W1-SWG-013`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer` | JUnit + Live Swing: restart with empty `InMemoryAccessTokenHolder` triggers `rotateRefreshToken` (never sends `"REFRESH_REQUIRED..."` Bearer); missing JWKS key rejects `id_token`; macOS Keychain passes secret via stdin/keychain API (not `-w` arg); `/moneycraft` path preserved. |
| `WF-SHL-004` | Startup Select Company | Post-login `Select Company` (`company.initial` / `Alt+F3`) with live search filter, keyboard row selection, Open selected, Create, Alter, `.1800` Migrate | `PASS` | `PARTIAL` (`GAP-W1-WEB-007`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-003`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` | Web & Swing: Typing filters table live; `ArrowDown` + `Enter`/`O` opens highlighted row (NOT stale company); Gateway L1 keys inactive when 0 companies open. |
| `WF-SHL-005` | Create Company + Post-Create F11 | Full Tally fields (Address, State across 37 Indian states, Pincode, Phone, Email, PAN, FY/Books, Currency) -> `201 Created` -> Auto Post-Create `F11` modal (`Ctrl+A` accepts F11, not form!) | `BEHAVIOR_DRIFT` (`GAP-W1-SRV-001`) | `PARTIAL` (`GAP-W1-WEB-012`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-002`, `GAP-W1-SWG-003`) | `BEHAVIOR_DRIFT` | **P0** | `mc-spring-backend-engineer`, `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | Integration + E2E: Create company with Address/State(07 Delhi)/Phone/Email/PAN -> confirm Post-Create F11 with `Ctrl+A` -> `GET /companies/{id}` retains exact Address, `"Delhi"`, Phone, Email, PAN, and chosen F11 toggles. |
| `WF-SHL-006` | Alter Company & Ongoing F11 | `Alt+K -> Alter` & `F11` modal edit real company metadata & GST/e-Way threshold with `If-Match`, Mod-36 GSTIN error display, zero silent close, zero data wipe | `BEHAVIOR_DRIFT` (`GAP-W1-SRV-001`) | `PARTIAL` (`GAP-W1-WEB-012`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-002`, `GAP-W1-SWG-003`, `GAP-W1-SWG-017`) | `BEHAVIOR_DRIFT` | **P0** | `mc-spring-backend-engineer`, `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` | Integration + E2E: Toggling a single F11 flag via `PUT /companies/{id}` preserves `addressLines`/`stateName`/`pincode`/`telephone`/`email`/`pan`; invalid GSTIN keeps modal open with inline ProblemDetail error; Alter works in Swing and when already on `/app/companies` in Web. |
| `WF-SHL-007` | Change (`F3`), Select (`Alt+F3`) & Shut (`Ctrl+F3`) | Distinct `F3` switcher vs `Alt+F3` full hub; `Ctrl+F3` checks `editor.dirty`, removes from open-session list ONLY (company remains re-selectable in `Select Company`) | `PASS` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-005`, `GAP-W1-WEB-010`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-003`, `GAP-W1-SWG-008`) | `BEHAVIOR_DRIFT` | **P0** | `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | E2E: Edit voucher dirty -> `Ctrl+F3` opens `editor.dirty`; after Discard + Shut of sole company, `Select Company` still lists company and re-opens it cleanly without page reload. |
| `WF-SHL-008` | Date (`F2`), Period (`Alt+F2`) & Fiscal Periods | Editable date/period inputs validating `toDate >= fromDate` and period locks (`OPEN`/`SOFT_LOCKED`/`CLOSED`), immediately refreshing active vouchers & reports | `PASS` | `PASS` (Web `F2`/`Alt+F2` modals work) | `MISSING` (`GAP-W1-SWG-004`) | `MISSING` (Swing) | **P0** | `mc-swing-desktop-engineer` | Live Swing test: `F2` opens editable date field, accepts `2026-06-15`, updates voucher/status date; `Alt+F2` opens editable From/To date fields, rejects `to < from`, updates Trial Balance query params. |
| `WF-SHL-009` | Screen Configuration (`F12`) | Context-sensitive `F12` modal hydrated from `GET /companies/{id}/f12-config` covering all 31 `CompanyF12ConfigDto` flags, persisted via `PUT /f12-config` with admin RBAC + `If-Match` | `PARTIAL` (`GAP-W1-SRV-004`) | `PARTIAL` (`GAP-W1-WEB-012`) | `MISSING` (`GAP-W1-SWG-005`) | `MISSING` (Swing) / `PARTIAL` (Web/Server) | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer`, `mc-spring-backend-engineer` | Server: Viewer receives `403` on `PUT /f12-config`; stale `If-Match` returns `412`. Web & Swing: Selecting company calls `GET /f12-config`; `F12` edits all 31 flags and persists across reload. |
| `WF-SHL-010` / `MENU-L1..L3` | 3-Level Cascading Gateway | Full L1->L2->L3 tree (`DOC-59 §2.3`), live keyboard arrows/Enter/mnemonics, distinct Create vs Alter modes, Show More/Inactive, F11 prompt, zero misdirected stubs | `PASS` | `PARTIAL` (`GAP-W1-WEB-013`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-001`, `GAP-W1-SWG-016`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` | Live Swing + Web Playwright: Physical keystrokes `D -> A -> L` drill L1->L2->L3->Ledger Vouchers; `C -> Ledger` vs `A -> Ledger` open distinct Create/Alter modes; zero stub routes (`Budget != /groups`). |
| `WF-SHL-011` / `MENU-TOP-001..010` | All 10 Top Omni-Bar Menus | `Alt+K/Y/Z/O/E/M/P` open real dropdowns; all `DOC-59 §2.2` items present & route to real screens; `Ctrl+P` prints directly; Print Config distinct from F12 | `PASS` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-010`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-008`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` | Live Swing: `Alt+K` visually opens `Company` `JPopupMenu`. Web & Swing: Every Top Bar item opens its real screen (Backup != Migration, Split != Alter Company, Print Config != F12). |
| `WF-SHL-012` / `KEY-SHL-009` | `Alt+G` (`Go To`) Depth-8 Stack | Fuzzy launcher captures originating cell BEFORE focus shift, pushes up to depth 8 non-destructively, `<16ms` restore of draft/scroll/focus on `Esc` | `N/A` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-004`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-006`) | `BEHAVIOR_DRIFT` | **P0** | `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | Playwright + Swing: Focus voucher line 2 amount cell -> `Alt+G` -> search `"Balance Sheet"` -> `Enter` -> push up to 8 -> 9th blocked -> `Esc` unwinds & restores focus directly on voucher line 2 amount cell in `<16ms`. |
| `WF-SHL-013` / `KEY-SHL-010` | `Ctrl+G` (`Switch To`) & `editor.dirty` | Fuzzy switcher invokes 3-way `editor.dirty` (`Save draft` / `Discard` / `Stay`) when dirty; `Save draft` awaits async HTTP confirmation before navigating | `PASS` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-002`, `GAP-W1-WEB-003`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-006`) | `BEHAVIOR_DRIFT` | **P0** | `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | Playwright + Swing: Type dirty voucher -> `Ctrl+G` -> select Trial Balance -> `editor.dirty` opens -> press `s` -> HTTP POST succeeds -> automatically navigates to Trial Balance with voucher persisted. |
| `WF-SHL-014` / `KEY-SHL-011` | `SmartFind` (`Alt+F`/`Ctrl+F`) | Searchable modal across Ledgers/Items/Vouchers/GSTINs/Batches/CostCentres, `Alt+S` scope toggle (`ALL_OPEN_COMPANIES`), double `Ctrl+F` Web passthrough, canonical `/app/...` routes, zero phantom stack | `PARTIAL` (`GAP-W1-SRV-005`) | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-004`) | `MISSING` (`GAP-W1-SWG-007`) | `MISSING` (Swing) / `BEHAVIOR_DRIFT` (Web) | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer`, `mc-spring-backend-engineer` | Web & Swing: `Alt+F` opens SmartFind -> type query -> toggle `Alt+S` -> open match -> `navStack.depth() === 0` when clean; cross-company match switches company before opening; `Esc` steps back cleanly. |
| `WF-SHL-015` / `ESC-L1..L6` / `KEY-001..002` | 6-Layer `Escape`, `KEY-001/002`, `request.uncertain`, `commands.menu` | Exact 6-layer Esc priority; `request.uncertain` Esc no-op + Check-before-Retry; searchable 13-row `commands.menu`; live Swing modal key dispatch; all modals registered in `KEY-001` | `PASS` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-008`, `GAP-W1-WEB-014`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-001`, `GAP-W1-SWG-007`, `GAP-W1-SWG-009`) | `BEHAVIOR_DRIFT` | **P0** | `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` | Live Swing + Web: Physical `Esc` closes Help -> Dropdown -> Modal -> `Alt+G` -> Gateway -> Dirty; physical `Esc` inside `request.uncertain` does NOT close modal AND does NOT pop `Alt+G`; `Retry original` disabled until `Check status` runs; `commands.menu` filters 13 real commands. |
| `KEY-SHL-001..032` | Global Shortcuts & Collision Matrix | Zero browser collisions (`Alt+T`, `Ctrl+Alt+F`, `Ctrl+Shift+R`, `Ctrl+Alt+N`), zero duplicate registry bindings, Swing platform mask `[SW-S05]` | `N/A` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-010`, `GAP-W1-WEB-011`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-015`) | `BEHAVIOR_DRIFT` | **P1** | `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | Automated Registry Collision Test (Web + Swing): Zero duplicate primary/alt chord pairs within same scope; right-rail shows `Alt+T`, bottom bar shows `Ctrl+Alt+F`; Swing macOS menu uses `Toolkit.getMenuShortcutKeyMaskEx()`. |
| `WF-SHL-016` | `schemaVersion: 2` Preferences & Theming | `Light/Dark/System` (live OS detection), `75%..200%` live scaling, closed keyboard registry validation, 412 conflict contract alignment, off-EDT Swing save, full Keyboard Settings modal | `PARTIAL` (`GAP-W1-SRV-002`, `GAP-W1-SRV-003`) | `PARTIAL` (`GAP-W1-SRV-003`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-012`, `GAP-W1-SWG-017`) | `BEHAVIOR_DRIFT` | **P1** | `mc-spring-backend-engineer`, `mc-swing-desktop-engineer`, `mc-angular-ux-engineer` | Server: `PATCH /me/ui-preferences` with unknown `commandId` returns `400`; 412 payload parsed by Web & Swing without extra GET. Swing: Dark mode & 150% scale repaint live tree; `PATCH` runs off-EDT (`!isEventDispatchThread()`); Keyboard Settings modal edits mode/profile/overrides. |
| `WF-SHL-017` / `HELP-110-001..026` | `F1` Contextual Help | Context-sensitive `HELP-110-001..025` resolution on `F1`; unified `HELP-110-026` (Shortcuts) + `HELP-110-027` (Swing devices); `Esc` closes Help ONLY (`HELP-A`) | `N/A` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-009`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-014`) | `BEHAVIOR_DRIFT` | **P1** | `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | Playwright + Swing: Press `F1` on Voucher Entry -> opens `HELP-110-008`; on Trial Balance -> `HELP-110-011`; on F11 -> `HELP-110-004`; `Help -> Keyboard Shortcuts` opens `HELP-110-026` on both clients; `Esc` closes Help without closing F11 modal. |
| `WF-SHL-018` | Sign-Out, Isolation & OS Window Lifecycle | Full multi-user reset on logout (User A -> User B zero bleed); Swing `WindowListener` enforces dirty/uncertain guard, Windows/Linux token wipe, macOS hide & Dock reopen | `PASS` | `BEHAVIOR_DRIFT` (`GAP-W1-WEB-001`) | `BEHAVIOR_DRIFT` (`GAP-W1-SWG-010`, `GAP-W1-SWG-011`) | `BEHAVIOR_DRIFT` | **P0** | `mc-angular-ux-engineer`, `mc-swing-desktop-engineer` | Playwright: User A signs in -> opens Company A -> logs out -> User B signs in -> sees ONLY Company B (`CompanyContextStore` reset). Swing: Click OS close button with dirty voucher -> `editor.dirty` blocks close; on macOS clean close hides window & Dock reopen re-shows and refreshes token. |

---

## 3. Detailed Evidence-Cited Gap Ledger (Partitioned by Owning Layer)

---

### Layer A — Server (`moneycraft-target/server/`) — Owner: `mc-spring-backend-engineer`

#### `GAP-W1-SRV-001` [P0 | `BEHAVIOR_DRIFT` — Persistent Data Loss on Company Alter / F11]
- **Spec IDs**: `WF-SHL-005`, `WF-SHL-006`
- **Evidence Citations**:
  - `server/src/main/resources/db/migration/V001__business_foundation_and_audit.sql:114-144` (`mc_company` stores `address_lines`, `state_name`, `pincode`, `telephone`, `email`, `website`, `pan_siv`, `pan_plain_masked`, `cin`, `tcs_enabled`, `payroll_enabled`)
  - `server/src/main/java/com/raster/moneycraft/foundation/company/CompanyDtos.java:146-184` (`CreateOrUpdateCompanyRequest` omits `telephone`, `email`, `website`, `pan`, `cin`, `tcsEnabled`, `payrollEnabled`; `CompanySummaryDto` omits ALL of those PLUS `addressLines`, `stateName`, `pincode`)
  - `server/src/main/java/com/raster/moneycraft/foundation/company/CompanyService.java:806-831, 879-896, 940-957, 985, 1278-1285`
- **Root Cause & Real Impact**:
  1. `GET /api/v1/companies` and `GET /api/v1/companies/{id}` do not return `addressLines`, `stateName`, `pincode`, `telephone`, `email`, `pan`, `cin`, `tcsEnabled`, or `payrollEnabled`, making it impossible for Web or Swing to hydrate Alter Company or F11 forms accurately.
  2. When either client submits `PUT /api/v1/companies/{id}` to toggle an F11 feature without resending `addressLines` (which it never received from GET!), `CompanyService.java:985` normalizes `null -> ""` and **overwrites `mc_company.address_lines = ''` in PostgreSQL**, permanently destroying the company's legal address.
  3. `CompanyService.java:1278-1285` (`defaultStateLabel`) only maps 3 Indian state codes (`27`, `29`, `33`); any company in Delhi (`07`), Gujarat (`24`), Telangana (`36`), West Bengal (`19`), etc. has its `state_name` overwritten with `"State-07"`!
- **Verification Criteria**: Integration test against PG18 creates a company in state `07` (`Delhi`) with `addressLines`, `pincode`, `telephone`, `email`, `pan`, then executes `PUT /api/v1/companies/{id}` toggling only `features.tdsEnabled = true` (omitting optional address fields) and asserts `GET /api/v1/companies/{id}` returns identical `addressLines`, `stateName = "Delhi"`, `pincode`, `telephone`, `email`, masked `pan`, and `tdsEnabled = true`.

#### `GAP-W1-SRV-002` [P1 | `PARTIAL` — Missing Closed Keyboard Registry Validation]
- **Spec IDs**: `WF-SHL-016`, `DOC-52 §2`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/foundation/preferences/UiPreferencesService.java:599-677` (`validateClosedKeyboardNode`)
- **Root Cause & Real Impact**: `DOC-52 §2` mandates rejecting unknown `contextId`, `commandId`, `chordId`, and `profileId` values against the closed baseline keyboard registry. `validateClosedKeyboardNode` only validates length `1..128` and non-control characters, admitting arbitrary bogus context/command/profile IDs into `ma_principal_ui_preferences`.
- **Verification Criteria**: `PATCH /api/v1/me/ui-preferences` with unknown `contextId: "fake.ctx"`, unknown `commandId: "fake.cmd"`, or unknown `profileId: "unknown-profile"` returns `400 Bad Request` (`MC-PREFS-KEYBOARD-INVALID`); valid canonical IDs succeed with `200 OK`.

#### `GAP-W1-SRV-003` [P1 | `BEHAVIOR_DRIFT` — 412 Conflict Payload Schema Mismatch]
- **Spec IDs**: `WF-SHL-016`, `DOC-52 §2`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/foundation/preferences/UiPreferencesService.java:252-258` (emits `serverCurrent`, `serverRevision`, `serverEtag`, `subjectScope`)
  - `ui/src/app/core/preferences/ui-preferences.service.ts:989-1006` (reads `current.preferences` / `current.revision`)
- **Root Cause & Real Impact**: Server and Web disagree on the RFC 9457 extension property names for `412 Precondition Failed` preference conflicts, causing Web to miss embedded latest preferences and trigger unnecessary fallback fetches (and Swing drops them entirely in `parseProblemException`).
- **Verification Criteria**: Standardize canonical `412` ProblemDetail properties (e.g., `current` envelope matching `UiPreferencesEnvelopeDto` + `serverEtag`) and verify both Web and Swing hydrate the conflict dialog directly from the `412` response body without an extra `GET`.

#### `GAP-W1-SRV-004` [P1 | `PARTIAL` — `PUT /f12-config` Lacks Admin RBAC & Optimistic Concurrency]
- **Spec IDs**: `WF-SHL-009`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/foundation/company/CompanyController.java:97-104`
  - `server/src/main/java/com/raster/moneycraft/foundation/company/CompanyService.java:1084-1145`
- **Root Cause & Real Impact**: `updateF12Config` checks only `requireCompanyAccess`, permitting read-only `VIEWER` principals to mutate company-wide F12 accounting/report configuration, and accepts no `If-Match` / `versionNo` header (silently clobbering concurrent edits).
- **Verification Criteria**: `PUT /api/v1/companies/{id}/f12-config` returns `403 Forbidden` for `VIEWER`, returns `ETag` on `GET`/`PUT`, and returns `412 Precondition Failed` on stale `If-Match`.

#### `GAP-W1-SRV-005` [P2 | `BEHAVIOR_DRIFT` — SmartFind Emits Non-Canonical Root-Relative Routes]
- **Spec IDs**: `WF-SHL-014`, `ESC-L5`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/reporting/service/SmartFindService.java:152, 185, 232, 302, 340, 377`
  - `ui/src/app/shell/erp-shell.component.ts:4366-4368` (`stepBackRouteToTallyParent` only matches `/app/masters/` and `/app/inventory/`)
- **Root Cause & Real Impact**: SmartFind returns `/masters/ledgers`, `/vouchers/{id}`, `/statutory/gst-registrations` instead of `/app/masters/ledgers`, `/app/vouchers/{id}`, `/app/statutory/gst-registrations`, breaking Gateway parent step-back on `Esc` after opening a SmartFind match.
- **Verification Criteria**: SmartFind results emit canonical `/app/...` paths (and Web `stepBackRouteToTallyParent` handles all child paths cleanly).

#### `GAP-W1-SRV-006` [P2 | `PARTIAL` — Native OAuth Redirect Context-Path Portability]
- **Spec IDs**: `WF-SHL-002`, `WF-SHL-003`
- **Evidence Citations**:
  - `server/src/main/java/com/raster/moneycraft/foundation/auth/NativeOAuthController.java` (redirects unauthenticated `/authorize` to `/login?nativeAuthorize=...`)
- **Root Cause & Real Impact**: When deployed as a WAR under a non-root Tomcat 11 / WildFly 42 context path (e.g., `/moneycraft`), redirecting to root `/login` and `/api/v1/...` without prepending `request.getContextPath()` breaks external-browser PKCE login.
- **Verification Criteria**: MockMvc/WAR test with `contextPath = "/moneycraft"` confirms `/moneycraft/api/v1/auth/native/authorize` redirects to `/moneycraft/login?nativeAuthorize=%2Fmoneycraft%2Fapi%2Fv1%2Fauth%2Fnative%2Fauthorize...`.

---

### Layer B — Web Client (`moneycraft-target/ui/`) — Owner: `mc-angular-ux-engineer`

#### `GAP-W1-WEB-001` [P0 | `BEHAVIOR_DRIFT` — Multi-User Company Context Leakage on Logout]
- **Spec IDs**: `WF-SHL-018`, `WF-SHL-016`, `DOC-50 §7`
- **Evidence Citations**:
  - `ui/src/app/core/auth/auth.store.ts:180-194` (`logout()` never resets `CompanyContextStore`, `NavigationStackStore`, or `SmartFindStore`)
  - `ui/src/app/core/auth/permission.guard.ts:39` & `ui/src/app/shell/erp-shell.component.ts:3085` (skip `loadCompanies()` when `companiesLoaded()` is still `true`)
- **Root Cause & Real Impact**: When User A logs out and User B logs in within the same browser tab, `CompanyContextStore` still holds User A's `openCompanies`, `activeCompanyId`, `periods`, `f12Config`, `hasUnsavedDraft`, and `sessionStorage['mc.activeCompanyId']` with `companiesLoaded() === true`. User B immediately sees User A's company names and active company context!
- **Verification Criteria**: Playwright E2E test signs in as User A (Company A), signs out, signs in as User B (Company B), and verifies `CompanyContextStore` reloads fresh from `/api/v1/companies` with zero trace of Company A in memory or `sessionStorage`.

#### `GAP-W1-WEB-002` [P0 | `BEHAVIOR_DRIFT` — `Ctrl+G` (`Switch To`) Bypasses `editor.dirty` Guard (Silent Data Loss)]
- **Spec IDs**: `WF-SHL-013`, `KEY-SHL-010`, `DOC-59 §2.2, §3.3`
- **Evidence Citations**:
  - `ui/src/app/shared/components/go-to-palette/go-to-palette.component.ts:344-359` (`activateDestination` when `mode === 'SWITCH_TO'` calls `navStack.clear()` and `router.navigateByUrl(...)` without checking `companyContext.hasUnsavedDraft()`)
  - `ui/src/app/shell/erp-shell.component.ts:4147-4150` (`switchWorkspaceFromOverlay` navigates directly without checking `hasUnsavedDraft()`)
- **Root Cause & Real Impact**: Typing an unsaved voucher and pressing `Ctrl+G` -> selecting Trial Balance silently destroys all unsaved voucher entries without ever displaying the 3-way `editor.dirty` modal.
- **Verification Criteria**: Playwright E2E test dirties a voucher, presses `Ctrl+G`, selects Trial Balance, and asserts `editor.dirty` opens (`Save draft / Discard / Stay`) and retains unsaved voucher lines on `Stay` (`t` or `Esc`).

#### `GAP-W1-WEB-003` [P0 | `BEHAVIOR_DRIFT` — `editor.dirty` `Save draft` Fails Synchronously Before Async HTTP Save]
- **Spec IDs**: `WF-SHL-013`, `DOC-45 §2`
- **Evidence Citations**:
  - `ui/src/app/shell/erp-shell.component.ts:3514-3524` (`saveDraftFromDirtyDialog`)
- **Root Cause & Real Impact**: `saveDraftFromDirtyDialog()` calls `this.triggerCommand('screen.accept')` and on the **very next synchronous line** checks `if (!this.companyContext.hasUnsavedDraft())`. Because voucher saving is an asynchronous HTTP `POST`/`PUT`, `hasUnsavedDraft()` is ALWAYS still `true` synchronously, so `Save draft` ALWAYS shows `"Draft requires attention..."`, closes `editor.dirty`, and NEVER completes the recorded navigation!
- **Verification Criteria**: Playwright E2E test dirties a valid balanced voucher, triggers `editor.dirty` via `Esc` or `Ctrl+G`, presses `s` (`Save draft`), waits for real `POST /api/v1/companies/{id}/vouchers` `201 Created`, and verifies `editor.dirty` closes and pending navigation completes automatically; if invalid, stays on editor displaying validation error.

#### `GAP-W1-WEB-004` [P0 | `BEHAVIOR_DRIFT` — Broken `Alt+G` Focus Restore & SmartFind Phantom Stack Pollution]
- **Spec IDs**: `WF-SHL-012`, `WF-SHL-014`, `KEY-SHL-009`, `KEY-SHL-011`, `ESC-L4`
- **Evidence Citations**:
  - `ui/src/app/shared/components/go-to-palette/go-to-palette.component.ts:292-294, 345-350` (focuses modal `#searchInput` on open BEFORE calling `navStack.push()`, so `captureActiveElementId()` captures the soon-destroyed modal input instead of the originating voucher/report cell)
  - `ui/src/app/shared/components/smart-find-modal/smart-find-modal.component.ts:411-432` (calls `navStack.push(..., { viaSmartFind: '1' })` even when `isDirty === false`, polluting `navStack.depth()` and `hasOverlays()`, and when `isDirty === true` pushes cross-company route without switching active company)
- **Root Cause & Real Impact**:
  1. Pressing `Alt+G` from a voucher amount cell and pressing `Esc` NEVER returns focus to that voucher cell.
  2. Opening ANY SmartFind result on a clean screen leaves `navStack.depth() === 1`, displaying a false `1` badge on `Alt+G`, disabling `F4`–`F10` voucher jumps (`canJumpToGlobalVoucher()`), and eating the next `Esc` keystroke.
  3. Opening a cross-company SmartFind result while dirty navigates to another company's UUID under the wrong active company (404).
- **Verification Criteria**: Playwright E2E asserts: (a) `Alt+G -> Trial Balance -> Esc` returns `document.activeElement` directly to originating voucher input cell in `<16ms`; (b) `Alt+F -> Ledger match -> Enter` on clean screen leaves `navStack.depth() === 0` and `F4`–`F10` working; (c) cross-company SmartFind match switches company cleanly (or prompts `editor.dirty` if dirty).

#### `GAP-W1-WEB-005` [P0 | `BEHAVIOR_DRIFT` — `Shut Company` Permanently Erases Company from Selectable List & Skips Dirty Check]
- **Spec IDs**: `WF-SHL-007`, `WF-SHL-004`, `KEY-SHL-006`
- **Evidence Citations**:
  - `ui/src/app/state/company-context.store.ts:480-486` (`shutCompany` filters the company out of `openCompaniesSignal` and does not clear `sessionStorage['mc.activeCompanyId']`)
  - `ui/src/app/features/companies/company-hub.component.ts:125` (shuts without checking `hasUnsavedDraft()`)
- **Root Cause & Real Impact**: Because `openCompanies()` doubles as the entire list of companies in `Select Company`, shutting the sole company leaves an empty list so the user CANNOT re-select that company without a full browser reload! And shutting from Company Hub bypasses `editor.dirty`.
- **Verification Criteria**: Maintain separate `authorizedCompanies` vs `openCompanyIds` state; shutting a company removes it from `openCompanyIds`, clears `sessionStorage['mc.activeCompanyId']` if active, invokes `editor.dirty` if dirty, and keeps it immediately selectable in `Select Company` (`Alt+F3`).

#### `GAP-W1-WEB-006` [P1 | `BEHAVIOR_DRIFT` — Swing Native PKCE Bridge Dropped on OIDC & Fails Under Non-Root Context Path]
- **Spec IDs**: `WF-SHL-002`, `WF-SHL-003`
- **Evidence Citations**:
  - `ui/src/app/features/auth/login.component.ts:491-504, 511-524` (checks `startsWith('/api/v1/auth/native/authorize')` without context path; never persists `nativeAuthorize` across OIDC redirect)
  - `ui/src/app/features/auth/oidc-callback.component.ts:57-64` (always redirects to `/app/gateway`, ignoring `nativeAuthorize`)
- **Root Cause & Real Impact**: Enterprise OIDC users signing into the Swing Desktop client get dropped onto the Web Gateway instead of completing the loopback PKCE redirect, and non-root Tomcat/WildFly context paths reject the redirect path.
- **Verification Criteria**: Persist validated `nativeAuthorize` in `sessionStorage` before OIDC redirect, validate against `runtimeConfig.apiBasePath + '/auth/native/authorize'`, and complete redirect in `oidc-callback.component.ts`.

#### `GAP-W1-WEB-007` [P1 | `PARTIAL` — Startup `Select Company` Auto-Bypassed & Startup Card Not Keyboard-Navigable]
- **Spec IDs**: `WF-SHL-004`, `DOC-59 §2.1`, `DOC-45 §2` (`company.initial`)
- **Evidence Citations**:
  - `ui/src/app/state/company-context.store.ts:403-414` (auto-selects `normalized[0]` on `loadCompanies()`)
  - `ui/src/app/shell/gateway.component.ts:606-658` (startup `Select Company` card lacks search filter, `Alter`/`Shut`, and keyboard row navigation; Gateway L1 keyboard listeners remain active with no company)
- **Root Cause & Real Impact**: Users cannot select a company via keyboard on fresh login or after shutting all companies, and pressing `C`/`V`/`D` on the startup screen erroneously fires Gateway shortcuts.
- **Verification Criteria**: When `activeCompanyId === null`, render keyboard-operable `Select Company` table (search focus + `ArrowUp`/`ArrowDown` + `Enter`/`O` + `Create`/`Alter`/`Migrate`), suppress Gateway L1 shortcuts, and respect Windows-parity startup flow when no remembered session company is active.

#### `GAP-W1-WEB-008` [P1 | `BEHAVIOR_DRIFT` — `request.uncertain` Stub + Esc Fallthrough, `commands.menu` Stubs, Unregistered `KEY-001` Modals]
- **Spec IDs**: `WF-SHL-015`, `ESC-L3`, `KEY-001`, `KEY-002`, `DOC-45 §2–3`
- **Evidence Citations**:
  - `ui/src/app/shell/erp-shell.component.ts:3669-3677` (`checkUncertainStatus` & `retryUncertainOriginal` are toast stubs closing the modal immediately; `Retry original` is not disabled until `Check status` runs)
  - `ui/src/app/shell/erp-shell.component.ts:4325-4334` (`handleGlobalEscape` pops `navStack` BEFORE checking `uncertainWriteModalOpen()`)
  - `ui/src/app/shell/erp-shell.component.ts:1170-1215, 3568-3609` (`commands.menu` has no Search input; `journal.saveDraft`/`approve`/`post` all map to `screen.accept` without enablement predicates; `report.refresh` is a toast stub)
  - `ui/src/app/shell/erp-shell.component.ts:1329, 1740, 2019` & `company-hub.component.ts:696` (F11, F12, API Server, Calculator, Post-Create F11 modals do not call `openModalContext`)
- **Root Cause & Real Impact**: Violates `DOC-45 §2` financial safety rules (`request.uncertain` allows `Esc` to pop underlying overlays and doesn't perform real status verification or original-key replay) and breaks `KEY-001`/`KEY-002` consistency on F11/F12/Calculator/Post-Create modals.
- **Verification Criteria**: Playwright E2E verifies: (a) `request.uncertain` disables `Retry original` until real status check returns; (b) `Esc` during `request.uncertain` with an active `Alt+G` overlay leaves BOTH `request.uncertain` and `Alt+G` untouched; (c) `commands.menu` Search filters 13 predicated commands with real `report.refresh`; (d) F11/F12/Post-Create F11 register `KEY-001` contexts.

#### `GAP-W1-WEB-009` [P1 | `BEHAVIOR_DRIFT` — `F1` Unconditionally Opens `HELP-110-026` Instead of Context-Matched Help]
- **Spec IDs**: `WF-SHL-017`, `KEY-SHL-001`, `DOC-50 §6`, `DOC-59 §3.1`
- **Evidence Citations**:
  - `ui/src/app/shell/erp-shell.component.ts:3135-3137, 4129-4131` (calls `contextualHelp.openGlobalShortcutHelp()`)
- **Root Cause & Real Impact**: Pressing `F1` on Voucher Entry, Trial Balance, GST Returns, or F11 Features always opens the generic shortcut reference (`HELP-110-026`) rather than the screen/modal's specific `HELP-110-001..025` guide.
- **Verification Criteria**: `F1` resolves active modal/focused control/route to matching `HELP-110-001..025` entry; `Help -> Keyboard Shortcut Reference` opens `HELP-110-026`.

#### `GAP-W1-WEB-010` [P1 | `BEHAVIOR_DRIFT` — Top Omni-Bar Misdirected Actions, Missing Items & `Ctrl+P`/`Alt+F3` Conflation]
- **Spec IDs**: `WF-SHL-011`, `MENU-TOP-001..010`, `KEY-SHL-004`, `KEY-SHL-005`, `KEY-SHL-023`, `KEY-SHL-024`
- **Evidence Citations**:
  - `ui/src/app/shell/erp-shell.component.ts` (`Alt+K` merges Change/Select; `Alt+Y`: `data.backup` -> `MIGRATE_1800`, `data.split` -> `company.alter`, `data.path` -> toast; missing `Audit Chain`, `Quarantine Console`, `Fiscal Periods`; `Alt+Z` missing `Gov Portal Profiles`; `Alt+O` missing `.1800` Migrate; `Alt+E` missing `Excel` & `TDS FVU 1.2`; `Alt+P -> print.configure` opens generic F12)
  - `ui/src/app/core/keyboard/shortcut-command.registry.ts:211-219, 767-775` (`F3` & `Alt+F3` both trigger `company.pick`; `Alt+P` & `Ctrl+P` both trigger `menu.print`)
- **Root Cause & Real Impact**: Operators clicking `Backup` land in `.1800 Migration`, clicking `Split Company` land in `Alter Company`, pressing `Ctrl+P` opens a dropdown instead of printing, and pressing `Alt+F3` cannot reach full `Select Company` hub.
- **Verification Criteria**: Every item in `MENU-TOP-001..010` routes to its real view/dialog; `F3` opens `company.pick`, `Alt+F3` opens `/app/companies` hub, `Alt+P` opens Print dropdown, `Ctrl+P` prints current voucher/report PDF directly, `Print Configuration` opens dedicated Print Config dialog.

#### `GAP-W1-WEB-011` [P1 | `BEHAVIOR_DRIFT` — Browser Shortcut Collision Matrix Violations & Internal Registry Collisions]
- **Spec IDs**: `KEY-SHL-016`, `KEY-SHL-027..031`, `DOC-59 §1.3`
- **Evidence Citations**:
  - `ui/src/app/shell/erp-shell.component.ts:3050-3055, 3075` (Right rail advertises `=T=` / `Ctrl+T` for Post-Dated; Bottom bar advertises `=F=` / `Ctrl+F` for Autofill)
  - `ui/src/app/core/keyboard/shortcut-command.registry.ts` (`voucher.repeatNarration` alt `Alt+R` collides with `register.removeLine`; `report.toggleDetailed` alt `Alt+F5` collides with `voucher.debitNote`; `voucher.taxAnalysis` alt `Ctrl+Alt+I` collides with `register.invertSelection`; `report.autoColumn` `Alt+N` overloaded as global Shell Calculator)
- **Root Cause & Real Impact**: Advertised chords trigger Chrome New Tab (`Ctrl+T`) or SmartFind (`Ctrl+F`), and colliding alternates silently shadow one another.
- **Verification Criteria**: Right rail displays `Alt+T`, Bottom bar displays `Ctrl+Alt+F`, Calculator uses `Ctrl+Alt+N` (freeing `Alt+N` for `report.autoColumn`), and unit test asserts zero colliding chords in `ShortcutCommandRegistry`.

#### `GAP-W1-WEB-012` [P1 | `PARTIAL` — Company Hub Fields/Re-Entry/`Ctrl+A` Bug, F11 Silent Errors & Incomplete F12 Hydration]
- **Spec IDs**: `WF-SHL-005`, `WF-SHL-006`, `WF-SHL-009`
- **Evidence Citations**:
  - `ui/src/app/features/companies/company-hub.component.ts:150-278, 696, 1224` (missing `Address`/`Phone`/`Email`/`PAN`; `ngOnInit` reads `queryParamMap` snapshot once so `Alt+K -> Create`/`Alter` while on `/app/companies` is a no-op; `Ctrl+A` during `postCreateF11ModalOpen` submits `saveCompanyForm()` instead of `confirmPostCreateFeatures()`)
  - `ui/src/app/shell/erp-shell.component.ts:1556-1575, 1733-2010, 3998-4038` (Global F11 missing `eWayBillThresholdLimit` & inline error display; Web F12 exposes only 20 of 31 server fields)
  - `ui/src/app/state/company-context.store.ts:462-472, 651` (`selectActiveCompany` never fetches `/f12-config` from server; `patchFeatureToggle` swallows errors)
- **Root Cause & Real Impact**: Company edits lack Tally contact/address fields, switching Create/Alter mode from `Alt+K` breaks on `/app/companies`, `Ctrl+A` gets stuck in Post-Create F11, F11 failures close silently, and 11 server F12 settings are unreachable in Web (and server F12 settings never sync into a new browser session).
- **Verification Criteria**: Subscribe to `route.queryParamMap`, add full company fields, route `Ctrl+A` to Post-Create F11 when open, display F11 errors without closing modal, call `loadF12Config()` on `selectActiveCompany`, and expose all 31 F12 controls.

#### `GAP-W1-WEB-013` [P1 | `PARTIAL` — 3-Level Gateway Missing Sub-Items & Misdirected Stubs]
- **Spec IDs**: `WF-SHL-010`, `MENU-L2-*`, `MENU-L3-*`, `DOC-59 §2.3`
- **Evidence Citations**:
  - `ui/src/app/shell/gateway.component.ts` (missing sub-items across `Chart of Accounts`, `Banking`, `Inventory Books`, `Statements of Inventory`, `Statutory Reports`, `Analysis & Verification`; misdirected routes `Budget -> /app/masters/groups`, `Scenario -> /app/masters/voucher-types`, `Employee Group/Employee -> /app/masters/cost-centres`, `Pay Heads -> /app/masters/ledgers`)
- **Root Cause & Real Impact**: Users selecting `Budget`, `Scenario`, or Payroll masters land silently on unrelated Group/Voucher Type/Cost Centre screens, and 18 `DOC-59 §2.3` sub-menu entries are absent from the 3-level tree.
- **Verification Criteria**: Every item in `SHORTCUT_SPEC.md §4` is present in `GatewayComponent` with exact mnemonic and navigates to its authentic screen/tab/filter (or explicit F11 enablement prompt when disabled).

#### `GAP-W1-WEB-014` [P2 | `BEHAVIOR_DRIFT` — Modal Context ID Misuse & Missing Login `Commands` Control]
- **Spec IDs**: `WF-SHL-002`, `KEY-001`, `DOC-45 §3`
- **Evidence Citations**:
  - `ui/src/app/shared/components/go-to-palette/go-to-palette.component.ts:278` & `ui/src/app/shared/components/smart-find-modal/smart-find-modal.component.ts:332` (both pass `contextId: 'message.details'`)
  - `ui/src/app/features/auth/login.component.ts` (omits `Commands` trigger)
- **Root Cause & Real Impact**: `Go To` and `SmartFind` collide with `message.details` in custom keyboard override scoping, and pre-login keyboard users lack the `Commands` menu button specified in `DOC-45 §3`.
- **Verification Criteria**: Assign dedicated context IDs (`nav.goTo`, `search.smartFind`) and expose `Commands` button on `LoginComponent`.

---

### Layer C — Swing Desktop Client (`moneycraft-target/desktop/`) — Owner: `mc-swing-desktop-engineer`

#### `GAP-W1-SWG-001` [P0 | `MISSING` — Physical Keyboard Dispatch Dead in Modals & Gateway in Live Swing Window]
- **Spec IDs**: `WF-SHL-010`, `WF-SHL-015`, `ESC-L1..L6`, `KEY-001`, `KEY-002`, `DOC-SWG-02 §4`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/keyboard/DesktopCommandRegistry.java:1004-1008` (`ScopedCommandAction.actionPerformed` aborts with `if (!modalStack.isEmpty()) return;`, blocking physical `Escape` inside every open modal!)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:960, 1235, 1349-1389` (ZERO `KeyEventDispatcher` or `KeyListener` anywhere in `desktop/src/main/java/` wiring physical keystrokes to `handleEscapeKey()`, `dispatchKeyToActiveModal(...)`, `triggerGatewayMnemonic(...)`, or Gateway `ArrowUp`/`ArrowDown`/`Enter`!)
- **Root Cause & Real Impact**: In a real running Swing desktop window, pressing `Escape` or `KEY-002` action letters (`a`/`c`/`d`/`s`/`o`/`r`) inside ANY modal does NOTHING, and pressing `ArrowUp`/`ArrowDown`/`Enter` or single-letter mnemonics (`D`, `A`, `L`, `V`, `B`, `P`) on the Gateway does NOTHING!
- **Verification Criteria**: Install a frame-scoped `KeyboardFocusManager` `KeyEventDispatcher` (or `JRootPane`/modal `InputMap` + `KeyListener`) routing physical `Escape`, `KEY-002` letters (honoring `heldAtOpen` & text-component suppression), and Gateway arrows/`Enter`/mnemonics; verify with real AWT `KeyEvent` dispatch tests on `MoneyCraftDesktopFrame`.

#### `GAP-W1-SWG-002` [P0 | `BEHAVIOR_DRIFT` — Hardcoded Fake `F11` Modal Overwrites Real Company Metadata & Features]
- **Spec IDs**: `WF-SHL-005`, `WF-SHL-006`, `KEY-SHL-007`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:886-955` (`openF11CompanyFeaturesModal`)
- **Root Cause & Real Impact**: Renders ZERO checkboxes or form inputs (only `Apply Features [a/A]` and `Close [c/C]`), forces `f11GstEnabled=true, f11InventoryIntegrated=true, f11BillWiseEnabled=true`, and sends `PUT /api/v1/companies/{id}` populated with hardcoded `"33"`, `"600001"`, `"Corporate Office"`, `LocalDate.of(2026, 4, 1)`, `versionNo=1L`, and `CreateCompanyCommand.Features.defaults()` — overwriting the real company's actual state, address, pincode, FY, and features!
- **Verification Criteria**: Build real interactive F11 modal populated from `GET /api/v1/companies/{id}` with checkboxes/fields for Accounting, Inventory, GST (incl. GSTIN & e-Way threshold), TDS, TCS, Payroll, and MCA Edit Log, submitting actual user values with live `ETag` (`If-Match`) and surfacing server validation errors inline.

#### `GAP-W1-SWG-003` [P0 | `BEHAVIOR_DRIFT` — Broken Company Selector, Stub Create Form, Missing Alter View & Unguarded Shut]
- **Spec IDs**: `WF-SHL-004`, `WF-SHL-005`, `WF-SHL-006`, `WF-SHL-007`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:1664-1710` (`companySearchField` has NO `DocumentListener`; `Open [O/o]` button at `1687` NEVER reads `companyTable.getSelectedRow()`; no Alter/Shut/Migrate buttons)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:846-884, 1735-1759` (Create Company has only 3 fields, hardcodes address/pincode/FY, swallows API error `err -> {}`, and mutates table + `epochGuard` with random UUID BEFORE server confirms)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:1478-1481, 2600-2603` (Shut Company skips `editor.dirty` guard; zero Alter Company screen exists)
- **Root Cause & Real Impact**: Users cannot filter or open a chosen company from the selector table, cannot enter full company creation fields or see creation errors, cannot alter any company in Swing, and lose unsaved drafts on `Ctrl+F3` Shut.
- **Verification Criteria**: Wire `TableRowSorter` + `DocumentListener` on `companySearchField`, read selected model row on `Open`/`Enter`/`Alter`, build full Create & Alter forms persisting only upon server confirmation, and gate `Shut Company` behind `editor.dirty`.

#### `GAP-W1-SWG-004` [P0 | `MISSING` — `F2` Date & `Alt+F2` Period Modals Have Zero Input Fields]
- **Spec IDs**: `WF-SHL-008`, `KEY-SHL-002`, `KEY-SHL-003`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:2333-2394` (`openContextDateDialogModal` & `openReportFiltersModal`)
- **Root Cause & Real Impact**: Neither modal renders a date text field! Clicking `Apply` merely re-applies the already-stored unchanged date/period. Swing operators literally cannot change Working Date (`F2`) or Reporting Period (`Alt+F2`).
- **Verification Criteria**: Add editable `JTextField` inputs (supporting ISO & `DD-MM-YYYY` + FY presets from `/fiscal-years`), validate `toDate >= fromDate`, update `DesktopSessionCoordinator`, and re-query the active report/voucher header.

#### `GAP-W1-SWG-005` [P0 | `MISSING` — `F12` Screen Configuration Absent in Swing]
- **Spec IDs**: `WF-SHL-009`, `KEY-SHL-008`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:1616, 2605` (`company.configure` redirects to `VIEW_PREFERENCES_AND_HELP`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java` (zero references to `/f12-config`)
- **Root Cause & Real Impact**: Pressing `F12` opens Appearance/Host IP preferences instead of Tally-style context-sensitive accounting/voucher/report screen configuration, and Swing never reads or writes `/api/v1/companies/{id}/f12-config`.
- **Verification Criteria**: Add `getCompanyF12Config` & `updateCompanyF12Config` to `DesktopApiClient`, hydrate on company selection, and build a real context-sensitive `F12` modal covering all 31 `CompanyF12ConfigDto` options.

#### `GAP-W1-SWG-006` [P0 | `BEHAVIOR_DRIFT` — `Alt+G` & `Ctrl+G` Hardcoded to Trial Balance with No Fuzzy Palette or Depth-8 Limit]
- **Spec IDs**: `WF-SHL-012`, `WF-SHL-013`, `KEY-SHL-009`, `KEY-SHL-010`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:976-1000, 2606-2607, 3242-3251` (`report.open` -> `triggerGoToOverlay(VIEW_TRIAL_BALANCE)`, `nav.switchTo` -> `triggerSwitchTo(VIEW_TRIAL_BALANCE)`; `nav.goTo` unbound; no depth-8 cap; `SavedGoToFrameState` only saves 5 voucher strings, not focus component or non-voucher state)
- **Root Cause & Real Impact**: Users pressing `Alt+G` or `Ctrl+G` cannot search or navigate to Balance Sheet, P&L, Day Book, Ledger Vouchers, GSTR-1, IMS, or any other screen — it always hard-jumps to Trial Balance! Stack depth is uncapped and focus restoration is absent.
- **Verification Criteria**: Build fuzzy searchable `Go To` (`Alt+G`) and `Switch To` (`Ctrl+G`) modals covering all workspace destinations, enforce max depth 8, capture & restore exact focused `Component` in `<16ms` on `Esc`, and invoke `editor.dirty` on `Ctrl+G`.

#### `GAP-W1-SWG-007` [P0 | `MISSING` — `SmartFind` (`Alt+F`/`Ctrl+F`) & `commands.menu` Are Empty Stubs]
- **Spec IDs**: `WF-SHL-014`, `WF-SHL-015`, `KEY-SHL-011`, `KEY-SHL-012`, `DOC-45 §3`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:2553-2575, 2608` (`search.smartFind` calls `openCommandsMenuModal`, which calls `smartFind(cid, "", 20)` with empty query, discards response, and renders ONLY a `Close [c/C]` button)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:1564-1579` (`smartFind` lacks `scope` query parameter for `ALL_OPEN_COMPANIES`)
- **Root Cause & Real Impact**: Both SmartFind and `commands.menu` are completely non-functional in Swing.
- **Verification Criteria**: Separate `SmartFind` modal (live debounced search field, `Alt+S` scope toggle calling `smartFind(cid, query, scope, limit)`, grouped results list, `Enter` navigation) from `commands.menu` modal (searchable 13-row palette from `DOC-45 §3` with live enablement predicates).

#### `GAP-W1-SWG-008` [P0 | `BEHAVIOR_DRIFT` — Top Omni-Bar Shortcuts Do Not Open Dropdowns & Missing Required Items]
- **Spec IDs**: `WF-SHL-011`, `MENU-TOP-001..010`, `KEY-SHL-017..023`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:2612-2619` (`menu.company`..`menu.print` ONLY assign `lastOpenedTopMenu = "..."` without calling `JMenu.doClick()`!)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:1473-1550` (`topMenuBar` missing Alter, Change vs Select, Security/Users, Gov/Bank Integrations, Quarantine Console, Fiscal Periods, Gov Portal Profiles, e-Inv/IMS Sync, XML/JSONEx/Bank OCR/TDL Import, XML/JSONEx/Excel/GSTR/FVU Export, Download PDF/Statutory Bundle, Print Configuration, Keyboard Shortcut Reference)
- **Root Cause & Real Impact**: Pressing `Alt+K/Y/Z/O/E/M/P` in Swing does not open any menu, and clicking menus reveals missing Wave 1 statutory/company/data/print actions.
- **Verification Criteria**: Invoke `menu.doClick()` / `MenuSelectionManager` from `menu.*` handlers and populate all `DOC-59 §2.2` menu items backed by real Swing views/modals.

#### `GAP-W1-SWG-009` [P0 | `BEHAVIOR_DRIFT` — `handleEscapeKey()` Closes `request.uncertain` & Omits Layer 2 Dropdown]
- **Spec IDs**: `WF-SHL-015`, `ESC-L2`, `ESC-L3`, `DOC-45 §2`, `DOC-59 §3.1`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:1235-1267`
- **Root Cause & Real Impact**: Layer 2 (`MenuSelectionManager.defaultManager().clearSelectedPath()` / open combo popup) is missing, and Layer 3 unconditionally calls `closeModal(activeModalContextId)` — allowing `Escape` to dismiss `request.uncertain` (abandoning uncertain financial write tracking!) and dismiss `company.initial` with no company open.
- **Verification Criteria**: Add Layer 2 popup dismissal before Layer 3, and make `Escape` an explicit no-op when `activeModalContextId` is `"request.uncertain"` or `"company.initial"` (with no active company).

#### `GAP-W1-SWG-010` [P0 | `BEHAVIOR_DRIFT` — Sentinel Token String Sent as Bearer Token After Relaunch / Dock Reopen]
- **Spec IDs**: `WF-SHL-003`, `WF-SHL-018`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/auth/PlatformSecretStoreCredentialVault.java:201-206` (returns literal `"REFRESH_REQUIRED_NO_MEMORY_ACCESS_TOKEN"` as `accessToken` with persisted future `env.expiresAt()`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/auth/NativePkceAuthClient.java:99-106` & `desktop/client/DesktopSessionCoordinator.java:275-277` (treat that sentinel string as a valid non-expired access token!)
- **Root Cause & Real Impact**: After restarting Swing or reopening from macOS Dock within the previous token's TTL, `DesktopApiClient` sends `Authorization: Bearer REFRESH_REQUIRED_NO_MEMORY_ACCESS_TOKEN` instead of invoking `rotateRefreshToken()`, causing immediate 401 auth failure!
- **Verification Criteria**: Return `null` (or `Instant.EPOCH` expiry) for `accessToken` when `InMemoryAccessTokenHolder` is empty, have `currentAccessToken()` reject missing/sentinel tokens, and trigger `rotateRefreshToken()` automatically on restart/Dock reopen.

#### `GAP-W1-SWG-011` [P0 | `BEHAVIOR_DRIFT` — Native `JFrame` Close Bypasses Guards & Breaks macOS Dock Reopen]
- **Spec IDs**: `WF-SHL-018`, `DOC-SWG-02 §3` (`S-02`)
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:1418-1434` (`showInNativeWindow` sets `HIDE_ON_CLOSE`/`DISPOSE_ON_CLOSE` with NO `WindowListener`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/platform/NativeDesktopPlatformAdapter.java:212-234`
- **Root Cause & Real Impact**: Clicking the OS close button bypasses `editor.dirty` & `request.uncertain`, fails to wipe tokens on Windows/Linux (`sessionCoordinator.onWindowClosed`), and leaves `platformAdapter.windowVisible = true` on macOS so `triggerDockReopen()` never fires!
- **Verification Criteria**: Set `JFrame.DO_NOTHING_ON_CLOSE`, add `WindowListener.windowClosing` invoking `platformAdapter.requestWindowClose()` -> `sessionCoordinator.onWindowClosed(platformAdapter.isApplicationTerminated())` -> hide/dispose only if permitted; wire `onWindowReopenRequested` to `sessionCoordinator.onWindowReopened()` + `nativeWindow.setVisible(true)`.

#### `GAP-W1-SWG-012` [P1 | `BEHAVIOR_DRIFT` — Theme/Scale Live Repaint Broken, EDT Blocking `.join()`, Fake Keyboard Settings Modal, Hardcoded Light OS Detector]
- **Spec IDs**: `WF-SHL-016`, `DOC-50`, `DOC-SWG-02 §3` (`[SW-S04]`)
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/BrandSwingTheme.java:139-162` & `MoneyCraftDesktopFrame.java:824-829, 1893-1915, 1961-1978` (never calls `SwingUtilities.updateComponentTreeUI`; hardcoded colors never update for Dark mode; `scaleBox` initializes to `"100"`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/MoneyCraftDesktopMain.java:74, 116-131, 147` (`osDarkPreferenceDetector` hardcoded `() -> false`; `MoneyCraftDesktopFrame` created BEFORE `installSystemLookAndFeel()`; host IP change does not rebind `preferencesManager` `hostOrigin`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/preferences/DesktopPreferencesManager.java:267` (calls blocking `.join()` on the Swing EDT!)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:2521-2551` (`openKeyboardSettingsModal` has ZERO mode/profile/override controls)
- **Root Cause & Real Impact**: Dark mode and text scaling fail to update live Swing components, `SYSTEM` theme ignores OS dark mode, saving account preferences freezes the Swing EDT (`[SW-S04]` violation), native L&F misses pre-built components, and Keyboard Settings cannot configure `KEY-001`/`KEY-002`.
- **Verification Criteria**: Install System L&F BEFORE constructing frame; wire real OS dark-mode detection; repaint full component tree + dynamic theme palette on change; replace `.join()` with async `deliverOnEdt`; implement full Keyboard Settings modal controls (`CHARACTER`/`OFF`/`MODIFIER`, profile, overrides).

#### `GAP-W1-SWG-013` [P1 | `BEHAVIOR_DRIFT` — Security: Optional JWS Signature Skip, macOS Keychain CLI Arg Leak & Context-Path Strip]
- **Spec IDs**: `WF-SHL-003`, `DOC-SWG-02 §5`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/auth/NativePkceAuthClient.java:506-524` (skips `verifyJwsSignature` silently when `verificationKey == null`!)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/auth/PlatformSecretStoreCredentialVault.java:328-333` (passes refresh secret on CLI `-w hexEncoded`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/auth/HostNativeIssuerFactory.java:47-55` & `security/EnrolledHostTrustManager.java:296-303` (strips servlet context path from `hostOrigin`)
- **Root Cause & Real Impact**: A failing JWKS discovery call bypasses JWT signature verification; macOS process lists briefly expose the refresh token envelope; non-root WAR deployments fail native auth endpoints.
- **Verification Criteria**: Fail closed (`MC-IDTOKEN-KEY-UNAVAILABLE`) whenever `verificationKey == null`; pass macOS Keychain secret via `/usr/bin/security -i` stdin (or native Keychain API) never CLI args; preserve configured base context path in `HostNativeIssuerFactory`.

#### `GAP-W1-SWG-014` [P1 | `BEHAVIOR_DRIFT` — `F1` Hardcodes `HELP-110-001` & `HELP-110-026` Cross-Client ID Collision]
- **Spec IDs**: `WF-SHL-017`, `KEY-SHL-001`, `DOC-50 §6`, `DOC-57`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/MoneyCraftDesktopFrame.java:1545, 1592, 2585` (`F1` unconditionally passes `"HELP-110-001"`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/help/ContextualHelpCatalog.java:32-40` (`HELP-110-026` = `"Local printers, scales and barcode workflows"` vs Web `contextual-help.service.ts:377-389` `HELP-110-026` = `"Keyboard shortcuts and function bar reference"`)
- **Root Cause & Real Impact**: Pressing `F1` anywhere in Swing shows Appearance help instead of context help; Swing has no Keyboard Shortcut Reference; and `HELP-110-026` means two completely different things across Web and Swing.
- **Verification Criteria**: Map active Swing view/modal to `HELP-110-001..025`, standardize `HELP-110-026` = Keyboard Shortcut Reference across Web & Swing, and move Swing device workflows to `HELP-110-027`.

#### `GAP-W1-SWG-015` [P1 | `BEHAVIOR_DRIFT` — `DesktopCommandRegistry` Chord Collisions & Hardcoded `ctrl` Mask]
- **Spec IDs**: `KEY-SHL-013`, `KEY-SHL-030`, `KEY-SHL-032`, `DOC-SWG-02 §4` (`[SW-S05]`)
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/keyboard/DesktopCommandRegistry.java:525, 540, 554, 560, 595, 605, 659-665, 688, 835, 864, 880` (`Ctrl+A` claimed by `journal.post`, `ledger.save`, `voucher.accept`; `Alt+G` claimed by `report.open` & `nav.goTo`; `Ctrl+Shift+F1` claimed by `help.open` & `report.toggleDetailed`; `Ctrl+Shift+I` claimed by `voucher.moreDetails` & `daybook.insert`; hardcodes `ctrl` instead of `Toolkit.getMenuShortcutKeyMaskEx()` for OS platform menus)
- **Root Cause & Real Impact**: Last-registered command silently overwrites earlier `InputMap` bindings on the same keystroke, and macOS system menu shortcuts fail `[SW-S05]`.
- **Verification Criteria**: Deduplicate global vs context-scoped chords, unify `screen.accept` / `nav.goTo`, add automated zero-collision unit test, and use `platformAdapter.resolveMenuShortcutMask()` on OS system menu accelerators.

#### `GAP-W1-SWG-016` [P1 | `PARTIAL` — Gateway `Create` vs `Alter` Share Identical Targets & Missing L1 `O: Statutory Reports`]
- **Spec IDs**: `WF-SHL-010`, `MENU-L1-013`, `MENU-L2-CRT`, `MENU-L2-ALT`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/ui/GatewayCascadeTree.java:231-232` (`Create` and `Alter` both point to identical `MASTER:*` action IDs without Create/Alter mode differentiation; L1 omits `O: Statutory Reports`)
- **Root Cause & Real Impact**: Drilling into `A: Alter -> Ledger` behaves identically to `C: Create -> Ledger`, and `O` quick statutory access is missing at Gateway Level 1.
- **Verification Criteria**: Distinct `MASTER_CREATE:*` vs `MASTER_ALTER:*` leaf actions setting Create vs Alter mode on Masters panel, plus L1 `O: Statutory Reports` branching directly into Statutory L3.

#### `GAP-W1-SWG-017` [P2 | `PARTIAL` — Swing `CompanyDto` Omits Address/Contact/Features & `ApiProblemException` Drops 412 Payload]
- **Spec IDs**: `WF-SHL-006`, `WF-SHL-016`
- **Evidence Citations**:
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/dto/CompanyDto.java:6-20` (missing `addressLines`, `stateName`, `pincode`, `telephone`, `email`, `pan`, `features`)
  - `desktop/src/main/java/com/raster/moneycraft/desktop/client/DesktopApiClient.java:2467-2488` (`parseProblemException` discards 412 conflict fields)
- **Root Cause & Real Impact**: Swing cannot hydrate Alter Company or F11 forms from API responses even after `GAP-W1-SRV-001` is fixed, and cannot show inline 412 conflict details without an extra GET.
- **Verification Criteria**: Extend `CompanyDto` to match expanded `CompanySummaryDto` (including nested `Features` & `eWayBillThresholdLimit`) and expose conflict properties on `ApiProblemException`.
