"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowRight, BadgeCheck, CarFront, Check, Compass, IdCard, LayoutGrid, Navigation, PackageCheck, Route, Star, Trophy, Wallet } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { toast } from "sonner";
import { NumberTicker } from "@/components/motion/number-ticker";
import { Stagger, StaggerItem } from "@/components/motion/reveal";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { CardSkeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { walletApi } from "@/lib/api/endpoints/money";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { PartnerMe } from "@/lib/api/types";
import { formatPaise } from "@/lib/format";
import { cn } from "@/lib/utils";
import { qk, usePartnerMe } from "@/hooks/use-me";
import { CapacityForm } from "./capacity-form";
import { LegRow } from "./my-legs";
import { canCarry } from "./partner-gate";
import { VehicleList } from "./vehicles";

export function PartnerHub() {
  const q = usePartnerMe();
  if (q.isPending) return <CardSkeleton rows={5} />;
  if (q.isError) return <ErrorState error={q.error} onRetry={() => void q.refetch()} />;
  return canCarry(q.data) ? <Overview me={q.data} /> : <Onboarding me={q.data} />;
}

function Onboarding({ me }: { me: PartnerMe }) {
  const qc = useQueryClient();
  const apply = useMutation({
    mutationFn: partnerApi.apply,
    onSuccess: (updated) => {
      const approved = updated.profile?.approvalStatus === "APPROVED";
      toast.success(approved ? "You're approved!" : "Application sent!", {
        description: approved ? "Add your vehicle and the open board is yours." : "Add a vehicle while we review it.",
      });
      qc.setQueryData(qk.partnerMe, updated);
      void qc.invalidateQueries({ queryKey: qk.me });
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  const kycDone = me.kycStatus === "VERIFIED";
  const applied = Boolean(me.profile);
  const approved = me.profile?.approvalStatus === "APPROVED";
  const hasVehicle = me.vehicles.some((v) => v.active);
  const steps = [
    { done: kycDone, title: "Verify your ID", body: "DigiLocker or a photo of your ID. Takes a minute." },
    { done: applied, title: "Tell us what you can carry", body: "Your usual travel mode and the biggest parcel you can take." },
    { done: approved, title: "Get approved", body: "We check your ID and details, and notify you." },
    { done: hasVehicle, title: "Add your vehicle", body: "At least one, so senders and other partners can spot you. Then you can take parcels." },
  ];
  const current = steps.findIndex((s) => !s.done);

  return (
    <div className="space-y-8">
      <div>
        <h1 className="font-display text-3xl font-bold tracking-tight sm:text-4xl">
          Earn on trips you <span className="text-gradient">already make</span>
        </h1>
        <p className="mt-2 max-w-2xl text-muted">Four quick steps. Senders whose parcel you carry see your name, rating, vehicle and phone number, so they can reach you.</p>
      </div>
      <div className="grid gap-6 lg:grid-cols-[320px_1fr]">
        <ol className="space-y-3">
          {steps.map((s, i) => (
            <motion.li key={s.title} initial={{ opacity: 0, x: -10 }} animate={{ opacity: 1, x: 0 }} transition={{ delay: i * 0.08 }} className={cn("glass flex gap-3 rounded-2xl p-4", i === current && "gradient-border shadow-glow")}>
              <span className={cn("grid size-8 shrink-0 place-items-center rounded-full text-sm font-bold", s.done ? "bg-brand-500 text-white" : i === current ? "bg-brand-gradient text-white" : "bg-foreground/10 text-muted")}>
                {s.done ? <Check className="size-4" /> : i + 1}
              </span>
              <div>
                <p className="font-semibold">{s.title}</p>
                <p className="text-xs text-muted">{s.body}</p>
              </div>
            </motion.li>
          ))}
        </ol>
        <Card className="p-6">
          {!kycDone ? (
            <div className="space-y-4">
              <IdCard className="size-10 text-brand-500" />
              <h2 className="font-display text-xl font-semibold">Start with a quick ID check</h2>
              <p className="text-sm text-muted">Every partner is verified before carrying anyone&apos;s parcel. It&apos;s what makes the relay trustworthy.</p>
              <Button asChild>
                <Link href="/account/kyc?next=/deliver">
                  Verify my ID <ArrowRight />
                </Link>
              </Button>
            </div>
          ) : !applied ? (
            <div className="space-y-4">
              <h2 className="font-display text-xl font-semibold">What can you carry?</h2>
              <CapacityForm submitLabel="Send application" busy={apply.isPending} onSubmit={(input) => apply.mutate(input)} />
            </div>
          ) : (
            <div className="space-y-4">
              <div className="flex items-center justify-between">
                <h2 className="font-display text-xl font-semibold">Add your vehicle</h2>
                {approved ? (
                  <Badge tone="brand">
                    <BadgeCheck /> Approved
                  </Badge>
                ) : (
                  <Badge tone="warn" pulse>
                    Review: {me.profile?.approvalStatus.toLowerCase()}
                  </Badge>
                )}
              </div>
              <p className="text-sm text-muted">{approved ? "Last step: add at least one vehicle and you can start taking parcels." : "You can add your vehicle while we review your application."}</p>
              <VehicleList vehicles={me.vehicles} />
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}

function Overview({ me }: { me: PartnerMe }) {
  const p = me.profile!;
  const legs = useQuery({ queryKey: qk.myLegs(true), queryFn: () => partnerApi.myLegs(true) });
  const wallet = useQuery({ queryKey: qk.wallet, queryFn: walletApi.wallet });

  const tiles = [
    { href: "/deliver/board", icon: LayoutGrid, title: "Open board", body: "Every new parcel, live", accent: "from-emerald-500 to-cyan-500" },
    { href: "/deliver/nearby", icon: Compass, title: "Near me", body: "Legs starting close by", accent: "from-sky-500 to-indigo-500" },
    { href: "/deliver/journeys", icon: Route, title: "My journeys", body: "Plan trips, get matched", accent: "from-violet-500 to-fuchsia-500" },
    { href: "/deliver/my-legs", icon: Navigation, title: "My legs", body: "What you're carrying", accent: "from-amber-500 to-orange-500" },
    { href: "/deliver/garage", icon: CarFront, title: "Vehicles & capacity", body: "What you can carry", accent: "from-rose-500 to-pink-500" },
    { href: "/wallet", icon: Wallet, title: "Wallet", body: "Earnings and payouts", accent: "from-teal-500 to-emerald-600" },
  ];

  return (
    <div className="space-y-8">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="flex items-center gap-2 text-sm font-semibold text-brand-600 dark:text-brand-400">
            <BadgeCheck className="size-4" /> Approved partner
          </p>
          <h1 className="mt-1 font-display text-3xl font-bold tracking-tight sm:text-4xl">Ready to roll?</h1>
        </div>
      </div>

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <Stat icon={<Wallet />} label="Wallet" value={wallet.data ? <NumberTicker value={wallet.data.balancePaise / 100} format={(n) => formatPaise(Math.round(n) * 100)} /> : "—"} />
        <Stat icon={<PackageCheck />} label="Legs done" value={<NumberTicker value={p.completedLegs} />} />
        <Stat icon={<Star />} label="Rating" value={p.ratingAvg ? `${p.ratingAvg.toFixed(1)} ★` : "New"} />
        <Stat icon={<Trophy />} label="Reliability" value={<NumberTicker value={p.reliabilityPoints} />} />
      </div>

      <Stagger className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {tiles.map((t) => (
          <StaggerItem key={t.href}>
            <Link href={t.href} className="group block">
              <motion.div whileHover={{ y: -5 }} className="glass relative overflow-hidden rounded-xl3 p-5 shadow-card">
                <div className={`absolute -right-8 -top-8 size-28 rounded-full bg-gradient-to-br ${t.accent} opacity-20 blur-2xl transition group-hover:opacity-40`} />
                <span className={`grid size-12 place-items-center rounded-2xl bg-gradient-to-br ${t.accent} text-white shadow-lg`}>
                  <t.icon className="size-5" />
                </span>
                <p className="mt-4 font-display text-lg font-semibold">{t.title}</p>
                <p className="text-sm text-muted">{t.body}</p>
                <ArrowRight className="absolute bottom-5 right-5 size-5 text-muted transition group-hover:translate-x-1 group-hover:text-foreground" />
              </motion.div>
            </Link>
          </StaggerItem>
        ))}
      </Stagger>

      <Card>
        <CardHeader>
          <CardTitle>Carrying now</CardTitle>
          <Link href="/deliver/my-legs" className="text-sm font-semibold text-brand-600 dark:text-brand-400">
            All legs
          </Link>
        </CardHeader>
        <CardContent className="space-y-3">
          {legs.data?.length ? legs.data.map((l) => <LegRow key={l.segmentId} leg={l} />) : <p className="text-sm text-muted">Nothing yet. Pick a parcel from the open board.</p>}
        </CardContent>
      </Card>
    </div>
  );
}

function Stat({ icon, label, value }: { icon: React.ReactNode; label: string; value: React.ReactNode }) {
  return (
    <Card className="p-5">
      <span className="grid size-10 place-items-center rounded-xl bg-brand-500/10 text-brand-600 dark:text-brand-300 [&_svg]:size-5">{icon}</span>
      <p className="mt-3 font-display text-2xl font-bold">{value}</p>
      <p className="text-xs text-muted">{label}</p>
    </Card>
  );
}
