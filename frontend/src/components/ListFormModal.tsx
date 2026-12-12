import { useState, type FormEvent } from 'react';
import { api, errorMessage, type GiftList, type ListInput, type Occasion } from '../api';
import { OCCASIONS } from '../format';
import Modal from './Modal';

interface Props {
  existing?: GiftList;
  onSaved: (list: GiftList) => void;
  onClose: () => void;
}

export default function ListFormModal({ existing, onSaved, onClose }: Props) {
  const [title, setTitle] = useState(existing?.title ?? '');
  const [occasion, setOccasion] = useState<Occasion>(existing?.occasion ?? 'HOLIDAY');
  const [eventDate, setEventDate] = useState(existing?.eventDate ?? '');
  const [description, setDescription] = useState(existing?.description ?? '');
  const [groupVisible, setGroupVisible] = useState(existing?.groupVisible ?? true);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setSaving(true);
    setError(null);
    const body: ListInput = {
      title,
      occasion,
      eventDate: eventDate || null,
      description: description || null,
      groupVisible,
    };
    try {
      const saved = existing
        ? await api.put<GiftList>(`/lists/${existing.id}`, body)
        : await api.post<GiftList>('/lists', body);
      onSaved(saved);
    } catch (err) {
      setError(errorMessage(err));
      setSaving(false);
    }
  }

  return (
    <Modal title={existing ? 'Edit list' : 'New gift list'} onClose={onClose}>
      <form onSubmit={submit} className="form">
        <label className="field">
          <span>Occasion</span>
          <div className="segmented" role="radiogroup">
            {OCCASIONS.map((o) => (
              <button
                type="button"
                key={o.value}
                role="radio"
                aria-checked={occasion === o.value}
                className={`seg seg-${o.value.toLowerCase()} ${occasion === o.value ? 'active' : ''}`}
                onClick={() => setOccasion(o.value)}
              >
                {o.label}
              </button>
            ))}
          </div>
        </label>
        <label className="field">
          <span>Title</span>
          <input
            autoFocus
            required
            maxLength={120}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder={occasion === 'BIRTHDAY' ? "Maya's 8th birthday" : 'Christmas 2026'}
          />
        </label>
        <label className="field">
          <span>
            Date <em className="optional">optional</em>
          </span>
          <input type="date" value={eventDate} onChange={(e) => setEventDate(e.target.value)} />
        </label>
        <label className="field">
          <span>
            Note for gift-givers <em className="optional">optional</em>
          </span>
          <textarea
            rows={3}
            maxLength={2000}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="Sizes, favorite colors, things to avoid…"
          />
        </label>
        <label className="toggle">
          <input type="checkbox" checked={groupVisible} onChange={(e) => setGroupVisible(e.target.checked)} />
          <span>
            <strong>Visible to my groups</strong>
            <small className="muted">
              {groupVisible
                ? "Everyone in your groups can see this list and check off gifts. You won't see what's checked."
                : "Private: only people you share it with by email can see it."}
            </small>
          </span>
        </label>
        {error && <p className="error">{error}</p>}
        <div className="form-actions">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button className="btn btn-primary" disabled={saving}>
            {saving ? 'Saving…' : existing ? 'Save changes' : 'Create list'}
          </button>
        </div>
      </form>
    </Modal>
  );
}
