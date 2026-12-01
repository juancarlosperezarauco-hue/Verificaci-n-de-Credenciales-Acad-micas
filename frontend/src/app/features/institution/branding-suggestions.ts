import { BrandingStyle } from '../../core/models';
import { mixColors, normalizeColor } from '../../core/brand-colors';

export interface BrandingPalette {
  primaryColor: string;
  secondaryColor: string;
  accentColor: string;
  brandingStyle: BrandingStyle;
}
export interface BrandingSuggestion extends BrandingPalette {
  title: string;
  description: string;
}

const colorNames: Record<string, string> = {
  'azul marino': '#17365D', 'azul oscuro': '#17365D', 'azul cielo': '#38BDF8',
  'verde esmeralda': '#059669', 'verde oscuro': '#166534', 'rosa pastel': '#FBCFE8',
  'azul': '#2563EB', 'celeste': '#38BDF8', 'cian': '#06B6D4', 'turquesa': '#0D9488',
  'rojo': '#DC2626', 'granate': '#881337', 'vino': '#881337', 'verde': '#16A34A',
  'menta': '#6EE7B7', 'morado': '#7C3AED', 'violeta': '#7C3AED', 'lila': '#C4B5FD',
  'lavanda': '#DDD6FE', 'naranja': '#EA580C', 'coral': '#FB7185', 'amarillo': '#FACC15',
  'dorado': '#D4A72C', 'rosa': '#EC4899', 'fucsia': '#C026D3', 'blanco': '#FFFFFF',
  'negro': '#111827', 'gris': '#64748B', 'beige': '#E7D9C4', 'marron': '#92400E', 'cafe': '#92400E',
};
const names = Object.keys(colorNames).sort((a, b) => b.length - a.length).join('|');

/** A bounded local palette assistant; never sends institutional information to an AI provider. */
export function suggestBranding(request: string, current: BrandingPalette): BrandingSuggestion[] {
  const text = request.trim().normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
  if (text.length > 180) throw new Error('Escribe hasta 180 caracteres.');
  const matches = text.matchAll(new RegExp(`#[a-f0-9]{6}\\b|#[a-f0-9]{3}\\b|\\b(?:${names})\\b`, 'g'));
  const colors = [...new Set([...matches].map(match => normalizeColor(match[0]) ?? colorNames[match[0]]))];
  if (text && !colors.length) throw new Error('Indica colores como azul, blanco, verde esmeralda o #17365D. También puedes usar los selectores de color.');
  if (colors.length > 3) throw new Error('Elige hasta tres colores para tu identidad institucional.');
  const primaryColor = colors[0] ?? normalizeColor(current.primaryColor);
  if (!primaryColor) throw new Error('Revisa el color principal antes de generar propuestas.');
  const palette = colors.length ? {
    primaryColor,
    secondaryColor: colors[1] ?? mixColors(primaryColor, '#0F172A', 0.4),
    accentColor: colors[2] ?? mixColors(primaryColor, '#FFFFFF', 0.65),
  } : {
    primaryColor,
    secondaryColor: normalizeColor(current.secondaryColor),
    accentColor: normalizeColor(current.accentColor),
  };
  if (!palette.secondaryColor || !palette.accentColor) throw new Error('Revisa los colores del esquema visual.');
  const preferred: BrandingStyle = /clasico|elegante|formal|tradicional/.test(text) ? 'CLASICO'
    : /minimalista|limpio|sobrio|simple/.test(text) ? 'MINIMALISTA' : current.brandingStyle;
  const designs: {brandingStyle: BrandingStyle; title: string; description: string}[] = [
    {brandingStyle: 'MODERNO', title: 'Moderno', description: 'Tarjetas suaves, acentos de color y un portal dinámico.'},
    {brandingStyle: 'CLASICO', title: 'Clásico', description: 'Encabezados sobrios y detalles de una identidad académica formal.'},
    {brandingStyle: 'MINIMALISTA', title: 'Minimalista', description: 'Superficies claras, líneas sencillas y menos elementos decorativos.'},
  ];
  return designs.map(design => ({...palette, secondaryColor: palette.secondaryColor!,
    accentColor: palette.accentColor!, ...design})).sort((a, b) =>
      Number(b.brandingStyle === preferred) - Number(a.brandingStyle === preferred));
}
