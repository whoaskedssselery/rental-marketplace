import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api, invalidate } from '../shared/api';
import { noteSchema, PRIORITY, STATUS } from '../shared/contracts';
import type { Note, RentalRequest } from '../shared/types';
import {
  ActionButton,
  date,
  dateTime,
  Form,
  money,
  QueryState,
} from '../shared/ui';

export function RequestDetails({
  id,
  canEdit,
  admin,
  onEdit,
  onClose,
}: {
  id: string;
  canEdit: boolean;
  admin: boolean;
  onEdit: (item: RentalRequest) => void;
  onClose: () => void;
}) {
  const query = useQuery({
    queryKey: ['request', id],
    queryFn: ({ signal }) =>
      api<RentalRequest>(`/api/requests/${id}`, { signal }),
  });
  const notes = useQuery({
    queryKey: ['notes', id],
    enabled: canEdit,
    queryFn: ({ signal }) =>
      api<Note[]>(`/api/requests/${id}/notes`, { signal }),
  });
  const [editing, setEditing] = useState<Note | 'new' | null>(null);
  const note = editing && editing !== 'new' ? editing : null;
  const item = query.data;
  async function act(
    path: string,
    method: string,
    headers?: Record<string, string>,
  ) {
    await api(path, { method, headers });
    await invalidate();
    onClose();
  }
  const lines = item
    ? [
        ['Номер', `${item.requestNumber}${item.archived ? ' (в архиве)' : ''}`],
        ['Объект', `${item.listingTitle} (${item.listingCode})`],
        ['Арендатор', item.renterName],
        [
          'Период',
          `${date(item.startDate)} – ${date(item.endDate)}, дней: ${item.rentalDays}`,
        ],
        ['Статус', STATUS[item.status]],
        ['Приоритет', PRIORITY[item.priorityLevel]],
        ['Сумма', money(item.totalPrice)],
        ['Залог', item.depositPaid ? 'Внесён' : 'Не внесён'],
        ['Место выдачи', item.pickupLocation],
        ['Комментарий', item.renterComment],
        ['Теги', item.tags.join(', ')],
        ['Создана', dateTime(item.createdAt)],
        ['Изменена', dateTime(item.updatedAt)],
        ['Версия', String(item.version)],
      ]
    : [];
  return (
    <>
      <QueryState query={query} />
      {item && (
        <>
          <div>
            {lines.map(([name, value]) => (
              <div key={name} className="stat-row">
                <span>{name}</span>
                <span>{value || '—'}</span>
              </div>
            ))}
          </div>
          {canEdit && (
            <>
              <h3>Заметки</h3>
              <QueryState query={notes} />
              {notes.data?.length === 0 && (
                <p className="muted">Заметок пока нет</p>
              )}
              {notes.data?.map((n) => (
                <div className="note" key={n.id}>
                  <div>
                    {n.pinned && <strong>Закреплено · </strong>}
                    {n.body}
                  </div>
                  <div className="row">
                    <span className="muted">
                      {n.authorName}, {dateTime(n.createdAt)}
                    </span>
                    <span className="spacer" />
                    <button
                      type="button"
                      className="quiet"
                      onClick={() => setEditing(n)}
                    >
                      Изменить
                    </button>
                    <ActionButton
                      className="quiet"
                      action={async () => {
                        if (!confirm('Удалить заметку?')) return;
                        await api(`/api/requests/${id}/notes/${n.id}`, {
                          method: 'DELETE',
                        });
                        await invalidate();
                      }}
                    >
                      Удалить
                    </ActionButton>
                  </div>
                </div>
              ))}
              {editing ? (
                <section>
                  <h3>{note ? 'Изменить заметку' : 'Новая заметка'}</h3>
                  <Form
                    key={note?.id ?? 'new'}
                    schema={noteSchema}
                    defaults={{
                      body: note?.body ?? '',
                      pinned: note?.pinned ?? false,
                    }}
                    fields={[
                      {
                        name: 'body',
                        label: 'Текст',
                        type: 'textarea',
                        maxLength: 4000,
                      },
                      { name: 'pinned', label: 'Закрепить', type: 'checkbox' },
                    ]}
                    onSubmit={async (data) => {
                      await api(
                        `/api/requests/${id}/notes${note ? `/${note.id}` : ''}`,
                        {
                          method: note ? 'PUT' : 'POST',
                          body: { ...data, version: note?.version },
                        },
                      );
                      await invalidate();
                      setEditing(null);
                    }}
                  />
                  <button
                    type="button"
                    className="quiet"
                    onClick={() => setEditing(null)}
                  >
                    Отмена
                  </button>
                </section>
              ) : (
                <button type="button" onClick={() => setEditing('new')}>
                  Добавить заметку
                </button>
              )}
            </>
          )}
          <div className="row">
            {canEdit && (
              <>
                <button
                  type="button"
                  className="primary"
                  onClick={() => onEdit(item)}
                >
                  Изменить
                </button>
                <ActionButton
                  action={() =>
                    act(
                      `/api/requests/${id}${item.archived ? '/restore' : ''}`,
                      item.archived ? 'POST' : 'DELETE',
                    )
                  }
                >
                  {item.archived ? 'Восстановить' : 'В архив'}
                </ActionButton>
              </>
            )}
            {admin && (
              <ActionButton
                className="danger"
                action={async () => {
                  if (
                    confirm(
                      `Окончательно удалить ${item.requestNumber}? Отменить нельзя.`,
                    )
                  )
                    await act(`/api/requests/${id}/permanent`, 'DELETE', {
                      'X-Confirm-Delete': 'PERMANENTLY_DELETE',
                    });
                }}
              >
                Удалить навсегда
              </ActionButton>
            )}
          </div>
        </>
      )}
    </>
  );
}
