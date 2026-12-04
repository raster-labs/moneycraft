import { DOCUMENT } from '@angular/common';
import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { RuntimeConfigService } from '../../core/http/runtime-config.service';
import {
  CreateExtensionPackageRequest,
  CustomFieldDefDto,
  CustomFieldValueDto,
  EvaluatePreviewRequest,
  EvaluatePreviewResponse,
  ExtensionBindingDto,
  ExtensionPackageDto,
  ImportTdlProjectRequest,
  OdbcProjectionQueryRequest,
  OdbcProjectionQueryResponse,
  TdlImportProjectDto,
  UpdateCustomFieldDefRequest,
  UpsertCustomFieldDefRequest,
  UpsertCustomFieldValuesRequest,
} from './extension.models';

@Injectable({ providedIn: 'root' })
export class ExtensionService {
  private readonly http = inject(HttpClient);
  private readonly runtimeConfig = inject(RuntimeConfigService);
  private readonly document = inject(DOCUMENT);

  private extUrl(companyId: string, suffix: string): string {
    return this.runtimeConfig.url(
      `/companies/${encodeURIComponent(companyId)}/extensions${suffix}`,
    );
  }

  private companyUrl(companyId: string, suffix: string): string {
    return this.runtimeConfig.url(`/companies/${encodeURIComponent(companyId)}${suffix}`);
  }

  async listPackages(companyId: string): Promise<readonly ExtensionPackageDto[]> {
    return firstValueFrom(
      this.http.get<readonly ExtensionPackageDto[]>(this.extUrl(companyId, '/packages'), {
        withCredentials: true,
      }),
    );
  }

  async getPackage(companyId: string, packageId: string): Promise<ExtensionPackageDto> {
    return firstValueFrom(
      this.http.get<ExtensionPackageDto>(
        this.extUrl(companyId, `/packages/${encodeURIComponent(packageId)}`),
        { withCredentials: true },
      ),
    );
  }

  async createDraftPackage(
    companyId: string,
    payload: CreateExtensionPackageRequest,
  ): Promise<ExtensionPackageDto> {
    return firstValueFrom(
      this.http.post<ExtensionPackageDto>(this.extUrl(companyId, '/packages'), payload, {
        withCredentials: true,
      }),
    );
  }

  async validatePackage(companyId: string, packageId: string): Promise<ExtensionPackageDto> {
    return firstValueFrom(
      this.http.post<ExtensionPackageDto>(
        this.extUrl(companyId, `/packages/${encodeURIComponent(packageId)}/validate`),
        {},
        { withCredentials: true },
      ),
    );
  }

  async activatePackage(
    companyId: string,
    packageId: string,
    versionNo?: number,
  ): Promise<ExtensionBindingDto> {
    const headers =
      versionNo !== undefined ? new HttpHeaders({ 'If-Match': `"v${versionNo}"` }) : undefined;
    return firstValueFrom(
      this.http.post<ExtensionBindingDto>(
        this.extUrl(companyId, `/packages/${encodeURIComponent(packageId)}/activate`),
        {},
        { headers, withCredentials: true },
      ),
    );
  }

  async suspendPackage(
    companyId: string,
    packageId: string,
    versionNo?: number,
  ): Promise<ExtensionBindingDto> {
    const headers =
      versionNo !== undefined ? new HttpHeaders({ 'If-Match': `"v${versionNo}"` }) : undefined;
    return firstValueFrom(
      this.http.post<ExtensionBindingDto>(
        this.extUrl(companyId, `/packages/${encodeURIComponent(packageId)}/suspend`),
        {},
        { headers, withCredentials: true },
      ),
    );
  }

  async retirePackage(
    companyId: string,
    packageId: string,
    versionNo?: number,
  ): Promise<ExtensionPackageDto> {
    const headers =
      versionNo !== undefined ? new HttpHeaders({ 'If-Match': `"v${versionNo}"` }) : undefined;
    return firstValueFrom(
      this.http.post<ExtensionPackageDto>(
        this.extUrl(companyId, `/packages/${encodeURIComponent(packageId)}/retire`),
        {},
        { headers, withCredentials: true },
      ),
    );
  }

  async listBindings(companyId: string): Promise<readonly ExtensionBindingDto[]> {
    return firstValueFrom(
      this.http.get<readonly ExtensionBindingDto[]>(this.extUrl(companyId, '/bindings'), {
        withCredentials: true,
      }),
    );
  }

  async listCustomFields(
    companyId: string,
    ownerEntityType?: string,
  ): Promise<readonly CustomFieldDefDto[]> {
    let params = new HttpParams();
    if (ownerEntityType) {
      params = params.set('ownerEntityType', ownerEntityType);
    }
    return firstValueFrom(
      this.http.get<readonly CustomFieldDefDto[]>(this.extUrl(companyId, '/custom-fields'), {
        params,
        withCredentials: true,
      }),
    );
  }

  async createCustomField(
    companyId: string,
    payload: UpsertCustomFieldDefRequest,
  ): Promise<CustomFieldDefDto> {
    return firstValueFrom(
      this.http.post<CustomFieldDefDto>(this.extUrl(companyId, '/custom-fields'), payload, {
        withCredentials: true,
      }),
    );
  }

