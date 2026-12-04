import {Component,computed,signal} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {RouterLink} from '@angular/router';
import {downloadBlob} from '../academic/academic.api';
import {VALIDATION_GROUPS,ValidationResult,validationReport} from './validation-cases';

@Component({imports:[FormsModule,RouterLink],templateUrl:'./pilot-validation.page.html'})
export class PilotValidationPage{
  readonly groups=VALIDATION_GROUPS;
  readonly results=signal<Record<string,ValidationResult>>({});
  startedAt=new Date().toISOString();
  readonly notice=signal('');
  readonly labels:Record<ValidationResult,string>={PENDING:'Pendiente',PASS:'Comprobé el resultado esperado',FAIL:'Encontré un fallo',BLOCKED:'No pude realizar la prueba'};
  readonly states=Object.keys(this.labels) as ValidationResult[];
  readonly total=this.groups.flatMap(g=>g.cases).length;
  readonly completed=computed(()=>Object.values(this.results()).filter(value=>value!=='PENDING').length);
  context:'REHEARSAL'|'PILOT'='REHEARSAL';
  set(id:string,value:ValidationResult){if(!this.states.includes(value))return;this.results.update(current=>({...current,[id]:value}));}
  export(){
    const report=validationReport(this.results(),this.context,this.startedAt);
    downloadBlob(new Blob([JSON.stringify(report,null,2)+'\n'],{type:'application/json'}),'validacion-piloto-'+new Date().toISOString().slice(0,10)+'.json');
    this.notice.set('Informe descargado. Contiene tus resultados indicados; no es una aceptación institucional ni una prueba automática.');
  }
  reset(){if(!window.confirm('¿Iniciar otra revisión y borrar los resultados de esta pantalla?'))return;this.results.set({});this.startedAt=new Date().toISOString();this.notice.set('Se inició una revisión con todos los casos pendientes.');}
}
