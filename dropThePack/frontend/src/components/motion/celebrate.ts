"use client";

/** A burst of confetti in the brand colours (lazy-loads the library on first use). */
export async function celebrate(kind: "burst" | "fireworks" = "burst") {
  if (typeof window === "undefined" || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
  const confetti = (await import("canvas-confetti")).default;
  const colors = ["#10b981", "#22d3ee", "#a78bfa", "#f59e0b", "#ffffff"];
  if (kind === "burst") {
    confetti({ particleCount: 140, spread: 80, startVelocity: 45, origin: { y: 0.65 }, colors, scalar: 1.05 });
    return;
  }
  const end = Date.now() + 1200;
  (function frame() {
    confetti({ particleCount: 6, angle: 60, spread: 60, origin: { x: 0, y: 0.7 }, colors });
    confetti({ particleCount: 6, angle: 120, spread: 60, origin: { x: 1, y: 0.7 }, colors });
    if (Date.now() < end) requestAnimationFrame(frame);
  })();
}
