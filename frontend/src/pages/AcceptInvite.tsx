import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api, errorMessage, tokenStore, type AuthResponse } from '../api';
import { useAuth } from '../auth';
import AuthShell from '../components/AuthShell';

export default function AcceptInvite() {
  const { token = '' } = useParams();
  const { signIn, signOut } = useAuth();
  const navigate = useNavigate();
  const [invite, setInvite] = useState<{ email: string; invitedBy: string | null } | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [name, setName] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api.get<{ email: string; invitedBy: string | null }>(`/auth/invites/${token}`).then(setInvite).catch((e) => setLoadError(errorMessage(e)));
  }, [token]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (password !== confirm) {
      setError("Passwords don't match");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const auth = await api.post<AuthResponse>('/auth/register', { token, displayName: name, password });
      if (tokenStore.get()) signOut();
      signIn(auth);
      navigate('/', { replace: true });
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  if (loadError) {
    return (
      <AuthShell title="Invite not found" subtitle={loadError}>
        <p className="small">
          Ask whoever invited you to send a new one, or <Link to="/login">sign in</Link> if you already have an account.
        </p>
      </AuthShell>
    );
  }
  if (!invite) return <div className="page-loading">Checking your invite…</div>;

  return (
    <AuthShell
      title="You're invited"
      subtitle={
        <>
          {invite.invitedBy ? `${invite.invitedBy} invited you to Listily. ` : ''}Create your account for <strong>{invite.email}</strong>.
        </>
      }
    >
      <form className="form" onSubmit={submit}>
        <label className="field">
          <span>Your name</span>
          <input required autoFocus maxLength={100} autoComplete="name" value={name} onChange={(e) => setName(e.target.value)} placeholder="What family and friends call you" />
        </label>
        <label className="field">
          <span>Password</span>
          <input type="password" required minLength={8} autoComplete="new-password" value={password} onChange={(e) => setPassword(e.target.value)} />
          <small className="muted">At least 8 characters</small>
        </label>
        <label className="field">
          <span>Confirm password</span>
          <input type="password" required minLength={8} autoComplete="new-password" value={confirm} onChange={(e) => setConfirm(e.target.value)} />
        </label>
        {error && <p className="error">{error}</p>}
        <button className="btn btn-primary btn-block" disabled={busy}>
          {busy ? 'Creating account…' : 'Create account'}
        </button>
      </form>
    </AuthShell>
  );
}
