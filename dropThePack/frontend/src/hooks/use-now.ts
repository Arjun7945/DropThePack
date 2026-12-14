"use client";

import { useEffect, useState } from "react";

/** The current time, ticking every `everyMs`. Starts at 0 until mounted so server and client markup agree. */
export function useNow(everyMs = 30_000): number {
  const [now, setNow] = useState(0);
  useEffect(() => {
    const tick = () => setNow(Date.now());
    tick();
    const id = setInterval(tick, everyMs);
    return () => clearInterval(id);
  }, [everyMs]);
  return now;
}
