"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { toast } from "sonner";
import { celebrate } from "@/components/motion/celebrate";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Field, Select, Textarea } from "@/components/ui/input";
import { PhotoPicker, type UploadedPhoto } from "@/components/ui/photo-picker";
import { Skeleton } from "@/components/ui/skeleton";
import { StarInput } from "@/components/ui/stars";
import { shipmentsApi } from "@/lib/api/endpoints/shipments";
import { supportApi } from "@/lib/api/endpoints/misc";
import { ApiError } from "@/lib/api/http";
import type { IncidentType, Leg, ShipmentDetail } from "@/lib/api/types";
import { formatPaise } from "@/lib/format";
import { pay, PaymentCancelled } from "@/lib/payments/checkout";
import { INCIDENT_TYPES } from "./catalog";
import { MoneyRows } from "./parts";

function useRefreshShipment(id: string) {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: ["shipment", id] });
    void qc.invalidateQueries({ queryKey: ["shipments"] });
  };
}

export function PayButton({ shipment, kind = "DELIVERY", label, className }: { shipment: ShipmentDetail; kind?: "DELIVERY" | "RETURN_FEE"; label?: string; className?: string }) {
  const refresh = useRefreshShipment(shipment.id);
  const m = useMutation({
    mutationFn: () => pay(shipment.id, kind),
    onSuccess: (r) => {
      if (r.status === "CAPTURED") {
        void celebrate("burst");
        toast.success(kind === "DELIVERY" ? "Paid! Your relay is on." : "Return booked. It's heading home.");
      } else toast.info(`Payment ${r.status.toLowerCase()}. We'll update you.`);
      refresh();
    },
    onError: (e) => (e instanceof PaymentCancelled ? toast.message(e.message) : toast.error(ApiError.from(e).message)),
  });
  return (
    <Button variant="pack" className={className} loading={m.isPending} onClick={() => m.mutate()}>
      {label ?? `Pay ${shipment.price ? formatPaise(shipment.price.totalPaise) : ""}`}
    </Button>
  );
}

