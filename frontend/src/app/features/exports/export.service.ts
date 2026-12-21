import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, tap } from 'rxjs';

export type ExportFormat = 'csv' | 'xlsx' | 'pdf';
export type ExportDataset = 'activities' | 'finance' | 'participation' | 'outreach' | 'reports' | 'objectives';

/** Downloads a server-generated export. The server applies all permission and scope rules and audits the download. */
@Injectable({ providedIn: 'root' })
export class ExportService {
  private readonly http = inject(HttpClient);

  download(dataset: ExportDataset, format: ExportFormat, ministryId?: string | null): Observable<Blob> {
    let params = new HttpParams().set('format', format);
    if (ministryId) params = params.set('ministryId', ministryId);
    return this.http.get(`/api/v1/exports/${dataset}`, { params, responseType: 'blob' }).pipe(
      tap(blob => this.save(blob, `cfap-${dataset}-${new Date().toISOString().slice(0, 10)}.${format}`)));
  }

  private save(blob: Blob, name: string): void {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url; a.download = name; a.rel = 'noopener';
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
}
