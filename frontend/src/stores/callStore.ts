import { create } from 'zustand';
import type { CallEndReason, CallMediaMode, CallPhase } from '../service/chat/callProtocol';

export type CallTransportType = 'direct' | 'relay' | 'unknown';

interface CallState {
  enabled: boolean;
  phase: CallPhase;
  callId: string | null;
  conversationId: string | null;
  partnerId: string | null;
  partnerName: string | null;
  mediaMode: CallMediaMode;
  isCaller: boolean;
  relayOnly: boolean;
  directAllowed: boolean;
  transportType: CallTransportType;
  localStream: MediaStream | null;
  remoteStream: MediaStream | null;
  localAudioEnabled: boolean;
  localVideoEnabled: boolean;
  remoteAudioEnabled: boolean;
  remoteVideoEnabled: boolean;
  connectedAt: number | null;
  endReason: CallEndReason | null;
  toastMessage: string | null;
  error: string | null;
  isMinimized: boolean;
  isInCallChatOpen: boolean;
  unreadInCallCount: number;
  setEnabled: (enabled: boolean) => void;
  setMinimized: (minimized: boolean) => void;
  setInCallChatOpen: (open: boolean) => void;
  bumpInCallUnread: () => void;
  clearToast: () => void;
  resetSession: (toastMessage?: string | null, endReason?: CallEndReason | null) => void;
}

export const useCallStore = create<CallState>(set => ({
  enabled: false,
  phase: 'IDLE',
  callId: null,
  conversationId: null,
  partnerId: null,
  partnerName: null,
  mediaMode: 'VIDEO',
  isCaller: false,
  relayOnly: false,
  directAllowed: true,
  transportType: 'unknown',
  localStream: null,
  remoteStream: null,
  localAudioEnabled: true,
  localVideoEnabled: true,
  remoteAudioEnabled: true,
  remoteVideoEnabled: true,
  connectedAt: null,
  endReason: null,
  toastMessage: null,
  error: null,
  isMinimized: false,
  isInCallChatOpen: false,
  unreadInCallCount: 0,
  setEnabled: enabled => set({ enabled }),
  setMinimized: isMinimized => set({ isMinimized }),
  setInCallChatOpen: isInCallChatOpen =>
    set(state => ({
      isInCallChatOpen,
      unreadInCallCount: isInCallChatOpen ? 0 : state.unreadInCallCount,
    })),
  bumpInCallUnread: () =>
    set(state => ({
      unreadInCallCount: state.isInCallChatOpen ? 0 : state.unreadInCallCount + 1,
    })),
  clearToast: () => set({ toastMessage: null, endReason: null }),
  resetSession: (toastMessage = null, endReason = null) =>
    set({
      phase: 'IDLE',
      callId: null,
      conversationId: null,
      partnerId: null,
      partnerName: null,
      mediaMode: 'VIDEO',
      isCaller: false,
      relayOnly: false,
      directAllowed: true,
      transportType: 'unknown',
      localStream: null,
      remoteStream: null,
      localAudioEnabled: true,
      localVideoEnabled: true,
      remoteAudioEnabled: true,
      remoteVideoEnabled: true,
      connectedAt: null,
      endReason,
      toastMessage,
      error: null,
      isMinimized: false,
      isInCallChatOpen: false,
      unreadInCallCount: 0,
    }),
}));
