import { useEffect, useState, type FormEvent } from 'react';
import { api, errorMessage, type AddMemberResult, type Group } from '../api';
import { useAuth } from '../auth';
import CopyLink from '../components/CopyLink';

export default function Groups() {
  const [groups, setGroups] = useState<Group[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [newName, setNewName] = useState('');

  useEffect(() => {
    api.get<Group[]>('/groups').then(setGroups).catch((e) => setError(errorMessage(e)));
  }, []);

  const replace = (g: Group) => setGroups((gs) => (gs ?? []).map((x) => (x.id === g.id ? g : x)));
  const remove = (id: number) => setGroups((gs) => (gs ?? []).filter((x) => x.id !== id));

  async function create(e: FormEvent) {
    e.preventDefault();
    try {
      const g = await api.post<Group>('/groups', { name: newName });
      setGroups((gs) => [...(gs ?? []), g]);
      setNewName('');
      setCreating(false);
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <>
      <section className="page-head">
        <div>
          <p className="eyebrow">Your people</p>
          <h1>Groups</h1>
          <p className="muted page-lede">
            Everyone in a group can see each other's lists and check off what they're getting. The person whose list it is never sees what's
            been checked off.
          </p>
        </div>
        {!creating && (
          <button className="btn btn-primary" onClick={() => setCreating(true)}>
            + New group
          </button>
        )}
      </section>

      {creating && (
        <form className="panel inline-form" onSubmit={create}>
          <input autoFocus required maxLength={80} placeholder="e.g. The Garcias, College friends" value={newName} onChange={(e) => setNewName(e.target.value)} />
          <button className="btn btn-primary btn-sm">Create</button>
          <button type="button" className="btn btn-ghost btn-sm" onClick={() => setCreating(false)}>
            Cancel
          </button>
        </form>
      )}

      {error && <p className="error">{error}</p>}
      {groups === null && !error && <p className="muted">Loading…</p>}
      {groups?.length === 0 && (
        <div className="empty">
          <p>
            You're not in any groups yet.
            <br />
            <span className="muted">Make one and invite your family or friends.</span>
          </p>
        </div>
      )}

      <div className="group-grid">
        {groups?.map((g) => (
          <GroupCard key={g.id} group={g} onChange={replace} onLeft={() => remove(g.id)} />
        ))}
      </div>
    </>
  );
}

function GroupCard({ group, onChange, onLeft }: { group: Group; onChange: (g: Group) => void; onLeft: () => void }) {
  const { user } = useAuth();
  const [email, setEmail] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ text: string; link?: string } | null>(null);
  const [renaming, setRenaming] = useState(false);
  const [name, setName] = useState(group.name);

  async function add(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await api.post<AddMemberResult>(`/groups/${group.id}/members`, { email });
      if (res.member) {
        onChange({ ...group, members: [...group.members, res.member].sort((a, b) => a.displayName.localeCompare(b.displayName)) });
        setNotice({ text: `${res.member.displayName} already had an account, so they're in. We've let them know.` });
      } else if (res.pending) {
        const pending = [...group.pending.filter((p) => p.email !== res.pending!.email), res.pending];
        onChange({ ...group, pending });
        setNotice({
          text: `We emailed ${res.pending.email} an invite. They'll join ${group.name} when they sign up.`,
          link: res.inviteLink ?? undefined,
        });
      }
      setEmail('');
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  }

  async function removeMember(id: number, label: string) {
    const leaving = id === user?.id;
    if (!confirm(leaving ? `Leave ${group.name}? You'll stop seeing these lists.` : `Remove ${label} from ${group.name}?`)) return;
    try {
      await api.del(`/groups/${group.id}/members/${id}`);
      if (leaving) onLeft();
      else onChange({ ...group, members: group.members.filter((m) => m.id !== id) });
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function cancelInvite(inviteId: number, address: string) {
    if (!confirm(`Cancel the invite to ${address}?`)) return;
    try {
      await api.del(`/groups/${group.id}/invites/${inviteId}`);
      onChange({ ...group, pending: group.pending.filter((p) => p.inviteId !== inviteId) });
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  async function rename(e: FormEvent) {
    e.preventDefault();
    try {
      onChange(await api.patch<Group>(`/groups/${group.id}`, { name }));
      setRenaming(false);
    } catch (err) {
      setError(errorMessage(err));
    }
  }

  return (
    <section className="panel group-card">
      <div className="group-card-head">
        {renaming ? (
          <form className="inline-form" onSubmit={rename}>
            <input autoFocus required maxLength={80} value={name} onChange={(e) => setName(e.target.value)} />
            <button className="btn btn-primary btn-sm">Save</button>
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => setRenaming(false)}>
              Cancel
            </button>
          </form>
        ) : (
          <>
            <h3>{group.name}</h3>
            <button className="link-btn small" onClick={() => setRenaming(true)}>
              Rename
            </button>
          </>
        )}
      </div>
      <p className="muted small">
        {group.members.length} {group.members.length === 1 ? 'person' : 'people'}
        {group.pending.length > 0 && ` · ${group.pending.length} invited`}
      </p>

      <ul className="share-list">
        {group.members.map((m) => {
          const isMe = m.id === user?.id;
          return (
            <li key={m.id}>
              <span className="avatar avatar-sm" aria-hidden="true">
                {m.displayName.charAt(0).toUpperCase()}
              </span>
              <div className="share-who">
                <strong>
                  {m.displayName}
                  {isMe && <span className="muted"> (you)</span>}
                </strong>
                <span className="muted small">
                  {m.listCount} {m.listCount === 1 ? 'list' : 'lists'}
                  {m.creator && ' · made this group'}
                </span>
              </div>
              {(isMe || group.creator) && (
                <button className="link-btn small" onClick={() => removeMember(m.id, m.displayName)}>
                  {isMe ? 'Leave' : 'Remove'}
                </button>
              )}
            </li>
          );
        })}
        {group.pending.map((p) => (
          <li key={`p${p.inviteId}`}>
            <span className="avatar avatar-sm avatar-pending" aria-hidden="true">
              {p.email.charAt(0).toUpperCase()}
            </span>
            <div className="share-who">
              <strong>{p.email}</strong>
              <span className="badge badge-pending">Invited</span>
            </div>
            <button className="icon-btn" onClick={() => cancelInvite(p.inviteId, p.email)} aria-label={`Cancel invite to ${p.email}`}>
              ×
            </button>
          </li>
        ))}
      </ul>

      <form className="share-form group-add" onSubmit={add}>
        <input type="email" required placeholder="Add someone by email" value={email} onChange={(e) => setEmail(e.target.value)} aria-label={`Email to add to ${group.name}`} />
        <button className="btn btn-primary btn-sm" disabled={busy}>
          {busy ? '…' : 'Add'}
        </button>
      </form>
      {error && <p className="error small">{error}</p>}
      {notice && (
        <div className="notice">
          <p className="small">{notice.text}</p>
          {notice.link && <CopyLink link={notice.link} label="Or send them this invite link yourself:" />}
        </div>
      )}
    </section>
  );
}
