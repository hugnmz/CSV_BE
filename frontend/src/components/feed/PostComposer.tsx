import { Camera } from 'lucide-react';
import { useAuthStore } from '../../stores/authStore';

export default function PostComposer({ onOpenModal }: { onOpenModal: () => void }) {
  const { user } = useAuthStore();

  return (
    <div
      onClick={onOpenModal}
      className="relative bg-white border border-slate-200/80 rounded-2xl p-3.5 sm:p-4 mb-6 shadow-xs hover:border-slate-300 hover:shadow-sm transition-all cursor-pointer font-sans group"
    >
      <div className="flex items-center gap-3">
        {/* Khung avatar ảnh nhỏ */}
        <div className="w-9 h-9 rounded-full border border-slate-200 bg-slate-100 flex-shrink-0 overflow-hidden shadow-2xs flex items-center justify-center text-xs font-semibold text-slate-600">
          {user?.avatarUrl ? (
            <img src={user.avatarUrl} alt="" className="w-full h-full object-cover" />
          ) : (
            user?.fullName ? user.fullName.charAt(0) : 'SV'
          )}
        </div>

        {/* Dòng chữ ghi chép */}
        <div className="flex-1 bg-slate-50 group-hover:bg-slate-100/70 border border-slate-100 rounded-xl px-4 py-2 text-xs sm:text-sm text-slate-400 transition-colors select-none truncate">
          Ghi chép mặt hàng muốn trao đổi...
        </div>

        {/* Nút máy ảnh */}
        <button
          type="button"
          className="p-2 rounded-xl text-slate-400 hover:text-slate-700 hover:bg-slate-100 transition-colors cursor-pointer"
        >
          <Camera className="w-4 h-4" />
        </button>
      </div>
    </div>
  );
}
