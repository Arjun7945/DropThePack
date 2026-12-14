"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Bell, BellOff, BellRing, CheckCheck, Package, Truck, Wallet } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { CardSkeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { notificationsApi } from "@/lib/api/endpoints/misc";
import type { AppNotification } from "@/lib/api/types";
import { formatRelative } from "@/lib/format";
import { notificationTarget } from "@/lib/notifications";
import { enableWebPush } from "@/lib/push/web-push";
import { cn } from "@/lib/utils";
import { qk } from "@/hooks/use-me";
import { useNow } from "@/hooks/use-now";

function iconFor(n: AppNotification) {
  const s = n.data?.screen;
  if (s === "WALLET") return <Wallet className="size-5" />;
  if (s === "FEED" || s === "LEG") return <Truck className="size-5" />;
  return <Package className="size-5" />;
}

export function InboxView() {
  const qc = useQueryClient();
  const router = useRouter();
  const now = useNow(60_000);
  const [pushBusy, setPushBusy] = useState(false);
  const [pushState, setPushState] = useState<NotificationPermission | "unsupported">(() =>
    typeof window !== "undefined" && "Notification" in window ? Notification.permission : "unsupported",
  );
  const q = useQuery({ queryKey: qk.inbox, queryFn: () => notificationsApi.inbox(0, 50) });
  const readAll = useMutation({
    mutationFn: notificationsApi.markAllRead,
    onSuccess: () => qc.invalidateQueries({ queryKey: qk.inbox }),
  });

  async function open(n: AppNotification) {
    if (!n.readAt) {
      void notificationsApi.markRead(n.id).then(() => qc.invalidateQueries({ queryKey: qk.inbox }));
    }
    router.push(notificationTarget(n));
  }

  async function turnOnPush() {
    setPushBusy(true);
    try {
      const ok = await enableWebPush();
      setPushState(typeof Notification !== "undefined" ? Notification.permission : "unsupported");
      if (ok) toast.success("Browser notifications are on.");
      else toast.message("Browser notifications aren't available here. You'll still see everything in this inbox.");
    } finally {
      setPushBusy(false);
    }
  }

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-3xl font-bold tracking-tight">Inbox</h1>
          <p className="text-muted">{q.data ? `${q.data.unread} unread` : "Updates on your parcels and legs."}</p>
        </div>
        <div className="flex gap-2">
          {pushState !== "granted" && pushState !== "unsupported" ? (
            <Button variant="secondary" onClick={() => void turnOnPush()} loading={pushBusy} disabled={pushState === "denied"}>
              {pushState === "denied" ? <BellOff className="size-4" /> : <BellRing className="size-4" />}
              {pushState === "denied" ? "Blocked in browser" : "Turn on alerts"}
            </Button>
          ) : null}
          <Button variant="ghost" onClick={() => readAll.mutate()} disabled={!q.data?.unread} loading={readAll.isPending}>
            <CheckCheck className="size-4" /> Mark all read
          </Button>
        </div>
      </div>
      {q.isPending ? (
        <CardSkeleton rows={6} />
      ) : q.isError ? (
        <ErrorState error={q.error} onRetry={() => void q.refetch()} />
      ) : q.data.items.length === 0 ? (
        <EmptyState icon={<Bell />} title="All quiet" body="We'll let you know when something happens to your parcels." />
      ) : (
        <ul className="space-y-2">
          <AnimatePresence initial={false}>
            {q.data.items.map((n, i) => (
              <motion.li key={n.id} layout initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0, transition: { delay: Math.min(i, 10) * 0.03 } }}>
                <button
                  type="button"
                  onClick={() => void open(n)}
                  className={cn("glass group flex w-full items-start gap-3 rounded-2xl p-4 text-left transition hover:-translate-y-0.5", !n.readAt && "ring-1 ring-brand-500/40")}
                >
                  <span className={cn("grid size-10 shrink-0 place-items-center rounded-xl", n.readAt ? "bg-foreground/5 text-muted" : "bg-brand-gradient text-white shadow-glow")}>{iconFor(n)}</span>
                  <span className="min-w-0 flex-1">
                    <span className="flex items-center justify-between gap-2">
                      <span className={cn("truncate text-sm", n.readAt ? "font-medium" : "font-bold")}>{n.title}</span>
                      <span className="shrink-0 text-xs text-muted">{formatRelative(n.createdAt, now)}</span>
                    </span>
                    <span className="mt-0.5 line-clamp-2 block text-sm text-muted">{n.body}</span>
                  </span>
                  {!n.readAt ? <span className="mt-1.5 size-2 shrink-0 rounded-full bg-brand-500" /> : null}
                </button>
              </motion.li>
            ))}
          </AnimatePresence>
        </ul>
      )}
    </div>
  );
}
