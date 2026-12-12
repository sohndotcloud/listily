import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, errorMessage, type Exchange, type Group } from '../api';
import { countdown, formatDate, formatPrice, occasionLabel } from '../format';
import Modal from '../components/Modal';

export default function SecretSanta() {
  const [exchanges, setExchanges] = useState<Exchange[] | null>(null);
  const [groups, setGroups] = useState<Group[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);

  useEffect(() => {
    api.get<Exchange[]>('/exchanges').then(setExchanges).catch((e) => setError(errorMessage(e)));
    api.get<Group[]>('/groups').then(setGroups).catch(() => {});
  }, []);

  const replace = (x: Exchange) => setExchanges((xs) => (xs ?? []).map((e) => (e.id === x.id ? x : e)));

  return (
    <>
      <section className="page-head">
        <div>
          <p className="eyebrow">Gift exchanges</p>
          <h1>Secret Santa</h1>
          <p className="muted page-lede">Draw names within a group. Everyone buys for one person, and only you know who you got.</p>
        </div>
        {groups.length > 0 && (
          <button className="btn btn-primary" onClick={() => setCreating(true)}>
            + New exchange
          </button>
        )}
      </section>

      {error && <p className="error">{error}</p>}
      {exchanges === null && !error && <p className="muted">Loading…</p>}
      {exchanges?.length === 0 && (
        <div className="empty">
          <p>
            No gift exchanges yet.
            <br />
            <span className="muted">
              {groups.length > 0 ? 'Start one for your family or friends.' : <>Join or create a <Link to="/groups">group</Link> first.</>}
            </span>
          </p>
          {groups.length > 0 && (
            <button className="btn" onClick={() => setCreating(true)}>
              Start an exchange
            </button>
          )}
        </div>
      )}

      <div className="group-grid">
        {exchanges?.map((x) => (
          <ExchangeCard key={x.id} exchange={x} onChange={replace} onDeleted={() => setExchanges((xs) => (xs ?? []).filter((e) => e.id !== x.id))} />
        ))}
      </div>

      {creating && (
        <NewExchangeModal
          groups={groups}
          onClose={() => setCreating(false)}
          onCreated={(x) => {
            setExchanges((xs) => [x, ...(xs ?? [])]);
            setCreating(false);
          }}
        />
      )}
    </>
  );
}

