# MoneyCraft 1.0.0 / 1.1.0 — Wave 1 Clean-Room Workflow Specification (`WORKFLOW_SPEC.md`)

> **Wave**: Wave 1 — Application Bootstrap, Authentication, Company Lifecycle, 3-Level Gateway, Top Omni-Bar, Global Navigation Stack, Preferences & Contextual Help
> **Clean-Room Governance**: Extracted strictly from authorized MoneyCraft reference specifications (`59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md`, `TALLY_PARITY_BENCHMARK.md`, `45_INITIAL_BROWSER_ACTION_CONTRACT.md`, `50_WEB_ACCESSIBILITY_PREFERENCES_AND_HELP.md`, `52_SHARED_API_ADDITIONS.md`, `57_CONTEXTUAL_HELP_CONTENT.md`, `contextual_help_catalogue.json`, `ui_preferences.schema.json`, `MoneyCraft_Java_Swing_Client_v1.0.0/02_CLIENT_SPECIFICATION.md`, `03_PLATFORM_PREFERENCES_AND_DELIVERY.md`, `keyboard_surface_matrix.csv`) and audited against target implementations under `moneycraft-target/{server,ui,desktop}/`. Zero `.exe` executions; zero `.lic` inspections; zero writes to read-only evidence or production code.

---

## 1. Authorized Evidence Index

| Cite ID | Document | Authoritative Scope |
|---|---|---|
| `DOC-59` | `argon_workspace/59_TALLY_KEYBOARD_AND_MENU_PARITY_MATRIX.md` | TallyPrime 7.2 Keyboard Ergonomics, Browser Shortcut Collision Matrix (§1.3), Windows Startup `Select Company` + Create + Post-Create `F11` (§2.1), All 9 Top Omni-Bar Menus (§2.2), 3-Level Cascading Gateway (§2.3), 6-Layer `Escape` Unwind Priority (§3.1), `Alt+G` Stack & `Ctrl+G` Dirty Guard (§3.2–3.3), `Alt+F`/`Ctrl+F` SmartFind (§3.4), `F11`/`F12` (§3.5) |
| `DOC-TPB` | `argon_workspace/TALLY_PARITY_BENCHMARK.md` | Parity Pillars, Complete Tally-to-MoneyCraft Feature & Shortcut Coverage Benchmark, `Alt+G` `<16ms` Restore, Exact Arithmetic & Double-Entry Invariants |
| `DOC-45` | `argon_workspace/MoneyCraft_Development_Handoff_v1.0.0/45_INITIAL_BROWSER_ACTION_CONTRACT.md` | `KEY-001` / `KEY-002` Modal Action-Letter Contract (§2), 15 Modal Contexts & 13 `commands.menu` Rows (§3), `editor.dirty` 3-Way Guard, `request.uncertain` No-Esc & Check-Before-Retry Rules |
| `DOC-50` | `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/50_WEB_ACCESSIBILITY_PREFERENCES_AND_HELP.md` | `schemaVersion: 2` Preferences, Light/Dark/System Appearance, `75%..200%` Text Scale, My Account vs Local Override Precedence, 412 Optimistic Conflict Recovery, `F1` Local Contextual Help (`HELP-A..D`), Multi-User Isolation |
| `DOC-52` | `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/52_SHARED_API_ADDITIONS.md` | `GET / PATCH /api/v1/me/ui-preferences` ETag / `If-Match` / `Idempotency-Key` Contract, Closed Keyboard Registry Validation, 412 ProblemDetail Conflict Payload |
| `DOC-57` | `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/57_CONTEXTUAL_HELP_CONTENT.md` + `contextual_help_catalogue.json` | Canonical Local Contextual Help Entries `HELP-110-001..025` (plus client-extended `HELP-110-026` drift audit) |
| `DOC-SCHEMA` | `argon_workspace/MoneyCraft_Development_Handoff_v1.1.0/ui_preferences.schema.json` | JSON Schema for `schemaVersion: 2` `preferences` (`appearance`, `textScalePercent`, `keyboard`) |
| `DOC-SWG-02` | `argon_workspace/MoneyCraft_Java_Swing_Client_v1.0.0/02_CLIENT_SPECIFICATION.md` + `keyboard_surface_matrix.csv` | Swing Java 25 Architecture (`SWG-001`/`SWG-002`), Off-EDT I/O (`[SW-S04]`), Platform Shortcut Mask (`[SW-S05]`), External-Browser OAuth2/PKCE S256, OS Keychain/DPAPI/Secret Service Vault (`S-06`), Private-CA TLS (`S-07`/`S-08`), macOS vs Windows/Linux Close & Dock Reopen (`S-02`) |
| `DOC-SWG-03` | `argon_workspace/MoneyCraft_Java_Swing_Client_v1.0.0/03_PLATFORM_PREFERENCES_AND_DELIVERY.md` | System Look & Feel, `apple.laf.useScreenMenuBar`, Local Swing Preferences Scoping & Non-Plaintext Secret Custody |

---

## 2. Wave 1 Workflow Specifications (`WF-SHL-001` – `WF-SHL-018`)

---

### `WF-SHL-001`: Startup System Probe, First-Run Installation Bootstrap & Recovery Kit Ceremony
- **Evidence Citations**: `DOC-TPB §2`, `DOC-45 §3`, `server/foundation/auth/SystemController.java`, `SystemBootstrapService.java`, `ui/features/auth/setup.component.ts`
- **Trigger / Entry**: Browser navigation to `/` or `/setup`; Swing startup `GET /api/v1/system/status`.
- **Preconditions**: Dual PostgreSQL 18 clusters reachable (`ma_*` Protected Authority DB + `mc_*` Business DB); AuthorityGuard lease acquired; installation is `UNINITIALISED`.
- **Exact Keyboard & Process Flow**:
  1. Client calls unauthenticated `GET /api/v1/system/status`.
  2. If `securityState === "UNINITIALISED"`, Web routes automatically to `/setup` (and blocks `/login` and `/app/*`). If `securityState === "QUARANTINED"`, client blocks business writes and routes admins to Quarantine Console.
  3. On `/setup`, operator tabs through:
     - `Installation Label` (optional; defaults to `"MoneyCraft Primary Installation"`)
     - `Owner Username` (1..100 chars, required)
     - `Owner Display Name` (required)
     - `Master Password` (minimum 12 chars, Argon2id hashed server-side)
     - `Confirm Password` (must match client-side)
  4. Operator submits via `Enter` -> `POST /api/v1/system/initialise`.
  5. Server atomically provisions `ma_state` (`ACTIVE`), Tink DEKs, `ma_policy` (outbound connectors disabled by default, air-gapped), `INSTALLATION_OWNER` principal, `ma_initialisation`, `mc_installation_fence`, `mc_principal_projection`, admin receipt, and `MC-AUDIT-2` hash-chain event, establishes an authenticated session + CSRF cookie, and returns one-time `recoveryReceiptCode` (`MCRK-XXXX-...`).
  6. Client displays the one-time Recovery Receipt Code and offers optional FIDO2 Passkey enrollment (`POST /api/v1/auth/passkeys/register/options` -> WebAuthn `navigator.credentials.create` -> `POST /api/v1/auth/passkeys/register/verify`).
  7. Operator confirms receipt custody via `Enter` / button and proceeds to `Select Company` (`WF-SHL-004`).
