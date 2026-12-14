"use client";

import { ArrowLeft, ArrowRight, KeyRound, Phone, ShieldCheck } from "lucide-react";
import { AnimatePresence, motion } from "motion/react";
import { useRouter, useSearchParams } from "next/navigation";
import { use, useEffect, useState } from "react";
import { browser } from "react-dom";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Field, Input } from "@/components/ui/input";
import { OtpInput } from "@/components/ui/otp-input";
import { authApi } from "@/lib/api/endpoints/auth";
import { ApiError } from "@/lib/api/http";
import type { OtpChallenge } from "@/lib/api/types";
import { session, useSession } from "@/lib/auth/session-store";
import { normalizePhone } from "@/lib/validators";

/** Only same-site paths are allowed as `next`, so the login page can't be used as an open redirect. */
export function safeNext(next: string | null): string {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.startsWith("/login")) return "/dashboard";
  return next;
}

export function LoginFlow() {
  use(browser("Sign-in stores the session in this browser."));
  const params = useSearchParams();
  const router = useRouter();
  const next = safeNext(params.get("next"));
  const status = useSession((s) => s.status);

  const [step, setStep] = useState<"phone" | "otp">("phone");
  const [phoneText, setPhoneText] = useState("");
  const [phone, setPhone] = useState("");
  const [challenge, setChallenge] = useState<OtpChallenge | null>(null);
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [resendIn, setResendIn] = useState(0);

  useEffect(() => {
    if (status === "signedIn") router.replace(next);
  }, [status, next, router]);

  useEffect(() => {
    if (resendIn <= 0) return;
    const t = setTimeout(() => setResendIn((s) => s - 1), 1000);
    return () => clearTimeout(t);
  }, [resendIn]);

  async function requestCode(target = phone) {
    setBusy(true);
    setError(null);
    try {
      const c = await authApi.requestOtp(target);
      setChallenge(c);
      setStep("otp");
      setCode("");
      setResendIn(30);
      if (c.devCode) toast.info("Demo mode", { description: `Your code is ${c.devCode} (SMS is in log mode).` });
    } catch (e) {
      setError(ApiError.from(e).message);
    } finally {
      setBusy(false);
    }
  }

  async function verify(value = code) {
    if (!challenge || value.length !== 6) return;
    setBusy(true);
    setError(null);
    try {
      const tokens = await authApi.verifyOtp({ phone, challengeId: challenge.challengeId, code: value });
      session.signIn(tokens);
      toast.success(tokens.newUser ? "Welcome to Drop the Pack!" : "Welcome back!");
      router.replace(next);
    } catch (e) {
      setError(ApiError.from(e).message);
      setCode("");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="relative">
      <AnimatePresence mode="wait" initial={false}>
        {step === "phone" ? (
          <motion.form
            key="phone"
            initial={{ opacity: 0, x: -30 }}
            animate={{ opacity: 1, x: 0 }}
            exit={{ opacity: 0, x: -30 }}
            onSubmit={(e) => {
              e.preventDefault();
              const normalized = normalizePhone(phoneText);
              if (!normalized) {
                setError("Enter a 10-digit Indian mobile number.");
                return;
              }
              setPhone(normalized);
              void requestCode(normalized);
            }}
            className="space-y-6"
          >
            <StepIcon icon={<Phone />} />
            <div>
              <h1 className="font-display text-3xl font-bold tracking-tight">Sign in or sign up</h1>
              <p className="mt-1.5 text-muted">We&apos;ll text you a 6-digit code. No passwords.</p>
            </div>
            <Field label="Mobile number" error={error}>
              <div className="flex gap-2">
                <span className="grid h-11 place-items-center rounded-xl border border-border bg-card-solid/70 px-3 text-sm font-semibold">🇮🇳 +91</span>
                <Input
                  autoFocus
                  inputMode="tel"
                  autoComplete="tel-national"
                  placeholder="98765 43210"
                  value={phoneText}
                  aria-invalid={Boolean(error)}
                  onChange={(e) => {
                    setError(null);
                    setPhoneText(e.target.value);
                  }}
                />
              </div>
            </Field>
            <Button type="submit" size="lg" className="w-full" loading={busy}>
              Send code <ArrowRight />
            </Button>
            <p className="flex items-center justify-center gap-2 text-xs text-muted">
              <ShieldCheck className="size-3.5 text-brand-500" /> Your number is encrypted and shared only with people on the same delivery.
            </p>
          </motion.form>
        ) : (
          <motion.div key="otp" initial={{ opacity: 0, x: 30 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: 30 }} className="space-y-6">
            <button onClick={() => setStep("phone")} className="flex items-center gap-1.5 text-sm font-semibold text-muted hover:text-foreground">
              <ArrowLeft className="size-4" /> Change number
            </button>
            <StepIcon icon={<KeyRound />} />
            <div>
              <h1 className="font-display text-3xl font-bold tracking-tight">Enter the code</h1>
              <p className="mt-1.5 text-muted">
                Sent to <span className="font-semibold text-foreground">{phone}</span>
              </p>
            </div>
            <OtpInput value={code} onChange={setCode} autoFocus invalid={Boolean(error)} onComplete={(v) => void verify(v)} />
            {error ? <p className="text-center text-sm font-medium text-rose-500">{error}</p> : null}
            {challenge?.devCode ? (
              <button
                type="button"
                onClick={() => {
                  setCode(challenge.devCode!);
                  void verify(challenge.devCode!);
                }}
                className="mx-auto block rounded-full border border-dashed border-brand-500/50 bg-brand-500/5 px-4 py-1.5 text-xs font-semibold text-brand-700 dark:text-brand-300"
              >
                Demo code {challenge.devCode} · tap to fill
              </button>
            ) : null}
            <Button size="lg" className="w-full" loading={busy} disabled={code.length !== 6} onClick={() => void verify()}>
              Verify and continue
            </Button>
            <p className="text-center text-sm text-muted">
              {resendIn > 0 ? (
                <>Resend code in {resendIn}s</>
              ) : (
                <button className="font-semibold text-brand-600 hover:underline dark:text-brand-400" onClick={() => void requestCode()}>
                  Resend code
                </button>
              )}
            </p>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}

function StepIcon({ icon }: { icon: React.ReactNode }) {
  return (
    <motion.div
      initial={{ scale: 0, rotate: -30 }}
      animate={{ scale: 1, rotate: 0 }}
      transition={{ type: "spring", stiffness: 300, damping: 15 }}
      className="grid size-14 place-items-center rounded-2xl bg-brand-gradient text-white shadow-glow [&_svg]:size-6"
    >
      {icon}
    </motion.div>
  );
}
