import { http } from "@/lib/api/http";
import type { LatLng } from "@/lib/geo/polyline";
import { reportClientError } from "@/lib/logging/client-logger";

/** Origin and path of a signed upload URL, without its token or signature. */
function uploadTarget(url: string): string {
  try {
    const u = new URL(url, window.location.href);
    const path = u.pathname.startsWith("/api/v1/media/local/") ? "/api/v1/media/local/***" : u.pathname;
    return `${u.origin}${path}`;
  } catch {
    return "(invalid upload URL)";
  }
}

/** Matches the backend's MediaPurpose. */
export type MediaPurpose = "PROFILE" | "PACKAGE" | "PICKUP" | "HANDOVER" | "DELIVERY" | "INCIDENT" | "KYC";

const MAX_EDGE = 1920;
const ACCEPTED = ["image/jpeg", "image/png", "image/webp"];

/** Downscales big camera photos in the browser before upload (keeps uploads fast on mobile data). */
async function shrink(file: File): Promise<Blob> {
  if (!ACCEPTED.includes(file.type) || typeof createImageBitmap === "undefined") return file;
  try {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height));
    if (scale === 1 && file.size < 1_500_000) return file;
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    canvas.getContext("2d")?.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    return await new Promise<Blob>((resolve) => canvas.toBlob((b) => resolve(b ?? file), "image/jpeg", 0.84));
  } catch {
    return file;
  }
}

/**
 * Uploads a photo through the pre-signed URL flow: `upload-url` -> PUT bytes -> `complete`.
 * Returns the media id to attach to a shipment, handover, incident or KYC request.
 */
export async function uploadPhoto(file: File, purpose: MediaPurpose, at?: LatLng | null): Promise<string> {
  if (!ACCEPTED.includes(file.type)) throw new Error("Please choose a JPEG, PNG or WebP photo.");
  const blob = await shrink(file);
  const contentType = blob.type || file.type;
  const ticket = await http.post<{ mediaId: string; uploadUrl: string; contentType?: string }>("/api/v1/media/upload-url", {
    purpose,
    contentType,
    sizeBytes: blob.size,
    capturedAt: new Date().toISOString(),
    capturedAtPoint: at ?? null,
  });
  // The bytes go straight to storage (the backend locally, S3 in production), outside the API proxy, so the server
  // may never see a failure here: a CORS block or a dropped connection is only visible to the browser. No extra
  // headers are sent, because an S3 bucket's CORS rules would have to allow them.
  const target = uploadTarget(ticket.uploadUrl);
  let put: Response;
  try {
    put = await fetch(ticket.uploadUrl, {
      method: "PUT",
      body: blob,
      headers: { "Content-Type": ticket.contentType ?? contentType },
    });
  } catch (e) {
    reportClientError({
      kind: "upload",
      message: `Photo upload to ${target} was blocked or lost (CORS, offline or server down): ${String(e)}; media ${ticket.mediaId}`,
      status: 0,
    });
    throw new Error("Upload failed. Check your connection and try again.");
  }
  if (!put.ok) {
    reportClientError({ kind: "upload", message: `Photo upload to ${target} rejected; media ${ticket.mediaId}`, status: put.status });
    throw new Error(`Upload failed (${put.status}). Try again.`);
  }
  await http.post<void>(`/api/v1/media/${ticket.mediaId}/complete`);
  return ticket.mediaId;
}
