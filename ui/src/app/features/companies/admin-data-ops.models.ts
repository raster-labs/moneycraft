import { CompanyGrantSummary, CompanyRole, SystemRole } from '../../core/auth/auth.store';

export type StepUpActionCode =
  | 'PRINCIPAL_SUSPEND'
  | 'PRINCIPAL_PASSWORD_RESET'
  | 'SERVICE_KEY_ISSUE'
  | 'SERVICE_KEY_REVOKE'
  | 'DATA_RESTORE'
  | 'DATA_SPLIT'
  | 'QUARANTINE_RECOVER'
  | 'TOTP_DISABLE';

export interface PasswordStepUpRequest {
  readonly password: string;
  readonly action: StepUpActionCode | string;
  readonly targetProfileId?: string | null;
  readonly targetResourceRef?: string | null;
}

export interface PasswordStepUpResponse {
  readonly stepUpIntentId: string;
  readonly expiresAt: string;
  readonly action: string;
  readonly targetResourceRef?: string | null;
}

export interface AdminPrincipalRecord {
  readonly id: string;
  readonly username: string;
  readonly displayName: string;
  readonly systemRoles: readonly SystemRole[];
  readonly active: boolean;
  readonly principalKind?: string;
  readonly status?: 'ENABLED' | 'DISABLED' | 'LOCKED' | string;
  readonly superAdmin?: boolean;
  readonly lockedUntil?: string | null;
  readonly failedLoginCount?: number;
  readonly createdAt?: string | null;
  readonly companyGrants?: readonly CompanyGrantSummary[];
}

export interface UpdatePrincipalStatusRequest {
  readonly status: 'ENABLED' | 'DISABLED' | 'LOCKED';
  readonly reason: string;
}

export interface ResetPrincipalPasswordRequest {
  readonly newPassword: string;
  readonly mustChangePassword: boolean;
  readonly reason: string;
}

export interface PasswordResetResultDto {
  readonly principalId: string;
  readonly username: string;
  readonly mustChangePassword: boolean;
  readonly sessionsRevoked: number;
  readonly resetAt: string;
}

export interface AssignCompanyGrantRequest {
  readonly companyId: string;
  readonly roleCode: CompanyRole;
  readonly permissions?: readonly string[];
  readonly voucherTypeAllowlist: readonly string[];
  readonly backdatedDaysLimit: number | null;
  readonly exportPermitted: boolean;
}

export interface SuperAdminDesignationDto {
  readonly principalId: string;
  readonly username: string;
  readonly state: string;
  readonly ceremonySource?: string;
  readonly ceremonyReason?: string;
  readonly designatedAt?: string | null;
  readonly revokedAt?: string | null;
}

export interface CreateServiceKeyRequest {
  readonly label: string;
  readonly companyIds?: readonly string[];
  readonly companyAllowlist?: readonly string[];
  readonly endpointAllowlist?: readonly string[];
  readonly scopes?: readonly string[];
  readonly expiresAt?: string | null;
  readonly expiresInDays?: number | null;
}

export interface CreatedServiceKeyResponse {
  readonly keyId: string;
  readonly label: string;
  readonly keyPrefix: string;
  readonly rawSecretOnce: string;
  readonly plaintextKey?: string;
  readonly expiresAt: string | null;
}

export interface ServiceKeySummaryDto {
  readonly keyId: string;
  readonly principalId: string;
  readonly label: string;
  readonly keyPrefix: string;
  readonly maskedPrefix: string;
  readonly scopes: readonly string[];
  readonly companyAllowlist: readonly string[];
  readonly endpointAllowlist: readonly string[];
  readonly state: 'ACTIVE' | 'REVOKED' | 'EXPIRED' | string;
  readonly expiresAt: string | null;
  readonly lastUsedAt: string | null;
  readonly revokedAt: string | null;
  readonly createdAt: string | null;
}

export interface PasskeySummaryDto {
  readonly id: string;
  readonly label: string;
  readonly aaguid: string | null;
  readonly signCount: number;
  readonly backupEligible: boolean;
  readonly backupState: boolean;
  readonly state: string;
  readonly createdAt: string | null;
  readonly lastUsedAt: string | null;
  readonly revokedAt: string | null;
}

export interface UpdateOidcIssuerRequest {
  readonly state: 'ENABLED' | 'DISABLED';
  readonly displayName?: string;
  readonly scopes?: string;
}

export interface OidcLinkDto {
  readonly id: string;
  readonly principalId: string;
  readonly username: string;
  readonly issuerId: string;
  readonly issuerRegistrationId: string;
  readonly subject: string;
  readonly externalEmail: string | null;
  readonly state: string;
  readonly linkedAt: string | null;
  readonly lastVerifiedAt: string | null;
}

export interface CreateOidcLinkRequest {
  readonly principalRef: string;
  readonly issuerId: string;
  readonly subject: string;
  readonly externalEmail?: string | null;
}

