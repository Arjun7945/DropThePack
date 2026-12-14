"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { onSessionExpired, refreshAccessToken } from "@/lib/api/http";
import { session, sessionStore } from "@/lib/auth/session-store";
import { realtime } from "@/lib/realtime/client";

/**
 * Restores the session once per tab (refresh token -> access token), keeps the live connection in step with
 * sign-in state, and clears cached data when the session ends.
 */
export function SessionBootstrap() {
  const qc = useQueryClient();

  useEffect(() => {
    if (session.hydrate()) {
      refreshAccessToken()
        .then((token) => {
          if (!token) session.signOut();
        })
        .catch(() => {
          // offline: keep the refresh token and let screens retry; mark signed in only after a refresh succeeds
          sessionStore.setState({ status: "signedOut" });
        });
    }
  }, []);

  useEffect(() => {
    let last = sessionStore.getState().status;
    const unsub = sessionStore.subscribe((s) => {
      if (s.status === last) return;
      last = s.status;
      if (s.status === "signedIn") realtime.start();
      if (s.status === "signedOut") {
        void realtime.stop();
        qc.clear();
      }
    });
    if (last === "signedIn") realtime.start();
    const off = onSessionExpired(() => qc.clear());
    return () => {
      unsub();
      off();
    };
  }, [qc]);

  return null;
}
