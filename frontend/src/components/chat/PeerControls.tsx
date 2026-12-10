import { useState } from 'react';
import { Shield, Wifi } from 'lucide-react';
import { usePeerStore } from '../../stores/peerStore';
import { useAuthStore } from '../../stores/authStore';
import { peerRuntime } from '../../service/chat/PeerRuntime';

export function PeerControls({ conversationId }: { conversationId: string }) {
  const enabled = usePeerStore(state => state.enabled);
  const owner = usePeerStore(state => state.owner);
  const directEnabled = usePeerStore(state => state.directEnabled);
  const links = usePeerStore(state => state.links);
  const entry = Object.values(links).find(value => value.link.conversationId === conversationId);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  if (!enabled) return null;

  const isDirect = entry?.state === 'CONNECTED' && entry.transport === 'direct';
  const isRelay = entry?.state === 'CONNECTED' && entry.transport === 'relay';
  const status = !owner
    ? 'Tab khác đang quản lý P2P; tin vẫn được lưu IndexedDB'
    : isRelay
      ? 'WebRTC Relay · Ẩn IP'
      : isDirect
        ? 'Mesh P2P Trực tiếp'
        : entry
          ? 'Đang bắt tay Mesh P2P…'
          : 'Sẵn sàng kết nối P2P khi gửi tin';

  const change = async (allowed: boolean) => {
    const version = useAuthStore.getState().sessionVersion;
    setPending(true);
    setError(null);
    try {
      await peerRuntime.consent(conversationId, allowed);
    } catch {
      if (useAuthStore.getState().sessionVersion === version) {
        setError('Chưa thể cập nhật tùy chọn kết nối. Hãy thử lại.');
      }
    } finally {
      if (useAuthStore.getState().sessionVersion === version) setPending(false);
    }
  };

  return (
    <div className="text-[11px] text-slate-600">
      <div className="flex items-center justify-between gap-2">
        <p role="status" aria-live="polite" className="inline-flex items-center gap-1.5 font-medium">
          {isRelay ? (
            <Shield className="h-3 w-3 text-emerald-600" aria-hidden="true" />
          ) : (
            <Wifi className={`h-3 w-3 ${isDirect ? 'text-blue-600' : 'text-slate-400'}`} aria-hidden="true" />
          )}
          <span className={isDirect ? 'text-blue-700' : isRelay ? 'text-emerald-700' : 'text-slate-500'}>
            {status}
          </span>
        </p>

        {(directEnabled || entry?.link.ownConsent) && entry && (
          <details className="relative">
            <summary className="cursor-pointer list-none rounded-lg px-2 py-0.5 text-[10px] font-semibold text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-800 focus-visible:outline-2 focus-visible:outline-orange-500">
              Quyền riêng tư
            </summary>
            <div className="mt-1.5 rounded-xl border border-slate-200 bg-slate-50/95 p-2.5 text-[11px] text-slate-600 shadow-xs">
              <label className="flex cursor-pointer items-start gap-2">
                <input
                  type="checkbox"
                  checked={entry.link.ownConsent}
                  disabled={!owner || pending}
                  onChange={event => void change(event.currentTarget.checked)}
                  className="mt-0.5 cursor-pointer accent-orange-500 focus-visible:outline-2 focus-visible:outline-orange-500"
                />
                <span>Cho phép P2P trực tiếp (bỏ chọn để ẩn IP qua Relay)</span>
              </label>
              {pending && <p role="status" className="mt-1 text-slate-400">Đang cập nhật…</p>}
            </div>
          </details>
        )}
      </div>
      {error && (
        <p role="alert" className="mt-1 text-rose-600">
          {error}
        </p>
      )}
    </div>
  );
}
