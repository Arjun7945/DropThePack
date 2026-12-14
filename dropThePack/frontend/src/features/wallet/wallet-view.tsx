"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowDownLeft, ArrowUpRight, Banknote, Building2, CircleDollarSign, Landmark, Smartphone, Wallet as WalletIcon } from "lucide-react";
import { motion } from "motion/react";
import { useState } from "react";
import { toast } from "sonner";
import { celebrate } from "@/components/motion/celebrate";
import { NumberTicker } from "@/components/motion/number-ticker";
import { Stagger, StaggerItem } from "@/components/motion/reveal";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Dialog } from "@/components/ui/dialog";
import { Field, Input } from "@/components/ui/input";
import { CardSkeleton, Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { Tabs } from "@/components/ui/tabs";
import { walletApi } from "@/lib/api/endpoints/money";
import { ApiError } from "@/lib/api/http";
import type { Wallet } from "@/lib/api/types";
import { formatDateTime, formatPaise, humanize } from "@/lib/format";
import { cn } from "@/lib/utils";
import { IFSC, UPI_ID } from "@/lib/validators";
import { qk } from "@/hooks/use-me";

export function WalletView() {
  const q = useQuery({ queryKey: qk.wallet, queryFn: walletApi.wallet });
  if (q.isPending)
    return (
      <div className="space-y-4">
        <Skeleton className="h-48 w-full rounded-xl3" />
        <CardSkeleton rows={5} />
      </div>
    );
  if (q.isError) return <ErrorState error={q.error} onRetry={() => void q.refetch()} />;
  return <WalletBody w={q.data} />;
}

function WalletBody({ w }: { w: Wallet }) {
  const [tab, setTab] = useState<"activity" | "payouts">("activity");
  const [payoutOpen, setPayoutOpen] = useState(false);
  const [accountOpen, setAccountOpen] = useState(false);
  const canPayout = w.account != null && w.balancePaise >= w.minPayoutPaise;
  const earned = w.entries.filter((e) => e.amountPaise > 0).reduce((s, e) => s + e.amountPaise, 0);

  return (
    <div className="space-y-6">
      <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} className="relative overflow-hidden rounded-xl3 bg-brand-gradient p-8 text-white shadow-glow">
        <div className="pointer-events-none absolute -right-16 -top-16 size-72 rounded-full bg-white/10 blur-2xl" />
        <div className="pointer-events-none absolute -bottom-24 left-1/3 size-72 rounded-full bg-pack-400/30 blur-3xl" />
        <div className="relative flex flex-wrap items-end justify-between gap-6">
          <div>
            <p className="flex items-center gap-2 text-sm font-medium opacity-90">
              <WalletIcon className="size-4" /> Available balance
            </p>
            <p className="mt-2 font-display text-6xl font-bold tracking-tight">
              ₹<NumberTicker value={w.balancePaise / 100} format={(n) => n.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 })} />
            </p>
            <p className="mt-2 text-sm opacity-80">
              Lifetime earned {formatPaise(earned)} · minimum payout {formatPaise(w.minPayoutPaise)}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Button variant="secondary" className="bg-white/90 text-brand-700 hover:bg-white" disabled={!canPayout} onClick={() => setPayoutOpen(true)}>
              <Banknote className="size-4" /> Withdraw
            </Button>
            <Button variant="ghost" className="text-white hover:bg-white/15" onClick={() => setAccountOpen(true)}>
              {w.account ? "Change account" : "Add payout account"}
            </Button>
          </div>
        </div>
        {w.account ? (
          <p className="relative mt-6 inline-flex items-center gap-2 rounded-full bg-white/15 px-3 py-1 text-sm backdrop-blur">
            {w.account.method === "UPI" ? <Smartphone className="size-4" /> : <Landmark className="size-4" />}
            Paid to {w.account.maskedDisplay}
          </p>
        ) : null}
      </motion.div>

      {w.testMode ? (
        <div className="rounded-2xl border border-pack-500/40 bg-pack-500/10 p-4 text-sm">
          <p className="font-semibold">Test mode: no real money moves</p>
          <p className="text-muted">Earnings, withdrawals and the &quot;paid&quot; status are simulated. Nothing is sent to your UPI ID or bank account.</p>
        </div>
      ) : null}

      <Tabs value={tab} onChange={setTab} items={[{ value: "activity", label: "Activity", count: w.entries.length }, { value: "payouts", label: "Payouts", count: w.payouts.length }]} />

      {tab === "activity" ? (
        w.entries.length === 0 ? (
          <EmptyState icon={<CircleDollarSign />} title="No earnings yet" body="Complete a leg and your earning lands here the moment the handover is confirmed." />
        ) : (
          <Stagger className="space-y-2">
            {w.entries.map((e) => {
              const credit = e.amountPaise >= 0;
              return (
                <StaggerItem key={e.id}>
                  <div className="glass flex items-center gap-3 rounded-2xl p-4">
                    <span className={cn("grid size-10 place-items-center rounded-xl", credit ? "bg-brand-500/15 text-brand-600" : "bg-rose-500/15 text-rose-600")}>
                      {credit ? <ArrowDownLeft className="size-5" /> : <ArrowUpRight className="size-5" />}
                    </span>
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-semibold">{e.memo ?? humanize(e.entryType)}</p>
                      <p className="text-xs text-muted">{formatDateTime(e.at)}</p>
                    </div>
                    <p className={cn("font-display font-bold", credit ? "text-brand-600 dark:text-brand-400" : "text-rose-600")}>
                      {credit ? "+" : "−"}
                      {formatPaise(Math.abs(e.amountPaise))}
                    </p>
                  </div>
                </StaggerItem>
              );
            })}
          </Stagger>
        )
      ) : w.payouts.length === 0 ? (
        <EmptyState icon={<Banknote />} title="No payouts yet" body="Withdraw your balance to UPI or your bank once it passes the minimum." />
      ) : (
        <Card>
          <CardContent className="divide-y divide-border p-0">
            {w.payouts.map((p) => (
              <div key={p.id} className="flex items-center justify-between p-4">
                <div>
                  <p className="font-semibold">{formatPaise(p.amountPaise)}</p>
                  <p className="text-xs text-muted">
                    Requested {formatDateTime(p.requestedAt)} {p.paidAt ? `· paid ${formatDateTime(p.paidAt)}` : ""}
                  </p>
                </div>
                <Badge tone={p.status === "PAID" ? "brand" : p.status === "FAILED" ? "danger" : "warn"} pulse={p.status === "PROCESSING" || p.status === "REQUESTED"}>
                  {humanize(p.status)}
                </Badge>
              </div>
            ))}
          </CardContent>
        </Card>
      )}

      <PayoutDialog w={w} open={payoutOpen} onOpenChange={setPayoutOpen} />
      <AccountDialog open={accountOpen} onOpenChange={setAccountOpen} />
    </div>
  );
}

