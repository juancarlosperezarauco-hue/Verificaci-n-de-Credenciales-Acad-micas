import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  OnChanges,
  SimpleChanges,
  PendingTasks,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { DocumentTemplate } from './templates.api';
import { cycleError, downloadBlob } from '../academic/academic.api';

export interface AssistantDraft {
  sourceId: string | null;
  brandFingerprint: string;
  credentialType: string;
  name: string;
  heading: string;
  bodyText: string;
  orientation: 'LANDSCAPE' | 'PORTRAIT';
  font: 'SERIF' | 'SANS';
}

@Component({
  selector: 'app-certificate-assistant',
  imports: [FormsModule],
  templateUrl: './certificate-assistant.component.html',
})
export class CertificateAssistantComponent implements OnDestroy, OnChanges {
  readonly templates = input.required<DocumentTemplate[]>();
  readonly initialType = input('CERTIFICADO');
  readonly typeLocked = input(false);
  readonly saved = output<DocumentTemplate>();
  private readonly http = inject(HttpClient);
  private readonly destroy = inject(DestroyRef);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly pending = inject(PendingTasks);
  private readonly base = '/api/institution/templates/assistant';
  readonly configured = signal<boolean | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly proposal = signal<AssistantDraft | null>(null);
  readonly previewSource = signal<SafeResourceUrl | null>(null);
  readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('assistantPreview');
  private url: string | null = null;
  private blob: Blob | null = null;
  private reviewed = '';
  sourceId = '';
  credentialType = 'CERTIFICADO';
  instructions =
    'Diseño claro y formal con la identidad visual de mi institución, para reconocer la participación en una actividad.';
  constructor() {
    this.http
      .get<{ configured: boolean }>(this.base + '/status')
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (r) => this.configured.set(r.configured),
        error: () => this.configured.set(false),
      });
  }
  ngOnChanges(changes: SimpleChanges) {
    if (changes['initialType']) {
      this.credentialType = this.initialType();
      this.sourceId = '';
      this.contextChanged();
    }
  }
  contextChanged() {
    this.proposal.set(null);
    this.reviewed = '';
    this.notice.set('');
  }
  sourceChanged() {
    const model = this.templates().find((t) => t.id === this.sourceId);
    if (model) this.credentialType = model.credentialType;
    this.contextChanged();
  }
  suggest() {
    if (this.busy() || !this.configured() || this.instructions.trim().length < 5) return;
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    this.reviewed = '';
    this.proposal.set(null);
    this.http
      .post<AssistantDraft>(this.base + '/suggest', {
        sourceId: this.sourceId || null,
        credentialType: this.credentialType,
        instructions: this.instructions.trim(),
      })
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: (r) => this.proposal.set(r),
        error: (e) => this.error.set(cycleError(e)),
      });
  }
  edit(field: keyof AssistantDraft, value: string) {
    this.proposal.update((p) => (p ? { ...p, [field]: value } : null));
    this.reviewed = '';
  }
  canSave() {
    return !!this.proposal() && this.reviewed === JSON.stringify(this.proposal()) && !this.busy();
  }
  preview() {
    const p = this.proposal();
    if (!p || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.reviewed = '';
    this.http
      .post(this.base + '/preview', p, { responseType: 'blob' })
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: (blob) => {
          void this.pending.run(() => this.show(blob, JSON.stringify(p)));
        },
        error: (e) => this.handleError(e),
      });
  }
  private async show(blob: Blob, reviewed: string) {
    try {
      if (
        blob.type.split(';')[0] !== 'application/pdf' ||
        (await blob.slice(0, 5).text()) !== '%PDF-'
      ) {
        this.error.set('No se recibió una muestra PDF válida.');
        return;
      }
      if (this.destroy.destroyed) return;
      this.close();
      this.blob = blob;
      this.url = URL.createObjectURL(blob);
      this.previewSource.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.url));
      this.reviewed = reviewed;
      this.dialog()?.nativeElement.showModal();
    } catch {
      this.reviewed = '';
      this.error.set('No se pudo abrir la muestra PDF. Inténtalo nuevamente.');
      this.close();
    }
  }
  save() {
    const p = this.proposal();
    if (!p || !this.canSave()) return;
    this.busy.set(true);
    this.error.set('');
    this.http
      .post<DocumentTemplate>(this.base + '/save', p)
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: (result) => {
          this.saved.emit(result);
          this.proposal.set(null);
          this.reviewed = '';
          this.notice.set(
            'Modelo Word guardado como nueva versión. Ya puedes seleccionarlo para generar certificados.',
          );
        },
        error: (e) => this.handleError(e),
      });
  }
  private handleError(e: HttpErrorResponse) {
    if (e.error instanceof Blob)
      void e.error.text().then((text: string) => {
        if (this.destroy.destroyed) return;
        try {
          this.error.set(JSON.parse(text).message ?? 'No se pudo preparar la muestra.');
        } catch {
          this.error.set('No se pudo preparar la muestra.');
        }
      });
    else this.error.set(cycleError(e));
  }
  close() {
    if (this.dialog()?.nativeElement.open) this.dialog()?.nativeElement.close();
    this.previewSource.set(null);
    this.blob = null;
    if (this.url) URL.revokeObjectURL(this.url);
    this.url = null;
  }
  previewClosed() {
    if (!this.dialog()?.nativeElement.open) this.close();
  }
  download() {
    if (this.blob) downloadBlob(this.blob, 'muestra-ia-sin-validez.pdf');
  }
  ngOnDestroy() {
    this.close();
  }
}