- **Validations & Invariants**:
  - Zero software-key licensing, zero activation prompts, zero external CDN/telemetry calls (`GEN-003`).
  - Re-invoking `/api/v1/system/initialise` on an `ACTIVE` installation MUST fail with `409 Conflict` (`MC-SYSTEM-ALREADY-INITIALISED`).
  - Weak password (`< 12` chars) rejected with `400 Bad Request` (`MC-BOOTSTRAP-PASSWORD-WEAK`).
- **Expected Output**: Installation transitions `UNINITIALISED -> ACTIVE`; Owner holds authenticated session; recovery receipt shown once and never retrievable in plaintext again.

---

### `WF-SHL-002`: Web Authentication — Local Password, FIDO2 Passkey & Enterprise OIDC PKCE
- **Evidence Citations**: `DOC-45 §3` (`login` screen), `DOC-50 §7` (multi-user isolation), `server/foundation/auth/AuthController.java`, `AuthService.java`, `ui/features/auth/login.component.ts`, `oidc-callback.component.ts`
- **Trigger / Entry**: Unauthenticated navigation to `/login` or session expiry (`401`).
- **Preconditions**: Installation state is `ACTIVE`.
- **Exact Keyboard & Process Flow**:
  1. **Local Password**: Focus starts on `Username`; `Tab` to `Password`; `Enter` triggers `POST /api/v1/auth/login`. Server verifies Argon2id hash, enforces 10-attempt 15-minute lockout (`MC-AUTH-ACCOUNT-LOCKED`), rotates session ID (`changeSessionId()`), sets CSRF cookie, and returns `AuthenticatedPrincipalDto`.
  2. **FIDO2 Passkey**: Operator activates `Sign in with Passkey` -> `POST /api/v1/auth/passkeys/authenticate/options` -> WebAuthn assertion -> `POST /api/v1/auth/passkeys/authenticate/verify` -> establishes session.
  3. **Enterprise OIDC SSO**: Operator selects an enabled OIDC provider (fetched via `GET /api/v1/auth/oidc/providers`) -> `POST /api/v1/auth/oidc/login/start` -> redirects browser to IdP -> returns to `/auth/oidc/callback?code=...&state=...` -> `POST /api/v1/auth/oidc/callback` establishes OIDC-bound session (`MC_OIDC_BINDING:*`).
  4. **Native Desktop Bridge (`?nativeAuthorize=...`)**: When `/login` is launched by Swing's external-browser PKCE flow (`NativeOAuthController` redirects unauthenticated browser to `/login?nativeAuthorize=<encodedPath>`), AFTER successful authentication via **any** method (Password, Passkey, OR Enterprise OIDC), Web MUST redirect the browser back to the validated same-origin `nativeAuthorize` path (preserving non-root Servlet context path on Tomcat/WildFly) so `/api/v1/auth/native/authorize` issues the authorization code to `http://127.0.0.1:<port>/oauth2/callback`.
  5. **Login Screen Commands**: Per `DOC-45 §3`, the login view exposes a `Commands` trigger (`commands.menu`) for keyboard accessibility/help/diagnostics before sign-in.
- **Validations & Invariants**:
  - Open redirect protection: `nativeAuthorize` MUST validate strictly against the configured API base path (`<contextPath>/api/v1/auth/native/authorize`), rejecting protocol-relative (`//`) or foreign-origin URLs.
  - After authentication, Web hydrates `/api/v1/me/ui-preferences` and transitions to `Select Company` (`WF-SHL-004`).
- **Expected Output**: Valid `SPRING_SESSION` + `XSRF-TOKEN` cookie; preferences hydrated for authenticated principal; zero residual company or preference state from any prior user.

---

### `WF-SHL-003`: Swing Native External-Browser OAuth2/PKCE S256, OS Secret Vault & Private-CA TLS
- **Evidence Citations**: `DOC-SWG-02 §2, §5`, `DOC-SWG-03`, `server/foundation/auth/NativeOAuthController.java`, `NativeOAuthPkceService.java`, `desktop/auth/*`, `desktop/security/EnrolledHostTrustManager.java`
- **Trigger / Entry**: Swing desktop startup / `Sign In` button or expired session re-authentication.
- **Preconditions**:
  - Configured backend host origin (`--host`, `--api-host`/`--api-port`/`--api-scheme`, `MONEYCRAFT_HOST_URL`, or `~/.moneycraft-desktop/workstation-host.properties`).
  - Non-loopback endpoints MUST use `https://` with RFC 9525 `HTTPS` hostname identification (`TLSv1.3`/`TLSv1.2`). Private-LAN CAs MUST be enrolled out-of-band with verified 64-hex SHA-256 DER fingerprint (zero TOFU).
  - Never accept `jdbc:`, `postgresql:`, or `mc_sk_` service API keys.
- **Exact Keyboard & Process Flow**:
  1. Swing binds an ephemeral loopback callback listener on `127.0.0.1:0` serving ONLY `GET /oauth2/callback` (single-use atomic consumption; 404 on all other paths; 405 on non-GET; 409 on replay).
  2. Generates cryptographic PKCE `S256` `code_verifier`/`code_challenge`, `state`, and `nonce`.
  3. Launches external OS system browser (`java.awt.Desktop.browse`) to `<hostBase>/api/v1/auth/native/authorize` (preserving WAR context path if deployed non-root).
  4. User authenticates in system browser (Local password, Passkey, or Enterprise OIDC); host redirects browser to `http://127.0.0.1:<port>/oauth2/callback?code=...&state=...`.
  5. Loopback listener immediately closes after capturing callback; Swing verifies constant-time `state` match, exchanges `code` + `code_verifier` at `POST <hostBase>/api/v1/auth/native/token` off the Swing EDT.
  6. Swing cryptographically verifies the `id_token` JWS (`RS256`/`ES256`, rejecting `alg=none` AND rejecting missing verification key), validates `iss`, `aud`, `exp`, `nonce`, and rejects `id_token == access_token`.
  7. Short-lived `access_token` is held strictly in process memory (`InMemoryAccessTokenHolder`); optional `refresh_token` is stored in OS per-user vault (macOS Keychain without leaking secrets on CLI args, Windows DPAPI `CurrentUser`, Linux Freedesktop Secret Service) keyed by `(hostOrigin, issuerUri, clientId, profileId)`. If vault is locked/unavailable, degrade cleanly to memory-only interactive re-auth — NEVER plaintext file.
  8. On JVM relaunch or macOS Dock reopen when in-memory `access_token` is absent, Swing MUST recognize absence of a live access token (NEVER emit a sentinel string as a Bearer token) and execute `POST /api/v1/auth/native/token` (`grant_type=refresh_token`) or prompt interactive browser sign-in.
  9. Off-EDT hydration runs `GET /api/v1/auth/me` -> `GET /api/v1/me/ui-preferences` -> `GET /api/v1/companies` and delivers results onto Swing EDT gated by `ContextEpochGuard`.
- **Expected Output**: Authenticated Swing session bound to `principalId`; companies loaded in Startup `Select Company` (`WF-SHL-004`).

---

