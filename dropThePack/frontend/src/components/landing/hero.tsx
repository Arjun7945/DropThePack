"use client";

import { ArrowRight, BadgeCheck, MapPinned, ShieldCheck, Truck } from "lucide-react";
import { motion, useScroll, useTransform } from "motion/react";
import dynamic from "next/dynamic";
import Link from "next/link";
import { useRef } from "react";
import { RelayIllustration } from "@/components/brand/illustrations";
import { Aurora } from "@/components/motion/aurora";
import { Magnetic, Spotlight } from "@/components/motion/interactive";
import { Button } from "@/components/ui/button";

const HeroScene = dynamic(() => import("./hero-scene"), {
  ssr: false,
  loading: () => <div className="size-full animate-pulse rounded-full bg-brand-500/10 blur-3xl" />,
});

const headline = ["Your", "parcel", "rides", "with", "people", "already", "going", "that", "way."];

export function Hero() {
  const ref = useRef<HTMLElement>(null);
  const { scrollYProgress } = useScroll({ target: ref, offset: ["start start", "end start"] });
  const y = useTransform(scrollYProgress, [0, 1], [0, 160]);
  const opacity = useTransform(scrollYProgress, [0, 0.8], [1, 0]);
  const scale = useTransform(scrollYProgress, [0, 1], [1, 0.92]);
  const sceneY = useTransform(scrollYProgress, [0, 1], [0, -80]);

  return (
    <section ref={ref} className="relative isolate min-h-[100dvh] overflow-hidden pt-28">
      <Aurora />
      <div className="bg-grid absolute inset-0 -z-10 mask-fade-b" />
      <Spotlight>
        <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 sm:px-6 lg:min-h-[78vh] lg:grid-cols-[1.1fr_1fr]">
        <motion.div style={{ y, opacity, scale }}>
          <motion.div
            initial={{ opacity: 0, y: 10 }}
            animate={{ opacity: 1, y: 0 }}
            className="glass mb-6 inline-flex items-center gap-2 rounded-full py-1.5 pl-1.5 pr-4 text-xs font-semibold"
          >
            <span className="rounded-full bg-brand-gradient px-2.5 py-1 text-white">New</span>
            Open board: partners pick any new parcel
            <ArrowRight className="size-3.5" />
          </motion.div>
          <h1 className="font-display text-[2.7rem] font-extrabold leading-[1.02] tracking-tight sm:text-6xl lg:text-7xl">
            {headline.map((word, i) => (
              <motion.span
                key={i}
                className={`mr-[0.25em] inline-block ${i >= 4 && i <= 6 ? "text-gradient animate-[shimmer_6s_linear_infinite]" : ""}`}
                initial={{ opacity: 0, y: 40, rotateX: -60, filter: "blur(10px)" }}
                animate={{ opacity: 1, y: 0, rotateX: 0, filter: "blur(0px)" }}
                transition={{ delay: 0.15 + i * 0.06, type: "spring", stiffness: 200, damping: 20 }}
              >
                {word}
              </motion.span>
            ))}
          </h1>
          <motion.p
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: 0.8 }}
            className="mt-6 max-w-xl text-lg text-muted"
          >
            Drop the Pack is a community relay. Verified commuters, students and drivers carry your parcel a stretch at a
            time, hand it over with a one-time code and a photo, and you watch every move live on the map.
          </motion.p>
          <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.95 }} className="mt-8 flex flex-wrap gap-3">
            <Magnetic>
              <Button asChild size="lg">
                <Link href="/login?next=/send/new">
                  Send a parcel <ArrowRight />
                </Link>
              </Button>
            </Magnetic>
            <Magnetic>
              <Button asChild size="lg" variant="secondary">
                <Link href="/login?next=/deliver/board">
                  <Truck /> Earn on your commute
                </Link>
              </Button>
            </Magnetic>
          </motion.div>
          <motion.ul
            initial="hidden"
            animate="show"
            variants={{ show: { transition: { staggerChildren: 0.1, delayChildren: 1.1 } } }}
            className="mt-10 flex flex-wrap gap-x-6 gap-y-3 text-sm text-muted"
          >
            {[
              [ShieldCheck, "KYC-verified partners"],
              [BadgeCheck, "Code + photo at every handover"],
              [MapPinned, "Live map tracking"],
            ].map(([Icon, text], i) => {
              const I = Icon as typeof ShieldCheck;
              return (
                <motion.li key={i} variants={{ hidden: { opacity: 0, x: -10 }, show: { opacity: 1, x: 0 } }} className="flex items-center gap-2">
                  <I className="size-4 text-brand-500" /> {text as string}
                </motion.li>
              );
            })}
          </motion.ul>
        </motion.div>

        <motion.div style={{ y: sceneY }} className="relative h-[380px] sm:h-[460px] lg:h-[600px]">
          <div className="absolute inset-10 rounded-full bg-brand-500/20 blur-3xl" />
          <div className="absolute inset-0 hidden sm:block">
            <HeroScene />
          </div>
          <div className="absolute inset-x-0 top-1/2 -translate-y-1/2 sm:hidden">
            <RelayIllustration />
          </div>
          <FloatingChip className="left-0 top-[12%]" delay={1.2} title="Handover verified" sub="Code 48 21 07 · photo ✓" tone="brand" />
          <FloatingChip className="right-0 top-[38%]" delay={1.5} title="Partner 2 of 3" sub="Thrissur → Kochi · 42 km" tone="cyan" />
          <FloatingChip className="bottom-[10%] left-[8%]" delay={1.8} title="Delivered" sub="OTP confirmed · 4:12 PM" tone="pack" />
        </motion.div>
        </div>
      </Spotlight>
      <motion.div
        className="absolute bottom-8 left-1/2 hidden -translate-x-1/2 flex-col items-center gap-2 text-xs text-muted md:flex"
        animate={{ y: [0, 8, 0] }}
        transition={{ duration: 2, repeat: Infinity }}
      >
        Scroll to follow a parcel
        <span className="h-9 w-5 rounded-full border-2 border-foreground/20 p-1">
          <motion.span className="block size-1.5 rounded-full bg-brand-500" animate={{ y: [0, 14, 0] }} transition={{ duration: 2, repeat: Infinity }} />
        </span>
      </motion.div>
    </section>
  );
}

function FloatingChip({ className, title, sub, delay, tone }: { className: string; title: string; sub: string; delay: number; tone: "brand" | "cyan" | "pack" }) {
  const dot = { brand: "bg-brand-500", cyan: "bg-cyan-400", pack: "bg-pack-500" }[tone];
  return (
    <motion.div
      className={`glass absolute z-10 rounded-2xl px-4 py-3 shadow-2xl ${className}`}
      initial={{ opacity: 0, scale: 0.6, y: 20 }}
      animate={{ opacity: 1, scale: 1, y: [0, -10, 0] }}
      transition={{ opacity: { delay }, scale: { delay, type: "spring" }, y: { delay: delay + 0.4, duration: 5, repeat: Infinity, ease: "easeInOut" } }}
    >
      <p className="flex items-center gap-2 text-sm font-semibold">
        <span className={`size-2 rounded-full ${dot} shadow-[0_0_12px_currentColor]`} />
        {title}
      </p>
      <p className="mt-0.5 text-xs text-muted">{sub}</p>
    </motion.div>
  );
}
