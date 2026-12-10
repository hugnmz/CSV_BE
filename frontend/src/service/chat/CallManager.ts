import type { Conversation } from '../../types/chat.types';
import { useCallStore } from '../../stores/callStore';
import { callBus } from './CallBus';
import { realtimeSession } from './RealtimeSession';
import { callSoundEffects } from './CallSoundEffects';
import { chatOutboxService } from './ChatOutboxService';
import {
  callApi,
  type AcceptedPayload,
  type CallEndReason,
  type CallEvent,
  type CallMediaMode,
  type EndedPayload,
  type GlareLosePayload,
  type IceForwardPayload,
  type IncomingCallPayload,
  type MediaStatePayload,
} from './callProtocol';

const VIDEO_MAX_BITRATE = 1_200_000;

const END_MESSAGES: Partial<Record<CallEndReason, string>> = {
  BUSY: 'Người nhận hiện đang bận cuộc gọi khác.',
  PEER_OFFLINE: 'Người nhận hiện đang ngoại tuyến.',
  REJECTED: 'Cuộc gọi đã bị từ chối.',
  TIMEOUT: 'Không có phản hồi từ người nhận.',
  DISCONNECTED: 'Cuộc gọi kết thúc do mất kết nối.',
  FAILED: 'Không thể thiết lập đường truyền cuộc gọi.',
};

export class CallManager {
  private accountId: string | null = null;
  private unsubscribeBus?: () => void;
  private unregisterAttachment?: () => void;
  private pageHideHandler?: () => void;
  private abortController?: AbortController;

  private pc: RTCPeerConnection | null = null;
  private localStream: MediaStream | null = null;
  private activeCallId: string | null = null;
  private accepted = false;
  private pendingIncoming: IncomingCallPayload | null = null;
  private pendingLocalIce: RTCIceCandidateInit[] = [];
  private pendingRemoteIce: RTCIceCandidateInit[] = [];
  private toastTimer?: ReturnType<typeof setTimeout>;

  start(accountId: string): () => void {
    this.stop();
    this.accountId = accountId;
    this.unregisterAttachment = realtimeSession.registerAttachment(callBus);
    this.unsubscribeBus = callBus.onEvent(event => this.handleEvent(event));
    this.pageHideHandler = () => {
      if (this.activeCallId && callBus.ready) {
        void callBus.request('end', { callId: this.activeCallId, reason: 'DISCONNECTED' }).catch(() => {});
      }
      this.cleanup();
    };
    window.addEventListener('pagehide', this.pageHideHandler);
    return () => {
      if (this.accountId === accountId) this.stop();
    };
  }

  stop(): void {
    this.unsubscribeBus?.();
    this.unsubscribeBus = undefined;
    this.unregisterAttachment?.();
    this.unregisterAttachment = undefined;
    if (this.pageHideHandler) {
      window.removeEventListener('pagehide', this.pageHideHandler);
      this.pageHideHandler = undefined;
    }
    this.cleanup();
    this.accountId = null;
  }

