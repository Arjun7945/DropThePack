"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { MapPinned } from "lucide-react";
import Link from "next/link";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { PlacePickerDialog } from "@/components/map/place-search";
import { Card } from "@/components/ui/card";
import { Switch } from "@/components/ui/switch";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { LastLocation, PartnerMe } from "@/lib/api/types";
import { currentPosition } from "@/lib/geo/location";
import type { LatLng } from "@/lib/geo/polyline";
import { cn } from "@/lib/utils";
import { qk, usePartnerMe } from "@/hooks/use-me";
import { canCarry } from "./partner-gate";

const HEARTBEAT_MS = 120_000;

type DutyChange = { on: false } | { on: true; place?: { point: LatLng; label: string } };

/** The Available / Off duty switch, shown on every page of the delivery section. */
export function DutyCard() {
  const me = usePartnerMe();
  return me.data && canCarry(me.data) ? <Duty location={me.data.location ?? null} /> : null;
}

function Duty({ location }: { location: LastLocation | null }) {
  const qc = useQueryClient();
  const [picking, setPicking] = useState(false);
  const change = useMutation({
    mutationFn: async (c: DutyChange) => {
      if (!c.on) return partnerApi.setAvailability(false);
      if (c.place) return partnerApi.setAvailability(true, c.place.point, c.place.label);
      const here = await currentPosition().catch(() => null);
      // no live position (blocked, or no fix): the partner picks the place to work around instead
      return here ? partnerApi.setAvailability(true, { lat: here.lat, lng: here.lng }) : null;
    },
    onSuccess: (updated, c) => {
      if (!updated) {
        toast.info("We can't see your location", { description: "Choose the place you want parcels around instead." });
        setPicking(true);
        return;
      }
      setLocation(qc, updated);
      toast.success(c.on ? "You're available. We'll alert you about parcels nearby." : "You're off duty. No more nearby alerts.");
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });

  const available = Boolean(location?.available);
  const around = location?.dutyPoint ?? location?.point ?? null;
  const nearby = useQuery({
    queryKey: ["feed", "duty", around],
    queryFn: () => partnerApi.feed(around),
    enabled: available && around != null,
    refetchInterval: 60_000,
    placeholderData: (previous) => previous,
  });
  const count = nearby.data?.length;

  return (
    <Card className={cn("flex flex-wrap items-center gap-x-4 gap-y-2 px-5 py-3 transition", available && "border-brand-500/50")}>
      <span className={cn("size-2.5 shrink-0 rounded-full", available ? "animate-pulse bg-brand-500" : "bg-foreground/25")} />
      <div className="min-w-0 flex-1">
        <p className="text-sm font-semibold">{available ? "Available" : "Off duty"}</p>
        <p className="text-xs text-muted">
          {available ? (
            <>
              Alerts for parcels around {location?.dutyLabel ?? "your live location"}
              {count != null ? (
                <>
                  {" · "}
                  <Link href="/deliver/nearby" className="font-semibold text-brand-600 dark:text-brand-400">
                    {count === 0 ? "none waiting now" : `${count} waiting now`}
                  </Link>
                </>
              ) : null}
            </>
          ) : (
            "No nearby alerts. You still hear about parcels that fit a trip you planned, and can browse the open board."
          )}
        </p>
      </div>
      <button type="button" onClick={() => setPicking(true)} className="flex items-center gap-1.5 text-xs font-semibold text-brand-600 hover:underline dark:text-brand-400">
        <MapPinned className="size-3.5" /> {available ? "Change place" : "Work around a place"}
      </button>
      <Switch checked={available} disabled={change.isPending} onCheckedChange={(on) => change.mutate({ on })} label="Available for deliveries" />
      <PlacePickerDialog
        open={picking}
        onOpenChange={setPicking}
        title="Where do you want parcels?"
        hint="We'll alert you about parcels that start near this place until you go off duty."
        initial={location?.dutyPoint ? { point: location.dutyPoint, label: location.dutyLabel ?? "Your place", address: location.dutyLabel ?? "" } : null}
        onPicked={(p) => change.mutate({ on: true, place: { point: p.point, label: p.label.slice(0, 120) } })}
      />
    </Card>
  );
}

/**
 * Keeps an available partner on duty while the app is open, on any page: tells the server every two minutes that they
 * are still there and where. Without it the server would keep matching against an old position.
 */
export function DutyHeartbeat() {
  const qc = useQueryClient();
  const me = usePartnerMe();
  const available = Boolean(me.data?.location?.available);
  const aroundPlace = Boolean(me.data?.location?.dutyPoint);

  useEffect(() => {
    if (!available) return;
    let stopped = false;
    async function ping() {
      const here = aroundPlace ? null : await currentPosition().catch(() => null);
      if (stopped) return;
      try {
        const updated = await partnerApi.dutyPing(here && { lat: here.lat, lng: here.lng });
        if (stopped) return;
        setLocation(qc, updated);
      } catch {
        // offline or restarting: the next one will do
      }
    }
    void ping();
    const timer = setInterval(() => void ping(), HEARTBEAT_MS);
    const onVisible = () => {
      if (document.visibilityState === "visible") void ping();
    };
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      stopped = true;
      clearInterval(timer);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [available, aroundPlace, qc]);

  return null;
}

function setLocation(qc: ReturnType<typeof useQueryClient>, location: LastLocation) {
  qc.setQueryData<PartnerMe>(qk.partnerMe, (me) => (me ? { ...me, location } : me));
}
