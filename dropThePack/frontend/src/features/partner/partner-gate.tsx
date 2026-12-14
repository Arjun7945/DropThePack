"use client";

import { CarFront, Clock, ShieldAlert, Truck } from "lucide-react";
import Link from "next/link";
import type { ReactNode } from "react";
import { Button } from "@/components/ui/button";
import { CardSkeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import type { PartnerMe } from "@/lib/api/types";
import { usePartnerMe } from "@/hooks/use-me";

/** Verified, approved and with at least one vehicle: the three things a partner needs before taking a parcel. */
export function canCarry(me: PartnerMe): boolean {
  return me.profile?.approvalStatus === "APPROVED" && me.vehicles.some((v) => v.active);
}

/**
 * Renders children only for approved partners with a vehicle; everyone else gets a clear next step.
 * `vehicleOptional` is for the garage (where the vehicle is added) and for legs already taken.
 */
export function PartnerGate({ children, vehicleOptional = false }: { children: (me: PartnerMe) => ReactNode; vehicleOptional?: boolean }) {
  const q = usePartnerMe();
  if (q.isPending) return <CardSkeleton rows={4} />;
  if (q.isError) return <ErrorState error={q.error} onRetry={() => void q.refetch()} />;
  const me = q.data;
  const status = me.profile?.approvalStatus;
  if (canCarry(me) || (status === "APPROVED" && vehicleOptional)) return <>{children(me)}</>;
  if (status === "APPROVED")
    return (
      <EmptyState
        icon={<CarFront />}
        title="Add a vehicle first"
        body="You're approved. Add at least one vehicle to your garage, so senders can spot you, and you can take parcels."
        action={
          <Button asChild>
            <Link href="/deliver/garage">Open my garage</Link>
          </Button>
        }
      />
    );
  if (status === "PENDING")
    return <EmptyState icon={<Clock />} title="Your application is being reviewed" body="We check your ID and vehicle. You'll get a notification the moment you're approved." />;
  if (status === "SUSPENDED" || status === "REJECTED")
    return <EmptyState icon={<ShieldAlert />} title={`Partner account ${status.toLowerCase()}`} body="Contact support if you think this is a mistake." />;
  return (
    <EmptyState
      icon={<Truck />}
      title="Become a delivery partner"
      body="Carry parcels on trips you're already making and earn per stretch."
      action={
        <Button asChild>
          <Link href="/deliver">Get started</Link>
        </Button>
      }
    />
  );
}
