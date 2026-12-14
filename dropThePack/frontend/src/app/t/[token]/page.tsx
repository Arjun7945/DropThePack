import type { Metadata } from "next";
import { Suspense } from "react";
import { Skeleton } from "@/components/ui/skeleton";
import { PublicTracking } from "@/features/tracking/public-tracking";

export const metadata: Metadata = { title: "Track your parcel", robots: { index: false } };

export default function TrackPage() {
  return (
    <Suspense
      fallback={
        <div className="mx-auto max-w-2xl space-y-4 px-4 py-8">
          <Skeleton className="h-8 w-40" />
          <Skeleton className="h-40 rounded-3xl" />
          <Skeleton className="h-72 rounded-3xl" />
        </div>
      }
    >
      <PublicTracking />
    </Suspense>
  );
}
