import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, EMPTY, finalize, of, Subject, switchMap, timer } from 'rxjs';
import { OrganizationApi, requestError } from './organization.api';
import { OrganizationPage, OrganizationStatus, OrganizationSummary, STATUS_LABELS } from './organization.models';
import { SkeletonComponent } from '../../shared/skeleton.component';

@Component({imports:[FormsModule,RouterLink,SkeletonComponent],templateUrl:'./platform-organizations.page.html'})
export class PlatformOrganizationsPage {
 private readonly api=inject(OrganizationApi);
 private readonly requests=new Subject<{page:number;q:string;status:string;debounce:boolean}>();
 readonly organizations=signal<OrganizationSummary[]>([]);readonly counts=signal<OrganizationPage['counts']|null>(null);
 readonly total=signal(0);readonly loading=signal(true);readonly error=signal('');
 readonly labels=STATUS_LABELS;readonly states=Object.keys(STATUS_LABELS) as OrganizationStatus[];
 readonly query=signal('');readonly status=signal('');readonly page=signal(0);
 readonly pageCount=computed(()=>Math.max(1,Math.ceil(this.total()/10)));
 constructor(){
  this.requests.pipe(switchMap(state=>{
   this.loading.set(true);this.error.set('');
   return (state.debounce?timer(300):of(0)).pipe(
    switchMap(()=>this.api.organizationsPage(state.page,state.q,state.status)),
    catchError(error=>{this.error.set(requestError(error));return EMPTY;}),
    finalize(()=>this.loading.set(false)));
  }),takeUntilDestroyed()).subscribe(result=>{
   this.organizations.set(result.items);this.counts.set(result.counts);this.total.set(result.total);
  });this.load();
 }
 search(value:string){const unchanged=this.query().trim().toLowerCase()===value.trim().toLowerCase();this.query.set(value);if(unchanged)return;this.page.set(0);this.request(true);}
 changeStatus(value:string){this.status.set(value);this.page.set(0);this.load();}
 movePage(step:number){const next=this.page()+step;if(next<0||next>=this.pageCount())return;this.page.set(next);this.load();}
 load(){this.request(false);}
 private request(debounce:boolean){this.requests.next({page:this.page(),q:this.query().trim(),status:this.status(),debounce});}
}