  async startCall(
    conversation: Conversation,
    mediaMode: CallMediaMode,
    options?: { relayOnly?: boolean }
  ): Promise<void> {
    const store = useCallStore.getState();
    if (!store.enabled || store.phase !== 'IDLE' || !callBus.ready) return;

    const callId = crypto.randomUUID();
    const relayOnly = options?.relayOnly === true;
    const controller = new AbortController();
    this.abortController = controller;
    this.activeCallId = callId;
    this.accepted = true;
    this.pendingLocalIce = [];
    this.pendingRemoteIce = [];

    useCallStore.setState({
      phase: 'OUTGOING',
      callId,
      conversationId: conversation.id,
      partnerId: conversation.partnerId,
      partnerName: conversation.partnerName,
      mediaMode,
      isCaller: true,
      relayOnly,
      directAllowed: !relayOnly,
      localAudioEnabled: true,
      localVideoEnabled: mediaMode === 'VIDEO',
      remoteAudioEnabled: true,
      remoteVideoEnabled: mediaMode === 'VIDEO',
      error: null,
      toastMessage: null,
    });

    try {
      const [stream, credentials] = await Promise.all([
        this.acquireMedia(mediaMode),
        callApi.issueCredentials(conversation.id, relayOnly, controller.signal),
      ]);

      if (this.activeCallId !== callId || controller.signal.aborted) {
        this.stopStream(stream);
        return;
      }

      this.localStream = stream;
      useCallStore.setState({ localStream: stream });

      const pc = this.createPeerConnection(credentials.iceServers, credentials.iceTransportPolicy, callId, true);
      this.pc = pc;

      for (const track of stream.getTracks()) {
        pc.addTrack(track, stream);
      }
      await this.applyVideoBitrateCap(pc);

      const offer = await pc.createOffer();
      if (this.activeCallId !== callId) return;
      await pc.setLocalDescription(offer);
      if (this.activeCallId !== callId || !pc.localDescription?.sdp) return;

      callSoundEffects.playRingback();
      const response = await callBus.request('invite', {
        callId,
        conversationId: conversation.id,
        mediaMode,
        relayOnly,
        sdpOffer: pc.localDescription.sdp,
      });

      if (this.activeCallId !== callId) return;

      if (response.type === 'RINGING') {
        this.flushPendingLocalIce(callId);
      } else if (response.type === 'GLARE_LOSE') {
        this.handleGlareLose(response.payload as GlareLosePayload);
      } else if (response.type === 'ENDED') {
        this.handleEnded(response.payload as EndedPayload);
      }
    } catch {
      if (this.activeCallId === callId) {
        this.finishWithToast('Không thể khởi tạo cuộc gọi. Kiểm tra quyền Micro/Camera.', 'FAILED');
      }
    }
  }

  async acceptCall(options?: { relayOnly?: boolean }): Promise<void> {
    const incoming = this.pendingIncoming;
    const store = useCallStore.getState();
    if (!incoming || store.phase !== 'INCOMING' || this.activeCallId !== incoming.callId) return;

    const relayOnly = options?.relayOnly === true;
    useCallStore.setState({
      phase: 'CONNECTING',
      relayOnly,
      directAllowed: incoming.directAllowed && !relayOnly,
      error: null,
    });
    callSoundEffects.stopAll();

    try {
      const stream =
        this.localStream && this.streamMatchesMode(this.localStream, incoming.mediaMode)
          ? this.localStream
          : await this.acquireMedia(incoming.mediaMode);

      if (this.activeCallId !== incoming.callId) {
        this.stopStream(stream);
        return;
      }

      this.localStream = stream;
      useCallStore.setState({
        localStream: stream,
        localAudioEnabled: true,
        localVideoEnabled: incoming.mediaMode === 'VIDEO',
      });

      let pc = this.pc;
      if (!pc || (relayOnly && incoming.directAllowed)) {
        pc?.close();
        this.pendingLocalIce = [];
        pc = this.createPeerConnection(
          incoming.credentials.iceServers,
          relayOnly ? 'relay' : incoming.credentials.iceTransportPolicy,
          incoming.callId,
          false
        );
        this.pc = pc;
        await pc.setRemoteDescription({ type: 'offer', sdp: incoming.sdpOffer });
        await this.flushPendingRemoteIce();
      }

      for (const track of stream.getTracks()) {
        pc.addTrack(track, stream);
      }
      await this.applyVideoBitrateCap(pc);

      const answer = await pc.createAnswer();
      if (this.activeCallId !== incoming.callId) return;
      await pc.setLocalDescription(answer);
      if (this.activeCallId !== incoming.callId || !pc.localDescription?.sdp) return;

      this.accepted = true;
      await callBus.request('accept', {
        callId: incoming.callId,
        relayOnly,
        sdpAnswer: pc.localDescription.sdp,
      });

      if (this.activeCallId !== incoming.callId) return;
      this.flushPendingLocalIce(incoming.callId);
    } catch {
      if (this.activeCallId === incoming.callId) {
        void this.endActiveCall('FAILED');
      }
    }
  }

  async rejectCall(): Promise<void> {
    await this.endActiveCall('REJECTED');
  }

  async cancelCall(): Promise<void> {
    await this.endActiveCall('CANCELLED');
  }

  async hangup(): Promise<void> {
    await this.endActiveCall('COMPLETED');
  }

  toggleAudio(): void {
    const stream = this.localStream;
    const state = useCallStore.getState();
    if (!stream || !state.callId) return;
    const next = !state.localAudioEnabled;
    for (const track of stream.getAudioTracks()) {
      track.enabled = next;
    }
    useCallStore.setState({ localAudioEnabled: next });
    if (state.phase === 'CONNECTED') {
      void callBus
        .request('media-state', {
          callId: state.callId,
          audioEnabled: next,
          videoEnabled: state.localVideoEnabled,
        })
        .catch(() => {});
    }
  }

