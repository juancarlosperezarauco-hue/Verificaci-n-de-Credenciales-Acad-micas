import { contrastRatio, inkOnWhite, normalizeColor, onColor } from '../../core/brand-colors';
import { BrandingPalette, suggestBranding } from './branding-suggestions';

describe('Institutional style suggestions',()=>{
  const current:BrandingPalette={primaryColor:'#22D3EE',secondaryColor:'#2563EB',accentColor:'#A855F7',brandingStyle:'MODERNO'};
  it('recognizes Spanish colors, accents and phrases without confusing azul marino with azul',()=>{
    const suggestions=suggestBranding('Azul marino, BLANCO y dorado, clásico',current);
    expect(suggestions.length).toBe(3);
    expect(suggestions[0]).toEqual(jasmine.objectContaining({primaryColor:'#17365D',secondaryColor:'#FFFFFF',accentColor:'#D4A72C',brandingStyle:'CLASICO'}));
    expect(suggestBranding('Café y verde esmeralda, limpio',current)[0].brandingStyle).toBe('MINIMALISTA');
  });
  it('accepts hex values, retains requested order and preserves the current palette when empty',()=>{
    const choice=suggestBranding('#abc y #123456',current)[0];
    expect(choice.primaryColor).toBe('#AABBCC');expect(choice.secondaryColor).toBe('#123456');
    expect(suggestBranding('',current)[0]).toEqual(jasmine.objectContaining(current));
    expect(normalizeColor('url(https://invalid.test)')).toBeNull();
  });
  it('does not invent a result for unsupported, overlong or excessive colors',()=>{
    for(const value of ['hazlo bonito','#1234567','x'.repeat(181),'rojo azul verde amarillo'])
      expect(()=>suggestBranding(value,current)).toThrowError();
    expect(()=>suggestBranding('',{...current,primaryColor:'invalid'})).toThrowError();
  });
  it('uses readable foreground and link colors even for pale and midtone requests',()=>{
    for(const color of ['#FFFFFF','#000000','#22D3EE','#767676','#808080','#FACC15','#16A34A','#EC4899']){
      expect(contrastRatio(color,onColor(color))).withContext(color).toBeGreaterThanOrEqual(4.5);
      expect(contrastRatio('#FFFFFF',inkOnWhite(color))).withContext(color).toBeGreaterThanOrEqual(4.5);
    }
  });
});
