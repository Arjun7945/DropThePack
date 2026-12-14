import { initials } from "@/lib/format";
import { cn } from "@/lib/utils";

const palette = [
  "from-emerald-400 to-cyan-500",
  "from-violet-400 to-fuchsia-500",
  "from-amber-400 to-orange-500",
  "from-sky-400 to-indigo-500",
  "from-rose-400 to-pink-500",
];

function hash(s: string) {
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) | 0;
  return Math.abs(h);
}

export function Avatar({ name, src, size = 40, className }: { name?: string | null; src?: string | null; size?: number; className?: string }) {
  const gradient = palette[hash(name ?? "?") % palette.length];
  return (
    <span
      className={cn("relative inline-grid shrink-0 place-items-center overflow-hidden rounded-full bg-gradient-to-br font-semibold text-white ring-2 ring-white/60 dark:ring-white/10", gradient, className)}
      style={{ width: size, height: size, fontSize: size * 0.38 }}
    >
      {src ? (
        // eslint-disable-next-line @next/next/no-img-element -- signed media URLs from the backend
        <img src={src} alt={name ?? "Avatar"} className="size-full object-cover" />
      ) : (
        initials(name)
      )}
    </span>
  );
}
