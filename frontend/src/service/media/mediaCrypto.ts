// Tiện ích tiền xử lý file phía client:
// 1. Hash SHA-256 theo từng chunk 2 MiB (tránh đọc toàn bộ video 100 MiB vào RAM trên UI thread).
// 2. Resize & nén ảnh bài đăng (cạnh dài <= 1920px, mục tiêu ~1 MiB); giữ nguyên ảnh gốc nếu là Chat.

const SUBTLE_FAST_THRESHOLD = 4 * 1024 * 1024; // <= 4 MiB dùng thẳng Web Crypto phần cứng
const HASH_CHUNK_BYTES = 2 * 1024 * 1024;
const LISTING_IMAGE_MAX_EDGE = 1920;
const LISTING_IMAGE_TARGET_BYTES = Math.round(1.5 * 1024 * 1024);

// Hằng số chuẩn FIPS 180-4 cho SHA-256 streaming
const K = new Uint32Array([
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
  0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
  0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
  0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
  0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
  0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
  0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
]);

export class IncrementalSha256 {
  private h0 = 0x6a09e667;
  private h1 = 0xbb67ae85;
  private h2 = 0x3c6ef372;
  private h3 = 0xa54ff53a;
  private h4 = 0x510e527f;
  private h5 = 0x9b05688c;
  private h6 = 0x1f83d9ab;
  private h7 = 0x5be0cd19;
  private readonly block = new Uint8Array(64);
  private readonly w = new Uint32Array(64);
  private blockLen = 0;
  private totalBytes = 0;

  update(data: Uint8Array): void {
    let offset = 0;
    this.totalBytes += data.length;

    if (this.blockLen > 0) {
      const take = Math.min(64 - this.blockLen, data.length);
      this.block.set(data.subarray(0, take), this.blockLen);
      this.blockLen += take;
      offset += take;
      if (this.blockLen === 64) {
        this.compress(this.block, 0);
        this.blockLen = 0;
      }
    }

    while (offset + 64 <= data.length) {
      this.compress(data, offset);
      offset += 64;
    }

    if (offset < data.length) {
      const rem = data.length - offset;
      this.block.set(data.subarray(offset), 0);
      this.blockLen = rem;
    }
  }

  digestHex(): string {
    const bitLenHi = Math.floor((this.totalBytes * 8) / 0x100000000);
    const bitLenLo = (this.totalBytes * 8) >>> 0;

    this.block[this.blockLen++] = 0x80;
    if (this.blockLen > 56) {
      this.block.fill(0, this.blockLen, 64);
      this.compress(this.block, 0);
      this.blockLen = 0;
    }
    this.block.fill(0, this.blockLen, 56);

    const view = new DataView(this.block.buffer);
    view.setUint32(56, bitLenHi, false);
    view.setUint32(60, bitLenLo, false);
    this.compress(this.block, 0);

    const state = [this.h0, this.h1, this.h2, this.h3, this.h4, this.h5, this.h6, this.h7];
    return state.map((v) => (v >>> 0).toString(16).padStart(8, '0')).join('');
  }

  private compress(buf: Uint8Array, offset: number): void {
    const w = this.w;
    for (let i = 0; i < 16; i++) {
      const j = offset + i * 4;
      w[i] = ((buf[j] << 24) | (buf[j + 1] << 16) | (buf[j + 2] << 8) | buf[j + 3]) >>> 0;
    }
    for (let i = 16; i < 64; i++) {
      const s0 = ((w[i - 15] >>> 7) | (w[i - 15] << 25)) ^ ((w[i - 15] >>> 18) | (w[i - 15] << 14)) ^ (w[i - 15] >>> 3);
      const s1 = ((w[i - 2] >>> 17) | (w[i - 2] << 15)) ^ ((w[i - 2] >>> 19) | (w[i - 2] << 13)) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0;
    }

    let a = this.h0, b = this.h1, c = this.h2, d = this.h3;
    let e = this.h4, f = this.h5, g = this.h6, h = this.h7;

    for (let i = 0; i < 64; i++) {
      const S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
      const ch = (e & f) ^ (~e & g);
      const temp1 = (h + S1 + ch + K[i] + w[i]) >>> 0;
      const S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const temp2 = (S0 + maj) >>> 0;

      h = g; g = f; f = e; e = (d + temp1) >>> 0;
      d = c; c = b; b = a; a = (temp1 + temp2) >>> 0;
    }

    this.h0 = (this.h0 + a) >>> 0;
    this.h1 = (this.h1 + b) >>> 0;
    this.h2 = (this.h2 + c) >>> 0;
    this.h3 = (this.h3 + d) >>> 0;
    this.h4 = (this.h4 + e) >>> 0;
    this.h5 = (this.h5 + f) >>> 0;
    this.h6 = (this.h6 + g) >>> 0;
    this.h7 = (this.h7 + h) >>> 0;
  }
}

