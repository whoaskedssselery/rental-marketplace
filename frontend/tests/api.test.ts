import { afterEach, describe, expect, test } from 'bun:test';
import { ApiError, api, queryClient, refreshSession } from '../src/shared/api';
import { useSession } from '../src/shared/session';
import type { Session } from '../src/shared/types';

const originalFetch = globalThis.fetch;
const session: Session = {
  accessToken: 'expired',
  user: {
    id: 'one',
    email: 'one@example.org',
    displayName: 'One',
    roles: ['ADMIN'],
    passwordChangeRequired: false,
  },
};
const renewed = { ...session, accessToken: 'renewed' };
function mockFetch(
  handler: (path: string, init?: RequestInit) => Promise<Response>,
) {
  globalThis.fetch = handler as typeof fetch;
}
afterEach(() => {
  globalThis.fetch = originalFetch;
  useSession.getState().setSession(null);
  queryClient.clear();
});

describe('session and Java API', () => {
  test('old unauthorized request cannot clear a newer login after refresh completes', async () => {
    useSession.getState().setSession(session);
    let respond: (response: Response) => void = () => {};
    let started: () => void = () => {};
    const refreshStarted = new Promise<void>((resolve) => {
      started = resolve;
    });
    mockFetch(async (path) => {
      if (path === '/api/auth/refresh')
        return new Promise((resolve) => {
          respond = resolve;
          started();
        });
      return new Response(null, { status: 401 });
    });
    const pending = api('/api/requests').catch((error) => error);
    await refreshStarted;
    const newerSession = { ...renewed, user: { ...session.user } };
    useSession.getState().setSession(null);
    useSession.getState().setSession(newerSession);
    respond(Response.json(renewed));
    await pending;
    expect(useSession.getState().session).toEqual(newerSession);
  });
  test('parallel unauthorized requests share one cookie refresh and retry with new token', async () => {
    useSession.getState().setSession(session);
    let refreshes = 0;
    mockFetch(async (path, init) => {
      expect(init?.credentials).toBe('same-origin');
      if (path === '/api/auth/refresh') {
        refreshes++;
        await new Promise((resolve) => setTimeout(resolve, 5));
        return Response.json(renewed);
      }
      return new Headers(init?.headers).get('Authorization') ===
        'Bearer renewed'
        ? Response.json({ ok: true })
        : new Response(null, { status: 401 });
    });
    expect(
      await Promise.all([api('/api/listings'), api('/api/requests')]),
    ).toEqual([{ ok: true }, { ok: true }]);
    expect(refreshes).toBe(1);
  });
  test('refresh also retries protected password endpoint', async () => {
    useSession.getState().setSession(session);
    mockFetch(async (path, init) =>
      path === '/api/auth/refresh'
        ? Response.json(renewed)
        : new Headers(init?.headers).get('Authorization') === 'Bearer renewed'
          ? new Response(null, { status: 204 })
          : new Response(null, { status: 401 }),
    );
    await expect(
      api('/api/auth/change-password', {
        method: 'POST',
        body: { currentPassword: 'old', newPassword: 'NewPassword1!' },
      }),
    ).resolves.toBeUndefined();
  });
  test('failed login is not retried through refresh', async () => {
    let calls = 0;
    mockFetch(async () => {
      calls++;
      return Response.json({ message: 'Неверный пароль' }, { status: 401 });
    });
    await expect(api('/api/auth/login', { method: 'POST' })).rejects.toThrow(
      'Неверный пароль',
    );
    expect(calls).toBe(1);
  });
  test('late refresh cannot revive a logged-out session', async () => {
    useSession.getState().setSession(session);
    let respond: (response: Response) => void = () => {};
    mockFetch(
      () =>
        new Promise((resolve) => {
          respond = resolve;
        }),
    );
    const pending = refreshSession();
    useSession.getState().setSession(null);
    respond(Response.json(renewed));
    expect(await pending).toBe(false);
    expect(useSession.getState().session).toBeNull();
  });
  test('expired refresh logs out and clears private cached data', async () => {
    useSession.getState().setSession(session);
    queryClient.setQueryData(['requests'], ['private']);
    mockFetch(async () => new Response(null, { status: 401 }));
    await expect(api('/api/requests')).rejects.toThrow('Сессия истекла');
    expect(useSession.getState().session).toBeNull();
    expect(queryClient.getQueryData(['requests'])).toBeUndefined();
  });
  test('CSV uses FormData without overriding multipart boundary', async () => {
    const body = new FormData();
    body.append('file', new Blob(['csv']), 'requests.csv');
    mockFetch(async (_path, init) => {
      expect(init?.body).toBe(body);
      expect(new Headers(init?.headers).has('Content-Type')).toBe(false);
      return Response.json({ validRows: 1 });
    });
    await expect(
      api('/api/requests/import/preview', { method: 'POST', body }),
    ).resolves.toEqual({ validRows: 1 });
  });
  test('validation errors retain field details for forms', async () => {
    mockFetch(async () =>
      Response.json(
        {
          message: 'Проверьте поля',
          validationErrors: { email: 'Email занят' },
        },
        { status: 400 },
      ),
    );
    try {
      await api('/api/admin/users');
      throw new Error('Expected request to fail');
    } catch (error) {
      expect(error).toBeInstanceOf(ApiError);
      expect((error as ApiError).validationErrors.email).toBe('Email занят');
    }
  });
});