function PayoutDialog({ w, open, onOpenChange }: { w: Wallet; open: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const [amount, setAmount] = useState(String(Math.floor(w.balancePaise / 100)));
  const paise = Math.round(Number(amount) * 100);
  const valid = Number.isFinite(paise) && paise >= w.minPayoutPaise && paise <= w.balancePaise;
  const req = useMutation({
    mutationFn: () => walletApi.requestPayout(paise),
    onSuccess: () => {
      void celebrate("burst");
      toast.success(w.testMode ? "Test payout recorded. No real money was sent." : `Payout on its way to ${w.account?.maskedDisplay ?? "your account"}. We'll mark it paid when the bank confirms.`);
      void qc.invalidateQueries({ queryKey: qk.wallet });
      onOpenChange(false);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Withdraw" description={`Available ${formatPaise(w.balancePaise)}`}>
      <div className="space-y-4">
        <Field label="Amount (₹)" htmlFor="amt" error={amount && !valid ? `Between ${formatPaise(w.minPayoutPaise)} and ${formatPaise(w.balancePaise)}` : null}>
          <Input id="amt" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value.replace(/[^\d.]/g, ""))} className="text-2xl font-bold" />
        </Field>
        <Button className="w-full" size="lg" disabled={!valid} loading={req.isPending} onClick={() => req.mutate()}>
          Withdraw {valid ? formatPaise(paise) : ""}
        </Button>
      </div>
    </Dialog>
  );
}

function AccountDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const qc = useQueryClient();
  const [method, setMethod] = useState<"UPI" | "BANK">("UPI");
  const [upi, setUpi] = useState("");
  const [acc, setAcc] = useState("");
  const [ifsc, setIfsc] = useState("");
  const upiOk = UPI_ID.test(upi.trim());
  const bankOk = /^\d{9,18}$/.test(acc.trim()) && IFSC.test(ifsc.trim().toUpperCase());
  const save = useMutation({
    mutationFn: () => (method === "UPI" ? walletApi.setUpi(upi.trim()) : walletApi.setBank(acc.trim(), ifsc.trim().toUpperCase())),
    onSuccess: () => {
      toast.success("Payout account saved.");
      void qc.invalidateQueries({ queryKey: qk.wallet });
      onOpenChange(false);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Payout account" description="Where your earnings go.">
      <div className="space-y-4">
        <Tabs value={method} onChange={setMethod} items={[{ value: "UPI", label: "UPI" }, { value: "BANK", label: "Bank account" }]} />
        {method === "UPI" ? (
          <Field label="UPI ID" htmlFor="upi" error={upi && !upiOk ? "Looks like name@bank" : null}>
            <Input id="upi" placeholder="yourname@okbank" value={upi} onChange={(e) => setUpi(e.target.value)} />
          </Field>
        ) : (
          <>
            <Field label="Account number" htmlFor="acc">
              <Input id="acc" inputMode="numeric" value={acc} onChange={(e) => setAcc(e.target.value.replace(/\D/g, ""))} />
            </Field>
            <Field label="IFSC" htmlFor="ifsc" error={ifsc && !IFSC.test(ifsc.toUpperCase()) ? "11 characters, like HDFC0001234" : null}>
              <Input id="ifsc" value={ifsc} onChange={(e) => setIfsc(e.target.value.toUpperCase())} maxLength={11} />
            </Field>
          </>
        )}
        <Button className="w-full" disabled={method === "UPI" ? !upiOk : !bankOk} loading={save.isPending} onClick={() => save.mutate()}>
          <Building2 className="size-4" /> Save
        </Button>
      </div>
    </Dialog>
  );
}
