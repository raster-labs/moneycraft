import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, ParamMap, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import {
  AuthStore,
  CompanyGrantSummary,
  CompanyRole,
  OidcIssuerInfo,
} from '../../core/auth/auth.store';
import { PasskeyService } from '../../core/auth/passkey.service';
import { extractApiErrorMessage } from '../../core/http/problem-details.interceptor';
import { RuntimeConfigService } from '../../core/http/runtime-config.service';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { ExactDecimal, RUPEE_SYMBOL } from '../../core/money/exact-decimal';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { SemanticIconComponent } from '../../shared/components/semantic-icon/semantic-icon.component';
import { CompanyContextStore } from '../../state/company-context.store';
import { DataVerificationReportDto } from '../exchange/exchange.models';
import { ExchangeService } from '../exchange/exchange.service';
import { AuditForensicEventDto } from '../statutory/statutory.models';
import { StatutoryService } from '../statutory/statutory.service';
import {
  AdminPrincipalRecord,
  AuditChainVerifyResponse,
  BackupSnapshotDto,
  CreatedServiceKeyResponse,
  DataRepairMode,
  DataRepairRunDto,
  OidcLinkDto,
  PasskeySummaryDto,
  RestoreCompanyResultDto,
  RestoreMode,
  ServiceKeySummaryDto,
  SplitJobDto,
  StepUpActionCode,
  TotpEnrollResponse,
  TotpStatusDto,
} from './admin-data-ops.models';
import { AdminDataOpsService } from './admin-data-ops.service';

export type { AdminPrincipalRecord, AuditChainVerifyResponse, CreatedServiceKeyResponse };

export type AdminConsoleSection =
  | 'all'
  | 'users'
  | 'security'
  | 'backup'
  | 'restore'
  | 'split'
  | 'verify'
  | 'repair'
  | 'audit'
  | 'quarantine';

export type RoleSecurityPreset =
  | 'CUSTOM'
  | 'COMPANY_ADMIN'
  | 'ACCOUNTANT'
  | 'AUDITOR_APPROVER'
  | 'DATA_ENTRY'
  | 'VIEWER'
  | 'OWNER';

const AVAILABLE_SERVICE_KEY_SCOPES: readonly string[] = [
  'VOUCHER_READ',
  'VOUCHER_WRITE',
  'MASTER_READ',
  'MASTER_WRITE',
  'REPORT_EXPORT',
  'EXCHANGE_IMPORT',
  'EXCHANGE_EXPORT',
  'BANKING_READ',
];

function createIdempotencyKey(prefix: string): string {
  const rand =
    typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
  return `${prefix}-${rand}`;
}

