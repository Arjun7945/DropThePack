/**
 * Read and write models of the Drop the Pack REST API (backend `Views` and request records).
 * Fields the viewer may not see arrive as null or are left out, so many are optional.
 */
import type { LatLng } from "@/lib/geo/polyline";

export type { LatLng };
export type Iso = string;

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
}

// ---------------------------------------------------------------- auth & account

export interface OtpChallenge {
  challengeId: string;
  expiresInSeconds: number;
  /** Only filled by a backend running with the logging SMS gateway (local dev and demos). */
  devCode?: string | null;
}

export interface SessionTokens {
  accessToken: string;
  accessTokenExpiresAt: Iso;
  refreshToken: string;
  userId: string;
  newUser?: boolean;
  profileIncomplete?: boolean;
}

export type Role = "SENDER" | "PARTNER" | "ADMIN" | "SUPPORT";
export type KycStatus = "NONE" | "INITIATED" | "PENDING_REVIEW" | "VERIFIED" | "REJECTED" | "EXPIRED";

export interface Business {
  businessName: string;
  gstin?: string | null;
  verificationStatus: string;
}

export interface Me {
  id: string;
  phone: string;
  fullName?: string | null;
  email?: string | null;
  photoUrl?: string | null;
  kycStatus: KycStatus;
  roles: Role[];
  emergencyContact?: string | null;
  business?: Business | null;
}

export interface SavedAddress {
  id: string;
  label: string;
  kind: "PICKUP" | "RECEIVER";
  line: string;
  placeLabel?: string | null;
  point: LatLng;
  contactName?: string | null;
  contactPhone?: string | null;
}

export type KycDocType = "AADHAAR" | "DRIVING_LICENCE" | "PAN" | "VOTER_ID" | "PASSPORT";

export interface KycState {
  status: KycStatus;
  provider?: "DIGILOCKER" | "MANUAL" | null;
  docType?: KycDocType | null;
  maskedDocNumber?: string | null;
  verifiedName?: string | null;
  rejectReason?: string | null;
}

// ---------------------------------------------------------------- shipments

export type SpeedTier = "QUICK" | "MEDIUM" | "NORMAL";
export type ShipmentStatus =
  | "DRAFT"
  | "MATCHING"
  | "AWAITING_PAYMENT"
  | "ACTIVE"
  | "IN_TRANSIT"
  | "OUT_FOR_DELIVERY"
  | "DELIVERY_FAILED"
  | "DELIVERED"
  | "CANCELLED"
  | "EXPIRED"
  | "RETURN_REQUESTED"
  | "RETURNED";

export type PackageCategory =
  | "DOCUMENTS_NON_ID"
  | "CLOTHING"
  | "ELECTRONICS"
  | "FOOD_PACKED"
  | "BOOKS"
  | "MEDICINE_OTC"
  | "HOUSEHOLD"
  | "OTHER";

export interface Place {
  location: LatLng;
  label?: string | null;
  address?: string | null;
  contactName?: string | null;
  contactPhone?: string | null;
}

export interface Money {
  deliveryChargePaise: number;
  platformFeePaise: number;
  totalPaise: number;
}

export interface PackageItem {
  id?: string;
  category: PackageCategory;
  contentBrief: string;
  weightG: number;
  lengthMm: number;
  widthMm: number;
  heightMm: number;
  quantity: number;
  declaredValuePaise?: number | null;
  fragile: boolean;
  handlingNotes?: string | null;
}

export interface Photo {
  mediaId: string;
  kind?: string | null;
  url?: string | null;
}

export interface VehicleInfo {
  id: string;
  partnerId?: string;
  type: string;
  name?: string | null;
  regNumber?: string | null;
  color?: string | null;
  verified: boolean;
  active: boolean;
}

