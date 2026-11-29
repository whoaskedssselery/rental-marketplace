'use strict';

// Веб-клиент REST API. Данные выводятся только через textContent (без innerHTML),
// access-токен живёт в памяти, refresh-токен — в HttpOnly cookie.

const STATUS = { NEW: 'Новая', CONFIRMED: 'Подтверждена', ACTIVE: 'В аренде', COMPLETED: 'Завершена', CANCELLED: 'Отменена', REJECTED: 'Отклонена' };
const STATUS_QUERY = { NEW: 'new', CONFIRMED: 'confirmed', ACTIVE: 'active', COMPLETED: 'completed', CANCELLED: 'cancelled', REJECTED: 'rejected' };
const PRIORITY = { URGENT: 'Срочный', HIGH: 'Высокий', NORMAL: 'Обычный', LOW: 'Низкий', NOT_APPLICABLE: 'Не применяется' };
const ROLE = { RENTER: 'Арендатор', OWNER: 'Владелец', ADMIN: 'Администратор' };

const state = {
  token: null, user: null, tab: 'requests', listings: [], selected: new Set(),
  requests: { page: 0, size: 25, sort: 'created,desc', q: '', filter: {} },
  users: { page: 0, size: 25, sort: 'email,asc' },
  audit: { page: 0, size: 25, sort: 'occurred,desc', q: '' },
};

const app = document.getElementById('app');
const dialog = document.getElementById('dialog');

/* ---------- DOM ---------- */

function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (value === undefined || value === null || value === false) continue;
    if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else if (key === 'class') node.className = value;
    else if (key in node) node[key] = value;
    else node.setAttribute(key, value);
  }
  node.append(...children.flat().filter(c => c !== null && c !== undefined && c !== false));
  return node;
}

const button = (text, onclick, cls = '') => el('button', { type: 'button', class: cls, onclick: () => run(onclick) }, text);
const field = (label, control) => el('label', {}, label, control);
const input = (name, value = '', props = {}) => el('input', { name, value: value ?? '', ...props });
const check = (name, text, checked) => el('label', { class: 'check' }, el('input', { type: 'checkbox', name, checked }), text);

function select(name, options, value = '', props = {}) {
  const node = el('select', { name, ...props }, options.map(([v, t]) => el('option', { value: v }, t)));
  node.value = value ?? '';
  return node;
}

function table(headers, rows, emptyText = 'Нет записей') {
  return el('div', { class: 'table-wrap' }, el('table', {},
    el('thead', {}, el('tr', {}, headers.map(h => el('th', {}, h)))),
    el('tbody', {}, rows.length ? rows : el('tr', {}, el('td', { class: 'empty', colSpan: headers.length }, emptyText)))));
}

const money = v => v === undefined || v === null ? '—' : Number(v).toLocaleString('ru-RU', { minimumFractionDigits: 2 }) + ' руб.';
const date = v => v ? v.split('-').reverse().join('.') : '';
const dateTime = v => v ? new Date(v).toLocaleString('ru-RU', { dateStyle: 'short', timeStyle: 'short' }) : '';
const canEdit = () => state.user.roles.some(r => r === 'OWNER' || r === 'ADMIN');
const isAdmin = () => state.user.roles.includes('ADMIN');

function notify(message, isError = false) {
  const bar = document.getElementById('status');
  if (!bar) return;
  bar.textContent = message;
  bar.className = isError ? 'status-bar error' : 'status-bar';
}

/** Выполняет действие и показывает ошибку там, где пользователь сейчас находится. */
async function run(action) {
  try {
    await action();
  } catch (error) {
    const box = dialog.open ? dialog.querySelector('.form-error') : null;
    if (box) { box.textContent = error.message; box.hidden = false; }
    else notify(error.message, true);
  }
}

/* ---------- API ---------- */

async function send(path, options) {
  const headers = { ...options.headers };
  if (state.token) headers.Authorization = 'Bearer ' + state.token;
  let body = options.body;
  if (body !== undefined && !(body instanceof FormData)) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(body);
  }
  return fetch(path, { method: options.method || 'GET', headers, body, credentials: 'same-origin' });
}

