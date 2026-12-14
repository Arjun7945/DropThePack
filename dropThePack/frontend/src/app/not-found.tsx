import Link from "next/link";
import { Logo } from "@/components/brand/logo";
import { Aurora } from "@/components/motion/aurora";
import { Button } from "@/components/ui/button";

export default function NotFound() {
  return (
    <main className="relative isolate grid min-h-dvh place-items-center overflow-hidden p-6 text-center">
      <Aurora />
      <div className="space-y-6">
        <div className="flex justify-center">
          <Logo />
        </div>
        <p className="font-display text-[8rem] font-black leading-none tracking-tighter text-gradient animate-float">404</p>
        <h1 className="font-display text-3xl font-bold">This parcel took a wrong turn</h1>
        <p className="mx-auto max-w-md text-muted">The page you&apos;re looking for isn&apos;t on any route we know.</p>
        <Button asChild size="lg">
          <Link href="/">Back to the start</Link>
        </Button>
      </div>
    </main>
  );
}
