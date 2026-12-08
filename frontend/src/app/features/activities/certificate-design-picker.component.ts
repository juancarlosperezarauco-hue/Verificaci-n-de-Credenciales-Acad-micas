import { Component, input, output } from '@angular/core';
import { UiIconComponent } from '../../shared/ui-icon.component';
export type CertificateMethod = 'GENERATED' | 'ATTACHED';
@Component({
  selector: 'app-certificate-design-picker',
  imports: [UiIconComponent],
  templateUrl: './certificate-design-picker.component.html',
  styleUrl: './certificate-design-picker.component.css',
})
export class CertificateDesignPickerComponent {
  readonly value = input<CertificateMethod>('GENERATED');
  readonly disabled = input(false);
  readonly methodChanged = output<CertificateMethod>();
  readonly choices = [
    {
      id: 'GENERATED',
      icon: 'document',
      title: 'Generar certificado automáticamente',
      description:
        'La aplicación completa un formato genérico con el nombre del estudiante, la actividad y los datos institucionales.',
    },
    {
      id: 'ATTACHED',
      icon: 'folder',
      title: 'Adjuntar certificado por estudiante',
      description: 'Carga manualmente el PDF terminado de cada estudiante antes de emitirlo.',
    },
  ] as const;
}
