import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ApiError } from '../models/api.models';
import { apiErrorInterceptor } from './api-error.interceptor';

describe('apiErrorInterceptor', () => {
  let client: HttpClient;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([apiErrorInterceptor])), provideHttpClientTesting()],
    });
    client = TestBed.inject(HttpClient);
    http = TestBed.inject(HttpTestingController);
  });

  it('passes through the backend error code and field errors', () => {
    let err!: ApiError;
    client.get('/x').subscribe({ error: e => (err = e) });
    http.expectOne('/x').flush(
      { code: 'VALIDATION_FAILED', message: 'bad', fieldErrors: [{ field: 'email', message: 'required' }] },
      { status: 400, statusText: 'Bad Request' });
    expect(err.code).toBe('VALIDATION_FAILED');
    expect(err.fieldErrors[0].field).toBe('email');
  });

  it('reports network failures distinctly', () => {
    let err!: ApiError;
    client.get('/x').subscribe({ error: e => (err = e) });
    http.expectOne('/x').error(new ProgressEvent('error'));
    expect(err.code).toBe('NETWORK_ERROR');
  });
});
