"use client";

import { ArrowRight, Code2, Heart } from "lucide-react";
import Link from "next/link";
import { Logo } from "@/components/brand/logo";
import { Magnetic } from "@/components/motion/interactive";
import { Marquee } from "@/components/motion/marquee";
import { Reveal } from "@/components/motion/reveal";
import { Button } from "@/components/ui/button";

const cities = ["Kochi", "Thrissur", "Palakkad", "Kozhikode", "Thiruvananthapuram", "Kollam", "Kannur", "Alappuzha", "Kottayam", "Malappuram", "Coimbatore", "Bengaluru", "Mangaluru", "Chennai"];

export function CityMarquee() {
  return (
    <section className="py-10">
      <p className="mb-6 text-center text-xs font-bold uppercase tracking-[0.25em] text-muted">Relays between cities people already travel</p>
      <Marquee duration={45}>
        {cities.map((c) => (
          <span key={c} className="glass flex items-center gap-2 rounded-full px-5 py-2.5 text-sm font-semibold">
            <span className="size-2 rounded-full bg-brand-gradient" />
            {c}
          </span>
        ))}
      </Marquee>
    </section>
  );
}

export function FinalCta() {
  return (
    <section className="relative px-4 py-28 sm:px-6">
      <Reveal>
        <div className="relative mx-auto max-w-5xl overflow-hidden rounded-[2.5rem] bg-brand-gradient p-10 text-center text-white shadow-glow sm:p-16">
          <div className="bg-grid absolute inset-0 opacity-30" />
          <div className="absolute -left-20 -top-20 size-72 animate-float rounded-full bg-white/20 blur-3xl" />
          <div className="absolute -bottom-24 -right-10 size-80 animate-float rounded-full bg-cyan-300/30 blur-3xl [animation-delay:-3s]" />
          <h2 className="relative font-display text-4xl font-extrabold tracking-tight sm:text-6xl">Drop it. We&apos;ll pass it on.</h2>
          <p className="relative mx-auto mt-5 max-w-xl text-lg text-white/85">Post a parcel in under a minute, or turn the trip you&apos;re already making into earnings.</p>
          <div className="relative mt-10 flex flex-wrap justify-center gap-3">
            <Magnetic>
              <Button asChild size="lg" className="bg-white text-brand-800 shadow-2xl hover:bg-white">
                <Link href="/login?next=/send/new">
                  Send a parcel <ArrowRight />
                </Link>
              </Button>
            </Magnetic>
            <Magnetic>
              <Button asChild size="lg" variant="outline" className="border-white/40 text-white hover:bg-white/10">
                <Link href="/login?next=/deliver/board">Open the board</Link>
              </Button>
            </Magnetic>
          </div>
        </div>
      </Reveal>
    </section>
  );
}

export function Footer() {
  return (
    <footer className="border-t border-border py-12">
      <div className="mx-auto flex max-w-6xl flex-col items-center justify-between gap-6 px-4 sm:flex-row sm:px-6">
        <Logo />
        <p className="flex items-center gap-1.5 text-sm text-muted">
          Built with <Heart className="size-3.5 fill-rose-500 text-rose-500" /> as an MCA project · Next.js + Spring Boot + PostGIS
        </p>
        <span className="flex items-center gap-2 text-sm text-muted">
          <Code2 className="size-4" /> Community parcel relay
        </span>
      </div>
    </footer>
  );
}
