import { Component, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ExtraField } from './activities.api';
@Component({
  selector: 'app-extra-fields',
  imports: [FormsModule],
  template: ` <div class="space-y-3">
    @for (field of fields(); track $index; let i = $index) {
      <div class="grid gap-2 sm:grid-cols-[1fr_2fr_auto]">
        <label class="org-label"
          >Etiqueta<input
            class="org-input"
            maxlength="50"
            [ngModel]="field.label"
            (ngModelChange)="change(i, 'label', $event)"
            [ngModelOptions]="{ standalone: true }"
            placeholder="Ej. Duración"
        /></label>
        <label class="org-label"
          >Valor<input
            class="org-input"
            maxlength="200"
            [ngModel]="field.value"
            (ngModelChange)="change(i, 'value', $event)"
            [ngModelOptions]="{ standalone: true }"
            placeholder="Ej. 40 horas"
        /></label>
        <button
          type="button"
          class="org-link self-end py-3"
          [attr.aria-label]="'Quitar dato ' + (i + 1)"
          (click)="remove(i)"
        >
          Quitar
        </button>
      </div>
    }
    <button type="button" class="org-link" [disabled]="fields().length >= 8" (click)="add()">
      + Agregar dato adicional
    </button>
  </div>`,
})
export class ExtraFieldsComponent {
  readonly fields = input<ExtraField[]>([]);
  readonly fieldsChange = output<ExtraField[]>();
  add() {
    this.fieldsChange.emit([...this.fields(), { label: '', value: '' }]);
  }
  change(index: number, key: 'label' | 'value', value: string) {
    this.fieldsChange.emit(this.fields().map((f, i) => (i === index ? { ...f, [key]: value } : f)));
  }
  remove(index: number) {
    this.fieldsChange.emit(this.fields().filter((_, i) => i !== index));
  }
}
