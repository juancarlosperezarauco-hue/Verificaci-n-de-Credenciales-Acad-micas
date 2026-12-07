import { Component, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';

export interface WordSelection {
  heading: number | null;
  body: number | null;
  studentName: number | null;
  institutionName: number | null;
  issueDate: number | null;
}
export interface WordInspection {
  sourceHash: string;
  filename: string;
  orientation: 'LANDSCAPE' | 'PORTRAIT';
  font: 'SERIF' | 'SANS';
  paragraphs: { index: number; text: string }[];
}
@Component({
  selector: 'app-word-import-panel',
  imports: [FormsModule],
  template: ` <section
    class="mt-5 rounded-xl border border-blue-200 bg-white p-4"
    aria-label="Word para adaptar"
  >
    <h3 class="font-semibold">1. Adjunta tu modelo Word</h3>
    <p class="org-hint mt-2">
      Puede tener textos fijos. Señala sus partes y prepararemos los datos automáticos sin
      reemplazar el archivo original.
    </p>
    <label class="org-secondary mt-4 inline-block cursor-pointer focus-within:outline-2"
      >{{ busy() ? 'Comprobando archivo…' : fileName() || 'Seleccionar Word' }}
      <input
        class="sr-only"
        type="file"
        accept=".docx"
        aria-label="Word para adaptar con IA"
        [disabled]="busy()"
        (change)="choose($event)"
      />
    </label>
    <p class="org-hint mt-2">.docx hasta 5 MiB, sin macros ni contenido externo.</p>
    @if (inspection(); as source) {
      <p role="status" class="org-success mt-4">
        Archivo listo: {{ source.paragraphs.length }} párrafos editables.
      </p>
      <h3 class="mt-5 font-semibold">2. Indica qué partes vamos a personalizar</h3>
      <p class="org-hint mt-2">
        Selecciona dónde aparece cada dato en tu Word. El nombre elegido se sustituirá por el de
        cada estudiante.
      </p>
      <div class="mt-4 grid gap-4 sm:grid-cols-2">
        @for (field of requiredFields; track field.key) {
          <label class="org-label"
            >{{ field.label
            }}<select
              class="org-input"
              [attr.aria-label]="field.label"
              [disabled]="busy()"
              [ngModel]="selection()[field.key]"
              (ngModelChange)="set(field.key, $event)"
            >
              <option [ngValue]="null">Selecciona el párrafo</option>
              @for (p of source.paragraphs; track p.index) {
                <option [ngValue]="p.index">{{ p.index + 1 }}. {{ snippet(p.text) }}</option>
              }
            </select></label
          >
        }
      </div>
      <details class="mt-4 text-sm text-slate-600">
        <summary class="cursor-pointer">Otros datos del Word (opcional)</summary>
        <div class="mt-4 grid gap-4 sm:grid-cols-2">
          @for (field of optionalFields; track field.key) {
            <label class="org-label"
              >{{ field.label
              }}<select
                class="org-input"
                [attr.aria-label]="field.label"
                [disabled]="busy()"
                [ngModel]="selection()[field.key]"
                (ngModelChange)="set(field.key, $event)"
              >
                <option [ngValue]="null">
                  {{
                    field.key === 'issueDate'
                      ? 'Añadir fecha automáticamente'
                      : 'Conservar como está'
                  }}
                </option>
                @for (p of source.paragraphs; track p.index) {
                  <option [ngValue]="p.index">{{ p.index + 1 }}. {{ snippet(p.text) }}</option>
                }
              </select></label
            >
          }
        </div>
      </details>
      <p class="org-hint mt-4">
        Código, QR y datos adicionales se conservan donde ya existan o se añaden al pie. Revisa
        también los nombres y textos fijos del original.
      </p>
      <div class="mt-4 space-y-4 border-t border-slate-100 pt-4">
        <label class="flex items-start gap-3 text-sm"
          ><input
            type="checkbox"
            class="mt-1"
            [disabled]="busy()"
            [ngModel]="preserveFormat()"
            (ngModelChange)="preservationChanged.emit($event)"
          /><span
            >Conservar el formato del Word<small class="mt-1 block text-slate-500"
              >Mantiene tamaño, orientación y estilo del texto. Si lo desactivas, se aplicarán
              orientación y tipografía de la propuesta al título y cuerpo.</small
            ></span
          ></label
        >
        <label class="flex items-start gap-3 text-sm"
          ><input
            type="checkbox"
            class="mt-1"
            [disabled]="busy()"
            [ngModel]="useSelectedText()"
            (ngModelChange)="textSharingChanged.emit($event)"
          /><span
            >Usar también el título y texto seleccionados para reescribirlos<small
              class="mt-1 block text-slate-500"
              >Se enviarán esos dos textos a Gemini. Comprueba que no contengan datos personales. El
              párrafo del estudiante, imágenes y Word completo no se envían.</small
            ></span
          ></label
        >
      </div>
    }
  </section>`,
})
export class WordImportPanelComponent {
  readonly fileName = input('');
  readonly busy = input(false);
  readonly inspection = input<WordInspection | null>(null);
  readonly selection = input.required<WordSelection>();
  readonly preserveFormat = input(true);
  readonly useSelectedText = input(false);
  readonly filePicked = output<File>();
  readonly selectionChanged = output<WordSelection>();
  readonly preservationChanged = output<boolean>();
  readonly textSharingChanged = output<boolean>();
  readonly requiredFields: { key: keyof WordSelection; label: string }[] = [
    { key: 'heading', label: 'Título del certificado' },
    { key: 'body', label: 'Texto principal' },
    { key: 'studentName', label: 'Nombre del estudiante en el modelo' },
  ];
  readonly optionalFields: { key: keyof WordSelection; label: string }[] = [
    { key: 'institutionName', label: 'Nombre de la institución' },
    { key: 'issueDate', label: 'Fecha de emisión' },
  ];
  choose(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (file) this.filePicked.emit(file);
  }
  set(key: keyof WordSelection, value: number | null) {
    this.selectionChanged.emit({ ...this.selection(), [key]: value });
  }
  snippet(text: string) {
    return text.replace(/\s+/g, ' ').slice(0, 140);
  }
}
