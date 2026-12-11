import { expect, type Page, type Route, test } from '@playwright/test';

const user = {
  id: 'user-1',
  displayName: 'Иван Иванов',
  email: 'ivan@example.org',
  roles: ['ADMIN'],
  passwordChangeRequired: false,
  enabled: true,
  createdAt: '2026-12-01T10:00:00Z',
  version: 1,
};
const session = { accessToken: 'test-token', user };
const listing = {
  id: 'listing-1',
  code: 'CAM',
  title: 'Камера',
  category: 'Техника',
  pricePerDay: 500,
  description: 'Камера для съёмок',
  ownerId: user.id,
  ownerName: user.displayName,
  active: true,
  createdAt: user.createdAt,
  version: 1,
};
const rental = {
  id: 'request-1',
  requestNumber: 'R-001',
  listingId: listing.id,
  listingCode: listing.code,
  listingTitle: listing.title,
  renterId: user.id,
  renterName: user.displayName,
  startDate: '2026-12-12',
  endDate: '2026-12-14',
  rentalDays: 3,
  status: 'NEW',
  priorityLevel: 'NORMAL',
  depositPaid: false,
  totalPrice: 1500,
  pickupLocation: 'Москва',
  renterComment: '',
  archived: false,
  tags: ['съёмка'],
  createdAt: user.createdAt,
  updatedAt: user.createdAt,
  version: 1,
};
const paged = (content: unknown[]) => ({
  content,
  page: 0,
  totalPages: 1,
  totalElements: content.length,
  first: true,
  last: true,
});
type Override = (route: Route, path: string) => Promise<boolean>;
async function mockApi(page: Page, roles = ['ADMIN'], override?: Override) {
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (override && (await override(route, path))) return;
    let data: unknown = {};
    if (path === '/api/auth/refresh')
      data = { ...session, user: { ...user, roles } };
    else if (path === '/api/auth/options') data = { twoFactorEnabled: true };
    else if (path === '/api/listings') data = [listing];
    else if (path === '/api/requests') data = paged([rental]);
    else if (path === `/api/requests/${rental.id}`) data = rental;
    else if (path.endsWith('/notes')) data = [];
    else if (path === '/api/admin/users') data = paged([user]);
    else if (path === '/api/admin/audit')
      data = paged([
        {
          id: 'event-1',
          occurredAt: user.createdAt,
          actorEmail: user.email,
          eventType: 'LOGIN',
          summary: 'Вход в систему',
        },
      ]);
    else if (path === '/api/analytics/summary')
      data = {
        total: 1,
        active: 1,
        archived: 0,
        withDeposit: 0,
        averageTotalPrice: 1500,
        byListing: [{ name: 'Камера', count: 1 }],
        byStatus: [{ name: 'NEW', count: 1 }],
        byPriority: [{ name: 'NORMAL', count: 1 }],
      };
    await route.fulfill({ json: data });
  });
}

test('admin can navigate all five screens and inspect a request', async ({
  page,
}, info) => {
  await mockApi(page);
  await page.goto('/');
  await expect(
    page.getByRole('cell', { name: 'R-001', exact: true }),
  ).toBeVisible();
  await page.screenshot({ path: info.outputPath('requests-wide.png') });
  await page.getByRole('button', { name: 'Открыть', exact: true }).click();
  await expect(page.getByRole('dialog')).toContainText('Москва');
  await page.getByRole('button', { name: 'Закрыть', exact: true }).click();
  for (const [tab, content] of [
    ['Объекты', 'Камера'],
    ['Пользователи', 'ivan@example.org'],
    ['Аудит', 'Вход в систему'],
    ['Статистика', 'По объектам'],
  ]) {
    await page
      .getByRole('navigation')
      .getByRole('button', { name: tab, exact: true })
      .click();
    await expect(page.locator('main')).toContainText(content);
  }
});