/** The public partner profile a sender or neighbouring partner sees. */
export interface PartnerCard {
  partnerId: string;
  fullName?: string | null;
  photoUrl?: string | null;
  verified: boolean;
  ratingAvg?: number | null;
  ratingCount: number;
  reliabilityPoints: number;
  completedLegs: number;
  cancellationCount: number;
  transportMode?: string | null;
  vehicle?: VehicleInfo | null;
}

export type SegmentStatus =
  | "OPEN"
  | "RESERVED"
  | "CONFIRMED"
  | "IN_CUSTODY"
  | "HANDOFF_PENDING"
  | "COMPLETED"
  | "RELEASED"
  | "REPLACED"
  | "VOID";

export interface Leg {
  segmentId: string;
  seq: number;
  status: SegmentStatus;
  startLabel?: string | null;
  endLabel?: string | null;
  start: LatLng;
  end: LatLng;
  startFraction: number;
  endFraction: number;
  isFinal: boolean;
  replacement: boolean;
  plannedStartAt?: Iso | null;
  plannedEndAt?: Iso | null;
  actualStartAt?: Iso | null;
  actualEndAt?: Iso | null;
  partner?: PartnerCard | null;
  partnerPhone?: string | null;
  bonusPaise: number;
  /** The road the partner takes; missing until it is known. */
  routePolyline?: string | null;
  distanceM: number;
  travelSeconds: number;
  partnerTravelSeconds?: number | null;
  partnerArrivalAt?: Iso | null;
  expectedEndAt?: Iso | null;
}

export interface HandoverParty {
  role: "SENDER" | "PARTNER" | "RECEIVER";
  name?: string | null;
  phone?: string | null;
  partner?: PartnerCard | null;
}

/** Arrival times exist only once the parcel has been picked up; before that just the duration. */
export interface DeliveryTime {
  pickedUpAt?: Iso | null;
  transitSeconds: number;
  estimatedArrivalAt?: Iso | null;
  partnerArrivalAt?: Iso | null;
}

export interface HandoverInfo {
  id: string;
  type: "PICKUP" | "RELAY" | "FINAL";
  status: string;
  point?: LatLng | null;
  scheduledAt?: Iso | null;
  code?: string | null;
  codeExpiresAt?: Iso | null;
  condition?: string | null;
  conditionNotes?: string | null;
  photos?: Photo[];
  completedAt?: Iso | null;
  deliveryAttempts?: number;
  from?: HandoverParty | null;
  to?: HandoverParty | null;
}

export interface ShipmentDetail {
  id: string;
  publicCode: string;
  type: "FORWARD" | "RETURN";
  status: ShipmentStatus;
  speedTier: SpeedTier;
  pickup: Place;
  drop: Place;
  preferredPickupAt?: Iso | null;
  deliverBy?: Iso | null;
  matchDeadline?: Iso | null;
  paymentDueBy?: Iso | null;
  price?: Money | null;
  items: PackageItem[];
  photos: Photo[];
  declarations: string[];
  routePolyline?: string | null;
  routeDistanceM: number;
  routeDurationS: number;
  legs: Leg[];
  handovers: HandoverInfo[];
  needsReplacement: boolean;
  parentShipmentId?: string | null;
  returnShipmentId?: string | null;
  delivery?: DeliveryTime | null;
  createdAt?: Iso | null;
  deliveredAt?: Iso | null;
  cancellable: boolean;
  returnable: boolean;
}

export interface ShipmentSummary {
  id: string;
  publicCode: string;
  type: "FORWARD" | "RETURN";
  status: ShipmentStatus;
  speedTier: SpeedTier;
  pickupLabel?: string | null;
  dropLabel?: string | null;
  totalPaise: number;
  deliverBy?: Iso | null;
  needsReplacement: boolean;
  createdAt?: Iso | null;
}

export interface TimelineEntry {
  id: number;
  type: string;
  message?: string | null;
  at?: Iso | null;
}

export interface TierQuote {
  tier: SpeedTier;
  deliveryChargePaise: number;
  platformFeePaise: number;
  totalPaise: number;
  expectedTransitMinutes: number;
  breakdown?: Record<string, number>;
}

