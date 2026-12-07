import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable, finalize } from 'rxjs';
import { TemplatesApi, DocumentTemplate } from './templates.api';
import { OrganizationApi } from '../organization/organization.api';
import { cycleError, downloadBlob } from '../academic/academic.api';
import { TEMPLATE_PRESETS, TemplatePreset } from './template-presets';
import { CertificateAssistantComponent } from './certificate-assistant.component';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { UiIconComponent } from '../../shared/ui-icon.component';

@Component({
  imports: [
    ReactiveFormsModule,
    FormsModule,
    RouterLink,
    UiIconComponent,
    CertificateAssistantComponent,
  ],
  templateUrl: './templates.page.html',
  styleUrl: './templates.page.css',
})
export class TemplatesPage implements OnDestroy {
  readonly editorMode = signal<'LIBRARY' | 'TEXT' | 'WORD' | 'AI'>('LIBRARY');
  search = '';
  statusFilter = 'ACTIVE';
  readonly bodyEditor = viewChild<ElementRef<HTMLTextAreaElement>>('bodyEditor');
  readonly variableLabels: Record<string, string> = {
    studentName: 'Nombre del estudiante',
    institutionName: 'Institución',
    programName: 'Curso o taller',
    documentTitle: 'Título del documento',
    issueDate: 'Fecha de emisión',
    verificationCode: 'Código de verificación',
  };
  label(type: string) {
    return (
      (
        {
          CERTIFICADO: 'Certificado',
          DIPLOMA: 'Diploma',
          RECONOCIMIENTO: 'Reconocimiento',
          CONSTANCIA: 'Constancia',
          TITULO: 'Título',
        } as Record<string, string>
      )[type] ?? type
    );
  }
  visibleModels() {
    const term = this.search.trim().toLocaleLowerCase();
    return this.templates().filter(
      (t) =>
        (this.statusFilter === 'ALL' || (this.statusFilter === 'ACTIVE' ? t.active : !t.active)) &&
        (!term || (t.name + ' ' + this.label(t.credentialType)).toLocaleLowerCase().includes(term)),
    );
  }
  start(mode: 'LIBRARY' | 'TEXT' | 'WORD' | 'AI') {
    if (this.busy() || (mode !== 'LIBRARY' && !this.access.can('TEMPLATE_MANAGE'))) return;
    if (
      mode !== this.editorMode() &&
      (this.form.dirty || !!this.wordFile()) &&
      !window.confirm('Hay cambios sin guardar. ¿Quieres cambiar de opción y descartarlos?')
    )
      return;
    if (mode !== this.editorMode()) {
      this.reset();
      this.editorMode.set(mode);
      this.wordMode.set(mode === 'WORD');
      this.assistantOpen.set(mode === 'AI');
    }
  }
  insertVariable(variable: string) {
    if (!this.variables.includes(variable) || !this.access.can('TEMPLATE_MANAGE') || this.busy())
      return;
    const field = this.bodyEditor()?.nativeElement;
    const control = this.form.controls.bodyText;
    const text = control.value;
    const start = field?.selectionStart ?? text.length;
    const end = field?.selectionEnd ?? start;
    const token = '{{' + variable + '}}';
    control.setValue(text.slice(0, start) + token + text.slice(end));
    control.markAsDirty();
    if (field) {
      field.value = control.value;
      field.focus();
      field.setSelectionRange(start + token.length, start + token.length);
    }
  }
  readonly assistantOpen = signal(false);
  readonly assistantFile = signal<File | null>(null);
  adaptWord() {
    const file = this.wordFile();
    if (!file || this.busy() || !this.access.can('TEMPLATE_MANAGE')) return;
    this.assistantFile.set(file);
    this.editorMode.set('AI');
    this.wordFile.set(null);
    this.form.markAsPristine();
    this.error.set('');
  }
  assistantSaved(model: DocumentTemplate) {
    this.assistantFile.set(null);
    this.templates.update((rows) => [model, ...rows]);
    this.editorMode.set('LIBRARY');
    this.assistantOpen.set(false);
    this.notice.set('Diseño guardado. Ya puedes usarlo en una actividad.');
  }
  private readonly api = inject(TemplatesApi);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('previewDialog');
  private previewUrl: string | null = null;
  private previewBlob: Blob | null = null;
  readonly access = inject(OrganizationApi);
  readonly templates = signal<DocumentTemplate[]>([]);
  readonly previous = signal<string | null>(null);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly previewSource = signal<SafeResourceUrl | null>(null);
  readonly previewTitle = signal('Vista previa PDF');
  readonly presets = TEMPLATE_PRESETS;
  readonly variables = [
    'studentName',
    'institutionName',
    'programName',
    'documentTitle',
    'issueDate',
    'verificationCode',
  ];
  readonly wordVariables = [...this.variables, 'documentType', 'additionalFields', 'qrCode'];
  readonly wordFile = signal<File | null>(null);
  readonly wordMode = signal(false);
  selectWord(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;
    input.value = '';
    if (file && (!file.name.toLowerCase().endsWith('.docx') || file.size > 5 * 1024 * 1024)) {
      this.wordFile.set(null);
      this.error.set('Selecciona un Word .docx de hasta 5 MiB.');
      return;
    }
    this.wordFile.set(file);
    this.wordMode.set(!!file);
    this.error.set('');
    if (file && !this.form.controls.name.value.trim())
      this.form.controls.name.setValue(
        file.name
          .replace(/\.docx$/i, '')
          .slice(0, 140)
          .trim() || 'Modelo Word',
      );
  }
  saveWord() {
    const file = this.wordFile();
    if (
      !file ||
      !this.form.controls.name.valid ||
      this.busy() ||
      !this.access.can('TEMPLATE_MANAGE')
    )
      return;
    this.run(
      this.api.createWord(
        file,
        this.form.getRawValue().name,
        this.form.getRawValue().credentialType,
        this.previous(),
      ),
      () => {
        this.wordFile.set(null);
        this.reset();
        this.notice.set('Modelo Word guardado como nueva versión. Comprueba la vista previa PDF.');
        this.load();
      },
    );
  }
  wordExample() {
    this.run(this.api.wordExample(), (blob) => downloadBlob(blob, 'modelo-certificado.docx'));
  }
  downloadWord(template: DocumentTemplate) {
    this.run(this.api.word(template.id), (blob) =>
      downloadBlob(blob, template.wordFileName ?? 'modelo.docx'),
    );
  }
  readonly form = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(140)]],
    credentialType: ['CERTIFICADO', Validators.required],
    heading: ['Certificado', [Validators.required, Validators.maxLength(180)]],
    bodyText: [
      'Por {{documentTitle}}, correspondiente a {{programName}}.',
      [Validators.required, Validators.maxLength(3000)],
    ],
    orientation: ['LANDSCAPE', Validators.required],
  });
  readonly sample = this.fb.nonNullable.group({
    studentName: [
      'Estudiante de muestra Álvarez',
      [Validators.required, Validators.maxLength(180)],
    ],
    programName: [
      'Programa académico de muestra',
      [Validators.required, Validators.maxLength(180)],
    ],
    documentTitle: [
      'Actividad formativa de muestra',
      [Validators.required, Validators.maxLength(220)],
    ],
  });
  constructor() {
    this.load();
  }
  load() {
    this.loading.set(true);
    this.api
      .list()
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.loading.set(false)),
      )
      .subscribe({
        next: (t) => this.templates.set(t),
        error: (e) => this.error.set(cycleError(e)),
      });
  }
  reset() {
    this.assistantFile.set(null);
    this.editorMode.set('LIBRARY');
    this.assistantOpen.set(false);
    this.wordMode.set(false);
    this.wordFile.set(null);
    this.previous.set(null);
    this.form.reset({
      credentialType: 'CERTIFICADO',
      heading: 'Certificado',
      bodyText: 'Por {{documentTitle}}, correspondiente a {{programName}}.',
      orientation: 'LANDSCAPE',
    });
  }
  choosePreset(preset: TemplatePreset) {
    if (this.busy() || !this.access.can('TEMPLATE_MANAGE')) return;
    if (
      this.form.dirty &&
      !window.confirm('Se reemplazará el borrador actual por el modelo elegido. ¿Continuar?')
    )
      return;
    this.wordMode.set(false);
    this.editorMode.set('TEXT');
    this.wordFile.set(null);
    this.previous.set(null);
    const { name, credentialType, heading, bodyText, orientation } = preset;
    this.form.reset({ name, credentialType, heading, bodyText, orientation });
    this.error.set('');
    this.notice.set(
      'Modelo cargado como borrador editable. Revisa el texto y la muestra PDF antes de guardar.',
    );
  }
  copy(template: DocumentTemplate) {
    if (this.busy() || !this.access.can('TEMPLATE_MANAGE')) return;
    this.editorMode.set(template.format === 'DOCX' ? 'WORD' : 'TEXT');
    this.wordFile.set(null);
    this.wordMode.set(template.format === 'DOCX');
    this.previous.set(template.id);
    this.form.setValue({
      name: template.name,
      credentialType: template.credentialType,
      heading: template.heading,
      bodyText: template.bodyText,
      orientation: template.orientation,
    });
    this.form.markAsDirty();
    this.notice.set(
      template.format === 'DOCX'
        ? 'Selecciona el Word actualizado y usa Guardar modelo Word. La versión anterior se conserva.'
        : 'Se creará una versión nueva. La versión anterior se conserva.',
    );
  }
  save() {
    if (this.wordMode()) return;
    if (this.form.invalid || this.busy() || !this.access.can('TEMPLATE_MANAGE')) return;
    this.run(
      this.api.create({ ...this.form.getRawValue(), previousVersionId: this.previous() }),
      () => {
        this.reset();
        this.notice.set(
          'Versión guardada. Revisa la muestra y solicita la conformidad institucional antes de utilizarla.',
        );
        this.load();
      },
    );
  }
  previewDraft() {
    if (
      this.form.invalid ||
      this.sample.invalid ||
      this.busy() ||
      !this.access.can('TEMPLATE_MANAGE')
    ) {
      this.form.markAllAsTouched();
      this.sample.markAllAsTouched();
      return;
    }
    this.run(
      this.api.previewDraft({
        template: { ...this.form.getRawValue(), previousVersionId: this.previous() },
        ...this.sample.getRawValue(),
      }),
      (pdf) => {
        void this.showPreview(pdf, 'Muestra del borrador — sin guardar');
      },
    );
  }
  preview(template: DocumentTemplate) {
    if (this.busy()) return;
    this.run(this.api.preview(template.id), (pdf) => {
      void this.showPreview(pdf, template.name + ' · v' + template.version);
    });
  }
  private async showPreview(pdf: Blob, title: string) {
    try {
      if (
        pdf.type.split(';')[0] !== 'application/pdf' ||
        (await pdf.slice(0, 5).text()) !== '%PDF-'
      )
        throw new Error('Invalid preview');
      if (this.destroyRef.destroyed) return;
      this.closePreview();
      this.previewBlob = pdf;
      this.previewUrl = URL.createObjectURL(pdf);
      // Only a verified PDF Blob generated by our authenticated preview endpoint is embedded.
      this.previewSource.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.previewUrl));
      this.previewTitle.set(title);
      this.dialog()?.nativeElement.showModal();
    } catch {
      this.error.set(
        'No se pudo abrir la muestra PDF. Intenta generar la vista previa nuevamente.',
      );
    }
  }
  downloadPreview() {
    if (this.previewBlob) downloadBlob(this.previewBlob, 'muestra-sin-validez.pdf');
  }
  closePreview() {
    if (this.dialog()?.nativeElement.open) this.dialog()?.nativeElement.close();
    this.previewSource.set(null);
    this.previewBlob = null;
    if (this.previewUrl) {
      URL.revokeObjectURL(this.previewUrl);
      this.previewUrl = null;
    }
  }
  previewClosed() {
    if (!this.dialog()?.nativeElement.open) this.closePreview();
  }
  toggle(template: DocumentTemplate) {
    if (this.busy() || !this.access.can('TEMPLATE_MANAGE')) return;
    this.run(this.api.activate(template.id, !template.active), () => this.load());
  }
  private run<T>(request: Observable<T>, done: (result: T) => void) {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    request
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: done,
        error: (e) => {
          if (e.error instanceof Blob && e.status === 400) {
            void (e.error as Blob)
              .text()
              .then((text: string) => {
                if (this.destroyRef.destroyed) return;
                try {
                  this.error.set(
                    JSON.parse(text).message ||
                      'Revisa los datos y reduce el texto si no cabe en una página.',
                  );
                } catch {
                  this.error.set('Revisa los datos y reduce el texto si no cabe en una página.');
                }
              })
              .catch(() => {
                if (!this.destroyRef.destroyed)
                  this.error.set(
                    'No se pudo leer la respuesta. Revisa el texto e inténtalo nuevamente.',
                  );
              });
          } else
            this.error.set(
              e.status === 429
                ? 'Generaste varias muestras seguidas. Espera un momento antes de volver a intentarlo.'
                : cycleError(e),
            );
        },
      });
  }
  ngOnDestroy() {
    this.closePreview();
    this.form.reset();
    this.sample.reset();
  }
}
