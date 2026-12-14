import type { Metadata } from "next";
import { Suspense } from "react";
import { ProjectCredit } from "@/components/brand/footer";
import { LogoMark, Logo } from "@/components/brand/logo";
import { RelayIllustration } from "@/components/brand/illustrations";
import { Aurora } from "@/components/motion/aurora";
import { Skeleton } from "@/components/ui/skeleton";
import { LoginFlow } from "@/features/auth/login-flow";

export const metadata: Metadata = { title: "Sign in" };

export default function LoginPage() {
  return (
    <div className="grid min-h-dvh lg:grid-cols-2">
      <aside className="relative hidden overflow-hidden bg-[#04120d] p-12 text-white lg:flex lg:flex-col lg:justify-between">
        <Aurora intensity={0.9} />
        <div className="bg-grid absolute inset-0 opacity-20" />
        <div className="relative flex items-center gap-3">
          <LogoMark />
          <span className="font-display text-lg font-bold">Drop the Pack</span>
        </div>
        <div className="relative">
          <RelayIllustration className="text-white" />
          <h2 className="mt-10 font-display text-4xl font-bold leading-tight">
            Every handover <span className="text-gradient">verified.</span>
            <br />
            Every move <span className="text-gradient">live.</span>
          </h2>
          <p className="mt-4 max-w-md text-white/70">Sign in once with your phone. Send parcels, carry them on your way, or both.</p>
        </div>
        <p className="relative text-xs text-white/50">Community parcel relay · Kerala</p>
      </aside>
      <main className="relative flex flex-col items-center justify-center p-6 pb-24">
        <div className="absolute left-6 top-6 lg:hidden">
          <Logo />
        </div>
        <div className="glass w-full max-w-md rounded-[2rem] p-8 shadow-2xl">
          <Suspense
            fallback={
              <div className="space-y-4">
                <Skeleton className="size-14" />
                <Skeleton className="h-8 w-2/3" />
                <Skeleton className="h-11 w-full" />
                <Skeleton className="h-12 w-full" />
              </div>
            }
          >
            <LoginFlow />
          </Suspense>
        </div>
        <ProjectCredit className="absolute inset-x-6 bottom-6" />
      </main>
    </div>
  );
}
