import type { Metadata } from "next";
import { JourneysView } from "@/features/partner/journeys";

export const metadata: Metadata = { title: "My trips" };

export default function JourneysPage() {
  return <JourneysView />;
}
