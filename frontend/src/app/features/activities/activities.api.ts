import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Credential } from '../../core/models';
import { Page } from '../academic/academic.api';
export interface ExtraField {
  label: string;
  value: string;
}
export interface Activity {
  id: string;
  name: string;
  kind: string;
  period: string;
  active: boolean;
}
export interface ActivityDocument {
  deliveryMode?: 'GENERATED' | 'ATTACHED';
  credentialType: string;
  title: string;
  templateVersionId: string | null;
  commonFields: ExtraField[];
}
export interface PrepareActivity extends ActivityDocument {
  operationKey: string;
  recipients: { studentId: string; fields: ExtraField[] }[];
}
@Injectable({ providedIn: 'root' })
export class ActivitiesApi {
  private readonly http = inject(HttpClient);
  list(page = 0) {
    return this.http.get<Page<Activity>>('/api/institution/activities', {
      params: { page, size: 20 },
    });
  }
  create(body: { operationKey: string; name: string; kind: string; period: string }) {
    return this.http.post<Activity>('/api/institution/activities', body);
  }
  detail(id: string) {
    return this.http.get<{ activity: Activity; document: ActivityDocument }>(
      '/api/institution/activities/' + id,
    );
  }
  participants(id: string) {
    return this.http.get<{ studentId: string; fields: ExtraField[] }[]>(
      '/api/institution/activities/' + id + '/participants',
    );
  }
  registerParticipants(id: string, studentIds: string[]) {
    return this.http.post<{ studentId: string; fields: ExtraField[] }[]>(
      '/api/institution/activities/' + id + '/participants',
      { studentIds },
    );
  }
  preview(id: string, body: ActivityDocument & { studentId: string; fields: ExtraField[] }) {
    return this.http.post('/api/institution/activities/' + id + '/preview', body, {
      responseType: 'blob',
    });
  }
  prepare(id: string, body: PrepareActivity) {
    return this.http.post<Credential[]>('/api/institution/activities/' + id + '/drafts', body);
  }
}
