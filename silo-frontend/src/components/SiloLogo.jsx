export default function SiloLogo({ size = 24, compact = false }) {
  return (
    <div className="silo-brand">
      <svg
        width={size}
        height={size}
        viewBox="0 0 32 32"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-hidden="true"
      >
        <rect
          x="1.5"
          y="1.5"
          width="29"
          height="29"
          rx="6"
          stroke="currentColor"
          strokeOpacity="0.28"
          strokeWidth="1.5"
        />
        <rect x="7" y="8" width="18" height="3.5" rx="1.2" fill="currentColor" />
        <rect x="7" y="14.25" width="12" height="3.5" rx="1.2" fill="currentColor" fillOpacity="0.68" />
        <rect x="7" y="20.5" width="18" height="3.5" rx="1.2" fill="currentColor" fillOpacity="0.4" />
      </svg>
      {!compact && <span className="silo-wordmark">Silo</span>}
    </div>
  );
}
