import { Component, inject, input, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { finalize, forkJoin } from 'rxjs';
import { Credential } from '../../core/models';
import { OrganizationApi } from '../organization/organization.api';
import { cycleError, downloadBlob } from '../academic/academic.api';

interface Status {
  blockchain: boolean;
  ipfs: boolean;
  portable: boolean;
  institutionalSource: boolean;
  redis: boolean;
  statisticalAnalysis: boolean;
}
interface Evidence {
  anchor: { state: string; transactionHash: string | null; chainId: number | null };
  archive: { archived: boolean };
}
interface Assessment {
  alerts: { code: string; detail: string }[];
  statisticalModelState: string;
}

@Component({
  selector: 'app-credential-evidence',
  template: ` <div class="mt-4 border-t border-slate-100 pt-4">
    <button
      type="button"
      class="text-sm font-semibold text-blue-700"
      [attr.aria-expanded]="opened()"
      (click)="toggle()"
    >
      {{ opened() ? 'Cerrar evidencias' : 'Evidencias y formato portable' }}
    </button>
    @if (opened()) {
      <div class="mt-3 space-y-3 text-sm">
        @if (busy()) {
          <p role="status">Comprobando…</p>
        }
        @if (error()) {
          <p role="alert" class="text-red-700">{{ error() }}</p>
        }
        @if (status(); as config) {
          <p>
            <b>Anclaje blockchain:</b> {{ anchorLabel() }}. El anclaje acredita integridad; la
            vigencia se consulta en el registro.
          </p>
          @if (evidence()?.anchor?.transactionHash; as tx) {
            <p class="break-all text-xs text-slate-600">
              Transacción: {{ tx }} · cadena {{ evidence()?.anchor?.chainId }}
            </p>
          }
          <p>
            <b>Archivo IPFS:</b>
            {{
              evidence()?.archive?.archived
                ? 'PDF cifrado archivado'
                : config.ipfs
                  ? 'Disponible, todavía sin archivar'
                  : 'Sin configurar'
            }}.
          </p>
          <div class="flex flex-wrap gap-2">
            @if (credential().status === 'ISSUED' && config.portable) {
              <button
                type="button"
                class="org-secondary"
                [disabled]="busy()"
                (click)="download('portable')"
              >
                Descargar credencial portable
              </button>
            }
            @if (
              credential().status === 'ISSUED' &&
              config.blockchain &&
              (evidence()?.anchor?.state === 'NOT_REQUESTED' ||
                evidence()?.anchor?.state === 'FAILED') &&
              access.can('CREDENTIAL_ISSUE')
            ) {
              <button
                type="button"
                class="org-secondary"
                [disabled]="busy()"
                (click)="command('anchor')"
              >
                {{
                  evidence()?.anchor?.state === 'FAILED'
                    ? 'Reintentar anclaje'
                    : 'Solicitar anclaje'
                }}
              </button>
            }
            @if (
              credential().status !== 'DRAFT' &&
              config.ipfs &&
              !evidence()?.archive?.archived &&
              access.can('CREDENTIAL_CREATE')
            ) {
              <button
                type="button"
                class="org-secondary"
                [disabled]="busy()"
                (click)="command('archive')"
              >
                Archivar PDF cifrado
              </button>
            }
            @if (evidence()?.archive?.archived && config.ipfs) {
              <button
                type="button"
                class="org-secondary"
                [disabled]="busy()"
                (click)="download('archive')"
              >
                Recuperar archivo
              </button>
            }
            @if (access.can('CREDENTIAL_CREATE')) {
              <button type="button" class="org-secondary" [disabled]="busy()" (click)="check()">
                Comprobar expediente
              </button>
            }
            <button type="button" class="org-secondary" [disabled]="busy()" (click)="load()">
              Actualizar evidencias
            </button>
          </div>
          @if (!config.portable) {
            <p class="text-xs text-slate-500">
              El formato portable requiere configurar su firma. El PDF y el QR siguen disponibles.
            </p>
          }
        }
        @if (assessment(); as result) {
          <div role="status" class="rounded-xl bg-slate-50 p-4">
            <b>Comprobación académica</b>
            @for (alert of result.alerts; track alert.code) {
              <p class="mt-2">{{ alert.detail }}</p>
            }
            @if (!result.alerts.length) {
              <p class="mt-2">Sin alertas en los datos disponibles.</p>
            }
            <p class="mt-2 text-xs text-slate-600">
              Comprobación de reglas sobre el expediente. No acredita ausencia de fraude ni
              reemplaza la revisión humana. Los calendarios y prerrequisitos no registrados no se
              evalúan.
            </p>
            <p class="mt-2 text-xs">
              Modelo estadístico:
              {{
                result.statisticalModelState === 'MODEL_AVAILABLE'
                  ? 'Disponible para revisión asistida'
                  : 'Sin validación operativa'
              }}.
            </p>
          </div>
        }
      </div>
    }
  </div>`,
})
export class CredentialEvidenceComponent {
  readonly credential = input.required<Credential>();
  readonly access = inject(OrganizationApi);
  private readonly http = inject(HttpClient);
  readonly opened = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly status = signal<Status | null>(null);
  readonly evidence = signal<Evidence | null>(null);
  readonly assessment = signal<Assessment | null>(null);
  toggle() {
    this.opened.update((v) => !v);
    if (this.opened()) this.load();
  }
  anchorLabel() {
    const state = this.evidence()?.anchor.state;
    return (
      (
        {
          CONFIRMED: 'Confirmado en la cadena configurada',
          PENDING: 'En espera de confirmación',
          FAILED: 'No confirmado; requiere revisión',
          NOT_REQUESTED: 'Todavía sin solicitar',
          NOT_CONFIGURED: 'Sin configurar',
        } as Record<string, string>
      )[state ?? ''] ?? 'Sin comprobar'
    );
  }
  load() {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    forkJoin({
      status: this.http.get<Status>('/api/integrations/status'),
      evidence: this.http.get<Evidence>(`/api/credentials/${this.credential().id}/evidence`),
    })
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: (r) => {
          this.status.set(r.status);
          this.evidence.set(r.evidence);
        },
        error: (e) => this.error.set(cycleError(e)),
      });
  }
  command(action: 'anchor' | 'archive') {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.http
      .post<Evidence['anchor'] | Evidence['archive']>(
        `/api/credentials/${this.credential().id}/${action}`,
        {},
      )
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: (result) =>
          this.evidence.update((previous) =>
            previous
              ? {
                  ...previous,
                  ...(action === 'anchor'
                    ? { anchor: result as Evidence['anchor'] }
                    : { archive: result as Evidence['archive'] }),
                }
              : previous,
          ),
        error: (e) => this.error.set(cycleError(e)),
      });
  }
  download(action: 'portable' | 'archive') {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.http
      .get(`/api/credentials/${this.credential().id}/${action}`, { responseType: 'blob' })
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: (blob) =>
          downloadBlob(blob, action === 'portable' ? 'credencial.vc.jwt' : 'certificado.pdf'),
        error: (e) => this.error.set(cycleError(e)),
      });
  }
  check() {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.http
      .post<Assessment>(`/api/credentials/${this.credential().id}/academic-check`, {
        recordedOn: null,
        calendarStart: null,
        calendarEnd: null,
        requiredPrerequisites: [],
        completedPrerequisites: [],
      })
      .pipe(finalize(() => this.busy.set(false)))
      .subscribe({
        next: (r) => this.assessment.set(r),
        error: (e) => this.error.set(cycleError(e)),
      });
  }
}
