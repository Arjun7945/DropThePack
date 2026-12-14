"use client";

import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { ArrowUp, Crosshair, LayoutGrid, Map as MapIcon, PackageSearch, RefreshCw } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { toast } from "sonner";
import { RiderIllustration } from "@/components/brand/illustrations";
import { MapView } from "@/components/map/map-view";
import { NumberTicker } from "@/components/motion/number-ticker";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { Switch } from "@/components/ui/switch";
import { Tabs } from "@/components/ui/tabs";
import { partnerApi } from "@/lib/api/endpoints/partner";
import type { BoardSort, LatLng, SpeedTier } from "@/lib/api/types";
import { formatPaise } from "@/lib/format";
import { currentPosition } from "@/lib/geo/location";
import { useRealtime } from "@/lib/realtime/hooks";
import { qk } from "@/hooks/use-me";
import { useNow } from "@/hooks/use-now";
import { BoardCard } from "./board-card";
import { PartnerGate } from "./partner-gate";

type TierFilter = "ALL" | SpeedTier;

/**
 * The open board: every new parcel that still needs a partner, platform-wide. It updates live over the
 * WebSocket; parcels that arrive while you browse get a "new" glow, and taken ones slide away.
 */
export function OpenBoard() {
  return <PartnerGate>{() => <Board />}</PartnerGate>;
}

