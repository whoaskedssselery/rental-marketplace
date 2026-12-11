import { QueryClient } from '@tanstack/react-query';
import { useSession } from './session';
import type { Session } from './types';

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: false, staleTime: 15_000 },
    mutations: { retry: false },
  },
});
useSession.subscribe((next, prev) => {
  if (next.session?.user.id !== prev.session?.user.id || !next.session)
    queryClient.clear();
});

let refreshing: Promise<boolean> | null = null;
export function refreshSession(): Promise<boolean> {
  if (refreshing) return refreshing;
  const generation = useSession.getState().generation;
  refreshing = fetch('/api/auth/refresh', {
    method: 'POST',
    credentials: 'same-origin',
  })
    .then(async (response) => {
      if (!response.ok) return false;
      const session: Session = await response.json();
      if (useSession.getState().generation !== generation) return false;
      useSession.getState().setSession(session);
      return true;
    })
    .finally(() => {
      refreshing = null;
    });
  return refreshing;
}
interface Options {
  method?: string;
  body?: unknown;
  headers?: Record<string, string>;
  signal?: AbortSignal;
}
export class ApiError extends Error {
  constructor(
    message: string,
    public status: number,
    public validationErrors: Record<string, string> = {},
  ) {
    super(message);
  }
}
export async function apiResponse(
  path: string,
  options: Options = {},
): Promise<Response> {
  const initialSession = useSession.getState().session;
  const send = () => {
    const headers = new Headers(options.headers);
    const session = useSession.getState().session;
    if (session) headers.set('Authorization', `Bearer ${session.accessToken}`);
    const body =
      options.body instanceof FormData
        ? options.body
        : options.body === undefined
          ? undefined
          : JSON.stringify(options.body);
    if (body !== undefined && !(body instanceof FormData))
      headers.set('Content-Type', 'application/json');
    return fetch(path, {
      method: options.method ?? 'GET',
      body,
      headers,
      signal: options.signal,
      credentials: 'same-origin',
    });
  };
  let response = await send();
  const publicAuth = [
    '/api/auth/login',
    '/api/auth/register',
    '/api/auth/register/confirm',
    '/api/auth/2fa/verify',
    '/api/auth/refresh',
    '/api/auth/logout',
  ];
  if (response.status === 401 && initialSession && !publicAuth.includes(path)) {
    if (useSession.getState().session?.user.id !== initialSession.user.id)
      throw new ApiError('Сессия изменена', 401);
    const alreadyRefreshed =
      useSession.getState().session?.accessToken !== initialSession.accessToken;
    const refreshGeneration = useSession.getState().generation;
    const refreshed = alreadyRefreshed || (await refreshSession());
    if (
      useSession.getState().session?.user.id !== initialSession.user.id ||
      (!refreshed && useSession.getState().generation !== refreshGeneration)
    )
      throw new ApiError('Сессия изменена', 401);
    if (refreshed) response = await send();
    else {
      useSession.getState().setSession(null);
      throw new ApiError('Сессия истекла, войдите заново', 401);
    }
  }
  if (!response.ok) {
    const error = await response.json().catch(() => ({}));
    throw new ApiError(
      error.message || `Ошибка ${response.status}`,
      response.status,
      error.validationErrors,
    );
  }
  return response;
}
export async function api<T>(path: string, options: Options = {}): Promise<T> {
  const response = await apiResponse(path, options);
  return response.status === 204 ? (undefined as T) : response.json();
}
export async function logout(): Promise<void> {
  await api('/api/auth/logout', { method: 'POST' });
  useSession.getState().setSession(null);
}
export const invalidate = () => queryClient.invalidateQueries();
export const params = (values: Record<string, string | number>) =>
  new URLSearchParams(Object.entries(values).map(([k, v]) => [k, String(v)]));
