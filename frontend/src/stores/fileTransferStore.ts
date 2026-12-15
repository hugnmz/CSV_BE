import { create } from 'zustand';
import type { ChatAttachment } from '../api/chatAttachmentApi';
import type { UploadKind } from '../types/media.types';

export type FileStage =
  | 'HASHING'
  | 'UPLOADING'
  | 'SCANNING'
  | 'QUEUED'
  | 'OFFERED'
  | 'WAITING'
  | 'TRANSFERRING'
  | 'COMPLETE'
  | 'CANCELLED'
  | 'FAILED';

export interface FileTask {
  id: string;
  conversationId: string;
  filename: string;
  sizeBytes: number;
  direction: 'upload' | 'send' | 'receive';
  stage: FileStage;
  progress: number;
  mediaKind?: UploadKind;
  previewUrl?: string | null;
  file?: File;
  attachment?: ChatAttachment;
  error?: string;
}

interface State {
  tasks: Record<string, FileTask>;
  update: (task: FileTask) => void;
  remove: (id: string) => void;
  clear: () => void;
}

export const useFileTransferStore = create<State>((set) => ({
  tasks: {},
  update: (task) =>
    set((previous) => {
      const tasks = { ...previous.tasks, [task.id]: task };
      const terminal = Object.values(tasks).filter((value) =>
        ['COMPLETE', 'CANCELLED', 'FAILED', 'QUEUED'].includes(value.stage),
      );
      for (const old of terminal.slice(0, Math.max(0, terminal.length - 10))) {
        delete tasks[old.id];
      }
      return { tasks };
    }),
  remove: (id) =>
    set((previous) => {
      const tasks = { ...previous.tasks };
      delete tasks[id];
      return { tasks };
    }),
  clear: () => set({ tasks: {} }),
}));