  toggleVideo(): void {
    const stream = this.localStream;
    const state = useCallStore.getState();
    if (!stream || !state.callId || state.mediaMode !== 'VIDEO') return;
    const next = !state.localVideoEnabled;
    for (const track of stream.getVideoTracks()) {
      track.enabled = next;
    }
    useCallStore.setState({ localVideoEnabled: next });
    if (state.phase === 'CONNECTED') {
      void callBus
        .request('media-state', {
          callId: state.callId,
          audioEnabled: state.localAudioEnabled,
          videoEnabled: next,
        })
        .catch(() => {});
    }
  }

  private async endActiveCall(reason: CallEndReason): Promise<void> {
    const callId = this.activeCallId;
    if (!callId) {
      this.cleanup();
      return;
    }
    callSoundEffects.playHangupTone();
    try {
      if (callBus.ready) {
        const res = await callBus.request('end', { callId, reason });
        if (res.type === 'ENDED' && res.payload) {
          this.recordSummary((res.payload as EndedPayload).summary);
        }
      }
    } catch {
      void 0;
    }
    this.cleanup();
  }

  private handleEvent(event: CallEvent): void {
    if (event.type === 'INCOMING_CALL' && event.payload) {
      void this.handleIncomingCall(event.payload as IncomingCallPayload);
      return;
    }
    if (event.type === 'ACCEPTED' && event.payload) {
      void this.handleAccepted(event.payload as AcceptedPayload);
      return;
    }
    if (event.type === 'ICE' && event.payload) {
      void this.handleRemoteIce(event.payload as IceForwardPayload);
      return;
    }
    if (event.type === 'MEDIA_STATE' && event.payload) {
      this.handleMediaState(event.payload as MediaStatePayload);
      return;
    }
    if (event.type === 'GLARE_LOSE' && event.payload) {
      this.handleGlareLose(event.payload as GlareLosePayload);
      return;
    }
    if (event.type === 'ACCEPTED_ELSEWHERE') {
      if (event.callId && event.callId === this.activeCallId) {
        this.cleanup();
      }
      return;
    }
    if (event.type === 'ENDED' && event.payload) {
      this.handleEnded(event.payload as EndedPayload);
    }
  }

  private async handleIncomingCall(payload: IncomingCallPayload): Promise<void> {
    const state = useCallStore.getState();
    if (state.phase !== 'IDLE' && this.activeCallId !== payload.callId) {
      if (state.phase === 'OUTGOING' && state.conversationId === payload.conversationId) {
        this.pc?.close();
        this.pc = null;
      } else {
        return;
      }
    }

    this.activeCallId = payload.callId;
    this.accepted = false;
    this.pendingIncoming = payload;
    this.pendingLocalIce = [];
    this.pendingRemoteIce = [];

    useCallStore.setState({
      phase: 'INCOMING',
      callId: payload.callId,
      conversationId: payload.conversationId,
      partnerId: payload.callerId,
      partnerName: payload.callerName,
      mediaMode: payload.mediaMode,
      isCaller: false,
      relayOnly: !payload.directAllowed,
      directAllowed: payload.directAllowed,
      remoteAudioEnabled: true,
      remoteVideoEnabled: payload.mediaMode === 'VIDEO',
      error: null,
      toastMessage: null,
    });

    callSoundEffects.playRingtone();

    try {
      const pc = this.createPeerConnection(
        payload.credentials.iceServers,
        payload.credentials.iceTransportPolicy,
        payload.callId,
        false
      );
      this.pc = pc;
      await pc.setRemoteDescription({ type: 'offer', sdp: payload.sdpOffer });
      if (this.activeCallId === payload.callId) {
        await this.flushPendingRemoteIce();
      }
    } catch {
      if (this.activeCallId === payload.callId) {
        this.cleanup();
      }
    }
  }

