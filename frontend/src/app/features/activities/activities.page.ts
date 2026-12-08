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
import {
  Observable,
  finalize,
  forkJoin,
  of,
  from,
  concatMap,
  switchMap,
  catchError,
  toArray,
} from 'rxjs';
import { ActivitiesApi, Activity, ActivityDocument, ExtraField } from './activities.api';
import { ExtraFieldsComponent } from './extra-fields.component';
import { ApiService } from '../../core/api.service';
import { Student, Credential } from '../../core/models';
import { FinishedCertificatesComponent } from './finished-certificates.component';
import { OrganizationApi } from '../organization/organization.api';
import { UiIconComponent } from '../../shared/ui-icon.component';
import { CertificateDesignPickerComponent } from './certificate-design-picker.component';
import { cycleError, downloadBlob } from '../academic/academic.api';

@Component({
  imports: [
    FormsModule,
    RouterLink,
    ExtraFieldsComponent,
    FinishedCertificatesComponent,
    UiIconComponent,
    CertificateDesignPickerComponent,
  ],
  templateUrl: './activities.page.html',
  styleUrl: './activities.page.css',
})
export class ActivitiesPage implements OnDestroy {
  readonly kinds = [
    'Curso',
    'Taller',
    'Capacitación',
    'Seminario',
    'Conferencia',
    'Congreso',
    'Jornada académica',
    'Diplomado',
    'Webinar',
    'Otro',
  ];
  modelLabel() {
    return this.deliveryMode() === 'ATTACHED'
      ? 'PDF por estudiante'
      : 'Certificado genérico institucional';
  }
  documentLabel() {
    return this.types.find((t) => t.id === this.credentialType)?.label ?? 'Certificado';
  }
  canPrepare() {
    return !!this.title.trim() && !!this.current() && this.selected().length > 0;
  }
  backToStudents() {
    if (!this.busy() && this.step() === 3) this.step.set(2);
  }
  readonly access = inject(OrganizationApi);
  private readonly api = inject(ActivitiesApi);
  private readonly core = inject(ApiService);
  private readonly destroy = inject(DestroyRef);
  private readonly sanitizer = inject(DomSanitizer);
  readonly dialog = viewChild<ElementRef<HTMLDialogElement>>('previewDialog');
  readonly source = signal<SafeResourceUrl | null>(null);
  private url: string | null = null;
  private blob: Blob | null = null;
  readonly activities = signal<Activity[]>([]);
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
    if (this.busy() || this.step() === 5) return;
    this.deliveryMode.set(mode);
    if (mode === 'ATTACHED') {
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
  search = '';
  code = '';
  page = 0;
  total = 0;
  private createKey = crypto.randomUUID();
  private draftKey = crypto.randomUUID();
  private draftPayload = '';
  constructor() {
    this.load();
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
    this.search = '';
    this.code = '';
    this.deliveryMode.set('GENERATED');
    this.preparedDocuments.set([]);
    this.current.set(null);
    this.name = '';
    this.kind = 'Curso';
    this.period = '';
    this.title = '';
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
        this.title = this.title.trim() || a.name;
        this.step.set(this.access.can('CREDENTIAL_CREATE') ? 2 : 4);
      },
    );
  }
  open(a: Activity) {
    this.search = '';
    this.code = '';
    this.notice.set('');
    this.run(
      forkJoin({
        detail: this.api.detail(a.id),
        participants: this.access.can('STUDENT_VIEW') ? this.api.participants(a.id) : of([]),
      }),
      ({ detail: r, participants: rows }) => {
        this.current.set(r.activity);
        this.credentialType = r.document.credentialType;
        this.title = r.document.title;
        this.common.set(r.document.commonFields);
        this.deliveryMode.set(r.document.deliveryMode ?? 'GENERATED');
        this.preparedDocuments.set([]);
        this.selected.set(rows.map((p) => p.studentId));
        this.individual.set(
          this.deliveryMode() === 'GENERATED'
            ? Object.fromEntries(rows.map((p) => [p.studentId, p.fields]))
            : {},
        );
        this.step.set(this.access.can('CREDENTIAL_CREATE') ? 2 : 4);
      },
    );
  }

  document(): ActivityDocument {
    return {
      deliveryMode: this.deliveryMode(),
      credentialType: this.credentialType,
      title: this.title.trim(),
      templateVersionId: null,
      commonFields: this.deliveryMode() === 'GENERATED' ? this.common() : [],
    };
  }
  filtered() {
    const term = this.search.trim().toLocaleLowerCase();
    return this.students().filter(
      (s) => !term || (s.fullName + ' ' + s.documentNumber).toLocaleLowerCase().includes(term),
    );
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
    const a = this.current();
    if (!a || !this.selected().length || this.busy() || !this.access.can('STUDENT_VIEW')) return;
    this.run(this.api.registerParticipants(a.id, this.selected()), () => this.step.set(3));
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
    if (!a || this.busy() || !this.canPrepare()) return;
    const body = {
      ...this.document(),
      recipients: this.selected().map((studentId) => ({
        studentId,
        fields: this.deliveryMode() === 'GENERATED' ? (this.individual()[studentId] ?? []) : [],
      })),
    };
    const payload = JSON.stringify({ activityId: a.id, ...body });
    if (this.draftPayload !== payload) {
      this.draftKey = crypto.randomUUID();
      this.draftPayload = payload;
    }
    let failed = 0;
    let throttled = false;
    const mode = this.deliveryMode();
    const request = this.api.prepare(a.id, { ...body, operationKey: this.draftKey }).pipe(
      switchMap((rows) => {
        if (mode === 'ATTACHED') return of(rows);
        return from(rows).pipe(
          concatMap((c) => {
            if (c.documentHash) return of(c);
            if (throttled) {
              failed++;
              return of(c);
            }
            return this.core.generateCredentialDocument(c.id).pipe(
              catchError((error) => {
                if (error.status === 429) throttled = true;
                failed++;
                return of(c);
              }),
            );
          }),
          toArray(),
        );
      }),
    );
    this.run(request, (rows) => {
      this.preparedDocuments.set(rows);
      this.notice.set(
        this.deliveryMode() === 'ATTACHED'
          ? 'Destinatarios preparados. Adjunta el PDF terminado de cada estudiante.'
          : rows.length +
              ' documentos preparados. Revisa y emite los certificados.' +
              (failed
                ? ' ' + failed + ' PDF no pudieron generarse; puedes reintentarlos individualmente.'
                : ''),
      );
      this.step.set(5);
    });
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
