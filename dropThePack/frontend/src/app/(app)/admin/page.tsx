import type { Metadata } from "next";
import { AdminConsole } from "@/features/admin/admin-console";

export const metadata: Metadata = { title: "Operations" };

export default function Page() {
  return <AdminConsole />;
}
