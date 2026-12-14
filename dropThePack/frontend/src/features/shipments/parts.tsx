"use client";

import { BadgeCheck, CheckCircle2, Circle, Clock, Loader2, MapPin, Phone } from "lucide-react";
import { motion } from "motion/react";
import { Avatar } from "@/components/ui/avatar";
import { Badge } from "@/components/ui/badge";
import { StarRow } from "@/components/ui/stars";
import type { Leg, PackageItem, PartnerCard, Photo, TimelineEntry } from "@/lib/api/types";
import { formatDateTime, formatPaise, formatSize, formatWeight, humanize } from "@/lib/format";
import { cn } from "@/lib/utils";
import { categoryOf, vehicleEmoji } from "./catalog";
import { LegTime } from "./delivery-time";

export function PartnerCardView({ partner, compact }: { partner: PartnerCard; compact?: boolean }) {
  const v = partner.vehicle;
  return (
    <div className="flex items-center gap-3">
      <Avatar name={partner.fullName} src={partner.photoUrl} size={compact ? 36 : 44} />
      <div className="min-w-0">
        <p className="flex items-center gap-1.5 text-sm font-semibold">
          <span className="truncate">{partner.fullName ?? "Partner"}</span>
          {partner.verified ? <BadgeCheck className="size-4 shrink-0 text-brand-500" aria-label="Verified" /> : null}
        </p>
        <p className="flex flex-wrap items-center gap-x-2 text-xs text-muted">
          <StarRow value={partner.ratingAvg} count={partner.ratingCount} />
          <span>· {partner.completedLegs} legs</span>
          {v ? (
            <span>
              · {vehicleEmoji(v.type)} {[v.color, v.name ?? humanize(v.type)].filter(Boolean).join(" ")}
              {v.regNumber ? ` (${v.regNumber})` : ""}
            </span>
          ) : null}
        </p>
      </div>
    </div>
  );
}

const LEG_TONE: Record<string, string> = {
  OPEN: "border-dashed border-cyan-500/50 bg-cyan-500/5",
  RESERVED: "border-pack-500/40 bg-pack-500/5",
  CONFIRMED: "border-brand-500/40 bg-brand-500/5",
  IN_CUSTODY: "border-brand-500 bg-brand-500/10 shadow-glow",
  HANDOFF_PENDING: "border-violet-500/50 bg-violet-500/10",
  COMPLETED: "border-border bg-foreground/[0.03]",
};

/** The relay chain: one card per leg, with who carries it and where it changes hands. */
export function LegChain({ legs, pickedUp, onChangePartner }: { legs: Leg[]; pickedUp: boolean; onChangePartner?: (leg: Leg) => void }) {
  return (
    <ol className="relative space-y-3">
      <div className="absolute bottom-6 left-[19px] top-6 w-0.5 bg-gradient-to-b from-brand-500 via-cyan-400 to-pack-500 opacity-40" />
      {legs.map((leg, i) => (
        <motion.li
          key={leg.segmentId}
          initial={{ opacity: 0, x: -12 }}
          animate={{ opacity: 1, x: 0 }}
          transition={{ delay: i * 0.06 }}
          className="relative flex gap-4"
        >
          <span
            className={cn(
              "relative z-10 grid size-10 shrink-0 place-items-center rounded-full border-2 border-background text-sm font-bold text-white",
              leg.status === "COMPLETED" ? "bg-brand-600" : leg.status === "OPEN" ? "bg-cyan-500" : leg.status === "IN_CUSTODY" ? "bg-brand-gradient" : "bg-slate-400",
            )}
          >
            {leg.status === "COMPLETED" ? <CheckCircle2 className="size-5" /> : leg.status === "IN_CUSTODY" ? <Loader2 className="size-5 animate-spin" /> : i + 1}
          </span>
          <div className={cn("flex-1 rounded-2xl border p-4 transition", LEG_TONE[leg.status] ?? "border-border")}>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <p className="text-sm font-semibold">
                {leg.startLabel ?? "Start"} <span className="text-muted">→</span> {leg.endLabel ?? "End"}
              </p>
              <div className="flex items-center gap-1.5">
                {leg.replacement ? <Badge tone="warn">Replacement</Badge> : null}
                {leg.isFinal ? <Badge tone="violet">Final</Badge> : null}
                <Badge tone={leg.status === "OPEN" ? "info" : leg.status === "COMPLETED" ? "neutral" : "brand"} pulse={leg.status === "IN_CUSTODY"}>
                  {leg.status === "OPEN" ? "Looking for partner" : humanize(leg.status)}
                </Badge>
              </div>
            </div>
            <div className="mt-3">
              {leg.partner ? (
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <PartnerCardView partner={leg.partner} compact />
                  {leg.partnerPhone ? (
                    <a href={`tel:${leg.partnerPhone}`} className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 dark:text-brand-400">
                      <Phone className="size-3" /> {leg.partnerPhone}
                    </a>
                  ) : null}
                  {onChangePartner && (leg.status === "RESERVED" || leg.status === "CONFIRMED") ? (
                    <button onClick={() => onChangePartner(leg)} className="text-xs font-semibold text-rose-500 hover:underline">
                      Change partner
                    </button>
                  ) : null}
                </div>
              ) : (
                <p className="flex items-center gap-2 text-xs text-muted">
                  <Loader2 className="size-3.5 animate-spin text-cyan-500" /> On the open board. Partners are being notified.
                </p>
              )}
            </div>
            {leg.plannedStartAt ? (
              <p className="mt-2 flex items-center gap-1.5 text-xs text-muted">
                <Clock className="size-3.5" /> <LegTime leg={leg} pickedUp={pickedUp} />
                {leg.bonusPaise > 0 ? <span className="text-pack-600">· bonus {formatPaise(leg.bonusPaise)}</span> : null}
              </p>
            ) : null}
          </div>
        </motion.li>
      ))}
    </ol>
  );
}

