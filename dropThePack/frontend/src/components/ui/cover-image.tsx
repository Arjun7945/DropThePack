"use client";

import { Package } from "lucide-react";
import { useState } from "react";
import { cn } from "@/lib/utils";

/** A parcel photo that falls back to an illustrated tile when there is no photo or it fails to load. */
export function CoverImage({ src, alt, className }: { src?: string | null; alt: string; className?: string }) {
  const [failed, setFailed] = useState(false);
  if (!src || failed)
    return (
      <div className={cn("relative grid size-full place-items-center overflow-hidden bg-gradient-to-br from-pack-300/50 via-brand-400/25 to-sky-400/30", className)}>
        <div className="bg-dots absolute inset-0 opacity-30" />
        <Package className="relative size-12 animate-float text-pack-600 drop-shadow-lg" />
      </div>
    );
  // eslint-disable-next-line @next/next/no-img-element -- signed media URLs from the backend
  return <img src={src} alt={alt} onError={() => setFailed(true)} className={cn("size-full object-cover", className)} loading="lazy" />;
}
