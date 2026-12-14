import type { LatLng } from "@/lib/geo/polyline";
import { http } from "../http";
import type { KycDocType, KycState, Me, SavedAddress } from "../types";

/** `/api/v1/me` and `/api/v1/kyc`. */
export const accountApi = {
  me: () => http.get<Me>("/api/v1/me"),
  update: (patch: { fullName?: string; email?: string; photoMediaId?: string; emergencyContact?: string }) =>
    http.patch<Me>("/api/v1/me", patch),
  saveBusiness: (businessName: string, gstin?: string) =>
    http.put<void>("/api/v1/me/business", { businessName, gstin: gstin ?? "" }),
  addresses: () => http.get<SavedAddress[]>("/api/v1/me/addresses"),
  addAddress: (input: {
    label: string;
    kind: "PICKUP" | "RECEIVER";
    line: string;
    placeLabel?: string;
    point: LatLng;
    contactName?: string;
    contactPhone?: string;
  }) => http.post<SavedAddress>("/api/v1/me/addresses", input),
  deleteAddress: (id: string) => http.del<void>(`/api/v1/me/addresses/${id}`),

  kyc: () => http.get<KycState>("/api/v1/kyc"),
  /** Starts DigiLocker consent; returns the URL to open. */
  startDigiLocker: () => http.post<{ sessionId: string; consentUrl: string }>("/api/v1/kyc/digilocker/session"),
  submitManualKyc: (docType: KycDocType, mediaId: string) =>
    http.post<KycState>("/api/v1/kyc/manual", { docType, mediaId }),
};
