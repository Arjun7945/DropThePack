"use client";

import { motion } from "motion/react";
import { useState } from "react";
import { humanize } from "@/lib/format";

/**
 * Shipments by status as horizontal bars: one series, so one hue and no legend.
 * Values sit beside each bar in text ink; hovering a row highlights it.
 */
export function StatusChart({ data }: { data: Record<string, number> }) {
  const rows = Object.entries(data)
    .filter(([, v]) => v > 0)
    .sort((a, b) => b[1] - a[1]);
  const max = Math.max(1, ...rows.map(([, v]) => v));
  const [hover, setHover] = useState<string | null>(null);
  if (rows.length === 0) return <p className="text-sm text-muted">No shipments yet.</p>;
  return (
    <figure>
      <figcaption className="sr-only">Number of shipments in each status</figcaption>
      <ul className="space-y-0.5" role="list">
        {rows.map(([k, v], i) => (
          <li
            key={k}
            onMouseEnter={() => setHover(k)}
            onMouseLeave={() => setHover(null)}
            className="grid grid-cols-[9rem_1fr_3rem] items-center gap-3 rounded-lg px-2 py-1.5 transition-colors hover:bg-foreground/[0.04]"
          >
            <span className="truncate text-sm text-muted">{humanize(k)}</span>
            <span className="relative h-3">
              <motion.span
                initial={{ width: 0 }}
                animate={{ width: `${(v / max) * 100}%` }}
                transition={{ delay: i * 0.05, type: "spring", stiffness: 120, damping: 20 }}
                className="absolute inset-y-0 left-0 rounded-r-[4px] bg-brand-500 transition-opacity"
                style={{ opacity: hover && hover !== k ? 0.45 : 1 }}
              />
            </span>
            <span className="text-right text-sm font-semibold tabular-nums">{v.toLocaleString("en-IN")}</span>
          </li>
        ))}
      </ul>
    </figure>
  );
}
