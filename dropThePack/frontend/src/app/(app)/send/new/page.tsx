import type { Metadata } from "next";
import { CreateWizard } from "@/features/shipments/create-wizard";

export const metadata: Metadata = { title: "Send a parcel" };

export default function NewShipmentPage() {
  return <CreateWizard />;
}
