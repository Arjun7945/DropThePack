import { http } from "../http";
import type { OtpChallenge, SessionTokens } from "../types";

/** `/api/v1/auth/*`: phone OTP sign-in and logout. Token refresh lives in http.ts. */
export const authApi = {
  requestOtp: (phone: string) => http.post<OtpChallenge>("/api/v1/auth/otp/request", { phone }, { auth: false }),
  verifyOtp: (input: { phone: string; challengeId: string; code: string; fullName?: string }) =>
    http.post<SessionTokens>("/api/v1/auth/otp/verify", input, { auth: false }),
  logout: (refreshToken: string) => http.post<void>("/api/v1/auth/logout", { refreshToken }, { auth: false }),
};