  private async handleAccepted(payload: AcceptedPayload): Promise<void> {
    if (this.activeCallId !== payload.callId || !this.pc || !payload.sdpAnswer) return;
    callSoundEffects.stopAll();
    useCallStore.setState({ phase: 'CONNECTING', directAllowed: payload.directAllowed });
    try {
      await this.pc.setRemoteDescription({ type: 'answer', sdp: payload.sdpAnswer });
      await this.flushPendingRemoteIce();
    } catch {
      if (this.activeCallId === payload.callId) {
        void this.endActiveCall('FAILED');
      }
    }
  }

  private async handleRemoteIce(payload: IceForwardPayload): Promise<void> {
    if (this.activeCallId !== payload.callId || !payload.ice?.candidate) return;
    if (this.pc?.remoteDescription) {
      try {
        await this.pc.addIceCandidate(payload.ice);
      } catch {
        return;
      }
      return;
    }
    if (this.pendingRemoteIce.length < 64) {
      this.pendingRemoteIce.push(payload.ice);
    }
  }

  private handleMediaState(payload: MediaStatePayload): void {
    if (this.activeCallId !== payload.callId) return;
    useCallStore.setState({
      remoteAudioEnabled: payload.audioEnabled,
      remoteVideoEnabled: payload.videoEnabled,
    });
  }

  private handleGlareLose(payload: GlareLosePayload): void {
    if (this.activeCallId !== payload.losingCallId) return;
    this.pc?.close();
    this.pc = null;
    this.pendingLocalIce = [];
    this.pendingRemoteIce = [];
    this.activeCallId = null;
    callSoundEffects.stopAll();
    useCallStore.setState({ phase: 'IDLE', callId: null });
  }

  private handleEnded(payload: EndedPayload): void {
    this.recordSummary(payload.summary);
    if (this.activeCallId && this.activeCallId !== payload.callId) return;
    callSoundEffects.playHangupTone();
    const message = END_MESSAGES[payload.reason] ?? null;
    this.finishWithToast(message, payload.reason);
  }

  private recordSummary(summary: EndedPayload['summary']): void {
    if (!summary) return;
    void chatOutboxService.recordLocalMessage({
      id: `call:${summary.callId}`,
      conversationId: summary.conversationId,
      senderId: summary.callerId,
      senderName: summary.callerName,
      content: summary.content,
      sequenceNumber: 0,
      createdAt: summary.createdAt,
      clientMessageId: summary.callId,
      persistence: 'local',
      kind: 'CALL',
      metadata: summary.metadata,
    });
  }

  private createPeerConnection(
    iceServers: RTCIceServer[],
    iceTransportPolicy: RTCIceTransportPolicy,
    callId: string,
    isCaller: boolean
  ): RTCPeerConnection {
    const pc = new RTCPeerConnection({
      iceServers,
      iceTransportPolicy,
      iceCandidatePoolSize: 4,
      bundlePolicy: 'max-bundle',
    });

    const remote = new MediaStream();
    useCallStore.setState({ remoteStream: remote });

    pc.ontrack = event => {
      if (this.activeCallId !== callId) return;
      const incomingStream = event.streams[0];
      if (incomingStream) {
        useCallStore.setState({ remoteStream: incomingStream });
      } else {
        remote.addTrack(event.track);
        useCallStore.setState({ remoteStream: new MediaStream(remote.getTracks()) });
      }
    };

    pc.onicecandidate = event => {
      if (!event.candidate || this.activeCallId !== callId) return;
      const init = event.candidate.toJSON();
      const state = useCallStore.getState();
      if (!state.directAllowed && !/\styp relay(?:\s|$)/.test(init.candidate ?? '')) {
        return;
      }
      if (!isCaller && !this.accepted) {
        if (this.pendingLocalIce.length < 64) this.pendingLocalIce.push(init);
        return;
      }
      if (isCaller && state.phase === 'OUTGOING' && !pc.localDescription) {
        if (this.pendingLocalIce.length < 64) this.pendingLocalIce.push(init);
        return;
      }
      void callBus.request('ice', { callId, ice: init }).catch(() => {});
    };

    pc.onconnectionstatechange = () => {
      if (this.activeCallId !== callId) return;
      if (pc.connectionState === 'connected') {
        const current = useCallStore.getState();
        if (current.phase !== 'CONNECTED') {
          callSoundEffects.playConnectedChime();
          useCallStore.setState({
            phase: 'CONNECTED',
            connectedAt: current.connectedAt ?? Date.now(),
          });
          void this.detectTransport(pc, callId);
        }
      } else if (pc.connectionState === 'failed' || pc.connectionState === 'closed') {
        void this.endActiveCall('DISCONNECTED');
      }
    };

    return pc;
  }

