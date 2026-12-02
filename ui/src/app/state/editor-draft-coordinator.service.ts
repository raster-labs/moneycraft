import { Injectable, inject } from '@angular/core';
import { ShortcutCommandRegistry } from '../core/keyboard/shortcut-command.registry';
import { CompanyContextStore } from './company-context.store';

export type DirtyGuardPromptHandler = (onProceed: () => void) => void;
export type DraftSaveIntent = 'SAVE_DRAFT' | 'POST' | 'APPROVE';
export type AsyncDraftSaver = (intent?: DraftSaveIntent) => Promise<boolean>;
export type ActiveReportRefresher = () => void | Promise<void>;

/**
 * Coordinates dirty-editor navigation guards (`Ctrl+G`, `F3`, `Ctrl+F3`, cross-company `SmartFind`,
 * `CompanyHub` Shut), async confirmed draft saving (`editor.dirty` `Save draft` awaiting HTTP outcome),
 * and real report/workspace refresh hooks (`commands.menu` `report.refresh`).
 */
@Injectable({ providedIn: 'root' })
export class EditorDraftCoordinatorService {
  private readonly companyContext = inject(CompanyContextStore);
  private readonly shortcutRegistry = inject(ShortcutCommandRegistry);

  private dirtyGuardPromptHandler: DirtyGuardPromptHandler | null = null;
  private readonly draftSavers: AsyncDraftSaver[] = [];
  private readonly reportRefreshers: ActiveReportRefresher[] = [];

  registerDirtyGuardPrompt(handler: DirtyGuardPromptHandler): () => void {
    this.dirtyGuardPromptHandler = handler;
    return () => {
      if (this.dirtyGuardPromptHandler === handler) {
        this.dirtyGuardPromptHandler = null;
      }
    };
  }

  /**
   * Registers an async draft saver for the currently active editor (e.g. `VoucherGridComponent`).
   * The latest registered saver wins (supporting nested overlay editors).
   */
  registerAsyncDraftSaver(saver: AsyncDraftSaver): () => void {
    this.draftSavers.push(saver);
    return () => {
      const idx = this.draftSavers.lastIndexOf(saver);
      if (idx >= 0) {
        this.draftSavers.splice(idx, 1);
      }
    };
  }

  /**
   * Registers a real reload callback for the currently active report/register screen.
   */
  registerReportRefresher(refresher: ActiveReportRefresher): () => void {
    this.reportRefreshers.push(refresher);
    return () => {
      const idx = this.reportRefreshers.lastIndexOf(refresher);
      if (idx >= 0) {
        this.reportRefreshers.splice(idx, 1);
      }
    };
  }

  hasActiveDraftSaver(): boolean {
    return this.draftSavers.length > 0;
  }

  hasActiveReportRefresher(): boolean {
    return this.reportRefreshers.length > 0;
  }

  hasDirtyGuardPromptHandler(): boolean {
    return this.dirtyGuardPromptHandler !== null;
  }

  /**
   * Executes `onProceed` immediately if the active editor has no unsaved draft;
   * otherwise invokes the registered 3-way `editor.dirty` modal prompt so no edits are silently lost.
   * Returns `true` if navigation proceeded immediately, `false` if deferred/blocked by dirty guard.
   */
  requestGuardedNavigation(onProceed: () => void): boolean {
    if (!this.companyContext.hasUnsavedDraft()) {
      onProceed();
      return true;
    }
    if (this.dirtyGuardPromptHandler) {
      this.dirtyGuardPromptHandler(onProceed);
    }
    return false;
  }

  /**
   * Awaits confirmation of the active editor's async draft-save HTTP call.
   * Resolves `true` ONLY when save succeeded and `hasUnsavedDraft()` is cleared.
   */
  async saveActiveDraft(intent: DraftSaveIntent = 'SAVE_DRAFT'): Promise<boolean> {
    if (this.draftSavers.length > 0) {
      const activeSaver = this.draftSavers[this.draftSavers.length - 1];
      try {
        const ok = await activeSaver(intent);
        return ok && !this.companyContext.hasUnsavedDraft();
      } catch {
        return false;
      }
    }

    const handled = this.shortcutRegistry.triggerCommand('screen.accept');
    return handled && !this.companyContext.hasUnsavedDraft();
  }

  /**
   * Invokes the active report/register screen's real data reload callback.
   * Returns `true` if a live refresher was invoked.
   */
  async refreshActiveReport(): Promise<boolean> {
    if (this.reportRefreshers.length > 0) {
      const refresher = this.reportRefreshers[this.reportRefreshers.length - 1];
      await refresher();
      return true;
    }
    return false;
  }
}
