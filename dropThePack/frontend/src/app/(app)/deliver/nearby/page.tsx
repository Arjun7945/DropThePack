import type { Metadata } from "next";
import { NearbyFeed } from "@/features/partner/nearby";

export const metadata: Metadata = { title: "Near me" };

export default function NearbyPage() {
  return <NearbyFeed />;
}
