"use client";

import { motion } from "motion/react";
import { cn } from "@/lib/utils";

/** A delivery rider on a scooter with a parcel, gently bobbing. Used on empty states and the board. */
export function RiderIllustration({ className }: { className?: string }) {
  return (
    <motion.svg viewBox="0 0 220 150" className={cn("w-full", className)} aria-hidden>
      <defs>
        <linearGradient id="ri-body" x1="0" x2="1">
          <stop offset="0" stopColor="#10b981" />
          <stop offset="1" stopColor="#22d3ee" />
        </linearGradient>
      </defs>
      <ellipse cx="110" cy="136" rx="80" ry="6" fill="currentColor" opacity=".08" />
      {[0, 1, 2].map((i) => (
        <motion.line
          key={i}
          x1={18}
          x2={58}
          y1={78 + i * 14}
          y2={78 + i * 14}
          stroke="#10b981"
          strokeWidth="3"
          strokeLinecap="round"
          animate={{ x1: [18, -10], x2: [58, 20], opacity: [0.8, 0] }}
          transition={{ duration: 0.9, repeat: Infinity, delay: i * 0.25, ease: "easeIn" }}
        />
      ))}
      <motion.g animate={{ y: [0, -3, 0] }} transition={{ duration: 0.6, repeat: Infinity, ease: "easeInOut" }}>
        <path d="M70 108h70l14-22h-30l-10 14H82z" fill="url(#ri-body)" />
        <rect x="76" y="62" width="40" height="34" rx="5" fill="#f59e0b" />
        <path d="M76 74h40M96 62v34" stroke="#7c4a03" strokeOpacity=".3" strokeWidth="2" />
        <circle cx="140" cy="44" r="12" fill="#0b1512" opacity=".85" />
        <rect x="128" y="40" width="24" height="7" rx="3.5" fill="#22d3ee" />
        <path d="M134 56c-6 12-6 26 2 32h18l-6-30z" fill="#10b981" />
        <path d="M148 64l18 14" stroke="#0b1512" strokeWidth="5" strokeLinecap="round" />
        <path d="M156 86l14-18" stroke="#334155" strokeWidth="4" strokeLinecap="round" />
      </motion.g>
      {[86, 162].map((cx) => (
        // Placed by the outer group and drawn around 0,0, so the wheel spins about its own hub. The transform origin
        // of an SVG element is relative to its own box here, and pixel origins threw the wheels out of the picture.
        <g key={cx} transform={`translate(${cx} 112)`}>
          <motion.g data-wheel animate={{ rotate: 360 }} transition={{ duration: 0.8, repeat: Infinity, ease: "linear" }}>
            <circle r="16" fill="#0b1512" stroke="#94a3b8" strokeWidth="2.5" />
            <path d="M0 -13V13M-13 0H13M-9.2 -9.2L9.2 9.2M-9.2 9.2L9.2 -9.2" stroke="#94a3b8" strokeWidth="1.5" strokeLinecap="round" />
            <circle r="4.5" fill="#e2e8f0" />
          </motion.g>
        </g>
      ))}
    </motion.svg>
  );
}

/** Three relay riders passing one parcel along a curved road. Used in the hero on small screens and in auth. */
export function RelayIllustration({ className }: { className?: string }) {
  const path = "M20 120 C 80 20, 160 180, 240 80 S 360 40, 380 110";
  return (
    <svg viewBox="0 0 400 160" className={cn("w-full", className)} aria-hidden>
      <defs>
        <linearGradient id="relay-road" x1="0" x2="1">
          <stop offset="0" stopColor="#10b981" />
          <stop offset=".5" stopColor="#22d3ee" />
          <stop offset="1" stopColor="#a78bfa" />
        </linearGradient>
      </defs>
      <path d={path} stroke="currentColor" strokeOpacity=".08" strokeWidth="14" fill="none" strokeLinecap="round" />
      <path d={path} stroke="url(#relay-road)" strokeWidth="3" fill="none" strokeDasharray="8 10" className="animate-dash" />
      {[
        [20, 120, "A"],
        [160, 112, "B"],
        [262, 68, "C"],
        [380, 110, "★"],
      ].map(([x, y, t], i) => (
        <g key={i}>
          <circle cx={x as number} cy={y as number} r="13" className="animate-pulse-ring" fill="#10b981" opacity=".3" style={{ transformOrigin: `${x}px ${y}px`, animationDelay: `${i * 0.4}s` }} />
          <circle cx={x as number} cy={y as number} r="11" fill={i === 3 ? "#f59e0b" : "#10b981"} />
          <text x={x as number} y={(y as number) + 4} textAnchor="middle" fontSize="11" fontWeight="700" fill="#fff">
            {t as string}
          </text>
        </g>
      ))}
      <g>
        <rect x="-9" y="-9" width="18" height="18" rx="4" fill="#f59e0b" stroke="#fff" strokeWidth="2">
          <animateMotion dur="6s" repeatCount="indefinite" path={path} rotate="auto" />
        </rect>
      </g>
    </svg>
  );
}
