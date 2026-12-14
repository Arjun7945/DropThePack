import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

/** An endless horizontal scroller. Pauses on hover. */
export function Marquee({ children, className, duration = 40, reverse }: { children: ReactNode; className?: string; duration?: number; reverse?: boolean }) {
  return (
    <div className={cn("group mask-fade-x flex overflow-hidden [--marquee-gap:2rem]", className)}>
      {[0, 1].map((i) => (
        <div
          key={i}
          aria-hidden={i === 1}
          className="flex shrink-0 animate-marquee items-center gap-[var(--marquee-gap)] pr-[var(--marquee-gap)] group-hover:[animation-play-state:paused]"
          style={{ ["--marquee-duration" as string]: `${duration}s`, animationDirection: reverse ? "reverse" : "normal" }}
        >
          {children}
        </div>
      ))}
    </div>
  );
}
