"use client";

import { Camera, CheckCircle2, KeyRound, MapPinned, PackagePlus, Users } from "lucide-react";
import { AnimatePresence, motion, useMotionValue, useMotionValueEvent, useScroll, useSpring, useTransform } from "motion/react";
import { useRef, useState } from "react";
import { cn } from "@/lib/utils";

const steps = [
  {
    icon: PackagePlus,
    title: "Post your parcel",
    body: "Pin pickup and drop, add a photo and size, pick Quick, Medium or Normal. You see the price before anything is charged.",
    chip: "₹ 471 · 70 km · Normal",
  },
  {
    icon: Users,
    title: "Partners pick it up",
    body: "Every new parcel lands on the open board. Partners heading that way take the whole trip or just their stretch.",
    chip: "3 partners matched",
  },
  {
    icon: KeyRound,
    title: "Code at every handover",
    body: "The giver shows a 6-digit code, the taker types it in. No code, no handover. Custody is always on record.",
    chip: "Code 48 21 07",
  },
  {
    icon: Camera,
    title: "Photo proof, condition checked",
    body: "Each handover records the parcel's condition with photos, so damage is caught at the exact leg it happened.",
    chip: "Condition: Good · 2 photos",
  },
  {
    icon: MapPinned,
    title: "Watch it move live",
    body: "Live location from whoever holds it, an ETA that updates, and an SMS link the receiver opens without an app.",
    chip: "ETA 4:12 PM",
  },
  {
    icon: CheckCircle2,
    title: "Delivered with an OTP",
    body: "The receiver reads out their OTP, the final partner snaps a photo, and every partner is paid to their wallet.",
    chip: "Delivered ✓",
  },
];

const PATH = "M60 420 C 140 300, 120 220, 220 200 S 360 260, 400 160 S 520 60, 600 110 S 700 250, 640 330 S 520 420, 600 470";
const STOPS = [
  { x: 60, y: 420, label: "Pickup" },
  { x: 220, y: 200, label: "Relay A" },
  { x: 400, y: 160, label: "Relay B" },
  { x: 600, y: 110, label: "Relay C" },
  { x: 640, y: 330, label: "Relay D" },
  { x: 600, y: 470, label: "Drop" },
];

