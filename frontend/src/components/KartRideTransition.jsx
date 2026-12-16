import { useEffect, useRef, useState } from 'react'

const REDUCED_MOTION_DURATION_MS = 180
const FALLBACK_DURATION_MS = 2400

function prefersReducedMotion() {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

function KartRideTransition({ message = 'All aboard! Taking you to your next stop…', onComplete }) {
  const overlayRef = useRef(null)
  const completedRef = useRef(false)
  const onCompleteRef = useRef(onComplete)
  const [reducedMotion] = useState(prefersReducedMotion)

  useEffect(() => {
    onCompleteRef.current = onComplete
  }, [onComplete])

  useEffect(() => {
    overlayRef.current?.focus({ preventScroll: true })
    const timeout = window.setTimeout(
      () => {
        if (completedRef.current) return
        completedRef.current = true
        onCompleteRef.current?.()
      },
      reducedMotion ? REDUCED_MOTION_DURATION_MS : FALLBACK_DURATION_MS,
    )
    return () => window.clearTimeout(timeout)
  }, [reducedMotion])

  function handleRideEnd(event) {
    if (event.target !== event.currentTarget) return
    if (reducedMotion || completedRef.current) return
    completedRef.current = true
    onCompleteRef.current?.()
  }

  return (
    <div
      ref={overlayRef}
      className={`ride-transition${reducedMotion ? ' ride-transition--static' : ''}`}
      role="status"
      tabIndex={-1}
    >
      <p className="ride-transition__sr">{message}</p>
      <div className="ride-transition__rider" aria-hidden="true" onAnimationEnd={handleRideEnd}>
        <div className="ride-transition__smoke">
          <span />
          <span />
          <span />
          <span />
        </div>
        <div className="ride-transition__speed">
          <span />
          <span />
          <span />
        </div>
        <svg
          className="ride-transition__kart"
          viewBox="0 0 320 170"
          fill="none"
          role="presentation"
        >
          <defs>
            <linearGradient id="rideKartBody" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0%" stopColor="#ff9a5c" />
              <stop offset="100%" stopColor="#f04a10" />
            </linearGradient>
          </defs>
          <ellipse cx="160" cy="158" rx="126" ry="9" fill="rgba(32, 23, 43, 0.35)" />
          <path d="M120 102 L150 40 H220 L254 102 Z" fill="#fff4ec" />
          <rect x="159" y="50" width="54" height="36" rx="10" fill="#bfe0ff" />
          <rect x="169" y="58" width="18" height="12" rx="4" fill="#ffffff" opacity="0.6" />
          <rect x="24" y="102" width="272" height="44" rx="22" fill="url(#rideKartBody)" />
          <rect x="24" y="128" width="272" height="10" rx="5" fill="rgba(36, 18, 27, 0.22)" />
          <rect x="46" y="110" width="58" height="9" rx="4.5" fill="#ffe27a" opacity="0.85" />
          <circle cx="286" cy="112" r="9" fill="#ffe27a" />
          <path d="M64 102 L78 78 H102 L112 102 Z" fill="#20172b" />
          <g className="ride-transition__wheel">
            <circle cx="80" cy="142" r="30" fill="#20172b" />
            <circle cx="80" cy="142" r="19" fill="#372b42" />
            <path d="M80 126 V158 M64 142 H96" stroke="#ffb38a" strokeWidth="5" strokeLinecap="round" />
            <circle cx="80" cy="142" r="7" fill="#ff8a4c" />
          </g>
          <g className="ride-transition__wheel">
            <circle cx="242" cy="142" r="30" fill="#20172b" />
            <circle cx="242" cy="142" r="19" fill="#372b42" />
            <path d="M242 126 V158 M226 142 H258" stroke="#ffb38a" strokeWidth="5" strokeLinecap="round" />
            <circle cx="242" cy="142" r="7" fill="#ff8a4c" />
          </g>
        </svg>
      </div>
    </div>
  )
}

export default KartRideTransition