export function TimelineView({ entries }: { entries: TimelineEntry[] }) {
  const sorted = [...entries].sort((a, b) => (b.at ?? "").localeCompare(a.at ?? ""));
  return (
    <ol className="relative space-y-4 pl-6">
      <div className="absolute bottom-1 left-[7px] top-1 w-px bg-border" />
      {sorted.map((e, i) => (
        <motion.li key={e.id} initial={{ opacity: 0, y: 6 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: Math.min(i, 10) * 0.04 }} className="relative">
          <span className={cn("absolute -left-6 top-1 grid size-3.5 place-items-center rounded-full ring-4 ring-background", i === 0 ? "bg-brand-500" : "bg-foreground/25")}>
            {i === 0 ? <span className="absolute size-3.5 animate-ping rounded-full bg-brand-500/60" /> : null}
          </span>
          <p className="text-sm font-medium">{e.message ?? humanize(e.type)}</p>
          <p className="text-xs text-muted">{formatDateTime(e.at)}</p>
        </motion.li>
      ))}
    </ol>
  );
}

export function ItemList({ items }: { items: PackageItem[] }) {
  return (
    <ul className="space-y-2">
      {items.map((item, i) => {
        const c = categoryOf(item.category);
        return (
          <li key={item.id ?? i} className="flex items-start gap-3 rounded-2xl border border-border p-3">
            <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-pack-500/10 text-lg">{c.emoji}</span>
            <div className="min-w-0 flex-1">
              <p className="text-sm font-semibold">
                {item.contentBrief}
                {item.quantity > 1 ? <span className="text-muted"> × {item.quantity}</span> : null}
              </p>
              <p className="text-xs text-muted">
                {c.label} · {formatWeight(item.weightG)} · {formatSize(item.lengthMm, item.widthMm, item.heightMm)}
                {item.declaredValuePaise ? ` · worth ${formatPaise(item.declaredValuePaise)}` : ""}
              </p>
              {item.fragile || item.handlingNotes ? (
                <p className="mt-1 flex flex-wrap gap-1.5">
                  {item.fragile ? <Badge tone="warn">Fragile</Badge> : null}
                  {item.handlingNotes ? <span className="text-xs italic text-muted">“{item.handlingNotes}”</span> : null}
                </p>
              ) : null}
            </div>
          </li>
        );
      })}
    </ul>
  );
}

export function PhotoStrip({ photos, className }: { photos: (Photo | { url?: string | null; mediaId: string })[]; className?: string }) {
  if (!photos.length) return null;
  return (
    <div className={cn("no-scrollbar flex gap-3 overflow-x-auto", className)}>
      {photos.map((p, i) =>
        p.url ? (
          <motion.a
            key={p.mediaId + i}
            href={p.url}
            target="_blank"
            rel="noreferrer"
            whileHover={{ scale: 1.04, rotate: -1 }}
            className="block size-24 shrink-0 overflow-hidden rounded-2xl border border-border shadow-card"
          >
            {/* eslint-disable-next-line @next/next/no-img-element -- signed media URL */}
            <img src={p.url} alt="Parcel photo" className="size-full object-cover" loading="lazy" />
          </motion.a>
        ) : null,
      )}
    </div>
  );
}

export function PlaceLine({ icon, title, sub, phone }: { icon: "pickup" | "drop"; title: string; sub?: string | null; phone?: string | null }) {
  return (
    <div className="flex items-start gap-3">
      <span className={cn("mt-0.5 grid size-9 shrink-0 place-items-center rounded-xl text-white", icon === "pickup" ? "bg-brand-500" : "bg-pack-500")}>
        {icon === "pickup" ? <Circle className="size-4" /> : <MapPin className="size-4" />}
      </span>
      <div className="min-w-0">
        <p className="text-sm font-semibold">{title}</p>
        {sub ? <p className="text-xs text-muted">{sub}</p> : null}
        {phone ? (
          <a href={`tel:${phone}`} className="mt-0.5 inline-flex items-center gap-1 text-xs font-semibold text-brand-600 dark:text-brand-400">
            <Phone className="size-3" /> {phone}
          </a>
        ) : null}
      </div>
    </div>
  );
}

export function MoneyRows({ rows, total }: { rows: [string, number][]; total: [string, number] }) {
  return (
    <dl className="space-y-2 text-sm">
      {rows.map(([k, v]) => (
        <div key={k} className="flex justify-between text-muted">
          <dt>{k}</dt>
          <dd>{formatPaise(v)}</dd>
        </div>
      ))}
      <div className="flex justify-between border-t border-border pt-2 font-display text-lg font-bold">
        <dt>{total[0]}</dt>
        <dd className="text-gradient">{formatPaise(total[1])}</dd>
      </div>
    </dl>
  );
}

export function InfoRow({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-4 py-2 text-sm">
      <span className="text-muted">{label}</span>
      <span className="text-right font-medium">{value}</span>
    </div>
  );
}

