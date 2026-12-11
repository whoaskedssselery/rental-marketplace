import { z } from 'zod';

export const STATUS = {
  NEW: 'Новая',
  CONFIRMED: 'Подтверждена',
  ACTIVE: 'В аренде',
  COMPLETED: 'Завершена',
  CANCELLED: 'Отменена',
  REJECTED: 'Отклонена',
} as const;
export const PRIORITY = {
  URGENT: 'Срочный',
  HIGH: 'Высокий',
  NORMAL: 'Обычный',
  LOW: 'Низкий',
  NOT_APPLICABLE: 'Не применяется',
} as const;
export const ROLE = {
  RENTER: 'Арендатор',
  OWNER: 'Владелец',
  ADMIN: 'Администратор',
} as const;
export const passwordSchema = z
  .string()
  .min(12, 'Не менее 12 символов')
  .max(128)
  .regex(/\p{Lu}/u, 'Добавьте заглавную букву')
  .regex(/\p{Ll}/u, 'Добавьте строчную букву')
  .regex(/\p{Nd}/u, 'Добавьте цифру')
  .regex(/[^\p{L}\p{N}]/u, 'Добавьте специальный символ');
const text = (max: number) =>
  z.string().trim().min(1, 'Обязательное поле').max(max);
export const loginSchema = z.object({
  email: z.email('Проверьте email').max(254),
  password: z.string().min(1, 'Обязательное поле').max(128),
});
export const registerSchema = loginSchema.extend({
  displayName: text(160),
  password: passwordSchema,
});
export const codeSchema = z.object({
  code: z.string().regex(/^\d{6}$/, 'Введите 6 цифр из письма'),
});
export const changePasswordSchema = z.object({
  currentPassword: loginSchema.shape.password,
  newPassword: passwordSchema,
});
export const initialPasswordSchema = z.object({ newPassword: passwordSchema });
export const requestSchema = z
  .object({
    requestNumber: z.string().max(100).default(''),
    listingId: text(100),
    renterId: z.string().default(''),
    startDate: z.iso.date('Укажите дату начала'),
    endDate: z.iso.date('Укажите дату окончания'),
    status: z.enum([
      'NEW',
      'CONFIRMED',
      'ACTIVE',
      'COMPLETED',
      'CANCELLED',
      'REJECTED',
    ]),
    pickupLocation: z.string().max(200).default(''),
    renterComment: z.string().max(1000).default(''),
    depositPaid: z.boolean().default(false),
    tags: z
      .string()
      .transform((value) => [
        ...new Set(
          value
            .split(',')
            .map((t) => t.trim())
            .filter(Boolean),
        ),
      ])
      .pipe(z.array(text(50)).max(20, 'Не более 20 тегов')),
  })
  .refine((value) => value.endDate >= value.startDate, {
    path: ['endDate'],
    message: 'Окончание не раньше начала',
  });
export const listingSchema = z.object({
  code: text(50),
  title: text(200),
  category: text(50),
  description: z.string().max(4000),
  pricePerDay: z.coerce.number().min(0.01).max(9999999.99),
});
export const noteSchema = z.object({ body: text(4000), pinned: z.boolean() });
const userFields = {
  displayName: text(160),
  email: z.email('Проверьте email').max(254),
  roles: z
    .array(z.enum(['RENTER', 'OWNER', 'ADMIN']))
    .min(1, 'Выберите хотя бы одну роль'),
};
export const createUserSchema = z.object({
  ...userFields,
  temporaryPassword: passwordSchema,
});
export const updateUserSchema = z.object({
  ...userFields,
  enabled: z.boolean(),
});
export const resetPasswordSchema = z.object({
  temporaryPassword: passwordSchema,
});
export const bulkSchema = z
  .object({
    action: z.enum([
      'ARCHIVE',
      'RESTORE',
      'SET_STATUS',
      'ADD_TAG',
      'REMOVE_TAG',
    ]),
    status: z.string(),
    tag: z.string().max(50),
  })
  .refine((v) => v.action !== 'SET_STATUS' || v.status in STATUS, {
    path: ['status'],
    message: 'Выберите статус',
  })
  .refine(
    (v) => !['ADD_TAG', 'REMOVE_TAG'].includes(v.action) || !!v.tag.trim(),
    { path: ['tag'], message: 'Укажите тег' },
  );

export function buildQuery(f: Record<string, string>): string {
  const quote = (token: string) =>
    /\s/.test(token) ? `"${token.replaceAll('"', '')}"` : token;
  return [
    f.q?.trim(),
    f.listing && quote(`объект:${f.listing}`),
    f.status && `статус:${f.status.toLowerCase()}`,
    f.deposit && `залог:${f.deposit}`,
    f.priority && `приоритет:${f.priority.toLowerCase()}`,
    f.tag && quote(`тег:${f.tag}`),
    f.archived && `архив:${f.archived}`,
    f.price && `цена${f.operator || '>='}${f.price}`,
  ]
    .filter(Boolean)
    .join(' ');
}
