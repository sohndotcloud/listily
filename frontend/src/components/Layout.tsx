import { Link, NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../auth';
import { Logo } from './Logo';

export default function Layout() {
  const { user, signOut } = useAuth();
  return (
    <div className="app">
      <header className="topbar">
        <div className="topbar-inner">
          <Link to="/" className="brand-link" aria-label="Listily home">
            <Logo />
          </Link>
          <nav className="topnav">
            <NavLink to="/" end>
              My lists
            </NavLink>
            <NavLink to="/shopping">Shopping</NavLink>
            <NavLink to="/secret-santa">Secret Santa</NavLink>
            <NavLink to="/groups">Groups</NavLink>
            <NavLink to="/account">Account</NavLink>
          </nav>
          <div className="topbar-user">
            <span className="avatar" aria-hidden="true">
              {user?.displayName.charAt(0).toUpperCase()}
            </span>
            <span className="topbar-name">{user?.displayName}</span>
            <button className="btn btn-ghost btn-sm" onClick={signOut}>
              Sign out
            </button>
          </div>
        </div>
      </header>
      <main className="container">
        <Outlet />
      </main>
    </div>
  );
}