### `WF-SHL-004`: Windows-Parity Startup `Select Company` (`company.initial` / `Alt+F3`)
- **Evidence Citations**: `DOC-59 §2.1`, `DOC-45 §2–3` (`company.initial`), `DOC-SWG-02 §2`
- **Trigger / Entry**: Automatic landing immediately after sign-in (before Gateway) OR explicit `Alt+F3` / `Alt+K -> Select [Alt+F3]` / Shut Company leaving 0 open companies.
- **Preconditions**: Authenticated principal; zero active company selected (startup) or user requests full company hub.
- **Exact Keyboard & Process Flow**:
  1. Screen opens on **Select Company** view displaying the searchable table of all companies the principal has grants for (`GET /api/v1/companies`), showing `Code`, `Company Name`, `FY Start`, `Period`, `GSTIN`, `Role`.
  2. Focus lands on the `Search / Filter` input. Typing immediately filters the company list in real time.
  3. `ArrowDown` / `ArrowUp` moves row highlight across matching companies (Gateway L1 shortcuts MUST NOT hijack arrow or letter keys while no company is active).
  4. Operator actions:
     - `Enter` (or `KEY-002` `o`/`O` when in `company.initial` modal): Opens the **currently highlighted** company, sets active company context, loads fiscal years/periods (`GET /api/v1/companies/{id}/fiscal-years` + `/periods`), loads F12 configuration (`GET /api/v1/companies/{id}/f12-config`), sets working date & active FY period, and enters **Gateway of MoneyCraft** (`Level 1`).
     - `Create Company` (`c`/`C` in `company.initial` or top action button): Opens **Create Company** form (`WF-SHL-005`).
     - `Alter Company`: Opens **Alter Company** form (`WF-SHL-006`) for the selected company.
     - `Migrate Legacy .1800 Snapshot`: Opens Clean-Room Migration Wizard.
  5. **Startup Behavior Rule (`DOC-59 §2.1`)**: On fresh login, if `>= 1` company exists, the user SHOULD land on `Select Company` (or if auto-opening a remembered company, `Select Company` MUST remain immediately reachable via `Alt+F3`, and shutting a company MUST return to `Select Company` with all authorized companies still selectable — never deleted from the authorized company catalog!).
- **Validations & Invariants**:
  - When `0` companies exist, focus directs to `Create Company`.
  - `company.initial` modal does NOT allow `Escape` to bypass into an uninitialized company workspace.
- **Expected Output**: Active company selected, `ContextEpochGuard` / `CompanyContextStore` updated, F12 & fiscal periods loaded, Gateway Level 1 displayed.

---

### `WF-SHL-005`: Create Company & Automatic Post-Create `F11: Company Features` Modal
- **Evidence Citations**: `DOC-59 §2.1, §3.5`, `DOC-TPB §2`, `server/foundation/company/CompanyController.java`, `CompanyService.java`, `V001__business_foundation_and_audit.sql`
- **Trigger / Entry**: `Create Company` from `Select Company` (`WF-SHL-004`) OR `Alt+K -> Create`.
- **Preconditions**: Authenticated user with company creation capability (`INSTALLATION_OWNER` / authorized admin).
- **Exact Keyboard & Process Flow**:
  1. Form opens with focus on `Company Code` / `Company Name`.
  2. Operator tabs through full TallyPrime-equivalent fields (`DOC-59 §2.1` + `mc_company` schema):
     - **Identity**: `Company Code` (unique, uppercase, max 24), `Company Name (Legal Name)` (required, max 200), `Mailing Name` (defaults to Legal Name)
     - **Address & Contact**: `Address` (multiline `address_lines`), `Country` (default `IN`), `State` (Indian 2-digit state code + official state name across all 37 Indian states/UTs), `Pincode` (6 digits for IN), `Telephone`, `Email`, `Website`, `PAN`, `CIN`
     - **Financial Year & Currency**: `Financial Year Begins From` (default `YYYY-04-01`), `Books Beginning From` (`>= financialYearFrom`), `Base Currency Code` (`INR`), `Currency Symbol` (`₹`), `Decimal Places / Scale` (`0..6`, default `2`), `Number Format Style` (`INDIAN` / `INTERNATIONAL`)
  3. Operator presses `Ctrl+A` (Accept) or `Enter` on final field -> `POST /api/v1/companies` with `Idempotency-Key`.
  4. Server creates `mc_company`, seeds all 28 TallyPrime predefined groups, default Cash & Profit & Loss ledgers, 24 voucher types, default FY + 12 monthly `OPEN` periods, `mc_company_f12_config` defaults, creator `COMPANY_ADMIN` grant, and returns `201 Created` + `ETag: "v1"` + full `CompanySummaryDto`.
  5. **Automatic Post-Create `F11: Company Features` Modal (`DOC-59 §2.1`)**: Immediately upon confirmed `201 Created` (NEVER optimistically before server success!), client opens the **Company Created Successfully — F11: Company Features** modal with toggle controls for:
     - **Accounting**: `Maintain Accounts`, `Enable Bill-wise Entry`, `Enable Cost Centres`
     - **Inventory**: `Maintain Inventory`, `Integrate Accounts with Inventory`
     - **Taxation (India Statutory)**: `Enable Goods and Services Tax (GST)`, `Enable Multi-GSTIN`, `GST Registration Type` (`REGULAR`/`COMPOSITION`/`SEZ`/`ISD`), `GSTIN` (15-char Mod-36 validated), `GSTR-1 Periodicity` (`MONTHLY`/`QUARTERLY`), `e-Way Bill Threshold Limit` (exact fixed-point `BigDecimal`, default `50000.00`), `Enable TDS`, `Enable TCS`, `Enable Payroll`
     - **Governance**: `Enable MCA Audit Trail (Edit Log)` (immutable once enabled if enforced)
  6. Operator adjusts toggles via `Tab`/`Space` and presses `Ctrl+A` (Accept & Enter Gateway) or `KEY-002` `a`/`A` -> sends `PUT /api/v1/companies/{id}` with `If-Match: "v1"`, preserving ALL created company fields (especially `addressLines`, `stateName`, `pincode`, `telephone`, `email`, `pan`).
  7. Upon `200 OK`, modal closes, active company is set to the new company, and client enters **Gateway of MoneyCraft** (`Level 1`).
- **Validations & Invariants**:
  - `booksBeginningFrom >= financialYearFrom`.
  - If `gstEnabled` and `gstin` provided, validate 15-character format + state prefix + ISO 7064 Mod-36 checksum (`MC-GSTIN-INVALID`).
  - `Ctrl+A` inside the post-create `F11` modal MUST accept the F11 modal — NEVER re-submit the underlying Create Company form!
  - Closing `F11` via `Esc` or `Skip` keeps defaults and enters Gateway cleanly.
- **Expected Output**: Company + 28 groups + 24 voucher types + 12 monthly periods + configured F11 features persisted in PG18 with zero field loss; Gateway active.

---

### `WF-SHL-006`: Alter Company & Ongoing `F11: Company Features` Modal
- **Evidence Citations**: `DOC-59 §2.1, §2.2, §3.5`, `server/foundation/company/CompanyController.java`, `CompanyService.java`
- **Trigger / Entry**:
  - Alter Company: `Alt+K -> Alter` OR `Alter` action in `Select Company` hub.
  - Ongoing F11 Features: `F11` anywhere inside an active company OR `Alt+K -> Features [F11]` OR right-rail `F11: Features` button OR Gateway F11 prompt on disabled feature module.
