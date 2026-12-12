import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api, errorMessage, type Item, type PurchaseStatus, type Shopping, type ShoppingItem } from '../api';
import { countdown, formatPrice, safeUrl } from '../format';

const STATUS: { value: PurchaseStatus; label: string; short: string }[] = [
  { value: 'CLAIMED', label: 'To buy', short: 'To buy' },
  { value: 'BOUGHT', label: 'Bought', short: 'Bought' },
  { value: 'WRAPPED', label: 'Wrapped 🎁', short: 'Wrapped' },
];

export default function ShoppingPage() {
  const [data, setData] = useState<Shopping | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editingBudget, setEditingBudget] = useState(false);
  const [budgetInput, setBudgetInput] = useState('');

  useEffect(() => {
    api.get<Shopping>('/shopping').then(setData).catch((e) => setError(errorMessage(e)));
  }, []);

  const totals = useMemo(() => {
    const items = data?.items ?? [];
    const sum = (f: (i: ShoppingItem) => boolean) => items.filter(f).reduce((t, i) => t + (i.price ?? 0), 0);
    return {
      planned: sum(() => true),
      spent: sum((i) => i.status !== 'CLAIMED'),
      counts: Object.fromEntries(STATUS.map((s) => [s.value, items.filter((i) => i.status === s.value).length])) as Record<PurchaseStatus, number>,
      unpriced: items.filter((i) => i.price == null).length,
    };
  }, [data]);

  const byPerson = useMemo(() => {
    const m = new Map<number, { name: string; items: ShoppingItem[] }>();
    for (const i of data?.items ?? []) {
      const e = m.get(i.recipientId) ?? { name: i.recipientName, items: [] };
      e.items.push(i);
      m.set(i.recipientId, e);
    }
    return [...m.entries()];
  }, [data]);

  async function setStatus(i: ShoppingItem, status: PurchaseStatus) {
    try {
      await api.put<Item>(`/lists/${i.listId}/items/${i.itemId}/status`, { status });
      setData((d) => d && { ...d, items: d.items.map((x) => (x.itemId === i.itemId ? { ...x, status } : x)) });
    } catch (e) {
      setError(errorMessage(e));
    }
  }

  async function saveBudget(e: FormEvent) {
    e.preventDefault();
    try {
      setData(await api.put<Shopping>('/shopping/budget', { budget: budgetInput === '' ? null : Number(budgetInput) }));
      setEditingBudget(false);
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  if (error) return <p className="error">{error}</p>;
  if (!data) return <p className="muted">Loading…</p>;

  const budget = data.budget;
  const over = budget != null && totals.planned > budget;
  const pct = budget ? Math.min(100, Math.round((totals.planned / budget) * 100)) : 0;
  const spentPct = budget ? Math.min(100, Math.round((totals.spent / budget) * 100)) : 0;

  return (
    <>
      <section className="page-head">
        <div>
          <p className="eyebrow">Everything you've checked off</p>
          <h1>Shopping</h1>
        </div>
      </section>

      <div className="stat-row">
        <div className="stat">
          <span className="stat-label">Gifts</span>
          <span className="stat-value">{data.items.length}</span>
          <span className="muted small">
            {totals.counts.CLAIMED} to buy · {totals.counts.BOUGHT} bought · {totals.counts.WRAPPED} wrapped
          </span>
        </div>
        <div className="stat">
          <span className="stat-label">Planned</span>
          <span className="stat-value">{formatPrice(totals.planned) ?? '$0.00'}</span>
          <span className="muted small">{totals.unpriced > 0 ? `${totals.unpriced} without a price` : 'All gifts priced'}</span>
        </div>
        <div className="stat">
          <span className="stat-label">Spent so far</span>
          <span className="stat-value">{formatPrice(totals.spent) ?? '$0.00'}</span>
          <span className="muted small">Bought or wrapped</span>
        </div>
        <div className={`stat ${over ? 'stat-over' : ''}`}>
          <span className="stat-label">
            Budget
            {!editingBudget && (
              <button
                className="link-btn small"
                onClick={() => {
                  setBudgetInput(budget != null ? String(budget) : '');
                  setEditingBudget(true);
                }}
              >
                {budget != null ? 'Edit' : 'Set'}
              </button>
            )}
          </span>
          {editingBudget ? (
            <form className="inline-form" onSubmit={saveBudget}>
              <input autoFocus type="number" min="0" step="1" placeholder="e.g. 300" value={budgetInput} onChange={(e) => setBudgetInput(e.target.value)} />
              <button className="btn btn-primary btn-sm">Save</button>
            </form>
          ) : budget != null ? (
            <>
              <span className="stat-value">{formatPrice(budget)}</span>
              <div className="budget-bar" aria-label={`${pct}% of budget planned`}>
                <div className="budget-planned" style={{ width: `${pct}%` }} />
                <div className="budget-spent" style={{ width: `${spentPct}%` }} />
              </div>
              <span className={`small ${over ? 'error' : 'muted'}`}>
                {over ? `${formatPrice(totals.planned - budget)} over budget` : `${formatPrice(budget - totals.planned)} left`}
              </span>
            </>
          ) : (
            <span className="muted small">No budget set</span>
          )}
        </div>
      </div>

      {data.items.length === 0 ? (
        <div className="empty">
          <p>
            Nothing here yet.
            <br />
            <span className="muted">Check off gifts on other people's lists and they'll show up here.</span>
          </p>
          <Link to="/" className="btn">
            Browse lists
          </Link>
        </div>
      ) : (
        byPerson.map(([id, person]) => {
          const subtotal = person.items.reduce((t, i) => t + (i.price ?? 0), 0);
          return (
            <section key={id} className="section">
              <div className="person-head">
                <span className="avatar avatar-sm" aria-hidden="true">
                  {person.name.charAt(0).toUpperCase()}
                </span>
                <h3>For {person.name}</h3>
                <span className="muted small">{formatPrice(subtotal)}</span>
              </div>
              <ul className="shop-list">
                {person.items.map((i) => {
                  const cd = countdown(i.eventDate);
                  const image = safeUrl(i.imageUrl);
                  const url = safeUrl(i.url);
                  return (
                    <li key={i.itemId} className={`shop-item status-${i.status.toLowerCase()}`}>
                      {image ? <img className="shop-thumb" src={image} alt="" loading="lazy" referrerPolicy="no-referrer" /> : <div className="shop-thumb placeholder">🎁</div>}
                      <div className="shop-main">
                        <strong>{url ? <a href={url} target="_blank" rel="noopener noreferrer nofollow">{i.name}</a> : i.name}</strong>
                        <span className="muted small">
                          <Link to={`/lists/${i.listId}`}>{i.listTitle}</Link>
                          {cd && <span className={`countdown ${cd.soon ? 'soon' : ''}`}> · {cd.text}</span>}
                        </span>
                      </div>
                      <span className="price">{formatPrice(i.price) ?? '—'}</span>
                      <div className="status-pills" role="radiogroup" aria-label={`Progress on ${i.name}`}>
                        {STATUS.map((s) => (
                          <button
                            key={s.value}
                            role="radio"
                            aria-checked={i.status === s.value}
                            className={`status-pill ${i.status === s.value ? 'active' : ''}`}
                            onClick={() => setStatus(i, s.value)}
                          >
                            {s.short}
                          </button>
                        ))}
                      </div>
                    </li>
                  );
                })}
              </ul>
            </section>
          );
        })
      )}
    </>
  );
}
