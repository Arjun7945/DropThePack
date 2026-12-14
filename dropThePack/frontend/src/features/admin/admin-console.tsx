"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertOctagon, BadgeCheck, Ban, CheckCircle2, ClipboardList, FileWarning, Hourglass, IdCard, Search, ShieldCheck, Truck, Wallet, XCircle } from "lucide-react";
import { motion } from "motion/react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import { NumberTicker } from "@/components/motion/number-ticker";
import { Stagger, StaggerItem } from "@/components/motion/reveal";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input, Select } from "@/components/ui/input";
import { CardSkeleton, Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { StatusBadge } from "@/components/ui/status";
import { Tabs } from "@/components/ui/tabs";
import { adminApi } from "@/lib/api/endpoints/admin";
import { ApiError } from "@/lib/api/http";
import type { ShipmentStatus } from "@/lib/api/types";
import { formatDateTime, formatPaise, humanize } from "@/lib/format";
import { cn } from "@/lib/utils";
import { vehicleEmoji } from "@/features/shipments/catalog";
import { roles, useMe } from "@/hooks/use-me";
import { StatusChart } from "./status-chart";

type Queue = "kyc" | "partners" | "cancellations" | "incidents" | "payouts";

export function StaffGate({ children }: { children: React.ReactNode }) {
  const me = useMe();
  if (me.isPending) return <CardSkeleton rows={4} />;
  if (!roles.isStaff(me.data)) return <EmptyState icon={<ShieldCheck />} title="Staff only" body="This area is for the Drop the Pack operations team." />;
  return <>{children}</>;
}

export function AdminConsole() {
  return (
    <StaffGate>
      <Console />
    </StaffGate>
  );
}

function Console() {
  const [queue, setQueue] = useState<Queue>("kyc");
  const stats = useQuery({ queryKey: ["admin", "stats"], queryFn: adminApi.stats, refetchInterval: 30_000 });
  const s = stats.data;
  return (
    <div className="space-y-8">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="font-display text-3xl font-bold tracking-tight">Operations</h1>
          <p className="text-muted">Live view of every parcel, partner and problem.</p>
        </div>
        <CodeLookup />
      </div>

      <Stagger className="grid gap-4 sm:grid-cols-3 lg:grid-cols-6">
        {[
          ["Delivered today", s?.deliveredToday, CheckCircle2, "from-brand-400 to-brand-600"],
          ["Need a partner", s?.needsReplacement, Truck, "from-pack-300 to-pack-500"],
          ["Open incidents", s?.openIncidents, AlertOctagon, "from-rose-400 to-red-600"],
          ["Cancellations to review", s?.pendingCancellationReviews, Ban, "from-amber-400 to-orange-500"],
          ["KYC to review", s?.pendingKyc, IdCard, "from-sky-400 to-indigo-500"],
          ["Partners to approve", s?.pendingPartners, Hourglass, "from-fuchsia-400 to-violet-500"],
        ].map(([label, value, Icon, tone]) => {
          const I = Icon as typeof CheckCircle2;
          return (
            <StaggerItem key={String(label)}>
              <div className="glass h-full rounded-3xl p-4">
                <span className={cn("grid size-9 place-items-center rounded-xl bg-gradient-to-br text-white", String(tone))}>
                  <I className="size-4" />
                </span>
                <p className="mt-3 font-display text-3xl font-bold">{value == null ? <Skeleton className="h-8 w-10" /> : <NumberTicker value={Number(value)} />}</p>
                <p className="text-xs text-muted">{String(label)}</p>
              </div>
            </StaggerItem>
          );
        })}
      </Stagger>

      <div className="grid gap-6 lg:grid-cols-[1fr_1.4fr]">
        <Card>
          <CardHeader className="flex-row items-center justify-between">
            <CardTitle>Shipments by status</CardTitle>
            <Link href="/admin/shipments" className="text-sm font-medium text-brand-600">
              All shipments
            </Link>
          </CardHeader>
          <CardContent>{s ? <StatusChart data={s.shipmentsByStatus} /> : stats.isError ? <ErrorState error={stats.error} /> : <Skeleton className="h-48" />}</CardContent>
        </Card>
        <Card>
          <CardHeader>
            <CardTitle>Review queues</CardTitle>
          </CardHeader>
          <CardContent className="space-y-4">
            <Tabs
              size="sm"
              value={queue}
              onChange={setQueue}
              items={[
                { value: "kyc", label: "KYC", count: s?.pendingKyc },
                { value: "partners", label: "Partners", count: s?.pendingPartners },
                { value: "cancellations", label: "Cancellations", count: s?.pendingCancellationReviews },
                { value: "incidents", label: "Incidents", count: s?.openIncidents },
                { value: "payouts", label: "Payouts" },
              ]}
            />
            <motion.div key={queue} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }}>
              {queue === "kyc" ? <KycQueue /> : queue === "partners" ? <PartnerQueue /> : queue === "cancellations" ? <CancellationQueue /> : queue === "incidents" ? <IncidentQueue /> : <PayoutQueue />}
            </motion.div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}

