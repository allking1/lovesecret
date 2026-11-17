// Text length rules shared with the backend (SPEC §6, common/validation/Texts.java):
// strip surrounding whitespace, normalize to NFC, count code points.
// WHITESPACE must stay identical to Texts.WHITESPACE in Java.

const WHITESPACE =
  '\\t\\n\\u000B\\f\\r \\u0085\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF';
const EDGE_WHITESPACE = new RegExp(`^[${WHITESPACE}]+|[${WHITESPACE}]+$`, 'g');

export function normalizeText(text) {
  return text == null ? null : text.replace(EDGE_WHITESPACE, '').normalize('NFC');
}

export function textLength(text) {
  const normalized = normalizeText(text);
  return normalized == null ? 0 : [...normalized].length; // spread iterates by code point
}

export function isBlank(text) {
  return textLength(text) === 0;
}
