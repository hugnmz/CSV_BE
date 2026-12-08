import { useEffect, useRef, useState } from 'react';
import { Download, FileText, Paperclip, X } from 'lucide-react';
import { useFileTransferStore, type FileStage } from '../../stores/fileTransferStore';
import { useChatRuntimeStore } from '../../stores/chatRuntimeStore';
import { chatFileService, isChatMediaPipelineEnabled } from '../../service/chat/ChatFileService';
import { peerRuntime } from '../../service/chat/PeerRuntime';
import { MAX_FILE_BYTES } from '../../api/chatAttachmentApi';
import { validateMediaFile } from '../../types/media.types';

const labels: Record<FileStage, string> = {
  HASHING: 'Đang kiểm tra file', UPLOADING: 'Đang tải lên', SCANNING: 'Đang kiểm tra an toàn',
  QUEUED: 'Đã xếp hàng gửi', OFFERED: 'Có file được gửi tới', WAITING: 'Đang chờ nhận',
  TRANSFERRING: 'Đang truyền', COMPLETE: 'Đã truyền xong', CANCELLED: 'Đã hủy', FAILED: 'Chưa gửi được',
};
const terminal = new Set<FileStage>(['COMPLETE', 'CANCELLED', 'FAILED', 'QUEUED']);

export function ChatFileButton({ conversationId }: { conversationId: string }) {
  const enabled = useChatRuntimeStore(state => state.attachments);
  const input = useRef<HTMLInputElement>(null);
  const [error, setError] = useState('');
  if (!enabled) return null;
  const newPipeline = isChatMediaPipelineEnabled();
  const limitHint = newPipeline
    ? 'Chọn ảnh (10 MiB), tài liệu (20 MiB) hoặc video (100 MiB)'
    : 'Chọn file, tối đa 10 MiB';
  return <div>
    <input ref={input} type="file" tabIndex={-1} className="sr-only" aria-label={limitHint} onChange={event => {
      const file = event.target.files?.[0]; event.target.value = ''; setError('');
      if (!file) return;
      if (newPipeline) {
        const check = validateMediaFile(file);
        if (!check.ok) { setError(check.message); return; }
      } else if (file.size > MAX_FILE_BYTES) {
        setError('File không được lớn hơn 10 MiB.'); return;
      }
      void chatFileService.send(conversationId, file).catch(() => setError('Chưa thể gửi thêm file. Hãy chờ lượt đang truyền.'));
    }} />
    <button type="button" aria-label={limitHint} title={limitHint} onClick={() => input.current?.click()}
      className="flex min-h-9 min-w-9 items-center justify-center rounded-xl text-slate-300 hover:bg-slate-800 focus-visible:outline-2 focus-visible:outline-orange-400">
      <Paperclip aria-hidden="true" className="size-4" />
    </button>
    {error && <p role="alert" className="text-xs text-rose-400">{error}</p>}
  </div>;
}

export function ChatFileTransfers({ conversationId }: { conversationId: string }) {
  const tasks = useFileTransferStore(state => state.tasks);
  const rows = Object.values(tasks).filter(task => task.conversationId === conversationId);
  if (!rows.length) return null;
  return <ul className="max-h-36 shrink-0 space-y-2 overflow-y-auto border-t border-slate-800 px-3 py-2" aria-label="Tiến độ file">
    {rows.map(task => <li key={task.id} className="rounded-xl bg-slate-900 p-2 text-xs text-slate-200">
      <div className="flex items-center gap-2">
        <FileText aria-hidden="true" className="size-4 shrink-0 text-orange-400" />
        <span className="min-w-0 flex-1 truncate" title={task.filename}>{task.filename}</span>
        <button type="button" aria-label={`${terminal.has(task.stage) ? 'Ẩn' : 'Hủy'} ${task.filename}`}
          onClick={() => terminal.has(task.stage) ? useFileTransferStore.getState().remove(task.id) : chatFileService.cancel(task.id)}
          className="flex min-h-8 min-w-8 items-center justify-center rounded-lg hover:bg-slate-800 focus-visible:outline-2 focus-visible:outline-orange-400">
          <X aria-hidden="true" className="size-3.5" />
        </button>
      </div>
      <p role="status" className="text-slate-300">{labels[task.stage]}</p>
      {task.stage === 'OFFERED' && <button type="button" onClick={() => peerRuntime.acceptFile(task.id)}
        className="mt-1 min-h-8 rounded-lg bg-orange-500 px-3 font-medium text-white focus-visible:outline-2 focus-visible:outline-orange-300">Nhận file</button>}
      {['UPLOADING', 'TRANSFERRING'].includes(task.stage) && <progress aria-label={labels[task.stage]}
        value={task.progress} max={1} className="mt-1 h-1.5 w-full accent-orange-500" />}
      {task.error && <p role="alert" className="mt-1 text-rose-400">{task.error}</p>}
    </li>)}
  </ul>;
}

export function ChatAttachmentMessage({ id, filename }: { id: string; filename: string }) {
  const [busy, setBusy] = useState(false), [error, setError] = useState('');
  const request = useRef<AbortController | undefined>(undefined);
  useEffect(() => () => request.current?.abort(), [id]);
  return <div>
    <p className="flex items-center gap-1.5 break-all"><FileText aria-hidden="true" className="size-4 shrink-0" />{filename}</p>
    <button type="button" disabled={busy} onClick={() => {
      request.current?.abort(); const controller = new AbortController(); request.current = controller;
      setBusy(true); setError('');
      void chatFileService.download(id, controller.signal).then(result => {
        if (controller.signal.aborted) return;
        const url = URL.createObjectURL(new Blob([result.bytes], { type: 'application/octet-stream' }));
        const link = document.createElement('a'); link.href = url; link.download = result.attachment.filename;
        document.body.appendChild(link); link.click(); link.remove(); setTimeout(() => URL.revokeObjectURL(url), 1000);
      }).catch(() => { if (!controller.signal.aborted) setError('Chưa tải được file đã xác minh. Hãy thử lại.'); })
        .finally(() => { if (!controller.signal.aborted) setBusy(false); });
    }} className="mt-1 flex min-h-8 items-center gap-1.5 rounded-lg px-2 underline focus-visible:outline-2 disabled:opacity-50">
      <Download aria-hidden="true" className="size-3.5" />{busy ? 'Đang tải...' : 'Tải file'}
    </button>
    {error && <p role="alert" className="mt-1 text-xs">{error}</p>}
  </div>;
}
