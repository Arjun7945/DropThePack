import type { AppNotification } from "@/lib/api/types";

/**
 * Where a notification leads. The backend tags each one with a `screen` (FEED, SHIPMENT, LEG, WALLET, PROFILE)
 * plus ids in `data`; anything unknown falls back to the shipment or the inbox.
 */
export function notificationTarget(n: Pick<AppNotification, "data" | "shipmentId">): string {
  const d = n.data ?? {};
  const shipmentId = n.shipmentId ?? d.shipmentId;
  switch (d.screen) {
    case "FEED":
      return "/deliver/board";
    case "LEG":
      return d.segmentId ? `/deliver/my-legs/${d.segmentId}` : "/deliver/my-legs";
    case "DUTY":
      return "/deliver";
    case "WALLET":
      return "/wallet";
    case "PROFILE":
      return "/account";
    case "SHIPMENT":
      return shipmentId ? `/send/${shipmentId}` : "/send";
    default:
      return shipmentId ? `/send/${shipmentId}` : "/inbox";
  }
}
