import { Component, computed, input, output, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { BrandingStyle } from '../../core/models';
import { inkOnWhite, mixColors, normalizeColor, onColor } from '../../core/brand-colors';
import { BrandingPalette, BrandingSuggestion, suggestBranding } from './branding-suggestions';

@Component({
  selector: 'app-branding-studio',
  imports: [ReactiveFormsModule],
  templateUrl: './branding-studio.component.html',
  styleUrl: './branding-studio.component.css',
})
export class BrandingStudioComponent {
  readonly primaryColor = input.required<string>();
  readonly secondaryColor = input.required<string>();
  readonly accentColor = input.required<string>();
  readonly brandingStyle = input.required<BrandingStyle>();
  readonly institutionName = input.required<string>();
  readonly logoUrl = input('');
  readonly editable = input(false);
  readonly themeChange = output<BrandingPalette>();
  readonly request = new FormControl('', {nonNullable: true, validators: [Validators.maxLength(180)]});
  readonly suggestions = signal<BrandingSuggestion[]>([]);
  readonly error = signal('');
  readonly notice = signal('');
  readonly tab = signal<'portal' | 'certificate'>('portal');
  readonly examples = ['Azul marino, blanco y dorado, clásico', 'Verde esmeralda y blanco, minimalista', 'Morado y naranja, moderno'];
  readonly palette = computed<BrandingPalette>(() => ({
    primaryColor: normalizeColor(this.primaryColor()) ?? '#2563EB',
    secondaryColor: normalizeColor(this.secondaryColor()) ?? '#17365D',
    accentColor: normalizeColor(this.accentColor()) ?? '#0D9488',
    brandingStyle: this.brandingStyle(),
  }));
  readonly foreground = computed(() => onColor(this.palette().primaryColor));
  readonly ink = computed(() => inkOnWhite(this.palette().primaryColor));
  readonly soft = computed(() => mixColors(this.palette().primaryColor, '#FFFFFF', 0.94));
  readonly mutedAccent = computed(() => mixColors(this.palette().accentColor, '#FFFFFF', 0.75));
  readonly styleLabel = computed(() => ({MODERNO: 'Moderno', CLASICO: 'Clásico', MINIMALISTA: 'Minimalista'})[this.brandingStyle()]);

  generate(): void {
    this.error.set('');this.notice.set('');
    if (!this.editable()) return;
    try {
      this.suggestions.set(suggestBranding(this.request.value, {
        primaryColor: this.primaryColor(), secondaryColor: this.secondaryColor(),
        accentColor: this.accentColor(), brandingStyle: this.brandingStyle(),
      }));
    } catch (error) {
      this.suggestions.set([]);
      this.error.set(error instanceof Error ? error.message : 'Revisa los colores indicados.');
    }
  }
  example(text: string): void { this.request.setValue(text);this.generate(); }
  apply(suggestion: BrandingSuggestion): void {
    if (!this.editable()) return;
    this.themeChange.emit(suggestion);
    this.notice.set(`Estilo ${suggestion.title.toLowerCase()} seleccionado. Guarda la identidad visual para publicarlo.`);
  }
  selected(suggestion: BrandingSuggestion): boolean {
    const palette = this.palette();
    return (['primaryColor', 'secondaryColor', 'accentColor', 'brandingStyle'] as const)
      .every(key => palette[key] === suggestion[key]);
  }
}
