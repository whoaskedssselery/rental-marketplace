import {
  Component,
  type ErrorInfo,
  type ReactNode,
  useEffect,
  useState,
} from 'react';
import { Auth, PasswordForm } from './auth/Auth';
import { Requests } from './requests/Requests';
import { Audit } from './screens/Audit';
import { Listings } from './screens/Listings';
import { Statistics } from './screens/Statistics';
import { Users } from './screens/Users';
import { invalidate, logout, refreshSession } from './shared/api';
import { ROLE } from './shared/contracts';
import { useSession } from './shared/session';
import { ActionButton, Dialog, ErrorBox } from './shared/ui';

export class ErrorBoundary extends Component<
  { children: ReactNode },
  { error: Error | null }
> {
  state = { error: null as Error | null };
  static getDerivedStateFromError(error: Error) {
    return { error };
  }
  componentDidCatch(_error: Error, _info: ErrorInfo) {
    /* React reports the error in development. */
  }
  render() {
    return this.state.error ? (
      <main className="auth">
        <h1>Не удалось открыть приложение</h1>
        <ErrorBox error={this.state.error} />
        <button type="button" onClick={() => window.location.reload()}>
          Перезагрузить
        </button>
      </main>
    ) : (
      this.props.children
    );
  }
}
function Workspace() {
  const session = useSession((state) => state.session);
  const [tab, setTab] = useState('requests');
  const [passwordOpen, setPasswordOpen] = useState(false);
  if (!session) return null;
  const { user } = session;
  const admin = user.roles.includes('ADMIN');
  const canEdit = admin || user.roles.includes('OWNER');
  const tabs = [
    ['requests', 'Заявки'],
    ['listings', 'Объекты'],
    ...(admin
      ? [
          ['users', 'Пользователи'],
          ['audit', 'Аудит'],
        ]
      : []),
    ['statistics', 'Статистика'],
  ];
  const active = tabs.some(([id]) => id === tab) ? tab : 'requests';
  return (
    <>
      <a className="skip-link" href="#content">
        К содержимому
      </a>
      <header className="toolbar">
        <h1>Маркетплейс аренды</h1>
        <span className="spacer" />
        <ActionButton action={invalidate}>Обновить</ActionButton>
        {admin && (
          <a
            className="button"
            href="/swagger-ui.html"
            target="_blank"
            rel="noopener noreferrer"
          >
            Swagger
          </a>
        )}
        <span
          className="muted"
          title={user.roles.map((role) => ROLE[role]).join(', ')}
        >
          {user.displayName}
        </span>
        <button
          type="button"
          className="quiet"
          onClick={() => setPasswordOpen(true)}
        >
          Пароль
        </button>
        <ActionButton className="quiet" action={logout}>
          Выйти
        </ActionButton>
      </header>
      <nav className="tabs" aria-label="Разделы">
        {tabs.map(([id, title]) => (
          <button
            key={id}
            type="button"
            aria-current={active === id ? 'page' : undefined}
            onClick={() => setTab(id)}
          >
            {title}
          </button>
        ))}
      </nav>
      <main id="content" className="page" tabIndex={-1}>
        {active === 'requests' && <Requests canEdit={canEdit} admin={admin} />}
        {active === 'listings' && <Listings admin={admin} />}
        {active === 'users' && admin && <Users />}
        {active === 'audit' && admin && <Audit />}
        {active === 'statistics' && <Statistics />}
      </main>
      {passwordOpen && (
        <Dialog title="Смена пароля" onClose={() => setPasswordOpen(false)}>
          <PasswordForm onDone={() => setPasswordOpen(false)} />
        </Dialog>
      )}
    </>
  );
}
export function App() {
  const session = useSession((state) => state.session);
  const [ready, setReady] = useState(false);
  const [error, setError] = useState<unknown>(null);
  useEffect(() => {
    let active = true;
    refreshSession()
      .catch((e) => {
        if (active) setError(e);
      })
      .finally(() => {
        if (active) setReady(true);
      });
    return () => {
      active = false;
    };
  }, []);
  if (!ready)
    return (
      <main className="auth" role="status">
        Загрузка…
      </main>
    );
  if (!session)
    return (
      <>
        <ErrorBox error={error} />
        <Auth />
      </>
    );
  if (session.user.passwordChangeRequired)
    return (
      <main className="auth">
        <h1>Смените временный пароль</h1>
        <PasswordForm initial />
      </main>
    );
  return (
    <Workspace key={`${session.user.id}-${session.user.roles.join(',')}`} />
  );
}