let refreshing = null;
function refresh() {
  refreshing ??= fetch('/api/auth/refresh', { method: 'POST', credentials: 'same-origin' })
    .then(async response => {
      if (!response.ok) return false;
      const data = await response.json();
      state.token = data.accessToken;
      state.user = data.user;
      return true;
    })
    .finally(() => { refreshing = null; });
  return refreshing;
}

async function api(path, options = {}) {
  let response = await send(path, options);
  if (response.status === 401 && state.token && !path.startsWith('/api/auth/login')) {
    if (await refresh()) response = await send(path, options);
    else { logoutLocally(); throw new Error('Сессия истекла, войдите заново'); }
  }
  if (!response.ok) {
    const error = await response.json().catch(() => ({}));
    const details = Object.entries(error.validationErrors || {}).map(([k, v]) => `${k}: ${v}`).join('; ');
    throw new Error([error.message || `Ошибка ${response.status}`, details].filter(Boolean).join('. '));
  }
  if (options.raw) return response;
  return response.status === 204 ? null : response.json();
}

/* ---------- Вход и пароль ---------- */

function authScreen(title, hint, fields, submitText, onSubmit) {
  const error = el('div', { class: 'error', hidden: true });
  const form = el('form', {
    class: 'auth',
    onsubmit: async event => {
      event.preventDefault();
      error.hidden = true;
      try { await onSubmit(Object.fromEntries(new FormData(form))); }
      catch (e) { error.textContent = e.message; error.hidden = false; }
    },
  }, el('h1', {}, title), el('div', { class: 'muted' }, hint), fields,
    el('button', { type: 'submit', class: 'primary' }, submitText), error);
  app.replaceChildren(form);
}

/** Экран ввода шестизначного кода из письма. */
function showCode(challengeId, hint, path, done) {
  authScreen('Код из письма', hint, [
    field('Код', input('code', '', { required: true, inputMode: 'numeric', maxLength: 6, minLength: 6, autocomplete: 'one-time-code' })),
    button('Назад ко входу', showLogin, 'quiet'),
  ], 'Подтвердить', async data => {
    await done(await api(path, { method: 'POST', body: { challengeId, code: data.code.trim(), clientType: 'WEB' } }));
  });
}

async function signedIn(result) {
  state.token = result.accessToken;
  state.user = result.user;
  await start();
}

function showRegister() {
  authScreen('Регистрация', 'На указанный email придёт код подтверждения.', [
    field('ФИО', input('displayName', '', { required: true, maxLength: 160 })),
    field('Email', input('email', '', { type: 'email', required: true })),
    field('Пароль (от 12 символов, A-z, цифра, спецсимвол)', input('password', '', { type: 'password', required: true, autocomplete: 'new-password' })),
    button('Назад ко входу', showLogin, 'quiet'),
  ], 'Зарегистрироваться', async data => {
    const challenge = await api('/api/auth/register', { method: 'POST', body: data });
    showCode(challenge.challengeId, 'Введите код, отправленный на ' + data.email, '/api/auth/register/confirm', async () => {
      await showLogin();
    });
  });
}

async function showLogin() {
  const { twoFactorEnabled } = await api('/api/auth/options').catch(() => ({}));
  authScreen('Вход', 'Маркетплейс аренды', [
    field('Email', input('email', '', { type: 'email', required: true, autocomplete: 'username' })),
    field('Пароль', input('password', '', { type: 'password', required: true, autocomplete: 'current-password' })),
    twoFactorEnabled ? button('Регистрация', showRegister, 'quiet') : '',
  ], 'Войти', async data => {
    const result = await api('/api/auth/login', { method: 'POST', body: { ...data, clientType: 'WEB' } });
    if (!result.codeRequired) return signedIn(result);
    showCode(result.challengeId, 'Введите код, отправленный на ' + data.email, '/api/auth/2fa/verify', signedIn);
  });
}

function showInitialPassword() {
  authScreen('Смените временный пароль', 'Не менее 12 символов: заглавная и строчная буквы, цифра и специальный символ.', [
    field('Новый пароль', input('newPassword', '', { type: 'password', required: true, autocomplete: 'new-password' })),
  ], 'Сохранить', async data => {
    await api('/api/auth/change-initial-password', { method: 'POST', body: data });
    // Новый access-токен без признака временного пароля (и cookie для Swagger).
    await refresh();
    await start();
  });
}

