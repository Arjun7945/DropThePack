import type { Metadata } from "next";
import { ShipmentsList } from "@/features/shipments/shipments-list";

export const metadata: Metadata = { title: "Your parcels" };

export default function SendPage() {
  return <ShipmentsList />;
}
