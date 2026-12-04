import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { ApiService } from '../../core/api.service';
import { Credential } from '../../core/models';
import { OrganizationApi } from '../organization/organization.api';
import { cycleError, downloadBlob } from '../academic/academic.api';

@Component({
  selector: 'app-finished-certificates',
  templateUrl: './finished-certificates.component.html',
})
export class FinishedCertificatesComponent implements OnDestroy {
  readonly documents = input.required<Credential[]>();
  readonly updated = output<Credential>();
  readonly access = inject(OrganizationApi);
  private readonly api = inject(ApiService);
  private readonly destroy = inject(DestroyRef);
  private readonly sanitizer = inject(DomSanitizer);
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
    if (!file || this.busy() || !this.access.can('CREDENTIAL_CREATE')) return;
    this.clearError(c.id);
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
    if (!file || this.busy() || !this.access.can('CREDENTIAL_CREATE')) return;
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
        finalize(() => this.busy.set('')),
      )
      .subscribe({
        next: (response) => {
          if (response.body) void this.show(c, response.body);
          else this.fail(c.id, 'El archivo no está disponible.');
        },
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