function logoutLocally() {
  state.token = null;
  state.user = null;
  dialog.close();
  showLogin();
}

async function logout() {
  await api('/api/auth/logout', { method: 'POST' });
  logoutLocally();
}

function changePassword() {
  openForm('Смена пароля', [
    field('Текущий пароль', input('currentPassword', '', { type: 'password', required: true })),
    field('Новый пароль', input('newPassword', '', { type: 'password', required: true })),
  ], async data => {
    await api('/api/auth/change-password', { method: 'POST', body: data });
    logoutLocally();
  });
}

/* ---------- Диалоги ---------- */

function openDialog(...content) {
  dialog.replaceChildren(el('div', { class: 'dialog-body' }, content));
  if (!dialog.open) dialog.showModal();
}

function openForm(title, fields, onSave, saveText = 'Сохранить') {
  const form = el('form', {
    class: 'dialog-body',
    onsubmit: event => {
      event.preventDefault();
      run(async () => {
        const data = Object.fromEntries(new FormData(form));
        for (const box of form.querySelectorAll('input[type=checkbox]')) data[box.name] = box.checked;
        await onSave(data, form);
      });
    },
  }, el('h2', {}, title), fields, el('div', { class: 'error form-error', hidden: true }),
    el('div', { class: 'row' }, el('span', { class: 'spacer' }), button('Отмена', () => dialog.close()),
      el('button', { type: 'submit', class: 'primary' }, saveText)));
  dialog.replaceChildren(form);
  if (!dialog.open) dialog.showModal();
}

async function saved(message) {
  dialog.close();
  await render();
  notify(message);
}

/* ---------- Каркас ---------- */

const TABS = [
  ['requests', 'Заявки', () => true, renderRequests],
  ['listings', 'Объекты', () => true, renderListings],
  ['users', 'Пользователи', isAdmin, renderUsers],
  ['audit', 'Аудит', isAdmin, renderAudit],
  ['statistics', 'Статистика', () => true, renderStatistics],
];

async function start() {
  if (state.user.passwordChangeRequired) return showInitialPassword();
  state.tab = 'requests';
  await render();
}

async function render() {
  const tab = TABS.find(t => t[0] === state.tab && t[2]()) || TABS[0];
  const content = el('div', { class: 'page' }, el('div', { class: 'muted' }, 'Загрузка…'));
  app.replaceChildren(
    el('div', { class: 'toolbar' }, el('h1', {}, 'Маркетплейс аренды'), el('span', { class: 'spacer' }),
      button('Обновить', render),
      isAdmin() && el('a', { class: 'button', href: '/swagger-ui.html', target: '_blank', rel: 'noopener' }, 'Swagger'),
      el('span', { class: 'muted', title: state.user.roles.map(r => ROLE[r]).join(', ') }, state.user.displayName),
      button('Пароль', changePassword, 'quiet'), button('Выйти', logout, 'quiet')),
    el('nav', { class: 'tabs' }, TABS.filter(t => t[2]()).map(([id, title]) =>
      el('button', { type: 'button', 'aria-current': String(id === tab[0]), onclick: () => { state.tab = id; state.selected.clear(); run(render); } }, title))),
    content,
    el('div', { id: 'status', class: 'status-bar' }, 'Готово'));
  await run(async () => content.replaceChildren(...await tab[3]()));
}

function pager(options, page) {
  const go = number => { options.page = number; state.selected.clear(); return render(); };
  const size = select('size', [['10', '10'], ['25', '25'], ['50', '50'], ['100', '100']], String(options.size), {
    'aria-label': 'Строк на странице',
    onchange: () => { options.size = Number(size.value); run(() => go(0)); },
  });
  const prev = button('Назад', () => go(page.page - 1));
  const next = button('Вперёд', () => go(page.page + 1));
  prev.disabled = page.first;
  next.disabled = page.last;
  return el('div', { class: 'row' }, prev,
    el('span', { class: 'muted' }, `Страница ${page.page + 1} из ${Math.max(page.totalPages, 1)} · всего ${page.totalElements}`),
    next, el('span', { class: 'spacer' }), size);
}

function sortSelect(options, variants) {
  const node = select('sort', variants, options.sort, { onchange: () => { options.sort = node.value; options.page = 0; run(render); } });
  return field('Сортировка', node);
}

