import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, errorMessage, type GiftList, type Occasion } from '../api';
import { useAuth } from '../auth';
import { OCCASIONS } from '../format';
import ListCard from '../components/ListCard';
import ListFormModal from '../components/ListFormModal';
import { GiftMark } from '../components/Logo';

type Filter = 'ALL' | Occasion;

export default function Dashboard() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [lists, setLists] = useState<GiftList[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<Filter>('ALL');
  const [creating, setCreating] = useState(false);
  const [query, setQuery] = useState('');
  const [showPast, setShowPast] = useState(false);

  useEffect(() => {
    api.get<GiftList[]>('/lists').then(setLists).catch((e) => setError(errorMessage(e)));
  }, []);

  const { mine, people, past } = useMemo(() => {
    const q = query.trim().toLowerCase();
    const now = new Date();
    const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
    const matching = (lists ?? []).filter(
      (l) =>
        (filter === 'ALL' || l.occasion === filter) &&
        (!q || l.title.toLowerCase().includes(q) || l.ownerName.toLowerCase().includes(q) || (l.description ?? '').toLowerCase().includes(q)),
    );
    // Lists whose date has passed go in their own section, so the dashboard stays about what's coming up.
    const isPast = (l: GiftList) => l.eventDate != null && l.eventDate < today;
    const visible = matching.filter((l) => !isPast(l));
    // Everyone else's lists, one row per person.
    const byOwner = new Map<number, { name: string; lists: GiftList[] }>();
    for (const l of visible) {
      if (l.owner) continue;
      const entry = byOwner.get(l.ownerId) ?? { name: l.ownerName, lists: [] };
      entry.lists.push(l);
      byOwner.set(l.ownerId, entry);
    }
    return {
      mine: visible.filter((l) => l.owner),
      people: [...byOwner.entries()].sort((a, b) => a[1].name.localeCompare(b[1].name)),
      past: matching.filter(isPast).reverse(),
    };
  }, [lists, filter, query]);

  const counts = useMemo(() => {
    const c: Record<Filter, number> = { ALL: 0, HOLIDAY: 0, BIRTHDAY: 0, OTHER: 0 };
    for (const l of lists ?? []) {
      c.ALL++;
      c[l.occasion]++;
    }
    return c;
  }, [lists]);

  return (
    <>
      <section className="page-head">
        <div>
          <p className="eyebrow">Hi, {user?.displayName.split(' ')[0]}</p>
          <h1>Your gift lists</h1>
        </div>
        <button className="btn btn-primary" onClick={() => setCreating(true)}>
          + New list
        </button>
      </section>

      <div className="dash-controls">
      <div className="chips" role="tablist">
        {([['ALL', 'All'], ...OCCASIONS.map((o) => [o.value, o.plural])] as [Filter, string][]).map(([value, label]) => (
          <button key={value} role="tab" aria-selected={filter === value} className={`chip ${filter === value ? 'active' : ''}`} onClick={() => setFilter(value)}>
            {label}
            <span className="chip-count">{counts[value]}</span>
          </button>
        ))}
      </div>
        <input
          type="search"
          className="search"
          placeholder="Search lists or people…"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          aria-label="Search lists"
        />
      </div>

      {error && <p className="error">{error}</p>}
      {lists === null && !error && <p className="muted">Loading your lists…</p>}

      {lists !== null && (
        <>
          <section className="section">
            <h2 className="section-title">My lists</h2>
            {mine.length === 0 && query ? (
              <p className="muted small">None of your lists match “{query}”.</p>
            ) : mine.length === 0 ? (
              <div className="empty">
                <GiftMark size={40} />
                <p>
                  {filter === 'ALL' ? "You haven't made a list yet." : 'No lists for this occasion yet.'}
                  <br />
                  <span className="muted">Start one for the holidays or an upcoming birthday.</span>
                </p>
                <button className="btn" onClick={() => setCreating(true)}>
                  Create a list
                </button>
              </div>
            ) : (
              <div className="card-grid">
                {mine.map((l) => (
                  <ListCard key={l.id} list={l} />
                ))}
              </div>
            )}
          </section>

          {query && mine.length + people.length + past.length === 0 && <p className="muted">No lists match “{query}”.</p>}

          <section className="section">
            <h2 className="section-title">Everyone's lists</h2>
            {people.length === 0 ? (
              <p className="muted small">
                Lists from people in your <Link to="/groups">groups</Link> show up here. Check off what you're getting; they won't see it.
              </p>
            ) : (
              people.map(([ownerId, person]) => (
                <div key={ownerId} className="person-row">
                  <div className="person-head">
                    <span className="avatar avatar-sm" aria-hidden="true">
                      {person.name.charAt(0).toUpperCase()}
                    </span>
                    <h3>{person.name}</h3>
                    <span className="muted small">
                      {person.lists.length} {person.lists.length === 1 ? 'list' : 'lists'}
                    </span>
                  </div>
                  <div className="card-grid">
                    {person.lists.map((l) => (
                      <ListCard key={l.id} list={l} />
                    ))}
                  </div>
                </div>
              ))
            )}
          </section>

          {past.length > 0 && (
            <section className="section">
              <button className="section-title section-toggle" onClick={() => setShowPast((v) => !v)} aria-expanded={showPast}>
                {showPast ? '▾' : '▸'} Past lists ({past.length})
              </button>
              {showPast && (
                <div className="card-grid past-grid">
                  {past.map((l) => (
                    <ListCard key={l.id} list={l} />
                  ))}
                </div>
              )}
            </section>
          )}
        </>
      )}

      {creating && <ListFormModal onClose={() => setCreating(false)} onSaved={(l) => navigate(`/lists/${l.id}`)} />}
    </>
  );
}