  async updateCustomField(
    companyId: string,
    fieldId: string,
    payload: UpdateCustomFieldDefRequest,
    versionNo?: number,
  ): Promise<CustomFieldDefDto> {
    const headers =
      versionNo !== undefined ? new HttpHeaders({ 'If-Match': `"v${versionNo}"` }) : undefined;
    return firstValueFrom(
      this.http.put<CustomFieldDefDto>(
        this.extUrl(companyId, `/custom-fields/${encodeURIComponent(fieldId)}`),
        payload,
        { headers, withCredentials: true },
      ),
    );
  }

  async deactivateCustomField(companyId: string, fieldId: string): Promise<void> {
    await firstValueFrom(
      this.http.delete<void>(
        this.extUrl(companyId, `/custom-fields/${encodeURIComponent(fieldId)}`),
        { withCredentials: true },
      ),
    );
  }

  async readCustomFieldValues(
    companyId: string,
    entityType: string,
    entityId: string,
    strictPrivateAccess = false,
  ): Promise<readonly CustomFieldValueDto[]> {
    const params = new HttpParams().set('strictPrivateAccess', String(strictPrivateAccess));
    return firstValueFrom(
      this.http.get<readonly CustomFieldValueDto[]>(
        this.extUrl(
          companyId,
          `/custom-fields/values/${encodeURIComponent(entityType)}/${encodeURIComponent(entityId)}`,
        ),
        { params, withCredentials: true },
      ),
    );
  }

  async writeCustomFieldValues(
    companyId: string,
    entityType: string,
    entityId: string,
    payload: UpsertCustomFieldValuesRequest,
  ): Promise<readonly CustomFieldValueDto[]> {
    return firstValueFrom(
      this.http.put<readonly CustomFieldValueDto[]>(
        this.extUrl(
          companyId,
          `/custom-fields/values/${encodeURIComponent(entityType)}/${encodeURIComponent(entityId)}`,
        ),
        payload,
        { withCredentials: true },
      ),
    );
  }

  async evaluatePreview(
    companyId: string,
    payload: EvaluatePreviewRequest,
  ): Promise<EvaluatePreviewResponse> {
    return firstValueFrom(
      this.http.post<EvaluatePreviewResponse>(this.extUrl(companyId, '/evaluate-preview'), payload, {
        withCredentials: true,
      }),
    );
  }

  async listTdlImports(companyId: string): Promise<readonly TdlImportProjectDto[]> {
    return firstValueFrom(
      this.http.get<readonly TdlImportProjectDto[]>(this.extUrl(companyId, '/tdl-imports'), {
        withCredentials: true,
      }),
    );
  }

  async getTdlImport(companyId: string, projectId: string): Promise<TdlImportProjectDto> {
    return firstValueFrom(
      this.http.get<TdlImportProjectDto>(
        this.extUrl(companyId, `/tdl-imports/${encodeURIComponent(projectId)}`),
        { withCredentials: true },
      ),
    );
  }

  async importTdlProject(
    companyId: string,
    payload: ImportTdlProjectRequest,
  ): Promise<TdlImportProjectDto> {
    return firstValueFrom(
      this.http.post<TdlImportProjectDto>(this.extUrl(companyId, '/tdl-imports'), payload, {
        withCredentials: true,
      }),
    );
  }

  async exportTdlParityMatrix(
    companyId: string,
    projectId: string,
    format: 'JSON' | 'CSV',
  ): Promise<Blob> {
    const params = new HttpParams().set('format', format);
    const blob = await firstValueFrom(
      this.http.get(
        this.extUrl(companyId, `/tdl-imports/${encodeURIComponent(projectId)}/export`),
        { params, responseType: 'blob', withCredentials: true },
      ),
    );
    const ext = format === 'JSON' ? 'json' : 'csv';
    this.triggerDownload(blob, `tdl-parity-matrix-${projectId}.${ext}`);
    return blob;
  }

  async downloadTdlParityMatrixPdf(companyId: string, projectId: string): Promise<Blob> {
    const blob = await firstValueFrom(
      this.http.post(
        this.companyUrl(companyId, '/reports/tdl-parity-matrix/pdf'),
        { projectId },
        { responseType: 'blob', withCredentials: true },
      ),
    );
    this.triggerDownload(blob, `tdl-parity-matrix-${projectId}.pdf`);
    return blob;
  }

  downloadPackageJson(fileName: string, definition: unknown): void {
    const blob = new Blob([JSON.stringify(definition, null, 2)], {
      type: 'application/json;charset=utf-8',
    });
    this.triggerDownload(blob, fileName);
  }

  async executeOdbcProjectionQuery(
    companyId: string,
    payload: OdbcProjectionQueryRequest,
  ): Promise<OdbcProjectionQueryResponse> {
    return firstValueFrom(
      this.http.post<OdbcProjectionQueryResponse>(this.extUrl(companyId, '/odbc-query'), payload, {
        withCredentials: true,
      }),
    );
  }

  private triggerDownload(blob: Blob, fileName: string): void {
    if (typeof URL === 'undefined' || typeof URL.createObjectURL !== 'function') {
      return;
    }
    const url = URL.createObjectURL(blob);
    const a = this.document.createElement('a');
    a.href = url;
    a.download = fileName;
    a.click();
    URL.revokeObjectURL(url);
  }
}