export interface QuoteResult {
  routeDistanceM: number;
  routeDurationS: number;
  routePolyline?: string | null;
  tiers: TierQuote[];
}

export interface DeclarationText {
  version: string;
  items: { code: string; text: string }[];
}

export interface PlaceInput {
  location: LatLng;
  address: string;
  label?: string | null;
  contactName: string;
  contactPhone: string;
}

export interface DraftInput {
  speedTier: SpeedTier;
  pickup: PlaceInput;
  drop: PlaceInput;
  preferredPickupAt: Iso;
  deliverBy: Iso;
  items: PackageItem[];
}

export interface CancelResult {
  status: string;
  refundDue: boolean;
  cancellationFeePaise: number;
}

export interface ReturnQuote {
  shipmentId: string;
  deliveryChargePaise: number;
  platformFeePaise: number;
  totalPaise: number;
  routeDistanceM: number;
  fromLabel?: string | null;
  toLabel?: string | null;
}

export interface PaymentRecord {
  id: string;
  kind: string;
  amountPaise: number;
  refundedPaise: number;
  status: string;
  createdAt?: Iso | null;
}

export interface Checkout {
  paymentId: string;
  provider: "FAKE" | "RAZORPAY";
  orderId: string;
  keyId?: string | null;
  amountPaise: number;
  currency?: string | null;
  description?: string | null;
  payerName?: string | null;
  payerPhone?: string | null;
}

// ---------------------------------------------------------------- partner

export type TravelMode = "WALK" | "BICYCLE" | "MOTORBIKE" | "CAR" | "BUS" | "TRAIN" | "OTHER";

export interface PartnerProfileInfo {
  partnerId: string;
  approvalStatus: "PENDING" | "APPROVED" | "SUSPENDED" | "REJECTED";
  defaultMode: TravelMode;
  maxWeightG: number;
  maxLengthMm: number;
  maxWidthMm: number;
  maxHeightMm: number;
  maxParcels: number;
  ratingAvg?: number | null;
  ratingCount: number;
  reliabilityPoints: number;
  completedLegs: number;
  cancellationCount: number;
}

export interface LastLocation {
  partnerId: string;
  available: boolean;
  /** Last live position. */
  point?: LatLng | null;
  updatedAt?: Iso | null;
  /** The place they chose to work around, if any. */
  dutyPoint?: LatLng | null;
  dutyLabel?: string | null;
}

export interface PartnerMe {
  profile?: PartnerProfileInfo | null;
  kycStatus: KycStatus;
  handlingLimits?: string | null;
  vehicles: VehicleInfo[];
  location?: LastLocation | null;
}

export interface CapacityInput {
  defaultMode: TravelMode;
  maxWeightG: number;
  maxLengthMm: number;
  maxWidthMm: number;
  maxHeightMm: number;
  maxParcels: number;
  handlingLimits?: string | null;
}

export interface Journey {
  id: string;
  vehicleId?: string | null;
  travelMode: string;
  origin: LatLng;
  destination: LatLng;
  originLabel?: string | null;
  destinationLabel?: string | null;
  route: LatLng[];
  departureAt?: Iso | null;
  arrivalAt?: Iso | null;
  status: "PLANNED" | "IN_PROGRESS" | "COMPLETED" | "CANCELLED";
}

export interface FeedItem {
  segmentId: string;
  shipmentId: string;
  publicCode: string;
  speedTier: SpeedTier;
  urgent: boolean;
  startLabel?: string | null;
  endLabel?: string | null;
  start: LatLng;
  end: LatLng;
  fixedEnd: boolean;
  startFraction: number;
  endFraction: number;
  distanceToStartM: number;
  legDistanceM: number;
  readyAt?: Iso | null;
  estimatedEarningPaise: number;
  bonusPaise: number;
  totalWeightG: number;
  maxLengthMm: number;
  maxWidthMm: number;
  maxHeightMm: number;
  fragile: boolean;
  categories: PackageCategory[];
  legPolyline?: string | null;
}

