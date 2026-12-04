import {TestBed} from '@angular/core/testing';
import {provideHttpClient} from '@angular/common/http';
import {HttpTestingController,provideHttpClientTesting} from '@angular/common/http/testing';
import {provideRouter} from '@angular/router';
import {OrganizationApi} from '../organization/organization.api';
import {TemplatesPage} from './templates.page';
import {TEMPLATE_PRESETS} from './template-presets';

describe('Draft certificate preview',()=>{
  let http:HttpTestingController;
  beforeEach(()=>{TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting()]});http=TestBed.inject(HttpTestingController);TestBed.inject(OrganizationApi).access.set({userId:'worker',tenantId:'tenant',role:'TENANT_ADMIN',permissions:['TEMPLATE_VIEW','TEMPLATE_MANAGE']});});
  afterEach(()=>http.verify());
  function create(){const fixture=TestBed.createComponent(TemplatesPage);fixture.detectChanges();http.expectOne('/api/institution/templates').flush([]);return {fixture,page:fixture.componentInstance};}
  it('loads five editable document types without saving or issuing anything',()=>{
    const {page}=create();expect(new Set(TEMPLATE_PRESETS.map(p=>p.credentialType)).size).toBe(5);
    for(const preset of TEMPLATE_PRESETS){page.choosePreset(preset);expect(page.form.controls.credentialType.value).toBe(preset.credentialType);expect(page.previous()).toBeNull();expect(page.form.valid).toBeTrue();}
    http.expectNone(r=>r.method==='POST');
  });
  it('starts in a visual library and only opens the chosen editor',()=>{
    const {fixture,page}=create();expect(page.editorMode()).toBe('LIBRARY');expect(fixture.nativeElement.querySelector('textarea')).toBeNull();page.start('WORD');fixture.detectChanges();expect(fixture.nativeElement.textContent).toContain('Sube un modelo Word');expect(fixture.nativeElement.querySelector('textarea')).toBeNull();page.start('TEXT');fixture.detectChanges();expect(fixture.nativeElement.querySelector('textarea')).not.toBeNull();
  });
  it('inserts an automatic field at the cursor without changing existing text',()=>{
    const {fixture,page}=create();page.choosePreset(TEMPLATE_PRESETS[0]);page.form.controls.bodyText.setValue('Texto antes y después');fixture.detectChanges();const editor=fixture.nativeElement.querySelector('textarea') as HTMLTextAreaElement;editor.setSelectionRange(12,13);page.insertVariable('programName');expect(page.form.controls.bodyText.value).toBe('Texto antes {{programName}} después');http.expectNone(r=>r.method==='POST');
  });
  it('preserves unsaved edits if replacement by a model is cancelled',()=>{
    const {page}=create();page.form.patchValue({name:'Mi borrador'});page.form.markAsDirty();spyOn(window,'confirm').and.returnValue(false);page.choosePreset(TEMPLATE_PRESETS[0]);expect(page.form.controls.name.value).toBe('Mi borrador');
  });
  it('previews the exact draft and example fields without calling the save endpoint',async()=>{
    const {fixture,page}=create();page.choosePreset(TEMPLATE_PRESETS[0]);page.sample.controls.studentName.setValue('Nombre de muestra Ñúñez');
    const createUrl=spyOn(URL,'createObjectURL').and.returnValue('blob:template-test');const revoke=spyOn(URL,'revokeObjectURL');const open=spyOn(HTMLDialogElement.prototype,'showModal');spyOn(Blob.prototype,'text').and.resolveTo('%PDF-');
    page.previewDraft();const request=http.expectOne('/api/institution/templates/preview');expect(request.request.method).toBe('POST');expect(request.request.body.template.previousVersionId).toBeNull();expect(request.request.body.studentName).toBe('Nombre de muestra Ñúñez');expect(request.request.body).not.toEqual(jasmine.objectContaining({tenantId:'tenant'}));http.expectNone(r=>r.url==='/api/institution/templates'&&r.method==='POST');
    request.flush(new Blob(['%PDF-1.7\nFictional preview'],{type:'application/pdf'}));await fixture.whenStable();expect(createUrl).toHaveBeenCalledTimes(1);expect(open).toHaveBeenCalled();expect(page.previewSource()).not.toBeNull();page.closePreview();expect(revoke).toHaveBeenCalledOnceWith('blob:template-test');expect(page.previewSource()).toBeNull();
  });
  it('never trusts or embeds an HTML response from a failed preview',async()=>{
    const {fixture,page}=create();page.choosePreset(TEMPLATE_PRESETS[0]);const createUrl=spyOn(URL,'createObjectURL');page.previewDraft();http.expectOne('/api/institution/templates/preview').flush(new Blob(['<html>error</html>'],{type:'text/html'}));await fixture.whenStable();expect(createUrl).not.toHaveBeenCalled();expect(page.previewSource()).toBeNull();expect(page.error()).toContain('No se pudo abrir');
  });
  it('displays the PDF size error while preserving the edited draft',async()=>{
    const {fixture,page}=create();page.choosePreset(TEMPLATE_PRESETS[0]);page.form.controls.bodyText.setValue('Texto largo para ajustar');spyOn(Blob.prototype,'text').and.resolveTo(JSON.stringify({message:'El contenido no cabe en una página.'}));page.previewDraft();http.expectOne('/api/institution/templates/preview').flush(new Blob([JSON.stringify({message:'El contenido no cabe en una página.'})],{type:'application/json'}),{status:400,statusText:'Bad Request'});await fixture.whenStable();expect(page.error()).toContain('no cabe');expect(page.form.controls.bodyText.value).toBe('Texto largo para ajustar');
  });
  it('does not submit an invalid sample or expose draft editing to view-only users',()=>{
    const {fixture,page}=create();page.choosePreset(TEMPLATE_PRESETS[0]);page.sample.controls.studentName.setValue('x'.repeat(181));page.previewDraft();http.expectNone('/api/institution/templates/preview');TestBed.inject(OrganizationApi).access.set({userId:'worker',tenantId:'tenant',role:'CUSTOM',permissions:['TEMPLATE_VIEW']});fixture.detectChanges();expect(fixture.nativeElement.textContent).not.toContain('Vista previa del borrador');page.sample.controls.studentName.setValue('Nombre válido');page.previewDraft();http.expectNone('/api/institution/templates/preview');
  });
});