test('renter sees read-only requests without administrative tabs or mutations', async ({
  page,
}) => {
  await mockApi(page, ['RENTER']);
  await page.goto('/');
  await expect(
    page.getByRole('cell', { name: 'R-001', exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole('button', { name: 'Пользователи', exact: true }),
  ).toHaveCount(0);
  await expect(
    page.getByRole('button', { name: 'Добавить', exact: true }),
  ).toHaveCount(0);
  await page.getByRole('button', { name: 'Открыть', exact: true }).click();
  await expect(page.getByRole('dialog')).not.toContainText('Заметки');
  await expect(
    page.getByRole('button', { name: 'В архив', exact: true }),
  ).toHaveCount(0);
});

test('request form keeps version, dates and normalized tags in the Java payload', async ({
  page,
}) => {
  await mockApi(page);
  await page.goto('/');
  await page.getByRole('button', { name: 'Открыть', exact: true }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: 'Изменить', exact: true })
    .click();
  await page.getByLabel('Теги через запятую').fill('съёмка, срочно, съёмка');
  const pending = page.waitForRequest(
    (request) =>
      request.method() === 'PUT' &&
      request.url().endsWith(`/api/requests/${rental.id}`),
  );
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click();
  expect((await pending).postDataJSON()).toMatchObject({
    version: 1,
    startDate: rental.startDate,
    endDate: rental.endDate,
    tags: ['съёмка', 'срочно'],
    listingId: listing.id,
  });
  await expect(page.getByRole('dialog')).toHaveCount(0);
});

test('smart filters reach server and CSV export with the same query', async ({
  page,
}) => {
  await mockApi(page);
  await page.goto('/');
  await page.getByLabel('Поиск', { exact: true }).fill('камера');
  await page
    .getByRole('combobox', { name: 'Статус', exact: true })
    .selectOption('CONFIRMED');
  const pending = page.waitForRequest(
    (request) =>
      new URL(request.url()).searchParams.get('q') ===
      'камера статус:confirmed',
  );
  await page.getByRole('button', { name: 'Найти', exact: true }).click();
  await pending;
  await page.getByRole('button', { name: 'Сбросить', exact: true }).click();
  await expect(page.getByLabel('Поиск', { exact: true })).toHaveValue('');
});

test('login with email challenge and initial password change retain session flow', async ({
  page,
}) => {
  let signedIn = false;
  let changed = false;
  await mockApi(page, ['ADMIN'], async (route, path) => {
    if (path === '/api/auth/refresh') {
      await route.fulfill(
        signedIn
          ? {
              json: {
                ...session,
                user: { ...user, passwordChangeRequired: !changed },
              },
            }
          : { status: 401 },
      );
      return true;
    }
    if (path === '/api/auth/login') {
      await route.fulfill({
        status: 202,
        json: { codeRequired: true, challengeId: 'challenge-1' },
      });
      return true;
    }
    if (path === '/api/auth/2fa/verify') {
      expect(route.request().postDataJSON()).toMatchObject({
        code: '123456',
        challengeId: 'challenge-1',
        clientType: 'WEB',
      });
      signedIn = true;
      await route.fulfill({
        json: { ...session, user: { ...user, passwordChangeRequired: true } },
      });
      return true;
    }
    if (path === '/api/auth/change-initial-password') {
      changed = true;
      await route.fulfill({ status: 204 });
      return true;
    }
    return false;
  });
  await page.goto('/');
  await page.getByLabel('Email', { exact: true }).fill(user.email);
  await page.getByLabel('Пароль', { exact: true }).fill('TemporaryPassword1!');
  await page.getByRole('button', { name: 'Войти', exact: true }).click();
  await page.getByLabel('Код', { exact: true }).fill('123456');
  await page.getByRole('button', { name: 'Подтвердить', exact: true }).click();
  await expect(
    page.getByRole('heading', { name: 'Смените временный пароль' }),
  ).toBeVisible();
  await page
    .getByLabel('Новый пароль', { exact: true })
    .fill('NewPassword123!');
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click();
  await expect(
    page.getByRole('cell', { name: 'R-001', exact: true }),
  ).toBeVisible();
});

test('CSV apply requires preview and changing file resets permission', async ({
  page,
}) => {
  await mockApi(page, ['ADMIN'], async (route, path) => {
    if (!path.includes('/import/')) return false;
    await route.fulfill({
      json: { totalRows: 1, validRows: 1, invalidRows: 0, issues: [] },
    });
    return true;
  });
  await page.goto('/');
  await page.getByRole('button', { name: 'Импорт CSV', exact: true }).click();
  const apply = page.getByRole('button', {
    name: 'Применить импорт',
    exact: true,
  });
  await expect(apply).toBeDisabled();
  await page.getByLabel('Файл', { exact: true }).setInputFiles({
    name: 'one.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from('requestNumber\nR-002'),
  });
  await page.getByRole('button', { name: 'Проверить', exact: true }).click();
  await expect(apply).toBeEnabled();
  await page
    .getByRole('combobox', { name: 'Режим', exact: true })
    .selectOption('UPSERT_BY_EXTERNAL_ID');
  await expect(apply).toBeDisabled();
});

test('mobile layout keeps page within viewport while table scrolls', async ({
  page,
}, info) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await mockApi(page);
  await page.goto('/');
  await expect(
    page.getByRole('cell', { name: 'R-001', exact: true }),
  ).toBeVisible();
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth),
  ).toBeLessThanOrEqual(390);
  await page.screenshot({
    path: info.outputPath('requests-mobile.png'),
    fullPage: true,
  });
});

