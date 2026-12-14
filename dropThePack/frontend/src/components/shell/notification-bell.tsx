"use client";

import { useQuery } from "@tanstack/react-query";
import { Bell } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import Link from "next/link";
import { notificationsApi } from "@/lib/api/endpoints/misc";
import { qk } from "@/hooks/use-me";

export function NotificationBell() {
  const { data } = useQuery({ queryKey: qk.inbox, queryFn: () => notificationsApi.inbox(0, 50), refetchInterval: 60_000 });
  const unread = data?.unread ?? 0;
  return (
    <Link href="/inbox" aria-label={`Inbox, ${unread} unread`} className="relative grid size-10 place-items-center rounded-xl text-muted transition hover:bg-foreground/5 hover:text-foreground">
      <motion.span key={unread} animate={unread ? { rotate: [0, -18, 14, -8, 0] } : {}} transition={{ duration: 0.6 }}>
        <Bell className="size-5" />
      </motion.span>
      <AnimatePresence>
        {unread > 0 ? (
          <motion.span
            initial={{ scale: 0 }}
            animate={{ scale: 1 }}
            exit={{ scale: 0 }}
            className="absolute right-1 top-1 grid min-w-4.5 place-items-center rounded-full bg-rose-500 px-1 text-[10px] font-bold leading-4.5 text-white ring-2 ring-background"
          >
            {unread > 99 ? "99+" : unread}
          </motion.span>
        ) : null}
      </AnimatePresence>
    </Link>
  );
}
