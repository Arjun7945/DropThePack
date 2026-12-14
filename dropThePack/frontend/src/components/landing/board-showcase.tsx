"use client";

import { Clock, Flame, MapPin, Package, Scale, Sparkles } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useEffect, useState } from "react";
import { Reveal } from "@/components/motion/reveal";
import { Badge } from "@/components/ui/badge";

const SAMPLE = [
  { code: "DTP-8BHXS2", from: "Palakkad Fort", to: "Thrissur Round", km: 70, pay: 471, kg: 1.2, tier: "Normal", hot: false },
  { code: "DTP-Q7KM41", from: "Edappally", to: "Kakkanad", km: 11, pay: 129, kg: 0.6, tier: "Quick", hot: true },
  { code: "DTP-2LPC9X", from: "Kozhikode Beach", to: "Calicut Univ.", km: 24, pay: 214, kg: 2.4, tier: "Medium", hot: false },
  { code: "DTP-ZN4E8R", from: "Technopark", to: "Kollam Stand", km: 68, pay: 455, kg: 3.1, tier: "Normal", hot: false },
  { code: "DTP-H3VW6T", from: "MG Road", to: "Fort Kochi", km: 13, pay: 152, kg: 0.4, tier: "Quick", hot: true },
  { code: "DTP-MX81BD", from: "Kannur Town", to: "Thalassery", km: 22, pay: 198, kg: 1.8, tier: "Medium", hot: false },
];

/** A live-feeling preview of the open board: new parcels slide in at the top every few seconds. */
export function BoardShowcase() {
  const [offset, setOffset] = useState(0);
  useEffect(() => {
    const id = setInterval(() => setOffset((o) => (o + 1) % SAMPLE.length), 2600);
    return () => clearInterval(id);
  }, []);
  const visible = [0, 1, 2, 3].map((i) => SAMPLE[(offset + SAMPLE.length - i) % SAMPLE.length]);

  return (
    <section id="board" className="relative py-28">
      <div className="mx-auto grid max-w-6xl items-center gap-14 px-4 sm:px-6 lg:grid-cols-2">
        <Reveal>
          <Badge tone="brand" pulse>
            Live for partners
          </Badge>
          <h2 className="mt-4 font-display text-4xl font-bold tracking-tight sm:text-5xl">
            Every new parcel, <span className="text-gradient">on one open board.</span>
          </h2>
          <p className="mt-5 text-lg text-muted">
            The moment a sender posts a parcel, it shows up for every delivery partner on the platform. Browse by newest,
            nearest or best paying, see what fits your vehicle, and take the whole trip or just your stretch of it.
          </p>
          <ul className="mt-8 grid gap-4 sm:grid-cols-2">
            {[
              [Sparkles, "Updates live, no refresh"],
              [Scale, "Fits-your-vehicle check"],
              [MapPin, "Distance from where you are"],
              [Flame, "Urgent replacements first"],
            ].map(([Icon, t]) => {
              const I = Icon as typeof Sparkles;
              return (
                <li key={t as string} className="flex items-center gap-3 text-sm font-medium">
                  <span className="grid size-9 place-items-center rounded-xl bg-brand-500/10 text-brand-600 dark:text-brand-300">
                    <I className="size-4" />
                  </span>
                  {t as string}
                </li>
              );
            })}
          </ul>
        </Reveal>

        <Reveal from="left" delay={0.1}>
          <div className="glass relative rounded-[2rem] p-4 shadow-2xl">
            <div className="mb-3 flex items-center justify-between px-2">
              <p className="font-display font-semibold">Open board</p>
              <span className="flex items-center gap-2 text-xs text-muted">
                <span className="relative flex size-2">
                  <span className="absolute inline-flex size-full animate-ping rounded-full bg-brand-500 opacity-70" />
                  <span className="relative inline-flex size-2 rounded-full bg-brand-500" />
                </span>
                Live
              </span>
            </div>
            <div className="relative h-[436px] overflow-hidden">
              <AnimatePresence initial={false} mode="popLayout">
                {visible.map((p, i) => (
                  <motion.div
                    key={p.code}
                    layout
                    initial={{ opacity: 0, y: -60, scale: 0.9 }}
                    animate={{ opacity: 1 - i * 0.18, y: 0, scale: 1 }}
                    exit={{ opacity: 0, scale: 0.9 }}
                    transition={{ type: "spring", stiffness: 300, damping: 30 }}
                    className="mb-3 rounded-2xl border border-border bg-card-solid p-4"
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-center gap-3">
                        <span className="grid size-11 place-items-center rounded-xl bg-gradient-to-br from-pack-300 to-pack-500 text-white shadow-lg">
                          <Package className="size-5" />
                        </span>
                        <div>
                          <p className="text-sm font-semibold">
                            {p.from} <span className="text-muted">→</span> {p.to}
                          </p>
                          <p className="mt-0.5 flex items-center gap-2 text-xs text-muted">
                            {p.km} km · {p.kg} kg · <Clock className="size-3" /> just now
                          </p>
                        </div>
                      </div>
                      <div className="text-right">
                        <p className="font-display text-lg font-bold text-brand-600 dark:text-brand-400">₹{p.pay}</p>
                        <p className="text-[10px] font-semibold uppercase tracking-wide text-muted">{p.tier}</p>
                      </div>
                    </div>
                    {p.hot ? (
                      <div className="mt-3">
                        <Badge tone="warn">
                          <Flame /> Priority
                        </Badge>
                      </div>
                    ) : null}
                  </motion.div>
                ))}
              </AnimatePresence>
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  );
}
