import type { ReactNode } from 'react';
import { Logo } from './Logo';

export default function AuthShell({ title, subtitle, children }: { title: string; subtitle?: ReactNode; children: ReactNode }) {
  return (
    <div className="auth-page">
      <div className="auth-card">
        <div className="auth-brand">
          <Logo />
        </div>
        <h1>{title}</h1>
        {subtitle && <p className="muted auth-subtitle">{subtitle}</p>}
        {children}
      </div>
      <p className="auth-foot">Gift lists for holidays, birthdays, and everything in between.</p>
    </div>
  );
}