- **Preconditions**: Active company selected; principal holds `COMPANY_ADMIN` (for edits) and valid company `ETag` (`versionNo`).
- **Exact Keyboard & Process Flow**:
  1. **Alter Company**: Loads full current `CompanySummaryDto` (`GET /api/v1/companies/{id}` including `addressLines`, `stateName`, `pincode`, `telephone`, `email`, `pan`, `cin`, `versionNo`, and all F11 flags) even when already navigated to `/app/companies` (query param changes MUST re-hydrate form!). Operator edits fields and accepts with `Ctrl+A` -> `PUT /api/v1/companies/{id}` with `If-Match: "vN"` and `Idempotency-Key`.
  2. **F11 Modal**: Opens as a registered `KEY-001` modal overlay without discarding active screen state. Displays current company's real live feature flags and GST details (including editable `eWayBillThresholdLimit` and `gstin`). Operator toggles flags and accepts with `Ctrl+A` / `a` -> `PUT /api/v1/companies/{id}` with `If-Match: "vN"`.
  3. **Partial Update Preservation**: Sending `PUT /api/v1/companies/{id}` from F11 MUST preserve existing `addressLines`, `stateName`, `pincode`, `telephone`, `email`, `pan`, `cin`, `financialYearFrom`, `booksBeginningFrom`, and currency fields — NEVER wiping omitted fields to `""` or `"State-XX"` or hardcoded defaults!
  4. **Error & 412 Handling**: If server returns `400` (e.g. invalid GSTIN Mod-36) or `412 Precondition Failed` (stale `versionNo`), modal MUST remain open and display the RFC 9457 ProblemDetail error inline (NEVER swallow error and silently close modal!).
- **Expected Output**: Updated company/features persisted; `ETag` incremented; Gateway L2/L3 feature-gated items (e.g., Inventory, Cost Centres, GST, TDS, Payroll) immediately reflect updated flags.

---

### `WF-SHL-007`: Change / Switch Company (`F3`), Select Company (`Alt+F3`) & Shut Company (`Ctrl+F3`)
- **Evidence Citations**: `DOC-59 §2.2` (`Alt+K`), `DOC-45 §2` (`company.pick`, `editor.dirty`), `DOC-SWG-02 §2`
- **Trigger / Entry**:
  - `F3` or `Alt+K -> Change [F3]`: Quick company switcher modal (`company.pick`) among open/accessible companies.
  - `Alt+F3` or `Alt+K -> Select [Alt+F3]`: Full `Select Company` hub (`WF-SHL-004`) supporting opening additional companies, Create, Alter, and `.1800` Migrate.
  - `Ctrl+F3` or `Alt+K -> Shut [Ctrl+F3]`: Closes the currently active company from the open-companies session list.
- **Preconditions**: Authenticated principal; active company present (for `F3` / `Ctrl+F3`).
- **Exact Keyboard & Process Flow**:
  1. **Dirty Guard First**: If the current editor has unsaved changes (`hasUnsavedDraft === true` / `voucherDraftDirty === true`), triggering `F3` switch to another company OR `Ctrl+F3` Shut Company MUST invoke the 3-way `editor.dirty` modal (`Save draft` / `Discard` / `Stay`) BEFORE switching/shutting (`WF-SHL-013`).
  2. **`F3` (`company.pick`)**: Opens modal listing open companies; `ArrowUp`/`ArrowDown` + `Enter` switches active company, increments `ContextEpochGuard` (discarding any stale in-flight HTTP responses from prior company), reloads F12 config and fiscal periods for the new company, and refreshes current workspace/Gateway.
  3. **`Alt+F3` (`Select Company`)**: Opens full Company Hub (`WF-SHL-004`) showing **all** authorized companies (including previously shut companies so they can be re-opened without page reload!).
  4. **`Ctrl+F3` (`Shut Company`)**: Removes the company ONLY from the session's **open companies** list (NEVER from the user's authorized company catalog!), clears `sessionStorage` active company pointer if matching, and:
     - If another open company remains, switches active company to the next open company.
     - If `0` open companies remain, routes cleanly to `Select Company` (`WF-SHL-004`) where the shut company remains listed and immediately re-openable!
- **Expected Output**: Clean multi-company session management with zero stale cross-company data bleed (`ContextEpochGuard`) and zero permanent disappearance of shut companies.

---

### `WF-SHL-008`: Change Working Date (`F2`) & Change Period (`Alt+F2`) + Fiscal Period State Lifecycle
- **Evidence Citations**: `DOC-59 §1.2, §2.2, §3.5`, `DOC-45 §2–3` (`voucher.date`, `report.filters`), `server/foundation/company/FiscalPeriodService.java`
- **Trigger / Entry**:
  - `F2` / Right-Rail `F2: Date` -> Change Working Date (`voucher.date` modal).
  - `Alt+F2` / Right-Rail `Alt+F2: Period` / `Alt+Y -> Fiscal Periods` -> Change Period (`report.filters` / period range modal).
- **Preconditions**: Active company selected; fiscal years and periods loaded (`GET /api/v1/companies/{id}/fiscal-years`, `GET /api/v1/companies/{id}/periods`).
- **Exact Keyboard & Process Flow**:
  1. **`F2` (Change Working Date)**:
     - Opens `voucher.date` modal with an **editable date input** prefilled with the current working date (`YYYY-MM-DD`, accepting Tally shorthand like `15-04-2026` or ISO `2026-04-15`) and focus on the date field.
     - Operator types new date and presses `Enter` or `Apply` (`a`/`A`).
     - Validates date against active company's fiscal periods; warns if date falls in a `SOFT_LOCKED` or `CLOSED` period or before `booksBeginningFrom`.
     - Updates active working date across Voucher Entry header, Day Book, and Gateway status strip.
  2. **`Alt+F2` (Change Period)**:
     - Opens period modal with **editable `From` and `To` date inputs** plus quick fiscal year presets from `/api/v1/companies/{id}/fiscal-years`.
     - Operator enters `From` date, `Tab` to `To` date, `Enter` / `Apply` (`a`/`A`).
     - Validates `toDate >= fromDate` (`MC-FY-DATE-ORDER`).
     - Updates global active reporting period across Trial Balance, P&L, Balance Sheet, Day Book, Ledgers, Registers, and Gateway header, immediately re-querying the active report!
  3. **Fiscal Period Lock Management (`Alt+Y -> Fiscal Periods`)**:
     - `COMPANY_ADMIN` can create new fiscal years (`POST /api/v1/companies/{id}/fiscal-years`) and transition period/FY states (`PATCH /api/v1/companies/{id}/periods/{periodId}/state`: `OPEN` / `SOFT_LOCKED` / `CLOSED`) with `If-Match` optimistic concurrency and mandatory lock reason for non-`OPEN` states; broadcasts `PERIOD_STATE_CHANGED` SSE event.
- **Expected Output**: Working date / reporting period genuinely updated via keyboard input in both Web and Swing, immediately reflected in vouchers and financial reports.

---

