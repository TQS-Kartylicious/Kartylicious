import { useEffect, useRef, useState } from 'react'
import {
  confirmPaymentMethodSetup,
  createPaymentMethodSetup,
  getPaymentMethod,
} from '../api/paymentMethodsApi.js'
import { useAuth } from '../auth/AuthContext.jsx'
import Brand from './Brand.jsx'

let stripeLoader

function loadStripe(publishableKey) {
  if (!publishableKey) {
    return Promise.reject(new Error('Stripe is not configured for this environment.'))
  }
  if (window.Stripe) return Promise.resolve(window.Stripe(publishableKey))
  if (!stripeLoader) {
    stripeLoader = new Promise((resolve, reject) => {
      const script = document.createElement('script')
      script.src = 'https://js.stripe.com/v3/'
      script.async = true
      script.onload = () => resolve(window.Stripe(publishableKey))
      script.onerror = () => reject(new Error('Stripe.js could not be loaded.'))
      document.head.appendChild(script)
    })
  }
  return stripeLoader
}

function PaymentSettingsPage() {
  const { token } = useAuth()
  const [paymentMethod, setPaymentMethod] = useState(null)
  const [setupSession, setSetupSession] = useState(null)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [isLoading, setIsLoading] = useState(true)
  const [isStarting, setIsStarting] = useState(false)
  const [isSaving, setIsSaving] = useState(false)
  const [stripeReady, setStripeReady] = useState(false)

  const cardMountRef = useRef(null)
  const stripeRef = useRef(null)
  const cardElementRef = useRef(null)

  useEffect(() => {
    let active = true
    setIsLoading(true)
    setError('')
    getPaymentMethod(token)
      .then((method) => {
        if (active) setPaymentMethod(method)
      })
      .catch((loadError) => {
        if (active) setError(loadError.message)
      })
      .finally(() => {
        if (active) setIsLoading(false)
      })

    return () => {
      active = false
    }
  }, [token])

  useEffect(() => {
    if (!setupSession || setupSession.provider !== 'stripe') return undefined
    let active = true
    setStripeReady(false)
    loadStripe(setupSession.publishableKey)
      .then((stripe) => {
        if (!active || !cardMountRef.current) return
        const elements = stripe.elements()
        const card = elements.create('card', { hidePostalCode: true })
        card.mount(cardMountRef.current)
        stripeRef.current = stripe
        cardElementRef.current = card
        setStripeReady(true)
      })
      .catch((loadError) => {
        if (active) setError(loadError.message)
      })

    return () => {
      active = false
      cardElementRef.current?.destroy()
      cardElementRef.current = null
      stripeRef.current = null
    }
  }, [setupSession])

  async function beginSetup() {
    setIsStarting(true)
    setMessage('')
    setError('')
    try {
      const session = await createPaymentMethodSetup(token)
      setSetupSession(session)
    } catch (setupError) {
      setError(setupError.message)
    } finally {
      setIsStarting(false)
    }
  }

  function cancelSetup() {
    setSetupSession(null)
    setStripeReady(false)
    setError('')
  }

  async function confirmSetup() {
    if (!setupSession) return
    setIsSaving(true)
    setMessage('')
    setError('')
    try {
      let setupIntentId = setupSession.setupIntentId
      if (setupSession.provider === 'stripe') {
        if (!stripeRef.current || !cardElementRef.current) {
          throw new Error('The card form is still loading.')
        }
        const result = await stripeRef.current.confirmCardSetup(
          setupSession.clientSecret,
          { payment_method: { card: cardElementRef.current } },
        )
        if (result.error) throw new Error(result.error.message)
        setupIntentId = result.setupIntent.id
      }
      const saved = await confirmPaymentMethodSetup(setupIntentId, token)
      setPaymentMethod(saved)
      setMessage(saved.message)
      setSetupSession(null)
      setStripeReady(false)
    } catch (saveError) {
      setError(saveError.message)
    } finally {
      setIsSaving(false)
    }
  }

  const isStripe = setupSession?.provider === 'stripe'

  return (
    <div className="page-shell dashboard-shell">
      <header className="site-header">
        <Brand />
        <span className="header-note">
          <span className="header-note__dot" aria-hidden="true" />
          Payment settings
        </span>
      </header>

      <main className="payment-settings">
        <div className="dashboard-welcome">
          <p className="eyebrow">YOUR ACCOUNT</p>
          <h1>Payment Settings</h1>
          <p className="dashboard-copy">
            Add or update the card used for the 20 € security deposit and ride fares.
          </p>
        </div>

        <section className="payment-settings__card" aria-labelledby="payment-settings-title">
          <div className="payment-settings__heading">
            <p className="eyebrow">SECURE CARD SETUP</p>
            <h2 id="payment-settings-title">
              {paymentMethod ? 'Update your card' : 'Add a card'}
            </h2>
          </div>

          {paymentMethod && (
            <p className="payment-settings__summary" role="status">
              Current method: {paymentMethod.brand} ending in {paymentMethod.lastFour},
              expires {String(paymentMethod.expirationMonth).padStart(2, '0')}/
              {paymentMethod.expirationYear}
            </p>
          )}

          {isLoading ? (
            <p className="payment-settings__status" role="status">Loading payment settings…</p>
          ) : setupSession ? (
            <div className="payment-settings__form">
              {isStripe ? (
                <>
                  <p className="payment-settings__status" role="status">
                    Enter your card details below. They are sent directly to Stripe and never reach
                    the Kartylicious backend.
                  </p>
                  <div className="payment-settings__field" ref={cardMountRef} />
                </>
              ) : (
                <p className="payment-settings__status" role="status">
                  This environment uses the simulated payment provider. No real card details are
                  collected or stored.
                </p>
              )}

              {message && <p className="payment-settings__message" role="status">{message}</p>}
              {error && <p className="payment-settings__error" role="alert">{error}</p>}

              <div className="payment-settings__actions">
                <button
                  className="booking-confirm"
                  disabled={isSaving || (isStripe && !stripeReady)}
                  onClick={confirmSetup}
                  type="button"
                >
                  {isSaving ? 'Saving…' : 'Save payment method'}
                </button>
                <button
                  className="booking-cancel"
                  disabled={isSaving}
                  onClick={cancelSetup}
                  type="button"
                >
                  Cancel
                </button>
              </div>
            </div>
          ) : (
            <div className="payment-settings__form">
              {message && <p className="payment-settings__message" role="status">{message}</p>}
              {error && <p className="payment-settings__error" role="alert">{error}</p>}
              <button
                className="booking-confirm"
                disabled={isStarting}
                onClick={beginSetup}
                type="button"
              >
                {isStarting
                  ? 'Preparing…'
                  : paymentMethod
                    ? 'Update payment method'
                    : 'Add payment method'}
              </button>
            </div>
          )}

          <p className="payment-settings__disclosure">
            Card numbers and CVVs are entered only in the payment provider&apos;s secure form. The
            backend stores only the provider reference, brand, last four digits and expiry.
          </p>
        </section>

        <a className="dashboard-link" href="/dashboard">
          Back to dashboard <span aria-hidden="true">↗</span>
        </a>
      </main>

      <footer className="site-footer">
        <span>KARTYLICIOUS</span>
        <span>MADE TO MOVE YOU</span>
      </footer>
    </div>
  )
}

export default PaymentSettingsPage
