import { Component, input } from '@angular/core';
import { UiIconComponent } from '../../shared/ui-icon.component';
@Component({
  selector: 'app-certificate-flow-summary',
  imports: [UiIconComponent],
  template: `<aside class="flow-summary" aria-labelledby="flow-summary-heading">
    <p class="org-eyebrow">Tu emisión</p>
    <h2 id="flow-summary-heading">Así va quedando</h2>
    <div class="summary-course">
      <app-ui-icon name="academic" [size]="25" /><strong>{{
        activityName() || 'Nombre de la actividad'
      }}</strong
      ><span
        >{{ activityKind() }}
        @if (period()) {
          · {{ period() }}
        }
      </span>
    </div>
    <dl>
      <div>
        <dt>Documento</dt>
        <dd>{{ documentLabel() }}</dd>
      </div>
      <div>
        <dt>Diseño</dt>
        <dd>{{ modelLabel() }}</dd>
      </div>
      <div>
        <dt>Estudiantes</dt>
        <dd>{{ selected() ? selected() + ' seleccionados' : 'Aún sin seleccionar' }}</dd>
      </div>
    </dl>
    <div class="summary-tip">
      <app-ui-icon name="shield" />
      <p>Siempre podrás revisar el PDF antes de emitirlo.</p>
    </div>
    <p class="mt-4 text-xs leading-6 text-slate-500">
      {{ institution() || 'Tu institución' }} conserva el control de la emisión y la firma de sus
      documentos.
    </p>
  </aside>`,
  styleUrl: './certificate-flow-summary.component.css',
})
export class CertificateFlowSummaryComponent {
  readonly activityName = input('');
  readonly activityKind = input('Curso');
  readonly period = input('');
  readonly documentLabel = input('Certificado');
  readonly modelLabel = input('Diseño institucional');
  readonly selected = input(0);
  readonly institution = input('');
}