### `WF-SHL-009`: Context-Sensitive Screen Configuration (`F12`)
- **Evidence Citations**: `DOC-59 §2.2, §3.5`, `DOC-TPB §2`, `server/foundation/company/CompanyController.java` (`GET/PUT /api/v1/companies/{id}/f12-config`), `CompanyDtos.CompanyF12ConfigDto` (31 fields)
- **Trigger / Entry**: `F12` anywhere inside an active company OR Right-Rail `F12: Configure` button.
- **Preconditions**: Active company selected; F12 configuration hydrated from server (`GET /api/v1/companies/{id}/f12-config`) on company selection (NOT only from `sessionStorage`!).
- **Exact Keyboard & Process Flow**:
  1. Pressing `F12` opens a registered `KEY-001` **F12: Configure** modal tailored to the active context (Voucher Entry, Masters, Reports, Banking, Inventory) — NEVER redirecting to Appearance/Theme preferences!
  2. Displays all relevant server-backed F12 toggles across the full 31-field `CompanyF12ConfigDto` schema:
     - **Voucher Entry**: `useCrDrInsteadOfToBy`, `skipDateField`, `useSingleEntryForPaymentReceiptContra`, `warnOnNegativeCash`, `preallocateBills`, `showBillWiseList`, `showBillFinalBalances`, `showCurrentBalanceOfLedgers`, `showBalancesAsOnVoucherDate`, `provideBuyerDetails`, `provideReferenceNoAndDate`, `showInventoryDetails`, `showBatchDetails`, `showGodownDetails`, `showGstTaxAnalysis`, `allowGstRateOverride`, `consolidateStockItemsWithSameRate`, `enableNarrationPerLedger`
     - **Masters**: `provideAliasesAlongWithName`, `provideMailingDetails`, `provideLedgerBankDetails`, `provideStandardRates`
     - **Reports & Display**: `showOpeningBalance`, `showTransactions`, `showNetTransactions`, `showClosingBalance`, `showPercentages`, `reportFormat` (`CONDENSED`/`DETAILED`), `scaleFactor` (`DEFAULT`/`HUNDREDS`/`THOUSANDS`/`LAKHS`/`MILLIONS`/`CRORES`), `showVerticalBalanceSheet`, `showGrossProfitInPnl`
  3. Operator toggles options via keyboard (`Tab`/`Space`) and accepts with `Ctrl+A` -> `PUT /api/v1/companies/{id}/f12-config` (requiring `COMPANY_ADMIN` or explicit config permission and `If-Match` / version guard).
  4. Active screen immediately re-renders using the updated F12 preferences (e.g., `Dr/Cr` vs `To/By` labels, Vertical vs Horizontal Balance Sheet, scale divisor Lakhs/Crores).
- **Expected Output**: All 31 F12 configuration properties hydrated from PostgreSQL 18 on company select, editable via `F12` modal in both Web and Swing, and persisted across sessions and clients.

---

### `WF-SHL-010`: Complete 3-Level Cascading Gateway Navigation (`Level 1 -> Level 2 -> Level 3`)
- **Evidence Citations**: `DOC-59 §2.3`, `DOC-TPB §2`, `ui/shell/gateway.component.ts`, `desktop/ui/GatewayCascadeTree.java`
- **Trigger / Entry**: Default workspace after company selection; `Esc` back from any screen; Top Bar / breadcrumb Gateway return.
- **Preconditions**: Active company selected.
- **Exact Keyboard & Process Flow**:
  1. **Level 1 (`Gateway of MoneyCraft`)** renders 4 grouped sections with underlined bold Tally mnemonics:
     - **MASTERS**: `Create (C)`, `Alter (A)`, `CHart of Accounts (H)`
     - **TRANSACTIONS**: `Vouchers (V)`, `Day Book (K)`, `BaNking (N)`
     - **UTILITIES**: `SmartFind (F)`, `Audit & Verification` (or via `D -> V`)
     - **REPORTS**: `Balance Sheet (B)`, `Profit & Loss A/c (P)`, `Stock Summary (S)`, `Ratio Analysis (R)`, `Display More Reports (D)`, `Statutory Reports (O)` (quick entry), `Dashboard` (optional)
  2. **Navigation Controls (both Web & Swing)**:
     - `ArrowUp` / `ArrowDown`: Move selection highlight within active level.
     - `Enter`: Activate highlighted item (drill into Level 2 / Level 3 submenu OR open leaf screen).
     - **Single-Letter Mnemonic** (when no search/text input focused and no modal open): Pressing highlighted mnemonic letter immediately activates that item (`D` -> `Display More Reports`, then `A` -> `Account Books`, then `L` -> `Ledger` = 3 keystrokes `D -> A -> L`!).
     - `Show More` / `Show Inactive` toggles inside `Create`/`Alter`/`Chart of Accounts` submenus reveal secondary and F11-disabled masters; activating an F11-disabled item prompts to enable the corresponding `F11` feature.
     - `Escape`: Steps back cleanly `Level 3 -> Level 2 -> Level 1` (Layer 5 of 6-layer Escape unwind).
  3. **Feature Integrity**: Every leaf item in Level 1, Level 2, and Level 3 MUST navigate to its genuine screen/mode — NEVER to an unrelated fallback screen (e.g., `Budget` -> `/masters/groups` or `Create` and `Alter` opening the exact same non-differentiated view).
- **Expected Output**: Exact 3-keystroke mouseless traversal across every TallyPrime 7.2 Gateway menu branch in both Web and Swing.

---

