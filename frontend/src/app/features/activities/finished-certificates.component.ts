import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  PendingTasks,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, from, switchMap, throwError, Observable } from 'rxjs';
import { RouterLink } from '@angular/router';
import { UiIconComponent } from '../../shared/ui-icon.component';
import { ApiService } from '../../core/api.service';
import { Credential } from '../../core/models';
import { OrganizationApi } from '../organization/organization.api';
import { cycleError, downloadBlob } from '../academic/academic.api';
import { DocumentTemplate } from '../templates/templates.api';
import { CredentialEvidenceComponent } from '../credentials/credential-evidence.component';

@Component({
  selector: 'app-finished-certificates',
  imports: [RouterLink, UiIconComponent, CredentialEvidenceComponent],
  templateUrl: './finished-certificates.component.html',
})
export class FinishedCertificatesComponent implements OnDestroy {
  readonly documents = input.required<Credential[]>();
  readonly mode = input<'GENERATED' | 'ATTACHED' | 'AUTO'>('ATTACHED');
  readonly models = input<DocumentTemplate[]>([]);
  readonly showTitle = input(true);
  readonly showGuide = input(true);
  readonly qrRequested = output<Credential>();
  readonly revokeRequested = output<Credential>();
  readonly selectedModels: Partial<Record<string, string>> = {};
  isAttached(c: Credential) {
    return this.mode() === 'ATTACHED' || c.deliveryMode === 'ATTACHED';
  }
  readonly updated = output<Credential>();
  readonly access = inject(OrganizationApi);
  private readonly api = inject(ApiService);
  private readonly destroy = inject(DestroyRef);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly pending = inject(PendingTasks);
  readonly viewed = signal<Partial<Record<string, string>>>({});
  readonly reviewed = signal<Partial<Record<string, string>>>({});
  private readonly issueKeys = new Map<string, string>();
  issued() {
    return this.documents().filter((c) => c.status === 'ISSUED').length;
  }
  wasViewed(c: Credential) {
    return !!c.documentHash && this.viewed()[c.id] === c.documentHash;
  }
  isReviewed(c: Credential) {
    return !!c.documentHash && this.reviewed()[c.id] === c.documentHash;
  }
  confirmReview(c: Credential, event: Event) {
    if (this.wasViewed(c))
      this.reviewed.update((values) => ({
        ...values,
        [c.id]: (event.target as HTMLInputElement).checked ? c.documentHash : undefined,
      }));
  }
  generate(c: Credential) {
    if (
      this.isAttached(c) ||
      c.status !== 'DRAFT' ||
      !this.access.can('CREDENTIAL_CREATE') ||
      this.busy()
    )
      return;
    if (
      c.documentHash &&
      (this.mode() !== 'AUTO' ||
        !window.confirm('El PDF actual y su firma serán reemplazados. ¿Continuar?'))
    )
      return;
    this.change(
      c,
      this.api.generateCredentialDocument(c.id, this.selectedModels[c.id] || undefined),
    );
  }
  sign(c: Credential) {
    if (
      c.status !== 'DRAFT' ||
      !c.documentHash ||
      c.signedAt ||
      !this.access.can('CREDENTIAL_SIGN') ||
      this.busy()
    )
      return;
    if (
      window.confirm(
        'Se firmará el PDF de ' +
          c.holderName +
          ' con la firma configurada de la institución. ¿Continuar?',
      )
    )
      this.change(c, this.api.signCredential(c.id));
  }
  issue(c: Credential) {
    if (
      this.busy() ||
      c.status !== 'DRAFT' ||
      !this.isReviewed(c) ||
      !this.access.can('CREDENTIAL_ISSUE')
    )
      return;
    const key = this.issueKeys.get(c.id) ?? crypto.randomUUID();
    this.issueKeys.set(c.id, key);
    this.change(c, this.api.issueCredential(c.id, key));
  }
  private change(c: Credential, request: Observable<Credential>) {
    this.clearError(c.id);
    this.busy.set(c.id);
    request
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set('')),
      )
      .subscribe({
        next: (updated) => {
          if (updated.documentHash !== c.documentHash || updated.status !== 'DRAFT') {
            this.viewed.update((v) => ({ ...v, [c.id]: undefined }));
            this.reviewed.update((v) => ({ ...v, [c.id]: undefined }));
          }
          this.updated.emit(updated);
        },
        error: (e) => this.fail(c.id, cycleError(e)),
      });
  }
  readonly busy = signal('');
  readonly errors = signal<Partial<Record<string, string>>>({});
  private readonly retryFiles = new Map<string, File>();
  readonly previewDialog = viewChild<ElementRef<HTMLDialogElement>>('previewDialog');
  readonly previewSource = signal<SafeResourceUrl | null>(null);
  readonly previewName = signal('');
  private previewUrl: string | null = null;
  private previewBlob: Blob | null = null;
  private previewFileName = 'certificado.pdf';
  completed() {
    return this.documents().filter((c) => !!c.documentHash).length;
  }
  canRetry(id: string) {
    return this.retryFiles.has(id);
  }
  selectFile(c: Credential, event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (
      !file ||
      this.busy() ||
      (this.mode() !== 'AUTO' && !this.isAttached(c)) ||
      c.status !== 'DRAFT' ||
      !this.access.can('CREDENTIAL_CREATE')
    )
      return;
    this.clearError(c.id);
    this.retryFiles.delete(c.id);
    if (
      !file.name.toLowerCase().endsWith('.pdf') ||
      file.size < 8 ||
      file.size > 10 * 1024 * 1024
    ) {
      this.fail(c.id, 'Selecciona un PDF de hasta 10 MiB.');
      return;
    }
    if (
      c.documentHash &&
      !window.confirm(
        'Se reemplazará el PDF y su firma actual del borrador de ' + c.holderName + '. ¿Continuar?',
      )
    )
      return;
    this.retryFiles.set(c.id, file);
    this.retry(c);
  }
  retry(c: Credential) {
    const file = this.retryFiles.get(c.id);
    if (
      !file ||
      this.busy() ||
      (this.mode() !== 'AUTO' && !this.isAttached(c)) ||
      c.status !== 'DRAFT' ||
      !this.access.can('CREDENTIAL_CREATE')
    )
      return;
    this.clearError(c.id);
    this.busy.set(c.id);
    this.api
      .uploadDocument(c.id, file)
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set('')),
      )
      .subscribe({
        next: (updated) => {
          this.retryFiles.delete(c.id);
          if (updated.documentHash !== c.documentHash) {
            this.viewed.update((v) => ({ ...v, [c.id]: undefined }));
            this.reviewed.update((v) => ({ ...v, [c.id]: undefined }));
          }
          this.updated.emit(updated);
        },
        error: (e) => this.fail(c.id, cycleError(e)),
      });
  }
  preview(c: Credential) {
    if (this.busy() || !c.documentHash || !this.access.can('CREDENTIAL_VIEW')) return;
    this.busy.set(c.id);
    this.clearError(c.id);
    this.api
      .downloadCredentialDocument(c.id)
      .pipe(
        takeUntilDestroyed(this.destroy),
        switchMap((response) => {
          if (!response.body) return throwError(() => new Error('No PDF'));
          const done = this.pending.add();
          return from(this.show(c, response.body).finally(done));
        }),
        finalize(() => this.busy.set('')),
      )
      .subscribe({
        error: () => this.fail(c.id, 'No se pudo abrir el PDF guardado. Inténtalo nuevamente.'),
      });
  }
  private async show(c: Credential, pdf: Blob) {
    try {
      if (
        pdf.type.split(';')[0] !== 'application/pdf' ||
        (await pdf.slice(0, 5).text()) !== '%PDF-'
      )
        throw new Error('Not a PDF');
      if (this.destroy.destroyed) return;
      this.closePreview();
      this.previewBlob = pdf;
      this.previewFileName = c.documentName ?? 'certificado.pdf';
      this.previewUrl = URL.createObjectURL(pdf);
      this.previewSource.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.previewUrl));
      this.previewName.set(c.holderName);
      this.previewDialog()?.nativeElement.showModal();
      if (c.documentHash) this.viewed.update((v) => ({ ...v, [c.id]: c.documentHash }));
    } catch {
      this.fail(c.id, 'No se pudo abrir el PDF. Puedes revisarlo desde Documentos.');
    }
  }
  closePreview() {
    if (this.previewDialog()?.nativeElement.open) this.previewDialog()?.nativeElement.close();
    this.previewSource.set(null);
    this.previewBlob = null;
    if (this.previewUrl) URL.revokeObjectURL(this.previewUrl);
    this.previewUrl = null;
  }
  previewClosed() {
    if (!this.previewDialog()?.nativeElement.open) this.closePreview();
  }
  downloadPreview() {
    if (this.previewBlob) downloadBlob(this.previewBlob, this.previewFileName);
  }
  private clearError(id: string) {
    this.errors.update((rows) => ({ ...rows, [id]: undefined }));
  }
  private fail(id: string, message: string) {
    this.errors.update((rows) => ({ ...rows, [id]: message }));
  }
  ngOnDestroy() {
    this.closePreview();
    this.retryFiles.clear();
  }
}