export interface TotpStatusDto {
  readonly enrolled: boolean;
  readonly factorId: string | null;
  readonly label: string | null;
  readonly state: string | null;
  readonly remainingRecoveryCodes: number;
  readonly enrolledAt: string | null;
  readonly activatedAt: string | null;
}

export interface TotpEnrollResponse {
  readonly factorId: string;
  readonly label: string;
  readonly issuerName: string;
  readonly base32Secret: string;
  readonly otpauthUri: string;
  readonly recoveryCodesOnce: readonly string[];
  readonly digits: number;
  readonly periodSeconds: number;
  readonly state: string;
}

export interface AuditChainVerifyResponse {
  readonly verified: boolean;
  readonly checkedEventCount: number;
  readonly tailHashSha256: string;
  readonly verifiedAt: string;
  readonly failureSequenceNo?: number | null;
  readonly failureDetail?: string | null;
  readonly quarantined?: boolean;
  readonly quarantineReason?: string | null;
}

// =========================================================================
// Alt+Y Company Data Operations DTOs (WF-DAT-001..004)
// =========================================================================

export interface CreateBackupRequest {
  readonly label: string;
  readonly includeEditLog: boolean;
  readonly encryptWithPassword?: string | null;
}

export interface BackupSnapshotDto {
  readonly id: string;
  readonly companyId: string;
  readonly label: string;
  readonly format: string;
  readonly includeEditLog: boolean;
  readonly encrypted: boolean;
  readonly sha256Hex: string;
  readonly sizeBytes: number;
  readonly recordCounts: Readonly<Record<string, number>>;
  readonly status: string;
  readonly createdBy?: string | null;
  readonly createdAt: string;
}

export type RestoreMode = 'NEW_COMPANY' | 'REPLACE_TARGET';

export interface RestoreCompanyRequest {
  readonly backupId?: string | null;
  readonly backupZipBase64?: string | null;
  readonly mode: RestoreMode;
  readonly targetCompanyCode?: string | null;
  readonly targetCompanyLegalName?: string | null;
  readonly decryptionPassword?: string | null;
  readonly confirmOverwriteCode?: string | null;
  readonly expectedSha256Hex?: string | null;
}

export interface RestoreCompanyResultDto {
  readonly restoredCompanyId: string;
  readonly restoredCompanyCode: string;
  readonly mode: string;
  readonly verifiedSha256Hex: string;
  readonly safetyPreRestoreBackupId: string | null;
  readonly importedGroups: number;
  readonly importedLedgers: number;
  readonly importedStockItems: number;
  readonly importedVouchers: number;
  readonly trialBalanceDifference: string;
  readonly balanced: boolean;
  readonly restoredAt: string;
}

export interface SplitPreviewRequest {
  readonly splitDate: string;
  readonly period1CompanyCode?: string | null;
  readonly period2CompanyCode?: string | null;
  readonly period1LegalName?: string | null;
  readonly period2LegalName?: string | null;
}

export interface SplitExecuteRequest {
  readonly splitDate: string;
  readonly period1CompanyCode: string;
  readonly period2CompanyCode: string;
  readonly period1LegalName?: string | null;
  readonly period2LegalName?: string | null;
  readonly previewJobId?: string | null;
}

export interface CarryForwardLedgerDto {
  readonly sourceLedgerId: string;
  readonly ledgerName: string;
  readonly groupName: string;
  readonly nature: string;
  readonly openingDebit: string;
  readonly openingCredit: string;
}

export interface SplitJobDto {
  readonly id: string;
  readonly companyId: string;
  readonly splitDate: string;
  readonly period1CompanyId: string | null;
  readonly period1CompanyCode: string;
  readonly period2CompanyId: string | null;
  readonly period2CompanyCode: string;
  readonly carryForwardLedgerCount: number;
  readonly carryForwardBillCount: number;
  readonly carryForwardBatchCount: number;
  readonly openingTbDr: string;
  readonly openingTbCr: string;
  readonly varianceAmount: string;
  readonly status: string;
  readonly preCheckPassed: boolean;
  readonly carryForwardLedgers: readonly CarryForwardLedgerDto[];
  readonly summary: Readonly<Record<string, unknown>>;
  readonly createdBy?: string | null;
  readonly createdAt: string;
  readonly completedAt: string | null;
}

export type DataRepairMode = 'VERIFY_ONLY' | 'SAFE_REPAIR';

export interface DataRepairFindingDto {
  readonly code: string;
  readonly severity: string;
  readonly category: string;
  readonly message: string;
  readonly repairable: boolean;
  readonly repaired: boolean;
}

export interface DataRepairRunDto {
  readonly id: string;
  readonly companyId: string;
  readonly mode: DataRepairMode | string;
  readonly issuesFoundCount: number;
  readonly issuesRepairedCount: number;
  readonly unfixableCount: number;
  readonly status: string;
  readonly auditChainVerified: boolean;
  readonly findings: readonly DataRepairFindingDto[];
  readonly createdBy?: string | null;
  readonly createdAt: string;
  readonly completedAt: string | null;
}
