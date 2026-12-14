"use client";

import { motion } from "motion/react";
import Link from "next/link";
import { useId } from "react";
import { cn } from "@/lib/utils";

/** The Drop the Pack mark: a parcel with a relay arrow, drawn as SVG so it animates and themes cleanly. */
export function LogoMark({ size = 36, animated = true, className }: { size?: number; animated?: boolean; className?: string }) {
  // Unique gradient ids: several logos can be on one page, and a duplicate id inside a hidden one renders blank.
  const uid = useId().replace(/:/g, "");
  const g = `dtp-g-${uid}`;
  const p = `dtp-p-${uid}`;
  return (
    <motion.svg
      width={size}
      height={size}
      viewBox="0 0 48 48"
      className={className}
      initial={animated ? { rotate: -12, scale: 0.8, opacity: 0 } : false}
      animate={{ rotate: 0, scale: 1, opacity: 1 }}
      whileHover={animated ? { rotate: [0, -8, 8, 0], transition: { duration: 0.6 } } : undefined}
      transition={{ type: "spring", stiffness: 260, damping: 18 }}
      aria-hidden
    >
      <defs>
        <linearGradient id={g} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#10b981" />
          <stop offset="60%" stopColor="#14b8a6" />
          <stop offset="100%" stopColor="#22d3ee" />
        </linearGradient>
        <linearGradient id={p} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#fcd34d" />
          <stop offset="100%" stopColor="#f59e0b" />
        </linearGradient>
      </defs>
      <rect x="2" y="2" width="44" height="44" rx="14" fill={`url(#${g})`} />
      <path d="M14 19.5 24 14l10 5.5v11L24 36l-10-5.5z" fill={`url(#${p})`} />
      <path d="M14 19.5 24 25l10-5.5M24 25v11" stroke="#7c4a03" strokeOpacity=".35" strokeWidth="1.4" fill="none" />
      <path d="m19 16.8 10 5.4" stroke="#fff" strokeOpacity=".7" strokeWidth="2" strokeLinecap="round" />
      <motion.path
        d="M8 34c4 6 12 8 18 6"
        stroke="#fff"
        strokeWidth="2.4"
        strokeLinecap="round"
        fill="none"
        initial={animated ? { pathLength: 0 } : false}
        animate={{ pathLength: 1 }}
        transition={{ duration: 1, delay: 0.3 }}
      />
      <motion.path
        d="m23 37.5 3.2 2.6-3.6 2"
        stroke="#fff"
        strokeWidth="2.4"
        strokeLinecap="round"
        strokeLinejoin="round"
        fill="none"
        initial={animated ? { opacity: 0 } : false}
        animate={{ opacity: 1 }}
        transition={{ delay: 1.1 }}
      />
    </motion.svg>
  );
}

export function Logo({ className, href = "/" }: { className?: string; href?: string }) {
  return (
    <Link href={href} className={cn("group inline-flex items-center gap-2.5", className)} aria-label="Drop the Pack home">
      <LogoMark />
      <span className="font-display text-lg font-bold tracking-tight">
        Drop<span className="text-gradient">the</span>Pack
      </span>
    </Link>
  );
}
