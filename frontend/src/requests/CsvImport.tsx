import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { api, invalidate } from '../shared/api';
import type { ImportResult } from '../shared/types';
import { ErrorBox } from '../shared/ui';

export function CsvImport() {
  const [file, setFile] = useState<File | null>(null);
  const [mode, setMode] = useState('CREATE_ONLY');
  const [previewed, setPreviewed] = useState(false);
  const mutation = useMutation({
    mutationFn: async (step: 'preview' | 'apply') => {
      if (!file) throw new Error('Выберите CSV-файл');
      const body = new FormData();
      body.append('file', file);
      const result = await api<ImportResult>(
        `/api/requests/import/${step}?mode=${mode}`,
        { method: 'POST', body },
      );
      setPreviewed(step === 'preview' && (result.validRows ?? 0) > 0);
      if (step === 'apply') await invalidate();
      return result;
    },
  });
  function reset() {
    mutation.reset();
    setPreviewed(false);
  }
  const result = mutation.data;
  return (
    <>
      <p className="muted">
        Колонки: requestNumber, listingCode, renterEmail, startDate, endDate,
        status, depositPaid, pickupLocation, renterComment, tags
      </p>
      <fieldset disabled={mutation.isPending} className="grid">
        <label>
          Файл
          <input
            type="file"
            accept=".csv"
            onChange={(event) => {
              setFile(event.target.files?.[0] ?? null);
              reset();
            }}
          />
        </label>
        <label>
          Режим
          <select
            value={mode}
            onChange={(event) => {
              setMode(event.target.value);
              reset();
            }}
          >
            <option value="CREATE_ONLY">Только новые</option>
            <option value="UPSERT_BY_EXTERNAL_ID">Обновлять по номеру</option>
          </select>
        </label>
      </fieldset>
      <ErrorBox error={mutation.error} />
      {result && (
        <>
          <div className="info" role="status">
            {result.validRows !== undefined
              ? `Строк: ${result.totalRows}, корректных: ${result.validRows}, с ошибками: ${result.invalidRows}`
              : `Создано: ${result.created}, обновлено: ${result.updated}, пропущено: ${result.skipped}`}
          </div>
          {result.issues.map((issue) => (
            <div
              className="note"
              key={`${issue.row}-${issue.field}-${issue.message}`}
            >
              Строка {issue.row}, {issue.field}: {issue.message}
            </div>
          ))}
        </>
      )}
      <div className="row">
        <button
          type="button"
          disabled={mutation.isPending}
          onClick={() => mutation.mutate('preview')}
        >
          Проверить
        </button>
        <button
          type="button"
          className="primary"
          disabled={!previewed || mutation.isPending}
          onClick={() => {
            setPreviewed(false);
            mutation.mutate('apply');
          }}
        >
          Применить импорт
        </button>
      </div>
    </>
  );
}
