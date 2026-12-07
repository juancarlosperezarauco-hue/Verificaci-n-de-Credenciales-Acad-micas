import {
  Component,
  DestroyRef,
  ElementRef,
  OnDestroy,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, finalize } from 'rxjs';
import { ActivitiesApi, Activity, ActivityDocument, ExtraField } from './activities.api';
import { ExtraFieldsComponent } from './extra-fields.component';
import { ApiService } from '../../core/api.service';
import { Student, Credential } from '../../core/models';
import { FinishedCertificatesComponent } from './finished-certificates.component';
import { OrganizationApi } from '../organization/organization.api';
import { DocumentTemplate, TemplatesApi } from '../templates/templates.api';
import { CertificateAssistantComponent } from '../templates/certificate-assistant.component';
import { UiIconComponent } from '../../shared/ui-icon.component';
import { BrandingService } from '../../core/branding.service';
import { CertificateDesignPickerComponent } from './certificate-design-picker.component';
import { CertificateFlowSummaryComponent } from './certificate-flow-summary.component';
import { cycleError, downloadBlob } from '../academic/academic.api';

@Component({
  imports: [
    FormsModule,
    RouterLink,
    ExtraFieldsComponent,
    FinishedCertificatesComponent,
    CertificateAssistantComponent,
    UiIconComponent,
    CertificateDesignPickerComponent,
    CertificateFlowSummaryComponent,
  ],
  templateUrl: './activities.page.html',
  styleUrl: './activities.page.css',
})
export class ActivitiesPage implements OnDestroy {
  readonly branding = inject(BrandingService);
  readonly designMethod = signal<'SAVED' | 'WORD' | 'AI' | 'PDF'>('SAVED');
  readonly furthestStep = signal(1);
  readonly steps = ['Actividad', 'Certificado', 'Estudiantes', 'Revisión', 'Preparar y emitir'];
  readonly methods = [
    {
      id: 'SAVED',
      icon: 'palette',
      title: 'Usar un diseño',
      description: 'El diseño institucional o uno que ya guardaste.',
    },
    {
      id: 'WORD',
      icon: 'document',
      title: 'Subir un Word',
      description: 'Tu propio diseño, para completar por estudiante.',
    },
    {
      id: 'AI',
      icon: 'refresh',
      title: 'Crear con IA',
      description: 'Pide una propuesta y ajústala antes de usarla.',
    },
    {
      id: 'PDF',
      icon: 'folder',
      title: 'Adjuntar PDF terminado',
      description: 'Un certificado ya completado para cada persona.',
    },
  ] as const;
  availableMethods() {
    return this.methods.filter(
      (m) =>
        (m.id !== 'AI' && m.id !== 'WORD') ||
        (this.access.can('TEMPLATE_MANAGE') &&
          (m.id !== 'WORD' || this.access.can('TEMPLATE_VIEW'))),
    );
  }
  chooseDesign(method: 'SAVED' | 'WORD' | 'AI' | 'PDF') {
    if (!this.availableMethods().some((m) => m.id === method)) return;
    this.assistantFile.set(null);
    this.changeDeliveryMode(method === 'PDF' ? 'ATTACHED' : 'GENERATED');
    this.designMethod.set(method);
    this.assistantOpen.set(method === 'AI');
    if (method === 'WORD') this.templateVersionId = '';
  }
  documentLabel() {
    return this.types.find((t) => t.id === this.credentialType)?.label ?? 'Certificado';
  }
  modelLabel() {
    return this.deliveryMode() === 'ATTACHED'
      ? 'PDF por estudiante'
      : (this.templates().find((t) => t.id === this.templateVersionId)?.name ??
          'Diseño institucional');
  }
  canContinueDesign() {
    return (
      !!this.title.trim() &&
      (!['WORD', 'AI'].includes(this.designMethod()) || !!this.templateVersionId)
    );
  }
  go(target: number) {
    if (
      !this.busy() &&
      this.current() &&
      target >= 2 &&
      target <= 4 &&
      target <= this.furthestStep() &&
      this.step() !== 5 &&
      this.access.can('CREDENTIAL_CREATE')
    )
      this.step.set(target);
  }
  readonly assistantOpen = signal(false);
  readonly assistantFile = signal<File | null>(null);
  readonly lastWordFile = signal<File | null>(null);
  adaptSelectedWord() {
    const file = this.lastWordFile();
    if (!file || this.busy()) return;
    this.chooseDesign('AI');
    this.assistantFile.set(file);
    this.error.set('');
  }
  assistantSaved(model: DocumentTemplate) {
    this.assistantFile.set(null);
    this.lastWordFile.set(null);
    this.templates.update((rows) => [model, ...rows]);
    this.templateVersionId = model.id;
    this.credentialType = model.credentialType;
    this.designMethod.set('SAVED');
    this.assistantOpen.set(false);
    this.notice.set('Modelo asistido seleccionado. Continúa con los destinatarios.');
  }
  readonly access = inject(OrganizationApi);
  private readonly api = inject(ActivitiesApi);
  private readonly core = inject(ApiService);
  private readonly models = inject(TemplatesApi);
  private readonly destroy = inject(DestroyRef);
  private readonly sanitizer = inject(DomSanitizer);
  readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('previewDialog');
  readonly source = signal<SafeResourceUrl | null>(null);
  private url: string | null = null;
  private blob: Blob | null = null;
  readonly activities = signal<Activity[]>([]);
  readonly templates = signal<DocumentTemplate[]>([]);
  readonly students = signal<Student[]>([]);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly step = signal(0);
  readonly current = signal<Activity | null>(null);
  readonly selected = signal<string[]>([]);
  readonly common = signal<ExtraField[]>([]);
  readonly individual = signal<Partial<Record<string, ExtraField[]>>>({});
  readonly deliveryMode = signal<'GENERATED' | 'ATTACHED'>('GENERATED');
  readonly preparedDocuments = signal<Credential[]>([]);
  allAttached() {
    return (
      this.preparedDocuments().length > 0 && this.preparedDocuments().every((c) => !!c.documentHash)
    );
  }
  replacePrepared(updated: Credential) {
    this.preparedDocuments.update((rows) => rows.map((c) => (c.id === updated.id ? updated : c)));
  }
  changeDeliveryMode(mode: 'GENERATED' | 'ATTACHED') {
    this.deliveryMode.set(mode);
    if (mode === 'ATTACHED') {
      this.designMethod.set('PDF');
      this.assistantOpen.set(false);
    } else if (this.designMethod() === 'PDF') this.designMethod.set('SAVED');
    if (mode === 'ATTACHED') {
      this.templateVersionId = '';
      this.common.set([]);
      this.individual.set({});
    }
  }
  readonly types = [
    { id: 'CERTIFICADO', label: 'Certificado' },
    { id: 'DIPLOMA', label: 'Diploma' },
    { id: 'RECONOCIMIENTO', label: 'Reconocimiento' },
    { id: 'CONSTANCIA', label: 'Constancia' },
    { id: 'TITULO', label: 'Título' },
  ];
  name = '';
  kind = 'Curso';
  period = '';
  credentialType = 'CERTIFICADO';
  title = '';
  templateVersionId = '';
  search = '';
  code = '';
  page = 0;
  total = 0;
  private createKey = crypto.randomUUID();
  private draftKey = crypto.randomUUID();
  private draftPayload = '';
  constructor() {
    this.load();
    if (this.access.can('TEMPLATE_VIEW'))
      this.models.list().subscribe({
        next: (r) => this.templates.set(r),
        error: (e) => this.error.set(cycleError(e)),
      });
    if (this.access.can('STUDENT_VIEW')) this.refreshStudents();
  }
  load() {
    if (
      !['ACADEMIC_VIEW', 'ACADEMIC_MANAGE', 'CREDENTIAL_VIEW', 'CREDENTIAL_CREATE'].some((p) =>
        this.access.can(p),
      )
    )
      return;
    this.run(this.api.list(this.page), (r) => {
      this.activities.set(r.items);
      this.total = r.total;
    });
  }
  refreshStudents() {
    this.core
      .listStudents()
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe({
        next: (r) => this.students.set(r),
        error: (e) => this.error.set(cycleError(e)),
      });
  }
  newActivity() {
    this.assistantFile.set(null);
    this.lastWordFile.set(null);
    this.search = '';
    this.code = '';
    this.designMethod.set('SAVED');
    this.assistantOpen.set(false);
    this.furthestStep.set(1);
    this.deliveryMode.set('GENERATED');
    this.preparedDocuments.set([]);
    this.current.set(null);
    this.name = '';
    this.kind = 'Curso';
    this.period = '';
    this.title = '';
    this.templateVersionId = '';
    this.credentialType = 'CERTIFICADO';
    this.common.set([]);
    this.individual.set({});
    this.selected.set([]);
    this.createKey = crypto.randomUUID();
    this.step.set(1);
    this.notice.set('');
    this.error.set('');
  }
  create() {
    if (!this.name.trim() || this.busy()) return;
    this.run(
      this.api.create({
        operationKey: this.createKey,
        name: this.name.trim(),
        kind: this.kind,
        period: this.period.trim(),
      }),
      (a) => {
        this.current.set(a);
        this.title = a.name;
        this.step.set(this.access.can('CREDENTIAL_CREATE') ? 2 : 4);
        this.furthestStep.set(this.step());
      },
    );
  }
  open(a: Activity) {
    this.assistantFile.set(null);
    this.lastWordFile.set(null);
    this.search = '';
    this.code = '';
    this.notice.set('');
    this.run(this.api.detail(a.id), (r) => {
      this.current.set(r.activity);
      this.credentialType = r.document.credentialType;
      this.title = r.document.title;
      this.templateVersionId = r.document.templateVersionId ?? '';
      this.common.set(r.document.commonFields);
      this.deliveryMode.set(r.document.deliveryMode ?? 'GENERATED');
      this.designMethod.set(this.deliveryMode() === 'ATTACHED' ? 'PDF' : 'SAVED');
      this.assistantOpen.set(false);
      this.furthestStep.set(2);
      this.preparedDocuments.set([]);
      this.selected.set([]);
      this.individual.set({});
      this.step.set(this.access.can('CREDENTIAL_CREATE') ? 2 : 4);
      if (this.access.can('STUDENT_VIEW'))
        this.api
          .participants(a.id)
          .pipe(takeUntilDestroyed(this.destroy))
          .subscribe({
            next: (rows) => {
              if (this.deliveryMode() === 'GENERATED')
                this.individual.set(Object.fromEntries(rows.map((p) => [p.studentId, p.fields])));
            },
            error: (e) => this.error.set(cycleError(e)),
          });
    });
  }
  document(): ActivityDocument {
    return {
      deliveryMode: this.deliveryMode(),
      credentialType: this.credentialType,
      title: this.title.trim(),
      templateVersionId: this.templateVersionId || null,
      commonFields: this.common(),
    };
  }
  filtered() {
    const term = this.search.trim().toLocaleLowerCase();
    return this.students().filter(
      (s) => !term || (s.fullName + ' ' + s.documentNumber).toLocaleLowerCase().includes(term),
    );
  }
  availableModels() {
    return this.templates().filter((t) => t.active && t.credentialType === this.credentialType);
  }
  toggle(id: string) {
    this.selected.update((ids) =>
      ids.includes(id) ? ids.filter((v) => v !== id) : ids.length < 100 ? [...ids, id] : ids,
    );
  }
  selectFiltered() {
    this.selected.update((ids) =>
      [...new Set([...ids, ...this.filtered().map((s) => s.id)])].slice(0, 100),
    );
  }
  setFields(id: string, fields: ExtraField[]) {
    this.individual.update((values) => ({ ...values, [id]: fields }));
  }
  chosenStudents() {
    return this.students().filter((s) => this.selected().includes(s.id));
  }
  redeem() {
    if (!this.code.trim() || this.busy()) return;
    this.run(this.core.redeemStudent(this.code.trim()), (s) => {
      this.students.update((rows) => [s, ...rows.filter((r) => r.id !== s.id)]);
      if (!this.selected().includes(s.id)) this.toggle(s.id);
      this.code = '';
      this.notice.set('Estudiante vinculado y seleccionado.');
    });
  }
  next() {
    if (!this.canContinueDesign() || this.busy()) return;
    this.furthestStep.update((v) => Math.max(v, 3));
    this.step.set(3);
  }
  review() {
    if (this.selected().length && !this.busy()) {
      this.furthestStep.set(4);
      this.step.set(4);
    }
  }
  preview(student: Student) {
    const a = this.current();
    if (!a) return;
    this.run(
      this.api.preview(a.id, {
        ...this.document(),
        studentId: student.id,
        fields: this.individual()[student.id] ?? [],
      }),
      (pdf) => {
        void this.show(pdf);
      },
    );
  }
  private async show(pdf: Blob) {
    if ((await pdf.slice(0, 5).text()) !== '%PDF-') {
      this.error.set('La respuesta no es un PDF válido.');
      return;
    }
    if (this.destroy.destroyed) return;
    this.close();
    this.blob = pdf;
    this.url = URL.createObjectURL(pdf);
    this.source.set(this.sanitizer.bypassSecurityTrustResourceUrl(this.url));
    this.dialog()?.nativeElement.showModal();
  }
  close() {
    this.dialog()?.nativeElement.close();
    this.source.set(null);
    this.blob = null;
    if (this.url) URL.revokeObjectURL(this.url);
    this.url = null;
  }
  download() {
    if (this.blob) downloadBlob(this.blob, 'muestra-sin-validez.pdf');
  }
  prepare() {
    const a = this.current();
    if (!a || this.busy() || !this.selected().length) return;
    const body = {
      ...this.document(),
      recipients: this.selected().map((studentId) => ({
        studentId,
        fields: this.individual()[studentId] ?? [],
      })),
    };
    const payload = JSON.stringify({ activityId: a.id, ...body });
    if (this.draftPayload !== payload) {
      this.draftKey = crypto.randomUUID();
      this.draftPayload = payload;
    }
    this.run(this.api.prepare(a.id, { ...body, operationKey: this.draftKey }), (rows) => {
      this.preparedDocuments.set(rows);
      this.notice.set(
        this.deliveryMode() === 'ATTACHED'
          ? 'Destinatarios preparados. Adjunta el PDF terminado de cada estudiante.'
          : rows.length +
              ' borradores preparados. Genera, revisa y emite los PDF en esta pantalla.',
      );
      this.step.set(5);
      this.furthestStep.set(5);
    });
  }
  upload(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) return;
    this.lastWordFile.set(null);
    if (!file.name.toLowerCase().endsWith('.docx') || file.size > 5 * 1024 * 1024) {
      this.error.set('Selecciona un archivo .docx de hasta 5 MiB.');
      return;
    }
    this.lastWordFile.set(file);
    this.run(
      this.models.createWord(
        file,
        file.name
          .replace(/\.docx$/i, '')
          .slice(0, 140)
          .trim() || 'Modelo Word',
        this.credentialType,
        null,
      ),
      (model) => {
        this.templates.update((rows) => [model, ...rows]);
        this.templateVersionId = model.id;
        this.notice.set('Modelo Word cargado. Revisa su PDF antes de emitir.');
      },
    );
  }
  example() {
    this.run(this.models.wordExample(), (blob) => downloadBlob(blob, 'modelo-certificado.docx'));
  }
  backToList() {
    this.step.set(0);
    this.load();
  }
  private run<T>(request: Observable<T>, done: (value: T) => void) {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    request
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: done,
        error: (e) => {
          if (e.error instanceof Blob) {
            void e.error.text().then((text: string) => {
              if (this.destroy.destroyed) return;
              try {
                this.error.set(JSON.parse(text).message ?? 'No se pudo generar la muestra.');
              } catch {
                this.error.set(cycleError(e));
              }
            });
          } else this.error.set(cycleError(e));
        },
      });
  }
  ngOnDestroy() {
    this.close();
  }
}
