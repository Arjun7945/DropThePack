import { http } from "../http";
import type {
  AdminStats,
  CancellationRow,
  Incident,
  Page,
  PartnerRow,
  PaymentRecord,
  PendingKyc,
  Payout,
  ShipmentDetail,
  ShipmentSummary,
  TimelineEntry,
} from "../types";

const base = "/api/v1/admin";

/** `/api/v1/admin/*`. Only ADMIN and SUPPORT roles can call these. */
export const adminApi = {
  stats: () => http.get<AdminStats>(`${base}/stats`),
  shipments: (opts: { status?: string; stuck?: boolean; page?: number }) =>
    http.get<Page<ShipmentSummary>>(`${base}/shipments`, {
      status: opts.status,
      stuck: opts.stuck ? true : undefined,
      page: opts.page ?? 0,
      size: 50,
    }),
  shipment: (id: string) => http.get<ShipmentDetail>(`${base}/shipments/${id}`),
  byCode: (code: string) =>
    http.get<ShipmentDetail>(`${base}/shipments/by-code/${encodeURIComponent(code.trim().toUpperCase())}`),
  timeline: (id: string) => http.get<TimelineEntry[]>(`${base}/shipments/${id}/timeline`),
  shipmentIncidents: (id: string) => http.get<Incident[]>(`${base}/shipments/${id}/incidents`),
  payments: (shipmentId: string) => http.get<PaymentRecord[]>(`${base}/payments`, { shipmentId }),

  pendingKyc: () => http.get<PendingKyc[]>(`${base}/kyc`),
  decideKyc: (kycId: string, approve: boolean, reason?: string, verifiedName?: string) =>
    http.post<void>(`${base}/kyc/${kycId}/decision`, { approve, reason, verifiedName }),
  partners: (status: string) => http.get<PartnerRow[]>(`${base}/partners`, { status }),
  decidePartner: (partnerId: string, action: "APPROVE" | "SUSPEND" | "REJECT", note?: string) =>
    http.post<void>(`${base}/partners/${partnerId}/decision`, { action, note }),
  verifyVehicle: (vehicleId: string) => http.post<void>(`${base}/vehicles/${vehicleId}/verify`),
  cancellations: (status: string) => http.get<CancellationRow[]>(`${base}/cancellations`, { status }),
  reviewCancellation: (id: string, emergencyConfirmed: boolean, note?: string) =>
    http.post<void>(`${base}/cancellations/${id}/review`, { emergencyConfirmed, note }),
  incidents: (status: string) => http.get<Incident[]>(`${base}/incidents`, { status }),
  updateIncident: (id: string, status: string, resolution?: string) =>
    http.post<void>(`${base}/incidents/${id}`, { status, resolution, assignToMe: true }),
  payouts: (status: string) => http.get<Payout[]>(`${base}/payouts`, { status }),
};
