"use client";

import { ArrowRight, Clock, Flame, MapPin, Package, Ruler, Scale, ShieldCheck, Sparkles } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { TiltCard } from "@/components/motion/interactive";
import { Badge } from "@/components/ui/badge";
import { TierBadge } from "@/components/ui/status";
import type { BoardItem, FeedItem } from "@/lib/api/types";
import { formatDistance, formatPaise, formatRelative, formatWeight } from "@/lib/format";
import { cn } from "@/lib/utils";
import { CoverImage } from "@/components/ui/cover-image";
import { categoryOf } from "@/features/shipments/catalog";

/** One parcel on the open board: where it goes, what it pays, and whether it fits your vehicle. */
export function BoardCard({ item, now, fresh }: { item: BoardItem; now: number; fresh?: boolean }) {
  const leg = item.leg;
  const partial = leg.startFraction > 0 || leg.endFraction < 1;
  return (
    <TiltCard max={6} className="h-full">
      <Link href={`/deliver/legs/${leg.segmentId}`} className="group block h-full">
        <div
          className={cn(
            "glass relative flex h-full flex-col overflow-hidden rounded-xl3 shadow-card transition-shadow group-hover:shadow-glow",
            leg.urgent && "ring-2 ring-pack-500/60",
            fresh && "gradient-border",
          )}
        >
          <div className="relative h-32 overflow-hidden">
            <CoverImage src={item.coverPhotoUrl} alt="Parcel" className="transition duration-700 group-hover:scale-110" />
            <div className="absolute inset-0 bg-gradient-to-t from-black/70 via-black/10 to-transparent" />
            <div className="absolute left-3 top-3 flex flex-wrap gap-1.5">
              {fresh ? (
                <Badge tone="brand" className="bg-white/90 dark:bg-black/60">
                  <Sparkles /> New
                </Badge>
              ) : null}
              {leg.urgent ? (
                <Badge tone="warn" className="bg-white/90 dark:bg-black/60">
                  <Flame /> Urgent
                </Badge>
              ) : null}
            </div>
            <div className="absolute bottom-3 left-3 right-3 flex items-end justify-between text-white">
              <span className="font-mono text-xs font-semibold tracking-wider opacity-80">{leg.publicCode}</span>
              <motion.span
                className="rounded-xl bg-white/15 px-2.5 py-1 font-display text-lg font-bold backdrop-blur-md"
                whileHover={{ scale: 1.08 }}
              >
                {formatPaise(leg.estimatedEarningPaise + leg.bonusPaise)}
              </motion.span>
            </div>
          </div>
          <div className="flex flex-1 flex-col p-4">
            <div className="flex items-start gap-2">
              <div className="mt-1 flex flex-col items-center">
                <span className="size-2.5 rounded-full bg-brand-500" />
                <span className="my-0.5 h-5 w-0.5 bg-gradient-to-b from-brand-500 to-pack-500" />
                <span className="size-2.5 rounded-full bg-pack-500" />
              </div>
              <div className="min-w-0 text-sm">
                <p className="truncate font-semibold">{leg.startLabel ?? item.pickupLabel ?? "Pickup"}</p>
                <p className="mt-2.5 truncate font-semibold">{leg.endLabel ?? item.dropLabel ?? "Drop"}</p>
              </div>
            </div>
            {partial ? (
              <p className="mt-2 text-xs text-muted">
                Part of {item.pickupLabel} → {item.dropLabel}
              </p>
            ) : null}
            <div className="mt-3 flex flex-wrap gap-1.5">
              <TierBadge tier={leg.speedTier} />
              {leg.fragile ? <Badge tone="warn">Fragile</Badge> : null}
              {leg.categories.slice(0, 2).map((c) => (
                <Badge key={c}>
                  {categoryOf(c).emoji} {categoryOf(c).label.split(" (")[0]}
                </Badge>
              ))}
            </div>
            <div className="mt-auto grid grid-cols-3 gap-2 pt-4 text-[11px] text-muted">
              <span className="flex items-center gap-1">
                <Ruler className="size-3.5" /> {formatDistance(leg.legDistanceM)}
              </span>
              <span className="flex items-center gap-1">
                <Scale className="size-3.5" /> {formatWeight(leg.totalWeightG)}
              </span>
              <span className="flex items-center gap-1">
                <Clock className="size-3.5" /> {now ? formatRelative(item.postedAt, now) : "—"}
              </span>
            </div>
            <div className="mt-3 flex items-center justify-between border-t border-border pt-3 text-xs">
              {item.distanceFromMeM != null ? (
                <span className="flex items-center gap-1 font-medium">
                  <MapPin className="size-3.5 text-brand-500" /> {formatDistance(item.distanceFromMeM)} from you
                </span>
              ) : (
                <span className="text-muted">{item.itemCount} item{item.itemCount === 1 ? "" : "s"}</span>
              )}
              {item.fitsVehicle ? (
                <span className="flex items-center gap-1 font-semibold text-brand-600 dark:text-brand-400">
                  <ShieldCheck className="size-3.5" /> Fits you
                </span>
              ) : (
                <span className="font-semibold text-rose-500">Too big for you</span>
              )}
            </div>
          </div>
          <ArrowRight className="absolute right-4 top-36 size-4 text-muted opacity-0 transition group-hover:translate-x-1 group-hover:opacity-100" />
        </div>
      </Link>
    </TiltCard>
  );
}

/** A compact row for the "near me" feed. */
export function FeedRow({ item }: { item: FeedItem }) {
  return (
    <Link href={`/deliver/legs/${item.segmentId}`} className="group block">
      <motion.div whileHover={{ x: 4 }} className={cn("glass flex items-center gap-4 rounded-2xl p-4", item.urgent && "ring-2 ring-pack-500/50")}>
        <span className="grid size-12 shrink-0 place-items-center rounded-2xl bg-gradient-to-br from-pack-300 to-pack-500 text-white shadow-lg">
          <Package className="size-5" />
        </span>
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-semibold">
            {item.startLabel} <span className="text-muted">→</span> {item.endLabel}
          </p>
          <p className="text-xs text-muted">
            {formatDistance(item.distanceToStartM)} away · {formatDistance(item.legDistanceM)} leg · {formatWeight(item.totalWeightG)}
          </p>
        </div>
        <div className="text-right">
          <p className="font-display text-lg font-bold text-brand-600 dark:text-brand-400">{formatPaise(item.estimatedEarningPaise + item.bonusPaise)}</p>
          {item.urgent ? <p className="text-[10px] font-bold uppercase text-pack-600">Urgent</p> : null}
        </div>
      </motion.div>
    </Link>
  );
}
