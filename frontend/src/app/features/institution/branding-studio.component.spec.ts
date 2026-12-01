import { TestBed } from '@angular/core/testing';
import { BrandingStudioComponent } from './branding-studio.component';

describe('Institutional design studio',()=>{
  function create(editable=true){
    const fixture=TestBed.createComponent(BrandingStudioComponent);
    for(const [key,value] of Object.entries({primaryColor:'#22D3EE',secondaryColor:'#2563EB',accentColor:'#A855F7',brandingStyle:'MODERNO',institutionName:'Instituto de prueba',editable}))
      fixture.componentRef.setInput(key,value);
    fixture.detectChanges();return fixture;
  }
  it('generates locally, emits only an explicit choice and does not save during preview',()=>{
    const fixture=create(),page=fixture.componentInstance,change=jasmine.createSpy();
    page.themeChange.subscribe(change);page.request.setValue('Azul marino, blanco y dorado, clásico');
    const event=new Event('submit',{cancelable:true});
    fixture.nativeElement.querySelector('form').dispatchEvent(event);fixture.detectChanges();
    expect(event.defaultPrevented).toBeTrue();
    expect(fixture.nativeElement.querySelectorAll('.suggestion').length).toBe(3);
    expect(change).not.toHaveBeenCalled();page.apply(page.suggestions()[0]);
    expect(change).toHaveBeenCalledWith(jasmine.objectContaining({primaryColor:'#17365D',brandingStyle:'CLASICO'}));
    expect(page.notice()).toContain('Guarda la identidad visual');
  });
  it('switches portal/certificate previews and respects read-only access',()=>{
    const fixture=create(false),page=fixture.componentInstance;
    expect(fixture.nativeElement.querySelector('.suggestion-form')).toBeNull();
    page.generate();expect(page.suggestions()).toEqual([]);
    page.tab.set('certificate');fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.certificate').textContent).toContain('Sin validez académica');
  });
});
