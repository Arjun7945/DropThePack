"use client";

import { Compass, LayoutGrid, Navigation, Route, Truck, Warehouse } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { cn } from "@/lib/utils";

const ITEMS = [
  { href: "/deliver", label: "Overview", icon: Truck, exact: true },
  { href: "/deliver/board", label: "Open board", icon: LayoutGrid },
  { href: "/deliver/nearby", label: "Near me", icon: Compass },
  { href: "/deliver/my-legs", label: "My legs", icon: Navigation },
  { href: "/deliver/journeys", label: "Trips", icon: Route },
  { href: "/deliver/garage", label: "Garage", icon: Warehouse },
];

/** Section tabs for everything a delivery partner does. */
export function DeliverNav() {
  const path = usePathname();
  return (
    <nav aria-label="Deliver" className="no-scrollbar -mx-1 flex gap-1 overflow-x-auto px-1">
      {ITEMS.map((i) => {
        const active = i.exact ? path === i.href : path.startsWith(i.href) || (i.href === "/deliver/board" && path.startsWith("/deliver/legs"));
        const Icon = i.icon;
        return (
          <Link
            key={i.href}
            href={i.href}
            className={cn("relative flex shrink-0 items-center gap-2 rounded-full px-4 py-2 text-sm font-medium transition", active ? "text-white" : "text-muted hover:text-foreground")}
          >
            {active ? <motion.span layoutId="deliver-nav" className="absolute inset-0 rounded-full bg-brand-gradient shadow-glow" transition={{ type: "spring", stiffness: 420, damping: 34 }} /> : null}
            <Icon className="relative size-4" />
            <span className="relative">{i.label}</span>
          </Link>
        );
      })}
    </nav>
  );
}
