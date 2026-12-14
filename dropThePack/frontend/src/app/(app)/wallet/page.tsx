import type { Metadata } from "next";
import { WalletView } from "@/features/wallet/wallet-view";

export const metadata: Metadata = { title: "Wallet" };

export default function Page() {
  return <WalletView />;
}
