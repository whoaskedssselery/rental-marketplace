# Rental Marketplace — backend (КР №3)

Spring Boot 3.5 / Java 21 REST API для маркетплейса аренды: PostgreSQL 17, Flyway, Spring Security,
JWT + refresh-сессии, Swagger, Docker Compose. Продолжает систему из КР №1–2
(JavaFX-клиент лежит в корне репозитория).

## Соответствие теме

| Понятие задания | В проекте |
|---|---|
| Основная сущность | `RentalRequest` — заявка на аренду (`/api/requests`) |
| Справочная сущность | `RentalListing` — объект аренды (`/api/listings`, включение/отключение через `active`) |
| Статус | `RentalRequestStatus` (NEW, CONFIRMED, ACTIVE, COMPLETED, CANCELLED, REJECTED) |
| Вычисляемый показатель | `PriorityLevel` (`PriorityCalculator`) |
| Числовой показатель | `totalPrice` (ввод суммы в Android; без суммы при создании сервер считает цену за день × число дней) |
| Логический признак | `depositPaid` (залог внесён) |
| Заметки, теги | `RequestNote`, `request_tag` |
| Роли | RENTER (просмотр), OWNER (редактирование), ADMIN (администрирование) |

Бизнес-правила: допустимые переходы статусов, запрет пересечения броней одного объекта
(ограничение PostgreSQL + проверка в сервисе → HTTP 409), объект и даты меняются только у новой заявки.

## Запуск

Из папки `backend/` (корневой `.env` относится к настольному клиенту):

```bash
cp .env.example .env        # задайте пароли и JWT_SECRET_BASE64 (например, openssl rand -base64 48)
docker compose --env-file .env up -d --wait
```

Или одной командой из корня: `powershell -ExecutionPolicy Bypass -File .\backend\start-compose.ps1`.

Compose сначала собирает React-клиент сервисом `web-build` на Bun, затем запускает Java API,
который раздаёт готовые файлы на том же порту. Системные Node.js и npm не нужны.

- Web-интерфейс: http://localhost:8080/ (заявки, объекты, пользователи, аудит, статистика;
  оформление повторяет настольный клиент)
- Swagger UI: http://localhost:8080/swagger-ui.html (доступ у администратора после входа в web)
- Health: http://localhost:8080/actuator/health
- PostgreSQL: `jdbc:postgresql://localhost:55432/<POSTGRES_DB>`
- Вход: `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` из `.env`
  (при первом входе потребуется сменить временный пароль)

`docker compose down` не удаляет данные базы (named volume); не используйте флаг `-v`.

## База данных

Серверная база продолжает схему КР №1:

- `V1__kr1_schema.sql` — таблицы и демоданные из КР №1 (`users`, `listings`, `rental_requests`, `reviews`);
- `V2__server_schema.sql` — серверные таблицы (UUID, refresh-сессии, теги, заметки, аудит, архив, version),
  перенос данных КР №1 (отзывы становятся заметками) и удаление старых таблиц.

Пользователи из КР №1 переносятся без пароля: администратор выдаёт временный через «Сбросить пароль».
Настольный клиент работает со своей базой из корневого `docker-compose.yml`.

## Двухфакторный вход и регистрация

По умолчанию выключены. Чтобы включить, в `backend/.env` задайте:

- `TWO_FACTOR_ENABLED=true`
- `SMTP_USERNAME` — адрес Gmail, с которого уходят письма;
- `SMTP_PASSWORD` — «пароль приложения» (Google-аккаунт → Безопасность → Двухэтапная аутентификация →
  Пароли приложений), 16 символов без пробелов.

Коды приходят на email учётной записи, поэтому до включения замените `admin@example.org`
на настоящий адрес (вкладка «Пользователи»), иначе администратор не сможет войти.

Вход: `POST /api/auth/login` → 202 и `challengeId` → `POST /api/auth/2fa/verify`.
Регистрация: `POST /api/auth/register` → `POST /api/auth/register/confirm`; роль — только RENTER.
Код из 6 цифр действует 10 минут, даётся 5 попыток, в базе хранится его BCrypt-хеш.

## Поиск

`GET /api/requests?q=...` — умный фильтр: свободный текст и команды
`объект:`, `статус:`, `залог:да|нет`, `приоритет:`, `тег:`, `архив:да|нет|все`, `цена>=5000`.
Строка не подставляется в SQL: она разбирается в `RequestFilter`, а запрос строится через JPA Criteria.

## Тесты

```bash
mvn test
```

## Разработка веб-клиента

Исходники находятся в `../frontend/`: React + TypeScript strict, Vite, Biome,
TanStack Query, Zustand, React Hook Form и Zod. Серверные данные хранятся в Query;
Zustand хранит только сессию в памяти. Внешний роутер для пяти вкладок не используется.

Установите Bun 1.4.5. Из корня репозитория:

```bash
bun install --cwd frontend --frozen-lockfile
bun run --cwd frontend dev
```

Vite открывает веб на `http://localhost:5173` и проксирует `/api`, Swagger и OpenAPI
к запущенному backend на `http://localhost:8080`. Авторизация использует тот же
HttpOnly refresh cookie, access token не записывается в localStorage.

Проверки и production-сборка:

```bash
bun run --cwd frontend check
bun run --cwd frontend test
bun run --cwd frontend test:e2e
bun run --cwd frontend build
```

Для браузерных тестов один раз установите Chromium: из `frontend/` выполните
`bunx playwright install chromium`. Можно использовать установленный Chrome, задав
`PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH`. Браузерные тесты используют подменённый API.

Vite складывает сборку в `backend/target/frontend`; Maven включает её в `static/`
внутри JAR. Чтобы пересобрать веб и проверить Java одной командой, из `backend/`:

```bash
mvn -Pweb verify
```

Для запуска Java с пересборкой веба: `mvn -Pweb spring-boot:run` (с настройками
подключения к БД и секретами из окружения). Обычный `mvn test` проверяет только Java.
Скомпилированный веб, `node_modules` и результаты проверок не хранятся в Git.

### Сумма аренды и совместимость CSV

`POST /api/requests` и `PUT /api/requests/{id}` принимают необязательный `totalPrice`: от 0,01 до 99 999 999,99, не более двух знаков после запятой. Android передаёт сумму из формы. Если старый клиент не передал сумму, при создании или изменении объекта/дат используется тариф; при остальных изменениях сохраняется согласованная сумма заявки. Число дней и приоритет всегда вычисляет сервер.

Экспорт CSV добавляет колонку `totalPrice`; импорт сохраняет её значение. Старые CSV без этой колонки также принимаются и используют тариф. UTF-8 BOM, который добавляет экспорт для табличных редакторов, поддерживается при обратном импорте.
