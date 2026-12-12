import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage, type Comment } from '../api';

interface Props {
  listId: number;
  itemId: number;
  ownerName: string;
  onCountChange: (count: number) => void;
}

/** Chat about one gift. Never shown to the list's owner (the server refuses them too). */
export default function CommentThread({ listId, itemId, ownerName, onCountChange }: Props) {
  const [comments, setComments] = useState<Comment[] | null>(null);
  const [body, setBody] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const base = `/lists/${listId}/items/${itemId}/comments`;

  useEffect(() => {
    api.get<Comment[]>(base).then(setComments).catch((e) => setError(errorMessage(e)));
  }, [base]);

  function update(next: Comment[]) {
    setComments(next);
    onCountChange(next.length);
  }

  async function send(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const c = await api.post<Comment>(base, { body });
      update([...(comments ?? []), c]);
      setBody('');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function remove(c: Comment) {
    try {
      await api.del(`${base}/${c.id}`);
      update((comments ?? []).filter((x) => x.id !== c.id));
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <div className="thread">
      <p className="thread-note small">🤫 {ownerName} can't see this conversation.</p>
      {comments === null && !error && <p className="muted small">Loading…</p>}
      {comments?.length === 0 && <p className="muted small">No messages yet. Want to split it, or check a size?</p>}
      <ul className="thread-list">
        {comments?.map((c) => (
          <li key={c.id} className={c.mine ? 'mine' : ''}>
            <div className="thread-meta">
              <strong>{c.mine ? 'You' : c.authorName}</strong>
              <span className="muted">
                {new Date(c.createdAt).toLocaleString(undefined, { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })}
              </span>
              {c.mine && (
                <button className="link-btn small" onClick={() => remove(c)}>
                  Delete
                </button>
              )}
            </div>
            <p>{c.body}</p>
          </li>
        ))}
      </ul>
      <form className="share-form" onSubmit={send}>
        <input required maxLength={1000} placeholder="Write a message…" value={body} onChange={(e) => setBody(e.target.value)} aria-label="Message" />
        <button className="btn btn-primary btn-sm" disabled={busy}>
          Send
        </button>
      </form>
      {error && <p className="error small">{error}</p>}
    </div>
  );
}
