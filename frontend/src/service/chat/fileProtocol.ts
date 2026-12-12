import { isUuid } from './chatValidation';

export const MAX_FILE_BYTES = 100 * 1024 * 1024;
export const FILE_CHUNK_BYTES = 16384;
const HEADER_BYTES = 32;
const MAGIC = 0x43534631;
export function encodeFileChunk(id: string, offset: number, payload: ArrayBuffer): ArrayBuffer {
  if (!isUuid(id) || !Number.isSafeInteger(offset) || offset < 0 || offset > MAX_FILE_BYTES
    || payload.byteLength < 1 || payload.byteLength > FILE_CHUNK_BYTES) throw new Error('INVALID_FILE_CHUNK');
  const frame = new ArrayBuffer(HEADER_BYTES + payload.byteLength);
  const view = new DataView(frame); view.setUint32(0, MAGIC);
  const hex = id.replaceAll('-', '');
  for (let i = 0; i < 16; i++) view.setUint8(4 + i, Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16));
  view.setUint32(20, offset); view.setUint32(24, payload.byteLength);
  new Uint8Array(frame, HEADER_BYTES).set(new Uint8Array(payload));
  return frame;
}
export function decodeFileChunk(raw: unknown): { id: string; offset: number; payload: Uint8Array } {
  if (!(raw instanceof ArrayBuffer) || raw.byteLength < HEADER_BYTES + 1
    || raw.byteLength > HEADER_BYTES + FILE_CHUNK_BYTES) throw new Error('INVALID_FILE_CHUNK');
  const view = new DataView(raw);
  if (view.getUint32(0) !== MAGIC || view.getUint32(28) !== 0
    || view.getUint32(24) !== raw.byteLength - HEADER_BYTES || view.getUint32(20) > MAX_FILE_BYTES) {
    throw new Error('INVALID_FILE_CHUNK');
  }
  const hex = Array.from(new Uint8Array(raw, 4, 16)).map(value => value.toString(16).padStart(2, '0')).join('');
  const id = `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  return { id, offset: view.getUint32(20), payload: new Uint8Array(raw, HEADER_BYTES) };
}
