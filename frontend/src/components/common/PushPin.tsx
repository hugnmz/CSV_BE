export default function PushPin({ className = '' }: { className?: string }) {
  return (
    <svg
      className={`w-5 h-5 text-stone-800 drop-shadow-[0_2px_2px_rgba(0,0,0,0.35)] select-none pointer-events-none ${className}`}
      viewBox="0 0 24 24"
      fill="currentColor"
    >
      <path d="M16 12V4H17V2H7V4H8V12L5 15V17H11V22L12 23L13 22V17H19V15L16 12Z" />
    </svg>
  );
}
