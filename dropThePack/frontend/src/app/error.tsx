"use client";

import { useQueryClient } from "@tanstack/react-query";
import { RotateCcw } from "lucide-react";
import Link from "next/link";
import { useEffect } from "react";
import { Button } from "@/components/ui/button";
import { reportClientError } from "@/lib/logging/client-logger";

export default function GlobalRouteError({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  const qc = useQueryClient();
  useEffect(() => {
    // A value thrown in a client component may not be an Error; server errors carry a digest that matches the
    // Next.js server log.
    const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    const digest = error instanceof Error && error.digest ? ` (digest ${error.digest})` : "";
    reportClientError({ kind: "crash", message: `Page crashed: ${message}${digest}` });
  }, [error]);

  return (
    <main className="grid min-h-[70dvh] place-items-center p-6 text-center">
      <div className="max-w-md space-y-4">
        <p className="font-display text-6xl">📦💥</p>
        <h1 className="font-display text-3xl font-bold">Something dropped</h1>
        <p className="text-muted">An unexpected error stopped this page. Try again; if it keeps happening, let support know{error.digest ? ` (ref ${error.digest})` : ""}.</p>
        <div className="flex justify-center gap-3">
          <Button
            onClick={() => {
              qc.clear();
              reset();
            }}
          >
            <RotateCcw className="size-4" /> Try again
          </Button>
          <Button asChild variant="ghost">
            <Link href="/dashboard">Home</Link>
          </Button>
        </div>
      </div>
    </main>
  );
}
