import { Link } from 'react-router-dom';
import type { GiftList } from '../api';
import { countdown, formatDate, occasionLabel } from '../format';

function ownerVisibility(list: GiftList): string {
  const extra = list.shareCount ? list.shareCount : 0;
  if (list.groupVisible) return extra ? `Your groups + ${extra} more` : 'Visible to your groups';
  return extra ? `Private · shared with ${extra}` : 'Private';
}

export default function ListCard({ list }: { list: GiftList }) {
  const cd = countdown(list.eventDate);
  const occ = list.occasion.toLowerCase();
  const claimed = list.claimedCount ?? 0;
  const pct = list.itemCount > 0 ? Math.round((claimed / list.itemCount) * 100) : 0;

  return (
    <Link to={`/lists/${list.id}`} className={`list-card occ-${occ}`}>
      <div className="list-card-band" />
      <div className="list-card-body">
        <div className="list-card-top">
          <span className={`pill pill-${occ}`}>{occasionLabel(list.occasion)}</span>
          {cd && <span className={`countdown ${cd.soon ? 'soon' : ''} ${cd.past ? 'past' : ''}`}>{cd.text}</span>}
        </div>
        <h3>{list.title}</h3>
        <p className="muted small">
          {list.owner ? formatDate(list.eventDate) ?? 'No date set' : `${list.ownerName}'s list`}
          {!list.owner && list.eventDate && ` · ${formatDate(list.eventDate)}`}
        </p>
        <div className="list-card-foot">
          <span>
            {list.itemCount} {list.itemCount === 1 ? 'gift' : 'gifts'}
          </span>
          {list.owner ? (
            <span className="muted">{ownerVisibility(list)}</span>
          ) : (
            <span className="muted">{claimed} checked off</span>
          )}
        </div>
        {!list.owner && list.itemCount > 0 && (
          <div className="progress" aria-label={`${claimed} of ${list.itemCount} checked off`}>
            <div style={{ width: `${pct}%` }} />
          </div>
        )}
      </div>
    </Link>
  );
}