function CodeLookup() {
  const router = useRouter();
  const [code, setCode] = useState("");
  const find = useMutation({
    mutationFn: () => adminApi.byCode(code),
    onSuccess: (s) => router.push(`/admin/shipments/${s.id}`),
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <form
      className="flex gap-2"
      onSubmit={(e) => {
        e.preventDefault();
        if (code.trim()) find.mutate();
      }}
    >
      <Input placeholder="Parcel code, e.g. DTP-7K2Q9" value={code} onChange={(e) => setCode(e.target.value)} className="w-64" />
      <Button type="submit" variant="secondary" loading={find.isPending}>
        <Search className="size-4" /> Find
      </Button>
    </form>
  );
}

function useDecision<T>(fn: (v: T) => Promise<unknown>, keys: string[][]) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      toast.success("Done.");
      for (const k of keys) void qc.invalidateQueries({ queryKey: k });
      void qc.invalidateQueries({ queryKey: ["admin", "stats"] });
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
}

function QueueList<T>({ q, empty, render }: { q: { isPending: boolean; isError: boolean; error: unknown; data?: T[]; refetch: () => unknown }; empty: string; render: (t: T) => React.ReactNode }) {
  if (q.isPending) return <CardSkeleton rows={2} />;
  if (q.isError) return <ErrorState error={q.error} onRetry={() => void q.refetch()} />;
  if (!q.data?.length) return <EmptyState icon={<ClipboardList />} title="All clear" body={empty} className="py-8" />;
  return <ul className="space-y-2">{q.data.map(render)}</ul>;
}

function Row({ children }: { children: React.ReactNode }) {
  return <li className="flex flex-wrap items-center gap-3 rounded-2xl border border-border p-3">{children}</li>;
}

function KycQueue() {
  const q = useQuery({ queryKey: ["admin", "kyc"], queryFn: adminApi.pendingKyc });
  const decide = useDecision((v: { id: string; approve: boolean; name?: string }) => adminApi.decideKyc(v.id, v.approve, v.approve ? undefined : "Document unclear", v.name), [["admin", "kyc"]]);
  return (
    <QueueList
      q={q}
      empty="No documents waiting."
      render={(k) => (
        <Row key={k.kycId}>
          {k.documentUrl ? (
            <a href={k.documentUrl} target="_blank" rel="noreferrer" className="block size-14 overflow-hidden rounded-xl bg-foreground/5">
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={k.documentUrl} alt="Document" className="size-full object-cover" />
            </a>
          ) : null}
          <div className="min-w-0 flex-1">
            <p className="font-semibold">{k.fullName ?? "Unnamed"}</p>
            <p className="text-xs text-muted">
              {humanize(k.docType)} · {formatDateTime(k.submittedAt)}
            </p>
          </div>
          <Button size="sm" onClick={() => decide.mutate({ id: k.kycId, approve: true, name: k.fullName ?? undefined })}>
            <BadgeCheck className="size-4" /> Approve
          </Button>
          <Button size="sm" variant="ghost" onClick={() => decide.mutate({ id: k.kycId, approve: false })}>
            <XCircle className="size-4" /> Reject
          </Button>
        </Row>
      )}
    />
  );
}

