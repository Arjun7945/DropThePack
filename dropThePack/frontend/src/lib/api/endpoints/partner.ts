import type { LatLng } from "@/lib/geo/polyline";
import { http } from "../http";
import type {
  AcceptResult,
  BoardItem,
  BoardSort,
  CapacityInput,
  FeedItem,
  Journey,
  LastLocation,
  LegEstimate,
  LegPreview,
  PartnerLeg,
  PartnerMe,
  SpeedTier,
  VehicleInfo,
} from "../types";

const base = "/api/v1/partner";

export interface PingInput {
  point: LatLng;
  accuracyM?: number;
  speedMps?: number;
  headingDeg?: number;
  recordedAt: string;
}

/** `/api/v1/partner/*`: onboarding, vehicles, journeys, the open board, the nearby feed, and legs. */
export const partnerApi = {
  me: () => http.get<PartnerMe>(`${base}/me`),
  apply: (input: CapacityInput) => http.post<PartnerMe>(`${base}/apply`, input),
  updateCapacity: (input: CapacityInput) => http.put<PartnerMe>(`${base}/capacity`, input),

  vehicles: () => http.get<VehicleInfo[]>(`${base}/vehicles`),
  addVehicle: (input: { type: string; name?: string; regNumber?: string; color?: string }) =>
    http.post<VehicleInfo>(`${base}/vehicles`, { ...input, regNumber: input.regNumber ?? "" }),
  removeVehicle: (id: string) => http.del<void>(`${base}/vehicles/${id}`),

  journeys: () => http.get<Journey[]>(`${base}/journeys`),
  planJourney: (input: {
    vehicleId?: string;
    mode?: string;
    origin: LatLng;
    destination: LatLng;
    originLabel?: string;
    destinationLabel?: string;
    departureAt: string;
  }) => http.post<Journey>(`${base}/journeys`, input),
  changeJourney: (id: string, action: "start" | "complete" | "cancel") =>
    http.post<Journey>(`${base}/journeys/${id}/${action}`),
  /** `placeLabel` is set when `point` is a place the partner chose, not where they are. */
  setAvailability: (available: boolean, point?: LatLng | null, placeLabel?: string | null) =>
    http.put<LastLocation>(`${base}/availability`, { available, point: point ?? null, placeLabel: placeLabel ?? null }),
  /** "Still here": sent regularly while on duty. Answers whether the partner still is. */
  dutyPing: (point?: LatLng | null) => http.post<LastLocation>(`${base}/availability/ping`, { point: point ?? null }),

  /** Every new package that still needs a partner, anywhere on the platform. */
  board: (opts: { near?: LatLng | null; tier?: SpeedTier | null; sort?: BoardSort; fitsOnly?: boolean; limit?: number }) =>
    http.get<BoardItem[]>(`${base}/board`, {
      lat: opts.near?.lat,
      lng: opts.near?.lng,
      tier: opts.tier ?? undefined,
      sort: opts.sort ?? "NEWEST",
      fitsOnly: opts.fitsOnly ? true : undefined,
      limit: opts.limit ?? 60,
    }),
  /** Legs near the partner now, or along one of their planned journeys. */
  feed: (near?: LatLng | null, journeyId?: string | null) =>
    http.get<FeedItem[]>(`${base}/feed`, { lat: near?.lat, lng: near?.lng, journeyId }),
  preview: (segmentId: string, journeyId?: string | null) =>
    http.get<LegPreview>(`${base}/legs/${segmentId}/preview`, { journeyId }),
  /** The road, distance and arrival time of a leg for one vehicle and drop point. */
  estimate: (segmentId: string, input: { vehicleId: string; journeyId?: string | null; drop?: LatLng | null }) =>
    http.get<LegEstimate>(`${base}/legs/${segmentId}/estimate`, { vehicleId: input.vehicleId, journeyId: input.journeyId, dropLat: input.drop?.lat, dropLng: input.drop?.lng }),
  accept: (
    segmentId: string,
    input: { vehicleId: string; journeyId?: string | null; drop?: LatLng | null; dropLabel?: string | null; expectedArrivalAt: string },
    idempotencyKey: string,
  ) => http.post<AcceptResult>(`${base}/legs/${segmentId}/accept`, input, { idempotencyKey }),
  cancel: (segmentId: string, input: { reasonCode: string; reasonText?: string; emergency: boolean; location?: LatLng | null }) =>
    http.post<PartnerLeg>(`${base}/legs/${segmentId}/cancel`, input),
  setExpectedArrival: (segmentId: string, expectedArrivalAt: string) =>
    http.post<PartnerLeg>(`${base}/my-legs/${segmentId}/expected-arrival`, { expectedArrivalAt }),
  myLegs: (current = true) => http.get<PartnerLeg[]>(`${base}/my-legs`, { scope: current ? "current" : "past" }),
  myLeg: (segmentId: string) => http.get<PartnerLeg>(`${base}/my-legs/${segmentId}`),

  /** Location pings while carrying parcels (max 60 per call). Returns how many legs are still active. */
  sendPings: (points: PingInput[]) => http.post<{ accepted: number; activeLegs: number }>("/api/v1/tracking/pings", { points }),
};
