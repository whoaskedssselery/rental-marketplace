import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api, invalidate } from '../shared/api';
import { listingSchema } from '../shared/contracts';
import type { Listing } from '../shared/types';
import {
  ActionButton,
  Dialog,
  dateTime,
  Form,
  money,
  QueryState,
  Table,
} from '../shared/ui';

export function Listings({ admin }: { admin: boolean }) {
  const query = useQuery({
    queryKey: ['listings'],
    queryFn: ({ signal }) => api<Listing[]>('/api/listings', { signal }),
  });
  const [editing, setEditing] = useState<Listing | 'new' | null>(null);
  const item = editing && editing !== 'new' ? editing : null;
  return (
    <>
      <QueryState query={query} />
      {admin && (
        <div className="row">
          <button
            type="button"
            className="primary"
            onClick={() => setEditing('new')}
          >
            Добавить
          </button>
        </div>
      )}
      {query.data && (
        <Table
          headers={[
            'Код',
            'Название',
            'Владелец',
            'Категория',
            'Цена за день',
            'Доступен',
            'Создан',
            ...(admin ? ['Действия'] : []),
          ]}
          empty={!query.data.length}
          emptyText="Объектов пока нет"
        >
          {query.data.map((listing) => (
            <tr key={listing.id}>
              <td>{listing.code}</td>
              <td>{listing.title}</td>
              <td>{listing.ownerName}</td>
              <td>{listing.category}</td>
              <td className="numeric">{money(listing.pricePerDay)}</td>
              <td>{listing.active ? 'Да' : 'Нет'}</td>
              <td className="nowrap">{dateTime(listing.createdAt)}</td>
              {admin && (
                <td>
                  <div className="row">
                    <button type="button" onClick={() => setEditing(listing)}>
                      Изменить
                    </button>
                    <ActionButton
                      action={async () => {
                        await api(
                          `/api/listings/${listing.id}/active?active=${!listing.active}&version=${listing.version}`,
                          { method: 'PATCH' },
                        );
                        await invalidate();
                      }}
                    >
                      {listing.active ? 'Отключить' : 'Включить'}
                    </ActionButton>
                  </div>
                </td>
              )}
            </tr>
          ))}
        </Table>
      )}
      {editing && (
        <Dialog
          title={item ? 'Изменить объект' : 'Новый объект'}
          onClose={() => setEditing(null)}
        >
          <Form
            schema={listingSchema}
            defaults={{
              code: item?.code ?? '',
              title: item?.title ?? '',
              category: item?.category ?? '',
              pricePerDay: item?.pricePerDay ?? '',
              description: item?.description ?? '',
            }}
            fields={[
              { name: 'code', label: 'Код', maxLength: 50 },
              { name: 'title', label: 'Название', maxLength: 200 },
              { name: 'category', label: 'Категория', maxLength: 50 },
              { name: 'pricePerDay', label: 'Цена за день', type: 'number' },
              {
                name: 'description',
                label: 'Описание',
                type: 'textarea',
                maxLength: 4000,
              },
            ]}
            onSubmit={async (data) => {
              await api(item ? `/api/listings/${item.id}` : '/api/listings', {
                method: item ? 'PUT' : 'POST',
                body: {
                  ...data,
                  ownerId: item?.ownerId ?? null,
                  active: item?.active ?? true,
                  version: item?.version,
                },
              });
              await invalidate();
              setEditing(null);
            }}
          />
        </Dialog>
      )}
    </>
  );
}
