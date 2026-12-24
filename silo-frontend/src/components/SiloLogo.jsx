export default function SiloLogo({ size = 28 }) {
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
        <rect x="1" y="1" width="30" height="30" stroke="currentColor" strokeWidth="2" />
        <rect x="6" y="7" width="20" height="4" fill="currentColor" />
        <rect x="6" y="14" width="14" height="4" fill="currentColor" />
        <rect x="6" y="21" width="20" height="4" fill="#FF3B00" />
      </svg>
      <span className="silo-wordmark">SILO</span>
    </div>
  );
}
