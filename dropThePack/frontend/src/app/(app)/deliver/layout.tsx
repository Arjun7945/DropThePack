import { DeliverNav } from "@/features/partner/deliver-nav";
import { DutyCard } from "@/features/partner/duty";

export default function DeliverLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="space-y-6">
      <DeliverNav />
      <DutyCard />
      {children}
    </div>
  );
}
