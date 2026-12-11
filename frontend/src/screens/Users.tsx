import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api, invalidate, params } from '../shared/api';
import {
  createUserSchema,
  ROLE,
  resetPasswordSchema,
  updateUserSchema,
} from '../shared/contracts';
import type { Page, User } from '../shared/types';
import {
  Dialog,
  dateTime,
  Form,
  Pager,
  QueryState,
  Sort,
  Table,
} from '../shared/ui';

export function Users() {
  const [options, setOptions] = useState({
    page: 0,
    size: 25,
    sort: 'email,asc',
  });
  const query = useQuery({
    queryKey: ['users', options],
    queryFn: ({ signal }) =>
      api<Page<User>>(`/api/admin/users?${params(options)}`, { signal }),
  });
  const [editing, setEditing] = useState<User | 'new' | null>(null);
  const [reset, setReset] = useState<User | null>(null);
  const item = editing && editing !== 'new' ? editing : null;
  return (
    <>
      <div className="row">
        <button
          type="button"
          className="primary"
          onClick={() => setEditing('new')}
        >
          Добавить
        </button>
        <Sort
          options={options}
          onChange={setOptions}
          variants={[
            ['email,asc', 'Email'],
            ['name,asc', 'Имя'],
            ['created,desc', 'Сначала новые'],
          ]}
        />
      </div>
      <QueryState query={query} />
      {query.data && (
        <>
          <Table
            headers={[
              'ФИО',
              'Email',
              'Роли',
              'Активен',
              'Пароль',
              'Создан',
              'Действия',
            ]}
            empty={!query.data.content.length}
          >
            {query.data.content.map((user) => (
              <tr key={user.id}>
                <td>{user.displayName}</td>
                <td>{user.email}</td>
                <td>{user.roles.map((role) => ROLE[role]).join(', ')}</td>
                <td>{user.enabled ? 'Да' : 'Нет'}</td>
                <td>
                  {user.passwordChangeRequired ? 'Временный' : 'Постоянный'}
                </td>
                <td className="nowrap">{dateTime(user.createdAt)}</td>
                <td>
                  <div className="row">
                    <button type="button" onClick={() => setEditing(user)}>
                      Изменить
                    </button>
                    <button type="button" onClick={() => setReset(user)}>
                      Сбросить пароль
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </Table>
          <Pager data={query.data} options={options} onChange={setOptions} />
        </>
      )}
      {editing && (
        <Dialog
          title={item ? 'Изменить пользователя' : 'Новый пользователь'}
          onClose={() => setEditing(null)}
        >
          <Form
            schema={item ? updateUserSchema : createUserSchema}
            defaults={{
              displayName: item?.displayName ?? '',
              email: item?.email ?? '',
              roles: item?.roles ?? ['RENTER'],
              enabled: item?.enabled ?? true,
              temporaryPassword: '',
            }}
            fields={[
              { name: 'displayName', label: 'ФИО', maxLength: 160 },
              { name: 'email', label: 'Email (логин)', type: 'email' },
              ...(item
                ? [
                    {
                      name: 'enabled',
                      label: 'Учётная запись активна',
                      type: 'checkbox' as const,
                    },
                  ]
                : [
                    {
                      name: 'temporaryPassword',
                      label: 'Временный пароль',
                      type: 'password' as const,
                      autoComplete: 'new-password',
                    },
                  ]),
              {
                name: 'roles',
                label: 'Роли',
                type: 'roles',
                options: Object.entries(ROLE),
              },
            ]}
            onSubmit={async (data) => {
              await api(
                item ? `/api/admin/users/${item.id}` : '/api/admin/users',
                {
                  method: item ? 'PUT' : 'POST',
                  body: { ...data, version: item?.version },
                },
              );
              await invalidate();
              setEditing(null);
            }}
          />
        </Dialog>
      )}
      {reset && (
        <Dialog
          title={`Сброс пароля: ${reset.displayName}`}
          onClose={() => setReset(null)}
        >
          <Form
            schema={resetPasswordSchema}
            fields={[
              {
                name: 'temporaryPassword',
                label: 'Временный пароль',
                type: 'password',
                autoComplete: 'new-password',
              },
            ]}
            defaults={{ temporaryPassword: '' }}
            onSubmit={async (data) => {
              await api(`/api/admin/users/${reset.id}/reset-password`, {
                method: 'POST',
                body: data,
              });
              await invalidate();
              setReset(null);
            }}
          />
        </Dialog>
      )}
    </>
  );
}
