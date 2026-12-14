import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

/** A random key for Idempotency-Key headers (call it in event handlers, never during render). */
export function newIdempotencyKey(): string {
  return crypto.randomUUID();
}

export function sleep(ms: number) {
  return new Promise<void>((resolve) => setTimeout(resolve, ms));
}
