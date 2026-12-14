"use client";

import { useQuery } from "@tanstack/react-query";
import { useParams } from "next/navigation";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { adminApi } from "@/lib/api/endpoints/admin";
import { formatDateTime, formatPaise, humanize } from "@/lib/format";
import { ShipmentDetailView } from "@/features/shipments/shipment-detail";
import { StaffGate } from "./admin-console";

export function AdminShipmentView() {
  return (
    <StaffGate>
      <ShipmentDetailView admin extra={<Extras />} />
    </StaffGate>
  );
}

function Extras() {
  const { id } = useParams<{ id: string }>();
  const incidents = useQuery({ queryKey: ["admin", "shipment-incidents", id], queryFn: () => adminApi.shipmentIncidents(id) });
  const payments = useQuery({ queryKey: ["admin", "payments", id], queryFn: () => adminApi.payments(id) });
  return (
    <>
      <Card>
        <CardHeader>
          <CardTitle>Payments</CardTitle>
        </CardHeader>
        <CardContent className="space-y-2 text-sm">
          {(payments.data ?? []).length === 0 ? <p className="text-muted">No payments.</p> : null}
          {payments.data?.map((p) => (
            <div key={p.id} className="flex items-center justify-between rounded-xl bg-foreground/5 p-3">
              <span>
                {humanize(p.kind)} · {formatDateTime(p.createdAt)}
              </span>
              <span className="flex items-center gap-2">
                <b>{formatPaise(p.amountPaise)}</b>
                {p.refundedPaise ? <span className="text-xs text-muted">refunded {formatPaise(p.refundedPaise)}</span> : null}
                <Badge tone={p.status === "CAPTURED" ? "brand" : "neutral"}>{humanize(p.status)}</Badge>
              </span>
            </div>
          ))}
        </CardContent>
      </Card>
      <Card>
        <CardHeader>
          <CardTitle>Incidents</CardTitle>
        </CardHeader>
        <CardContent className="space-y-2 text-sm">
          {(incidents.data ?? []).length === 0 ? <p className="text-muted">No incidents.</p> : null}
          {incidents.data?.map((i) => (
            <div key={i.id} className="rounded-xl border border-border p-3">
              <div className="flex items-center justify-between">
                <b>{humanize(i.type)}</b>
                <Badge tone={i.status === "RESOLVED" ? "brand" : "danger"}>{humanize(i.status)}</Badge>
              </div>
              <p className="mt-1 text-muted">{i.description}</p>
              {i.resolution ? <p className="mt-1 text-xs">Resolution: {i.resolution}</p> : null}
            </div>
          ))}
        </CardContent>
      </Card>
    </>
  );
}
