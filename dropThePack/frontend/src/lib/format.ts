/** Display helpers. All money in the API is integer paise; all times are ISO-8601 UTC strings. */

const rupees = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 2 });
const rupeesWhole = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 });

export function formatPaise(paise: number): string {
  return paise % 100 === 0 ? rupeesWhole.format(paise / 100) : rupees.format(paise / 100);
}

export function rupeesToPaise(rupeesText: string): number {
  return Math.round(Number.parseFloat(rupeesText.trim()) * 100);
}

export function formatDistance(meters: number): string {
  if (meters < 1000) return `${Math.round(meters)} m`;
  return `${(meters / 1000).toFixed(meters < 10_000 ? 1 : 0)} km`;
}

export function formatMinutes(totalMinutes: number): string {
  const m = Math.max(0, Math.round(totalMinutes));
  if (m < 60) return `${m} min`;
  const h = Math.floor(m / 60);
  const rest = m % 60;
  return rest === 0 ? `${h} h` : `${h} h ${rest} min`;
}

export function formatWeight(grams: number): string {
  return grams < 1000 ? `${grams} g` : `${(grams / 1000).toFixed(1)} kg`;
}

export function formatSize(lengthMm: number, widthMm: number, heightMm: number): string {
  return `${Math.round(lengthMm / 10)} × ${Math.round(widthMm / 10)} × ${Math.round(heightMm / 10)} cm`;
}

const dateTime = new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });
const timeOnly = new Intl.DateTimeFormat("en-IN", { hour: "numeric", minute: "2-digit" });

export function formatDateTime(iso?: string | null): string {
  return iso ? dateTime.format(new Date(iso)) : "—";
}

export function formatTime(iso?: string | null): string {
  return iso ? timeOnly.format(new Date(iso)) : "—";
}

/** "5 min ago", "in 2 h". Pass `now` so callers control when time is read (never during server render). */
export function formatRelative(iso: string | null | undefined, now: number): string {
  if (!iso) return "—";
  const diffMs = now - new Date(iso).getTime();
  const abs = Math.abs(diffMs);
  if (abs < 60_000) return "just now";
  const text = formatMinutes(abs / 60_000);
  if (diffMs < 0) return `in ${text}`;
  if (abs < 24 * 3_600_000) return `${text} ago`;
  return formatDateTime(iso);
}

/** The value a `datetime-local` input expects, in the viewer's own time zone. */
export function toLocalInput(d: Date): string {
  return new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

/** `IN_TRANSIT` -> `In transit`. */
export function humanize(code?: string | null): string {
  if (!code) return "";
  const words = code.toLowerCase().replaceAll("_", " ");
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export function initials(name?: string | null): string {
  if (!name) return "?";
  const parts = name
    .trim()
    .split(/\s+/)
    .map((w) => w.replace(/[^\p{L}]/gu, ""))
    .filter(Boolean);
  return ((parts[0]?.[0] ?? "") + (parts.length > 1 ? parts[parts.length - 1][0] : "")).toUpperCase() || "?";
}
