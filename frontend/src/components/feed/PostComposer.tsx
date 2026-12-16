import { Camera } from 'lucide-react';
import { useAuthStore } from '../../stores/authStore';
import { Avatar } from '../ui';

export default function PostComposer({ onOpenModal }: { onOpenModal: () => void }) {
  const { user } = useAuthStore();

  return (
    <button
      type="button"
      onClick={onOpenModal}
      className="group flex w-full items-center gap-3 rounded-xl border border-slate-200/80 bg-white p-3.5 text-left shadow-2xs transition-colors hover:border-slate-300 sm:p-4"
    >
      <Avatar src={user?.avatarUrl} name={user?.fullName ?? 'Sinh viên'} size="sm" />

      <span className="flex-1 truncate rounded-lg border border-slate-200/70 bg-slate-50 px-3.5 py-2.5 text-sm text-slate-500 transition-colors group-hover:bg-slate-100/80">
        Bạn muốn đăng bán hoặc tìm gì hôm nay?
      </span>

      <span
        aria-hidden="true"
        className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg text-slate-400 transition-colors group-hover:bg-orange-50 group-hover:text-orange-600"
      >
        <Camera className="h-5 w-5" />
      </span>
    </button>
  );
}
