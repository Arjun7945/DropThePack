import type { Metadata } from "next";
import { PartnerHub } from "@/features/partner/partner-hub";

export const metadata: Metadata = { title: "Deliver" };

export default function DeliverPage() {
  return <PartnerHub />;
}