/** One package on the open board: every new package that still needs a partner, platform-wide. */
export interface BoardItem {
  leg: FeedItem;
  pickupLabel?: string | null;
  dropLabel?: string | null;
  routeDistanceM: number;
  itemCount: number;
  postedAt: Iso;
  fitsVehicle: boolean;
  distanceFromMeM?: number | null;
  coverPhotoUrl?: string | null;
}

export type BoardSort = "NEWEST" | "NEAREST" | "EARNING";

export interface LegPreview {
  leg: FeedItem;
  suggestedDrop?: LatLng | null;
  suggestedDropLabel?: string | null;
  suggestedFraction: number;
  wholeLeg: boolean;
  estimatedEarningPaise: number;
  photos: Photo[];
  items: PackageItem[];
}

export interface LegEstimate {
  polyline: string;
  distanceMeters: number;
  travelSeconds: number;
  startAt: Iso;
  arrivalAt: Iso;
  estimated: boolean;
}

export interface AcceptResult {
  segmentId: string;
  shipmentId: string;
  wholeLeg: boolean;
  finalLeg: boolean;
  earningPaise: number;
  chainComplete: boolean;
}

export interface Person {
  name?: string | null;
  phone?: string | null;
}

/** One end of a partner's leg: where custody changes and with whom. */
export interface PartnerHandover {
  id: string;
  type: "PICKUP" | "RELAY" | "FINAL";
  status: string;
  role: "GIVE" | "TAKE";
  point?: LatLng | null;
  scheduledAt?: Iso | null;
  code?: string | null;
  codeExpiresAt?: Iso | null;
  counterpart?: PartnerCard | null;
  contact?: Person | null;
  address?: string | null;
  condition?: string | null;
  shipmentId?: string | null;
  counterpartPhone?: string | null;
}

export interface PartnerLeg {
  segmentId: string;
  shipmentId: string;
  publicCode: string;
  shipmentType: "FORWARD" | "RETURN";
  shipmentStatus: ShipmentStatus;
  speedTier: SpeedTier;
  status: SegmentStatus;
  isFinal: boolean;
  replacement: boolean;
  startLabel?: string | null;
  endLabel?: string | null;
  start: LatLng;
  end: LatLng;
  legPolyline?: string | null;
  distanceM: number;
  plannedStartAt?: Iso | null;
  plannedEndAt?: Iso | null;
  earningPaise: number;
  bonusPaise: number;
  items: PackageItem[];
  photos: Photo[];
  handoverIn?: PartnerHandover | null;
  handoverOut?: PartnerHandover | null;
  travelMode: "DRIVE" | "TWO_WHEELER" | "BICYCLE" | "WALK" | "TRANSIT";
  travelSeconds: number;
  partnerArrivalAt?: Iso | null;
  expectedEndAt?: Iso | null;
}

// ---------------------------------------------------------------- handovers

export type PackageCondition = "GOOD" | "DAMAGED" | "WET" | "TORN" | "BROKEN" | "OPENED_TAMPERED" | "OTHER";

export interface HandoverState {
  id: string;
  shipmentId: string;
  publicCode: string;
  type: "PICKUP" | "RELAY" | "FINAL";
  status: string;
  role: "GIVER" | "TAKER" | "SENDER" | string;
  code?: string | null;
  codeExpiresAt?: Iso | null;
  attemptsLeft: number;
  otpSendsLeft: number;
  condition?: PackageCondition | null;
  conditionNotes?: string | null;
  giverConfirmed: boolean;
  takerConfirmed: boolean;
  photos: Photo[];
  scheduledAt?: Iso | null;
  /** The receiver's code, on a development server without real SMS only. */
  testCode?: string | null;
}

export interface OtpSent {
  maskedPhone: string;
  expiresAt?: Iso | null;
  sendsLeft: number;
}

