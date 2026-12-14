import type { Metadata } from "next";
import { MyLegs } from "@/features/partner/my-legs";

export const metadata: Metadata = { title: "My legs" };

export default function MyLegsPage() {
  return <MyLegs />;
}