export function RelayStory() {
  const ref = useRef<HTMLElement>(null);
  const pathRef = useRef<SVGPathElement>(null);
  const { scrollYProgress } = useScroll({ target: ref, offset: ["start start", "end end"] });
  const progress = useSpring(scrollYProgress, { stiffness: 120, damping: 30, mass: 0.3 });
  const x = useMotionValue(60);
  const y = useMotionValue(420);
  const [active, setActive] = useState(0);
  const [done, setDone] = useState(0);
  const stopFractions = useRef<number[] | null>(null);
  const barWidth = useTransform(progress, [0, 1], ["0%", "100%"]);

  useMotionValueEvent(progress, "change", (v) => {
    const path = pathRef.current;
    if (path) {
      const total = path.getTotalLength();
      if (!stopFractions.current) {
        // where along the path each stop sits, so stops light up exactly as the parcel reaches them
        const samples = Array.from({ length: 241 }, (_, i) => {
          const pt = path.getPointAtLength((i / 240) * total);
          return { f: i / 240, x: pt.x, y: pt.y };
        });
        stopFractions.current = STOPS.map((st) =>
          samples.reduce((best, smp) => (Math.hypot(smp.x - st.x, smp.y - st.y) < Math.hypot(best.x - st.x, best.y - st.y) ? smp : best)).f,
        );
      }
      const p = path.getPointAtLength(Math.min(1, Math.max(0, v)) * total);
      x.set(p.x);
      y.set(p.y);
      setDone(stopFractions.current.filter((f) => v >= f - 0.005).length);
    }
    // the spring overshoots below 0 and above 1, so both ends need a limit
    setActive(Math.min(steps.length - 1, Math.max(0, Math.floor(v * steps.length))));
  });

  return (
    <section id="how" ref={ref} className="relative h-[420vh]">
      <div className="sticky top-0 flex h-dvh items-center overflow-hidden">
        <div className="mx-auto grid w-full max-w-6xl items-center gap-8 px-4 sm:px-6 lg:grid-cols-[0.9fr_1.1fr]">
          <div>
            <p className="text-sm font-bold uppercase tracking-[0.2em] text-brand-600 dark:text-brand-400">How a relay works</p>
            <h2 className="mt-3 font-display text-4xl font-bold tracking-tight sm:text-5xl">
              One parcel. <span className="text-gradient">Many hands.</span> Zero guesswork.
            </h2>
            <div className="mt-4 h-1 w-full overflow-hidden rounded-full bg-foreground/10">
              <motion.div className="h-full bg-brand-gradient" style={{ width: barWidth }} />
            </div>
            <ol className="mt-6 space-y-2">
              {steps.map((s, i) => {
                const Icon = s.icon;
                const on = i === active;
                return (
                  <motion.li
                    key={s.title}
                    animate={{ opacity: on ? 1 : i < active ? 0.55 : 0.35 }}
                    className={cn("rounded-2xl border p-4 transition-colors", on ? "glass border-brand-500/40 shadow-glow" : "border-transparent")}
                  >
                    <div className="flex items-center gap-3">
                      <span className={cn("grid size-9 shrink-0 place-items-center rounded-xl transition-colors", on ? "bg-brand-gradient text-white" : "bg-foreground/5 text-muted")}>
                        <Icon className="size-4.5" />
                      </span>
                      <h3 className="font-semibold">{s.title}</h3>
                    </div>
                    <AnimatePresence initial={false}>
                      {on ? (
                        <motion.p
                          initial={{ height: 0, opacity: 0 }}
                          animate={{ height: "auto", opacity: 1 }}
                          exit={{ height: 0, opacity: 0 }}
                          className="overflow-hidden pl-12 text-sm text-muted"
                        >
                          <span className="block pt-2">{s.body}</span>
                        </motion.p>
                      ) : null}
                    </AnimatePresence>
                  </motion.li>
                );
              })}
            </ol>
          </div>

          <div className="glass relative hidden aspect-[7/5.4] overflow-hidden rounded-[2rem] p-2 shadow-2xl sm:block">
            <div className="bg-dots absolute inset-0 opacity-70" />
            <svg viewBox="0 0 700 540" className="relative size-full">
              <defs>
                <linearGradient id="story-g" x1="0" x2="1">
                  <stop offset="0" stopColor="#10b981" />
                  <stop offset=".5" stopColor="#22d3ee" />
                  <stop offset="1" stopColor="#a78bfa" />
                </linearGradient>
                <filter id="story-glow">
                  <feGaussianBlur stdDeviation="6" />
                </filter>
              </defs>
              {/* faux city blocks */}
              {Array.from({ length: 16 }, (_, i) => (
                <rect key={i} x={30 + (i % 4) * 170} y={30 + Math.floor(i / 4) * 130} width={130} height={90} rx={16} className="fill-foreground/[0.03]" />
              ))}
              <path d={PATH} stroke="currentColor" strokeOpacity=".08" strokeWidth="22" fill="none" strokeLinecap="round" />
              <path ref={pathRef} d={PATH} stroke="currentColor" strokeOpacity=".15" strokeWidth="3" strokeDasharray="6 10" fill="none" />
              <motion.path d={PATH} stroke="url(#story-g)" strokeWidth="10" fill="none" strokeLinecap="round" filter="url(#story-glow)" opacity={0.6} style={{ pathLength: progress }} />
              <motion.path d={PATH} stroke="url(#story-g)" strokeWidth="5" fill="none" strokeLinecap="round" style={{ pathLength: progress }} />
              {STOPS.map((s, i) => {
                const reached = i < done;
                return (
                  <g key={s.label}>
                    <motion.circle cx={s.x} cy={s.y} r={16} animate={{ scale: reached ? 1 : 0.7 }} fill={i === STOPS.length - 1 ? "#f59e0b" : reached ? "#10b981" : "#94a3b8"} opacity={0.25} />
                    <motion.circle cx={s.x} cy={s.y} r={9} animate={{ fill: reached ? (i === STOPS.length - 1 ? "#f59e0b" : "#10b981") : "#94a3b8" }} stroke="#fff" strokeWidth={3} />
                    <text x={s.x > 560 ? s.x - 18 : s.x + 18} y={s.y - 14} textAnchor={s.x > 560 ? "end" : "start"} className="fill-foreground/70 text-[15px] font-semibold">
                      {s.label}
                    </text>
                  </g>
                );
              })}
              <motion.g style={{ x, y }}>
                <circle r="26" fill="#f59e0b" opacity=".2" className="animate-pulse" />
                <rect x="-15" y="-15" width="30" height="30" rx="7" fill="#f59e0b" stroke="#fff" strokeWidth="3" />
                <path d="M-15 -4 H15 M0 -15 V15" stroke="#7c4a03" strokeOpacity=".35" strokeWidth="2.5" />
              </motion.g>
            </svg>
            <AnimatePresence mode="wait">
              <motion.div
                key={active}
                initial={{ opacity: 0, y: 12, scale: 0.95 }}
                animate={{ opacity: 1, y: 0, scale: 1 }}
                exit={{ opacity: 0, y: -12, scale: 0.95 }}
                className="glass absolute bottom-5 right-5 rounded-2xl px-4 py-3 text-sm font-semibold shadow-xl"
              >
                <span className="mr-2 inline-block size-2 animate-pulse rounded-full bg-brand-500" />
                {steps[active].chip}
              </motion.div>
            </AnimatePresence>
          </div>
        </div>
      </div>
    </section>
  );
}
