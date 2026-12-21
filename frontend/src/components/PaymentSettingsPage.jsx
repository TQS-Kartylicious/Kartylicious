import { useEffect, useRef, useState } from 'react'
import {
  confirmPaymentMethodSetup,
  createPaymentMethodSetup,
  getPaymentMethod,
} from '../api/paymentMethodsApi.js'
import { useAuth } from '../auth/AuthContext.jsx'
import Brand from './Brand.jsx'

let stripeScriptPromise

function loadStripe(publishableKey) {
  if (!publishableKey) {
    return Promise.reject(new Error('Stripe is not configured for this environment.'))
  }
  if (window.Stripe) return Promise.resolve(window.Stripe(publishableKey))
  if (!stripeScriptPromise) {
    stripeScriptPromise = new Promise((resolve, reject) => {
      const script = document.createElement('script')
      script.src = 'https://js.stripe.com/v3/'
      script.async = true
      script.onload = () => {
        if (window.Stripe) resolve()
        else reject(new Error('Stripe.js did not initialize. Please try again.'))
      }
      script.onerror = () => {
        stripeScriptPromise = null
        reject(new Error('Stripe.js could not be loaded. Please try again.'))
      }
      document.head.appendChild(script)
    })
  }
  return stripeScriptPromise.then(() => window.Stripe(publishableKey))
}

function initialSimulatorCard(setupIntentId) {
  const token = /^simsetup_(visa|mastercard)_(\d{4})_(\d{1,2})_(\d{4})$/.exec(
    setupIntentId || '',
  )
  const brand = token?.[1] || 'visa'
  const cardNumber =
    brand === 'mastercard' ? '5555555555554444' : '4242424242424242'
  const month = String(token?.[3] || '12').padStart(2, '0')
  const year = token?.[4] || '2099'
  return { cardNumber, expiry: `${month}/${year}`, cvc: '123' }
}

function getSimulatedCardDetails(card) {
  const number = card.cardNumber.replace(/\D/g, '')
  if (!isValidCardNumber(number)) return null

  const brand = cardBrand(number)
  const expiry = /^(\d{2})\/(\d{4})$/.exec(card.expiry)
  if (!brand || !expiry || !/^\d{3,4}$/.test(card.cvc)) return null

  const month = Number(expiry[1])
  const year = Number(expiry[2])
  const now = new Date()
  if (
    month < 1 ||
    month > 12 ||
    year < now.getFullYear() ||
    (year === now.getFullYear() && month < now.getMonth() + 1)
  ) {
    return null
  }

  return { brand, lastFour: number.slice(-4), month, year }
}

function isValidCardNumber(number) {
  if (!/^\d{12,19}$/.test(number)) return false
  let sum = 0
  let doubleDigit = false
  for (let index = number.length - 1; index >= 0; index -= 1) {
    let digit = Number(number[index])
    if (doubleDigit) {
      digit *= 2
      if (digit > 9) digit -= 9
    }
    sum += digit
    doubleDigit = !doubleDigit
  }
  return sum % 10 === 0
}

function cardBrand(number) {
  if (number.startsWith('4')) return 'visa'
  const prefix = Number(number.slice(0, 4))
  const shortPrefix = Number(number.slice(0, 2))
  if (
    (shortPrefix >= 51 && shortPrefix <= 55) ||
    (prefix >= 2221 && prefix <= 2720)
  ) {
    return 'mastercard'
  }
  return null
}

