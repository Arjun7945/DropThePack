"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Sparkles } from "lucide-react";
import { motion } from "motion/react";
import { useState, type ReactNode } from "react";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Field, Input } from "@/components/ui/input";
import { accountApi } from "@/lib/api/endpoints/account";
import { ApiError } from "@/lib/api/http";
import type { Me } from "@/lib/api/types";
import { qk } from "@/hooks/use-me";

/** New users without a name finish their profile before anything else. */
export function ProfileGate({ me, children }: { me?: Me; children: ReactNode }) {
  const qc = useQueryClient();
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const save = useMutation({
    mutationFn: () => accountApi.update({ fullName: name.trim(), email: email.trim() || undefined }),
    onSuccess: (updated) => qc.setQueryData(qk.me, updated),
  });
  if (!me || (me.fullName ?? "").trim().length >= 2) return <>{children}</>;
  const err = save.error ? ApiError.from(save.error) : null;
  return (
    <div className="mx-auto max-w-md px-4 py-16">
      <motion.div initial={{ opacity: 0, y: 20, scale: 0.97 }} animate={{ opacity: 1, y: 0, scale: 1 }}>
        <Card className="gradient-border p-8">
          <div className="mb-6 grid size-14 place-items-center rounded-2xl bg-brand-gradient text-white shadow-glow">
            <Sparkles className="size-6" />
          </div>
          <h1 className="font-display text-2xl font-bold">Welcome aboard</h1>
          <p className="mt-1 text-sm text-muted">Tell us what to call you. Partners and receivers see your first name.</p>
          <form
            className="mt-6 space-y-4"
            onSubmit={(e) => {
              e.preventDefault();
              save.mutate();
            }}
          >
            <Field label="Full name" error={err?.fieldErrors.fullName}>
              <Input autoFocus value={name} onChange={(e) => setName(e.target.value)} placeholder="Anu Thomas" minLength={2} required />
            </Field>
            <Field label="Email (optional)" error={err?.fieldErrors.email}>
              <Input type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" />
            </Field>
            {err && !Object.keys(err.fieldErrors).length ? <p className="text-sm text-rose-500">{err.message}</p> : null}
            <Button type="submit" className="w-full" loading={save.isPending} disabled={name.trim().length < 2}>
              Continue
            </Button>
          </form>
        </Card>
      </motion.div>
    </div>
  );
}
