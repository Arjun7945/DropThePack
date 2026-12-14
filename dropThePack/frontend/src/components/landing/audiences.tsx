"use client";

import { Check, MessageSquareText, PackagePlus, Truck } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import Link from "next/link";
import { useState } from "react";
import { RiderIllustration } from "@/components/brand/illustrations";
import { Reveal } from "@/components/motion/reveal";
import { Button } from "@/components/ui/button";
import { Tabs } from "@/components/ui/tabs";

const audiences = {
  sender: {
    icon: PackagePlus,
    title: "For senders",
    points: ["Price shown before you pay", "Pick who carries each stretch, swap if needed", "Live map, timeline and photo proof", "Cancel or send back with clear fees"],
    cta: { href: "/login?next=/send/new", label: "Send your first parcel" },
  },
  partner: {
    icon: Truck,
    title: "For delivery partners",
    points: ["See every new parcel on the open board", "Carry the whole trip or just your stretch", "Earn per leg, cash out to UPI or bank", "Build reliability points and ratings"],
    cta: { href: "/login?next=/deliver", label: "Become a partner" },
  },
  receiver: {
    icon: MessageSquareText,
    title: "For receivers",
    points: ["An SMS link, no app or login", "See roughly where it is and when it lands", "Share the OTP only at your door", "Rate the delivery or report a problem"],
    cta: { href: "#how", label: "See how delivery works" },
  },
} as const;

type Key = keyof typeof audiences;

export function Audiences() {
  const [tab, setTab] = useState<Key>("sender");
  const a = audiences[tab];
  return (
    <section id="people" className="relative py-28">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <Reveal className="text-center">
          <h2 className="font-display text-4xl font-bold tracking-tight sm:text-5xl">
            Three people, <span className="text-gradient">one smooth handoff.</span>
          </h2>
          <Tabs
            className="mt-8"
            value={tab}
            onChange={setTab}
            items={[
              { value: "sender", label: "Sender" },
              { value: "partner", label: "Partner" },
              { value: "receiver", label: "Receiver" },
            ]}
          />
        </Reveal>
        <div className="glass mt-10 grid items-center gap-10 overflow-hidden rounded-[2rem] p-8 sm:p-12 lg:grid-cols-2">
          <AnimatePresence mode="wait">
            <motion.div key={tab} initial={{ opacity: 0, x: -24 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: 24 }} transition={{ duration: 0.35 }}>
              <span className="grid size-14 place-items-center rounded-2xl bg-brand-gradient text-white shadow-glow">
                <a.icon className="size-6" />
              </span>
              <h3 className="mt-5 font-display text-3xl font-bold">{a.title}</h3>
              <ul className="mt-6 space-y-3">
                {a.points.map((p, i) => (
                  <motion.li key={p} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.1 + i * 0.07 }} className="flex items-start gap-3">
                    <span className="mt-0.5 grid size-5 place-items-center rounded-full bg-brand-500 text-white">
                      <Check className="size-3" />
                    </span>
                    {p}
                  </motion.li>
                ))}
              </ul>
              <Button asChild className="mt-8">
                <Link href={a.cta.href}>{a.cta.label}</Link>
              </Button>
            </motion.div>
          </AnimatePresence>
          <div className="relative">
            <div className="absolute inset-0 rounded-full bg-brand-500/15 blur-3xl" />
            <RiderIllustration className="relative text-foreground" />
          </div>
        </div>
      </div>
    </section>
  );
}