function PaymentSettingsPage() {
  const { token } = useAuth()
  const [paymentMethod, setPaymentMethod] = useState(null)
  const [setupSession, setSetupSession] = useState(null)
  const [simulatedCard, setSimulatedCard] = useState({
    cardNumber: '4242424242424242',
    expiry: '12/2099',
    cvc: '123',
  })
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [stripeFieldError, setStripeFieldError] = useState('')
  const [isLoading, setIsLoading] = useState(true)
  const [isStarting, setIsStarting] = useState(false)
  const [isSaving, setIsSaving] = useState(false)
  const [stripeReady, setStripeReady] = useState(false)
  const [stripeCardComplete, setStripeCardComplete] = useState(false)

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
    setStripeCardComplete(false)
    loadStripe(setupSession.publishableKey)
      .then((stripe) => {
        if (!active || !cardMountRef.current) return
        const elements = stripe.elements()
        const card = elements.create('card', {
          hidePostalCode: true,
          style: {
            base: {
              color: '#20172b',
              fontFamily: 'Nunito, sans-serif',
              fontSize: '16px',
              '::placeholder': { color: '#8b8295' },
            },
            invalid: { color: '#b42318' },
          },
        })
        card.mount(cardMountRef.current)
        card.on('change', (event) => {
          if (!active) return
          setStripeCardComplete(event.complete)
          setStripeFieldError(event.error?.message || '')
        })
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
    setStripeFieldError('')
    try {
      const session = await createPaymentMethodSetup(token)
      if (session.provider === 'simulated') {
        setSimulatedCard(initialSimulatorCard(session.setupIntentId))
      }
      setSetupSession(session)
    } catch (setupError) {
      setError(setupError.message)
    } finally {
      setIsStarting(false)
    }
  }

  function cancelSetup() {
    setSetupSession(null)
    setSimulatedCard({ cardNumber: '', expiry: '', cvc: '' })
    setStripeReady(false)
    setStripeCardComplete(false)
    setError('')
    setStripeFieldError('')
  }

  async function confirmSetup(event) {
    event.preventDefault()
    if (!setupSession) return
    setIsSaving(true)
    setMessage('')
    setError('')

    try {
      let setupIntentId = setupSession.setupIntentId
      if (setupSession.provider === 'stripe') {
        if (!stripeRef.current || !cardElementRef.current || !stripeCardComplete) {
          throw new Error('Enter complete card details to continue.')
        }
        const result = await stripeRef.current.confirmCardSetup(
          setupSession.clientSecret,
          { payment_method: { card: cardElementRef.current } },
        )
        if (result.error) {
          const invalidCard =
            result.error.type === 'card_error' || result.error.type === 'validation_error'
          throw new Error(invalidCard ? 'Invalid card details' : result.error.message)
        }
        setupIntentId = result.setupIntent.id
      } else {
        const details = getSimulatedCardDetails(simulatedCard)
        if (!details) throw new Error('Invalid card details')
        setupIntentId =
          `simsetup_${details.brand}_${details.lastFour}_${details.month}_${details.year}`
      }

      const saved = await confirmPaymentMethodSetup(setupIntentId, token)
      setPaymentMethod(saved)
      setMessage(saved.message)
      setSetupSession(null)
      setSimulatedCard({ cardNumber: '', expiry: '', cvc: '' })
      setStripeReady(false)
      setStripeCardComplete(false)
    } catch (saveError) {
      setError(
        saveError.message === 'Invalid payment method setup.'
          ? 'Invalid card details'
          : saveError.message,
      )
    } finally {
      setIsSaving(false)
    }
  }

  const isStripe = setupSession?.provider === 'stripe'
  const simulatedDetails = !isStripe && setupSession
    ? getSimulatedCardDetails(simulatedCard)
    : null
  const isFormReady =
    isStripe
      ? stripeReady && stripeCardComplete
      : Boolean(simulatedDetails)

  return (
    <div className="app-shell payment-page">
      <header className="app-header">
        <div className="app-header__inner">
          <Brand />
          <div className="app-header__right">
            <span className="role-badge">End User Account</span>
            <a className="btn btn--ghost btn--sm" href="/dashboard">
              Back to dashboard
            </a>
          </div>
        </div>
      </header>

      <main className="app-main payment-main">
        <section className="welcome payment-welcome" aria-labelledby="payment-title">
          <div>
            <p className="eyebrow">ACCOUNT · PAYMENT</p>
            <h1 id="payment-title">Payment Settings</h1>
            <p className="welcome__copy">
              Keep a secure card on file for ride deposits and any fare beyond your deposit.
            </p>
          </div>
          <div className="welcome__badge payment-welcome__badge" aria-label="Secure payments">
            <span aria-hidden="true">✓</span>
            <small>secure</small>
          </div>
        </section>

        {message && <p className="alert alert--success" role="status">{message}</p>}
        {error && <p className="alert alert--error" role="alert">{error}</p>}

        <div className="payment-layout">
          <section className="panel payment-panel" aria-labelledby="payment-method-heading">
            <div className="panel__head payment-panel__head">
              <div>
                <p className="eyebrow">SAVED PAYMENT METHOD</p>
                <h2 id="payment-method-heading">
                  {paymentMethod ? 'Your card' : 'Add a card'}
                </h2>
              </div>
              {paymentMethod && <span className="count-chip">Ready for your next ride</span>}
            </div>

            {isLoading ? (
              <p className="payment-loading" role="status">
                <span className="spinner" aria-hidden="true" />
                Loading your payment settings…
              </p>
            ) : (
              <>
                {paymentMethod && (
                  <div className="saved-card" role="status">
                    <div className="saved-card__top">
                      <span className="saved-card__chip" aria-hidden="true" />
                      <span className="saved-card__brand">{paymentMethod.brand}</span>
                    </div>
                    <p className="saved-card__number">
                      •••• &nbsp;•••• &nbsp;•••• &nbsp;{paymentMethod.lastFour}
                    </p>
                    <div className="saved-card__bottom">
                      <span>PAYMENT METHOD</span>
                      <span>
                        EXPIRES {String(paymentMethod.expirationMonth).padStart(2, '0')}/
                        {paymentMethod.expirationYear}
                      </span>
                    </div>
                  </div>
                )}

                {!setupSession ? (
                  <div className="payment-start">
                    <p className="payment-copy">
                      {paymentMethod
                        ? 'Update your saved card. Your existing card stays active until the new one is verified.'
                        : 'Add a card to authorize a ride deposit and settle your fare.'}
                    </p>
                    <button
                      className="btn btn--primary"
                      disabled={isStarting}
                      onClick={beginSetup}
                      type="button"
                    >
                      {isStarting
                        ? 'Preparing secure form…'
                        : paymentMethod
                          ? 'Update payment method'
                          : 'Add payment method'}
                    </button>
                  </div>
                ) : (
                  <form className="payment-form" onSubmit={confirmSetup}>
                    <div className="payment-form__intro">
                      <h3>{paymentMethod ? 'Replace this card' : 'Card details'}</h3>
                      <p>
                        {isStripe
                          ? 'Your card details go directly to Stripe and are never sent to Kartylicious.'
                          : 'Sandbox test mode only. Use synthetic test details; card data stays in this page and only a safe test token is submitted.'}
                      </p>
                    </div>

                    {isStripe ? (
                      <div className="payment-card-field">
                        <span className="payment-card-field__label">Card number, expiry and CVC</span>
                        <div
                          aria-label="Card details"
                          className="payment-card-field__mount"
                          ref={cardMountRef}
                        />
                        {stripeFieldError && (
                          <p className="field-error" role="alert">{stripeFieldError}</p>
                        )}
                      </div>
                    ) : (
                      <div className="payment-simulated-fields">
                        <label className="form-field payment-card-number">
                          <span>Card number <span className="payment-test-hint">test only</span></span>
                          <input
                            autoComplete="cc-number"
                            inputMode="numeric"
                            maxLength={23}
                            onChange={(event) => {
                              const value = event.target.value.replace(/[^\d ]/g, '')
                              setSimulatedCard((current) => ({ ...current, cardNumber: value }))
                            }}
                            placeholder="4242 4242 4242 4242"
                            value={simulatedCard.cardNumber.replace(/(.{4})/g, '$1 ').trim()}
                          />
                        </label>
                        <label className="form-field">
                          <span>Expiry date</span>
                          <input
                            autoComplete="cc-exp"
                            inputMode="numeric"
                            maxLength={7}
                            onChange={(event) => {
                              let value = event.target.value.replace(/[^\d/]/g, '')
                              if (value.length === 2 && !value.includes('/')) value += '/'
                              setSimulatedCard((current) => ({ ...current, expiry: value }))
                            }}
                            placeholder="MM/YYYY"
                            value={simulatedCard.expiry}
                          />
                        </label>
                        <label className="form-field">
                          <span>Security code</span>
                          <input
                            autoComplete="cc-csc"
                            inputMode="numeric"
                            maxLength={4}
                            onChange={(event) => {
                              const value = event.target.value.replace(/\D/g, '')
                              setSimulatedCard((current) => ({ ...current, cvc: value }))
                            }}
                            placeholder="CVC"
                            type="password"
                            value={simulatedCard.cvc}
                          />
                        </label>
                      </div>
                    )}

                    {setupSession.provider === 'simulated' && !simulatedDetails && (
                      <p className="field-error" role="alert">Invalid card details</p>
                    )}

                    <div className="payment-form__actions">
                      <button
                        className="btn btn--primary"
                        disabled={isSaving || !isFormReady}
                        type="submit"
                      >
                        {isSaving ? 'Saving securely…' : 'Save payment method'}
                      </button>
                      <button
                        className="btn btn--ghost"
                        disabled={isSaving}
                        onClick={cancelSetup}
                        type="button"
                      >
                        Cancel
                      </button>
                    </div>
                  </form>
                )}
              </>
            )}

            <p className="payment-disclosure">
              <span aria-hidden="true">🔒</span>
              Kartylicious stores only a payment-provider reference and the card brand, last four
              digits, and expiry.
            </p>
          </section>

          <aside className="payment-info">
            <div className="payment-info__icon" aria-hidden="true">€</div>
            <p className="eyebrow">HOW RIDE PAYMENTS WORK</p>
            <h2>You stay in control</h2>
            <ol>
              <li><span>1</span><p>Choose your deposit before booking or starting a ride.</p></li>
              <li><span>2</span><p>We authorize the amount; we don’t charge the full deposit upfront.</p></li>
              <li><span>3</span><p>Your fare is captured at ride end. Unused authorization is released.</p></li>
              <li><span>4</span><p>If your fare exceeds the deposit, the remaining balance is charged to this card.</p></li>
            </ol>
            <p className="payment-info__note">
              Minimum deposit €5.00. The ride screen shows the estimated time at current rates.
            </p>
          </aside>
        </div>
      </main>

      <footer className="app-footer">
        <span>KARTYLICIOUS</span>
        <span>MADE TO MOVE YOU</span>
      </footer>
    </div>
  )
}

export default PaymentSettingsPage