export function CancelDialog({ shipment, open, onOpenChange }: { shipment: ShipmentDetail; open: boolean; onOpenChange: (o: boolean) => void }) {
  const [reason, setReason] = useState("");
  const refresh = useRefreshShipment(shipment.id);
  const m = useMutation({
    mutationFn: () => shipmentsApi.cancel(shipment.id, reason.trim() || undefined),
    onSuccess: (r) => {
      toast.success("Shipment cancelled", {
        description: r.refundDue ? `A refund is on its way${r.cancellationFeePaise ? ` (minus ${formatPaise(r.cancellationFeePaise)} fee)` : ""}.` : undefined,
      });
      onOpenChange(false);
      refresh();
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Cancel this parcel?" description="Partners who accepted are released. A fee applies once the relay is active.">
      <Field label="Reason (optional)">
        <Textarea value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500} />
      </Field>
      <div className="mt-5 flex gap-3">
        <Button variant="secondary" className="flex-1" onClick={() => onOpenChange(false)}>
          Keep it
        </Button>
        <Button variant="danger" className="flex-1" loading={m.isPending} onClick={() => m.mutate()}>
          Cancel parcel
        </Button>
      </div>
    </Dialog>
  );
}

export function ChangePartnerDialog({ shipment, leg, onOpenChange }: { shipment: ShipmentDetail; leg: Leg | null; onOpenChange: (o: boolean) => void }) {
  const [reason, setReason] = useState("");
  const qc = useQueryClient();
  const m = useMutation({
    mutationFn: () => shipmentsApi.changePartner(shipment.id, leg!.segmentId, reason.trim() || undefined),
    onSuccess: (s) => {
      qc.setQueryData(["shipment", shipment.id], s);
      toast.success("Partner released. The leg is back on the open board.");
      onOpenChange(false);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={leg !== null} onOpenChange={onOpenChange} title="Choose another partner?" description={`${leg?.partner?.fullName ?? "This partner"} is released without penalty and the leg reopens.`}>
      <Field label="Reason (optional)">
        <Textarea value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500} />
      </Field>
      <Button className="mt-5 w-full" variant="danger" loading={m.isPending} onClick={() => m.mutate()}>
        Release partner
      </Button>
    </Dialog>
  );
}

export function ReturnDialog({ shipment, open, onOpenChange }: { shipment: ShipmentDetail; open: boolean; onOpenChange: (o: boolean) => void }) {
  const q = useQuery({ queryKey: ["return-quote", shipment.id], queryFn: () => shipmentsApi.returnQuote(shipment.id), enabled: open });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Send it back to you" description="The parcel is relayed back to the pickup point the same safe way.">
      {q.isPending ? (
        <Skeleton className="h-28" />
      ) : q.isError ? (
        <p className="text-sm text-rose-500">{ApiError.from(q.error).message}</p>
      ) : (
        <div className="space-y-5">
          <p className="text-sm text-muted">
            {q.data.fromLabel} → {q.data.toLabel}
          </p>
          <MoneyRows rows={[["Return charge", q.data.deliveryChargePaise], ["Platform fee", q.data.platformFeePaise]]} total={["Total", q.data.totalPaise]} />
          <PayButton shipment={shipment} kind="RETURN_FEE" label={`Pay ${formatPaise(q.data.totalPaise)} and return`} className="w-full" />
        </div>
      )}
    </Dialog>
  );
}

export function RateDialog({ shipmentId, open, onOpenChange }: { shipmentId: string; open: boolean; onOpenChange: (o: boolean) => void }) {
  const q = useQuery({ queryKey: ["rateable", shipmentId], queryFn: () => shipmentsApi.rateable(shipmentId), enabled: open });
  const qc = useQueryClient();
  const [stars, setStars] = useState<Record<string, number>>({});
  const [comment, setComment] = useState<Record<string, string>>({});
  const m = useMutation({
    mutationFn: async (partnerId: string) =>
      shipmentsApi.rate({ shipmentId, rateeId: partnerId, stars: stars[partnerId] ?? 5, comment: comment[partnerId]?.trim() || undefined }),
    onSuccess: () => {
      toast.success("Thanks for rating!");
      void qc.invalidateQueries({ queryKey: ["rateable", shipmentId] });
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Rate your partners" description="Ratings shape who gets picked next time.">
      {q.isPending ? (
        <Skeleton className="h-28" />
      ) : (
        <div className="space-y-4">
          {(q.data ?? []).map((r) => (
            <div key={r.partnerId} className="rounded-2xl border border-border p-4">
              <p className="font-semibold">{r.name ?? "Partner"}</p>
              <p className="text-xs text-muted">{r.context}</p>
              {r.alreadyRated ? (
                <p className="mt-2 text-sm font-medium text-brand-600">Rated ✓</p>
              ) : (
                <div className="mt-3 space-y-3">
                  <StarInput value={stars[r.partnerId] ?? 0} onChange={(v) => setStars({ ...stars, [r.partnerId]: v })} />
                  <Textarea placeholder="Anything to add? (optional)" value={comment[r.partnerId] ?? ""} onChange={(e) => setComment({ ...comment, [r.partnerId]: e.target.value })} className="min-h-16" />
                  <Button size="sm" disabled={!stars[r.partnerId]} loading={m.isPending && m.variables === r.partnerId} onClick={() => m.mutate(r.partnerId)}>
                    Submit rating
                  </Button>
                </div>
              )}
            </div>
          ))}
          {q.data?.length === 0 ? <p className="text-sm text-muted">No one to rate yet.</p> : null}
        </div>
      )}
    </Dialog>
  );
}

export function ReportDialog({ shipmentId, handoverId, open, onOpenChange }: { shipmentId: string; handoverId?: string; open: boolean; onOpenChange: (o: boolean) => void }) {
  const [type, setType] = useState<IncidentType>("DAMAGE");
  const [text, setText] = useState("");
  const [photos, setPhotos] = useState<UploadedPhoto[]>([]);
  const m = useMutation({
    mutationFn: () => supportApi.report({ shipmentId, handoverId, type, description: text.trim(), photoMediaIds: photos.map((p) => p.mediaId) }),
    onSuccess: () => {
      toast.success("Reported. Our support team is on it.");
      onOpenChange(false);
      setText("");
      setPhotos([]);
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Report a problem" description="Support sees the full chain of custody for this parcel.">
      <div className="space-y-4">
        <Field label="What happened">
          <Select value={type} onChange={(e) => setType(e.target.value as IncidentType)}>
            {INCIDENT_TYPES.map((t) => (
              <option key={t.value} value={t.value}>
                {t.label}
              </option>
            ))}
          </Select>
        </Field>
        <Field label="Details">
          <Textarea value={text} onChange={(e) => setText(e.target.value)} maxLength={1000} placeholder="Tell us what you saw" />
        </Field>
        <PhotoPicker purpose="INCIDENT" photos={photos} onChange={setPhotos} max={5} />
        <Button className="w-full" disabled={text.trim().length < 5} loading={m.isPending} onClick={() => m.mutate()}>
          Send report
        </Button>
      </div>
    </Dialog>
  );
}