@Component({
  selector: 'mc-admin-console',
  standalone: true,
  imports: [FormsModule, RouterLink, CodeBadgeComponent, SemanticIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mc-admin-layout">
      <div class="mc-admin-header">
        <div>
          <h1>Administration, RBAC, Security Keys, MFA &amp; Alt+Y Data Operations</h1>
          <p class="mc-admin-sub">
            Manage Protected Authority DB principals, company role grants (<strong>MC-OBJECT-1</strong>),
            Enterprise OIDC federation &amp; links (<strong>MC-FED-01</strong>), scoped service API keys,
            WebAuthn passkeys, TOTP MFA, <strong>Alt+Y</strong> Backup/Restore/Split/Verify/Repair,
            <strong>MC-AUDIT-2</strong> hash-chain verification, and Quarantine DR controls.
          </p>
        </div>
        @if (authStore.isSuperAdmin()) {
          <a
            routerLink="/app/admin/government-integrations"
            class="mc-btn mc-btn-primary"
            data-testid="admin-gov-integrations-link"
          >
            <mc-icon name="approve-shield" [size]="16" />
            <span>Government &amp; Connected Banking Vault (SUPER_ADMIN)</span>
          </a>
        } @else {
          <span class="mc-badge mc-badge-slate" data-testid="admin-gov-superadmin-notice">
            Govt / Banking Vault: SUPER_ADMIN Only
          </span>
        }
      </div>

      <div class="mc-admin-section-tabs" role="tablist" aria-label="Admin Console Focus Tabs">
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-all"
          [class.mc-btn-primary]="activeSection() === 'all'"
          (click)="focusSection('all')"
        >
          All Controls
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-users"
          [class.mc-btn-primary]="activeSection() === 'users'"
          (click)="focusSection('users')"
        >
          Users &amp; Grants
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-security"
          [class.mc-btn-primary]="activeSection() === 'security'"
          (click)="focusSection('security')"
        >
          Keys, Passkeys, OIDC &amp; TOTP
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-backup"
          [class.mc-btn-primary]="activeSection() === 'backup'"
          (click)="focusSection('backup')"
        >
          Backup (Alt+Y)
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-restore"
          [class.mc-btn-primary]="activeSection() === 'restore'"
          (click)="focusSection('restore')"
        >
          Restore
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-split"
          [class.mc-btn-primary]="activeSection() === 'split'"
          (click)="focusSection('split')"
        >
          Split FY
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-verify"
          [class.mc-btn-primary]="activeSection() === 'verify'"
          (click)="focusSection('verify')"
        >
          Verify Data
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-repair"
          [class.mc-btn-primary]="activeSection() === 'repair'"
          (click)="focusSection('repair')"
        >
          Safe Repair
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-audit"
          [class.mc-btn-primary]="activeSection() === 'audit'"
          (click)="focusSection('audit')"
        >
          MC-AUDIT-2 Chain &amp; Forensics (Alt+Shift+A)
        </button>
        <button
          type="button"
          class="mc-btn"
          data-testid="admin-tab-quarantine"
          [class.mc-btn-primary]="activeSection() === 'quarantine'"
          (click)="focusSection('quarantine')"
        >
          Quarantine DR &amp; Recovery
        </button>
      </div>

      @if (statusMessage(); as msg) {
        <div class="mc-status-banner mc-status-confirmed" role="status" data-testid="admin-status-banner">
          <mc-icon name="confirmed" [size]="20" />
          <span>{{ msg }}</span>
        </div>
      }
      @if (errorMessage(); as err) {
        <div class="mc-status-banner mc-status-error" role="alert" data-testid="admin-error-banner">
          <mc-icon name="error" [size]="20" />
          <span>{{ err }}</span>
        </div>
      }

      <!-- =============================================================== -->
      <!-- ALT+Y COMPANY DATA OPERATIONS TABS (W8-WEB-006)                 -->
      <!-- =============================================================== -->

      @if (activeSection() === 'backup') {
        <section
          class="mc-card mc-admin-card"
          data-testid="data-ops-backup-section"
          aria-label="Company Backup Snapshot"
        >
          <div class="mc-oidc-header-row">
            <div>
              <h2>Alt+Y &rarr; Backup Company Snapshot (REPEATABLE READ + SHA-256)</h2>
              <p class="mc-card-note">
                Active Company:
                @if (companyContext.activeCompany(); as active) {
                  <strong>{{ active.legalName }}</strong> (<mc-code-badge [code]="active.code" />)
                } @else {
                  <span>No active company selected.</span>
                }
              </p>
            </div>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="data-backup-refresh-btn"
              (click)="loadBackups()"
            >
              <mc-icon name="refresh" [size]="16" />
              <span>Refresh Backups</span>
            </button>
          </div>

          <form (ngSubmit)="createCompanyBackup()" class="mc-stack-form mc-subpanel">
            <div class="mc-two-col">
              <div>
                <label class="mc-field-label" for="bak-label">Backup Label</label>
                <input
                  id="bak-label"
                  type="text"
                  name="backupLabel"
                  class="mc-input"
                  data-testid="data-backup-label-input"
                  [(ngModel)]="backupLabel"
                  placeholder="e.g. Pre-Audit FY25-26 Closing Snapshot"
                  required
                />
              </div>
              <div>
                <label class="mc-field-label" for="bak-enc-pass">
                  Optional AES-256 Encryption Passphrase (Blank = Plain .mcbak.zip)
                </label>
                <input
                  id="bak-enc-pass"
                  type="password"
                  name="backupEncryptPassword"
                  class="mc-input"
                  data-testid="data-backup-encrypt-input"
                  [(ngModel)]="backupEncryptPassword"
                  placeholder="Optional strong passphrase..."
                />
              </div>
            </div>
            <label class="mc-field-label mc-inline-check">
              <input
                type="checkbox"
                name="backupIncludeEditLog"
                data-testid="data-backup-editlog-checkbox"
                [(ngModel)]="backupIncludeEditLog"
              />
              <span>Include Immutable MCA Edit Log Trail in Backup Archive</span>
            </label>
            <div class="mc-quarantine-btns">
              <button
                type="submit"
                class="mc-btn mc-btn-primary"
                data-testid="data-backup-create-btn"
                [disabled]="dataOpsBusy() || !companyContext.activeCompany()"
              >
                {{ dataOpsBusy() ? 'Creating Snapshot...' : 'Create Backup Archive' }}
              </button>
            </div>
          </form>

          <h3>Stored Backup Snapshots</h3>
          @if (backups().length === 0) {
            <div class="mc-empty-records" data-testid="data-backups-empty">
              No backup snapshots stored yet for this company.
            </div>
          } @else {
            <div class="mc-forensic-table-wrap">
              <table class="mc-table mc-table-dense" data-testid="data-backups-table">
                <thead>
                  <tr>
                    <th>Label</th>
                    <th>Security &amp; Edit Log</th>
                    <th>Size</th>
                    <th>SHA-256 Digest</th>
                    <th>Created At</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  @for (bak of backups(); track bak.id) {
                    <tr>
                      <td><strong>{{ bak.label }}</strong></td>
                      <td>
                        @if (bak.encrypted) {
                          <span class="mc-badge mc-badge-warning" [attr.data-testid]="'bak-enc-badge-' + bak.id">
                            AES-256 Encrypted
                          </span>
                        } @else {
                          <span class="mc-badge mc-badge-slate">Standard ZIP</span>
                        }
                        @if (bak.includeEditLog) {
                          <span class="mc-badge mc-badge-jade">MCA Edit Log</span>
                        }
                      </td>
                      <td class="mc-code">{{ formatBytes(bak.sizeBytes) }}</td>
                      <td><mc-code-badge [code]="bak.sha256Hex.slice(0, 18) + '...'" /></td>
                      <td class="mc-code">{{ bak.createdAt }}</td>
                      <td>
                        <button
                          type="button"
                          class="mc-btn mc-btn-secondary"
                          [attr.data-testid]="'bak-download-btn-' + bak.id"
                          (click)="downloadBackup(bak)"
                        >
                          Download .mcbak.zip
                        </button>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      @if (activeSection() === 'restore') {
        <section
          class="mc-card mc-admin-card"
          data-testid="data-ops-restore-section"
          aria-label="Restore Company Backup"
        >
          <h2>Alt+Y &rarr; Restore Company Backup (Step-Up Verification Required)</h2>
          <p class="mc-card-note">
            Restore from a stored snapshot or upload a verified <code>.mcbak.zip</code> archive.
            Choose <strong>NEW_COMPANY</strong> (safe side-by-side clone) or <strong>REPLACE_TARGET</strong>
            (auto-captures a pre-restore safety snapshot before overwriting).
          </p>

          <div class="mc-stack-form mc-subpanel">
            <div class="mc-two-col">
              <div>
                <label class="mc-field-label" for="res-source">Backup Source</label>
                <select
                  id="res-source"
                  class="mc-select"
                  data-testid="data-restore-source-select"
                  [ngModel]="restoreSourceMode()"
                  (ngModelChange)="restoreSourceMode.set($event)"
                >
                  <option value="STORED">Stored Server Snapshot</option>
                  <option value="UPLOAD">Upload .mcbak.zip File</option>
                </select>
              </div>
              <div>
                <label class="mc-field-label" for="res-mode">Restore Mode</label>
                <select
                  id="res-mode"
                  class="mc-select"
                  data-testid="data-restore-mode-select"
                  [ngModel]="restoreMode()"
                  (ngModelChange)="restoreMode.set($event)"
                >
                  <option value="NEW_COMPANY">NEW_COMPANY (Safe Clone)</option>
                  <option value="REPLACE_TARGET">REPLACE_TARGET (In-Place Overwrite)</option>
                </select>
              </div>
            </div>

            @if (restoreSourceMode() === 'STORED') {
              <div>
                <label class="mc-field-label" for="res-backup-id">Select Stored Backup</label>
                <select
                  id="res-backup-id"
                  class="mc-select"
                  data-testid="data-restore-backup-select"
                  [(ngModel)]="restoreSelectedBackupId"
                >
                  <option value="">-- Select a backup snapshot --</option>
                  @for (bak of backups(); track bak.id) {
                    <option [value]="bak.id">
                      {{ bak.label }} ({{ bak.encrypted ? 'Encrypted' : 'Plain' }} &bull; {{ bak.sha256Hex.slice(0, 12) }})
                    </option>
                  }
                </select>
              </div>
            } @else {
              <div>
                <label class="mc-field-label" for="res-file-upload">Upload .mcbak.zip Archive</label>
                <input
                  id="res-file-upload"
                  type="file"
                  accept=".zip,.mcbak.zip"
                  class="mc-input"
                  data-testid="data-restore-file-input"
                  (change)="onRestoreFileSelected($event)"
                />
                @if (restoreUploadedFile(); as file) {
                  <div class="mc-card-note">Selected archive: <code>{{ file.name }}</code> ({{ formatBytes(file.size) }})</div>
                }
              </div>
            }

            @if (restoreMode() === 'NEW_COMPANY') {
              <div class="mc-two-col">
                <div>
                  <label class="mc-field-label" for="res-new-code">Target New Company Code</label>
                  <input
                    id="res-new-code"
                    type="text"
                    class="mc-input mc-code"
                    data-testid="data-restore-new-code-input"
                    [(ngModel)]="restoreTargetCompanyCode"
                    placeholder="e.g. RESTORED_FY25"
                  />
                </div>
                <div>
                  <label class="mc-field-label" for="res-new-name">Target New Legal Name</label>
                  <input
                    id="res-new-name"
                    type="text"
                    class="mc-input"
                    data-testid="data-restore-new-name-input"
                    [(ngModel)]="restoreTargetCompanyLegalName"
                    placeholder="e.g. Acme India Restored Books"
                  />
                </div>
              </div>
            } @else {
              <div>
                <label class="mc-field-label" for="res-confirm-code">
                  Confirm Target Company Code to Overwrite (must match active company code)
                </label>
                <input
                  id="res-confirm-code"
                  type="text"
                  class="mc-input mc-code"
                  data-testid="data-restore-confirm-overwrite-input"
                  [(ngModel)]="restoreConfirmOverwriteCode"
                  [placeholder]="companyContext.activeCompany()?.code || 'COMPANY_CODE'"
                />
              </div>
            }

            <div class="mc-two-col">
              <div>
                <label class="mc-field-label" for="res-dec-pass">Decryption Password (If Encrypted)</label>
                <input
                  id="res-dec-pass"
                  type="password"
                  class="mc-input"
                  data-testid="data-restore-password-input"
                  [(ngModel)]="restoreDecryptionPassword"
                />
              </div>
              <div>
                <label class="mc-field-label" for="res-sha">Expected SHA-256 Checksum (Optional)</label>
                <input
                  id="res-sha"
                  type="text"
                  class="mc-input mc-code"
                  data-testid="data-restore-sha256-input"
                  [(ngModel)]="restoreExpectedSha256"
                  placeholder="Optional 64-char SHA-256 verification"
                />
              </div>
            </div>

            <div class="mc-quarantine-btns">
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="data-restore-submit-btn"
                [disabled]="dataOpsBusy() || !companyContext.activeCompany()"
                (click)="requestRestoreCompany()"
              >
                Restore Company (Step-Up Auth Required)
              </button>
            </div>
          </div>

          @if (restoreResult(); as res) {
            <div class="mc-audit-result" data-testid="data-restore-result">
              <div>
                Restored Company: <strong>{{ res.restoredCompanyCode }}</strong>
                (<mc-code-badge [code]="res.restoredCompanyId" />) &bull; Mode: {{ res.mode }}
                @if (res.balanced) {
                  <span class="mc-badge mc-badge-jade">TB BALANCED</span>
                } @else {
                  <span class="mc-badge mc-badge-danger">TB VARIANCE</span>
                }
              </div>
              <div>
                Groups: {{ res.importedGroups }} &bull; Ledgers: {{ res.importedLedgers }} &bull;
                Stock Items: {{ res.importedStockItems }} &bull; Vouchers: {{ res.importedVouchers }} &bull;
                Trial Balance Variance: <span class="mc-amount">{{ formatInr(res.trialBalanceDifference) }}</span>
              </div>
              <div>
                Verified SHA-256: <mc-code-badge [code]="res.verifiedSha256Hex" />
                @if (res.safetyPreRestoreBackupId) {
                  <span> &bull; Safety Pre-Restore Backup: <mc-code-badge [code]="res.safetyPreRestoreBackupId" /></span>
                }
              </div>
            </div>
          }
        </section>
      }

      @if (activeSection() === 'split') {
        <section
          class="mc-card mc-admin-card"
          data-testid="data-ops-split-section"
          aria-label="Split Financial Year"
        >
          <div class="mc-oidc-header-row">
            <div>
              <h2>Alt+Y &rarr; Split Financial Year (Zero-Variance Closing-to-Opening Carry Forward)</h2>
              <p class="mc-card-note">
                Preview exact ledger closing balances, bill-wise outstandings, and stock batches
                carried forward across Period 1 and Period 2 before authorizing with Step-Up.
              </p>
            </div>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="data-splits-refresh-btn"
              (click)="loadSplits()"
            >
              <mc-icon name="refresh" [size]="16" />
              <span>Refresh History</span>
            </button>
          </div>

          <div class="mc-stack-form mc-subpanel">
            <div class="mc-three-col">
              <div>
                <label class="mc-field-label" for="spl-date">Split From Date (ISO)</label>
                <input
                  id="spl-date"
                  type="date"
                  class="mc-input"
                  data-testid="data-split-date-input"
                  [(ngModel)]="splitDate"
                />
              </div>
              <div>
                <label class="mc-field-label" for="spl-p1-code">Period 1 Company Code</label>
                <input
                  id="spl-p1-code"
                  type="text"
                  class="mc-input mc-code"
                  data-testid="data-split-p1-code-input"
                  [(ngModel)]="splitPeriod1Code"
                  placeholder="e.g. ACME_P1"
                />
              </div>
              <div>
                <label class="mc-field-label" for="spl-p2-code">Period 2 Company Code</label>
                <input
                  id="spl-p2-code"
                  type="text"
                  class="mc-input mc-code"
                  data-testid="data-split-p2-code-input"
                  [(ngModel)]="splitPeriod2Code"
                  placeholder="e.g. ACME_P2"
                />
              </div>
            </div>

            <div class="mc-two-col">
              <div>
                <label class="mc-field-label" for="spl-p1-name">Period 1 Legal Name (Optional)</label>
                <input
                  id="spl-p1-name"
                  type="text"
                  class="mc-input"
                  [(ngModel)]="splitPeriod1Name"
                />
              </div>
              <div>
                <label class="mc-field-label" for="spl-p2-name">Period 2 Legal Name (Optional)</label>
                <input
                  id="spl-p2-name"
                  type="text"
                  class="mc-input"
                  [(ngModel)]="splitPeriod2Name"
                />
              </div>
            </div>

            <div class="mc-quarantine-btns">
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="data-split-preview-btn"
                [disabled]="dataOpsBusy() || !companyContext.activeCompany()"
                (click)="previewFinancialYearSplit()"
              >
                Step 1: Preview Carry-Forward Balances
              </button>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="data-split-execute-btn"
                [disabled]="dataOpsBusy() || !splitPreview() || !splitPreview()?.preCheckPassed"
                (click)="requestExecuteSplit()"
              >
                Step 2: Execute Split (Step-Up Auth Required)
              </button>
            </div>
          </div>

          @if (splitPreview(); as prev) {
            <div class="mc-audit-result" data-testid="data-split-preview-card">
              <div>
                Split Preview ({{ prev.splitDate }}):
                @if (prev.preCheckPassed) {
                  <span class="mc-badge mc-badge-jade">PRE-CHECK PASSED</span>
                } @else {
                  <span class="mc-badge mc-badge-danger">PRE-CHECK BLOCKED</span>
                }
                &bull; Ledgers: {{ prev.carryForwardLedgerCount }} &bull;
                Bills: {{ prev.carryForwardBillCount }} &bull;
                Batches: {{ prev.carryForwardBatchCount }}
              </div>
              <div class="mc-split-tb-totals">
                <span>Opening TB Dr: <strong class="mc-amount">{{ formatInr(prev.openingTbDr) }}</strong></span>
                <span>Opening TB Cr: <strong class="mc-amount">{{ formatInr(prev.openingTbCr) }}</strong></span>
                <span>
                  Variance:
                  <strong class="mc-amount" data-testid="data-split-variance">{{ formatInr(prev.varianceAmount) }}</strong>
                </span>
              </div>
              @if (prev.carryForwardLedgers.length > 0) {
                <div class="mc-forensic-table-wrap">
                  <table class="mc-table mc-table-dense" data-testid="data-split-preview-table">
                    <thead>
                      <tr>
                        <th>Ledger</th>
                        <th>Group</th>
                        <th>Nature</th>
                        <th>Opening Dr</th>
                        <th>Opening Cr</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (l of prev.carryForwardLedgers; track l.sourceLedgerId) {
                        <tr>
                          <td>{{ l.ledgerName }}</td>
                          <td>{{ l.groupName }}</td>
                          <td class="mc-code">{{ l.nature }}</td>
                          <td class="mc-amount">{{ formatInr(l.openingDebit) }}</td>
                          <td class="mc-amount">{{ formatInr(l.openingCredit) }}</td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }
            </div>
          }

          <h3>Completed Split History</h3>
          @if (splitHistory().length === 0) {
            <div class="mc-empty-records">No financial year splits recorded yet.</div>
          } @else {
            <table class="mc-table mc-table-dense" data-testid="data-splits-history-table">
              <thead>
                <tr>
                  <th>Split Date</th>
                  <th>Period 1 Code</th>
                  <th>Period 2 Code</th>
                  <th>Status</th>
                  <th>Variance</th>
                </tr>
              </thead>
              <tbody>
                @for (job of splitHistory(); track job.id) {
                  <tr>
                    <td class="mc-code">{{ job.splitDate }}</td>
                    <td><mc-code-badge [code]="job.period1CompanyCode" /></td>
                    <td><mc-code-badge [code]="job.period2CompanyCode" /></td>
                    <td><span class="mc-badge mc-badge-jade">{{ job.status }}</span></td>
                    <td class="mc-amount">{{ formatInr(job.varianceAmount) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </section>
      }

      @if (activeSection() === 'verify') {
        <section
          class="mc-card mc-admin-card"
          data-testid="data-ops-verify-section"
          aria-label="Verify Company Data"
        >
          <h2>Alt+Y &rarr; Verify Company Data &amp; Statutory Readiness Certificate</h2>
          <p class="mc-card-note">
            Runs comprehensive double-entry balance, UOM/unit consistency, GSTIN/HSN completeness,
            and unresolved exception checks before split or audit sign-off.
          </p>
          <div class="mc-quarantine-btns">
            <button
              type="button"
              class="mc-btn mc-btn-primary"
              data-testid="data-verify-run-btn"
              [disabled]="dataOpsBusy() || !companyContext.activeCompany()"
              (click)="runDataVerification()"
            >
              Run Verify Company Data
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="data-verify-pdf-btn"
              [disabled]="dataOpsBusy() || !companyContext.activeCompany()"
              (click)="downloadVerificationCertificatePdf()"
            >
              Download Verification Certificate PDF
            </button>
          </div>

          @if (dataVerificationReport(); as rep) {
            <div class="mc-audit-result" data-testid="data-verify-report-box">
              <div>
                Readiness:
                @if (rep.readyForSplitOrSync) {
                  <span class="mc-badge mc-badge-jade">READY FOR SPLIT / AUDIT</span>
                } @else {
                  <span class="mc-badge mc-badge-danger">ACTION REQUIRED</span>
                }
                &bull; TB Diff: <strong class="mc-amount">{{ formatInr(rep.trialBalanceDifference) }}</strong>
                &bull; Unbalanced Vouchers: {{ rep.unbalancedVoucherCount }}
                &bull; Missing HSN/GSTIN: {{ rep.missingHsnOrGstinCount }}
              </div>
              <table class="mc-table mc-table-dense">
                <thead>
                  <tr>
                    <th>Check</th>
                    <th>Status</th>
                    <th>Issue Count</th>
                    <th>Summary</th>
                  </tr>
                </thead>
                <tbody>
                  @for (chk of rep.checks; track chk.checkCode) {
                    <tr>
                      <td class="mc-code">{{ chk.checkCode }}</td>
                      <td>
                        <span
                          class="mc-badge"
                          [class.mc-badge-jade]="chk.status === 'PASS'"
                          [class.mc-badge-warning]="chk.status === 'WARN'"
                          [class.mc-badge-danger]="chk.status === 'FAIL'"
                        >
                          {{ chk.status }}
                        </span>
                      </td>
                      <td class="mc-code">{{ chk.issueCount }}</td>
                      <td><strong>{{ chk.checkTitle }}</strong> &mdash; {{ chk.detail }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      @if (activeSection() === 'repair') {
        <section
          class="mc-card mc-admin-card"
          data-testid="data-ops-repair-section"
          aria-label="Non-Destructive Data Repair"
        >
          <div class="mc-oidc-header-row">
            <div>
              <h2>Alt+Y &rarr; Non-Destructive Company Data Repair &amp; Diagnostics</h2>
              <p class="mc-card-note">
                Safely rebuilds derived summary caches and verifies MC-AUDIT-2 integrity without
                ever mutating or deleting immutable journal entries or MCA Edit Log records.
              </p>
            </div>
            <button
              type="button"
              class="mc-btn mc-btn-secondary"
              data-testid="data-repairs-refresh-btn"
              (click)="loadRepairs()"
            >
              <mc-icon name="refresh" [size]="16" />
              <span>Refresh Runs</span>
            </button>
          </div>

          <div class="mc-stack-form mc-subpanel">
            <div class="mc-two-col">
              <div>
                <label class="mc-field-label" for="rep-mode">Diagnostic / Repair Mode</label>
                <select
                  id="rep-mode"
                  class="mc-select"
                  data-testid="data-repair-mode-select"
                  [ngModel]="repairMode()"
                  (ngModelChange)="repairMode.set($event)"
                >
                  <option value="VERIFY_ONLY">VERIFY_ONLY (Read-Only Diagnostic Scan)</option>
                  <option value="SAFE_REPAIR">SAFE_REPAIR (Non-Destructive Index / Cache Repair)</option>
                </select>
              </div>
              <div class="mc-forensic-filter-actions">
                <button
                  type="button"
                  class="mc-btn mc-btn-primary"
                  data-testid="data-repair-run-btn"
                  [disabled]="dataOpsBusy() || !companyContext.activeCompany()"
                  (click)="executeDataRepair()"
                >
                  Run {{ repairMode() === 'SAFE_REPAIR' ? 'Safe Repair' : 'Verification Scan' }}
                </button>
              </div>
            </div>
          </div>

          @if (latestRepairRun(); as run) {
            <div class="mc-audit-result" data-testid="data-repair-result">
              <div>
                Mode: <mc-code-badge [code]="run.mode" /> &bull; Status:
                <span class="mc-badge mc-badge-jade">{{ run.status }}</span> &bull;
                Audit Chain:
                @if (run.auditChainVerified) {
                  <span class="mc-badge mc-badge-jade">MC-AUDIT-2 VERIFIED</span>
                } @else {
                  <span class="mc-badge mc-badge-danger">AUDIT CHAIN ISSUE</span>
                }
              </div>
              <div>
                Issues Found: {{ run.issuesFoundCount }} &bull;
                Repaired: {{ run.issuesRepairedCount }} &bull;
                Unfixable: {{ run.unfixableCount }}
              </div>
              @if (run.findings.length > 0) {
                <table class="mc-table mc-table-dense">
                  <thead>
                    <tr>
                      <th>Code</th>
                      <th>Severity</th>
                      <th>Category</th>
                      <th>Detail</th>
                      <th>Repaired</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (f of run.findings; track f.code) {
                      <tr>
                        <td class="mc-code">{{ f.code }}</td>
                        <td><span class="mc-badge mc-badge-slate">{{ f.severity }}</span></td>
                        <td>{{ f.category }}</td>
                        <td>{{ f.message }}</td>
                        <td>{{ f.repaired ? 'Yes' : f.repairable ? 'Pending' : 'No' }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              }
            </div>
          }

          <h3>Repair Run History</h3>
          @if (repairHistory().length === 0) {
            <div class="mc-empty-records">No data repair runs recorded yet.</div>
          } @else {
            <table class="mc-table mc-table-dense" data-testid="data-repairs-history-table">
              <thead>
                <tr>
                  <th>Mode</th>
                  <th>Status</th>
                  <th>Found / Repaired</th>
                  <th>Audit Chain</th>
                  <th>Completed At</th>
                </tr>
              </thead>
              <tbody>
                @for (r of repairHistory(); track r.id) {
                  <tr>
                    <td class="mc-code">{{ r.mode }}</td>
                    <td><span class="mc-badge mc-badge-jade">{{ r.status }}</span></td>
                    <td class="mc-code">{{ r.issuesFoundCount }} / {{ r.issuesRepairedCount }}</td>
                    <td>{{ r.auditChainVerified ? 'Verified' : 'Failed' }}</td>
                    <td class="mc-code">{{ r.completedAt || r.createdAt }}</td>
                  </tr>
                }
              </tbody>
            </table>
          }
        </section>
      }

      <!-- =============================================================== -->
      <!-- CORE ADMIN & SECURITY GRID (Users, Grants, Keys, MFA, Audit)    -->
      <!-- =============================================================== -->

      @if (showCoreAdminGrid()) {
        <div class="mc-admin-grid">
          <!-- 1. Principals Directory, Provisioning, Grants & OIDC -->
          @if (showUsersSection()) {
            <section class="mc-card mc-admin-card" aria-label="Principals and Role Grants">
              <div class="mc-oidc-header-row">
                <h2>1. Principals Directory &amp; Company Role Grants</h2>
                <button
                  type="button"
                  class="mc-btn mc-btn-secondary"
                  data-testid="admin-refresh-principals-btn"
                  (click)="loadPrincipals()"
                >
                  <mc-icon name="refresh" [size]="16" />
                  <span>Refresh</span>
                </button>
              </div>

              @if (principals().length > 0) {
                <div class="mc-forensic-table-wrap mc-principals-table-wrap">
                  <table class="mc-table mc-table-dense" data-testid="admin-principals-table">
                    <thead>
                      <tr>
                        <th>Username / Display</th>
                        <th>Kind &amp; Roles</th>
                        <th>Status / Lockout</th>
                        <th>Actions</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (p of principals(); track p.id) {
                        <tr [attr.data-testid]="'principal-row-' + p.username">
                          <td>
                            <div class="mc-code">{{ p.username }}</div>
                            <div class="mc-card-note">{{ p.displayName }}</div>
                          </td>
                          <td>
                            <div>
                              <span class="mc-badge mc-badge-slate">{{ p.principalKind || 'PERSON' }}</span>
                              @if (p.superAdmin) {
                                <span class="mc-badge mc-badge-jade" [attr.data-testid]="'principal-superadmin-' + p.username">
                                  SUPER_ADMIN
                                </span>
                              }
                            </div>
                            <div class="mc-card-note">
                              {{ p.systemRoles.length > 0 ? p.systemRoles.join(', ') : 'Company Scoped' }}
                            </div>
                          </td>
                          <td>
                            <span
                              class="mc-badge"
                              [class.mc-badge-jade]="resolvePrincipalStatus(p) === 'ENABLED'"
                              [class.mc-badge-warning]="resolvePrincipalStatus(p) === 'LOCKED'"
                              [class.mc-badge-danger]="resolvePrincipalStatus(p) === 'DISABLED'"
                              [attr.data-testid]="'principal-status-' + p.username"
                            >
                              {{ resolvePrincipalStatus(p) }}
                            </span>
                            @if ((p.failedLoginCount ?? 0) > 0 || p.lockedUntil) {
                              <div class="mc-card-note">
                                Fails: {{ p.failedLoginCount ?? 0 }}
                                @if (p.lockedUntil) {
                                  <span> &bull; Locked until {{ p.lockedUntil }}</span>
                                }
                              </div>
                            }
                          </td>
                          <td>
                            <div class="mc-quarantine-btns">
                              @if (resolvePrincipalStatus(p) === 'ENABLED') {
                                <button
                                  type="button"
                                  class="mc-btn mc-btn-danger"
                                  [attr.data-testid]="'principal-suspend-btn-' + p.username"
                                  (click)="requestPrincipalStatusChange(p, 'DISABLED')"
                                >
                                  Suspend
                                </button>
                              } @else {
                                <button
                                  type="button"
                                  class="mc-btn mc-btn-secondary"
                                  [attr.data-testid]="'principal-enable-btn-' + p.username"
                                  (click)="requestPrincipalStatusChange(p, 'ENABLED')"
                                >
                                  Unlock / Enable
                                </button>
                              }
                              <button
                                type="button"
                                class="mc-btn mc-btn-secondary"
                                [attr.data-testid]="'principal-reset-pw-btn-' + p.username"
                                (click)="openPasswordResetModal(p)"
                              >
                                Reset Password
                              </button>
                              <button
                                type="button"
                                class="mc-btn mc-btn-secondary"
                                [attr.data-testid]="'principal-grants-btn-' + p.username"
                                (click)="openPrincipalGrantsModal(p)"
                              >
                                Grants ({{ p.companyGrants?.length ?? 0 }})
                              </button>
                              <button
                                type="button"
                                class="mc-btn"
                                [attr.data-testid]="'principal-superadmin-toggle-' + p.username"
                                (click)="toggleSuperAdminDesignation(p)"
                              >
                                {{ p.superAdmin ? 'Revoke SUPER_ADMIN' : 'Grant SUPER_ADMIN' }}
                              </button>
                            </div>
                          </td>
                        </tr>
                      }
                    </tbody>
                  </table>
                </div>
              }

              <h3>Provision New Principal</h3>
              <form (ngSubmit)="createPrincipal()" class="mc-stack-form">
                <div class="mc-two-col">
                  <div>
                    <label class="mc-field-label" for="adm-username">Username</label>
                    <input
                      id="adm-username"
                      type="text"
                      name="newUsername"
                      class="mc-input"
                      data-testid="adm-username-input"
                      [(ngModel)]="newUsername"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="adm-display">Display Name</label>
                    <input
                      id="adm-display"
                      type="text"
                      name="newDisplayName"
                      class="mc-input"
                      data-testid="adm-displayname-input"
                      [(ngModel)]="newDisplayName"
                      required
                    />
                  </div>
                </div>

                <div class="mc-two-col">
                  <div>
                    <label class="mc-field-label" for="adm-pass">Initial Argon2id Password</label>
                    <input
                      id="adm-pass"
                      type="password"
                      name="newPassword"
                      class="mc-input"
                      [(ngModel)]="newPassword"
                      required
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="adm-sys-role">System Role</label>
                    <select
                      id="adm-sys-role"
                      name="newSystemRole"
                      class="mc-select"
                      [(ngModel)]="newSystemRole"
                    >
                      <option value="">None (Company Scoped Only)</option>
                      <option value="SYSTEM_OPERATOR">SYSTEM_OPERATOR</option>
                      <option value="SECURITY_AUDITOR">SECURITY_AUDITOR</option>
                      <option value="INSTALLATION_OWNER">INSTALLATION_OWNER</option>
                    </select>
                  </div>
                </div>

                <button type="submit" class="mc-btn mc-btn-primary">Create Principal</button>
              </form>

              <hr class="mc-divider" />

              <h3>Assign Company Role Grant</h3>
              <form (ngSubmit)="assignCompanyGrant()" class="mc-stack-form">
                <div class="mc-two-col">
                  <div>
                    <label class="mc-field-label" for="grant-sec-preset">
                      MoneyCraft Company Role Security Preset
                    </label>
                    <select
                      id="grant-sec-preset"
                      name="securityLevelPreset"
                      class="mc-select"
                      data-testid="grant-security-preset-select"
                      [ngModel]="securityLevelPreset"
                      (ngModelChange)="applySecurityLevelPreset($event)"
                    >
                      <option value="CUSTOM">Custom Security Level</option>
                      <option value="COMPANY_ADMIN">COMPANY_ADMIN (Full Company Administration)</option>
                      <option value="ACCOUNTANT">ACCOUNTANT (Senior Accountant Access)</option>
                      <option value="AUDITOR_APPROVER">AUDITOR_APPROVER (Audit, Period Lock &amp; Journal Access)</option>
                      <option value="DATA_ENTRY">DATA_ENTRY (Restricted Back-Dated &amp; No Export)</option>
                      <option value="VIEWER">VIEWER (Read-Only Reports &amp; Inspection)</option>
                    </select>
                  </div>
                  <div>
                    <label class="mc-field-label" for="grant-principal-id">Principal ID / Username</label>
                    <input
                      id="grant-principal-id"
                      type="text"
                      name="grantPrincipalId"
                      class="mc-input mc-code"
                      data-testid="grant-principal-input"
                      [(ngModel)]="grantPrincipalId"
                      required
                    />
                  </div>
                </div>

                <div class="mc-two-col">
                  <div>
                    <label class="mc-field-label" for="grant-company">Target Company</label>
                    <select
                      id="grant-company"
                      name="grantCompanyId"
                      class="mc-select"
                      [(ngModel)]="grantCompanyId"
                    >
                      @for (comp of companyContext.openCompanies(); track comp.id) {
                        <option [value]="comp.id">{{ comp.legalName }} ({{ comp.code }})</option>
                      }
                    </select>
                  </div>
                  <div>
                    <label class="mc-field-label" for="grant-role">Company Role</label>
                    <select
                      id="grant-role"
                      name="grantRole"
                      class="mc-select"
                      data-testid="grant-role-select"
                      [(ngModel)]="grantRole"
                    >
                      @for (r of companyRoles; track r) {
                        <option [value]="r">{{ r }}</option>
                      }
                    </select>
                  </div>
                </div>

                <div class="mc-two-col">
                  <div>
                    <label class="mc-field-label" for="grant-backdate">Back-Dated Days Limit</label>
                    <input
                      id="grant-backdate"
                      type="number"
                      min="0"
                      name="grantBackdatedDays"
                      class="mc-input"
                      data-testid="grant-backdated-days-input"
                      [(ngModel)]="grantBackdatedDays"
                    />
                  </div>
                  <div>
                    <label class="mc-field-label" for="grant-vtypes">
                      Allowed Voucher Types (Comma-Separated, Blank = All)
                    </label>
                    <input
                      id="grant-vtypes"
                      type="text"
                      name="grantVoucherTypeAllowlistInput"
                      class="mc-input"
                      data-testid="grant-voucher-types-input"
                      [(ngModel)]="grantVoucherTypeAllowlistInput"
                      placeholder="e.g. Sales, Receipt"
                    />
                  </div>
                </div>

                <div>
                  <label class="mc-field-label" for="grant-export-perm">
                    <input
                      id="grant-export-perm"
                      type="checkbox"
                      name="grantExportPermitted"
                      data-testid="grant-export-permitted-checkbox"
                      [(ngModel)]="grantExportPermitted"
                    />
                    <span>Allow Print / Export / Share (exportPermitted)</span>
                  </label>
                </div>

                <button
                  type="submit"
                  class="mc-btn mc-btn-secondary"
                  data-testid="grant-save-btn"
                >
                  Save Company Role Grant
                </button>
              </form>

              <hr class="mc-divider" />

              <!-- 5. Enterprise OIDC Federation Status & Subject Links (MC-FED-01) -->
              <div aria-label="Enterprise OIDC Federation Status" data-testid="admin-oidc-federation-card">
                <div class="mc-oidc-header-row">
                  <h3>5. Enterprise OIDC Federation Status (MC-FED-01)</h3>
                  <button
                    type="button"
                    class="mc-btn mc-btn-secondary"
                    data-testid="admin-refresh-oidc-btn"
                    (click)="loadOidcFederationStatus()"
                  >
                    <mc-icon name="refresh" [size]="16" />
                    <span>Refresh</span>
                  </button>
                </div>
                <p class="mc-card-note">
                  Authentication-only external IdP federation; Protected Authority DB controls all MoneyCraft
                  roles. Local break-glass Argon2id principals remain active if external IdP is unreachable.
                </p>

                @if (oidcIssuers().length === 0) {
                  <div class="mc-empty-records">No matching records</div>
                } @else {
                  <table class="mc-table mc-table-dense" aria-label="Configured OIDC Issuers">
                    <thead>
                      <tr>
                        <th>Issuer ID</th>
                        <th>Display Name</th>
                        <th>PKCE</th>
                        <th>Lifecycle</th>
                        <th>State</th>
                        <th>Control</th>
                      </tr>
                    </thead>
                    <tbody>
                      @for (iss of oidcIssuers(); track iss.issuerId) {
                        <tr>
                          <td class="mc-code">{{ iss.issuerId }}</td>
                          <td>{{ iss.displayName }}</td>
                          <td>{{ iss.pkceRequired !== false ? 'S256' : 'Standard' }}</td>
                          <td>{{ iss.lifecycleProfile ?? 'MANUAL_GRANT' }}</td>
                          <td>
                            @if (iss.enabled !== false) {
                              <span class="mc-badge mc-badge-jade">ENABLED</span>
                            } @else {
                              <span class="mc-badge mc-badge-slate">DISABLED</span>
                            }
                          </td>
                          <td>
                            <button
                              type="button"
                              class="mc-btn"
                              [attr.data-testid]="'oidc-issuer-toggle-btn-' + iss.issuerId"
                              (click)="toggleOidcIssuerState(iss)"
                            >
                              {{ iss.enabled !== false ? 'Disable' : 'Enable' }}
                            </button>
                          </td>
                        </tr>
                      }
                    </tbody>
                  </table>
                }

                <div class="mc-subpanel mc-oidc-links-wrap" data-testid="admin-oidc-links-card">
                  <div class="mc-oidc-header-row">
                    <h4>OIDC External Subject Links</h4>
                    <button
                      type="button"
                      class="mc-btn mc-btn-secondary"
                      data-testid="admin-refresh-oidc-links-btn"
                      (click)="loadOidcLinks()"
                    >
                      Load Links
                    </button>
                  </div>
                  <div class="mc-two-col">
                    <input
                      type="text"
                      class="mc-input mc-code"
                      data-testid="oidc-link-principal-input"
                      [(ngModel)]="newOidcLinkPrincipalRef"
                      placeholder="Principal Username or UUID"
                      aria-label="OIDC Link Principal Reference"
                    />
                    <select
                      class="mc-select"
                      data-testid="oidc-link-issuer-select"
                      [(ngModel)]="newOidcLinkIssuerId"
                      aria-label="OIDC Issuer"
                    >
                      <option value="">-- Select OIDC Issuer --</option>
                      @for (iss of oidcIssuers(); track iss.issuerId) {
                        <option [value]="iss.issuerId">{{ iss.displayName }} ({{ iss.issuerId }})</option>
                      }
                    </select>
                  </div>
                  <div class="mc-two-col">
                    <input
                      type="text"
                      class="mc-input mc-code"
                      data-testid="oidc-link-subject-input"
                      [(ngModel)]="newOidcLinkSubject"
                      placeholder="External OIDC Subject (sub claim)"
                      aria-label="OIDC External Subject"
                    />
                    <input
                      type="email"
                      class="mc-input"
                      data-testid="oidc-link-email-input"
                      [(ngModel)]="newOidcLinkEmail"
                      placeholder="External Email (optional)"
                      aria-label="OIDC External Email"
                    />
                  </div>
                  <div>
                    <button
                      type="button"
                      class="mc-btn mc-btn-secondary"
                      data-testid="oidc-link-create-btn"
                      (click)="createOidcSubjectLink()"
                    >
                      Link Principal to OIDC Subject
                    </button>
                  </div>

                  @if (oidcLinks().length > 0) {
                    <table class="mc-table mc-table-dense" data-testid="admin-oidc-links-table">
                      <thead>
                        <tr>
                          <th>Principal</th>
                          <th>Issuer</th>
                          <th>Subject</th>
                          <th>Action</th>
                        </tr>
                      </thead>
                      <tbody>
                        @for (lnk of oidcLinks(); track lnk.id) {
                          <tr>
                            <td class="mc-code">{{ lnk.username }}</td>
                            <td class="mc-code">{{ lnk.issuerRegistrationId || lnk.issuerId }}</td>
                            <td class="mc-code">{{ lnk.subject }}</td>
                            <td>
                              <button
                                type="button"
                                class="mc-btn mc-btn-danger"
                                [attr.data-testid]="'oidc-link-delete-btn-' + lnk.id"
                                (click)="deleteOidcSubjectLink(lnk)"
                              >
                                Unlink
                              </button>
                            </td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  }
                </div>
              </div>
            </section>
          }

          <!-- 2. Service API Keys, Passkeys, TOTP MFA, MC-AUDIT-2 & Quarantine DR -->
          <div class="mc-right-stack">
            @if (showSecuritySection()) {
              <section
                class="mc-card mc-admin-card"
                [class.mc-card-highlighted]="activeSection() === 'security'"
                aria-label="Service API Keys"
                data-testid="admin-service-keys-section"
              >
                <div class="mc-oidc-header-row">
                  <h2>2. Scoped Machine-to-Machine Service Keys</h2>
                  <button
                    type="button"
                    class="mc-btn mc-btn-secondary"
                    data-testid="admin-refresh-service-keys-btn"
                    (click)="loadServiceKeys()"
                  >
                    <mc-icon name="refresh" [size]="16" />
                    <span>Load Keys</span>
                  </button>
                </div>

                <form (ngSubmit)="issueServiceKey()" class="mc-stack-form">
                  <div class="mc-two-col">
                    <div>
                      <label class="mc-field-label" for="sk-label">Key Label</label>
                      <input
                        id="sk-label"
                        type="text"
                        name="serviceKeyLabel"
                        class="mc-input"
                        data-testid="sk-label-input"
                        [(ngModel)]="serviceKeyLabel"
                        placeholder="e.g. nightly-xml-exporter"
                        required
                      />
                    </div>
                    <div>
                      <label class="mc-field-label" for="sk-expires-days">Expires In Days (Optional)</label>
                      <input
                        id="sk-expires-days"
                        type="number"
                        min="1"
                        max="365"
                        name="serviceKeyExpiresInDays"
                        class="mc-input"
                        data-testid="sk-expires-days-input"
                        [(ngModel)]="serviceKeyExpiresInDays"
                        placeholder="e.g. 90"
                      />
                    </div>
                  </div>

                  <div class="mc-two-col">
                    <div>
                      <label class="mc-field-label" for="sk-expiry">Or Exact Expiry Date</label>
                      <input
                        id="sk-expiry"
                        type="date"
                        name="serviceKeyExpiry"
                        class="mc-input"
                        [(ngModel)]="serviceKeyExpiry"
                      />
                    </div>
                    <div>
                      <label class="mc-field-label" for="sk-endpoints">
                        Endpoint Allowlist (Comma-Separated)
                      </label>
                      <input
                        id="sk-endpoints"
                        type="text"
                        name="serviceKeyEndpointAllowlistInput"
                        class="mc-input mc-code"
                        data-testid="sk-endpoints-input"
                        [(ngModel)]="serviceKeyEndpointAllowlistInput"
                        placeholder="/api/v1/companies/*/reports/*"
                      />
                    </div>
                  </div>

                  <div>
                    <span class="mc-field-label">Permitted Scopes</span>
                    <div class="mc-scope-chips" data-testid="sk-scopes-group">
                      @for (scope of availableServiceKeyScopes; track scope) {
                        <label class="mc-scope-chip">
                          <input
                            type="checkbox"
                            [checked]="selectedServiceKeyScopes().includes(scope)"
                            [attr.data-testid]="'sk-scope-' + scope"
                            (change)="toggleServiceKeyScope(scope)"
                          />
                          <span class="mc-code">{{ scope }}</span>
                        </label>
                      }
                    </div>
                  </div>

                  <button
                    type="submit"
                    class="mc-btn mc-btn-primary"
                    data-testid="sk-issue-btn"
                  >
                    Issue Scoped Service Key
                  </button>
                </form>

                @if (issuedServiceKey(); as issued) {
                  <div class="mc-issued-key-box" role="region" aria-label="Issued Service Key">
                    <div class="mc-issued-key-warn">
                      Copy secret now (stored hashed in <code>ma_service_key</code>; never shown again):
                    </div>
                    <mc-code-badge [code]="issued.plaintextKey || issued.rawSecretOnce" />
                  </div>
                }

                @if (serviceKeys().length > 0) {
                  <div class="mc-forensic-table-wrap mc-sk-table-wrap">
                    <table class="mc-table mc-table-dense" data-testid="admin-service-keys-table">
                      <thead>
                        <tr>
                          <th>Label</th>
                          <th>Masked Prefix</th>
                          <th>Scopes</th>
                          <th>State</th>
                          <th>Last Used</th>
                          <th>Action</th>
                        </tr>
                      </thead>
                      <tbody>
                        @for (sk of serviceKeys(); track sk.keyId) {
                          <tr>
                            <td><strong>{{ sk.label }}</strong></td>
                            <td><mc-code-badge [code]="sk.maskedPrefix || sk.keyPrefix" /></td>
                            <td class="mc-code">{{ sk.scopes.length > 0 ? sk.scopes.join(', ') : 'ALL' }}</td>
                            <td>
                              <span
                                class="mc-badge"
                                [class.mc-badge-jade]="sk.state === 'ACTIVE'"
                                [class.mc-badge-danger]="sk.state === 'REVOKED'"
                                [class.mc-badge-slate]="sk.state !== 'ACTIVE' && sk.state !== 'REVOKED'"
                              >
                                {{ sk.state }}
                              </span>
                            </td>
                            <td class="mc-code">{{ sk.lastUsedAt || 'Never' }}</td>
                            <td>
                              @if (sk.state === 'ACTIVE') {
                                <button
                                  type="button"
                                  class="mc-btn mc-btn-danger"
                                  [attr.data-testid]="'sk-revoke-btn-' + sk.keyId"
                                  (click)="requestRevokeServiceKey(sk)"
                                >
                                  Revoke
                                </button>
                              } @else {
                                <span>—</span>
                              }
                            </td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  </div>
                }
              </section>

              <!-- WebAuthn Passkeys & TOTP MFA Panel -->
              <section
                class="mc-card mc-admin-card"
                [class.mc-card-highlighted]="activeSection() === 'security'"
                data-testid="admin-passkeys-totp-section"
                aria-label="Passkeys and TOTP MFA"
              >
                <div class="mc-oidc-header-row">
                  <h2>WebAuthn Passkeys &amp; TOTP Authenticator MFA</h2>
                  <div class="mc-quarantine-btns">
                    <button
                      type="button"
                      class="mc-btn mc-btn-secondary"
                      data-testid="admin-refresh-passkeys-btn"
                      (click)="loadPasskeys()"
                    >
                      Load Passkeys
                    </button>
                    <button
                      type="button"
                      class="mc-btn mc-btn-secondary"
                      data-testid="admin-refresh-totp-btn"
                      (click)="loadTotpStatus()"
                    >
                      Load TOTP Status
                    </button>
                  </div>
                </div>

                <!-- Passkeys -->
                <div class="mc-subpanel" data-testid="admin-passkeys-section">
                  <h3>Enrolled WebAuthn Passkeys</h3>
                  <div class="mc-two-col">
                    <input
                      type="text"
                      class="mc-input"
                      data-testid="passkey-label-input"
                      [(ngModel)]="newPasskeyLabel"
                      placeholder="e.g. CFO MacBook Touch ID"
                      aria-label="New Passkey Label"
                    />
                    <button
                      type="button"
                      class="mc-btn mc-btn-secondary"
                      data-testid="passkey-register-btn"
                      (click)="registerNewPasskey()"
                    >
                      Enroll Hardware Passkey
                    </button>
                  </div>
                  @if (passkeys().length > 0) {
                    <table class="mc-table mc-table-dense" data-testid="admin-passkeys-table">
                      <thead>
                        <tr>
                          <th>Label</th>
                          <th>Sign Count</th>
                          <th>State</th>
                          <th>Action</th>
                        </tr>
                      </thead>
                      <tbody>
                        @for (pk of passkeys(); track pk.id) {
                          <tr>
                            <td><strong>{{ pk.label }}</strong></td>
                            <td class="mc-code">{{ pk.signCount }}</td>
                            <td>
                              <span
                                class="mc-badge"
                                [class.mc-badge-jade]="pk.state === 'ACTIVE'"
                                [class.mc-badge-danger]="pk.state !== 'ACTIVE'"
                              >
                                {{ pk.state }}
                              </span>
                            </td>
                            <td>
                              @if (pk.state === 'ACTIVE') {
                                <button
                                  type="button"
                                  class="mc-btn mc-btn-danger"
                                  [attr.data-testid]="'passkey-revoke-btn-' + pk.id"
                                  (click)="revokePasskey(pk)"
                                >
                                  Revoke
                                </button>
                              } @else {
                                <span>—</span>
                              }
                            </td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  }
                </div>

                <!-- TOTP MFA -->
                <div class="mc-subpanel" data-testid="admin-totp-section">
                  <h3>TOTP Authenticator App (RFC 6238)</h3>
                  @if (totpStatus(); as tStatus) {
                    <div class="mc-card-note" data-testid="totp-status-summary">
                      Status:
                      @if (tStatus.enrolled) {
                        <span class="mc-badge mc-badge-jade">ENROLLED ({{ tStatus.label || 'Authenticator' }})</span>
                        <span> &bull; Remaining Recovery Codes: {{ tStatus.remainingRecoveryCodes }}</span>
                      } @else {
                        <span class="mc-badge mc-badge-slate">NOT ENROLLED</span>
                      }
                    </div>
                  }

                  <div class="mc-two-col">
                    <input
                      type="text"
                      class="mc-input"
                      data-testid="totp-label-input"
                      [(ngModel)]="totpEnrollLabel"
                      placeholder="Authenticator label"
                      aria-label="TOTP Authenticator Label"
                    />
                    <div class="mc-quarantine-btns">
                      <button
                        type="button"
                        class="mc-btn mc-btn-primary"
                        data-testid="totp-enroll-btn"
                        (click)="enrollTotpFactor()"
                      >
                        Enroll TOTP
                      </button>
                      @if (totpStatus()?.enrolled) {
                        <button
                          type="button"
                          class="mc-btn mc-btn-danger"
                          data-testid="totp-disable-btn"
                          (click)="requestDisableTotp()"
                        >
                          Disable TOTP
                        </button>
                      }
                    </div>
                  </div>

                  @if (totpEnrollment(); as enr) {
                    <div class="mc-issued-key-box" data-testid="totp-enrollment-panel">
                      <div class="mc-issued-key-warn">
                        Scan or enter this URI in your authenticator app and save one-time recovery codes:
                      </div>
                      <div class="mc-card-note">
                        URI: <mc-code-badge [code]="enr.otpauthUri" />
                      </div>
                      <div class="mc-card-note">
                        Secret: <mc-code-badge [code]="enr.base32Secret" />
                      </div>
                      @if (enr.recoveryCodesOnce.length > 0) {
                        <div class="mc-recovery-codes" data-testid="totp-recovery-codes-box">
                          @for (rc of enr.recoveryCodesOnce; track rc) {
                            <mc-code-badge [code]="rc" />
                          }
                        </div>
                      }
                      <div class="mc-two-col mc-totp-verify-row">
                        <input
                          type="text"
                          maxlength="8"
                          class="mc-input mc-code"
                          data-testid="totp-verify-code-input"
                          [(ngModel)]="totpVerifyCode"
                          placeholder="6-digit OTP code"
                          aria-label="TOTP 6-digit verification code"
                        />
                        <button
                          type="button"
                          class="mc-btn mc-btn-primary"
                          data-testid="totp-verify-btn"
                          (click)="verifyTotpEnrollment()"
                        >
                          Verify &amp; Activate TOTP
                        </button>
                      </div>
                    </div>
                  }
                </div>
              </section>
            }

            @if (showAuditAndQuarantineSection()) {
              <section
                class="mc-card mc-admin-card"
                [class.mc-card-highlighted]="activeSection() === 'audit'"
                data-testid="admin-audit-section"
                aria-label="MC-AUDIT-2 Cryptographic Chain"
              >
                <h2>3. MC-AUDIT-2 Hash-Chain Verifier</h2>
                <p class="mc-card-note">
                  Verifies continuous <code>SHA256(prev_hash || RFC8785_JCS(event))</code> integrity
                  across installation and company audit streams.
                </p>
                <div class="mc-quarantine-btns">
                  <button
                    type="button"
                    class="mc-btn mc-btn-primary"
                    data-testid="admin-verify-audit-btn"
                    (click)="verifyAuditChain()"
                  >
                    <mc-icon name="approve-shield" [size]="16" />
                    <span>Verify MC-AUDIT-2 Chain Now (Alt+Shift+A)</span>
                  </button>
                  <button
                    type="button"
                    class="mc-btn mc-btn-secondary"
                    data-testid="forensic-load-btn"
                    [disabled]="forensicLoading()"
                    (click)="loadForensicEvents()"
                  >
                    <span>{{ forensicLoading() ? 'Loading Events...' : 'Inspect Forensic Events' }}</span>
                  </button>
                </div>

                @if (auditVerification(); as res) {
                  <div class="mc-audit-result" data-testid="admin-audit-result">
                    <div>
                      Status:
                      @if (res.verified) {
                        <span class="mc-badge mc-badge-jade">INTACT ({{ res.checkedEventCount }} events)</span>
                      } @else {
                        <span class="mc-badge mc-badge-danger">TAMPERING DETECTED</span>
                      }
                    </div>
                    <div class="mc-audit-tail-line">
                      <span>Tail SHA-256:</span>
                      <mc-code-badge [code]="res.tailHashSha256" />
                    </div>
                    @if (!res.verified) {
                      @if (res.failureSequenceNo !== null && res.failureSequenceNo !== undefined) {
                        <div class="mc-audit-failure-line" data-testid="audit-failure-seq">
                          <span>Failure Sequence #:</span>
                          <mc-code-badge [code]="String(res.failureSequenceNo)" />
                          <button
                            type="button"
                            class="mc-btn mc-btn-secondary"
                            data-testid="forensic-jump-failure-btn"
                            (click)="jumpToFailureSequence(res.failureSequenceNo!)"
                          >
                            Inspect Around Seq #{{ res.failureSequenceNo }}
                          </button>
                        </div>
                      }
                      @if (res.failureDetail) {
                        <div class="mc-audit-failure-detail" role="alert" data-testid="audit-failure-detail">
                          {{ res.failureDetail }}
                        </div>
                      }
                    }
                  </div>
                }
              </section>

              <section
                class="mc-card mc-admin-card mc-quarantine-card"
                [class.mc-card-highlighted]="activeSection() === 'quarantine'"
                data-testid="admin-quarantine-section"
                aria-label="Quarantine DR Controls"
              >
                <h2>4. Quarantine Disaster-Recovery Mode (FND-DR-01)</h2>
                <p class="mc-card-note">
                  Current Security State:
                  @if (companyContext.quarantined()) {
                    <span class="mc-badge mc-badge-danger" data-testid="admin-quarantine-badge">QUARANTINED</span>
                    @if (companyContext.quarantineReason(); as qReason) {
                      <span class="mc-quarantine-reason-inline" data-testid="admin-quarantine-reason">
                        &mdash; {{ qReason }}
                      </span>
                    }
                  } @else {
                    <span class="mc-badge mc-badge-jade">{{ companyContext.systemStatus() }}</span>
                  }
                </p>
                <div class="mc-two-col">
                  <input
                    type="text"
                    class="mc-input"
                    [(ngModel)]="quarantineReasonInput"
                    name="quarantineReason"
                    placeholder="Reason / Recovery Receipt Reference"
                    aria-label="Quarantine Reason or Receipt"
                  />
                  <div class="mc-quarantine-btns">
                    <button type="button" class="mc-btn mc-btn-danger" (click)="enterQuarantine()">
                      Enter Quarantine
                    </button>
                    <button
                      type="button"
                      class="mc-btn mc-btn-secondary"
                      data-testid="admin-quarantine-recover-btn"
                      (click)="recoverFromQuarantine()"
                    >
                      <mc-icon name="refresh" [size]="16" />
                      <span>Recover</span>
                    </button>
                  </div>
                </div>
              </section>
            }
          </div>
        </div>
      }

      <!-- 6. Read-Only Forensic MC-AUDIT-2 Event Inspector -->
      @if (showAuditAndQuarantineSection()) {
        <section
          class="mc-card mc-admin-card"
          [class.mc-card-highlighted]="activeSection() === 'audit' || activeSection() === 'quarantine'"
          data-testid="admin-forensic-events-card"
          aria-label="Forensic MC-AUDIT-2 Event Inspector"
        >
          <div class="mc-oidc-header-row">
            <div>
              <h2>6. Read-Only Forensic MC-AUDIT-2 Event Inspector</h2>
              <p class="mc-card-note">
                Inspect hash-chained security and accounting audit events even while installation is
                quarantined fail-closed. Tampered links (<code>BROKEN_LINK</code>, <code>HASH_MISMATCH</code>,
                <code>SEQUENCE_GAP</code>) are highlighted automatically.
              </p>
            </div>
            @if (forensicTotalCount() > 0) {
              <span class="mc-badge mc-badge-slate" data-testid="forensic-total-badge">
                {{ forensicEvents().length }} of {{ forensicTotalCount() }} events
              </span>
            }
          </div>

          <div class="mc-forensic-filter-row">
            <div>
              <label class="mc-field-label" for="forensic-event-type">Event Type Filter</label>
              <input
                id="forensic-event-type"
                type="text"
                class="mc-input mc-code"
                data-testid="forensic-event-type-input"
                [(ngModel)]="forensicEventTypeFilter"
                placeholder="e.g. VOUCHER_POST, QUARANTINE_ENTER"
              />
            </div>
            <div>
              <label class="mc-field-label" for="forensic-around-seq">Around Sequence #</label>
              <input
                id="forensic-around-seq"
                type="number"
                min="1"
                class="mc-input mc-code"
                data-testid="forensic-around-seq-input"
                [(ngModel)]="forensicAroundSeqInput"
                placeholder="e.g. 42"
              />
            </div>
            <div class="mc-forensic-filter-actions">
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="forensic-apply-btn"
                [disabled]="forensicLoading()"
                (click)="loadForensicEvents()"
              >
                {{ forensicLoading() ? 'Inspecting...' : 'Query Events' }}
              </button>
            </div>
          </div>

          @if (forensicEvents().length === 0) {
            <div class="mc-empty-records" data-testid="forensic-events-empty">
              No forensic audit events loaded yet. Click <strong>Inspect Forensic Events</strong> or verify the MC-AUDIT-2 chain.
            </div>
          } @else {
            <div class="mc-forensic-table-wrap">
              <table class="mc-table mc-table-dense" data-testid="admin-forensic-events-table">
                <thead>
                  <tr>
                    <th>Seq #</th>
                    <th>Chain Status</th>
                    <th>Event Type</th>
                    <th>Entity / Actor</th>
                    <th>Occurred At</th>
                    <th>Prev Hash &rarr; Event SHA-256</th>
                  </tr>
                </thead>
                <tbody>
                  @for (ev of forensicEvents(); track ev.id) {
                    <tr
                      [class.mc-forensic-row-tampered]="ev.chainStatus !== 'VALID'"
                      [attr.data-testid]="ev.chainStatus !== 'VALID' ? 'forensic-row-tampered' : 'forensic-row-' + ev.seqNo"
                    >
                      <td class="mc-code">#{{ ev.seqNo }}</td>
                      <td>
                        <span
                          class="mc-badge"
                          [class.mc-badge-jade]="ev.chainStatus === 'VALID'"
                          [class.mc-badge-danger]="ev.chainStatus !== 'VALID'"
                        >
                          {{ ev.chainStatus }}
                        </span>
                      </td>
                      <td class="mc-code">{{ ev.eventType }}</td>
                      <td>
                        <div>{{ ev.entityType || 'SYSTEM' }} <span class="mc-code">{{ ev.entityId || '' }}</span></div>
                        <div class="mc-card-note">{{ ev.actorKind || 'USER' }} {{ ev.actorPrincipalId || '' }}</div>
                      </td>
                      <td class="mc-code">{{ ev.createdAt }}</td>
                      <td class="mc-code mc-hash-cell">
                        <div>prev: {{ (ev.prevHash || 'GENESIS').slice(0, 18) }}</div>
                        <div>curr: {{ (ev.eventHash || '—').slice(0, 18) }}</div>
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }

      <!-- =============================================================== -->
      <!-- MODALS: One-Time Service Key Reveal, Grants, Password Reset,    -->
      <!-- and Reusable Step-Up Re-Authentication                          -->
      <!-- =============================================================== -->

      @if (serviceKeyRevealModal(); as revealed) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="One-Time Service API Key Secret"
          data-testid="admin-service-key-reveal-modal"
          (keydown.escape)="closeServiceKeyRevealModal()"
        >
          <div class="mc-modal-dialog mc-admin-modal">
            <div class="mc-modal-header">
              <span>One-Time Service API Key &mdash; {{ revealed.label }}</span>
            </div>
            <div class="mc-modal-body mc-stack-form">
              <div class="mc-issued-key-warn">
                Copy this API key now. MoneyCraft stores only an Argon2id/SHA-256 hash in the
                Protected Authority DB and will NEVER display this plaintext secret again after you close this dialog.
              </div>
              <div class="mc-secret-display" data-testid="admin-service-key-plaintext">
                <mc-code-badge [code]="revealed.plaintextKey || revealed.rawSecretOnce" />
              </div>
            </div>
            <div class="mc-modal-footer">
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="admin-service-key-reveal-close-btn"
                (click)="closeServiceKeyRevealModal()"
              >
                I Have Copied This Key &amp; Clear From Screen
              </button>
            </div>
          </div>
        </div>
      }

      @if (grantsModalPrincipal(); as targetPrincipal) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Principal Company Role Grants"
          data-testid="admin-grants-modal"
          (keydown.escape)="closeGrantsModal()"
        >
          <div class="mc-modal-dialog mc-admin-modal">
            <div class="mc-modal-header">
              <span>Company Role Grants &mdash; {{ targetPrincipal.username }}</span>
              <button
                type="button"
                class="mc-btn mc-btn-secondary"
                data-testid="admin-grants-modal-close-btn"
                (click)="closeGrantsModal()"
              >
                Close (Esc)
              </button>
            </div>
            <div class="mc-modal-body mc-stack-form">
              @if (grantsModalLoading()) {
                <div class="mc-card-note">Loading company grants...</div>
              } @else if (grantsModalList().length === 0) {
                <div class="mc-empty-records">No company grants assigned to this principal yet.</div>
              } @else {
                <table class="mc-table mc-table-dense" data-testid="admin-grants-modal-table">
                  <thead>
                    <tr>
                      <th>Company ID</th>
                      <th>Role</th>
                      <th>Backdate Limit</th>
                      <th>Export</th>
                      <th>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (g of grantsModalList(); track g.grantId) {
                      <tr>
                        <td class="mc-code">{{ g.companyId }}</td>
                        <td><span class="mc-badge mc-badge-jade">{{ g.roleCode }}</span></td>
                        <td class="mc-code">{{ g.backdatedDaysLimit ?? 'Unlimited' }}</td>
                        <td>{{ g.exportPermitted ? 'Yes' : 'No' }}</td>
                        <td>
                          <button
                            type="button"
                            class="mc-btn mc-btn-danger"
                            [attr.data-testid]="'grant-revoke-btn-' + g.companyId"
                            (click)="revokePrincipalGrantFromModal(targetPrincipal, g.companyId)"
                          >
                            Revoke
                          </button>
                        </td>
                      </tr>
                    }
                  </tbody>
                </table>
              }
            </div>
          </div>
        </div>
      }

      @if (passwordResetPrincipal(); as pwTarget) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Reset Principal Password"
          data-testid="admin-reset-password-modal"
          (keydown.escape)="closePasswordResetModal()"
        >
          <div class="mc-modal-dialog mc-admin-modal">
            <div class="mc-modal-header">
              <span>Reset Password &mdash; {{ pwTarget.username }}</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="closePasswordResetModal()">
                Close (Esc)
              </button>
            </div>
            <div class="mc-modal-body mc-stack-form">
              <p class="mc-card-note">
                Resets Argon2id password and revokes active sessions. Requires Step-Up re-authentication.
              </p>
              <div>
                <label class="mc-field-label" for="rst-new-pw">New Password (min 12 chars)</label>
                <input
                  id="rst-new-pw"
                  type="password"
                  class="mc-input"
                  data-testid="reset-pw-new-input"
                  [(ngModel)]="resetNewPassword"
                />
              </div>
              <div>
                <label class="mc-field-label" for="rst-reason">Audit Reason</label>
                <input
                  id="rst-reason"
                  type="text"
                  class="mc-input"
                  data-testid="reset-pw-reason-input"
                  [(ngModel)]="resetPasswordReason"
                  placeholder="e.g. Operator locked out after credential rotation"
                />
              </div>
              <label class="mc-field-label mc-inline-check">
                <input type="checkbox" [(ngModel)]="resetMustChangePassword" />
                <span>Force password change on next sign-in</span>
              </label>
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn" (click)="closePasswordResetModal()">Cancel</button>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="reset-pw-continue-btn"
                [disabled]="resetNewPassword.trim().length < 8"
                (click)="proceedPasswordResetWithStepUp()"
              >
                Continue to Step-Up Verification
              </button>
            </div>
          </div>
        </div>
      }

      @if (stepUpPending(); as pending) {
        <div
          class="mc-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Step-Up Password Verification"
          data-testid="admin-step-up-modal"
          (keydown.escape)="cancelStepUpModal()"
        >
          <div class="mc-modal-dialog mc-admin-modal">
            <div class="mc-modal-header">
              <span>Step-Up Verification Required &mdash; {{ pending.title }}</span>
              <button type="button" class="mc-btn mc-btn-secondary" (click)="cancelStepUpModal()">
                Cancel (Esc)
              </button>
            </div>
            <div class="mc-modal-body mc-stack-form">
              <p class="mc-card-note">
                Action: <mc-code-badge [code]="pending.action" />
                @if (pending.targetResourceRef) {
                  <span> &bull; Target: <mc-code-badge [code]="pending.targetResourceRef" /></span>
                }
              </p>
              <p class="mc-card-note">{{ pending.summary }}</p>
              <div>
                <label class="mc-field-label" for="stepup-pw">Confirm Your Current Password</label>
                <input
                  id="stepup-pw"
                  type="password"
                  class="mc-input"
                  data-testid="step-up-password-input"
                  [(ngModel)]="stepUpPassword"
                  autocomplete="current-password"
                />
              </div>
              @if (stepUpError(); as sErr) {
                <div class="mc-field-error" role="alert" data-testid="step-up-error">{{ sErr }}</div>
              }
            </div>
            <div class="mc-modal-footer">
              <button type="button" class="mc-btn" (click)="cancelStepUpModal()">Cancel</button>
              <button
                type="button"
                class="mc-btn mc-btn-primary"
                data-testid="step-up-confirm-btn"
                [disabled]="!stepUpPassword || stepUpSubmitting()"
                (click)="submitStepUpVerification()"
              >
                {{ stepUpSubmitting() ? 'Verifying...' : 'Authorize & Execute' }}
              </button>
            </div>
          </div>
        </div>
      }
    </div>
  `,
  styles: `
    .mc-admin-layout {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-4);
    }

    .mc-admin-header {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: var(--mc-space-3);
      flex-wrap: wrap;
    }

    .mc-admin-sub {
      margin: 4px 0 0;
      color: var(--mc-color-slate-600);
      font-size: var(--mc-font-size-sm);
    }

    .mc-admin-grid {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-4);
      align-items: start;
    }

    @media (max-width: 980px) {
      .mc-admin-grid {
        grid-template-columns: 1fr;
      }
    }

    .mc-right-stack {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-4);
    }

    .mc-admin-card {
      padding: var(--mc-space-4);

      h2 {
        font-size: var(--mc-font-size-md);
        margin-bottom: var(--mc-space-3);
      }

      h3 {
        font-size: var(--mc-font-size-sm);
        margin-bottom: var(--mc-space-2);
      }

      h4 {
        font-size: var(--mc-font-size-xs);
        margin: 0;
        text-transform: uppercase;
        letter-spacing: 0.04em;
      }
    }

    .mc-oidc-header-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: var(--mc-space-2);
      margin-bottom: var(--mc-space-1);
      flex-wrap: wrap;

      h2,
      h3 {
        margin-bottom: 0;
      }
    }

    .mc-stack-form {
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-3);
    }

    .mc-two-col {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--mc-space-2);
    }

    .mc-three-col {
      display: grid;
      grid-template-columns: repeat(3, minmax(0, 1fr));
      gap: var(--mc-space-2);
    }

    @media (max-width: 720px) {
      .mc-two-col,
      .mc-three-col {
        grid-template-columns: 1fr;
      }
    }

    .mc-subpanel {
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      margin-bottom: var(--mc-space-3);
      display: flex;
      flex-direction: column;
      gap: var(--mc-space-2);
    }

    .mc-inline-check {
      display: flex;
      align-items: center;
      gap: var(--mc-space-2);
      cursor: pointer;
    }

    .mc-divider {
      border: 0;
      border-top: var(--mc-border-subtle);
      margin: var(--mc-space-4) 0;
    }

    .mc-card-note {
      margin: 0 0 var(--mc-space-2);
      font-size: var(--mc-font-size-xs);
      color: var(--mc-color-slate-600);
    }

    .mc-principals-table-wrap,
    .mc-sk-table-wrap,
    .mc-oidc-links-wrap {
      margin-top: var(--mc-space-3);
      margin-bottom: var(--mc-space-3);
    }

    .mc-scope-chips {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-top: 4px;
    }

    .mc-scope-chip {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 3px 8px;
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      background: var(--mc-color-canvas);
      font-size: var(--mc-font-size-xs);
      cursor: pointer;
    }

    .mc-issued-key-box {
      margin-top: var(--mc-space-3);
      padding: var(--mc-space-2);
      background: var(--mc-color-warning-50);
      border: 1px solid var(--mc-color-warning-100);
      border-radius: var(--mc-radius-xs);
      display: flex;
      flex-direction: column;
      gap: 6px;
    }

    .mc-issued-key-warn {
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
      color: var(--mc-color-warning-700);
    }

    .mc-recovery-codes {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }

    .mc-totp-verify-row {
      margin-top: 4px;
    }

    .mc-secret-display {
      padding: var(--mc-space-3);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      word-break: break-all;
    }

    .mc-split-tb-totals {
      display: flex;
      gap: var(--mc-space-4);
      flex-wrap: wrap;
    }

    .mc-audit-result {
      margin-top: var(--mc-space-3);
      padding: var(--mc-space-2);
      background: var(--mc-color-canvas);
      border: var(--mc-border-subtle);
      border-radius: var(--mc-radius-xs);
      display: flex;
      flex-direction: column;
      gap: 6px;
      font-size: var(--mc-font-size-xs);
      font-weight: 600;
    }

    .mc-audit-tail-line {
      display: flex;
      align-items: center;
      gap: 6px;
      flex-wrap: wrap;
    }

    .mc-quarantine-card {
      border-color: var(--mc-color-danger-100);
    }

    .mc-quarantine-btns {
      display: flex;
      gap: 6px;
      flex-wrap: wrap;
    }

    .mc-admin-section-tabs {
      display: flex;
      gap: var(--mc-space-2);
      flex-wrap: wrap;
    }

    .mc-card-highlighted {
      border: 2px solid #008d87;
      box-shadow: 0 0 0 3px rgba(0, 141, 135, 0.14);
    }

    .mc-audit-failure-line {
      display: flex;
      align-items: center;
      gap: 8px;
      flex-wrap: wrap;
      color: #9b1c1c;
    }

    .mc-audit-failure-detail {
      padding: 0.5rem 0.65rem;
      background: #fdecec;
      border: 1px solid #f5b8b8;
      border-radius: 4px;
      color: #8f1d1d;
      font-size: 0.78rem;
      font-weight: 600;
    }

    .mc-quarantine-reason-inline {
      color: #9b1c1c;
      font-weight: 600;
      margin-left: 4px;
    }

    .mc-forensic-filter-row {
      display: grid;
      grid-template-columns: 1fr 200px auto;
      gap: 0.65rem;
      align-items: end;
      margin-bottom: 0.75rem;
    }

    .mc-forensic-filter-actions {
      display: flex;
      align-items: flex-end;
    }

    .mc-forensic-table-wrap {
      overflow-x: auto;
    }

    .mc-forensic-row-tampered {
      background: #fdecec;
      color: #8f1d1d;
      font-weight: 600;
    }

    .mc-hash-cell {
      font-size: 0.72rem;
      line-height: 1.35;
    }

    .mc-admin-modal {
      width: min(600px, 95vw);
    }
  `,
})
export class AdminConsoleComponent implements OnInit {
  readonly companyContext = inject(CompanyContextStore);
  readonly authStore = inject(AuthStore);
  private readonly http = inject(HttpClient);
  private readonly runtimeConfig = inject(RuntimeConfigService);
  private readonly statutoryService = inject(StatutoryService);
  private readonly adminDataOps = inject(AdminDataOpsService);
  private readonly passkeyService = inject(PasskeyService);
  private readonly exchangeService = inject(ExchangeService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly route = inject(ActivatedRoute, { optional: true });
  private readonly destroyRef = inject(DestroyRef);

  readonly initialTab = input<string | null>(null);
  readonly activeSection = signal<AdminConsoleSection>('all');

  readonly String = String;
  readonly availableServiceKeyScopes = AVAILABLE_SERVICE_KEY_SCOPES;

  readonly companyRoles: readonly CompanyRole[] = [
    'COMPANY_ADMIN',
    'AUDITOR_APPROVER',
    'SENIOR_ACCOUNTANT',
    'DATA_ENTRY_OPERATOR',
    'INVENTORY_CLERK',
    'READ_ONLY_VIEWER',
  ];

  // Section visibility helpers preserving classic 'all', 'audit', 'quarantine' views
  readonly showCoreAdminGrid = computed<boolean>(() => {
    const s = this.activeSection();
    return s === 'all' || s === 'users' || s === 'security' || s === 'audit' || s === 'quarantine';
  });
  readonly showUsersSection = computed<boolean>(() => {
    const s = this.activeSection();
    return s === 'all' || s === 'users' || s === 'audit' || s === 'quarantine';
  });
  readonly showSecuritySection = computed<boolean>(() => {
    const s = this.activeSection();
    return s === 'all' || s === 'security' || s === 'audit' || s === 'quarantine';
  });
  readonly showAuditAndQuarantineSection = computed<boolean>(() => {
    const s = this.activeSection();
    return s === 'all' || s === 'audit' || s === 'quarantine';
  });

  // Principal creation & grant form state
  newUsername = '';
  newDisplayName = '';
  newPassword = '';
  newSystemRole = '';

  securityLevelPreset: RoleSecurityPreset = 'CUSTOM';
  grantPrincipalId = '';
  grantCompanyId = '';
  grantRole: CompanyRole = 'SENIOR_ACCOUNTANT';
  grantBackdatedDays = 7;
  grantVoucherTypeAllowlistInput = '';
  grantExportPermitted = true;

  // Service keys form state
  serviceKeyLabel = '';
  serviceKeyExpiry = '';
  serviceKeyExpiresInDays: number | null = null;
  serviceKeyEndpointAllowlistInput = '';
  readonly selectedServiceKeyScopes = signal<readonly string[]>([
    'VOUCHER_READ',
    'REPORT_EXPORT',
  ]);

  // Passkeys, OIDC Links, TOTP form state
  newPasskeyLabel = '';
  newOidcLinkPrincipalRef = '';
  newOidcLinkIssuerId = '';
  newOidcLinkSubject = '';
  newOidcLinkEmail = '';
  totpEnrollLabel = 'MoneyCraft Authenticator';
  totpVerifyCode = '';

  // Audit & Quarantine form state
  quarantineReasonInput = '';
  forensicEventTypeFilter = '';
  forensicAroundSeqInput = '';

  // Alt+Y Data Ops form state
  backupLabel = 'Pre-Audit Snapshot';
  backupIncludeEditLog = true;
  backupEncryptPassword = '';

  readonly restoreSourceMode = signal<'STORED' | 'UPLOAD'>('STORED');
  readonly restoreMode = signal<RestoreMode>('NEW_COMPANY');
  restoreSelectedBackupId = '';
  readonly restoreUploadedFile = signal<File | null>(null);
  restoreTargetCompanyCode = '';
  restoreTargetCompanyLegalName = '';
  restoreConfirmOverwriteCode = '';
  restoreDecryptionPassword = '';
  restoreExpectedSha256 = '';

  splitDate = '2026-04-01';
  splitPeriod1Code = '';
  splitPeriod2Code = '';
  splitPeriod1Name = '';
  splitPeriod2Name = '';

  readonly repairMode = signal<DataRepairMode>('VERIFY_ONLY');

  // Signals
  readonly statusMessage = signal<string | null>(null);
  readonly errorMessage = signal<string | null>(null);
  readonly principals = signal<readonly AdminPrincipalRecord[]>([]);
  readonly oidcIssuers = signal<readonly OidcIssuerInfo[]>([]);
  readonly oidcLinks = signal<readonly OidcLinkDto[]>([]);
  readonly serviceKeys = signal<readonly ServiceKeySummaryDto[]>([]);
  readonly passkeys = signal<readonly PasskeySummaryDto[]>([]);
  readonly totpStatus = signal<TotpStatusDto | null>(null);
  readonly totpEnrollment = signal<TotpEnrollResponse | null>(null);

  readonly issuedServiceKey = signal<CreatedServiceKeyResponse | null>(null);
  readonly serviceKeyRevealModal = signal<CreatedServiceKeyResponse | null>(null);
  readonly auditVerification = signal<AuditChainVerifyResponse | null>(null);
  readonly forensicEvents = signal<readonly AuditForensicEventDto[]>([]);
  readonly forensicTotalCount = signal<number>(0);
  readonly forensicLoading = signal<boolean>(false);

  // Grants modal state
  readonly grantsModalPrincipal = signal<AdminPrincipalRecord | null>(null);
  readonly grantsModalList = signal<readonly CompanyGrantSummary[]>([]);
  readonly grantsModalLoading = signal<boolean>(false);

  // Password reset modal state
  readonly passwordResetPrincipal = signal<AdminPrincipalRecord | null>(null);
  resetNewPassword = '';
  resetPasswordReason = 'Operator credential reset';
  resetMustChangePassword = true;

  // Step-Up modal state
  readonly stepUpPending = signal<{
    readonly title: string;
    readonly summary: string;
    readonly action: StepUpActionCode;
    readonly targetProfileId?: string | null;
    readonly targetResourceRef: string | null;
    readonly onAuthorized: (stepUpIntentId: string) => Promise<void>;
  } | null>(null);
  stepUpPassword = '';
  readonly stepUpError = signal<string | null>(null);
  readonly stepUpSubmitting = signal<boolean>(false);

  // Alt+Y Data Ops state
  readonly dataOpsBusy = signal<boolean>(false);
  readonly backups = signal<readonly BackupSnapshotDto[]>([]);
  readonly restoreResult = signal<RestoreCompanyResultDto | null>(null);
  readonly splitPreview = signal<SplitJobDto | null>(null);
  readonly splitHistory = signal<readonly SplitJobDto[]>([]);
  readonly dataVerificationReport = signal<DataVerificationReportDto | null>(null);
  readonly latestRepairRun = signal<DataRepairRunDto | null>(null);
  readonly repairHistory = signal<readonly DataRepairRunDto[]>([]);

  constructor() {
    effect(() => {
      const tab = this.initialTab();
      if (tab) {
        this.applyTabParam(tab);
      }
    });
  }

  ngOnInit(): void {
    const active = this.companyContext.activeCompany();
    if (active) {
      this.grantCompanyId = active.id;
      this.splitPeriod1Code = `${active.code}_P1`;
      this.splitPeriod2Code = `${active.code}_P2`;
      this.restoreTargetCompanyCode = `${active.code}_CLONE`;
      this.restoreTargetCompanyLegalName = `${active.legalName} (Restored)`;
    }
    if (this.route) {
      if (this.route.queryParamMap) {
        const qpSub = this.route.queryParamMap.subscribe((qp) => {
          this.applyQueryParams(qp);
        });
        this.destroyRef.onDestroy(() => {
          qpSub.unsubscribe();
        });
      } else {
        this.applyQueryParams(this.route.snapshot.queryParamMap);
      }
    }

    const disposers: (() => void)[] = [
      this.shortcutRegistry.bindHandler('audit.verifyChain', 'SCREEN', () => {
        void this.verifyAuditChain();
        return true;
      }),
      this.shortcutRegistry.bindHandler('admin.createPrincipal', 'SCREEN', () => {
        this.focusSection('users');
        return true;
      }),
      this.shortcutRegistry.bindHandler('admin.manageGrants', 'SCREEN', () => {
        const first = this.principals()[0];
        if (first) {
          void this.openPrincipalGrantsModal(first);
          return true;
        }
        return false;
      }),
      this.shortcutRegistry.bindHandler('admin.issueServiceKey', 'SCREEN', () => {
        this.focusSection('security');
        return true;
      }),
      this.shortcutRegistry.bindHandler('admin.managePasskeys', 'SCREEN', () => {
        this.focusSection('security');
        return true;
      }),
      this.shortcutRegistry.bindHandler('data.backup', 'SCREEN', () => {
        this.focusSection('backup');
        return true;
      }),
      this.shortcutRegistry.bindHandler('data.restore', 'SCREEN', () => {
        this.focusSection('restore');
        return true;
      }),
      this.shortcutRegistry.bindHandler('data.splitFiscalYear', 'SCREEN', () => {
        this.focusSection('split');
        return true;
      }),
      this.shortcutRegistry.bindHandler('data.verifyCompany', 'SCREEN', () => {
        this.focusSection('verify');
        return true;
      }),
      this.shortcutRegistry.bindHandler('data.repairCompany', 'SCREEN', () => {
        this.focusSection('repair');
        return true;
      }),
      this.shortcutRegistry.bindHandler(
        'nav.escape',
        'MODAL',
        () => {
          if (this.stepUpPending()) {
            this.cancelStepUpModal();
            return true;
          }
          if (this.serviceKeyRevealModal()) {
            this.closeServiceKeyRevealModal();
            return true;
          }
          if (this.passwordResetPrincipal()) {
            this.closePasswordResetModal();
            return true;
          }
          if (this.grantsModalPrincipal()) {
            this.closeGrantsModal();
            return true;
          }
          return false;
        },
        () =>
          this.stepUpPending() !== null ||
          this.serviceKeyRevealModal() !== null ||
          this.passwordResetPrincipal() !== null ||
          this.grantsModalPrincipal() !== null,
      ),
    ];

    this.destroyRef.onDestroy(() => {
      for (const dispose of disposers) {
        dispose();
      }
    });

    void this.loadPrincipals();
    void this.loadOidcFederationStatus();
  }

  formatInr(raw: string | null | undefined): string {
    const parsed = ExactDecimal.tryParse(raw ?? '0');
    if (!parsed) {
      return `${RUPEE_SYMBOL} 0.00`;
    }
    return parsed.formatIndian({
      scale: this.companyContext.currencyScale(),
      currencySymbol: RUPEE_SYMBOL,
      withCurrencySymbol: true,
    });
  }

  formatBytes(bytes: number): string {
    if (!Number.isFinite(bytes) || bytes < 1024) {
      return `${Math.max(0, Math.trunc(bytes || 0))} B`;
    }
    if (bytes < 1024 * 1024) {
      return `${(bytes / 1024).toFixed(1)} KB`;
    }
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  }

  resolvePrincipalStatus(p: AdminPrincipalRecord): string {
    if (p.status) {
      return p.status;
    }
    return p.active ? 'ENABLED' : 'DISABLED';
  }

  focusSection(section: AdminConsoleSection): void {
    this.activeSection.set(section);
    if (section === 'audit' || section === 'quarantine') {
      void this.loadForensicEvents();
    } else if (section === 'security') {
      void this.loadServiceKeys();
      void this.loadPasskeys();
      void this.loadOidcLinks();
      void this.loadTotpStatus();
    } else if (section === 'backup' || section === 'restore') {
      void this.loadBackups();
    } else if (section === 'split') {
      void this.loadSplits();
    } else if (section === 'repair') {
      void this.loadRepairs();
    }
  }

  private applyQueryParams(qp: ParamMap): void {
    const tab = qp.get('tab') ?? this.initialTab();
    if (tab) {
      this.applyTabParam(tab);
    }
  }

  private applyTabParam(rawTab: string): void {
    const normalized = rawTab.trim().toLowerCase();
    const validSections: readonly AdminConsoleSection[] = [
      'all',
      'users',
      'security',
      'backup',
      'restore',
      'split',
      'verify',
      'repair',
      'audit',
      'quarantine',
    ];
    if ((validSections as readonly string[]).includes(normalized)) {
      this.focusSection(normalized as AdminConsoleSection);
    } else {
      this.activeSection.set('all');
    }
  }

  // =========================================================================
  // Step-Up Auth Orchestration
  // =========================================================================

  private openStepUpModal(config: {
    readonly title: string;
    readonly summary: string;
    readonly action: StepUpActionCode;
    readonly targetProfileId?: string | null;
    readonly targetResourceRef: string | null;
    readonly onAuthorized: (stepUpIntentId: string) => Promise<void>;
  }): void {
    this.stepUpPassword = '';
    this.stepUpError.set(null);
    this.stepUpPending.set(config);
  }

  cancelStepUpModal(): void {
    this.stepUpPassword = '';
    this.stepUpError.set(null);
    this.stepUpPending.set(null);
  }

  async submitStepUpVerification(): Promise<void> {
    const pending = this.stepUpPending();
    if (!pending || !this.stepUpPassword) {
      return;
    }
    this.stepUpSubmitting.set(true);
    this.stepUpError.set(null);
    const password = this.stepUpPassword;
    this.stepUpPassword = '';
    try {
      const resp = await this.adminDataOps.issuePasswordStepUp({
        password,
        action: pending.action,
        ...(pending.targetProfileId !== undefined
          ? { targetProfileId: pending.targetProfileId }
          : {}),
        targetResourceRef: pending.targetResourceRef,
      });
      this.stepUpPending.set(null);
      await pending.onAuthorized(resp.stepUpIntentId);
    } catch (err: unknown) {
      this.stepUpError.set(
        extractApiErrorMessage(err, 'Step-Up password verification failed.'),
      );
    } finally {
      this.stepUpSubmitting.set(false);
    }
  }

  // =========================================================================
  // Principals, Status, Password Reset, Grants & SUPER_ADMIN (W8-WEB-005)
  // =========================================================================

  async loadPrincipals(): Promise<void> {
    try {
      const list = await firstValueFrom(
        this.http.get<readonly AdminPrincipalRecord[]>(
          this.runtimeConfig.url('/admin/principals'),
          { withCredentials: true },
        ),
      );
      this.principals.set(list);
      if (!this.grantPrincipalId && list.length > 0) {
        this.grantPrincipalId = list[0].id;
      }
    } catch {
      // Non-fatal if principal directory is unavailable
    }
  }

  async createPrincipal(): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const created = await firstValueFrom(
        this.http.post<AdminPrincipalRecord>(
          this.runtimeConfig.url('/admin/principals'),
          {
            username: this.newUsername.trim(),
            displayName: this.newDisplayName.trim(),
            password: this.newPassword,
            systemRoles: this.newSystemRole ? [this.newSystemRole] : [],
          },
          { withCredentials: true },
        ),
      );
      this.grantPrincipalId = created.id;
      this.principals.set([...this.principals(), created]);
      this.newPassword = '';
      this.statusMessage.set(`Created principal "${created.username}" (${created.id}).`);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to create principal.'));
    }
  }

  requestPrincipalStatusChange(
    principal: AdminPrincipalRecord,
    targetStatus: 'ENABLED' | 'DISABLED' | 'LOCKED',
  ): void {
    const isAdminTarget =
      Boolean(principal.superAdmin) || principal.systemRoles.includes('INSTALLATION_OWNER');
    if (targetStatus !== 'ENABLED' && isAdminTarget) {
      this.openStepUpModal({
        title: `Suspend Privileged Principal (${principal.username})`,
        summary: 'Suspending an Installation Owner or SUPER_ADMIN requires Step-Up authorization.',
        action: 'PRINCIPAL_SUSPEND',
        targetResourceRef: principal.id,
        onAuthorized: async (token) => {
          await this.executePrincipalStatusChange(
            principal,
            targetStatus,
            `Administrative status change to ${targetStatus}`,
            token,
          );
        },
      });
      return;
    }
    void this.executePrincipalStatusChange(
      principal,
      targetStatus,
      `Administrative status change to ${targetStatus}`,
      null,
    );
  }

  private async executePrincipalStatusChange(
    principal: AdminPrincipalRecord,
    status: 'ENABLED' | 'DISABLED' | 'LOCKED',
    reason: string,
    stepUpProof: string | null,
  ): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const updated = await this.adminDataOps.updatePrincipalStatus(
        principal.id,
        { status, reason },
        stepUpProof,
      );
      this.principals.set(
        this.principals().map((p) => (p.id === principal.id ? { ...p, ...updated } : p)),
      );
      this.statusMessage.set(`Updated principal "${principal.username}" status to ${status}.`);
    } catch (err: unknown) {
      if (
        !stepUpProof &&
        err instanceof HttpErrorResponse &&
        (err.status === 403 || err.status === 428)
      ) {
        this.openStepUpModal({
          title: `Confirm Status Change (${principal.username})`,
          summary: `Server requires Step-Up verification to transition "${principal.username}" to ${status}.`,
          action: 'PRINCIPAL_SUSPEND',
          targetResourceRef: principal.id,
          onAuthorized: async (token) => {
            await this.executePrincipalStatusChange(principal, status, reason, token);
          },
        });
        return;
      }
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to update principal status.'));
    }
  }

  openPasswordResetModal(principal: AdminPrincipalRecord): void {
    this.resetNewPassword = '';
    this.resetPasswordReason = 'Administrative password reset';
    this.resetMustChangePassword = true;
    this.passwordResetPrincipal.set(principal);
  }

  closePasswordResetModal(): void {
    this.resetNewPassword = '';
    this.passwordResetPrincipal.set(null);
  }

  proceedPasswordResetWithStepUp(): void {
    const target = this.passwordResetPrincipal();
    if (!target || this.resetNewPassword.trim().length < 8) {
      return;
    }
    const newPassword = this.resetNewPassword;
    const mustChangePassword = this.resetMustChangePassword;
    const reason = this.resetPasswordReason.trim() || 'Administrative password reset';
    this.closePasswordResetModal();

    this.openStepUpModal({
      title: `Reset Password (${target.username})`,
      summary: `Confirm your password to reset credentials and revoke active sessions for "${target.username}".`,
      action: 'PRINCIPAL_PASSWORD_RESET',
      targetResourceRef: target.id,
      onAuthorized: async (token) => {
        this.errorMessage.set(null);
        this.statusMessage.set(null);
        try {
          const result = await this.adminDataOps.resetPrincipalPassword(
            target.id,
            { newPassword, mustChangePassword, reason },
            token,
          );
          this.statusMessage.set(
            `Password reset for "${result.username}" (${result.sessionsRevoked} session(s) revoked).`,
          );
        } catch (err: unknown) {
          this.errorMessage.set(extractApiErrorMessage(err, 'Failed to reset principal password.'));
        }
      },
    });
  }

  async openPrincipalGrantsModal(principal: AdminPrincipalRecord): Promise<void> {
    this.grantsModalPrincipal.set(principal);
    this.grantsModalLoading.set(true);
    this.grantsModalList.set(principal.companyGrants ?? []);
    try {
      const grants = await this.adminDataOps.listPrincipalGrants(principal.id);
      this.grantsModalList.set(grants);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to load company grants.'));
    } finally {
      this.grantsModalLoading.set(false);
    }
  }

  closeGrantsModal(): void {
    this.grantsModalPrincipal.set(null);
    this.grantsModalList.set([]);
  }

  async revokePrincipalGrantFromModal(
    principal: AdminPrincipalRecord,
    companyId: string,
  ): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      await this.adminDataOps.revokePrincipalGrant(principal.id, companyId);
      const remaining = this.grantsModalList().filter((g) => g.companyId !== companyId);
      this.grantsModalList.set(remaining);
      this.principals.set(
        this.principals().map((p) =>
          p.id === principal.id ? { ...p, companyGrants: remaining } : p,
        ),
      );
      this.statusMessage.set(
        `Revoked company grant (${companyId}) for principal "${principal.username}".`,
      );
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to revoke company grant.'));
    }
  }

  async toggleSuperAdminDesignation(principal: AdminPrincipalRecord): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      if (principal.superAdmin) {
        await this.adminDataOps.revokeSuperAdmin(principal.id, 'Revoked via Admin Console');
        this.principals.set(
          this.principals().map((p) => (p.id === principal.id ? { ...p, superAdmin: false } : p)),
        );
        this.statusMessage.set(`Revoked SUPER_ADMIN designation from "${principal.username}".`);
      } else {
        await this.adminDataOps.grantSuperAdmin(principal.id, 'Designated via Admin Console');
        this.principals.set(
          this.principals().map((p) => (p.id === principal.id ? { ...p, superAdmin: true } : p)),
        );
        this.statusMessage.set(`Granted SUPER_ADMIN designation to "${principal.username}".`);
      }
    } catch (err: unknown) {
      this.errorMessage.set(
        extractApiErrorMessage(err, 'Failed to update SUPER_ADMIN designation.'),
      );
    }
  }

  applySecurityLevelPreset(preset: RoleSecurityPreset): void {
    this.securityLevelPreset = preset;
    if (preset === 'COMPANY_ADMIN' || preset === 'OWNER') {
      this.grantRole = 'COMPANY_ADMIN';
      this.grantBackdatedDays = 365;
      this.grantVoucherTypeAllowlistInput = '';
      this.grantExportPermitted = true;
    } else if (preset === 'DATA_ENTRY') {
      this.grantRole = 'DATA_ENTRY_OPERATOR';
      this.grantBackdatedDays = 7;
      this.grantVoucherTypeAllowlistInput = 'Sales, Purchase, Receipt, Payment';
      this.grantExportPermitted = false;
    } else if (preset === 'ACCOUNTANT') {
      this.grantRole = 'SENIOR_ACCOUNTANT';
      this.grantBackdatedDays = 30;
      this.grantVoucherTypeAllowlistInput = '';
      this.grantExportPermitted = true;
    } else if (preset === 'AUDITOR_APPROVER') {
      this.grantRole = 'AUDITOR_APPROVER';
      this.grantBackdatedDays = 0;
      this.grantVoucherTypeAllowlistInput = 'Journal';
      this.grantExportPermitted = true;
    } else if (preset === 'VIEWER') {
      this.grantRole = 'READ_ONLY_VIEWER';
      this.grantBackdatedDays = 0;
      this.grantVoucherTypeAllowlistInput = '';
      this.grantExportPermitted = false;
    }
  }

  async assignCompanyGrant(): Promise<void> {
    if (!this.grantPrincipalId.trim() || !this.grantCompanyId) {
      this.errorMessage.set('Specify both Principal ID and Target Company.');
      return;
    }
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    const parsedAllowlist = this.grantVoucherTypeAllowlistInput
      .split(',')
      .map((item) => item.trim())
      .filter((item) => item.length > 0);
    try {
      await firstValueFrom(
        this.http.put<void>(
          this.runtimeConfig.url(
            `/admin/principals/${encodeURIComponent(this.grantPrincipalId.trim())}/grants`,
          ),
          {
            companyId: this.grantCompanyId,
            roleCode: this.grantRole,
            voucherTypeAllowlist: parsedAllowlist,
            backdatedDaysLimit: this.grantBackdatedDays,
            exportPermitted: this.grantExportPermitted,
          },
          { withCredentials: true },
        ),
      );
      this.statusMessage.set(`Updated ${this.grantRole} grant on company.`);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to update role grant.'));
    }
  }

  // =========================================================================
  // OIDC Federation Status & Subject Links (W8-WEB-005)
  // =========================================================================

  async loadOidcFederationStatus(): Promise<void> {
    try {
      const adminList = await firstValueFrom(
        this.http.get<readonly Record<string, unknown>[]>(
          this.runtimeConfig.url('/admin/oidc-issuers'),
          { withCredentials: true },
        ),
      );
      if (Array.isArray(adminList)) {
        this.oidcIssuers.set(
          adminList.map((raw) => {
            const idVal = String(raw['issuerId'] ?? raw['id'] ?? raw['registrationId'] ?? '');
            const stateRaw = raw['state'] ? String(raw['state']).toUpperCase() : null;
            const enabledVal =
              raw['enabled'] !== undefined
                ? Boolean(raw['enabled'])
                : stateRaw !== null
                  ? stateRaw === 'ENABLED'
                  : true;
            return {
              id: idVal,
              issuerId: idVal,
              registrationId: raw['registrationId'] ? String(raw['registrationId']) : idVal,
              displayName: String(raw['displayName'] ?? idVal),
              issuerUri: raw['issuerUri'] ? String(raw['issuerUri']) : undefined,
              clientId: raw['clientId'] ? String(raw['clientId']) : undefined,
              pkceRequired: raw['pkceRequired'] !== undefined ? Boolean(raw['pkceRequired']) : true,
              enabled: enabledVal,
              lifecycleProfile: raw['lifecycleProfile'] ? String(raw['lifecycleProfile']) : null,
              checkedAt: raw['checkedAt'] ? String(raw['checkedAt']) : null,
            };
          }),
        );
        return;
      }
    } catch {
      // Fallback to public OIDC issuer directory (`GET /api/v1/auth/oidc/issuers`)
    }
    const pubList = await this.authStore.loadPublicOidcIssuers();
    this.oidcIssuers.set(pubList);
  }

  async toggleOidcIssuerState(issuer: OidcIssuerInfo): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    const nextState: 'ENABLED' | 'DISABLED' = issuer.enabled !== false ? 'DISABLED' : 'ENABLED';
    try {
      await this.adminDataOps.updateOidcIssuer(issuer.issuerId, { state: nextState });
      this.oidcIssuers.set(
        this.oidcIssuers().map((i) =>
          i.issuerId === issuer.issuerId ? { ...i, enabled: nextState === 'ENABLED' } : i,
        ),
      );
      this.statusMessage.set(`OIDC issuer "${issuer.displayName}" set to ${nextState}.`);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to update OIDC issuer state.'));
    }
  }

  async loadOidcLinks(): Promise<void> {
    try {
      const links = await this.adminDataOps.listOidcLinks();
      this.oidcLinks.set(links);
    } catch {
      // Non-fatal if OIDC links endpoint is restricted
    }
  }

  async createOidcSubjectLink(): Promise<void> {
    if (
      !this.newOidcLinkPrincipalRef.trim() ||
      !this.newOidcLinkIssuerId.trim() ||
      !this.newOidcLinkSubject.trim()
    ) {
      this.errorMessage.set('Provide Principal Ref, OIDC Issuer, and External Subject.');
      return;
    }
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const created = await this.adminDataOps.createOidcLink({
        principalRef: this.newOidcLinkPrincipalRef.trim(),
        issuerId: this.newOidcLinkIssuerId.trim(),
        subject: this.newOidcLinkSubject.trim(),
        externalEmail: this.newOidcLinkEmail.trim() || null,
      });
      this.oidcLinks.set([...this.oidcLinks(), created]);
      this.newOidcLinkSubject = '';
      this.newOidcLinkEmail = '';
      this.statusMessage.set(`Linked "${created.username}" to OIDC subject "${created.subject}".`);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to create OIDC subject link.'));
    }
  }

  async deleteOidcSubjectLink(link: OidcLinkDto): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      await this.adminDataOps.deleteOidcLink(link.id);
      this.oidcLinks.set(this.oidcLinks().filter((l) => l.id !== link.id));
      this.statusMessage.set(`Removed OIDC link for "${link.username}".`);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to delete OIDC subject link.'));
    }
  }

  // =========================================================================
  // Service API Keys, Passkeys & TOTP MFA (W8-WEB-005)
  // =========================================================================

  toggleServiceKeyScope(scope: string): void {
    const current = this.selectedServiceKeyScopes();
    if (current.includes(scope)) {
      this.selectedServiceKeyScopes.set(current.filter((s) => s !== scope));
    } else {
      this.selectedServiceKeyScopes.set([...current, scope]);
    }
  }

  async loadServiceKeys(): Promise<void> {
    try {
      const list = await this.adminDataOps.listServiceKeys();
      this.serviceKeys.set(list);
    } catch {
      // Non-fatal if caller lacks key listing permission
    }
  }

  async issueServiceKey(): Promise<void> {
    if (!this.serviceKeyLabel.trim()) {
      this.errorMessage.set('Provide a Service Key label.');
      return;
    }
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    const isoExpiresAt = this.serviceKeyExpiry
      ? this.serviceKeyExpiry.includes('T')
        ? this.serviceKeyExpiry
        : `${this.serviceKeyExpiry}T23:59:59Z`
      : null;
    const endpoints = this.serviceKeyEndpointAllowlistInput
      .split(',')
      .map((s) => s.trim())
      .filter((s) => s.length > 0);
    const scopes = [...this.selectedServiceKeyScopes()];
    const companyIds = this.grantCompanyId ? [this.grantCompanyId] : [];
    const expiresInDays =
      this.serviceKeyExpiresInDays !== null && this.serviceKeyExpiresInDays > 0
        ? Math.trunc(this.serviceKeyExpiresInDays)
        : null;

    const payload = {
      label: this.serviceKeyLabel.trim(),
      companyIds,
      endpointAllowlist: endpoints,
      scopes,
      ...(expiresInDays !== null ? { expiresInDays } : {}),
      expiresAt: isoExpiresAt,
    };

    try {
      const issued = await this.adminDataOps.issueServiceKey(payload);
      this.issuedServiceKey.set(issued);
      this.serviceKeyRevealModal.set(issued);
      this.statusMessage.set(`Issued service API key (${issued.keyPrefix}).`);
    } catch (err: unknown) {
      if (err instanceof HttpErrorResponse && (err.status === 403 || err.status === 428)) {
        this.openStepUpModal({
          title: 'Authorize Service API Key Issuance',
          summary: `Issue scoped service key "${payload.label}".`,
          action: 'SERVICE_KEY_ISSUE',
          targetResourceRef: null,
          onAuthorized: async (token) => {
            const issued = await this.adminDataOps.issueServiceKey(payload, token);
            this.issuedServiceKey.set(issued);
            this.serviceKeyRevealModal.set(issued);
            this.statusMessage.set(`Issued service API key (${issued.keyPrefix}).`);
          },
        });
        return;
      }
      this.errorMessage.set(extractApiErrorMessage(err, 'Service key creation failed.'));
    }
  }

  closeServiceKeyRevealModal(): void {
    this.serviceKeyRevealModal.set(null);
    this.issuedServiceKey.set(null);
  }

  requestRevokeServiceKey(key: ServiceKeySummaryDto): void {
    this.openStepUpModal({
      title: `Revoke Service API Key (${key.label})`,
      summary: `Revoking "${key.maskedPrefix || key.keyPrefix}" immediately terminates machine-to-machine API access.`,
      action: 'SERVICE_KEY_REVOKE',
      targetResourceRef: key.keyId,
      onAuthorized: async (token) => {
        this.errorMessage.set(null);
        this.statusMessage.set(null);
        try {
          const revoked = await this.adminDataOps.revokeServiceKey(key.keyId, token);
          this.serviceKeys.set(
            this.serviceKeys().map((k) => (k.keyId === key.keyId ? revoked : k)),
          );
          this.statusMessage.set(`Revoked service API key "${key.label}".`);
        } catch (err: unknown) {
          this.errorMessage.set(extractApiErrorMessage(err, 'Failed to revoke service API key.'));
        }
      },
    });
  }

  async loadPasskeys(): Promise<void> {
    try {
      const list = await this.adminDataOps.listPasskeys();
      this.passkeys.set(list);
    } catch {
      // Non-fatal
    }
  }

  async registerNewPasskey(): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    const label = this.newPasskeyLabel.trim() || 'MoneyCraft Security Key';
    try {
      await this.passkeyService.registerPasskey(label);
      this.newPasskeyLabel = '';
      this.statusMessage.set(`Enrolled WebAuthn passkey "${label}".`);
      await this.loadPasskeys();
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Passkey enrollment failed.'));
    }
  }

  async revokePasskey(pk: PasskeySummaryDto): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      await this.adminDataOps.revokePasskey(pk.id);
      this.passkeys.set(this.passkeys().filter((item) => item.id !== pk.id));
      this.statusMessage.set(`Revoked passkey "${pk.label}".`);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to revoke passkey.'));
    }
  }

  async loadTotpStatus(): Promise<void> {
    try {
      const st = await this.adminDataOps.getTotpStatus();
      this.totpStatus.set(st);
    } catch {
      // Non-fatal
    }
  }

  async enrollTotpFactor(): Promise<void> {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const resp = await this.adminDataOps.enrollTotp(this.totpEnrollLabel);
      this.totpEnrollment.set(resp);
      this.totpVerifyCode = '';
      this.statusMessage.set('Generated TOTP authenticator secret. Verify 6-digit code to activate.');
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to enroll TOTP authenticator.'));
    }
  }

  async verifyTotpEnrollment(): Promise<void> {
    const enr = this.totpEnrollment();
    if (!enr || !this.totpVerifyCode.trim()) {
      this.errorMessage.set('Enter the 6-digit TOTP verification code.');
      return;
    }
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const status = await this.adminDataOps.verifyTotp(enr.factorId, this.totpVerifyCode);
      this.totpStatus.set(status);
      this.totpEnrollment.set(null);
      this.totpVerifyCode = '';
      this.statusMessage.set('TOTP Authenticator MFA activated successfully.');
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'TOTP verification failed.'));
    }
  }

  requestDisableTotp(): void {
    this.openStepUpModal({
      title: 'Disable TOTP Authenticator MFA',
      summary: 'Confirm your password to remove TOTP MFA from your account.',
      action: 'TOTP_DISABLE',
      targetResourceRef: null,
      onAuthorized: async (token) => {
        this.errorMessage.set(null);
        this.statusMessage.set(null);
        try {
          await this.adminDataOps.disableTotp(null, token);
          this.totpStatus.set({
            enrolled: false,
            factorId: null,
            label: null,
            state: 'DISABLED',
            remainingRecoveryCodes: 0,
            enrolledAt: null,
            activatedAt: null,
          });
          this.totpEnrollment.set(null);
          this.statusMessage.set('Disabled TOTP Authenticator MFA.');
        } catch (err: unknown) {
          this.errorMessage.set(extractApiErrorMessage(err, 'Failed to disable TOTP MFA.'));
        }
      },
    });
  }

  // =========================================================================
  // Alt+Y Company Data Operations (W8-WEB-006)
  // =========================================================================

  async loadBackups(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      return;
    }
    try {
      const list = await this.adminDataOps.listBackups(active.id);
      this.backups.set(list);
      if (!this.restoreSelectedBackupId && list.length > 0) {
        this.restoreSelectedBackupId = list[0].id;
      }
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to load company backups.'));
    }
  }

  async createCompanyBackup(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      this.errorMessage.set('Select an active company before creating a backup.');
      return;
    }
    this.dataOpsBusy.set(true);
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const created = await this.adminDataOps.createBackup(
        active.id,
        {
          label: this.backupLabel.trim() || `${active.code} Snapshot`,
          includeEditLog: this.backupIncludeEditLog,
          encryptWithPassword: this.backupEncryptPassword.trim() || null,
        },
        createIdempotencyKey('backup'),
      );
      this.backups.set([created, ...this.backups()]);
      this.restoreSelectedBackupId = created.id;
      this.backupEncryptPassword = '';
      this.statusMessage.set(
        `Created backup snapshot "${created.label}" (SHA-256: ${created.sha256Hex.slice(0, 16)}...).`,
      );
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to create company backup.'));
    } finally {
      this.dataOpsBusy.set(false);
    }
  }

  async downloadBackup(backup: BackupSnapshotDto): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      return;
    }
    try {
      const blob = await this.adminDataOps.downloadBackupArchive(active.id, backup.id);
      this.triggerBlobDownload(blob, `${active.code}-${backup.id}.mcbak.zip`);
      this.statusMessage.set(`Downloaded backup archive "${backup.label}".`);
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to download backup archive.'));
    }
  }

  onRestoreFileSelected(event: Event): void {
    const inputEl = event.target as HTMLInputElement | null;
    const file = inputEl?.files?.[0] ?? null;
    this.restoreUploadedFile.set(file);
  }

  requestRestoreCompany(): void {
    const active = this.companyContext.activeCompany();
    if (!active) {
      this.errorMessage.set('Select an active company context first.');
      return;
    }
    const mode = this.restoreMode();
    if (this.restoreSourceMode() === 'STORED' && !this.restoreSelectedBackupId) {
      this.errorMessage.set('Select a stored backup snapshot to restore.');
      return;
    }
    if (this.restoreSourceMode() === 'UPLOAD' && !this.restoreUploadedFile()) {
      this.errorMessage.set('Select a .mcbak.zip archive file to upload.');
      return;
    }
    if (
      mode === 'REPLACE_TARGET' &&
      this.restoreConfirmOverwriteCode.trim().toUpperCase() !== active.code.toUpperCase()
    ) {
      this.errorMessage.set(
        `For REPLACE_TARGET, enter the active company code "${active.code}" to confirm overwrite.`,
      );
      return;
    }

    this.openStepUpModal({
      title: `Authorize Company Restore (${mode})`,
      summary:
        mode === 'REPLACE_TARGET'
          ? `Overwrite "${active.legalName}" (${active.code}) after auto-capturing a pre-restore safety snapshot.`
          : `Clone backup into new company "${this.restoreTargetCompanyCode || 'NEW_COMPANY'}".`,
      action: 'DATA_RESTORE',
      targetResourceRef: active.id,
      onAuthorized: async (token) => {
        this.dataOpsBusy.set(true);
        this.errorMessage.set(null);
        this.statusMessage.set(null);
        try {
          const idempotencyKey = createIdempotencyKey('restore');
          const result =
            this.restoreSourceMode() === 'UPLOAD' && this.restoreUploadedFile()
              ? await this.adminDataOps.restoreCompanyFromUpload(
                  active.id,
                  this.restoreUploadedFile()!,
                  {
                    mode,
                    targetCompanyCode: this.restoreTargetCompanyCode.trim() || null,
                    targetCompanyLegalName: this.restoreTargetCompanyLegalName.trim() || null,
                    decryptionPassword: this.restoreDecryptionPassword || null,
                    confirmOverwriteCode: this.restoreConfirmOverwriteCode.trim() || null,
                    expectedSha256Hex: this.restoreExpectedSha256.trim() || null,
                  },
                  token,
                  idempotencyKey,
                )
              : await this.adminDataOps.restoreCompanyFromBackup(
                  active.id,
                  {
                    backupId: this.restoreSelectedBackupId,
                    mode,
                    targetCompanyCode: this.restoreTargetCompanyCode.trim() || null,
                    targetCompanyLegalName: this.restoreTargetCompanyLegalName.trim() || null,
                    decryptionPassword: this.restoreDecryptionPassword || null,
                    confirmOverwriteCode: this.restoreConfirmOverwriteCode.trim() || null,
                    expectedSha256Hex: this.restoreExpectedSha256.trim() || null,
                  },
                  token,
                  idempotencyKey,
                );
          this.restoreResult.set(result);
          this.restoreDecryptionPassword = '';
          this.statusMessage.set(
            `Restored company "${result.restoredCompanyCode}" (${result.importedVouchers} vouchers, TB variance ${this.formatInr(result.trialBalanceDifference)}).`,
          );
        } catch (err: unknown) {
          this.errorMessage.set(extractApiErrorMessage(err, 'Company restore failed.'));
        } finally {
          this.dataOpsBusy.set(false);
        }
      },
    });
  }

  async loadSplits(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      return;
    }
    try {
      const history = await this.adminDataOps.listSplits(active.id);
      this.splitHistory.set(history);
    } catch {
      // Non-fatal
    }
  }

  async previewFinancialYearSplit(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      this.errorMessage.set('Select an active company before previewing a split.');
      return;
    }
    this.dataOpsBusy.set(true);
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const preview = await this.adminDataOps.previewSplitCompany(active.id, {
        splitDate: this.splitDate,
        period1CompanyCode: this.splitPeriod1Code.trim() || `${active.code}_P1`,
        period2CompanyCode: this.splitPeriod2Code.trim() || `${active.code}_P2`,
        period1LegalName: this.splitPeriod1Name.trim() || null,
        period2LegalName: this.splitPeriod2Name.trim() || null,
      });
      this.splitPreview.set(preview);
      this.statusMessage.set(
        `Split preview ready (${preview.carryForwardLedgerCount} ledgers, opening variance ${this.formatInr(preview.varianceAmount)}).`,
      );
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Financial year split preview failed.'));
    } finally {
      this.dataOpsBusy.set(false);
    }
  }

  requestExecuteSplit(): void {
    const active = this.companyContext.activeCompany();
    const preview = this.splitPreview();
    if (!active || !preview || !preview.preCheckPassed) {
      this.errorMessage.set('Run a passing split preview first.');
      return;
    }
    this.openStepUpModal({
      title: `Authorize Financial Year Split (${preview.splitDate})`,
      summary: `Split "${active.legalName}" into "${preview.period1CompanyCode}" and "${preview.period2CompanyCode}" with ${this.formatInr(preview.varianceAmount)} variance.`,
      action: 'DATA_SPLIT',
      targetResourceRef: active.id,
      onAuthorized: async (token) => {
        this.dataOpsBusy.set(true);
        this.errorMessage.set(null);
        this.statusMessage.set(null);
        try {
          const completed = await this.adminDataOps.executeSplitCompany(
            active.id,
            {
              splitDate: preview.splitDate,
              period1CompanyCode: this.splitPeriod1Code.trim() || preview.period1CompanyCode,
              period2CompanyCode: this.splitPeriod2Code.trim() || preview.period2CompanyCode,
              period1LegalName: this.splitPeriod1Name.trim() || null,
              period2LegalName: this.splitPeriod2Name.trim() || null,
              previewJobId: preview.id,
            },
            token,
            createIdempotencyKey('split'),
          );
          this.splitHistory.set([completed, ...this.splitHistory()]);
          this.statusMessage.set(
            `Financial year split completed (${completed.period1CompanyCode} & ${completed.period2CompanyCode}).`,
          );
        } catch (err: unknown) {
          this.errorMessage.set(extractApiErrorMessage(err, 'Financial year split execution failed.'));
        } finally {
          this.dataOpsBusy.set(false);
        }
      },
    });
  }

  async runDataVerification(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      return;
    }
    this.dataOpsBusy.set(true);
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const report = await this.exchangeService.verifyCompanyDataPost(active.id);
      this.dataVerificationReport.set(report);
      this.statusMessage.set(
        report.readyForSplitOrSync
          ? 'Company data verification passed — ready for split / audit.'
          : 'Company data verification detected items requiring attention.',
      );
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Company data verification failed.'));
    } finally {
      this.dataOpsBusy.set(false);
    }
  }

  async downloadVerificationCertificatePdf(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      return;
    }
    this.dataOpsBusy.set(true);
    this.errorMessage.set(null);
    try {
      await this.exchangeService.downloadDataVerificationPdf(active.id);
      this.statusMessage.set('Downloaded Data Verification Certificate PDF.');
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to download Verification PDF.'));
    } finally {
      this.dataOpsBusy.set(false);
    }
  }

  async loadRepairs(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      return;
    }
    try {
      const list = await this.adminDataOps.listRepairs(active.id);
      this.repairHistory.set(list);
    } catch {
      // Non-fatal
    }
  }

  async executeDataRepair(): Promise<void> {
    const active = this.companyContext.activeCompany();
    if (!active) {
      return;
    }
    this.dataOpsBusy.set(true);
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    try {
      const run = await this.adminDataOps.runDataRepair(
        active.id,
        this.repairMode(),
        createIdempotencyKey('repair'),
      );
      this.latestRepairRun.set(run);
      this.repairHistory.set([run, ...this.repairHistory()]);
      this.statusMessage.set(
        `Completed ${run.mode} run (${run.issuesFoundCount} found, ${run.issuesRepairedCount} repaired).`,
      );
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Data repair run failed.'));
    } finally {
      this.dataOpsBusy.set(false);
    }
  }

  // =========================================================================
  // MC-AUDIT-2 Chain Verifier, Forensic Inspector & Quarantine DR
  // =========================================================================

  async verifyAuditChain(): Promise<void> {
    this.errorMessage.set(null);
    try {
      const result = await firstValueFrom(
        this.http.get<AuditChainVerifyResponse>(this.runtimeConfig.url('/admin/audit/verify'), {
          withCredentials: true,
        }),
      );
      this.auditVerification.set(result);
      if (!result.verified || result.quarantined) {
        const reason =
          result.quarantineReason ||
          result.failureDetail ||
          'MC-AUDIT-2 hash chain tampering detected.';
        this.companyContext.setQuarantined(true, reason);
        if (result.failureSequenceNo != null) {
          this.forensicAroundSeqInput = String(result.failureSequenceNo);
          void this.loadForensicEvents(result.failureSequenceNo);
        } else {
          void this.loadForensicEvents();
        }
      } else {
        this.companyContext.setQuarantined(false, null);
      }
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Audit chain verification failed.'));
    }
  }

  jumpToFailureSequence(sequenceNo: number): void {
    this.forensicAroundSeqInput = String(sequenceNo);
    void this.loadForensicEvents(sequenceNo);
  }

  async loadForensicEvents(aroundSequenceOverride?: number): Promise<void> {
    this.forensicLoading.set(true);
    try {
      const parsedSeq =
        aroundSequenceOverride !== undefined
          ? aroundSequenceOverride
          : this.forensicAroundSeqInput.trim().length > 0
            ? Number.parseInt(this.forensicAroundSeqInput.trim(), 10)
            : null;
      const resp = await this.statutoryService.listForensicAuditEvents({
        companyId: this.companyContext.activeCompany()?.id ?? null,
        eventType: this.forensicEventTypeFilter.trim() || null,
        aroundSequence:
          parsedSeq !== null && Number.isFinite(parsedSeq) && parsedSeq > 0 ? parsedSeq : null,
        limit: 50,
      });
      this.forensicEvents.set(resp.events);
      this.forensicTotalCount.set(resp.returnedCount);
      if (resp.quarantined) {
        this.companyContext.setQuarantined(true, resp.quarantineReason ?? null);
      }
    } catch (err: unknown) {
      this.errorMessage.set(
        extractApiErrorMessage(err, 'Unable to load forensic MC-AUDIT-2 events.'),
      );
    } finally {
      this.forensicLoading.set(false);
    }
  }

  async enterQuarantine(): Promise<void> {
    this.errorMessage.set(null);
    try {
      await firstValueFrom(
        this.http.post<void>(
          this.runtimeConfig.url('/admin/quarantine/enter'),
          { reason: this.quarantineReasonInput.trim() || 'Manual operator quarantine' },
          { withCredentials: true },
        ),
      );
      this.companyContext.setSystemStatus(
        'QUARANTINED',
        this.quarantineReasonInput.trim() || 'Manual operator quarantine',
      );
      this.statusMessage.set('Installation entered QUARANTINE mode.');
    } catch (err: unknown) {
      this.errorMessage.set(extractApiErrorMessage(err, 'Failed to enter quarantine.'));
    }
  }

  recoverFromQuarantine(): void {
    this.errorMessage.set(null);
    this.statusMessage.set(null);
    const receipt = this.quarantineReasonInput.trim();
    this.openStepUpModal({
      title: 'Recover Installation from Quarantine',
      summary:
        'Confirm your current Installation Owner password to authorize QUARANTINE_RECOVER and restore ACTIVE writer mode.',
      action: 'QUARANTINE_RECOVER',
      targetProfileId: null,
      targetResourceRef: 'INSTALLATION',
      onAuthorized: async (stepUpIntentId) => {
        this.errorMessage.set(null);
        this.statusMessage.set(null);
        try {
          await this.adminDataOps.recoverFromQuarantine(receipt, stepUpIntentId);
          this.companyContext.setSystemStatus('ACTIVE', null);
          this.statusMessage.set('Installation recovered to ACTIVE writer mode.');
        } catch (err: unknown) {
          this.errorMessage.set(extractApiErrorMessage(err, 'Quarantine recovery failed.'));
        }
      },
    });
  }

  private triggerBlobDownload(blob: Blob, fileName: string): void {
    if (
      typeof window === 'undefined' ||
      typeof document === 'undefined' ||
      typeof URL.createObjectURL !== 'function'
    ) {
      return;
    }
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = fileName;
    anchor.click();
    URL.revokeObjectURL(url);
  }
}
