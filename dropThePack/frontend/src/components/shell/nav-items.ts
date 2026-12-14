import { Bell, Home, LayoutDashboard, PackagePlus, Shield, Truck, UserRound, Wallet } from "lucide-react";
import type { Me } from "@/lib/api/types";

export interface NavItem {
  href: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  match: (path: string) => boolean;
  mobile?: boolean;
}

export function navItems(me?: Me): NavItem[] {
  const partner = Boolean(me?.roles.includes("PARTNER"));
  const staff = Boolean(me?.roles.some((r) => r === "ADMIN" || r === "SUPPORT"));
  const items: NavItem[] = [
    { href: "/dashboard", label: "Home", icon: Home, match: (p) => p === "/dashboard", mobile: true },
    { href: "/send", label: "Send", icon: PackagePlus, match: (p) => p.startsWith("/send"), mobile: true },
    { href: "/deliver", label: "Deliver", icon: Truck, match: (p) => p.startsWith("/deliver") || p.startsWith("/handover"), mobile: true },
    { href: "/inbox", label: "Inbox", icon: Bell, match: (p) => p.startsWith("/inbox"), mobile: true },
  ];
  if (partner) items.push({ href: "/wallet", label: "Wallet", icon: Wallet, match: (p) => p.startsWith("/wallet") });
  items.push({ href: "/account", label: "Account", icon: UserRound, match: (p) => p.startsWith("/account"), mobile: true });
  if (staff) items.push({ href: "/admin", label: "Admin", icon: staff ? Shield : LayoutDashboard, match: (p) => p.startsWith("/admin") });
  return items;
}
