import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api, logout, refreshSession } from '../shared/api';
import {
  changePasswordSchema,
  codeSchema,
  initialPasswordSchema,
  loginSchema,
  registerSchema,
} from '../shared/contracts';
import { useSession } from '../shared/session';
import type { Challenge, Session } from '../shared/types';
import { type Field, Form } from '../shared/ui';

const email: Field = {
  name: 'email',
  label: 'Email',
  type: 'email',
  autoComplete: 'username',
};
const password: Field = {
  name: 'password',
  label: 'Пароль',
  type: 'password',
  autoComplete: 'current-password',
};
export function Auth() {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [challenge, setChallenge] = useState<{
    id: string;
    path: string;
    email: string;
  } | null>(null);
  const options = useQuery({
    queryKey: ['auth-options'],
    queryFn: () => api<{ twoFactorEnabled: boolean }>('/api/auth/options'),
  });
  const signIn = useSession((state) => state.setSession);
  const registration = mode === 'register';
  return (
    <main className="auth">
      <h1>
        {challenge ? 'Код из письма' : registration ? 'Регистрация' : 'Вход'}
      </h1>
      <p className="muted">
        {challenge
          ? `Введите код, отправленный на ${challenge.email}`
          : 'Маркетплейс аренды'}
      </p>
      {challenge ? (
        <Form
          key={challenge.id}
          schema={codeSchema}
          fields={[
            {
              name: 'code',
              label: 'Код',
              maxLength: 6,
              autoComplete: 'one-time-code',
            },
          ]}
          defaults={{ code: '' }}
          submitText="Подтвердить"
          onSubmit={async (data) => {
            const result = await api<Session | undefined>(challenge.path, {
              method: 'POST',
              body: { ...data, challengeId: challenge.id, clientType: 'WEB' },
            });
            if (registration) {
              setChallenge(null);
              setMode('login');
            } else if (result) signIn(result);
          }}
        />
      ) : (
        <Form
          key={mode}
          schema={registration ? registerSchema : loginSchema}
          fields={[
            ...(registration
              ? [{ name: 'displayName', label: 'ФИО', maxLength: 160 }]
              : []),
            email,
            {
              ...password,
              autoComplete: registration ? 'new-password' : 'current-password',
            },
          ]}
          defaults={{ email: '', password: '', displayName: '' }}
          submitText={registration ? 'Зарегистрироваться' : 'Войти'}
          onSubmit={async (data) => {
            const result = await api<Session | Challenge>(
              `/api/auth/${registration ? 'register' : 'login'}`,
              {
                method: 'POST',
                body: registration ? data : { ...data, clientType: 'WEB' },
              },
            );
            if ('codeRequired' in result)
              setChallenge({
                id: result.challengeId,
                path: registration
                  ? '/api/auth/register/confirm'
                  : '/api/auth/2fa/verify',
                email: data.email,
              });
            else signIn(result);
          }}
        />
      )}
      {challenge ? (
        <button
          type="button"
          className="quiet"
          onClick={() => {
            setChallenge(null);
            setMode('login');
          }}
        >
          Назад ко входу
        </button>
      ) : (
        (options.data?.twoFactorEnabled || registration) && (
          <button
            type="button"
            className="quiet"
            onClick={() => setMode(registration ? 'login' : 'register')}
          >
            {registration ? 'Назад ко входу' : 'Регистрация'}
          </button>
        )
      )}
    </main>
  );
}
export function PasswordForm({
  initial = false,
  onDone,
}: {
  initial?: boolean;
  onDone?: () => void;
}) {
  const setSession = useSession((state) => state.setSession);
  const fields: Field[] = [
    ...(initial
      ? []
      : [
          {
            name: 'currentPassword',
            label: 'Текущий пароль',
            type: 'password' as const,
            autoComplete: 'current-password',
          },
        ]),
    {
      name: 'newPassword',
      label: 'Новый пароль',
      type: 'password',
      autoComplete: 'new-password',
    },
  ];
  return (
    <>
      <p className="muted">
        Не менее 12 символов: заглавная и строчная буквы, цифра и специальный
        символ.
      </p>
      <Form
        schema={initial ? initialPasswordSchema : changePasswordSchema}
        fields={fields}
        defaults={{ currentPassword: '', newPassword: '' }}
        onSubmit={async (data) => {
          await api(
            `/api/auth/${initial ? 'change-initial-password' : 'change-password'}`,
            { method: 'POST', body: data },
          );
          if (initial) {
            if (!(await refreshSession())) setSession(null);
          } else await logout();
          onDone?.();
        }}
      />
    </>
  );
}
