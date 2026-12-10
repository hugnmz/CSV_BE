export class CallSoundEffects {
  private context: AudioContext | null = null;
  private loopTimer: ReturnType<typeof setInterval> | null = null;

  playRingback(): void {
    this.stopAll();
    const trigger = () => this.beep(440, 0.35, 0.05);
    trigger();
    this.loopTimer = setInterval(trigger, 2200);
  }

  playRingtone(): void {
    this.stopAll();
    const trigger = () => {
      this.beep(587.33, 0.16, 0.08, 0);
      this.beep(783.99, 0.22, 0.08, 0.2);
    };
    trigger();
    this.loopTimer = setInterval(trigger, 2000);
  }

  playConnectedChime(): void {
    this.stopAll();
    this.beep(523.25, 0.1, 0.06, 0);
    this.beep(659.25, 0.16, 0.06, 0.11);
  }

  playHangupTone(): void {
    this.stopAll();
    this.beep(392, 0.14, 0.06, 0);
    this.beep(311.13, 0.2, 0.05, 0.15);
  }

  stopAll(): void {
    if (this.loopTimer) {
      clearInterval(this.loopTimer);
      this.loopTimer = null;
    }
  }

  private ensureContext(): AudioContext | null {
    if (typeof window === 'undefined') return null;
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!AudioCtx) return null;
    if (!this.context) {
      this.context = new AudioCtx();
    }
    if (this.context.state === 'suspended') {
      void this.context.resume().catch(() => {});
    }
    return this.context;
  }

  private beep(frequency: number, durationSec: number, gainValue: number, delaySec = 0): void {
    try {
      const ctx = this.ensureContext();
      if (!ctx) return;
      const now = ctx.currentTime + delaySec;
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(frequency, now);
      gain.gain.setValueAtTime(0.0001, now);
      gain.gain.exponentialRampToValueAtTime(gainValue, now + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + durationSec);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(now);
      osc.stop(now + durationSec + 0.02);
    } catch {
      return;
    }
  }
}

export const callSoundEffects = new CallSoundEffects();
