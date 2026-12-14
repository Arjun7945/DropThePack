"use client";

import { useEffect, useRef, useSyncExternalStore } from "react";
import { realtime, type RealtimeMessage } from "./client";

/** Calls `handler` for every message on `destination` while the component is mounted. */
export function useRealtime(destination: string | null | undefined, handler: (m: RealtimeMessage) => void) {
  const ref = useRef(handler);
  useEffect(() => {
    ref.current = handler;
  });
  useEffect(() => {
    if (!destination) return;
    return realtime.subscribe(destination, (m) => ref.current(m));
  }, [destination]);
}

export function useRealtimeConnected(): boolean {
  return useSyncExternalStore(
    (cb) => realtime.onConnectionChange(cb),
    () => realtime.isConnected(),
    () => false,
  );
}
