import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { api, apiResponse, invalidate, params } from '../shared/api';
import { buildQuery, bulkSchema, PRIORITY, STATUS } from '../shared/contracts';
import type { BulkResult, Listing, Page, RentalRequest } from '../shared/types';
import {
  ActionButton,
  Dialog,
  date,
  Form,
  money,
  Pager,
  type Paging,
  QueryState,
  Sort,
  Table,
} from '../shared/ui';
import { CsvImport } from './CsvImport';
import { RequestDetails } from './RequestDetails';
import { RequestForm } from './RequestForm';

type Modal =
  | { type: 'details'; id: string }
  | { type: 'edit'; item?: RentalRequest }
  | { type: 'bulk' | 'import' }
  | { type: 'result'; result: BulkResult };
export function Requests({
  canEdit,
  admin,
}: {
  canEdit: boolean;
  admin: boolean;
}) {
  const [options, setOptions] = useState<Paging>({
    page: 0,
    size: 25,
    sort: 'created,desc',
  });
  const [filter, setFilter] = useState<Record<string, string>>({});
  const [filterKey, setFilterKey] = useState(0);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [modal, setModal] = useState<Modal | null>(null);
  const q = buildQuery(filter);
  const query = useQuery({
    queryKey: ['requests', options, q],
    queryFn: ({ signal }) =>
      api<Page<RentalRequest>>(`/api/requests?${params({ ...options, q })}`, {
        signal,
      }),
  });
  const listings = useQuery({
    queryKey: ['listings'],
    queryFn: ({ signal }) => api<Listing[]>('/api/listings', { signal }),
  });
  function changeOptions(value: Paging) {
    setOptions(value);
    setSelected(new Set());
  }
  const close = () => setModal(null);
  const title =
    modal?.type === 'details'
      ? 'Заявка'
      : modal?.type === 'edit'
        ? modal.item
          ? 'Изменить заявку'
          : 'Новая заявка'
        : modal?.type === 'bulk'
          ? `Массовая операция (${selected.size})`
          : modal?.type === 'import'
            ? 'Импорт CSV'
            : 'Результат';
  return (
    <>
      <form
        key={filterKey}
        className="panel row"
        onSubmit={(event) => {
          event.preventDefault();
          setFilter(
            Object.fromEntries(new FormData(event.currentTarget)) as Record<
              string,
              string
            >,
          );
          changeOptions({ ...options, page: 0 });
        }}
      >
        <label>
          Поиск
          <input
            name="q"
            defaultValue={filter.q}
            placeholder="номер, объект, арендатор"
          />
        </label>
        <label>
          Объект
          <select name="listing" defaultValue={filter.listing}>
            <option value="">Все</option>
            {listings.data?.map((listing) => (
              <option key={listing.id} value={listing.code}>
                {listing.title}
              </option>
            ))}
          </select>
        </label>
        <label>
          Статус
          <select name="status" defaultValue={filter.status}>
            <option value="">Все</option>
            {Object.entries(STATUS).map(([value, name]) => (
              <option key={value} value={value}>
                {name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Залог
          <select name="deposit" defaultValue={filter.deposit}>
            <option value="">Все</option>
            <option value="да">Внесён</option>
            <option value="нет">Не внесён</option>
          </select>
        </label>
        <label>
          Приоритет
          <select name="priority" defaultValue={filter.priority}>
            <option value="">Все</option>
            {Object.entries(PRIORITY).map(([value, name]) => (
              <option key={value} value={value}>
                {name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Тег
          <input name="tag" defaultValue={filter.tag} />
        </label>
        <label>
          Записи
          <select name="archived" defaultValue={filter.archived}>
            <option value="">Активные</option>
            <option value="да">Архив</option>
            <option value="все">Все</option>
          </select>
        </label>
        <label>
          Сумма
          <select name="operator" defaultValue={filter.operator || '>='}>
            {['>=', '<=', '>', '<', '='].map((value) => (
              <option key={value}>{value}</option>
            ))}
          </select>
        </label>
        <label>
          Значение
          <input
            name="price"
            type="number"
            min="0"
            step="0.01"
            defaultValue={filter.price}
          />
        </label>
        <button type="submit" className="primary">
          Найти
        </button>
        <button
          type="button"
          onClick={() => {
            setFilter({});
            setFilterKey(filterKey + 1);
            changeOptions({ ...options, page: 0 });
          }}
        >
          Сбросить
        </button>
        <Sort
          options={options}
          onChange={changeOptions}
          variants={[
            ['created,desc', 'Сначала новые'],
            ['created,asc', 'Сначала старые'],
            ['price,desc', 'Сумма по убыванию'],
            ['price,asc', 'Сумма по возрастанию'],
            ['start,asc', 'Дата начала'],
            ['listing,asc', 'Название объекта'],
            ['status,asc', 'Статус'],
            ['priority,asc', 'Приоритет'],
            ['number,asc', 'Номер'],
          ]}
        />
      </form>
      <QueryState query={query} />
      <QueryState query={listings} />
      {canEdit && (
        <div className="row">
          <button
            type="button"
            className="primary"
            onClick={() => setModal({ type: 'edit' })}
          >
            Добавить
          </button>
          <button
            type="button"
            disabled={!selected.size}
            onClick={() => setModal({ type: 'bulk' })}
          >
            Массовая операция ({selected.size})
          </button>
          <button type="button" onClick={() => setModal({ type: 'import' })}>
            Импорт CSV
          </button>
          <ActionButton
            action={async () => {
              const response = await apiResponse(
                `/api/requests/export?${params({ q })}`,
              );
              const url = URL.createObjectURL(await response.blob());
              const link = document.createElement('a');
              link.href = url;
              link.download = 'rental-requests.csv';
              link.click();
              setTimeout(() => URL.revokeObjectURL(url), 1000);
            }}
          >
            Экспорт CSV
          </ActionButton>
        </div>
      )}
      {query.data && (
        <>
          <Table
            headers={[
              ...(canEdit ? ['Выбор'] : []),
              'Номер',
              'Объект',
              'Арендатор',
              'Начало',
              'Конец',
              'Статус',
              'Приоритет',
              'Залог',
              'Сумма',
              'Теги',
              'Действия',
            ]}
            empty={!query.data.content.length}
            emptyText="Заявки не найдены"
          >
            {query.data.content.map((item) => (
              <tr
                key={item.id}
                className={selected.has(item.id) ? 'selected' : undefined}
              >
                {canEdit && (
                  <td>
                    <input
                      type="checkbox"
                      aria-label={`Выбрать ${item.requestNumber}`}
                      checked={selected.has(item.id)}
                      onChange={(event) => {
                        const next = new Set(selected);
                        if (event.target.checked) next.add(item.id);
                        else next.delete(item.id);
                        setSelected(next);
                      }}
                    />
                  </td>
                )}
                <td className="nowrap">{item.requestNumber}</td>
                <td>{item.listingTitle}</td>
                <td>{item.renterName}</td>
                <td className="nowrap">{date(item.startDate)}</td>
                <td className="nowrap">{date(item.endDate)}</td>
                <td className="nowrap">
                  <span
                    className={`status status-${item.status.toLowerCase()}`}
                  >
                    {STATUS[item.status]}
                  </span>
                </td>
                <td>{PRIORITY[item.priorityLevel]}</td>
                <td>{item.depositPaid ? 'Да' : 'Нет'}</td>
                <td className="numeric">{money(item.totalPrice)}</td>
                <td>{item.tags.join(', ')}</td>
                <td>
                  <button
                    type="button"
                    onClick={() => setModal({ type: 'details', id: item.id })}
                  >
                    Открыть
                  </button>
                </td>
              </tr>
            ))}
          </Table>
          <Pager data={query.data} options={options} onChange={changeOptions} />
        </>
      )}
      {modal && (
        <Dialog key={modal.type} title={title} onClose={close}>
          {modal.type === 'details' && (
            <RequestDetails
              id={modal.id}
              canEdit={canEdit}
              admin={admin}
              onClose={close}
              onEdit={(item) => setModal({ type: 'edit', item })}
            />
          )}
          {modal.type === 'edit' && (
            <RequestForm item={modal.item} onDone={close} />
          )}
          {modal.type === 'import' && <CsvImport />}
          {modal.type === 'bulk' && (
            <Form
              schema={bulkSchema}
              defaults={{ action: 'ARCHIVE', status: '', tag: '' }}
              fields={[
                {
                  name: 'action',
                  label: 'Действие',
                  type: 'select',
                  options: [
                    ['ARCHIVE', 'В архив'],
                    ['RESTORE', 'Восстановить'],
                    ['SET_STATUS', 'Изменить статус'],
                    ['ADD_TAG', 'Добавить тег'],
                    ['REMOVE_TAG', 'Убрать тег'],
                  ],
                },
                {
                  name: 'status',
                  label: 'Новый статус (для изменения статуса)',
                  type: 'select',
                  options: [['', '—'], ...Object.entries(STATUS)],
                },
                {
                  name: 'tag',
                  label: 'Тег (для операций с тегом)',
                  maxLength: 50,
                },
              ]}
              submitText="Выполнить"
              onSubmit={async (data) => {
                const result = await api<BulkResult>('/api/requests/bulk', {
                  method: 'POST',
                  body: {
                    ...data,
                    status: data.status || null,
                    tag: data.tag || null,
                    ids: [...selected],
                  },
                });
                setSelected(new Set());
                await invalidate();
                setModal({ type: 'result', result });
              }}
            />
          )}
          {modal.type === 'result' && (
            <>
              <div>
                Успешно: {modal.result.succeeded} из {modal.result.requested}
              </div>
              {modal.result.failures.map((failure) => (
                <div className="error" key={failure.id}>
                  {failure.id}: {failure.message}
                </div>
              ))}
            </>
          )}
        </Dialog>
      )}
    </>
  );
}
