"use client";

import { motion } from "motion/react";
import { cn } from "@/lib/utils";

export function Switch({
  checked,
  onCheckedChange,
  disabled,
  label,
}: {
  checked: boolean;
  onCheckedChange: (v: boolean) => void;
  disabled?: boolean;
  label: string;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      onClick={() => onCheckedChange(!checked)}
      className={cn(
        "relative inline-flex h-7 w-12 shrink-0 items-center rounded-full border border-border p-0.5 transition-colors disabled:opacity-50",
        checked ? "bg-brand-gradient" : "bg-foreground/10",
      )}
    >
      <motion.span
        layout
        transition={{ type: "spring", stiffness: 600, damping: 32 }}
        className={cn("size-6 rounded-full bg-white shadow-md", checked ? "ml-auto" : "ml-0")}
      />
    </button>
  );
}
