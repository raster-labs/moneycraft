import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  OnInit,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { extractApiErrorMessage } from '../../core/http/problem-details.interceptor';
import { ShortcutCommandRegistry } from '../../core/keyboard/shortcut-command.registry';
import { INDIAN_GST_STATES, validateGstin } from '../../core/validation/gstin-validator';
import { CodeBadgeComponent } from '../../shared/components/code-badge/code-badge.component';
import { GridCellNavDirective } from '../../shared/directives/grid-cell-nav.directive';
import { CompanyContextStore } from '../../state/company-context.store';
import { EditorDraftCoordinatorService } from '../../state/editor-draft-coordinator.service';
import { EditLogModalService } from './edit-log-modal.service';
import {
  GstRegistrationKind,
  GstRegistrationMaster,
  Gstr1Periodicity,
  StatutoryRulePackDto,
  UpsertGstRegistrationRequest,
} from './statutory.models';
import { StatutoryService } from './statutory.service';

@Component({
  selector: 'mc-gst-registration-workbench',
  standalone: true,
  imports: [FormsModule, RouterLink, CodeBadgeComponent, GridCellNavDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="gst-reg-layout">
      <section class="mc-card reg-list-card" aria-label="Multi-GSTIN Registrations">
        <header class="card-header">
          <div>
            <h1>GST Registrations (Multi-GSTIN)</h1>
            <p class="subtitle">
              State-wise regular/SEZ/ISD GSTINs, LUT/Bond validity &amp; e-Invoice / e-Way Bill rules
            </p>
          </div>
          <div class="header-btns">
            <button type="button" class="mc-btn" (click)="loadRulePacks()">
              Rule Packs
            </button>
            <button
              type="button"
              class="mc-btn mc-btn-primary"
              data-testid="new-gst-reg-btn"
              (click)="resetForCreate()"
            >
              + New GSTIN
            </button>
          </div>
        </header>

        @if (rulePacks().length > 0) {
          <div class="rule-pack-banner" data-testid="active-rule-packs">
            <strong>Date-Effective Rule Pack:</strong>
            @for (pack of rulePacks(); track pack.id) {
              <span class="pack-chip">
                <mc-code-badge [code]="pack.packCode" />
                from {{ pack.effectiveFrom }}
                @if (pack.b2clThreshold) {
                  &bull; B2CL Threshold:
                  <span class="mc-amount">&#x20B9; {{ pack.b2clThreshold }}</span>
                }
                @if (pack.gstSlabs && pack.gstSlabs.length > 0) {
                  &bull; Slabs: {{ pack.gstSlabs.join('%, ') }}%
                }
              </span>
            }
          </div>
        }

        @if (loading()) {
          <div class="empty-msg">Loading company GST registrations...</div>
        } @else if (registrations().length === 0) {
          <div class="empty-msg">
            No Multi-GSTIN registrations configured yet. Create your primary state GSTIN on the right.
          </div>
        } @else {
          <table class="mc-table" data-testid="gst-registrations-table">
            <thead>
              <tr>
                <th>State / Registration</th>
                <th>GSTIN</th>
                <th>Type</th>
                <th>GSTR-1</th>
                <th>e-Inv / EWB</th>
                <th>Validity</th>
              </tr>
            </thead>
            <tbody>
              @for (reg of registrations(); track reg.id) {
                <tr
                  class="clickable-row"
                  [class.row-selected]="editingId() === reg.id"
                  (click)="selectForEdit(reg)"
                >
                  <td>
                    <strong>{{ reg.stateCode }}</strong> — {{ reg.stateName || stateNameFor(reg.stateCode) }}
                    @if (reg.registrationName) {
                      <div class="reg-sub">{{ reg.registrationName }}</div>
                    }
                    @if (reg.isPrimary) {
                      <span class="primary-pill">Primary</span>
                    }
                  </td>
                  <td><mc-code-badge [code]="reg.gstin" /></td>
                  <td>{{ reg.registrationType }}</td>
                  <td>{{ reg.gstr1Periodicity }}</td>
                  <td>
                    {{ reg.eInvoiceApplicable ? 'e-Inv' : '—' }} /
                    {{ reg.eWayBillApplicable ? 'EWB' : '—' }}
                  </td>
                  <td>
                    {{ reg.effectiveFrom }}
                    @if (reg.effectiveTo) {
                      to {{ reg.effectiveTo }}
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        }

        <footer class="card-footer">
          <a routerLink="/app/statutory/gstr1" class="mc-btn">GSTR-1</a>
          <a routerLink="/app/statutory/gstr3b" class="mc-btn">GSTR-3B</a>
          <a routerLink="/app/statutory/ims" class="mc-btn">IMS Reconciliation</a>
          <a routerLink="/app/masters" class="mc-btn">Back to Masters</a>
        </footer>
      </section>

      <section class="mc-card reg-form-card" aria-label="GST Registration Editor" mcGridCellNav>
        <header class="card-header">
          <h2>
            {{ editingId() ? 'GST Registration Alteration' : 'GST Registration Creation' }}
          </h2>
          <div class="header-btns">
            @if (editingId()) {
              <button
                type="button"
                class="mc-btn"
                data-testid="gst-reg-edit-log-btn"
                (click)="openEditLog()"
              >
                Edit Log (<span class="mc-key-alt">Q</span>)
              </button>
            }
            <span class="save-hint">Ctrl+A = Accept</span>
          </div>
        </header>

        @if (feedbackMessage(); as msg) {
          <div
            class="feedback-banner"
            [class.feedback-err]="feedbackIsError()"
            data-testid="gst-reg-feedback"
            role="status"
          >
            {{ msg }}
          </div>
        }

        @if (confirmDeleteOpen()) {
          <div class="confirm-bar" data-testid="gst-reg-delete-confirm" role="alertdialog">
            <span>Delete GSTIN <strong>{{ gstin() }}</strong>?</span>
            <div class="header-btns">
              <button
                type="button"
                class="mc-btn mc-btn-danger"
                data-testid="gst-reg-confirm-delete-yes"
                (click)="confirmDelete()"
              >
                Confirm Delete
              </button>
              <button
                type="button"
                class="mc-btn"
                (click)="confirmDeleteOpen.set(false)"
              >
                Cancel
              </button>
            </div>
          </div>
        }

        <form class="reg-form" (ngSubmit)="save()">
          <div class="two-col">
            <div class="form-row">
              <label for="gst-reg-name">Registration Name</label>
              <input
                #regNameInput
                id="gst-reg-name"
                name="registrationName"
                type="text"
                class="mc-input"
                data-mc-grid-cell="true"
                data-testid="gst-reg-name-input"
                [ngModel]="registrationName()"
                (ngModelChange)="registrationName.set($event); markDirty()"
                placeholder="Tamil Nadu Head Office"
              />
            </div>

            <div class="form-row">
              <label for="gst-state">State / UT</label>
              <select
                id="gst-state"
                name="stateCode"
                class="mc-input"
                data-mc-grid-cell="true"
                [ngModel]="stateCode()"
                (ngModelChange)="stateCode.set($event); markDirty()"
              >
                @for (st of states; track st.code) {
                  <option [value]="st.code">{{ st.code }} — {{ st.name }}</option>
                }
              </select>
            </div>
          </div>

          <div class="form-row">
            <label for="gst-number">GSTIN (15-char)</label>
            <input
              id="gst-number"
              name="gstin"
              type="text"
              maxlength="15"
              class="mc-input mc-code"
              data-mc-grid-cell="true"
              data-testid="gstin-input"
              [ngModel]="gstin()"
              (ngModelChange)="onGstinInput($event)"
              placeholder="33AABCM1234F1Z4"
            />
            @if (gstin().trim().length > 0) {
              @if (gstinValidation().valid) {
                <span class="valid-hint">
                  Mod-36 Checksum Valid &bull; PAN:
                  <span class="mc-code">{{ gstinValidation().pan }}</span>
                </span>
              } @else {
                <span class="invalid-hint">{{ gstinValidation().error }}</span>
              }
            }
          </div>

          <div class="two-col">
            <div class="form-row">
              <label for="gst-reg-type">Registration Type</label>
              <select
                id="gst-reg-type"
                name="registrationType"
                class="mc-input"
                data-mc-grid-cell="true"
                [ngModel]="registrationType()"
                (ngModelChange)="registrationType.set($event); markDirty()"
              >
                <option value="REGULAR">Regular</option>
                <option value="COMPOSITION">Composition</option>
                <option value="ISD">Input Service Distributor (ISD)</option>
                <option value="SEZ">SEZ Unit / Developer</option>
              </select>
            </div>

            <div class="form-row">
              <label for="gst-periodicity">GSTR-1 Periodicity</label>
              <select
                id="gst-periodicity"
                name="gstr1Periodicity"
                class="mc-input"
                data-mc-grid-cell="true"
                [ngModel]="gstr1Periodicity()"
                (ngModelChange)="gstr1Periodicity.set($event); markDirty()"
              >
                <option value="MONTHLY">Monthly</option>
                <option value="QUARTERLY">Quarterly (QRMP)</option>
              </select>
            </div>
          </div>

          <div class="two-col">
            <div class="form-row">
              <label for="gst-eff-from">Applicable From</label>
              <input
                id="gst-eff-from"
                name="effectiveFrom"
                type="date"
                class="mc-input"
                data-mc-grid-cell="true"
                [ngModel]="effectiveFrom()"
                (ngModelChange)="effectiveFrom.set($event); markDirty()"
              />
            </div>

            <div class="form-row">
              <label for="gst-eff-to">Effective To (Surrender Date)</label>
              <input
                id="gst-eff-to"
                name="effectiveTo"
                type="date"
                class="mc-input"
                data-mc-grid-cell="true"
                data-testid="gst-eff-to-input"
                [ngModel]="effectiveTo()"
                (ngModelChange)="effectiveTo.set($event); markDirty()"
              />
            </div>
          </div>

          <div class="three-col">
            <div class="form-row">
              <label for="gst-lut">LUT / Bond No. (Exports)</label>
              <input
                id="gst-lut"
                name="lutBondNumber"
                type="text"
                class="mc-input mc-code"
                data-mc-grid-cell="true"
                [ngModel]="lutBondNumber()"
                (ngModelChange)="lutBondNumber.set($event); markDirty()"
                placeholder="AD3304250001234"
              />
            </div>
            <div class="form-row">
              <label for="gst-lut-from">LUT Valid From</label>
              <input
                id="gst-lut-from"
                name="lutValidFrom"
                type="date"
                class="mc-input"
                data-mc-grid-cell="true"
                [ngModel]="lutValidFrom()"
                (ngModelChange)="lutValidFrom.set($event); markDirty()"
              />
            </div>
            <div class="form-row">
              <label for="gst-lut-to">LUT Valid To</label>
              <input
                id="gst-lut-to"
                name="lutValidTo"
                type="date"
                class="mc-input"
                data-mc-grid-cell="true"
                [ngModel]="lutValidTo()"
                (ngModelChange)="lutValidTo.set($event); markDirty()"
              />
            </div>
          </div>

          <div class="two-col">
            <label class="checkbox-row">
              <input
                type="checkbox"
                name="eInvoiceApplicable"
                [ngModel]="eInvoiceApplicable()"
                (ngModelChange)="eInvoiceApplicable.set($event); markDirty()"
              />
              <span>e-Invoice Applicable</span>
            </label>

            <label class="checkbox-row">
              <input
                type="checkbox"
                name="eWayBillApplicable"
                [ngModel]="eWayBillApplicable()"
                (ngModelChange)="eWayBillApplicable.set($event); markDirty()"
              />
              <span>e-Way Bill Applicable</span>
            </label>
          </div>

          <div class="two-col">
            <div class="form-row">
              <label for="gst-einv-from">e-Invoice Applicable From</label>
              <input
                id="gst-einv-from"
                name="eInvoiceEffectiveFrom"
                type="date"
                class="mc-input"
                data-mc-grid-cell="true"
                [disabled]="!eInvoiceApplicable()"
                [ngModel]="eInvoiceEffectiveFrom()"
                (ngModelChange)="eInvoiceEffectiveFrom.set($event); markDirty()"
              />
            </div>

            <div class="form-row">
              <label for="ewb-threshold">e-Way Bill Threshold (&#x20B9;)</label>
              <input
                id="ewb-threshold"
                name="eWayBillThreshold"
                type="text"
                class="mc-input mc-amount"
                data-mc-grid-cell="true"
                [ngModel]="eWayBillThreshold()"
                (ngModelChange)="eWayBillThreshold.set($event); markDirty()"
              />
            </div>
          </div>

          <div class="two-col">
            <div class="form-row">
              <label for="gst-def-hsn">Default HSN / SAC (Tier 6)</label>
              <input
                id="gst-def-hsn"
                name="defaultHsnSacCode"
                type="text"
                class="mc-input mc-code"
                data-mc-grid-cell="true"
                [ngModel]="defaultHsnSacCode()"
                (ngModelChange)="defaultHsnSacCode.set($event); markDirty()"
                placeholder="998314"
              />
            </div>
            <div class="form-row">
              <label for="gst-def-rate">Default GST Rate (%)</label>
              <input
                id="gst-def-rate"
                name="defaultGstRatePct"
                type="text"
                class="mc-input mc-amount"
                data-mc-grid-cell="true"
                [ngModel]="defaultGstRatePct()"
                (ngModelChange)="defaultGstRatePct.set($event); markDirty()"
                placeholder="18.00"
              />
            </div>
          </div>

          <div class="two-col">
            <label class="checkbox-row">
              <input
                type="checkbox"
                name="isPrimary"
                [ngModel]="isPrimary()"
                (ngModelChange)="isPrimary.set($event); markDirty()"
              />
              <span>Primary Company GSTIN</span>
            </label>

            <label class="checkbox-row">
              <input
                type="checkbox"
                name="active"
                [ngModel]="active()"
                (ngModelChange)="active.set($event); markDirty()"
              />
              <span>Active Registration</span>
            </label>
          </div>

          <div class="form-actions">
            <div>
              @if (editingId()) {
                <button
                  type="button"
                  class="mc-btn mc-btn-danger"
                  data-testid="delete-gst-reg-btn"
                  [disabled]="saving() || isPrimary() || companyContext.quarantined()"
                  (click)="requestDelete()"
                >
                  <span class="mc-key-alt">D</span>: Delete
                </button>
              }
            </div>
            <button
              type="submit"
              class="mc-btn mc-btn-primary"
              data-testid="save-gst-reg-btn"
              [disabled]="saving() || companyContext.quarantined()"
            >
              Accept (Ctrl+A)
            </button>
          </div>
        </form>
      </section>
    </div>
  `,
  styles: `
    .gst-reg-layout {
      display: grid;
      grid-template-columns: minmax(0, 1.2fr) minmax(360px, 1fr);
      gap: 1rem;
      align-items: start;
    }

    @media (max-width: 980px) {
      .gst-reg-layout {
        grid-template-columns: 1fr;
      }
    }

    .reg-list-card,
    .reg-form-card {
      overflow: hidden;
    }

    .card-header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      padding: 0.75rem 1rem;
      background: #142f42;
      color: #ffffff;
    }

    .card-header h1,
    .card-header h2 {
      margin: 0;
      font-size: 0.98rem;
      font-weight: 700;
      color: #ffffff;
    }

    .subtitle {
      margin: 0.15rem 0 0;
      font-size: 0.76rem;
      color: #cfe2eb;
      font-weight: 400;
    }

    .header-btns {
      display: flex;
      align-items: center;
      gap: 0.45rem;
    }

    .save-hint {
      font-size: 0.75rem;
      color: #4ce1bd;
      font-weight: 600;
    }

    .rule-pack-banner {
      padding: 0.55rem 1rem;
      background: #eaf7f5;
      border-bottom: 1px solid #cbe4e0;
      font-size: 0.78rem;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.5rem;
      color: #142f42;
    }

    .pack-chip {
      display: inline-flex;
      align-items: center;
      gap: 0.35rem;
    }

    .empty-msg {
      padding: 1.5rem 1rem;
      font-size: 0.85rem;
      color: #4a6270;
      font-weight: 500;
    }

    .clickable-row {
      cursor: pointer;
    }

    .row-selected {
      background: #eaf7f5;
    }

    .reg-sub {
      font-size: 0.72rem;
      color: #4a6270;
    }

    .primary-pill {
      margin-left: 0.4rem;
      padding: 0.08rem 0.4rem;
      border-radius: 999px;
      background: #dff6ef;
      color: #006d68;
      font-size: 0.68rem;
      font-weight: 700;
    }

    .card-footer {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      padding: 0.65rem 1rem;
      background: #f6faf9;
      border-top: 1px solid #d4e2e0;
    }

    .feedback-banner {
      margin: 0.75rem 1rem 0;
      padding: 0.5rem 0.75rem;
      border-radius: 6px;
      background: #ebfbf5;
      border: 1px solid #22b69c;
      color: #006d68;
      font-size: 0.82rem;
      font-weight: 600;
    }

    .feedback-err {
      background: #fdecec;
      border-color: #d64545;
      color: #8f1d1d;
    }

    .confirm-bar {
      margin: 0.75rem 1rem 0;
      padding: 0.5rem 0.75rem;
      border-radius: 6px;
      background: #fff5f5;
      border: 1px solid #d64545;
      display: flex;
      align-items: center;
      justify-content: space-between;
      font-size: 0.82rem;
      font-weight: 600;
      color: #8f1d1d;
    }

    .reg-form {
      padding: 0.9rem 1rem 1.1rem;
      display: flex;
      flex-direction: column;
      gap: 0.7rem;
    }

    .form-row {
      display: flex;
      flex-direction: column;
      gap: 0.25rem;
    }

    .form-row label {
      font-size: 0.76rem;
      font-weight: 600;
      color: #142f42;
    }

    .two-col {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 0.75rem;
    }

    .three-col {
      display: grid;
      grid-template-columns: repeat(3, 1fr);
      gap: 0.6rem;
    }

    .checkbox-row {
      display: flex;
      align-items: center;
      gap: 0.45rem;
      font-size: 0.82rem;
      font-weight: 600;
      color: #142f42;
      cursor: pointer;
    }

    .valid-hint {
      font-size: 0.74rem;
      color: #006d68;
      font-weight: 600;
    }

    .invalid-hint {
      font-size: 0.74rem;
      color: #9e1c1c;
      font-weight: 600;
    }

    .form-actions {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding-top: 0.35rem;
    }
  `,
})
export class GstRegistrationWorkbenchComponent implements OnInit {
  readonly companyContext = inject(CompanyContextStore);
  private readonly statutoryService = inject(StatutoryService);
  private readonly editLogModal = inject(EditLogModalService);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);
  private readonly draftCoordinator = inject(EditorDraftCoordinatorService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly embeddedOverlay = input<boolean>(false);
  private readonly regNameInputRef = viewChild<ElementRef<HTMLInputElement>>('regNameInput');

  readonly states = INDIAN_GST_STATES;

  readonly loading = signal<boolean>(false);
  readonly saving = signal<boolean>(false);
  readonly registrations = signal<readonly GstRegistrationMaster[]>([]);
  readonly rulePacks = signal<readonly StatutoryRulePackDto[]>([]);

  readonly editingId = signal<string | null>(null);
  readonly editingVersionNo = signal<number | undefined>(undefined);
  readonly confirmDeleteOpen = signal<boolean>(false);

  readonly registrationName = signal<string>('');
  readonly stateCode = signal<string>('33');
  readonly gstin = signal<string>('');
  readonly registrationType = signal<GstRegistrationKind>('REGULAR');
  readonly gstr1Periodicity = signal<Gstr1Periodicity>('MONTHLY');
  readonly effectiveFrom = signal<string>('2025-04-01');
  readonly effectiveTo = signal<string>('');
  readonly lutBondNumber = signal<string>('');
  readonly lutValidFrom = signal<string>('');
  readonly lutValidTo = signal<string>('');
  readonly eInvoiceApplicable = signal<boolean>(true);
  readonly eInvoiceEffectiveFrom = signal<string>('');
  readonly eWayBillApplicable = signal<boolean>(true);
  readonly eWayBillThreshold = signal<string>('50000.00');
  readonly defaultHsnSacCode = signal<string>('');
  readonly defaultGstRatePct = signal<string>('');
  readonly isPrimary = signal<boolean>(false);
  readonly active = signal<boolean>(true);

  readonly feedbackMessage = signal<string | null>(null);
  readonly feedbackIsError = signal<boolean>(false);

  readonly gstinValidation = computed(() => validateGstin(this.gstin(), this.stateCode()));

  async ngOnInit(): Promise<void> {
    const scope = this.embeddedOverlay() ? 'MODAL' : 'SCREEN';
    const disposers = [
      this.shortcutRegistry.bindHandler(
        'screen.accept',
        scope,
        () => {
          void this.save();
        },
        () => !this.editLogModal.isOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'register.deleteVoucher',
        scope,
        () => {
          this.requestDelete();
        },
        () => Boolean(this.editingId()) && !this.isPrimary() && !this.editLogModal.isOpen(),
      ),
      this.shortcutRegistry.bindHandler(
        'audit.editLog',
        scope,
        () => {
          this.openEditLog();
        },
        () => Boolean(this.editingId()) && !this.editLogModal.isOpen(),
      ),
      this.draftCoordinator.registerAsyncDraftSaver(async () => {
        await this.save();
        return !this.feedbackIsError();
      }),
    ];

    let initialized = false;
    const qpSub = this.route.queryParamMap.subscribe((qpm) => {
      if (!initialized) return;
      this.applyRouteParams(qpm.get('mode'), qpm.get('id'));
    });

    this.destroyRef.onDestroy(() => {
      qpSub.unsubscribe();
      for (const d of disposers) d();
      this.companyContext.setHasUnsavedDraft(false);
    });

    const active = this.companyContext.activeCompany();
    if (active) {
      this.stateCode.set(active.stateCode || '33');
      this.effectiveFrom.set(active.financialYearFrom || '2025-04-01');
      await this.reloadRegistrations();
    }
    initialized = true;
    const qpm = this.route.snapshot.queryParamMap;
    this.applyRouteParams(qpm.get('mode'), qpm.get('id'));
  }

  private applyRouteParams(mode: string | null, id: string | null): void {
    if (id) {
      const found = this.registrations().find((r) => r.id === id);
      if (found) {
        this.selectForEdit(found);
        return;
      }
    }
    if (mode === 'alter' && this.registrations().length > 0) {
      this.selectForEdit(this.registrations()[0]);
      return;
    }
    this.resetForCreate();
  }

  markDirty(): void {
    this.companyContext.setHasUnsavedDraft(true);
  }

  onGstinInput(raw: string): void {
    const clean = (raw ?? '').toUpperCase();
    this.gstin.set(clean);
    if (clean.length >= 2) {
      const prefix = clean.slice(0, 2);
      if (INDIAN_GST_STATES.some((s) => s.code === prefix)) {
        this.stateCode.set(prefix);
      }
    }
    this.markDirty();
  }

  stateNameFor(code: string): string {
    return INDIAN_GST_STATES.find((s) => s.code === code)?.name ?? code;
  }

  async reloadRegistrations(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    this.loading.set(true);
    try {
      const list = await this.statutoryService.listGstRegistrations(companyId);
      this.registrations.set(list);
    } catch (err: unknown) {
      this.registrations.set([]);
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(
        extractApiErrorMessage(err, 'Unable to load GST registrations.'),
      );
    } finally {
      this.loading.set(false);
    }
  }

  async loadRulePacks(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId) {
      return;
    }
    try {
      const packs = await this.statutoryService.listRulePacks(
        companyId,
        this.companyContext.workingDate(),
      );
      this.rulePacks.set(packs);
    } catch {
      this.rulePacks.set([]);
    }
  }

  resetForCreate(): void {
    const activeCo = this.companyContext.activeCompany();
    this.editingId.set(null);
    this.editingVersionNo.set(undefined);
    this.confirmDeleteOpen.set(false);
    this.registrationName.set('');
    this.stateCode.set(activeCo?.stateCode ?? '33');
    this.gstin.set('');
    this.registrationType.set('REGULAR');
    this.gstr1Periodicity.set('MONTHLY');
    this.effectiveFrom.set(activeCo?.financialYearFrom ?? '2025-04-01');
    this.effectiveTo.set('');
    this.lutBondNumber.set('');
    this.lutValidFrom.set('');
    this.lutValidTo.set('');
    this.eInvoiceApplicable.set(true);
    this.eInvoiceEffectiveFrom.set(activeCo?.financialYearFrom ?? '2025-04-01');
    this.eWayBillApplicable.set(true);
    this.eWayBillThreshold.set('50000.00');
    this.defaultHsnSacCode.set('');
    this.defaultGstRatePct.set('');
    this.isPrimary.set(this.registrations().length === 0);
    this.active.set(true);
    this.feedbackMessage.set(null);
    this.feedbackIsError.set(false);
    this.companyContext.setHasUnsavedDraft(false);
    queueMicrotask(() => {
      this.regNameInputRef()?.nativeElement.focus();
    });
  }

  selectForEdit(reg: GstRegistrationMaster): void {
    this.editingId.set(reg.id);
    this.editingVersionNo.set(reg.versionNo);
    this.confirmDeleteOpen.set(false);
    this.registrationName.set(reg.registrationName ?? '');
    this.stateCode.set(reg.stateCode);
    this.gstin.set(reg.gstin);
    this.registrationType.set(reg.registrationType);
    this.gstr1Periodicity.set(reg.gstr1Periodicity);
    this.effectiveFrom.set(reg.effectiveFrom);
    this.effectiveTo.set(reg.effectiveTo ?? '');
    this.lutBondNumber.set(reg.lutBondNumber ?? '');
    this.lutValidFrom.set(reg.lutValidFrom ?? '');
    this.lutValidTo.set(reg.lutValidTo ?? '');
    this.eInvoiceApplicable.set(reg.eInvoiceApplicable);
    this.eInvoiceEffectiveFrom.set(reg.eInvoiceEffectiveFrom ?? '');
    this.eWayBillApplicable.set(reg.eWayBillApplicable);
    this.eWayBillThreshold.set(reg.eWayBillThreshold ?? '50000.00');
    this.defaultHsnSacCode.set(reg.defaultHsnSacCode ?? '');
    this.defaultGstRatePct.set(reg.defaultGstRatePct ?? '');
    this.isPrimary.set(reg.isPrimary);
    this.active.set(reg.active !== false);
    this.feedbackMessage.set(null);
    this.feedbackIsError.set(false);
    this.companyContext.setHasUnsavedDraft(false);
  }

  openEditLog(): void {
    const id = this.editingId();
    if (!id) return;
    this.editLogModal.open({
      entityType: 'GST_REGISTRATION',
      entityId: id,
      entityLabel: `${this.gstin()} (${this.stateNameFor(this.stateCode())})`,
    });
  }

  requestDelete(): void {
    if (!this.editingId() || this.isPrimary() || this.saving()) return;
    this.confirmDeleteOpen.set(true);
  }

  async confirmDelete(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    const id = this.editingId();
    if (!companyId || !id || this.saving()) return;
    this.confirmDeleteOpen.set(false);
    this.saving.set(true);
    try {
      await this.statutoryService.deleteGstRegistration(companyId, id, this.editingVersionNo());
      this.registrations.update((list) => list.filter((r) => r.id !== id));
      this.resetForCreate();
      this.feedbackIsError.set(false);
      this.feedbackMessage.set('Deleted GST registration.');
    } catch (err: unknown) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(
        extractApiErrorMessage(err, 'Unable to delete GST registration.'),
      );
    } finally {
      this.saving.set(false);
    }
  }

  async save(): Promise<void> {
    const companyId = this.companyContext.activeCompany()?.id;
    if (!companyId || this.saving()) {
      return;
    }

    const validation = this.gstinValidation();
    if (!validation.valid) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(validation.error ?? 'Enter a valid 15-character GSTIN.');
      return;
    }

    const effFrom = this.effectiveFrom().trim();
    const effTo = this.effectiveTo().trim();
    if (effTo && effFrom && effTo < effFrom) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set('Effective To date cannot be earlier than Applicable From date.');
      return;
    }

    const stateName = this.stateNameFor(this.stateCode());
    const payload: UpsertGstRegistrationRequest = {
      registrationName: this.registrationName().trim() || `${stateName} Registration`,
      gstin: validation.normalized,
      stateCode: this.stateCode(),
      stateName,
      registrationType: this.registrationType(),
      effectiveFrom: effFrom,
      effectiveTo: effTo || null,
      gstr1Periodicity: this.gstr1Periodicity(),
      lutBondNumber: this.lutBondNumber().trim() || null,
      lutValidFrom: this.lutValidFrom().trim() || null,
      lutValidTo: this.lutValidTo().trim() || null,
      eInvoiceApplicable: this.eInvoiceApplicable(),
      eInvoiceEffectiveFrom: this.eInvoiceApplicable()
        ? this.eInvoiceEffectiveFrom().trim() || effFrom
        : null,
      eWayBillApplicable: this.eWayBillApplicable(),
      eWayBillThreshold: this.eWayBillThreshold().trim() || '50000.00',
      defaultHsnSacCode: this.defaultHsnSacCode().trim() || null,
      defaultGstRatePct: this.defaultGstRatePct().trim() || null,
      isPrimary: this.isPrimary(),
      active: this.active(),
      versionNo: this.editingVersionNo(),
    };

    this.saving.set(true);
    try {
      const id = this.editingId();
      if (id) {
        const updated = await this.statutoryService.updateGstRegistration(
          companyId,
          id,
          payload,
          this.editingVersionNo(),
        );
        this.registrations.update((list) => list.map((r) => (r.id === id ? updated : r)));
        this.selectForEdit(updated);
        this.feedbackIsError.set(false);
        this.feedbackMessage.set(`Updated GSTIN ${updated.gstin}.`);
      } else {
        const created = await this.statutoryService.createGstRegistration(companyId, payload);
        this.registrations.update((list) => [...list, created]);
        this.selectForEdit(created);
        this.feedbackIsError.set(false);
        this.feedbackMessage.set(`Registered GSTIN ${created.gstin}.`);
      }
      this.companyContext.setHasUnsavedDraft(false);
    } catch (err: unknown) {
      this.feedbackIsError.set(true);
      this.feedbackMessage.set(
        extractApiErrorMessage(err, 'Failed to save GST registration.'),
      );
    } finally {
      this.saving.set(false);
    }
  }
}
