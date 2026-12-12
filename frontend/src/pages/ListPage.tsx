import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api, errorMessage, type GiftList, type Item, type ItemInput, type ListDetail, type PurchaseStatus } from '../api';
import { countdown, formatDate, formatPrice, hostOf, occasionLabel, safeUrl } from '../format';
import ItemForm, { PRIORITIES } from '../components/ItemForm';
import ListFormModal from '../components/ListFormModal';
import SharePanel from '../components/SharePanel';
import CommentThread from '../components/CommentThread';
import CopyListModal from '../components/CopyListModal';

export default function ListPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [data, setData] = useState<ListDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const [editingItem, setEditingItem] = useState<number | null>(null);
  const [editingList, setEditingList] = useState(false);
  const [copying, setCopying] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    setData(null);
    api.get<ListDetail>(`/lists/${id}`).then(setData).catch((e) => setError(errorMessage(e)));
  }, [id]);

  if (error) {
    return (
      <div className="empty">
        <p>{error}</p>
        <Link to="/" className="btn">
          Back to my lists
        </Link>
      </div>
    );
  }
  if (!data) return <p className="muted">Loading…</p>;

  const { list, items } = data;
  const isOwner = list.owner;
  const occ = list.occasion.toLowerCase();
  const cd = countdown(list.eventDate);

  const setList = (l: GiftList) => setData((d) => d && { ...d, list: l });
  const replaceItem = (item: Item) => setData((d) => d && { ...d, items: d.items.map((i) => (i.id === item.id ? item : i)) });

  async function addItem(input: ItemInput) {
    const item = await api.post<Item>(`/lists/${list.id}/items`, input);
    setData((d) => d && { list: { ...d.list, itemCount: d.list.itemCount + 1 }, items: sortItems([...d.items, item]) });
  }

  async function saveItem(itemId: number, input: ItemInput) {
    const item = await api.put<Item>(`/lists/${list.id}/items/${itemId}`, input);
    setData((d) => d && { ...d, items: sortItems(d.items.map((i) => (i.id === item.id ? item : i))) });
    setEditingItem(null);
  }

  async function deleteItem(item: Item) {
    if (!confirm(`Remove "${item.name}" from this list?`)) return;
    try {
      await api.del(`/lists/${list.id}/items/${item.id}`);
      setData((d) => d && { list: { ...d.list, itemCount: d.list.itemCount - 1 }, items: d.items.filter((i) => i.id !== item.id) });
    } catch (e) {
      setActionError(errorMessage(e));
    }
  }

  async function toggleClaim(item: Item) {
    setActionError(null);
    try {
      const updated = item.claimedByMe
        ? await api.del<Item>(`/lists/${list.id}/items/${item.id}/claim`)
        : await api.post<Item>(`/lists/${list.id}/items/${item.id}/claim`);
      replaceItem(updated);
    } catch (e) {
      setActionError(errorMessage(e));
      api.get<ListDetail>(`/lists/${list.id}`).then(setData);
    }
  }

  async function deleteList() {
    if (!confirm(`Delete "${list.title}" and all its gifts? This can't be undone.`)) return;
    await api.del(`/lists/${list.id}`);
    navigate('/');
  }

  async function leaveList() {
    if (!confirm(`Remove "${list.title}" from your lists?`)) return;
    await api.del(`/lists/${list.id}/membership`);
    navigate('/');
  }

  const claimedCount = items.filter((i) => i.claimed).length;

  return (
    <>
      <Link to="/" className="back-link">
        ← All lists
      </Link>

      <header className={`list-hero occ-${occ}`}>
        <div className="list-hero-main">
          <div className="list-hero-meta">
            <span className={`pill pill-${occ}`}>{occasionLabel(list.occasion)}</span>
            {list.eventDate && <span className="muted">{formatDate(list.eventDate)}</span>}
            {cd && <span className={`countdown ${cd.soon ? 'soon' : ''} ${cd.past ? 'past' : ''}`}>{cd.text}</span>}
          </div>
          <h1>{list.title}</h1>
          {!isOwner && <p className="muted">{list.ownerName}'s list</p>}
          {list.description && <p className="list-description">{list.description}</p>}
        </div>
        <div className="list-hero-actions">
          {isOwner ? (
            <>
              <button className="btn btn-sm" onClick={() => setEditingList(true)}>
                Edit
              </button>
              <button className="btn btn-sm btn-ghost" onClick={() => setCopying(true)}>
                Copy list
              </button>
              <button className="btn btn-sm btn-danger-ghost" onClick={deleteList}>
                Delete
              </button>
            </>
          ) : (
            list.sharedDirectly && (
              <button className="btn btn-sm btn-ghost" onClick={leaveList}>
                Remove from my lists
              </button>
            )
          )}
        </div>
      </header>

      <div className={isOwner ? 'list-layout' : 'list-layout single'}>
        <section>
          <div className="items-head">
            <h2 className="section-title">
              {items.length} {items.length === 1 ? 'gift' : 'gifts'}
              {!isOwner && items.length > 0 && <span className="muted"> · {claimedCount} checked off</span>}
            </h2>
            {isOwner && !adding && (
              <button className="btn btn-primary btn-sm" onClick={() => setAdding(true)}>
                + Add a gift
              </button>
            )}
          </div>

          {isOwner && adding && (
            <div className="panel">
              <ItemForm onSubmit={addItem} onCancel={() => setAdding(false)} />
            </div>
          )}

          {!isOwner && items.length > 0 && (
            <p className="checkoff-hint">
              Check off what you're getting so nobody doubles up. {list.ownerName} won't see what's checked.
            </p>
          )}

          {actionError && <p className="error">{actionError}</p>}

          {items.length === 0 && !adding && (
            <div className="empty">
              <p>
                {isOwner ? 'Nothing on this list yet.' : `${list.ownerName} hasn't added any gifts yet.`}
                {isOwner && (
                  <>
                    <br />
                    <span className="muted">Add a few ideas so people know what you'd love.</span>
                  </>
                )}
              </p>
              {isOwner && (
                <button className="btn" onClick={() => setAdding(true)}>
                  Add your first gift
                </button>
              )}
            </div>
          )}

          <ul className="items">
            {items.map((item) =>
              editingItem === item.id ? (
                <li key={item.id} className="panel">
                  <ItemForm existing={item} onSubmit={(input) => saveItem(item.id, input)} onCancel={() => setEditingItem(null)} />
                </li>
              ) : (
                <ItemRow
                  key={item.id}
                  item={item}
                  listId={list.id}
                  ownerName={list.ownerName}
                  isOwner={isOwner}
                  onUpdated={replaceItem}
                  onEdit={() => setEditingItem(item.id)}
                  onDelete={() => deleteItem(item)}
                  onToggleClaim={() => toggleClaim(item)}
                />
              ),
            )}
          </ul>
        </section>

        {isOwner && <SharePanel listId={list.id} groupVisible={list.groupVisible} onCountChange={(n) => setList({ ...list, shareCount: n })} />}
      </div>

      {copying && <CopyListModal list={list} onClose={() => setCopying(false)} onCopied={(l) => { setCopying(false); navigate(`/lists/${l.id}`); }} />}

      {editingList && (
        <ListFormModal
          existing={list}
          onClose={() => setEditingList(false)}
          onSaved={(l) => {
            setList(l);
            setEditingList(false);
          }}
        />
      )}
    </>
  );
}

