"use client";

import { useQuery } from "@tanstack/react-query";
import { ArrowRight, Navigation, PackageOpen } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { useState } from "react";
import { Stagger, StaggerItem } from "@/components/motion/reveal";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { CardSkeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { TierBadge } from "@/components/ui/status";
import { Tabs } from "@/components/ui/tabs";
import { partnerApi } from "@/lib/api/endpoints/partner";
import type { PartnerLeg } from "@/lib/api/types";
import { formatDistance, formatPaise, formatTime, humanize } from "@/lib/format";
import { cn } from "@/lib/utils";
import { qk } from "@/hooks/use-me";
import { PartnerGate } from "./partner-gate";

export function MyLegs() {
  return <PartnerGate vehicleOptional>{() => <LegsList />}</PartnerGate>;
}

function LegsList() {
  const [scope, setScope] = useState<"current" | "past">("current");
  const q = useQuery({ queryKey: qk.myLegs(scope === "current"), queryFn: () => partnerApi.myLegs(scope === "current") });
  return (
    <div className="space-y-6">
      <div>
        <h1 className="font-display text-3xl font-bold tracking-tight">My legs</h1>
        <p className="text-muted">The stretches you&apos;ve taken on.</p>
      </div>
      <Tabs value={scope} onChange={setScope} items={[{ value: "current", label: "Current" }, { value: "past", label: "Past" }]} />
      {q.isPending ? (
        <CardSkeleton rows={3} />
      ) : q.isError ? (
        <ErrorState error={q.error} onRetry={() => void q.refetch()} />
      ) : q.data.length === 0 ? (
        <EmptyState
          icon={<PackageOpen />}
          title={scope === "current" ? "Nothing to carry right now" : "No finished legs yet"}
          body="Find a parcel heading your way on the open board."
          action={
            <Button asChild>
              <Link href="/deliver/board">Open the board</Link>
            </Button>
          }
        />
      ) : (
        <Stagger key={scope} className="space-y-3">
          {q.data.map((l) => (
            <StaggerItem key={l.segmentId}>
              <LegRow leg={l} />
            </StaggerItem>
          ))}
        </Stagger>
      )}
    </div>
  );
}

const STATUS_TONE: Record<string, "brand" | "warn" | "info" | "violet" | "neutral"> = {
  RESERVED: "warn",
  CONFIRMED: "info",
  IN_CUSTODY: "brand",
  HANDOFF_PENDING: "violet",
};

export function LegRow({ leg }: { leg: PartnerLeg }) {
  const holding = leg.status === "IN_CUSTODY" || leg.status === "HANDOFF_PENDING";
  return (
    <Link href={`/deliver/my-legs/${leg.segmentId}`} className="group block">
      <motion.div whileHover={{ x: 4 }} className={cn("glass flex items-center gap-4 rounded-2xl p-4", holding && "gradient-border")}>
        <span className={cn("grid size-12 shrink-0 place-items-center rounded-2xl text-white", holding ? "bg-brand-gradient shadow-glow" : "bg-slate-400/70")}>
          <Navigation className={cn("size-5", holding && "animate-pulse")} />
        </span>
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold">
            {leg.startLabel} <span className="text-muted">→</span> {leg.endLabel}
          </p>
          <div className="mt-1 flex flex-wrap items-center gap-1.5 text-xs text-muted">
            <Badge tone={STATUS_TONE[leg.status] ?? "neutral"} pulse={holding}>
              {humanize(leg.status)}
            </Badge>
            <TierBadge tier={leg.speedTier} />
            <span>
              {formatDistance(leg.distanceM)} · {formatTime(leg.plannedStartAt)}
            </span>
            {leg.isFinal ? <Badge tone="violet">Final</Badge> : null}
          </div>
        </div>
        <div className="text-right">
          <p className="font-display text-lg font-bold text-brand-600 dark:text-brand-400">{formatPaise(leg.earningPaise + leg.bonusPaise)}</p>
          <ArrowRight className="ml-auto size-4 text-muted transition group-hover:translate-x-1" />
        </div>
      </motion.div>
    </Link>
  );
}
