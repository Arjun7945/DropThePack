import { LogoMark } from "@/components/brand/logo";

/** What the server sends for signed-in pages, and what shows while the session restores. */
export function ShellSkeleton() {
  return (
    <div className="grid min-h-dvh place-items-center">
      <div className="flex flex-col items-center gap-5">
        <div className="relative">
          <div className="absolute inset-0 animate-ping rounded-2xl bg-brand-500/30" />
          <LogoMark size={56} animated={false} />
        </div>
        <div className="h-1 w-40 overflow-hidden rounded-full bg-foreground/10">
          <div className="skeleton h-full w-full" />
        </div>
      </div>
    </div>
  );
}