function ExchangeCard({ exchange: x, onChange, onDeleted }: { exchange: Exchange; onChange: (x: Exchange) => void; onDeleted: () => void }) {
  const [error, setError] = useState<string | null>(null);
  const [revealed, setRevealed] = useState(false);
  const cd = countdown(x.exchangeDate);

  async function act(fn: () => Promise<Exchange>) {
    setError(null);
    try {
      onChange(await fn());
    } catch (e) {
      setError(errorMessage(e));
    }
  }

  async function remove() {
    if (!confirm(`Delete "${x.name}"? ${x.drawn ? 'Everyone loses their assignment.' : ''}`)) return;
    try {
      await api.del(`/exchanges/${x.id}`);
      onDeleted();
    } catch (e) {
      setError(errorMessage(e));
    }
  }

  return (
    <section className="panel exchange-card">
      <div className="group-card-head">
        <h3>{x.name}</h3>
        <span className={`badge ${x.drawn ? 'badge-accepted' : 'badge-pending'}`}>{x.drawn ? 'Names drawn' : 'Open'}</span>
      </div>
      <p className="muted small">
        {x.groupName}
        {x.budget != null && ` · ${formatPrice(x.budget)} limit`}
        {x.exchangeDate && ` · ${formatDate(x.exchangeDate)}`}
        {cd && !cd.past && ` (${cd.text})`}
      </p>

      {x.recipient ? (
        <div className={`santa-reveal ${revealed ? 'shown' : ''}`}>
          {revealed ? (
            <>
              <p className="small muted">You're getting a gift for</p>
              <p className="santa-name">{x.recipient.displayName}</p>
              {x.recipient.lists.length > 0 ? (
                <ul className="santa-lists">
                  {x.recipient.lists.map((l) => (
                    <li key={l.id}>
                      <Link to={`/lists/${l.id}`}>{l.title}</Link> <span className="muted small">· {occasionLabel(l.occasion)}</span>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="small muted">They haven't made a list you can see yet.</p>
              )}
              <button className="link-btn small" onClick={() => setRevealed(false)}>
                Hide
              </button>
            </>
          ) : (
            <button className="btn btn-primary" onClick={() => setRevealed(true)}>
              🎅 Reveal who you got
            </button>
          )}
        </div>
      ) : x.drawn ? (
        <p className="small muted">Names were drawn without you.</p>
      ) : (
        <>
          <p className="small">
            <strong>{x.participants.length}</strong> taking part: {x.participants.join(', ')}
          </p>
          <div className="exchange-actions">
            {x.joined ? (
              <button className="btn btn-sm btn-ghost" onClick={() => act(() => api.del<Exchange>(`/exchanges/${x.id}/participants/me`))}>
                Sit this one out
              </button>
            ) : (
              <button className="btn btn-sm" onClick={() => act(() => api.post<Exchange>(`/exchanges/${x.id}/participants/me`))}>
                Join
              </button>
            )}
            {x.creator && (
              <button
                className="btn btn-sm btn-primary"
                disabled={x.participants.length < 3}
                title={x.participants.length < 3 ? 'Needs at least 3 people' : undefined}
                onClick={() => confirm(`Draw names for ${x.participants.length} people? Everyone gets an email, and this can't be redone.`) && act(() => api.post<Exchange>(`/exchanges/${x.id}/draw`))}
              >
                Draw names
              </button>
            )}
          </div>
        </>
      )}
      {error && <p className="error small">{error}</p>}
      {x.creator && (
        <button className="link-btn small exchange-delete" onClick={remove}>
          Delete exchange
        </button>
      )}
    </section>
  );
}

function NewExchangeModal({ groups, onClose, onCreated }: { groups: Group[]; onClose: () => void; onCreated: (x: Exchange) => void }) {
  const [groupId, setGroupId] = useState(groups[0]?.id ?? 0);
  const [name, setName] = useState(`Secret Santa ${new Date().getFullYear()}`);
  const [budget, setBudget] = useState('');
  const [date, setDate] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onCreated(await api.post<Exchange>(`/groups/${groupId}/exchanges`, { name, budget: budget === '' ? null : Number(budget), exchangeDate: date || null }));
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  const group = groups.find((g) => g.id === groupId);
  return (
    <Modal title="New gift exchange" onClose={onClose}>
      <form className="form" onSubmit={submit}>
        <label className="field">
          <span>Group</span>
          <select value={groupId} onChange={(e) => setGroupId(Number(e.target.value))}>
            {groups.map((g) => (
              <option key={g.id} value={g.id}>
                {g.name} ({g.members.length} {g.members.length === 1 ? 'person' : 'people'})
              </option>
            ))}
          </select>
          {group && <small className="muted">Everyone in the group is in to start with; they can opt out before names are drawn.</small>}
        </label>
        <label className="field">
          <span>Name</span>
          <input required maxLength={80} value={name} onChange={(e) => setName(e.target.value)} />
        </label>
        <div className="item-form-grid">
          <label className="field">
            <span>
              Spending limit <em className="optional">optional</em>
            </span>
            <input type="number" min="0" step="1" placeholder="e.g. 40" value={budget} onChange={(e) => setBudget(e.target.value)} />
          </label>
          <label className="field">
            <span>
              Exchange day <em className="optional">optional</em>
            </span>
            <input type="date" value={date} onChange={(e) => setDate(e.target.value)} />
          </label>
        </div>
        {error && <p className="error">{error}</p>}
        <div className="form-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button className="btn btn-primary" disabled={busy}>
            {busy ? 'Creating…' : 'Create exchange'}
          </button>
        </div>
      </form>
    </Modal>
  );
}
