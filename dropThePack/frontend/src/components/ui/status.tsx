import {
  CheckCircle2,
  Clock,
  CreditCard,
  FileEdit,
  PackageCheck,
  PackageX,
  RotateCcw,
  Search,
  Truck,
  XCircle,
  AlertTriangle,
  Navigation,
} from "lucide-react";
import type { ShipmentStatus } from "@/lib/api/types";
import { Badge, type BadgeTone } from "./badge";

const STATUS: Record<ShipmentStatus, { label: string; tone: BadgeTone; icon: React.ComponentType; live?: boolean }> = {
  DRAFT: { label: "Draft", tone: "neutral", icon: FileEdit },
  MATCHING: { label: "Finding partners", tone: "info", icon: Search, live: true },
  AWAITING_PAYMENT: { label: "Awaiting payment", tone: "warn", icon: CreditCard, live: true },
  ACTIVE: { label: "Ready for pickup", tone: "brand", icon: Clock, live: true },
  IN_TRANSIT: { label: "In transit", tone: "brand", icon: Truck, live: true },
  OUT_FOR_DELIVERY: { label: "Out for delivery", tone: "violet", icon: Navigation, live: true },
  DELIVERY_FAILED: { label: "Delivery failed", tone: "danger", icon: AlertTriangle },
  DELIVERED: { label: "Delivered", tone: "brand", icon: PackageCheck },
  CANCELLED: { label: "Cancelled", tone: "neutral", icon: XCircle },
  EXPIRED: { label: "Expired", tone: "neutral", icon: PackageX },
  RETURN_REQUESTED: { label: "Return requested", tone: "warn", icon: RotateCcw },
  RETURNED: { label: "Returned", tone: "neutral", icon: CheckCircle2 },
};

export function statusMeta(status: ShipmentStatus) {
  return STATUS[status] ?? { label: status, tone: "neutral" as BadgeTone, icon: Clock };
}

export function StatusBadge({ status, className }: { status: ShipmentStatus; className?: string }) {
  const meta = statusMeta(status);
  const Icon = meta.icon;
  return (
    <Badge tone={meta.tone} pulse={meta.live} className={className}>
      {!meta.live ? <Icon /> : null}
      {meta.label}
    </Badge>
  );
}

export const TIER_META = {
  QUICK: { label: "Quick", blurb: "Fastest, priority matching", tone: "warn" as BadgeTone, emoji: "⚡" },
  MEDIUM: { label: "Medium", blurb: "Balanced speed and price", tone: "info" as BadgeTone, emoji: "🚀" },
  NORMAL: { label: "Normal", blurb: "Lowest price, flexible timing", tone: "brand" as BadgeTone, emoji: "🌿" },
} as const;

export function TierBadge({ tier }: { tier: keyof typeof TIER_META }) {
  const t = TIER_META[tier];
  return (
    <Badge tone={t.tone}>
      <span aria-hidden>{t.emoji}</span> {t.label}
    </Badge>
  );
}
