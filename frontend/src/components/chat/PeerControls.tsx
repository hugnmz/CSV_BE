import { useState } from 'react';
import { usePeerStore } from '../../stores/peerStore';
import { useAuthStore } from '../../stores/authStore';
import { peerRuntime } from '../../service/chat/PeerRuntime';

/** Hiển thị transport thật; consent direct luôn là một hành động opt-in rõ ràng. */
export function PeerControls({ conversationId }: { conversationId: string }) {
  const enabled = usePeerStore(state => state.enabled);
  const owner = usePeerStore(state => state.owner);
  const directEnabled = usePeerStore(state => state.directEnabled);
  const links = usePeerStore(state => state.links);
  const entry = Object.values(links).find(value => value.link.conversationId === conversationId);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  if (!enabled) return null;

  const status = !owner ? 'Tab khác đang quản lý kết nối; tin vẫn được xếp hàng'
    : entry?.state === 'CONNECTED' ? entry.transport === 'relay'
      ? 'WebRTC qua relay · Ẩn IP khỏi người chat' : 'WebRTC trực tiếp'
      : entry ? 'Đang kết nối WebRTC · Chat qua máy chủ vẫn hoạt động' : 'Chat qua máy chủ';

  const change = async (allowed: boolean) => {
    const version = useAuthStore.getState().sessionVersion;
    setPending(true); setError(null);
    try { await peerRuntime.consent(conversationId, allowed); }
    catch {
      if (useAuthStore.getState().sessionVersion === version) setError(allowed
        ? 'Chưa thể cập nhật lựa chọn. Bạn có thể thử lại.'
        : 'Đã đóng đường trực tiếp trên tab này; máy chủ chưa xác nhận thu hồi. Hãy thử lại.');
    } finally { if (useAuthStore.getState().sessionVersion === version) setPending(false); }
  };

  return <div className="mt-2 text-[11px] text-slate-300">
    <p role="status" aria-live="polite">{status}</p>
    {(directEnabled || entry?.link.ownConsent) && <details className="mt-1">
      <summary className="cursor-pointer rounded py-1 focus-visible:outline-2 focus-visible:outline-orange-400">
        Quyền riêng tư kết nối
      </summary>
      <p className="mt-1 leading-relaxed">Kết nối trực tiếp có thể để người chat biết địa chỉ IP của bạn.
        Chỉ bật khi cả hai đồng ý. Thu hồi sẽ tạo lại kết nối qua relay; IP đã lộ không thể thu hồi.</p>
      <label className="mt-2 flex min-h-8 items-start gap-2">
        <input type="checkbox" checked={entry?.link.ownConsent ?? false}
          disabled={!owner || !entry || pending || (!directEnabled && !entry.link.ownConsent)}
          onChange={event => void change(event.currentTarget.checked)}
          className="mt-0.5 accent-orange-500 focus-visible:outline-2 focus-visible:outline-orange-400" />
        <span>Tôi đồng ý cho phép kết nối trực tiếp với người này trong phiên hiện tại</span>
      </label>
      {entry?.link.ownConsent && !entry.link.peerConsent && <p className="mt-1">Đang chờ người còn lại đồng ý; vẫn dùng relay.</p>}
      {pending && <p role="status">Đang cập nhật…</p>}
    </details>}
    {error && <p role="alert" className="mt-1 text-rose-300">{error}</p>}
  </div>;
}
