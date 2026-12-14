"use client";

import { ArrowDown, CircleUserRound, Phone } from "lucide-react";
import type { HandoverInfo, HandoverParty } from "@/lib/api/types";
import { formatDateTime, humanize } from "@/lib/format";
import { PartnerCardView, PhotoStrip } from "./parts";

const TITLES = { PICKUP: "Pickup", RELAY: "Handover between partners", FINAL: "Delivery to the receiver" } as const;

/** Every time the parcel changes hands: who gave it, who took it, how to reach them, and who reported its condition. */
export function HandoverList({ handovers }: { handovers: HandoverInfo[] }) {
  return (
    <div className="space-y-3">
      {handovers.map((h) => (
        <HandoverEntry key={h.id} h={h} />
      ))}
    </div>
  );
}

function HandoverEntry({ h }: { h: HandoverInfo }) {
  // the partner who takes the parcel checks and photographs it; at the door it is the one who delivers it
  const reporter = h.type === "FINAL" ? h.from : h.to;
  const reported = Boolean(h.condition || h.photos?.length);
  return (
    <div className="rounded-2xl border border-border p-3">
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm font-semibold">{TITLES[h.type]}</p>
        <span className="text-xs font-semibold text-muted">{humanize(h.status)}</span>
      </div>
      <p className="text-xs text-muted">{h.completedAt ? `Done ${formatDateTime(h.completedAt)}` : "Not done yet"}</p>

      <div className="mt-3 space-y-1">
        <Party party={h.from} label="From" />
        <ArrowDown className="ml-2.5 size-4 text-muted" />
        <Party party={h.to} label="To" />
      </div>

      {reported ? (
        <div className="mt-3 rounded-xl bg-foreground/[0.04] p-3">
          <p className="text-xs">
            Checked by <b>{reporter?.name ?? "the partner"}</b>
            {h.condition ? (
              <>
                {" · "}Condition: <b>{humanize(h.condition)}</b>
              </>
            ) : null}
          </p>
          {h.conditionNotes ? <p className="mt-1 text-xs italic text-muted">“{h.conditionNotes}”</p> : null}
          {h.photos?.length ? <PhotoStrip className="mt-2" photos={h.photos} /> : null}
        </div>
      ) : null}
    </div>
  );
}

function Party({ party, label }: { party?: HandoverParty | null; label: string }) {
  if (!party)
    return (
      <p className="text-xs text-muted">
        {label}: still looking for a partner
      </p>
    );
  return (
    <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
      {party.partner ? (
        <PartnerCardView partner={party.partner} compact />
      ) : (
        <p className="flex items-center gap-2 text-sm">
          <CircleUserRound className="size-5 text-muted" />
          <span className="font-semibold">{party.name ?? humanize(party.role)}</span>
          <span className="text-xs text-muted">{party.role === "SENDER" ? "at the pickup point" : humanize(party.role)}</span>
        </p>
      )}
      {party.phone ? (
        <a href={`tel:${party.phone}`} className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 dark:text-brand-400">
          <Phone className="size-3" /> {party.phone}
        </a>
      ) : null}
    </div>
  );
}
