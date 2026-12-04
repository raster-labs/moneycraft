import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CompanyGrantSummary, OidcIssuerInfo } from '../../core/auth/auth.store';
import { RuntimeConfigService } from '../../core/http/runtime-config.service';
import {
  AdminPrincipalRecord,
  AssignCompanyGrantRequest,
  BackupSnapshotDto,
  CreateBackupRequest,
  CreateOidcLinkRequest,
  CreateServiceKeyRequest,
  CreatedServiceKeyResponse,
  DataRepairMode,
  DataRepairRunDto,
  OidcLinkDto,
  PasskeySummaryDto,
  PasswordResetResultDto,
  PasswordStepUpRequest,
  PasswordStepUpResponse,
  ResetPrincipalPasswordRequest,
  RestoreCompanyRequest,
  RestoreCompanyResultDto,
  ServiceKeySummaryDto,
  SplitExecuteRequest,
  SplitJobDto,
  SplitPreviewRequest,
  SuperAdminDesignationDto,
  TotpEnrollResponse,
  TotpStatusDto,
  UpdateOidcIssuerRequest,
  UpdatePrincipalStatusRequest,
} from './admin-data-ops.models';

function buildStepUpHeaders(stepUpProof?: string | null): Record<string, string> {
  if (!stepUpProof || !stepUpProof.trim()) {
    return {};
  }
  const token = stepUpProof.trim();
  return {
    'X-Step-Up-Proof': token,
    'X-MoneyCraft-StepUp-Token': token,
  };
}

@Injectable({ providedIn: 'root' })
export class AdminDataOpsService {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfig = inject(RuntimeConfigService);

  // =========================================================================
  // Step-Up Authentication
  // =========================================================================

  issuePasswordStepUp(payload: PasswordStepUpRequest): Promise<PasswordStepUpResponse> {
    return firstValueFrom(
      this.http.post<PasswordStepUpResponse>(
        this.runtimeConfig.url('/auth/step-up/password'),
        {
          password: payload.password,
          action: payload.action,
          ...(payload.targetProfileId !== undefined
            ? { targetProfileId: payload.targetProfileId }
            : {}),
          ...(payload.targetResourceRef ? { targetResourceRef: payload.targetResourceRef } : {}),
        },
        { withCredentials: true },
      ),
    );
  }

  recoverFromQuarantine(receipt: string, stepUpProof: string): Promise<void> {
    return firstValueFrom(
      this.http.post<void>(
        this.runtimeConfig.url('/admin/quarantine/recover'),
        { recoveryReceipt: receipt, recoveryReceiptCode: receipt },
        { headers: buildStepUpHeaders(stepUpProof), withCredentials: true },
      ),
    );
  }

  // =========================================================================
  // Principals, Status, Password Reset, Grants & SUPER_ADMIN
  // =========================================================================

  updatePrincipalStatus(
    principalRef: string,
    payload: UpdatePrincipalStatusRequest,
    stepUpProof?: string | null,
  ): Promise<AdminPrincipalRecord> {
    return firstValueFrom(
      this.http.patch<AdminPrincipalRecord>(
        this.runtimeConfig.url(`/admin/principals/${encodeURIComponent(principalRef)}/status`),
        payload,
        { headers: buildStepUpHeaders(stepUpProof), withCredentials: true },
      ),
    );
  }

  resetPrincipalPassword(
    principalRef: string,
    payload: ResetPrincipalPasswordRequest,
    stepUpProof: string,
  ): Promise<PasswordResetResultDto> {
    return firstValueFrom(
      this.http.post<PasswordResetResultDto>(
        this.runtimeConfig.url(
          `/admin/principals/${encodeURIComponent(principalRef)}/reset-password`,
        ),
        payload,
        { headers: buildStepUpHeaders(stepUpProof), withCredentials: true },
      ),
    );
  }

  listPrincipalGrants(principalRef: string): Promise<readonly CompanyGrantSummary[]> {
    return firstValueFrom(
      this.http.get<readonly CompanyGrantSummary[]>(
        this.runtimeConfig.url(`/admin/principals/${encodeURIComponent(principalRef)}/grants`),
        { withCredentials: true },
      ),
    );
  }

