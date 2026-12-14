"use client";

import { useSyncExternalStore } from "react";

export type ThemeChoice = "light" | "dark" | "system";
const KEY = "dtp.theme";
const listeners = new Set<() => void>();

/** Runs before hydration (inlined in <head>) so the first paint already has the right theme. */
export const themeBootScript = `(function(){try{var t=localStorage.getItem('${KEY}')||'system';var d=t==='dark'||(t==='system'&&matchMedia('(prefers-color-scheme: dark)').matches);document.documentElement.classList.toggle('dark',d);}catch(e){}})();`;

function isDark() {
  return document.documentElement.classList.contains("dark");
}

export function getThemeChoice(): ThemeChoice {
  return (localStorage.getItem(KEY) as ThemeChoice | null) ?? "system";
}

export function setThemeChoice(choice: ThemeChoice) {
  localStorage.setItem(KEY, choice);
  const dark = choice === "dark" || (choice === "system" && matchMedia("(prefers-color-scheme: dark)").matches);
  const root = document.documentElement;
  root.classList.toggle("dark", dark);
  listeners.forEach((l) => l());
}

/** True when the dark theme is showing. */
export function useIsDark(): boolean {
  return useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      const mq = matchMedia("(prefers-color-scheme: dark)");
      const onOs = () => {
        if (getThemeChoice() === "system") setThemeChoice("system");
      };
      mq.addEventListener("change", onOs);
      return () => {
        listeners.delete(cb);
        mq.removeEventListener("change", onOs);
      };
    },
    isDark,
    () => false,
  );
}
