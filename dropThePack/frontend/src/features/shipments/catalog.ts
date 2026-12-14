import type { IncidentType, PackageCategory, PackageCondition } from "@/lib/api/types";

export const CATEGORIES: { value: PackageCategory; label: string; emoji: string }[] = [
  { value: "DOCUMENTS_NON_ID", label: "Documents (no ID cards)", emoji: "📄" },
  { value: "CLOTHING", label: "Clothing", emoji: "👕" },
  { value: "ELECTRONICS", label: "Electronics", emoji: "🎧" },
  { value: "FOOD_PACKED", label: "Packed food", emoji: "🍪" },
  { value: "BOOKS", label: "Books", emoji: "📚" },
  { value: "MEDICINE_OTC", label: "Medicine (over the counter)", emoji: "💊" },
  { value: "HOUSEHOLD", label: "Household items", emoji: "🏠" },
  { value: "OTHER", label: "Other", emoji: "📦" },
];

export const categoryOf = (v: string) => CATEGORIES.find((c) => c.value === v) ?? CATEGORIES[CATEGORIES.length - 1];

export const CONDITIONS: { value: PackageCondition; label: string }[] = [
  { value: "GOOD", label: "Good" },
  { value: "DAMAGED", label: "Damaged" },
  { value: "WET", label: "Wet" },
  { value: "TORN", label: "Torn packaging" },
  { value: "BROKEN", label: "Broken" },
  { value: "OPENED_TAMPERED", label: "Opened or tampered" },
  { value: "OTHER", label: "Other" },
];

export const INCIDENT_TYPES: { value: IncidentType; label: string }[] = [
  { value: "DAMAGE", label: "Parcel damaged" },
  { value: "TAMPERING", label: "Parcel opened or tampered" },
  { value: "MISSING_ITEM", label: "Something is missing" },
  { value: "RECEIVER_UNAVAILABLE", label: "Receiver not available" },
  { value: "SUSPECTED_PROHIBITED", label: "Suspected prohibited item" },
  { value: "SAFETY", label: "Safety concern" },
  { value: "LATE", label: "Very late" },
  { value: "OTHER", label: "Something else" },
];

export const TRAVEL_MODES = [
  { value: "WALK", label: "Walking", emoji: "🚶" },
  { value: "BICYCLE", label: "Bicycle", emoji: "🚲" },
  { value: "MOTORBIKE", label: "Motorbike / scooter", emoji: "🛵" },
  { value: "CAR", label: "Car", emoji: "🚗" },
  { value: "BUS", label: "Bus", emoji: "🚌" },
  { value: "TRAIN", label: "Train", emoji: "🚆" },
  { value: "OTHER", label: "Other", emoji: "🧭" },
] as const;

export const VEHICLE_TYPES = [
  { value: "WALK", label: "On foot", emoji: "🚶" },
  { value: "BICYCLE", label: "Bicycle", emoji: "🚲" },
  { value: "MOTORBIKE", label: "Motorbike", emoji: "🏍️" },
  { value: "SCOOTER", label: "Scooter", emoji: "🛵" },
  { value: "CAR", label: "Car", emoji: "🚗" },
  { value: "VAN", label: "Van", emoji: "🚐" },
  { value: "BUS", label: "Bus", emoji: "🚌" },
  { value: "TRAIN", label: "Train", emoji: "🚆" },
] as const;

export const vehicleEmoji = (type?: string | null) => VEHICLE_TYPES.find((v) => v.value === type)?.emoji ?? "🧭";
