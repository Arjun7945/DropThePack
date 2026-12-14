"use client";

import { useQuery } from "@tanstack/react-query";
import { accountApi } from "@/lib/api/endpoints/account";
import { partnerApi } from "@/lib/api/endpoints/partner";
import type { Me } from "@/lib/api/types";
import { useSession } from "@/lib/auth/session-store";

export const qk = {
  me: ["me"] as const,
  partnerMe: ["partner", "me"] as const,
  inbox: ["inbox"] as const,
  shipments: (scope: string) => ["shipments", scope] as const,
  shipment: (id: string) => ["shipment", id] as const,
  timeline: (id: string) => ["shipment", id, "timeline"] as const,
  board: (key: unknown) => ["board", key] as const,
  myLegs: (current: boolean) => ["my-legs", current] as const,
  myLeg: (id: string) => ["my-leg", id] as const,
  handover: (id: string) => ["handover", id] as const,
  wallet: ["wallet"] as const,
  journeys: ["journeys"] as const,
  kyc: ["kyc"] as const,
};

export function useMe() {
  const signedIn = useSession((s) => s.status === "signedIn");
  return useQuery({ queryKey: qk.me, queryFn: accountApi.me, enabled: signedIn, staleTime: 60_000 });
}

export function usePartnerMe(enabled = true) {
  const signedIn = useSession((s) => s.status === "signedIn");
  return useQuery({ queryKey: qk.partnerMe, queryFn: partnerApi.me, enabled: signedIn && enabled });
}

export const roles = {
  isPartner: (me?: Me) => Boolean(me?.roles.includes("PARTNER")),
  isStaff: (me?: Me) => Boolean(me?.roles.some((r) => r === "ADMIN" || r === "SUPPORT")),
  displayName: (me?: Me) => (me?.fullName && me.fullName.trim().length >= 2 ? me.fullName : (me?.phone ?? "")),
};