// ---------------------------------------------------------------- wallet

export interface PayoutAccount {
  method: "UPI" | "BANK";
  maskedDisplay: string;
  verified: boolean;
}

export interface WalletEntry {
  id: number;
  entryType: string;
  amountPaise: number;
  memo?: string | null;
  at?: Iso | null;
  shipmentId?: string | null;
}

export interface Payout {
  id: string;
  amountPaise: number;
  status: string;
  requestedAt?: Iso | null;
  paidAt?: Iso | null;
}

export interface Wallet {
  balancePaise: number;
  minPayoutPaise: number;
  account?: PayoutAccount | null;
  entries: WalletEntry[];
  payouts: Payout[];
  /** Payouts are simulated: no money is moved. */
  testMode: boolean;
}

// ---------------------------------------------------------------- notifications, ratings, support

export interface AppNotification {
  id: string;
  template: string;
  title: string;
  body: string;
  shipmentId?: string | null;
  data: Record<string, string>;
  readAt?: Iso | null;
  createdAt?: Iso | null;
}

export interface Inbox {
  items: AppNotification[];
  unread: number;
}

export interface Rateable {
  partnerId: string;
  name?: string | null;
  context: string;
  alreadyRated: boolean;
}

export type IncidentType =
  | "DAMAGE"
  | "TAMPERING"
  | "MISSING_ITEM"
  | "RECEIVER_UNAVAILABLE"
  | "SUSPECTED_PROHIBITED"
  | "SAFETY"
  | "LATE"
  | "OTHER";

export interface Incident {
  id: string;
  shipmentId: string;
  handoverId?: string | null;
  reporterRole?: string | null;
  type: IncidentType;
  description: string;
  status: string;
  resolution?: string | null;
  createdAt?: Iso | null;
  resolvedAt?: Iso | null;
  photoUrls?: string[];
}

// ---------------------------------------------------------------- geo

export interface PlaceSuggestion {
  placeId: string;
  primaryText: string;
  secondaryText?: string | null;
}

export interface PlaceDetails {
  placeId?: string;
  name?: string | null;
  address?: string | null;
  location: LatLng;
}

/** A place the user picked: where it is and what to call it. */
export interface PickedPlace {
  point: LatLng;
  label: string;
  address: string;
}

// ---------------------------------------------------------------- public tracking (receiver)

export interface PublicTracking {
  publicCode: string;
  status: ShipmentStatus;
  senderName?: string | null;
  pickupLabel?: string | null;
  dropLabel?: string | null;
  approxLocation?: LatLng | null;
  eta?: Iso | null;
  partnerFirstName?: string | null;
  partnerVehicle?: string | null;
  deliveryPhotoUrl?: string | null;
  deliveredAt?: Iso | null;
}

// ---------------------------------------------------------------- admin

export interface AdminStats {
  deliveredToday: number;
  needsReplacement: number;
  openIncidents: number;
  pendingCancellationReviews: number;
  pendingKyc: number;
  pendingPartners: number;
  shipmentsByStatus: Record<string, number>;
}

export interface PendingKyc {
  kycId: string;
  userId: string;
  fullName?: string | null;
  docType: KycDocType;
  documentUrl?: string | null;
  submittedAt?: Iso | null;
}

export interface PartnerRow {
  partnerId: string;
  fullName?: string | null;
  kycStatus: KycStatus;
  approvalStatus: string;
  defaultMode: TravelMode;
  vehicles: VehicleInfo[];
}

export interface CancellationRow {
  id: string;
  shipmentId: string;
  publicCode: string;
  partnerId?: string | null;
  actorRole: string;
  kind: string;
  reasonCode?: string | null;
  reasonText?: string | null;
  minutesBeforeDue?: number | null;
  custodyHeld: boolean;
  status: string;
  penaltyPoints: number;
  feePaise: number;
  createdAt?: Iso | null;
}
