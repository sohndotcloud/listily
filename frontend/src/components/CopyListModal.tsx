import { useState, type FormEvent } from 'react';
import { api, errorMessage, type GiftList } from '../api';
import Modal from './Modal';

/** Suggests next year's title and date: "Christmas 2026" on 2026-12-25 → "Christmas 2027" on 2027-12-25. */
function nextYear(list: GiftList): { title: string; date: string } {
  const year = list.eventDate ? Number(list.eventDate.slice(0, 4)) : new Date().getFullYear();
  const title = list.title.includes(String(year)) ? list.title.replace(String(year), String(year + 1)) : `${list.title} (copy)`;
  const date = list.eventDate ? `${year + 1}${list.eventDate.slice(4)}` : '';
  return { title, date };
}

export default function CopyListModal({ list, onClose, onCopied }: { list: GiftList; onClose: () => void; onCopied: (l: GiftList) => void }) {
  const suggestion = nextYear(list);
  const [title, setTitle] = useState(suggestion.title);
  const [eventDate, setEventDate] = useState(suggestion.date);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onCopied(await api.post<GiftList>(`/lists/${list.id}/copy`, { title, eventDate: eventDate || null }));
    } catch (err) {
      setError(errorMessage(err));
      setBusy(false);
    }
  }

  return (
    <Modal title="Copy list" onClose={onClose}>
      <form className="form" onSubmit={submit}>
        <p className="muted small" style={{ margin: 0 }}>
          Makes a new list with all {list.itemCount} {list.itemCount === 1 ? 'gift' : 'gifts'}. Nothing is checked off on the copy.
        </p>
        <label className="field">
          <span>Title</span>
          <input autoFocus required maxLength={120} value={title} onChange={(e) => setTitle(e.target.value)} />
        </label>
        <label className="field">
          <span>
            Date <em className="optional">optional</em>
          </span>
          <input type="date" value={eventDate} onChange={(e) => setEventDate(e.target.value)} />
        </label>
        {error && <p className="error">{error}</p>}
        <div className="form-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button className="btn btn-primary" disabled={busy}>
            {busy ? 'Copying…' : 'Copy list'}
          </button>
        </div>
      </form>
    </Modal>
  );
}
