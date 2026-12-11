import { zodResolver } from '@hookform/resolvers/zod';
import { type UseQueryResult, useMutation } from '@tanstack/react-query';
import { type ReactNode, useEffect, useId, useRef } from 'react';
import { type FieldValues, type Resolver, useForm } from 'react-hook-form';
import type { z } from 'zod';
import { ApiError } from './api';
import type { Page } from './types';

export const money = (value: number | null | undefined) =>
  value == null
    ? '—'
    : `${Number(value).toLocaleString('ru-RU', { minimumFractionDigits: 2 })} руб.`;
export const date = (value: string) =>
  value ? value.split('-').reverse().join('.') : '';
export const dateTime = (value: string) =>
  value
    ? new Date(value).toLocaleString('ru-RU', {
        dateStyle: 'short',
        timeStyle: 'short',
      })
    : '';
export function ErrorBox({ error }: { error: unknown }) {
  return error ? (
    <div className="error" role="alert">
      {error instanceof Error ? error.message : String(error)}
    </div>
  ) : null;
}
export function QueryState({
  query,
}: {
  query: Pick<UseQueryResult, 'isPending' | 'error' | 'refetch'>;
}) {
  if (query.error)
    return (
      <>
        <ErrorBox error={query.error} />
        <button type="button" onClick={() => void query.refetch()}>
          Повторить
        </button>
      </>
    );
  return query.isPending ? (
    <div className="muted" role="status">
      Загрузка…
    </div>
  ) : null;
}
export function ActionButton({
  children,
  action,
  className = '',
  disabled = false,
}: {
  children: ReactNode;
  action: () => Promise<unknown>;
  className?: string;
  disabled?: boolean;
}) {
  const mutation = useMutation({ mutationFn: action });
  return (
    <>
      <button
        type="button"
        className={className}
        disabled={disabled || mutation.isPending}
        onClick={() => mutation.mutate()}
      >
        {mutation.isPending ? 'Выполняется…' : children}
      </button>
      <ErrorBox error={mutation.error} />
    </>
  );
}
export function Dialog({
  title,
  children,
  onClose,
}: {
  title: string;
  children: ReactNode;
  onClose: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);
  return (
    <dialog ref={ref} aria-labelledby={id} onCancel={onClose}>
      <div className="dialog-body">
        <h2 id={id}>{title}</h2>
        {children}
        <div className="row">
          <span className="spacer" />
          <button type="button" onClick={onClose}>
            Закрыть
          </button>
        </div>
      </div>
    </dialog>
  );
}
export interface Field {
  name: string;
  label: string;
  type?:
    | 'text'
    | 'email'
    | 'password'
    | 'date'
    | 'number'
    | 'checkbox'
    | 'textarea'
    | 'select'
    | 'roles';
  options?: [string, string][];
  maxLength?: number;
  autoComplete?: string;
}
export function Form({
  schema,
  fields,
  defaults,
  onSubmit,
  submitText = 'Сохранить',
  className = 'grid',
}: {
  schema: z.ZodType;
  fields: Field[];
  defaults: Record<string, unknown>;
  onSubmit: (data: FieldValues) => Promise<unknown>;
  submitText?: string;
  className?: string;
}) {
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors, isSubmitting },
  } = useForm({
    defaultValues: defaults,
    resolver: zodResolver(
      schema as z.ZodType<FieldValues, FieldValues>,
    ) as Resolver<FieldValues>,
  });
  const prefix = useId();
  async function submit(data: FieldValues) {
    try {
      await onSubmit(data);
    } catch (error) {
      if (error instanceof ApiError)
        for (const [name, message] of Object.entries(error.validationErrors))
          setError(name, { message });
      setError('root', {
        message: error instanceof Error ? error.message : String(error),
      });
    }
  }
  return (
    <form onSubmit={handleSubmit(submit)} noValidate>
      <fieldset disabled={isSubmitting} className={className}>
        {fields.map((f) => {
          const id = `${prefix}-${f.name}`;
          const error = errors[f.name];
          const common = {
            id,
            ...register(f.name),
            'aria-invalid': !!error,
            'aria-describedby': error ? `${id}-error` : undefined,
          };
          if (f.type === 'roles')
            return (
              <fieldset key={f.name}>
                <legend>{f.label}</legend>
                <div className="row">
                  {f.options?.map(([value, label]) => (
                    <label className="check" key={value}>
                      <input
                        type="checkbox"
                        value={value}
                        {...register(f.name)}
                      />
                      {label}
                    </label>
                  ))}
                </div>
                {error && (
                  <span className="field-error">{String(error.message)}</span>
                )}
              </fieldset>
            );
          return (
            <div key={f.name} className="field">
              {f.type === 'checkbox' ? (
                <label className="check" htmlFor={id}>
                  <input {...common} type="checkbox" />
                  {f.label}
                </label>
              ) : (
                <>
                  <label htmlFor={id}>{f.label}</label>
                  {f.type === 'select' ? (
                    <select {...common}>
                      {f.options?.map(([value, label]) => (
                        <option key={value} value={value}>
                          {label}
                        </option>
                      ))}
                    </select>
                  ) : f.type === 'textarea' ? (
                    <textarea {...common} maxLength={f.maxLength} />
                  ) : (
                    <input
                      {...common}
                      type={f.type || 'text'}
                      autoComplete={f.autoComplete}
                      maxLength={f.maxLength}
                      step={f.type === 'number' ? '0.01' : undefined}
                    />
                  )}
                </>
              )}
              {error && (
                <span id={`${id}-error`} className="field-error">
                  {String(error.message)}
                </span>
              )}
            </div>
          );
        })}
      </fieldset>
      <ErrorBox error={errors.root?.message} />
      <div className="row form-actions">
        <span className="spacer" />
        <button type="submit" className="primary" disabled={isSubmitting}>
          {isSubmitting ? 'Сохранение…' : submitText}
        </button>
      </div>
    </form>
  );
}
export function Table({
  headers,
  children,
  empty = false,
  emptyText = 'Нет записей',
}: {
  headers: string[];
  children: ReactNode;
  empty?: boolean;
  emptyText?: string;
}) {
  return (
    <div className="table-wrap">
      <table>
        <thead>
          <tr>
            {headers.map((title) => (
              <th key={title} scope="col">
                {title}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {empty ? (
            <tr>
              <td className="empty" colSpan={headers.length}>
                {emptyText}
              </td>
            </tr>
          ) : (
            children
          )}
        </tbody>
      </table>
    </div>
  );
}
export interface Paging {
  page: number;
  size: number;
  sort: string;
}
export function Pager({
  data,
  options,
  onChange,
}: {
  data: Page<unknown>;
  options: Paging;
  onChange: (value: Paging) => void;
}) {
  return (
    <div className="row pagination">
      <button
        type="button"
        disabled={data.first}
        onClick={() => onChange({ ...options, page: data.page - 1 })}
      >
        Назад
      </button>
      <span
        className="muted pagination-count"
        aria-live="polite"
        aria-atomic="true"
      >
        {data.page + 1} из {Math.max(data.totalPages, 1)}
      </span>
      <button
        type="button"
        disabled={data.last}
        onClick={() => onChange({ ...options, page: data.page + 1 })}
      >
        Вперёд
      </button>
      <span className="spacer" />
      <select
        aria-label="Строк на странице"
        value={options.size}
        onChange={(event) =>
          onChange({ ...options, page: 0, size: Number(event.target.value) })
        }
      >
        {[10, 25, 50, 100].map((size) => (
          <option key={size}>{size}</option>
        ))}
      </select>
    </div>
  );
}
export function Sort({
  options,
  variants,
  onChange,
}: {
  options: Paging;
  variants: [string, string][];
  onChange: (value: Paging) => void;
}) {
  return (
    <label>
      Сортировка
      <select
        value={options.sort}
        onChange={(event) =>
          onChange({ ...options, page: 0, sort: event.target.value })
        }
      >
        {variants.map(([value, title]) => (
          <option key={value} value={value}>
            {title}
          </option>
        ))}
      </select>
    </label>
  );
}
