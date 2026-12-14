"use client";

import { LogOut, Wifi, WifiOff } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { use, useEffect, type ReactNode } from "react";
import { browser } from "react-dom";
import { ProjectCredit } from "@/components/brand/footer";
import { Logo } from "@/components/brand/logo";
import { Avatar } from "@/components/ui/avatar";
import { Aurora } from "@/components/motion/aurora";
import { authApi } from "@/lib/api/endpoints/auth";
import { session, useSession } from "@/lib/auth/session-store";
import { disableWebPush } from "@/lib/push/web-push";
import { useRealtimeConnected } from "@/lib/realtime/hooks";
import { cn } from "@/lib/utils";
import { DutyHeartbeat } from "@/features/partner/duty";
import { roles, useMe } from "@/hooks/use-me";
import { LiveNotifications } from "./live-notifications";
import { navItems } from "./nav-items";
import { NotificationBell } from "./notification-bell";
import { ProfileGate } from "./profile-gate";
import { ShellSkeleton } from "./shell-skeleton";
import { ThemeToggle } from "./theme-toggle";

export async function signOutEverywhere() {
  const refresh = session.get().refreshToken;
  await disableWebPush();
  if (refresh) await authApi.logout(refresh).catch(() => undefined);
  session.signOut();
}

/**
 * The signed-in app frame: sidebar on desktop, bottom bar on phones, live notifications, and the auth gate.
 * Renders in the browser only (tokens live there), so the server sends the skeleton.
 */
export function AppShell({ children }: { children: ReactNode }) {
  use(browser("The app shell needs the session stored in this browser."));
  const status = useSession((s) => s.status);
  const router = useRouter();
  const pathname = usePathname();

  useEffect(() => {
    if (status === "signedOut") router.replace(`/login?next=${encodeURIComponent(pathname)}`);
  }, [status, router, pathname]);

  if (status !== "signedIn") return <ShellSkeleton />;
  return <SignedInShell>{children}</SignedInShell>;
}

function SignedInShell({ children }: { children: ReactNode }) {
  const { data: me } = useMe();
  const pathname = usePathname();
  const router = useRouter();
  const items = navItems(me);
  const connected = useRealtimeConnected();

  return (
    <div className="relative min-h-dvh">
      <Aurora intensity={0.55} className="fixed" />
      <div className="bg-grid pointer-events-none fixed inset-0 -z-10 mask-fade-b opacity-60" />
      <LiveNotifications />
      {roles.isPartner(me) ? <DutyHeartbeat /> : null}

      {/* desktop sidebar */}
      <aside className="fixed inset-y-0 left-0 z-30 hidden w-68 flex-col border-r border-border bg-background/60 p-5 backdrop-blur-2xl lg:flex">
        <Logo href="/dashboard" className="px-2" />
        <nav className="mt-10 flex flex-1 flex-col gap-1">
          {items.map((item) => {
            const active = item.match(pathname);
            const Icon = item.icon;
            return (
              <Link
                key={item.href}
                href={item.href}
                className={cn("relative flex items-center gap-3 rounded-2xl px-4 py-3 text-sm font-semibold transition-colors", active ? "text-white" : "text-muted hover:bg-foreground/5 hover:text-foreground")}
              >
                {active ? (
                  <motion.span layoutId="side-active" className="absolute inset-0 rounded-2xl bg-brand-gradient shadow-glow" transition={{ type: "spring", stiffness: 420, damping: 34 }} />
                ) : null}
                <Icon className="relative z-10 size-5" />
                <span className="relative z-10">{item.label}</span>
              </Link>
            );
          })}
        </nav>
        <div className="glass flex items-center gap-3 rounded-2xl p-3">
          <Avatar name={roles.displayName(me)} src={me?.photoUrl} size={38} />
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-semibold">{roles.displayName(me) || "…"}</p>
            <p className="flex items-center gap-1 text-[11px] text-muted">
              {connected ? <Wifi className="size-3 text-brand-500" /> : <WifiOff className="size-3 text-rose-500" />}
              {connected ? "Live" : "Reconnecting"}
            </p>
          </div>
          <button
            aria-label="Sign out"
            onClick={() => void signOutEverywhere().then(() => router.replace("/login"))}
            className="rounded-xl p-2 text-muted transition hover:bg-rose-500/10 hover:text-rose-500"
          >
            <LogOut className="size-4" />
          </button>
        </div>
      </aside>

      {/* top bar */}
      <header className="sticky top-0 z-20 border-b border-border bg-background/60 backdrop-blur-2xl lg:ml-68">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <div className="lg:hidden">
            <Logo href="/dashboard" />
          </div>
          <div className="hidden text-sm text-muted lg:block">
            <span className={cn("mr-2 inline-block size-2 rounded-full", connected ? "bg-brand-500 shadow-[0_0_10px_#10b981]" : "bg-rose-500")} />
            {connected ? "Live updates on" : "Connecting live updates…"}
          </div>
          <div className="flex items-center gap-1">
            <ThemeToggle />
            <NotificationBell />
            <Link href="/account" className="ml-1 lg:hidden" aria-label="Account">
              <Avatar name={roles.displayName(me)} src={me?.photoUrl} size={34} />
            </Link>
          </div>
        </div>
      </header>

      <main className="relative pb-28 lg:ml-68 lg:pb-12">
        <ProfileGate me={me}>
          <motion.div
            key={pathname}
            initial={{ opacity: 0, y: 14, filter: "blur(6px)" }}
            animate={{ opacity: 1, y: 0, filter: "blur(0px)" }}
            transition={{ duration: 0.35, ease: [0.22, 1, 0.36, 1] }}
            className="mx-auto max-w-6xl px-4 py-6 sm:px-6 sm:py-8"
          >
            {children}
          </motion.div>
        </ProfileGate>
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <ProjectCredit className="border-t border-border pt-5" />
        </div>
      </main>

      {/* mobile bottom bar */}
      <nav className="fixed inset-x-3 bottom-3 z-30 lg:hidden" style={{ paddingBottom: "env(safe-area-inset-bottom)" }}>
        <div className="glass flex items-center justify-around rounded-3xl px-2 py-2 shadow-2xl">
          {items
            .filter((i) => i.mobile)
            .map((item) => {
              const active = item.match(pathname);
              const Icon = item.icon;
              return (
                <Link key={item.href} href={item.href} className="relative flex flex-1 flex-col items-center gap-0.5 py-1.5 text-[10px] font-semibold">
                  {active ? <motion.span layoutId="bottom-active" className="absolute inset-0 rounded-2xl bg-brand-500/12" transition={{ type: "spring", stiffness: 500, damping: 36 }} /> : null}
                  <motion.span animate={{ y: active ? -2 : 0, scale: active ? 1.12 : 1 }} className={cn("relative", active ? "text-brand-600 dark:text-brand-300" : "text-muted")}>
                    <Icon className="size-5" />
                  </motion.span>
                  <span className={cn("relative", active ? "text-foreground" : "text-muted")}>{item.label}</span>
                </Link>
              );
            })}
        </div>
      </nav>
    </div>
  );
}
