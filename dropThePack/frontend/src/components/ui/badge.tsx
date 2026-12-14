import { cva, type VariantProps } from "class-variance-authority";
import * as React from "react";
import { cn } from "@/lib/utils";

const badgeVariants = cva(
  "inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-semibold uppercase tracking-wide [&_svg]:size-3",
  {
    variants: {
      tone: {
        neutral: "border-border bg-foreground/5 text-muted",
        brand: "border-brand-500/30 bg-brand-500/10 text-brand-700 dark:text-brand-300",
        info: "border-cyan-500/30 bg-cyan-500/10 text-cyan-700 dark:text-cyan-300",
        warn: "border-pack-500/40 bg-pack-500/10 text-amber-700 dark:text-pack-300",
        danger: "border-rose-500/30 bg-rose-500/10 text-rose-700 dark:text-rose-300",
        violet: "border-violet-500/30 bg-violet-500/10 text-violet-700 dark:text-violet-300",
      },
    },
    defaultVariants: { tone: "neutral" },
  },
);

export type BadgeTone = NonNullable<VariantProps<typeof badgeVariants>["tone"]>;

export function Badge({
  className,
  tone,
  pulse,
  ...props
}: React.HTMLAttributes<HTMLSpanElement> & VariantProps<typeof badgeVariants> & { pulse?: boolean }) {
  return (
    <span className={cn(badgeVariants({ tone }), className)} {...props}>
      {pulse ? (
        <span className="relative flex size-1.5">
          <span className="absolute inline-flex size-full animate-ping rounded-full bg-current opacity-60" />
          <span className="relative inline-flex size-1.5 rounded-full bg-current" />
        </span>
      ) : null}
      {props.children}
    </span>
  );
}
