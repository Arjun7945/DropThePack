"use client";

import { useQuery } from "@tanstack/react-query";
import { ArrowRight, Bell, LayoutGrid, PackagePlus, Sparkles, Star, Truck, Wallet } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { Aurora } from "@/components/motion/aurora";
import { TiltCard } from "@/components/motion/interactive";
import { NumberTicker } from "@/components/motion/number-ticker";
import { Stagger, StaggerItem } from "@/components/motion/reveal";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState } from "@/components/ui/states";
import { notificationsApi } from "@/lib/api/endpoints/misc";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { shipmentsApi } from "@/lib/api/endpoints/shipments";
import { formatPaise } from "@/lib/format";
import { cn } from "@/lib/utils";
import { BoardCard } from "@/features/partner/board-card";
import { ShipmentCard } from "@/features/shipments/shipments-list";
import { qk, roles, useMe, usePartnerMe } from "@/hooks/use-me";
import { useNow } from "@/hooks/use-now";

function greeting(now: number) {
  if (now === 0) return "Hello";
  const h = new Date(now).getHours();
  return h < 5 ? "Up late" : h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
}

export function DashboardView() {
  const me = useMe();
  const now = useNow(60_000);
  const approved = usePartnerMe().data?.profile?.approvalStatus === "APPROVED";
  const partner = roles.isPartner(me.data) && approved;
  const shipments = useQuery({ queryKey: qk.shipments("current"), queryFn: () => shipmentsApi.list("current", 0, 6) });
  const inbox = useQuery({ queryKey: qk.inbox, queryFn: () => notificationsApi.inbox(0, 50) });
  const board = useQuery({ queryKey: qk.board("dash"), queryFn: () => partnerApi.board({ sort: "NEWEST", limit: 3 }), enabled: partner });
  const pme = usePartnerMe();
  const name = roles.displayName(me.data).split(" ")[0];

  return (
    <div className="space-y-10">
      <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="relative isolate overflow-hidden rounded-xl3 border border-border bg-card p-8 md:p-10">
        <Aurora intensity={0.7} />
        <div className="bg-grid pointer-events-none absolute inset-0 opacity-40 mask-fade-b" />
        <div className="relative flex flex-wrap items-end justify-between gap-6">
          <div>
            <p className="inline-flex items-center gap-2 rounded-full bg-brand-500/10 px-3 py-1 text-xs font-semibold text-brand-700 dark:text-brand-300">
              <Sparkles className="size-3.5" /> Drop the Pack
            </p>
            <h1 className="mt-3 font-display text-4xl font-bold tracking-tight md:text-5xl">
              {greeting(now)}, <span className="text-gradient">{name || "there"}</span>
            </h1>
            <p className="mt-2 max-w-xl text-muted">Send a parcel across the city through a relay of people already heading that way, or earn by carrying one on your own trip.</p>
          </div>
          <div className="flex flex-wrap gap-3">
            <Button asChild size="lg">
              <Link href="/send/new">
                <PackagePlus className="size-5" /> Send a parcel
              </Link>
            </Button>
            <Button asChild size="lg" variant="pack">
              <Link href={partner ? "/deliver/board" : "/deliver"}>
                <Truck className="size-5" /> {partner ? "Open board" : "Become a partner"}
              </Link>
            </Button>
          </div>
        </div>
      </motion.section>

      <Stagger className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StaggerItem>
          <Stat href="/send" icon={<PackagePlus />} label="Parcels on the move" value={shipments.data?.total ?? null} tone="from-brand-400 to-brand-600" />
        </StaggerItem>
        <StaggerItem>
          <Stat href="/inbox" icon={<Bell />} label="Unread updates" value={inbox.data?.unread ?? null} tone="from-sky-400 to-indigo-500" />
        </StaggerItem>
        {partner ? (
          <>
            <StaggerItem>
              <Stat href="/deliver/my-legs" icon={<Truck />} label="Legs completed" value={pme.data?.profile?.completedLegs ?? null} tone="from-pack-300 to-pack-500" />
            </StaggerItem>
            <StaggerItem>
              <Stat href="/deliver" icon={<Star />} label="Rating" value={pme.data?.profile?.ratingAvg ?? 0} decimals tone="from-fuchsia-400 to-violet-500" />
            </StaggerItem>
          </>
        ) : (
          <>
            <StaggerItem>
              <Stat href="/deliver" icon={<Wallet />} label="Earn per leg from" text={formatPaise(4000)} tone="from-pack-300 to-pack-500" />
            </StaggerItem>
            <StaggerItem>
              <Stat href="/deliver/board" icon={<LayoutGrid />} label="Open board" text="Live" tone="from-fuchsia-400 to-violet-500" />
            </StaggerItem>
          </>
        )}
      </Stagger>

      <section className="space-y-4">
        <SectionHead title="Your parcels" href="/send" />
        {shipments.isPending ? (
          <div className="grid gap-4 md:grid-cols-2">
            <Skeleton className="h-32 rounded-2xl" />
            <Skeleton className="h-32 rounded-2xl" />
          </div>
        ) : (shipments.data?.items.length ?? 0) === 0 ? (
          <EmptyState
            icon={<PackagePlus />}
            title="Nothing on the move"
            body="Your first parcel takes about two minutes to post."
            action={
              <Button asChild>
                <Link href="/send/new">Send a parcel</Link>
              </Button>
            }
          />
        ) : (
          <div className="grid gap-4 md:grid-cols-2">
            {shipments.data?.items.map((s) => (
              <ShipmentCard key={s.id} s={s} />
            ))}
          </div>
        )}
      </section>

      {partner ? (
        <section className="space-y-4">
          <SectionHead title="Fresh on the open board" href="/deliver/board" />
          {board.isPending ? (
            <div className="grid gap-4 md:grid-cols-3">
              {[0, 1, 2].map((i) => (
                <Skeleton key={i} className="h-72 rounded-3xl" />
              ))}
            </div>
          ) : (board.data?.length ?? 0) === 0 ? (
            <EmptyState icon={<LayoutGrid />} title="The board is clear" body="New parcels show up here the moment a sender posts them." />
          ) : (
            <div className="grid gap-4 md:grid-cols-3">
              {board.data?.map((b) => (
                <BoardCard key={b.leg.segmentId} item={b} now={now} />
              ))}
            </div>
          )}
        </section>
      ) : null}
    </div>
  );
}

function SectionHead({ title, href }: { title: string; href: string }) {
  return (
    <div className="flex items-center justify-between">
      <h2 className="font-display text-xl font-bold">{title}</h2>
      <Link href={href} className="group inline-flex items-center gap-1 text-sm font-medium text-brand-600 dark:text-brand-400">
        See all <ArrowRight className="size-4 transition group-hover:translate-x-1" />
      </Link>
    </div>
  );
}

function Stat({ href, icon, label, value, text, tone, decimals }: { href: string; icon: React.ReactNode; label: string; value?: number | null; text?: string; tone: string; decimals?: boolean }) {
  return (
    <Link href={href} className="block">
      <TiltCard className="glass h-full rounded-3xl p-5">
        <span className={cn("grid size-11 place-items-center rounded-2xl bg-gradient-to-br text-white shadow-lg [&>svg]:size-5", tone)}>{icon}</span>
        <p className="mt-4 font-display text-3xl font-bold">
          {text ?? (value == null ? <Skeleton className="h-8 w-12" /> : <NumberTicker value={value} format={decimals ? (n) => n.toFixed(1) : undefined} />)}
        </p>
        <p className="text-sm text-muted">{label}</p>
      </TiltCard>
    </Link>
  );
}