  private async detectTransport(pc: RTCPeerConnection, callId: string): Promise<void> {
    try {
      const stats = await pc.getStats();
      if (this.activeCallId !== callId) return;
      let selectedId: string | undefined;
      stats.forEach(report => {
        if (report.type === 'transport') selectedId = report.selectedCandidatePairId;
      });
      let pair = selectedId ? stats.get(selectedId) : undefined;
      if (!pair) {
        stats.forEach(report => {
          if (report.type === 'candidate-pair' && report.state === 'succeeded' && report.nominated) pair = report;
        });
      }
      if (!pair) return;
      const local = stats.get(pair.localCandidateId);
      const remote = stats.get(pair.remoteCandidateId);
      if (local && remote) {
        const isRelay = local.candidateType === 'relay' || remote.candidateType === 'relay';
        useCallStore.setState({ transportType: isRelay ? 'relay' : 'direct' });
      }
    } catch {
      return;
    }
  }

  private flushPendingLocalIce(callId: string): void {
    const queued = this.pendingLocalIce.splice(0);
    for (const ice of queued) {
      if (this.activeCallId !== callId) return;
      void callBus.request('ice', { callId, ice }).catch(() => {});
    }
  }

  private async flushPendingRemoteIce(): Promise<void> {
    if (!this.pc?.remoteDescription) return;
    const queued = this.pendingRemoteIce.splice(0);
    for (const ice of queued) {
      try {
        await this.pc.addIceCandidate(ice);
      } catch {
        continue;
      }
    }
  }

  private async acquireMedia(mode: CallMediaMode): Promise<MediaStream> {
    return navigator.mediaDevices.getUserMedia({
      audio: {
        echoCancellation: true,
        noiseSuppression: true,
        autoGainControl: true,
      },
      video:
        mode === 'VIDEO'
          ? {
              width: { ideal: 1280 },
              height: { ideal: 720 },
              frameRate: { ideal: 24, max: 30 },
            }
          : false,
    });
  }

  private streamMatchesMode(stream: MediaStream, mode: CallMediaMode): boolean {
    const hasAudio = stream.getAudioTracks().some(t => t.readyState === 'live');
    const hasVideo = stream.getVideoTracks().some(t => t.readyState === 'live');
    return mode === 'VIDEO' ? hasAudio && hasVideo : hasAudio;
  }

  private async applyVideoBitrateCap(pc: RTCPeerConnection): Promise<void> {
    for (const sender of pc.getSenders()) {
      if (sender.track?.kind !== 'video') continue;
      try {
        const params = sender.getParameters();
        if (!params.encodings || params.encodings.length === 0) {
          params.encodings = [{}];
        }
        params.encodings[0].maxBitrate = VIDEO_MAX_BITRATE;
        await sender.setParameters(params);
      } catch {
        continue;
      }
    }
  }

  private stopStream(stream: MediaStream | null): void {
    if (!stream) return;
    for (const track of stream.getTracks()) {
      try {
        track.stop();
      } catch {
        continue;
      }
    }
  }

  private finishWithToast(toastMessage: string | null, reason: CallEndReason): void {
    this.cleanup(toastMessage, reason);
    if (toastMessage) {
      if (this.toastTimer) clearTimeout(this.toastTimer);
      this.toastTimer = setTimeout(() => {
        useCallStore.getState().clearToast();
      }, 3000);
    }
  }

  private cleanup(toastMessage: string | null = null, endReason: CallEndReason | null = null): void {
    callSoundEffects.stopAll();
    this.abortController?.abort();
    this.abortController = undefined;
    this.activeCallId = null;
    this.accepted = false;
    this.pendingIncoming = null;
    this.pendingLocalIce = [];
    this.pendingRemoteIce = [];

    if (this.pc) {
      this.pc.onicecandidate = null;
      this.pc.ontrack = null;
      this.pc.onconnectionstatechange = null;
      try {
        this.pc.close();
      } catch {
        void 0;
      }
      this.pc = null;
    }

    this.stopStream(this.localStream);
    this.localStream = null;
    useCallStore.getState().resetSession(toastMessage, endReason);
  }
}

export const callManager = new CallManager();
