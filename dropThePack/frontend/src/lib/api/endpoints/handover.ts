import { http } from "../http";
import type { HandoverState, OtpSent, PackageCondition } from "../types";

const p = (id: string, suffix = "") => `/api/v1/handovers/${id}${suffix}`;

/** `/api/v1/handovers/{id}`: the code-and-photo ritual at every change of custody. */
export const handoverApi = {
  get: (id: string) => http.get<HandoverState>(p(id)),
  refreshCode: (id: string) => http.post<HandoverState>(p(id, "/code/refresh")),
  verify: (id: string, code: string) => http.post<HandoverState>(p(id, "/verify"), { code }),
  recordCondition: (
    id: string,
    input: { condition: PackageCondition; notes?: string; photoMediaIds: string[]; issuePhotoMediaIds?: string[] },
  ) => http.post<HandoverState>(p(id, "/condition"), { issuePhotoMediaIds: [], ...input }),
  confirm: (id: string) => http.post<HandoverState>(p(id, "/confirm")),
  closingPhoto: (id: string, mediaId: string) => http.post<HandoverState>(p(id, "/closing-photo"), { mediaId }),
  sendOtp: (id: string) => http.post<OtpSent>(p(id, "/otp")),
  deliver: (id: string, code: string) => http.post<HandoverState>(p(id, "/deliver"), { code }),
  receiverUnavailable: (id: string, notes?: string, photoMediaId?: string) =>
    http.post<HandoverState>(p(id, "/receiver-unavailable"), { notes, photoMediaId }),
};
