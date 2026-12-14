"use client";

import { Star } from "lucide-react";
import { motion } from "motion/react";
import { cn } from "@/lib/utils";

export function StarInput({ value, onChange, size = 32, label = "Rating" }: { value: number; onChange: (v: number) => void; size?: number; label?: string }) {
  return (
    <div role="radiogroup" aria-label={label} className="flex gap-1.5">
      {[1, 2, 3, 4, 5].map((n) => (
        <motion.button
          key={n}
          type="button"
          role="radio"
          aria-checked={value === n}
          aria-label={`${n} star${n > 1 ? "s" : ""}`}
          whileHover={{ scale: 1.15, rotate: -8 }}
          whileTap={{ scale: 0.85 }}
          onClick={() => onChange(n)}
        >
          <Star
            style={{ width: size, height: size }}
            className={cn("transition-colors", n <= value ? "fill-pack-400 text-pack-400 drop-shadow-[0_0_8px_rgb(251_191_36/0.6)]" : "text-foreground/20")}
          />
        </motion.button>
      ))}
    </div>
  );
}

export function StarRow({ value, count }: { value?: number | null; count?: number }) {
  if (value == null) return <span className="text-xs text-muted">New partner</span>;
  return (
    <span className="inline-flex items-center gap-1 text-xs font-semibold">
      <Star className="size-3.5 fill-pack-400 text-pack-400" />
      {value.toFixed(1)}
      {count != null ? <span className="font-normal text-muted">({count})</span> : null}
    </span>
  );
}
