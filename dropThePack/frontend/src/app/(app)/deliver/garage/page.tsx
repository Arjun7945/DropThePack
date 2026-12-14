import type { Metadata } from "next";
import { GarageView } from "@/features/partner/garage";

export const metadata: Metadata = { title: "Garage" };

export default function GaragePage() {
  return <GarageView />;
}
