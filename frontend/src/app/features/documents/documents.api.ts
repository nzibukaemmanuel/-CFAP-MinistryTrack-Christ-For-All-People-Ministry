import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, tap } from 'rxjs';
import { ApiResponse } from '../../core/models/api.models';

export interface ActivityDocument {
  id: string; fileName: string; contentType: string; sizeBytes: number; kind: 'SUPPORTING' | 'EVIDENCE'; uploadedBy: string; uploadedAt: string; canRemove: boolean;
}

@Injectable({ providedIn: 'root' })
export class DocumentsApi {
  private readonly http = inject(HttpClient);
  private url(activityId: string): string { return `/api/v1/activities/${activityId}/documents`; }

  list(activityId: string): Observable<ActivityDocument[]> {
    return this.http.get<ApiResponse<ActivityDocument[]>>(this.url(activityId)).pipe(map(r => r.data));
  }
  upload(activityId: string, file: File, kind: string): Observable<ActivityDocument> {
    const body = new FormData();
    body.append('file', file, file.name);
    return this.http.post<ApiResponse<ActivityDocument>>(this.url(activityId), body, { params: new HttpParams().set('kind', kind) }).pipe(map(r => r.data));
  }
  remove(activityId: string, id: string, reason: string): Observable<void> {
    return this.http.post<ApiResponse<void>>(`${this.url(activityId)}/${id}/remove`, { reason }).pipe(map(() => undefined));
  }
  download(activityId: string, d: ActivityDocument): Observable<Blob> {
    return this.http.get(`${this.url(activityId)}/${d.id}/download`, { responseType: 'blob' }).pipe(tap(blob => {
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url; a.download = d.fileName; a.rel = 'noopener';
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    }));
  }
}
