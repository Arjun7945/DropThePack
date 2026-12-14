import type { Metadata } from "next";
import { KycView } from "@/features/account/kyc-view";

export const metadata: Metadata = { title: "Verify identity" };

export default function Page() {
  return <KycView />;
}
