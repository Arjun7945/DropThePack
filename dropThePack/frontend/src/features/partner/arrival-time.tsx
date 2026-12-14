"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Clock } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Field, Input } from "@/components/ui/input";
import { partnerApi } from "@/lib/api/endpoints/partner";
import { ApiError } from "@/lib/api/http";
import type { PartnerLeg } from "@/lib/api/types";
import { formatDateTime, toLocalInput } from "@/lib/format";
import { qk } from "@/hooks/use-me";

const CHANGEABLE = new Set(["RESERVED", "CONFIRMED", "IN_CUSTODY"]);

/** Our arrival time next to the partner's own, which they can correct when plans or traffic change. */
export function ArrivalTimeCard({ leg }: { leg: PartnerLeg }) {
  const qc = useQueryClient();
  const [value, setValue] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: () => partnerApi.setExpectedArrival(leg.segmentId, new Date(value!).toISOString()),
    onSuccess: (updated) => {
      qc.setQueryData(qk.myLeg(leg.segmentId), updated);
      setValue(null);
      toast.success("Arrival time updated. Everyone waiting for the parcel sees it.");
    },
    onError: (e) => toast.error(ApiError.from(e).message),
  });
  if (!CHANGEABLE.has(leg.status)) return null;
  const mine = leg.partnerArrivalAt ?? leg.expectedEndAt ?? leg.plannedEndAt;
  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2">
          <Clock className="size-5 text-brand-500" /> Arrival at {leg.endLabel ?? "the drop point"}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3 text-sm">
        <div className="flex justify-between gap-3">
          <span className="text-muted">Our estimate</span>
          <b>{formatDateTime(leg.expectedEndAt)}</b>
        </div>
        <div className="flex justify-between gap-3">
          <span className="text-muted">Your time</span>
          <b>{leg.partnerArrivalAt ? formatDateTime(leg.partnerArrivalAt) : "Not given"}</b>
        </div>
        {value == null ? (
          <Button variant="outline" size="sm" className="w-full" onClick={() => setValue(mine ? toLocalInput(new Date(mine)) : "")}>
            Change my time
          </Button>
        ) : (
          <div className="space-y-3">
            <Field label="When will you get there?" htmlFor="arrive">
              <Input id="arrive" type="datetime-local" value={value} onChange={(e) => setValue(e.target.value)} />
            </Field>
            <div className="flex gap-2">
              <Button size="sm" className="flex-1" disabled={!value} loading={save.isPending} onClick={() => save.mutate()}>
                Save
              </Button>
              <Button size="sm" variant="ghost" onClick={() => setValue(null)}>
                Cancel
              </Button>
            </div>
          </div>
        )}
      </CardContent>
    </Card>
  );
}
