/** Only validated hex colors enter CSS variables, including unsaved previews. */
export function normalizeColor(value: string): string | null {
  const text = value.trim();
  if (/^#[\da-f]{6}$/i.test(text)) return text.toUpperCase();
  if (/^#[\da-f]{3}$/i.test(text)) return '#' + [...text.slice(1)].map(c => c + c).join('').toUpperCase();
  return null;
}

function channels(color: string): number[] {
  const hex = normalizeColor(color);
  if (!hex) throw new Error('Color no válido.');
  return [1, 3, 5].map(index => parseInt(hex.slice(index, index + 2), 16));
}

function luminance(color: string): number {
  const rgb = channels(color).map(channel => {
    const value = channel / 255;
    return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
}

export function contrastRatio(first: string, second: string): number {
  const a = luminance(first), b = luminance(second);
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
}

export function onColor(background: string): string {
  const dark = '#0F172A', light = '#FFFFFF';
  if (contrastRatio(background, dark) >= 4.5) return dark;
  return contrastRatio(background, light) >= 4.5 ? light : '#000000';
}

export function mixColors(first: string, second: string, amount: number): string {
  const a = channels(first), b = channels(second);
  const weight = Math.min(1, Math.max(0, amount));
  return '#' + a.map((value, index) => Math.round(value * (1 - weight) + b[index] * weight)
    .toString(16).padStart(2, '0')).join('').toUpperCase();
}

export function inkOnWhite(color: string): string {
  for (let weight = 0; weight <= 10; weight++) {
    const candidate = mixColors(color, '#0F172A', weight / 10);
    if (contrastRatio(candidate, '#FFFFFF') >= 4.5) return candidate;
  }
  return '#0F172A';
}
