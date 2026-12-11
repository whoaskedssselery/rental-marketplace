import { describe, expect, test } from 'bun:test';
import {
  buildQuery,
  changePasswordSchema,
  passwordSchema,
  requestSchema,
} from '../src/shared/contracts';

describe('existing Java contracts', () => {
  test('keeps current password bytes and accepts Java-compatible Unicode passwords', () => {
    expect(
      changePasswordSchema.parse({
        currentPassword: 'ValidPassword123 ',
        newPassword: 'NewPassword123!',
      }).currentPassword,
    ).toBe('ValidPassword123 ');
    expect(passwordSchema.safeParse('ДлинныйПароль123!').success).toBe(true);
  });
  test('serializes combined smart filters, retaining quoted values', () => {
    expect(
      buildQuery({
        q: 'камера',
        listing: 'Код 1',
        status: 'CONFIRMED',
        deposit: 'да',
        priority: 'HIGH',
        tag: 'на завтра',
        archived: 'все',
        operator: '>=',
        price: '0',
      }),
    ).toBe(
      'камера "объект:Код 1" статус:confirmed залог:да приоритет:high "тег:на завтра" архив:все цена>=0',
    );
  });
  test('rejects reversed rental dates and normalizes tags', () => {
    const values = {
      listingId: 'listing',
      startDate: '2026-12-12',
      endDate: '2026-12-11',
      status: 'NEW',
      tags: 'one, two, ,one',
      depositPaid: false,
    };
    expect(requestSchema.safeParse(values).success).toBe(false);
    expect(
      requestSchema.parse({ ...values, endDate: '2026-12-13' }).tags,
    ).toEqual(['one', 'two']);
  });
  test('requires server password complexity', () => {
    expect(passwordSchema.safeParse('abcdefghijkl').success).toBe(false);
    expect(passwordSchema.safeParse('ValidPassword1!').success).toBe(true);
  });
});
