import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api, params } from '../shared/api';
import type { AuditEvent, Page } from '../shared/types';
import { dateTime, Pager, QueryState, Sort, Table } from '../shared/ui';

export function Audit() {
  const [options, setOptions] = useState({
    page: 0,
    size: 25,
    sort: 'occurred,desc',
  });
  const [q, setQ] = useState('');
  const query = useQuery({
    queryKey: ['audit', options, q],
    queryFn: ({ signal }) =>
      api<Page<AuditEvent>>(`/api/admin/audit?${params({ ...options, q })}`, {
        signal,
      }),
  });
  return (
    <>
      <form
        className="panel row"
        onSubmit={(event) => {
          event.preventDefault();
          setQ(String(new FormData(event.currentTarget).get('q') ?? '').trim());
          setOptions({ ...options, page: 0 });
        }}
      >
        <label>
          Поиск
          <input name="q" defaultValue={q} />
        </label>
        <button type="submit" className="primary">
          Найти
        </button>
        <Sort
          options={options}
          onChange={setOptions}
          variants={[
            ['occurred,desc', 'Сначала новые'],
            ['occurred,asc', 'Сначала старые'],
            ['actor,asc', 'Пользователь'],
            ['event,asc', 'Тип события'],
          ]}
        />
      </form>
      <QueryState query={query} />
      {query.data && (
        <>
          <Table
            headers={[
              'Время',
              'Пользователь',
              'Событие',
              'Тип',
              'UUID',
              'Описание',
              'Correlation ID',
            ]}
            empty={!query.data.content.length}
          >
            {query.data.content.map((event) => (
              <tr key={event.id}>
                <td className="nowrap">{dateTime(event.occurredAt)}</td>
                <td>{event.actorEmail || '—'}</td>
                <td>{event.eventType}</td>
                <td>{event.entityType || '—'}</td>
                <td>{event.entityId || '—'}</td>
                <td>{event.summary}</td>
                <td>{event.correlationId || '—'}</td>
              </tr>
            ))}
          </Table>
          <Pager data={query.data} options={options} onChange={setOptions} />
        </>
      )}
    </>
  );
}
