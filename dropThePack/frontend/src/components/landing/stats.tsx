"use client";

import { NumberTicker } from "@/components/motion/number-ticker";
import { Reveal } from "@/components/motion/reveal";

const stats = [
  { value: 6, suffix: "-digit", label: "code at every handover" },
  { value: 100, suffix: "%", label: "of handovers photographed" },
  { value: 3, suffix: " speeds", label: "Quick, Medium, Normal" },
  { value: 0, suffix: " apps", label: "needed by the receiver" },
];

export function Stats() {
  return (
    <section className="relative py-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <div className="glass gradient-border grid gap-8 rounded-[2rem] p-8 sm:grid-cols-2 sm:p-12 lg:grid-cols-4">
          {stats.map((s, i) => (
            <Reveal key={s.label} delay={i * 0.08} className="text-center">
              <p className="font-display text-5xl font-extrabold tracking-tight">
                <NumberTicker value={s.value} className="text-gradient" />
                <span className="text-2xl text-muted">{s.suffix}</span>
              </p>
              <p className="mt-2 text-sm text-muted">{s.label}</p>
            </Reveal>
          ))}
        </div>
      </div>
    </section>
  );
}
