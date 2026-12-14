import { paymentsApi } from "@/lib/api/endpoints/money";
import { ApiError } from "@/lib/api/http";

export class PaymentCancelled extends Error {}

declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => { open(): void; on(event: string, cb: (r: unknown) => void): void };
  }
}

function loadRazorpay(): Promise<void> {
  if (window.Razorpay) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "https://checkout.razorpay.com/v1/checkout.js";
    script.async = true;
    script.onload = () => resolve();
    script.onerror = () => reject(new Error("Could not load the payment window. Check your connection."));
    document.body.appendChild(script);
  });
}

function randomId() {
  const bytes = crypto.getRandomValues(new Uint8Array(10));
  return Array.from(bytes, (b) => b.toString(36).padStart(2, "0")).join("").slice(0, 14);
}

/**
 * Server-driven checkout. The backend creates the order and says which gateway to use:
 *  - RAZORPAY: opens Razorpay Checkout, then sends the signed result to /payments/verify
 *    (the Razorpay webhook is the fallback if the tab closes).
 *  - FAKE: local development and demos; the backend accepts a fixed test signature.
 */
export async function pay(shipmentId: string, kind: "DELIVERY" | "RETURN_FEE"): Promise<{ status: string }> {
  const checkout = await paymentsApi.checkout(shipmentId, kind);
  let proof: { providerPaymentId: string; signature: string };
  if (checkout.provider === "FAKE") {
    proof = { providerPaymentId: `pay_fake_${randomId()}`, signature: "fake-signature" };
  } else if (checkout.provider === "RAZORPAY") {
    await loadRazorpay();
    proof = await new Promise((resolve, reject) => {
      const Razorpay = window.Razorpay!;
      const rzp = new Razorpay({
        key: checkout.keyId,
        order_id: checkout.orderId,
        amount: checkout.amountPaise,
        currency: checkout.currency ?? "INR",
        name: "Drop the Pack",
        description: checkout.description ?? "Delivery",
        prefill: { contact: checkout.payerPhone ?? "", name: checkout.payerName ?? "" },
        theme: { color: "#10b981" },
        handler: (r: { razorpay_payment_id: string; razorpay_signature: string }) =>
          resolve({ providerPaymentId: r.razorpay_payment_id, signature: r.razorpay_signature }),
        modal: { ondismiss: () => reject(new PaymentCancelled("Payment was cancelled.")) },
      });
      rzp.on("payment.failed", () => reject(new PaymentCancelled("Payment failed. You were not charged.")));
      rzp.open();
    });
  } else {
    throw new ApiError("UNSUPPORTED_GATEWAY", `Unsupported payment provider ${String(checkout.provider)}`);
  }
  return paymentsApi.verify(checkout.paymentId, proof.providerPaymentId, proof.signature);
}
