import { createStore, useStore } from "zustand";
import type { SessionTokens } from "@/lib/api/types";

/**
 * The signed-in session. The short-lived access token lives in memory only; the refresh token is kept in
 * localStorage so a reload can restore the session. Signing out (or a rejected refresh) clears both.
 */
export type SessionStatus = "restoring" | "signedOut" | "signedIn";

export interface SessionState {
  status: SessionStatus;
  userId: string | null;
  accessToken: string | null;
  accessExpiresAt: number;
  refreshToken: string | null;
}

const STORAGE_KEY = "dtp.session.v1";

type Persisted = { refreshToken: string; userId: string };

function readPersisted(): Persisted | null {
  if (typeof window === "undefined") return null;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<Persisted>;
    return parsed.refreshToken && parsed.userId ? { refreshToken: parsed.refreshToken, userId: parsed.userId } : null;
  } catch {
    return null;
  }
}

function writePersisted(value: Persisted | null) {
  if (typeof window === "undefined") return;
  if (value) window.localStorage.setItem(STORAGE_KEY, JSON.stringify(value));
  else window.localStorage.removeItem(STORAGE_KEY);
}

export const sessionStore = createStore<SessionState>(() => ({
  status: "restoring",
  userId: null,
  accessToken: null,
  accessExpiresAt: 0,
  refreshToken: null,
}));

export const session = {
  /** Loads the stored refresh token (browser only). Returns true when there is a session to restore. */
  hydrate(): boolean {
    const stored = readPersisted();
    if (!stored) {
      sessionStore.setState({ status: "signedOut", userId: null, accessToken: null, accessExpiresAt: 0, refreshToken: null });
      return false;
    }
    sessionStore.setState({ refreshToken: stored.refreshToken, userId: stored.userId });
    return true;
  },
  signIn(tokens: SessionTokens) {
    writePersisted({ refreshToken: tokens.refreshToken, userId: tokens.userId });
    sessionStore.setState({
      status: "signedIn",
      userId: tokens.userId,
      accessToken: tokens.accessToken,
      accessExpiresAt: new Date(tokens.accessTokenExpiresAt).getTime(),
      refreshToken: tokens.refreshToken,
    });
  },
  signOut() {
    writePersisted(null);
    sessionStore.setState({ status: "signedOut", userId: null, accessToken: null, accessExpiresAt: 0, refreshToken: null });
  },
  get(): SessionState {
    return sessionStore.getState();
  },
};

export function useSession<T>(selector: (s: SessionState) => T): T {
  return useStore(sessionStore, selector);
}
