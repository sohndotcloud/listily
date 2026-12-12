import { useRef, useState, type FormEvent } from 'react';
import { api, errorMessage, type Item, type ItemInput, type LinkPreview } from '../api';

interface Props {
  existing?: Item;
  onSubmit: (input: ItemInput) => Promise<void>;
  onCancel: () => void;
}

export const PRIORITIES = [
  { value: 1, label: 'Must have' },
  { value: 2, label: 'Would love' },
  { value: 3, label: 'Nice to have' },
];

type Lookup =
  | { state: 'idle' }
  | { state: 'loading' }
  | { state: 'done'; text: string; ok: boolean };

/** Adds https:// to bare links like "example.com/thing"; returns null if it isn't link-shaped. */
function normalizeUrl(raw: string): string | null {
  const t = raw.trim();
  if (!t) return null;
  const withScheme = /^https?:\/\//i.test(t) ? t : `https://${t}`;
  try {
    const u = new URL(withScheme);
    return u.hostname.includes('.') ? u.toString() : null;
  } catch {
    return null;
  }
}

export default function ItemForm({ existing, onSubmit, onCancel }: Props) {
  const [name, setName] = useState(existing?.name ?? '');
  const [url, setUrl] = useState(existing?.url ?? '');
  const [price, setPrice] = useState(existing?.price != null ? String(existing.price) : '');
  const [notes, setNotes] = useState(existing?.notes ?? '');
  const [priority, setPriority] = useState(existing?.priority ?? 2);
  const [imageUrl, setImageUrl] = useState<string | null>(existing?.imageUrl ?? null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [lookup, setLookup] = useState<Lookup>({ state: 'idle' });
  const lastLooked = useRef<string | null>(existing?.url ?? null);
  const requestId = useRef(0);

  /**
   * Reads the product page behind the link and fills in the gift's name and price.
   * Automatic lookups only fill empty fields; the "Fill from link" button replaces both.
   */
  async function lookUp(rawUrl: string, overwrite: boolean) {
    const target = normalizeUrl(rawUrl);
    if (!target) return;
    lastLooked.current = rawUrl.trim();
    const id = ++requestId.current;
    setLookup({ state: 'loading' });
    try {
      const p = await api.get<LinkPreview>(`/link-preview?url=${encodeURIComponent(target)}`);
      if (id !== requestId.current) return;
      const site = p.siteName ?? new URL(p.url).hostname.replace(/^www\./, '');
      if (p.title) {
        const title = p.title.slice(0, 200);
        setName((n) => (overwrite || n.trim() === '' ? title : n));
      }
      if (p.imageUrl) {
        const img = p.imageUrl;
        setImageUrl((cur) => (overwrite || !cur ? img : cur));
      }
      if (p.price != null) {
        const found = p.price.toFixed(2);
        setPrice((cur) => (overwrite || cur === '' ? found : cur));
        let shown = `$${found}`;
        try {
          shown = new Intl.NumberFormat(undefined, { style: 'currency', currency: p.currency ?? 'USD' }).format(p.price);
        } catch {
          /* unknown currency code: keep the plain amount */
        }
        setLookup({ state: 'done', ok: true, text: `Found ${p.title ? 'the name and ' : ''}${shown} on ${site}` });
      } else if (p.title) {
        setLookup({ state: 'done', ok: false, text: `Got the name from ${site}, but no price. You can type it in.` });
      } else {
        setLookup({ state: 'done', ok: false, text: "Couldn't read details from that page. You can type them in." });
      }
    } catch (e) {
      if (id !== requestId.current) return;
      setLookup({ state: 'done', ok: false, text: `${errorMessage(e)}. You can fill in the details yourself.` });
    }
  }

  function autoLookUp(rawUrl: string) {
    if (rawUrl.trim() && rawUrl.trim() !== lastLooked.current) lookUp(rawUrl, false);
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    const finalUrl = url.trim() ? normalizeUrl(url) ?? url.trim() : null;
    setSaving(true);
    setError(null);
    try {
      await onSubmit({
        name,
        url: finalUrl,
        price: price === '' ? null : Number(price),
        notes: notes || null,
        priority,
        imageUrl,
      });
      if (!existing) {
        setImageUrl(null);
        setName('');
        setUrl('');
        setPrice('');
        setNotes('');
        setPriority(2);
        setLookup({ state: 'idle' });
        lastLooked.current = null;
      }
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setSaving(false);
    }
  }

  const canLookUp = normalizeUrl(url) !== null;

  return (
    <form className="item-form" onSubmit={submit}>
      <div className="item-form-grid">
        <div className="field span-2">
          <span className="field-row">
            <label htmlFor="item-url" className="field-label">
              Link <em className="optional">optional · paste one and we'll fill in the name and price</em>
            </label>
            {canLookUp && (
              <button
                type="button"
                className="link-btn small"
                disabled={lookup.state === 'loading'}
                onClick={() => lookUp(url, true)}
              >
                {lookup.state === 'loading' ? 'Checking…' : 'Fill from link'}
              </button>
            )}
          </span>
          <input
            id="item-url"
            autoFocus={!existing}
            value={url}
            onChange={(e) => setUrl(e.target.value)}
            onPaste={(e) => {
              const pasted = e.clipboardData.getData('text');
              // Only when the paste replaces the whole field, i.e. a fresh link.
              if (pasted && (url === '' || e.currentTarget.selectionEnd! - e.currentTarget.selectionStart! === url.length)) {
                setTimeout(() => autoLookUp(pasted), 0);
              }
            }}
            onBlur={(e) => autoLookUp(e.target.value)}
            placeholder="https://…"
            inputMode="url"
          />
          {lookup.state === 'done' && <small className={lookup.ok ? 'lookup-ok' : 'muted'}>{lookup.text}</small>}
          {imageUrl && (
            <div className="image-preview">
              <img src={imageUrl} alt="" referrerPolicy="no-referrer" onError={() => setImageUrl(null)} />
              <button type="button" className="link-btn small" onClick={() => setImageUrl(null)}>
                Remove photo
              </button>
            </div>
          )}
        </div>
        <label className="field span-2">
          <span>Gift</span>
          <input
            autoFocus={!!existing}
            required
            maxLength={200}
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder={lookup.state === 'loading' ? 'Looking up…' : 'Wool beanie, forest green'}
          />
        </label>
        <div className="field">
          <label htmlFor="item-price" className="field-label">
            Price <em className="optional">optional</em>
          </label>
          <div className={`price-input ${lookup.state === 'loading' ? 'loading' : ''}`}>
            <input
              id="item-price"
              type="number"
              min="0"
              step="0.01"
              value={price}
              onChange={(e) => setPrice(e.target.value)}
              placeholder={lookup.state === 'loading' ? 'Looking up…' : '0.00'}
            />
          </div>
        </div>
        <label className="field">
          <span>How much do you want it?</span>
          <select value={priority} onChange={(e) => setPriority(Number(e.target.value) as 1 | 2 | 3)}>
            {PRIORITIES.map((p) => (
              <option key={p.value} value={p.value}>
                {p.label}
              </option>
            ))}
          </select>
        </label>
        <label className="field span-2">
          <span>
            Notes <em className="optional">optional</em>
          </span>
          <input value={notes} maxLength={2000} onChange={(e) => setNotes(e.target.value)} placeholder="Size M, any color but yellow" />
        </label>
      </div>
      {error && <p className="error">{error}</p>}
      <div className="form-actions">
        <button type="button" className="btn btn-ghost" onClick={onCancel}>
          Cancel
        </button>
        <button className="btn btn-primary" disabled={saving}>
          {saving ? 'Saving…' : existing ? 'Save' : 'Add to list'}
        </button>
      </div>
    </form>
  );
}
