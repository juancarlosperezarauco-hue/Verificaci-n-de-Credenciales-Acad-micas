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
import { finalize, Observable } from 'rxjs';
import { DocumentTemplate } from './templates.api';
import { cycleError, downloadBlob } from '../academic/academic.api';
import {
  WordImportPanelComponent,
  WordInspection,
  WordSelection,
} from './word-import-panel.component';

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
interface ImportedProposal {
  draft: AssistantDraft;
  sourceHash: string;
  selection: WordSelection;
  preserveFormat: boolean;
}

@Component({
  selector: 'app-certificate-assistant',
  imports: [FormsModule, WordImportPanelComponent],
  templateUrl: './certificate-assistant.component.html',
})
export class CertificateAssistantComponent implements OnDestroy, OnChanges {
  readonly templates = input.required<DocumentTemplate[]>();
  readonly initialType = input('CERTIFICADO');
  readonly typeLocked = input(false);
  readonly initialWord = input<File | null>(null);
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
  readonly wordFile = signal<File | null>(null);
  readonly inspection = signal<WordInspection | null>(null);
  readonly selection = signal<WordSelection>({
    heading: null,
    body: null,
    studentName: null,
    institutionName: null,
    issueDate: null,
  });
  readonly preserveFormat = signal(true);
  readonly useSelectedText = signal(false);
  private imported: ImportedProposal | null = null;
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
    if (changes['initialWord'] && this.initialWord()) {
      this.sourceId = '__WORD_UPLOAD__';
      this.selectWord(this.initialWord()!);
    }
  }
  contextChanged() {
    this.proposal.set(null);
    this.reviewed = '';
    this.notice.set('');
    this.imported = null;
    this.close();
  }
  sourceChanged() {
    const model = this.templates().find((t) => t.id === this.sourceId);
    if (model) this.credentialType = model.credentialType;
    this.contextChanged();
  }
  usesUpload() {
    return this.sourceId === '__WORD_UPLOAD__';
  }
  changeSelection(value: WordSelection) {
    this.selection.set(value);
    this.contextChanged();
  }
  changePreservation(value: boolean) {
    this.preserveFormat.set(value);
    this.contextChanged();
  }
  changeTextSharing(value: boolean) {
    this.useSelectedText.set(value);
    this.contextChanged();
  }
  canSuggest() {
    const selected = this.selection();
    const values = Object.values(selected).filter((v) => v !== null);
    return (
      !this.busy() &&
      !!this.configured() &&
      this.instructions.trim().length >= 5 &&
      (!this.usesUpload() ||
        (!!this.wordFile() &&
          !!this.inspection() &&
          selected.heading !== null &&
          selected.body !== null &&
          selected.studentName !== null &&
          new Set(values).size === values.length))
    );
  }
  selectWord(file: File) {
    if (this.busy()) return;
    this.contextChanged();
    this.error.set('');
    this.wordFile.set(null);
    this.inspection.set(null);
    this.selection.set({
      heading: null,
      body: null,
      studentName: null,
      institutionName: null,
      issueDate: null,
    });
    if (!file.name.toLowerCase().endsWith('.docx') || file.size > 5 * 1024 * 1024) {
      this.error.set('Selecciona un Word .docx de hasta 5 MiB.');
      return;
    }
    this.wordFile.set(file);
    this.preserveFormat.set(true);
    this.useSelectedText.set(false);
    this.busy.set(true);
    const body = new FormData();
    body.append('file', file);
    this.http
      .post<WordInspection>(this.base + '/word/inspect', body)
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: (r) => {
          this.inspection.set(r);
          const find = (pattern: RegExp) =>
            r.paragraphs.find((p) => pattern.test(p.text))?.index ?? null;
          const heading = find(
            /^\s*(?:\{\{documentType}}|certificado|diploma|reconocimiento|constancia|título)\s*$/i,
          );
          const studentName = find(/\{\{studentName}}|nombre del estudiante/i);
          const institutionName = find(/\{\{institutionName}}/);
          const issueDate = find(/\{\{issueDate}}/);
          const body =
            find(/\{\{programName}}/) ??
            r.paragraphs
              .filter((p) => ![heading, studentName, institutionName, issueDate].includes(p.index))
              .sort((a, b) => b.text.length - a.text.length)[0]?.index ??
            null;
          this.selection.set({ heading, body, studentName, institutionName, issueDate });
        },
        error: (e) => this.handleError(e),
      });
  }
  private importedBody(request: unknown) {
    const body = new FormData();
    body.append('file', this.wordFile()!);
    body.append('request', new Blob([JSON.stringify(request)], { type: 'application/json' }));
    return body;
  }
  private reviewPayload() {
    return this.imported ? { ...this.imported, draft: this.proposal() } : this.proposal();
  }
  suggest() {
    if (!this.canSuggest()) return;
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    this.reviewed = '';
    this.proposal.set(null);
    this.imported = null;
    const request: Observable<ImportedProposal | AssistantDraft> = this.usesUpload()
      ? this.http.post<ImportedProposal>(
          this.base + '/word/suggest',
          this.importedBody({
            credentialType: this.credentialType,
            instructions: this.instructions.trim(),
            selection: this.selection(),
            preserveFormat: this.preserveFormat(),
            useSelectedText: this.useSelectedText(),
          }),
        )
      : this.http.post<AssistantDraft>(this.base + '/suggest', {
          sourceId: this.sourceId || null,
          credentialType: this.credentialType,
          instructions: this.instructions.trim(),
        });
    request
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: (r) => {
          if ('draft' in r) {
            this.imported = r;
            this.proposal.set(r.draft);
          } else this.proposal.set(r);
        },
        error: (e) => this.error.set(cycleError(e)),
      });
  }
  edit(field: keyof AssistantDraft, value: string) {
    this.proposal.update((p) => (p ? { ...p, [field]: value } : null));
    this.reviewed = '';
  }
  canSave() {
    return (
      !!this.proposal() &&
      this.proposalValid() &&
      this.reviewed === JSON.stringify(this.reviewPayload()) &&
      !this.busy()
    );
  }
  proposalValid() {
    const p = this.proposal();
    return !!p && !!p.name.trim() && !!p.heading.trim() && p.bodyText.includes('{{programName}}');
  }
  restoreProgramMarker() {
    const p = this.proposal();
    if (p && !p.bodyText.includes('{{programName}}'))
      this.edit('bodyText', p.bodyText.trim() + ' {{programName}}');
  }
  preview() {
    const p = this.proposal();
    if (!p || this.busy() || !this.proposalValid()) return;
    this.busy.set(true);
    this.error.set('');
    this.reviewed = '';
    const payload = this.reviewPayload();
    this.http
      .post(
        this.base + (this.imported ? '/word/preview' : '/preview'),
        this.imported ? this.importedBody(payload) : payload,
        { responseType: 'blob' },
      )
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: (blob) => {
          void this.pending.run(() => this.show(blob, JSON.stringify(payload)));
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
      .post<DocumentTemplate>(
        this.base + (this.imported ? '/word/save' : '/save'),
        this.imported ? this.importedBody(this.reviewPayload()) : p,
      )
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: (result) => {
          this.saved.emit(result);
          this.proposal.set(null);
          this.imported = null;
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
    this.wordFile.set(null);
    this.inspection.set(null);
  }
}
