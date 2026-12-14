import { http } from "../http";
import type { Inbox, Incident, IncidentType, PublicTracking } from "../types";

export const notificationsApi = {
  inbox: (page = 0, size = 50) => http.get<Inbox>("/api/v1/notifications", { page, size }),
  markRead: (id: string) => http.post<void>(`/api/v1/notifications/${id}/read`),
  markAllRead: () => http.post<void>("/api/v1/notifications/read-all"),
  registerDevice: (token: string, appVersion: string) =>
    http.put<void>("/api/v1/devices", { fcmToken: token, platform: "WEB", appVersion }),
  unregisterDevice: (token: string) => http.del<void>("/api/v1/devices", { fcmToken: token }),
};

export const supportApi = {
  report: (input: {
    shipmentId: string;
    handoverId?: string;
    type: IncidentType;
    description: string;
    photoMediaIds?: string[];
  }) => http.post<Incident>("/api/v1/incidents", { photoMediaIds: [], ...input }),
  forShipment: (shipmentId: string) => http.get<Incident[]>("/api/v1/incidents", { shipmentId }),
};

export interface LivePosition {
  partnerId: string;
  lat: number;
  lng: number;
  heading?: number | null;
  at: string;
  /** True for the partner who holds the parcel, false for one still on the way to it. */
  carrying: boolean;
}

/** The receiver's public page: no login, the token in the SMS link is the key. */
export const trackingApi = {
  /** Where the partners of a running shipment are now; updates then arrive on `/topic/shipments/{id}`. */
  positions: (shipmentId: string) =>
    http.get<LivePosition[]>(`/api/v1/tracking/shipments/${shipmentId}/positions`),
  get: (token: string) => http.get<PublicTracking>(`/api/v1/track/${encodeURIComponent(token)}`, undefined, { auth: false }),
  rate: (token: string, stars: number, comment?: string) =>
    http.post<void>(`/api/v1/track/${encodeURIComponent(token)}/rating`, { stars, comment }, { auth: false }),
  report: (token: string, type: IncidentType, description: string) =>
    http.post<void>(`/api/v1/track/${encodeURIComponent(token)}/report`, { type, description }, { auth: false }),
};
