"use client";

import { Crosshair, Loader2, MapPin, Search } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { geoApi } from "@/lib/api/endpoints/geo";
import { ApiError } from "@/lib/api/http";
import type { PickedPlace, PlaceSuggestion } from "@/lib/api/types";
import { currentPosition } from "@/lib/geo/location";
import type { LatLng } from "@/lib/geo/polyline";
import { newRequestId } from "@/lib/logging/client-logger";
import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { MapView, type MapLine } from "./map-view";

interface PickerProps {
  /** Shown on the map to choose along, e.g. the route a drop point has to be near. */
  route?: MapLine[];
  /** One line of guidance about where the place may be. */
  hint?: string;
  initial?: PickedPlace | null;
  onPicked: (p: PickedPlace) => void;
}

/**
 * Pick a place three ways: search (through the backend's places API), tap the map, or use the device location.
 * The body mounts with the dialog, so every opening starts from its own `initial`, not from the previous pick.
 */
export function PlacePickerDialog({
  open,
  onOpenChange,
  title,
  ...picker
}: PickerProps & {
  open: boolean;
  onOpenChange: (o: boolean) => void;
  title: string;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={title} description="Search, tap the map, or use where you are." wide>
      <PickerBody {...picker} onClose={() => onOpenChange(false)} />
    </Dialog>
  );
}

function PickerBody({ route, hint, initial, onPicked, onClose }: PickerProps & { onClose: () => void }) {
  const [query, setQuery] = useState("");
  const [debounced, setDebounced] = useState("");
  const [picked, setPicked] = useState<PickedPlace | null>(initial ?? null);
  const [locating, setLocating] = useState(false);
  // Google bills a search and the pick that ends it as one session; after a pick the next search is a new one
  const [sessionToken, setSessionToken] = useState(newRequestId);
  const latest = useRef(0);
  const [hideList, setHideList] = useState(false);

  useEffect(() => {
    const t = setTimeout(() => setDebounced(query.trim()), 250);
    return () => clearTimeout(t);
  }, [query]);

  const search = useQuery({
    queryKey: ["places", debounced, sessionToken],
    queryFn: () => geoApi.autocomplete(debounced, picked?.point, sessionToken),
    enabled: debounced.length >= 2,
    staleTime: 60_000,
  });
  const listOpen = !hideList && debounced.length >= 2 && query.trim() === debounced;
  const suggestions: PlaceSuggestion[] = listOpen ? (search.data ?? []) : [];
  const searching = search.isFetching;
  const searchNote = !listOpen || searching
    ? null
    : search.isError
      ? ApiError.from(search.error).message
      : suggestions.length === 0
        ? `No places match “${debounced}”. Try the town's name, or tap the map.`
        : null;

  async function choose(s: PlaceSuggestion) {
    const call = ++latest.current;
    setHideList(true);
    try {
      const place = await geoApi.details(s.placeId, sessionToken);
      if (call !== latest.current) return;
      setPicked(place);
      setQuery(place.label);
      setSessionToken(newRequestId());
    } catch (e) {
      toast.error(ApiError.from(e).message);
    }
  }

  async function pickPoint(point: LatLng) {
    const call = ++latest.current;
    setHideList(true);
    setQuery("");
    setPicked({ point, label: "Pinned location", address: "Pinned location" });
    try {
      const named = await geoApi.reverse(point);
      // a slower answer for an earlier tap must not move the pin back
      if (call === latest.current) setPicked(named);
    } catch {
      // keep the pin even when naming fails
    }
  }

  async function locateMe() {
    setLocating(true);
    try {
      const p = await currentPosition();
      await pickPoint(p);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not get your location.");
    } finally {
      setLocating(false);
    }
  }

  return (
    <>
      <div className="relative">
        <Search className="pointer-events-none absolute left-4 top-1/2 size-4 -translate-y-1/2 text-muted" />
        <Input autoFocus value={query} onChange={(e) => {
            setHideList(false);
            setQuery(e.target.value);
          }}
          onKeyDown={(e) => {
            if (e.key === "Enter" && suggestions[0]) {
              e.preventDefault();
              void choose(suggestions[0]);
            }
          }}
          placeholder="Search a town, landmark or street" aria-label="Search for a place" className="pl-11 pr-11" />
        {searching ? <Loader2 className="absolute right-4 top-1/2 size-4 -translate-y-1/2 animate-spin text-muted" /> : null}
        <AnimatePresence>
          {suggestions.length > 0 ? (
            <motion.ul
              initial={{ opacity: 0, y: -6 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -6 }}
              className="absolute inset-x-0 top-full z-20 mt-2 max-h-64 overflow-auto rounded-2xl border border-border bg-card-solid p-1.5 shadow-2xl"
            >
              {suggestions.map((s) => (
                <li key={s.placeId}>
                  <button type="button" onClick={() => void choose(s)} className="flex w-full items-start gap-3 rounded-xl px-3 py-2.5 text-left hover:bg-brand-500/10">
                    <MapPin className="mt-0.5 size-4 shrink-0 text-brand-500" />
                    <span>
                      <span className="block text-sm font-semibold">{s.primaryText}</span>
                      {s.secondaryText ? <span className="block text-xs text-muted">{s.secondaryText}</span> : null}
                    </span>
                  </button>
                </li>
              ))}
            </motion.ul>
          ) : null}
        </AnimatePresence>
      </div>
      {searchNote ? (
        <p role="status" className="mt-2 px-1 text-xs text-muted">
          {searchNote}
        </p>
      ) : null}
      <div className="relative mt-4">
        <MapView
          className="h-72 sm:h-80"
          onPick={(p) => void pickPoint(p)}
          center={picked?.point}
          lines={route}
          markers={picked ? [{ id: "picked", point: picked.point, kind: "point", label: picked.label }] : []}
        />
        <Button size="sm" variant="secondary" className="absolute left-3 top-3" onClick={() => void locateMe()} loading={locating}>
          <Crosshair /> Use my location
        </Button>
      </div>
      {hint ? <p className="mt-3 text-xs text-muted">{hint}</p> : null}
      <div className="mt-4 flex items-center justify-between gap-3">
        <p className="min-w-0 truncate text-sm">
          {picked ? (
            <>
              <span className="font-semibold">{picked.label}</span>
              {picked.address && picked.address !== picked.label ? <span className="text-muted"> · {picked.address}</span> : null}
              <span className="text-muted"> · {picked.point.lat.toFixed(4)}, {picked.point.lng.toFixed(4)}</span>
            </>
          ) : (
            <span className="text-muted">Nothing picked yet</span>
          )}
        </p>
        <Button
          disabled={!picked}
          onClick={() => {
            if (!picked) return;
            onPicked(picked);
            onClose();
          }}
        >
          Use this place
        </Button>
      </div>
    </>
  );
}