function sortItems(items: Item[]): Item[] {
  return [...items].sort((a, b) => a.priority - b.priority || a.createdAt.localeCompare(b.createdAt));
}

interface ItemRowProps {
  item: Item;
  listId: number;
  ownerName: string;
  isOwner: boolean;
  onEdit: () => void;
  onDelete: () => void;
  onToggleClaim: () => void;
  onUpdated: (item: Item) => void;
}

const STATUS_OPTIONS: { value: PurchaseStatus; label: string }[] = [
  { value: 'CLAIMED', label: 'Checked off' },
  { value: 'BOUGHT', label: 'Bought' },
  { value: 'WRAPPED', label: 'Wrapped 🎁' },
];

function ItemRow({ item, listId, ownerName, isOwner, onEdit, onDelete, onToggleClaim, onUpdated }: ItemRowProps) {
  const [chatOpen, setChatOpen] = useState(false);
  const url = safeUrl(item.url);
  const image = safeUrl(item.imageUrl);
  const price = formatPrice(item.price);
  const priority = PRIORITIES.find((p) => p.value === item.priority);
  const claimedByOther = !!item.claimed && !item.claimedByMe;

  async function setStatus(status: PurchaseStatus) {
    onUpdated(await api.put<Item>(`/lists/${listId}/items/${item.id}/status`, { status }));
  }

  return (
    <li className={`item ${item.claimed ? 'item-claimed' : ''} ${item.claimedByMe ? 'item-mine' : ''}`}>
      <div className="item-row">
        {isOwner ? (
          <div className={`priority-dot p${item.priority}`} title={priority?.label} />
        ) : (
          <button
            type="button"
            role="checkbox"
            aria-checked={!!item.claimed}
            aria-label={item.claimedByMe ? `Uncheck ${item.name}` : `Check off ${item.name}`}
            title={claimedByOther ? `${item.claimedByName ?? 'Someone'} is getting this` : item.claimedByMe ? 'Uncheck' : "Check off: I'm getting this"}
            className={`check ${item.claimedByMe ? 'check-mine' : ''} ${claimedByOther ? 'check-other' : ''}`}
            disabled={claimedByOther}
            onClick={onToggleClaim}
          >
            {item.claimed && (
              <svg viewBox="0 0 16 16" aria-hidden="true">
                <path d="M3.5 8.5l3 3 6-7" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
              </svg>
            )}
          </button>
        )}
        {image && (
          <a className="item-thumb" href={url ?? image} target="_blank" rel="noopener noreferrer nofollow" tabIndex={-1}>
            <img src={image} alt="" loading="lazy" referrerPolicy="no-referrer" onError={(e) => (e.currentTarget.parentElement!.style.display = 'none')} />
          </a>
        )}
        <div className="item-main">
          <div className="item-title">
            <h3>{item.name}</h3>
            {item.priority === 1 && <span className="badge badge-must">Must have</span>}
          </div>
          <div className="item-meta">
            {price && <span className="price">{price}</span>}
            {url && (
              <a href={url} target="_blank" rel="noopener noreferrer nofollow">
                {hostOf(url)} ↗
              </a>
            )}
            {!isOwner && (
              <button className={`link-btn small chat-toggle ${chatOpen ? 'open' : ''}`} onClick={() => setChatOpen((o) => !o)}>
                💬 {item.commentCount ? `${item.commentCount} ${item.commentCount === 1 ? 'message' : 'messages'}` : 'Discuss'}
              </button>
            )}
          </div>
          {item.notes && <p className="item-notes">{item.notes}</p>}
        </div>
        <div className="item-actions">
          {isOwner ? (
            <>
              <button className="btn btn-sm btn-ghost" onClick={onEdit}>
                Edit
              </button>
              <button className="icon-btn" onClick={onDelete} aria-label={`Delete ${item.name}`}>
                ×
              </button>
            </>
          ) : item.claimedByMe ? (
            <select
              className={`status-select status-${(item.purchaseStatus ?? 'CLAIMED').toLowerCase()}`}
              value={item.purchaseStatus ?? 'CLAIMED'}
              onChange={(e) => setStatus(e.target.value as PurchaseStatus)}
              aria-label={`Progress on ${item.name}`}
            >
              {STATUS_OPTIONS.map((o) => (
                <option key={o.value} value={o.value}>
                  {o.label}
                </option>
              ))}
            </select>
          ) : claimedByOther ? (
            <span className="badge badge-claimed">{item.claimedByName ?? 'Someone'} is getting this</span>
          ) : null}
        </div>
      </div>
      {chatOpen && !isOwner && (
        <CommentThread listId={listId} itemId={item.id} ownerName={ownerName} onCountChange={(n) => onUpdated({ ...item, commentCount: n })} />
      )}
    </li>
  );
}