### `WF-SHL-011`: All 9 Top Omni-Bar Dropdown Menus (`Alt+K`, `Alt+Y`, `Alt+Z`, `Alt+G`, `Ctrl+G`, `Alt+O`, `Alt+E`, `Alt+M`, `Alt+P`, `F1`)
- **Evidence Citations**: `DOC-59 §2.2`, `DOC-TPB §2`, `ui/shell/erp-shell.component.ts`, `desktop/ui/MoneyCraftDesktopFrame.java`
- **Trigger / Entry**: Pressing `Alt+K` (Company), `Alt+Y` (Data), `Alt+Z` (Exchange), `Alt+G` (Go To), `Ctrl+G` (Switch To), `Alt+O` (Import), `Alt+E` (Export), `Alt+M` (Share), `Alt+P` (Print), `F1` (Help) from anywhere in the shell (when not blocked by a modal).
- **Preconditions**: Authenticated shell loaded.
- **Exact Keyboard & Process Flow**:
  1. Pressing the menu's `Alt+<Letter>` chord MUST visibly open the actual dropdown menu (in Swing: invoke `JMenu.doClick()` / `MenuSelectionManager` so the real popup opens — NEVER merely set a string variable!).
  2. Inside an open dropdown: `ArrowDown`/`ArrowUp` moves highlight, `ArrowLeft`/`ArrowRight` switches adjacent top menus, `Enter` or item mnemonic executes the item, `Esc` closes the dropdown (Layer 2) and returns focus to the active workspace without losing screen/draft state.
  3. **Mandatory Menu Coverage (`DOC-59 §2.2`)**:
     - `Alt+K` **Company**: `Create`, `Alter`, `Change [F3]`, `Select [Alt+F3]`, `Shut [Ctrl+F3]`, `Features [F11]`, `Security & Users`, `Government & Banking Integrations`, `Appearance & Preferences`, `Sign Out`.
     - `Alt+Y` **Data**: `Backup (PostgreSQL 18 Dual-Cluster)`, `Restore / PITR`, `Split Company Data (FY Rollover)`, `Audit Chain Verification (MC-AUDIT-2)`, `Quarantine Console`, `Fiscal Periods [Alt+F2]`, `Data Path & System Status`.
     - `Alt+Z` **Exchange**: `Sync & Outbound Queue`, `Government Portal Profiles`, `e-Invoice / e-Way Bill Queue`, `IMS Sync & Reconciliation`, `Bank Statement / BRS Sync`, `Data Synchronisation Config`.
     - `Alt+G` **Go To** & `Ctrl+G` **Switch To**: Opens fuzzy command/report palette (`WF-SHL-012` / `WF-SHL-013`).
     - `Alt+O` **Import**: `Masters / Vouchers (XML / Tally XML)`, `JSONEx Snapshot`, `Excel / CSV Bulk Import`, `Bank Statements (CSV / MT940 / PDF OCR)`, `Migrate Legacy .1800 Snapshot`, `TDL Extension Package`.
     - `Alt+E` **Export**: `Current Report (PDF / Excel .xlsx / CSV)`, `Masters / Vouchers (XML / JSONEx)`, `GSTR-1 JSON`, `GSTR-3B Summary`, `GSTR-9 One-Click Export`, `TDS FVU 1.2 (24Q / 26Q / 27Q)`.
     - `Alt+M` **Share**: `Email (SMTP Connector)`, `Download PDF`, `Export Statutory Bundle`.
     - `Alt+P` **Print**: `Current Voucher / Report [Ctrl+P]`, `Multi-Voucher Batch Print`, `Cheque Printing`, `Print Configuration` (dedicated print settings dialog, NOT generic F12!).
     - `F1` **Help**: Context-sensitive `F1` help (`WF-SHL-017`), `Keyboard Shortcut Reference`, `Tally Shortcut Migration Guide`, `About MoneyCraft`.
- **Expected Output**: Every Top Omni-Bar menu opens via keyboard and mouse, every item routes to its genuine feature (zero toast stubs, zero misdirected jumps), and `Esc` cleanly dismisses the dropdown.

---

### `WF-SHL-012`: Non-Destructive `Alt+G` (`Go To`) Depth-8 Modal Stack & `<16ms` Restore
- **Evidence Citations**: `DOC-59 §2.2, §3.2`, `DOC-TPB §2` (`<16ms` restore), `ui/state/navigation-stack.store.ts`, `go-to-palette.component.ts`, `desktop/ui/MoneyCraftDesktopFrame.java`
- **Trigger / Entry**: `Alt+G` from any screen (including mid-way through a dirty Voucher Entry with unsaved lines).
- **Preconditions**: Authenticated active company.
- **Exact Keyboard & Process Flow**:
  1. **Capture Originating Focus FIRST**: BEFORE focusing the palette's search input, shell captures the originating DOM element / Swing component focus ID, scroll position, and full draft state (`NavigationStackStore` / `SavedGoToFrameState`).
  2. **Fuzzy Palette**: Opens **Go To** modal (`mode = 'GO_TO'`) with instant fuzzy filtering over all reports, vouchers, masters, statutory returns, and quick actions (`Create Voucher`, `Create Master`, `Alter Master`, `Day Book`, `Ledger Vouchers`, `Trial Balance`, `Balance Sheet`, `P&L`, `GSTR-1/2B/3B/9`, `IMS`, `Stock Summary`, `Bills Receivable/Payable`, `Ratio Analysis`, `Cash/Bank Books`, `Exception Reports`, etc.).
  3. **Push Non-Destructively**: Pressing `Enter` on a destination pushes a new frame onto the `Alt+G` overlay stack (maximum depth **8**; attempting depth 9 shows clear limit message and refuses silent overflow) WITHOUT clearing or resetting the originating voucher draft!
  4. **Nested Stack & Return**: User can press `Alt+G` again inside the overlay (stack depth 2..8). Pressing `Esc` pops the topmost overlay frame (Layer 4) and restores the previous screen's exact draft state, scroll offset, and originating focused input cell within **`<16ms`**.
  5. **Badge Accuracy**: The `Alt+G` stack depth indicator displays the exact count of active `Go To` overlay frames (NEVER inflated by phantom non-overlay SmartFind frames).
- **Expected Output**: Mid-voucher lookup of any report or master via `Alt+G`, up to 8 nested layers deep, unwinding cleanly via `Esc` directly back to the exact voucher cell with zero lost keystrokes.

---

### `WF-SHL-013`: `Ctrl+G` (`Switch To`) & 3-Way `editor.dirty` Unsaved-Draft Guard
- **Evidence Citations**: `DOC-59 §2.2, §3.3`, `DOC-45 §2–3` (`editor.dirty`), `ui/shell/erp-shell.component.ts`, `go-to-palette.component.ts`, `desktop/ui/MoneyCraftDesktopFrame.java`
- **Trigger / Entry**: `Ctrl+G` (`Switch To`), or closing/leaving a dirty editor via `Esc` (Layer 6), `F3`/`Ctrl+F3` company switch/shut, Gateway return, or window close.
- **Preconditions**: Active screen; guard triggers whenever `hasUnsavedDraft === true` / `voucherDraftDirty === true`.
- **Exact Keyboard & Process Flow**:
  1. **`Ctrl+G` Palette**: Opens the **Switch To** fuzzy launcher (`mode = 'SWITCH_TO'`).
  2. **Clean Screen**: If editor is clean (`dirty === false`), selecting a destination clears the `Alt+G` stack and navigates directly to the destination.
  3. **Dirty Screen — Mandatory 3-Way `editor.dirty` Guard**: If editor is dirty (`dirty === true`), selecting a destination (from `Ctrl+G`, `switchWorkspaceFromOverlay`, `Esc` Layer 6, `F3`/`Ctrl+F3`, or window close) MUST record the pending destination and open the `editor.dirty` modal offering exactly 3 actions (`DOC-45 §2`):
     - `Save draft` (`KEY-002`: `s`/`S`): Dispatches the real **asynchronous** draft-save operation, **awaits server confirmation** (`200`/`201`), clears `dirty` ONLY upon confirmed save, closes `editor.dirty`, and automatically completes the pending navigation/switch! If validation or HTTP save fails, stays on the editor showing field/problem errors (never silently discards).
     - `Discard` (`KEY-002`: `d`/`D`): Clears `dirty`, closes `editor.dirty`, and proceeds to the pending destination.
     - `Stay` (`KEY-002`: `t`/`T`, or `Esc`): Closes `editor.dirty`, cancels pending navigation, and returns focus to the originating editor cell with all unsaved edits intact.
- **Expected Output**: Zero accidental data loss on `Ctrl+G`, `Esc`, `F3`, `Ctrl+F3`, or window close; `Save draft` genuinely awaits async persistence before navigating.

---

