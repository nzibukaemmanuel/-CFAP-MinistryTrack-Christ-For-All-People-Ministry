import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, tap } from 'rxjs';
import { ApiResponse } from '../../core/models/api.models';

export interface ActivityDocument {
  id: string; fileName: string; contentType: string; sizeBytes: number; kind: 'SUPPORTING' | 'EVIDENCE' | 'PHOTO' | 'FILE'; uploadedBy: string; uploadedAt: string; canRemove: boolean;
}

@Injectable({ providedIn: 'root' })
export class DocumentsApi {
  private readonly http = inject(HttpClient);

  list(base: string): Observable<ActivityDocument[]> {
    return this.http.get<ApiResponse<ActivityDocument[]>>(base).pipe(map(r => r.data));
  }
  upload(base: string, file: File, kind: string | null): Observable<ActivityDocument> {
    const body = new FormData();
    body.append('file', file, file.name);
    return this.http.post<ApiResponse<ActivityDocument>>(base, body, { params: kind ? new HttpParams().set('kind', kind) : new HttpParams() }).pipe(map(r => r.data));
  }
  remove(base: string, id: string, reason: string): Observable<void> {
    return this.http.post<ApiResponse<void>>(`${base}/${id}/remove`, { reason }).pipe(map(() => undefined));
  }
  download(base: string, d: ActivityDocument): Observable<Blob> {
    return this.http.get(`${base}/${d.id}/download`, { responseType: 'blob' }).pipe(tap(blob => {
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url; a.download = d.fileName; a.rel = 'noopener';
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    }));
  }
}
