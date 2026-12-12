export type Occasion = 'HOLIDAY' | 'BIRTHDAY' | 'OTHER';

export interface User {
  id: number;
  email: string;
  displayName: string;
}

export interface AuthResponse {
  token: string;
  user: User;
}

export interface GiftList {
  id: number;
  title: string;
  occasion: Occasion;
  eventDate: string | null;
  description: string | null;
  ownerId: number;
  ownerName: string;
  owner: boolean;
  itemCount: number;
  /** null for the owner: who's buying what stays a surprise */
  claimedCount: number | null;
  /** only set for the owner */
  shareCount: number | null;
  createdAt: string;
  /** everyone in the owner's groups can see it */
  groupVisible: boolean;
  /** the viewer was sent this list by email (rather than seeing it through a group) */
  sharedDirectly: boolean;
}

export interface Item {
  id: number;
  name: string;
  url: string | null;
  price: number | null;
  notes: string | null;
  priority: 1 | 2 | 3;
  claimed: boolean | null;
  claimedByMe: boolean;
  claimedByName: string | null;
  createdAt: string;
  imageUrl: string | null;
  /** only set when the viewer checked it off */
  purchaseStatus: PurchaseStatus | null;
  /** null for the owner: the gift chat is hidden from them */
  commentCount: number | null;
}

export type PurchaseStatus = 'CLAIMED' | 'BOUGHT' | 'WRAPPED';

export interface ItemInput {
  name: string;
  url: string | null;
  price: number | null;
  notes: string | null;
  priority: number;
  imageUrl: string | null;
}

export interface ListInput {
  title: string;
  occasion: Occasion;
  eventDate: string | null;
  description: string | null;
  groupVisible: boolean;
}

export interface ListDetail {
  list: GiftList;
  items: Item[];
}

export interface Share {
  id: number;
  email: string;
  displayName: string | null;
  pending: boolean;
  createdAt: string;
}

export interface Invite {
  id: number;
  email: string;
  status: 'PENDING' | 'ACCEPTED' | 'EXPIRED';
  createdAt: string;
  expiresAt: string;
  groupName: string | null;
}

const TOKEN_KEY = 'listily.token';

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (token: string) => localStorage.setItem(TOKEN_KEY, token),
  clear: () => localStorage.removeItem(TOKEN_KEY),
};

export class ApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

let onUnauthorized: () => void = () => {};
export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn;
}

type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

async function request<T>(method: Method, path: string, body?: unknown): Promise<T> {
  const isAuthRoute = path.startsWith('/auth/');
  const headers: Record<string, string> = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const token = tokenStore.get();
  if (token && !isAuthRoute) headers['Authorization'] = `Bearer ${token}`;

  const res = await fetch(`/api${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  if (res.status === 401 && !isAuthRoute) {
    tokenStore.clear();
    onUnauthorized();
  }
  if (!res.ok) {
    let message = 'Something went wrong. Please try again.';
    try {
      const data = await res.json();
      if (data?.message) message = data.message;
    } catch {
      /* no JSON body */
    }
    throw new ApiError(res.status, message);
  }
  if (res.status === 204) return undefined as T;
  return res.json() as Promise<T>;
}

export const api = {
  get: <T>(path: string) => request<T>('GET', path),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body ?? {}),
  put: <T>(path: string, body: unknown) => request<T>('PUT', path, body),
  patch: <T>(path: string, body: unknown) => request<T>('PATCH', path, body),
  del: <T = void>(path: string) => request<T>('DELETE', path),
};

export function errorMessage(e: unknown): string {
  return e instanceof Error ? e.message : 'Something went wrong. Please try again.';
}

export interface LinkPreview {
  url: string;
  title: string | null;
  price: number | null;
  currency: string | null;
  siteName: string | null;
  imageUrl: string | null;
}

export interface GroupMember {
  id: number;
  displayName: string;
  email: string;
  creator: boolean;
  listCount: number;
}

export interface PendingInvite {
  inviteId: number;
  email: string;
  expiresAt: string;
}

export interface Group {
  id: number;
  name: string;
  creator: boolean;
  members: GroupMember[];
  pending: PendingInvite[];
}

export interface AddMemberResult {
  member: GroupMember | null;
  pending: PendingInvite | null;
  inviteLink: string | null;
}

export interface ShoppingItem {
  itemId: number;
  name: string;
  url: string | null;
  imageUrl: string | null;
  price: number | null;
  status: PurchaseStatus;
  listId: number;
  listTitle: string;
  occasion: Occasion;
  eventDate: string | null;
  recipientId: number;
  recipientName: string;
}

export interface Shopping {
  budget: number | null;
  items: ShoppingItem[];
}

export interface Comment {
  id: number;
  authorId: number;
  authorName: string;
  mine: boolean;
  body: string;
  createdAt: string;
}

export interface Exchange {
  id: number;
  groupId: number;
  groupName: string;
  name: string;
  budget: number | null;
  exchangeDate: string | null;
  drawn: boolean;
  creator: boolean;
  joined: boolean;
  participants: string[];
  recipient: { id: number; displayName: string; lists: { id: number; title: string; occasion: Occasion }[] } | null;
}
