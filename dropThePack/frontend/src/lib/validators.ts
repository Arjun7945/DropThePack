/** Indian mobile numbers in E.164 (+91XXXXXXXXXX). Accepts spaces, dashes, a leading 0 or 91. */
export function normalizePhone(input: string): string | null {
  const digits = input.replace(/[^\d+]/g, "");
  let d = digits.startsWith("+") ? digits.slice(1) : digits;
  if (d.length === 11 && d.startsWith("0")) d = d.slice(1);
  if (d.length === 12 && d.startsWith("91")) d = d.slice(2);
  if (!/^[6-9]\d{9}$/.test(d)) return null;
  return `+91${d}`;
}

export const VEHICLE_REG = /^$|^[A-Za-z]{2}[ -]?[0-9]{1,2}[ -]?[A-Za-z]{0,3}[ -]?[0-9]{1,4}$/;
export const GSTIN = /^$|^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
export const UPI_ID = /^[\w.-]{2,}@[a-zA-Z]{2,}$/;
export const IFSC = /^[A-Z]{4}0[A-Z0-9]{6}$/;
