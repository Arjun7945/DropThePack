"use client";

import { Camera, Loader2, X } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useRef, useState } from "react";
import { toast } from "sonner";
import { ApiError } from "@/lib/api/http";
import type { LatLng } from "@/lib/geo/polyline";
import { uploadPhoto, type MediaPurpose } from "@/lib/media/upload";
import { cn } from "@/lib/utils";

export interface UploadedPhoto {
  mediaId: string;
  previewUrl: string;
}

/**
 * Takes photos with the phone camera (or picks files on a laptop), uploads them, and shows thumbnails.
 */
export function PhotoPicker({
  purpose,
  photos,
  onChange,
  max = 5,
  at,
  label = "Add photo",
  className,
}: {
  purpose: MediaPurpose;
  photos: UploadedPhoto[];
  onChange: (photos: UploadedPhoto[]) => void;
  max?: number;
  at?: LatLng | null;
  label?: string;
  className?: string;
}) {
  const input = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(0);

  async function onFiles(files: FileList | null) {
    if (!files) return;
    const room = Math.max(0, max - photos.length);
    const chosen = Array.from(files).slice(0, room);
    let next = photos;
    setBusy(chosen.length);
    for (const file of chosen) {
      try {
        const mediaId = await uploadPhoto(file, purpose, at);
        next = [...next, { mediaId, previewUrl: URL.createObjectURL(file) }];
        onChange(next);
      } catch (e) {
        toast.error(ApiError.from(e).message);
      } finally {
        setBusy((b) => b - 1);
      }
    }
    if (input.current) input.current.value = "";
  }

  return (
    <div className={cn("flex flex-wrap gap-3", className)}>
      <AnimatePresence initial={false}>
        {photos.map((p) => (
          <motion.div
            key={p.mediaId}
            layout
            initial={{ opacity: 0, scale: 0.6, rotate: -6 }}
            animate={{ opacity: 1, scale: 1, rotate: 0 }}
            exit={{ opacity: 0, scale: 0.6 }}
            className="group relative size-24 overflow-hidden rounded-2xl border border-border shadow-card"
          >
            {/* eslint-disable-next-line @next/next/no-img-element -- local preview blob */}
            <img src={p.previewUrl} alt="Uploaded photo" className="size-full object-cover" />
            <button
              type="button"
              aria-label="Remove photo"
              onClick={() => onChange(photos.filter((x) => x.mediaId !== p.mediaId))}
              className="absolute right-1.5 top-1.5 grid size-6 place-items-center rounded-full bg-black/60 text-white opacity-0 transition group-hover:opacity-100"
            >
              <X className="size-3.5" />
            </button>
          </motion.div>
        ))}
      </AnimatePresence>
      {photos.length < max ? (
        <motion.button
          type="button"
          layout
          whileHover={{ y: -3 }}
          whileTap={{ scale: 0.95 }}
          onClick={() => input.current?.click()}
          disabled={busy > 0}
          className="grid size-24 place-items-center rounded-2xl border-2 border-dashed border-brand-500/40 bg-brand-500/5 text-brand-700 transition hover:border-brand-500 hover:bg-brand-500/10 dark:text-brand-300"
        >
          {busy > 0 ? (
            <Loader2 className="size-6 animate-spin" />
          ) : (
            <span className="flex flex-col items-center gap-1 text-[11px] font-semibold">
              <Camera className="size-6" />
              {label}
            </span>
          )}
        </motion.button>
      ) : null}
      <input
        ref={input}
        type="file"
        accept="image/jpeg,image/png,image/webp"
        capture="environment"
        multiple={max - photos.length > 1}
        className="hidden"
        onChange={(e) => void onFiles(e.target.files)}
      />
    </div>
  );
}
