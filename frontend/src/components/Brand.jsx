function Brand({ tone = 'dark' }) {
  return (
    <a className={`brand brand--${tone}`} href="/" aria-label="Kartylicious home">
      <span className="brand__mark" aria-hidden="true">
        <svg viewBox="0 0 32 32" width="26" height="26" fill="none">
          <path
            d="M5 20h22M8.5 20l3.2-7.5h9.4l3.6 7.5M12.5 12.5h6.2l1.8 3.6h-9.4l1.4-3.6Z"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
          <circle cx="10.5" cy="23" r="2.6" fill="currentColor" />
          <circle cx="22" cy="23" r="2.6" fill="currentColor" />
        </svg>
      </span>
      <span className="brand__name">Kartylicious</span>
    </a>
  )
}

export function KartIllustration() {
  return (
    <svg className="kart-art" viewBox="0 0 460 240" role="presentation" aria-hidden="true">
      <defs>
        <linearGradient id="kartBody" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#ff8a4c" />
          <stop offset="100%" stopColor="#ff4d14" />
        </linearGradient>
      </defs>
      <ellipse cx="230" cy="214" rx="190" ry="16" fill="rgba(32,23,43,0.12)" />
      <rect x="42" y="130" width="360" height="52" rx="26" fill="url(#kartBody)" />
      <path d="M150 130 L186 64 H270 L306 130 Z" fill="#fff4ec" />
      <rect x="182" y="74" width="92" height="40" rx="12" fill="#bfe0ff" />
      <rect x="196" y="84" width="26" height="20" rx="6" fill="#fff" opacity="0.55" />
      <rect x="42" y="146" width="360" height="14" rx="7" fill="rgba(36,18,27,0.16)" />
      <circle cx="128" cy="184" r="34" fill="#20172b" />
      <circle cx="128" cy="184" r="15" fill="#ff8a4c" />
      <circle cx="330" cy="184" r="34" fill="#20172b" />
      <circle cx="330" cy="184" r="15" fill="#ff8a4c" />
      <circle cx="378" cy="142" r="9" fill="#ffe27a" />
      <circle cx="400" cy="72" r="22" fill="#c7f464" />
      <circle cx="58" cy="66" r="12" fill="#ffd9c6" />
    </svg>
  )
}

export default Brand