/* ---------- Заявки ---------- */

/** Собирает строку умного фильтра; значения с пробелами берутся в кавычки. */
function buildQuery() {
  const f = state.requests.filter;
  const quote = token => /\s/.test(token) ? `"${token}"` : token;
  const parts = [state.requests.q];
  if (f.listing) parts.push(quote('объект:' + f.listing));
  if (f.status) parts.push('статус:' + STATUS_QUERY[f.status]);
  if (f.deposit) parts.push('залог:' + f.deposit);
  if (f.priority) parts.push('приоритет:' + f.priority.toLowerCase());
  if (f.tag) parts.push(quote('тег:' + f.tag));
  if (f.archived) parts.push('архив:' + f.archived);
  if (f.price) parts.push('цена' + (f.operator || '>=') + f.price);
  return parts.filter(Boolean).join(' ').replace(/["]{2,}/g, '"');
}

const any = (entries, title = 'Все') => [['', title], ...entries];

async function renderRequests() {
  const options = state.requests;
  const params = new URLSearchParams({ q: buildQuery(), page: options.page, size: options.size, sort: options.sort });
  const [page, listings] = await Promise.all([api('/api/requests?' + params), api('/api/listings')]);
  state.listings = listings;
  const f = options.filter;

  const filters = el('form', {
    class: 'panel row',
    onsubmit: event => {
      event.preventDefault();
      const { q, ...filter } = Object.fromEntries(new FormData(event.target));
      options.q = q.trim();
      options.filter = filter;
      options.page = 0;
      state.selected.clear();
      run(render);
    },
  },
    field('Поиск', input('q', options.q, { placeholder: 'номер, объект, арендатор' })),
    field('Объект', select('listing', any(listings.map(l => [l.code, l.title])), f.listing)),
    field('Статус', select('status', any(Object.entries(STATUS)), f.status)),
    field('Залог', select('deposit', any([['да', 'Внесён'], ['нет', 'Не внесён']]), f.deposit)),
    field('Приоритет', select('priority', any(Object.entries(PRIORITY)), f.priority)),
    field('Тег', input('tag', f.tag)),
    field('Записи', select('archived', [['', 'Активные'], ['да', 'Архив'], ['все', 'Все']], f.archived)),
    field('Сумма', select('operator', [['>=', '≥'], ['<=', '≤'], ['>', '>'], ['<', '<'], ['=', '=']], f.operator || '>=')),
    field('Значение', input('price', f.price, { type: 'number', min: 0, step: '0.01' })),
    el('button', { type: 'submit', class: 'primary' }, 'Найти'),
    button('Сбросить', () => { options.q = ''; options.filter = {}; options.page = 0; return render(); }),
    sortSelect(options, [['created,desc', 'Сначала новые'], ['created,asc', 'Сначала старые'], ['price,desc', 'Сумма по убыванию'],
      ['price,asc', 'Сумма по возрастанию'], ['start,asc', 'Дата начала'], ['listing,asc', 'Название объекта'],
      ['status,asc', 'Статус'], ['priority,asc', 'Приоритет'], ['number,asc', 'Номер']]));

  const rows = page.content.map(item => {
    const box = el('input', {
      type: 'checkbox', checked: state.selected.has(item.id), 'aria-label': 'Выбрать ' + item.requestNumber,
      onchange: () => {
        if (box.checked) state.selected.add(item.id); else state.selected.delete(item.id);
        row.className = box.checked ? 'selected' : '';
        notify(`Выбрано: ${state.selected.size}`);
      },
    });
    const row = el('tr', { class: state.selected.has(item.id) ? 'selected' : '' },
      canEdit() && el('td', {}, box),
      el('td', { class: 'nowrap' }, item.requestNumber),
      el('td', {}, item.listingTitle),
      el('td', {}, item.renterName),
      el('td', { class: 'nowrap' }, date(item.startDate)),
      el('td', { class: 'nowrap' }, date(item.endDate)),
      el('td', { class: 'nowrap' }, el('span', { class: 'status status-' + item.status.toLowerCase() }, STATUS[item.status])),
      el('td', {}, PRIORITY[item.priorityLevel]),
      el('td', {}, item.depositPaid ? 'Да' : 'Нет'),
      el('td', { class: 'numeric' }, money(item.totalPrice)),
      el('td', {}, item.tags.join(', ')),
      el('td', {}, button('Открыть', () => showRequest(item.id))));
    return row;
  });

  const headers = ['Номер', 'Объект', 'Арендатор', 'Начало', 'Конец', 'Статус', 'Приоритет', 'Залог', 'Сумма', 'Теги', ''];
  const actions = canEdit() && el('div', { class: 'row' },
    button('Добавить', () => editRequest(), 'primary'),
    button('Массовая операция', bulkDialog),
    button('Импорт CSV', importDialog),
    button('Экспорт CSV', exportCsv));

  return [filters, actions || '', table(canEdit() ? ['', ...headers] : headers, rows, 'Заявки не найдены'), pager(options, page)];
}

async function showRequest(id) {
  const item = await api('/api/requests/' + id);
  const notes = canEdit() ? await api(`/api/requests/${id}/notes`) : [];
  const line = (name, value) => el('div', { class: 'stat-row' }, el('span', {}, name), el('span', {}, value || '—'));
  const reload = async () => { await render(); await showRequest(id); };
  const act = (path, method, message) => async () => { await api(path, { method }); await saved(message); };

  openDialog(
    el('h2', {}, item.requestNumber + (item.archived ? ' (в архиве)' : '')),
    el('div', {},
      line('Объект', `${item.listingTitle} (${item.listingCode})`), line('Арендатор', item.renterName),
      line('Период', `${date(item.startDate)} – ${date(item.endDate)}, дней: ${item.rentalDays}`),
      line('Статус', STATUS[item.status]), line('Приоритет', PRIORITY[item.priorityLevel]),
      line('Сумма', money(item.totalPrice)), line('Залог', item.depositPaid ? 'Внесён' : 'Не внесён'),
      line('Место выдачи', item.pickupLocation), line('Комментарий', item.renterComment),
      line('Теги', item.tags.join(', ')), line('Создана', dateTime(item.createdAt)),
      line('Изменена', dateTime(item.updatedAt)), line('Версия', String(item.version))),
    canEdit() && el('h3', {}, 'Заметки'),
    canEdit() && el('div', {}, notes.length ? notes.map(note => el('div', { class: 'note' },
      el('div', {}, (note.pinned ? '📌 ' : '') + note.body),
      el('div', { class: 'row' }, el('span', { class: 'muted' }, `${note.authorName}, ${dateTime(note.createdAt)}`),
        el('span', { class: 'spacer' }),
        button('Изменить', () => editNote(id, note, reload), 'quiet'),
        button('Удалить', async () => {
          if (!confirm('Удалить заметку?')) return;
          await api(`/api/requests/${id}/notes/${note.id}`, { method: 'DELETE' });
          await reload();
        }, 'quiet')))) : el('div', { class: 'muted' }, 'Заметок пока нет')),
    el('div', { class: 'error form-error', hidden: true }),
    el('div', { class: 'row' },
      canEdit() && button('Добавить заметку', () => editNote(id, null, reload)),
      canEdit() && button('Изменить', () => editRequest(item), 'primary'),
      canEdit() && !item.archived && button('В архив', act('/api/requests/' + id, 'DELETE', 'Заявка перемещена в архив')),
      canEdit() && item.archived && button('Восстановить', act(`/api/requests/${id}/restore`, 'POST', 'Заявка восстановлена')),
      isAdmin() && button('Удалить навсегда', async () => {
        if (!confirm(`Окончательно удалить ${item.requestNumber}? Отменить нельзя.`)) return;
        await api(`/api/requests/${id}/permanent`, { method: 'DELETE', headers: { 'X-Confirm-Delete': 'PERMANENTLY_DELETE' } });
        await saved('Заявка удалена');
      }, 'danger'),
      el('span', { class: 'spacer' }), button('Закрыть', () => dialog.close())));
}

function editNote(requestId, note, done) {
  openForm(note ? 'Изменить заметку' : 'Новая заметка', [
    field('Текст', el('textarea', { name: 'body', required: true, maxLength: 4000, value: note?.body ?? '' })),
    check('pinned', 'Закрепить', note?.pinned),
  ], async data => {
    const path = `/api/requests/${requestId}/notes` + (note ? '/' + note.id : '');
    await api(path, { method: note ? 'PUT' : 'POST', body: { ...data, version: note?.version } });
    await done();
  });
}

async function editRequest(item) {
  const listings = await api('/api/listings?activeOnly=true');
  const users = isAdmin() ? (await api('/api/admin/users?size=100')).content.filter(u => u.enabled) : [];
  openForm(item ? 'Изменить заявку' : 'Новая заявка', el('div', { class: 'grid' },
    field('Номер (пусто — сгенерируется)', input('requestNumber', item?.requestNumber, { maxLength: 100 })),
    field('Объект', select('listingId', listings.map(l => [l.id, `${l.title} — ${money(l.pricePerDay)}/день`]), item?.listingId ?? listings[0]?.id, { required: true })),
    isAdmin() && field('Арендатор', select('renterId', users.map(u => [u.id, u.displayName]), item?.renterId ?? state.user.id)),
    field('Начало', input('startDate', item?.startDate, { type: 'date', required: true })),
    field('Конец', input('endDate', item?.endDate, { type: 'date', required: true })),
    field('Статус', select('status', Object.entries(STATUS), item?.status ?? 'NEW')),
    field('Место выдачи', input('pickupLocation', item?.pickupLocation, { maxLength: 200 })),
    field('Теги через запятую', input('tags', item?.tags.join(', '))),
    field('Комментарий', el('textarea', { name: 'renterComment', maxLength: 1000, value: item?.renterComment ?? '' })),
    check('depositPaid', 'Залог внесён', item?.depositPaid)),
  async data => {
    const body = {
      ...data,
      renterId: data.renterId || item?.renterId || null,
      tags: data.tags.split(',').map(t => t.trim()).filter(Boolean),
      version: item?.version,
    };
    await api(item ? '/api/requests/' + item.id : '/api/requests', { method: item ? 'PUT' : 'POST', body });
    await saved('Заявка сохранена');
  });
}

function bulkDialog() {
  if (!state.selected.size) throw new Error('Отметьте заявки в таблице');
  openForm(`Массовая операция (${state.selected.size})`, [
    field('Действие', select('action', [['ARCHIVE', 'В архив'], ['RESTORE', 'Восстановить'], ['SET_STATUS', 'Изменить статус'],
      ['ADD_TAG', 'Добавить тег'], ['REMOVE_TAG', 'Убрать тег']], 'ARCHIVE')),
    field('Новый статус (для изменения статуса)', select('status', any(Object.entries(STATUS), '—'), '')),
    field('Тег (для операций с тегом)', input('tag', '', { maxLength: 50 })),
  ], async data => {
    const result = await api('/api/requests/bulk', {
      method: 'POST',
      body: { ids: [...state.selected], action: data.action, status: data.status || null, tag: data.tag || null },
    });
    state.selected.clear();
    await render();
    openDialog(el('h2', {}, 'Результат'), el('div', {}, `Успешно: ${result.succeeded} из ${result.requested}`),
      result.failures.map(f => el('div', { class: 'error' }, `${f.id}: ${f.message}`)),
      button('Закрыть', () => dialog.close()));
  }, 'Выполнить');
}

async function exportCsv() {
  const response = await api('/api/requests/export?' + new URLSearchParams({ q: buildQuery() }), { raw: true });
  const link = el('a', { href: URL.createObjectURL(await response.blob()), download: 'rental-requests.csv' });
  link.click();
  URL.revokeObjectURL(link.href);
  notify('CSV выгружен с учётом текущего фильтра');
}

function importDialog() {
  const file = el('input', { type: 'file', accept: '.csv' });
  const mode = select('mode', [['CREATE_ONLY', 'Только новые'], ['UPSERT_BY_EXTERNAL_ID', 'Обновлять по номеру']], 'CREATE_ONLY');
  const result = el('div', {});
  const apply = button('Применить импорт', () => upload('apply'), 'primary');
  apply.disabled = true;
  file.addEventListener('change', () => { apply.disabled = true; result.replaceChildren(); });
  mode.addEventListener('change', () => { apply.disabled = true; result.replaceChildren(); });

  async function upload(step) {
    dialog.querySelector('.form-error').hidden = true;
    if (!file.files[0]) throw new Error('Выберите CSV-файл');
    const body = new FormData();
    body.append('file', file.files[0]);
    const data = await api(`/api/requests/import/${step}?mode=${mode.value}`, { method: 'POST', body });
    const summary = step === 'preview'
      ? `Строк: ${data.totalRows}, корректных: ${data.validRows}, с ошибками: ${data.invalidRows}`
      : `Создано: ${data.created}, обновлено: ${data.updated}, пропущено: ${data.skipped}`;
    result.replaceChildren(el('div', { class: 'info' }, summary),
      ...data.issues.map(i => el('div', { class: 'note' }, `Строка ${i.row}, ${i.field}: ${i.message}`)));
    apply.disabled = step !== 'preview' || data.validRows === 0;
    if (step === 'apply') await render();
  }

  openDialog(el('h2', {}, 'Импорт CSV'),
    el('div', { class: 'muted' }, 'Колонки: requestNumber, listingCode, renterEmail, startDate, endDate, status, depositPaid, pickupLocation, renterComment, tags'),
    field('Файл', file), field('Режим', mode), result, el('div', { class: 'error form-error', hidden: true }),
    el('div', { class: 'row' }, button('Проверить', () => upload('preview')), apply, el('span', { class: 'spacer' }),
      button('Закрыть', () => dialog.close())));
}

/* ---------- Объекты (справочник) ---------- */

async function renderListings() {
  const listings = await api('/api/listings');
  const rows = listings.map(item => el('tr', {},
    el('td', {}, item.code), el('td', {}, item.title), el('td', {}, item.ownerName), el('td', {}, item.category),
    el('td', { class: 'numeric' }, money(item.pricePerDay)), el('td', {}, item.active ? 'Да' : 'Нет'),
    el('td', { class: 'nowrap' }, dateTime(item.createdAt)),
    isAdmin() && el('td', { class: 'nowrap' }, button('Изменить', () => editListing(item)), ' ',
      button(item.active ? 'Отключить' : 'Включить', async () => {
        await api(`/api/listings/${item.id}/active?active=${!item.active}&version=${item.version}`, { method: 'PATCH' });
        await render();
      }))));
  const headers = ['Код', 'Название', 'Владелец', 'Категория', 'Цена за день', 'Доступен', 'Создан'];
  return [isAdmin() ? el('div', { class: 'row' }, button('Добавить', () => editListing(), 'primary')) : '',
    table(isAdmin() ? [...headers, ''] : headers, rows, 'Объектов пока нет')];
}

function editListing(item) {
  openForm(item ? 'Изменить объект' : 'Новый объект', el('div', { class: 'grid' },
    field('Код', input('code', item?.code, { required: true, maxLength: 50 })),
    field('Название', input('title', item?.title, { required: true, maxLength: 200 })),
    field('Категория', input('category', item?.category, { required: true, maxLength: 50 })),
    field('Цена за день', input('pricePerDay', item?.pricePerDay, { type: 'number', required: true, min: '0.01', step: '0.01' })),
    field('Описание', el('textarea', { name: 'description', maxLength: 4000, value: item?.description ?? '' }))),
  async data => {
    const body = { ...data, ownerId: item?.ownerId ?? null, active: item?.active ?? true, version: item?.version };
    await api(item ? '/api/listings/' + item.id : '/api/listings', { method: item ? 'PUT' : 'POST', body });
    await saved('Объект сохранён');
  });
}

/* ---------- Пользователи ---------- */

async function renderUsers() {
  const options = state.users;
  const page = await api('/api/admin/users?' + new URLSearchParams({ page: options.page, size: options.size, sort: options.sort }));
  const rows = page.content.map(user => el('tr', {},
    el('td', {}, user.displayName), el('td', {}, user.email), el('td', {}, user.roles.map(r => ROLE[r]).join(', ')),
    el('td', {}, user.enabled ? 'Да' : 'Нет'), el('td', {}, user.passwordChangeRequired ? 'Временный' : 'Постоянный'),
    el('td', { class: 'nowrap' }, dateTime(user.createdAt)),
    el('td', { class: 'nowrap' }, button('Изменить', () => editUser(user)), ' ', button('Сбросить пароль', () => resetPassword(user)))));
  return [el('div', { class: 'row' }, button('Добавить', () => editUser(), 'primary'),
    sortSelect(options, [['email,asc', 'Email'], ['name,asc', 'Имя'], ['created,desc', 'Сначала новые']])),
    table(['ФИО', 'Email', 'Роли', 'Активен', 'Пароль', 'Создан', ''], rows), pager(options, page)];
}

const temporaryPassword = () => field('Временный пароль (от 12 символов, A-z, цифра, спецсимвол)',
  input('temporaryPassword', '', { type: 'password', required: true, autocomplete: 'new-password' }));

function editUser(user) {
  openForm(user ? 'Изменить пользователя' : 'Новый пользователь', [
    field('ФИО', input('displayName', user?.displayName, { required: true, maxLength: 160 })),
    field('Email (логин)', input('email', user?.email, { type: 'email', required: true })),
    !user && temporaryPassword(),
    el('div', { class: 'row' }, Object.entries(ROLE).map(([role, title]) => check('role_' + role, title, user ? user.roles.includes(role) : role === 'RENTER'))),
    user && check('enabled', 'Учётная запись активна', user.enabled),
  ], async data => {
    const roles = Object.keys(ROLE).filter(role => data['role_' + role]);
    const body = { email: data.email, displayName: data.displayName, roles };
    if (user) Object.assign(body, { enabled: data.enabled, version: user.version });
    else body.temporaryPassword = data.temporaryPassword;
    await api(user ? '/api/admin/users/' + user.id : '/api/admin/users', { method: user ? 'PUT' : 'POST', body });
    await saved('Пользователь сохранён');
  });
}

function resetPassword(user) {
  openForm('Сброс пароля: ' + user.displayName, [temporaryPassword()], async data => {
    await api(`/api/admin/users/${user.id}/reset-password`, { method: 'POST', body: data });
    await saved('Пароль сброшен, пользователь сменит его при входе');
  });
}

/* ---------- Аудит ---------- */

async function renderAudit() {
  const options = state.audit;
  const page = await api('/api/admin/audit?' + new URLSearchParams({ q: options.q, page: options.page, size: options.size, sort: options.sort }));
  const search = el('form', {
    class: 'panel row',
    onsubmit: event => {
      event.preventDefault();
      options.q = new FormData(event.target).get('q').trim();
      options.page = 0;
      run(render);
    },
  }, field('Поиск', input('q', options.q)), el('button', { type: 'submit', class: 'primary' }, 'Найти'),
    sortSelect(options, [['occurred,desc', 'Сначала новые'], ['occurred,asc', 'Сначала старые'], ['actor,asc', 'Пользователь'], ['event,asc', 'Тип события']]));
  const rows = page.content.map(e => el('tr', {},
    el('td', { class: 'nowrap' }, dateTime(e.occurredAt)), el('td', {}, e.actorEmail || '—'), el('td', {}, e.eventType),
    el('td', {}, e.entityType || '—'), el('td', {}, e.entityId || '—'), el('td', {}, e.summary),
    el('td', {}, e.correlationId || '—')));
  return [search, table(['Время', 'Пользователь', 'Событие', 'Тип', 'UUID', 'Описание', 'Correlation ID'], rows), pager(options, page)];
}

/* ---------- Статистика ---------- */

async function renderStatistics() {
  const data = await api('/api/analytics/summary');
  const panel = (title, rows) => el('div', { class: 'panel' }, el('h3', {}, title),
    rows.length ? rows.map(([name, value]) => el('div', { class: 'stat-row' }, el('span', {}, name), el('span', {}, String(value))))
      : el('div', { class: 'muted' }, 'Нет данных'));
  const group = (rows, names) => rows.map(r => [names?.[r.name] ?? r.name, r.count]);
  return [el('div', { class: 'stats' },
    panel('Заявки', [['Всего', data.total], ['Активные', data.active], ['В архиве', data.archived],
      ['С залогом', data.withDeposit], ['Средняя сумма', money(data.averageTotalPrice)]]),
    panel('По объектам', group(data.byListing)),
    panel('По статусам', group(data.byStatus, STATUS)),
    panel('По приоритетам', group(data.byPriority, PRIORITY)))];
}

/* ---------- Старт ---------- */

refresh().then(ok => ok ? run(start) : showLogin()).catch(showLogin);