function PartnerQueue() {
  const [status, setStatus] = useState("PENDING");
  const q = useQuery({ queryKey: ["admin", "partners", status], queryFn: () => adminApi.partners(status) });
  const decide = useDecision((v: { id: string; action: "APPROVE" | "SUSPEND" | "REJECT" }) => adminApi.decidePartner(v.id, v.action), [["admin", "partners"]]);
  const verify = useDecision((id: string) => adminApi.verifyVehicle(id), [["admin", "partners"]]);
  return (
    <div className="space-y-3">
      <Select value={status} onChange={(e) => setStatus(e.target.value)} className="w-48">
        {["PENDING", "APPROVED", "SUSPENDED", "REJECTED"].map((s) => (
          <option key={s} value={s}>
            {humanize(s)}
          </option>
        ))}
      </Select>
      <QueueList
        q={q}
        empty="No partners here."
        render={(p) => (
          <Row key={p.partnerId}>
            <div className="min-w-0 flex-1">
              <p className="font-semibold">{p.fullName ?? "Unnamed"}</p>
              <p className="text-xs text-muted">
                KYC {humanize(p.kycStatus)} · {humanize(p.defaultMode)}
              </p>
              <div className="mt-1 flex flex-wrap gap-1.5">
                {p.vehicles.map((v) => (
                  <button
                    key={v.id}
                    type="button"
                    disabled={v.verified}
                    onClick={() => verify.mutate(v.id)}
                    className={cn("rounded-full border px-2 py-0.5 text-xs", v.verified ? "border-brand-500/50 text-brand-600" : "border-border hover:border-brand-500")}
                    title={v.verified ? "Verified" : "Click to verify"}
                  >
                    {vehicleEmoji(v.type)} {v.regNumber || v.type} {v.verified ? "✓" : "· verify"}
                  </button>
                ))}
              </div>
            </div>
            {p.approvalStatus !== "APPROVED" ? (
              <Button size="sm" onClick={() => decide.mutate({ id: p.partnerId, action: "APPROVE" })}>
                Approve
              </Button>
            ) : (
              <Button size="sm" variant="outline" onClick={() => decide.mutate({ id: p.partnerId, action: "SUSPEND" })}>
                Suspend
              </Button>
            )}
            {p.approvalStatus === "PENDING" ? (
              <Button size="sm" variant="ghost" onClick={() => decide.mutate({ id: p.partnerId, action: "REJECT" })}>
                Reject
              </Button>
            ) : null}
          </Row>
        )}
      />
    </div>
  );
}

function CancellationQueue() {
  const q = useQuery({ queryKey: ["admin", "cancellations"], queryFn: () => adminApi.cancellations("PENDING_REVIEW") });
  const review = useDecision((v: { id: string; ok: boolean }) => adminApi.reviewCancellation(v.id, v.ok), [["admin", "cancellations"]]);
  return (
    <QueueList
      q={q}
      empty="No emergency cancellations to review."
      render={(c) => (
        <Row key={c.id}>
          <div className="min-w-0 flex-1">
            <p className="font-semibold">
              <Link href={`/admin/shipments/${c.shipmentId}`} className="hover:underline">
                #{c.publicCode}
              </Link>{" "}
              · {humanize(c.reasonCode ?? c.kind)}
            </p>
            <p className="text-xs text-muted">
              {c.reasonText ?? "No details"} · {c.custodyHeld ? "had the parcel" : "before pickup"} · {formatDateTime(c.createdAt)}
            </p>
          </div>
          <Button size="sm" onClick={() => review.mutate({ id: c.id, ok: true })}>
            Genuine emergency
          </Button>
          <Button size="sm" variant="ghost" onClick={() => review.mutate({ id: c.id, ok: false })}>
            Apply penalty
          </Button>
        </Row>
      )}
    />
  );
}

function IncidentQueue() {
  const [status, setStatus] = useState("OPEN");
  const q = useQuery({ queryKey: ["admin", "incidents", status], queryFn: () => adminApi.incidents(status) });
  const update = useDecision((v: { id: string; status: string }) => adminApi.updateIncident(v.id, v.status, v.status === "RESOLVED" ? "Resolved by support" : undefined), [["admin", "incidents"]]);
  return (
    <div className="space-y-3">
      <Select value={status} onChange={(e) => setStatus(e.target.value)} className="w-48">
        {["OPEN", "INVESTIGATING", "RESOLVED", "REJECTED"].map((s) => (
          <option key={s} value={s}>
            {humanize(s)}
          </option>
        ))}
      </Select>
      <QueueList
        q={q}
        empty="No incidents."
        render={(i) => (
          <Row key={i.id}>
            <FileWarning className="size-5 text-rose-500" />
            <div className="min-w-0 flex-1">
              <p className="font-semibold">
                {humanize(i.type)} <span className="text-xs font-normal text-muted">by {humanize(i.reporterRole ?? "user")}</span>
              </p>
              <p className="line-clamp-2 text-xs text-muted">{i.description}</p>
              <Link href={`/admin/shipments/${i.shipmentId}`} className="text-xs font-medium text-brand-600">
                Open shipment
              </Link>
            </div>
            {i.status === "OPEN" ? (
              <Button size="sm" variant="outline" onClick={() => update.mutate({ id: i.id, status: "INVESTIGATING" })}>
                Investigate
              </Button>
            ) : null}
            {i.status === "OPEN" || i.status === "INVESTIGATING" ? (
              <Button size="sm" onClick={() => update.mutate({ id: i.id, status: "RESOLVED" })}>
                Resolve
              </Button>
            ) : null}
          </Row>
        )}
      />
    </div>
  );
}