function Board() {
  const qc = useQueryClient();
  const router = useRouter();
  const now = useNow(30_000);
  const [tier, setTier] = useState<TierFilter>("ALL");
  const [sort, setSort] = useState<BoardSort>("NEWEST");
  const [fitsOnly, setFitsOnly] = useState(false);
  const [view, setView] = useState<"grid" | "map">("grid");
  const [selected, setSelected] = useState<string | null>(null);
  const [near, setNear] = useState<LatLng | null>(null);
  const [locating, setLocating] = useState(false);
  const [incoming, setIncoming] = useState(0);
  const [fresh, setFresh] = useState<ReadonlySet<string>>(() => new Set());
  const top = useRef<HTMLDivElement>(null);

  const key = { tier, sort, fitsOnly, near };
  const board = useQuery({
    queryKey: qk.board(key),
    queryFn: () => partnerApi.board({ near, tier: tier === "ALL" ? null : tier, sort, fitsOnly, limit: 90 }),
    placeholderData: keepPreviousData,
    refetchInterval: 120_000,
  });

  useRealtime("/topic/board", (m) => {
    if (m.type === "LEG_OPENED") {
      setFresh((f) => new Set(f).add(String(m.segmentId)));
      setIncoming((n) => n + 1);
      toast(m.urgent ? "🔥 Urgent parcel on the board" : "📦 New parcel on the board", {
        description: `${String(m.startLabel ?? "")} · ${formatPaise(Number(m.earningPaise ?? 0))}`,
        action: { label: "View", onClick: () => router.push(`/deliver/legs/${String(m.segmentId)}`) },
      });
    }
    if (m.type === "LEG_TAKEN") {
      // remove taken parcels right away without a round trip
      qc.setQueriesData<Awaited<ReturnType<typeof partnerApi.board>>>({ queryKey: ["board"] }, (old) => old?.filter((b) => b.leg.segmentId !== m.segmentId));
    }
  });

  async function locate() {
    setLocating(true);
    try {
      const p = await currentPosition();
      setNear(p);
      setSort("NEAREST");
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not get your location");
    } finally {
      setLocating(false);
    }
  }

  function showIncoming() {
    setIncoming(0);
    void qc.invalidateQueries({ queryKey: ["board"] });
    top.current?.scrollIntoView({ behavior: "smooth" });
  }

  const items = board.data ?? [];
  const picked = items.find((b) => b.leg.segmentId === selected);
  const totalPay = items.reduce((s, b) => s + b.leg.estimatedEarningPaise + b.leg.bonusPaise, 0);

  return (
    <div className="space-y-6" ref={top}>
      <div className="relative overflow-hidden rounded-[2rem] bg-brand-gradient p-6 text-white shadow-glow sm:p-8">
        <div className="bg-grid absolute inset-0 opacity-25" />
        <div className="absolute -right-6 -top-10 hidden w-72 opacity-90 md:block">
          <RiderIllustration className="text-white" />
        </div>
        <div className="relative max-w-xl">
          <p className="flex items-center gap-2 text-xs font-bold uppercase tracking-[0.2em] text-white/80">
            <span className="relative flex size-2">
              <span className="absolute inline-flex size-full animate-ping rounded-full bg-white opacity-70" />
              <span className="relative inline-flex size-2 rounded-full bg-white" />
            </span>
            Open board · live
          </p>
          <h1 className="mt-2 font-display text-3xl font-extrabold tracking-tight sm:text-4xl">Pick any parcel you like</h1>
          <p className="mt-2 text-white/85">Every new parcel on Drop the Pack lands here. Take the whole trip or just the stretch that&apos;s on your way.</p>
          <div className="mt-5 flex flex-wrap gap-6">
            <div>
              <p className="font-display text-3xl font-extrabold">
                <NumberTicker value={items.length} />
              </p>
              <p className="text-xs text-white/75">parcels waiting</p>
            </div>
            <div>
              <p className="font-display text-3xl font-extrabold">
                <NumberTicker value={totalPay / 100} format={(n) => `₹${Math.round(n).toLocaleString("en-IN")}`} />
              </p>
              <p className="text-xs text-white/75">up for grabs</p>
            </div>
          </div>
        </div>
      </div>

      <div className="glass sticky top-[72px] z-10 flex flex-wrap items-center gap-3 rounded-2xl p-3">
        <Tabs
          size="sm"
          value={tier}
          onChange={setTier}
          items={[
            { value: "ALL", label: "All" },
            { value: "QUICK", label: "⚡ Quick" },
            { value: "MEDIUM", label: "🚀 Medium" },
            { value: "NORMAL", label: "🌿 Normal" },
          ]}
        />
        <Tabs
          size="sm"
          value={sort}
          onChange={(v) => (v === "NEAREST" && !near ? void locate() : setSort(v))}
          items={[
            { value: "NEWEST", label: "Newest" },
            { value: "NEAREST", label: "Nearest" },
            { value: "EARNING", label: "Best pay" },
          ]}
        />
        <label className="flex items-center gap-2 text-xs font-semibold">
          <Switch checked={fitsOnly} onCheckedChange={setFitsOnly} label="Only parcels that fit my vehicle" />
          Fits my vehicle
        </label>
        <div className="ml-auto flex items-center gap-1">
          <Button size="sm" variant="ghost" onClick={() => void locate()} loading={locating} title="Use my location">
            <Crosshair /> <span className="hidden sm:inline">{near ? "Location on" : "Near me"}</span>
          </Button>
          <Button size="icon" variant={view === "grid" ? "secondary" : "ghost"} onClick={() => setView("grid")} aria-label="Grid view">
            <LayoutGrid />
          </Button>
          <Button size="icon" variant={view === "map" ? "secondary" : "ghost"} onClick={() => setView("map")} aria-label="Map view">
            <MapIcon />
          </Button>
          <Button size="icon" variant="ghost" onClick={() => void board.refetch()} aria-label="Refresh">
            <RefreshCw className={board.isFetching ? "animate-spin" : ""} />
          </Button>
        </div>
      </div>

      <AnimatePresence>
        {incoming > 0 ? (
          <motion.div initial={{ y: -20, opacity: 0 }} animate={{ y: 0, opacity: 1 }} exit={{ y: -20, opacity: 0 }} className="fixed left-1/2 top-24 z-30 -translate-x-1/2">
            <Button onClick={showIncoming} className="rounded-full shadow-2xl">
              <ArrowUp /> {incoming} new parcel{incoming > 1 ? "s" : ""}
            </Button>
          </motion.div>
        ) : null}
      </AnimatePresence>

      {board.isPending ? (
        <div className="grid gap-5 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 6 }, (_, i) => (
            <Skeleton key={i} className="h-80 rounded-xl3" />
          ))}
        </div>
      ) : board.isError ? (
        <ErrorState error={board.error} onRetry={() => void board.refetch()} />
      ) : items.length === 0 ? (
        <EmptyState icon={<PackageSearch />} title="The board is clear" body="No parcels need a partner right now. New ones appear here live, so keep this tab open." />
      ) : view === "map" ? (
        <Card className="overflow-hidden p-2">
          <MapView
            className="h-[560px]"
            markers={items.flatMap((b) => [{ id: b.leg.segmentId, point: b.leg.start, kind: b.leg.urgent ? ("drop" as const) : ("pickup" as const), label: `${b.leg.startLabel} → ${b.leg.endLabel} · ${formatPaise(b.leg.estimatedEarningPaise + b.leg.bonusPaise)}` }])}
            onMarkerClick={setSelected}
          />
          {picked ? (
            <div className="mx-auto max-w-md p-3">
              <BoardCard item={picked} now={now} fresh={fresh.has(picked.leg.segmentId)} />
            </div>
          ) : (
            <p className="p-3 text-xs text-muted">Each pin is where a parcel waits. Tap a pin to see the parcel and open it.</p>
          )}
        </Card>
      ) : (
        <motion.div layout className="grid gap-5 sm:grid-cols-2 xl:grid-cols-3">
          <AnimatePresence initial={false} mode="popLayout">
            {items.map((b, i) => (
              <motion.div
                key={b.leg.segmentId}
                layout
                initial={{ opacity: 0, y: 30, scale: 0.95 }}
                animate={{ opacity: 1, y: 0, scale: 1, transition: { delay: Math.min(i, 12) * 0.035 } }}
                exit={{ opacity: 0, scale: 0.8, transition: { duration: 0.25 } }}
              >
                <BoardCard item={b} now={now} fresh={fresh.has(b.leg.segmentId)} />
              </motion.div>
            ))}
          </AnimatePresence>
        </motion.div>
      )}
    </div>
  );
}
