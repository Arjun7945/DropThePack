"use client";

import { useQuery } from "@tanstack/react-query";
import { ArrowRight, PackageOpen, PackagePlus } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { useState } from "react";
import { Stagger, StaggerItem } from "@/components/motion/reveal";
import { Button } from "@/components/ui/button";
import { CardSkeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { StatusBadge, TierBadge } from "@/components/ui/status";
import { Tabs } from "@/components/ui/tabs";
import { shipmentsApi } from "@/lib/api/endpoints/shipments";
import type { ShipmentSummary } from "@/lib/api/types";
import { formatDateTime, formatPaise } from "@/lib/format";
import { qk } from "@/hooks/use-me";

type Scope = "current" | "past" | "all";

export function ShipmentsList() {
  const [scope, setScope] = useState<Scope>("current");
  const q = useQuery({ queryKey: qk.shipments(scope), queryFn: () => shipmentsApi.list(scope, 0, 50) });
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-3xl font-bold tracking-tight">Your parcels</h1>
          <p className="text-muted">Everything you&apos;ve sent, live.</p>
        </div>
        <Button asChild>
          <Link href="/send/new">
            <PackagePlus /> New parcel
          </Link>
        </Button>
      </div>
      <Tabs
        value={scope}
        onChange={setScope}
        items={[
          { value: "current", label: "Active" },
          { value: "past", label: "Past" },
          { value: "all", label: "All" },
        ]}
      />
      {q.isPending ? (
        <div className="grid gap-4 md:grid-cols-2">
          {[0, 1, 2, 3].map((i) => (
            <CardSkeleton key={i} rows={2} />
          ))}
        </div>
      ) : q.isError ? (
        <ErrorState error={q.error} onRetry={() => void q.refetch()} />
      ) : q.data.items.length === 0 ? (
        <EmptyState
          icon={<PackageOpen />}
          title={scope === "past" ? "No past parcels yet" : "Nothing on the move"}
          body="Post a parcel and it lands on every partner's open board straight away."
          action={
            <Button asChild>
              <Link href="/send/new">Send a parcel</Link>
            </Button>
          }
        />
      ) : (
        <Stagger key={scope} className="grid gap-4 md:grid-cols-2">
          {q.data.items.map((s) => (
            <StaggerItem key={s.id}>
              <ShipmentCard s={s} />
            </StaggerItem>
          ))}
        </Stagger>
      )}
    </div>
  );
}

export function ShipmentCard({ s }: { s: ShipmentSummary }) {
  return (
    <Link href={`/send/${s.id}`} className="group block">
      <motion.div whileHover={{ y: -4 }} className="glass relative overflow-hidden rounded-xl3 p-5 shadow-card transition-shadow group-hover:shadow-glow">
        <div className="absolute -right-12 -top-12 size-36 rounded-full bg-brand-500/10 blur-2xl transition group-hover:bg-brand-500/25" />
        <div className="relative flex items-start justify-between gap-3">
          <div>
            <p className="font-mono text-xs font-semibold tracking-wider text-muted">{s.publicCode}</p>
            <p className="mt-1 font-semibold">
              {s.pickupLabel ?? "Pickup"} <span className="text-muted">→</span> {s.dropLabel ?? "Drop"}
            </p>
          </div>
          <ArrowRight className="size-5 text-muted transition group-hover:translate-x-1 group-hover:text-brand-500" />
        </div>
        <div className="relative mt-4 flex flex-wrap items-center gap-2">
          <StatusBadge status={s.status} />
          <TierBadge tier={s.speedTier} />
          {s.type === "RETURN" ? <span className="text-xs font-semibold text-pack-600">Return</span> : null}
          {s.needsReplacement ? <span className="text-xs font-semibold text-rose-500">Finding a replacement</span> : null}
        </div>
        <div className="relative mt-4 flex items-center justify-between text-xs text-muted">
          <span>By {formatDateTime(s.deliverBy)}</span>
          <span className="font-display text-base font-bold text-foreground">{s.totalPaise ? formatPaise(s.totalPaise) : "—"}</span>
        </div>
      </motion.div>
    </Link>
  );
}