function PayoutQueue() {
  const [status, setStatus] = useState("PROCESSING");
  const q = useQuery({ queryKey: ["admin", "payouts", status], queryFn: () => adminApi.payouts(status) });
  return (
    <div className="space-y-3">
      <Select value={status} onChange={(e) => setStatus(e.target.value)} className="w-48">
        {["REQUESTED", "PROCESSING", "PAID", "FAILED"].map((s) => (
          <option key={s} value={s}>
            {humanize(s)}
          </option>
        ))}
      </Select>
      <QueueList
        q={q}
        empty="No payouts in this state."
        render={(p) => (
          <Row key={p.id}>
            <Wallet className="size-5 text-brand-500" />
            <div className="flex-1">
              <p className="font-semibold">{formatPaise(p.amountPaise)}</p>
              <p className="text-xs text-muted">{formatDateTime(p.requestedAt)}</p>
            </div>
            <Badge tone={p.status === "PAID" ? "brand" : p.status === "FAILED" ? "danger" : "warn"}>{humanize(p.status)}</Badge>
          </Row>
        )}
      />
    </div>
  );
}

const FILTERS: (ShipmentStatus | "")[] = ["", "MATCHING", "AWAITING_PAYMENT", "ACTIVE", "DELIVERED", "CANCELLED"];

export function AdminShipments() {
  return (
    <StaffGate>
      <ShipmentsTable />
    </StaffGate>
  );
}

function ShipmentsTable() {
  const [status, setStatus] = useState<string>("");
  const [stuck, setStuck] = useState(false);
  const [page, setPage] = useState(0);
  const q = useQuery({ queryKey: ["admin", "shipments", status, stuck, page], queryFn: () => adminApi.shipments({ status: status || undefined, stuck, page }) });
  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <Link href="/admin" className="text-sm text-muted hover:text-foreground">
            ← Operations
          </Link>
          <h1 className="font-display text-3xl font-bold tracking-tight">All shipments</h1>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Select
            value={status}
            onChange={(e) => {
              setStatus(e.target.value);
              setPage(0);
            }}
            className="w-48"
          >
            {FILTERS.map((s) => (
              <option key={s} value={s}>
                {s ? humanize(s) : "Any status"}
              </option>
            ))}
          </Select>
          <Button variant={stuck ? "pack" : "secondary"} onClick={() => setStuck((v) => !v)}>
            <AlertOctagon className="size-4" /> Needs attention
          </Button>
        </div>
      </div>
      {q.isPending ? (
        <CardSkeleton rows={6} />
      ) : q.isError ? (
        <ErrorState error={q.error} onRetry={() => void q.refetch()} />
      ) : q.data.items.length === 0 ? (
        <EmptyState icon={<ClipboardList />} title="No shipments match" />
      ) : (
        <Card className="overflow-hidden p-0">
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="bg-foreground/[0.03] text-left text-xs uppercase tracking-wider text-muted">
                <tr>
                  <th className="p-3">Code</th>
                  <th className="p-3">Route</th>
                  <th className="p-3">Status</th>
                  <th className="p-3 text-right">Total</th>
                  <th className="p-3">Created</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {q.data.items.map((s) => (
                  <tr key={s.id} className="transition hover:bg-foreground/[0.03]">
                    <td className="p-3 font-mono font-semibold">
                      <Link href={`/admin/shipments/${s.id}`} className="hover:text-brand-600">
                        {s.publicCode}
                      </Link>
                      {s.needsReplacement ? <Badge tone="warn" className="ml-2">needs partner</Badge> : null}
                    </td>
                    <td className="max-w-xs truncate p-3">
                      {s.pickupLabel} → {s.dropLabel}
                    </td>
                    <td className="p-3">
                      <StatusBadge status={s.status} />
                    </td>
                    <td className="p-3 text-right tabular-nums">{formatPaise(s.totalPaise)}</td>
                    <td className="p-3 text-muted">{formatDateTime(s.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="flex items-center justify-between border-t border-border p-3 text-sm">
            <span className="text-muted">
              {q.data.total} shipments · page {page + 1}
            </span>
            <div className="flex gap-2">
              <Button size="sm" variant="ghost" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
                Previous
              </Button>
              <Button size="sm" variant="ghost" disabled={(page + 1) * q.data.size >= q.data.total} onClick={() => setPage((p) => p + 1)}>
                Next
              </Button>
            </div>
          </div>
        </Card>
      )}
    </div>
  );
}