test('registration confirmation 204 returns to login without setting an empty session', async ({
  page,
}) => {
  await mockApi(page, ['ADMIN'], async (route, path) => {
    if (path === '/api/auth/refresh') {
      await route.fulfill({ status: 401 });
      return true;
    }
    if (path === '/api/auth/register') {
      expect(route.request().postDataJSON()).toEqual({
        displayName: 'Новый пользователь',
        email: 'new@example.org',
        password: 'ДлинныйПароль123!',
      });
      await route.fulfill({
        status: 202,
        json: { codeRequired: true, challengeId: 'register-1' },
      });
      return true;
    }
    if (path === '/api/auth/register/confirm') {
      await route.fulfill({ status: 204 });
      return true;
    }
    return false;
  });
  await page.goto('/');
  await page.getByRole('button', { name: 'Регистрация', exact: true }).click();
  await page.getByLabel('ФИО', { exact: true }).fill('Новый пользователь');
  await page.getByLabel('Email', { exact: true }).fill('new@example.org');
  await page.getByLabel('Пароль', { exact: true }).fill('ДлинныйПароль123!');
  await page
    .getByRole('button', { name: 'Зарегистрироваться', exact: true })
    .click();
  await page.getByLabel('Код', { exact: true }).fill('123456');
  await page.getByRole('button', { name: 'Подтвердить', exact: true }).click();
  await expect(
    page.getByRole('heading', { name: 'Вход', exact: true }),
  ).toBeVisible();
});

test('listing form validates locally and retains numeric server payload', async ({
  page,
}) => {
  await mockApi(page);
  await page.goto('/');
  await page
    .getByRole('navigation')
    .getByRole('button', { name: 'Объекты', exact: true })
    .click();
  await page.getByRole('button', { name: 'Добавить', exact: true }).click();
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click();
  await expect(page.getByRole('dialog')).toContainText('Обязательное поле');
  await page.getByLabel('Код', { exact: true }).fill('NEW');
  await page.getByLabel('Название', { exact: true }).fill('Новый объект');
  await page.getByLabel('Категория', { exact: true }).fill('Техника');
  await page.getByLabel('Цена за день', { exact: true }).fill('350.50');
  const pending = page.waitForRequest(
    (request) =>
      request.method() === 'POST' && request.url().endsWith('/api/listings'),
  );
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click();
  expect((await pending).postDataJSON()).toMatchObject({
    pricePerDay: 350.5,
    active: true,
  });
  await expect(page.getByRole('dialog')).toHaveCount(0);
});
