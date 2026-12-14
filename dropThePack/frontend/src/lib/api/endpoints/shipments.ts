import type { LatLng } from "@/lib/geo/polyline";
import { http } from "../http";
import type {
  CancelResult,
  DeclarationText,
  DraftInput,
  Page,
  PaymentRecord,
  QuoteResult,
  Rateable,
  ReturnQuote,
  ShipmentDetail,
  ShipmentSummary,
  TimelineEntry,
} from "../types";

const base = "/api/v1/shipments";

/** `/api/v1/shipments`: everything a sender does. */
export const shipmentsApi = {
  quote: (pickup: LatLng, drop: LatLng, totalWeightG: number) =>
    http.post<QuoteResult>(`${base}/quote`, { pickup, drop, totalWeightG }),
  declarations: () => http.get<DeclarationText>(`${base}/declarations`),
  create: (draft: DraftInput, idempotencyKey: string) => http.post<ShipmentDetail>(base, draft, { idempotencyKey }),
  update: (id: string, draft: DraftInput) => http.put<ShipmentDetail>(`${base}/${id}`, draft),
  addPhoto: (id: string, mediaId: string) => http.post<ShipmentDetail>(`${base}/${id}/photos`, { mediaId }),
  removePhoto: (id: string, mediaId: string) => http.del<ShipmentDetail>(`${base}/${id}/photos/${mediaId}`),
  acceptDeclarations: (id: string, accepted: string[], textVersion: string) =>
    http.post<ShipmentDetail>(`${base}/${id}/declarations`, { accepted, textVersion }),
  publish: (id: string) => http.post<ShipmentDetail>(`${base}/${id}/publish`),
  cancel: (id: string, reason?: string) => http.post<CancelResult>(`${base}/${id}/cancel`, { reason }),
  list: (scope: "all" | "current" | "past" = "all", page = 0, size = 50) =>
    http.get<Page<ShipmentSummary>>(base, { scope, page, size }),
  get: (id: string) => http.get<ShipmentDetail>(`${base}/${id}`),
  timeline: (id: string) => http.get<TimelineEntry[]>(`${base}/${id}/timeline`),
  changePartner: (id: string, segmentId: string, reason?: string) =>
    http.post<ShipmentDetail>(`${base}/${id}/legs/${segmentId}/change-partner`, { reason }),
  returnQuote: (id: string) => http.get<ReturnQuote>(`${base}/${id}/return-quote`),
  payments: (shipmentId: string) => http.get<PaymentRecord[]>("/api/v1/payments", { shipmentId }),
  rateable: (shipmentId: string) => http.get<Rateable[]>("/api/v1/ratings/rateable", { shipmentId }),
  rate: (input: {
    shipmentId: string;
    rateeId: string;
    stars: number;
    punctuality?: number;
    communication?: number;
    care?: number;
    comment?: string;
  }) => http.post<void>("/api/v1/ratings", input),
};
