"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Gauge, Warehouse } from "lucide-react";
import { toast } from "sonner";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { CapacityInput } from "@/lib/api/types";
import { qk } from "@/hooks/use-me";
import { CapacityForm } from "./capacity-form";
import { PartnerGate } from "./partner-gate";
import { VehicleList } from "./vehicles";

export function GarageView() {
  const qc = useQueryClient();
  const save = useMutation({
    mutationFn: (input: CapacityInput) => partnerApi.updateCapacity(input),
    onSuccess: (me) => {
      qc.setQueryData(qk.partnerMe, me);
      toast.success("Capacity saved. The board now knows what fits.");
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  return (
    <PartnerGate vehicleOptional>
      {(me) => (
        <div className="space-y-6">
          <div>
            <h1 className="font-display text-3xl font-bold tracking-tight">Garage</h1>
            <p className="text-muted">Your vehicles and how much you can carry.</p>
          </div>
          <div className="grid gap-6 lg:grid-cols-2">
            <Card>
              <CardHeader className="flex-col gap-1">
                <CardTitle className="flex items-center gap-2">
                  <Warehouse className="size-5 text-brand-500" /> Vehicles
                </CardTitle>
                <CardDescription>Each vehicle is checked before you can use it on a leg.</CardDescription>
              </CardHeader>
              <CardContent>
                <VehicleList vehicles={me.vehicles} />
              </CardContent>
            </Card>
            <Card>
              <CardHeader className="flex-col gap-1">
                <CardTitle className="flex items-center gap-2">
                  <Gauge className="size-5 text-pack-500" /> Capacity
                </CardTitle>
                <CardDescription>The open board marks parcels that fit these limits.</CardDescription>
              </CardHeader>
              <CardContent>
                <CapacityForm initial={me.profile} handlingLimits={me.handlingLimits} submitLabel="Save capacity" busy={save.isPending} onSubmit={(i) => save.mutate(i)} />
              </CardContent>
            </Card>
          </div>
        </div>
      )}
    </PartnerGate>
  );
}
