import type { Metadata } from "next";
import { OpenBoard } from "@/features/partner/open-board";

export const metadata: Metadata = { title: "Open board" };

export default function BoardPage() {
  return <OpenBoard />;
}
