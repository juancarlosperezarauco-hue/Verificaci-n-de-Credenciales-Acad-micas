import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { ConnectionErrorPage } from './connection-error.page';

describe('Connection retry destination',()=>{
  it('accepts internal routes and rejects external destinations and retry loops',()=>{
    const route={snapshot:{queryParamMap:convertToParamMap({})}};
    TestBed.configureTestingModule({imports:[ConnectionErrorPage],providers:[provideRouter([]),
      {provide:ActivatedRoute,useValue:route}]});
    const navigate=spyOn(TestBed.inject(Router),'navigateByUrl').and.resolveTo(true);
    const page=TestBed.createComponent(ConnectionErrorPage).componentInstance;
    for(const [target,expected] of [['/students?page=2','/students?page=2'],
      ['//external.example','/'],['https://external.example','/'],['/connection-error','/']]){
      route.snapshot.queryParamMap=convertToParamMap({returnTo:target});page.retry();
      expect(navigate).toHaveBeenCalledWith(expected);
    }
  });
});
