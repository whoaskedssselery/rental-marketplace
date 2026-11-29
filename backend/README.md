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
| Числовой показатель | `totalPrice` (сумма = цена за день × число дней, считается на сервере) |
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
