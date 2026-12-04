import { Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { UiIconComponent } from '../../shared/ui-icon.component';
import { DocumentTemplate } from '../templates/templates.api';
export type CertificateMethod = 'SAVED' | 'WORD' | 'AI' | 'PDF';
export interface CertificateMethodChoice {
  id: CertificateMethod;
  icon: string;
  title: string;
  description: string;
}
@Component({
  selector: 'app-certificate-design-picker',
  imports: [UiIconComponent, RouterLink],
  templateUrl: './certificate-design-picker.component.html',
  styleUrl: './certificate-design-picker.component.css',
})
export class CertificateDesignPickerComponent {
  readonly value = input<CertificateMethod>('SAVED');
  readonly choices = input<readonly CertificateMethodChoice[]>([]);
  readonly models = input<DocumentTemplate[]>([]);
  readonly selectedId = input('');
  readonly documentLabel = input('Certificado');
  readonly canManage = input(false);
  readonly methodChanged = output<CertificateMethod>();
  readonly modelChanged = output<string>();
}
