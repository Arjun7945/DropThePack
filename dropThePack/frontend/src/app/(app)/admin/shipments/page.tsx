import type { Metadata } from "next";
import { AdminShipments } from "@/features/admin/admin-console";

export const metadata: Metadata = { title: "All shipments" };

export default function Page() {
  return <AdminShipments />;
}
