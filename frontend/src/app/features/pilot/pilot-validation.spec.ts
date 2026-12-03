import {TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {VALIDATION_GROUPS,ValidationResult,validationReport} from './validation-cases';
import {PilotValidationPage} from './pilot-validation.page';

describe('Guided pilot validation',()=>{
  beforeEach(()=>TestBed.configureTestingModule({providers:[provideRouter([])]}));
  it('starts all five priorities pending and never certifies institutional acceptance',()=>{
    const report=validationReport({},'REHEARSAL','2026-12-03T10:00:00Z');expect(VALIDATION_GROUPS.length).toBe(5);expect(report.items.length).toBeGreaterThan(15);expect(report.items.every(c=>c.result==='PENDING')).toBeTrue();expect(report.institutionalAcceptance).toBe('NOT_RECORDED');expect(report.allCasesReportedPassed).toBeFalse();
    const marked=Object.fromEntries(report.items.map(c=>[c.id,'PASS'])) as Record<string,ValidationResult>;const passed=validationReport(marked,'PILOT',report.startedAt);expect(passed.allCasesReportedPassed).toBeTrue();expect(passed.institutionalAcceptance).toBe('NOT_RECORDED');expect(passed.source).toBe('USER_REPORTED');
  });
  it('exports only known case IDs and bounded result values, without free private fields',()=>{
    const result=validationReport({'pdf-brand':'PASS',email:'private@example.test' as ValidationResult,'android-pdf':'private-token' as ValidationResult},'REHEARSAL','2026-12-03');expect(JSON.stringify(result)).not.toContain('private');expect(result.items.find(c=>c.id==='android-pdf')?.result).toBe('PENDING');
  });
  it('records only an explicit selection and does not clear results if reset is cancelled',async()=>{
    const fixture=TestBed.createComponent(PilotValidationPage);fixture.detectChanges();await fixture.whenStable();const page=fixture.componentInstance;expect(page.completed()).toBe(0);page.set('pdf-brand','PASS');fixture.detectChanges();expect(page.completed()).toBe(1);expect(fixture.nativeElement.textContent).toContain('1 de');spyOn(window,'confirm').and.returnValue(false);page.reset();expect(page.results()['pdf-brand']).toBe('PASS');
  });
  it('downloads a user-reported JSON without changing server configuration or emitting credentials',async()=>{
    const fixture=TestBed.createComponent(PilotValidationPage);const page=fixture.componentInstance;let exported:Blob|undefined;spyOn(URL,'createObjectURL').and.callFake(blob=>{exported=blob as Blob;return 'blob:pilot';});spyOn(URL,'revokeObjectURL');spyOn(HTMLAnchorElement.prototype,'click');page.export();const data=JSON.parse(await exported!.text());expect(data.kind).toBe('academic-pilot-validation');expect(data.institutionalAcceptance).toBe('NOT_RECORDED');expect(data.items.every((r:{result:string})=>r.result==='PENDING')).toBeTrue();expect(page.notice()).toContain('no es una aceptación institucional');
  });
});
