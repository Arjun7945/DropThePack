"use client";

import { CalendarClock, UserRound } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import type { Leg, ShipmentDetail } from "@/lib/api/types";
import { formatDateTime, formatMinutes } from "@/lib/format";

const minutes = (seconds: number) => formatMinutes(seconds / 60);

/**
 * When the parcel arrives. Before the pickup only the duration is known; once it is collected the sender sees two
 * arrival times: ours and the one the partner who delivers it gave.
 */
export function DeliveryTimeCard({ shipment: s }: { shipment: ShipmentDetail }) {
  const d = s.delivery;
  if (!d || s.deliveredAt || ["DRAFT", "CANCELLED", "EXPIRED", "RETURNED", "RETURN_REQUESTED", "DELIVERY_FAILED"].includes(s.status)) return null;
  const last = s.legs.at(-1);
  const name = last?.partner?.fullName ?? "The partner";
  return (
    <Card>
      <CardHeader>
        <CardTitle>Delivery time</CardTitle>
      </CardHeader>
      <CardContent className="space-y-3">
        {d.estimatedArrivalAt ? (
          <>
            <Estimate icon={<CalendarClock />} label="Our estimate" value={formatDateTime(d.estimatedArrivalAt)} note="From the road, the traffic and the partner's live location" />
            {d.partnerArrivalAt ? <Estimate icon={<UserRound />} label={`${name}'s estimate`} value={formatDateTime(d.partnerArrivalAt)} note="The time they gave for reaching the receiver" /> : null}
            <p className="text-xs text-muted">Picked up {formatDateTime(d.pickedUpAt)}.</p>
          </>
        ) : (
          <>
            <Estimate icon={<CalendarClock />} label="After pickup" value={`about ${minutes(d.transitSeconds)}`} note="Including the stops where partners hand it over" />
            <p className="text-xs text-muted">You&apos;ll see arrival times here as soon as the first partner collects the parcel.</p>
          </>
        )}
      </CardContent>
    </Card>
  );
}

function Estimate({ icon, label, value, note }: { icon: React.ReactNode; label: string; value: string; note: string }) {
  return (
    <div className="flex items-start gap-3">
      <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-brand-500/10 text-brand-600 dark:text-brand-300 [&_svg]:size-4">{icon}</span>
      <div>
        <p className="text-xs text-muted">{label}</p>
        <p className="font-display text-lg font-bold">{value}</p>
        <p className="text-xs text-muted">{note}</p>
      </div>
    </div>
  );
}

/** One leg's time in the relay chain: how long it takes until the parcel is moving, arrival times from then on. */
export function LegTime({ leg, pickedUp }: { leg: Leg; pickedUp: boolean }) {
  if (leg.actualEndAt) return <>Arrived {formatDateTime(leg.actualEndAt)}</>;
  const taken = leg.partner != null;
  if (!pickedUp) {
    if (!leg.travelSeconds) return null;
    return (
      <>
        Takes about {minutes(leg.travelSeconds)}
        {taken && leg.partnerTravelSeconds ? ` · partner says ${minutes(leg.partnerTravelSeconds)}` : ""}
      </>
    );
  }
  return (
    <>
      Our estimate {formatDateTime(leg.expectedEndAt)}
      {taken && leg.partnerArrivalAt ? ` · partner says ${formatDateTime(leg.partnerArrivalAt)}` : ""}
    </>
  );
}
