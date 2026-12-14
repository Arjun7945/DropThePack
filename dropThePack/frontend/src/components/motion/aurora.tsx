import { cn } from "@/lib/utils";

/** Slow-moving colour fields behind a page. Pure CSS, so it costs nothing on the main thread. */
export function Aurora({ className, intensity = 1 }: { className?: string; intensity?: number }) {
  return (
    <div aria-hidden className={cn("pointer-events-none absolute inset-0 -z-10 overflow-hidden", className)} style={{ opacity: intensity }}>
      <div className="absolute -left-1/4 -top-1/3 h-[70vmax] w-[70vmax] animate-aurora rounded-full bg-[radial-gradient(circle,rgb(16_185_129/0.28),transparent_60%)] blur-3xl" />
      <div className="absolute -right-1/4 top-0 h-[60vmax] w-[60vmax] animate-aurora rounded-full bg-[radial-gradient(circle,rgb(34_211_238/0.22),transparent_60%)] blur-3xl [animation-delay:-6s]" />
      <div className="absolute bottom-[-30%] left-1/4 h-[55vmax] w-[55vmax] animate-aurora rounded-full bg-[radial-gradient(circle,rgb(167_139_250/0.18),transparent_60%)] blur-3xl [animation-delay:-12s]" />
    </div>
  );
}
