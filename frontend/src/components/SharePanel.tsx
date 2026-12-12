import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage, type Share } from '../api';
import { Link } from 'react-router-dom';
import CopyLink from './CopyLink';

interface Props {
  listId: number;
  groupVisible: boolean;
  onCountChange: (count: number) => void;
}

export default function SharePanel({ listId, groupVisible, onCountChange }: Props) {
  const [shares, setShares] = useState<Share[] | null>(null);
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ text: string; link?: string } | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api.get<Share[]>(`/lists/${listId}/shares`).then(setShares).catch((e) => setError(errorMessage(e)));
  }, [listId]);

  function update(next: Share[]) {
    setShares(next);
    onCountChange(next.length);
  }

  async function add(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await api.post<{ share: Share; inviteLink: string | null }>(`/lists/${listId}/shares`, { email });
      update([...(shares ?? []), res.share]);
      setEmail('');
      setNotice(
        res.inviteLink
          ? { text: `${res.share.email} doesn't have an account yet, so we emailed them an invite.`, link: res.inviteLink }
          : { text: `Shared with ${res.share.displayName ?? res.share.email}. We've let them know.` },
      );
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function remove(share: Share) {
    if (!confirm(`Stop sharing this list with ${share.displayName ?? share.email}?`)) return;
    try {
      await api.del(`/lists/${listId}/shares/${share.id}`);
      update((shares ?? []).filter((s) => s.id !== share.id));
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <aside className="panel share-panel">
      <h3>{groupVisible ? 'Who can see this' : 'Share this list'}</h3>
      <p className="muted small">
        {groupVisible ? (
          <>
            Everyone in your <Link to="/groups">groups</Link> can see this list. Share it by email with anyone else.
          </>
        ) : (
          'This list is private. Only people you share it with by email can see it.'
        )}{' '}
        You won't see what's been checked off.
      </p>
      <form onSubmit={add} className="share-form">
        <input
          type="email"
          required
          placeholder="name@example.com"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          aria-label="Email to share with"
        />
        <button className="btn btn-primary btn-sm" disabled={busy}>
          {busy ? '…' : 'Share'}
        </button>
      </form>
      {error && <p className="error small">{error}</p>}
      {notice && (
        <div className="notice">
          <p className="small">{notice.text}</p>
          {notice.link && <CopyLink link={notice.link} label="Or send them this invite link yourself:" />}
        </div>
      )}
      <ul className="share-list">
        {shares === null && <li className="muted small">Loading…</li>}
        {shares?.length === 0 && <li className="muted small">{groupVisible ? 'Not shared with anyone outside your groups.' : 'Not shared with anyone yet.'}</li>}
        {shares?.map((s) => (
          <li key={s.id}>
            <span className="avatar avatar-sm" aria-hidden="true">
              {(s.displayName ?? s.email).charAt(0).toUpperCase()}
            </span>
            <div className="share-who">
              <strong>{s.displayName ?? s.email}</strong>
              {s.displayName && <span className="muted small">{s.email}</span>}
              {s.pending && <span className="badge badge-pending">Invited</span>}
            </div>
            <button className="icon-btn" onClick={() => remove(s)} aria-label={`Remove ${s.email}`}>
              ×
            </button>
          </li>
        ))}
      </ul>
    </aside>
  );
}