### `WF-SHL-014`: Global Multi-Company `SmartFind` (`Alt+F` / `Ctrl+F` + Double-`Ctrl+F` Passthrough)
- **Evidence Citations**: `DOC-59 §1.3, §3.4`, `server/reporting/web/SmartFindController.java`, `SmartFindService.java`, `ui/shared/components/smart-find-modal/smart-find-modal.component.ts`, `desktop/client/DesktopApiClient.java`
- **Trigger / Entry**: `Alt+F` (primary, zero browser collision) or `Ctrl+F` (first press intercepts and opens SmartFind; second `Ctrl+F` while SmartFind is already open passes through to native browser page-find in Web!).
- **Preconditions**: Authenticated active company.
- **Exact Keyboard & Process Flow**:
  1. Opens **SmartFind** modal with focus on the search input and scope badge (`CURRENT_COMPANY` default; `Alt+S` toggles `CURRENT_COMPANY` <-> `ALL_OPEN_COMPANIES`).
  2. Typing (debounced, or `Enter`) queries `GET /api/v1/companies/{id}/search/smartfind?q=<query>&scope=<scope>&limit=20` across Ledgers, Stock Items, Vouchers (voucher number, narration, party, exact amount), GSTINs/Registrations, Batches, and Cost Centres.
  3. Results render grouped by entity type with company badge when `ALL_OPEN_COMPANIES` is active; `ArrowUp`/`ArrowDown` moves selection, `Enter` opens the selected match.
  4. **Cross-Company Result Handling**: If the selected result belongs to a **different** open company (`result.companyId !== activeCompanyId`):
     - If current screen is clean, switch active company to `result.companyId` FIRST, then navigate to canonical `/app/...` route for that result (WITHOUT creating a phantom `Alt+G` stack frame!).
     - If current screen is dirty, either push an `Alt+G` non-destructive overlay that cleanly isolates the target company context (or prompt `editor.dirty` before cross-company switch) — NEVER navigate to a target company's voucher UUID under the wrong active company (404)!
  5. **Clean Navigation Stack Hygiene**: Opening a SmartFind result when `isDirty === false` MUST NOT leave a phantom entry in `NavigationStackStore` (`depth()` MUST remain `0`, `Alt+G` badge MUST NOT show `1`, `F4`–`F10` voucher jumps MUST remain enabled, and next `Esc` MUST work normally).
- **Expected Output**: Sub-second fuzzy search across all entities and open companies in both Web and Swing, canonical `/app/...` routing, clean Escape & stack behavior, and Web double-`Ctrl+F` browser passthrough.

---

### `WF-SHL-015`: 6-Layer `Escape` Unwind Priority, `request.uncertain`, `error.recoverable` & `commands.menu`
- **Evidence Citations**: `DOC-59 §3.1`, `DOC-45 §2–3`, `DOC-50 §6` (`HELP-A`), `ui/shell/erp-shell.component.ts`, `desktop/ui/MoneyCraftDesktopFrame.java`
- **Trigger / Entry**: `Escape` key press anywhere in Web or Swing; uncertain network failure during financial mutation; `Ctrl+K` / `Commands` button for `commands.menu`.
- **Preconditions**: Any authenticated or login state.
- **Exact 6-Layer `Escape` Unwind Priority (`DOC-59 §3.1`)**:
  - **Layer 1 (Highest)**: Contextual Help overlay / popover (`HELP-A`) -> closes Help ONLY; underlying modal, dropdown, `Alt+G` stack, and draft stay 100% untouched.
  - **Layer 2**: Open Top Omni-Bar dropdown / combobox / inline autocomplete -> closes dropdown ONLY.
  - **Layer 3**: Active Modal Dialog (`F11`, `F12`, `F2`, `Alt+F2`, `Alt+G` palette, `SmartFind`, `Keyboard Settings`, `commands.menu`, `editor.dirty`, `error.recoverable`, `request.uncertain`) -> closes modal, **EXCEPT**:
    - **`request.uncertain` (`DOC-45 §2`)**: `Escape` MUST be a strict **no-op**! Must NEVER close `request.uncertain` AND must NEVER fall through to pop an underlying `Alt+G` overlay!
    - **`company.initial`**: `Escape` MUST NOT dismiss startup company selection into a broken company-less workspace.
  - **Layer 4**: Active `Alt+G` (`Go To`) overlay stack (`depth > 0`) -> pops topmost overlay frame and restores previous screen/draft/focus in `<16ms`.
  - **Layer 5**: 3-Level Gateway submenu (`Level 3 -> Level 2 -> Level 1`) -> steps up one menu level (or from a leaf report/master back to parent Gateway level).
  - **Layer 6 (Lowest)**: Current screen exit -> if `dirty === true`, opens 3-way `editor.dirty` modal (`WF-SHL-013`); if clean on a workspace screen, returns to Gateway Level 1; if on Gateway Level 1, opens Quit / Shut confirmation.
- **`request.uncertain` Workflow (`DOC-45 §2`)**:
  1. Triggered whenever a financial mutation (`POST`/`PUT`) encounters transport timeout / network disconnect with unknown server commit outcome (`UncertainTransportException` / HTTP 0 / 504).
  2. Displays the original `Idempotency-Key` and mutation summary with 3 actions:
     - `Check status` (`c`/`C`): Queries the authoritative server endpoint (`GET` voucher / receipt check) to determine whether the original write committed.
     - `Retry original` (`r`/`R`): **STRICTLY DISABLED** until `Check status` has executed and confirmed the mutation did not already commit! Replays the **exact** original `Idempotency-Key`, `If-Match`, and wire payload (never allocates a second financial key!).
     - `Keep draft` (`k`/`K`): Dismisses modal explicitly while keeping draft & intention tracked.
- **`commands.menu` Workflow (`DOC-45 §2–3`)**:
  1. Opens modal with a focused `Search` input filtering all 13 contract rows (`company.open`, `company.create`, `company.alter`, `ledger.create`, `journal.create`, `journal.saveDraft`, `journal.approve`, `journal.post`, `report.open`, `report.refresh`, `help.open`, `preferences.open`, `session.logout`) with accurate enablement predicates (disabling actions whose preconditions/permissions are unmet).
  2. Supports `KEY-002` letter activation when search input is not focused, or arrow + `Enter` selection.
- **Expected Output**: Deterministic, non-destructive Escape unwinding in both live Web and live Swing windows; zero duplicate financial writes on uncertain network failure.

---

