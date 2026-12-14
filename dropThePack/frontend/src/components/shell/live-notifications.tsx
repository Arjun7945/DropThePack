"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { toast } from "sonner";
import { notificationTarget } from "@/lib/notifications";
import { showSystemNotification } from "@/lib/push/web-push";
import { useRealtime } from "@/lib/realtime/hooks";
import { qk } from "@/hooks/use-me";

/** Every notification arrives live over the WebSocket: show a toast, refresh what it touches. */
export function LiveNotifications() {
  const qc = useQueryClient();
  const router = useRouter();
  useRealtime("/user/queue/notifications", (m) => {
    const title = String(m.title ?? "Update");
    const body = String(m.body ?? "");
    const data = (m.data ?? {}) as Record<string, string>;
    const target = notificationTarget({ data, shipmentId: data.shipmentId });
    toast(title, { description: body, action: { label: "Open", onClick: () => router.push(target) } });
    showSystemNotification(title, body, target);
    void qc.invalidateQueries({ queryKey: qk.inbox });
    if (data.shipmentId) void qc.invalidateQueries({ queryKey: ["shipment", data.shipmentId] });
    void qc.invalidateQueries({ queryKey: ["my-legs"] });
    if (data.screen === "WALLET") void qc.invalidateQueries({ queryKey: qk.wallet });
    if (data.screen === "PROFILE" || data.screen === "DUTY") {
      void qc.invalidateQueries({ queryKey: qk.me });
      void qc.invalidateQueries({ queryKey: qk.partnerMe });
    }
  });
  return null;
}
