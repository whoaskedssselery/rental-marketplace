import { useQuery } from '@tanstack/react-query';
import { api } from '../shared/api';
import { PRIORITY, STATUS } from '../shared/contracts';
import type { Analytics, NamedCount } from '../shared/types';
import { money, QueryState } from '../shared/ui';

export function Statistics() {
  const query = useQuery({
    queryKey: ['statistics'],
    queryFn: ({ signal }) =>
      api<Analytics>('/api/analytics/summary', { signal }),
  });
  const data = query.data;
  const group = (rows: NamedCount[], names: Record<string, string> = {}) =>
    rows.map(
      (row) =>
        [names[row.name] ?? row.name, row.count] as [string, string | number],
    );
  const sections: [string, [string, string | number][]][] = data
    ? [
        [
          'Заявки',
          [
            ['Всего', data.total],
            ['Активные', data.active],
            ['В архиве', data.archived],
            ['С залогом', data.withDeposit],
            ['Средняя сумма', money(data.averageTotalPrice)],
          ],
        ],
        ['По объектам', group(data.byListing)],
        ['По статусам', group(data.byStatus, STATUS)],
        ['По приоритетам', group(data.byPriority, PRIORITY)],
      ]
    : [];
  return (
    <>
      <QueryState query={query} />
      <div className="stats">
        {sections.map(([title, rows]) => (
          <section key={title} className="panel">
            <h2>{title}</h2>
            {rows.length ? (
              rows.map(([name, value]) => (
                <div key={name} className="stat-row">
                  <span>{name}</span>
                  <span>{value}</span>
                </div>
              ))
            ) : (
              <div className="muted">Нет данных</div>
            )}
          </section>
        ))}
      </div>
    </>
  );
}
