import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage, type Invite, type User } from '../api';
import { useAuth } from '../auth';
import { Link } from 'react-router-dom';

export default function Account() {
  return (
    <>
      <section className="page-head">
        <div>
          <p className="eyebrow">Settings</p>
          <h1>Your account</h1>
        </div>
      </section>
      <div className="account-grid">
        <div className="stack">
          <ProfileCard />
          <PasswordCard />
        </div>
        <InvitesCard />
      </div>
    </>
  );
}

function ProfileCard() {
  const { user, setUser } = useAuth();
  const [name, setName] = useState(user?.displayName ?? '');
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);

  async function submit(e: FormEvent) {
    e.preventDefault();
    try {
      setUser(await api.patch<User>('/me', { displayName: name }));
      setMsg({ ok: true, text: 'Saved' });
    } catch (err) {
      setMsg({ ok: false, text: errorMessage(err) });
    }
  }

  return (
    <form className="panel form" onSubmit={submit}>
      <h3>Profile</h3>
      <label className="field">
        <span>Email</span>
        <input value={user?.email ?? ''} disabled />
      </label>
      <label className="field">
        <span>Display name</span>
        <input required maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />
      </label>
      {msg && <p className={msg.ok ? 'success' : 'error'}>{msg.text}</p>}
      <div className="form-actions">
        <button className="btn btn-primary">Save</button>
      </div>
    </form>
  );
}

function PasswordCard() {
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);

  async function submit(e: FormEvent) {
    e.preventDefault();
    try {
      await api.post('/me/password', { currentPassword: current, newPassword: next });
      setCurrent('');
      setNext('');
      setMsg({ ok: true, text: 'Password updated' });
    } catch (err) {
      setMsg({ ok: false, text: errorMessage(err) });
    }
  }

  return (
    <form className="panel form" onSubmit={submit}>
      <h3>Change password</h3>
      <label className="field">
        <span>Current password</span>
        <input type="password" required autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} />
      </label>
      <label className="field">
        <span>New password</span>
        <input type="password" required minLength={8} autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} />
      </label>
      {msg && <p className={msg.ok ? 'success' : 'error'}>{msg.text}</p>}
      <div className="form-actions">
        <button className="btn btn-primary">Update password</button>
      </div>
    </form>
  );
}

const STATUS_LABEL: Record<Invite['status'], string> = { PENDING: 'Pending', ACCEPTED: 'Joined', EXPIRED: 'Expired' };

function InvitesCard() {
  const [invites, setInvites] = useState<Invite[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.get<Invite[]>('/invites').then(setInvites).catch((e) => setError(errorMessage(e)));
  }, []);

  async function revoke(invite: Invite) {
    if (!confirm(`Cancel the invite to ${invite.email}?`)) return;
    try {
      await api.del(`/invites/${invite.id}`);
      setInvites((list) => (list ?? []).filter((i) => i.id !== invite.id));
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <section className="panel">
      <h3>Invites you've sent</h3>
      <p className="muted small">
        Listily is invite-only. To invite someone, add them to one of your <Link to="/groups">groups</Link>. Invites last 7 days.
      </p>
      <Link to="/groups" className="btn btn-sm">
        Go to groups
      </Link>
      {error && <p className="error small">{error}</p>}
      <ul className="invite-list">
        {invites === null && <li className="muted small">Loading…</li>}
        {invites?.length === 0 && <li className="muted small">You haven't invited anyone yet.</li>}
        {invites?.map((i) => (
          <li key={i.id}>
            <div>
              <strong>{i.email}</strong>
              <span className="muted small">
                {i.groupName ? `To ${i.groupName} · ` : ''}Sent {new Date(i.createdAt).toLocaleDateString()}
              </span>
            </div>
            <span className={`badge badge-${i.status.toLowerCase()}`}>{STATUS_LABEL[i.status]}</span>
            {i.status !== 'ACCEPTED' ? (
              <button className="icon-btn" onClick={() => revoke(i)} aria-label={`Cancel invite to ${i.email}`}>
                ×
              </button>
            ) : (
              <span className="icon-spacer" />
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
