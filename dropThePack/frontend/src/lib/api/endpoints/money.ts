import { http } from "../http";
import type { Checkout, Payout, PayoutAccount, Wallet } from "../types";

export const paymentsApi = {
  checkout: (shipmentId: string, kind: "DELIVERY" | "RETURN_FEE") =>
    http.post<Checkout>("/api/v1/payments/checkout", { shipmentId, kind }),
  verify: (paymentId: string, providerPaymentId: string, signature: string) =>
    http.post<{ id: string; status: string }>("/api/v1/payments/verify", { paymentId, providerPaymentId, signature }),
};

export const walletApi = {
  wallet: () => http.get<Wallet>("/api/v1/partner/wallet"),
  setUpi: (upiId: string) => http.put<PayoutAccount>("/api/v1/partner/payout-account", { method: "UPI", upiId }),
  setBank: (accountNumber: string, ifsc: string) =>
    http.put<PayoutAccount>("/api/v1/partner/payout-account", { method: "BANK", accountNumber, ifsc }),
  requestPayout: (amountPaise: number) => http.post<Payout>("/api/v1/partner/payouts", { amountPaise }),
};