// Tính SHA-256 cho File/Blob theo chunk để an toàn bộ nhớ cho video 100 MiB
export async function computeFileSha256(file: Blob, signal?: AbortSignal): Promise<string> {
  if (signal?.aborted) throw new DOMException('Aborted', 'AbortError');

  // Với file nhỏ (<= 4 MiB) dùng Web Crypto API phần cứng cho tốc độ tức thì
  if (file.size <= SUBTLE_FAST_THRESHOLD && typeof crypto !== 'undefined' && crypto.subtle) {
    const buffer = await file.arrayBuffer();
    if (signal?.aborted) throw new DOMException('Aborted', 'AbortError');
    const hash = await crypto.subtle.digest('SHA-256', buffer);
    return Array.from(new Uint8Array(hash))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');
  }

  // Với file lớn (> 4 MiB): đọc từng chunk 2 MiB và nhường event loop giữa các chunk để UI không giật
  const hasher = new IncrementalSha256();
  for (let offset = 0; offset < file.size; offset += HASH_CHUNK_BYTES) {
    if (signal?.aborted) throw new DOMException('Aborted', 'AbortError');
    const slice = file.slice(offset, Math.min(offset + HASH_CHUNK_BYTES, file.size));
    const buf = await slice.arrayBuffer();
    hasher.update(new Uint8Array(buf));
    await new Promise<void>((resolve) => setTimeout(resolve, 0));
  }
  return hasher.digestHex();
}

// Tiền xử lý ảnh nhẹ phía client: chỉ resize/nén WebP khi cạnh dài > 1920px hoặc > 1.5 MiB
// Ưu tiên OffscreenCanvas + image/webp (fallback JPEG nếu trình duyệt cũ không hỗ trợ WebP).
export async function optimizeListingImage(file: File): Promise<File> {
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    return file;
  }
  if (typeof createImageBitmap !== 'function') {
    return file;
  }

  try {
    const bitmap = await createImageBitmap(file);
    try {
      const { width, height } = bitmap;
      const longest = Math.max(width, height);
      const needsResize = longest > LISTING_IMAGE_MAX_EDGE;
      const needsCompress = file.size > LISTING_IMAGE_TARGET_BYTES;

      if (!needsResize && !needsCompress) {
        return file;
      }

      const scale = needsResize ? LISTING_IMAGE_MAX_EDGE / longest : 1;
      const targetW = Math.max(1, Math.round(width * scale));
      const targetH = Math.max(1, Math.round(height * scale));

      let blob: Blob | null = null;
      let outMime: 'image/webp' | 'image/jpeg' = 'image/webp';

      if (typeof OffscreenCanvas !== 'undefined') {
        const offscreen = new OffscreenCanvas(targetW, targetH);
        const ctx = offscreen.getContext('2d');
        if (ctx) {
          ctx.drawImage(bitmap, 0, 0, targetW, targetH);
          try {
            const candidate = await offscreen.convertToBlob({ type: 'image/webp', quality: 0.85 });
            if (candidate.type === 'image/webp') {
              blob = candidate;
            }
          } catch {
            // Fallback sang JPEG bên dưới
          }
          if (!blob) {
            outMime = 'image/jpeg';
            ctx.fillStyle = '#ffffff';
            ctx.fillRect(0, 0, targetW, targetH);
            ctx.drawImage(bitmap, 0, 0, targetW, targetH);
            blob = await offscreen.convertToBlob({ type: 'image/jpeg', quality: 0.85 });
          }
        }
      } else if (typeof document !== 'undefined') {
        const canvas = document.createElement('canvas');
        canvas.width = targetW;
        canvas.height = targetH;
        const ctx = canvas.getContext('2d');
        if (!ctx) return file;
        ctx.drawImage(bitmap, 0, 0, targetW, targetH);
        const webpBlob = await canvasToBlob(canvas, 'image/webp', 0.85);
        if (webpBlob && webpBlob.type === 'image/webp') {
          blob = webpBlob;
        } else {
          outMime = 'image/jpeg';
          ctx.fillStyle = '#ffffff';
          ctx.fillRect(0, 0, targetW, targetH);
          ctx.drawImage(bitmap, 0, 0, targetW, targetH);
          blob = await canvasToBlob(canvas, 'image/jpeg', 0.85);
        }
      }

      if (!blob || (!needsResize && blob.size >= file.size)) {
        return file;
      }

      const ext = outMime === 'image/webp' ? 'webp' : 'jpg';
      const baseName = file.name.replace(/\.[^.]+$/, '');
      return new File([blob], `${baseName}.${ext}`, { type: outMime, lastModified: Date.now() });
    } finally {
      bitmap.close();
    }
  } catch {
    return file;
  }
}

function canvasToBlob(canvas: HTMLCanvasElement, mime: string, quality: number): Promise<Blob | null> {
  return new Promise((resolve) => canvas.toBlob((blob) => resolve(blob), mime, quality));
}
