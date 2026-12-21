import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';

export type ApiStatus = 'UP' | 'DOWN';

@Injectable({ providedIn: 'root' })
export class SystemStatusService {
  private readonly http = inject(HttpClient);

  /** Reads the backend's real health endpoint (which includes the database check). */
  apiStatus(): Observable<ApiStatus> {
    return this.http.get<{ status: string }>('/actuator/health').pipe(
      map(h => (h.status === 'UP' ? 'UP' : 'DOWN') as ApiStatus),
      catchError(() => of('DOWN' as ApiStatus)),
    );
  }
}
