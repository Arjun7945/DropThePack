"use client";

import { AlertTriangle, RefreshCw, WifiOff } from "lucide-react";
import { motion } from "motion/react";
import type { ReactNode } from "react";
import { ApiError } from "@/lib/api/http";
import { cn } from "@/lib/utils";
import { Button } from "./button";

export function EmptyState({
  icon,
  title,
  body,
  action,
  className,
}: {
  icon: ReactNode;
  title: string;
  body?: ReactNode;
  action?: ReactNode;
  className?: string;
}) {
  return (
    <motion.div
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      className={cn("glass flex flex-col items-center rounded-xl3 px-6 py-14 text-center", className)}
    >
      <div className="relative mb-5">
        <div className="absolute inset-0 animate-pulse rounded-full bg-brand-500/20 blur-2xl" />
        <motion.div
          className="relative grid size-16 place-items-center rounded-2xl bg-brand-500/10 text-brand-600 dark:text-brand-300 [&_svg]:size-7"
          animate={{ y: [0, -6, 0] }}
          transition={{ duration: 3, repeat: Infinity, ease: "easeInOut" }}
        >
          {icon}
        </motion.div>
      </div>
      <h3 className="font-display text-lg font-semibold">{title}</h3>
      {body ? <p className="mt-1.5 max-w-sm text-sm text-muted">{body}</p> : null}
      {action ? <div className="mt-6">{action}</div> : null}
    </motion.div>
  );
}

export function ErrorState({ error, onRetry, className }: { error: unknown; onRetry?: () => void; className?: string }) {
  const e = ApiError.from(error);
  return (
    <EmptyState
      className={className}
      icon={e.isNetwork ? <WifiOff /> : <AlertTriangle />}
      title={e.isNetwork ? "You seem to be offline" : "Something went wrong"}
      body={e.message}
      action={
        onRetry ? (
          <Button variant="secondary" onClick={onRetry}>
            <RefreshCw /> Try again
          </Button>
        ) : undefined
      }
    />
  );
}
