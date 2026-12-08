import { create } from 'zustand';
import type { Link } from '../service/chat/peerProtocol';

export interface PeerLinkState {
  link: Link;
  state: 'SIGNALING' | 'CONNECTING' | 'CONNECTED' | 'FALLBACK';
  transport: 'relay' | 'direct' | null;
}
interface PeerState {
  enabled: boolean;
  directEnabled: boolean;
  owner: boolean;
  signaling: 'OFFLINE' | 'READY';
  links: Record<string, PeerLinkState>;
}
export const usePeerStore = create<PeerState>(() => ({
  enabled: false, directEnabled: false, owner: false, signaling: 'OFFLINE', links: {},
}));