  upsertPrincipalGrant(
    principalRef: string,
    payload: AssignCompanyGrantRequest,
  ): Promise<void> {
    return firstValueFrom(
      this.http.put<void>(
        this.runtimeConfig.url(`/admin/principals/${encodeURIComponent(principalRef)}/grants`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  revokePrincipalGrant(principalRef: string, companyId: string): Promise<void> {
    return firstValueFrom(
      this.http.delete<void>(
        this.runtimeConfig.url(
          `/admin/principals/${encodeURIComponent(principalRef)}/grants/${encodeURIComponent(companyId)}`,
        ),
        { withCredentials: true },
      ),
    );
  }

  grantSuperAdmin(principalId: string, reason: string): Promise<SuperAdminDesignationDto> {
    return firstValueFrom(
      this.http.put<SuperAdminDesignationDto>(
        this.runtimeConfig.url(
          `/admin/super-admin-designations/${encodeURIComponent(principalId)}`,
        ),
        { reason },
        { withCredentials: true },
      ),
    );
  }

  revokeSuperAdmin(principalId: string, reason?: string): Promise<SuperAdminDesignationDto> {
    return firstValueFrom(
      this.http.delete<SuperAdminDesignationDto>(
        this.runtimeConfig.url(
          `/admin/super-admin-designations/${encodeURIComponent(principalId)}`,
        ),
        {
          body: reason ? { reason } : {},
          withCredentials: true,
        },
      ),
    );
  }

  // =========================================================================
  // Service API Keys
  // =========================================================================

  listServiceKeys(): Promise<readonly ServiceKeySummaryDto[]> {
    return firstValueFrom(
      this.http.get<readonly ServiceKeySummaryDto[]>(
        this.runtimeConfig.url('/admin/service-keys'),
        { withCredentials: true },
      ),
    );
  }

  issueServiceKey(
    payload: CreateServiceKeyRequest,
    stepUpProof?: string | null,
  ): Promise<CreatedServiceKeyResponse> {
    return firstValueFrom(
      this.http.post<CreatedServiceKeyResponse>(
        this.runtimeConfig.url('/admin/service-keys'),
        payload,
        { headers: buildStepUpHeaders(stepUpProof), withCredentials: true },
      ),
    );
  }

  revokeServiceKey(keyId: string, stepUpProof: string): Promise<ServiceKeySummaryDto> {
    return firstValueFrom(
      this.http.post<ServiceKeySummaryDto>(
        this.runtimeConfig.url(`/admin/service-keys/${encodeURIComponent(keyId)}/revoke`),
        {},
        { headers: buildStepUpHeaders(stepUpProof), withCredentials: true },
      ),
    );
  }

  // =========================================================================
  // Passkeys, OIDC Issuers/Links & TOTP MFA
  // =========================================================================

  listPasskeys(): Promise<readonly PasskeySummaryDto[]> {
    return firstValueFrom(
      this.http.get<readonly PasskeySummaryDto[]>(this.runtimeConfig.url('/auth/passkeys'), {
        withCredentials: true,
      }),
    );
  }

  revokePasskey(passkeyId: string): Promise<void> {
    return firstValueFrom(
      this.http.delete<void>(
        this.runtimeConfig.url(`/auth/passkeys/${encodeURIComponent(passkeyId)}`),
        { withCredentials: true },
      ),
    );
  }

  updateOidcIssuer(issuerId: string, payload: UpdateOidcIssuerRequest): Promise<OidcIssuerInfo> {
    return firstValueFrom(
      this.http.patch<OidcIssuerInfo>(
        this.runtimeConfig.url(`/admin/oidc/issuers/${encodeURIComponent(issuerId)}`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  listOidcLinks(): Promise<readonly OidcLinkDto[]> {
    return firstValueFrom(
      this.http.get<readonly OidcLinkDto[]>(this.runtimeConfig.url('/admin/oidc/links'), {
        withCredentials: true,
      }),
    );
  }

  createOidcLink(payload: CreateOidcLinkRequest): Promise<OidcLinkDto> {
    return firstValueFrom(
      this.http.post<OidcLinkDto>(this.runtimeConfig.url('/admin/oidc/links'), payload, {
        withCredentials: true,
      }),
    );
  }

  deleteOidcLink(linkId: string): Promise<void> {
    return firstValueFrom(
      this.http.delete<void>(
        this.runtimeConfig.url(`/admin/oidc/links/${encodeURIComponent(linkId)}`),
        { withCredentials: true },
      ),
    );
  }

  getTotpStatus(): Promise<TotpStatusDto> {
    return firstValueFrom(
      this.http.get<TotpStatusDto>(this.runtimeConfig.url('/auth/mfa/totp'), {
        withCredentials: true,
      }),
    );
  }

  enrollTotp(label: string): Promise<TotpEnrollResponse> {
    return firstValueFrom(
      this.http.post<TotpEnrollResponse>(
        this.runtimeConfig.url('/auth/mfa/totp/enroll'),
        { label: label.trim() || 'MoneyCraft Authenticator' },
        { withCredentials: true },
      ),
    );
  }

  verifyTotp(factorId: string, code: string): Promise<TotpStatusDto> {
    return firstValueFrom(
      this.http.post<TotpStatusDto>(
        this.runtimeConfig.url('/auth/mfa/totp/verify'),
        { factorId, code: code.trim() },
        { withCredentials: true },
      ),
    );
  }

  disableTotp(password?: string | null, stepUpProof?: string | null): Promise<void> {
    return firstValueFrom(
      this.http.delete<void>(this.runtimeConfig.url('/auth/mfa/totp'), {
        body: password ? { password } : {},
        headers: buildStepUpHeaders(stepUpProof),
        withCredentials: true,
      }),
    );
  }

  // =========================================================================
  // Alt+Y Company Data Operations (Backup / Restore / Split FY / Repair)
  // =========================================================================

  createBackup(
    companyId: string,
    payload: CreateBackupRequest,
    idempotencyKey?: string,
  ): Promise<BackupSnapshotDto> {
    const headers: Record<string, string> = idempotencyKey
      ? { 'Idempotency-Key': idempotencyKey }
      : {};
    return firstValueFrom(
      this.http.post<BackupSnapshotDto>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/backups`),
        {
          label: payload.label,
          includeEditLog: payload.includeEditLog,
          ...(payload.encryptWithPassword
            ? { encryptWithPassword: payload.encryptWithPassword }
            : {}),
        },
        { headers, withCredentials: true },
      ),
    );
  }

  listBackups(companyId: string): Promise<readonly BackupSnapshotDto[]> {
    return firstValueFrom(
      this.http.get<readonly BackupSnapshotDto[]>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/backups`),
        { withCredentials: true },
      ),
    );
  }

  downloadBackupArchive(companyId: string, backupId: string): Promise<Blob> {
    return firstValueFrom(
      this.http.get(
        this.runtimeConfig.url(
          `/companies/${encodeURIComponent(companyId)}/data/backups/${encodeURIComponent(backupId)}/download`,
        ),
        { responseType: 'blob', withCredentials: true },
      ),
    );
  }

  restoreCompanyFromBackup(
    companyId: string,
    payload: RestoreCompanyRequest,
    stepUpProof: string,
    idempotencyKey?: string,
  ): Promise<RestoreCompanyResultDto> {
    const headers: Record<string, string> = {
      ...buildStepUpHeaders(stepUpProof),
      ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}),
    };
    return firstValueFrom(
      this.http.post<RestoreCompanyResultDto>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/restore`),
        payload,
        { headers, withCredentials: true },
      ),
    );
  }

  restoreCompanyFromUpload(
    companyId: string,
    file: File,
    options: Omit<RestoreCompanyRequest, 'backupId' | 'backupZipBase64'>,
    stepUpProof: string,
    idempotencyKey?: string,
  ): Promise<RestoreCompanyResultDto> {
    const formData = new FormData();
    formData.append('file', file, file.name);
    formData.append('mode', options.mode);
    if (options.targetCompanyCode) {
      formData.append('targetCompanyCode', options.targetCompanyCode);
    }
    if (options.targetCompanyLegalName) {
      formData.append('targetCompanyLegalName', options.targetCompanyLegalName);
    }
    if (options.decryptionPassword) {
      formData.append('decryptionPassword', options.decryptionPassword);
    }
    if (options.confirmOverwriteCode) {
      formData.append('confirmOverwriteCode', options.confirmOverwriteCode);
    }
    if (options.expectedSha256Hex) {
      formData.append('expectedSha256Hex', options.expectedSha256Hex);
    }
    const headers: Record<string, string> = {
      ...buildStepUpHeaders(stepUpProof),
      ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}),
    };
    return firstValueFrom(
      this.http.post<RestoreCompanyResultDto>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/restore`),
        formData,
        { headers, withCredentials: true },
      ),
    );
  }

  previewSplitCompany(
    companyId: string,
    payload: SplitPreviewRequest,
  ): Promise<SplitJobDto> {
    return firstValueFrom(
      this.http.post<SplitJobDto>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/split/preview`),
        payload,
        { withCredentials: true },
      ),
    );
  }

  executeSplitCompany(
    companyId: string,
    payload: SplitExecuteRequest,
    stepUpProof: string,
    idempotencyKey?: string,
  ): Promise<SplitJobDto> {
    const headers: Record<string, string> = {
      ...buildStepUpHeaders(stepUpProof),
      ...(idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {}),
    };
    return firstValueFrom(
      this.http.post<SplitJobDto>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/split`),
        payload,
        { headers, withCredentials: true },
      ),
    );
  }

  listSplits(companyId: string): Promise<readonly SplitJobDto[]> {
    return firstValueFrom(
      this.http.get<readonly SplitJobDto[]>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/splits`),
        { withCredentials: true },
      ),
    );
  }

  runDataRepair(
    companyId: string,
    mode: DataRepairMode,
    idempotencyKey?: string,
  ): Promise<DataRepairRunDto> {
    const headers: Record<string, string> = idempotencyKey
      ? { 'Idempotency-Key': idempotencyKey }
      : {};
    return firstValueFrom(
      this.http.post<DataRepairRunDto>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/repair`),
        { mode },
        { headers, withCredentials: true },
      ),
    );
  }

  listRepairs(companyId: string): Promise<readonly DataRepairRunDto[]> {
    return firstValueFrom(
      this.http.get<readonly DataRepairRunDto[]>(
        this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}/data/repairs`),
        { withCredentials: true },
      ),
    );
  }
}
