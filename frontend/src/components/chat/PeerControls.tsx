import { useState } from 'react';
import { Shield } from 'lucide-react';
import { usePeerStore } from '../../stores/peerStore';
import { useAuthStore } from '../../stores/authStore';
import { peerRuntime } from '../../service/chat/PeerRuntime';
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '../ui';

export function PeerControls({ conversationId }: { conversationId: string }) {
  const enabled = usePeerStore((state) => state.enabled);
  const owner = usePeerStore((state) => state.owner);
  const directEnabled = usePeerStore((state) => state.directEnabled);
  const links = usePeerStore((state) => state.links);
  const entry = Object.values(links).find((value) => value.link.conversationId === conversationId);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!enabled || !entry || (!directEnabled && !entry.link.ownConsent)) {
    return null;
  }

  // Khi bỏ chọn ownConsent -> chế độ tăng cường quyền riêng tư đang bật
  const enhancedPrivacy = !entry.link.ownConsent;

  const togglePrivacy = async (enableEnhancedPrivacy: boolean) => {
    const version = useAuthStore.getState().sessionVersion;
    setPending(true);
    setError(null);
    try {
      await peerRuntime.consent(conversationId, !enableEnhancedPrivacy);
    } catch {
      if (useAuthStore.getState().sessionVersion === version) {
        setError('Chưa thể cập nhật lúc này. Vui lòng thử lại.');
      }
    } finally {
      if (useAuthStore.getState().sessionVersion === version) setPending(false);
    }
  };

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <button
          type="button"
          aria-label="Quyền riêng tư"
          title="Quyền riêng tư"
          className={`flex h-9 w-9 items-center justify-center rounded-lg transition-colors ${
            enhancedPrivacy
              ? 'bg-emerald-50 text-emerald-600 hover:bg-emerald-100'
              : 'text-slate-500 hover:bg-slate-100 hover:text-slate-800'
          }`}
        >
          <Shield className="h-4 w-4" aria-hidden="true" />
        </button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-64 p-2.5">
        <DropdownMenuLabel className="px-1 py-0.5 text-xs font-semibold text-slate-800">
          Quyền riêng tư
        </DropdownMenuLabel>
        <DropdownMenuSeparator className="my-2" />
        <label className="flex cursor-pointer items-start gap-2.5 rounded-lg p-1 text-xs text-slate-600 hover:bg-slate-50">
          <input
            type="checkbox"
            checked={enhancedPrivacy}
            disabled={!owner || pending}
            onChange={(event) => void togglePrivacy(event.currentTarget.checked)}
            className="mt-0.5 h-4 w-4 cursor-pointer accent-orange-600"
          />
          <span className="leading-relaxed">
            <span className="block font-semibold text-slate-800">Tăng cường quyền riêng tư</span>
            <span className="block text-[11px] text-slate-500">
              Bảo vệ thông tin kết nối khi trò chuyện.
            </span>
          </span>
        </label>
        {pending && <p className="mt-1.5 px-1 text-[11px] text-slate-400">Đang cập nhật...</p>}
        {error && (
          <p role="alert" className="mt-1.5 px-1 text-[11px] text-rose-600">
            {error}
          </p>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
