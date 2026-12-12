export function GiftMark({ size = 28 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 32 32" aria-hidden="true">
      <rect x="4" y="13" width="24" height="15" rx="3" fill="var(--pine)" />
      <rect x="2" y="8" width="28" height="6" rx="2" fill="var(--berry)" />
      <rect x="14" y="8" width="4" height="20" fill="var(--ribbon)" />
      <path d="M16 8c-2-4-7-5-7-2s4 2 7 2zM16 8c2-4 7-5 7-2s-4 2-7 2z" fill="var(--ribbon)" />
    </svg>
  );
}

export function Logo() {
  return (
    <span className="logo">
      <GiftMark />
      <span>Listily</span>
    </span>
  );
}