### `WF-SHL-016`: `schemaVersion: 2` Preferences — Appearance (`Light/Dark/System`), Text Scale (`75%..200%`), `KEY-001/002` Keyboard & Multi-User Isolation
- **Evidence Citations**: `DOC-50 §1–7`, `DOC-52 §2`, `DOC-SCHEMA`, `DOC-SWG-03`, `server/foundation/preferences/*`, `ui/core/preferences/*`, `desktop/preferences/*`
- **Trigger / Entry**: `Alt+K -> Appearance & Preferences` / `Preferences` button / OS macOS `Cmd+,` (`APP_PREFERENCES`) / Keyboard Settings modal.
- **Preconditions**: Pre-login uses local device fallback (`light`, `100%`, baseline keyboard); post-login hydrates `GET /api/v1/me/ui-preferences` with `ETag`.
- **Exact Keyboard & Process Flow**:
  1. **Schema v2 Structure (`DOC-SCHEMA`)**:
     - `appearance`: `"light" | "dark" | "system"` (follows OS `prefers-color-scheme` in Web and OS dark-mode detector in Swing — NEVER hardcoded `() -> false`!).
     - `textScalePercent`: discrete allowed values `[75, 85, 90, 100, 110, 125, 150, 175, 200]`.
     - `keyboard`: `{ profileId, modalActionLetterMode: "CHARACTER" | "OFF" | "MODIFIER", customOverrides }` validated server-side against the **closed** registry of known `contextId`, `commandId`, `chordId`, and `profileId` (`DOC-52 §2`).
  2. **Precedence & Scopes (`DOC-50 §4`)**:
     - Signed-in user can choose **My Account** (`PATCH /api/v1/me/ui-preferences` with `If-Match` + `Idempotency-Key`, synced across browsers and Swing) OR **This Device Only (Local Override)** (persisted locally scoped by `hostOrigin + subjectScope`, overriding account defaults on this workstation) OR **Clear Local Override**.
  3. **Live Application**: Changing appearance or text scale immediately updates ALL rendered surfaces (in Web: root CSS custom properties & `data-theme`; in Swing: `BrandSwingTheme` + `SwingUtilities.updateComponentTreeUI` and dynamic foreground/background updates on every panel/table/button without restart) while keeping Swing network `PATCH` strictly **off-EDT** (`[SW-S04]`, never `.join()` on EDT!).
  4. **412 Precondition Failed Conflict Recovery (`DOC-50 §5`, `DOC-52 §2`)**:
     - On stale `If-Match`, server returns `412` ProblemDetail containing `serverCurrent` (or aligned `current` contract), `serverRevision`, `serverEtag`, `subjectScope`.
     - Client presents conflict banner allowing user to **Reload Latest** or **Re-Apply My Changes** against the latest `ETag`.
  5. **Keyboard Settings Modal (`KEY-001` / `KEY-002`)**:
     - Displays editable mode selector (`CHARACTER` / `OFF` / `MODIFIER`), qualified binding profile selector, custom shortcut override editor with collision validation, `Apply`, `Reset defaults`, and `Close`.
  6. **Multi-User Isolation (`DOC-50 §7`)**:
     - On Logout (`User A`), ALL in-memory and session-scoped preferences, active company context, and cached tokens are wiped; when `User B` signs in, `User B`'s account preferences and company grants hydrate cleanly with zero leakage from `User A`.
- **Expected Output**: Seamless Light/Dark/System + `75%..200%` scaling + `KEY-001/002` preferences synchronized via `/api/v1/me/ui-preferences` across Web and Swing without EDT blocking or cross-user leakage.

---

### `WF-SHL-017`: `F1` Local Contextual Help (`HELP-110-001..026`)
- **Evidence Citations**: `DOC-50 §6`, `DOC-57`, `contextual_help_catalogue.json`, `DOC-59 §2.2, §3.1`, `ui/shared/components/contextual-help/*`, `desktop/help/ContextualHelpCatalog.java`
- **Trigger / Entry**: Pressing `F1` anywhere in Web or Swing, OR clicking a control's `?` icon, OR `Help` menu item.
- **Preconditions**: 100% local bundled help catalogue (zero external network fetches, air-gapped safe).
- **Exact Keyboard & Process Flow**:
  1. Pressing `F1` inspects the **currently focused control, active modal context, or active route/view** and resolves the matching `HELP-110-001..025` entry (e.g., Voucher Entry -> `HELP-110-008`, Trial Balance -> `HELP-110-011`, F11 Features -> `HELP-110-004`, Appearance -> `HELP-110-001`, Keyboard -> `HELP-110-002`, etc.) — NEVER hardcoding a single static entry (`HELP-110-026` in Web or `HELP-110-001` in Swing)!
  2. Keyboard Shortcut Reference is reachable explicitly via `F1 Help -> Keyboard Shortcut Reference` (using a canonical unified ID across Web and Swing — resolving the current `HELP-110-026` ID collision!).
  3. **HELP-A Dismissal Priority**: Pressing `Escape` while Help panel/tooltip is open closes **ONLY** the Help panel (Layer 1) and restores focus to the exact originating control/modal without cancelling or altering the underlying workflow or draft.
- **Expected Output**: Context-accurate, offline-first contextual help in both Web and Swing with unified catalogue IDs and strict Layer-1 Escape dismissal.

---

### `WF-SHL-018`: Sign-Out, Session Expiry, Window Close & macOS Dock Reopen Lifecycle
- **Evidence Citations**: `DOC-50 §7`, `DOC-SWG-02 §2, §5` (`S-02`, `S-06`), `ui/core/auth/auth.store.ts`, `desktop/platform/NativeDesktopPlatformAdapter.java`, `desktop/client/DesktopSessionCoordinator.java`
- **Trigger / Entry**: `Alt+K -> Sign Out`, `session.logout` in `commands.menu`, `401` session expiration, OS Window Close (`X` / `Cmd+W`), OS Quit (`Cmd+Q` / `Ctrl+Q` / `File -> Exit`), macOS Dock icon click.
- **Preconditions**: Active authenticated session (optionally with dirty draft or unresolved uncertain write).
- **Exact Keyboard & Process Flow**:
  1. **Dirty & Uncertain Guard**: Before Sign-Out, Window Close, or Quit, check `hasUnsavedDraft` (`editor.dirty`) and unresolved `request.uncertain` — block close/quit until user resolves (`canSafelyQuitOrClose`).
  2. **Explicit Sign-Out**:
     - Web: Calls `POST /api/v1/auth/logout`, clears `AuthStore`, **resets `CompanyContextStore`** (`openCompanies`, `activeCompanyId`, `companiesLoaded=false`, `periods`, `f12Config`, `hasUnsavedDraft=false`, `sessionStorage` `mc.activeCompanyId`), resets `NavigationStackStore`, resets `SmartFindStore`, clears `UiPreferencesService` account state, closes SSE stream, and navigates to `/login`.
     - Swing: Calls `NativePkceAuthClient.logout()` (wipes in-memory access token + deletes OS vault refresh token + best-effort `POST /api/v1/auth/native/revoke`), clears `DesktopApiClient` transient state, resets `DesktopPreferencesManager` and `DesktopCommandRegistry`, clears `activeCompany`/`activeVoucher`/epochs, and returns to Sign-In screen.
  3. **Swing Native Window Close (`S-02`)**:
     - Live `JFrame` MUST use `DO_NOTHING_ON_CLOSE` with a `WindowListener` delegating to `platformAdapter.requestWindowClose()` -> `sessionCoordinator.onWindowClosed(applicationTerminated)`.
     - **macOS**: Hides the window (`windowVisible = false`), keeps app alive in menu bar/Dock; clicking Dock icon fires `APP_EVENT_REOPENED` -> `platformAdapter.triggerDockReopen()` -> `sessionCoordinator.onWindowReopened()` (rotates refresh token if access token expired, or forces clean sign-out & Sign-In screen if vault locked) -> re-shows `nativeWindow`.
     - **Windows / Linux**: Closing primary window terminates session, calls `signOut()` to wipe in-memory tokens, and exits cleanly.
- **Expected Output**: Complete multi-user state isolation on logout in Web and Swing; safe, guarded OS-native window close and macOS Dock reopen lifecycle in Swing.
