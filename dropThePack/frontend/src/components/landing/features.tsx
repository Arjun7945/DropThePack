"use client";

import { BadgeCheck, Camera, IndianRupee, KeyRound, Map, RotateCcw, Scissors, Wallet } from "lucide-react";
import { motion } from "motion/react";
import { TiltCard } from "@/components/motion/interactive";
import { Reveal, Stagger, StaggerItem } from "@/components/motion/reveal";
import { cn } from "@/lib/utils";

const features = [
  {
    icon: KeyRound,
    title: "Handover codes",
    body: "A fresh 6-digit code for every change of hands. Three wrong tries lock it.",
    span: "lg:col-span-2",
    visual: <CodeVisual />,
  },
  { icon: Camera, title: "Photo proof", body: "Condition photos at pickup, every relay and the door.", span: "" },
  { icon: Map, title: "Live map", body: "Follow whoever holds the parcel, with a live ETA.", span: "" },
  {
    icon: Scissors,
    title: "Split the route",
    body: "Partners take just the part that's on their way. The rest stays open for the next one.",
    span: "lg:col-span-2",
    visual: <SplitVisual />,
  },
  { icon: BadgeCheck, title: "Verified people", body: "DigiLocker KYC and admin approval before anyone carries.", span: "" },
  { icon: IndianRupee, title: "Fair pricing", body: "Distance, weight and speed. Shown before you pay.", span: "" },
  { icon: Wallet, title: "Instant wallet", body: "Partners earn per leg, cash out to UPI or bank.", span: "" },
  { icon: RotateCcw, title: "Return to sender", body: "If the door stays shut, the parcel comes back safely.", span: "" },
];

export function Features() {
  return (
    <section id="features" className="relative py-28">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal className="mx-auto max-w-2xl text-center">
          <p className="text-sm font-bold uppercase tracking-[0.2em] text-brand-600 dark:text-brand-400">Built for trust</p>
          <h2 className="mt-3 font-display text-4xl font-bold tracking-tight sm:text-5xl">
            Strangers carrying your parcel? <span className="text-gradient">Here&apos;s why it works.</span>
          </h2>
        </Reveal>
        <Stagger inView className="mt-14 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {features.map((f) => {
            const Icon = f.icon;
            return (
              <StaggerItem key={f.title} className={cn(f.span)}>
                <TiltCard className="h-full">
                  <div className="glass group relative h-full overflow-hidden rounded-xl3 p-6 shadow-card">
                    <div className="absolute -right-10 -top-10 size-40 rounded-full bg-brand-500/10 blur-2xl transition-all duration-500 group-hover:bg-brand-500/25" />
                    <motion.span
                      whileHover={{ rotate: -10, scale: 1.1 }}
                      className="relative grid size-12 place-items-center rounded-2xl bg-brand-gradient text-white shadow-glow"
                    >
                      <Icon className="size-5" />
                    </motion.span>
                    <h3 className="relative mt-5 font-display text-lg font-semibold">{f.title}</h3>
                    <p className="relative mt-1.5 text-sm text-muted">{f.body}</p>
                    {f.visual ? <div className="relative mt-5">{f.visual}</div> : null}
                  </div>
                </TiltCard>
              </StaggerItem>
            );
          })}
        </Stagger>
      </div>
    </section>
  );
}

function CodeVisual() {
  const digits = ["4", "8", "2", "1", "0", "7"];
  return (
    <div className="flex gap-2">
      {digits.map((d, i) => (
        <motion.span
          key={i}
          initial={{ rotateX: 90, opacity: 0 }}
          whileInView={{ rotateX: 0, opacity: 1 }}
          viewport={{ once: true }}
          transition={{ delay: 0.3 + i * 0.08, type: "spring" }}
          className="grid h-12 w-10 place-items-center rounded-xl border border-brand-500/40 bg-brand-500/10 font-mono text-xl font-bold text-brand-700 dark:text-brand-300"
        >
          {d}
        </motion.span>
      ))}
    </div>
  );
}

function SplitVisual() {
  return (
    <svg viewBox="0 0 320 60" className="w-full">
      <line x1="10" y1="30" x2="310" y2="30" stroke="currentColor" strokeOpacity=".1" strokeWidth="10" strokeLinecap="round" />
      {[
        [10, 110, "#10b981"],
        [110, 220, "#22d3ee"],
        [220, 310, "#a78bfa"],
      ].map(([a, b, c], i) => (
        <motion.line
          key={i}
          x1={a as number}
          y1={30}
          x2={b as number}
          y2={30}
          stroke={c as string}
          strokeWidth="10"
          strokeLinecap="round"
          initial={{ pathLength: 0 }}
          whileInView={{ pathLength: 1 }}
          viewport={{ once: true }}
          transition={{ delay: 0.3 + i * 0.5, duration: 0.6 }}
        />
      ))}
      {[10, 110, 220, 310].map((x, i) => (
        <circle key={x} cx={x} cy={30} r={8} fill={i === 3 ? "#f59e0b" : "#fff"} stroke="#10b981" strokeWidth="3" />
      ))}
    </svg>
  );
}
