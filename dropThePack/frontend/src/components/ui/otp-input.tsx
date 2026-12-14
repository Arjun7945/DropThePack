"use client";

import { motion } from "motion/react";
import { useRef } from "react";
import { cn } from "@/lib/utils";

/** A 6-box code input with paste support and auto-advance. */
export function OtpInput({
  value,
  onChange,
  length = 6,
  autoFocus,
  invalid,
  onComplete,
}: {
  value: string;
  onChange: (v: string) => void;
  length?: number;
  autoFocus?: boolean;
  invalid?: boolean;
  onComplete?: (v: string) => void;
}) {
  const refs = useRef<(HTMLInputElement | null)[]>([]);
  const set = (next: string) => {
    const clean = next.replace(/\D/g, "").slice(0, length);
    onChange(clean);
    if (clean.length === length) onComplete?.(clean);
    refs.current[Math.min(clean.length, length - 1)]?.focus();
  };
  return (
    <motion.div
      className="flex justify-center gap-2 sm:gap-3"
      animate={invalid ? { x: [0, -10, 10, -6, 6, 0] } : { x: 0 }}
      transition={{ duration: 0.4 }}
    >
      {Array.from({ length }, (_, i) => {
        const ch = value[i] ?? "";
        const focused = value.length === i;
        return (
          <input
            key={i}
            ref={(el) => {
              refs.current[i] = el;
            }}
            inputMode="numeric"
            autoComplete={i === 0 ? "one-time-code" : "off"}
            aria-label={`Digit ${i + 1}`}
            autoFocus={autoFocus && i === 0}
            value={ch}
            onChange={(e) => {
              const typed = e.target.value.replace(/\D/g, "");
              if (typed.length > 1) set(value.slice(0, i) + typed);
              else if (typed) set(value.slice(0, i) + typed + value.slice(i + 1));
            }}
            onKeyDown={(e) => {
              if (e.key === "Backspace") {
                e.preventDefault();
                const at = ch ? i : Math.max(0, i - 1);
                onChange(value.slice(0, at) + value.slice(at + 1));
                refs.current[at]?.focus();
              }
            }}
            onPaste={(e) => {
              e.preventDefault();
              set(e.clipboardData.getData("text"));
            }}
            className={cn(
              "size-12 rounded-2xl border-2 bg-card-solid text-center font-mono text-xl font-bold outline-none transition-all sm:size-14 sm:text-2xl",
              invalid ? "border-rose-500/70" : ch ? "border-brand-500 shadow-glow" : focused ? "border-brand-500/50" : "border-border",
              "focus:scale-105 focus:border-brand-500",
            )}
          />
        );
      })}
    </motion.div>
  );
}
